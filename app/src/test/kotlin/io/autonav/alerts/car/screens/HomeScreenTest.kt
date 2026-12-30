// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.car.screens

import android.app.Application
import androidx.car.app.model.Action
import androidx.car.app.navigation.model.MessageInfo
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.autonav.alerts.nav.NavInfo
import io.autonav.alerts.nav.NavState
import io.autonav.alerts.nav.StepInfo
import io.autonav.alerts.R
import io.autonav.alerts.alerts.MarkerState
import io.autonav.alerts.core.alerts.Fix
import io.autonav.alerts.data.LimitSource
import io.autonav.alerts.nav.NavUnavailable
import io.autonav.alerts.nav.NavFeed
import io.autonav.alerts.nav.RouteView
import io.autonav.alerts.testing.titleText
import io.autonav.alerts.testing.list
import io.autonav.alerts.testing.CarScreenRig
import io.autonav.alerts.testing.iconRes
import io.autonav.alerts.testing.persistent
import io.autonav.alerts.testing.privateFlow
import io.autonav.alerts.testing.rows
import io.autonav.alerts.testing.tap
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import io.autonav.alerts.nav.TurnType as Sdk

/**
 * The map screen's `NavigationTemplate` (DESIGN.md §8 "Action strip", §9.3, §19.5a): Search · Report · More, all
 * persistent; the host's map strip holds only Pan from car API 5; the set-up
 * message; no card while guiding; and the template re-sent only for a change (hard rule 3). Robolectric main looper; the
 * turn feed is `NavFeed.navInfo`, set here by hand.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class)
class HomeScreenTest {
    private var rig = CarScreenRig()

    @After fun clearFeed() {
        NavFeed.navInfo.value = null
    }

    private fun step(road: String = "Main Rd/A61") = StepInfo(maneuver = Sdk.TURN_LEFT, simpleRoadName = road)

    private fun info(toStep: Int = 150, state: Int = NavState.ENROUTE, toDest: Int? = 12_000, toDestS: Int? = 900): NavInfo =
        NavInfo(
        navState = state, currentStep = step(), remainingSteps = emptyList(),
        distanceToCurrentStepMeters = toStep, timeToCurrentStepSeconds = 20,
        distanceToFinalDestinationMeters = toDest, timeToFinalDestinationSeconds = toDestS,
    )

    /** Home started; nobody is logged in (as on any test machine), then, unless [setup], declared ready. */
    private fun home(setup: Boolean = false): HomeScreen {
        val s = HomeScreen(rig.car, rig.host)
        rig.start(s)
        rig.awaitUntil { rig.deps.nav.unavailable.value != null }
        if (!setup) unavailable(null)
        rig.advance(1_100)
        return s
    }

    private fun unavailable(u: NavUnavailable?) {
        rig.deps.nav.privateFlow<NavUnavailable?>("_unavailable").value = u
        rig.idle()
    }

    private fun guiding(on: Boolean) {
        rig.deps.setRoute(RouteView(guiding = on))
        rig.idle()
    }

    private fun feed(i: NavInfo?) {
        NavFeed.navInfo.value = i
        rig.idle()
    }

    private fun HomeScreen.template() = onGetTemplate() as NavigationTemplate

    private fun NavigationTemplate.strip() = actionStrip!!.actions.map { it.iconRes }

    /** The host colours one button only, so Search and Report are ours on the map (§8 "Action strip"). */
    @Test fun theHostsStripIsMoreInDayOrNightColours() {
        val t = home().template()
        assertEquals(listOf(R.drawable.ic_action_more), t.strip())
        val more = t.actionStrip!!.actions.single()
        assertEquals(0xFFFFFFFF.toInt(), more.backgroundColor!!.color)
        assertEquals("the same whichever the host thinks it is", more.backgroundColor!!.color, more.backgroundColor!!.colorDark)
        assertTrue(t.actionStrip!!.actions.all { it.persistent })
    }

    /** One cancel (hard rule 2): Stop on the map, beside the trip, so none on the strip. */
    @Test fun whileGuidingStopOnTheMapEndsTheRoute() {
        val s = home()
        s.template()
        assertFalse(rig.host.surface.guiding)
        guiding(true)
        assertTrue(s.template().actionStrip!!.actions.none { it.iconRes == R.drawable.ic_action_close || it.title != null })
        assertTrue(rig.host.surface.guiding)
        rig.host.surface.onStopTap!!()
        rig.idle()
        assertFalse(rig.deps.guide.guiding.value)
        s.template()
        assertFalse(rig.host.surface.guiding)
    }

    @Test fun belowCarApi5StopIsOnTheStrip() {
        rig = CarScreenRig(apiLevel = 4)
        val s = home()
        guiding(true)
        assertEquals(listOf(R.drawable.ic_action_search, R.drawable.ic_action_add_camera, R.drawable.ic_action_close, R.drawable.ic_action_more), s.template().strip())
        s.template().actionStrip!!.actions[2].tap()
        rig.idle()
        assertFalse(rig.deps.guide.guiding.value)
    }

    @Test fun theStripIsTheSameWithARoute() {
        val s = home()
        guiding(true)
        assertEquals(listOf(R.drawable.ic_action_more), s.template().strip())
        guiding(false)
        assertEquals(1, s.template().actionStrip!!.actions.size)
    }

    @Test fun fromCarApi5TheMapStripHoldsOnlyPan() {
        val actions = home().template().mapActionStrip!!.actions
        assertEquals(listOf(Action.TYPE_PAN), actions.map { it.type })
    }

    @Test fun belowCarApi5TheHostStripHasPanZoomAndTheOneRecenter() {
        rig = CarScreenRig(apiLevel = 4)
        val actions = home().template().mapActionStrip!!.actions
        assertEquals(Action.TYPE_PAN, actions[0].type)
        assertEquals(listOf(R.drawable.ic_action_zoom_in, R.drawable.ic_action_zoom_out, R.drawable.ic_action_recenter), actions.drop(1).map { it.iconRes })
    }

    @Test fun freeDriveHasNoCardAtAll() {
        val s = home()
        feed(info())
        val t = s.template()
        assertNull(t.navigationInfo)
        assertNull(t.destinationTravelEstimate)
        assertFalse(rig.host.surface.homeCard)
    }

    @Test fun eachSetUpProblemIsAMessageCardSayingWhatToDoOnThePhone() {
        val s = home(setup = true)
        val expected = mapOf(
            NavUnavailable.NOT_LOGGED_IN to "Log in to Mapbox in the phone app's Settings.",
            NavUnavailable.LOCATION_PERMISSION to "Allow location access in the phone app.",
            NavUnavailable.UNKNOWN to "Navigation isn't available right now.",
        )
        expected.forEach { (u, text) ->
            unavailable(u)
            val m = s.template().navigationInfo as MessageInfo
            assertEquals("Finish setup on your phone", m.title.toString())
            assertEquals(text, m.text.toString())
            assertEquals(R.drawable.ic_action_report, m.image!!.icon!!.resId)
            assertTrue("the message is a card on the left", rig.host.surface.homeCard)
        }
    }

    /** The turn and the trip are Mapbox's views on the map (§19.5a): the host shows no card, and no update re-sends. */
    @Test fun aRouteNeverPutsACardOfTheHostsOverTheMap() {
        val s = home()
        guiding(true)
        rig.advance(1_100)
        val before = rig.invalidations(s)
        for (i in listOf(info(), info(toStep = 400), info(state = NavState.REROUTING), info(toStep = 800))) {
            feed(i)
            rig.advance(1_100)
            assertNull(s.template().navigationInfo)
            assertEquals(i.navState == NavState.REROUTING, rig.host.surface.rerouting)
        }
        assertNull(s.template().destinationTravelEstimate)
        assertFalse(rig.host.surface.homeCard)
        assertEquals(before, rig.invalidations(s))
    }

    @Test fun guidingStartingOrStoppingIsAChange() {
        val s = home()
        val before = rig.invalidations(s)
        guiding(true)
        rig.advance(1_100)
        assertEquals(before + 1, rig.invalidations(s))
        guiding(false)
        rig.advance(1_100)
        assertEquals(before + 2, rig.invalidations(s))
    }

    @Test fun searchOpensSearch() {
        home()
        rig.host.surface.onSearchTap!!()
        rig.idle()
        assertEquals("SearchScreen", rig.screens.screensPushed.last().javaClass.simpleName)
    }

    @Test fun moreOpensMore() {
        home().template().actionStrip!!.actions.single().tap()
        rig.idle()
        assertEquals("MoreScreen", rig.screens.screensPushed.last().javaClass.simpleName)
    }

    @Test fun reportWithoutAFixSaysItIsWaiting() {
        home()
        rig.host.surface.onCameraReportTap!!()
        rig.idle()
        assertEquals("Waiting for a GPS fix", rig.appManager.toastsShown.last().toString())
        assertTrue(runBlocking { rig.db.reports().withStatus(io.autonav.alerts.data.ReportStatus.DRAFT) }.isEmpty())
    }

    private fun drive() { rig.deps.coordinator.privateFlow<MarkerState>("_markers").value = MarkerState(lastFix = Fix(52.5, -1.5, 13.4, 274.0, 0L)) }
    private fun drafts() = runBlocking { rig.db.reports().withStatus(io.autonav.alerts.data.ReportStatus.DRAFT) }
    private fun typeScreen(): CameraTypeScreen { rig.host.surface.onCameraReportTap!!(); rig.idle(); return (rig.screens.screensPushed.last() as CameraTypeScreen).also(rig::start) }

    /** §8.5: the button takes where, how fast and which way at once; a type saves it (owner, 2026-12-30). */
    @Test fun theButtonOffersFixedMobileAndSpecsAndAPickSavesTheMomentOfTheTap() {
        rig = CarScreenRig(apiLevel = 4)
        home()
        rig.host.limit = 30 to LimitSource.CAMERA
        drive()
        val s = typeScreen()
        val rows = s.onGetTemplate().list.rows
        assertEquals(listOf("Fixed", "Mobile", "Specs"), rows.map { it.titleText })
        assertTrue("nothing is saved yet", drafts().isEmpty())
        // The car has moved on by the time the type is picked.
        rig.deps.coordinator.privateFlow<MarkerState>("_markers").value = MarkerState(lastFix = Fix(52.6, -1.6, 20.0, 90.0, 0L))
        rows[2].tap()
        rig.awaitUntil { rig.appManager.toastsShown.isNotEmpty() }
        assertEquals("Specs camera saved: 30 mph, heading W", rig.appManager.toastsShown.last().toString())
        val draft = drafts().single()
        assertEquals(io.autonav.alerts.data.ReportKind.NEW_AVERAGE, draft.kind)
        assertEquals(52.5, draft.lat, 1e-9)
        assertEquals(-1.5, draft.lon, 1e-9)
        assertEquals(274f, draft.heading)
        assertEquals(13.4f, draft.speedMps)
        assertEquals(30, draft.speedLimit)
        rows[0].tap()
        rig.idle()
        assertEquals("one press, one camera", 1, drafts().size)
    }

    /** Without a type nothing is kept (owner, 2026-12-30): not on Back, not when nobody answers. */
    @Test fun withoutATypeNothingIsSaved() {
        home()
        drive()
        val s = typeScreen()
        s.onGetTemplate()
        rig.advance(CameraTypeScreen.WAIT_MS + 100)
        assertEquals("Camera not saved: no type picked.", rig.appManager.toastsShown.last().toString())
        assertTrue(rig.screens.screensRemoved.contains(s))
        s.onGetTemplate().list.rows[0].tap()
        rig.idle()
        assertTrue(drafts().isEmpty())
    }
}
