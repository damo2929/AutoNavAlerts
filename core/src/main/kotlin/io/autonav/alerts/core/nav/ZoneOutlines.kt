// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.core.nav

import io.autonav.alerts.core.geo.Geo
import io.autonav.alerts.core.geo.LatLngLike
import io.autonav.alerts.core.geo.LatLngPoint
import kotlin.math.sqrt

/**
 * An area on the flat ground round [origin], from its [rings] (closed by themselves; one inside another is a hole).
 * A charging zone's outline ([ZoneOutlines]). Pure, immutable.
 */
internal class ZoneArea(private val origin: LatLngLike, rings: List<List<LatLngLike>>) {
    /** One place on the flat ground, metres. */
    class P(val x: Double, val y: Double)

    private val kx = Geo.metresPerDegLon(origin.lat)
    private val rings = rings.map { r -> r.map(::flat) }

    fun flat(p: LatLngLike) = P((p.lon - origin.lon) * kx, (p.lat - origin.lat) * Geo.METRES_PER_DEG_LAT)

    /**
     * The area as polygons to draw: each an outside ring and then its holes. A ring inside an odd number of the others is a
     * hole. Made when asked for and not kept.
     */
    fun polygons(): List<List<List<LatLngLike>>> {
        fun within(r: List<P>, o: List<P>): Boolean {
            val p = r[0]; var inside = false
            for (i in o.indices) { val a = o[i]; val b = o[(i + 1) % o.size]; if ((a.y > p.y) != (b.y > p.y) && p.x < (b.x - a.x) * (p.y - a.y) / (b.y - a.y) + a.x) inside = !inside }
            return inside
        }
        val (holes, outsides) = rings.partition { r -> rings.count { it !== r && within(r, it) } % 2 == 1 }
        return outsides.map { o -> (listOf(o) + holes.filter { within(it, o) }).map { ring -> ring.map(::unflat) } }
    }

    fun unflat(p: P) = LatLngPoint(origin.lat + p.y / Geo.METRES_PER_DEG_LAT, origin.lon + p.x / kx)

    /** How far [p] is from the nearest side, metres: above 0 inside, below 0 outside. */
    fun depth(p: P): Double {
        var inside = false
        var nearest2 = Double.MAX_VALUE
        for (r in rings) for (i in r.indices) {
            val a = r[i]; val b = r[(i + 1) % r.size]
            if ((a.y > p.y) != (b.y > p.y) && p.x < (b.x - a.x) * (p.y - a.y) / (b.y - a.y) + a.x) inside = !inside
            val dx = b.x - a.x; val dy = b.y - a.y; val l2 = dx * dx + dy * dy
            val t = if (l2 == 0.0) 0.0 else (((p.x - a.x) * dx + (p.y - a.y) * dy) / l2).coerceIn(0.0, 1.0)
            val ex = p.x - a.x - t * dx; val ey = p.y - a.y - t * dy
            nearest2 = minOf(nearest2, ex * ex + ey * ey)
        }
        return sqrt(nearest2).let { if (inside) it else -it }
    }
}

/**
 * The charging zones (DESIGN.md §6.6; owner, 2026-12-31): built only from what the councils and Transport for London publish
 * under the Open Government Licence, in the `zone-outlines.txt` resource beside this class, written by
 * `tools/zone-outlines.py`. A build for the Play testers has five more in `zone-outlines-testers.txt`, whose councils haven't
 * given permission yet: git ignores that file, and without it there are none of them. **No PocketGPSWorld data was used to build them** (hard rule 6). Read once, on first use, off the
 * main thread.
 */
object ZoneOutlines {
    /** One zone: its [name], its road [sign] (an icon of the app's, "" for none), who published it and when they last [edited] it (null when they don't say), from [url]. */
    class Zone(val name: String, val publisher: String, val edited: String?, val url: String, rings: List<List<LatLngLike>>, val sign: String = "") {
        internal val area = ZoneArea(rings.first().first(), rings)

        /** A congestion charge is paid by every car; the other zones don't charge an electric one (§6.6). */
        val congestionCharge = name.contains("Congestion Charge")
        /** Whether it is told to a car that is [electric] or not. */
        fun tells(electric: Boolean) = !electric || congestionCharge

        /** The outline as polygons for the map, each an outside ring and then its holes. */
        fun polygons(): List<List<List<LatLngLike>>> = area.polygons()

        /** How far a car at [at] is inside, metres; below 0 outside. */
        fun depthM(at: LatLngLike): Double = area.depth(area.flat(at))

        /** Where [road], which starts at the car, first goes into the zone; null when it doesn't, or the car is in it already. */
        fun wayIn(road: List<LatLngLike>): LatLngLike? =
            if (road.size < 2 || depthM(road.first()) >= RouteZones.OUTLINE_M) null else RouteZones.into(road, area)?.at
    }

    /** By name. */
    val zones: Map<String, Zone> by lazy {
        val out = LinkedHashMap<String, Zone>()
        var about: List<String>? = null
        val rings = ArrayList<List<LatLngLike>>()
        fun close() { about?.let { f -> out[f[1]] = Zone(f[1], publisher = f[3], edited = f[4].takeIf { it != "-" }, url = f[5], rings = rings.toList(), sign = f[2]) }; rings.clear() }
        for (file in listOf("zone-outlines.txt", "zone-outlines-testers.txt")) javaClass.getResourceAsStream("/io/autonav/alerts/core/nav/$file")?.bufferedReader()?.useLines { lines ->
            for (line in lines) {
                if (line.startsWith("zone\t")) { close(); about = line.split('\t') }
                else if (line.startsWith("ring\t")) rings += line.substring(5).split(' ').map { c -> val comma = c.indexOf(','); LatLngPoint(c.substring(0, comma).toDouble(), c.substring(comma + 1).toDouble()) }
            }
        }
        close()
        out
    }
}
