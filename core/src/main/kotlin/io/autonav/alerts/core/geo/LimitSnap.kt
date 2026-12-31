// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.core.geo

import io.autonav.alerts.core.poi.SpeedUnit
import kotlin.math.abs

/** A camera's limit as a real mph limit, for a camera report (DESIGN.md §8.5), whose form is in mph. Stateless. */
object LimitSnap {
    private val MPH = intArrayOf(20, 30, 40, 50, 60, 70)

    /** An mph [limit] as it is; a km/h one as the real mph limit nearest it (48 or 50 km/h is 30, never 31). */
    fun toMph(limit: Int, unit: SpeedUnit): Int = if (unit == SpeedUnit.MPH) limit else MPH.minBy { abs(it - limit / Geo.KMH_PER_MPH) }
}
