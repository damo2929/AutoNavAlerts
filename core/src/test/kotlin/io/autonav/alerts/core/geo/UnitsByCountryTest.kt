// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.core.geo

import io.autonav.alerts.core.alerts.Units
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The units of the country the car is in (DESIGN.md §13.5). */
class UnitsByCountryTest {
    @Test fun milesInTheUkAndItsIslands() {
        for ((name, p) in mapOf(
            "London" to (51.507 to -0.128), "Dover" to (51.126 to 1.315), "Ramsgate" to (51.336 to 1.416), "Lowestoft" to (52.48 to 1.76),
            "Land's End" to (50.066 to -5.714), "Lizard" to (49.96 to -5.20), "Scilly" to (49.915 to -6.30), "Holyhead" to (53.31 to -4.63),
            "St Davids" to (51.88 to -5.27), "Stornoway" to (58.21 to -6.39), "Islay" to (55.63 to -6.19), "Campbeltown" to (55.42 to -5.61),
            "Lerwick" to (60.155 to -1.145), "Peterhead" to (57.51 to -1.78), "Douglas, Isle of Man" to (54.15 to -4.48),
            "Belfast" to (54.597 to -5.930), "Newry" to (54.176 to -6.338), "Strabane" to (54.827 to -7.463),
            "St Helier" to (49.184 to -2.106), "St Peter Port" to (49.455 to -2.536), "Alderney" to (49.714 to -2.205),
        )) assertEquals(name, Units.IMPERIAL, UnitsByCountry.at(p.first, p.second))
    }

    @Test fun kilometresInTheRestOfEurope() {
        for ((name, p) in mapOf(
            "Dublin" to (53.350 to -6.260), "Dundalk" to (54.004 to -6.404), "Lifford" to (54.834 to -7.482), "Malin Head" to (55.38 to -7.37),
            "Rosslare" to (52.25 to -6.34), "Calais" to (50.95 to 1.86), "Cap Gris-Nez" to (50.87 to 1.585), "Boulogne" to (50.726 to 1.61),
            "Cherbourg" to (49.64 to -1.62), "Cap de la Hague" to (49.722 to -1.94), "Carteret" to (49.37 to -1.79), "Ostend" to (51.23 to 2.92),
            "Gibraltar" to (36.14 to -5.35), "Berlin" to (52.52 to 13.40),
        )) assertEquals(name, Units.METRIC, UnitsByCountry.at(p.first, p.second))
    }

    @Test fun unknownOutsideEurope() {
        assertNull(UnitsByCountry.at(40.7, -74.0))
        assertNull(UnitsByCountry.at(0.0, 0.0))
    }

    @Test fun aBorderIsCrossedOnlyAfterTenSecondsOnTheOtherSide() {
        val newry = 54.176 to -6.338
        val dundalk = 54.004 to -6.404
        val u = UnitsByCountry()
        fun at(p: Pair<Double, Double>, s: Int) = u.onFix(p.first, p.second, 1_000_000L + s * 1_000)
        assertEquals("the first fix counts at once", Units.IMPERIAL, at(newry, 0))
        assertEquals(Units.IMPERIAL, at(dundalk, 1))
        assertEquals("weaving back starts the wait again", Units.IMPERIAL, at(newry, 9))
        assertEquals(Units.IMPERIAL, at(dundalk, 10))
        assertEquals(Units.IMPERIAL, at(dundalk, 19))
        assertEquals(Units.METRIC, at(dundalk, 20))
    }
}
