// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Each vehicle's own height (DESIGN.md §6.5a): new ones need asking, known ones bring theirs back. Pure JVM. */
class VehiclesTest {
    @Test fun eachVehicleBringsItsOwnHeightBack() {
        val typedBefore = Vehicles.withHeight(AppSettings(), 150)
        assertFalse("no vehicle yet", typedBefore.vehicles.needsHeight)

        val car = Vehicles.connected(typedBefore, "Car")
        assertTrue("new, though a height is in use", car.vehicles.needsHeight)
        assertEquals("which stays until answered", 150, car.vehicleHeightCm)

        val van = Vehicles.withHeight(Vehicles.connected(Vehicles.withHeight(car, 162), "Van"), 260)
        assertFalse(van.vehicles.needsHeight)
        val back = Vehicles.connected(van, "Car")
        assertEquals(162, back.vehicleHeightCm)
        assertFalse(back.vehicles.needsHeight)
        assertEquals(260, Vehicles.connected(back, "Van").vehicleHeightCm)
    }

    @Test fun aVehicleWithNoNameAndOneNotToAskAbout() {
        val silent = Vehicles.connected(AppSettings(), "")
        assertTrue(silent.vehicles.needsHeight)
        val declined = Vehicles.withHeight(silent, 0)
        assertFalse(declined.vehicles.needsHeight)
        assertEquals(0, Vehicles.connected(Vehicles.withHeight(Vehicles.connected(declined, "Van"), 260), "").vehicleHeightCm)
    }

    /** Owner, 2026-12-31: "have a zoom level per car head unit" (DESIGN.md §19.5a). */
    @Test fun eachCarsScreenKeepsItsOwnZoom() {
        val small = "800x400@160"; val wide = "1785x690@240"
        val car = Vehicles("Car").withZoom(small, 15.0)
        assertEquals(15.0, car.zoom(small), 0.0)
        assertEquals("the same car, another head unit", DEFAULT_ZOOM, car.zoom(wide), 0.0)
        val van = car.copy(current = "Van")
        assertEquals("another car with that screen", DEFAULT_ZOOM, van.zoom(small), 0.0)
        assertEquals(15.0, van.withZoom(small, 14.0).copy(current = "Car").zoom(small), 0.0)
        // Cars that give no name: by their screens.
        val silent = Vehicles("").withZoom(small, 14.0).withZoom(wide, 16.0)
        assertEquals(listOf(14.0, 16.0), listOf(small, wide).map(silent::zoom))
        assertEquals("inside the map's own range", 17.5, silent.withZoom(small, 40.0).zoom(small), 0.0)
        assertEquals("the heights stay", 162, Vehicles.withHeight(AppSettings(vehicles = car), 162).vehicles.withZoom(small, 14.0).heights["Car"])
    }
}
