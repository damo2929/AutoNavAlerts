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
    /** One piece of the road ahead with its limit in mph, or null when Mapbox has none. */
    class Piece(val shape: List<LatLngLike>, val limitMph: Int?)
    /** The limit about to apply: [newMph], [distanceM] along the road, starting at [lat]/[lon], where the map's sign goes (§8.4a); [stepMph] is a short step passed over on the way to it. */
    data class LimitChange(val newMph: Int, val distanceM: Double, val lat: Double, val lon: Double, val stepMph: Int? = null)
    private class Road(val pieces: List<Piece>, val matcher: RoadAheadMatcher, val atMs: Long)

    @Volatile private var road: Road? = null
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
        val pieces = path.map(::pieceOf).takeWhile { it.shape.isNotEmpty() }
        road = joined(pieces.map { it.shape }).takeIf { it.size >= 2 }?.let { Road(pieces, RoadAheadMatcher(it), now()) }
    }

    private fun pieceOf(e: EHorizonEdge): Piece = known[e.id] ?: run {
        val shape = nav.graphAccessor.getEdgeShape(e.id).orEmpty().map { LatLngPoint(it.latitude(), it.longitude()) }
        val raw = nav.graphAccessor.getEdgeMetadata(e.id)?.speedLimit
        Piece(shape, raw?.let(::limitMph)).also {
            if (shape.isEmpty()) return@also
            known[e.id] = it
            log("piece ${e.id} limit raw=${raw ?: "-"} mph=${it.limitMph ?: "-"}")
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

        /** One line from the pieces' shapes, up to the first one missing. */
        fun joined(shapes: List<List<LatLngLike>>): List<LatLngLike> =
            shapes.takeWhile { it.isNotEmpty() }.fold(emptyList()) { line, s -> if (line.isNotEmpty() && line.last() == s.first()) line + s.drop(1) else line + s }
    }
}
