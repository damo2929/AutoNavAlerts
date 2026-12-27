// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0
// Joint co-developed by Damien Dye and AI assistants (Claude, Qwen3.5 4B)

package io.autonav.alerts.map

import android.content.Context
import android.annotation.SuppressLint
import android.app.Presentation
import android.graphics.Point
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.location.Location
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.core.util.component1
import androidx.core.util.component2
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.car.app.CarContext
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import io.autonav.alerts.R
import io.autonav.alerts.car.CarDeps
import io.autonav.alerts.car.screens.CarUi
import io.autonav.alerts.core.nav.BannerPlacement
import io.autonav.alerts.core.nav.CarCentreCheck
import io.autonav.alerts.core.nav.CarPlace
import io.autonav.alerts.core.nav.CarCentreGuard
import io.autonav.alerts.core.nav.FollowWatchdog
import io.autonav.alerts.core.nav.MapPanel
import io.autonav.alerts.core.nav.OverlayScale
import io.autonav.alerts.core.nav.TapTargets
import io.autonav.alerts.diag.EventLog
import com.google.android.gms.maps.CameraUpdate
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.FollowMyLocationOptions
import com.google.android.libraries.navigation.ForceNightMode
import com.google.android.libraries.navigation.NavigationView
import com.google.android.libraries.navigation.NavigationViewForAuto
import com.google.android.libraries.navigation.OnNavigationUiChangedListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.ln

/**
 * Hosts the Navigation SDK map on the car's surface (DESIGN.md §8): SurfaceContainer →
 * VirtualDisplay → Presentation → NavigationViewForAuto. Also owns the speed panel overlay.
 *
 * [applyKey] hands the user's Maps key to the SDK and says whether there is one. The map is only
 * created after it succeeds: there is no manifest key (DESIGN.md §1.4), so a map made first crashes.
 * Without a key the surface stays empty and the home screen asks for one.
 *
 * It is the `SurfaceCallback` the session registers with the host's `AppManager`, and the one
 * owner of everything drawn on our surface (§8 "Map surface set-up"): the SDK view, the speed
 * panel (§8.4), the alert banner (§12.1), the satellite pill and the zoom/recenter column
 * (§8 "Map buttons"), the map's camera frame ([applyView]: padding, follow, zoom lock; §8 "Where
 * the car sits", "One view with and without a route"), the follow watchdog (§8), the map type and
 * traffic (§8), day and night (§8 "Looking like Google Maps"), the host's visible and stable
 * areas (§8 "Visible and stable areas"), and taps ([onClick]).
 *
 * Lifecycle: created by `NavSession.onCreateScreen`; the host drives it through
 * `onSurfaceAvailable` / `onSurfaceDestroyed` (the map is built and released with the surface,
 * and rebuilt on the same surface by the watchdog), and `NavSession.onDestroy` calls [close].
 * Every host callback and every map call is on the main thread; [onSdkLocation] and [applyView]
 * post themselves there when called from elsewhere. `setup` runs on its own
 * `Dispatchers.Main.immediate` scope so a surface lost mid-set-up cancels it.
 *
 * Hard rules it upholds: the SDK's own on-map controls are turned off and hidden and ours are the
 * only live ones (rule 2, [disableSdkControls]); every button is on the right-hand side, the speed
 * panel bottom right, the banner bottom centre (rule 4, [layoutOverlays]); the frame and the overlays
 * are written only when they changed (rule 3); no map exists before the user's own key is applied
 * (rule 5); and the car is kept in the middle of the map shown, whatever the host reports (rule 13,
 * [MapPanel], [CarCentreCheck]).
 */
