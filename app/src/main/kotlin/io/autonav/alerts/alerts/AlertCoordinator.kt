// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.alerts

import android.os.SystemClock
import android.util.Log
import io.autonav.alerts.core.alerts.AlertEngine
import io.autonav.alerts.core.alerts.AlertEvent
import io.autonav.alerts.core.alerts.AlertCardQueue
import io.autonav.alerts.core.alerts.AlertKind
import io.autonav.alerts.core.alerts.AlertPoi
import io.autonav.alerts.core.alerts.AlertStage
import io.autonav.alerts.core.alerts.AlertTemplateRenderer
import io.autonav.alerts.core.alerts.AlertTraceLog
import io.autonav.alerts.core.alerts.DistanceMode
import io.autonav.alerts.core.alerts.Fix
import io.autonav.alerts.core.alerts.RouteMatcher
import io.autonav.alerts.core.alerts.TemplateValues
import io.autonav.alerts.core.alerts.TraceInfo
import io.autonav.alerts.core.alerts.Units
import io.autonav.alerts.core.alerts.Verdict
import io.autonav.alerts.core.alerts.ZoneWarnings
import io.autonav.alerts.core.geo.Geo
import io.autonav.alerts.core.poi.Grid
import io.autonav.alerts.core.poi.SpeedUnit
import io.autonav.alerts.data.PoiCategoryEntity
import io.autonav.alerts.data.PoiEntity
import io.autonav.alerts.data.PoiRepository
import io.autonav.alerts.data.PoiSetEntity
import io.autonav.alerts.data.shownIn
import io.autonav.alerts.data.PoiSourceType
import io.autonav.alerts.data.toStage
import io.autonav.alerts.diag.EventLog
import io.autonav.alerts.nav.AdaptiveLocationSource
import io.autonav.alerts.nav.GuidanceController
import io.autonav.alerts.settings.AppSettings
import io.autonav.alerts.settings.SettingsStore
import io.autonav.alerts.util.view
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.update
import io.autonav.alerts.core.nav.ZoneOutlines
import io.autonav.alerts.core.geo.LatLngPoint
import io.autonav.alerts.nav.CarDataSource
import io.autonav.alerts.settings.FuelType
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

/**
 * The vehicle: its height in centimetres (null: not set) the safety height added to it, for low bridges (DESIGN.md §6.5), the unit heights are shown in (§6.5a), and
 * whether it is [electric], for the charging zones (§6.6).
 */
data class Vehicle(val heightCm: Int?, val marginCm: Int, val electric: Boolean = false, val heightIn: Units = Units.IMPERIAL)

/**
 * A POI with its set/category resolved, ready for the engine, markers and messages. Built once
 * per cache reload by [AlertCoordinator.resolve], never per fix: [alert] is the engine's view of
 * it (stages already resolved against the lead-time slider, §11.1), [iconId] the marker's icon
 * (§7.1), [alertsOn] whether the set and category have alerts on (§4.2).
 */
data class ResolvedPoi(
    val poi: PoiEntity,
    val set: PoiSetEntity,
    val category: PoiCategoryEntity?,
    val iconId: String,
    val alert: AlertPoi,
    val alertsOn: Boolean,
) {
    /** `{category}` in a template: the category's name, or the set's when the POI has none (§7.2). */
    val categoryName: String get() = category?.name ?: set.name
    // The three stage templates (§7.2): the category's where it has one, else the set's.
    val firstTemplate get() = category?.firstTemplate ?: set.firstTemplate
    val secondTemplate get() = category?.secondTemplate ?: set.secondTemplate
    val passingTemplate get() = category?.passingTemplate ?: set.passingTemplate
}

/**
 * What the car UI shows for an alert (the banner, §12.1; the host `Alert` fallback; the heads-up
 * notification, §12.2; the cluster step, §12.4): one per engine event, [kind] the stage, [display]
 * the short text, [spoken] the words the TTS gets, [distanceM] the distance at the event (metres,
 * 0 for a zone event with none), [timeMs] epoch ms when it was made. The dispatcher passes it on
 * as is; `NavSession` and the banner read it on the main thread.
 */
data class ActiveAlert(
    val poiId: Long,
    val kind: AlertKind,
    val display: String,
    val spoken: String,
    val iconId: String,
    val distanceM: Double,
    /** In the POI's own unit, [speedUnit]; [limitShown] gives it in the display units. */
    val speedLimit: Int?,
    val setId: Long,
    val timeMs: Long,
    val speedUnit: SpeedUnit = SpeedUnit.MPH,
    /** This alert's card, unique per event: ties the card to its words, so the cards follow the voice (§12.1). */
    val cardId: Long = 0,
) {
    /** The limit in the display units (DESIGN.md §8.4 "Units"). */
    fun limitShown(imperial: Boolean): Int? = speedLimit?.let { speedUnit.toDisplay(it, imperial) }
}

