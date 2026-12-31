// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.car.screens

import android.app.Application
import androidx.car.app.model.Action
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Row
import androidx.car.app.navigation.model.RoutePreviewNavigationTemplate
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.autonav.alerts.nav.Destination
import io.autonav.alerts.nav.RouteInfo
import io.autonav.alerts.nav.RouteChoice
import io.autonav.alerts.nav.RouteView
import io.autonav.alerts.testing.CarScreenRig
import io.autonav.alerts.testing.lines
import io.autonav.alerts.testing.rows
import io.autonav.alerts.testing.setPrivate
import io.autonav.alerts.testing.tap
import io.autonav.alerts.testing.titleText
import io.autonav.alerts.testing.mapboxRoute
import io.autonav.alerts.testing.privateFlow
import io.autonav.alerts.testing.zone
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The route preview (DESIGN.md §8 "Route preview" row, §8.3a): the loading preview under the destination's name,
 * the driver-worded error with Back, and a row for each route with the selected one ticked and named on the one
 * Go (hard rule 2: no Stop here, no Go per row); Back without Go abandons the preview, Go remembers the place in
 * Recents first. The routes need Mapbox, so they are set by hand once the real
 * `setDestination` has failed for want of a login. Robolectric main looper.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class)
class RoutePreviewScreenTest {
    private val rig = CarScreenRig()
    private val tesco = Destination("Tesco", 52.5, -1.5, address = "Tesco, Anytown")
    /** The lifecycle of the preview under test, as the host drives it. */
    private lateinit var ctl: androidx.car.app.testing.ScreenController

    /** A preview whose real routing has finished (no login here, so an error), then given [view] as if it had worked. */
    private fun preview(view: RouteView = RouteView(destination = tesco)): RoutePreviewScreen {
        rig.root()
        val s = RoutePreviewScreen(rig.car, rig.host, tesco)
        ctl = rig.start(s)
        rig.awaitUntil { s.onGetTemplate() is MessageTemplate }
        s.setPrivate("error", null)
        rig.deps.setRoute(view)
        return s
    }

    private fun RoutePreviewScreen.template() = onGetTemplate() as RoutePreviewNavigationTemplate

    private fun RoutePreviewScreen.rows(): List<Row> = template().itemList!!.rows

    private val fastest = RouteInfo(seconds = 3_600, meters = 60_000, freeFlowSeconds = 3_000, firstJamMeters = 20_000, description = "M1, A38")
    private val other = RouteInfo(seconds = 3_900, meters = 58_000, freeFlowSeconds = 3_800, description = "A61")
    private val one = RouteView(destination = tesco, choices = listOf(RouteChoice.of(0, fastest)))
    private val pair = RouteView(destination = tesco, selected = 1, choices = listOf(RouteChoice.of(0, fastest), RouteChoice.of(1, other)))

    @Test fun withoutALoginThePreviewSaysWhyAndOffersBack() {
        rig.root()
        val s = RoutePreviewScreen(rig.car, rig.host, tesco)
        rig.start(s)
        rig.awaitUntil { s.onGetTemplate() is MessageTemplate }
        val t = s.onGetTemplate() as MessageTemplate
        assertEquals("Navigation isn't available (log in to Mapbox in the phone app's Settings)", t.message.toString())
        assertEquals("Tesco", t.header!!.title.toString())
        assertSame(Action.BACK, t.header!!.startHeaderAction)
        assertEquals(listOf("Back"), t.actions.map { it.title.toString() })
        t.actions.single().tap()
        rig.idle()
        assertTrue(rig.screens.screensRemoved.contains(s))
    }

    @Test fun whileLoadingItIsTheHostsLoadingPreviewUnderTheDestination() {
        val s = preview()
        s.setPrivate("loading", true)
        val t = s.template()
        assertTrue(t.isLoading)
        assertEquals("Tesco", t.header!!.title.toString())
        assertSame(Action.BACK, t.header!!.startHeaderAction)
        assertNull(t.navigateAction)
    }

    @Test fun noRouteFoundIsAMessageNotAnEmptyPreview() {
        val t = preview().onGetTemplate() as MessageTemplate
        assertEquals("Couldn't find a route there", t.message.toString())
        assertEquals(listOf("Back"), t.actions.map { it.title.toString() })
    }

