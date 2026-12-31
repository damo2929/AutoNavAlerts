// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.core.nav

import io.autonav.alerts.core.geo.Geo
import io.autonav.alerts.core.geo.LatLngPoint
import io.autonav.alerts.core.nav.RouteZones.Zone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The charging zones a route goes through (DESIGN.md §6.6 "Told on the route"). A made-up town: a zone 1 km square inside a ring road. */
class RouteZonesTest {
    private fun at(east: Double, north: Double) = LatLngPoint(52.0 + north / Geo.METRES_PER_DEG_LAT, -1.3 + east / Geo.metresPerDegLon(52.0))
    private fun road(vararg p: Pair<Int, Int>) = p.map { (e, n) -> at(e.toDouble(), n.toDouble()) }
    private fun zone(name: String, north: Int = 0) =
        Zone(name, ZoneOutlines.Zone(name, "Made up", null, "", listOf(road(-500 to north - 500, 500 to north - 500, 500 to north + 500, -500 to north + 500))))
    private val zone = zone("Ashbridge Clean Air Zone")
    private fun names(route: List<LatLngPoint>, vararg z: Zone = arrayOf(zone)) = RouteZones.onRoute(route, z.asList()).map { it.name }

    @Test fun aRouteThroughAZoneOrIntoItIsTold() {
        assertEquals(listOf(zone.name), names(road(0 to -2_000, 0 to 2_000)))
        assertEquals("ending inside", listOf(zone.name), names(road(0 to -2_000, 0 to 0)))
        assertEquals("starting inside", listOf(zone.name), names(road(0 to 0, 0 to 2_000)))
    }

    /** The ring road is the boundary, and free; so is a road that only brushes it. */
    @Test fun aRouteRoundTheZoneIsNot() {
        assertEquals(emptyList<String>(), names(road(0 to -2_000, 0 to -500, 500 to -500, 500 to 500, 0 to 500, 0 to 2_000)))
        assertEquals(emptyList<String>(), names(road(490 to -2_000, 490 to 2_000)))
        assertEquals(listOf(zone.name), names(road(480 to -2_000, 480 to 2_000)))
    }

    @Test fun theDistanceIsToTheWayInAlongTheRoute() {
        assertEquals(1_000.0 + 1_515.0, RouteZones.onRoute(road(-1_000 to -2_000, 0 to -2_000, 0 to 2_000), listOf(zone)).single().alongM, 10.0)
    }

    @Test fun severalZonesComeInTheOrderTheyAreMet() {
        val far = zone("Brackley Congestion Charge", north = 5_000)
        val on = RouteZones.onRoute(road(0 to -2_000, 0 to 8_000), listOf(far, zone))
        assertEquals(listOf(zone.name to false, far.name to true), on.map { it.name to it.congestionCharge })
        assertEquals(listOf(far.name, zone.name), names(road(0 to 8_000, 0 to -2_000), far, zone))
    }

    /** §6.6: only an electric car is spared, and never a congestion charge. */
    @Test fun anElectricCarIsToldOnlyOfACongestionCharge() {
        val charge = zone("Brackley Congestion Charge").outline
        assertEquals(listOf(true, false, true, true), listOf(zone.outline.tells(false), zone.outline.tells(true), charge.tells(false), charge.tells(true)))
    }

    @Test fun tooLittleToGoOnIsNoZone() {
        assertTrue(names(emptyList()).isEmpty())
        assertTrue(names(road(0 to 0)).isEmpty())
    }
}
