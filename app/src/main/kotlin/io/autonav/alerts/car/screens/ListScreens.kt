// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.car.screens

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.CarToast
import androidx.car.app.model.ItemList
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.CarIcon
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.model.Toggle
import androidx.car.app.versioning.CarAppApiLevels
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import io.autonav.alerts.R
import io.autonav.alerts.alerts.NavTts
import io.autonav.alerts.car.CarScreenHost
import io.autonav.alerts.car.screens.CarUi.toDestination
import io.autonav.alerts.core.alerts.SpeechScheduler
import io.autonav.alerts.core.alerts.Verdict
import io.autonav.alerts.data.PlaceEntity
import io.autonav.alerts.data.PlaceKind
import io.autonav.alerts.data.PoiSetEntity
import io.autonav.alerts.data.shownIn
import io.autonav.alerts.data.PoiSourceType
import io.autonav.alerts.settings.AppSettings
import io.autonav.alerts.settings.DEFAULT_ZOOM
import io.autonav.alerts.settings.Vehicles
import io.autonav.alerts.nav.RouteOption
import io.autonav.alerts.nav.routeChoices
import io.autonav.alerts.nav.withRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * More: POI layers, mute, route options, Alerts and GPS (DESIGN.md §8). **Never more than five rows**:
 * with six the host slides the whole list on every live change, with five it only fades the change
 * (owner, bench, 2026-10-27 and 2026-12-24); Recents are in Search. The GPS
 * and Alerts rows are live: a once-a-second ticker checks their text while the screen is visible and
 * re-sends the template **only when a line has changed** (the row titles don't change, so each
 * refresh is a host "refresh", not a new template). Re-sending an identical template made the host
 * animate every row below the first change point once a second, a visible "shake" on a parked car
 * (owner, bench, 2026-10-13).
 *
 * Pushed from Home's strip; a `ListTemplate`, so the map stays behind. Main thread throughout
 * (`lifecycleScope`). Hard rule 3 (no shake) is the whole point of the ticker's compare-first
 * design; the mute row here is the one Mute on the car screen (the banner has no buttons, §12.1,
 * hard rule 2).
 */
class MoreScreen(carContext: CarContext, private val session: CarScreenHost) : Screen(carContext) {
    private var mutedUntil = 0L
    private var vehicles = Vehicles()
    /** The live lines as last sent, compared by the ticker before any re-send. */
    private var liveKey: List<String> = emptyList()
    private var ticker: Job? = null

    init {
        // Follows the settings, so a change made elsewhere (the phone) shows here,
        // and only a change re-sends the template (no shake, DESIGN.md §8).
        session.deps.settings().settings.onEach { s ->
            // Mute is not here where the map has its own button for it.
            val changed = !CarUi.surfaceTakesTaps(carContext) && s.mutedUntilMs != mutedUntil
            mutedUntil = s.mutedUntilMs
            val zoomChanged = s.vehicles.zooms != vehicles.zooms && CarUi.surfaceTakesTaps(carContext)
            vehicles = s.vehicles
            if (!changed && !zoomChanged) return@onEach
            invalidate()
        }.launchIn(lifecycleScope)
        // The ticker runs only while the screen is showing (STARTED), and compares before it re-sends.
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                ticker?.cancel()
                ticker = lifecycleScope.launch {
                    while (isActive) {
                        delay(1_000)
                        if (liveTexts() != liveKey) invalidate()
                    }
                }
            }

