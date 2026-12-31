// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.alerts

import io.autonav.alerts.core.alerts.DistanceMode
import io.autonav.alerts.core.poi.DirectionType
import io.autonav.alerts.core.poi.SpeedUnit
import io.autonav.alerts.data.PoiEntity
import io.autonav.alerts.data.PoiSetEntity
import io.autonav.alerts.data.PoiSourceType
import io.autonav.alerts.data.StageCols
import org.junit.Assert.assertEquals
import org.junit.Test

/** The 1st and 2nd alerts are worked backwards from the final one by fixed times, whatever a set has stored (DESIGN.md §11.1). */
class LeadSliderResolveTest {
    @Test fun resolveGivesTheFixedTimesAndKeepsTheSetsFloors() {
        val set = PoiSetEntity(
            id = 3, name = "Gatso 30", source = PoiSourceType.FILE, format = "OV2:gatso_30",
            defaultIconId = "builtin:camera_fixed", firstTemplate = "{category}", secondTemplate = "{category}", passingTemplate = "{category}",
            firstAlert = StageCols(true, DistanceMode.TIME, 242, 30), secondAlert = StageCols(true, DistanceMode.TIME, 142, 7),
            lastUpdated = 0L,
        )
        val poi = PoiEntity(
            id = 7, setId = 3, categoryId = null, lat = 51.0, lon = -1.0, name = null, speedLimit = 30, speedUnit = SpeedUnit.MPH,
            directionType = DirectionType.ONE_WAY, bearing = 90f, gridCell = 0L,
        )
        val r = AlertCoordinator.resolve(poi, set, null)
        assertEquals(15.0, r.alert.first.seconds!!, 0.0)
        assertEquals(7.5, r.alert.second.seconds!!, 0.0)
        assertEquals(242, r.alert.first.metres)
        assertEquals(142, r.alert.second.metres)
        assertEquals(true, r.alert.soundOn)
        // A distance stage stays as the set has it.
        val fixed = AlertCoordinator.resolve(poi, set.copy(firstAlert = StageCols(true, DistanceMode.FIXED, 500, null)), null).alert.first
        assertEquals(500.0, fixed.triggerMetres(31.3), 0.0)
    }
}
