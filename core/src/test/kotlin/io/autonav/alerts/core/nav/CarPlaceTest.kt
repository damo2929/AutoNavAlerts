// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0
// Joint co-developed by Damien Dye and AI assistants (Claude, Qwen3.5 4B)

package io.autonav.alerts.core.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The car's one spot, the same with and without a route on every screen (DESIGN.md §8 "Where the car sits"). */
class CarPlaceTest {
    private class Screen(val w: Int, val h: Int, val d: Float, val left: Int, val right: Int) {
        fun place() = CarPlace.of(w, h, left, right, (88 * d).toInt(), (8 * d).toInt() + (64 * d).toInt() + (8 * d).toInt(), d)
    }

    /** The owner's car (right-hand drive): beside the music panel, full width, our map small on the left; then the 1080p DHU. */
    private val screens = listOf(
        Screen(1920, 720, 1.5f, 630, 144), Screen(1920, 720, 1.5f, 12, 144), Screen(1920, 720, 1.5f, 12, 1302),
        Screen(1816, 1056, 1f, 12, 12), Screen(1816, 1056, 1f, 12, 636),
    )

    @Test fun bothCamerasDrawTheCarAtTheOneSpot() {
        for (s in screens) {
            val p = s.place()
            val free = p.padding(guiding = false)
            val guided = p.padding(guiding = true)
            // Free drive: the middle of the padding. Guidance: 70 dp above its bottom.
            assertEquals("free ${s.h}", p.y.toFloat(), (free.top + s.h - free.bottom) / 2f, 1f)
            assertEquals("guided ${s.h}", p.y.toFloat(), s.h - guided.bottom - 70 * s.d, 1f)
            for (pad in listOf(free, guided)) assertEquals(p.x, (pad.left + s.w - pad.right) / 2f, 0.5f)
        }
    }

    @Test fun theOwnersCarScreen() {
        // 2026-12-26: a route drew the car at about 445 where free drive had it at 513. The spot is 564 in both, over a 64 dp banner.
        val p = screens[0].place()
        assertEquals(1203f, p.x, 0f)
        assertEquals(564, p.y)
    }

    @Test fun everyScreenSizeHasOneSpotInBothModes() {
        // Small to 1080p, the largest taken (owner), wide and upright, at every density a car sends (owner, 2026-12-26: "any screen size"),
        // with our map as the whole screen, its left part and its right part.
        val sizes = listOf(800 to 480, 1280 to 720, 1920 to 720, 1920 to 1080, 720 to 1280, 1080 to 1920)
        for ((w, h) in sizes) for (d in listOf(1f, 1.25f, 1.5f, 2f)) {
            // Under 300 dp there is no room for the strip, the car and an alert: no such car screen.
            if (h / d < 300) continue
            for ((left, right) in listOf(12 to 12, 12 to w / 2, w / 2 to 12)) {
                val p = Screen(w, h, d, left, right).place()
                val at = "$w×$h @$d $left,$right"
                val free = p.padding(false); val guided = p.padding(true)
                assertEquals(at, p.y.toFloat(), (free.top + h - free.bottom) / 2f, 1f)
                assertEquals(at, p.y.toFloat(), h - guided.bottom - 70 * d, 1f)
                assertEquals(at, (left + w - right) / 2f, p.x, 0f)
                assertTrue(at, p.y > 88 * d && p.y < h && guided.top < h - guided.bottom && free.top < h - free.bottom)
            }
        }
    }

    @Test fun aBarAlongTheBottomLiftsTheCarWithTheBanner() {
        // 800×480 on the bench, 2026-12-26: the host's bar takes the bottom 96 px; the banner is drawn above it, 320 to 384.
        val p = CarPlace.of(800, 480, 8, 8, 88, 96 + 64 + 8, 1f)
        assertEquals(288, p.y)
        assertTrue("clear of the banner", p.y + 24 <= 320)
        assertEquals(288f, (p.padding(false).top + 480 - p.padding(false).bottom) / 2f, 1f)
        assertEquals(288f, 480f - p.padding(true).bottom - 70, 1f)
    }

    @Test fun theAlertBannerNeverCoversTheCar() {
        for (s in screens) assertTrue(s.place().y + 24 * s.d <= s.h - 64 * s.d - 8 * s.d)
    }
}
