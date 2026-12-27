// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0
// Joint co-developed by Damien Dye and AI assistants (Claude, Qwen3.5 4B)

package io.autonav.alerts.core.nav

import io.autonav.alerts.core.nav.CarCentreCheck.Span
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CarCentreCheckTest {
    // The DHU's full-width map: 1816 px surface, 12 px insets each side, middle at 908.
    @Test fun carInTheMiddleOfThePaddedMap() {
        assertTrue(CarCentreCheck.centred(908f, 12, 12, 1816))
        assertTrue(CarCentreCheck.centred(920f, 12, 12, 1816))
        // The 2026-10-27 bench: padding from a panel taken with the preview card up (440 left, 28 right).
        assertFalse(CarCentreCheck.centred(908f, 440, 28, 1816))
        assertEquals(206f, CarCentreCheck.offCentrePx(908f, 440, 28, 1816))
    }

    @Test fun aPanelThatDoesNotHoldTheVisibleAreaIsWrong() {
        // The bad panel 440–1788 while the host showed map from 424 to 1804 in guidance.
        assertFalse(CarCentreCheck.holds(Span(440, 1788), Span(424, 1804)))
        assertTrue(CarCentreCheck.holds(Span(12, 1804), Span(424, 1804)))
        // A few pixels between layouts are not a wrong panel.
        assertTrue(CarCentreCheck.holds(Span(440, 1788), Span(437, 1790)))
    }

    @Test fun recoversTheNewestPanelThatHolds() {
        val history = listOf(Span(12, 1804), Span(424, 1180), Span(440, 1788))
        assertEquals(Span(12, 1804), CarCentreCheck.recover(history, Span(424, 1804)))
        assertEquals(Span(440, 1788), CarCentreCheck.recover(history, Span(440, 1788)))
        assertNull(CarCentreCheck.recover(listOf(Span(440, 1788)), Span(12, 1804)))
    }

    @Test fun threeFixesOffTheMiddleCentreItAgainAndNotMoreThanEveryFiveSeconds() {
        val g = CarCentreGuard()
        assertFalse(g.check(false, 0)); assertFalse(g.check(false, 1_000))
        assertTrue(g.check(false, 2_000))
        for (t in 3_000L..6_000L step 1_000) assertFalse("too soon at $t", g.check(false, t))
        assertTrue("still off: again, however long it takes", g.check(false, 7_000))
    }

    @Test fun aFixInTheMiddleStartsTheCountAgain() {
        val g = CarCentreGuard()
        g.check(false, 0); g.check(false, 1_000); g.check(true, 2_000)
        assertFalse(g.check(false, 3_000)); assertFalse(g.check(false, 4_000))
        assertTrue(g.check(false, 5_000))
    }
}
