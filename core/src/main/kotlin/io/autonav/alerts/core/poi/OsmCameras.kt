// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.core.poi

import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.io.InputStream
import javax.xml.parsers.SAXParserFactory
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * OpenStreetMap's speed and red light cameras, from its query server's answer to [QUERY] (DESIGN.md §6.8), as the sets the app
 * stores. The phone's **Update now** and `tools/osm-cameras.py`, which makes the list that comes with the app, both use this.
 * **No PocketGPSWorld data is read** (hard rule 6).
 *
 * **Hard rule 1:** a camera's own `direction` is the way it faces, with the traffic for some and against it for others, so it is
 * never used. The way the traffic goes is from an enforcement relation's "from" and "to", then `direction=both`, then the one-way
 * carriageway it is nearest to when any other way is [CLEAR_M] further off. Any other goes in a set of its own, with no direction.
 *
 * Read as a stream, off the main thread: of the roads only what is beside a camera is kept. The cameras must come before the roads.
 */
object OsmCameras {
    const val SERVER = "https://overpass-api.de/api/interpreter"
    private const val NEAR_M = 25.0
    private const val CLEAR_M = 8.0
    /** A gantry has one for each lane, a site often a pair: one camera to a driver. */
    private const val PAIR_M = 30.0

    /** The cameras, then the enforcement relations and their points, then the roads beside them, whose shapes only come with "body". */
    const val QUERY = """[out:xml][timeout:180];area["ISO3166-1"="GB"][admin_level=2]->.a;
node(area.a)["highway"="speed_camera"]->.c;.c out;
rel(area.a)["type"="enforcement"]["enforcement"~"maxspeed|average_speed|traffic_signals|red_light"]->.r;.r out body;node(r.r);out;
node(r.r:"device")->.d;(.c;.d;)->.e;
way(around.e:25)["highway"~"^((motorway|trunk|primary|secondary|tertiary)(_link)?|unclassified|residential|living_street)$"];out body geom;"""

    private val KINDS = listOf(
        Triple("fixed", "OSM Fixed camera", "camera_fixed"), Triple("average", "OSM Average speed camera", "camera_average"),
        Triple("redlight", "OSM Red light camera", "camera_redlight"), Triple("redlight_speed", "OSM Red light and speed camera", "camera_redlight_speed"),
        Triple("unknown", "OSM Camera (direction not known)", "camera_fixed"),
    )

    /** The sets, `LufopCameras`' too, and the [date] the data is of, "2026-12-31". [notes]: what was left out and why, for the tool. */
    class Answer(val date: String, val kinds: List<SuppliedPoints.Kind>, val notes: String) {
        val count get() = kinds.sumOf { it.points.size }
        val known get() = kinds.filterNot { isUnknown(it.key) }.sumOf { it.points.size }
    }

    /** Whether the set with this [key] is one whose cameras have no direction. */
    fun isUnknown(key: String) = key.startsWith("unknown")

    /** Reads the server's answer. Throws when it isn't whole: the server says so in a remark, with what it had so far. */
    fun read(input: InputStream): Answer {
        val seen = Reader()
        SAXParserFactory.newInstance().newSAXParser().parse(input, seen)
        check(seen.remark == null) { "OpenStreetMap's server stopped early: ${seen.remark}" }
        return seen.answer()
    }

    private class Node(val lat: Double, val lon: Double, val tags: Map<String, String>)
    private class Relation(val tags: Map<String, String>, val members: List<Pair<String, Long>>)
    /** A road beside a camera: how far, its tags, the way it is drawn there. */
    private class Road(val m: Double, val id: Long, val tags: Map<String, String>, val drawn: Double) {
        /** 1 the way it is drawn, -1 against it, 0 both ways. */
        val oneWay = when {
            tags["oneway"] == "-1" || tags["oneway"] == "reverse" -> -1
            tags["oneway"] in setOf("yes", "1", "true") || tags["junction"] == "roundabout" || tags["highway"] == "motorway" && tags["oneway"] != "no" -> 1
            else -> 0
        }
        val travel get() = if (oneWay < 0) (drawn + 180) % 360 else drawn
    }

    /** ([lat], [lon]) in metres east and north of [at]. */
    private fun east(at: Node, lon: Double) = (lon - at.lon) * 111_200 * cos(at.lat * PI / 180)
    private fun north(at: Node, lat: Double) = (lat - at.lat) * 111_200
    private fun metres(a: Node, b: Node) = hypot(east(a, b.lon), north(a, b.lat))
    private fun degrees(x: Double, y: Double) = (atan2(x, y) * 180 / PI + 360) % 360
    private fun apart(a: Double, b: Double) = abs((a - b + 540) % 360 - 180)
    private fun cell(la: Int, lo: Int) = la * 1_000_000L + lo
    private fun step(deg: Double) = (deg * 200).roundToInt()

    private class Reader : DefaultHandler() {
        private val nodes = HashMap<Long, Node>()
        private val relations = ArrayList<Relation>()
        private var date = ""
        var remark: String? = null
        private val words = StringBuilder()