            override fun onStop(owner: LifecycleOwner) {
                ticker?.cancel()
                ticker = null
            }
        })
    }

    /** The lines that can change while the screen is open: mute state, the Alerts row, the GPS row. */
    private fun liveTexts(): List<String> {
        val muted = !CarUi.surfaceTakesTaps(carContext) && mutedUntil > System.currentTimeMillis()
        val stats = session.deps.location().stats.value
        val alerts = session.deps.alerts()
        // Speeds in the display units, like the speed panel (DESIGN.md §8.4).
        fun speed(mph: Double) = if (session.imperial) "%.0f mph".format(mph) else "%.0f km/h".format(mph * io.autonav.alerts.core.geo.Geo.KMH_PER_MPH)
        val aheadCount = alerts.verdicts.value.count { it.value == Verdict.AHEAD_OK }
        val awayCount = alerts.facingAway.value.size
        return listOf(
            if (muted) "Unmute alerts" else "Mute alerts for 30 min",
            "Ahead $aheadCount · facing away $awayCount",
            "Last: ${alerts.trace.lastStage ?: "no stage yet"} · ${alerts.trace.lastSuppress ?: "no suppress yet"}",
            "Requested ${stats.requestedHz} Hz · actual ${"%.1f".format(stats.actualHz)} Hz · " +
                "heading ${stats.headingDeg?.let { "%.0f°".format(it) } ?: "–"} (${stats.headingSrc.ifEmpty { "none" }}" +
                "${stats.headingAccDeg?.let { " ±%.0f°".format(it) } ?: ""})",
            "Engine ${speed(stats.speedMph)} (${stats.speedSrc.ifEmpty { "none" }}) · " +
                "dial ${stats.dialSpeedMph?.let { "${speed(it)} (car)" } ?: "${speed(stats.speedMph)} (${if (stats.speedFromCar) "car" else "phone"})"} · " +
                "location ${if (stats.locationFromCar) "car" else "phone"}" +
                (stats.accuracyM?.let { " ±%.0f m".format(it) } ?: ""),
        )
    }

    /** The zoom on the map now is where this car's map starts from now on (§19.5a); back to the map, which shows it. */
    private fun saveZoom() {
        val zoom = session.surface.shownZoom
        val screen = session.surface.screen ?: return
        lifecycleScope.launch {
            session.deps.settings().update { it.copy(vehicles = it.vehicles.withZoom(screen, zoom)) }
            androidx.car.app.CarToast.makeText(carContext, "Zoom saved for this car", androidx.car.app.CarToast.LENGTH_SHORT).show()
            screenManager.popToRoot()
        }
    }

    /** "17", "17.5". */
    private fun zoomText(z: Double) = if (z % 1.0 == 0.0) "%.0f".format(z) else "%.1f".format(z)

    /** The More list; the live lines sent are remembered in [liveKey] for the ticker's comparison. */
    override fun onGetTemplate(): Template {
        val muted = mutedUntil > System.currentTimeMillis()
        val live = liveTexts().also { liveKey = it }
        val list = ItemList.Builder()
            .addItem(CarUi.parkedRow(carContext, "POI layers", R.drawable.ic_action_layers, "Only while parked") { screenManager.push(PoiLayersScreen(carContext, session)) })
            .apply {
                // The map's own sound button does this job where it takes taps (hard rule 2, §19.5a).
                if (!CarUi.surfaceTakesTaps(carContext)) addItem(CarUi.row(carContext, live[0], if (muted) R.drawable.ic_action_volume_on else R.drawable.ic_action_volume_off) {
                    lifecycleScope.launch {
                        // Mute silences speech only for 30 min; banners and cards still show (§12.3).
                        val until = if (muted) 0L else System.currentTimeMillis() + 30 * 60_000L
                        session.deps.settings().update { it.copy(mutedUntilMs = until) }
                        mutedUntil = until
                        invalidate()
                    }
                })
            }
            .addItem(CarUi.row(carContext, "Route options", R.drawable.ic_action_navigate, "What to avoid") {
                screenManager.push(RouteOptionsScreen(carContext, session))
            })
            .apply {
                // With mute above there is no room for it: from six rows the host slides the list (hard rule 3, §19.5a).
                if (CarUi.surfaceTakesTaps(carContext)) addItem(CarUi.row(carContext, "Save current zoom as default", R.drawable.ic_action_zoom_in, "Now ${zoomText(session.surface.shownZoom)} · default ${zoomText(session.surface.screen?.let(vehicles::zoom) ?: DEFAULT_ZOOM)}") { saveZoom() })
            }
            .addItem(CarUi.row(carContext, "Alerts", R.drawable.ic_action_volume_on, live[1], live[2]) {
                screenManager.push(AlertsRecordsScreen(carContext, session.deps.tts()))
            })
            .addItem(CarUi.row("GPS", live[3], live[4]))
        return CarUi.list(CarUi.header("More"), list.build())
    }
}

