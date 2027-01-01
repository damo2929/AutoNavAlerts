// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** DESIGN.md §8.4a "Limit changes ahead": once per change, at the cameras' 1st alert distance, never under 300 m. */
class LimitAnnouncerTest {
    private val lat = 53.38
    private val lon = -1.47

    @Test
    fun tooFarIsNotAnnounced() {
        val a = LimitAnnouncer()
        // 13 m/s × 20 s = 260 m; 412 m is beyond it.
        assertFalse(a.shouldAnnounce(30, 412.0, lat, lon, 13.0, 0.0))
    }

    @Test
    fun announcedOnceThenNotAgainOnApproach() {
        val a = LimitAnnouncer()
        assertTrue(a.shouldAnnounce(30, 250.0, lat, lon, 13.0, 0.0))
        // Car has moved 100 m north; the change is now 150 m ahead: the same change, not repeated.
        val (lat2, lon2) = LimitAnnouncer.project(lat, lon, 0.0, 100.0)
        assertFalse(a.shouldAnnounce(30, 150.0, lat2, lon2, 13.0, 0.0))
        assertFalse(a.shouldAnnounce(30, 20.0, LimitAnnouncer.project(lat, lon, 0.0, 230.0).first, lon2, 13.0, 0.0))
    }

    @Test
    fun aLaterChangeToTheSameLimitIsAnnouncedAgain() {
        val a = LimitAnnouncer()
        assertTrue(a.shouldAnnounce(30, 200.0, lat, lon, 13.0, 0.0))
        // 2 km on, another 30 begins 200 m ahead: a different change.
        val (lat2, lon2) = LimitAnnouncer.project(lat, lon, 0.0, 2_000.0)
        assertTrue(a.shouldAnnounce(30, 200.0, lat2, lon2, 13.0, 0.0))
    }

    @Test
    fun leadGrowsWithSpeed() {
        val a = LimitAnnouncer()
        // 30 m/s (67 mph) × 20 s = 600 m.
        assertFalse(a.shouldAnnounce(50, 610.0, lat, lon, 30.0, 90.0))
        assertTrue(a.shouldAnnounce(50, 590.0, lat, lon, 30.0, 90.0))
        a.leadS = 30.0
        assertEquals(900.0, a.triggerM(30.0), 0.01)
        assertEquals("50 yd at least", 45.72, a.triggerM(1.0), 0.0)
    }

    /** Heard at 22:57 on the bench, 2026-12-30: on a second pass the change was only told after the sign. */
    @Test
    fun theSameChangeIsSaidAgainOnceItWasPassedAndLeft() {
        val a = LimitAnnouncer()
        val change = LimitAnnouncer.project(lat, lon, 0.0, 250.0)
        fun ahead() = a.shouldAnnounce(40, 250.0, lat, lon, 13.0, 0.0, change.first, change.second).also { if (it) a.announcedAhead(40) }
        a.turnedInto(30, 0, 13.0)
        assertTrue(ahead())
        assertFalse("still on the way", ahead())
        assertFalse(a.turnedInto(40, 20_000, 13.0))
        assertFalse(a.turnedInto(40, 21_000, 13.0))
        a.turnedInto(30, 90_000, 13.0)
        assertTrue("round again", ahead())
    }

    @Test
    fun aStepPassedOverIsNotSaidOnReachingItNorTheLimitAfterItTwice() {
        val a = LimitAnnouncer()
        a.turnedInto(40, 0, 13.0)
        a.announcedAhead(60, step = 50)
        for (s in 20..23) assertFalse("50 at $s", a.turnedInto(50, s * 1_000L, 13.0))
        for (s in 24..27) assertFalse("60 at $s", a.turnedInto(60, s * 1_000L, 13.0))
    }

