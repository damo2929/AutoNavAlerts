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

/** One third-party library in this build, as its own published record describes it. */
internal data class Library(val name: String, val version: String, val licence: String, val licenceUrl: String?)

/** The build's own list of libraries (`assets/sbom.json`, CycloneDX, written by the `SbomTask` in app/build.gradle.kts), by licence, the most used first. */
internal fun readSbom(json: String): Map<String, List<Library>> {
    val all = JSONObject(json).getJSONArray("components")
    return (0 until all.length()).map { i ->
        val c = all.getJSONObject(i)
        val l = c.getJSONArray("licenses").getJSONObject(0).getJSONObject("license")
        Library(c.getString("group") + ":" + c.getString("name"), c.getString("version"), l.getString("name"), l.optString("url").ifEmpty { null })
    }.groupBy { it.licence }.toList().sortedByDescending { it.second.size }.toMap()
}

/**
 * Settings → Third-party software and data (DESIGN.md §13 item 13; owner, 2026-12-31): the PocketGPSWorld data on this
 * phone, then every library in the app, each with its version and licence, folded behind Show. The libraries are read on
 * IO, only once it is opened. Main thread. Hard rule 6: it says whose the data is; none of it is in the app.
 */
@Composable
internal fun SbomSection(activity: Activity, deps: PhoneDeps) {
    Fold("Third-party software and data (SBOM)", "Everything this app uses, with its version and licence.") {
        DataLicences(activity, deps)
        val libraries by produceState<Map<String, List<Library>>?>(null) {
            value = io { readSbom(activity.assets.open("sbom.json").bufferedReader().use { it.readText() }) }
        }
        libraries?.let { byLicence ->
            Text("Libraries", style = MaterialTheme.typography.titleMedium)
            Help("${byLicence.values.sumOf { it.size }} libraries, listed when this version was built. Tap a licence to read it.")
            byLicence.forEach { (licence, list) ->
                val url = list.firstNotNullOfOrNull { it.licenceUrl }
                if (url == null) Text(licence, style = MaterialTheme.typography.titleSmall)
                else TextButton(onClick = { activity.openUrl(url) }) { Text("$licence (${list.size})") }
                list.forEach { Help("${it.name} ${it.version}") }
            }
        }
    }
}

/** The PocketGPSWorld data and its licence, in our words (DESIGN.md §6.4): the full text is theirs, in every camera download. */
@Composable
private fun DataLicences(activity: Activity, deps: PhoneDeps) {
    val state by deps.settings.pgwState.collectAsState(initial = PgwState())
    // The bridges' and zones' versions start with their own name.
    fun line(what: String, version: String?) = version?.takeIf { it.startsWith(what, ignoreCase = true) } ?: "$what: ${version ?: "not downloaded"}"
    Text("Camera and POI data", style = MaterialTheme.typography.titleMedium)
    Text("PocketGPSWorld subscriber data", style = MaterialTheme.typography.titleSmall)
    Help(line("Speed cameras", state.installedVersion))
    Help(line("Low bridges", state.bridges.installed))
    Help(line("Charging zones", state.zones.installed))
    Help("Licence: © PocketGPSWorld. For the subscriber's own use. It may not be copied, passed on or put into another application without their written permission. Each camera download is marked with the member it was made for.")
    Help("None of it comes with this app. You download your own copy with your own login, and it stays on this phone. The full licence is Licence.txt in the camera download.")
    TextButton(onClick = { activity.openUrl(PgwConfig.BASE) }) { Text("PocketGPSWorld") }
    Text("PocketGPSWorld's free POI files", style = MaterialTheme.typography.titleSmall)
    Help("Such as tram stops and level crossings, if you import them. Licence: public domain.")
    Text("Other files you import", style = MaterialTheme.typography.titleSmall)
    Help("Under the licence of whoever made them.")
}
