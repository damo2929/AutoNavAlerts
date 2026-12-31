// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.core.alerts

import io.autonav.alerts.core.geo.Geo
import io.autonav.alerts.core.geo.LatLngLike
import io.autonav.alerts.core.geo.LatLngPoint
import io.autonav.alerts.core.location.FixEstimator
import io.autonav.alerts.core.location.FixInput
import io.autonav.alerts.core.poi.importers.CsvImporter
import io.autonav.alerts.core.poi.importers.CsvProfile
import io.autonav.alerts.core.poi.importers.GpxImporter
import io.autonav.alerts.core.poi.ZoneRole
import java.io.File
import java.util.Random
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The scripted scenarios of `tools/scenario.sh`, all driven at once and without an emulator (DESIGN.md §15.1): the same
 * made-up cameras (`tools/scenarios`), read by the app's own importers, on the same roads (`roads.csv`), through the real
 * [FixEstimator], [RoadAheadMatcher] and [AlertEngine]. One thread a drive, each with its own engine, and time is
 * worked out, not waited for. The car screen, the voice, Mapbox's own road ahead and the car's feed still need the bench.
 * Hard rule 1, the camera direction rule, is held by the wrong-way drives.
 */
class ScenarioDrivesTest {
    /** One alert, [atM] along the drive; [distanceM] from the camera and at [speedMps]. */
    private data class Said(val camera: Int, val kind: AlertKind, val distanceM: Double, val atM: Double, val speedMps: Double)

    private class Drive(val name: String, val run: () -> Unit)

    private val folder = File("../tools/scenarios")
    private val roads = File(folder, "roads.csv").readLines().filter { it.startsWith("A61,") || it.startsWith("B6014,") }
        .map { it.split(',') }.groupBy({ it[0] }) { LatLngPoint(it[1].toDouble(), it[2].toDouble()) }
    private val a61 = roads.getValue("A61")
    private val b6014 = roads.getValue("B6014")

    private fun cameras(name: String, firstId: Long = 0): List<AlertPoi> {
        val rows = File(folder, "$name.gpx").inputStream().use { GpxImporter().parse(it).rows } +
            File(folder, "$name.csv").takeIf { it.exists() }?.bufferedReader()?.use {
                CsvImporter(CsvProfile(latCol = 0, lonCol = 1, nameCol = 2, speedCol = 3, bearingCol = 4, dirTypeCol = 5)).parse(it).rows
            }.orEmpty()
        assertTrue("no cameras in $name", rows.isNotEmpty())
        return rows.mapIndexed { i, r ->
            AlertPoi(firstId + i, r.lat, r.lon, r.dirType, r.bearing, r.speed?.let { it * Geo.MPS_PER_MPH }, ZoneRole.NONE, AlertStage.DEFAULT_FIRST, AlertStage.DEFAULT_SECOND, soundOn = true)
        }
    }

    /** The part of [road] from the point nearest [from] to the one nearest [to]. */
    private fun part(road: List<LatLngLike>, from: LatLngLike, to: LatLngLike): List<LatLngLike> {
        fun at(p: LatLngLike) = road.indices.minBy { Geo.distanceM(p.lat, p.lon, road[it].lat, road[it].lon) }
        return road.subList(at(from), at(to) + 1)
    }

    /**
     * Along [path], five fixes a second with [noiseM] of slow wander, after [parkedS] seconds stood still. The road ahead is
     * [first] up to [turnM] along, then [path]: before a turn the car's road goes straight on, as Mapbox has it (§19.6a).
     */
    private fun drive(
        cameras: List<AlertPoi>, path: List<LatLngLike>, noiseM: Double = 0.0, parkedS: Int = 0,
        first: List<LatLngLike> = path, turnM: Double = 0.0, mph: (LatLngLike) -> Double,
    ): List<Said> {
        val along = Geo.cumulativeM(path)
        val before = RoadAheadMatcher(first)
        val after = RoadAheadMatcher(path)
        val estimator = FixEstimator()
        val engine = AlertEngine()
        val random = Random(1)
        var north = 0.0
        var east = 0.0
        var s = 0.0
        var t = 0L
        val out = ArrayList<Said>()
        while (s < along.last()) {
            val i = along.indexOfLast { it <= s }.coerceAtMost(path.size - 2)
            val f = (s - along[i]) / (along[i + 1] - along[i])
            val here = LatLngPoint(path[i].lat + f * (path[i + 1].lat - path[i].lat), path[i].lon + f * (path[i + 1].lon - path[i].lon))
            north = 0.9 * north + sqrt(0.19) * noiseM * random.nextGaussian()
            east = 0.9 * east + sqrt(0.19) * noiseM * random.nextGaussian()
            val speed = if (t < parkedS * 1_000L) 0.0 else mph(here) * Geo.MPS_PER_MPH
            val lat = here.lat + north / Geo.METRES_PER_DEG_LAT
            val lon = here.lon + east / Geo.metresPerDegLon(here.lat)
            val e = estimator.onFix(FixInput(lat, lon, t, accuracyM = 5.0, speedMps = speed))
            val fix = Fix(lat, lon, e.speedMps, e.headingDeg, t, headingAccuracyDeg = e.headingAccuracyDeg)
            engine.onFix(fix, cameras, if (s < turnM) before else after).mapTo(out) { Said(it.poiId.toInt(), it.kind, it.distanceM, s, speed) }
            s += speed * 0.2
            t += 200
        }
        return out
    }