    /** Bench, 2026-12-30: turning at a junction, Mapbox went straight on for a fix or three. */
    @Test
    fun aWrongGuessAtAJunctionIsNeitherAnnouncedNorForgetsWhatWas() {
        val a = LimitAnnouncer()
        assertFalse("one fix", a.confirmed(30, 484.0, lat, lon))
        assertFalse("another limit on the next", a.confirmed(50, 210.0, lat, lon + 0.01))
        assertTrue(a.confirmed(50, 190.0, lat, lon + 0.01))
        a.nothingAhead()
        assertFalse(a.confirmed(50, 190.0, lat, lon + 0.01))
        assertFalse("however near", a.confirmed(20, 60.0, lat, lon))
        a.turnedInto(40, 0, 13.0)
        a.announcedAhead(30)
        a.turnedInto(50, 3_000, 13.0)
        assertTrue("the side road's", a.turnedInto(50, 4_000, 13.0))
        a.turnedInto(40, 5_000, 13.0); a.turnedInto(40, 6_000, 13.0)
        for (s in 15..18) assertFalse("30 was announced", a.turnedInto(30, s * 1_000L, 13.0))
    }

    /** Bench, 2027-01-01: just after a turn the road ahead was still the old one. */
    @Test
    fun aChangeWeAreDrivingAwayFromIsNotAhead() {
        val a = LimitAnnouncer()
        assertFalse(a.confirmed(20, 26.0, lat, lon))
        assertFalse("further off than before", a.confirmed(20, 31.0, lat, lon))
        assertTrue("towards it again", a.confirmed(20, 22.0, lat, lon))
    }

    /** On the road, 2027-01-01: the limit of a street 24 m off was said, and the car didn't take it. */
    @Test
    fun aChangeRightHereIsLeftToTheTurnIn() {
        val a = LimitAnnouncer()
        a.turnedInto(30, 0, 7.0)
        assertFalse(a.shouldAnnounce(20, 24.0, lat, lon, 7.0, 0.0))
        assertFalse("not taken", a.turnedInto(30, 1_000, 7.0))
        assertFalse(a.turnedInto(20, 2_000, 7.0))
        assertTrue("taken: said once, not lost", a.turnedInto(20, 3_000, 7.0))
        assertTrue("from further off it is ahead", a.shouldAnnounce(20, 31.0, lat, lon, 7.0, 0.0))
    }

    @Test
    fun aTurnIsToldAfterOneSecond() {
        val a = LimitAnnouncer()
        a.turnedInto(40, 0, 13.0)
        assertFalse(a.turnedInto(30, 1_000, 13.0))
        assertTrue(a.turnedInto(30, 2_000, 13.0))
    }

    @Test
    fun noHeadingNoAnnouncement() {
        assertFalse(LimitAnnouncer().shouldAnnounce(30, 50.0, lat, lon, 10.0, null))
    }

    @Test
    fun parkedCarNoAnnouncement() {
        // B16: a parked car (speed 0) with a held heading doesn't announce limit changes.
        assertFalse(LimitAnnouncer().shouldAnnounce(30, 50.0, lat, lon, 0.0, 0.0))
        assertFalse(LimitAnnouncer().shouldAnnounce(30, 250.0, lat, lon, 0.0, 90.0))
        // Once moving, announcements resume.
        assertTrue(LimitAnnouncer().shouldAnnounce(30, 45.0, lat, lon, 0.1, 0.0))
    }

    @Test
    fun spokenText() {
        assertEquals("Speed limit changes to thirty ahead", LimitAnnouncer.text(30))
        assertEquals("Speed limit changes to 25 ahead", LimitAnnouncer.text(25))
    }

    @Test
    fun sameChangeAfterATurnIsNotSaidAgain() {
        val a = LimitAnnouncer()
        val change = LimitAnnouncer.project(lat, lon, 0.0, 300.0)
        assertTrue(a.shouldAnnounce(50, 300.0, lat, lon, 16.0, 0.0, change.first, change.second))
        // 3 s later the car has turned 90°: projecting along the heading would land 350 m away.
        val car = LimitAnnouncer.project(lat, lon, 0.0, 50.0)
        assertFalse(a.shouldAnnounce(50, 250.0, car.first, car.second, 16.0, 90.0, change.first, change.second))
    }
}