/**
 * A list screen whose rows come from one suspending [load] (DESIGN.md §8): the host's own spinner under
 * [title] until [items] are in, then the rows and any [lastRow], with [emptyText] when a loaded list has
 * none. Re-sent once per load (hard rule 3). [reload] runs on every resume when [reloadOnResume] (Recents
 * and Contacts, whose order a Go or a pick changes); the other screens call it when they want it. Main
 * thread (`lifecycleScope`); the repositories do their own I/O.
 */
abstract class LoadingListScreen<T : Any>(carContext: CarContext, reloadOnResume: Boolean = false) : Screen(carContext) {
    /** What the rows are built from; null until the first load has finished. */
    protected var items: T? = null
    protected abstract val title: String
    /** The host's message for an empty list; a screen whose [items] isn't a list never needs one. */
    protected open val emptyText: String? = null

    init {
        if (reloadOnResume) lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) = reload()
        })
    }

    protected abstract suspend fun load(): T
    protected abstract fun ItemList.Builder.addRows(items: T)
    /** What the list can do to itself (Refresh, Clear all), as its last row; null for nothing. */
    protected open fun lastRow(items: T): Row? = null
    /** How many of [addRows]' rows fit when [lastRow] must stay within the host's list limit. */
    protected fun rowsBeforeLast(): Int = (CarUi.listLimit(carContext) - 1).coerceAtLeast(0)

    protected fun reload() {
        lifecycleScope.launch { items = load(); invalidate() }
    }

    /** The rows, or a loading template before the first load. */
    override fun onGetTemplate(): Template {
        val header = CarUi.header(title)
        val t = items ?: return CarUi.loading(header)
        val list = ItemList.Builder()
        val last = lastRow(t)
        // The host shows its empty message only for a list with no rows at all.
        if (t is Collection<*> && t.isEmpty()) emptyText?.let { if (last == null) list.setNoItemsMessage(it) else list.addItem(CarUi.row(it)) }
        list.addRows(t)
        last?.let(list::addItem)
        return CarUi.list(header, list.build())
    }
}

/**
 * What a route avoids and allows (DESIGN.md §19.6 "route options"), a toggle each; used from the next route. Pushed from
 * More, and its last row opens the [second] page: a head unit shows six rows at most while driving. The same settings as
 * the phone's Settings → Routing, so they always agree. Main thread; the settings update suspends on its own
 * dispatcher. Re-sent only after a load or a change (hard rule 3).
 */
class RouteOptionsScreen(carContext: CarContext, private val session: CarScreenHost, private val second: Boolean = false) : LoadingListScreen<AppSettings>(carContext) {
    override val title = if (second) "More route options" else "Route options"

    init {
        reload()
    }

    override suspend fun load(): AppSettings = session.deps.settings().current()

    override fun ItemList.Builder.addRows(items: AppSettings) {
        (if (second) RouteOption.SECOND_PAGE else RouteOption.FIRST_PAGE).forEach { o ->
            addItem(CarUi.row(o.title, o.detail, toggle = Toggle.Builder { on -> update { it.withRoute(o, on) } }.setChecked(o in items.routeChoices).build()))
        }
    }

    override fun lastRow(items: AppSettings): Row? =
        if (second) null else CarUi.row("More route options", "Borders and car-share lanes") { screenManager.push(RouteOptionsScreen(carContext, session, second = true)) }