class MapSurface(
    private val carContext: CarContext,
    private val applyKey: suspend () -> Boolean,
) : SurfaceCallback {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val main = Handler(Looper.getMainLooper())
    private val eventLog: EventLog by lazy { CarDeps.from(carContext).eventLog() }
    private var setup: Job? = null
    /**
     * The follow check against the SDK's own position, in free drive and guidance (DESIGN.md §8
     * "Follow watchdog"; the pure rules are in `:core`). Not while panned or on the route preview.
     */
    private val watchdog = FollowWatchdog()
    /** Says when a car drawn off the middle must be centred again (DESIGN.md §8 "The car centres itself" 4). */
    private val centreGuard = CarCentreGuard()

    init {
        // The areas builds before 2026-12-24 saved per surface size; nothing is kept across connections now (§8).
        runCatching { carContext.deleteSharedPreferences("map_surface") }
    }
    /** Set by `RoutePreviewScreen` while it's on screen: the route overview moves the camera on purpose, so the zoom lock lifts (§8). */
    @Volatile var previewShowing = false
        set(v) { if (field != v) { field = v; applyView("preview") } }
    /**
     * Whether `HomeScreen`'s template puts one of the host's cards over the map's left (turn card,
     * set-up message): set in its `onGetTemplate`, before the template goes out, so the
     * visible area the host reports after it is read right (DESIGN.md §8 "Where the car sits").
     */
    @Volatile var homeCard = false
        set(v) { if (field != v) { field = v; applyView("card") } }
    /** Whether `HomeScreen` is the top screen; set by `NavSession`. */
    @Volatile var homeOnTop: () -> Boolean = { false }
    /**
     * Until when (elapsed ms) a report counts as the layout probe's card (`LayoutProbeScreen`): while it
     * shows, then a moment more, since the host's report can come after it has gone.
     */
    @Volatile var probeEndsAt = 0L
        set(v) {
            field = v
            // The banner takes its clear-map place once the probe is over.
            if (v != Long.MAX_VALUE) main.postDelayed({ applyView("probe over") }, (v - SystemClock.elapsedRealtime()).coerceAtLeast(0) + 50)
        }
    /**
     * The map is known to be clear: Home on top with no card. Only then does a report teach the map
     * panel; every other screen and card counts as card up by default, so a new screen can never put
     * the car off the middle (DESIGN.md §8 "The car centres itself" 2).
     */
    private val mapClear: Boolean get() = !homeCard && homeShowing
    /** Home on top with no card of its own; the probe's card may still have been up a moment ago. */
    private val homeBare: Boolean get() = !homeCard && !previewShowing && !probeUp && runCatching(homeOnTop).getOrDefault(false)
    /** The layout probe is on screen now. */
    private val probeUp: Boolean get() = probeEndsAt == Long.MAX_VALUE
    /** Home is what the driver sees, with or without its own card, which only ever covers the top left (§12.1). */
    private val homeShowing: Boolean get() = !previewShowing && SystemClock.elapsedRealtime() >= probeEndsAt &&
        runCatching(homeOnTop).getOrDefault(false)
    /** Run when the Stop X is tapped: `HomeScreen` sets it to stop guidance (§8). */
    var onStopTap: (() -> Unit)? = null
    /** Whether the Stop X shows: `HomeScreen` sets it from guiding. The view changes only when the value does (hard rule 3). */
    var stopVisible = false
        set(v) {
            field = v
            overlays?.stop?.isVisible = v
        }
    /** Where the host's turn card ends, in dp (`TripMapper.turnCardBottomDp`), for the Stop X under it; null before the first card. */
    var turnCardBottomDp: Int? = null
        set(v) { if (field != v) { field = v; placeStop() } }
    /**
     * Whether guidance is running; set by `NavSession`. Guidance pads the map differently (the SDK
     * puts the car low) and the watchdog judges by the drawn position rather than the camera target then (§8).
     */
    @Volatile var guidingProvider: () -> Boolean = { false }
    private var display: VirtualDisplay? = null
    private var presentation: Presentation? = null
    private var navView: NavigationViewForAuto? = null

    private val _map = MutableStateFlow<GoogleMap?>(null)
    /** The `GoogleMap` once ready, null before and after release; observed by the bench hooks. */
    val map: StateFlow<GoogleMap?> = _map

    /**
     * Our views on the map window's frame (§8 "Map surface set-up" step 4), made together by [attach]
     * and dropped together by [release]: the speed panel (§8.4), the alert banner (§12.1), the
     * satellite toggle, the zoom/recenter column under it and the Stop X under the turn card (§8 "Map
     * buttons"; none of the last two below car API 5).
     */
    private class Overlays(val panel: SpeedPanelView, val banner: AlertBannerView, val toggle: MapTypeButtonView, val buttons: List<MapButton>, val stop: MapButtonView?) {
        /** Every button of ours in the car's day or night colours (§8 "Map buttons"). */
        fun setDark(dark: Boolean) = (buttons + listOfNotNull(toggle, stop)).forEach { it.dark = dark }
    }
    private var overlays: Overlays? = null
    /** The speed panel at the bottom right (DESIGN.md §8.4), or null before the map exists; `NavSession` posts updates to it. */
    val speedPanel: SpeedPanelView? get() = overlays?.panel
    /** The alert banner at the bottom of the map (DESIGN.md §12.1), or null before the map exists. */
    val alertBanner: AlertBannerView? get() = overlays?.banner
    /** The satellite toggle at the top right of the map (DESIGN.md §8), or null before the map exists. */
    private val mapTypeButton: MapTypeButtonView? get() = overlays?.toggle
    /** The column under the satellite toggle: the zoom pill and recenter (car API 5+; DESIGN.md §8 "Map buttons"). */
    private val mapButtons: List<MapButton> get() = overlays?.buttons.orEmpty()
    /** The car map window's root view (debug bench checks of what draws). */
    var overlayRoot: FrameLayout? = null
        private set

    private var surfaceWidth = 0
    private var surfaceHeight = 0
    /** The whole car surface in pixels, or null before it exists (the marker layer's bounds, §8.1). */
    val surfaceSize: android.util.Size? get() = if (surfaceWidth > 0 && surfaceHeight > 0) android.util.Size(surfaceWidth, surfaceHeight) else null
    /** The host's stable area (never covered by its transient UI) and visible area (clear of its cards), in surface pixels (§8). */
    private var stableArea: Rect? = null
    private var visibleArea: Rect? = null
    /** Whether the host has reported a visible area for this surface since it came (a replay before it doesn't count); until then `NavSession` asks (§8). */
    @Volatile var areaReported = false
        private set
    /** Whether any area is known, a replayed one included: enough to centre by, so the host is asked only once more. */
    val areaKnown: Boolean get() = visibleArea != null
    /** Told on each visible-area report; `LayoutProbeScreen` closes itself on it. */
    @Volatile var onAreaReport: (() -> Unit)? = null
    /** Told when a surface is set up with no visible area reported for it: `NavSession` asks the host (§8). */
    @Volatile var onAreaMissing: (() -> Unit)? = null
    /** Told when a card-shaped report holds with Home clear: a right-hand map or a card, which the probe settles (§8 "The car centres itself" 6). */
    @Volatile var onAreaDoubtful: (() -> Unit)? = null
    /** The card-shaped report last asked about: never asked about twice running. */
    private var doubted: Rect? = null
    /** Whether [visibleArea] was read with a card of ours up. */
    private var areaUnderCard = false
    /** A visible-area report that came before the surface, with whether the map was clear then. */
    private var preSurface: Pair<Rect, Boolean>? = null
    /** The part of the surface the host shows our map in (DESIGN.md §8): the car is centred across it. */
    private val mapPanel = MapPanel()
    /** Camera follow is on (the user hasn't panned since the last recenter). */
    private var following = true
    /**
     * The zoom the map follows the car at: START_ZOOM until the user picks another (+ / − or pinch).
     * Always passed to the SDK: its own follow zoom draws closer than the max-zoom cap and so
     * shows no traffic (DESIGN.md §8).
     */
    private var followZoom: Float = START_ZOOM
    /**
     * The zoom cap (DESIGN.md §8 "Zoom cap 17.5"): [MAX_ZOOM], the road map's last zoom with traffic. Only the debug
     * bench changes it (`--ef zoomcap 21`, owner 2026-11-01: "temp remove the limit"), to look at the map above 17.
     */
    var zoomCap: Float = MAX_ZOOM
        set(v) { field = v; _map.value?.setMaxZoomPreference(v); applyView("zoomcap") }
    private var container: SurfaceContainer? = null
    /** Day or night, from the car: the map's own colours (DESIGN.md §8). */
    private var dark = true

    /**
     * Satellite imagery (hybrid: with road names) instead of the road map. Only the map type changes:
     * every view rule (padding, follow, zoom, markers, buttons) is the same code for both (DESIGN.md §8,
     * owner: "no separate pathways"), so never branch on this anywhere else.
     */
    var satellite: Boolean = false
        set(v) {
            field = v
            _map.value?.let { m ->
                // A new map type drops the SDK's follow camera (DESIGN.md §8): the frame is set again.
                if (setMapType(m)) applyView("mapType")
            }
            mapTypeButton?.let { b -> b.post { b.satellite = v } }
        }

    /** The one place the map type is set (DESIGN.md §8); true when it changed. Traffic is always on. */
    private fun setMapType(m: GoogleMap): Boolean {
        val type = if (satellite) GoogleMap.MAP_TYPE_HYBRID else GoogleMap.MAP_TYPE_NORMAL
        val changed = (m.mapType != type).also { if (it) m.mapType = type }
        m.isTrafficEnabled = true
        return changed
    }

    /** The user tapped the satellite toggle; the value is what they want now. `NavSession` writes the setting, which comes back through [satellite]. */
    var onSatelliteToggle: ((Boolean) -> Unit)? = null

    /** Called when markers/camera listeners should attach. Fires again after a watchdog rebuild (a new map). */
    var onMapReady: ((GoogleMap) -> Unit)? = null

    /** Step 1 of the set-up (§8 "Order of events"): wait for the key, then build the map; a set-up still running is cancelled first. */
    override fun onSurfaceAvailable(container: SurfaceContainer) {
        setup?.cancel()
        setup = scope.launch { if (applyKey()) attach(container, "surfaceAvailable") }
    }

    // Steps 3 to 6 of §8 "Order of events": release the old map, VirtualDisplay and Presentation on
    // the host's Surface, the frame with the SDK view and our overlays, then the map callback.
    // Also the watchdog's rebuild path (same surface, a new map).
    @SuppressLint("MissingPermission")
    private fun attach(container: SurfaceContainer, reason: String) {
        val surface = container.surface ?: run { log("attach ($reason) skipped: no surface"); return }
        release()
        this.container = container
        surfaceWidth = container.width
        surfaceHeight = container.height
        log("surface ${surfaceWidth}×$surfaceHeight dpi=${container.dpi} ($reason)")
        // Areas belong to the surface they were reported for; a report before any surface counts for this one.
        if (areasFor != null && areasFor != sizeKey) {
            visibleArea = null
            stableArea = null
            areaReported = false
            areaUnderCard = false
            doubted = null
            mapPanel.clear()
        }
        areasFor = sizeKey
        // A report that came before this surface counts now, as clear as the map was then.
        preSurface?.let { (area, clear) -> preSurface = null; updatePanel(area, clear) }
        if (!areaReported) onAreaMissing?.invoke()
        // OWN_CONTENT_ONLY: the display shows only what we draw on it, at the container's size and dpi. The window below
        // paces the drawing: a display made with a requested refresh rate of 15 shows no map (bench 2026-10-25, 2026-12-24).
        val dm = carContext.getSystemService(DisplayManager::class.java)
        val vd = dm.createVirtualDisplay(
            "autonav-map", container.width, container.height, container.dpi, surface,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY,
        )
        display = vd
        val pres = Presentation(carContext, vd.display)
        // Before it shows: the SDK's map draws at the window's rate, 60 a second unless asked (§8 step 3).
        pres.window?.let { w -> w.attributes = w.attributes.apply { preferredRefreshRate = MAP_FPS } }
        // NavigationViewForAuto takes no child views, so the speed panel sits beside it in a plain frame.
        val root = FrameLayout(pres.context).also { overlayRoot = it }
        val view = NavigationViewForAuto(pres.context)
        root.addView(view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        pres.setContentView(root)
        view.onCreate(null)
        view.onStart()
        view.onResume()
        val sdkControlsOff = disableSdkControls(view, "resume")
        // Drawing order (§8 step 4): the SDK view, then the speed panel (bottom end, §8.4), then the banner.
        val panel = SpeedPanelView(pres.context, overlayScale)
        root.addView(panel, lp(Gravity.BOTTOM or Gravity.END))
        // Anchored at the start only so a left margin can place it; layoutOverlays centres it (§12.1).
        val banner = AlertBannerView(pres.context, overlayScale)
        root.addView(banner, lp(Gravity.BOTTOM or Gravity.START))
        dark = carContext.isDarkMode
        // Our buttons are on the right only (CHECKPOINT.md §5), anchored to the right edge from the start;
        // their margins come from layoutOverlays below, before the window shows.
        val toggle = MapTypeButtonView(pres.context).apply { satellite = this@MapSurface.satellite }
        root.addView(toggle, lp(Gravity.TOP or Gravity.END))
        // Below car API 5 there's no onClick, so the host's map action strip keeps these instead.
        val takesTaps = CarUi.surfaceTakesTaps(carContext)
        val buttons = if (!takesTaps) emptyList() else listOf(
            ZoomPillView(pres.context) { zoom(it) },
            MapButtonView(pres.context, R.drawable.ic_action_recenter) { recenter() },
        ).onEach { b -> root.addView(b, lp(Gravity.TOP or Gravity.END)) }
        // The Stop X: top left under the host's turn card, the owner's one exception to hard rule 4 (§8).
        val stop = if (!takesTaps) null else MapButtonView(pres.context, R.drawable.ic_action_close) { onStopTap?.invoke() }.apply { isVisible = stopVisible }
            .also { root.addView(it, lp(Gravity.TOP or Gravity.START)) }
        overlays = Overlays(panel, banner, toggle, buttons, stop).also { it.setDark(dark) }
        layoutOverlays()
        pres.show()
        presentation = pres
        navView = view
        // Step 5 (§8): my-location on, the SDK's compass and location button off (dead on Android Auto,
        // hard rule 2), the map type and traffic, the zoom cap, then the frame and the session's listeners.
        view.getMapAsync { m ->
            runCatching { m.isMyLocationEnabled = true }
            m.uiSettings.isCompassEnabled = false
            m.uiSettings.isMyLocationButtonEnabled = false
            setMapType(m)
            // The road map stops drawing traffic from zoom 18 (satellite keeps it; 17.5 still has it, 2026-11-01), and the follow
            // camera sits at 18. Capping the zoom keeps traffic on screen on both (DESIGN.md §8).
            m.setMaxZoomPreference(MAX_ZOOM)
            // The SDK's own follow events, logged with our last camera call (DESIGN.md §8 "Follow watchdog", 2026-11-01).
            m.setOnFollowMyLocationCallback(object : GoogleMap.OnCameraFollowLocationCallback {
                override fun onCameraStartedFollowingLocation() = logSdkCamera("sdkFollow started")
                override fun onCameraStoppedFollowingLocation() = logSdkCamera("sdkFollow stopped")
            })
            log("ready type=${m.mapType} traffic=${m.isTrafficEnabled} maxZoom=$MAX_ZOOM followZoom=$followZoom")
            // Again now the map exists: the SDK builds its ETA card and the rest lazily, and a setter
            // called before that had no effect on the bench (the card was still drawn, 2026-10-13).
            disableSdkControls(view, if (sdkControlsOff) "mapReady" else "final")
            following = true
            _map.value = m
            applyView("ready")
            onMapReady?.invoke(m)
        }
    }

    /** Wrap-content layout params at [gravity]; the margins are [layoutOverlays]'s (hard rule 4). */
    private fun lp(gravity: Int) = FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, gravity)

    /** Tear-down (§8): the set-up is cancelled and the view, Presentation and VirtualDisplay released. The surface may come back. */
    override fun onSurfaceDestroyed(container: SurfaceContainer) {
        setup?.cancel()
        release()
    }

    /** Ends the map for good (the car session is closing). */
    fun close() {
        scope.cancel()
        main.removeCallbacks(askDoubt)
        release()
    }

    /**
     * The host's visible area changed (§8 "Visible and stable areas"): the overlays follow it, the
     * map panel is worked out from it, and the frame is re-applied
     * (a follow is sent only when the padding actually changed).
     */
    override fun onVisibleAreaChanged(area: Rect) {
        log("visible $area stable=$stableArea surface=${surfaceWidth}×$surfaceHeight")
        if (!usable(area)) return
        visibleArea = area
        areasFor = sizeKey
        // Before the surface it may be a replay from the last session, whose layout can have changed since: the host is still asked.
        if (surfaceSize == null) { preSurface = Rect(area) to mapClear; return }
        areaReported = true
        areaUnderCard = !homeBare
        updatePanel(area, mapClear)
        doubt(area)
        applyView("visible")
        // Last: the probe closes itself on this, and the report must be read while its card counts as up.
        onAreaReport?.invoke()
    }

    /** The host's stable area changed: kept for the satellite pill's top (always below the action strip). */
    override fun onStableAreaChanged(area: Rect) {
        if (!usable(area)) return
        stableArea = area
        areasFor = sizeKey
        applyView("stable")
    }

    /** A report narrower or shorter than the smallest map (a screen without the map, or nothing) changes nothing (§8). */
    private fun usable(area: Rect?): Boolean = area != null && area.width() >= MIN_MAP_PX && area.height() >= MIN_MAP_PX

    /** "w×h" of the surface the areas were reported for, or null before any surface. */
    private var areasFor: String? = null
    private val sizeKey: String? get() = if (surfaceWidth > 0 && surfaceHeight > 0) "${surfaceWidth}x$surfaceHeight" else null

    /** Feeds a report to [mapPanel]; [homeClear] is whether our screens had it clear; a card-shaped one never is (a replay). A narrower clear one settles a second later. */
    private fun updatePanel(area: Rect, homeClear: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (probeUp) mapPanel.probeCard(span(area), area.top, now)
        // The probe's card has just gone and the left edge came back: this is the map itself, whatever its shape.
        val uncovered = homeBare && mapPanel.uncovered(span(area), area.top, now, density)
        val clear = uncovered || (homeClear && !MapPanel.cardShaped(area.left, area.top, density))
        mapPanel.report(span(area), clear, surfaceWidth, now, density)?.let { log("$it clear=$clear inset=${mapPanel.cardInset}") }
        main.removeCallbacks(settlePanel)
        if (mapPanel.settling) main.postDelayed(settlePanel, MapPanel.SETTLE_MS)
    }

    /** How much bigger the alert and the speed panel are drawn on this surface (§12.1). */
    private val overlayScale: Float get() = OverlayScale.of(surfaceWidth, surfaceHeight, density)
    /** The surface's pixels per dp. */
    private val density: Float get() = (container?.dpi ?: 160) / 160f

    /**
     * [area] is card-shaped although Home is clear: a late card report, or our map as the host's right-hand
     * panel (right-hand drive). When it has held [MapPanel.SETTLE_MS], `NavSession` asks with the probe, once.
     */
    private fun doubt(area: Rect) {
        main.removeCallbacks(askDoubt)
        if (!homeBare) return
        // The panel is already this one, or the report is plainly clear: nothing to ask, and the next odd one counts afresh.
        if (!MapPanel.cardShaped(area.left, area.top, density) || mapPanel.panel == span(area)) { doubted = null; return }
        if (area == doubted) return
        main.postDelayed(askDoubt, MapPanel.SETTLE_MS)
    }

    private val askDoubt = Runnable {
        val area = visibleArea ?: return@Runnable
        // Settled meanwhile (the probe's pair came), or a card of ours went up.
        if (!mapClear || mapPanel.panel == span(area)) return@Runnable
        doubted = area
        onAreaDoubtful?.invoke()
    }

    private val settlePanel = Runnable {
        mapPanel.settle(SystemClock.elapsedRealtime())?.let { log(it); applyView("panel") }
    }

    private fun span(r: Rect) = CarCentreCheck.Span(r.left, r.right)

    /** The part of the [w]-pixel surface our map shows in: the learnt panel, else read from the host's last report (§8). */
    private fun mapSpan(w: Int): CarCentreCheck.Span = mapPanel.panel ?: (visibleArea ?: stableArea).let { mapPanel.fallback(it?.let(::span), w, reportMargin(it), areaUnderCard, density) }

    /**
     * How far the host keeps [area] from the map's edges: its top gap when no action strip is above it (the
     * probe's and the route preview's cards: 28 px at the top and at the right), else the clear map's 12 dp.
     */
    private fun reportMargin(area: Rect?): Int {
        return area?.top?.takeIf { it < MapPanel.CARD_TOP_DP * density } ?: (12 * density).toInt()
    }

    /**
     * The padding's left and right (DESIGN.md §8 "Where the car sits"): [mapSpan]'s insets, keeping a map
     * at least [MIN_MAP_PX] wide. The car is drawn in their middle and the alert banner is centred on it.
     */
    private fun sideInsets(w: Int): Pair<Int, Int> {
        val map = mapSpan(w)
        var left = map.left.coerceIn(0, w - MIN_MAP_PX)
        var right = (w - map.right).coerceIn(0, w - MIN_MAP_PX)
        if (w - left - right < MIN_MAP_PX) { right = (w - MIN_MAP_PX - left).coerceAtLeast(0); left = (w - MIN_MAP_PX - right).coerceAtLeast(0) }
        return left to right
    }

    /**
     * A tap on the map: the Stop X ends the route, the satellite toggle switches the map type, the alert banner dismisses the alert.
     *
     * Car API 5+ only (the host doesn't deliver taps below it). No touch ever reaches the SDK
     * view: [x], [y] in surface pixels are hit-tested against our views alone, top of the column
     * first, then the banner, and each tap is logged with what it hit (§8 "Map surface set-up").
     */
    override fun onClick(x: Float, y: Float) {
        // A tap anywhere on a button or within TAP_SLOP_DP of it counts; the nearest button wins (DESIGN.md §8 "Map buttons").
        val stop = overlays?.stop
        val targets = listOfNotNull(stop, mapTypeButton) + mapButtons
        val slop = TAP_SLOP_DP * (presentation?.context?.resources?.displayMetrics?.density ?: 1f)
        val boxes = targets.mapIndexedNotNull { i, v -> if (v.isShown) TapTargets.Box(i, v.left.toFloat(), v.top.toFloat(), v.right.toFloat(), v.bottom.toFloat()) else null }
        val picked = TapTargets.pick(x, y, boxes, slop)?.let(targets::get)
        val toggle = picked as? MapTypeButtonView
        val button = picked?.takeIf { it !== toggle }
        val banner = alertBanner?.takeIf { it.showing != null && hit(it, x, y) }
        val name = when {
            toggle != null -> { onSatelliteToggle?.invoke(!satellite); "satellite" }
            button is ZoomPillView -> button.tap(y - button.top)
            button is MapButtonView -> { button.onTap(); if (button === stop) "stop" else "recenter" }
            button != null -> "button"
            banner != null -> { banner.dismiss(); "banner" }
            else -> "none"
        }
        log("tap ${x.toInt()},${y.toInt()} hit=$name")
    }

    /** Day or night from the car: the map and all our buttons follow it (DESIGN.md §8). */
    fun setDark(dark: Boolean) {
        if (dark == this.dark) return
        this.dark = dark
        log("dark=$dark")
        main.post { overlays?.setDark(this.dark) }
        navView?.let { v -> main.post { findNavigationView(v)?.let(::applyNightMode) } }
    }

    // Our views are direct children of the frame, so their left/top are surface coordinates.
    private fun hit(v: View, x: Float, y: Float) = x >= v.left && x <= v.right && y >= v.top && y <= v.bottom

    /** A drag pans the map and enters pan mode, which turns camera-follow off (§8 "Gestures"). */
    override fun onScroll(distanceX: Float, distanceY: Float) = pan("scroll", CameraUpdateFactory.scrollBy(distanceX, distanceY), animate = false)

    // A fling gives a short animated pan (§8 "Gestures"); follow goes off as for a scroll. The velocity is
    // px/s; a tenth of it is a comfortable overshoot on the car screen.
    override fun onFling(velocityX: Float, velocityY: Float) = pan("fling", CameraUpdateFactory.scrollBy(-velocityX / 10f, -velocityY / 10f), animate = true)

    /** A user pan ([how] for the log): follow goes off, then the camera moves by [update], at once or animated. */
    private fun pan(how: String, update: CameraUpdate, animate: Boolean) {
        val m = _map.value ?: return
        followOff(how)
        if (animate) m.animateCamera(update) else m.moveCamera(update)
    }

    /** The user panned: follow mode ends until Recenter (logged once per pan, not per event). */
    private fun followOff(how: String) {
        if (following) log("followOff ($how)")
        following = false
        applyView("followOff")
    }

    /** A pinch (§8 "Gestures"): while following it changes the follow zoom like + / −; panned, it zooms about the focus. */
    override fun onScale(focusX: Float, focusY: Float, scaleFactor: Float) {
        val m = _map.value ?: return
        // A scale factor of 2 is one zoom level; log2 turns the factor into levels.
        val amount = (ln(scaleFactor.toDouble()) / ln(2.0)).toFloat()
        if (following) { zoom(amount); return }
        val focus = if (focusX < 0 || focusY < 0) null else Point(focusX.toInt(), focusY.toInt())
        m.moveCamera(if (focus != null) CameraUpdateFactory.zoomBy(amount, focus) else CameraUpdateFactory.zoomBy(amount))
    }

    /**
     * + / − (DESIGN.md §8). While following, keep following at the new zoom: a plain camera zoom
     * would be undone by the SDK's follow camera, which picks its own zoom.
     */
    fun zoom(delta: Float) {
        val m = _map.value ?: return
        if (!following) { m.animateCamera(CameraUpdateFactory.zoomBy(delta)); return }
        // Between 3 and the 17.5 cap; the new value lasts the whole session, route or no route (§8). A button step
        // down from the cap lands on a whole level (17.5 → 17), so + and − stay on whole levels below it.
        val stepDown = delta <= -1f && delta == floor(delta) && followZoom != floor(followZoom)
        followZoom = (if (stepDown) floor(followZoom) + (delta + 1f) else followZoom + delta).coerceIn(MIN_FOLLOW_ZOOM, zoomCap)
        applyView("zoom")
    }

    /** Recenter (§8 "Gestures"): follow comes back on at the zoom the user chose; the camera frame is re-applied. */
    fun recenter() {
        val m = _map.value ?: return
        log("recenter wasFollowing=$following zoom=$followZoom")
        // The chosen zoom lasts the session (DESIGN.md §8): recenter only puts the car back.
        following = true
        applyView("recenter")
    }

    /** Follows the car at [followZoom]. */
    @SuppressLint("MissingPermission")
    private fun follow(m: GoogleMap) {
        // Location permission is granted on the phone during setup; without it this is a no-op.
        runCatching { m.followMyLocation(GoogleMap.CameraPerspective.TILTED, FollowMyLocationOptions.builder().setZoomLevel(followZoom).build()) }
    }

    /** Whether the map is following the car (for the bench hooks and the session's logs). */
    val isFollowing: Boolean get() = following

    /**
     * The follow watchdog (DESIGN.md §8), fed the SDK's own road-snapped position by `NavSession`
     * (never our fix, which may be the car's GPS while the SDK map follows the phone's). Core
     * [FollowWatchdog] decides: nothing while panned or on the route preview, or on an SDK fix
     * older than 10 s; the car counts as followed when it is drawn near its spot at the locked zoom
     * ([carInPlace], free drive and guidance alike; owner, 2026-11-01); the 500 m camera-target test is
     * only the fallback before the map has a frame, and never in guidance. On a miss, follow
     * again at the chosen zoom; a rebuild only after three misses 5 s apart. Also keeps Google
     * traffic on (§8, always on). Every decision goes to `debug-nav`; skips only when their
     * reason changes (SDK fixes are ~1 Hz). Any thread; posts itself to the main thread.
     */
    fun onSdkLocation(loc: Location) {
        if (Looper.myLooper() != Looper.getMainLooper()) { main.post { onSdkLocation(loc) }; return }
        val m = _map.value ?: run { eventLog.onChange("map.watchdog", "no map", EventLog.Channel.NAV, "Map") { "watchdog skip (no map)" }; return }
        // Traffic is always on (§8): if guidance, a rebuild or the SDK turned it off, it's back within one fix.
        if (!m.isTrafficEnabled) m.isTrafficEnabled = true
        val now = SystemClock.elapsedRealtime()
        // The fix's age from the monotonic clock when the SDK gives it, else from wall time.
        val ageMs = if (loc.elapsedRealtimeNanos > 0) (now - loc.elapsedRealtimeNanos / 1_000_000).coerceAtLeast(0)
            else (System.currentTimeMillis() - loc.time).coerceAtLeast(0)
        val target = m.cameraPosition.target
        val d = FloatArray(1)
        Location.distanceBetween(target.latitude, target.longitude, loc.latitude, loc.longitude, d)
        // Is the car drawn near its spot at the locked zoom (DESIGN.md §8 "Follow watchdog", 2026-11-01)?
        val drawn = runCatching { m.projection.toScreenLocation(LatLng(loc.latitude, loc.longitude)) }.getOrNull()
        val inPlace = drawn?.let { carInPlace(m, it) }
        if (inPlace == true && following && !previewShowing && ageMs <= CENTRE_FIX_AGE_MS) checkCentred(drawn.x, now)
        when (val r = watchdog.check(now, following, guidingProvider(), previewShowing, ageMs, d[0], inPlace)) {
            is FollowWatchdog.Decision.None ->
                eventLog.onChange("map.watchdog", r.reason, EventLog.Channel.NAV, "Map") { "watchdog skip (${r.reason}) d=${d[0].toInt()} age=${ageMs}ms" }
            is FollowWatchdog.Decision.Refollow -> {
                eventLog.onChange("map.watchdog", "refollow", EventLog.Channel.NAV, "Map") { "watchdog miss" }
                log("refollow d=${r.distanceM.toInt()} age=${ageMs}ms zoom=$followZoom misses=${watchdog.misses}")
                applyView("watchdog")
            }
            is FollowWatchdog.Decision.Rebuild -> {
                eventLog.onChange("map.watchdog", "rebuild", EventLog.Channel.NAV, "Map") { "watchdog miss (third)" }
                log("rebuild d=${r.distanceM.toInt()} age=${ageMs}ms")
                container?.let { attach(it, "watchdog rebuild d=${r.distanceM.toInt()}") }
            }
        }
    }

    /**
     * Whether the car is in place: the SDK's position, [drawn] on the surface, is within a tenth of the surface each way of
     * the car's spot ([carPlace]; owner, 2026-11-01: on screen
     * alone let a frozen camera go unnoticed until the car drove off the top) and the camera is at the
     * locked zoom; null before the map has a frame. Same for both map types (DESIGN.md §8 "One view with
     * and without a route").
     */
    private fun carInPlace(m: GoogleMap, drawn: Point): Boolean? {
        val (w, h) = surfaceSize ?: return null
        val place = carPlace() ?: return null
        return FollowWatchdog.nearSpot(drawn.x.toFloat(), drawn.y.toFloat(), place, w, h) && abs(m.cameraPosition.zoom - followZoom) <= ZOOM_TOLERANCE
    }

    /**
     * The hard check of rule 13 (DESIGN.md §8 "The car centres itself" 4): the car must be drawn in the
     * middle of the padded map. Off it for a few fixes running, the padding and the follow are applied again.
     */
    private fun checkCentred(drawnX: Int, now: Long) {
        val pad = lastPadding ?: return
        val w = surfaceWidth
        val x = drawnX.toFloat()
        val centred = CarCentreCheck.centred(x, pad.left, pad.right, w)
        eventLog.onChange("map.centre", centred, EventLog.Channel.NAV, "Map") {
            if (centred) "centre ok x=${x.toInt()} pad=${pad.left},${pad.right}"
            else "centre off by ${CarCentreCheck.offCentrePx(x, pad.left, pad.right, w).toInt()} px x=${x.toInt()} pad=${pad.left},${pad.right}"
        }
        if (centreGuard.check(centred, now)) { log("centre again"); applyView("centre") }
    }

    /** The padding [applyPadding] last set, as l, t, r, b in pixels, for [carInPlace]. */
    private var lastPadding: CarPlace.Padding? = null

    /**
     * Turns the SDK's own on-map controls off (DESIGN.md §8 step 6): no touch reaches the SDK view,
     * so its ETA card, header, recenter, speedometer, trip bar and limit icon would be dead and
     * overlap ours. `NavigationViewForAuto` has no setters, but it wraps the phone `NavigationView`,
     * which has them all. Returns false when that child isn't there yet (the caller retries on map ready).
     *
     * This is hard rule 2 in code: nothing on the car screen that doesn't work, no function shown
     * twice. The `sdkControls off=[…]` log line is what TESTING.md U1 checks; a `missing` means a
     * later SDK changed the structure and the bottom-left ETA card with its dead X may be back.
     */
    private fun disableSdkControls(view: NavigationViewForAuto, attempt: String): Boolean {
        val inner = findNavigationView(view)
        if (inner == null) {
            if (attempt == "final") log("sdkControls missing: no NavigationView inside NavigationViewForAuto ($attempt)")
            return false
        }
        val off = ArrayList<String>()
        val failed = ArrayList<String>()
        // Logged by their own names (`KFunction.name` is the referenced method's source name, no reflection library needed).
        val setters = listOf(
            inner::setHeaderEnabled, inner::setEtaCardEnabled, inner::setRecenterButtonEnabled,
            inner::setSpeedometerEnabled, inner::setTripProgressBarEnabled, inner::setSpeedLimitIconEnabled,
            inner::setTrafficPromptsEnabled, inner::setTrafficIncidentCardsEnabled,
        )
        // The navigation camera (tilted, our padding) only works with the navigation UI on; a fresh start
        // had it off until the first route, so free drive showed a flat map with the car centred (DESIGN.md §8).
        if (navUiWatched !== inner) {
            navUiWatched?.let { runCatching { it.removeOnNavigationUiChangedListener(navUiListener) } }
            runCatching { inner.addOnNavigationUiChangedListener(navUiListener) }
            navUiWatched = inner
        }
        val navUiWas = runCatching { inner.isNavigationUiEnabled }.getOrNull()
        if (navUiWas == false) {
            runCatching { inner.setNavigationUiEnabled(true) }
            // Switching it on drops our padding, and a follow sent while it was off stays flat with the car
            // centred (bench, after a reinstall): the frame is set again.
            applyView("navUi on")
        }
        for (s in setters) runCatching { s(false) }.onSuccess { off += s.name }.onFailure { failed += s.name }
        applyNightMode(inner)
        // Belt and braces: the SDK draws its cards as ordinary child views beside the map container
        // (the one holding the GL texture view), and a setter called before a card exists did nothing
        // on the bench. Everything that isn't the map container is hidden; what was hidden is logged.
        val hid = ArrayList<String>()
        for (i in 0 until inner.childCount) {
            val c = inner.getChildAt(i)
            if (holdsMap(c)) continue
            if (c.visibility != View.GONE) { c.visibility = View.GONE; hid += c.javaClass.simpleName.ifEmpty { "view" } + "#$i" }
        }
        log("sdkControls off=$off${if (failed.isEmpty()) "" else " failed=$failed"}${if (hid.isEmpty()) "" else " hid=$hid"} navUi=$navUiWas ($attempt)")
        return true
    }

    /** The map's day/night style follows the car's, as Google Maps' does (DESIGN.md §8). */
    private fun applyNightMode(inner: NavigationView) {
        runCatching { inner.setForceNightMode(if (dark) ForceNightMode.FORCE_NIGHT else ForceNightMode.FORCE_DAY) }
            .onFailure { log("nightMode failed: ${it.message}") }
    }

    /** True for the SDK child that holds the map's GL view (never hidden). */
    private fun holdsMap(v: View): Boolean = v.firstDescendant { it is android.opengl.GLSurfaceView || it is android.view.TextureView } != null

    /** Re-applies the SDK-controls-off calls and the view (guidance starts or stops, or a new route while guiding; from [NavSession]). */
    fun refreshSdkControls(reason: String) {
        // Guidance started or stopped, or a new route while guiding: the car keeps its place (free drive pads
        // differently, DESIGN.md §8), and the view stays put: the SDK moves its camera a moment after
        // stopGuidance returns or a route is set, so settle (a route set over running guidance, bench 2026-11-01).
        applyView(reason, settle = true)
        val view = navView ?: return
        main.post { disableSdkControls(view, reason) }
    }

    // The phone NavigationView inside NavigationViewForAuto, found by type (no obfuscated names, §8 step 6).
    private fun findNavigationView(root: ViewGroup): NavigationView? = root.firstDescendant { it is NavigationView } as NavigationView?

    /** This view or the first in its subtree, depth first, that [match]es; null when none does. */
    private fun View.firstDescendant(match: (View) -> Boolean): View? {
        if (match(this)) return this
        if (this is ViewGroup) for (i in 0 until childCount) getChildAt(i).firstDescendant(match)?.let { return it }
        return null
    }

    /**
     * The one place the camera frame is set (DESIGN.md §8 "One view for both map types"): our overlays,
     * the map padding, then the follow while following. Every event that can move the camera or change
     * the frame comes here. [settle] follows again over 2 s, for SDK events that move the camera a moment
     * later (guidance start/stop); a follow already in place changes nothing on screen. Logged once per
     * event, only when the padding or the follow zoom changed (no shake, no log spam).
     */
    private fun applyView(reason: String, settle: Boolean = false) {
        if (Looper.myLooper() != Looper.getMainLooper()) { main.post { applyView(reason, settle) }; return }
        layoutOverlays()
        val m = _map.value ?: return
        // Padding and the zoom lock go to the map only when they change, or on the reasons that set the map up or
        // re-follow anyway (DESIGN.md §8, owner 2026-11-01: any camera call may end the SDK's follow).
        val resend = reason in FOLLOW_REASONS
        val padding = applyPadding(m, resend)
        val locked = applyZoomLock(m, resend)
        val frame = "$padding@$followZoom${if (locked) "!" else ""}"
        val changed = frame != lastFrame
        // A camera request only with a reason: the frame changed, or the SDK's camera was moved or
        // dropped. A host report that left the padding as it was sends nothing (no shake).
        val refollow = following && (changed || settle || reason in FOLLOW_REASONS)
        if (refollow) follow(m)
        if (changed) { lastFrame = frame; log("view $reason padding=$padding zoom=$followZoom following=$following") }
        lastCameraCall = reason
        lastCameraCallMs = SystemClock.elapsedRealtime()
        if (settle && following) {
            main.removeCallbacks(settleFollow)
            for (ms in REFOLLOW_MS) main.postDelayed(settleFollow, ms)
        }
    }

    /**
     * The one view with and without a route, hard set (DESIGN.md §8): while following, and not on the
     * route preview, the map's min and max zoom are both [followZoom], so the SDK's own camera can't
     * change it; panned or on the preview the range is open (3–17.5). True while locked.
     */
    private fun applyZoomLock(m: GoogleMap, resend: Boolean): Boolean {
        val lock = following && !previewShowing
        val range = if (lock) followZoom to followZoom else MIN_FOLLOW_ZOOM to zoomCap
        if (resend || range != sentZoomRange) {
            m.setMinZoomPreference(range.first)
            m.setMaxZoomPreference(range.second)
            sentZoomRange = range
        }
        return lock
    }

    /** The zoom range last sent to this map, so an unchanged one isn't sent again (null on a new map). */
    private var sentZoomRange: Pair<Float, Float>? = null

    /** The settle re-follow (one runnable, so a second settle replaces the first's timers). */
    private val settleFollow = Runnable { _map.value?.let { mm -> if (following) follow(mm) } }

    /** What [applyView] last set, so it logs only on a change. */
    private var lastFrame: String? = null
    /** What [layoutOverlays] last laid out. */
    private var lastOverlayKey: String? = null

    /**
     * How far the alert banner and the speed panel stand above the bottom of the [h]-pixel surface (DESIGN.md §12.1):
     * on the visible area's bottom, where the host's own bar and cards end; at least [EDGE_DP] when it reports none.
     */
    private fun overlayBottom(h: Int): Int =
        (h - ((visibleArea ?: stableArea)?.bottom ?: h)).coerceAtLeast((EDGE_DP * density).toInt())

    /**
     * Where the car is drawn, with or without a route (DESIGN.md §8 "Where the car sits"): the only code that
     * decides it. Across the map panel, not the visible area, since the host's cards float over the map; down to
     * just above the alert banner (its height and an 8 dp gap), under the action strip (88 dp).
     */
    private fun carPlace(): CarPlace? {
        val (w, h) = surfaceSize ?: return null
        val (left, right) = sideInsets(w)
        // From the visible area's bottom, like the banner itself: the host's bar can be along the bottom of the screen.
        val banner = overlayBottom(h) + AlertBannerView.heightPx(density * overlayScale) + (CAR_GAP_DP * density).toInt()
        return CarPlace.of(w, h, left, right, (ACTION_STRIP_CLEAR_DP * density).toInt(), banner, density)
    }

    /** The map's camera padding (DESIGN.md §8 "Where the car sits"), as "l,t,r,b"; only [applyView] calls it. */
    private fun applyPadding(m: GoogleMap, resend: Boolean): String? {
        // The spot is the same with and without a route; only the SDK's camera, and so the padding for it, differs.
        val pad = carPlace()?.padding(guidingProvider()) ?: return null
        if (resend) m.setPadding(0, 0, 0, 0) // the SDK may think it still has ours when it dropped it: make it a change
        if (resend || pad != lastPadding) m.setPadding(pad.left, pad.top, pad.right, pad.bottom)
        lastPadding = pad
        return pad.toString()
    }

    /**
     * Places our overlays in the visible area. It doesn't wait for the map: until the host reports
     * a visible area the whole surface is used, so the banner never starts full width over the speed
     * panel after a fresh start.
     *
     * Hard rule 4 lives here: the speed panel bottom right (§8.4), the satellite pill top right and
     * the zoom/recenter column under it (§8), all by their right and top margins; the banner bottom
     * centre (§12.1). Only the Stop X is on the left ([placeStop]).
     */
    private fun layoutOverlays() {
        val (w, h) = surfaceSize ?: return
        // Only when the areas, the surface or the views changed: zoom, recenter and the watchdog come
        // through applyView too and must not re-lay out the overlays for nothing.
        val home = homeShowing
        val map = mapSpan(w)
        val key = "$w×$h $visibleArea $stableArea $map $home ${System.identityHashCode(speedPanel)}"
        if (key == lastOverlayKey) return
        lastOverlayKey = key
        val o = overlays ?: return
        val density = o.panel.resources.displayMetrics.density
        // Everything is placed in the visible area (the stable area, then the whole surface, until the host reports one),
        // 16 px inside its right edge and on its bottom one.
        val v = visibleArea ?: stableArea ?: Rect(0, 0, w, h)
        val right = (w - v.right).coerceAtLeast(0) + 16
        val bottom = overlayBottom(h)
        // Bottom right of the visible area (DESIGN.md §8.4).
        o.panel.updateLayoutParams<FrameLayout.LayoutParams> {
            rightMargin = right
            bottomMargin = bottom
        }
        // The banner: bottom, centred on the car, clear of the speed panel. On Home the bottom left is free (the turn
        // card is at the top), so the map's own left counts; another screen's card (the preview's is tall) keeps it right (§12.1).
        o.banner.updateLayoutParams<FrameLayout.LayoutParams> {
            val at = BannerPlacement.place(
                centreX = carPlace()?.x?.toInt() ?: (w / 2),
                freeLeft = (if (home) map.left else v.left) + 16,
                freeRight = v.right - (SPEED_PANEL_CLEAR_DP * density * overlayScale).toInt(),
                maxWidth = (AlertBannerView.MAX_WIDTH_DP * density * overlayScale).toInt(),
                minWidth = (AlertBannerView.MIN_WIDTH_DP * density * overlayScale).toInt(),
            )
            width = at.width
            leftMargin = at.left
            bottomMargin = bottom
        }
        // The satellite toggle: top-right corner of the visible area. The host shrinks that area while its
        // action strip is showing, so the toggle moves down out of its way and back up. Always below the
        // action strip: it's persistent now, but the host sometimes reports a visible area that ignores it
        // (right after the map starts), which put the toggle under it.
        var top = maxOf(v.top, stableArea?.top ?: 0, (COLUMN_TOP_DP * density).toInt())
        o.toggle.updateLayoutParams<FrameLayout.LayoutParams> {
            rightMargin = right
            topMargin = top
        }
        // The zoom pill, then recenter: down the right edge under the toggle, closer together where the screen is
        // too short for the full gap, so that recenter always ends above the speed panel (owner, 2026-12-26).
        val column = ((MapTypeButtonView.HEIGHT_DP + o.buttons.sumOf { it.heightDp }) * density).toInt()
        val free = h - bottom - ((SpeedPanelView.HEIGHT_DP * overlayScale + COLUMN_CLEAR_DP) * density).toInt() - top - column
        val gap = (free / o.buttons.size.coerceAtLeast(1)).coerceIn((2 * density).toInt(), (MapButtonView.GAP_DP * density).toInt())
        top += (MapTypeButtonView.HEIGHT_DP * density).toInt() + gap
        for (b in o.buttons) {
            b.updateLayoutParams<FrameLayout.LayoutParams> {
                rightMargin = right
                topMargin = top
            }
            top += (b.heightDp * density).toInt() + gap
        }
        placeStop()
    }

    /** The Stop X: in line with the turn card's left edge, [STOP_GAP_PX] under its bottom (§8). */
    private fun placeStop() {
        val stop = overlays?.stop ?: return
        val (w, _) = surfaceSize ?: return
        val density = stop.resources.displayMetrics.density
        stop.updateLayoutParams<FrameLayout.LayoutParams> {
            // A learnt panel starts where the host puts its cards; one read from the map's edge is a card margin short of it.
            leftMargin = mapPanel.panel?.left ?: (mapSpan(w).left + (CARD_MARGIN_DP * density).toInt())
            topMargin = ((turnCardBottomDp ?: TURN_CARD_CLEAR_DP) * density).toInt() + STOP_GAP_PX
        }
    }

    /**
     * Releases the map and everything on the surface (§8 "Tear-down"): the view's `onPause/onStop/
     * onDestroy`, the Presentation, the VirtualDisplay. The overlays go with the Presentation, so
     * their references are dropped; the areas, the panel and the follow zoom are kept for the next
     * [attach] on the same surface. Safe to call more than once.
     */
    fun release() {
        navUiWatched?.let { runCatching { it.removeOnNavigationUiChangedListener(navUiListener) } }
        navUiWatched = null
        _map.value = null
        lastOverlayKey = null
        lastFrame = null
        lastPadding = null
        sentZoomRange = null
        overlays = null
        navView?.let { v ->
            runCatching { v.onPause(); v.onStop(); v.onDestroy() }.onFailure { Log.w(TAG, "navView teardown", it) }
        }
        navView = null
        presentation?.dismiss()
        presentation = null
        display?.release()
        display = null
    }

    private fun log(msg: String) = eventLog.record(EventLog.Channel.NAV, "Map", msg)

    /** Our last camera call ([applyView]'s reason) and when, for the SDK event lines (DESIGN.md §8 "Follow watchdog", 2026-11-01). */
    private var lastCameraCall: String? = null
    private var lastCameraCallMs = 0L
    /** The inner `NavigationView` [navUiListener] is registered on, so it is added once and removed on [release]. */
    private var navUiWatched: NavigationView? = null
    /** The SDK switching its navigation UI on or off, which Google says also starts or stops following (§8): logged, and our frame set again once it is on. */
    private val navUiListener = OnNavigationUiChangedListener { on ->
        logSdkCamera("sdkNavUi ${if (on) "on" else "off"}")
        // Switching it on drops our padding, and it completes up to half a second after we ask (bench, 2026-12-24:
        // the car sat mid-height for 12 s until the rebuild), so the frame is set again now (DESIGN.md §8).
        if (on) applyView("navUi changed")
    }

    /**
     * One SDK camera event to `debug-nav`, with our own last camera call and how long before it came, and
     * whether we think we are following: so a drive's log shows whether our zoom lock, padding or follow calls
     * end the SDK's follow ("moving the camera always exits follow mode", Google's sample). Logging only.
     */
    private fun logSdkCamera(event: String) {
        val ago = if (lastCameraCall == null) "-" else "${SystemClock.elapsedRealtime() - lastCameraCallMs}ms"
        log("$event after=${lastCameraCall ?: "-"} $ago following=$following guiding=${guidingProvider()}")
    }

    companion object {
        private const val TAG = "MapSurface"
        /** The open end of the zoom range while panned or on the preview (§8: "3–17.5"). */
        private const val MIN_FOLLOW_ZOOM = 3f
        /** How far around a button a tap still counts for it (owner, 2026-11-01; DESIGN.md §8 "Map buttons"). */
        private const val TAP_SLOP_DP = 16f
        /** Room left either side of the banner for the speed panel (its pill and a margin). */
        private const val SPEED_PANEL_CLEAR_DP = 140
        /** How often the map draws (§8 step 3): the lowest rate Android gives; asked for 15 it gives 30. */
        private const val MAP_FPS = 20f
        /** The Stop X's top before the first turn card is worked out: clear of the card at its tallest (§8). */
        private const val TURN_CARD_CLEAR_DP = 300
        /** How far the host keeps its cards from the map's edges. */
        private const val CARD_MARGIN_DP = 12
        /** Between the turn card and the Stop X. */
        private const val STOP_GAP_PX = 12
        /** Height kept clear at the top for the host's action strip (its buttons end at 88 px on a 160 dpi DHU). */
        private const val ACTION_STRIP_CLEAR_DP = 88
        /** Closest zoom at which the road map still draws Google traffic (bench, 2026-11-01: 17.5 and 17.75 have it, 18 none; DESIGN.md §8). */
        const val MAX_ZOOM = 17.5f
        /** The zoom the map starts at in each car session (§8; owner, 2026-12-26: one step out from 17; the cap stays 17.5). */
        const val START_ZOOM = 16f
        /** The button column's top when the host reports none: where its visible area starts under the action strip. */
        private const val COLUMN_TOP_DP = 84
        /** Between recenter and the speed panel, at least. */
        private const val COLUMN_CLEAR_DP = 8
        /** The least the banner and the speed panel stay off the screen's bottom edge (§12.1). */
        private const val EDGE_DP = 8
        /** Gap between the alert banner's top and the followed car (owner, 2026-10-23). */
        private const val CAR_GAP_DP = 8
        /** The padded map is never narrower than this, whatever the host reports (§8). */
        private const val MIN_MAP_PX = 200
        /** The centre check only trusts an SDK position at most this old. */
        private const val CENTRE_FIX_AGE_MS = 1_500L
        /** The camera's zoom may differ from the locked one by this much before the watchdog re-follows (§8). */
        private const val ZOOM_TOLERANCE = 0.25f
        /** Follows again after guidance starts or stops: the SDK moves its camera a moment later (§8). */
        private val REFOLLOW_MS = longArrayOf(300, 700, 1_200, 2_000)
        /** Events after which the SDK's camera was moved or dropped, so the follow is sent whatever the frame (§8). */
        private val FOLLOW_REASONS = setOf("ready", "mapType", "navUi on", "navUi changed", "recenter", "watchdog", "centre")
    }
}
