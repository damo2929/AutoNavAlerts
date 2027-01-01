// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.nav

import com.mapbox.navigation.base.ExperimentalPreviewMapboxNavigationAPI
import com.mapbox.navigation.base.trip.model.eh.EHorizonEdge
import com.mapbox.navigation.base.trip.model.eh.EHorizonPosition
import com.mapbox.navigation.base.trip.model.roadobject.RoadObjectEnterExitInfo
import com.mapbox.navigation.base.trip.model.roadobject.RoadObjectPassInfo
import com.mapbox.navigation.base.trip.model.roadobject.distanceinfo.RoadObjectDistanceInfo
import com.mapbox.navigation.core.MapboxNavigation
import com.mapbox.navigation.core.trip.session.eh.EHorizonObserver
import io.autonav.alerts.core.alerts.RoadAheadMatcher
import io.autonav.alerts.core.geo.LatLngLike
import io.autonav.alerts.core.geo.LatLngPoint
import io.autonav.alerts.core.geo.Geo
import kotlin.math.roundToInt

/**
 * The road Mapbox expects the car to follow, with or without a route (DESIGN.md §19.6a): its electronic horizon's most
 * likely path as a line, which our own engine measures the cameras against on the phone (§11 step 4). Mapbox is told
 * nothing about any camera (hard rule 6), and the direction rule (hard rule 1) is the engine's, as before.
 *
 * Written on the main thread by the observer; [matcher] is read from the alert engine's.
 */
@OptIn(ExperimentalPreviewMapboxNavigationAPI::class)
class RoadAheadFeed(private val nav: MapboxNavigation, private val log: (String) -> Unit, private val now: () -> Long = System::currentTimeMillis) : EHorizonObserver {
    /** One piece of the road ahead, from junction to junction, with its limit in mph, or null when Mapbox has none, and the road's [names] and numbers. */
    class Piece(val shape: List<LatLngLike>, val limitMph: Int?, val names: Set<String> = emptySet())
    /** The limit about to apply: [newMph], [distanceM] along the road, starting at [lat]/[lon], where the map's sign goes (§8.4a); [stepMph] is a short step passed over on the way to it. */
    data class LimitChange(val newMph: Int, val distanceM: Double, val lat: Double, val lon: Double, val stepMph: Int? = null)
    private class Road(val pieces: List<Piece>, val matcher: RoadAheadMatcher, val atMs: Long)

