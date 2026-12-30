// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.core.poi

import org.junit.Assert.assertEquals
import org.junit.Test

/** A height typed as one line in the car (DESIGN.md §6.5a). */
class TypedHeightTest {
    @Test fun imperial() {
        for (t in listOf("5 4", "5ft 4in", "5'4\"", "5’4", " 5 FT 4 ", "5 feet 4 inches")) assertEquals(t, 163, BridgeHeight.typedCm(t, metric = false))
        assertEquals(168, BridgeHeight.typedCm("5.5", metric = false))
        assertEquals(183, BridgeHeight.typedCm("6", metric = false))
        assertEquals("a unit wins", 162, BridgeHeight.typedCm("1.62 m", metric = false))
        assertEquals(162, BridgeHeight.typedCm("162cm", metric = false))
    }

    @Test fun metric() {
        for (t in listOf("1.62", "1,62", "1.62m", "162", "162 cm")) assertEquals(t, 162, BridgeHeight.typedCm(t, metric = true))
        assertEquals("a unit wins", 163, BridgeHeight.typedCm("5ft 4in", metric = true))
    }

    @Test fun notAHeight() {
        for (t in listOf("", "tall", "2", "162", "99 9", "0.5 m", "7 m", "-5")) assertEquals(t, null, BridgeHeight.typedCm(t, metric = false))
        for (t in listOf("0.5", "700", "5 4 3")) assertEquals(t, null, BridgeHeight.typedCm(t, metric = true))
    }
}
