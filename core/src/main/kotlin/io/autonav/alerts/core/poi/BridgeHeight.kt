// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.core.poi

import io.autonav.alerts.core.geo.Geo
import io.autonav.alerts.core.geo.LatLngLike
import kotlin.math.floor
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

    /** The signed height in centimetres from a set or file name ("Bridge - 13ft 6in" → 411, "Bridge - 4.1m" → 410); null when it has none. */
    fun parseCm(name: String): Int? {
        // "Up to 9ft 10in": it could be any lower, so its height isn't known (§6.5b, London).
        if (name.contains("up to ", ignoreCase = true)) return null
        val m = FEET_INCHES.find(name) ?: return SIGNED_METRES.find(name)?.let { (it.groupValues[1].toDouble() * 100).roundToInt() }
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

    /** A height some signs give in metres only: "NR Bridge - 4.1m". */
    val SIGNED_METRES = Regex("""\b(\d+(?:\.\d+)?)m\b""")

    /** [cm], as exact as it is known, as a sign has it in the driver's unit (DESIGN.md §6.5a; owner, 2026-12-31), always rounded down: "4.1m", or "13ft 6in". */
    private fun signed(cm: Double, metric: Boolean): String {
        if (metric) return floor(cm / 10 + EXACT).toInt().let { "${it / 10}.${it % 10}m" }
        val inches = floor(cm / CM_PER_INCH + EXACT).toInt()
        return "${inches / 12}ft" + if (inches % 12 > 0) " ${inches % 12}in" else ""
    }

    /** So that a height that is a whole step already isn't taken for the one below. */
    private const val EXACT = 1e-6

    /**
     * A bridge's or tunnel's [name] with every height in it in the driver's unit: "NR Bridge - 13ft 6in" is "NR Bridge - 4.1m". For showing
     * and saying only. From the source's own figure, not [parseCm]'s whole centimetres, which can be a hair more: 14ft 9in is 4.4m, not 4.5m.
     */
    fun shownIn(name: String, metric: Boolean): String =
        if (metric) FEET_INCHES.replace(name) { m -> signed((m.groupValues[1].toInt() * 12 + (m.groupValues[2].toIntOrNull() ?: 0)) * CM_PER_INCH, true) }
        else SIGNED_METRES.replace(name) { m -> signed(m.groupValues[1].toDouble() * 100, false) }

    /** The first height in [name], a range's lowest, in the driver's unit; null when it has none. */
    fun heightIn(name: String, metric: Boolean): String? = shownIn(name, metric).let { (if (metric) SIGNED_METRES else FEET_INCHES).find(it)?.value }

    /** Points this near are one place to a driver (§6.5b): 25 m, tried on both lists; 60 m finds hardly any more. */
    private const val SAME_PLACE_M = 25.0

    /** Which list a place's bridge is taken from, lowest first: an [official] height, an official range of heights (London's), another list's height, then none, an official one first. */
    fun rank(name: String, official: Boolean): Int = when {
        parseCm(name) == null -> if (official) 3 else 4
        !official -> 2
        name.contains("between ", ignoreCase = true) -> 1
        else -> 0
    }

    /**
     * One bridge for each place (DESIGN.md §6.5b; owner, 2026-12-31: "only show the winning value on the map"): the lowest
     * [rank], then the lowest [heightCm]. Nothing in the lists is changed. By a grid of about 100 m, as there can be thousands.
     */
    fun <T : LatLngLike> onePerPlace(bridges: List<T>, rank: (T) -> Int, heightCm: (T) -> Int?): List<T> {
        fun cell(v: Double) = floor(v * 1000).toInt()
        val kept = HashMap<Pair<Int, Int>, MutableList<T>>()
        return bridges.sortedWith(compareBy({ rank(it) }, { heightCm(it) ?: Int.MAX_VALUE })).filter { b ->
            val x = cell(b.lat); val y = cell(b.lon)
            val taken = (-1..1).any { i -> (-1..1).any { j -> kept[x + i to y + j].orEmpty().any { Geo.distanceM(b.lat, b.lon, it.lat, it.lon) <= SAME_PLACE_M } } }
            if (!taken) kept.getOrPut(x to y) { ArrayList() } += b
            !taken
        }
    }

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
