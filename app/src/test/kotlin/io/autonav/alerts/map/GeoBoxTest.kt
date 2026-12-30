// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

/** What the map shows, whichever way it is turned (DESIGN.md §19.5; owner, 2026-12-30). */
class GeoBoxTest {
    /** The point [ahead] and [right] of a car at 53, -1.4 facing [heading], in metres. */
    private fun at(heading: Int, right: Double, ahead: Double): Pair<Double, Double> {
        val r = Math.toRadians(heading.toDouble())
        val north = ahead * cos(r) - right * sin(r)
        val east = ahead * sin(r) + right * cos(r)
        return 53.0 + north / 111_195 to -1.4 + east / (111_195 * cos(Math.toRadians(53.0)))
    }

    @Test fun aCameraAheadIsInsideOnEveryHeading() {
        for (heading in 0 until 360 step 5) {
            // The tilted map's ground: narrow by the car, wide far ahead.
            val box = GeoBox.around(listOf(at(heading, -900.0, 1_500.0), at(heading, 900.0, 1_500.0), at(heading, 230.0, -60.0), at(heading, -230.0, -60.0)))!!
            for (m in listOf(0.0, 70.0, 250.0, 1_000.0)) {
                val (lat, lon) = at(heading, 0.0, m)
                assertTrue("heading $heading, $m m ahead", lat in box.south..box.north && lon in box.west..box.east)
            }
        }
    }

    @Test fun overTheAntimeridianItGoesTheShortWay() =
        assertEquals(GeoBox(-1.0, 179.0, 1.0, -179.0), GeoBox.around(listOf(1.0 to 179.0, -1.0 to -179.0)))

    @Test fun nothingShownIsNoBox() = assertNull(GeoBox.around(emptyList()))
}
