// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.core.nav

import io.autonav.alerts.core.nav.CarCentreCheck.Span
import kotlin.math.abs

/**
 * The map panel the car is centred across (DESIGN.md §8 "Where the car sits", "Hard check: car in
 * the middle" 4; hard rule 13). Pure: `MapSurface` feeds it the host's visible-area reports on the
 * main thread, in surface pixels. The panel is learnt **only from a clear map** (Home on top with no
 * card): any other screen or card counts as card up by default and can never teach it, so a new
 * screen can't put the car off the middle (owner, 2026-10-27). A clear report wider than the panel is
 * taken at once, a narrower one only after it has held [SETTLE_MS] ([settle]).
 */
class MapPanel(private val settleMs: Long = SETTLE_MS) {
    /** The panel, or null before a clear report this connection ([fallback] is used meanwhile). */
    var panel: Span? = null
        private set
    /** The last few panels, oldest first, to recover from one the hard check proves wrong. */
    var history: List<Span> = emptyList()
        private set
    /** The host's left card inset last measured against [panel]. */
    var cardInset = 0
        private set
    /** The last report read while the layout probe's own card was up, its top edge, and when it came ([uncovered]). */
    private var probed: Triple<Span, Int, Long>? = null
    /** When [panel] was first worked out from under a card in this slide, or null when it was reported clear. */
    private var estimatedAt: Long? = null
    /** A narrower clear report and when it came, waiting to hold [settleMs]. */
    private var pending: Pair<Span, Long>? = null

    /**
     * A visible-area report [area] on a [width]-pixel surface at [nowMs]; [clear] only while Home is on
     * top with no card; [density] is the surface's pixels per dp. Returns a line for the log when the panel changed or a change is pending, else null.
     */
    fun report(area: Span, clear: Boolean, width: Int, nowMs: Long, density: Float = 1f): String? {
        // No surface yet: nothing to clamp against, so the report says nothing about the panel (§8).
        if (width <= 0) return null
        val a = clamp(area, width)
        // A newer report replaces any narrower one still waiting.
        pending = null
        val p = panel
        if (clear) {
            if (p == null || CarCentreCheck.holds(a, p)) return set(a, "clear")
            pending = a to nowMs
            return "panel narrower $a pending ${settleMs}ms"
        }
        // A message of the host's (an alert with Undo, 2026-12-30): it moves its button to the bottom right and leaves it out
        // from the right, a button's width. The map itself hasn't moved.
        if (p != null && (p.right - a.right) / density in BUTTON_ASIDE_DP) { measure(a); return null }
        // Card up: never a panel. The host re-laid out with the card up when (§8 "The car centres itself" 6): the right
        // edge moved; or the left passed the middle by more than any card reaches (a right-hand map opened); or the
        // card's edge all but meets the panel's, which no card's can (it closed). The host slides its panels, so
        // the first estimate is followed until the slide is over.
        val inset = p?.let { a.left - it.left } ?: 0
        val relaid = p != null && (abs(a.right - p.right) > PANEL_MOVE_PX ||
            (a.left > width / 2 && inset > width / 2) ||
            (inset > CarCentreCheck.PANEL_SLACK_PX && inset < CARD_MIN_DP * density) ||
            estimatedAt?.let { nowMs - it <= SLIDE_MS } == true)
        val line = if (relaid) set(underCard(a, width, density), "card moved", known = false)
            .also { if (estimatedAt?.let { nowMs - it <= SLIDE_MS } != true) estimatedAt = nowMs } else null
        return check(a) ?: line.also { measure(a) }
    }

    /** Remembers [area] and its [top], reported at [nowMs] while the layout probe's card was up, for [uncovered]. */
    fun probeCard(area: Span, top: Int, nowMs: Long) { probed = Triple(area, top, nowMs) }

    /**
     * Whether [area] with its [top] edge, reported at [nowMs] with Home on top, is the map with no card on it, proved by the probe:
     * a card only moves the left edge right, so the probe's own report had the same right edge and a left edge
     * at least [CARD_MIN_DP] further right, a moment ago (§8 "The car centres itself" 6). On a map too narrow for
     * a side card ([NARROW_DP]) the host lays it across the top: the sides stay and the top edge goes down.
     */
    fun uncovered(area: Span, top: Int, nowMs: Long, density: Float): Boolean {
        val (card, cardTop, at) = probed ?: return false
        if (nowMs - at > PROBE_PAIR_MS || abs(card.right - area.right) > PANEL_MOVE_PX * density) return false
        val acrossTop = card.left == area.left && area.right - area.left < NARROW_DP * density && cardTop - top >= TOP_CARD_DP * density
        return acrossTop || card.left - area.left >= CARD_MIN_DP * density
    }

    /** At [nowMs]: a narrower clear report that has held [settleMs] becomes the panel. */
    fun settle(nowMs: Long): String? {
        val (a, at) = pending ?: return null
        if (nowMs - at < settleMs) return null
        pending = null
        return set(a, "clear settled")
    }

    /** Whether a narrower report is waiting, so the caller schedules a [settle]. */
    val settling: Boolean get() = pending != null

    /** Forgets everything (a new surface size). */
    fun clear() { panel = null; history = emptyList(); pending = null; probed = null; estimatedAt = null; cardInset = 0 }

