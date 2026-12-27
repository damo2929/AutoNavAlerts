// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0
// Joint co-developed by Damien Dye and AI assistants (Claude, Qwen3.5 4B)

package io.autonav.alerts.core.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BannerPlacementTest {
    // DHU 1816 px surface. Free band: visible left + 16 to visible right − 140 (the speed panel's clearance).
    private val max = 690

    @Test fun freeDriveFullWidthIsCentredOnTheCar() {
        val p = BannerPlacement.place(centreX = 908, freeLeft = 28, freeRight = 1664, maxWidth = max)
        assertEquals(908, p.left + p.width / 2)
        assertEquals(max, p.width)
    }

    @Test fun guidingWithTheRouteCounterUpStaysOnTheCarAndClearOfBoth() {
        // The bench, 2026-10-27: the trip card ends at 424, so before the banner sat at 1114, right of the car at 908.
        val p = BannerPlacement.place(centreX = 908, freeLeft = 440, freeRight = 1664, maxWidth = max)
        assertEquals(908, p.left + p.width / 2)
        assertTrue(p.left >= 440 && p.right <= 1664)
    }

    @Test fun shrinksRatherThanOverlapWhenTheMiddleIsCloseToTheCard() {
        val p = BannerPlacement.place(centreX = 908, freeLeft = 640, freeRight = 1664, maxWidth = max)
        assertEquals(908, p.left + p.width / 2)
        assertEquals(536, p.width)
        assertTrue(p.left >= 640)
    }

    @Test fun aNarrowSplitScreenCentresInTheBandInstead() {
        // Media panel up: our map 424–1180, the middle 802; the route counter leaves 764 free on the left.
        val p = BannerPlacement.place(centreX = 802, freeLeft = 764, freeRight = 1040, maxWidth = max)
        assertEquals(764, p.left)
        assertEquals(276, p.width)
    }

    @Test fun aSmallMapGivesTheTextAllTheFreeWidth() {
        // 800×480 beside the music card, 2026-12-26: centred on the car at 558 it was 188 wide and read "Fi…".
        val p = BannerPlacement.place(centreX = 558, freeLeft = 340, freeRight = 652, maxWidth = 544, minWidth = 300)
        assertEquals(340, p.left)
        assertEquals(312, p.width)
        // With room for its text it stays on the car.
        assertEquals(1203, BannerPlacement.place(1203, 646, 1566, 816, 450).let { it.left + it.width / 2 })
    }

    /** The rule the owner asked to always hold: never over the route counter or the speed panel, any layout. */
    @Test fun neverOverlapsTheRouteCounterOrTheSpeedPanel() {
        for (freeLeft in 0..1000 step 37) for (freeRight in freeLeft + 1..1816 step 41) for (centre in 0..1816 step 53) {
            val p = BannerPlacement.place(centre, freeLeft, freeRight, max)
            assertTrue("$centre $freeLeft..$freeRight → $p", p.left >= freeLeft && p.right <= freeRight && p.width <= max && p.width >= 0)
            // Centred on the car whenever it can be at half the band or more.
            val half = minOf(centre - freeLeft, freeRight - centre)
            if (half > 0 && minOf(max, 2 * half) >= minOf(max, (freeRight - freeLeft) / 2)) assertTrue(kotlin.math.abs(p.left + p.width / 2 - centre) <= 1)
        }
    }
}
