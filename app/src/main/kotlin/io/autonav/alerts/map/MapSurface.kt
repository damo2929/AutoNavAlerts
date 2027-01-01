// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.map

import android.animation.ValueAnimator
import android.content.Context
import android.app.Presentation
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import androidx.core.util.component1
import androidx.core.util.component2
import androidx.core.view.updateLayoutParams
import androidx.car.app.CarContext
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import io.autonav.alerts.settings.DEFAULT_ZOOM
import io.autonav.alerts.R
import io.autonav.alerts.car.CarDeps
import io.autonav.alerts.car.screens.CarUi
import io.autonav.alerts.core.nav.CarCentreCheck
import io.autonav.alerts.core.nav.CarPlace
import io.autonav.alerts.core.nav.CarCentreGuard
import io.autonav.alerts.core.nav.MapPanel
import io.autonav.alerts.core.nav.OverlayScale
import io.autonav.alerts.core.geo.Geo
import io.autonav.alerts.diag.EventLog
import io.autonav.alerts.nav.OfflineCache
import io.autonav.alerts.nav.CarPosition
import com.mapbox.common.location.Location
import com.mapbox.geojson.Point
import com.mapbox.maps.CameraOptions
import com.mapbox.maps.EdgeInsets
import com.mapbox.maps.ImageHolder
import com.mapbox.maps.MapInitOptions
import com.mapbox.maps.MapView
import com.mapbox.maps.ScreenCoordinate
import com.mapbox.maps.Style
import com.mapbox.maps.plugin.LocationPuck2D
import com.mapbox.maps.plugin.Plugin
import com.mapbox.maps.plugin.PuckBearing
import com.mapbox.maps.plugin.animation.MapAnimationOptions
import com.mapbox.maps.plugin.animation.camera
import com.mapbox.maps.plugin.animation.easeTo
import com.mapbox.maps.plugin.gestures.gestures
import com.mapbox.maps.plugin.locationcomponent.createDefault2DPuck
import com.mapbox.maps.plugin.locationcomponent.location
import com.mapbox.maps.plugin.logo.logo
import com.mapbox.navigation.base.route.NavigationRoute
import com.mapbox.navigation.base.trip.model.RouteProgress
import com.mapbox.navigation.ui.maps.NavigationStyles
import com.mapbox.navigation.ui.maps.camera.NavigationCamera
import com.mapbox.navigation.ui.maps.camera.data.FollowingFrameOptions.FocalPoint
import com.mapbox.navigation.ui.maps.camera.data.MapboxNavigationViewportDataSource
import com.mapbox.navigation.ui.maps.camera.transition.NavigationCameraTransitionOptions
import com.mapbox.navigation.ui.maps.location.NavigationLocationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log2

/**
 * What the session draws on once a map is up: the camera markers, the limit-change sign under them, and the pixels a dp
 * of either takes at the car screen's own scale.
 */
class CarMap(val markers: MarkerMap, val limitSign: MarkerMap, val density: Float)

/**
 * The car map (DESIGN.md §8, §19.5): SurfaceContainer → VirtualDisplay → Presentation → a Mapbox `MapView` with our
 * overlays over it.
 *
 * [applyToken] hands the user's own Mapbox token over and says whether there is one. The map is only made after it
 * succeeds (hard rule 5); without one the surface stays empty and the home screen says to log in.
 *
 * It is the `SurfaceCallback` the session registers with the host's `AppManager`, and the one owner of everything drawn
 * on our surface: the map, its camera ([applyView], [onCar]), the car marker, the route, Mapbox's views
 * ([MapboxPanels], §19.5a), the alert banner (§12.1), day and night, the host's
 * visible and stable areas (§8 "Visible and stable areas"), and taps ([onClick]).
 *
 * Lifecycle: created by `NavSession.onCreateScreen`; the host drives it through `onSurfaceAvailable` /
 * `onSurfaceDestroyed` (the map is built and released with the surface), and `NavSession.onDestroy` calls [close].
 * Every host callback and every map call is on the main thread; [onCar] and [applyView] post themselves there when
 * called from elsewhere. `setup` runs on its own `Dispatchers.Main.immediate` scope so a surface lost mid-set-up
 * cancels it.
 *
 * Hard rules it upholds: only the plugins we use are on the map, so nothing of Mapbox's is there that a tap can't reach
 * (rule 2); every button is on the right-hand side, the banner bottom centre, and only
 * Stop and Mapbox's logo on the left (rule 4, [layoutOverlays]); the camera and the overlays move only
 * when something changed (rule 3); no map before the user's own token (rule 5); and the car is kept in the middle of the
 * map shown, whatever the host reports (rule 13, [MapPanel], [CarCentreCheck]).
 */
