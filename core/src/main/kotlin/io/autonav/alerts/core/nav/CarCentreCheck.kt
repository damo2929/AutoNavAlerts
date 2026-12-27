// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0
// Joint co-developed by Damien Dye and AI assistants (Claude, Qwen3.5 4B)

package io.autonav.alerts.core.nav

import kotlin.math.abs

/**
 * The hard check that the car is in the middle of the map (DESIGN.md §8 "Hard check: car in the
 * middle", §1.3; owner, 2026-10-27), in free drive and with a route. Pure: `MapSurface` calls it on
 * the main thread with screen pixels. Two tests: the car's projected x is within
 * [CENTRE_TOLERANCE_PX] of the padded map's middle ([centred]), and the remembered map panel holds
 * the host's visible area ([holds]); a panel that doesn't is replaced by the newest earlier panel
 * that does ([recover]).
 */
object CarCentreCheck {
    /** How far the car's drawn x may be from the middle of the padded map, in pixels (§8). */
    const val CENTRE_TOLERANCE_PX = 16
    /** Slack on the panel's edges: the host's own reports differ by a few pixels between layouts. */
    const val PANEL_SLACK_PX = 4
    /** Earlier panels kept per surface size to recover from a wrong one. */
    const val PANEL_HISTORY = 4

    /** A horizontal span of the surface, left inclusive to right exclusive, in pixels. */
    data class Span(val left: Int, val right: Int)

    /** How far [carX] is from the middle of the map padded by [padLeft] and [padRight] on a [width]-pixel surface. */
    fun offCentrePx(carX: Float, padLeft: Int, padRight: Int, width: Int): Float =
        abs(carX - (padLeft + (width - padRight)) / 2f)

    /** The car is drawn in the middle of the padded map, within [CENTRE_TOLERANCE_PX]. */
    fun centred(carX: Float, padLeft: Int, padRight: Int, width: Int): Boolean =
        offCentrePx(carX, padLeft, padRight, width) <= CENTRE_TOLERANCE_PX

    /** The visible area is part of the map, so a right panel reaches at least as far as it on both sides. */
    fun holds(panel: Span, visible: Span): Boolean =
        visible.left >= panel.left - PANEL_SLACK_PX && visible.right <= panel.right + PANEL_SLACK_PX

    /** The newest panel in [history] (oldest first) that holds [visible], or null when none does. */
    fun recover(history: List<Span>, visible: Span): Span? = history.lastOrNull { holds(it, visible) }
}

/**
 * When to centre the car again (DESIGN.md §8 "The car centres itself" 4): after [MISSES] fixes running
 * off the middle, at most every [EVERY_MS], so one fix behind the camera on a bend moves nothing.
 */
class CarCentreGuard {
    private var off = 0
    private var lastMs: Long? = null

    /** One fix at [nowMs], [centred] or not; true when the view must be applied again. */
    fun check(centred: Boolean, nowMs: Long): Boolean {
        off = if (centred) 0 else off + 1
        if (off < MISSES || lastMs?.let { nowMs - it < EVERY_MS } == true) return false
        off = 0
        lastMs = nowMs
        return true
    }

    companion object {
        const val MISSES = 3
        const val EVERY_MS = 5_000L
    }
}
