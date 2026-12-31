// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.nav

import com.mapbox.api.directions.v5.models.DirectionsRoute
import com.mapbox.geojson.Point
import io.autonav.alerts.core.geo.Geo
import io.autonav.alerts.core.geo.LatLngPoint
import io.autonav.alerts.nav.RouteInfo.Traffic
import io.autonav.alerts.nav.RouteRequest.driver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a route request says and what a preview row shows (DESIGN.md §8.3a, §19.6). */
class MapboxRoutesTest {
    private fun options(heading: Double? = 90.0, choices: Set<RouteOption> = setOf(RouteOption.TOLLS), height: Int? = 171) =
        RouteRequest.options(Point.fromLngLat(-1.5, 52.5), heading, Point.fromLngLat(-1.4, 52.6), choices, height, "en")

    @Test fun theRequestCarriesTheDriversChoices() {
        val o = options()
        assertEquals("driving-traffic", o.profile())
        assertEquals(listOf(-1.5 to 52.5, -1.4 to 52.6), o.coordinatesList().map { it.longitude() to it.latitude() })
        assertEquals("toll,unpaved", o.exclude())
        assertEquals("metres, the safety height already in it", 1.71, o.maxHeight()!!, 1e-9)
        assertEquals(true, o.alternatives())
        assertEquals("one instruction a roundabout", false, o.roundaboutExits())
        assertEquals("90,45;", o.bearings())
        assertTrue("for the row's delay and queue", o.annotationsList()!!.containsAll(listOf("freeflow_speed", "congestion_numeric")))
    }

    @Test fun whatIsNotSetIsNotSentButUnpavedRoadsAreAlwaysAvoided() {
        val o = options(heading = null, choices = emptySet(), height = null)
        assertEquals("unpaved", o.exclude()); assertNull(o.include()); assertNull(o.maxHeight()); assertNull(o.bearings())
    }

    /** Every one Mapbox lists for live traffic, by its own name (DESIGN.md §19.6). */
    @Test fun everyRouteOptionIsSent() {
        val o = options(choices = RouteOption.entries.toSet())
        assertEquals("toll,motorway,ferry,tunnel,cash_only_tolls,country_border,state_border,unpaved", o.exclude())
        assertEquals("hov2,hov3,hot", o.include())
    }

    @Test fun eachPageFitsTheCarsSixRows() {
        assertEquals(6, RouteOption.FIRST_PAGE.size + 1)
        assertEquals(5, RouteOption.SECOND_PAGE.size)
        assertEquals(RouteOption.entries, RouteOption.FIRST_PAGE + RouteOption.SECOND_PAGE)
    }

    @Test fun mapboxTakesNoHeightOverTenMetres() = assertEquals(10.0, options(height = 1_200).maxHeight()!!, 0.0)

    /** The reroute, and the second try when no road is high enough. */
    @Test fun aRerouteTakesTheChoicesAsTheyAreNow() {
        val again = options().driver(choices = emptySet(), heightCm = null)
        assertNull(again.maxHeight()); assertEquals("unpaved", again.exclude())
        assertEquals("the rest stays", options().annotations(), again.annotations())
    }

    /** A low bridge with no way round it (§19.6). */
    @Test fun withNoRoadHighEnoughItAsksOnceMoreWithoutTheHeightAndSaysSo() = kotlinx.coroutines.runBlocking {
        val found = GuidanceController.Answer.Routes(emptyList())
        val none = GuidanceController.Answer.None(offline = false)
        val offline = GuidanceController.Answer.None(offline = true)
        suspend fun run(height: Int?, vararg answers: GuidanceController.Answer): Triple<List<Int?>, GuidanceController.Answer, String?> {
            val asked = mutableListOf<Int?>()
            val (a, note) = GuidanceController.withHeight(height) { asked += it; answers[asked.size - 1] }
            return Triple(asked, a, note)
        }
        assertEquals("a way round: one request, no note", Triple(listOf(258), found, null), run(258, found))
        assertEquals(Triple(listOf(258, null), found, "No route found that avoids low bridges"), run(258, none, found))
        assertEquals("no road there at all", Triple(listOf(258, null), none, null), run(258, none, none))
        assertEquals("no connection says nothing about bridges", Triple(listOf(258), offline, null), run(258, offline))
        assertEquals("no height set", Triple(listOf(null), none, null), run(null, none))
    }

    @Test fun aRowsDelayAndQueueComeFromTheRoad() {
        // 1 km at the free 36 km/h (100 s), then 1 km that takes 400 s against a free 100 s.
        val r = DirectionsRoute.fromJson("""{"distance":2000,"duration":500,"legs":[{"distance":2000,"duration":500,"summary":"A999, B999","steps":[],
            "annotation":{"distance":[1000,1000],"duration":[100,400],"freeflow_speed":[36,36],"congestion_numeric":[5,80]}}]}""")
        val i = RouteInfo.of(r)
        assertEquals(RouteInfo(500, 2_000, freeFlowSeconds = 200, firstJamMeters = 1_000, description = "A999, B999"), i)
        assertEquals(Traffic.HEAVY, i.traffic)
        assertEquals(5, i.delayMinutes)
        val offline = RouteInfo.of(r, live = false)
        assertEquals("worked out without signal: no word about traffic", RouteInfo(500, 2_000, description = "A999, B999"), offline)
        assertEquals(Traffic.UNKNOWN, offline.traffic)
    }

    @Test fun aRouteWithNoSuchDataSaysSo() {
        val i = RouteInfo.of(DirectionsRoute.fromJson("""{"distance":2000,"duration":500,"legs":[{"summary":"","steps":[]}]}"""))
        assertEquals(RouteInfo(500, 2_000), i)
        assertEquals(Traffic.UNKNOWN, i.traffic)
        assertEquals(0, i.delayMinutes)
    }

    @Test fun trafficIsLightSomeOrHeavy() {
        fun t(seconds: Int, free: Int) = RouteInfo(seconds, 1, free).traffic
        assertEquals("under 3 minutes", Traffic.LIGHT, t(1_179, 1_000))
        assertEquals("under 10%", Traffic.LIGHT, t(7_900, 7_200))
        assertEquals(Traffic.SOME, t(2_499, 2_000))
        assertEquals(Traffic.HEAVY, t(2_500, 2_000))
        assertEquals("faster than free flow", Traffic.LIGHT, t(900, 1_000))
        assertEquals("a third of the way in", 20, RouteInfo(3_600, 60_000, firstJamMeters = 20_000).minutesToFirstJam)
    }

    @Test fun theSimulatorKeepsItsStepRoundABend() {
        val bend = listOf(LatLngPoint(52.5, -1.5), LatLngPoint(52.5009, -1.5), LatLngPoint(52.5009, -1.4985))
        val at = RouteSimulator.positions(bend, stepM = 15.0).toList()
        assertEquals(bend.first(), at.first().first)
        assertEquals("it arrives", bend.last(), at.last().first)
        at.dropLast(1).zipWithNext().forEach { (a, b) -> assertTrue(Geo.distanceM(a.first.lat, a.first.lon, b.first.lat, b.first.lon) in 10.0..15.1) }
        assertEquals("north, then east", listOf(0, 90), at.map { it.second.toInt() / 10 * 10 }.distinct().map { if (it == 80) 90 else it })
    }
}