    @Volatile private var road: Road? = null
    /** Where the road ahead ends at a turn, for the log to say once. */
    private var turnAt: LatLngLike? = null
    /** The last piece with a name the car was on: [ourRoad]. */
    private var cameBy: Piece? = null
    /** What was last logged about the junctions ahead. */
    private var junctions = ""
    /** Pieces already asked for; the car stays on an edge for many updates. */
    private val known = object : LinkedHashMap<Long, Piece>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<Long, Piece>) = size > MAX_PIECES
    }

    /** The road ahead for a car at ([lat], [lon]); null when it is old or not the road the car is on. */
    fun matcher(lat: Double, lon: Double): RoadAheadMatcher? = roadAt(lat, lon)?.matcher

    /** The next change of limit on the road ahead (§19.6c); null with none, or when the road isn't known. */
    fun limitAhead(lat: Double, lon: Double, withinM: Double = LIMIT_AHEAD_M): LimitChange? = roadAt(lat, lon)?.let { changeAhead(it.pieces, lat, lon, maxOf(withinM, LIMIT_AHEAD_M)) }

    private fun roadAt(lat: Double, lon: Double): Road? = road
        ?.takeIf { now() - it.atMs <= MAX_AGE_MS }
        ?.takeIf { r -> r.matcher.distanceToRouteM(lat, lon)?.let { it <= ON_ROAD_M } == true }

    override fun onPositionUpdated(position: EHorizonPosition, distances: List<RoadObjectDistanceInfo>) {
        val path = position.eHorizon.mpp(position).firstOrNull().orEmpty()
        // Up to the first piece not on the phone: past a gap the road is not known.
        val likely = path.map(::pieceOf).takeWhile { it.shape.isNotEmpty() }
        val notes = ArrayList<String>()
        likely.firstOrNull()?.takeIf { it.names.isNotEmpty() }?.let { cameBy = it }
        val pieces = ourRoad(likely, cameBy, notes::add)
        val said = notes.joinToString("; ")
        if (said != junctions) { junctions = said; if (said.isNotEmpty()) log("junctions: $said") }
        val turn = likely.getOrNull(pieces.size)
        if (turn?.shape?.first() != turnAt) {
            turnAt = turn?.shape?.first()
            log(if (turn == null) "road ahead: no turn off it" else "road ahead ends at a turn onto another road")
        }
        road = joined(pieces.map { it.shape }).takeIf { it.size >= 2 }?.let { Road(pieces, RoadAheadMatcher(it, endsAtTurn = turn != null), now()) }
    }

    private fun pieceOf(e: EHorizonEdge): Piece = known[e.id] ?: run {
        val shape = nav.graphAccessor.getEdgeShape(e.id).orEmpty().map { LatLngPoint(it.latitude(), it.longitude()) }
        val about = nav.graphAccessor.getEdgeMetadata(e.id)
        val raw = about?.speedLimit
        Piece(shape, raw?.let(::limitMph), about?.names.orEmpty().mapNotNullTo(HashSet()) { n -> n.text.trim().lowercase().ifEmpty { null } }).also {
            if (shape.isEmpty()) return@also
            known[e.id] = it
            log("piece ${e.id} limit raw=${raw ?: "-"} mph=${it.limitMph ?: "-"} names=${said(it.names)}")
        }
    }

    override fun onRoadObjectEnter(objectEnterExitInfo: RoadObjectEnterExitInfo) = Unit
    override fun onRoadObjectExit(objectEnterExitInfo: RoadObjectEnterExitInfo) = Unit
    override fun onRoadObjectPassed(objectPassInfo: RoadObjectPassInfo) = Unit
    override fun onRoadObjectAdded(roadObjectId: String) = Unit
    override fun onRoadObjectUpdated(roadObjectId: String) = Unit
    override fun onRoadObjectRemoved(roadObjectId: String) = Unit

    companion object {
        /** As far as the engine looks for cameras (§11). */
        const val LENGTH_M = 3_000.0
        private const val MAX_AGE_MS = 5_000L
        private const val ON_ROAD_M = 50.0
        private const val MAX_PIECES = 400

        /** A change further than this is not ahead yet, unless it is said from further off (§8.4a). */
        const val LIMIT_AHEAD_M = 600.0

        /** A step between two limits shorter than this is passed over (§8.4a). */
        private const val STEP_M = 100.0

        /** Mapbox's limit for a piece, metres a second, as whole mph. */
        fun limitMph(raw: Double): Int? = (raw / Geo.MPS_PER_MPH).roundToInt().takeIf { it > 0 }

        /**
         * The first piece ahead of ([lat], [lon]) whose limit differs from the one the car is under. A piece with no
         * limit is passed over, and with none known under the car there is no change to tell (§19.6c).
         */
        fun changeAhead(pieces: List<Piece>, lat: Double, lon: Double, withinM: Double = LIMIT_AHEAD_M): LimitChange? {
            val kx = Geo.metresPerDegLon(lat)
            fun off(p: Piece) = (0 until p.shape.size - 1).minOfOrNull { Geo.flatDistanceToSegmentM(lat, lon, p.shape[it].lat, p.shape[it].lon, p.shape[it + 1].lat, p.shape[it + 1].lon, kx) } ?: Double.MAX_VALUE
            val here = pieces.indices.minByOrNull { off(pieces[it]) } ?: return null
            val now = pieces.subList(0, here + 1).mapNotNull { it.limitMph }.lastOrNull() ?: return null
            val end = pieces[here].shape.last()
            var along = Geo.distanceM(lat, lon, end.lat, end.lon)
            for (i in here + 1 until pieces.size) {
                val p = pieces[i]
                if (along > withinM) return null
                if (p.limitMph != null && p.limitMph != now) {
                    val to = lasting(pieces, i, now)
                    return LimitChange(to, along, lat = p.shape.first().lat, lon = p.shape.first().lon, stepMph = p.limitMph.takeIf { it != to })
                }
                along += Geo.cumulativeM(p.shape).last()
            }
            return null
        }

        /** The limit that lasts from piece [i] on: its own, or the next one's when its own is a short step up or down on the way there from [now]. */
        private fun lasting(pieces: List<Piece>, i: Int, now: Int): Int {
            val own = pieces[i].limitMph!!
            var run = 0.0
            for (p in pieces.drop(i)) {
                val next = p.limitMph
                if (next != null && next != own) return if (own in minOf(now, next)..maxOf(now, next) && next != now) next else own
                run += Geo.cumulativeM(p.shape).last()
                if (run >= STEP_M) return own
            }
            return own
        }

        /** More than this at a junction is a turn, not the road's own bend. */
        private const val TURN_DEG = 30.0
        /** More than this against the way we went is the way back. */
        private const val BACK_DEG = 135.0
        /** The way the road goes is taken over this much of it, so a kink at the junction doesn't count. */
        private const val WAY_M = 15.0
        /** A road that has its name again this soon after a turn went over a roundabout. */
        private const val SAME_ROAD_M = 150.0

        /**
         * The [pieces] up to the first turn onto another road (DESIGN.md §19.6a; owner, 2026-12-31): what is on that one is not
         * ahead of us until we have turned. Another road is one with none of this one's names or numbers; where neither has
         * a name it can't be told, and the path goes on. It ends too where our road comes back the other
         * way, such as round a roundabout and out again; [cameBy] is the last named piece the car was on, for when it is on one with
         * no name now. [note] is given what was decided at each junction within [LIMIT_AHEAD_M]
         * where the name changes or the road turns, for the log (§15.5).
         */
        fun ourRoad(pieces: List<Piece>, cameBy: Piece? = null, note: (String) -> Unit = {}): List<Piece> {
            val back = comesBack(pieces, cameBy)?.also { note("${said(pieces[it].names)} comes back") }
            val end = back ?: pieces.size
            // Our road's names, kept over a piece with none, such as a roundabout.
            var ours = emptySet<String>()
            var along = 0.0
            for (i in 0 until end - 1) {
                val from = pieces[i]; val to = pieces[i + 1]
                if (from.names.isNotEmpty()) ours = from.names
                val turn = Geo.absAngleDiffDeg(way(from.shape.asReversed()) + 180.0, way(to.shape))
                along += Geo.cumulativeM(from.shape).last()
                fun decided(what: String) { if (along <= LIMIT_AHEAD_M) note("${turn.roundToInt()}° ${said(ours)}→${said(to.names)} $what") }
                if (ours == to.names || ours.any { it in to.names }) { if (turn > TURN_DEG) decided(if (ours.isEmpty()) "no names" else "on"); continue }
                if (turn <= TURN_DEG) { decided("on"); continue }
                var run = 0.0
                val again = pieces.drop(i + 1).takeWhile { p -> (run <= SAME_ROAD_M).also { run += Geo.cumulativeM(p.shape).last() } }.any { p -> p.names.any { it in ours } }
                decided(if (again) "same road again" else "stop")
                if (!again) return pieces.subList(0, i + 1)
            }
            return pieces.subList(0, end)
        }

        /** The first of [pieces] that is a road we were just on, going against the way we went on it; null with none. */
        private fun comesBack(pieces: List<Piece>, cameBy: Piece?): Int? {
            var before = cameBy
            for ((i, p) in pieces.withIndex()) {
                if (p.names.isEmpty()) continue
                val b = before
                // Straight on from a piece with its name it is the road's own bend.
                if (i > 0 && b != null && pieces[i - 1].names.isEmpty() && b.names.any { it in p.names }) {
                    val end = b.shape.last(); val start = p.shape.first()
                    if (Geo.distanceM(end.lat, end.lon, start.lat, start.lon) <= SAME_ROAD_M &&
                        Geo.absAngleDiffDeg(way(b.shape.asReversed()) + 180.0, way(p.shape)) > BACK_DEG) return i
                }
                before = p
            }
            return null
        }

        private fun said(names: Set<String>) = names.joinToString("/").ifEmpty { "-" }

        /** The way [shape] sets off, degrees, over its first [WAY_M]. */
        private fun way(shape: List<LatLngLike>): Double {
            val a = shape.first()
            val b = shape.firstOrNull { Geo.distanceM(a.lat, a.lon, it.lat, it.lon) >= WAY_M } ?: shape.last()
            return Geo.bearingDeg(a.lat, a.lon, b.lat, b.lon)
        }

        /** One line from the pieces' shapes, up to the first one missing. */
        fun joined(shapes: List<List<LatLngLike>>): List<LatLngLike> =
            shapes.takeWhile { it.isNotEmpty() }.fold(emptyList()) { line, s -> if (line.isNotEmpty() && line.last() == s.first()) line + s.drop(1) else line + s }
    }
}