    // Written to the store first, then read back, so the toggle shows what was actually saved.
    private fun update(change: (AppSettings) -> AppSettings) {
        lifecycleScope.launch {
            session.deps.settings().update(change)
            items = session.deps.settings().current()
            invalidate()
        }
    }
}

/**
 * Show/hide each POI set, and switch its alerts on or off. Each row carries the set's own map icon
 * (its default icon, the one its markers use unless a category overrides it), so the list reads like
 * the map (owner, 2026-10-13).
 *
 * The POI layers screen of DESIGN.md §8 (a `ListTemplate` pushed from More; the map stays
 * behind). The icon bitmaps are rendered on `Dispatchers.IO` (§2), the template on the main
 * thread. A toggle writes the set through `PoiRepository`, which the marker layer and the alert
 * engine both read, so the map follows at the next fix. Re-sent only after the load or a toggle
 * (hard rule 3).
 *
 * Only while parked (owner, 2026-12-26): More opens it through the host's parked-only tap, and it closes
 * itself once the car moves, so it is never there to change at the next red light.
 */
class PoiLayersScreen(carContext: CarContext, private val session: CarScreenHost) : LoadingListScreen<List<PoiSetEntity>>(carContext) {
    override val title = "POI layers"
    override val emptyText = "No POI sets yet. Import or sync on your phone."
    /** One car icon per distinct default icon id, so sets sharing an icon share the bitmap. */
    private var icons: Map<String, CarIcon> = emptyMap()
    private var heightIn = io.autonav.alerts.core.alerts.Units.IMPERIAL

    init {
        reload()
        closeOnMoving(session, "POI layers can only be changed while parked")
    }

    override suspend fun load(): List<PoiSetEntity> {
        // The cameras first, by name; the bridges' many sets last, so they never fill the host's list.
        val s = session.deps.pois().activeSets.first().sortedBy { ORDER.indexOf(it.source).let { i -> if (i < 0) ORDER.size else i } }
        // Bridges' names and signs in the driver's unit (§6.5a); the sets themselves are what the switch saves.
        heightIn = session.deps.settings().current().heightIn
        icons = withContext(Dispatchers.IO) {
            // 48 dp, never under 48 px, so the host's small-image slot doesn't upscale a tiny bitmap.
            val px = (ICON_DP * carContext.resources.displayMetrics.density).toInt().coerceAtLeast(48)
            s.map { it.shownIn(heightIn).defaultIconId }.distinct().associateWith { CarUi.icon(session.deps.icons().bitmap(it, px)) }
        }
        session.deps.eventLog().record(io.autonav.alerts.diag.EventLog.Channel.NAV, "Session", "poiLayers sets=${s.size} listLimit=${CarUi.listLimit(carContext)}")
        return s
    }

    /** One row per set up to the host's list limit, with its icon, counts and the on/off toggle. */
    override fun ItemList.Builder.addRows(items: List<PoiSetEntity>) {
        items.take(shown(items)).forEach { set ->
            val shown = set.shownIn(heightIn)
            addItem(CarUi.row(shown.name, "${set.poiCount} POIs · alerts ${if (set.enabled && set.alertsEnabled) "on" else "off"}", image = icons[shown.defaultIconId],
                toggle = Toggle.Builder { on -> update(set.copy(enabled = on)) }.setChecked(set.enabled).build()))
        }
    }

    /** How many sets fit: all of them, or one row fewer than the host allows, for the row that says so. */
    private fun shown(items: List<PoiSetEntity>) = if (items.size <= CarUi.listLimit(carContext)) items.size else rowsBeforeLast()

    /** Says what the host's list limit left out (never a list that just stops). */
    override fun lastRow(items: List<PoiSetEntity>): Row? =
        (items.size - shown(items)).takeIf { it > 0 }?.let { CarUi.row("$it more in the phone app") }

