// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.core.poi

import kotlin.math.roundToInt

/**
 * Low bridges (DESIGN.md §6.5, owner 2026-11-01): a bridge set's height from its name, and whether it alerts for
 * the vehicle. PocketGPSWorld ships one file per signed height, so the set name carries it ("Bridge - 13ft 6in");
 * "Unknown Height" has none. Only bridges at or below the vehicle height plus the user's safety height (a slider,
 * 0 to 1 m, default [DEFAULT_MARGIN_CM]; owner 2026-11-01) alert; an unknown height
 * alerts whenever a vehicle height is set; with no vehicle height nothing alerts (the markers still show). Pure;
 * called from `AlertCoordinator` when it resolves a set, on any thread.
 */
object BridgeHeight {
    /** The safety height's default, about 3 inches, and its slider's range in centimetres (DESIGN.md §6.5). */
    const val DEFAULT_MARGIN_CM = 8
    val MARGIN_RANGE_CM = 0..100

    private const val CM_PER_INCH = 2.54
    private val FEET_INCHES = Regex("""(\d+)\s*ft(?:\s*(\d+)\s*in)?""", RegexOption.IGNORE_CASE)

    /** The signed height in centimetres from a set or file name ("Bridge - 13ft 6in" → 411); null when it has none. */
    fun parseCm(name: String): Int? {
        val m = FEET_INCHES.find(name) ?: return null
        val inches = m.groupValues[1].toInt() * 12 + (m.groupValues[2].toIntOrNull() ?: 0)
        return (inches * CM_PER_INCH).roundToInt()
    }

    /**
     * Whether a bridge of [bridgeCm] (null: unknown) alerts for a vehicle of [vehicleCm] (null: not set) with
     * [marginCm] of safety height: at or below the vehicle plus the margin, with half a centimetre for the rounding
     * of heights to whole centimetres (13ft is 396.24 cm, stored as 396).
     */
    fun alerts(bridgeCm: Int?, vehicleCm: Int?, marginCm: Int = DEFAULT_MARGIN_CM): Boolean = when {
        vehicleCm == null -> false
        bridgeCm == null -> true
        else -> bridgeCm <= vehicleCm + marginCm + ROUNDING_CM
    }

    private const val ROUNDING_CM = 0.5

    private val TYPED_FEET = Regex("""(\d+)\s*(?:ft|feet|foot|['’′])?\s*(?:(\d+(?:\.\d+)?)\s*(?:in|inch|inches|["”″])?)?""")
    private val DECIMAL_FEET = Regex("""(\d+\.\d+)\s*(?:ft|feet|foot|['’′])?""")
    private val METRES = Regex("""(\d+(?:[.,]\d+)?)\s*(m|metres?|meters?|cm)?""")

    /**
     * A vehicle height typed as one line in the car (§6.5a), in centimetres: "5 4", "5ft 4in", "5'4" or "5.5" (feet)
     * in imperial, "1.62" or "162" in [metric]; a unit written out wins over the setting. Null when it is no height
     * between 1 and 6 m. The caller shows the result before saving, so a misreading is seen.
     */
    fun typedCm(text: String, metric: Boolean): Int? {
        val t = text.trim().lowercase()
        val m = METRES.matchEntire(t)
        val f = DECIMAL_FEET.matchEntire(t)?.let { it.groupValues[1].toDouble() * 12 }
            ?: TYPED_FEET.matchEntire(t)?.let { it.groupValues[1].toDouble() * 12 + (it.groupValues[2].toDoubleOrNull() ?: 0.0) }
        val cm = if (m != null && (metric || m.groupValues[2].isNotEmpty())) {
            val v = m.groupValues[1].replace(',', '.').toDouble()
            // A bare number over 6 can only be centimetres.
            if (m.groupValues[2] == "cm" || (m.groupValues[2].isEmpty() && v > 6)) v else v * 100
        } else f?.times(2.54)
        return cm?.let { Math.round(it).toInt() }?.takeIf { it in 100..600 }
    }
}
