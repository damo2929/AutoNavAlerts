// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.core.alerts

import io.autonav.alerts.core.geo.Geo
import io.autonav.alerts.core.geo.LatLngPoint
import io.autonav.alerts.core.poi.DirectionType
import io.autonav.alerts.core.poi.ZoneRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos

/**
 * Free drive follows the road ahead (DESIGN.md §11 step 4, owner 2026-10-23): a camera on a road
 * running beside ours, facing our way, must not alert. Positions are metres
 * north/east of 53.05°N, 0.05°E.
 */
class RoadAheadTest {
    private val baseLat = 53.05
    private val baseLon = 0.05
    private val metresPerDegLat = 111_195.0
    private fun latAt(northM: Double) = baseLat + northM / metresPerDegLat
    private fun lonAt(eastM: Double) = baseLon + eastM / (metresPerDegLat * cos(Math.toRadians(baseLat)))

    /** Our road, due north on east = 0 to 1.5 km, from a car at [northM]. */
    private fun ahead(northM: Double) = RoadAheadMatcher(listOf(LatLngPoint(latAt(northM), lonAt(0.0)), LatLngPoint(latAt(1_500.0), lonAt(0.0))))

    @Test
    fun matcherMeasuresFromTheRoadAndSaysNothingPastIt() {
        val m = ahead(50.0)
        assertEquals(0.0, m.distanceToRouteM(latAt(800.0), lonAt(0.0))!!, 1.0)
        assertEquals(120.0, m.distanceToRouteM(latAt(800.0), lonAt(120.0))!!, 1.0)
        // The road ends 1450 m from the car: beyond it there's no answer, so the corridor applies.
        assertNull(m.distanceToRouteM(latAt(1_800.0), lonAt(0.0)))
    }

    private fun mobile(northM: Double, eastM: Double) = AlertPoi(
        1, latAt(northM), lonAt(eastM), DirectionType.ONE_WAY, 0f, 30 * Geo.MPS_PER_MPH, ZoneRole.NONE,
        AlertStage(true, DistanceMode.FIXED, 800), AlertStage(true, DistanceMode.FIXED, 300), true,
        sideToleranceM = 100.0,
    )

    /** Drives north on our road at 30 mph from 0 to [toM], with or without the road-ahead matcher. */
    private fun drive(followRoad: Boolean, poi: AlertPoi, toM: Double = 1_200.0): List<AlertEvent> {
        val engine = AlertEngine()
        val out = ArrayList<AlertEvent>()
        val mps = 30 * Geo.MPS_PER_MPH
        var pos = 0.0
        var t = 0L
        while (pos <= toM) {
            val matcher = if (followRoad) ahead(pos) else null
            out += engine.onFix(Fix(latAt(pos), lonAt(0.0), mps, 0.0, t), listOf(poi), matcher)
            pos += mps * 0.2; t += 200
        }
        return out
    }

    @Test
    fun mobileCameraOnAParallelRoadIsSilentInFreeDrive() {
        val beside = mobile(northM = 1_000.0, eastM = 120.0)
        // The bug (bench, 2026-10-23): with the straight corridor alone it alerted.
        assertTrue(drive(false, beside).isNotEmpty())
        // Following the road ahead, 120 m off it is over the mobile 100 m tolerance: silent.
        assertTrue(drive(true, beside).isEmpty())
    }

    @Test
    fun mobileCameraOnOurRoadStillGivesAllThreeStages() {
        val events = drive(true, mobile(northM = 1_000.0, eastM = 30.0))
        assertEquals(listOf(AlertKind.FIRST, AlertKind.SECOND, AlertKind.PASSING), events.map { it.kind })
    }
}