    @Test fun oneRouteIsOneRowWithoutATickAndAPlainGo() {
        val t = preview(one).template()
        val row = t.itemList!!.rows.single()
        assertEquals("   · Fastest via M1, A38", row.titleText)
        assertEquals(listOf("   · some traffic +10 min", "Queue in 12.4 mi · ~20 min"), row.lines)
        assertNull("no tick with one route", row.image)
        assertEquals("Go", t.navigateAction!!.title.toString())
        // Debug builds only: the bench's Simulate (AGENTS.md §4); nothing else on the strip, and no Stop.
        assertEquals(listOf("Simulate"), t.actionStrip!!.actions.map { it.title.toString() })
    }

    @Test fun noWayRoundTheLowBridgesIsSaidOnTheRoute() {
        val row = preview(one.copy(choices = one.choices.map { it.copy(note = "No route found that avoids low bridges") })).rows().single()
        assertEquals("No route found that avoids low bridges", row.lines[1])
    }

    @Test fun everyRouteGoesByItsMainRoadWithTrafficAndQueueBelow() {
        val rows = preview(pair).rows()
        assertEquals(listOf("   · Fastest via M1, A38", "   · Via A61"), rows.map { it.titleText })
        assertEquals(listOf("   · light traffic +2 min", "No queues expected"), rows[1].lines)
        assertEquals("a road without a name", "Alternative 2", RouteChoice.of(2, other.copy(description = null)).label)
    }

    @Test fun theSelectedRouteIsTickedHighlightedAndNamedOnGo() {
        val t = preview(pair).template()
        assertEquals(1, t.itemList!!.selectedIndex)
        assertTrue("a tick or a circle on each of two rows", t.itemList!!.rows.all { it.image != null })
        assertEquals("Go · Via A61", t.navigateAction!!.title.toString())
        rig.deps.setRoute(pair.copy(selected = 0))
        assertEquals("Go · Fastest", preview(pair.copy(selected = 0)).template().navigateAction!!.title.toString())
    }

    @Test fun aRouteWithoutTrafficDataHasNoQueueLine() {
        assertEquals(listOf("  "), preview(RouteView(destination = tesco, choices = listOf(RouteChoice.of(0, RouteInfo(600, 9_000))))).rows().single().lines)
    }

    @Test fun aRouteThatHasGoneSaysSoAndResendsOnce() {
        val s = preview(pair)
        val before = rig.invalidations(s)
        s.template().itemList!!.onSelectedDelegate!!.sendSelected(0, object : androidx.car.app.OnDoneCallback {})
        rig.awaitUntil { rig.appManager.toastsShown.isNotEmpty() }
        assertEquals("Couldn't switch to that route", rig.appManager.toastsShown.last().toString())
        assertEquals(before + 1, rig.invalidations(s))
    }

    @Test fun onScreenTheMapShowsTheWholeRouteAndTheBenchCanFindIt() {
        val s = preview()
        assertTrue(rig.host.surface.previewShowing)
        assertSame(s, RoutePreviewScreen.showing)
        ctl.moveToState(Lifecycle.State.CREATED)
        assertFalse(rig.host.surface.previewShowing)
        assertNull(RoutePreviewScreen.showing)
    }

    @Test fun backWithoutGoAbandonsThePreview() {
        val s = preview(one)
        assertNotNull(rig.deps.guide.destination.value)
        ctl.moveToState(Lifecycle.State.DESTROYED)
        assertNull("the preview's route is cleared (§8)", rig.deps.guide.destination.value)
    }

    @Test fun goRemembersThePlaceInRecentsAndWithNoConfirmedRouteStaysOnThePreview() {
        // The rig has no Mapbox, so no route was found: guidance must not start, and the preview
        // stays with its destination instead of closing on nothing (DESIGN.md §9.3, 2026-11-01).
        val s = preview(one)
        s.template().navigateAction!!.tap()
        rig.awaitUntil { runBlocking { rig.db.places().list() }.isNotEmpty() }
        rig.idle()
        val recent = runBlocking { rig.db.places().list() }.single()
        assertEquals("Tesco", recent.name)
        assertEquals("Tesco, Anytown", recent.address)
        assertFalse("not popped without a confirmed route", rig.screens.screensRemoved.contains(s))
        assertFalse(rig.deps.guide.guiding.value)
        assertNotNull("Go is not an abandon", rig.deps.guide.destination.value)
    }

