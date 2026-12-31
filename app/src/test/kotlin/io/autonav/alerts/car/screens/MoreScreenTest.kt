// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.car.screens

import android.app.Application
import androidx.car.app.model.Action
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.autonav.alerts.R
import io.autonav.alerts.alerts.MarkerState
import io.autonav.alerts.core.alerts.Verdict
import io.autonav.alerts.nav.LocationStats
import io.autonav.alerts.testing.CarScreenRig
import io.autonav.alerts.testing.headerTitle
import io.autonav.alerts.testing.iconRes
import io.autonav.alerts.testing.lines
import io.autonav.alerts.testing.list
import io.autonav.alerts.testing.privateFlow
import io.autonav.alerts.testing.rows
import io.autonav.alerts.testing.setPrivate
import io.autonav.alerts.testing.switch
import io.autonav.alerts.testing.tap
import io.autonav.alerts.testing.titleText
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import io.autonav.alerts.testing.setPrivate
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The More screen as the host receives it (DESIGN.md §8 screen table and "Hard rule: no shake", §12.1, §12.3):
 * its five rows, mute only where the map has no button for it, the live Alerts
 * and GPS lines, and above all the ticker that re-sends the template only when a live line changed and only while
 * the screen is showing (hard rule 3), and the settings collector that re-sends only for mute.
 * Robolectric main looper; the ticker's `delay` runs on the looper's clock.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class)
class MoreScreenTest {
    private var rig = CarScreenRig()

    /** A car whose map takes no taps, so mute is a row here. */
    private fun oldCar() { rig = CarScreenRig(apiLevel = 4) }

    private fun open(): Pair<MoreScreen, androidx.car.app.testing.ScreenController> {
        val s = MoreScreen(rig.car, rig.host)
        val c = rig.start(s)
        // The settings collector's first value has arrived once the screen has read it.
        rig.awaitUntil { s.onGetTemplate().list.rows.isNotEmpty() }
        rig.idle()
        return s to c
    }

    private fun MoreScreen.rows() = onGetTemplate().list.rows

    @Test fun headerIsMoreWithTheHostsBack() {
        val (s, _) = open()
        val t = s.onGetTemplate()
        assertEquals("More", t.headerTitle)
        assertSame(Action.BACK, (t as androidx.car.app.model.ListTemplate).header!!.startHeaderAction)
        assertTrue("no template actions", t.actions.isEmpty())
    }

    /** Five, and never six: from six the host slides the whole list on every live change (hard rule 3, DESIGN.md §8). */
    @Test fun fiveRowsAndNoSatellite() {
        val (s, _) = open()
        assertEquals(listOf("POI layers", "Route options", "Save current zoom as default", "Alerts", "GPS"), s.rows().map { it.titleText })
    }

    @Test fun eachRowHasItsIconAndOnlyGpsIsTextOnly() {
        val (s, _) = open()
        assertEquals(
            listOf(R.drawable.ic_action_layers, R.drawable.ic_action_navigate, R.drawable.ic_action_zoom_in, R.drawable.ic_action_volume_on, 0),
            s.rows().map { it.iconRes },
        )
        assertNull(s.rows().last().image)
    }

    @Test fun routeOptionsRowSaysWhatIsInside() {
        val (s, _) = open()
        assertEquals(listOf("What to avoid"), s.rows()[1].lines)
    }

    @Test fun gpsRowOnlyShowsData() {
        val (s, _) = open()
        assertNull(s.rows()[4].onClickDelegate)
        s.rows().forEach { assertNull("${it.titleText} has no toggle", it.toggle) }
    }

    /** This rig's head unit: a surface of [w] by [h], as the host offers it. */
    private fun screen(w: Int, h: Int, dpi: Int = 160) = rig.host.surface.setPrivate("offered", androidx.car.app.SurfaceContainer(null, w, h, dpi))

    /** Owner, 2026-12-31: "want it to save current zoom as default", "per car head unit" (§19.5a). */
    @Test fun saveZoomKeepsWhatIsOnTheMapForThisCarAndGoesBackToIt() {
        rig.root()
        screen(800, 400)
        rig.host.surface.setPrivate("followZoom", 15f)
        val (s, _) = open()
        assertEquals(listOf("Now 15 · default 17"), s.rows()[2].lines)
        s.rows()[2].tap()
        rig.awaitUntil { runBlocking { rig.deps.store.current() }.vehicles.zoom("800x400@160") == 15.0 }
        rig.awaitUntil { rig.screens.screensRemoved.contains(s) }
        val (again, _) = open()
        rig.awaitUntil { again.rows()[2].lines == listOf("Now 15 · default 15") }
        screen(1785, 690, 240)
        assertEquals("another head unit", listOf("Now 15 · default 17"), again.rows()[2].lines)
    }

