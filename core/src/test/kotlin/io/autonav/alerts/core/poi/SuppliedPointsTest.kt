// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.core.poi

import io.autonav.alerts.core.alerts.AlertTemplateRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The lists that come with the app (DESIGN.md §6.5b, §6.7). */
class SuppliedPointsTest {
    @Test fun everyKindIsThereWithItsSignAndPlausiblePlaces() {
        val kinds = SuppliedPoints.NETWORK_RAIL.read()
        assertEquals(listOf("barriers", "half", "gates", "open"), kinds.map { it.key })
        assertEquals(listOf("crossing_gate", "crossing_gate", "crossing_gate", "crossing_open"), kinds.map { it.sign })
        assertEquals(1418, kinds.sumOf { it.points.size })
        assertTrue(kinds.flatMap { it.points }.all { it.lat in 49.8..60.9 && it.lon in -8.7..1.9 && !it.name.isNullOrBlank() && it.bearing == null })
        assertTrue(SuppliedPoints.NETWORK_RAIL.date()!!.matches(Regex("""\d{4}-\d\d-\d\d, fetched \d{4}-\d\d-\d\d · [0-9a-f]{8}""")))
    }

    @Test fun heritageRailwaysAreAListOfTheirOwn() {
        val kinds = SuppliedPoints.HERITAGE.read()
        assertEquals(listOf(70, 38, 44), kinds.map { it.points.size })
        assertTrue(kinds.all { it.name.startsWith("OSM Heritage level crossing") })
        // None twice: neither in Network Rail's list, nor once for each track.
        fun near(a: ImportRow, b: ImportRow, m: Double) = io.autonav.alerts.core.geo.Geo.distanceM(a.lat, a.lon, b.lat, b.lon) < m
        val all = kinds.flatMap { it.points }
        val official = SuppliedPoints.NETWORK_RAIL.read().flatMap { it.points }
        assertTrue(all.none { a -> official.any { near(a, it, 39.0) } || all.any { it !== a && near(a, it, 24.0) } })
    }

    @Test fun theListsNameIsNotSpoken() {
        assertEquals("Heritage level crossing now", AlertTemplateRenderer.heightsInWords("OSM Heritage level crossing now"))
        assertEquals("Level crossing with barriers now", AlertTemplateRenderer.heightsInWords("NR Level crossing with barriers now"))
        assertEquals("NR Something else", AlertTemplateRenderer.heightsInWords("NR Something else"))
    }

    @Test fun networkRailsBridgesHaveOneEntryEachWithItsHeight() {
        // The file isn't in the repository (no permission yet), so a clone has nothing to check.
        org.junit.Assume.assumeTrue(SuppliedPoints.NETWORK_RAIL_BRIDGES.date() != null)
        val kinds = SuppliedPoints.NETWORK_RAIL_BRIDGES.read()
        assertTrue(kinds.sumOf { it.points.size } in 3500..4500)
        assertTrue(kinds.all { it.name.startsWith("NR Bridge - ") && BridgeHeight.parseCm(it.name)!! in 100..600 })
        val bridges = kinds.flatMap { it.points }.map { Regex("""\((\S+?/.+?) span""").find(it.name!!)!!.groupValues[1] }
        assertEquals("one a bridge", bridges.size, bridges.toSet().size)
        for (k in kinds) {
            val cm = BridgeHeight.parseCm(k.name)!!
            assertEquals(k.name, "bridge", k.sign)
            assertTrue("${k.name}: too tall", BridgeHeight.alerts(cm, cm + 1))
            assertTrue("${k.name}: well under it", !BridgeHeight.alerts(cm, cm - 50))
            assertTrue(k.name, AlertTemplateRenderer.heightsInWords(k.name).startsWith("Bridge"))
            assertTrue(k.name, k.points.isNotEmpty() && k.points.all { it.lat in 49.8..60.9 && it.lon in -8.7..1.9 })
        }
    }

    private class B(override val lat: Double, val official: Boolean, val cm: Int?, override val lon: Double = -1.0, val name: String = cm?.let { "Bridge - ${it / 100.0}m" } ?: "Unknown Height") : io.autonav.alerts.core.geo.LatLngLike
    private fun kept(vararg b: B) = BridgeHeight.onePerPlace(b.toList(), { BridgeHeight.rank(it.name, it.official) }, { it.cm }).map { it.cm }

    @Test fun onePlaceHasOneBridgeTheOfficialOneThenTheLowest() {
        assertEquals("official, though higher", listOf(420), kept(B(52.0, false, 300), B(52.00015, true, 420)))
        assertEquals("two viaducts side by side", listOf(400), kept(B(52.0, true, 420), B(52.00004, true, 400)))
        assertEquals("over a cell's edge", listOf(400), kept(B(51.99995, true, 400), B(52.00005, true, 400, -1.00005)))
        assertEquals("a known height before none", listOf(400), kept(B(52.0, false, null), B(52.0, false, 400)))
        assertEquals("another place", listOf(420, 300), kept(B(52.0, true, 420), B(52.0004, false, 300)))
    }

