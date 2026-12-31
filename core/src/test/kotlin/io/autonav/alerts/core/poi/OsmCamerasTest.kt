// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.core.poi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/** OpenStreetMap's cameras as read from its server (DESIGN.md §6.8), with made-up ones: the direction (hard rule 1), the limits, and an answer cut short. */
class OsmCamerasTest {
    private fun node(id: Int, lat: Double, lon: Double, vararg tags: Pair<String, String>) =
        """<node id="$id" lat="$lat" lon="$lon">${tags.joinToString("") { (k, v) -> """<tag k="$k" v="$v"/>""" }}</node>"""
    private fun camera(id: Int, lat: Double, lon: Double, vararg tags: Pair<String, String>) = node(id, lat, lon, "highway" to "speed_camera", *tags)
    private fun way(id: Int, points: List<Pair<Double, Double>>, vararg tags: Pair<String, String>) =
        """<way id="$id">${points.joinToString("") { """<nd ref="1" lat="${it.first}" lon="${it.second}"/>""" }}${tags.joinToString("") { (k, v) -> """<tag k="$k" v="$v"/>""" }}</way>"""
    private fun read(vararg parts: String) = OsmCameras.read("""<?xml version="1.0"?><osm version="0.6"><meta osm_base="2027-01-02T03:04:05Z"/>${parts.joinToString("")}</osm>""".byteInputStream())
    private fun OsmCameras.Answer.of(key: String) = kinds.filter { it.key.substringBefore('-') == key }.flatMap { it.points }

    /** North on the left at [lon], south [apart] degrees of longitude to the right of it: a dual carriageway. */
    private fun dual(lon: Double, apart: Double) = way(1, listOf(52.0 to lon, 52.01 to lon), "highway" to "trunk", "oneway" to "yes", "ref" to "A1", "name" to "Made Up Way") +
        way(2, listOf(52.01 to lon + apart, 52.0 to lon + apart), "highway" to "trunk", "oneway" to "yes", "ref" to "A1")

    @Test fun theDirectionACameraFacesIsNeverUsed() {
        // Beside the northbound side, but facing south; the other side is 21 m off.
        val a = read(camera(10, 52.005, -1.00003, "direction" to "180", "maxspeed" to "50 mph"), dual(-1.0, 0.0003))
        assertEquals("2027-01-02", a.date)
        a.of("fixed").single().run {
            assertEquals(0f, bearing); assertEquals(DirectionType.ONE_WAY, dirType); assertEquals(50, speed); assertEquals(SpeedUnit.MPH, speedUnit); assertEquals("A1 Made Up Way", name)
        }
        // On an ordinary road the tag says nothing about the traffic.
        read(camera(10, 52.005, -1.00003, "direction" to "180"), way(1, listOf(52.0 to -1.0, 52.01 to -1.0), "highway" to "primary"))
            .of("unknown").single().run { assertEquals(DirectionType.ANY, dirType); assertNull(bearing) }
        // Nor between two carriageways too close to tell apart.
        assertEquals(1, read(camera(10, 52.005, -0.99995), dual(-1.0, 0.0001)).of("unknown").size)
    }

    @Test fun anEnforcementRelationSaysTheWayAndWhatItIs() {
        val road = way(1, listOf(52.0 to -1.0, 52.01 to -1.0), "highway" to "primary")
        val a = read(
            camera(10, 52.005, -1.00003), node(11, 52.007, -1.0), node(12, 52.004, -1.0),
            """<relation id="5"><member type="node" ref="10" role="device"/><member type="node" ref="11" role="from"/><member type="node" ref="12" role="to"/><tag k="enforcement" v="average_speed"/><tag k="maxspeed" v="40 mph"/></relation>""", road,
        )
        a.of("average").single().run { assertEquals(180f, bearing); assertEquals(40, speed) }
        assertEquals(DirectionType.BOTH, read(camera(10, 52.005, -1.00003, "direction" to "both"), road).of("fixed").single().dirType)
    }

    @Test fun aLimitNoRoadHasLeavesTheCameraOut() {
        assertEquals(30, OsmCameras.mph("30 mph")); assertEquals(50, OsmCameras.mph("50mph"))
        assertEquals("km/h to OpenStreetMap", 40, OsmCameras.mph("64")); assertEquals(50, OsmCameras.mph("80"))
        assertNull("more likely a slip than km/h", OsmCameras.mph("40")); assertNull(OsmCameras.mph("Variable")); assertNull(OsmCameras.mph(""))
        assertEquals(0, read(camera(10, 52.0, -1.0, "maxspeed" to "96 mph"), camera(11, 52.1, -1.0, "maxspeed" to "5 mph")).count)
        assertEquals("one for bus lanes, one gone", 0, read(camera(10, 52.0, -1.0, "note" to "Bus lane camera"), camera(11, 52.1, -1.0, "active" to "no")).count)
        assertEquals("one for each lane", 1, read(camera(10, 52.0, -1.0), camera(11, 52.0001, -1.0)).count)
    }

    @Test fun anAnswerCutShortIsRefused() {
        assertThrows(IllegalStateException::class.java) { read(camera(10, 52.0, -1.0), "<remark> runtime error: Query timed out </remark>") }
        assertThrows(Exception::class.java) { OsmCameras.read("<osm><node id=\"1\" lat=\"52\"".byteInputStream()) }
    }
}