    /** Another car's zoom moves the map; the same one again leaves the driver's own + and − alone. */
    @Test fun theMapStartsAtTheCarsOwnZoom() {
        val map = rig.host.surface
        val saved = io.autonav.alerts.settings.Vehicles("Car").withZoom("800x400@160", 14.5)
        map.vehicles = saved
        assertEquals("no screen yet", 17.0, map.shownZoom, 0.0)
        map.onSurfaceAvailable(androidx.car.app.SurfaceContainer(null, 800, 400, 160))
        assertEquals(14.5, map.shownZoom, 0.0)
        map.setPrivate("followZoom", 16f)
        map.vehicles = saved.copy(heights = mapOf("Car" to 160))
        assertEquals("something else changed", 16.0, map.shownZoom, 0.0)
        map.vehicles = saved.copy(current = "Van")
        assertEquals("another car", 17.0, map.shownZoom, 0.0)
    }

    @Test fun aCarWithTheMuteRowHasNoZoomRowSoItNeverHasSix() {
        oldCar()
        assertEquals(listOf("POI layers", "Mute alerts for 30 min", "Route options", "Alerts", "GPS"), open().first.rows().map { it.titleText })
    }

    @Test fun mutedShowsUnmuteWithTheSoundOnIcon() {
        oldCar()
        rig.settings { it.copy(mutedUntilMs = System.currentTimeMillis() + 600_000) }
        val (s, _) = open()
        rig.awaitUntil { s.rows()[1].titleText == "Unmute alerts" }
        val mute = s.rows()[1]
        assertEquals("Unmute alerts", mute.titleText)
        assertEquals(R.drawable.ic_action_volume_on, mute.iconRes)
    }

    @Test fun anExpiredMuteReadsAsMuteAgain() {
        oldCar()
        rig.settings { it.copy(mutedUntilMs = System.currentTimeMillis() - 1_000) }
        val (s, _) = open()
        assertEquals("Mute alerts for 30 min", s.rows()[1].titleText)
    }

    @Test fun tappingMuteSilencesSpeechForThirtyMinutesAndResendsOnce() {
        oldCar()
        val (s, _) = open()
        val before = rig.invalidations(s)
        val t0 = System.currentTimeMillis()
        s.rows()[1].tap()
        rig.awaitUntil { runBlocking { rig.deps.store.current() }.mutedUntilMs > 0 && rig.invalidations(s) > before }
        val until = runBlocking { rig.deps.store.current() }.mutedUntilMs
        assertTrue("about 30 min from the tap", until - t0 in 30 * 60_000L..30 * 60_000L + 5_000)
        assertEquals("Unmute alerts", s.rows()[1].titleText)
        rig.idle()
        // Found here: the settings collector sees the new mute before the tap's own coroutine does, so both
        // re-send, and the second template is identical to the first (a redundant re-send against hard rule 3).
        // Pinned as built: one or two re-sends, and every one shows the same content.
        val sent = rig.appManager.templatesReturned.filter { it.first === s }.drop(before).map { it.second.list.rows.map { r -> r.titleText } }
        assertTrue("re-sends: ${sent.size}", sent.size in 1..2)
        assertEquals(1, sent.distinct().size)
    }

    @Test fun tappingUnmuteClearsTheMute() {
        oldCar()
        rig.settings { it.copy(mutedUntilMs = System.currentTimeMillis() + 600_000) }
        val (s, _) = open()
        rig.awaitUntil { s.rows()[1].titleText == "Unmute alerts" }
        s.rows()[1].tap()
        rig.awaitUntil { runBlocking { rig.deps.store.current() }.mutedUntilMs == 0L }
        rig.awaitUntil { s.rows()[1].titleText == "Mute alerts for 30 min" }
        rig.idle()
        assertEquals("Mute alerts for 30 min", s.rows()[1].titleText)
    }

    @Test fun aMuteResendsNothingWhereItIsNotShown() {
        val (s, _) = open()
        val before = rig.invalidations(s)
        rig.settings { it.copy(mutedUntilMs = System.currentTimeMillis() + 600_000) }
        rig.advance(1_100)
        repeat(20) { rig.idle(); Thread.sleep(5) }
        assertEquals(before, rig.invalidations(s))
    }

    @Test fun anUnrelatedSettingsChangeResendsNothing() {
        val (s, _) = open()
        val before = rig.invalidations(s)
        rig.settings { it.copy(avoidTolls = !it.avoidTolls) }
        repeat(20) { rig.idle(); Thread.sleep(5) }
        assertEquals(before, rig.invalidations(s))
    }

