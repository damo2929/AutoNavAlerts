// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.car

import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.speech.tts.TextToSpeech
import androidx.car.app.CarContext
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.MessageInfo
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.testing.SessionController
import androidx.car.app.testing.navigation.TestNavigationManager
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import com.mapbox.common.location.Location
import com.mapbox.navigation.base.route.NavigationRoute
import com.mapbox.navigation.base.speed.model.SpeedLimitInfo
import com.mapbox.navigation.base.speed.model.SpeedUnit
import io.autonav.alerts.alerts.ActiveAlert
import io.autonav.alerts.alerts.MarkerState
import io.autonav.alerts.car.screens.HomeScreen
import io.autonav.alerts.car.screens.LayoutProbeScreen
import io.autonav.alerts.car.screens.NewVehicleScreen
import io.autonav.alerts.car.screens.RoutePreviewScreen
import io.autonav.alerts.car.screens.SearchScreen
import io.autonav.alerts.core.alerts.AlertKind
import io.autonav.alerts.core.alerts.Fix
import io.autonav.alerts.core.alerts.RoadAheadMatcher
import io.autonav.alerts.core.alerts.Units
import io.autonav.alerts.core.geo.Geo
import io.autonav.alerts.core.geo.LatLngPoint
import io.autonav.alerts.core.poi.DirectionType
import io.autonav.alerts.core.poi.Grid
import io.autonav.alerts.core.poi.SpeedUnit as PoiSpeedUnit
import io.autonav.alerts.data.LimitSource
import io.autonav.alerts.data.PoiEntity
import io.autonav.alerts.data.PoiRepository
import io.autonav.alerts.data.PoiSourceType
import io.autonav.alerts.data.ReportKind
import io.autonav.alerts.nav.CarPosition
import io.autonav.alerts.nav.NavUnavailable
import io.autonav.alerts.nav.RoadAheadFeed
import io.autonav.alerts.nav.RouteView
import io.autonav.alerts.reports.toSnapshot
import io.autonav.alerts.settings.AppSettings
import io.autonav.alerts.testing.CarScreenRig
import io.autonav.alerts.testing.CarTestApp
import io.autonav.alerts.testing.bare
import io.autonav.alerts.testing.field
import io.autonav.alerts.testing.mapboxRoute
import io.autonav.alerts.testing.privateFlow
import io.autonav.alerts.testing.removeSpeechEngine
import io.autonav.alerts.testing.setPrivate
import io.autonav.alerts.testing.zone
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTextToSpeech

