// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The limit of a road just turned onto is said once (DESIGN.md §19.6c; owner, 2026-12-30). */
class LimitTurnInTest {
    private val a = LimitAnnouncer()
    private fun at(s: Int, limit: Int?, speed: Double = 13.0) = a.turnedInto(limit, s * 1_000L, speed)

    @Test fun saidOnceWhenItHasShownForASecond() {
        assertFalse("the first limit is not a change", at(0, 40))
        assertFalse(at(10, 30))
        assertTrue(at(11, 30))
        assertFalse(at(12, 30)); assertFalse(at(60, 30))
        assertEquals("Speed limit thirty", LimitAnnouncer.turnedInText(30))
    }

    /** On the road, 2027-01-01: fixes 973 ms apart, and the limit ahead was said before the one just entered. */
    @Test fun theNextFixCountsThoughItComesALittleEarly() {
        assertFalse(a.turnedInto(40, 0, 9.0))
        assertFalse(a.turnedInto(30, 5_000, 9.0))
        assertTrue("with the fix that confirms a change ahead", a.turnedInto(30, 5_973, 9.0))
    }

    @Test fun aFlickerAtAJunctionIsNotSaid() {
        at(0, 40)
        assertFalse(at(10, 30)); assertFalse(at(11, 40)); assertFalse(at(12, 30)); assertFalse(at(13, 40)); assertFalse(at(30, 40))
    }

    @Test fun notAgainWhenItWasAnnouncedAhead() {
        at(0, 40)
        a.announcedAhead(60)
        assertFalse(at(10, 60)); assertFalse(at(13, 60)); assertFalse(at(14, 60))
        assertFalse(at(20, 40)); assertTrue("back again, not announced ahead", at(23, 40))
    }

    /** The bench, 2026-12-31: "thirty ahead" 531 m off at 60 mph, a side road's 30 for three seconds, then our own 40 again. */
    @Test fun anAnnouncedLimitThatShowsFarTooSoonIsAWrongGuess() {
        val lat = 53.0; val lon = -1.5; val mps = 26.8
        val change = LimitAnnouncer.project(lat, lon, 180.0, 531.0)
        fun ahead(d: Double) = LimitAnnouncer.project(change.first, change.second, 0.0, d).let { a.shouldAnnounce(30, d, it.first, it.second, mps, 180.0, change.first, change.second) }
        at(0, 40, mps)
        assertTrue(ahead(531.0))
        a.announcedAhead(30, etaMs = 19_800)
        for (s in 3..6) assertFalse("the side road at $s", at(s, 30, mps))
        for (s in 7..9) assertFalse("our own again at $s", at(s, 40, mps))
        assertFalse("not said twice", ahead(321.0))
        for (s in 20..24) assertFalse("reached, and announced already", at(s, 30, mps))
        assertFalse(at(40, 40, mps))
        assertTrue("left it by a turn", at(42, 40, mps))
    }

    @Test fun aGapChangesNothingAndAParkedCarIsNotTold() {
        at(0, 40)
        assertFalse(at(5, null)); assertFalse(at(9, 40))
        assertFalse(at(10, 30, 0.0)); assertFalse(at(20, 30, 0.0))
        assertTrue("said on moving off", at(21, 30))
    }
}
