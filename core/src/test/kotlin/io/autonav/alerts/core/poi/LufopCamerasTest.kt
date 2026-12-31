// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.core.poi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** `LufopCameras` on made-up zips of the file's layout (DESIGN.md §6.8a). JVM only. */
class LufopCamerasTest {
    @get:Rule val folder = TemporaryFolder()

    private fun zip(vararg files: Pair<String, String>): File = folder.newFile().also { f ->
        ZipOutputStream(f.outputStream()).use { z -> files.forEach { (n, text) -> z.putNextEntry(ZipEntry(n).apply { time = 1_790_000_000_000 }); z.write(text.toByteArray()) } }
    }

    @Test fun theBritishCamerasAreInSetsByTypeAndLimitAndAlertBothWays() {
        val a = LufopCameras.read(zip(
            "FRFixeFR50.csv" to "2.0, 48.0, \"FR Radar Fixe FR 50\"\n",
            "GBFixeGB30.csv" to "-1.5, 52.0, \"GB Radar Fixe GB 30\"\n-1.6, 52.1, \"GB Radar Fixe GB 30\"\n",
            // No public road's limit, then one with none that is 11 m from a camera already there, then one of its own.
            "GBFixeGB120.csv" to "-1.7, 52.2, \"GB Radar Fixe GB 120\"\n",
            "GBGBFixe.csv" to "-1.5, 52.0001, \"GB Radar GB Fixe\"\n-1.8, 52.3, \"GB Radar GB Fixe\"\n",
            "GBFeuRougeGB.csv" to "-1.9, 52.4, \"GB Radar Feu Rouge GB\"\n",
        ))
        assertEquals(listOf("fixed-30" to 2, "fixed-none" to 1, "redlight-none" to 1), a.kinds.map { it.key to it.points.size })
        assertEquals(listOf("Lufop Fixed camera · 30 mph", "Lufop Fixed camera · limit not known", "Lufop Red light camera · limit not known"), a.kinds.map { it.name })
        val p = a.kinds.first().points.first()
        assertEquals(52.0, p.lat, 0.0); assertEquals(-1.5, p.lon, 0.0); assertEquals(30, p.speed)
        assertTrue("no direction is given, so none is made up", a.kinds.flatMap { it.points }.all { it.dirType == DirectionType.ANY && it.bearing == null })
        assertEquals("the file's own", "2026-09-21", a.date)
        assertEquals("1 left out for a limit no public road has, 1 as the second of a pair, 0 not understood", a.notes)
    }

    @Test fun anotherFileIsRefused() {
        assertThrows(IllegalStateException::class.java) { LufopCameras.read(zip("FRFixeFR50.csv" to "2.0, 48.0, \"FR Radar Fixe FR 50\"")) }
        assertThrows(IllegalStateException::class.java) { LufopCameras.read(zip("GBFixeGB30.csv" to "lat;lon;name\n52.0;-1.5;Fixed")) }
    }
}
