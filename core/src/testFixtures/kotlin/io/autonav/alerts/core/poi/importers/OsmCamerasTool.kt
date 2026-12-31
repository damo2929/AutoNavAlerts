// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.core.poi.importers

import io.autonav.alerts.core.poi.DirectionType
import io.autonav.alerts.core.poi.OsmCameras
import java.io.File
import java.net.URI
import java.net.URLEncoder

/**
 * What `tools/osm-cameras.py` runs (DESIGN.md §6.8): fetches OpenStreetMap's cameras and writes them, through [OsmCameras], as the lines
 * of the app's list to the file named. Not in the app. Main thread of its own process; only OpenStreetMap is read (hard rule 6).
 */
object OsmCamerasTool {
    @JvmStatic fun main(args: Array<String>) {
        val c = URI(OsmCameras.SERVER + "?data=" + URLEncoder.encode(OsmCameras.QUERY, "UTF-8")).toURL().openConnection()
        c.setRequestProperty("User-Agent", "AutoNavAlerts-tools")
        c.readTimeout = 240_000
        val answer = c.getInputStream().buffered().use(OsmCameras::read)
        File(args[0]).printWriter().use { out ->
            out.println("date\t${answer.date}"); out.println("note\t${answer.notes}")
            for (k in answer.kinds) {
                out.println("set\t${k.key}\t${k.name}\t${k.sign}")
                for (p in k.points) out.println("at\t${p.lat}\t${p.lon}\t${p.name}\t${p.bearing?.toInt() ?: ""}${if (p.dirType == DirectionType.BOTH) " both" else ""}\t${p.speed ?: ""}")
            }
        }
    }
}