    // The local copy is patched rather than re-read, so the toggle doesn't snap back before Room has caught up.
    private fun update(set: PoiSetEntity) {
        lifecycleScope.launch {
            session.deps.pois().updateSet(set)
            items = items?.map { if (it.id == set.id) set else it }
            invalidate()
        }
    }

    private companion object {
        const val ICON_DP = 48
        val ORDER = listOf(PoiSourceType.PGW, PoiSourceType.PGW_PENDING, PoiSourceType.CAMERA_FILE, PoiSourceType.REPORT, PoiSourceType.OSM_CAMERA, PoiSourceType.LUFOP_CAMERA, PoiSourceType.FILE, PoiSourceType.OFFICIAL_ZONE, PoiSourceType.LEVEL_CROSSING, PoiSourceType.OFFICIAL_BRIDGE, PoiSourceType.PGW_BRIDGE)
    }
}

/**
 * The speech scheduler's decisions, newest first (DESIGN.md §12.3): what was spoken, replaced,
 * dropped as stale, interrupted, timed out, failed or muted, and how long each waited. A snapshot
 * when opened; Refresh takes a new one.
 *
 * The car side of the 50-entry speech record ring (the phone's Diagnostics shows the same one).
 * Pushed from More's Alerts row; a `ListTemplate`. A snapshot rather than a collector, so the
 * list never changes under the driver's finger and nothing re-sends on its own (hard rule 3).
 * Main thread only.
 */
class AlertsRecordsScreen(carContext: CarContext, private val tts: NavTts) : LoadingListScreen<List<SpeechScheduler.Record>>(carContext) {
    override val title = "Alerts"
    override val emptyText = "No alerts spoken yet"

    init {
        // Taken as the screen is made, so the first template is the list, never a spinner.
        items = tts.records.value
    }

    override suspend fun load(): List<SpeechScheduler.Record> = tts.records.value

    /** The newest records up to the host's list limit: kind, POI, outcome, time, wait and detail. */
    override fun ItemList.Builder.addRows(items: List<SpeechScheduler.Record>) {
        val fmt = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ROOT)
        // Limit changes and directions are their own kinds, never shown as a camera stage (§8.4a, §12.3).
        items.asReversed().take(rowsBeforeLast()).forEach { r ->
            val u = r.utterance
            val title = when (u.kind) {
                io.autonav.alerts.core.alerts.AlertKind.LIMIT_CHANGE -> "Speed limit change ${r.outcome}"
                io.autonav.alerts.core.alerts.AlertKind.GUIDANCE -> "Directions ${r.outcome}"
                else -> "${u.kind} poi ${u.poiId} ${r.outcome}"
            }
            addItem(CarUi.row(title,
                fmt.format(java.util.Date(tts.wallMs(r.atMs))) + " · waited " + (r.waitedMs?.let { "$it ms" } ?: "–") +
                    (r.byKind?.let { " · by $it" } ?: "") + (r.detail?.let { " · $it" } ?: "")))
        }
    }

    override fun lastRow(items: List<SpeechScheduler.Record>): Row = CarUi.row("Refresh") { reload() }
}

/**
 * Recents and favourites, with delete on the car screen (DESIGN.md §8.2); reloaded whenever it comes back on top.
 *
 * Pushed from Search's "All recents"; a `ListTemplate`. From car API 6 a
 * row carries its own delete action and a tap navigates; below that a tap opens
 * [PlaceDetailScreen], which has Navigate and Remove. Favourites can't be removed here (§8.2:
 * Unfavourite or the phone app). Main thread; the place repository does its Room work on its
 * own dispatcher (§2). Re-sent once per load (hard rule 3).
 */
class RecentsScreen(carContext: CarContext, private val session: CarScreenHost) : LoadingListScreen<List<PlaceEntity>>(carContext, reloadOnResume = true) {
    override val title = "Recents"
    override val emptyText = "No recent places"

