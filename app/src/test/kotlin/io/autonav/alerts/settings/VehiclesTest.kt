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
}
