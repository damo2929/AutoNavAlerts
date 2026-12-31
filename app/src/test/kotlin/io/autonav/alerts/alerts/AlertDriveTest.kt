// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.alerts

import android.app.Application
import android.speech.tts.TextToSpeech
import io.autonav.alerts.core.alerts.AlertKind
import io.autonav.alerts.core.alerts.Fix
import io.autonav.alerts.core.alerts.Verdict
import io.autonav.alerts.core.geo.Geo
import io.autonav.alerts.core.poi.DirectionType
import io.autonav.alerts.core.poi.Grid
import io.autonav.alerts.core.poi.SpeedUnit
import io.autonav.alerts.data.PoiEntity
import io.autonav.alerts.data.PoiRepository
import io.autonav.alerts.data.PoiSetEntity
import io.autonav.alerts.data.PoiSourceType
import io.autonav.alerts.diag.EventLog
import io.autonav.alerts.settings.AppSettings
import io.autonav.alerts.testing.CarScreenRig
import io.autonav.alerts.testing.field
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTextToSpeech

/**
 * Whole drives past made-up cameras through [AlertCoordinator] (DESIGN.md §11, §12): GPS fixes in, words out, over a
 * real database, the real settings, engine, dispatcher and speech queue. The camera direction rule (hard rule 1), the
 * lead time, mute and the reload of the cameras are held here as the car has them, not one class at a time.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class AlertDriveTest {
    private val rig = CarScreenRig()
    private val deps = rig.deps
    private val alerts = deps.coordinator
    private val scope = CoroutineScope(Dispatchers.Main)
    private val mps = 30 * Geo.MPS_PER_MPH
    private val said = ArrayList<String>()
    private var clock = 1_000_000L
    private var speechUp = false

    @After fun end() { alerts.stop(); scope.cancel(); rig.db.close() }

    private fun set(name: String = "Test cameras", edit: (PoiSetEntity) -> PoiSetEntity = { it }): Long = runBlocking {
        rig.db.poiSets().insert(edit(PoiRepository.defaultSet(name, PoiSourceType.FILE, "OV2:test", true, 0L)))
    }

    /** A 30 mph camera [north] metres up the road, facing the traffic coming from the south unless told otherwise. */
    private fun camera(set: Long, north: Double, bearing: Float? = 0f, type: DirectionType = DirectionType.ONE_WAY, limit: Int = 30): Long = runBlocking {
        val lat = LAT + north / 111_195.0
        rig.db.pois().insert(PoiEntity(setId = set, categoryId = null, lat = lat, lon = LON, name = null, speedLimit = limit, speedUnit = SpeedUnit.MPH, directionType = type, bearing = bearing, gridCell = Grid.cellOf(lat, LON)))
    }

    private fun start() {
        alerts.start(scope)
        rig.awaitUntil { log().any { "lead=" in it } }
    }

    private fun log(): List<String> { deps.log.flush("test"); return deps.log.tail(EventLog.Channel.ALERT, 2_000) }

    /** One fix, handled to the end, and whatever it made the voice say, said to the end. */
    private fun fix(north: Double, heading: Double? = 0.0, speed: Double = mps) {
        clock += 1_000
        rig.advance(1_000)
        speak()
        val f = Fix(LAT + north / 111_195.0, LON, speed, heading, clock)
        @Suppress("UNCHECKED_CAST")
        (deps.loc.field("_fixes").get(deps.loc) as MutableSharedFlow<Fix>).tryEmit(f)
        rig.awaitUntil { alerts.lastFix.value === f }
        repeat(6) { rig.idle(); Thread.sleep(1) }
        speak()
    }

    /** The engine ready, and all it has been given to say; Robolectric's says each at once. */
    private fun speak() {
        val shadow = shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance() ?: return)
        if (!speechUp) { shadow.onInitListener.onInit(TextToSpeech.SUCCESS); speechUp = true; rig.idle() }
        said.clear(); said += shadow.spokenTextList
    }

    /** Along the road from [from] to [to] metres, a fix a second. */
    private fun drive(from: Double, to: Double, speed: Double = mps, heading: Double = 0.0) {
        var n = from
        val step = if (to > from) speed else -speed
        while (if (to > from) n <= to else n >= to) { fix(n, heading, speed); n += step }
    }

    private fun shown() = log().filter { "Dispatch shown" in it }.map { Regex("""via=\S+ (\S+) poi=(\d+) speak=(\S+)""").find(it)!!.destructured.let { (k, p, s) -> Triple(k, p.toLong(), s.toBoolean()) } }

    @Test fun aCameraIsShownAndSpokenThreeTimes() {
        val cam = camera(set(), 600.0)
        start()
        drive(0.0, 640.0)
        assertEquals(listOf("FIRST", "SECOND", "PASSING").map { Triple(it, cam, true) }, shown())
        assertEquals("$said", 3, said.size)
        assertTrue("$said", "now" in said.last())
        assertEquals(cam, alerts.active.value!!.poiId)
    }

    /** Hard rule 1: a camera that faces the other way is silent, and drawn dimmed. */
    @Test fun aCameraFacingTheOtherWayNeverAlerts() {
        val set = set()
        val away = camera(set, 500.0, bearing = 180f)
        val both = camera(set, 700.0, bearing = 180f, type = DirectionType.BOTH)
        start()
        drive(0.0, 480.0)
        assertTrue(shown().none { it.second == away })
        assertTrue("dimmed", away in alerts.facingAway.value)
        assertFalse(alerts.verdicts.value[away] == Verdict.AHEAD_OK)
        drive(490.0, 740.0)
        assertTrue("one that watches both ways does alert", shown().any { it.first == "PASSING" && it.second == both })
        assertTrue(shown().none { it.second == away })
    }

    /** The same camera, driven the other way. */
    @Test fun itAlertsOnlyInItsOwnDirection() {
        camera(set(), 500.0)
        start()
        drive(1_000.0, 0.0, heading = 180.0)
        assertTrue(shown().isEmpty())
        assertTrue(said.isEmpty())
    }

    /** Alert lead time (§11.1; owner, 2026-12-30), changed while the car is connected. */
    @Test fun theLeadTimeMovesTheFinalAlertWithoutAReconnect() {
        val set = set()
        camera(set, 700.0)
        val second = camera(set, 2_000.0)
        start()
        fun passingAt(id: Long) = log().last { "stage PASSING poi=$id " in it }.let { Regex(""" d=(\d+)""").find(it)!!.groupValues[1].toInt() }
        drive(0.0, 740.0)
        assertTrue("5 s", passingAt(second - 1) in 60..81)
        rig.settings { it.copy(finalAlertSeconds = 20) }
        rig.awaitUntil { log().any { "lead=20 s" in it } }
        drive(1_200.0, 2_040.0)
        assertTrue("20 s: ${passingAt(second)}", passingAt(second) in 260..283)
        assertEquals(6, shown().size)
    }

    @Test fun muteAndVoiceOffSilenceTheWordsAndKeepTheCards() {
        camera(set(), 600.0)
        rig.settings { it.copy(voiceOn = false) }
        start()
        drive(0.0, 640.0)
        assertEquals(listOf(false, false, false), shown().map { it.third })
        assertTrue(said.isEmpty())
        assertTrue(log().any { "mute global=true" in it })
    }

    @Test fun mutingOnTheWayStopsWhatIsLeft() {
        camera(set(), 600.0)
        start()
        drive(0.0, 400.0)
        assertEquals(listOf("FIRST"), shown().map { it.first })
        rig.settings { it.copy(mutedUntilMs = System.currentTimeMillis() + 60_000) }
        rig.awaitUntil { log().any { "mute global=true" in it } }
        drive(410.0, 640.0)
        assertEquals(listOf(true, false, false), shown().map { it.third })
    }

    @Test fun aMutedSetIsSilentAndAnotherStillSpeaks() {
        val muted = set("Muted"); val other = set("Other")
        val a = camera(muted, 600.0); val b = camera(other, 1_400.0)
        start()
        alerts.muteSet(muted)
        drive(0.0, 1_440.0)
        assertTrue(shown().filter { it.second == a }.let { it.size == 3 && it.none { s -> s.third } })
        assertTrue(shown().filter { it.second == b }.let { it.size == 3 && it.all { s -> s.third } })
    }

    @Test fun aSetWithSoundOffShowsTheFirstTwoAndHasNoFinalAlert() {
        camera(set { it.copy(soundEnabled = false) }, 600.0)
        start()
        drive(0.0, 640.0)
        assertEquals(listOf("FIRST" to false, "SECOND" to false), shown().map { it.first to it.third })
    }

    @Test fun switchingASetOffOnTheWayStopsItsAlerts() {
        val id = set()
        camera(id, 600.0)
        start()
        drive(0.0, 200.0)
        runBlocking { deps.poiRepo.updateSet(deps.poiRepo.sets().getValue(id).copy(alertsEnabled = false)) }
        rig.idle()
        drive(210.0, 640.0)
        assertTrue(shown().isEmpty())
        assertTrue("still on the map", alerts.nearby.value.isNotEmpty())
    }

    @Test fun aCameraJustReportedIsQuietUntilTheCarHasLeftIt() {
        val cam = camera(set(), 200.0)
        start()
        alerts.quietHere(cam)
        drive(0.0, 240.0)
        assertTrue(shown().isEmpty())
        drive(250.0, 900.0)
        drive(-500.0, 240.0)
        assertTrue("the next pass", shown().any { it.first == "PASSING" })
    }

    @Test fun overTheLimitIsAddedToTheWordsAndNotToTheCard() {
        camera(set(), 900.0)
        start()
        drive(0.0, 960.0, speed = 45 * Geo.MPS_PER_MPH)
        assertEquals(3, said.size)
        assertTrue("$said", said.all { it.endsWith("over the limit") })
        assertFalse(alerts.active.value!!.display.contains("over the limit"))
    }

    @Test fun aLowBridgeAlertsOnlyForAVehicleTooTallForIt() {
        val id = runBlocking { rig.db.poiSets().insert(PoiRepository.defaultSet("Bridge - 13ft 6in", PoiSourceType.PGW_BRIDGE, "OV2:bridge", true, 0L)) }
        camera(id, 600.0, bearing = null, type = DirectionType.ANY)
        start()
        drive(0.0, 640.0)
        assertTrue("no height set", shown().isEmpty())
        rig.settings { it.copy(vehicleHeightCm = 420) }
        rig.awaitUntil { log().any { "vehicle height=420" in it } }
        drive(-700.0, 640.0)
        assertEquals(3, shown().size)
    }

    /** §6.6: a zone's streets are many and its warning is one; a camera among them alerts as ever. */
    @Test fun aChargingZoneIsToldOnceForAllItsStreets() {
        val zone = runBlocking { rig.db.poiSets().insert(PoiRepository.defaultSet("Ashbridge Clean Air Zone", PoiSourceType.PGW_ZONE, "OV2:zone", true, 0L)) }
        val streets = listOf(600.0, 620.0, 900.0, 1_300.0).map { camera(zone, it, bearing = null, type = DirectionType.ANY) }
        val cam = camera(set(), 1_200.0)
        start()
        drive(0.0, 1_400.0)
        assertEquals("$said", listOf("FIRST", "SECOND", "PASSING"), shown().filter { it.second in streets }.map { it.first })
        assertEquals(setOf(streets[0]), shown().map { it.second }.toSet() - cam)
        assertEquals(3, shown().count { it.second == cam })
        drive(-700.0, 1_400.0)
        assertEquals("round again: the camera only", 3 to 6, shown().count { it.second in streets } to shown().count { it.second == cam })
    }

    @Test fun theCardGoesAfterTheAlertAndStopForgetsTheApproach() {
        val cam = camera(set(), 600.0)
        start()
        drive(0.0, 400.0)
        assertEquals(cam, alerts.active.value!!.poiId)
        alerts.stop()
        assertNull(alerts.field("job").get(alerts))
        start()
        drive(390.0, 640.0)
        assertEquals("told again from the start", 2, shown().count { it.first == "FIRST" || it.first == "SECOND" }.coerceAtMost(2))
        assertTrue(shown().any { it.first == "PASSING" })
    }

    @Test fun theSnapshotSaysWhatTheEngineSees() {
        assertTrue(alerts.snapshot().startsWith("fix: none yet"))
        val set = set()
        camera(set, 600.0); camera(set, 650.0, bearing = 180f)
        start()
        drive(0.0, 400.0)
        val s = alerts.snapshot()
        for (part in listOf("cache: n=2 alertable=2", "lead=5 s", "route: guiding=false", "active: FIRST", "verdict=AHEAD_OK", " dimmed", "mutes: global=false")) assertTrue("$part in $s", part in s)
    }

    private companion object { const val LAT = 53.0; const val LON = -1.5 }
}