        // The element being read.
        private var id = 0L
        private var lat = 0.0
        private var lon = 0.0
        private val tags = HashMap<String, String>()
        private val members = ArrayList<Pair<String, Long>>()
        private val line = ArrayList<DoubleArray>()

        /** The cameras by cell, made when the first road comes; and the roads beside each. */
        private var cameras: Map<Long, List<Long>>? = null
        private val roads = HashMap<Long, HashMap<Long, Road>>()

        override fun startElement(uri: String?, local: String?, name: String, a: Attributes) {
            when (name) {
                "node" -> { id = a.getValue("id").toLong(); lat = a.getValue("lat").toDouble(); lon = a.getValue("lon").toDouble(); tags.clear() }
                "way", "relation" -> { id = a.getValue("id").toLong(); tags.clear(); members.clear(); line.clear() }
                "tag" -> tags[a.getValue("k")] = a.getValue("v")
                "nd" -> a.getValue("lat")?.let { line += doubleArrayOf(it.toDouble(), a.getValue("lon").toDouble()) }
                "member" -> if (a.getValue("type") == "node") members += a.getValue("role") to a.getValue("ref").toLong()
                "meta" -> date = a.getValue("osm_base").orEmpty().take(10)
                "remark" -> words.clear()
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) { if (words.length < 500) words.append(ch, start, length) }

        override fun endElement(uri: String?, local: String?, name: String) {
            when (name) {
                "node" -> if (tags.isNotEmpty() || id !in nodes) nodes[id] = Node(lat, lon, HashMap(tags))
                "relation" -> relations += Relation(HashMap(tags), ArrayList(members))
                "way" -> road()
                "remark" -> remark = words.toString().trim()
            }
            words.clear()
        }

        private fun devices() = relations.flatMap { r -> r.members.filter { it.first == "device" && it.second in nodes }.map { it.second } }
        private fun cameraIds() = (devices() + nodes.filterValues { it.tags["highway"] == "speed_camera" }.keys).toSortedSet()

        /** Keeps the road just read for each camera it passes within [NEAR_M], where it is nearest. */
        private fun road() {
            val near = cameras ?: cameraIds().groupBy { cell(step(nodes.getValue(it).lat), step(nodes.getValue(it).lon)) }.also { cameras = it }
            val kept = HashMap(tags)
            for ((a, b) in line.zipWithNext()) {
                for (la in step(minOf(a[0], b[0])) - 1..step(maxOf(a[0], b[0])) + 1) for (lo in step(minOf(a[1], b[1])) - 1..step(maxOf(a[1], b[1])) + 1) {
                    for (c in near[cell(la, lo)].orEmpty()) {
                        val at = nodes.getValue(c)
                        val ax = east(at, a[1]); val ay = north(at, a[0])
                        val dx = east(at, b[1]) - ax; val dy = north(at, b[0]) - ay
                        val k = (-(ax * dx + ay * dy) / (dx * dx + dy * dy).coerceAtLeast(1e-9)).coerceIn(0.0, 1.0)
                        val d = hypot(ax + k * dx, ay + k * dy)
                        val beside = roads.getOrPut(c) { HashMap() }
                        if (d <= NEAR_M && d < (beside[id]?.m ?: Double.MAX_VALUE)) beside[id] = Road(d, id, kept, degrees(dx, dy))
                    }
                }
            }
        }

        private class Point(val kind: String, val at: Node, val road: String, val way: Double?, val both: Boolean, val mph: Int?)

        fun answer(): Answer {
            val said = HashMap<Long, MutableList<Double>>()
            val enforced = HashMap<Long, MutableSet<String>>()
            val limits = HashMap<Long, String>()
            for (r in relations) {
                fun part(role: String) = r.members.filter { it.first == role }.mapNotNull { nodes[it.second] }
                for (d in r.members.filter { it.first == "device" && it.second in nodes }.map { it.second }) {
                    enforced.getOrPut(d) { HashSet() } += r.tags["enforcement"].orEmpty().split(';', ',')
                    r.tags["maxspeed"]?.let { limits.putIfAbsent(d, it) }
                    val at = nodes.getValue(d)
                    val to = part("to").minByOrNull { metres(at, it) } ?: at
                    for (f in part("from")) if (metres(f, to) > 5) said.getOrPut(d) { ArrayList() } += degrees(east(f, to.lon), north(f, to.lat))
                }
            }
            val how = java.util.TreeMap<String, Int>()
            val invalid = ArrayList<String>()
            var gone = 0; var twice = 0
            val points = ArrayList<Point>()
            for (i in cameraIds()) {
                val at = nodes.getValue(i); val t = at.tags
                val about = DESCRIBED.mapNotNull { k -> t[k]?.let { "$k=$it" } }.joinToString(" ").lowercase()
                if (t["active"] == "no" || "decommission" in about || "bus lane" in about) { gone++; continue }
                val limit = (t["maxspeed"] ?: limits[i] ?: "").trim()
                val mph = mph(limit)
                if (mph == INVALID) { invalid += "$limit at ${at.lat}, ${at.lon}"; continue }
                val by = enforced[i].orEmpty()
                val red = "traffic_signals" in by || "red_light_camera" in by || listOf("traffic_signals", "red light", "red_light").any { it in about }
                val average = "average_speed" in by || listOf("specs", "average speed", "average_speed").any { it in about }
                val kind = if (average) "average" else if (red) (if ("maxspeed" in by) "redlight_speed" else "redlight") else "fixed"
                val beside = roads[i]?.values.orEmpty().sortedWith(compareBy({ it.m }, { it.id }))
                var ways = ArrayList<Double>()
                for (s in said[i].orEmpty()) along(s, beside)?.let { w -> if (ways.all { apart(w, it) > 45 }) ways += w }
                var both = ways.size == 2 && apart(ways[0], ways[1]) > 135
                var source = "relation"
                if (ways.isEmpty() && said[i] == null) {
                    if (t["direction"] == "both" && beside.isNotEmpty()) { ways = arrayListOf(beside[0].drawn); both = true; source = "both" }
                    else carriageway(beside)?.let { ways = arrayListOf(it); source = "carriageway" }
                }
                how.merge(if (ways.isEmpty()) "not known" else source, 1, Int::plus)
                val road = beside.firstNotNullOfOrNull { r -> listOfNotNull(r.tags["ref"], r.tags["name"]).joinToString(" ").takeIf { it.isNotBlank() } }.orEmpty().replace(SPACES, " ")
                for (w in (if (both) ways.take(1) else ways).ifEmpty { listOf(null) }) points += Point(if (w == null) "unknown" else kind, at, road, w, both, mph)
            }
            // A set for each limit, as PocketGPSWorld's have (owner, 2026-12-31), those with none last.
            val sets = HashMap<Pair<String, Int?>, ArrayList<ImportRow>>()
            val kept = HashMap<String, ArrayList<Point>>()
            for (p in points) {
                val same = kept.getOrPut(p.road) { ArrayList() }
                if (same.any { it.kind == p.kind && it.both == p.both && (p.way == null || apart(p.way, it.way!!) <= 45) && metres(p.at, it.at) < PAIR_M }) { twice++; continue }
                same += p
                sets.getOrPut(p.kind to p.mph) { ArrayList() } += ImportRow(
                    p.at.lat, p.at.lon, p.road, speed = p.mph, speedUnit = p.mph?.let { SpeedUnit.MPH }, bearing = p.way?.let { (it.roundToInt() % 360).toFloat() },
                    dirType = if (p.way == null) DirectionType.ANY else if (p.both) DirectionType.BOTH else DirectionType.ONE_WAY,
                )
            }
            val kinds = KINDS.flatMap { (key, name, sign) ->
                sets.filterKeys { it.first == key }.toList().sortedBy { it.first.second ?: Int.MAX_VALUE }.map { (k, rows) ->
                    SuppliedPoints.Kind("$key-${k.second ?: "none"}", "$name · ${k.second?.let { "$it mph" } ?: "limit not known"}", sign, rows)
                }
            }
            return Answer(date, kinds,
                "direction from $how; second of a pair or gantry $twice; not in use or for bus lanes $gone; left out for a limit no public road has: $invalid")
        }

        /** [way], from one point to another perhaps far off, as the nearest road that runs so goes at the camera. */
        private fun along(way: Double, beside: List<Road>): Double? =
            beside.firstNotNullOfOrNull { r -> listOf(r.drawn, (r.drawn + 180) % 360).firstOrNull { apart(it, way) <= 45 } }

        private fun carriageway(beside: List<Road>): Double? {
            val first = beside.firstOrNull()?.takeIf { it.oneWay != 0 } ?: return null
            val clear = beside.drop(1).none { r -> !(r.oneWay != 0 && apart(r.travel, first.travel) < 45) && r.m - first.m < CLEAR_M }
            return first.travel.takeIf { clear }
        }
    }

    private val DESCRIBED = listOf("note", "description", "fixme", "speed_camera", "enforcement", "average_speed", "type", "speed_camera:type")
    private val SPACES = Regex("""\s+""")
    private val LIMIT = Regex("""(\d+)\s*(mph)?""")
    private const val INVALID = -1

    /**
     * A limit in mph; null when there is none, or it can't be told; [INVALID] for one no British public road has (20 to 70 in tens),
     * whose camera is left out (owner, 2026-12-31). A number alone is km/h to OpenStreetMap: 64 is 40 mph, but 40 is more likely a slip.
     */
    internal fun mph(limit: String): Int? {
        val m = LIMIT.find(limit)?.takeIf { it.range.first == 0 } ?: return null
        val n = m.groupValues[1].toInt()
        val real = n in 20..70 && n % 10 == 0
        if (m.groupValues[2].isNotEmpty()) return if (real && m.value.length == limit.length) n else if (real) null else INVALID
        if (real) return null
        return (n / 1.609344).let { mph -> (mph / 10).roundToInt() * 10 to mph }.let { (ten, mph) -> if (ten in 20..70 && abs(ten - mph) < 0.7) ten else INVALID }
    }
}