    /** §6.6: each card says its own, so the driver can take the one that goes round; what costs money comes first, and a toast gives it all. */
    @Test fun everyCardNamesTheZonesItsRouteGoesThrough() {
        rig.zone("Ashbridge Clean Air Zone", 52.31, -1.5); rig.zone("Brackley Low Emission Zone", 52.31, -1.5, on = false)
        val s = preview(pair.copy(choices = pair.choices.map { it.copy(note = "This route has an unpaved road") }))
        val round = mapboxRoute(52.30 to -1.5, 52.30 to -1.4, 52.32 to -1.4, 52.32 to -1.5)
        rig.deps.guide.setPrivate("preview", listOf(mapboxRoute(52.30 to -1.5, 52.32 to -1.5), round))
        fun pick(i: Int) { s.template().itemList!!.onSelectedDelegate!!.sendSelected(i, object : androidx.car.app.OnDoneCallback {}) }
        pick(1)
        rig.awaitUntil { s.rows()[0].lines[1].contains("Ashbridge") }
        assertEquals("not picked, and still says so", "0.5 mi: Ashbridge Clean Air Zone · This route has an unpaved road", s.rows()[0].lines[1])
        assertEquals("This route has an unpaved road", s.rows()[1].lines[1])
        assertTrue(rig.appManager.toastsShown.isEmpty())
        pick(0)
        rig.awaitUntil { rig.appManager.toastsShown.isNotEmpty() }
        assertEquals("0.5 mi: Ashbridge Clean Air Zone · This route has an unpaved road", s.rows()[0].lines[1])
        assertEquals("On this route: 0.5 mi: Ashbridge Clean Air Zone. This route has an unpaved road", rig.appManager.toastsShown.single().toString())
    }

    /** The card's width is Android Auto's: it takes the longest that fits. */
    @Test fun aLineTooLongForTheCardHasShorterOnes() {
        fun zone(name: String) = io.autonav.alerts.core.nav.RouteZones.OnRoute(name, 4_667.0).let {
            val uk = io.autonav.alerts.core.alerts.Units.IMPERIAL
            RoutePreviewScreen.Companion.RouteWarning(name, RoutePreviewScreen.zoneLineText(it, uk), "", RoutePreviewScreen.zoneShortText(it, uk))
        }
        fun lengths(vararg w: RoutePreviewScreen.Companion.RouteWarning) = RoutePreviewScreen.warningLine(w.asList()).let { listOf(it.toString()) + it.variants.map(CharSequence::toString) }.distinct()
        assertEquals(listOf("2.9 mi: Birmingham Clean Air Zone", "2.9 mi: Birmingham Clean Air"), lengths(zone("Birmingham Clean Air Zone")))
        assertEquals(listOf("2.9 mi: London Congestion Charge · 2.9 mi: Bath Clean Air Zone", "2.9 mi: London Congestion Charge +1", "2.9 mi: London Congestion +1"),
            lengths(zone("London Congestion Charge"), zone("Bath Clean Air Zone")))
    }

    /** Owner, 2026-12-31: a congestion charge is red on the card, in every length, and nothing else is. */
    @Test fun aCongestionChargeIsRed() {
        rig.zone("Ashbridge Congestion Charge", 52.31, -1.5); rig.zone("Brackley Clean Air Zone", 52.33, -1.5)
        val s = preview(one)
        rig.deps.guide.setPrivate("preview", listOf(mapboxRoute(52.30 to -1.5, 52.35 to -1.5)))
        s.template().itemList!!.onSelectedDelegate!!.sendSelected(0, object : androidx.car.app.OnDoneCallback {})
        rig.awaitUntil { s.rows().single().lines[1].contains("Ashbridge") }
        val line = s.rows().single().texts[1]
        for (text in listOf(line.toCharSequence()) + line.variants) {
            val red = (text as android.text.Spanned).getSpans(0, text.length, androidx.car.app.model.ForegroundCarColorSpan::class.java).single()
            assertEquals(RoutePreviewScreen.CHARGE_RED, red.color)
            val part = text.substring(text.getSpanStart(red), text.getSpanEnd(red))
            assertTrue(part, part.startsWith("0.5 mi: Ashbridge Congestion") && "Brackley" !in part && "+" !in part)
        }
    }

