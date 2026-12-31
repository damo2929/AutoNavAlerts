// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.core.geo

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Northern Ireland's border (DESIGN.md §13.5): the bounding-box reject, and places near the border on each side. */
class NorthernIrelandEdgeTest {
    @Test
    fun outsideTheBoxIsRejectedBeforeTheRing() {
        assertFalse(NorthernIreland.contains(53.86, -6.5))   // just south of the box
        assertFalse(NorthernIreland.contains(55.46, -6.5))   // just north
        assertFalse(NorthernIreland.contains(54.6, -8.19))   // just west
        assertFalse(NorthernIreland.contains(54.6, -5.06))   // just east
        assertFalse(NorthernIreland.contains(0.0, 0.0))
    }

    @Test
    fun placesEitherSideOfTheBorder() {
        assertTrue(NorthernIreland.contains(54.350, -6.654))  // Armagh
        assertTrue(NorthernIreland.contains(54.600, -7.300))  // Omagh
        assertTrue(NorthernIreland.contains(55.204, -6.241))  // Ballycastle
        assertTrue(NorthernIreland.contains(54.105, -6.260))  // Warrenpoint-side of Carlingford Lough
        assertFalse(NorthernIreland.contains(54.249, -6.968)) // Monaghan
        assertFalse(NorthernIreland.contains(53.977, -6.718)) // Carrickmacross
        assertFalse(NorthernIreland.contains(55.133, -7.453)) // Buncrana, Inishowen
        assertFalse(NorthernIreland.contains(54.300, -8.000)) // Leitrim, inside the box
    }
}