/**
 * A whole car session (DESIGN.md §2, §8, §9): the real [NavSession] over the app's real singletons, from connecting to
 * disconnecting, with fixes and Mapbox's answers put in where the session reads them. No map: the car gives no surface.
 * Holds hard rule 8's lock on sending while a car is connected, and rule 16's "limits are told on the cameras' fixes".
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = CarTestApp::class)
class NavSessionTest {
    private val app = ApplicationProvider.getApplicationContext<CarTestApp>()
    private val rig = CarScreenRig()
    private val deps = rig.deps.also { app.deps = it }
    private val session = NavSession()
    private var controller: SessionController? = null
    private var clock = 1_000_000L
    private var speechUp = false

    @After fun end() {
        if (controller != null && session.lifecycle.currentState != Lifecycle.State.DESTROYED) controller!!.moveToState(Lifecycle.State.DESTROYED)
        rig.idle()
        rig.db.close()
    }

    private fun connect(intent: Intent = Intent(), settings: (AppSettings) -> AppSettings = { it }) {
        rig.settings(settings)
        val want = runBlocking { deps.store.current() }
        controller = SessionController(session, rig.car, intent).moveToState(Lifecycle.State.RESUMED)
        startTop()
        rig.awaitUntil { read<AppSettings>("settings").copy(vehicles = want.vehicles) == want }
        speak()
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> read(name: String): T = session.field(name).get(session) as T
    /** The library starts the session, but not the screens it opens: the one on top, as the host would. */
    private fun startTop() { rig.start(top) }
    private val top get() = rig.screens.top
    private val toasts get() = rig.appManager.toastsShown.map { it.toString() }
    private fun navigate(uri: String, action: String = CarContext.ACTION_NAVIGATE) = Intent(action, Uri.parse(uri))
    private fun setupMessage(t: Template) = (t as NavigationTemplate).navigationInfo?.let { (it as MessageInfo).text.toString() }

    /** Robolectric's engine made ready; it says each thing at once. */
    private fun speak() {
        val shadow = shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance() ?: return)
        if (!speechUp) { shadow.onInitListener.onInit(TextToSpeech.SUCCESS); speechUp = true }
        rig.idle()
    }
    private fun said(): List<String> { speak(); return shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance()).spokenTextList }
    private fun limitsSaid() = said().filter { it.startsWith("Speed limit") }

    /** One fix [north] metres up the road, as the alert engine publishes it. */
    private fun fix(north: Double = 0.0, active: ActiveAlert? = null, speed: Double = MPS, heading: Double? = 0.0, lat: Double = LAT, lon: Double = LON) {
        clock += 1_000
        rig.advance(1_000)
        deps.coordinator.privateFlow<MarkerState>("_markers").value = MarkerState(active = active, lastFix = Fix(lat + north / M, lon, speed, heading, clock))
        rig.idle()
        speak()
    }

    private fun alert(limit: Int? = 40, kind: AlertKind = AlertKind.FIRST, ageMs: Long = 0) = ActiveAlert(
        poiId = 7, kind = kind, display = "Camera", spoken = "Camera", iconId = "builtin:pin", distanceM = 200.0,
        speedLimit = limit, setId = 1, timeMs = System.currentTimeMillis() - ageMs, cardId = 70,
    )

    /** Mapbox puts the car on a road with this [limit]. */
    private fun mapboxLimit(limit: Int?, unit: SpeedUnit = SpeedUnit.MILES_PER_HOUR) {
        val at = Location.Builder().latitude(LAT).longitude(LON).build()
        deps.nav.privateFlow<CarPosition?>("_position").value =
            CarPosition(at, bare("enhancedLocation" to at, "speedLimitInfo" to bare<SpeedLimitInfo>("speed" to limit, "unit" to unit)))
        rig.idle()
    }

    /** Mapbox's road ahead: due north, [first] mph for 700 m and then [then]. */
    private fun roadAhead(first: Int, then: Int) {
        fun p(m: Double) = LatLngPoint(LAT + m / M, LON)
        val pieces = listOf(RoadAheadFeed.Piece(listOf(p(-50.0), p(700.0)), first), RoadAheadFeed.Piece(listOf(p(700.0), p(1_500.0)), then))
        val road = Class.forName("io.autonav.alerts.nav.RoadAheadFeed\$Road").declaredConstructors.first { it.parameterCount == 3 }.apply { isAccessible = true }
            .newInstance(pieces, RoadAheadMatcher(listOf(p(-50.0), p(700.0), p(1_500.0))), 0L)
        deps.nav.setPrivate("roadAhead", RoadAheadFeed(bare(), {}, { 0L }).also { it.setPrivate("road", road) })
    }

    private fun shown(): Pair<Int?, Int?> { rig.idle(); return session.surface.run { field("speedNow").get(this) as Int? to field("limitNow").get(this) as Int? } }

    // --- Connecting and disconnecting ------------------------------------------------------------

    /** Hard rule 8: from the first moment to the last, a report can't be sent. */
    @Test fun aConnectedCarLocksSendingAndTakesTheAlertsUntilItGoes() {
        assertNull(deps.drivingState.blockedReason())
        connect()
        assertTrue(top is HomeScreen)
        assertSame(session, NavSession.active)
        assertTrue(deps.drivingState.blockedReason()!!.startsWith("Disconnect"))
        assertNotNull(deps.dispatch.carSink)

        controller!!.moveToState(Lifecycle.State.DESTROYED)
        assertNull(deps.drivingState.blockedReason())
        assertNull(deps.dispatch.carSink)
        assertNull(NavSession.active)
    }

    @Test fun aRouteOutlivesTheSession() {
        connect()
        deps.setRoute(RouteView(guiding = true))
        rig.idle()
        controller!!.moveToState(Lifecycle.State.DESTROYED)
        assertTrue(deps.guide.guiding.value)
    }

    @Test fun theLogInCardComesAndGoes() {
        connect()
        rig.awaitUntil { deps.nav.unavailable.value == NavUnavailable.NOT_LOGGED_IN }
        rig.idle()
        assertEquals("Log in to Mapbox in the phone app's Settings.", setupMessage((top as HomeScreen).onGetTemplate()))
        deps.nav.privateFlow<NavUnavailable?>("_unavailable").value = null
        rig.idle()
        assertNull(setupMessage((top as HomeScreen).onGetTemplate()))
    }

    @Test fun aPhoneThatCannotSpeakSaysSoOnce() {
        deps.tts
        removeSpeechEngine(app)
        connect()
        rig.awaitUntil { toasts.isNotEmpty() }
        assertEquals(listOf(deps.tts.problem.value!!.text), toasts)
    }

    @Test fun draftsAreRemindedOfWhenTheCarGoes() {
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        connect()
        runBlocking { deps.reportRepo.capture(ReportKind.NEW_FIXED, Fix(LAT, LON, MPS, 0.0, 1L).toSnapshot(), 30, LimitSource.CAMERA, null) }
        controller!!.moveToState(Lifecycle.State.DESTROYED)
        val nm = shadowOf(app.getSystemService(NotificationManager::class.java))
        rig.awaitUntil { nm.allNotifications.any { shadowOf(it).contentTitle.toString() == "1 camera report to check" } }
    }

    // --- Where to (§9.1) -------------------------------------------------------------------------

    @Test fun aPlaceSentToTheCarOpensItsPreviewOverTheMap() {
        connect(navigate("geo:52.4,-1.6?q=52.4,-1.6(Tesco)"))
        assertTrue(top is RoutePreviewScreen)
        rig.screens.pop()
        assertTrue(top is HomeScreen)
    }

    @Test fun anAddressSentWhileConnectedOpensSearchAndNonsenseNothing() {
        connect()
        for (none in listOf(Intent(), Intent(CarContext.ACTION_NAVIGATE), navigate("geo:0,0"), navigate("geo:52.4,-1.6", Intent.ACTION_DIAL))) {
            session.onNewIntent(none)
            assertTrue("$none", top is HomeScreen)
        }
        session.onNewIntent(navigate("geo:0,0?q=10+High+Street", Intent.ACTION_VIEW))
        assertTrue(top is SearchScreen)
    }

    @Test fun navigationLinksAreReadAsPlacesOrWords() {
        fun parse(s: String) = NavSession.parseNavUri(Uri.parse(s))
        assertEquals((52.4 to -1.6) to null, parse("geo:52.4,-1.6"))
        assertEquals((52.4 to -1.6) to "Tesco", parse("google.navigation:q=52.4,-1.6(Tesco)"))
        assertEquals((52.4 to -1.6) to "Tesco", parse("geo:0,0?q=52.4,-1.6(Tesco)"))
        assertEquals((52.4 to -1.6) to null, parse("google.navigation:q=52.4,-1.6&mode=d"))
        assertEquals(null to "10 High Street", parse("google.navigation:q=10+High+Street"))
        assertEquals((52.4 to -1.6) to null, parse("google.navigation:q=52.4,-1.6"))
        assertEquals(null to "10 High Street", parse("geo:0,0?q=10+High%20Street"))
    }

    // --- The route -------------------------------------------------------------------------------

    @Test fun theCarsOwnStopEndsTheRoute() {
        connect()
        deps.setRoute(RouteView(guiding = true))
        rig.idle()
        rig.car.getCarService(TestNavigationManager::class.java).navigationManagerCallback!!.onStopNavigation()
        assertFalse(deps.guide.guiding.value)
    }

    @Test fun arrivingSaysWhere() {
        connect()
        @Suppress("UNCHECKED_CAST") val arrivals = deps.guide.field("_arrivals").get(deps.guide) as MutableSharedFlow<String>
        arrivals.tryEmit("Tesco"); rig.idle()
        arrivals.tryEmit(""); rig.idle()
        assertEquals(2, toasts.size)
        assertTrue("$toasts", "Tesco" in toasts[0])
        assertTrue("$toasts", "Tesco" !in toasts[1])
    }

    /** §6.5 "A reroute is checked too": said when the new route's bridges differ, and once. */
    @Test fun aRerouteUnderALowBridgeIsSaidOnce() {
        lowBridge(north = 500.0)
        connect { it.copy(vehicleHeightCm = 300) }
        go()
        reroute(east = true)
        assertTrue("$toasts", toasts.isEmpty())
        reroute(east = false)
        rig.awaitUntil { toasts.isNotEmpty() }
        rig.awaitUntil { said().any { it.startsWith("Rerouted.") } }
        assertTrue("$toasts", toasts.single().startsWith("Rerouted. Low bridge"))
        reroute(east = false)
        assertEquals(1, toasts.size)
        assertEquals(1, said().count { it.startsWith("Rerouted.") })
    }

    @Test fun aRerouteUnderALowBridgeIsOnlyShownWhileMuted() {
        lowBridge(north = 500.0)
        connect { it.copy(vehicleHeightCm = 300, voiceOn = false) }
        go()
        reroute(east = false)
        rig.awaitUntil { toasts.isNotEmpty() }
        assertTrue("${said()}", said().none { it.startsWith("Rerouted.") })
    }

    /** Go, and the session has read the starting route's bridges. */
    private fun go() { deps.setRoute(RouteView(guiding = true)); settle() }
    /** The bridge check hops to other threads and back. */
    private fun settle() = repeat(20) { rig.idle(); Thread.sleep(10) }

    /** §6.6 "Told on the route": the same, for a zone 1 km up the new road, and not one that is switched off. */
    @Test fun aRerouteIntoAChargingZoneIsSaidOnce() {
        zone("Ashbridge Clean Air Zone", on = true); zone("Brackley Low Emission Zone", on = false)
        connect()
        go()
        reroute(east = true)
        assertTrue("$toasts", toasts.isEmpty())
        reroute(east = false)
        rig.awaitUntil { said().any { it.startsWith("Rerouted.") } }
        assertTrue("$toasts", Regex("Rerouted\\. .+: Ashbridge Clean Air Zone").matches(toasts.single()))
        assertFalse("$toasts", "Brackley" in toasts.single())
        reroute(east = false)
        assertEquals(1, toasts.size)
    }

    private fun zone(name: String, on: Boolean) = rig.zone(name, LAT + 1_000 / M, LON, on)

    private fun lowBridge(north: Double) = runBlocking<Unit> {
        val set = rig.db.poiSets().insert(PoiRepository.defaultSet("Bridge - 9ft 0in", PoiSourceType.PGW_BRIDGE, "OV2:bridge", true, 0L))
        val lat = LAT + north / M
        rig.db.pois().insert(PoiEntity(setId = set, categoryId = null, lat = lat, lon = LON, name = null, speedLimit = null, speedUnit = PoiSpeedUnit.MPH,
            directionType = DirectionType.ANY, bearing = null, gridCell = Grid.cellOf(lat, LON)))
    }

    /** Mapbox's new route, 2 km north from the start, or 2 km [east]. */
    private fun reroute(east: Boolean) {
        deps.guide.privateFlow<List<NavigationRoute>>("_lines").value = listOf(mapboxRoute(LAT to LON, if (east) LAT to LON + 0.03 else LAT + 2_000 / M to LON))
        @Suppress("UNCHECKED_CAST") (deps.guide.field("_routeChanges").get(deps.guide) as MutableSharedFlow<Unit>).tryEmit(Unit)
        settle()
    }

    // --- Speed and limits (§8.4, §8.4a) ----------------------------------------------------------

    @Test fun aLimitChangeAheadIsSaidOnceInGoodTime() {
        connect()
        roadAhead(30, 50)
        for (m in 0..690 step 13) fix(m.toDouble())
        assertEquals("${said()}", 1, limitsSaid().size)
        assertTrue("${limitsSaid()}", limitsSaid().single().startsWith("Speed limit changes to"))
    }

    @Test fun noLimitIsSaidWhenItIsOffOrMutedOrTheVoiceIsOff() {
        for (off in listOf<(AppSettings) -> AppSettings>({ it.copy(announceLimitChanges = false) }, { it.copy(voiceOn = false) }, { it.copy(mutedUntilMs = Long.MAX_VALUE) })) {
            if (controller == null) connect(settings = off) else {
                rig.settings { off(AppSettings()) }
                val want = off(AppSettings())
                rig.awaitUntil { read<AppSettings>("settings").run { announceLimitChanges == want.announceLimitChanges && voiceOn == want.voiceOn && mutedUntilMs == want.mutedUntilMs } }
            }
            roadAhead(30, 50)
            for (m in 0..690 step 13) fix(m.toDouble())
            assertEquals(emptyList<String>(), limitsSaid())
        }
    }

    @Test fun aParkedCarIsToldOfNoLimitAhead() {
        connect()
        roadAhead(30, 50)
        repeat(5) { fix(650.0, speed = 0.0, heading = null) }
        assertEquals(emptyList<String>(), limitsSaid())
    }

    @Test fun aRoadTurnedOntoWithAnotherLimitIsSaid() {
        connect()
        mapboxLimit(30); fix(0.0); fix(13.0)
        mapboxLimit(40); fix(26.0)
        assertEquals(emptyList<String>(), limitsSaid())
        Thread.sleep(1_100) // Steady for a second by the wall clock.
        fix(39.0); fix(52.0)
        assertEquals("${said()}", 1, limitsSaid().size)
    }

    @Test fun thePanelTakesMapboxsLimitThenTheCamerasAndHoldsAShortGap() {
        connect()
        fix(0.0)
        assertEquals(30 to null, shown())
        fix(10.0, alert(limit = 40))
        assertEquals(30 to 40, shown())
        mapboxLimit(30)
        fix(20.0, alert(limit = 40))
        assertEquals("Mapbox's comes first", 30 to 30, shown())
        mapboxLimit(null)
        fix(30.0)
        assertEquals("held", 30 to 30, shown())
        fix(400.0)
        assertEquals("300 m on it isn't", 30 to null, shown())
    }

    @Test fun anOldAlertOrAZonesEndGivesNoLimit() {
        connect()
        fix(0.0, alert(ageMs = 21_000))
        assertEquals(30 to null, shown())
        fix(10.0, alert(kind = AlertKind.ZONE_EXIT))
        assertEquals(30 to null, shown())
    }

    @Test fun thePanelIsInKilometresOrOffAsSet() {
        connect { it.copy(units = Units.METRIC, unitsAuto = false) }
        mapboxLimit(30); fix(0.0)
        assertEquals(48 to 48, shown())
        mapboxLimit(50, SpeedUnit.KILOMETERS_PER_HOUR); fix(10.0)
        assertEquals(48 to 50, shown())
        rig.settings { it.copy(speedPanelOn = false) }
        rig.awaitUntil { !read<AppSettings>("settings").speedPanelOn }
        fix(20.0)
        assertEquals(null to null, shown())
    }

    @Test fun aReportTakesTheAlertingCamerasLimit() {
        connect()
        assertEquals(null to LimitSource.NONE, session.currentLimit())
        fix(0.0, alert(limit = 40))
        assertEquals(40 to LimitSource.CAMERA, session.currentLimit())
        fix(10.0, alert(limit = 40, ageMs = 21_000))
        assertEquals(null to LimitSource.NONE, session.currentLimit())
    }

    @Test fun unitsFollowTheCountryButNotOverTheDriversChoice() {
        connect()
        fix(lat = 48.85, lon = 2.35)
        rig.awaitUntil { !session.imperial }
        rig.settings { it.copy(units = Units.IMPERIAL, unitsAuto = false) }
        rig.awaitUntil { session.imperial }
        repeat(3) { fix(it * 13.0, lat = 48.85, lon = 2.35) }
        assertEquals(Units.IMPERIAL, runBlocking { deps.store.current() }.units)
    }

    // --- The map's buttons, cards and questions --------------------------------------------------

    @Test fun theSoundButtonMutesForHalfAnHourAndBack() {
        connect()
        session.surface.onSoundTap!!()
        rig.awaitUntil { session.surface.muted }
        val left = runBlocking { deps.store.current() }.mutedUntilMs - System.currentTimeMillis()
        assertTrue("$left", left in 29 * 60_000L..30 * 60_000L)
        session.surface.onSoundTap!!()
        rig.awaitUntil { !session.surface.muted }
    }

    @Test fun anAlertIsTheCarsWhileItsScreenIsUpAndTheNotificationsAfter() {
        connect()
        val sink = deps.dispatch.carSink!!
        assertTrue(sink.show(alert(), false))
        rig.idle()
        controller!!.moveToState(Lifecycle.State.CREATED)
        assertFalse(sink.show(alert(), false))
    }

    @Test fun aNewVehicleIsAskedItsHeightOnceTheMapIsClear() {
        deps.car.privateFlow<String?>("_model").value = "Test Car"
        connect()
        rig.awaitUntil { rig.advance(500); top is NewVehicleScreen }
    }

    @Test fun aMovingDriverIsNotAskedTheHeight() {
        deps.car.privateFlow<String?>("_model").value = "Test Car"
        connect()
        repeat(12) { fix(it * 13.0) }
        assertTrue(top is HomeScreen)
    }

    @Test fun aHostThatSaysNothingOfTheMapsAreaIsAskedForIt() {
        connect { it.copy(vehicles = it.vehicles.copy(heights = mapOf("" to 150))) }
        session.surface.onAreaMissing!!()
        rig.advance(600)
        assertTrue(top is LayoutProbeScreen)
        startTop()
        rig.awaitUntil { rig.advance(500); top is HomeScreen }
    }

    private companion object {
        const val LAT = 52.3
        const val LON = -1.5
        /** Metres in a degree of latitude. */
        const val M = 111_195.0
        const val MPS = 30 * Geo.MPS_PER_MPH
    }
}
