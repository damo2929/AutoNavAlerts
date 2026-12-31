// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.nav

import com.mapbox.api.directions.v5.DirectionsCriteria
import com.mapbox.api.directions.v5.models.Bearing
import com.mapbox.api.directions.v5.models.DirectionsRoute
import com.mapbox.api.directions.v5.models.RouteOptions
import com.mapbox.geojson.Point
import com.mapbox.navigation.base.extensions.applyDefaultNavigationOptions
import kotlin.math.roundToInt

/**
 * One route's figures for a preview row (DESIGN.md §8.3a, §19.6).
 *
 * @param freeFlowSeconds the same road with no traffic on it, or null when unknown.
 * @param firstJamMeters how far along the first queue starts, or null for none.
 * @param description its main roads ("A61, M1"), or null.
 */
data class RouteInfo(
    val seconds: Int, val meters: Int, val freeFlowSeconds: Int? = null, val firstJamMeters: Int? = null, val description: String? = null,
) {
    /** Minutes of driving to the first queue, at the route's average speed. */
    val minutesToFirstJam: Int? get() = firstJamMeters?.let { m -> if (meters <= 0) null else ((m.toDouble() / meters) * seconds / 60).toInt() }

    /** The traffic delay in whole minutes. */
    val delayMinutes: Int get() = freeFlowSeconds?.let { ((seconds - it).coerceAtLeast(0) + 30) / 60 } ?: 0

    /** From the delay against the traffic-free time: under 3 minutes or 10% light, under 25% some, else heavy (§8.3a). */
    val traffic: Traffic get() {
        val free = freeFlowSeconds ?: return Traffic.UNKNOWN
        val delay = (seconds - free).coerceAtLeast(0)
        val share = if (free > 0) delay.toDouble() / free else 0.0
        return when {
            delay < LIGHT_S || share < LIGHT_SHARE -> Traffic.LIGHT
            share < HEAVY_SHARE -> Traffic.SOME
            else -> Traffic.HEAVY
        }
    }

    enum class Traffic { UNKNOWN, LIGHT, SOME, HEAVY }

    companion object {
        private const val LIGHT_S = 180
        private const val LIGHT_SHARE = 0.10
        private const val HEAVY_SHARE = 0.25
        /** Mapbox's congestion from 0 to 100; from here it calls the road heavy. */
        private const val JAM = 60

        /** The figures of [r]. [live] is false for a route worked out on the phone with no signal: its traffic isn't known (§19.5c). */
        fun of(r: DirectionsRoute, live: Boolean = true): RouteInfo {
            val legs = r.legs().orEmpty()
            var along = 0.0
            var jam: Int? = null
            var delay = 0.0
            var known = false
            if (live) for (a in legs.mapNotNull { it.annotation() }) {
                val metres = a.distance().orEmpty()
                val seconds = a.duration().orEmpty()
                val free = a.freeflowSpeed().orEmpty()
                val congestion = a.congestionNumeric().orEmpty()
                for (i in metres.indices) {
                    if (jam == null && (congestion.getOrNull(i) ?: 0) >= JAM) jam = along.roundToInt()
                    val kmh = free.getOrNull(i)?.takeIf { it > 0 }
                    val s = seconds.getOrNull(i)
                    if (kmh != null && s != null) { known = true; delay += (s - metres[i] / (kmh / 3.6)).coerceAtLeast(0.0) }
                    along += metres[i]
                }
            }
            val total = r.duration()
            return RouteInfo(
                seconds = total.roundToInt(), meters = r.distance().roundToInt(),
                freeFlowSeconds = if (known) (total - delay).roundToInt() else null,
                firstJamMeters = jam,
                description = legs.firstOrNull()?.summary()?.ifBlank { null },
            )
        }
    }
}

/** What a route request says (DESIGN.md §19.6). Pure. */
object RouteRequest {
    /** Mapbox's own word that [r] uses something it was asked to avoid, by its sub-type; a height is told apart (§6.5). */
    fun notAvoided(r: DirectionsRoute): List<String> = r.legs().orEmpty().flatMap { it.notifications().orEmpty() }
        .filter { it.type() == "violation" }.map { it.subtype().orEmpty() }.filterNot { it.startsWith("max", ignoreCase = true) }.distinct()

    /** [used], from [notAvoided], in words; null for none (§19.6e). */
    fun notAvoidedText(used: List<String>): String? = when {
        used.isEmpty() -> null
        used == listOf(RouteOption.ALWAYS_AVOID) -> "This route has an unpaved road"
        else -> "Can't avoid everything you chose"
    }

    /** Mapbox takes no vehicle height above this. */
    private const val MAX_HEIGHT_M = 10.0
    /** The car's heading may be this far from the road's, degrees. */
    private const val HEADING_RANGE = 45.0

    /** From the car to the destination, up to three routes. [heightCm] is the vehicle with its safety height, or null. */
    fun options(from: Point, headingDeg: Double?, to: Point, choices: Set<RouteOption>, heightCm: Int?, language: String): RouteOptions =
        RouteOptions.builder()
            .applyDefaultNavigationOptions(DirectionsCriteria.PROFILE_DRIVING_TRAFFIC)
            .coordinatesList(listOf(from, to))
            .alternatives(true)
            // One instruction for a roundabout, on the way in.
            .roundaboutExits(false)
            // We speak the directions ourselves (§12.3).
            .voiceInstructions(false)
            .language(language)
            .annotationsList(
                listOf(
                    DirectionsCriteria.ANNOTATION_CONGESTION_NUMERIC, DirectionsCriteria.ANNOTATION_DISTANCE, DirectionsCriteria.ANNOTATION_DURATION,
                    DirectionsCriteria.ANNOTATION_MAXSPEED, DirectionsCriteria.ANNOTATION_CLOSURE,
                    DirectionsCriteria.ANNOTATION_FREEFLOW_SPEED, DirectionsCriteria.ANNOTATION_CURRENT_SPEED,
                ),
            )
            .apply { headingDeg?.let { bearingsList(listOf(Bearing.builder().angle(it).degrees(HEADING_RANGE).build(), null)) } }
            .build().driver(choices, heightCm)

    /** The driver's own choices on [this], for a request and again for every reroute, which starts from the first one's options. */
    fun RouteOptions.driver(choices: Set<RouteOption>, heightCm: Int?): RouteOptions = toBuilder()
        .exclude((choices.sorted().filterNot { it.allows }.map { it.param } + RouteOption.ALWAYS_AVOID).joinToString(","))
        .include(choices.sorted().filter { it.allows }.joinToString(",") { it.param }.ifEmpty { null })
        .maxHeight(heightCm?.let { (it / 100.0).coerceAtMost(MAX_HEIGHT_M) })
        .build()
}
