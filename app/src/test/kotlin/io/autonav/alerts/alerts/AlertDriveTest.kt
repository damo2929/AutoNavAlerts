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
import io.autonav.alerts.settings.FuelType
import io.autonav.alerts.testing.CarScreenRig
import io.autonav.alerts.testing.field
import io.autonav.alerts.testing.privateFlow
import io.autonav.alerts.testing.zone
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

    /** Along a line due north-east or back, metres from the Vauxhall Cross junction, on the edge of London's zone. */
    private fun driveInLondon(from: Double, to: Double) {
        val back = to < from
        var n = from
        while (if (back) n >= to else n <= to) { fixAt(51.4862 + n * 0.7071 / 111_195.0, -0.1240 + n * 0.7071 / Geo.metresPerDegLon(51.4862), if (back) 225.0 else 45.0, mps); n += if (back) -mps else mps }
    }

    /** One fix, handled to the end, and whatever it made the voice say, said to the end. */
    private fun fix(north: Double, heading: Double? = 0.0, speed: Double = mps) = fixAt(LAT + north / 111_195.0, LON, heading, speed)

    private fun fixAt(lat: Double, lon: Double, heading: Double?, speed: Double) {
        clock += 1_000
        rig.advance(1_000)
        speak()
        val f = Fix(lat, lon, speed, heading, clock)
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
        assertEquals("but it is on the map", listOf(id), alerts.nearby.value.map { it.set.id })
        rig.settings { it.copy(vehicleHeightCm = 420) }
        rig.awaitUntil { log().any { "vehicle height=420" in it } }
        drive(-700.0, 640.0)
        assertEquals(3, shown().size)
    }

    /** §6.6: a zone is told once on the way in; a camera inside it alerts as ever, and so does the zone's own switch. */
    @Test fun aChargingZoneIsToldOnceAndItsCamerasAsEver() {
        val zone = zone("Ashbridge Clean Air Zone")
        zone("Brackley Clean Air Zone", on = false)
        val cam = camera(set(), 1_200.0)
        start()
        drive(0.0, 1_400.0)
        assertEquals("$said", listOf("FIRST", "SECOND", "PASSING"), shown().filter { it.second == zone }.map { it.first })
        assertEquals(setOf(zone, cam), shown().map { it.second }.toSet())
        assertEquals(3, shown().count { it.second == cam })
        drive(-700.0, 1_400.0)
        assertEquals("round again: the camera only", 3 to 6, shown().count { it.second == zone } to shown().count { it.second == cam })
    }

    /** A made-up zone 600 to 1,200 m up the road; its alerts' POI id. */
    private fun zone(name: String, on: Boolean = true): Long {
        val id = rig.zone(name, LAT + 900 / 111_195.0, LON, on)
        return AlertCoordinator.officialId(runBlocking { deps.pois().sets().getValue(id) })
    }

    /** Owner, 2026-12-31: an electric car isn't told of a clean air zone, any other fuel is; a congestion charge is told to all. */
    @Test fun anElectricCarIsToldOnlyOfACongestionCharge() {
        val clean = zone("Ashbridge Clean Air Zone"); val low = zone("Brackley Low Emission Zone"); val charge = zone("Dunmere Congestion Charge")
        rig.settings { it.copy(fuelType = FuelType.ELECTRIC) }
        start()
        drive(0.0, 640.0)
        assertEquals(setOf(charge), shown().map { it.second }.toSet())
        // The car's own answer beats the setting.
        deps.car.privateFlow<FuelType?>("_fuel").value = FuelType.HYBRID
        rig.awaitUntil { log().any { "electric=false" in it } }
        drive(0.0, 640.0)
        assertTrue("${shown()}", shown().map { it.second }.containsAll(listOf(clean, low)))
    }

    /** Owner, 2027-01-01: an electric car isn't told of them, "yes but still show on maps". */
    @Test fun theMapShowsAZoneTheCarIsNotToldOf() {
        val zone = rig.zone("Ashbridge Clean Air Zone", LAT, LON)
        val pois = deps.pois()
        fun onMap() = runBlocking { pois.mapZones().map { it.first.id } }
        assertEquals(emptyList<Long>(), runBlocking { pois.zones(electric = true) }.map { it.first.id })
        assertEquals(listOf(zone), onMap())
        fun edit(change: (PoiSetEntity) -> PoiSetEntity) = runBlocking { pois.updateSet(change(pois.sets().getValue(zone))) }
        edit { it.copy(alertsEnabled = false) }
        assertEquals("its alerts off", listOf(zone), onMap())
        edit { it.copy(showOnMap = false, alertsEnabled = true) }
        assertEquals("taken off the map", emptyList<Long>(), onMap())
        assertEquals("and still told", listOf(zone), runBlocking { pois.zones(electric = false) }.map { it.first.id })
        edit { it.copy(showOnMap = true, enabled = false) }
        assertEquals("switched off", emptyList<Long>(), onMap())
    }

    @Test fun onlyElectricIsElectric() {
        for (fuel in FuelType.entries) assertEquals("$fuel", fuel == FuelType.ELECTRIC, io.autonav.alerts.nav.CarDataSource.fuel(AppSettings(fuelType = fuel), car = null) == FuelType.ELECTRIC)
    }

    /** §6.6: a public build over the testers' one takes the testers' zones off the phone, and only those. */
    @Test fun aZoneThisVersionDoesNotHaveGoes() {
        val pois = deps.pois(); val all = io.autonav.alerts.core.nav.ZoneOutlines.zones
        runBlocking {
            pois.addOfficialZones()
            val kept = pois.sets().values.single { it.name == "Bristol Clean Air Zone" }.id
            pois.outlines = all - "Glasgow Low Emission Zone"
            pois.addOfficialZones()
            assertEquals((all.keys - "Glasgow Low Emission Zone").sorted(), pois.sets().values.map { it.name }.sorted())
            assertEquals("the others are left alone", kept, pois.sets().values.single { it.name == "Bristol Clean Air Zone" }.id)
        }
    }

    /** §6.6: an official zone is told from its outline, with nothing of PocketGPSWorld's, once, and not from inside. South to north over the Thames at Vauxhall Bridge, straight on. */
    @Test fun anOfficialZoneIsToldFromItsOutline() {
        runBlocking { deps.pois().addOfficialZones(); deps.pois().addOfficialZones() }
        val sets = runBlocking { deps.pois().sets().values.toList() }
        assertEquals("once each", io.autonav.alerts.core.nav.ZoneOutlines.zones.keys.sorted(), sets.map { it.name }.sorted())
        val london = AlertCoordinator.officialId(sets.single { it.name == "London Congestion Charge" })
        start()
        driveInLondon(-1_500.0, 1_500.0)
        assertEquals(listOf("FIRST", "SECOND", "PASSING").map { Triple(it, london, true) }, shown())
        assertTrue("$said", said.all { "London Congestion Charge" in it })
        driveInLondon(1_500.0, -1_500.0)
        assertEquals("not on the way out", 3, shown().size)
    }

    /**
     * Every charging zone in the app, the Play testers' five too when the build has them: driven into from the west, then out
     * again (owner, 2027-01-01). A zone with no place here fails, so a new one can't be left out.
     */
    @Test fun everyZoneIsToldOnTheWayInAndNotOnTheWayOut() {
        val centres = mapOf(
            "London Congestion Charge" to (51.5080 to -0.1281), "Birmingham Clean Air Zone" to (52.4797 to -1.9026), "Bradford Clean Air Zone" to (53.7922 to -1.7540),
            "Bristol Clean Air Zone" to (51.4538 to -2.5973), "Sheffield Clean Air Zone" to (53.3806 to -1.4702), "Edinburgh Low Emission Zone" to (55.9500 to -3.1900),
            "Glasgow Low Emission Zone" to (55.8611 to -4.2500), "Aberdeen Low Emission Zone" to (57.1466 to -2.1030), "Dundee Low Emission Zone" to (56.4607 to -2.9700),
            "Bath Clean Air Zone" to (51.3813 to -2.3590), "Newcastle and Gateshead Clean Air Zone" to (54.9738 to -1.6132), "Portsmouth Clean Air Zone" to (50.7989 to -1.0912),
        )
        val zones = io.autonav.alerts.core.nav.ZoneOutlines.zones
        runBlocking { deps.pois().addOfficialZones() }
        val sets = runBlocking { deps.pois().sets().values.associateBy { it.name } }
        start()
        for ((name, zone) in zones) {
            val (lat, lon) = centres.getValue(name)
            val kx = Geo.metresPerDegLon(lat)
            fun depth(east: Double) = zone.depthM(io.autonav.alerts.core.geo.LatLngPoint(lat, lon + east / kx))
            assertTrue("$name: its centre", depth(0.0) > 15)
            // Where this line first goes in by the app's own rule, 15 m: Bristol's has a strip it only brushes before that.
            val edge = (-15_000..0).first { depth(it.toDouble()) >= 15 }.toDouble()
            val before = shown().size; val words = said.size
            fun drive(from: Double, to: Double) { var e = from; while (if (to > from) e <= to else e >= to) { fixAt(lat, lon + e / kx, if (to > from) 90.0 else 270.0, mps); e += if (to > from) mps else -mps } }
            drive(edge - 700, edge + 150)
            val id = AlertCoordinator.officialId(sets.getValue(name))
            assertEquals(name, listOf("FIRST", "SECOND", "PASSING").map { Triple(it, id, true) }, shown().drop(before))
            assertTrue("$name: $said", said.size == words + 3 && said.drop(words).all { name in it })
            drive(edge + 150, edge - 300)
            assertEquals("$name: not on the way out", before + 3, shown().size)
        }
    }

    /** Network Rail's own list in the database, then under its lowest, a middle and its highest bridge, too tall and not (owner, 2027-01-01). Nothing to do in a build without the list. */
    @Test fun networkRailsBridgesAreToldToAVehicleTooTallForThem() {
        val list = io.autonav.alerts.core.poi.SuppliedPoints.NETWORK_RAIL_BRIDGES
        org.junit.Assume.assumeTrue(list.date() != null)
        runBlocking { deps.pois().addSuppliedPoints { if (it == list) it.date() else null } }
        val kinds = list.read()
        assertEquals("every bridge is stored", kinds.sumOf { it.points.size }, runBlocking { deps.pois().sets().values.sumOf { it.poiCount } })
        val all = kinds.flatMap { it.points }
        // One with no other near the way to it, so what alerts is that one.
        fun alone(k: io.autonav.alerts.core.poi.SuppliedPoints.Kind) = k.points.firstOrNull { p -> all.count { Geo.distanceM(it.lat, it.lon, p.lat, p.lon) < 1_500 } == 1 }
        val byHeight = kinds.sortedBy { io.autonav.alerts.core.poi.BridgeHeight.parseCm(it.name)!! }.mapNotNull { k -> alone(k)?.let { k to it } }
        start()
        for ((kind, at) in listOf(byHeight.first(), byHeight[byHeight.size / 2], byHeight.last())) {
            val cm = io.autonav.alerts.core.poi.BridgeHeight.parseCm(kind.name)!!
            for ((vehicle, tooTall) in listOf(cm + 1 to true, cm - 50 to false)) {
                rig.settings { it.copy(vehicleHeightCm = vehicle) }
                rig.advance(2_000)
                val before = shown().size; val words = said.size
                var n = -700.0
                while (n <= 40) { fixAt(at.lat + n / 111_195.0, at.lon, 0.0, mps); n += mps }
                val told = shown().drop(before).map { it.first }
                assertEquals("${kind.name}, vehicle $vehicle cm", if (tooTall) listOf("FIRST", "SECOND", "PASSING") else emptyList(), told)
                assertEquals("spoken", words + told.size, said.size)
            }
        }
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
