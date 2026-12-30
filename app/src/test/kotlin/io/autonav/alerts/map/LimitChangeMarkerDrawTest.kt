// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.map

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.autonav.alerts.data.CameraIconPainter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The limit-change sign as drawn (DESIGN.md §8.4a, owner 2026-12-30): round, white, red-ringed, the number clear of the ring. Native graphics. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LimitChangeMarkerDrawTest {
    private fun isRing(p: Int) = p == CameraIconPainter.RING
    private fun isInk(p: Int) = Color.alpha(p) == 255 && Color.red(p) < 80 && Color.green(p) < 80

    @Test fun aRoundWhiteSignWithARedRing() {
        val b = LimitChangeMarker(4f).draw(30)
        assertEquals(144, b.width)
        assertEquals("clear outside the circle", 0, Color.alpha(b.getPixel(4, 4)))
        // Edge to centre along the top, clear of the digits: white edge, red ring, white face.
        assertEquals(Color.WHITE, b.getPixel(72, 2))
        assertTrue(isRing(b.getPixel(72, 11)))
        assertEquals(Color.WHITE, b.getPixel(72, 26))
    }

    @Test fun theNumberIsCentredAndClearOfTheRing() {
        for (value in listOf(5, 20, 30, 70, 100, 130)) {
            val b = LimitChangeMarker(4f).draw(value)
            val ink = (0 until b.width).flatMap { x -> (0 until b.height).filter { y -> isInk(b.getPixel(x, y)) }.map { y -> x to y } }
            assertTrue("$value is drawn", ink.isNotEmpty())
            // Inside the ring's inner edge (72 - 4.3 - 14.4 = 53 px from the centre).
            assertTrue("$value touches the ring", ink.all { (x, y) -> Math.hypot(x - 72.0, y - 72.0) < 52 })
            assertEquals("$value is centred", 72.0, (ink.minOf { it.first } + ink.maxOf { it.first }) / 2.0, 5.0)
        }
        System.getenv("LIMIT_SIGN_PNG")?.let { dir ->
            for (v in listOf(20, 30, 60, 100)) File(dir, "limit$v.png").outputStream().use { LimitChangeMarker(4f).draw(v).compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