/**
 * What the marker layer and the screens read of the engine, published as one value per change
 * (DESIGN.md §8.1, §11 step 10, §15.5): [nearby] the POIs in the cache (for markers; updated when
 * the cell changes or data changes); [facingAway] the POIs on our road that point the other way,
 * never alerted, drawn dimmed; [verdicts] every candidate's verdict from the last fix, the marker
 * layer's one source of truth; [active] the most important alert being shown ([AlertCoordinator.nextActive]), cleared 12 s after its event when
 * nothing new fires (the banner's 8 s plus slack); [lastFix] the last fix the engine ran on, for
 * the session's once-a-second limit lookahead and the snapshot.
 */
data class MarkerState(
    val nearby: List<ResolvedPoi> = emptyList(),
    val facingAway: Set<Long> = emptySet(),
    val verdicts: Map<Long, Verdict> = emptyMap(),
    val active: ActiveAlert? = null,
    val lastFix: Fix? = null,
)

/**
 * Runs the alert engine on every adaptive fix (DESIGN.md §10–12), keeps the 5×5 cell cache, and
 * publishes active alerts for the dispatcher and the per-fix marker redraw. One engine for the
 * whole session: settings change it in place, never recreate it (§11 step 9). Mute only silences
 * speech; the candidates keep their real `soundOn` so the passing card still shows (§12.3).
 *
 * What it does, per fix: reloads the candidates when the car enters a new grid cell (§4.3),
 * places the car on the route (`GuidanceController.locateCar`, §11 step 4), runs the core
 * `AlertEngine` with the right route matcher (the guided route, else Mapbox's road ahead, else the
 * straight corridor), publishes the verdicts for the marker layer (§8.1), feeds the live
 * distances to the speech queue's staleness rule, renders each event's templates (§7.2: only
 * `{category} {speed} {units} {distance} {direction}`) and hands it to [AlertDispatcher].
 *
 * Rules upheld here (AGENTS.md §3.2; DESIGN.md §11, §11.1, §12.3): the three stages come from
 * Alert lead time (the final alert) and the fixed times before it ([resolve], floors as the set has
 * them); the engine's events are never dropped and PASSING is never dropped (every event is
 * dispatched; the dispatcher and NavTts serialise speech, never this class); mute, set mute and
 * a report's quiet spot only clear `speak`, the engine and the cards are unchanged.
 *
 * Lifecycle: a Hilt singleton. `NavSession` calls [start] with `App.appScope` when the car
 * session is created and [stop] when it ends. The fix collector is one coroutine on that scope
 * with `conflate()`, so fixes are handled one at a time and in order (§2 "one thread for the
 * engine"); the engine itself is guarded by [engineLock] because [stop] and a reload touch it
 * from other threads. Room reads in [reload] run on the collector (Dispatchers.Default via the
 * repository's suspend functions). The StateFlows are read on the main thread by the screens.
 */
