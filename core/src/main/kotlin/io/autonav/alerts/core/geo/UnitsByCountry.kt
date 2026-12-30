// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.core.geo

import io.autonav.alerts.core.alerts.Units
import io.autonav.alerts.core.osm.NorthernIreland

/**
 * The units of the country the car is in (DESIGN.md §13.5, owner 2026-12-30: "speed units should be worked out from the
 * country your in by GPS"): mph and miles in the UK, the Isle of Man and the Channel Islands, km/h and km in the rest of
 * Europe. Worked out on the phone, with no lookup.
 *
 * [onFix] waits [SETTLE_MS] on the other side before it changes over, so a road that weaves along the Irish border
 * doesn't flip the panel; the first fix counts at once. One instance per car session, one thread.
 */
class UnitsByCountry {
    private var here: Units? = null
    private var otherSinceMs = 0L

    /** The units for the place the car has settled in, or null where the app doesn't know (the driver's setting stays). */
    fun onFix(lat: Double, lon: Double, timeMs: Long): Units? {
        val now = at(lat, lon)
        when {
            now == here -> otherSinceMs = 0
            here == null -> { here = now; otherSinceMs = 0 }
            otherSinceMs == 0L -> otherSinceMs = timeMs
            timeMs - otherSinceMs >= SETTLE_MS -> { here = now; otherSinceMs = 0 }
        }
        return here
    }

    companion object {
        const val SETTLE_MS = 10_000L

        /**
         * Round Great Britain and the Isle of Man, through the sea all the way, so a few points are exact enough: lon,
         * lat in degrees. It passes between Dover and Calais and between Wales and Ireland; Northern Ireland, the only
         * land border, has its own ring.
         */
        private val GREAT_BRITAIN = listOf(
            -6.6 to 49.7, -1.0 to 50.3, 0.6 to 50.6, 1.35 to 50.93, 1.65 to 51.2, 2.2 to 52.5, 1.0 to 54.0, 0.0 to 59.5,
            0.0 to 61.2, -2.5 to 61.2, -9.5 to 59.0, -9.5 to 56.5, -7.2 to 55.75, -6.0 to 55.4, -5.5 to 54.6, -5.3 to 53.9,
            -5.6 to 52.0, -6.7 to 50.2,
        )

        /** The units on the signs at this place, or null outside Europe. */
        fun at(lat: Double, lon: Double): Units? = when {
            lat !in 34.0..72.0 || lon !in -25.0..45.0 -> null
            inGreatBritain(lat, lon) || NorthernIreland.contains(lat, lon) || (lat in 49.15..49.76 && lon in -2.75..-1.98) -> Units.IMPERIAL
            else -> Units.METRIC
        }

        /** Even-odd ray test. */
        private fun inGreatBritain(lat: Double, lon: Double): Boolean {
            var inside = false
            var (x0, y0) = GREAT_BRITAIN.last()
            for ((x, y) in GREAT_BRITAIN) {
                if ((y > lat) != (y0 > lat) && lon < (x0 - x) * (lat - y) / (y0 - y) + x) inside = !inside
                x0 = x; y0 = y
            }
            return inside
        }
    }
}
