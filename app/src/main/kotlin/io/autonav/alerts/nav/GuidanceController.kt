// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.nav

import android.app.Application
import android.os.SystemClock
import com.mapbox.api.directions.v5.models.RouteOptions
import com.mapbox.geojson.Point
import com.mapbox.navigation.base.route.NavigationRoute
import com.mapbox.navigation.base.route.NavigationRouterCallback
import com.mapbox.navigation.base.route.RouterFailure
import com.mapbox.navigation.base.trip.model.RouteLegProgress
import com.mapbox.navigation.base.trip.model.RouteProgress
import com.mapbox.navigation.base.utils.DecodeUtils.completeGeometryToPoints
import com.mapbox.navigation.core.MapboxNavigation
import com.mapbox.navigation.core.arrival.ArrivalObserver
import com.mapbox.navigation.core.directions.session.RoutesExtra
import com.mapbox.navigation.core.reroute.RerouteController
import com.mapbox.navigation.core.reroute.RerouteOptionsAdapter
import com.mapbox.navigation.core.reroute.RerouteState
import io.autonav.alerts.App
import io.autonav.alerts.BuildConfig
import io.autonav.alerts.core.alerts.RouteMatcher
import io.autonav.alerts.core.geo.Geo
import io.autonav.alerts.core.geo.LatLngLike
import io.autonav.alerts.core.geo.LatLngPoint
import io.autonav.alerts.core.nav.RoutePolyline
import io.autonav.alerts.diag.EventLog
import io.autonav.alerts.nav.RouteRequest.driver
import io.autonav.alerts.settings.AppSettings
import io.autonav.alerts.util.view
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/** Where to go. [address] is kept with the recent (e.g. a contact's address, DESIGN.md §8.3); [placeId] is the search result's own id. */
data class Destination(val title: String, val lat: Double, val lon: Double, val placeId: String? = null, val address: String? = null) {
    companion object {
        /** The title of a place opened by its position alone, until `PlacesSearch.named` finds a better one (§8.2). */
        const val UNNAMED = "Destination"
    }
}

/** One route on the preview: [short] names it on Go, [label] on its row (DESIGN.md §8.3a). */
data class RouteChoice(val short: String, val route: RouteInfo, val label: String = short) {
    companion object {
        /** The [i]th of the routes as Mapbox gives them: the first is the fastest, the others go by their main road. */
        fun of(i: Int, route: RouteInfo): RouteChoice = when {
            i == 0 -> RouteChoice("Fastest", route, label = route.description?.let { "Fastest via $it" } ?: "Fastest")
            else -> RouteChoice(route.description?.let { "Via $it" } ?: "Alternative $i", route)
        }
    }
}

/**
 * Who ended guidance (DESIGN.md §9.3): every stop is logged with its caller so a route that
 * vanishes on a drive can be traced. `DRIVER`: our Stop X under the turn card, the one cancel on
 * the car screen (§8; owner, 2026-10-27). `HOST`: `onStopNavigation`, the system or another
 * navigation app taking over. `ARRIVED`: the final
 * destination was reached, which ends guidance at once (owner, 2026-10-13). The car session
 * ending keeps guidance running (§9.3; owner, 2026-10-25), so there is no reason for it.
 */
enum class StopReason { DRIVER, HOST, ARRIVED, ACCOUNT_CHANGED }

/**
 * What the screens see of the route (DESIGN.md §8, §9.3), published as one value so a collector never sees a
 * destination without its choices: [destination] being previewed or guided; [choices] the routes the driver can pick;
 * [selected] the one shown and used by Go; [routeNote] what the driver should know about them, if anything;
 * [guiding] from `startGuidance` to `stopGuidance`.
 */
data class RouteView(
    val destination: Destination? = null,
    val choices: List<RouteChoice> = emptyList(),
    val selected: Int = 0,
    val routeNote: String? = null,
    val guiding: Boolean = false,
)

