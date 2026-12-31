// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.core.poi

/**
 * The lists of points that come with the app, never mixed: the low bridges of Network Rail and
 * four other public bodies (DESIGN.md §6.5b), road tunnels with a height limit (§6.5c), Network Rail's level crossings,
 * heritage railways' level crossings from OpenStreetMap (§6.7), and its speed cameras (§6.8). Each is a resource written by a tool of ours, which says
 * where it is from and under which licence. **No PocketGPSWorld data was used to build them** (hard rule 6). Read off the main
 * thread; nothing is kept, as the database holds them once stored.
 *
 * **A list can be missing**: Network Rail's bridges are not in the repository, for want of permission. Take a file out and the
 * next version of the app takes its sets off the phone.
 *
 * **One is never part of the app**, its file null: the user fetches Lufop's cameras on the phone (§6.8a).
 *
 * [bridges]: told by the vehicle's height, read from the set's name (§6.5), as the tunnels are. On the Safety tab each
 * list is under its publisher's card, or its [group]'s.
 */
enum class SuppliedPoints(private val file: String?, val publisher: String, val bridges: Boolean = false, val tunnels: Boolean = false, private val group: String = publisher) {
    NETWORK_RAIL_BRIDGES("network-rail-bridges.txt", "Network Rail", bridges = true),
    HIGHLAND_BRIDGES("highland-bridges.txt", "Highland Council", bridges = true),
    PERTH_BRIDGES("perth-and-kinross-bridges.txt", "Perth & Kinross Council", bridges = true),
    NI_BRIDGES("northern-ireland-bridges.txt", "Department for Infrastructure, Northern Ireland", bridges = true),
    LONDON_BRIDGES("london-bridges.txt", "Transport for London", bridges = true),
    TUNNELS("tunnels.txt", "the law and the operators", bridges = true, tunnels = true),
    LONDON_TUNNELS("london-tunnels.txt", "Transport for London", bridges = true, tunnels = true),
    NETWORK_RAIL("level-crossings.txt", "Network Rail", group = "Network Rail level crossings"),
    HERITAGE("heritage-crossings.txt", "OpenStreetMap", group = "Heritage railways (OpenStreetMap)"),
    OSM_CAMERAS("osm-cameras.txt", "OpenStreetMap", group = "OpenStreetMap cameras"),
    LUFOP_CAMERAS(null, "Lufop.net, says the site", group = "Lufop cameras");

    /** The Safety tab's card for the kind with this [key]: a key of "whose/what" says whose itself, as the tunnels come from several. */
    fun card(key: String): String = if ('/' in key) key.substringBefore('/') else group

    /** Fetched on the phone only, so none in the app is not a reason to take it off. */
    val onPhoneOnly get() = file == null

    /** One kind of point: its [key], the set's [name], its road [sign] (an icon of the app's) and where they are. */
    class Kind(val key: String, val name: String, val sign: String, val points: List<ImportRow>)

    /** The list's own date and when it was fetched, "2025-07-20, fetched 2026-12-31 · 1a2b3c4d", the last part a mark that changes with the list; null when the list isn't in this build. Reads only as far as that line. */
    fun date(): String? = lines { all -> all.first { it.startsWith("date\t") }.substringAfter('\t') }

    fun read(): List<Kind> = lines { all ->
        val out = ArrayList<Kind>()
        var rows = ArrayList<ImportRow>()
        for (f in all.map { it.split('\t') }) when (f[0]) {
            "set" -> { rows = ArrayList(); out += Kind(f[1], f[2], f[3], rows) }
            "at" -> rows += f.getOrNull(4).orEmpty().let { way ->
                val dir = if (way.isEmpty()) DirectionType.ANY else if (way.endsWith(" both")) DirectionType.BOTH else DirectionType.ONE_WAY
                val mph = f.getOrNull(5)?.toIntOrNull()
                ImportRow(f[1].toDouble(), f[2].toDouble(), f[3], speed = mph, speedUnit = mph?.let { SpeedUnit.MPH }, dirType = dir, bearing = way.substringBefore(' ').toFloatOrNull())
            }
        }
        out
    }.orEmpty()

    private fun <T> lines(use: (Sequence<String>) -> T): T? =
        file?.let { SuppliedPoints::class.java.getResourceAsStream("/io/autonav/alerts/core/poi/$it") }?.bufferedReader()?.useLines(use)
}