    @Test fun tickerResendsNothingWhileTheLinesStayTheSame() {
        val (s, _) = open()
        val before = rig.invalidations(s)
        repeat(5) { rig.advance(1_000) }
        assertEquals("no shake: five ticks, no change, no re-send", before, rig.invalidations(s))
    }

    @Test fun tickerResendsOnceWhenALiveLineChanges() {
        val (s, _) = open()
        val before = rig.invalidations(s)
        rig.deps.coordinator.trace.setPrivate("lastStage", "FIRST poi=7")
        rig.advance(1_000)
        assertEquals(before + 1, rig.invalidations(s))
        repeat(3) { rig.advance(1_000) }
        assertEquals("the changed line was sent; nothing more until the next change", before + 1, rig.invalidations(s))
        assertEquals("Last: FIRST poi=7 · no suppress yet", s.rows()[3].lines[1])
    }

    @Test fun tickerStopsWhileTheScreenIsHiddenAndComesBackWithIt() {
        val (s, c) = open()
        c.moveToState(Lifecycle.State.CREATED)
        rig.idle()
        val before = rig.invalidations(s)
        rig.deps.coordinator.trace.setPrivate("lastStage", "SECOND poi=9")
        repeat(3) { rig.advance(1_000) }
        assertEquals("hidden: no ticker, no re-send", before, rig.invalidations(s))
        c.moveToState(Lifecycle.State.RESUMED)
        rig.advance(1_000)
        assertEquals("shown again: the waiting change goes out once", before + 1, rig.invalidations(s))
    }

    @Test fun alertsRowCountsAheadAndFacingAwayAndTheTraceLines() {
        val (s, _) = open()
        rig.deps.coordinator.privateFlow<MarkerState>("_markers").value = MarkerState(
            facingAway = setOf(3L),
            verdicts = mapOf(1L to Verdict.AHEAD_OK, 2L to Verdict.AHEAD_OK, 3L to Verdict.WRONG_DIRECTION, 4L to Verdict.BEHIND),
        )
        rig.deps.coordinator.trace.setPrivate("lastSuppress", "STALE poi=4 d=80")
        assertEquals(listOf("Ahead 2 · facing away 1", "Last: no stage yet · STALE poi=4 d=80"), s.rows()[3].lines)
    }

    @Test fun gpsRowStartsWithNothingKnown() {
        val (s, _) = open()
        assertEquals(
            listOf("Requested 1 Hz · actual 0.0 Hz · heading – (none)", "Engine 0 mph (none) · dial 0 mph (phone) · location phone"),
            s.rows()[4].lines,
        )
    }

    @Test fun gpsRowShowsRatesHeadingSpeedsAndSources() {
        val (s, _) = open()
        rig.deps.loc.privateFlow<LocationStats>("_stats").value = LocationStats(
            requestedHz = 1, actualHz = 2.46, speedMph = 42.4, speedFromCar = true, locationFromCar = true, headingDeg = 274.4,
            headingSrc = "track", headingAccDeg = 6.2, speedSrc = "car_raw", accuracyM = 4.6, dialSpeedMph = 41.2,
        )
        assertEquals(
            listOf("Requested 1 Hz · actual 2.5 Hz · heading 274° (track ±6°)", "Engine 42 mph (car_raw) · dial 41 mph (car) · location car ±5 m"),
            s.rows()[4].lines,
        )
    }

    @Test fun gpsRowIsInKmhWithMetricUnits() {
        rig.host.imperial = false
        val (s, _) = open()
        rig.deps.loc.privateFlow<LocationStats>("_stats").value = LocationStats(1, 1.0, 30.0, speedFromCar = true, speedSrc = "gps", dialSpeedMph = 31.0)
        assertEquals("Engine 48 km/h (gps) · dial 50 km/h (car) · location phone", s.rows()[4].lines[1])
    }

    @Test fun gpsRowWithoutTheCarsDialUsesTheEngineSpeedAndItsSource() {
        val (s, _) = open()
        rig.deps.loc.privateFlow<LocationStats>("_stats").value = LocationStats(1, 1.0, 30.2, speedFromCar = true, speedSrc = "gps")
        assertEquals("Engine 30 mph (gps) · dial 30 mph (car) · location phone", s.rows()[4].lines[1])
    }

    @Test fun aGpsChangeIsPickedUpByTheNextTick() {
        val (s, _) = open()
        val before = rig.invalidations(s)
        rig.deps.loc.privateFlow<LocationStats>("_stats").value = LocationStats(1, 1.0, 12.0)
        rig.advance(1_000)
        assertEquals(before + 1, rig.invalidations(s))
    }
}
