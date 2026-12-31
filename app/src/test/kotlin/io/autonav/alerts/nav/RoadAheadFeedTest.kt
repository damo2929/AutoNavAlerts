// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.nav

import io.autonav.alerts.core.geo.LatLngPoint
import io.autonav.alerts.core.alerts.RoadAheadMatcher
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

    // A road south to a junction at [b], then one on to the south and one to the east.
    private val east = LatLngPoint(52.995, -1.39)
    private fun named(name: String?, vararg p: LatLngPoint) = RoadAheadFeed.Piece(p.toList(), null, setOfNotNull(name))
    private fun kept(vararg p: RoadAheadFeed.Piece) = RoadAheadFeed.ourRoad(p.toList()).size

    /** Seen on the bench, 2026-12-31: a crossing on Sharps Lane told from the track before it. */
    @Test fun theRoadAheadStopsAtATurnOntoAnotherRoad() {
        assertEquals("a track onto a lane", 1, kept(named(null, a, b), named("sharps lane", b, east)))
        assertEquals("a lane onto another", 1, kept(named("winter lane", a, b), named("sharps lane", b, east), named("sharps lane", east, LatLngPoint(52.995, -1.38))))
        assertEquals("straight on under another name", 2, kept(named("high street", a, b), named("london road", b, c)))
        assertEquals("a bend in the same road", 2, kept(named("a591", a, b), named("a591", b, east)))
        assertEquals("neither has a name", 2, kept(named(null, a, b), named(null, b, east)))
    }

    @Test fun aRoundaboutOnOurRoadIsNotATurnOffIt() {
        val r1 = LatLngPoint(52.9949, -1.3996); val r2 = LatLngPoint(52.9945, -1.4)
        assertEquals("over it", 4, kept(named("a47", a, b), named(null, b, r1), named(null, r1, r2), named("a47", r2, c)))
        assertEquals("off at another road", 1, kept(named("a47", a, b), named(null, b, r1), named("b4114", r1, east)))
    }

    @Test fun pastTheTurnNothingIsOnOurRoadUntilWeHaveTurned() {
        val crossing = LatLngPoint(52.995, -1.397)
        assertTrue(RoadAheadMatcher(listOf(a, b), endsAtTurn = true).distanceToRouteM(crossing.lat, crossing.lon)!! > 150)
        val straightOn = LatLngPoint(52.990, -1.4)
        assertTrue("nor straight past the end of it", RoadAheadMatcher(listOf(a, b), endsAtTurn = true).distanceToRouteM(straightOn.lat, straightOn.lon)!! > 150)
        assertEquals("only not known", null, RoadAheadMatcher(listOf(a, b)).distanceToRouteM(straightOn.lat, straightOn.lon))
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

    /** Heard late on the bench, 2026-12-30: 40, 50 for a few metres, then 60. */
    @Test fun aShortStepOnTheWayToAnotherLimitIsPassedOver() {
        val step = LatLngPoint(b.lat - 0.0004, b.lon)
        fun ahead(first: Int, short: Int, then: Int) = RoadAheadFeed.changeAhead(listOf(piece(first, a, b), piece(short, b, step), piece(then, step, c)), near.lat, near.lon)!!
        assertEquals(60, ahead(40, 50, 60).newMph)
        assertEquals("from where it starts", b.lat, ahead(40, 50, 60).lat, 0.0)
        assertEquals(30, ahead(60, 40, 30).newMph)
        assertEquals("a lower one is said", 30, ahead(40, 30, 60).newMph)
        assertEquals("a long one is said", 50, RoadAheadFeed.changeAhead(listOf(piece(40, a, b), piece(50, b, c), piece(60, c, LatLngPoint(52.97, -1.4))), near.lat, near.lon)!!.newMph)
    }

    @Test fun noChangeWithoutBothSidesKnownOrTooFarOff() {
        assertEquals("the same limit", null, RoadAheadFeed.changeAhead(listOf(piece(40, a, b), piece(40, b, c)), near.lat, near.lon))
        assertEquals("ours not known", null, RoadAheadFeed.changeAhead(listOf(piece(null, a, b), piece(60, b, c)), near.lat, near.lon))
        assertEquals("over 600 m", null, RoadAheadFeed.changeAhead(listOf(piece(40, a, b), piece(40, b, c), piece(60, c, LatLngPoint(52.97, -1.4))), near.lat, near.lon))
    }

    @Test fun ukLimitsComeOutWhole() =
        assertEquals(listOf(20, 30, 40, 50, 60, 70), listOf(8.94, 13.41, 17.88, 22.35, 26.82, 31.29).map(RoadAheadFeed::limitMph))
}
