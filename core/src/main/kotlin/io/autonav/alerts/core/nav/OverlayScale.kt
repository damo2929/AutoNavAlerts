// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.core.nav

/**
 * How much bigger than their design size the map ([of]) and our panels with the camera alert ([panels]) are drawn on a car screen
 * (DESIGN.md §12.1, §8.4; owner, 2026-12-26: "scale the alerts and speed icon to the display size"). Pure;
 * `MapSurface` asks once per surface. The design size is for the smallest screen, 800×480 dp.
 */
object OverlayScale {
    private const val BASE_W_DP = 800f
    private const val BASE_H_DP = 480f
    /** How much of the extra room goes into size: a screen twice as high draws them 1.4 times as big, the rest is map. */
    private const val SHARE = 0.4f
    /** The panels take less: at 1080p beside the music card, the trip, an alert and the road's name have to fit on one line (owner, 2026-12-31). */
    private const val PANEL_SHARE = 0.1f
    const val MIN = 0.8f
    const val MAX = 1.5f

    /** The scale for a [width] × [height]-pixel surface at [density] pixels per dp, by its tighter side. */
    fun of(width: Int, height: Int, density: Float): Float = scale(width, height, density, SHARE)

    /** The same for our panels and the camera alert. */
    fun panels(width: Int, height: Int, density: Float): Float = scale(width, height, density, PANEL_SHARE)

    private fun scale(width: Int, height: Int, density: Float, share: Float): Float {
        if (width <= 0 || height <= 0 || density <= 0f) return 1f
        val room = minOf(width / density / BASE_W_DP, height / density / BASE_H_DP)
        return (if (room < 1f) room else 1f + (room - 1f) * share).coerceIn(MIN, MAX)
    }
}
