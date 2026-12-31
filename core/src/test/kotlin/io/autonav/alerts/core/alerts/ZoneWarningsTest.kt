// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.core.alerts

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** One warning per charging zone per approach (DESIGN.md §6.6). */
class ZoneWarningsTest {
    private val z = ZoneWarnings()
    private val min = 60_000L

    @Test fun theFirstPointSpeaksForTheZoneEachStageOnce() {
        assertTrue(z.tells(1, 10, AlertKind.FIRST, 0))
        assertFalse("another street into it", z.tells(1, 11, AlertKind.FIRST, 0))
        assertTrue("another zone", z.tells(2, 20, AlertKind.FIRST, 0))
        assertTrue(z.tells(1, 10, AlertKind.SECOND, 0))
        assertFalse("round again", z.tells(1, 10, AlertKind.FIRST, 0))
        assertTrue(z.tells(1, 10, AlertKind.PASSING, 0))
        for (k in listOf(AlertKind.FIRST, AlertKind.SECOND, AlertKind.PASSING)) for (p in 10L..11L) assertFalse(z.tells(1, p, k, 0))
    }

    @Test fun itIsToldAgainOnlyAfterTenMinutesAway() {
        z.tells(1, 10, AlertKind.PASSING, 0)
        z.onFix(60 * min, near = setOf(1))
        assertFalse("parked inside for an hour", z.tells(1, 11, AlertKind.FIRST, 60 * min))
        z.onFix(69 * min, near = emptySet())
        assertFalse("nine minutes away", z.tells(1, 11, AlertKind.FIRST, 69 * min))
        z.onFix(70 * min, near = emptySet())
        assertTrue(z.warned.isEmpty())
        assertTrue(z.tells(1, 11, AlertKind.FIRST, 71 * min))
    }
}