    @Test fun aRangeOfHeightsGivesWayToAHeight() {
        fun range(cm: Int?, name: String) = B(52.0, true, cm, name = name)
        val between = range(404, "TfL Bridge - Between 13ft 3in and 14ft 9in")
        assertEquals(listOf(430), kept(between, B(52.0, true, 430)))
        assertEquals("official, so before PocketGPSWorld's", listOf(404), kept(between, B(52.0, false, 430)))
        assertEquals("but not one with none", listOf(404), kept(between, B(52.0, false, null)))
        assertEquals("one with no height gives way to it", listOf(430), kept(range(null, "TfL Bridge - Up to 9ft 10in"), B(52.0, false, 430)))
        assertEquals("its lowest", 404, BridgeHeight.parseCm(between.name))
        assertEquals("could be any lower", null, BridgeHeight.parseCm("TfL Bridge - Up to 9ft 10in"))
    }

    @Test fun theFourOpenBridgeListsAreThere() {
        val counts = mapOf(SuppliedPoints.HIGHLAND_BRIDGES to 48, SuppliedPoints.PERTH_BRIDGES to 22, SuppliedPoints.NI_BRIDGES to 88, SuppliedPoints.LONDON_BRIDGES to 862, SuppliedPoints.LONDON_TUNNELS to 11)
        for ((list, n) in counts) {
            val kinds = list.read()
            assertEquals(list.name, n, kinds.sumOf { it.points.size })
            assertTrue(list.name, kinds.all { it.sign == "bridge" && (BridgeHeight.parseCm(it.name) != null || "Up to" in it.name) })
            assertTrue("whose it is isn't spoken", kinds.all { AlertTemplateRenderer.heightsInWords(it.name).startsWith(if (list == SuppliedPoints.LONDON_TUNNELS) "Tunnel" else "Bridge") })
        }
    }

    @Test fun aTunnelHasItsPublishedHeightAndTheWayIn() {
        val tunnels = SuppliedPoints.TUNNELS.read()
        assertEquals(
            mapOf("Rotherhithe Tunnel" to 198, "Mersey Queensway Tunnel" to 390, "Blackwall Tunnel" to 396, "Dartford west Tunnel" to 480,
                "Tyne Tunnel" to 488, "Mersey Kingsway Tunnel" to 500, "Dartford east Tunnel" to 503, "Silvertown Tunnel" to 503),
            tunnels.associate { it.key.substringAfter('/') to BridgeHeight.parseCm(it.name) },
        )
        assertEquals(setOf("Transport for London", "Merseytravel", "TT2, Tyne Tunnels", "UK legislation"), tunnels.map { SuppliedPoints.TUNNELS.card(it.key) }.toSet())
        assertEquals("the same card as London's own list", "Transport for London", SuppliedPoints.LONDON_TUNNELS.card("Up to 9ft 10in"))
        val all = tunnels.flatMap { it.points }
        assertTrue("told only on the way in", all.all { it.dirType == DirectionType.ONE_WAY && it.bearing!! in 0f..359f })
        assertEquals("one for each tunnel under the Thames at Dartford", 2, all.count { "Dartford" in it.name!! })
        assertEquals("Blackwall both ways at its lower height", listOf(true, false), all.filter { "Blackwall" in it.name!! }.map { it.bearing!! !in 90f..270f })
    }

    @Test fun aHeightInMetresIsRead() {
        assertEquals(410, BridgeHeight.parseCm("NR Bridge - 4.1m"))
        assertEquals(411, BridgeHeight.parseCm("NR Bridge - 13ft 6in"))
        assertEquals(null, BridgeHeight.parseCm("PGW Unknown Height"))
        assertEquals("Bridge 13 foot 6 inches now", AlertTemplateRenderer.heightsInWords("NR Bridge - 13ft 6in now").replace(" - ", " "))
    }

    /** OpenStreetMap's cameras (DESIGN.md §6.8): a way for every one but those in the set that says it isn't known. */
    @Test fun openStreetMapsCamerasSayTheWayOrThatItIsNotKnown() {
        val kinds = SuppliedPoints.OSM_CAMERAS.read()
        assertEquals(listOf("fixed", "average", "redlight", "redlight_speed", "unknown"), kinds.map { it.key.substringBefore('-') }.distinct())
        // A set for each limit, every camera in it with that limit (owner, 2026-12-31).
        for (k in kinds) assertTrue(k.name, k.points.all { k.name.endsWith(if (it.speed == null) " · limit not known" else " · ${it.speed} mph") })
        val (unknown, known) = kinds.partition { OsmCameras.isUnknown(it.key) }
        assertTrue(known.flatMap { it.points }.all { it.dirType != DirectionType.ANY && it.bearing!! in 0f..359f })
        assertTrue(unknown.flatMap { it.points }.all { it.dirType == DirectionType.ANY && it.bearing == null })
        assertTrue("some watch both ways", known.flatMap { it.points }.any { it.dirType == DirectionType.BOTH })
        val limits = kinds.flatMap { it.points }.filter { it.speed != null }
        assertTrue(limits.size > 1_500 && limits.all { it.speed!! in 20..70 && it.speed!! % 10 == 0 && it.speedUnit == SpeedUnit.MPH })
        assertEquals("OpenStreetMap cameras", SuppliedPoints.OSM_CAMERAS.card("fixed"))
    }
}
