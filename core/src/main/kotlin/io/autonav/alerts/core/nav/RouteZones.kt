// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.core.nav

import io.autonav.alerts.core.geo.LatLngLike
import kotlin.math.hypot

/**
 * The charging zones a route goes through (DESIGN.md §6.6 "Told on the route", owner 2026-12-31): those whose official outline
 * ([ZoneOutlines]) it goes [OUTLINE_M] inside. Pure; called off the main thread for the preview and after a reroute, and on
 * the alert collector for the road ahead. A zone gives no direction, so hard rule 1 (cameras) has no part here.
 */
object RouteZones {
    /** A zone to look for: its [outline], under the [name] the user knows it by. */
    class Zone(val name: String, val outline: ZoneOutlines.Zone)
    /** A zone on the route, first met [alongM] metres along it. */
    data class OnRoute(val name: String, val alongM: Double, val congestionCharge: Boolean = false)

    /** Inside by more than the width of the boundary road, which is free. */
    const val OUTLINE_M = 15.0
    /** How finely the route is looked at near an edge. */
    private const val STEP_M = 10.0

    /** The [zones] that [route] goes through, the nearest first. */
    fun onRoute(route: List<LatLngLike>, zones: List<Zone>): List<OnRoute> = zones.mapNotNull { z ->
        into(route, z.outline.area)?.let { OnRoute(z.name, it.alongM, z.outline.congestionCharge) }
    }.sortedBy { it.alongM }

    /** Where a line is first inside: metres along it, and the place. */
    internal class Into(val alongM: Double, val at: LatLngLike)

    /**
     * Where [route] is first [OUTLINE_M] inside [area], or null. From a place well outside, the next [ZoneArea.depth] metres
     * can't be inside either, so they are stepped over: an outline can have 12,000 corners and this runs on every fix.
     */
    internal fun into(route: List<LatLngLike>, area: ZoneArea): Into? {
        val line = route.map(area::flat)
        var start = 0.0
        var next = 0.0
        for (i in 0 until line.size - 1) {
            val a = line[i]; val b = line[i + 1]
            val length = hypot(b.x - a.x, b.y - a.y)
            val end = start + length
            val last = i == line.size - 2
            while (next < end || last && next == end) {
                val t = if (length == 0.0) 0.0 else (next - start) / length
                val p = ZoneArea.P(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
                val depth = area.depth(p)
                if (depth >= OUTLINE_M) return Into(next, area.unflat(p))
                val step = next + maxOf(STEP_M, OUTLINE_M - depth)
                // The very end is always looked at.
                next = if (last && next < end) minOf(step, end) else step
            }
            start = end
        }
        return null
    }
}
