// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.core.nav

/**
 * The one place that says where the car is drawn on the car map (DESIGN.md §8 "Where the car sits"; hard
 * rule 13): free drive, a route, the alert banner, and the centre check all read [x] and
 * [y] (owner, 2026-12-26: "the code path for free drive and with a route should share the same car position
 * code"). Pure; `MapSurface` makes one on the main thread, in surface pixels.
 *
 * The spot never depends on guidance, and neither does [padding]: the camera is ours (§19.5).
 */
data class CarPlace(
    /** Across: the middle of the map between [left] and [right]. */
    val x: Float,
    /** Down: [ABOVE_BANNER_DP] above the alert banner's clearance. */
    val y: Int,
    private val height: Int,
    private val left: Int,
    private val right: Int,
    private val top: Int,
    private val density: Float,
) {
    /** The map's camera padding, in surface pixels. */
    data class Padding(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        override fun toString() = "$left,$top,$right,$bottom"
    }

    /** The padding whose middle is [x], [y]: as far above the car as below it, down to the banner's clearance. */
    fun padding(): Padding {
        val below = (ABOVE_BANNER_DP * density).toInt()
        return Padding(left, (y - below).coerceAtLeast(top), right, height - y - below)
    }

    companion object {
        /** The car's centre above the banner's clearance: its halo just clears a camera alert. */
        const val ABOVE_BANNER_DP = 24

        /**
         * The place on a [width] × [height] surface whose map leaves [left] and [right] free at its sides, [top]
         * at the top (the action strip) and [bannerClear] at the bottom (the alert banner), with [density] pixels per dp.
         */
        fun of(width: Int, height: Int, left: Int, right: Int, top: Int, bannerClear: Int, density: Float) = CarPlace(
            x = (left + width - right) / 2f,
            y = height - bannerClear - (ABOVE_BANNER_DP * density).toInt(),
            height = height, left = left, right = right, top = top, density = density,
        )
    }
}
