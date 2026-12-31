// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.phone

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import io.autonav.alerts.core.pgw.PgwConfig
import io.autonav.alerts.settings.PgwState
import org.json.JSONObject

/** Where a part is listed: the libraries, the data and artwork, or what Mapbox's compiled map code is made of. */
internal enum class PartKind { LIBRARY, DATA, IN_MAPBOX }

/** One third-party part of this build, as its own published record describes it. All but the libraries have the address they came from as [source]; [credit] is the wording its publisher asks for. */
internal data class Part(val kind: PartKind, val name: String, val version: String, val licence: String, val licenceUrl: String?, val source: String?, val credit: String?)

/** The build's own list (`assets/sbom.json`, CycloneDX, written by the `SbomTask` in app/build.gradle.kts), in its order. */
internal fun readSbom(json: String): List<Part> {
    val all = JSONObject(json).getJSONArray("components")
    return (0 until all.length()).map { i ->
        val c = all.getJSONObject(i)
        val l = c.getJSONArray("licenses").getJSONObject(0).getJSONObject("license")
        val kind = if (c.getString("type") == "data") PartKind.DATA else if (c.has("group")) PartKind.LIBRARY else PartKind.IN_MAPBOX
        val name = if (kind == PartKind.LIBRARY) c.getString("group") + ":" + c.getString("name") else c.getString("name") + ": " + c.getString("publisher")
        Part(
            kind, name, c.getString("version"), l.getString("name"), l.optString("url").ifEmpty { null },
            source = c.optJSONArray("externalReferences")?.getJSONObject(0)?.getString("url"), credit = c.optString("copyright").ifEmpty { null },
        )
    }
}

/** By licence, the most used first. */
internal fun byLicence(parts: List<Part>): Map<String, List<Part>> = parts.groupBy { it.licence }.toList().sortedByDescending { it.second.size }.toMap()

/**
 * Settings → Third-party software and data (DESIGN.md §13 item 13; owner, 2026-12-31): the PocketGPSWorld data on this
 * phone, then the data and artwork, then every library and what Mapbox's map code is made of, each with its version and licence, folded behind Show.
 * The list is read on IO, only once it is opened. Main thread. Hard rule 6: it says whose the data is; none of it is in the app.
 */
@Composable
internal fun SbomSection(activity: Activity, deps: PhoneDeps) {
    Fold("Third-party software and data (SBOM)", "Everything this app uses, with its version and licence.") {
        DataLicences(activity, deps)
        val parts by produceState<List<Part>?>(null) {
            value = io { readSbom(activity.assets.open("sbom.json").bufferedReader().use { it.readText() }) }
        }
        parts?.groupBy { it.kind }?.let { by ->
            Text("Data and artwork", style = MaterialTheme.typography.titleMedium)
            Parts(activity, by[PartKind.DATA].orEmpty())
            val libraries = by[PartKind.LIBRARY].orEmpty()
            Text("Libraries", style = MaterialTheme.typography.titleMedium)
            Help("${libraries.size} libraries, listed when this version was built. Tap a licence to read it.")
            Parts(activity, libraries)
            Text("Inside Mapbox's map code", style = MaterialTheme.typography.titleMedium)
            Parts(activity, by[PartKind.IN_MAPBOX].orEmpty())
        }
    }
}

/** [parts] under their licences, each licence a button that opens it; all but the libraries with the address they came from, which opens too. */
@Composable
private fun Parts(activity: Activity, parts: List<Part>) = byLicence(parts).forEach { (licence, list) ->
    val url = list.firstNotNullOfOrNull { it.licenceUrl }
    if (url == null) Text(licence, style = MaterialTheme.typography.titleSmall)
    else TextButton(onClick = { activity.openUrl(url) }) { Text("$licence (${list.size})") }
    list.forEach { part ->
        Help("${part.name}${if (part.kind == PartKind.LIBRARY) "" else ","} ${part.version}" + (part.credit?.let { ". $it" } ?: ""))
        part.source?.let { url -> TextButton(onClick = { activity.openUrl(url) }) { Text("Source: $url", style = MaterialTheme.typography.bodySmall) } }
    }
}

/** The PocketGPSWorld data and its licence, in our words (DESIGN.md §6.4): the full text is theirs, in every camera download. */
@Composable
private fun DataLicences(activity: Activity, deps: PhoneDeps) {
    val state by deps.settings.pgwState.collectAsState(initial = PgwState())
    // The bridges' version starts with their own name.
    fun line(what: String, version: String?) = version?.takeIf { it.startsWith(what, ignoreCase = true) } ?: "$what: ${version ?: "not downloaded"}"
    Text("Camera and bridge data", style = MaterialTheme.typography.titleMedium)
    Text("PocketGPSWorld subscriber data", style = MaterialTheme.typography.titleSmall)
    Help(line("Speed cameras", state.installedVersion))
    Help(line("Low bridges", state.bridges.installed))
    Help("Licence: © PocketGPSWorld. For the subscriber's own use. It may not be copied, passed on or put into another application without their written permission. Each camera download is marked with the member it was made for.")
    Help("None of it comes with this app. You download your own copy with your own login, and it stays on this phone. The full licence is Licence.txt in the camera download.")
    TextButton(onClick = { activity.openUrl(PgwConfig.BASE) }) { Text("PocketGPSWorld") }
}
