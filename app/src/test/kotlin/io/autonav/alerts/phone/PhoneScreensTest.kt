// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.phone

import android.app.Activity
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.impl.WorkManagerImpl
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import io.autonav.alerts.core.alerts.Fix
import io.autonav.alerts.core.alerts.Units
import io.autonav.alerts.data.LimitSource
import io.autonav.alerts.data.PoiSetEntity
import io.autonav.alerts.data.PoiSourceType
import io.autonav.alerts.data.ReportKind
import io.autonav.alerts.data.ReportStatus
import io.autonav.alerts.nav.RouteView
import io.autonav.alerts.pgw.FakePgwSite
import io.autonav.alerts.pgw.PgwClient
import io.autonav.alerts.pgw.PgwScheduler
import io.autonav.alerts.reports.toSnapshot
import io.autonav.alerts.settings.AppSettings
import io.autonav.alerts.settings.MapboxAccount
import io.autonav.alerts.settings.PgwState
import io.autonav.alerts.settings.SettingsBackup
import io.autonav.alerts.testing.CarScreenRig
import io.autonav.alerts.testing.zone
import io.autonav.alerts.testing.DataFixtures
import io.autonav.alerts.testing.FakeAndroidKeyStore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTextToSpeech
import org.robolectric.shadows.ShadowToast
import java.io.File

