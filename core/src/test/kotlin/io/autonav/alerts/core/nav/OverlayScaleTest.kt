// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.core.nav

import org.junit.Assert.assertEquals
import org.junit.Test

/** The alert and the speed panel grow with the screen, within limits (DESIGN.md §12.1). */
class OverlayScaleTest {
    @Test fun growsFromTheSmallestScreenToTheLargest() {
        assertEquals(1f, OverlayScale.of(800, 480, 1f), 0.001f)
        // The owner's MG: 1920×720 at 240 dpi is 480 dp high, like the smallest.
        assertEquals(1f, OverlayScale.of(1920, 720, 1.5f), 0.001f)
        assertEquals(1.2f, OverlayScale.of(1280, 720, 1f), 0.001f)
        assertEquals(1.5f, OverlayScale.of(1920, 1080, 1f), 0.001f)
    }

    /** A big screen shows more as well as larger (owner, 2026-12-31). */
    @Test fun thePanelsGrowLessThanTheMap() {
        assertEquals(1f, OverlayScale.panels(800, 480, 1f), 0.001f)
        assertEquals(1f, OverlayScale.panels(1920, 720, 1.5f), 0.001f)
        assertEquals(1.125f, OverlayScale.panels(1920, 1080, 1f), 0.001f)
        assertEquals(OverlayScale.MIN, OverlayScale.panels(480, 800, 1f), 0f)
    }

    @Test fun staysWithinItsLimits() {
        assertEquals(OverlayScale.MAX, OverlayScale.of(1920, 1080, 0.75f), 0f)
        assertEquals(OverlayScale.MIN, OverlayScale.of(480, 800, 1f), 0f)
        assertEquals(1f, OverlayScale.of(0, 0, 1f), 0f)
    }
}
