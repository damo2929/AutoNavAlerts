// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.data

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Every low bridge's icon is the one road sign with its own height (DESIGN.md §6.5b "Signs"): the ring, the
 * arrowheads and every figure drawn, none with no height known. Robolectric with native graphics.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BridgeSignTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val icons = IconRepository(app)
    private fun sign(name: String) = icons.bitmap(IconRepository.BRIDGE + name, 750)
    /** The dark dots in the band the figures stand in. */
    private fun ink(b: Bitmap) = (300..450 step 3).sumOf { y -> (80..670 step 3).count { x -> Color.red(b.getPixel(x, y)) < 90 } }

    @Test fun theSignedHeightIsShownAsTheSourceGivesIt() {
        // Every PocketGPSWorld height, 5ft 6in to 16ft 9in in 3 inch steps, comes back exactly.
        for (inches in 66..201 step 3) {
            val name = "PGW Bridge - ${inches / 12}ft" + if (inches % 12 > 0) " ${inches % 12}in" else ""
            assertEquals("${inches / 12}-${inches % 12}\"", BridgeSignPainter.figures(name).single().first)
        }
    }

    @Test fun metresStayMetres() {
        assertEquals(listOf("4.", "1m"), BridgeSignPainter.figures("NR Bridge - 4.1m").map { it.first })
        assertEquals(listOf("3", "m"), BridgeSignPainter.figures("NR Bridge - 3m").map { it.first })
        assertTrue(ink(sign("NR Bridge - 4.1m")) > 100)
    }

    @Test fun oneDesignAndOnlyTheFiguresChange() {
        val a = sign("PGW Bridge - 13ft 6in"); val b = sign("PGW Bridge - 9ft 9in"); val none = sign("PGW Unknown Height")
        for (s in listOf(a, b, none)) {
            assertEquals(0, Color.alpha(s.getPixel(5, 5)))
            assertEquals(BridgeSignPainter.RED, s.getPixel(375, 30))
            assertEquals(Color.BLACK, s.getPixel(375, 120)); assertEquals(Color.BLACK, s.getPixel(375, 630))
            assertEquals(Color.WHITE, s.getPixel(375, 250))
        }
        assertFalse(a.sameAs(b))
        assertEquals("no height, no figures", 0, ink(none))
        // Each digit leaves its mark: none is missing from the alphabet.
        for (d in 0..9) assertTrue("$d", ink(sign("Bridge - 1${d}ft")) > ink(sign("Bridge - 1ft")) + 100)
    }

    @Test fun theOldBitmapsGoUnlessASetStillUsesOne() {
        val dir = File(app.filesDir, "icons").apply { mkdirs() }
        for (n in listOf("imp_bridge___10ft", "imp_bridge___11ft", "imp_unknown_height_pgpsw", "imp_schools")) File(dir, "$n.png").writeText("x")
        assertEquals(2, icons.removeOldPgwIcons(setOf("user:imp_bridge___11ft")))
        assertEquals(setOf("imp_bridge___11ft.png", "imp_schools.png"), dir.list()!!.toSet())
    }
}
