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
        // 2026-10-27: a side card nothing flagged was taken as the panel, saved and restored.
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
        // Bench 2026-10-27: More's card is reported, going back to Home is not.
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
        // The card's width off 424, on the surface, never dropped (hard check 3): the middle of 12–1180.
        assertTrue("${m.panel}", m.panel!!.left >= 0 && kotlin.math.abs(middle(m.panel)!! - 596) <= CarCentreCheck.CENTRE_TOLERANCE_PX)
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
        // Bench 2026-10-27: the host's report at surface 0×0 became a 0–0 panel.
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
        // Bench 2026-10-27: the probe popped before its report was read, so 440–1164 was taken as a clear map.
        // Read with the card up, it only gives the layout: the left part, to 1164.
        val m = MapPanel()
        m.report(Span(440, 1164), clear = false, width = w, nowMs = 0)
        assertNull(m.panel)
        assertTrue(kotlin.math.abs(middle(m.fallback(Span(440, 1164), w))!! - middle(Span(12, 1180))!!) <= CarCentreCheck.CENTRE_TOLERANCE_PX)
    }

    @Test fun withNoPanelACardNeverPushesTheCar() {
        // Bench 2026-10-27: guidance after the bad panel was dropped, the turn card's 424–1804 report.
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

    // --- Right-hand drive, the default (DESIGN.md §1.3, §8 "The car centres itself" 6) ---------------
    // The owner's car, 2026-12-24 and 26: 1920×720 at 240 dpi, the media panel on the left, our map 630–1776.

    private val rhdW = 1920
    private val d = 1.5f
    private val rhdFull = Span(12, 1776)
    private val rhdSplit = Span(630, 1776)
    private val rhdSplitCard = Span(1128, 1776)
    private val rhdFullCard = Span(636, 1776)

    /** One report as `MapSurface.updatePanel` reads it: [probe] while the probe's card is up, [bare] with Home on top and no card. */
    private fun MapPanel.feed(a: Span, now: Long, probe: Boolean = false, bare: Boolean = !probe, grace: Boolean = false) {
        if (probe) probeCard(a, 126, now)
        val proven = bare && uncovered(a, 126, now, d)
        report(a, proven || (bare && !grace && !MapPanel.cardShaped(a.left, 126, d)), rhdW, now, d)
    }

    private fun assertCentred(want: Span, m: MapPanel, last: Span, cardUp: Boolean = false) {
        val got = middle(m.panel ?: m.fallback(last, rhdW, 18, cardUp, d))!!
        assertTrue("middle $got, want ${middle(want)}", kotlin.math.abs(got - middle(want)!!) <= CarCentreCheck.CENTRE_TOLERANCE_PX)
    }

    @Test fun rhdSplitScreenAtTheStartIsLearntFromTheProbe() {
        // Replayed 630, the probe's 1128, then 630 again 330 ms later. The car sat at 960, not 1203.
        val m = MapPanel()
        m.feed(rhdSplit, 0)
        assertNull("the shape alone proves nothing", m.panel)
        m.feed(rhdSplitCard, 600, probe = true)
        assertCentred(rhdSplit, m, rhdSplitCard, cardUp = true)
        m.feed(rhdSplit, 930, grace = true)
        assertEquals(rhdSplit, m.panel)
        assertEquals(1203, middle(m.panel))
    }

    @Test fun rhdFullWidthAtTheStart() {
        // 12, the probe's 636, then 12.
        val m = MapPanel()
        m.feed(rhdFull, 0)
        m.feed(rhdFullCard, 500, probe = true)
        m.feed(rhdFull, 800, grace = true)
        assertEquals(rhdFull, m.panel)
    }

    @Test fun rhdSplitOpensAndClosesInFreeDrive() {
        // Full, split, full: the split is asked about, then learnt once it holds.
        val m = MapPanel()
        m.feed(rhdFull, 0)
        m.feed(rhdSplit, 4_000)
        m.feed(rhdSplitCard, 5_100, probe = true)
        assertCentred(rhdSplit, m, rhdSplitCard)
        m.feed(rhdSplit, 5_400, grace = true)
        m.settle(6_400)
        assertCentred(rhdSplit, m, rhdSplit)
        m.feed(rhdFull, 19_000)
        assertEquals(rhdFull, m.panel)
    }

    @Test fun rhdSplitOpensUnderATurnCard() {
        // Guidance: the turn card is up, so nothing can be asked; the right edge doesn't move in right-hand drive.
        val m = MapPanel()
        m.feed(rhdFull, 0)
        m.feed(rhdFullCard, 1_000, bare = false)
        assertEquals(rhdFull, m.panel)
        m.feed(rhdSplitCard, 5_000, bare = false)
        assertCentred(rhdSplit, m, rhdSplitCard)
        // And closes again under it: 636 is 6 px from the panel's 630, less than any card, so the map is full width again.
        m.feed(rhdFullCard, 9_000, bare = false)
        assertEquals(rhdFull, m.panel)
    }

    @Test fun rhdGuidanceThroughEveryLayoutTheBenchShowed() {
        // Bench, 2026-12-26, a route running throughout: split, our map small on the left, full width, split sliding in.
        val m = MapPanel()
        m.feed(rhdSplitCard, 0, probe = true)
        m.feed(rhdSplit, 200, grace = true)
        m.feed(rhdSplitCard, 30_000, bare = false)
        assertCentred(rhdSplit, m, rhdSplitCard)
        m.feed(Span(12, 618), 40_000, bare = false)
        assertCentred(Span(12, 618), m, Span(12, 618))
        m.feed(rhdFullCard, 90_000, bare = false)
        assertCentred(rhdFull, m, rhdFullCard)
        for ((i, left) in listOf(1248, 1233, 1204, 1179, 1161, 1148, 1140, 1135, 1132, 1130, 1129, 1128).withIndex())
            m.feed(Span(left, 1776), 99_000L + i * 20, bare = false)
        assertCentred(rhdSplit, m, rhdSplitCard)
        // The next preview's wider card leaves it alone.
        m.feed(Span(1224, 1776), 120_000, bare = false)
        assertCentred(rhdSplit, m, Span(1224, 1776))
    }

    @Test fun rhdTheSplitSlidingInWithNothingKnownIsFollowed() {
        val m = MapPanel()
        m.feed(rhdFull, 0)
        m.feed(rhdFullCard, 1_000, bare = false)
        for ((i, left) in listOf(1248, 1179, 1140, 1128).withIndex()) m.feed(Span(left, 1776), 9_000L + i * 50, bare = false)
        assertCentred(rhdSplit, m, rhdSplitCard)
        assertFalse("an estimate is not a layout seen clear", rhdSplit in m.history)
        // Closed, and opened again a minute later: that slide is followed too.
        m.feed(rhdFullCard, 60_000, bare = false)
        assertCentred(rhdFull, m, rhdFullCard)
        for ((i, left) in listOf(1248, 1179, 1140, 1128).withIndex()) m.feed(Span(left, 1776), 120_000L + i * 50, bare = false)
        assertCentred(rhdSplit, m, rhdSplitCard)
    }

    @Test fun rhdTurnCardOnTheSplitMapKeepsThePanel() {
        val m = MapPanel()
        m.feed(rhdSplitCard, 0, probe = true)
        m.feed(rhdSplit, 300, grace = true)
        repeat(3) { m.feed(rhdSplitCard, 5_000L + it, bare = false) }
        assertEquals(rhdSplit, m.panel)
        assertEquals(498, m.cardInset)
    }

    @Test fun rhdAReplayedCardIsStillRefused() {
        // Full width, the last session's card replayed: the probe's card doesn't move it, so it is not the map.
        val m = MapPanel()
        m.feed(rhdFullCard, 0)
        m.feed(rhdFullCard, 600, probe = true)
        m.feed(rhdFullCard, 900, grace = true)
        assertNull(m.panel)
        assertEquals(rhdW / 2, middle(m.fallback(rhdFullCard, rhdW, 18, false, d)))
    }

    @Test fun aNarrowMapBesideTheMusicCardOnTheSmallestScreen() {
        // 800×480, 2026-12-26: 324–792 from 20 down; the probe's card lies across the top (80 down). The car sat at 400.
        val m = MapPanel()
        val split = Span(324, 792)
        m.probeCard(split, 80, 100)
        assertTrue(m.uncovered(split, 20, 300, 1f))
        m.report(split, true, 800, 300, 1f)
        assertEquals(558, middle(m.panel))
        // The turn card, across the top too: nothing moves.
        m.report(split, false, 800, 9_000, 1f)
        assertEquals(split, m.panel)
        // A side card on a wide map whose action strip comes and goes is not taken for one.
        val dhu = MapPanel()
        dhu.probeCard(Span(440, 1804), 84, 100)
        assertFalse(dhu.uncovered(Span(440, 1804), 31, 300, 1f))
    }

    @Test fun theMusicCardOpensAndClosesDuringARouteOnEverySize() {
        // Full width and its turn card, then the split and its turn card, as the bench reports them at each size.
        data class Size(val w: Int, val d: Float, val full: Span, val fullCard: Span, val split: Span, val splitCard: Span)
        for (z in listOf(
            Size(800, 1f, Span(8, 792), Span(340, 792), Span(324, 792), Span(324, 792)),
            Size(1920, 1.5f, Span(12, 1776), Span(636, 1776), Span(630, 1776), Span(1128, 1776)),
            Size(1920, 1f, Span(8, 1824), Span(428, 1824), Span(624, 1824), Span(1040, 1824)),
        )) {
            val m = MapPanel()
            m.report(z.full, true, z.w, 0, z.d)
            m.report(z.fullCard, false, z.w, 5_000, z.d)
            assertEquals("$z", z.full, m.panel)
            m.report(z.splitCard, false, z.w, 20_000, z.d)
            assertTrue("open $z ${m.panel}", kotlin.math.abs(middle(m.panel)!! - middle(z.split)!!) <= CarCentreCheck.CENTRE_TOLERANCE_PX)
            m.report(z.fullCard, false, z.w, 40_000, z.d)
            assertTrue("close $z ${m.panel}", kotlin.math.abs(middle(m.panel)!! - middle(z.full)!!) <= CarCentreCheck.CENTRE_TOLERANCE_PX)
        }
    }

    @Test fun rhdAnOldProbeProvesNothing() {
        val m = MapPanel()
        m.probeCard(rhdSplitCard, 126, 0)
        assertTrue(m.uncovered(rhdSplit, 126, MapPanel.PROBE_PAIR_MS, d))
        assertFalse(m.uncovered(rhdSplit, 126, MapPanel.PROBE_PAIR_MS + 1, d))
        assertFalse("another right edge is another layout", m.uncovered(Span(12, 618), 126, 10, d))
    }

    /** A camera saved (2026-12-30): the host's message cut 88 px off the right for its button, and the car slid 44 px left. */
    @Test fun aMessageOfTheHostsMovesNothing() {
        val m = MapPanel()
        val full = Span(20, 1796)
        m.report(full, clear = true, width = w, nowMs = 0)
        for ((i, a) in listOf(Span(440, 1708), Span(440, 1796), Span(440, 1708)).withIndex()) {
            m.report(a, clear = false, width = w, nowMs = 1_000L + i * 500)
            m.settle(10_000)
            assertEquals(full, m.panel)
        }
        // On a smaller screen it is 76 dp, and on a denser one that many times the density.
        val mg = MapPanel()
        mg.report(Span(24, 1761), clear = true, width = 1785, nowMs = 0, density = 1.5f)
        mg.report(Span(660, 1647), clear = false, width = 1785, nowMs = 1_000, density = 1.5f)
        assertEquals(Span(24, 1761), mg.panel)
    }
}