/**
 * Destination, preview, guidance and route geometry on top of Mapbox (DESIGN.md §8, §9.3, §19.6).
 *
 * What it does: asks for the routes to a destination ([setDestination]), lets the preview pick one ([select]), starts
 * guidance with our own spoken directions ([startGuidance], §12.3), stops it with a logged reason ([stopGuidance],
 * §9.3), and serves the route's geometry to the alert engine ([locateCar], [routeMatcher], §11 step 4), the limit
 * lookahead ([routePointsAhead], §8.4a) and the map ([lines]).
 *
 * The previewed routes are only ours until Go hands them to Mapbox, so a preview opened while guiding never touches the
 * guided route, and guidance can only start on a route that was found (§9.3).
 *
 * Lifecycle: a Hilt singleton; guidance outlives the car screen because the host keeps `NavCarAppService` bound while
 * the car is connected (§2 "Process model", §9.3). Threads (§2): the suspend functions and Mapbox's observers run on
 * the main thread; [locateCar] and [routeMatcher] are called by `AlertCoordinator` on the alert collector, which is why
 * the route fields are `@Volatile` and the core [RoutePolyline] is only replaced, never changed, from the main thread.
 */
@Singleton
class GuidanceController @Inject constructor(
    private val app: Application,
    private val mapbox: MapboxNav,
    private val location: AdaptiveLocationSource,
    private val settings: io.autonav.alerts.settings.SettingsStore,
    private val eventLog: EventLog,
    private val directions: DirectionsSpeaker,
    private val tts: io.autonav.alerts.alerts.NavTts,
) {
    private val _route = MutableStateFlow(RouteView())
    /** The route as the screens see it (DESIGN.md §8, §8.3a); the flows below are views of its fields. */
    val route: StateFlow<RouteView> = _route
    /** The destination being previewed or guided; null after a stop or an abandoned preview. */
    val destination: StateFlow<Destination?> = route.view { it.destination }
    /** The routes the driver can pick in the preview; empty before one is found. */
    val choices: StateFlow<List<RouteChoice>> = route.view { it.choices }
    /** Index into [choices] of the route shown. */
    val selected: StateFlow<Int> = route.view { it.selected }
    /** What the driver should know about the routes, for the preview; null when nothing. */
    val routeNote: StateFlow<String?> = route.view { it.routeNote }
    /** True from [startGuidance] to [stopGuidance]; the screens and the trip publisher collect it. */
    val guiding: StateFlow<Boolean> = route.view { it.guiding }

    private val _lines = MutableStateFlow<List<NavigationRoute>>(emptyList())
    /** The routes to draw, the chosen one first: the preview's while there is one, else the guided one. */
    val lines: StateFlow<List<NavigationRoute>> = _lines

    private val _progress = MutableStateFlow<RouteProgress?>(null)
    /** Where the car is along the guided route, for the map's route line and turn arrow; null when not guiding. */
    val progress: StateFlow<RouteProgress?> = _progress

    private val _simulating = MutableStateFlow(false)
    /** True while a debug Simulate drives the route. */
    val simulating: StateFlow<Boolean> = _simulating

    private val _arrivals = MutableSharedFlow<String>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    /** The destination's title, once per arrival that ended guidance (DESIGN.md §8 "Arrival"). */
    val arrivals: SharedFlow<String> = _arrivals
    private val _routeChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    /** Each reroute while guiding: the low bridges on the new route are checked (DESIGN.md §6.5). */
    val routeChanges: SharedFlow<Unit> = _routeChanges

    /** The previewed routes as Mapbox gave them, in the order of [choices]; empty with no preview. */
    private var preview: List<NavigationRoute> = emptyList()
    /** The guided route, and what the screens showed for it, for Back on a preview opened over it (§8). */
    private var guided: NavigationRoute? = null
    private var guidedView: RouteView? = null

    /** The guided route for the alert engine and the limit lookahead. */
    @Volatile private var guidedPoints: List<LatLngPoint> = emptyList()
    @Volatile private var polyline: RoutePolyline? = null
    /** The navigation the observers were added to (a new account makes a new one). */
    private var listeningTo: MapboxNavigation? = null
    /** The engine's latest heading (DESIGN.md §10.6a), for the start of a route. */
    @Volatile private var lastHeading: Double? = null
    @Volatile private var settingsNow = AppSettings()
    /** No route was found for the vehicle's height, so it is left out until one is (§19.6). */
    private var heightDropped = false
    private var simulation: Job? = null

    init {
        mapbox.onAccountChanged { stopGuidance(StopReason.ACCOUNT_CHANGED) }
        App.appScope.launch { location.fixes.collect { lastHeading = it.heading } }
        App.appScope.launch { settings.settings.collect { settingsNow = it } }
    }

    /** The points of the route drawn: the chosen one on the preview, else the guided one; empty with none. Main thread. */
    fun routePointsNow(): List<LatLngPoint> = _lines.value.firstOrNull()?.points().orEmpty()

    /** The car is more than [CAR_OFF_ROUTE_M] from its route segment, as of the last [locateCar]. */
    @Volatile private var carOffRoute = false

    /**
     * Places the car on the route, once per fix and from the car's own position, before the engine
     * runs (DESIGN.md §11 step 4), so [RoutePolyline.carIndex] follows the car and [routeMatcher]
     * only measures POIs. Called from the alert thread.
     *
     * Parameters: the fix's position in degrees and the engine's heading in degrees true (null with none).
     */
    fun locateCar(lat: Double, lon: Double, headingDeg: Double?) {
        val p = polyline ?: return
        if (!_route.value.guiding) return
        // With the heading: a route that doubles back along this road (a U-turn route from a
        // parked car) must not pin the car to the leg going the other way (bench, 2026-10-13).
        p.locate(lat, lon, headingDeg)
        // Off the route (no reroute yet, or it took a parallel road): the route says
        // nothing about the road the car is on, so the engine falls back to its free-drive corridor
        // (DESIGN.md §11 step 4; bench 2026-10-13: cameras on the driven A61 were 1.2 km from the route).
        val carOff = p.carDistanceM(lat, lon)
        val offRoute = (carOff > CAR_OFF_ROUTE_M).also { carOffRoute = it }
        eventLog.onChange("guidance.carOffRoute", offRoute, EventLog.Channel.NAV, "Guidance") {
            if (offRoute) "carOffRoute d=${carOff.toInt()} m: free-drive matching until the reroute" else "carOnRoute d=${carOff.toInt()} m"
        }
    }

    /**
     * Route geometry for the alert engine's parallel-road check (DESIGN.md §11 step 4): a POI's
     * cross-track distance to the route ahead of the car, never to segments behind. Called by the
     * engine once per POI, after [locateCar] for the fix; null with no route or the car off it.
     */
    val routeMatcher = RouteMatcher { lat, lon ->
        val p = polyline ?: return@RouteMatcher null
        if (!_route.value.guiding || carOffRoute) return@RouteMatcher null
        // Capped at 10 km: a POI far from any route segment only needs to fail the 50 m / 100 m test.
        p.distanceToRouteM(lat, lon).coerceAtMost(10_000.0)
    }

    /**
     * The route from the car onward (first point at the car, then the route from the car's
     * segment), for the limit lookahead (DESIGN.md §8.4a). Empty with no route, no fix, fewer than
     * two points, or when the car is more than 100 m off the route (then it says nothing about the
     * road the car is on). Doesn't move the engine's [RoutePolyline.carIndex].
     */
    fun routePointsAhead(): List<LatLngLike> {
        val p = polyline ?: return emptyList()
        val pts = guidedPoints
        if (pts.size < 2) return emptyList()
        val here = location.lastLocation.value ?: return emptyList()
        val i = p.nearestSegment(here.latitude, here.longitude, p.carIndex).coerceIn(0, pts.size - 2)
        // 100 m, looser than the engine's 50 m off-route rule: the lookahead only needs the road the car is
        // about to be on, and a slightly wide snap is better than no limit change at a junction.
        if (Geo.distanceToSegmentM(here.latitude, here.longitude, pts[i].lat, pts[i].lon, pts[i + 1].lat, pts[i + 1].lon) > 100.0) return emptyList()
        val out = buildList<LatLngLike> {
            var prev: LatLngLike = LatLngPoint(here.latitude, here.longitude).also(::add)
            var m = 0.0
            for (q in pts.subList(i + 1, pts.size)) {
                add(q)
                m += Geo.distanceM(prev.lat, prev.lon, q.lat, q.lon)
                prev = q
                if (m >= AHEAD_M || size > AHEAD_POINTS) break
            }
        }
        return if (out.size >= 2) out else emptyList()
    }

    /**
     * Asks for the routes to [dest] (DESIGN.md §19.6), up to [MAX_CHOICES], for the preview. Null on success, or why
     * not, worded for the driver: the car screen shows it as it is. Main thread.
     */
    suspend fun setDestination(dest: Destination): String? {
        val nav = mapbox.ensure() ?: return "Navigation isn't available (log in to Mapbox in the phone app's Settings)"
        listen(nav)
        dropPreview()
        val here = location.lastLocation.value ?: lastKnown() ?: return "Waiting for a GPS position"
        val s = settings.current()
        val height = heightCm(s)
        log("setDestination ev=- choices=${s.routeChoices.sorted().joinToString("+") { it.param }} height=${height ?: "-"} hdg=${lastHeading?.toInt() ?: "-"}")
        val from = Point.fromLngLat(here.longitude, here.latitude)
        val options = RouteRequest.options(from, lastHeading, Point.fromLngLat(dest.lon, dest.lat), s.routeChoices, height, java.util.Locale.getDefault().language)
        val (answer, note) = withHeight(height) { h -> ask(nav, options.driver(s.routeChoices, h), if (h == height) "preview" else "preview, no height") }
        return when (answer) {
            is Answer.None -> if (answer.offline) "No connection to Mapbox for a route" else "Couldn't find a route there"
            is Answer.Routes -> {
                preview = answer.routes.take(MAX_CHOICES)
                val used = preview.firstOrNull()?.let { RouteRequest.notAvoided(it.directionsRoute) }.orEmpty()
                if (used.isNotEmpty()) log("routes not avoided: $used")
                _route.update {
                    it.copy(destination = dest, selected = 0, routeNote = note ?: "Can't avoid everything you chose".takeIf { used.isNotEmpty() }, choices = preview.mapIndexed { i, r -> RouteChoice.of(i, RouteInfo.of(r.directionsRoute, live = r.origin != com.mapbox.navigation.base.route.RouterOrigin.OFFLINE)) })
                }
                publishLines()
                null
            }
        }
    }

    /** The vehicle's height with its safety height, or null with none set (§6.5). */
    private fun heightCm(s: AppSettings): Int? = s.vehicleHeightCm.takeIf { it > 0 }?.let { it + s.bridgeMarginCm }

    internal sealed class Answer {
        class Routes(val routes: List<NavigationRoute>) : Answer()
        class None(val offline: Boolean) : Answer()
    }

    /** One route request, logged with its time and what came back (§15.5). Cancelled with the preview's own scope. */
    private suspend fun ask(nav: MapboxNavigation, options: RouteOptions, why: String): Answer {
        val t0 = SystemClock.elapsedRealtime()
        return suspendCancellableCoroutine { cont ->
            val id = nav.requestRoutes(options, object : NavigationRouterCallback {
                fun done(a: Answer, what: String) {
                    log("routes $what ms=${SystemClock.elapsedRealtime() - t0} ($why)")
                    if (cont.isActive) cont.resume(a)
                }
                override fun onRoutesReady(routes: List<NavigationRoute>, routerOrigin: String) =
                    done(if (routes.isEmpty()) Answer.None(offline = false) else Answer.Routes(routes), "n=${routes.size} from=$routerOrigin")
                override fun onFailure(reasons: List<RouterFailure>, routeOptions: RouteOptions) =
                    done(Answer.None(offline = reasons.all { it.type == com.mapbox.navigation.base.route.RouterFailureType.NETWORK_ERROR }), "failed=${reasons.joinToString { it.type }}")
                override fun onCanceled(routeOptions: RouteOptions, routerOrigin: String) = done(Answer.None(offline = false), "cancelled")
            })
            cont.invokeOnCancellation { nav.cancelRouteRequest(id) }
        }
    }

    /** The phone's last known position, for right after a restart before any new fix. */
    @android.annotation.SuppressLint("MissingPermission")
    private fun lastKnown(): android.location.Location? = runCatching {
        val lm = app.getSystemService(android.location.LocationManager::class.java)
        lm.getProviders(true).mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }
    }.getOrNull()

    /** The driver picked a route in the preview: it is shown first on the map, and Go uses it. False when there is no such route. */
    fun select(index: Int): Boolean {
        if (index !in preview.indices) return false
        _route.update { it.copy(selected = index) }
        publishLines()
        return true
    }

    /**
     * Starts guidance along the previewed route. False, and nothing starts, with none (DESIGN.md §9.3, "Guidance starts
     * only on a route" that was found).
     *
     * [simulate] is honoured in debug builds only (TESTING.md). Main thread.
     */
    fun startGuidance(simulate: Boolean = false): Boolean {
        val nav = listeningTo
        val chosen = preview.getOrNull(_route.value.selected)
        if (nav == null || chosen == null) { log("start skipped: no route simulate=$simulate"); return false }
        log("start simulate=$simulate")
        stopSimulation()
        guided = chosen
        preview = emptyList()
        heightDropped = false
        NavFeed.navInfo.value = null
        _route.update { it.copy(guiding = true) }
        guidedView = _route.value
        useGuided(chosen)
        publishLines()
        mapbox.guiding(true)
        nav.setNavigationRoutes(listOf(chosen)) { r -> r.error?.let { log("setNavigationRoutes failed: ${it.message}") } }
        directions.stop("newRoute")
        if (tts.healthy.value) directions.start() else log("Directions off reason=ttsUnhealthy")
        if (simulate && BuildConfig.DEBUG) startSimulation(chosen)
        return true
    }

    /** Debug Simulate speed multiplier (1 = real time), from the `simulationSpeed` setting, kept current by `AlertCoordinator`. */
    @Volatile var simulationSpeed = 1f

    private fun startSimulation(r: NavigationRoute) {
        location.setSimulated(true)
        _simulating.value = true
        val d = r.directionsRoute
        val mps = d.distance() / d.duration().coerceAtLeast(1.0) * simulationSpeed
        simulation = App.appScope.launch { RouteSimulator.drive(r.points(), mps, location::inject) }
    }

    private fun stopSimulation() {
        if (!_simulating.value) return
        simulation?.cancel()
        simulation = null
        location.setSimulated(false)
        _simulating.value = false
    }

    /**
     * The only way guidance ends (DESIGN.md §9.3): logged with its caller, and nothing survives for the next route.
     * Any thread.
     */
    fun stopGuidance(reason: StopReason) {
        log("stop caller=$reason guiding=${_route.value.guiding}")
        stopSimulation()
        directions.stop(reason.name)
        polyline = null
        guidedPoints = emptyList()
        carOffRoute = false
        _route.value = RouteView()
        _progress.value = null
        NavFeed.navInfo.value = null
        onMain {
            preview = emptyList()
            guided = null
            guidedView = null
            publishLines()
            listeningTo?.takeUnless { it.isDestroyed }?.setNavigationRoutes(emptyList())
            mapbox.guiding(false)
            // The phone's GPS was kept on for the route after the car screen closed (§19.6).
            if (!carOpen) location.stop()
        }
    }

    @Volatile private var carOpen = false

    /** The car session opened or closed (from `NavSession`, after the alerts stopped): guidance goes on without it (§9.3), so the GPS must too. */
    fun carSession(open: Boolean) {
        carOpen = open
        mapbox.carSession(open)
        if (!open && guiding.value) location.start()
    }

    /** Back on the route preview (DESIGN.md §8): its routes go. While guiding, the guided route was never touched and shows again. */
    fun abandonPreview() {
        log("preview abandoned guiding=${guiding.value}")
        dropPreview()
    }

    private fun dropPreview() {
        preview = emptyList()
        _route.value = guidedView ?: RouteView()
        publishLines()
    }

    /** [lines] from the preview, the selected route first, else from the guided route. */
    private fun publishLines() {
        val chosen = preview.getOrNull(_route.value.selected)
        _lines.value = if (chosen != null) listOf(chosen) + (preview - chosen) else listOfNotNull(guided)
    }

    private fun NavigationRoute.points(): List<LatLngPoint> =
        directionsRoute.completeGeometryToPoints().map { LatLngPoint(it.latitude(), it.longitude()) }

    /** The route the engine measures against (never changed in place). */
    private fun useGuided(r: NavigationRoute) {
        guidedPoints = r.points()
        polyline = guidedPoints.takeIf { it.size >= 2 }?.let(::RoutePolyline)
    }

    /** Mapbox's progress, route, reroute and arrival, once per [MapboxNavigation]. */
    private fun listen(nav: MapboxNavigation) {
        if (listeningTo === nav) return
        listeningTo = nav
        // The driver can't pick one while driving, so they aren't asked for.
        nav.setContinuousAlternativesEnabled(false)
        nav.registerRouteProgressObserver { p -> if (guiding.value) { _progress.value = p; NavFeed.navInfo.value = MapboxTurns.navInfo(p) } }
        nav.registerRoutesObserver { result ->
            val now = result.navigationRoutes.firstOrNull()
            if (!guiding.value || now == null) return@registerRoutesObserver
            // Fresh traffic on the same road is only redrawn.
            if (now.id != guided?.id) log("route changed reason=${result.reason}")
            guided = now
            useGuided(now)
            publishLines()
            if (result.reason == RoutesExtra.ROUTES_UPDATE_REASON_REROUTE) {
                heightDropped = false
                _routeChanges.tryEmit(Unit)
            }
        }
        // A reroute starts from the first request; the driver's choices are put on as they are now.
        nav.setRerouteOptionsAdapter(object : RerouteOptionsAdapter {
            override fun onRouteOptions(routeOptions: RouteOptions) = routeOptions.driver(settingsNow.routeChoices, heightCm(settingsNow).takeUnless { heightDropped })
        })
        nav.getRerouteController()?.registerRerouteStateObserver(object : RerouteController.RerouteStateObserver {
            override fun onRerouteStateChanged(rerouteState: RerouteState) = onReroute(nav, rerouteState)
        })
        nav.registerArrivalObserver(object : ArrivalObserver {
            override fun onWaypointArrival(routeProgress: RouteProgress) = Unit
            override fun onNextRouteLegStart(routeLegProgress: RouteLegProgress) = Unit
            override fun onFinalDestinationArrival(routeProgress: RouteProgress) = arrived()
        })
    }

    private fun onReroute(nav: MapboxNavigation, state: RerouteState) {
        if (!guiding.value) return
        when (state) {
            is RerouteState.FetchingRoute -> {
                log("rerouting height=${heightCm(settingsNow).takeUnless { heightDropped } ?: "-"}")
                NavFeed.navInfo.update { it?.copy(navState = NavState.REROUTING) }
            }
            is RerouteState.Failed -> {
                val offline = state.reasons.orEmpty().let { r -> r.isNotEmpty() && r.all { it.type == com.mapbox.navigation.base.route.RouterFailureType.NETWORK_ERROR } }
                log("reroute failed offline=$offline")
                // Never left with nothing because of the height (§19.6): once more without it.
                if (!offline && !heightDropped && heightCm(settingsNow) != null) {
                    heightDropped = true
                    nav.getRerouteController()?.reroute { routes, _ -> nav.setNavigationRoutes(routes) }
                }
            }
            else -> Unit
        }
    }

    /** Arrival ends guidance at once (owner, 2026-10-13): the session says so with a toast. */
    private fun arrived() {
        val title = guidedView?.destination?.title.orEmpty()
        if (!guiding.value) { log("arrived ignored (not guiding)"); return }
        log("arrived")
        directions.arrived()
        stopGuidance(StopReason.ARRIVED)
        _arrivals.tryEmit(title)
    }

    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private fun onMain(block: () -> Unit) { if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) block() else main.post(block) }

    /** A `Guidance …` line in debug-nav (§15.5). */
    private fun log(msg: String) = eventLog.record(EventLog.Channel.NAV, "Guidance", msg)

    companion object {
        /**
         * Routes for [height], and never nothing because of it (§19.6): when no road is high enough, [ask] once more without
         * it, with a note for the driver. Not when Mapbox can't be reached: that says nothing about the bridges.
         */
        internal suspend fun withHeight(height: Int?, ask: suspend (Int?) -> Answer): Pair<Answer, String?> {
            val first = ask(height)
            if (height == null || first !is Answer.None || first.offline) return first to null
            val second = ask(null)
            return second to if (second is Answer.Routes) "No route found that avoids low bridges" else null
        }

        /** The car further than this from its own route segment is off the route (§11 step 4). */
        private const val CAR_OFF_ROUTE_M = 50.0
        /** Rows in the route preview: Android Auto shows three routes on most hosts (§8.3a). */
        private const val MAX_CHOICES = 3
        /** How much route [routePointsAhead] returns: enough for the 600 m limit lookahead. */
        private const val AHEAD_M = 1_500.0
        /** A cap on the points [routePointsAhead] returns, so a dense polyline doesn't make the lookahead slow. */
        private const val AHEAD_POINTS = 200
    }
}
