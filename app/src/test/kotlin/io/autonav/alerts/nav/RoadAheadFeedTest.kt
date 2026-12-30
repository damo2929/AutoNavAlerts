// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.nav

import io.autonav.alerts.core.geo.LatLngPoint
import io.autonav.alerts.core.osm.RoadAheadMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The road ahead from Mapbox, and a camera on another road (DESIGN.md §19.6a; owner, 2026-12-30). */
class RoadAheadFeedTest {
    private val a = LatLngPoint(53.000, -1.4)
    private val b = LatLngPoint(52.995, -1.4)
    private val c = LatLngPoint(52.980, -1.4)

    @Test fun edgesJoinIntoOneLineWithoutRepeatingTheJoin() =
        assertEquals(listOf(a, b, c), RoadAheadFeed.joined(listOf(listOf(a, b), listOf(b, c))))

    @Test fun pastAGapTheRoadIsNotKnown() =
        assertEquals(listOf(a, b), RoadAheadFeed.joined(listOf(listOf(a, b), emptyList(), listOf(c, a))))

    /** The main road goes south; the side road leaves it at [b] to the east. */
    @Test fun aSideRoadsCameraIsFarFromTheMainRoadAndOnItsOwn() {
        val camera = LatLngPoint(52.9948, -1.3985)
        val main = RoadAheadMatcher(RoadAheadFeed.joined(listOf(listOf(a, b), listOf(b, c))))
        assertTrue("before the turn", main.distanceToRouteM(camera.lat, camera.lon)!! > 50)
        val side = RoadAheadMatcher(listOf(b, camera, LatLngPoint(52.994, -1.39)))
        assertEquals("once on it", 0.0, side.distanceToRouteM(camera.lat, camera.lon)!!, 1.0)
    }

    private fun piece(limit: Int?, vararg p: LatLngPoint) = RoadAheadFeed.Piece(p.toList(), limit)
    private val near = LatLngPoint(52.997, -1.4)

    @Test fun theNextDifferentLimitIsTheChangeAndAPieceWithNoneIsPassedOver() {
        val d = LatLngPoint(52.994, -1.4)
        val change = RoadAheadFeed.changeAhead(listOf(piece(40, a, b), piece(null, b, d), piece(60, d, c)), near.lat, near.lon)!!
        assertEquals(60, change.newMph)
        assertEquals("where it starts", d.lat, change.lat, 0.0)
        assertEquals(334.0, change.distanceM, 5.0)
    }

    @Test fun noChangeWithoutBothSidesKnownOrTooFarOff() {
        assertEquals("the same limit", null, RoadAheadFeed.changeAhead(listOf(piece(40, a, b), piece(40, b, c)), near.lat, near.lon))
        assertEquals("ours not known", null, RoadAheadFeed.changeAhead(listOf(piece(null, a, b), piece(60, b, c)), near.lat, near.lon))
        assertEquals("over 600 m", null, RoadAheadFeed.changeAhead(listOf(piece(40, a, b), piece(40, b, c), piece(60, c, LatLngPoint(52.97, -1.4))), near.lat, near.lon))
    }

    @Test fun ukLimitsComeOutWhole() =
        assertEquals(listOf(20, 30, 40, 50, 60, 70), listOf(8.94, 13.41, 17.88, 22.35, 26.82, 31.29).map(RoadAheadFeed::limitMph))
}
