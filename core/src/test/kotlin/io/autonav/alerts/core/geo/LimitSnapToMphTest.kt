// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0
package io.autonav.alerts.core.geo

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
}
