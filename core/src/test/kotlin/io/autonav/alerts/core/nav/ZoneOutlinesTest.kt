// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.core.nav

import io.autonav.alerts.core.geo.Geo
import io.autonav.alerts.core.geo.LatLngPoint
import io.autonav.alerts.core.nav.RouteZones.Zone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The official outlines (DESIGN.md §6.6), by well-known public places in and out of each. No PocketGPSWorld data. */
class ZoneOutlinesTest {
    private val london = "London Congestion Charge"
    private fun deep(zone: String, lat: Double, lon: Double) = ZoneOutlines.zones.getValue(zone).depthM(LatLngPoint(lat, lon))
    private fun told(vararg p: Pair<Double, Double>) =
        RouteZones.onRoute(p.map { LatLngPoint(it.first, it.second) }, listOf(Zone(london, ZoneOutlines.zones.getValue(london)))).map { it.name }

    @Test fun theSevenZonesHoldTheirCityCentresAndNotTheirSuburbs() {
        val inAndOut = mapOf(
            london to ((51.5080 to -0.1281) to (51.4927 to -0.2239)), // Trafalgar Square; Hammersmith Broadway
            "Birmingham Clean Air Zone" to ((52.4797 to -1.9026) to (52.4508 to -1.9305)), // Victoria Square; the University
            "Bradford Clean Air Zone" to ((53.7922 to -1.7540) to (53.8008 to -1.5491)), // City Hall; Leeds
            "Bristol Clean Air Zone" to ((51.4538 to -2.5973) to (51.4479 to -2.6440)), // the Centre; Ashton Court (the A4 under the Suspension Bridge is in)
            "Sheffield Clean Air Zone" to ((53.3806 to -1.4702) to (53.4115 to -1.5000)), // Town Hall; Hillsborough
            "Edinburgh Low Emission Zone" to ((55.9500 to -3.1900) to (55.9730 to -3.1700)), // the Mound; Leith
            "Glasgow Low Emission Zone" to ((55.8611 to -4.2500) to (55.8724 to -4.2890)), // George Square; the University
        )
        assertEquals(inAndOut.keys, ZoneOutlines.zones.keys)
        inAndOut.forEach { (zone, places) ->
            val (inside, outside) = places
            assertTrue("$zone $inside", deep(zone, inside.first, inside.second) > RouteZones.OUTLINE_M)
            assertTrue("$zone $outside", deep(zone, outside.first, outside.second) < -60.0)
        }
    }

    /** The extension west of Park Lane ended in 2011: Kensington, Chelsea and Notting Hill. */
    @Test fun londonsOldWesternExtensionIsOut() {
        listOf(51.5009 to -0.1925, 51.4875 to -0.1690, 51.5090 to -0.1960).forEach { (lat, lon) -> assertTrue("$lat,$lon", deep(london, lat, lon) < 0) }
    }

    /** Owner, 2026-12-31: record where each came from, and that no PocketGPSWorld data was used. Outlines are whole, as published. */
    @Test fun theFileSaysWhereItCameFrom() {
        val text = ZoneOutlines::class.java.getResourceAsStream("/io/autonav/alerts/core/nav/zone-outlines.txt")!!.bufferedReader().readText()
        assertTrue("# No PocketGPSWorld data was used to build this file" in text)
        assertTrue("Open Government Licence v3.0" in text)
        ZoneOutlines.zones.values.forEach { z ->
            assertTrue(z.name, z.publisher.isNotBlank() && z.url.startsWith("https://"))
            assertTrue(z.url, "pocketgps" !in z.url.lowercase())
        }
        val corners = text.lines().filter { it.startsWith("ring\t") }.sumOf { it.count { c -> c == ',' } }
        assertEquals(1_153 + 2_569 + 12_674 + 2_245 + 2_216 + 188 + 1_609, corners)
    }

    /** The way in is on the road, just past the line; a car already inside, or passing by, has none. */
    @Test fun theWayInIsWhereTheRoadGoesIn() {
        val zone = ZoneOutlines.zones.getValue(london)
        fun way(vararg p: Pair<Double, Double>) = zone.wayIn(p.map { LatLngPoint(it.first, it.second) })
        val at = way(51.4927 to -0.2239, 51.5080 to -0.1281)!!
        assertEquals(RouteZones.OUTLINE_M + 5, zone.depthM(at), 6.0)
        assertNotNull(way(51.5009 to -0.1925, 51.5080 to -0.1281))
        assertNull("inside already", way(51.5080 to -0.1281, 51.4927 to -0.2239))
        assertNull("passing by", way(51.5009 to -0.1925, 51.4927 to -0.2239))
        assertNull(way(51.5009 to -0.1925))
    }

    @Test fun aRouteIsToldByTheOutlineAlone() {
        assertEquals(listOf(london), told(51.4927 to -0.2239, 51.5080 to -0.1281))
        assertEquals("Kensington to Hammersmith", emptyList<String>(), told(51.5009 to -0.1925, 51.4927 to -0.2239))
        assertEquals("starting inside", listOf(london), told(51.5080 to -0.1281, 51.4927 to -0.2239))
    }

    /** A made-up square with a hole: in the ring is in, in the hole and outside are out, by the distance to the nearest side. */
    @Test fun aHoleIsOutside() {
        fun at(e: Double, n: Double) = LatLngPoint(52.0 + n / Geo.METRES_PER_DEG_LAT, -1.3 + e / Geo.metresPerDegLon(52.0))
        fun square(half: Double) = listOf(at(-half, -half), at(half, -half), at(half, half), at(-half, half))
        val area = ZoneArea(at(0.0, 0.0), listOf(square(1_000.0), square(400.0)))
        fun depth(e: Double, n: Double) = area.depth(area.flat(at(e, n)))
        assertEquals(300.0, depth(700.0, 0.0), 1.0)
        assertEquals(-400.0, depth(0.0, 0.0), 1.0)
        assertEquals(-500.0, depth(0.0, 1_500.0), 1.0)
    }
}