class MapSurface(
    private val carContext: CarContext,
    private val offline: OfflineCache,
    private val applyToken: suspend () -> Boolean,
) : SurfaceCallback {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val main = Handler(Looper.getMainLooper())
    private val eventLog: EventLog by lazy { CarDeps.from(carContext).eventLog() }
    private var setup: Job? = null
    /** Says when a car drawn off the middle must be centred again (DESIGN.md §8 "The car centres itself" 4). */
    private val centreGuard = CarCentreGuard()

    init {
        // The areas builds before 2026-12-24 saved per surface size; nothing is kept across connections now (§8).
        runCatching { carContext.deleteSharedPreferences("map_surface") }
    }
    /** Set by `RoutePreviewScreen` while it's on screen: the camera shows the whole route (§19.5). */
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
    /** Run when Stop is tapped: `HomeScreen` sets it to stop guidance (§8). */
    var onStopTap: (() -> Unit)? = null
    /** A route is guided: `HomeScreen` sets it. Mapbox's turn banner, trip and Stop show with it (§19.5a). */
    var guiding = false
        set(v) {
            if (field == v) return
            field = v
            showPanels()
        }
    /** A new route is being fetched. */
    var rerouting = false
        set(v) { if (field != v) { field = v; panels?.rerouting(v) } }
    /** Miles or kilometres; the views are made again for the other. */
    var imperial = true
        set(v) { if (field != v) { field = v; main.post { makePanels() } } }
    private var display: VirtualDisplay? = null
    private var presentation: Presentation? = null
    private var mapView: MapView? = null
    private var routeLine: RouteLine? = null
    private var zoneLayer: ZoneLayer? = null
    private var zones: List<ZoneLayer.Shape> = emptyList()

    /** The charging zones to draw (§6.6), kept for the next map. Main thread. */
    fun showZones(now: List<ZoneLayer.Shape>) { zones = now; zoneLayer?.show(now) }
    /** Mapbox's navigation camera, and what we hold it to: the car's place on the screen, the zoom and the tilt (§19.5a). */
    private var camera: NavigationCamera? = null
    private var viewport: MapboxNavigationViewportDataSource? = null
    /** Moves the car marker along the road between positions. */
    private val puck = NavigationLocationProvider()
    /** The arrow is drawn (the heading is known), not the dot. */
    private var arrowShown = false

    /** The map's zoom now, on the owner's scale (bench hooks). */
    val currentZoom: Double? get() = mapView?.mapboxMap?.cameraState?.zoom?.plus(ZOOM_OFFSET)

    /** Mapbox's own views on the map (§19.5a), or null before the map exists. */
    private var panels: MapboxPanels? = null
    /** The alert banner at the bottom of the map (DESIGN.md §12.1), or null before the map exists. */
    var alertBanner: CameraAlertView? = null
        private set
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
    /** The zoom the map follows the car at, on the owner's scale (§19.5): [startZoom] until the user picks another (+ / − or pinch). */
    private var followZoom: Float = DEFAULT_ZOOM.toFloat()

    /** The cars and their own zooms (§19.5a), from the settings; [startZoom] follows. */
    var vehicles = io.autonav.alerts.settings.Vehicles()
        set(v) { field = v; startAtDefault() }

    /** This head unit's screen, as [vehicles] knows it: the surface's size and density; null before the first surface. */
    val screen: String? get() = offered?.let { "${it.width}x${it.height}@${it.dpi}" }

    /** Where the map starts on this car. */
    val startZoom: Double get() = screen?.let(vehicles::zoom) ?: DEFAULT_ZOOM
    private var startedAt = DEFAULT_ZOOM

    /** Another car, or a newly saved zoom: the map goes there. The same again leaves the driver's own + and − alone. */
    private fun startAtDefault() {
        val zoom = startZoom
        if (zoom == startedAt) return
        startedAt = zoom
        followZoom = zoom.toFloat().coerceAtMost(zoomCap)
        applyView("startZoom")
    }

    /** The zoom on the screen now, to a tenth: what More saves as the default. */
    val shownZoom: Double get() = ((if (following) null else currentZoom) ?: followZoom.toDouble()).let { Math.round(it * 10) / 10.0 }
    /**
     * The zoom cap (DESIGN.md §8 "Zoom cap 17.5"): [MAX_ZOOM]. Only the debug
     * bench changes it (`--ef zoomcap 21`, owner 2026-11-01: "temp remove the limit"), to look at the map above 17.
     */
    var zoomCap: Float = MAX_ZOOM
        set(v) { field = v; followZoom = followZoom.coerceAtMost(v); applyView("zoomcap") }
    private var container: SurfaceContainer? = null
    /** Day or night, from the car: the map's own colours (DESIGN.md §8). */
    private var dark = true

    /** The one place the map's style is set: the car's day or night. Both draw the traffic (§19.5). */
    private fun loadStyle() {
        val view = mapView ?: return
        val uri = if (dark) NavigationStyles.NAVIGATION_NIGHT_STYLE else NavigationStyles.NAVIGATION_DAY_STYLE
        view.mapboxMap.loadStyle(uri) {
            if (view !== mapView) return@loadStyle
            zoneLayer?.also { it.dark = dark }?.draw()
            routeLine?.draw()
            log("style ${uri.substringAfterLast('/')}")
        }
    }

    /** A new map to draw markers on; again for each new surface. */
    var onMapReady: ((CarMap) -> Unit)? = null
    /** The map came to rest after moving: markers for what it shows now (§8.1). */
    var onMapIdle: (() -> Unit)? = null

    /** The host's surface, kept while there is no login: the map comes on it as soon as there is one (§19.7a). */
    private var offered: SurfaceContainer? = null

    /** Step 1 of the set-up (§8 "Order of events"): with a token the map is built; a set-up still running is cancelled first. */
    override fun onSurfaceAvailable(container: SurfaceContainer) {
        offered = container
        startAtDefault()
        setUp("surfaceAvailable")
    }

    /** The user logged in or out on the phone: the map goes, and comes back on the new token. Main thread. */
    fun onAccountChanged() {
        if (mapView != null) release()
        setUp("account")
    }

    private fun setUp(reason: String) {
        setup?.cancel()
        val container = offered ?: return
        setup = scope.launch { if (applyToken()) attach(container, reason) else log("no map ($reason): not logged in") }
    }

    // Steps 3 to 6 of §8 "Order of events": release the old map, VirtualDisplay and Presentation on
    // the host's Surface, the frame with the map and our overlays, then the session's markers.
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
        // Before it shows: the map draws at the window's rate, 60 a second unless asked (§8 step 3).
        pres.window?.let { w -> w.attributes = w.attributes.apply { preferredRefreshRate = MAP_FPS } }
        val root = FrameLayout(pres.context).also { overlayRoot = it }
        // Only what we use: no compass, scale bar or attribution button, which no tap could reach (hard rule 2).
        // At the car screen's own scale, like the views on it (§19.5a).
        val scaled = MapboxPanels.context(pres.context, overlayScale, dark = false)
        val view = MapView(
            scaled,
            MapInitOptions(
                scaled, textureView = true, styleUri = null,
                plugins = listOf(
                    Plugin.Mapbox(Plugin.MAPBOX_CAMERA_PLUGIN_ID), Plugin.Mapbox(Plugin.MAPBOX_ANNOTATION_PLUGIN_ID),
                    Plugin.Mapbox(Plugin.MAPBOX_LOCATION_COMPONENT_PLUGIN_ID), Plugin.Mapbox(Plugin.MAPBOX_LOGO_PLUGIN_ID),
                    // The marker layers can't be made without it. No touch reaches the map, and every gesture is off below.
                    Plugin.Mapbox(Plugin.MAPBOX_GESTURES_PLUGIN_ID),
                ),
            ),
        )
        view.gestures.updateSettings {
            scrollEnabled = false; rotateEnabled = false; pitchEnabled = false; pinchToZoomEnabled = false
            doubleTapToZoomInEnabled = false; doubleTouchToZoomOutEnabled = false; quickZoomEnabled = false
        }
        root.addView(view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        pres.setContentView(root)
        // Drawing order (§8 step 4): the map, Mapbox's views, then the alert banner. Anchored at the start only so a left
        // margin can place it; layoutOverlays centres it (§12.1).
        alertBanner = CameraAlertView(MapboxPanels.context(pres.context, panelScale, dark = false)).also { root.addView(it, lp(Gravity.BOTTOM or Gravity.START)); it.onChanged = ::showAlertRow }
        dark = carContext.isDarkMode
        // Before the panels: their layout also places Mapbox's logo on the map, and isn't done twice for the same areas (§19.5).
        mapView = view
        makePanels()
        val frame = MapboxNavigationViewportDataSource(view.mapboxMap)
        frame.options.followingFrameOptions.apply {
            focalPoint = FocalPoint(0.5, 0.5)
            // Near a turn Mapbox frames the junction from above, which put the car at the bottom, under the alert (rule 13).
            pitchNearManeuvers.enabled = false
            frameGeometryAfterManeuver.enabled = false
        }
        frame.followingPitchPropertyOverride(PITCH)
        viewport = frame
        camera = NavigationCamera(view.mapboxMap, view.camera, frame)
        layoutOverlays()
        pres.show()
        presentation = pres
        view.setMaximumFps(MAP_FPS.toInt())
        view.onStart()
        view.onResume()
        // Under the camera markers: the limit sign, under it the route.
        val markers = MapboxMarkers(view, "autonav") { surfaceSize }
        val sign = MapboxMarkers(view, "autonav-limit", below = markers.lowest) { surfaceSize }
        zoneLayer = ZoneLayer(view, below = sign.lowest).also { it.dark = dark; it.show(zones) }
        routeLine = RouteLine(scaled, view, below = sign.lowest).also { it.show(routes) }
        view.location.apply {
            setLocationProvider(puck)
            updateSettings { enabled = true; puckBearingEnabled = true; puckBearing = PuckBearing.COURSE }
        }
        showPuck(arrow = false)
        view.location.addOnIndicatorPositionChangedListener { at -> if (!previewShowing) routeLine?.onMarker(at) }
        view.mapboxMap.subscribeMapIdle { onMapIdle?.invoke() }
        view.mapboxMap.subscribeMapLoadingError { mapError("${it.type}: ${it.message.take(120)}") }
        loadStyle()
        offline.onMap(view.mapboxMap)
        following = true
        routes.firstOrNull()?.let(frame::onRouteChanged)
        car?.let { place(it, glide = false) }
        applyView("ready")
        onMapReady?.invoke(CarMap(markers, sign, density * overlayScale))
        log("ready followZoom=$followZoom dark=$dark")
    }

    /** The car marker: Mapbox's arrow once the heading is known, its dot until then. */
    private fun showPuck(arrow: Boolean) {
        val view = mapView ?: return
        arrowShown = arrow
        view.location.updateSettings {
            locationPuck = if (arrow) LocationPuck2D(bearingImage = ImageHolder.from(com.mapbox.navigation.ui.maps.R.drawable.mapbox_navigation_puck_icon)) else createDefault2DPuck(false)
        }
    }

    /** Mapbox's views, new for this surface, the light and the units, showing what is known now. */
    private fun makePanels() {
        val root = overlayRoot ?: return
        panels?.removeFrom(root)
        // Below car API 5 there's no onClick, so the host's own strips have the buttons.
        alertBanner?.recolour(MapboxPanels.context(root.context, panelScale, dark))
        alertBanner?.grow(ALERT_SCALE)
        val made = MapboxPanels(root.context, panelScale, dark, imperial, CarUi.surfaceTakesTaps(carContext), narrow, actions)
        made.addTo(root)
        alertBanner?.bringToFront()
        panels = made
        lastOverlayKey = null
        layoutOverlays()
        showPanels()
        progress?.let(made::onProgress)
        made.rerouting(rerouting)
        made.showSound(muted)
        made.showReport(canReport)
        made.showSpeed(car?.match, speedNow, limitNow)
        showRoad()
    }

    private val actions = object : MapboxPanels.Actions {
        override fun toggleSound() { onSoundTap?.invoke() }
        override fun zoom(by: Float) = this@MapSurface.zoom(by)
        override fun recenter() = this@MapSurface.recenter()
        override fun stop() { onStopTap?.invoke() }
        override fun report() { onReportTap?.invoke() }
        override fun search() { onSearchTap?.invoke() }
        override fun reportCamera() { onCameraReportTap?.invoke() }
        override fun more() { onMoreTap?.invoke() }
        override fun rowChanged() { lastOverlayKey = null; layoutOverlays() }
    }

    /** Speech is muted, for the sound button; set by the session. */
    var muted = false
        set(v) { if (field != v) { field = v; main.post { panels?.showSound(v) } } }
    /** The traffic report button is on the map: only while sharing with Mapbox is on (§19.5b); set by the session. */
    var canReport = false
        set(v) { if (field != v) { field = v; main.post { panels?.showReport(v) } } }
    /** The sound button was tapped: the session mutes or unmutes. */
    var onSoundTap: (() -> Unit)? = null
    /** The traffic report button was tapped (§19.5b); set by Home. */
    var onReportTap: (() -> Unit)? = null
    /** Search and the camera report were tapped (§8 "Action strip"); set by Home. */
    var onSearchTap: (() -> Unit)? = null
    var onCameraReportTap: (() -> Unit)? = null
    var onMoreTap: (() -> Unit)? = null

    /** The map is too narrow for the host's button, so the 3 dots are ours (DESIGN.md §8); [onNarrow] when that changes. */
    var narrow = false
        private set
    var onNarrow: (() -> Unit)? = null
    private val goWide = Runnable { toNarrow(false) }

    /** Another layout: other panels, and the host's button sent another way. */
    private fun toNarrow(on: Boolean) {
        if (narrow == on) return
        narrow = on
        log("narrow=$on")
        onNarrow?.invoke()
        makePanels()
    }

    /** Which of Mapbox's views the state calls for. */
    private fun showPanels() {
        panels?.showRoute(guiding && !previewShowing)
        // The speed, the logo and the alert banner make room for the route's panels.
        layoutOverlays()
        panels?.showRecenter(!following)
    }

    private var progress: RouteProgress? = null
    private var speedNow: Int? = null
    private var limitNow: Int? = null

    /** The speed and limit to show, in the display units; null [speed] hides them. Any thread. */
    fun showSpeed(speed: Int?, limit: Int?) {
        main.post { speedNow = speed; limitNow = limit; panels?.showSpeed(car?.match, speed, limit); showRoad() }
    }

    /** The bottom row for a camera alert, from [layoutOverlays]: where it starts, the car, and its distance from the bottom. */
    private var rowStart = 0
    private var rowCentre = 0
    private var rowBottom = 0
    /** The alert is where the road's name is, and there is no line for it above. */
    private var alertOnRoad = false

    /** An alert came, changed or went, or the row did: it stands beside the trip and the road's name where they all fit (§19.5a). */
    private fun showAlertRow() {
        val a = alertBanner
        val at = if (a?.showing == null) null else panels?.rowFor(a.wantedPx(), rowCentre, rowStart)
        if (a != null && at != null) {
            a.fit(at.width)
            a.updateLayoutParams<FrameLayout.LayoutParams> { width = at.width; leftMargin = at.left; bottomMargin = rowBottom }
        }
        panels?.coverTrip(at?.coversLeft == true)
        panels?.raiseRoad(at?.roadUp == true)
        alertOnRoad = at?.coversRoad == true && !at.roadUp
        showRoad()
    }

    /** The road's name, unless an alert needs its place. */
    private fun showRoad() {
        val changed = panels?.showRoad(car?.match?.road, covered = alertOnRoad || previewShowing) == true
        // A longer name: the alert beside it finds its place again.
        if (changed && alertBanner?.showing != null) showAlertRow()
    }

    /** Wrap-content layout params at [gravity]; the margins are [layoutOverlays]'s (hard rule 4). */
    private fun lp(gravity: Int) = FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, gravity)

    /** Tear-down (§8): the set-up is cancelled and the view, Presentation and VirtualDisplay released. The surface may come back. */
    override fun onSurfaceDestroyed(container: SurfaceContainer) {
        offered = null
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

    /** The host's stable area changed: kept for the buttons' top (always below the action strip). */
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
    /** Our panels' and the alert's, smaller on a big screen so that more fits (§12.1). */
    private val panelScale: Float get() = OverlayScale.panels(surfaceWidth, surfaceHeight, density)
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
     * A tap on the map: a button of [MapboxPanels], else the alert banner, which dismisses the alert.
     *
     * Car API 5+ only (the host doesn't deliver taps below it). No touch ever reaches the map
     * view: [x], [y] in surface pixels are hit-tested against our views alone, top of the column
     * first, then the banner, and each tap is logged with what it hit (§8 "Map surface set-up").
     */
    override fun onClick(x: Float, y: Float) {
        // A tap anywhere on a button or within TAP_SLOP_DP of it counts; the nearest button wins (DESIGN.md §8 "Map buttons").
        val banner = alertBanner?.takeIf { it.showing != null && hit(it, x, y) }
        // The alert first: it can be over the trip's Stop (§19.5a).
        val button = if (banner != null) null else overlayRoot?.let { panels?.tap(it, x, y, TAP_SLOP_DP * density) }
        val name = if (banner != null) { banner.dismiss(); "banner" } else button ?: "map"
        log("tap ${x.toInt()},${y.toInt()} hit=$name")
    }

    /** Day or night from the car: the map and all our buttons follow it (DESIGN.md §8). */
    fun setDark(dark: Boolean) {
        if (dark == this.dark) return
        this.dark = dark
        log("dark=$dark")
        main.post { makePanels(); loadStyle() }
    }

    // Our views are direct children of the frame, so their left/top are surface coordinates.
    private fun hit(v: View, x: Float, y: Float) = x >= v.left && x <= v.right && y >= v.top && y <= v.bottom

    /** A drag pans the map and enters pan mode, which turns camera-follow off (§8 "Gestures"). */
    override fun onScroll(distanceX: Float, distanceY: Float) = pan("scroll", distanceX, distanceY, animate = false)

    // A fling gives a short animated pan (§8 "Gestures"); follow goes off as for a scroll. The velocity is
    // px/s; a tenth of it is a comfortable overshoot on the car screen.
    override fun onFling(velocityX: Float, velocityY: Float) = pan("fling", -velocityX / 10f, -velocityY / 10f, animate = true)

    /** A user pan ([how] for the log): follow goes off, then the map moves by [dx], [dy] pixels, at once or animated. */
    private fun pan(how: String, dx: Float, dy: Float, animate: Boolean) {
        val m = mapView?.mapboxMap ?: return
        if (following) log("followOff ($how)")
        following = false
        camera?.requestNavigationCameraToIdle()
        layoutOverlays()
        showPanels()
        if (dx == 0f && dy == 0f) return
        // As if a finger took the lower middle of the screen along: the tilted map's top has no ground to hold.
        val from = ScreenCoordinate(surfaceWidth / 2.0, surfaceHeight * 0.6)
        val to = ScreenCoordinate(from.x - dx, from.y - dy)
        val camera = m.cameraForDrag(from, to)
        if (animate) m.easeTo(camera, glide(FRAME_MS)) else m.setCamera(camera)
    }

    /** A pinch (§8 "Gestures"): while following it changes the follow zoom like + / −; panned, it zooms about the focus. */
    override fun onScale(focusX: Float, focusY: Float, scaleFactor: Float) {
        val m = mapView?.mapboxMap ?: return
        // A scale factor of 2 is one zoom level; log2 turns the factor into levels.
        val amount = (ln(scaleFactor.toDouble()) / ln(2.0)).toFloat()
        if (following) { zoom(amount); return }
        val focus = if (focusX < 0 || focusY < 0) null else ScreenCoordinate(focusX.toDouble(), focusY.toDouble())
        m.setCamera(CameraOptions.Builder().zoom(panned(m.cameraState.zoom + amount)).anchor(focus).build())
    }

    /** A Mapbox zoom kept within our own range. */
    private fun panned(zoom: Double) = zoom.coerceIn((MIN_FOLLOW_ZOOM - ZOOM_OFFSET).toDouble(), (zoomCap - ZOOM_OFFSET).toDouble())

    /** + / − (DESIGN.md §8). While following, the map keeps following at the new zoom. */
    fun zoom(delta: Float) {
        val m = mapView?.mapboxMap ?: return
        if (!following) { m.easeTo(CameraOptions.Builder().zoom(panned(m.cameraState.zoom + delta)).build(), glide(FRAME_MS)); return }
        // Between 3 and the 17.5 cap; the new value lasts the whole session, route or no route (§8). A button step
        // down from the cap lands on a whole level (17.5 → 17), so + and − stay on whole levels below it.
        val stepDown = delta <= -1f && delta == floor(delta) && followZoom != floor(followZoom)
        followZoom = (if (stepDown) floor(followZoom) + (delta + 1f) else followZoom + delta).coerceIn(MIN_FOLLOW_ZOOM, zoomCap)
        applyView("zoom")
    }

    /** Recenter (§8 "Gestures"): follow comes back on at the zoom the user chose. */
    fun recenter() {
        if (mapView == null) return
        log("recenter wasFollowing=$following zoom=$followZoom")
        following = true
        lastFrame = null
        applyView("recenter")
    }

    /** Whether the map is following the car (for the bench hooks and the session's logs). */
    val isFollowing: Boolean get() = following

    /** The car as last placed, and when; kept across surfaces so a new map starts at the car. */
    private var car: CarPosition? = null
    private var carAtMs = 0L

    /**
     * The car's position on its road, on every fix (§19.5): the marker and, while following, the camera glide there
     * together. A position that changes nothing to see moves nothing (hard rule 3). Any thread.
     */
    fun onCar(p: CarPosition) {
        if (Looper.myLooper() != Looper.getMainLooper()) { main.post { onCar(p) }; return }
        val now = SystemClock.elapsedRealtime()
        val before = car?.at
        // The road can change where the place hardly does.
        car = car?.copy(match = p.match)
        showRoad()
        // Parked, Mapbox gives no heading: the last one holds.
        val heading = p.at.bearing ?: before?.bearing
        val gap = now - carAtMs
        carAtMs = now
        checkCentred(now)
        val moved = before?.let { Geo.distanceM(it.latitude, it.longitude, p.at.latitude, p.at.longitude) }
        if (moved != null && moved < STILL_M && (before.bearing == null) == (heading == null) && Geo.absAngleDiffDeg(before.bearing ?: 0.0, heading ?: 0.0) < STILL_DEG) return
        val at = if (p.at.bearing == heading) p else CarPosition(p.at.toBuilder().bearing(heading).build(), p.match)
        car = at
        // A jump, or the first position after a gap, is taken at once.
        val jump = moved == null || gap > MAX_GLIDE_MS || moved > JUMP_M
        place(at, glide = !jump)
        if (jump) { lastFrame = null; applyView("jump") }
    }

    /** Where the car is drawn while we take it along ourselves, and the next step of that; [place]. */
    private var drawn: Location? = null
    private var nextStep: Runnable? = null

    private fun stopSteps() { nextStep?.let(main::removeCallbacks); nextStep = null }

    /**
     * Hands [p] to the marker and the camera. Mapbox glides with Android's animators, which end at once when animations are
     * off on the phone, so then the car is taken along the same way in steps of ours (DESIGN.md §19.5).
     */
    private fun place(p: CarPosition, glide: Boolean) {
        stopSteps()
        if (mapView == null) return
        val animated = ValueAnimator.areAnimatorsEnabled()
        eventLog.onChange("map.animations", animated, EventLog.Channel.NAV, "Map") { "animations ${if (animated) "on" else "off"}" }
        val from = drawn
        if (glide && !animated && !previewShowing && from != null) step(p, listOf(from) + onRoad(p).ifEmpty { listOf(p.at) }, SystemClock.uptimeMillis()) else put(p, glide)
    }

    /** One step along [way] to [p], [STEPS_MS] long in all from [startMs], and the next one asked for; the last is [p] itself. */
    private fun step(p: CarPosition, way: List<Location>, startMs: Long) {
        val part = (SystemClock.uptimeMillis() - startMs).toDouble() / STEPS_MS
        if (part >= 1) { put(p, glide = false); return }
        val along = part * (way.size - 1)
        val a = way[along.toInt()]; val b = way[along.toInt() + 1]; val f = along - along.toInt()
        val bearing = a.bearing?.let { from -> b.bearing?.let { Geo.turnedDeg(from, it, f) } } ?: b.bearing ?: p.at.bearing
        val at = p.at.toBuilder().latitude(a.latitude + (b.latitude - a.latitude) * f).longitude(a.longitude + (b.longitude - a.longitude) * f).bearing(bearing).build()
        put(CarPosition(at, p.match), glide = false)
        nextStep = Runnable { nextStep = null; step(p, way, startMs) }.also { main.postDelayed(it, (1_000 / MAP_FPS).toLong()) }
    }

    /** Mapbox's points along the road to [p], the last being [p]; none when its place isn't Mapbox's own. */
    private fun onRoad(p: CarPosition): List<Location> = if (p.at === p.match.enhancedLocation) p.match.keyPoints else emptyList()

    /** Draws the car at [p], by Mapbox's glide or at once. */
    private fun put(p: CarPosition, glide: Boolean) {
        drawn = p.at
        if (arrowShown != (p.at.bearing != null)) showPuck(arrow = p.at.bearing != null)
        if (glide) puck.changePosition(p.at, onRoad(p)) else {
            val atOnce: ValueAnimator.() -> Unit = { duration = 0 }
            puck.changePosition(p.at, emptyList(), atOnce, atOnce)
        }
        viewport?.let { it.onLocationChanged(p.at); it.evaluate() }
    }

    private fun glide(ms: Long) = MapAnimationOptions.mapAnimationOptions { duration(ms); interpolator(LinearInterpolator()) }

    /** The routes to draw, the chosen one first ([RouteLine]); on the preview the camera shows all of the chosen one. Main thread. */
    fun showRoutes(now: List<NavigationRoute>) {
        val chosen = now.firstOrNull()
        val changed = chosen?.id != routes.firstOrNull()?.id
        routes = now
        routeLine?.show(now)
        viewport?.let { if (chosen == null) it.clearRouteData() else it.onRouteChanged(chosen); it.evaluate() }
        if (changed && previewShowing) applyView("route")
    }
    private var routes: List<NavigationRoute> = emptyList()

    /** The car moved along the guided route: its line and turn arrow. Not on a preview, which draws other routes. Main thread. */
    fun onProgress(p: RouteProgress) {
        progress = p
        if (previewShowing) return
        panels?.onProgress(p)
        routeLine?.onProgress(p)
        viewport?.let { it.onRouteProgressChanged(p); it.evaluate() }
    }

    /** The part of the map the host's card leaves free, for the routes on the preview. */
    private fun freeArea(): EdgeInsets? {
        val (w, h) = surfaceSize ?: return null
        val v = visibleArea ?: stableArea ?: Rect(0, 0, w, h)
        val edge = OVERVIEW_EDGE_DP * density.toDouble()
        // Clear of the buttons on the right and the row along the bottom.
        val u = density * overlayScale.toDouble()
        return EdgeInsets(v.top + edge, maxOf(v.left, mapSpan(w).left) + edge, h - v.bottom + edge + BOTTOM_CLEAR_DP * u, w - v.right + edge + COLUMN_CLEAR_DP * u)
    }

    /**
     * The hard check of rule 13 (DESIGN.md §8 "The car centres itself" 4): the point the camera follows must be drawn in
     * the middle of the map. Off it for a few fixes running, the frame is set again.
     */
    private fun checkCentred(now: Long) {
        if (!following || previewShowing) return
        val m = mapView?.mapboxMap ?: return
        val pad = carPlace()?.padding() ?: return
        val x = runCatching { m.pixelForCoordinate(m.cameraState.center).x.toFloat() }.getOrNull() ?: return
        val centred = CarCentreCheck.centred(x, pad.left, pad.right, surfaceWidth)
        eventLog.onChange("map.centre", centred, EventLog.Channel.NAV, "Map") {
            if (centred) "centre ok x=${x.toInt()} pad=${pad.left},${pad.right}"
            else "centre off by ${CarCentreCheck.offCentrePx(x, pad.left, pad.right, surfaceWidth).toInt()} px x=${x.toInt()} pad=${pad.left},${pad.right}"
        }
        if (centreGuard.check(centred, now)) { log("centre again"); lastFrame = null; applyView("centre") }
    }

    /**
     * The one place the camera is told what to do (DESIGN.md §8 "One view for both map types", §19.5a): the overlays,
     * then the car's place and zoom while following, or the whole route on the preview. Sent only when it changed (no
     * shake). A frame set anew ([lastFrame] cleared) is taken quickly, the rest glides.
     */
    private fun applyView(reason: String) {
        if (Looper.myLooper() != Looper.getMainLooper()) { main.post { applyView(reason) }; return }
        layoutOverlays()
        showPanels()
        showRoad()
        val cam = camera ?: return
        val view = viewport ?: return
        val quick = NavigationCameraTransitionOptions.Builder().maxDuration(FRAME_MS).build()
        if (previewShowing) {
            val chosen = routes.firstOrNull() ?: return
            val key = "overview $visibleArea ${chosen.id}"
            if (key == lastFrame) return
            view.overviewPadding = freeArea() ?: return
            view.evaluate()
            cam.requestNavigationCameraToOverview(quick)
            lastFrame = key
            log("view $reason overview")
            return
        }
        val at = car?.at
        if (!following) return
        if (at == null) { showUk(); return }
        val pad = carPlace()?.padding() ?: return
        val key = "$pad@$followZoom"
        if (key == lastFrame) return
        val padding = EdgeInsets(pad.top.toDouble(), pad.left.toDouble(), pad.bottom.toDouble(), pad.right.toDouble())
        val zoom = (followZoom - ZOOM_OFFSET).toDouble()
        view.followingPadding = padding
        view.followingZoomPropertyOverride(zoom)
        view.evaluate()
        // A new map faces north and a jump is taken at once, so the car's place and its live or last direction are set outright
        // (§19.5). From our own position: a new map's viewport data has no bearing for its first 50 ms or so, and Mapbox would
        // then swing round from north for 3 s.
        if (reason == "ready" || reason == "jump") mapView?.mapboxMap?.setCamera(
            CameraOptions.Builder().center(Point.fromLngLat(at.longitude, at.latitude)).bearing(at.bearing).pitch(PITCH).zoom(zoom).padding(padding).build(),
        )
        cam.requestNavigationCameraToFollowing(quick)
        lastFrame = key
        log("view $reason padding=$key")
    }

    /** What [applyView] last set, so it logs only on a change. */
    private var lastFrame: String? = null
    /** What [layoutOverlays] last laid out. */
    private var lastOverlayKey: String? = null

    /**
     * How far the alert banner and the speed panel stand above the bottom of the [h]-pixel surface (DESIGN.md §12.1):
     * on the visible area's bottom, where the host's own bar and cards end; at least [EDGE_DP] when it reports none. The
     * host's button at the bottom right is not kept clear of here: the row ends beside it (owner, 2026-12-31; §8).
     */
    private fun overlayBottom(w: Int, h: Int): Int {
        val v = visibleArea ?: stableArea ?: return (EDGE_DP * density).toInt()
        val host = hostButton(v, w, h)
        val button = if (host.below && !host.aside) ((if (host.big) HOST_BIG_SPACE_DP else HOST_SPACE_DP) * density).toInt() else 0
        // The host keeps a wider edge under the row than it needs.
        return (h - v.bottom - button - (ROW_SPARE_DP * density).toInt()).coerceAtLeast((EDGE_DP * density).toInt())
    }

    /** Where the host has its one button: [below] at the bottom right, else at the top; [aside] when the area leaves out the map's right for it. */
    private class HostButton(val below: Boolean, val aside: Boolean, val big: Boolean)

    /**
     * At the top right, or at the bottom right of a narrow map (beside another app). The host's visible area [v] leaves it
     * out, a margin clear of it: from the top, from the bottom, or, while a message of the host's shows, from the right.
     */
    private fun hostButton(v: Rect, w: Int, h: Int): HostButton {
        val fromRight = mapSpan(w).right - v.right
        val atTop = v.top >= HOST_LEAST_DP * density
        val aside = !atTop && fromRight >= HOST_ASIDE_DP * density
        val below = !atTop && (aside || h - v.bottom >= HOST_LEAST_DP * density)
        return HostButton(below, aside, big = if (aside) fromRight >= HOST_BIG_ASIDE_DP * density else (if (below) h - v.bottom else v.top) >= HOST_BIG_TOP_DP * density)
    }

    /**
     * Where the car is drawn, with or without a route (DESIGN.md §8 "Where the car sits"): the only code that
     * decides it. Across the map panel, not the visible area, since the host's cards float over the map; down to
     * just above the alert banner (its height and an 8 dp gap), under the action strip (88 dp).
     */
    private fun carPlace(): CarPlace? {
        val (w, h) = surfaceSize ?: return null
        val (left, right) = sideInsets(w)
        // From the visible area's bottom, like the banner itself: the host's bar can be along the bottom of the screen.
        val banner = overlayBottom(w, h) + (CameraAlertView.HEIGHT_DP * density * panelScale * ALERT_SCALE).toInt() + (CAR_GAP_DP * density).toInt()
        return CarPlace.of(w, h, left, right, (ACTION_STRIP_CLEAR_DP * density).toInt(), banner, density)
    }

    /** Until the first position: the whole UK in the visible part of the map, not Mapbox's own 0°, 0° off Africa (§19.5). */
    private fun showUk() {
        val view = mapView ?: return
        val (w, h) = surfaceSize ?: return
        val (left, right) = sideInsets(w)
        val key = "uk $left,$right"
        if (key == lastFrame) return
        // The world is 512 dp wide at zoom 0.
        val world = minOf((w - left - right) / UK_WIDTH, h / UK_HEIGHT) / (512 * view.resources.displayMetrics.density)
        view.mapboxMap.setCamera(
            CameraOptions.Builder().center(UK_CENTRE).zoom(log2(world))
                .padding(EdgeInsets(0.0, left.toDouble(), 0.0, right.toDouble())).build(),
        )
        lastFrame = key
        log("view uk padding=$left,$right")
    }

    /**
     * Places our overlays in the visible area. It doesn't wait for the map: until the host reports
     * a visible area the whole surface is used, so the banner never starts full width over the speed
     * panel after a fresh start.
     *
     * Hard rule 4 lives here and in [MapboxPanels.place]: the buttons down the right; the banner
     * bottom centre (§12.1). Only Stop is on the left.
     */
    private fun layoutOverlays() {
        val (w, h) = surfaceSize ?: return
        // Only when the areas, the surface or the views changed: zoom and recenter come
        // through applyView too and must not re-lay out the overlays for nothing.
        val home = homeShowing
        val map = mapSpan(w)
        val key = "$w×$h $visibleArea $stableArea $map $home ${guiding && !previewShowing} $previewShowing ${System.identityHashCode(panels)}"
        if (key == lastOverlayKey) return
        lastOverlayKey = key
        val views = panels ?: return
        // Everything is placed in the visible area (the stable area, then the whole surface, until the host reports one),
        // 16 px inside its right edge and on its bottom one.
        val v = visibleArea ?: stableArea ?: Rect(0, 0, w, h)
        val bottom = overlayBottom(w, h)
        val carX = carPlace()?.x?.toInt() ?: (w / 2)
        val button = hostButton(v, w, h)
        val isNarrow = map.right - map.left < NARROW_DP * density
        // Wide only once it has stayed so with the map on top: opening and closing a list, the host's panels slide past it.
        if (isNarrow || !home) main.removeCallbacks(goWide)
        if (isNarrow && !narrow) { toNarrow(true); return }
        if (!isNarrow && narrow && home && !main.hasCallbacks(goWide)) main.postDelayed(goWide, WIDE_AFTER_MS)
        val hostRight = if (button.aside) map.right else v.right
        fun dp(small: Int, large: Int) = ((if (button.big) large else small) * density).toInt()
        // On a narrow map ours stand where they like, smaller; else they match the host's one beside them.
        val small = minOf((NARROW_BUTTON_DP * density * panelScale).toInt(), dp(64, 68))
        val host = (if (narrow) small else dp(64, 68)).let { Rect(hostRight - it, dp(12, 16), hostRight, dp(12, 16) + it) }
        val gap = if (narrow) dp(8, 8) else dp(12, 20)
        val buttonsWidth = if (previewShowing) (STRIP_PREVIEW_DP * density).toInt() else (if (button.below || narrow) 2 else 3) * host.width() + (if (button.below || narrow) 1 else 2) * gap + host.top
        views.place(
            map = Rect(map.left, 0, map.right, h), top = (EDGE_DP * density).toInt(), bottom = bottom,
            // Always below the host's buttons: it sometimes reports a visible area that ignores them.
            columnTop = if (narrow) host.top else maxOf(v.top, stableArea?.top ?: 0, host.bottom + host.top),
            stripWidth = buttonsWidth,
            // As small as on a narrow map, so the speed has room under them.
            host = host, columnButton = small, hostGap = gap, beside = !previewShowing, hostBelow = button.below, rowRight = if (button.aside) v.right else if (button.below) hostRight - dp(HOST_BELOW_WIDTH_DP, HOST_BELOW_WIDTH_DP) else map.right, surfaceWidth = w,
        )
        rowStart = if (home) map.left + (EDGE_DP * density).toInt() else v.left + 16
        rowCentre = if (previewShowing) v.centerX() else carX
        rowBottom = bottom
        showAlertRow()
        // Mapbox's logo: the bottom left of the map, over the trip (§19.5; an owner's exception to hard rule 4).
        val left = map.left + (CARD_MARGIN_DP * density).toInt()
        val logoBottom = bottom + if (guiding && !previewShowing) views.rowHeight else 0
        mapView?.let { v ->
            val moved = v.logo.marginLeft != left.toFloat() || v.logo.marginBottom != logoBottom.toFloat()
            v.logo.updateSettings { position = Gravity.BOTTOM or Gravity.START; marginLeft = left.toFloat(); marginBottom = logoBottom.toFloat() }
            // The logo's view takes the new margins without asking for a layout, and would stay where it was (§19.5).
            if (moved) v.requestLayout()
        }
    }

    /**
     * Releases the map and everything on the surface (§8 "Tear-down"): the view's `onStop/
     * onDestroy`, the Presentation, the VirtualDisplay. The overlays go with the Presentation, so
     * their references are dropped; the areas, the panel and the follow zoom are kept for the next
     * [attach] on the same surface. Safe to call more than once.
     */
    fun release() {
        stopSteps()
        drawn = null
        lastOverlayKey = null
        lastFrame = null
        panels = null
        alertBanner = null
        camera?.onDestroy()
        camera = null
        viewport?.onDestroy()
        viewport = null
        routeLine?.close()
        routeLine = null
        zoneLayer = null
        mapView?.let { v -> mapView = null; offline.onMapGone(v.mapboxMap); runCatching { v.onStop(); v.onDestroy() }.onFailure { Log.w(TAG, "map teardown", it) } }
        presentation?.dismiss()
        presentation = null
        display?.release()
        display = null
    }

    private fun log(msg: String) = eventLog.record(EventLog.Channel.NAV, "Map", msg)

    private var mapErrors = 0
    private var mapErrorLoggedMs = 0L

    /** One line a minute at most, with how many: with no signal every missing piece of map is an error, and they pushed the drive out of the log (§19.5c). */
    private fun mapError(what: String) {
        mapErrors++
        val now = android.os.SystemClock.elapsedRealtime()
        if (mapErrorLoggedMs != 0L && now - mapErrorLoggedMs < MAP_ERROR_LOG_MS) return
        log("map errors n=$mapErrors last=$what")
        mapErrors = 0
        mapErrorLoggedMs = now
    }

    companion object {
        private const val TAG = "MapSurface"
        private const val MAP_ERROR_LOG_MS = 60_000L
        /** The open end of the zoom range while panned or on the preview (§8: "3–17.5"). */
        private const val MIN_FOLLOW_ZOOM = 3f
        /** How far around a button a tap still counts for it (owner, 2026-11-01; DESIGN.md §8 "Map buttons"). */
        private const val TAP_SLOP_DP = 16f
        /** How often the map draws (§8 step 3): the lowest rate Android gives; asked for 15 it gives 30. */
        private const val MAP_FPS = 20f
        /** How far the host keeps its cards from the map's edges. */
        private const val CARD_MARGIN_DP = 12
        /** Height kept clear at the top for the host's action strip (its buttons end at 88 px on a 160 dpi DHU). */
        private const val ACTION_STRIP_CLEAR_DP = 88
        /** The closest zoom (owner; DESIGN.md §8 "Zoom cap 17.5"). */
        const val MAX_ZOOM = 17.5f
        /** What the map shows before the first position (owner, 2026-12-30; §19.5): the UK, its size as a share of the world map, with a margin. */
        private val UK_CENTRE: Point = Point.fromLngLat(-3.5, 55.6)
        private const val UK_WIDTH = 0.036
        private const val UK_HEIGHT = 0.066
        /**
         * The host has two sizes of button (measured on Android Auto 18.3): 64 dp with 12 dp round them and between them,
         * and on a big screen 68 dp with 16 dp round them and 20 dp between. Its visible area then starts at 88 or 100 dp.
         */
        private const val HOST_BIG_TOP_DP = 94
        /** At the bottom right it is wider than at the top (measured, 800×480, 2026-12-31). */
        private const val HOST_BELOW_WIDTH_DP = 88
        /** A map narrower than this has no room for the host's button at the top, and our own are this size (§8). */
        private const val NARROW_DP = 600
        private const val NARROW_BUTTON_DP = 52
        /** Taken from under the bottom row and given to its panels (owner, 2026-12-31); the alert is that much higher. */
        private const val ROW_SPARE_DP = 16
        private const val ALERT_SCALE = 1.38f
        private const val WIDE_AFTER_MS = 1_500L
        /** The room each takes at the bottom, with its margins. */
        private const val HOST_SPACE_DP = 88
        private const val HOST_BIG_SPACE_DP = 100
        private const val HOST_LEAST_DP = 80
        /** Left out from the right, a button and its gap are 76 dp, or 88 on a big screen. */
        private const val HOST_ASIDE_DP = 60
        private const val HOST_BIG_ASIDE_DP = 82
        /** The preview has none but the debug build's Simulate. */
        private const val STRIP_PREVIEW_DP = 140
        /** What the preview keeps clear for Mapbox's views: the buttons, the road name. */
        private const val COLUMN_CLEAR_DP = 80
        private const val BOTTOM_CLEAR_DP = 48
        /** The least the banner and the speed panel stay off the screen's bottom edge (§12.1). */
        private const val EDGE_DP = 8
        /** Gap between the alert banner's top and the followed car (owner, 2026-10-23). */
        private const val CAR_GAP_DP = 8
        /** The padded map is never narrower than this, whatever the host reports (§8). */
        private const val MIN_MAP_PX = 200
        /** Mapbox's zoom is one less than the owner's numbers for the same view: its tiles are twice the size (§19.5). */
        const val ZOOM_OFFSET = 1f
        /** The tilt of the follow camera, degrees. */
        private const val PITCH = 45.0
        /** How long a change of zoom, place or view takes. */
        private const val FRAME_MS = 300L
        /** How long our own steps to a position take, as Mapbox's glide does. */
        private const val STEPS_MS = 1_000L
        /** Positions further apart in time than this, or in distance than [JUMP_M], are jumped, not glided. */
        private const val MAX_GLIDE_MS = 3_000L
        private const val JUMP_M = 500.0
        /** Less than this is standing still. */
        private const val STILL_M = 0.3
        private const val STILL_DEG = 0.5
        /** Room round a previewed route. */
        private const val OVERVIEW_EDGE_DP = 32
    }
}