    private fun List<Said>.of(camera: Int) = filter { it.camera == camera }

    /** All three, in order, the last one 5 s before the camera and never under 50 yd (§11.1). */
    private fun allThree(said: List<Said>) {
        assertEquals("$said", STAGES, said.map { it.kind })
        val last = said.last()
        assertEquals("$said", maxOf(45.72, last.speedMps * 5), last.distanceM, 8.0)
    }

    private fun scenarios(): List<Drive> {
        val south = part(a61, CLAY, MID)
        val junction = part(a61, BEND_FROM, b6014.first())
        val turning = junction + b6014.drop(1)
        val turnM = Geo.cumulativeM(junction).last()
        val straightOn = part(a61, BEND_FROM, HIGHAM)
        val bends = listOf(30.0, 50.0).map { mph ->
            Drive("bend-camera at $mph mph") {
                val said = drive(cameras("bend-camera"), turning, noiseM = 5.0, first = straightOn, turnM = turnM) { mph }
                assertEquals("$said", 1, said.count { it.kind == AlertKind.PASSING })
                assertTrue("silent until the turn: $said", said.all { it.atM >= turnM })
            }
        }
        val crawls = listOf(3.0, 6.0).map { mph ->
            Drive("crawl at $mph mph") {
                val cam = cameras("crawl").single()
                val said = drive(listOf(cam), south) { if (Geo.distanceM(it.lat, it.lon, cam.lat, cam.lon) < 100) mph else 30.0 }
                allThree(said)
                assertEquals("while crawling", mph * Geo.MPS_PER_MPH, said.last().speedMps, 0.01)
            }
        }
        return bends + crawls + listOf(
            Drive("turn-in, straight on past the junction") {
                val said = drive(cameras("turn-in"), straightOn) { 30.0 }
                assertTrue("$said", said.isEmpty())
            },
            Drive("turn-in, turning") {
                val said = drive(cameras("turn-in"), turning, first = straightOn, turnM = turnM) { 30.0 }
                allThree(said)
                assertTrue("silent until the turn: $said", said.all { it.atM >= turnM })
            },
            Drive("wrong-way, against the one-way camera") {
                val said = drive(cameras("wrong-way"), south) { 30.0 }
                assertTrue("the camera facing the other way: $said", said.of(0).isEmpty())
                allThree(said.of(1))
            },
            Drive("wrong-way, back the right way") {
                val said = drive(cameras("wrong-way"), part(a61, CLAY, FURTHER).reversed()) { 30.0 }
                allThree(said.of(0))
                allThree(said.of(1))
            },
            Drive("two-cameras") {
                val said = drive(cameras("two-cameras"), south) { 30.0 }
                (0..3).forEach { allThree(said.of(it)) }
            },
            Drive("one-drive, several scenarios' cameras in one") {
                val cams = cameras("wrong-way") + cameras("two-cameras", 10) + cameras("bend-camera", 20) + cameras("turn-in", 30)
                val slow = cams.first { it.id == 12L }
                val said = drive(cams, part(a61, CLAY, b6014.first()) + b6014.drop(1), parkedS = 20, first = a61, turnM = Geo.cumulativeM(part(a61, CLAY, b6014.first())).last()) {
                    if (it.lat > slow.lat && Geo.distanceM(it.lat, it.lon, slow.lat, slow.lon) < 100) 3.0 else 30.0
                }
                assertTrue("the camera facing the other way: $said", said.of(0).isEmpty())
                (listOf(1) + (10..13) + 30).forEach { allThree(said.of(it)) }
                assertEquals("the final alert at a crawl", 3 * Geo.MPS_PER_MPH, said.of(12).last().speedMps, 0.01)
                assertEquals("$said", 1, said.of(20).count { it.kind == AlertKind.PASSING })
            },
            Drive("parked-then-go") {
                val said = drive(cameras("parked-then-go"), a61, noiseM = 4.0, parkedS = 60) { 30.0 }
                assertTrue("silent while parked: $said", said.all { it.atM > 0 })
                (0..2).forEach { assertEquals("$said", STAGES, said.of(it).map { s -> s.kind }) }
            },
        )
    }

    @Test
    fun everyScenarioAtOnce() {
        val drives = scenarios()
        val pool = Executors.newFixedThreadPool(drives.size)
        val failed = try {
            pool.invokeAll(drives.map { d -> Callable { runCatching(d.run).exceptionOrNull()?.let { "${d.name}: ${it.message}" } } }).mapNotNull { it.get() }
        } finally {
            pool.shutdown()
        }
        assertTrue("${failed.size} of ${drives.size} failed\n" + failed.joinToString("\n"), failed.isEmpty())
        println("Scenarios: ${drives.size} drives passed: ${drives.joinToString { it.name }}")
    }

    private companion object {
        val STAGES = listOf(AlertKind.FIRST, AlertKind.SECOND, AlertKind.PASSING)
        // The ends of the drives, as in tools/scenario.sh.
        val CLAY = LatLngPoint(53.16479, -1.41555)
        val MID = LatLngPoint(53.14987, -1.41305)
        /** 500 m on from [MID]: the drive back has to start before the first alert of the camera there. */
        val FURTHER = LatLngPoint(53.14540, -1.41475)
        val HIGHAM = LatLngPoint(53.12542, -1.40781)
        val BEND_FROM = LatLngPoint(53.15729, -1.41446)
    }
}