    /** Hard check 2: a panel that doesn't hold [a] is replaced by the newest earlier one that does, else none. */
    private fun check(a: Span): String? {
        val p = panel ?: return null
        if (CarCentreCheck.holds(p, a)) return null
        panel = CarCentreCheck.recover(history, a)
        measure(a)
        return "panel invalid $p visible=$a → $panel"
    }

    private fun measure(a: Span) { cardInset = panel?.let { (a.left - it.left).coerceAtLeast(0) } ?: 0 }

    /** The map panel behind the card whose report is [a]: the card's width is not reported, so it is worked out. */
    private fun underCard(a: Span, width: Int, density: Float): Span {
        val card = CARD_MIN_DP * density
        // On a narrow map the card lies across the top and leaves the left edge alone.
        if (a.left < card) return a
        // A layout already seen clear on this connection that the card fits on is the best answer.
        history.lastOrNull { abs(it.right - a.right) <= PANEL_MOVE_PX && a.left - it.left in card.toInt()..(CARD_MAX_DP * density).toInt() }?.let { return it }
        return Span(uncard(a, density), a.right)
    }

    private fun set(s: Span, why: String, known: Boolean = true): String? {
        if (known) estimatedAt = null
        if (s == panel) return null
        panel = s
        cardInset = 0
        // An estimate is not remembered as a layout.
        if (known) history = (history.filter { it != s } + s).takeLast(CarCentreCheck.PANEL_HISTORY)
        return "panel $s ($why)"
    }

    /**
     * The span to centre the car across while no panel is confirmed: the layout read from the host's last
     * live report [live], ignoring a card's left edge (cards float over the map), on a [width]-pixel surface (§8).
     * [margin] is how far the report's right edge is from the map's own (28 px with a card up on the DHU).
     * [cardUp]: the report was read with a card known to be up, so a right-hand map starts a card's width further left.
     */
    fun fallback(live: Span?, width: Int, margin: Int = 0, cardUp: Boolean = false, density: Float = 1f): Span {
        val l = live?.let { clamp(it, width) } ?: return Span(0, width)
        return when {
            // Our map is the host's right-hand panel beside its media panel.
            l.left > width / 2 -> if (cardUp) Span(uncard(l, density), l.right) else l
            // The media panel is on the right: the map runs from the left edge to the report's right.
            l.right < width * 3 / 4 -> Span(0, (l.right + margin).coerceAtMost(width))
            else -> Span(0, width)
        }
    }

    companion object {
        /** How long a narrower clear report must hold before it is the panel. */
        const val SETTLE_MS = 1_000L
        /** A card report whose right edge moved this far means the host re-laid out (§8). */
        const val PANEL_MOVE_PX = 32
        /** How soon after the probe's card report the clear one must come to be read as its pair. */
        const val PROBE_PAIR_MS = 3_000L
        /** The least a host's side card moves the map's left edge, in dp: just under the narrower of its two widths. */
        const val CARD_MIN_DP = 325
        /** The turn card's two widths, in dp, and how much map must be left beside it for the wider one (800×480 to 1080p, 2026-12-26). */
        const val CARD_DP = 332
        const val WIDE_CARD_DP = 416
        const val WIDE_CARD_ROOM_DP = 600
        /** A map narrower than this never has a side card: it lies across the top and moves that edge by at least [TOP_CARD_DP]. */
        const val NARROW_DP = 500
        const val TOP_CARD_DP = 40
        /** The widest card measured, in dp, with some room (the route preview's). */
        const val CARD_MAX_DP = 460
        /** The host's button and its gap, which its visible area leaves out from the right while a message shows (76 dp, 88 on a big screen). */
        private val BUTTON_ASIDE_DP = 70f..95f
        /** How long the host's slide of a panel is followed (about 250 ms on the bench). */
        const val SLIDE_MS = 1_500L
        /** The narrowest map panel kept. */
        const val MIN_PANEL_PX = 200

        /**
         * Whether a report has the shape of one taken with a host card up, whatever our screens say: the host
         * replays its last report to a restarted app, so Home can be on top while the report is an old card's
         * (bench, 2026-12-24: the probe's 440–1164 put the car 212 px right). Home always has the action strip
         * above the clear map, so a [top] gap under half of it is a card's; and the host's left cards end
         * 424 or 440 dp from the surface's edge.
         */
        fun cardShaped(left: Int, top: Int, density: Float): Boolean =
            top < CARD_TOP_DP * density || left / density in CARD_LEFT_DP

        /** Under the action strip (88 dp) by half: a clear map starts at 88, a card with no strip at 28. */
        const val CARD_TOP_DP = 44
        /** Where the host's left cards leave the map's visible area starting (424 and 440 dp on the DHU). */
        private val CARD_LEFT_DP = 400f..460f

        /** The map's left edge from [a], what the side card leaves of it. */
        private fun uncard(a: Span, density: Float): Int {
            val card = if (a.right - a.left >= WIDE_CARD_ROOM_DP * density) WIDE_CARD_DP else CARD_DP
            return (a.left - (card * density).toInt()).coerceAtLeast(0)
        }

        /** [s] kept on a [width]-pixel surface: a few pixels off it are clamped, never dropped (hard check 3). */
        fun clamp(s: Span, width: Int): Span = Span(s.left.coerceIn(0, width), s.right.coerceIn(0, width))
    }
}
