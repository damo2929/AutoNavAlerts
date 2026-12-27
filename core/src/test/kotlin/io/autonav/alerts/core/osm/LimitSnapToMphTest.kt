// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0
// Joint co-developed by Damien Dye and AI assistants (Claude, Qwen3.5 4B)
package io.autonav.alerts.core.osm

import io.autonav.alerts.core.poi.SpeedUnit
import org.junit.Assert.assertEquals
import org.junit.Test

/** A camera report's limit is always a real mph limit (DESIGN.md §8.5), whatever unit the camera's data uses. */
class LimitSnapToMphTest {
    @Test fun anMphLimitIsKeptAsItIs() {
        for (l in listOf(5, 20, 30, 45, 70)) assertEquals(l, LimitSnap.toMph(l, SpeedUnit.MPH))
    }

    @Test fun aKmhLimitBecomesTheNearestRealMphLimit() {
        assertEquals(listOf(20, 30, 30, 40, 50, 60, 70), listOf(32, 48, 50, 64, 80, 97, 113).map { LimitSnap.toMph(it, SpeedUnit.KMH) })
    }

    @Test fun googlesEstimateGivesThirtyInMphAndFiftyInKmh() {
        // 10% over a 30 limit: 33 mph / 1.1, asked for in each unit.
        assertEquals(30, LimitSnap.snap(33 / 1.1, imperial = true))
        assertEquals(50, LimitSnap.snap(33 * 1.609344 / 1.1, imperial = false))
    }
}
