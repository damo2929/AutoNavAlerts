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
    /** A narrower clear report and when it came, waiting to hold [settleMs]. */
    private var pending: Pair<Span, Long>? = null

    /**
     * A visible-area report [area] on a [width]-pixel surface at [nowMs]; [clear] only while Home is on
     * top with no card. Returns a line for the log when the panel changed or a change is pending, else null.
     */
    fun report(area: Span, clear: Boolean, width: Int, nowMs: Long): String? {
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
        // Card up: never a panel. The host re-laid out with the card up when the right edge moved.
        val moved = p != null && abs(a.right - p.right) > PANEL_MOVE_PX
        val line = if (moved) set(Span((a.left - cardInset).coerceAtLeast(0), a.right), "card moved") else null
        return check(a) ?: line.also { measure(a) }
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
    fun clear() { panel = null; history = emptyList(); pending = null; cardInset = 0 }

    /** Hard check 2: a panel that doesn't hold [a] is replaced by the newest earlier one that does, else none. */
    private fun check(a: Span): String? {
        val p = panel ?: return null
        if (CarCentreCheck.holds(p, a)) return null
        panel = CarCentreCheck.recover(history, a)
        measure(a)
        return "panel invalid $p visible=$a → $panel"
    }

    private fun measure(a: Span) { cardInset = panel?.let { (a.left - it.left).coerceAtLeast(0) } ?: 0 }

    private fun set(s: Span, why: String): String? {
        if (s == panel) return null
        panel = s
        cardInset = 0
        history = (history.filter { it != s } + s).takeLast(CarCentreCheck.PANEL_HISTORY)
        return "panel $s ($why)"
    }

    /**
     * The span to centre the car across while no panel is confirmed: the layout read from the host's last
     * live report [live], ignoring a card's left edge (cards float over the map), on a [width]-pixel surface (§8).
     * [margin] is how far the report's right edge is from the map's own (28 px with a card up on the DHU).
     */
    fun fallback(live: Span?, width: Int, margin: Int = 0): Span {
        val l = live?.let { clamp(it, width) } ?: return Span(0, width)
        return when {
            // Our map is the host's right-hand panel beside its media panel.
            l.left > width / 2 -> l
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

        /** [s] kept on a [width]-pixel surface: a few pixels off it are clamped, never dropped (hard check 3). */
        fun clamp(s: Span, width: Int): Span = Span(s.left.coerceIn(0, width), s.right.coerceIn(0, width))
    }
}