    // On resume, not create: a Go on the preview adds a recent, and the host's limit shows the newest first.
    override suspend fun load(): List<PlaceEntity> = session.deps.places().recents(50)

    /** The rows: a tap navigates (car API 6, with a delete action on each recent) or opens the place detail. */
    override fun ItemList.Builder.addRows(items: List<PlaceEntity>) {
        // Row.addAction needs car API 6 (§8.2 "Deleting from the car screen").
        val rowActions = carContext.carAppApiLevel >= CarAppApiLevels.LEVEL_6
        items.take(if (items.hasRecent()) rowsBeforeLast() else items.size).forEach { place ->
            val delete = if (rowActions && place.kind == PlaceKind.RECENT) CarUi.action(carContext, R.drawable.ic_action_delete) { delete(place) } else null
            addItem(CarUi.row(place.name, place.address, action = delete) {
                if (rowActions) navigate(place) else screenManager.push(PlaceDetailScreen(carContext, session, place) { reload() })
            })
        }
    }

    /** Clear all recents, when any exists. */
    override fun lastRow(items: List<PlaceEntity>): Row? = if (!items.hasRecent()) null else CarUi.row("Clear all recents") {
        screenManager.push(ConfirmScreen(carContext, "Clear all recents?") {
            lifecycleScope.launch { session.deps.places().clearRecents(); reload() }
        })
    }

    private fun List<PlaceEntity>.hasRecent() = any { it.kind == PlaceKind.RECENT }

    private fun navigate(p: PlaceEntity) {
        screenManager.push(RoutePreviewScreen(carContext, session, p.toDestination()))
    }

    private fun delete(p: PlaceEntity) {
        lifecycleScope.launch {
            session.deps.places().delete(p)
            reload()
            CarToast.makeText(carContext, "Removed ${p.name}", CarToast.LENGTH_SHORT).show()
        }
    }
}

/**
 * Fallback for older car hosts without row actions: Navigate / Favourite / Remove.
 *
 * The place-detail screen of DESIGN.md §8.2 for car API < 6, pushed from [RecentsScreen]. A
 * `MessageTemplate` with the address as its text. [onChanged] tells the recents list to reload
 * after a removal. Main thread; one template, never re-sent.
 */
class PlaceDetailScreen(
    carContext: CarContext,
    private val session: CarScreenHost,
    private val place: PlaceEntity,
    private val onChanged: () -> Unit,
) : Screen(carContext) {
    /** Navigate always; Remove only for a recent (favourites are removed on the phone, §8.2). */
    override fun onGetTemplate(): Template {
        val b = MessageTemplate.Builder(place.address ?: place.name)
            .setHeader(CarUi.header(place.name))
            .addAction(CarUi.textAction("Navigate") {
                screenManager.push(RoutePreviewScreen(carContext, session, place.toDestination()))
            })
        if (place.kind == PlaceKind.RECENT) {
            b.addAction(CarUi.textAction("Remove") {
                lifecycleScope.launch { session.deps.places().delete(place); onChanged(); screenManager.pop() }
            })
        }
        return b.build()
    }
}

/**
 * A Yes / No question on a `MessageTemplate` (DESIGN.md §8.2 "Clear all recents", "with a
 * confirmation step"). Pushed by the caller; pops itself on either answer and runs [onYes] on
 * Yes, on the main thread. A couple of taps, as the design asks; nothing to type.
 */
class ConfirmScreen(carContext: CarContext, private val question: String, private val onYes: () -> Unit) : Screen(carContext) {
    /** The question with Yes and No; the header's Back is a No as well. */
    override fun onGetTemplate(): Template = MessageTemplate.Builder(question)
        .setHeader(CarUi.header("Confirm"))
        .addAction(CarUi.textAction("Yes") { onYes(); screenManager.pop() })
        .addAction(CarUi.textAction("No") { screenManager.pop() })
        .build()
}
