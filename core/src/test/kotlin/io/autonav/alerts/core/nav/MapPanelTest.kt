// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.core.nav

import io.autonav.alerts.core.nav.CarCentreCheck.Span
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hard rule 13, the car in the middle (DESIGN.md §8 "Hard check: car in the middle" 4): replays every
 * bench case that put the car off the middle and checks the panel's middle is the clear map's middle.
 * Sizes are the DHU's: an 1816 px surface, 12 px insets, the host's left cards about 440 px wide.
 */
class MapPanelTest {
    private val w = 1816
    private val clear = Span(12, 1804)
    private val card = Span(440, 1804)
    /** The host's media panel on the left: our map is the right part. */
    private val media = Span(424, 1180)

    private fun middle(s: Span?) = s?.let { (it.left + it.right) / 2 }

    @Test fun anUnflaggedCardNeverTeachesThePanel() {
        // 2026-10-27 22:44: a side card nothing flagged was taken as the panel, saved and restored.
        val m = MapPanel()
        m.report(clear, clear = true, width = w, nowMs = 0)
        m.report(Span(440, 1788), clear = false, width = w, nowMs = 1_000)
        m.settle(10_000)
        assertEquals(middle(clear), middle(m.panel))
    }

    @Test fun aColdStartUnderACardLearnsNothing() {
        val m = MapPanel()
        m.report(card, clear = false, width = w, nowMs = 0)
        m.settle(10_000)
        assertNull(m.panel)
        m.report(clear, clear = true, width = w, nowMs = 20_000)
        assertEquals(clear, m.panel)
    }

    @Test fun aPreviewOverAPreviewKeepsThePanel() {
        val m = MapPanel()
        m.report(clear, clear = true, width = w, nowMs = 0)
        repeat(5) { m.report(card, clear = false, width = w, nowMs = 1_000L + it) }
        assertEquals(clear, m.panel)
        assertEquals(428, m.cardInset)
    }

    @Test fun aLateCardReportAfterBackDoesNotStick() {
        // Back to Home: the closed card's report arrives after Home says the map is clear, then the clear one.
        val m = MapPanel()
        m.report(clear, clear = true, width = w, nowMs = 0)
        m.report(card, clear = true, width = w, nowMs = 5_000)
        m.report(clear, clear = true, width = w, nowMs = 5_200)
        m.settle(7_000)
        assertEquals(clear, m.panel)
    }

    @Test fun aLateCardReportAloneIsCaughtByTheSettleOnlyIfItHolds() {
        // A narrower clear report that is the newest for a full second is the host's layout: taken.
        val m = MapPanel()
        m.report(clear, clear = true, width = w, nowMs = 0)
        m.report(media, clear = true, width = w, nowMs = 5_000)
        assertEquals(clear, m.panel)
        m.settle(5_500)
        assertEquals(clear, m.panel)
        m.settle(6_000)
        assertEquals(media, m.panel)
    }

    @Test fun aCardReportAfterReturningToHomeKeepsTheLearntPanel() {
        // Bench 2026-10-27 23:01–23:03: More's card is reported, going back to Home is not.
        val m = MapPanel()
        m.report(clear, clear = true, width = w, nowMs = 0)
        m.report(Span(440, 1788), clear = false, width = w, nowMs = 1_000)
        m.settle(10_000)
        assertEquals(middle(clear), middle(m.panel))
    }

    @Test fun theMediaPanelOpensAndClosesInFreeDrive() {
        val m = MapPanel()
        m.report(clear, clear = true, width = w, nowMs = 0)
        m.report(media, clear = true, width = w, nowMs = 1_000)
        m.settle(2_000)
        assertEquals(middle(media), middle(m.panel))
        // Closing widens: taken at once.
        m.report(clear, clear = true, width = w, nowMs = 3_000)
        assertEquals(middle(clear), middle(m.panel))
    }

    @Test fun theMediaPanelOpensUnderATurnCard() {
        // The host re-lays out with the card up: the right edge moves, the left is the report's less the card.
        val m = MapPanel()
        m.report(clear, clear = true, width = w, nowMs = 0)
        m.report(card, clear = false, width = w, nowMs = 1_000)
        m.report(Span(424, 1180), clear = false, width = w, nowMs = 2_000)
        // 424 − 428 is −4: clamped onto the surface, never dropped (hard check 3).
        assertEquals(Span(0, 1180), m.panel)
    }

