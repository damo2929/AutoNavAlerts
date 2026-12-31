// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.core.nav

/**
 * Where the camera alert stands in the car map's bottom row (DESIGN.md §12.1, §19.5a), between what is at the row's left
 * (the trip) and the road's name at its right. Nothing goes while everything fits (owner, 2026-12-30); where it doesn't, the road's name moves up a line, [roadUp], unless it would reach the car there (owner, 2026-12-31). Pure, in surface
 * pixels; `MapSurface` calls it on the main thread when an alert shows or the layout changes.
 */
data class BottomRow(val left: Int, val width: Int, val coversLeft: Boolean, val coversRoad: Boolean, val roadUp: Boolean = false) {
    companion object {
        /**
         * An alert [want] wide, as near to [centre] (the car) as it can be, on a row from [start] to [end]: beside both, else
         * over the road's name, else over the left one too. [leftEnd] is where the left one ends and [roadStart] where the name
         * begins ([start] and [end] with none). [gap] is kept from each, and the car reaches [car] either side of [centre].
         */
        fun of(want: Int, centre: Int, start: Int, leftEnd: Int, roadStart: Int, end: Int, gap: Int, car: Int = 0): BottomRow {
            fun at(from: Int, to: Int, coversLeft: Boolean, coversRoad: Boolean): BottomRow {
                val w = want.coerceAtMost(to - from).coerceAtLeast(0)
                return BottomRow((centre - w / 2).coerceIn(from, (to - w).coerceAtLeast(from)), w, coversLeft, coversRoad, roadUp = coversRoad && roadStart - gap >= centre + car)
            }
            val from = if (leftEnd > start) leftEnd + gap else start
            val to = if (roadStart < end) roadStart - gap else end
            return when {
                want <= to - from -> at(from, to, coversLeft = false, coversRoad = false)
                want <= end - from -> at(from, end, coversLeft = false, coversRoad = roadStart < end)
                else -> at(start, end, coversLeft = leftEnd > start, coversRoad = roadStart < end)
            }
        }
    }
}