@Singleton
class AlertCoordinator @Inject constructor(
    private val location: AdaptiveLocationSource,
    private val repo: PoiRepository,
    private val settings: SettingsStore,
    private val guidance: GuidanceController,
    private val dispatcher: AlertDispatcher,
    private val carData: CarDataSource,
    private val eventLog: EventLog,
    private val tts: NavTts,
    private val mapbox: io.autonav.alerts.nav.MapboxNav,
) {
    /** The cache by POI id, for rendering an event and for the trace's names. */
    @Volatile private var byId: Map<Long, ResolvedPoi> = emptyMap()

    /** The trace writes to alert-debug; its PASSED summary needs the set name and the current fix. */
    val trace = AlertTraceLog(
        info = { id -> find(id)?.let { TraceInfo(it.set.name, it.poi.bearing, it.poi.directionType) } },
        fix = { _markers.value.lastFix },
        sink = { tag, msg -> eventLog.record(EventLog.Channel.ALERT, tag, msg) },
    )
    /** The engine's fixed numbers (§11: 45°, 3 km lookahead, 5 km zone gap); `overspeedPct` is updated in place. */
    private val engineConfig = AlertEngine.Config(overspeedPct = io.autonav.alerts.settings.DEFAULT_OVERSPEED)
    private val engine = AlertEngine(engineConfig, trace)
    /** The engine isn't thread-safe: fixes run on the collector, stop() on the caller's thread. */
    private val engineLock = Any()
    /**
     * How far the candidates reach (DESIGN.md §4.3, §11): the engine looks 3 km ahead and a zone
     * looks up to 5 km for its next camera, so the cells loaded must cover the larger of the two.
     */
    private val reachM = maxOf(engineConfig.maxLookaheadM, engineConfig.zoneGapM)
    /** Bumped by every invalidation, so a reload that started before one doesn't undo it. */
    private val cacheGen = java.util.concurrent.atomic.AtomicInteger()
    /** The collector started by [start]; null when stopped. */
    private var job: Job? = null

    /** The grid cell the cache was built around; MIN_VALUE forces a reload on the next fix. */
    @Volatile private var cacheCentre: Long = Long.MIN_VALUE
    /** POIs reported here moments ago (§8.5): kept out of the candidates until the car is [QUIET_UNTIL_M] away. */
    private val quiet: MutableSet<Long> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    /** The charging zones already warned of (§6.6); collector only, and kept over a stop so parking in one stays quiet. */
    private val zoneWarnings = ZoneWarnings()
    @Volatile private var cache: List<ResolvedPoi> = emptyList()
    /** The official charging zones that are on and told to this car (§6.6), with their sets; rebuilt with the cache. */
    @Volatile private var official: List<Pair<PoiSetEntity, ZoneOutlines.Zone>> = emptyList()
    /** The way into each one ahead, by its stand-in's POI id; made afresh on each fix. */
    @Volatile private var waysIn: Map<Long, ResolvedPoi> = emptyMap()
    /** The cache's alerting POIs as the engine takes them, built once per reload, not per fix. */
    @Volatile private var alertable: List<AlertPoi> = emptyList()
    /** The latest settings, kept by the collector so a fix doesn't re-read DataStore on every fix. */
    @Volatile private var latest: AppSettings? = null
    /** The vehicle, for low bridges (§6.5) and charging zones (§6.6); null until the settings are read, then re-read on a change. */
    @Volatile private var vehicle: Vehicle? = null

    private val _markers = MutableStateFlow(MarkerState())
    /** The engine's output for the marker layer and the screens (§8.1); the flows below are views of its fields. */
    val markers: StateFlow<MarkerState> = _markers
    /** POIs in the cache (for markers). Updated when the cell changes or data changes. */
    val nearby: StateFlow<List<ResolvedPoi>> = markers.view { it.nearby }
    /** POIs on our road that point the other way: never alerted, drawn dimmed (DESIGN.md §8.1). */
    val facingAway: StateFlow<Set<Long>> = markers.view { it.facingAway }
    /** Every candidate's verdict from the last fix (§8.1, §11 step 10): the marker layer's one source of truth. */
    val verdicts: StateFlow<Map<Long, Verdict>> = markers.view { it.verdicts }
    /** The alert being shown; cleared 12 s after its event when nothing new fires (the banner's 8 s plus slack). */
    val active: StateFlow<ActiveAlert?> = markers.view { it.active }
    /** The last fix the engine ran on, for the session's once-a-second limit lookahead and the snapshot. */
    val lastFix: StateFlow<Fix?> = markers.view { it.lastFix }

    /** Sets muted from the car alert's action, until the given time. */
    private val setMutes = java.util.concurrent.ConcurrentHashMap<Long, Long>()

    /**
     * Starts the location source and the collectors (repository changes, settings, fixes) on
     * [scope]. Idempotent. `NavSession` passes `App.appScope`; the session's end calls [stop].
     */
    fun start(scope: CoroutineScope) {
        if (job != null) return
        tts.spokenCallback = { poiId, kind, spoken, delayMs, outcome -> trace.onSpoken(poiId, kind, spoken, delayMs, outcome) }
        location.start()
        job = scope.launch {
            launch { repo.changes.collect { invalidateCache() } }
            launch {
                settings.settings.collect {
                    val prev = latest
                    latest = it
                    guidance.simulationSpeed = it.simulationSpeed
                    // The one setting covers car speed and car GPS (§10.6, §10.7).
                    carData.enabled = it.speedSource == io.autonav.alerts.settings.SpeedSource.CAR_WHEN_AVAILABLE
                    if (it.overspeedPct != engine.overspeedPct) {
                        engine.overspeedPct = it.overspeedPct
                        alertsLog("overspeedPct=${"%.3f".format(it.overspeedPct)}")
                    }
                    if (prev == null || prev.finalAlertSeconds != it.finalAlertSeconds) {
                        engine.passingLeadS = it.finalAlertSeconds.toDouble()
                        alertsLog("lead=${it.finalAlertSeconds} s")
                    }
                    val muted = it.muted(System.currentTimeMillis())
                    eventLog.onChange("alerts.mute", muted, EventLog.Channel.ALERT, "Alerts") {
                        "mute global=$muted voiceOn=${it.voiceOn} until=${it.mutedUntilMs}"
                    }
                    // Turning mute (or voice off) on stops what is being said and what waits (§12.3).
                    val wasMuted = prev?.muted(System.currentTimeMillis()) == true
                    if (muted && !wasMuted && prev != null) tts.muteNow()
                }
            }
            launch {
                combine(settings.settings, carData.fuel) { s, car ->
                    Vehicle(s.vehicleHeightCm.takeIf { cm -> cm > 0 }, s.bridgeMarginCm, CarDataSource.fuel(s, car) == FuelType.ELECTRIC, s.heightIn)
                }.distinctUntilChanged().collect { v ->
                    vehicle = v
                    invalidateCache() // low bridges alert or not by the vehicle's height (§6.5), charging zones by its fuel (§6.6)
                    alertsLog("vehicle height=${v.heightCm ?: "-"} cm margin=${v.marginCm} cm electric=${v.electric}")
                }
            }
            // One fix at a time; fixes that arrive meanwhile are dropped except the newest, so a
            // reload (Room queries) is never cancelled half-way by the next fix.
            location.fixes.conflate().collect { fix -> onFix(fix) }
        }
    }

    /**
     * Session end: cancels the collectors, stops the location source, resets the engine's per-POI
     * state and the trace. The cache itself is kept, so the next session starts with markers.
     */
    fun stop() {
        job?.cancel()
        job = null
        location.stop()
        // A fix may still be mid-way through the engine on another thread: reset under the same lock.
        synchronized(engineLock) { engine.reset() }
        trace.reset()
        tts.spokenCallback = null
    }

    /**
     * A report just made here (DESIGN.md §8.5): don't alert on its own marker while we're still
     * at it. It's quiet until we're [QUIET_UNTIL_M] away, so it alerts normally on the next pass.
     */
    fun quietHere(poiId: Long) {
        quiet += poiId
        alertsLog("quiet poi=$poiId")
    }

    /** The car alert's "Mute 30 min" for one set (§12.1 fallback `Alert`): speech only, the cards still show (§12.3). */
    fun muteSet(setId: Long, minutes: Int = 30) {
        setMutes[setId] = System.currentTimeMillis() + minutes * 60_000L
        alertsLog("mute set=$setId minutes=$minutes")
    }

    /** An `Alerts …` line in alert-debug (§15.5). */
    private fun alertsLog(msg: String) = eventLog.record(EventLog.Channel.ALERT, "Alerts", msg)

    /**
     * One fix through the engine (§11), on the collector. Reloads the cache when the cell changed,
     * runs the engine under [engineLock], publishes verdicts and facing-away sets only when they
     * differ (no churn for the marker layer), then renders and dispatches every event, highest
     * priority first, with `speak` from sound-on, global mute and set mute.
     */
    private suspend fun onFix(fix: Fix) {
        _markers.update { it.copy(lastFix = fix) }
        val cell = Grid.cellOf(fix.lat, fix.lon)
        if (cell != cacheCentre) reload(cell, fix.lat)
        val s = latest ?: settings.current().also { latest = it }
        val now = System.currentTimeMillis()
        // Mute (timed) and the Voice switch both silence speech only (§12.3).
        val globallyMuted = s.muted(now)
        quiet.removeAll { id -> byId[id]?.let { Geo.distanceM(fix.lat, fix.lon, it.poi.lat, it.poi.lon) > QUIET_UNTIL_M } == true }
        // Mute never changes the candidates (§12.3): PASSING still fires and the card still shows.
        waysIn = waysIn(fix)
        val candidates = (if (quiet.isEmpty()) alertable else alertable.filter { it.id !in quiet }) + waysIn.values.map { it.alert }
        val (events, verdicts, away) = synchronized(engineLock) {
            guidance.locateCar(fix.lat, fix.lon, fix.heading)
            Triple(
                runCatching { engine.onFix(fix, candidates, matcherFor(fix)) }
                    .onFailure { Log.e(TAG, "engine", it) }.getOrDefault(emptyList()),
                engine.classify(),
                engine.facingAway(),
            )
        }
        // One value for both, and none when neither changed (no churn for the marker layer).
        _markers.update { it.copy(verdicts = verdicts, facingAway = away) }
        // The speech staleness rule needs the live distance to the cameras being alerted on (§12.3).
        for ((id, v) in verdicts) if (v == Verdict.AHEAD_OK) find(id)?.let { r ->
            tts.onDistance(id, Geo.distanceM(fix.lat, fix.lon, r.poi.lat, r.poi.lon))
        }
        zoneWarnings.warned.takeIf { it.isNotEmpty() }?.let { warned ->
            zoneWarnings.onFix(fix.timeMs, official.filter { (set, zone) -> set.id in warned && zone.depthM(LatLngPoint(fix.lat, fix.lon)) >= -ZoneWarnings.NEAR_M }.mapTo(HashSet()) { it.first.id })
        }
        if (events.isEmpty()) {
            _markers.value.active?.let { a -> if (now - a.timeMs > 12_000) _markers.update { it.copy(active = null) } }
            return
        }
        val renderer = AlertTemplateRenderer(s.units)
        // Several events in one fix (a 1st and 2nd crossed together, a zone event with a stage): all are
        // dispatched, PASSING first by priority; nothing is dropped here (§11 step 7).
        // Nearest first within one priority.
        for (e in events.sortedWith(compareByDescending<AlertEvent> { it.priority }.thenBy { it.distanceM })) {
            val r = find(e.poiId)
            if (r?.set?.source == PoiSourceType.OFFICIAL_ZONE && !zoneWarnings.tells(r.set.id, e.kind, fix.timeMs)) continue
            val alert = render(renderer, e, r, fix) ?: continue
            _markers.update { it.copy(active = nextActive(it.active, alert)) }
            Log.i(TAG, "${e.kind} poi=${e.poiId} at ${e.distanceM.toInt()} m, ${(fix.speedMps / Geo.MPS_PER_MPH).toInt()} mph: ${alert.display}")
            val setMuted = r?.let { (setMutes[it.set.id] ?: 0) > now } ?: false
            val speak = (r?.alert?.soundOn ?: true) && !globallyMuted && !setMuted
            dispatcher.dispatch(alert, e, speak = speak)
        }
    }

    private fun find(id: Long): ResolvedPoi? = byId[id] ?: waysIn[id]

    /**
     * Where the road ahead goes into each official charging zone (§6.6), as a POI with no direction for the engine to
     * alert on like any other (hard rule 16). The road is the one the cameras are measured against ([matcherFor]): the
     * route, else Mapbox's road ahead, else straight on. Nothing for a zone the car is already in, or that is too far off.
     */
    private fun waysIn(fix: Fix): Map<Long, ResolvedPoi> {
        val car = LatLngPoint(fix.lat, fix.lon)
        val near = official.filter { (_, zone) -> zone.depthM(car) >= -engineConfig.maxLookaheadM }.ifEmpty { return emptyMap() }
        val heading = fix.heading?.let(Math::toRadians)
        val road = guidance.routeAhead(fix.lat, fix.lon) ?: mapbox.roadAhead?.matcher(fix.lat, fix.lon)?.ahead(fix.lat, fix.lon)
            ?: heading?.let { h ->
                val m = engineConfig.maxLookaheadM
                listOf(car, LatLngPoint(car.lat + m * kotlin.math.cos(h) / Geo.METRES_PER_DEG_LAT, car.lon + m * kotlin.math.sin(h) / Geo.metresPerDegLon(car.lat)))
            } ?: return emptyMap()
        return near.mapNotNull { (set, zone) ->
            val at = zone.wayIn(road) ?: return@mapNotNull null
            resolve(PoiEntity(
                id = officialId(set), setId = set.id, categoryId = null, lat = at.lat, lon = at.lon, name = null, speedLimit = null,
                speedUnit = SpeedUnit.MPH, directionType = io.autonav.alerts.core.poi.DirectionType.ANY, bearing = null, gridCell = 0,
            ), set, null, vehicle)
        }.associateBy { it.poi.id }
    }

    /** The last [ActiveAlert.cardId] given out; collector only. */
    private var lastCardId = 0L

    /**
     * The event's display and spoken text from its stage template (§7.2) and the POI's values; zone
     * events use the fixed zone templates (§11 step 8). Null for kinds the engine never emits. An
     * over-limit stage gets the "you are over the limit" suffix in speech only (§11 step 9).
     */
    private fun render(renderer: AlertTemplateRenderer, e: AlertEvent, r: ResolvedPoi?, fix: Fix): ActiveAlert? {
        val now = System.currentTimeMillis()
        val template = when (e.kind) {
            AlertKind.FIRST -> r?.firstTemplate
            AlertKind.SECOND -> r?.secondTemplate
            AlertKind.PASSING -> r?.passingTemplate
            AlertKind.ZONE_ENTER -> AlertTemplateRenderer.ZONE_ENTER
            AlertKind.ZONE_EXIT -> AlertTemplateRenderer.ZONE_EXIT
            AlertKind.OVERSPEED -> AlertTemplateRenderer.ZONE_OVERSPEED
            AlertKind.LIMIT_CHANGE -> null // never emitted by the engine; spoken by NavSession (§8.4a)
            AlertKind.GUIDANCE -> null // never emitted by the engine; spoken by DirectionsSpeaker (§12.3)
        } ?: return null
        val speedUnit = r?.poi?.speedUnit ?: SpeedUnit.MPH
        val out = alertText(
            renderer, template, r, e.distanceM, r?.let { directionWord(fix, it.poi) },
            overspeed = e.overspeed && e.kind != AlertKind.OVERSPEED,
        )
        return ActiveAlert(
            poiId = e.poiId, kind = e.kind, display = out.display, spoken = out.spoken,
            iconId = r?.iconId ?: io.autonav.alerts.data.IconRepository.CAMERA_AVERAGE,
            distanceM = e.distanceM, speedLimit = r?.poi?.speedLimit, setId = r?.set?.id ?: -1, timeMs = now,
            speedUnit = speedUnit, cardId = ++lastCardId,
        )
    }

    /** Forces a reload on the next fix (data changed, sets toggled, the slider moved). Any thread. */
    private fun invalidateCache() {
        cacheGen.incrementAndGet()
        cacheCentre = Long.MIN_VALUE
    }

    /**
     * Rebuilds the candidates around [cell] (§4.3): every POI in the cells within [reachM], resolved
     * against its set and category and the current lead seconds. On the collector; Room on IO.
     */
    private suspend fun reload(cell: Long, lat: Double) {
        val gen = cacheGen.get()
        val (rows, cols) = Grid.reachCells(lat, reachM)
        val pois = repo.poisInCells(Grid.neighbourhood(cell, rows, cols))
        val sets = repo.sets()
        val cats = repo.categories()
        val veh = vehicle
        val resolved = pois.mapNotNull { p -> resolve(p, sets[p.setId] ?: return@mapNotNull null, p.categoryId?.let { cats[it] }, veh) }
        official = repo.zones(veh?.electric == true)
        cache = resolved
        byId = resolved.associateBy { it.poi.id }
        alertable = resolved.filter { it.alertsOn }.map { it.alert }
        // POIs that left the candidates (sets changed, data replaced) lose their approach state (§11 step 7).
        synchronized(engineLock) { engine.forgetExcept(alertable.map { it.id } + official.map { (set, _) -> officialId(set) }) }
        // Only now: if this is interrupted, or invalidated meanwhile, the next fix reloads again.
        if (cacheGen.get() == gen) cacheCentre = cell
        trace.prune(byId.keys + official.map { (set, _) -> officialId(set) })
        _markers.update { it.copy(nearby = resolved) }
        alertsLog("cache n=${resolved.size} alertable=${alertable.size} cell=$cell")
    }

    /**
     * The engine's state as text (DESIGN.md §15.5): the last fix, the feed stats, the cache, the
     * route state, the mutes, the five nearest POIs with their verdicts, and the TTS queue.
     */
    fun snapshot(): String = buildString {
        val mk = _markers.value
        val fix = mk.lastFix
        val st = location.stats.value
        val now = System.currentTimeMillis()
        if (fix == null) append("fix: none yet\n") else {
            append("fix: lat=${"%.5f".format(fix.lat)} lon=${"%.5f".format(fix.lon)} spd=${"%.1f".format(fix.speedMps)} m/s (${fix.speedSource})")
            append(" hdg=${fix.heading?.roundToInt() ?: "-"}±${fix.headingAccuracyDeg?.roundToInt() ?: "-"} (${fix.headingSource})")
            append(" src=${fix.locationSource} acc=${fix.accuracyM?.roundToInt() ?: "-"} age=${SystemClock.elapsedRealtime() - fix.timeMs} ms\n")
        }
        append("stats: req ${st.requestedHz} Hz act ${"%.1f".format(st.actualHz)} Hz speed ${"%.0f".format(st.speedMph)} mph (${st.speedSrc}, car=${st.speedFromCar})")
        append(" dial=${st.dialSpeedMph?.let { "%.0f".format(it) } ?: "-"} heading ${st.headingSrc} chord=${st.chordM?.roundToInt() ?: "-"} gpsBrg=${st.gpsBrgDeg?.roundToInt() ?: "-"} lastReset=${st.lastReset ?: "-"}\n")
        append("cache: n=${cache.size} alertable=${alertable.size} cell=$cacheCentre lead=${engine.passingLeadS.toInt()} s overspeed=${"%.3f".format(engine.overspeedPct)}\n")
        append("route: guiding=${guidance.guiding.value} destination=${guidance.destination.value?.title ?: "-"} zone=${engine.isInZone}\n")
        val s = latest
        val activeSetMutes = setMutes.filterValues { it > now }.keys
        append("mutes: global=${s?.muted(now) ?: "?"} sets=$activeSetMutes quiet=$quiet\n")
        mk.active?.let { append("active: ${it.kind} poi=${it.poiId} \"${it.display}\" ${now - it.timeMs} ms ago\n") }
        if (fix != null) {
            val verdicts = mk.verdicts
            val nearest = cache.sortedBy { Geo.distanceM(fix.lat, fix.lon, it.poi.lat, it.poi.lon) }.take(5)
            append("nearest:\n")
            for (r in nearest) {
                val d = Geo.distanceM(fix.lat, fix.lon, r.poi.lat, r.poi.lon)
                val toPoi = Geo.bearingDeg(fix.lat, fix.lon, r.poi.lat, r.poi.lon)
                val off = fix.heading?.let { Geo.absAngleDiffDeg(toPoi, it).roundToInt() }
                append("  poi=${r.poi.id} set=\"${r.set.name}\" d=${d.roundToInt()} brgTo=${toPoi.roundToInt()} offAxis=${off ?: "-"}")
                append(" camBrg=${r.poi.bearing?.roundToInt() ?: "-"} dir=${r.poi.directionType} verdict=${verdicts[r.poi.id] ?: if (r.alertsOn) "-" else "alertsOff"}")
                if (r.poi.id in mk.facingAway) append(" dimmed")
                append('\n')
            }
        }
        append(tts.snapshot())
    }

    /**
     * What the engine measures cameras against: the route while the car is on it; otherwise the road
     * ahead as Mapbox expects it (§19.6a), so a camera on another road is not
     * in scope until we turn onto it (owner, 2026-12-30); past
     * that road, or with none under the car, "no route" and the engine's straight corridor (§11 step 4).
     */
    private fun matcherFor(fix: Fix): RouteMatcher {
        val ahead = mapbox.roadAhead?.matcher(fix.lat, fix.lon)
        val from = if (ahead != null) "mapbox" else "none"
        eventLog.onChange("alerts.roadAhead", from, EventLog.Channel.ALERT, "Alerts") { "roadAhead $from" }
        return object : RouteMatcher {
            override fun distanceToRouteM(lat: Double, lon: Double) = guidance.routeMatcher.distanceToRouteM(lat, lon) ?: ahead?.distanceToRouteM(lat, lon)
            override fun alongRoadM(carLat: Double, carLon: Double, lat: Double, lon: Double, withinM: Double) =
                guidance.routeMatcher.alongRoadM(carLat, carLon, lat, lon, withinM) ?: ahead?.alongRoadM(carLat, carLon, lat, lon, withinM)
        }
    }

    companion object {
        private const val TAG = "AlertCoordinator"

        /** The stand-in POI's id for an official zone's [set]: far above any the database gives. */
        internal fun officialId(set: PoiSetEntity) = (1L shl 40) + set.id

        /**
         * The active alert once [new] fires (DESIGN.md §12.1; owner, 2026-12-24: the most important
         * first): another POI's alert takes over only when it is at least as important or [current]'s
         * card time is over. The same POI's newer alert always does, so a zone's end clears its limit (§8.4).
         */
        fun nextActive(current: ActiveAlert?, new: ActiveAlert): ActiveAlert = when {
            current == null || current.poiId == new.poiId -> new
            new.kind.priority >= current.kind.priority -> new
            new.timeMs - current.timeMs >= AlertCardQueue.durationMs(current.kind) -> new
            else -> current
        }

        /** A just-reported POI is quiet until the car is this far from it (DESIGN.md §8.5). */
        private const val QUIET_UNTIL_M = 300.0

        /**
         * A POI's engine view (§4.2 resolution: the category overrides the set for sound, alerts, icon
         * and zone role; the stages are the set's, with the slider's seconds in TIME mode, §11.1). The
         * limit is converted to m/s here once, so the engine never sees units. A low-bridge set (`isBridge`)
         * alerts only when its height, read from its name, is at or below [vehicle]'s height plus its safety
         * height (§6.5, `BridgeHeight`); otherwise it stays on the map without alerting. Pure; JVM-tested.
         */
        fun resolve(p: PoiEntity, set: PoiSetEntity, cat: PoiCategoryEntity?, vehicle: Vehicle? = null): ResolvedPoi {
            val soundOn = cat?.soundEnabled ?: set.soundEnabled
            val bridgeOk = !set.source.isBridge ||
                io.autonav.alerts.core.poi.BridgeHeight.alerts(io.autonav.alerts.core.poi.BridgeHeight.parseCm(set.name), vehicle?.heightCm, vehicle?.marginCm ?: io.autonav.alerts.core.poi.BridgeHeight.DEFAULT_MARGIN_CM)
            val alertsOn = set.enabled && set.alertsEnabled && (cat?.alertsEnabled ?: true) && bridgeOk
            val limitMps = p.speedLimit?.let { if (p.speedUnit == SpeedUnit.KMH) it / 3.6 else it * Geo.MPS_PER_MPH }
            // Seconds-ahead stages are worked backwards from the final alert by fixed times (§11.1); the set's stored seconds are not read.
            val first = set.firstAlert.toStage().timedAs(AlertStage.DEFAULT_FIRST)
            val second = set.secondAlert.toStage().timedAs(AlertStage.DEFAULT_SECOND)
            // Names and signs in the driver's unit (§6.5a); the height above is judged as the source gives it.
            val shown = if (vehicle != null) set.shownIn(vehicle.heightIn) else set
            return ResolvedPoi(
                poi = p, set = shown, category = if (vehicle != null && set.source.isBridge) cat?.copy(name = io.autonav.alerts.core.poi.BridgeHeight.shownIn(cat.name, vehicle.heightIn == Units.METRIC)) else cat,
                iconId = cat?.iconId ?: shown.defaultIconId,
                alert = AlertPoi(
                    id = p.id, lat = p.lat, lon = p.lon, directionType = p.directionType, bearing = p.bearing,
                    speedLimitMps = limitMps, zoneRole = cat?.zoneRole ?: io.autonav.alerts.core.poi.ZoneRole.NONE,
                    first = first, second = second, soundOn = soundOn,
                    sideToleranceM = if (isMobileSite(set, cat)) MOBILE_SIDE_M else null,
                ),
                alertsOn = alertsOn,
            )
        }

        /**
         * The display and spoken text of one alert (§7.2): [template] filled from [r]'s category, set, limit and
         * units at [distanceM] and [direction], with the "you are over the limit" suffix in speech when
         * [overspeed] (§11 step 9). The one place alert text is made: live alerts and the set editor's Test speak
         * (§13 item 7) both call it. Pure.
         */
        fun alertText(
            renderer: AlertTemplateRenderer, template: String, r: ResolvedPoi?, distanceM: Double, direction: String?,
            overspeed: Boolean = false,
        ): io.autonav.alerts.core.alerts.RenderedAlert {
            val values = TemplateValues(
                category = r?.categoryName, setName = r?.set?.name,
                speed = r?.poi?.speedLimit, speedUnit = r?.poi?.speedUnit ?: SpeedUnit.MPH,
                distanceM = distanceM.takeIf { it > 0 }, direction = direction,
            )
            return renderer.render(template, values).let {
                if (overspeed) it.copy(spoken = it.spoken + ", " + AlertTemplateRenderer.OVERSPEED_SUFFIX) else it
            }
        }

        /**
         * Where [kind]'s alert is said for [r] at [speedMps], by the engine's rules (§11.1): the 1st stage's
         * trigger; the 2nd's, at least 100 m inside the 1st and never under [AlertEngine.SECOND_FLOOR_M] (as
         * `AlertEngine.effectiveSecondTrigger`); passing [finalS] ahead, never under 50 yd, the stages counted out from it.
         * Before the ratchet, so it's the distance a steady approach hears. For Test speak (§13 item 7).
         */
        fun stageDistanceM(kind: AlertKind, r: ResolvedPoi, speedMps: Double, finalS: Int = io.autonav.alerts.settings.DEFAULT_FINAL_ALERT_SECONDS): Double {
            val passing = AlertEngine.passingTriggerM(speedMps, finalS.toDouble())
            val first = r.alert.first.triggerMetres(speedMps, passing)
            return when (kind) {
                AlertKind.FIRST -> first
                AlertKind.SECOND -> minOf(r.alert.second.triggerMetres(speedMps, passing), first - 100.0).coerceAtLeast(AlertEngine.SECOND_FLOOR_M)
                else -> passing
            }
        }

        /** The stage with [d]'s seconds in TIME mode; a FIXED stage as it is. */
        private fun AlertStage.timedAs(d: AlertStage) = if (mode == DistanceMode.TIME) copy(seconds = d.seconds) else this

        /** Mobile van sites may be marked up to this far beside the road (DESIGN.md §11 step 4). */
        private const val MOBILE_SIDE_M = 100.0

        /**
         * PGW mobile and pending-mobile sites (any format), and mobile camera reports.
         *
         * Recognised by the PGW category code, the file stem of the set's format, the category name, or the
         * pending-mobile source, so every import route marks the same sets mobile (§11 step 4).
         */
        fun isMobileSite(set: PoiSetEntity, cat: PoiCategoryEntity?): Boolean {
            val code = cat?.sourceCode?.lowercase().orEmpty()
            val stem = set.format?.substringAfter(':', "")?.lowercase().orEmpty()
            return set.source == io.autonav.alerts.data.PoiSourceType.PGW_PENDING ||
                code == "mobile" || code == "pmobile" || stem.startsWith("mobile") || stem.startsWith("pmobile") ||
                cat?.name?.contains("mobile", ignoreCase = true) == true
        }

        /** Speech is silenced at [now] (epoch ms): the timed mute, or the Voice switch off (§12.3). The cards are unaffected. Internal for `AlertWordsTest`. */
        internal fun AppSettings.muted(now: Long) = mutedUntilMs > now || !voiceOn

        /** `{direction}` (§7.2): "ahead" within 25° either side of the heading, else left or right; "ahead" with no heading. Internal for `AlertWordsTest`. */
        internal fun directionWord(fix: Fix, poi: PoiEntity): String {
            val h = fix.heading ?: return "ahead"
            val d = Geo.angleDiffDeg(Geo.bearingDeg(fix.lat, fix.lon, poi.lat, poi.lon), h)
            return when {
                d > 25 -> "on your right"
                d < -25 -> "on your left"
                else -> "ahead"
            }
        }

        /** A short distance for cards and rows: the renderer's [AlertTemplateRenderer.shortDistance] (§7.2) by the display units. */
        fun distanceLabel(m: Double, imperial: Boolean): String =
            AlertTemplateRenderer(if (imperial) Units.IMPERIAL else Units.METRIC).shortDistance(m)
    }
}