    @Test fun aCardReportPastThePanelRecoversOrDropsIt() {
        val m = MapPanel()
        m.report(media, clear = true, width = w, nowMs = 0)
        // The host shows map left of the panel: the panel is wrong and there's no earlier one that holds it.
        m.report(Span(12, 1180), clear = false, width = w, nowMs = 1_000)
        assertNull(m.panel)
    }

    @Test fun everyScreenAndBackLeavesTheCarInTheMiddle() {
        // Home clear, then preview, More (side card), Recents (no map: never reported), back each time.
        val m = MapPanel()
        var t = 0L
        m.report(clear, clear = true, width = w, nowMs = t)
        for (other in listOf(card, Span(440, 1788), Span(520, 1804), Span(12, 1804))) {
            t += 2_000
            m.report(other, clear = false, width = w, nowMs = t)
            assertEquals(middle(clear), middle(m.panel))
            t += 2_000
            m.report(clear, clear = true, width = w, nowMs = t)
            m.settle(t + 2_000)
            assertEquals(middle(clear), middle(m.panel))
        }
    }

    @Test fun aReportBeforeTheSurfaceNeverMakesAPanel() {
        // Bench 2026-10-27 23:20:10: the host's report at surface 0×0 became a 0–0 panel.
        val m = MapPanel()
        m.report(Span(12, 1180), clear = true, width = 0, nowMs = 0)
        assertNull(m.panel)
        m.report(Span(12, 1180), clear = true, width = w, nowMs = 1)
        assertEquals(Span(12, 1180), m.panel)
    }

    @Test fun theFirstReportsLayoutCentresTheCarBeforeAnyClearMap() {
        // Media panel up, the first report of the connection a card's or the stable area: its right edge sets the layout.
        val m = MapPanel()
        assertTrue(kotlin.math.abs(middle(m.fallback(Span(12, 1180), w))!! - middle(Span(12, 1180))!!) <= CarCentreCheck.CENTRE_TOLERANCE_PX)
    }

    @Test fun theLayoutProbesCardNeverBecomesThePanel() {
        // Bench 2026-10-27 23:55: the probe popped before its report was read, so 440–1164 was taken as a clear map.
        // Read with the card up, it only gives the layout: the left part, to 1164.
        val m = MapPanel()
        m.report(Span(440, 1164), clear = false, width = w, nowMs = 0)
        assertNull(m.panel)
        assertTrue(kotlin.math.abs(middle(m.fallback(Span(440, 1164), w))!! - middle(Span(12, 1180))!!) <= CarCentreCheck.CENTRE_TOLERANCE_PX)
    }

    @Test fun withNoPanelACardNeverPushesTheCar() {
        // Bench 2026-10-27 23:10: guidance after the bad panel was dropped, the turn card's 424–1804 report.
        val m = MapPanel()
        assertEquals(w / 2, middle(m.fallback(Span(424, 1804), w)))
        assertEquals(w / 2, middle(m.fallback(Span(440, 1788), w)))
        assertEquals(w / 2, middle(m.fallback(null, w)))
    }

    @Test fun withNoPanelTheMediaSplitIsReadFromTheRightEdge() {
        val m = MapPanel()
        // Map on the left, a card over it: centred on the left part, within the centre tolerance of 12–1180.
        val split = m.fallback(Span(424, 1180), w)
        assertTrue(kotlin.math.abs(middle(split)!! - middle(media.copy(left = 12))!!) <= CarCentreCheck.CENTRE_TOLERANCE_PX)
        // Map as the host's right-hand panel.
        assertEquals(Span(1216, 1804), m.fallback(Span(1216, 1804), w))
    }

    @Test fun theFallbackIsCentredWhereTheClearReportWillPutIt() {
        // The DHU beside its media panel, 2026-12-24: the probe's report ends 28 px short of the map, a clear one is 12–1180.
        val f = MapPanel().fallback(CarCentreCheck.Span(440, 1164), 1816, margin = 28)
        assertEquals((12 + 1180) / 2, (f.left + f.right) / 2)
    }

    @Test fun aReplayedCardReportIsKnownByItsShape() {
        // Every shape the DHU has reported (debug-nav, to 2026-12-24): left to top.
        for ((left, top) in listOf(440 to 28, 440 to 92, 424 to 88, 440 to 84, 440 to 31)) assertTrue("$left,$top", MapPanel.cardShaped(left, top, 1f))
        for ((left, top) in listOf(12 to 88, 1216 to 96)) assertFalse("$left,$top", MapPanel.cardShaped(left, top, 1f))
        assertTrue("in dp, not pixels", MapPanel.cardShaped(660, 138, 1.5f))
    }
}
