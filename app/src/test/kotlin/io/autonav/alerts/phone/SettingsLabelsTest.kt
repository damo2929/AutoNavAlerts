// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.phone

import io.autonav.alerts.core.alerts.Units
import org.junit.Assert.assertEquals
import org.junit.Test

/** Pins the Alerts card's slider labels (DESIGN.md §11 step 9, §11.1; docs/SETTINGS.md §1.2). */
class SettingsLabelsTest {
    @Test fun overLimitPercentLabels() {
        assertEquals("−0.1%", pctLabel(-0.001))
        assertEquals("0%", pctLabel(0.0))
        assertEquals("5%", pctLabel(0.05))
        assertEquals("−5%", pctLabel(-0.05))
        assertEquals("12.5%", pctLabel(0.125))
    }

    @Test fun leadTimeDistanceAtEachSpeed() {
        // §11.1: speed × seconds, never under 50 yd. 30 mph is 13.4 m/s: 5 s is 67 m, 20 s is 268 m.
        fun mph(v: Int, s: Int, u: Units) = leadDistanceText(v * io.autonav.alerts.core.geo.Geo.MPS_PER_MPH, s, u)
        assertEquals("73 yd", mph(30, 5, Units.IMPERIAL))
        assertEquals("67 m", mph(30, 5, Units.METRIC))
        assertEquals("293 yd", mph(30, 20, Units.IMPERIAL))
        assertEquals("1.17 mi", mph(70, 60, Units.IMPERIAL))
        assertEquals("50 yd", mph(10, 5, Units.IMPERIAL))
        assertEquals("278 m", leadDistanceText(50 / 3.6, 20, Units.METRIC))
    }
}