/**
 * The phone app's screens, tab by tab (DESIGN.md §13): the real composables over the app's real singletons, pressed and
 * typed into as a user would, with a made-up PocketGPSWorld site. Holds, as the screens have them: no POI changes during
 * a route (§6.2), no report sent in a car (hard rule 8), and one set per file (hard rule 9).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class, qualifiers = "w411dp-h2000dp")
class PhoneScreensTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val site = FakePgwSite()
    private lateinit var rig: CarScreenRig
    private lateinit var phone: PhoneDeps
    private val store get() = rig.deps.store
    private val work get() = WorkManager.getInstance(rig.app)

    @Before fun setUp() {
        FakeAndroidKeyStore.install()
        rig = CarScreenRig()
        WorkManagerTestInitHelper.initializeTestWorkManager(rig.app, Configuration.Builder().setExecutor(SynchronousExecutor()).build())
        runBlocking { store.updatePgw { PgwState() }; store.setPgwCredentials(null, null); store.setPgwCookies(null); store.setMapbox(null, null) }
        val d = rig.deps
        phone = PhoneDeps(
            settings = store, mapboxNav = d.nav, pois = d.poiRepo, guidance = d.guide, icons = d.iconRepo,
            pgw = PgwClient(rig.app, store, site.base(), site.rss()), scheduler = PgwScheduler(rig.app, store),
            reports = d.reportRepo, tts = d.tts, driving = d.drivingState, mapbox = MapboxAccount(store, site.base()),
            backup = SettingsBackup(store, d.poiRepo, d.iconRepo), contacts = d.contactsSource, carData = d.car,
            eventLog = d.log, driveRecorder = d.recorder, diagnostics = { "engine: made-up snapshot" },
        )
    }

    @After fun tearDown() { site.server.shutdown(); rig.db.close() }

    // --- Helpers ---------------------------------------------------------------------------------

    private fun show(screen: @Composable (Activity) -> Unit) {
        ui.setContent { MaterialTheme { screen(ui.activity) } }
        ui.waitForIdle()
    }
    private fun logIn() = runBlocking { store.setPgwCredentials("driver", "secret") }
    private fun settings() = runBlocking { store.current() }
    /** Waits for work that hops to other threads (the settings, the database) and back. */
    private fun until(done: () -> Boolean) = ui.waitUntil(20_000) { shadowOf(android.os.Looper.getMainLooper()).idle(); done() }
    private fun has(text: String) = ui.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
    private fun sees(text: String) = until { has(text) }
    private fun gone(text: String) = until { !has(text) }
    private fun button(text: String): SemanticsNodeInteraction = ui.onAllNodes(hasText(text) and hasClickAction()).onFirst()
    /** Scrolls to it where the screen scrolls, then presses it. */
    private fun press(text: String) { sees(text); scroll(button(text)).performClick(); ui.waitForIdle() }
    private fun scroll(n: SemanticsNodeInteraction) = n.also { runCatching { it.performScrollTo() } }
    /** The control on [label]'s own line: a row is nothing to the test's eyes, only its parts. */
    private fun beside(label: String, what: SemanticsMatcher): SemanticsNodeInteraction {
        sees(label)
        scroll(ui.onAllNodes(hasText(label)).onFirst())
        val y = ui.onAllNodes(hasText(label)).onFirst().fetchSemanticsNode().boundsInRoot.center.y
        val at = ui.onAllNodes(what).fetchSemanticsNodes().withIndex().minBy { kotlin.math.abs(it.value.boundsInRoot.center.y - y) }.index
        return ui.onAllNodes(what)[at]
    }
    private fun flip(label: String) { beside(label, isToggleable()).performClick(); ui.waitForIdle() }
    private fun type(label: String, text: String) { scroll(ui.onAllNodes(hasText(label) and hasSetTextAction()).onFirst()).performTextReplacement(text); ui.waitForIdle() }
    private fun set(name: String, source: PoiSourceType = PoiSourceType.FILE): Long =
        runBlocking { rig.db.poiSets().insert(DataFixtures.set(name, source).copy(poiCount = 12)) }
    private fun stored(id: Long): PoiSetEntity? = runBlocking { rig.db.poiSets().get(id) }
    /** The file the user picks in Android's picker. */
    private fun pick(file: File) {
        val asked = shadowOf(ui.activity).nextStartedActivityForResult
        shadowOf(ui.activity).receiveResult(asked.intent, Activity.RESULT_OK, Intent().setData(Uri.fromFile(file)))
        ui.waitForIdle()
    }
    private fun file(name: String, text: String) = File(rig.app.cacheDir, name).apply { writeText(text) }
    private fun gpx(name: String) = file(name, """<gpx version="1.1"><wpt lat="52.1" lon="-1.2"><name>A</name></wpt><wpt lat="52.2" lon="-1.2"><name>B</name></wpt></gpx>""")
    private fun slider(index: Int) = ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))[index]
    private fun slide(n: SemanticsNodeInteraction, to: Float) {
        scroll(n).performSemanticsAction(SemanticsActions.SetProgress) { it(to) }
        ui.waitForIdle()
    }
    private fun opened(): String? = shadowOf(ui.activity).nextStartedActivity?.let { it.dataString ?: it.action }

    // --- The PocketGPSWorld login (§13 item 8) ---------------------------------------------------

    @Test fun aGoodLoginIsKeptAndForgottenOnAsking() {
        show { SettingsScreen(it, phone) }
        type("Username", " driver "); type("Password", "secret")
        press("Save and test")
        sees("Logged in.")
        sees("Login saved.")
        assertEquals("driver" to "secret", runBlocking { store.pgwCredentials() })
        press("Forget login")
        sees("Save and test")
        assertNull(runBlocking { store.pgwCredentials() })
    }

    @Test fun aRefusedLoginIsNotKept() {
        show { SettingsScreen(it, phone) }
        type("Username", "driver"); type("Password", "wrong")
        press("Save and test")
        until { site.logins() > 0 && has("Save and test") && !has("Login saved.") && runBlocking { store.pgwCredentials() } == null }
        assertFalse(has("Logged in."))
    }

    @Test fun theLoginNeedsBothANameAndAPassword() {
        show { SettingsScreen(it, phone) }
        button("Save and test").assertIsNotEnabled()
        type("Username", "driver")
        button("Save and test").assertIsNotEnabled()
        type("Password", "x")
        button("Save and test").assertIsEnabled()
    }

    /** Each page with a download follows the login while it is open. */
    @Test fun theSafetyPageFollowsTheLogin() = follows("Download low bridges") { SafetyScreen(phone) }
    @Test fun theCamerasPageFollowsTheLogin() = follows("Sync now") { CameraDbScreen(phone) }

    private fun follows(button: String, screen: @Composable () -> Unit) {
        show { screen() }
        sees("Add your PocketGPSWorld login in Settings first.")
        button(button).assertIsNotEnabled()
        logIn()
        gone("Add your PocketGPSWorld login in Settings first.")
        button(button).assertIsEnabled()
        runBlocking { store.setPgwCredentials(null, null) }
        sees("Add your PocketGPSWorld login in Settings first.")
        button(button).assertIsNotEnabled()
    }

    // --- The downloads (§6.5, §6.6) --------------------------------------------------------------

    @Test fun theBridgesButtonsAskForThem() {
        logIn()
        show { SafetyScreen(phone) }
        until { runCatching { button("Download low bridges").assertIsEnabled() }.isSuccess }
        press("Download low bridges")
        assertEquals(1, bridgeJobs())
    }

    @Test fun theForceButtonIsInSettings() {
        logIn()
        show { SettingsScreen(it, phone) }
        sees("Login saved.")
        press("Force re-download low bridges")
        assertEquals(1, bridgeJobs())
        assertFalse("the zones come with the app", has("Force re-download charging zones"))
    }

    private fun bridgeJobs() = work.getWorkInfosForUniqueWork(PgwScheduler.BRIDGE_WORK).get().count { it.state == WorkInfo.State.ENQUEUED }

    @Test fun syncNowQueuesACameraDownload() {
        logIn()
        show { CameraDbScreen(phone) }
        until { runCatching { button("Sync now").assertIsEnabled() }.isSuccess }
        press("Sync now")
        assertEquals(1, work.getWorkInfosForUniqueWork(PgwScheduler.SYNC_WORK).get().count { it.state == WorkInfo.State.ENQUEUED })
        press("Force re-download")
        assertEquals(1, work.getWorkInfosForUniqueWork(PgwScheduler.SYNC_WORK).get().count { it.state == WorkInfo.State.ENQUEUED })
        flip("Update automatically when a new release is announced")
        until { !settings().pgwAutoSync }
        sees("Off: only the buttons above update the cameras.")
        flip("Automatic updates on Wi-Fi only")
        until { settings().pgwWifiOnly }
        press("Open download page")
        assertTrue(opened()!!.startsWith("https://www.pocketgpsworld.com/"))
    }

    @Test fun theVersionsAndTheLastResultAreShown() {
        runBlocking {
            store.updatePgw { p ->
                p.copy(installedVersion = "99.1", latestVersion = "99.2", latestSummary = "Made-up news", lastFeedCheckMs = 1, lastSyncMs = 1, lastResult = "All well")
                    .copy(bridges = io.autonav.alerts.settings.PoiDownloadState(installed = "Low Bridges {99 : 1}", site = "Low Bridges {99 : 2}", lastMs = 1, result = "Updated"))
            }
        }
        show { androidx.compose.foundation.layout.Column { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.weight(1f)) { CameraDbScreen(phone) }; androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.weight(1f)) { SafetyScreen(phone) } } }
        for (t in listOf("Installed: 99.1", "Latest in feed: 99.2", "Made-up news", "All well", "Installed: Low Bridges {99 : 1}", "On the site when last checked: Low Bridges {99 : 2}", "Updated")) sees(t)
    }

    // --- Sets: switches, the editor, deleting (§13 items 3, 5) -----------------------------------

    @Test fun aZonesSwitchTurnsItOff() {
        val id = rig.zone("Ashbridge Clean Air Zone", 52.0, -1.5)
        set("My places")
        show { ZonesScreen(phone) }
        sees("Ashbridge Clean Air Zone")
        assertFalse("only the zones are here", has("My places"))
        assertTrue(has("There is no warning for London's ULEZ"))
        assertFalse("nothing to download", has("Download charging zones") || has("PocketGPSWorld"))
        ui.onAllNodes(isToggleable()).onFirst().performClick()
        until { stored(id)!!.enabled.not() }
    }

    private val testers = mapOf("Aberdeen" to "low_emission", "Dundee" to "low_emission", "Bath" to "clean_air_c", "Newcastle" to "clean_air_c", "Portsmouth" to "clean_air_b")

    @Test fun whereThereIsNoWarningIsSaid() {
        val london = "There is no warning for London's ULEZ or its Low Emission Zone"
        assertEquals("$london, nor for the zones in Aberdeen, Bath, Dundee, Newcastle and Portsmouth.", noZonesText(setOf("Bristol Clean Air Zone")))
        assertEquals("$london. Aberdeen, Bath, Dundee, Newcastle and Portsmouth: for testing only, until the councils give permission.", noZonesText(testers.keys.map { "$it Zone" }.toSet()))
    }

    @Test fun theZonesAreListedWithWhoPublishedThem() {
        runBlocking { rig.deps.pois().addOfficialZones() }
        val icons = runBlocking { rig.deps.pois().sets() }.values.associate { it.name.substringBefore(' ') to it.defaultIconId.removePrefix("builtin:zone_") }
        assertEquals(mapOf("London" to "congestion", "Birmingham" to "clean_air_d", "Bradford" to "clean_air_c", "Bristol" to "clean_air_d", "Sheffield" to "clean_air_c", "Edinburgh" to "low_emission", "Glasgow" to "low_emission"), icons - testers.keys)
        // All five in a build for the Play testers, none in any other.
        assertTrue("$icons", icons.filterKeys { it in testers }.let { it.isEmpty() || it == testers })
        show { ZonesScreen(phone) }
        sees("Birmingham Clean Air Zone")
        sees("Official outline · Birmingham City Council")
    }

    @Test fun theZonesPageSaysWhatAnElectricCarHears() {
        show { ZonesScreen(phone) }
        assertFalse(has("Your car is electric"))
        rig.settings { it.copy(fuelType = io.autonav.alerts.settings.FuelType.ELECTRIC) }
        sees("Your car is electric, so only a congestion charge alerts.")
    }

    @Test fun theBridgesSayHowManyAlertForTheVehicle() {
        set("Bridge - 9ft 0in", PoiSourceType.PGW_BRIDGE); set("Bridge - 15ft 0in", PoiSourceType.PGW_BRIDGE)
        show { SafetyScreen(phone) }
        sees("No vehicle height set")
        rig.settings { it.copy(vehicleHeightCm = 300) }
        sees("1 of 2 bridge and tunnel heights alert for your vehicle")
    }

    /** OpenStreetMap's cameras (DESIGN.md §6.8): in one group, on from the start, and never beside a camera of the user's own. */
    @Test fun openStreetMapsCamerasAreAGroupOfTheirOwnAndGiveWayToTheUsers() {
        val repo = rig.deps.pois()
        fun osm() = runBlocking { rig.db.poiSets().allBySource(PoiSourceType.OSM_CAMERA) }
        runBlocking { repo.addSuppliedPoints() }
        assertTrue("a set for each limit", osm().size > 20)
        assertTrue("on from the start", osm().all { it.enabled })
        assertEquals(listOf("OpenStreetMap cameras", "OpenStreetMap cameras, direction not known"), cameraGroups(osm()).map { it.name })
        val cam = runBlocking { rig.db.pois().inSets(listOf(osm().single { it.name == "OSM Fixed camera · 30 mph" }.id)) }.first()
        fun shown() = runBlocking { repo.poisInCells(listOf(cam.gridCell)) }.map { it.id }
        assertTrue(cam.id in shown())
        // Made-up: a camera of the user's own 30 m away.
        val own = set("Mine", PoiSourceType.CAMERA_FILE)
        runBlocking { rig.db.pois().insert(cam.copy(id = 0, setId = own, categoryId = null, lat = cam.lat + 0.00027)) }
        assertFalse("the user's own is used", cam.id in shown())
        // One with no direction gives way to PocketGPSWorld's too, whose own direction then counts (owner, 2026-12-31). Made-up camera.
        val unknown = runBlocking { rig.db.pois().inSets(listOf(osm().first { repo.isUnknownWay(it) }.id)) }.first()
        fun near() = runBlocking { repo.poisInCells(listOf(unknown.gridCell)) }
        assertTrue(unknown.id in near().map { it.id })
        val pgw = set("PGW fixed cameras", PoiSourceType.PGW)
        runBlocking { rig.db.pois().insert(unknown.copy(id = 0, setId = pgw, categoryId = null, directionType = io.autonav.alerts.core.poi.DirectionType.ONE_WAY, bearing = 90f)) }
        assertFalse(unknown.id in near().map { it.id })
        assertEquals(90f, near().single { it.setId == pgw }.bearing)
        // Lufop's (§6.8a) is last: only where neither has one switched on.
        val lufop = set("Lufop Fixed camera · 30 mph", PoiSourceType.LUFOP_CAMERA)
        runBlocking { rig.db.pois().insert(unknown.copy(id = 0, setId = lufop, categoryId = null)) }
        assertTrue(near().none { it.setId == lufop })
        runBlocking { repo.updateSet(repo.sets().getValue(pgw).copy(enabled = false)) }
        assertTrue("OpenStreetMap's comes before it", near().any { it.id == unknown.id } && near().none { it.setId == lufop })
        runBlocking { repo.updateSets(osm().map { it.copy(enabled = false) }) }
        assertEquals("nothing else is at that place", listOf(lufop), near().filter { it.lat == unknown.lat && it.lon == unknown.lon }.map { it.setId })
    }

    @Test fun theLevelCrossingsComeWithTheAppAndKeepTheirSwitch() {
        val repo = rig.deps.pois()
        fun crossings() = runBlocking { rig.db.poiSets().allBySource(PoiSourceType.LEVEL_CROSSING) }
        runBlocking { repo.addSuppliedPoints(); repo.addSuppliedPoints() }
        assertEquals("once each", 7, crossings().size)
        assertEquals(1570, crossings().sumOf { runBlocking { rig.db.pois().inSets(listOf(it.id)) }.size })
        assertEquals("builtin:crossing_open", crossings().single { it.name == "NR Level crossing with no barrier" }.defaultIconId)
        // A newer list in a later version of the app: replaced, with what the user chose kept.
        runBlocking {
            val gates = crossings().single { it.name.endsWith("gates") }
            repo.updateSet(gates.copy(enabled = false, name = "Gates", defaultIconId = "builtin:star", version = "2020-01-01"))
            repo.addSuppliedPoints()
        }
        crossings().single { it.name == "Gates" }.run { assertFalse(enabled); assertEquals("builtin:star", defaultIconId); assertEquals(98, poiCount) }
        assertEquals(7, crossings().size)
        show { SafetyScreen(phone) }
        sees("Level crossings")
        // Grouped by list: closed until tapped, and one switch for all of it.
        assertFalse(has("NR Level crossing with barriers"))
        press("Network Rail level crossings")
        sees("NR Level crossing with barriers")
        press("Network Rail level crossings")
        until { !has("NR Level crossing with barriers") }
        // Tunnels by whose they are, with Transport for London under two headings.
        val tunnels = safetyGroups(bridgeSets(runBlocking { rig.db.poiSets().active() }).filter { repo.suppliedList(it)?.tunnels == true }, repo::suppliedList)
        assertEquals(setOf("Transport for London", "Merseytravel", "TT2, Tyne Tunnels", "UK legislation"), tunnels.map { it.name }.toSet())
        ui.onAllNodes(isToggleable()).onFirst().performClick()
        until { crossings().filter { "NETWORK_RAIL" in it.format }.none { it.enabled } }
        assertTrue("the other list is left alone", crossings().filter { "HERITAGE" in it.format }.all { it.enabled })
        assertTrue(has("There is no warning for tramways"))
    }

    @Test fun anOfficialBridgeIsUsedOverPocketGpsWorldsUntilItIsSwitchedOffOrTakenOut() {
        val repo = rig.deps.pois()
        fun bridge(name: String, source: PoiSourceType, format: String, lat: Double) = runBlocking {
            rig.db.poiSets().insert(io.autonav.alerts.data.PoiRepository.defaultSet(name, source, format, true, 0L)).also {
                rig.db.pois().insert(io.autonav.alerts.data.PoiEntity(setId = it, categoryId = null, lat = lat, lon = -1.0, name = null, speedLimit = null, speedUnit = null, directionType = io.autonav.alerts.core.poi.DirectionType.ANY, bearing = null, gridCell = io.autonav.alerts.core.poi.Grid.cellOf(lat, -1.0)))
            }
        }
        bridge("PGW Bridge - 9ft", PoiSourceType.PGW_BRIDGE, "OV2:bridge:a", 52.0001)
        bridge("PGW Bridge - 9ft 3in", PoiSourceType.PGW_BRIDGE, "OV2:bridge:b", 52.01)
        val nr = bridge("NR Bridge - 13ft", PoiSourceType.OFFICIAL_BRIDGE, "SUPPLIED:NETWORK_RAIL_BRIDGES:13ft", 52.0)
        fun told(vehicleCm: Int) = runBlocking { repo.alertingBridges(vehicleCm, 8) }.map { it.heightCm }.sortedBy { it ?: 0 }
        fun shown() = runBlocking { repo.poisInCells(listOf(52.0001, 52.01, 52.0).map { io.autonav.alerts.core.poi.Grid.cellOf(it, -1.0) }.distinct()) }.size
        assertEquals("theirs is higher and still the one used", listOf(282), told(300))
        assertEquals(listOf(282, 396), told(400))
        assertEquals(2, shown())
        runBlocking { repo.updateSet(stored(nr)!!.copy(enabled = false)) }
        assertEquals("switched off, PocketGPSWorld's is back", listOf(274, 282), told(400))
        assertEquals(2, shown())
        // A version of the app without the list.
        runBlocking { repo.addSuppliedPoints { if (it.bridges) null else it.date() } }
        assertEquals(null, stored(nr))
    }

    @Test fun aSetIsRenamedAndChangedOnlyOnSave() {
        val id = set("My places")
        show { PoiSetsScreen(phone) }
        press("My places")
        flip("Alerts")
        press("‹ Back")
        assertTrue("Back keeps nothing", stored(id)!!.alertsEnabled)
        press("My places")
        type("My places", "My cafés")
        flip("Show on map"); flip("Alerts"); flip("Sound (the final alert always plays)"); flip("On")
        press("Choose")
        press("Save")
        until { stored(id)!!.name == "My cafés" }
        stored(id)!!.run { assertFalse(showOnMap || alertsEnabled || soundEnabled || secondAlert.enabled) }
    }

    @Test fun alertsTooCloseTogetherCannotBeSaved() {
        set("My places")
        show { PoiSetsScreen(phone) }
        press("My places")
        button("Save").assertIsEnabled()
        scroll(ui.onAllNodes(hasText("Distance") and hasClickAction())[0]).performClick()
        type("Distance (yd)", "10")
        button("Save").assertIsNotEnabled()
    }

    @Test fun theSpokenTextIsShownAndTried() {
        set("My places")
        show { PoiSetsScreen(phone) }
        press("My places")
        shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance() ?: run { rig.deps.tts.warmUp(); ShadowTextToSpeech.getLastTextToSpeechInstance() }).onInitListener.onInit(TextToSpeech.SUCCESS)
        sees("Fixed camera")
        press("Test speak")
        until { shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance()).spokenTextList.any { "Fixed camera" in it } }
    }

    @Test fun deletingASetIsAskedFirst() {
        val id = set("My places")
        show { PoiSetsScreen(phone) }
        sees("My places")
        ui.onAllNodes(hasText("My places")).onFirst().performTouchInput { swipeLeft() }
        sees("Delete My places?")
        press("Cancel")
        assertNotNull(stored(id))
        press("My places")
        press("Delete set")
        sees("Its 12 POIs will be removed")
        press("Delete")
        until { stored(id) == null }
        sees("No POI files imported yet")
    }

    // --- Import (§5, §13 item 4) -----------------------------------------------------------------

    @Test fun aFileIsImportedUnderItsOwnName() {
        show { PoiSetsScreen(phone) }
        press("Import file"); pick(gpx("My cafes.gpx"))
        sees("Will be imported as:")
        press("Import")
        until { runBlocking { rig.db.poiSets().active() }.size == 1 }
        press("Close")
        sees("My cafes")
    }

    /** Hard rule 9: one set for each file. */
    @Test fun aZipSaysHowManySetsItMakes() {
        show { CameraDbScreen(phone) }
        val zip = DataFixtures.zip(File(rig.app.cacheDir, "two.zip"), listOf("One.gpx" to gpx("a.gpx").readBytes(), "Two.gpx" to gpx("b.gpx").readBytes()))
        press("Import file"); pick(zip)
        sees("2 sets will be created, one per file:")
        press("Import")
        until { runBlocking { rig.db.poiSets().active() }.count { it.source == PoiSourceType.CAMERA_FILE } == 2 }
    }

    @Test fun aSpreadsheetsColumnsAreAsked() {
        show { PoiSetsScreen(phone) }
        press("Import file"); pick(file("points.csv", "name,lon,lat\nA,-1.5,52.3\n"))
        sees("CSV columns")
        type("Lat", "2"); type("Name", "0")
        press("Import")
        until { runBlocking { rig.db.poiSets().active() }.size == 1 }
    }

    /** Owner, 2026-12-31: no POIs are updated while navigating. */
    @Test fun nothingIsImportedDuringARoute() {
        show { PoiSetsScreen(phone) }
        press("Import file"); pick(gpx("My cafes.gpx"))
        until { runCatching { button("Import").assertIsEnabled() }.isSuccess }
        rig.deps.setRoute(RouteView(guiding = true))
        sees("Not while navigating. Import once the route has ended.")
        button("Import").assertIsNotEnabled()
        rig.deps.setRoute(RouteView())
        gone("Not while navigating")
        button("Import").assertIsEnabled()
        press("Cancel")
        assertTrue(runBlocking { rig.db.poiSets().active() }.isEmpty())
    }

    // --- Reports (§8.5) --------------------------------------------------------------------------

    private fun report() = runBlocking { rig.deps.reportRepo.capture(ReportKind.NEW_FIXED, Fix(52.3, -1.5, 13.4, 90.0, 1L).toSnapshot(), 30, LimitSource.CAMERA, null) }
    private fun reported(id: Long) = runBlocking { rig.db.reports().get(id) }

    @Test fun aReportIsCheckedCorrectedAndSent() {
        val id = report()
        show { ReportsScreen(it, phone) }
        sees("Your speed: 30 mph (not sent)")
        press("Mobile"); until { reported(id)!!.kind == ReportKind.MOBILE_SEEN }
        press("40"); until { reported(id)!!.speedLimit == 40 }
        press("N 10 m"); until { reported(id)!!.lat > 52.3 }
        press("Reverse"); until { reported(id)!!.heading == 270f }
        press("Browser")
        assertTrue("Copied for the site's form", ui.activity.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.isNotBlank())
        press("Send"); until { reported(id)!!.status == ReportStatus.QUEUED }
    }

    /** Hard rule 8. */
    @Test fun nothingIsSentWhileTheCarIsConnected() {
        report(); report()
        rig.deps.drivingState.carSessionOpen = true
        show { ReportsScreen(it, phone) }
        sees("Disconnect from Android Auto first.")
        button("Send").assertIsNotEnabled()
        button("Send all 2").assertIsNotEnabled()
    }

    @Test fun reportsAreSentTogetherOrThrownAway() {
        val gone = report()
        show { ReportsScreen(it, phone) }
        press("Discard")
        until { reported(gone).let { it == null || it.status != ReportStatus.DRAFT } }
        val two = listOf(report(), report())
        press("Send all 2")
        until { two.all { reported(it)!!.status == ReportStatus.QUEUED } }
    }

    // --- Settings (§13 item 9) -------------------------------------------------------------------

    @Test fun everySwitchAndChoiceIsKept() {
        show { SettingsScreen(it, phone) }
        sees("Now mph and miles.")
        press("km/h, km"); until { settings().run { units == Units.METRIC && !unitsAuto } }
        press("By country"); until { settings().unitsAuto }
        flip("Show speed and limit on the map"); until { !settings().speedPanelOn }
        flip("Voice"); until { !settings().voiceOn }
        flip("Announce speed limit changes"); until { !settings().announceLimitChanges }
        gone("Speed limit lead time")
        press("Phone only"); until { settings().speedSource.name == "PHONE_GPS" }
        press("From the download"); until { settings().cameraIcons.name == "DOWNLOAD" }
        press("4×"); until { settings().simulationSpeed == 4f }
    }

    @Test fun theSlidersSetWhatTheySay() {
        show { SettingsScreen(it, phone) }
        sees("Over-limit warning: −0.1%")
        slide(slider(0), 50f); until { settings().overspeedPct == 0.05 }
        sees("Over-limit warning: 5%")
        press("Reset to −0.1%"); until { settings().overspeedPct == -0.001 }
        slide(slider(1), 10f); until { settings().finalAlertSeconds == 10 }
        sees("Alert lead time: 10 s")
        slide(slider(2), 12f); until { settings().limitLeadSeconds == 12 }
    }

    @Test fun theVehiclesHeightIsSavedAndCleared() {
        show { SettingsScreen(it, phone) }
        sees("Vehicle height: not set")
        type("Feet", "20")
        sees("Type a height up to 6 m")
        type("Feet", "9"); type("Inches", "10")
        press("Save"); until { settings().vehicleHeightCm == 300 }
        sees("Vehicle height: 9ft 10in")
        press("Clear"); until { settings().vehicleHeightCm == 0 }
    }

    @Test fun aMapboxTokenThatIsntOneIsRefusedWithTheReason() {
        show { SettingsScreen(it, phone) }
        sees("Mapbox account")
        type("Or type the token", "sk.secret")
        press("Save token")
        sees("That's a secret token.")
        assertNull(runBlocking { store.mapboxToken() })
        press("Log in to Mapbox")
        assertEquals(MapboxAccount.LOGIN_URL, opened())
    }

    @Test fun aBackupSaysWhatIsInItBeforeItReplacesAnything() {
        logIn()
        rig.settings { AppSettings(finalAlertSeconds = 12) }
        val saved = File(rig.app.cacheDir, "backup.json")
        runBlocking { phone.backup.writeTo(rig.app, Uri.fromFile(saved)) }
        runBlocking { store.update { AppSettings() }; store.setPgwCredentials(null, null) }
        show { SettingsScreen(it, phone) }
        press("Restore from backup…"); pick(saved)
        sees("PocketGPSWorld login: included (driver)")
        assertEquals(5, settings().finalAlertSeconds)
        press("Restore")
        sees("Restored settings")
        assertEquals(12, settings().finalAlertSeconds)
        assertEquals("driver" to "secret", runBlocking { store.pgwCredentials() })
        press("Restore from backup…"); pick(file("not.json", "nonsense"))
        until { !has("Restored settings") }
    }

    @Test fun theDiagnosticsUnfold() {
        show { SettingsScreen(it, phone) }
        sees("On · drive recording off")
        beside("On · drive recording off", hasText("Show") and hasClickAction()).performClick()
        sees("No recordings yet")
        press("Engine now"); sees("made-up snapshot"); press("Close")
        press("Show last 200 lines"); press("Hide lines")
        press("Clear both logs")
        until { ShadowToast.getTextOfLatestToast() == "Debug logs cleared" }
        flip("Drive recording"); until { settings().driveRecordingOn }
    }

    /** Every library this very build is made of is listed, each under a licence. */
    @Test fun theThirdPartySoftwareUnfolds() {
        runBlocking { store.updatePgw { it.copy(installedVersion = "99.1") } }
        show { SettingsScreen(it, phone) }
        beside("Everything this app uses, with its version and licence.", hasText("Show") and hasClickAction()).performClick()
        for (t in listOf("Speed cameras: 99.1", "London Congestion Charge: Transport for London", "For the subscriber's own use", "com.squareup.okhttp3:okhttp")) sees(t)
        sees("com.mapbox.navigationcore:")
        sees("Mapbox Terms of Service (")
        val parts = readSbom(rig.app.assets.open("sbom.json").bufferedReader().readText()).groupBy { it.kind }
        val data = parts.getValue(PartKind.DATA); val libraries = parts.getValue(PartKind.LIBRARY)
        assertTrue(has("${libraries.size} libraries"))
        assertTrue(parts.values.flatten().all { it.version.isNotBlank() && it.licence.isNotBlank() })
        // Every charging zone, the border from OpenStreetMap, the road signs and Google's icons are credited.
        for (z in io.autonav.alerts.core.nav.ZoneOutlines.zones.values) assertTrue(z.name, data.any { it.name == "${z.name}: ${z.publisher}" && it.source == z.url })
        val london = io.autonav.alerts.core.nav.ZoneOutlines.zones.getValue("London Congestion Charge").url
        press("Source: $london"); assertEquals(london, opened())
        for (t in listOf("OpenStreetMap contributors", "Department for Transport", "Transport Scotland", "Google", "Mapbox")) assertTrue(t, data.any { t in it.name })
        sees("OS licence 100023379"); sees("Boost C++ Libraries: Boost authors")
        assertTrue("Permission is hereby granted" in rig.app.assets.open("licences/mapbox-maps.md").bufferedReader().readText())
        press("Apache License 2.0 (${libraries.count { it.licence == "Apache License 2.0" }})")
        assertEquals("https://www.apache.org/licenses/LICENSE-2.0", opened())
    }
}
