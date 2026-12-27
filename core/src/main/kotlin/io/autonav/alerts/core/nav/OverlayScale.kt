// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0
// Joint co-developed by Damien Dye and AI assistants (Claude, Qwen3.5 4B)

package io.autonav.alerts.core.nav

/**
 * How much bigger than their design size the camera alert and the speed panel are drawn on a car screen
 * (DESIGN.md §12.1, §8.4; owner, 2026-12-26: "scale the alerts and speed icon to the display size"). Pure;
 * `MapSurface` asks once per surface. The design size is for the smallest screen, 800×480 dp.
 */
object OverlayScale {
    private const val BASE_W_DP = 800f
    private const val BASE_H_DP = 480f
    /** How much of the extra room goes into size: a screen twice as high draws them 1.4 times as big, the rest is map. */
    private const val SHARE = 0.4f
    const val MIN = 0.8f
    const val MAX = 1.5f

    /** The scale for a [width] × [height]-pixel surface at [density] pixels per dp, by its tighter side. */
    fun of(width: Int, height: Int, density: Float): Float {
        if (width <= 0 || height <= 0 || density <= 0f) return 1f
        val room = minOf(width / density / BASE_W_DP, height / density / BASE_H_DP)
        return (if (room < 1f) room else 1f + (room - 1f) * SHARE).coerceIn(MIN, MAX)
    }
}
