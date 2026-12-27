// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0
// Joint co-developed by Damien Dye and AI assistants (Claude, Qwen3.5 4B)

package io.autonav.alerts.core.nav

/**
 * Where the alert banner goes across the car screen (DESIGN.md §12.1; owner, 2026-10-27): centred on
 * the map panel's middle, the car's x (§8 "Where the car sits"), and never over the host's route
 * counter on the left or our speed panel on the right. Pure, in surface pixels; `MapSurface` calls
 * it on the main thread when it lays out the overlays.
 */
object BannerPlacement {
    /** The banner's left edge and width, in pixels. */
    data class Place(val left: Int, val width: Int) {
        val right: Int get() = left + width
    }

    /**
     * [centreX] is the car's x; the band [freeLeft]..[freeRight] is what the route counter and the
     * speed panel leave free; [maxWidth] the banner's widest. Centred on [centreX] as wide as fits
     * symmetrically; when that is under half the band, or under [minWidth] (too narrow to read), centred in the band instead. Either way inside it.
     */
    fun place(centreX: Int, freeLeft: Int, freeRight: Int, maxWidth: Int, minWidth: Int = 0): Place {
        val band = (freeRight - freeLeft).coerceAtLeast(0)
        val half = minOf(centreX - freeLeft, freeRight - centreX)
        val centred = minOf(maxWidth, 2 * half)
        if (half > 0 && centred >= minOf(maxWidth, band / 2) && centred >= minOf(minWidth, band)) return Place(centreX - centred / 2, centred)
        val width = minOf(maxWidth, band)
        return Place(freeLeft + (band - width) / 2, width)
    }
}