    /** §6.6: the cards go by the car's fuel, as the alerts do. */
    @Test fun anElectricCarsCardNamesOnlyTheCongestionCharge() {
        rig.zone("Ashbridge Clean Air Zone", 52.31, -1.5); rig.zone("Dunmere Congestion Charge", 52.33, -1.5)
        val route = listOf(io.autonav.alerts.core.geo.LatLngPoint(52.30, -1.5), io.autonav.alerts.core.geo.LatLngPoint(52.35, -1.5))
        fun named() = kotlinx.coroutines.runBlocking { RoutePreviewScreen.routeWarnings(rig.deps, listOf(route)).single().map { it.same } }
        assertEquals(listOf("Ashbridge Clean Air Zone", "Dunmere Congestion Charge"), named())
        rig.settings { it.copy(fuelType = io.autonav.alerts.settings.FuelType.ELECTRIC) }
        assertEquals(listOf("Dunmere Congestion Charge"), named())
    }

    @Test fun aChargingZonesLineNamesItAndHowFar() {
        val on = io.autonav.alerts.core.nav.RouteZones.OnRoute("Bath Clean Air Zone", 5_150.0)
        assertEquals("3.2 mi: Bath Clean Air Zone", RoutePreviewScreen.zoneLineText(on, io.autonav.alerts.core.alerts.Units.IMPERIAL))
        assertEquals("5.2 km: Bath Clean Air Zone", RoutePreviewScreen.zoneLineText(on, io.autonav.alerts.core.alerts.Units.METRIC))
        assertEquals("Here: Bath Clean Air Zone", RoutePreviewScreen.zoneLineText(on.copy(alongM = 0.0), io.autonav.alerts.core.alerts.Units.IMPERIAL))
        assertEquals("3.2 mi: Edinburgh LEZ", RoutePreviewScreen.zoneShortText(on.copy(name = "Edinburgh Low Emission Zone"), io.autonav.alerts.core.alerts.Units.IMPERIAL))
        assertEquals("Bath Clean Air Zone, in 3 miles", RoutePreviewScreen.zoneLineText(on, io.autonav.alerts.core.alerts.Units.IMPERIAL, spoken = true))
    }

    @Test fun theLowBridgeLineSaysHowManyHowFarAndTheLowest() {
        // DESIGN.md §6.5 "Warned on the route preview": count, distance along the route to the first, lowest height.
        val imperial = io.autonav.alerts.core.alerts.Units.IMPERIAL
        val metric = io.autonav.alerts.core.alerts.Units.METRIC
        val names = mapOf(191 to "Bridge - 6ft 3in", 396 to "Bridge - 13ft")
        val on = { n: Int, cm: Int?, along: Double -> io.autonav.alerts.core.nav.RouteBridges.OnRoute(n, cm, along, names[cm]) }
        val miles3 = 3.2 * 1609.344
        assertEquals("Low bridge 6ft 3in in 3.2 mi", RoutePreviewScreen.bridgeLineText(on(1, 191, miles3), imperial))
        assertEquals("3 low bridges, first in 3.2 mi, lowest 6ft 3in", RoutePreviewScreen.bridgeLineText(on(3, 191, miles3), imperial))
        assertEquals("Low bridge 1.9m in 850 m", RoutePreviewScreen.bridgeLineText(on(1, 191, 850.0), metric))
        assertEquals("2 low bridges, first in 150 yd", RoutePreviewScreen.bridgeLineText(on(2, null, 140.0), imperial))
        assertEquals("Low bridge in 5.1 km", RoutePreviewScreen.bridgeLineText(on(1, null, 5100.0), metric))
        // Spoken on a reroute: in words.
        assertEquals("3 low bridges, the first in 3 miles, lowest 6 foot 3 inches",
            RoutePreviewScreen.bridgeLineText(on(3, 191, miles3), imperial, spoken = true))
        assertEquals("Low bridge, 13 foot, in half a mile", RoutePreviewScreen.bridgeLineText(on(1, 396, 800.0), imperial, spoken = true))
    }
}
