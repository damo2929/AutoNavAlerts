// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.core.poi

import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.util.zip.ZipFile
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot

/**
 * The British cameras in the zip at [SOURCE], which its site says are Lufop.net's (DESIGN.md §6.8a), as the sets the app stores.
 * **None of it comes with the app**, as the zip names no licence: the phone fetches it when the user presses the button. No
 * PocketGPSWorld data is read (hard rule 6).
 *
 * **Hard rule 1:** the file has no direction for any camera, so each is any direction and alerts both ways.
 *
 * Read from disk a file at a time, off the main thread.
 */
object LufopCameras {
    const val SOURCE = "https://free-speed-cam-updates.web2diz.net/downloads/garmin.zip"
    /** The site's own page, which asks for a contribution. */
    const val PAGE = "https://free-speed-cam-updates.web2diz.net/download/"
    /** The zip is 0.7 MB, and 3 MB inside. */
    const val MAX_BYTES = 20_000_000L
    private const val PAIR_M = 30.0

    /** -3.03977, 53.39651, "GB Radar Fixe GB 30": longitude, latitude, and the type with its limit, if any. */
    private val ROW = Regex("""\s*(-?\d+(?:\.\d+)?)\s*,\s*(-?\d+(?:\.\d+)?)\s*,\s*"GB Radar (Feu Rouge|(?:GB )?Fixe)(?: GB)?(?: (\d+))?"\s*""")

    fun read(zip: File): OsmCameras.Answer = ZipFile(zip, Charsets.ISO_8859_1).use { z ->
        val files = z.entries().asSequence().filter { !it.isDirectory && it.name.substringAfterLast('/').let { n -> n.startsWith("GB") && n.endsWith(".csv", ignoreCase = true) } }.toList()
        check(files.isNotEmpty()) { "the file has no British cameras" }
        check(files.sumOf { it.size } < MAX_BYTES) { "the file is too big" }
        val sets = HashMap<Pair<String, Int?>, MutableList<ImportRow>>()
        val kept = HashMap<Long, MutableList<ImportRow>>()
        var strange = 0; var odd = 0; var pairs = 0
        // Those with a limit first, so that of a pair the one that says more stays.
        val rows = files.flatMap { f -> z.getInputStream(f).bufferedReader(Charsets.ISO_8859_1).useLines { all -> all.filter { it.isNotBlank() }.map { ROW.matchEntire(it) }.toList() } }
        for (m in rows.sortedBy { it?.groupValues?.get(4).isNullOrEmpty() }) {
            if (m == null) { strange++; continue }
            val (lon, lat, type, limit) = m.destructured
            val mph = limit.toIntOrNull()
            if (mph != null && mph !in 20..70 || mph != null && mph % 10 != 0) { odd++; continue }
            val row = ImportRow(lat.toDouble(), lon.toDouble(), null, speed = mph, speedUnit = mph?.let { SpeedUnit.MPH }, dirType = DirectionType.ANY)
            val la = (row.lat * 1000).toLong(); val lo = (row.lon * 1000).toLong()
            if ((la - 1..la + 1).any { a -> (lo - 1..lo + 1).any { o -> kept[a * 1_000_000 + o].orEmpty().any { metres(it, row) < PAIR_M } } }) { pairs++; continue }
            kept.getOrPut(la * 1_000_000 + lo) { ArrayList() } += row
            sets.getOrPut((if (type == "Feu Rouge") "redlight" else "fixed") to mph) { ArrayList() } += row
        }
        // Another layout must not pass for a short list.
        check(strange * 20 <= rows.size) { "the file isn't laid out as it was" }
        val kinds = sets.entries.sortedWith(compareBy({ it.key.first }, { it.key.second ?: 999 })).map { (k, points) ->
            val name = if (k.first == "redlight") "Lufop Red light camera" else "Lufop Fixed camera"
            SuppliedPoints.Kind("${k.first}-${k.second ?: "none"}", "$name · ${k.second?.let { "$it mph" } ?: "limit not known"}", "camera_${k.first}", points)
        }
        val date = Instant.ofEpochMilli(files.maxOf { it.time }).atZone(ZoneOffset.UTC).toLocalDate()
        OsmCameras.Answer(date.toString(), kinds, "$odd left out for a limit no public road has, $pairs as the second of a pair, $strange not understood")
    }

    private fun metres(a: ImportRow, b: ImportRow) = hypot((a.lat - b.lat) * 111_200, (a.lon - b.lon) * 111_200 * cos(a.lat * PI / 180))
}
