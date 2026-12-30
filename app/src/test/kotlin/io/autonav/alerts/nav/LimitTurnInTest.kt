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

    @Test fun saidOnceWhenItHasShownForTwoSeconds() {
        assertFalse("the first limit is not a change", at(0, 40))
        assertFalse(at(10, 30)); assertFalse(at(11, 30))
        assertTrue(at(12, 30))
        assertFalse(at(13, 30)); assertFalse(at(60, 30))
        assertEquals("Speed limit thirty", LimitAnnouncer.turnedInText(30))
    }

    @Test fun aChangeRightHereIsNotSaidToBeAhead() {
        assertEquals("Speed limit sixty", LimitAnnouncer.text(60, 8.0))
        assertEquals("Speed limit changes to sixty ahead", LimitAnnouncer.text(60, 288.0))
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

    @Test fun aGapChangesNothingAndAParkedCarIsNotTold() {
        at(0, 40)
        assertFalse(at(5, null)); assertFalse(at(9, 40))
        assertFalse(at(10, 30, 0.0)); assertFalse(at(20, 30, 0.0))
        assertTrue("said on moving off", at(21, 30))
    }
}
