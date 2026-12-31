// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.settings

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import io.autonav.alerts.core.pgw.PgwPois
import io.autonav.alerts.core.alerts.Units
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton
import io.autonav.alerts.nav.RouteOption

// One Preferences DataStore file, "settings", for every setting, the PGW sync state and the encrypted secrets.
private val Context.dataStore by preferencesDataStore(name = "settings")

/** Over-limit warning default: −0.1%, i.e. warn just below the limit (DESIGN.md §11 step 9; slider −5% to +20%). */
const val DEFAULT_OVERSPEED = -0.001
/** Alert lead time (DESIGN.md §11.1): the final alert, seconds before the camera; the 1st and 2nd are worked backwards from it. */
const val DEFAULT_FINAL_ALERT_SECONDS = 5
/** Speed limit lead time (§8.4a): seconds before a new limit starts. */
const val DEFAULT_LIMIT_LEAD_SECONDS = 20
/** The map's zoom until the driver saves another (§19.5a), and the range (§8 "Zoom cap 17.5"). */
const val DEFAULT_ZOOM = 17.0
val ZOOM_RANGE = 3.0..17.5
/** What both sliders offer. */
val LEAD_SECONDS = 5..30

/** Where speed comes from (DESIGN.md §10.6): the car's own speed when the head unit offers it, or the phone's GPS only. */
enum class SpeedSource { CAR_WHEN_AVAILABLE, PHONE_GPS }

/** What the vehicle runs on (DESIGN.md §10.6b), as the car reports it or as chosen in Settings; NOT_SET is only ever the setting. */
enum class FuelType(val label: String) { NOT_SET("Not set"), PETROL("Petrol"), DIESEL("Diesel"), HYBRID("Hybrid"), ELECTRIC("Electric"), OTHER("Other") }

/** The unit heights are shown in (DESIGN.md §6.5a): the app's own units, or one chosen apart from mph and km/h. */
enum class HeightUnits(val label: String) { APP("As the app"), FEET("Feet and inches"), METRES("Metres") }

/**
 * The vehicles this phone has been connected to (DESIGN.md §6.5a): [current] is the last one's name, "" for a car that
 * gives none and null before any; [heights] is each one's height in cm, 0 when the driver chose not to give one.
 * [zooms] is where the map starts on each car's screen (§19.5a).
 */
data class Vehicles(val current: String? = null, val heights: Map<String, Int> = emptyMap(), val zooms: Map<String, Double> = emptyMap()) {
    /** The connected vehicle has never been given a height, nor been told not to ask. */
    val needsHeight: Boolean get() = current != null && current !in heights

    /** The zoom the map starts at on the connected car's [screen] ("1785x690@240"), on the owner's scale. */
    fun zoom(screen: String): Double = (zooms[zoomKey(screen)] ?: DEFAULT_ZOOM).coerceIn(ZOOM_RANGE)

    /** [zoom] kept for the connected car's [screen]. */
    fun withZoom(screen: String, zoom: Double) = copy(zooms = zooms + (zoomKey(screen) to zoom.coerceIn(ZOOM_RANGE)))

    // Many cars give no name; the screen tells those apart.
    private fun zoomKey(screen: String) = "${current.orEmpty()}|$screen"

    companion object {
        /** [s] with the vehicle called [name] connected: its own height if it has one, else the last in use. */
        fun connected(s: AppSettings, name: String): AppSettings =
            s.copy(vehicles = s.vehicles.copy(current = name), vehicleHeightCm = s.vehicles.heights[name] ?: s.vehicleHeightCm)

        /** [s] with [cm] as the height, 0 for none, kept for the vehicle last connected. */
        fun withHeight(s: AppSettings, cm: Int): AppSettings =
            s.copy(vehicleHeightCm = cm, vehicles = s.vehicles.current?.let { s.vehicles.copy(heights = s.vehicles.heights + (it to cm)) } ?: s.vehicles)
    }
}

/** Which picture a camera gets (DESIGN.md §7.1): our own vector icons (default), or the bitmaps that came in the PocketGPSWorld download. */
enum class CameraIconStyle { OURS, DOWNLOAD }

/**
 * Every user setting, as one immutable snapshot (DESIGN.md §13 item 9; each one explained in docs/SETTINGS.md).
 * Read as a Flow from [SettingsStore.settings] or once with [SettingsStore.current]; changed only through
 * [SettingsStore.update]. All but [mutedUntilMs], [simulationSpeed] and [driveRecordingOn] go in the settings
 * backup file (§13.4). The store key, backup name and clamp of each field are one row of [SETTINGS_FIELDS].
 */
data class AppSettings(
    /** mph and miles, or km/h and km, on the car screen and in speech (§7.2 `{units}`). */
    val units: Units = Units.IMPERIAL,
    /** [units] follow the country the car is in (§13.5); off once the driver picks mph or km/h. */
    val unitsAuto: Boolean = true,
    /** Spoken camera alerts. Off silences speech only; cards still show, and directions are always spoken (§12.3). */
    val voiceOn: Boolean = true,
    /** Over-limit warning threshold as a fraction: −0.001 = warn above 99.9% of the limit. */
    val overspeedPct: Double = DEFAULT_OVERSPEED,
    /** Seconds before the camera the final (passing) alert comes, at the current speed (DESIGN.md §11.1), in [LEAD_SECONDS]. */
    val finalAlertSeconds: Int = DEFAULT_FINAL_ALERT_SECONDS,
    /** Say the new limit once as the car approaches a change of limit (DESIGN.md §8.4a). */
    val announceLimitChanges: Boolean = true,
    /** Seconds before the new limit that is said (§8.4a), in [LEAD_SECONDS]. */
    val limitLeadSeconds: Int = DEFAULT_LIMIT_LEAD_SECONDS,
    /** The daily feed check and automatic download (§6.2a); off is the switch §6.4 promises. */
    val pgwAutoSync: Boolean = true,
    /** Hold the ~220 KB camera download for Wi-Fi (§6.2 "An optional Wi-Fi only setting, off by default"). */
    val pgwWifiOnly: Boolean = false,
    /** The speed and limit pill on the car map (§8.4). */
    val speedPanelOn: Boolean = true,
    /** Camera icons: ours, drawn from vectors with the limit in a roundel, or the download's own bitmaps (DESIGN.md §7.1). */
    val cameraIcons: CameraIconStyle = CameraIconStyle.OURS,
    /** Route for least energy use by an electric car (DESIGN.md §8.3a). */
    val evEfficientRoutes: Boolean = false,
    /** The fuel type used when the car doesn't report one (DESIGN.md §10.6b). */
    val fuelType: FuelType = FuelType.NOT_SET,
    /** The app turned [evEfficientRoutes] on for an electric car, so it is not turned on again (§10.6b). Not in the backup. */
    val evSetAuto: Boolean = false,
    /** Avoid toll roads where there's a way round (DESIGN.md §8.3a). */
    val avoidTolls: Boolean = true,
    /** The other things to avoid or allow on a route (DESIGN.md §19.6); read all of them through `routeChoices`. */
    val routeOptions: Set<RouteOption> = emptySet(),
    /** Epoch millis until which alerts are muted from the car's Mute action (§12.3: speech only); 0 = not muted. Not in the backup. */
    val mutedUntilMs: Long = 0,
    /** Debug builds: the Simulate drive's speed multiplier for bench testing. */
    val simulationSpeed: Float = 1f,
    /** See [SpeedSource] (§10.6). */
    val speedSource: SpeedSource = SpeedSource.CAR_WHEN_AVAILABLE,
    /**
     * The vehicle's height in whole centimetres, 0 = not set (DESIGN.md §6.5): low bridges at or below it plus 3 in
     * alert; with none set no bridge alerts. Entered in the user's units on the phone (Settings → Vehicle).
     */
    val vehicleHeightCm: Int = 0,
    /** Each vehicle's own height; [vehicleHeightCm] is the one in use (§6.5a). Change both through [Vehicles]. Not in the backup. */
    val vehicles: Vehicles = Vehicles(),
    /** The driver's own unit for heights; read it through [heightIn] (§6.5a). */
    val heightUnits: HeightUnits = HeightUnits.APP,
    /** The safety height added to [vehicleHeightCm] for low bridges, 0–100 cm on a slider, default 8 (about 3 in; §6.5). */
    val bridgeMarginCm: Int = io.autonav.alerts.core.poi.BridgeHeight.DEFAULT_MARGIN_CM,
    /** Mapbox's usage statistics, and with them the traffic report button (DESIGN.md §19.5, §19.5b). Not in the backup: each phone's user turns it on. */
    val shareWithMapbox: Boolean = false,
    /** The debug logs and the drive recorder may write at all (DESIGN.md §15.5; owner, 2026-12-30). */
    val diagnosticsOn: Boolean = true,
    /** Record every fix to a CSV for bench replay (DESIGN.md §15.5). Not in the settings backup. */
    val driveRecordingOn: Boolean = false,
) {
    /** The unit to show and say heights in: [heightUnits], or the app's [units]. */
    val heightIn: Units get() = when (heightUnits) {
        HeightUnits.APP -> units
        HeightUnits.FEET -> Units.IMPERIAL
        HeightUnits.METRES -> Units.METRIC
    }
}

/**
 * The PocketGPSWorld sync state (DESIGN.md §6.1 step 4, §6.2), kept by `PgwFeedCheckWorker` and `PgwSyncWorker`
 * and shown on the phone's Cameras tab. Not in the settings backup (§13.4 "Not included").
 */
data class PgwState(
    /** The database version the cameras on the phone came from, e.g. "24.101", from Release.txt (§5.2); null before the first sync. */
    val installedVersion: String? = null,
    /** Import layout the installed data was built with; a different value forces a re-download. */
    val installedLayout: Int? = null,
    /** The newest release the feed has shown, and its summary line (§6.2). */
    val latestVersion: String? = null,
    val latestSummary: String? = null,
    /** A release seen in the feed but not yet installed; kept across failed attempts (§6.2 "Backoff"). */
    val pendingVersion: String? = null,
    /** Epoch millis of the last feed check and the last sync that finished (the 14-day safety net reads the latter). */
    val lastFeedCheckMs: Long = 0,
    val lastSyncMs: Long = 0,
    /** One line for the Cameras tab: "Updated to …", "Already up to date", or the failure. */
    val lastResult: String? = null,
    /** The feed's validators for the next conditional GET (§6.2). */
    val feedEtag: String? = null,
    val feedLastModified: String? = null,
    /** The two downloads from PocketGPSWorld's POI database: the low bridges (§6.5) and the charging zones (§6.6). */
    val bridges: PoiDownloadState = PoiDownloadState(),
    val zones: PoiDownloadState = PoiDownloadState(),
) {
    fun of(pois: PgwPois) = when (pois) { PgwPois.LOW_BRIDGES -> bridges; PgwPois.CHARGING_ZONES -> zones }
    /** This with [pois]' state changed by [change]. */
    fun with(pois: PgwPois, change: PoiDownloadState.() -> PoiDownloadState) = when (pois) {
        PgwPois.LOW_BRIDGES -> copy(bridges = bridges.change())
        PgwPois.CHARGING_ZONES -> copy(zones = zones.change())
    }
}

/** One POI-database download as the Bridges or Zones tab shows it (§6.5, §6.6): versions are the site's "Low Bridges {date : count}". */
data class PoiDownloadState(
    /** On this phone, and on the site when last read. */
    val installed: String? = null,
    val site: String? = null,
    /** Epoch millis of the last download that finished, and the last one's result in a line. */
    val lastMs: Long = 0,
    val result: String? = null,
)

/**
 * All persisted settings (DESIGN.md §3 `settings/SettingsStore.kt`): user settings, the PGW sync state
 * and the secrets, in one Preferences DataStore. A Hilt singleton; every call is a
 * suspend function or a Flow and DataStore does its I/O on its own thread, so callers may be on any
 * dispatcher. Secrets are stored encrypted with [SecretBox] and come back as null when missing or unreadable.
 * Upholds hard rule 5 (AGENTS.md §3.1): [mapboxToken] is the only source of a Mapbox token and there is no
 * fallback; and hard rule 6: the PGW login is the user's own, entered once (§6.2a).
 */
@Singleton
class SettingsStore @Inject constructor(@ApplicationContext private val context: Context) {
    private val ds get() = context.dataStore

    /** The DataStore keys for the secrets; the settings and the PGW state have theirs in [SettingsCodec]. `_enc` keys hold [SecretBox] output. */
    private object K {
        val mapboxToken = stringPreferencesKey("mapbox_token_enc")
        val mapboxAccount = stringPreferencesKey("mapbox_account")
        val pgwUser = stringPreferencesKey("pgw_user_enc")
        val pgwPass = stringPreferencesKey("pgw_pass_enc")
        val pgwCookies = stringPreferencesKey("pgw_cookies_enc")
    }

    /** Live settings; emits again after every [update]. The alert coordinator keeps the latest value rather than reading per fix (§4.3). */
    val settings: Flow<AppSettings> = ds.data.map(SettingsCodec::read)

    /** Live PGW sync state for the Cameras tab. */
    val pgwState: Flow<PgwState> = ds.data.map(SettingsCodec::readPgw)

    /** One-off reads of the latest values. */
    suspend fun current(): AppSettings = settings.first()
    suspend fun currentPgw(): PgwState = pgwState.first()

    /** Read-modify-write inside one DataStore transaction, so two updates at once can't lose either. */
    suspend fun update(block: (AppSettings) -> AppSettings) {
        ds.edit { p -> SettingsCodec.write(p, block(SettingsCodec.read(p))) }
    }

    /**
     * Applies [block] to the PGW state. Unlike [update] the read happens before the edit, so two writers at
     * once could lose one change; in practice one worker runs at a time (unique work, `PgwScheduler`).
     * Null strings remove their key, so "no pending version" is an absent key, not an empty string.
     */
    suspend fun updatePgw(block: (PgwState) -> PgwState) {
        val s = block(currentPgw())
        ds.edit { p -> SettingsCodec.writePgw(p, s) }
    }

    // --- Secrets ---------------------------------------------------------------------------

    /** Decrypts a stored secret; null when absent or unreadable (a lost Keystore key reads as "not set", see [SecretBox.decrypt]). */
    private suspend fun getSecret(k: Preferences.Key<String>): String? = ds.data.first()[k]?.let(SecretBox::decrypt)

    /** Stores a secret encrypted, or removes it for null or empty, so a cleared field leaves no key behind. */
    private suspend fun putSecret(k: Preferences.Key<String>, v: String?) {
        ds.edit { p -> if (v.isNullOrEmpty()) p.remove(k) else p[k] = SecretBox.encrypt(v) }
    }

    /** The user's own Mapbox public token (DESIGN.md §19.7a), or null until they log in. There is deliberately no built-in or
     * build-time fallback: every user's use is billed to their own account. */
    suspend fun mapboxToken(): String? = getSecret(K.mapboxToken)?.takeIf { it.isNotBlank() }
    /** The Mapbox account that pays, for display; null when logged out or when the token came from a backup. */
    suspend fun mapboxAccount(): String? = ds.data.first()[K.mapboxAccount]
    /** Saves the token with its account, or logs out with nulls. `MapboxAccount` has checked the token first. */
    suspend fun setMapbox(token: String?, account: String?) {
        putSecret(K.mapboxToken, token?.trim())
        ds.edit { p -> if (account.isNullOrEmpty()) p.remove(K.mapboxAccount) else p[K.mapboxAccount] = account }
    }

    /** The user's own PGW username and password (§6.1 step 1), or null when either is missing. There is no built-in or default account (§6.4). */
    suspend fun pgwCredentials(): Pair<String, String>? = getSecret(K.pgwUser)?.let { u -> getSecret(K.pgwPass)?.let { p -> u to p } }

    /** Whether there is a login, live: every page with a download button follows it (§13 item 8). */
    val hasPgwLogin: Flow<Boolean> = ds.data.map { p -> K.pgwUser in p && K.pgwPass in p }.distinctUntilChanged()

    /** Saves or clears the login. The session cookies are dropped with it, so the next sync logs in afresh (§13.4 "PGW login"). */
    suspend fun setPgwCredentials(user: String?, password: String?) =
        listOf(K.pgwUser to user, K.pgwPass to password, K.pgwCookies to null).forEach { (k, v) -> putSecret(k, v) }

    /** The persisted PGW session, one cookie per line, as `PgwClient` serialises it (§6.1 step 2.1). */
    suspend fun pgwCookies(): String? = getSecret(K.pgwCookies)
    suspend fun setPgwCookies(serialized: String?) = putSecret(K.pgwCookies, serialized)
}

// --- The field table (DESIGN.md §13 item 9, §13.4) -------------------------------------------

/** The enum constant named [name], or null when there is none (an unknown name in the store or the backup file). */
internal inline fun <reified E : Enum<E>> enumOrNull(name: String?): E? = enumValues<E>().firstOrNull { it.name == name }

/** The enum constant named [name], or [default] when there is none. */
internal inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E = enumOrNull<E>(name) ?: default

/**
 * One [AppSettings] field, as stored in DataStore under [key] (type [R]) and, when [json] is set, in the backup
 * file's `settings` object (§13.4). Reading from either source applies [clamp] and treats a missing or
 * unreadable value as "keep what we have" (the default when reading the store, the current setting on
 * restore; §13.4 step 4). Built by the factories below; the rows are [SETTINGS_FIELDS].
 */
internal class Field<T, R : Any>(
    private val key: Preferences.Key<R>,
    /** The name in the backup file, or null for a field that stays out of it (§13.4 "Not included"). */
    val json: String?,
    private val get: (AppSettings) -> T,
    private val set: AppSettings.(T) -> AppSettings,
    private val toStored: (T) -> R,
    private val fromStored: (R) -> T?,
    private val fromJson: (JSONObject, String) -> T?,
    private val toJson: (T) -> Any,
    private val clamp: (T) -> T,
) {
    /** The stored value onto [s], clamped; absent or unreadable leaves [s] as it is. */
    fun read(p: Preferences, s: AppSettings): AppSettings = p[key]?.let(fromStored)?.let { s.set(clamp(it)) } ?: s
    fun write(p: MutablePreferences, s: AppSettings) { p[key] = toStored(get(s)) }
    /** The file's value onto [s], clamped; a field outside the backup, or one missing or unreadable, leaves [s] as it is. */
    fun restore(j: JSONObject, s: AppSettings): AppSettings = json?.let { fromJson(j, it) }?.let { s.set(clamp(it)) } ?: s
    fun backup(j: JSONObject, s: AppSettings) { if (json != null) j.put(json, toJson(get(s))) }
}

// A field outside the backup has nothing to read from the file.
private val noJson: (JSONObject, String) -> Nothing? = { _, _ -> null }

private fun vehiclesJson(v: Vehicles): String =
    JSONObject().put("heights", JSONObject(v.heights)).put("zooms", JSONObject(v.zooms)).apply { v.current?.let { put("current", it) } }.toString()

private fun vehiclesOf(text: String): Vehicles? = runCatching {
    val j = JSONObject(text)
    val h = j.getJSONObject("heights")
    Vehicles(if (j.has("current")) j.getString("current") else null, h.keys().asSequence().associateWith(h::getInt),
        j.optJSONObject("zooms")?.let { z -> z.keys().asSequence().associateWith(z::getDouble) }.orEmpty())
}.getOrNull()

private fun routeOptionsText(o: Set<RouteOption>): String = o.sorted().joinToString(",") { it.name }

/** Names this version doesn't know are left out. */
private fun routeOptionsOf(text: String): Set<RouteOption> = text.split(',').mapNotNull { enumOrNull<RouteOption>(it) }.toSet()

private fun bool(key: String, json: String?, get: (AppSettings) -> Boolean, set: AppSettings.(Boolean) -> AppSettings) =
    Field(booleanPreferencesKey(key), json, get, set, { it }, { it }, { j, k -> runCatching { j.getBoolean(k) }.getOrNull() }, { it }, { it })

private fun int(key: String, json: String, range: IntRange, get: (AppSettings) -> Int, set: AppSettings.(Int) -> AppSettings) =
    Field(intPreferencesKey(key), json, get, set, { it }, { it }, { j, k -> j.optDouble(k).takeIf { !it.isNaN() }?.toInt() }, { it }, { it.coerceIn(range) })

private fun double(key: String, json: String, range: ClosedFloatingPointRange<Double>, get: (AppSettings) -> Double, set: AppSettings.(Double) -> AppSettings) =
    Field(doublePreferencesKey(key), json, get, set, { it }, { it }, { j, k -> j.optDouble(k).takeIf { !it.isNaN() } }, { it }, { it.coerceIn(range) })

// A field stored as it is and kept out of the backup (mute-until, the simulator speed).
private fun <T : Any> plain(key: Preferences.Key<T>, get: (AppSettings) -> T, set: AppSettings.(T) -> AppSettings) =
    Field(key, null, get, set, { it }, { it }, noJson, { it }, { it })

private inline fun <reified E : Enum<E>> enum(key: String, json: String, noinline get: (AppSettings) -> E, noinline set: AppSettings.(E) -> AppSettings) =
    Field(stringPreferencesKey(key), json, get, set, { it.name }, { enumOrNull<E>(it) }, { j, k -> enumOrNull<E>(j.optString(k)) }, { it.name }, { it })

/**
 * Every [AppSettings] field: its DataStore key (stable storage, never rename without a migration), its name in
 * the backup file, and its clamp. In the backup file's order (§13.4 "What's in it"), with the fields the
 * backup leaves out last.
 */
internal val SETTINGS_FIELDS: List<Field<*, *>> = listOf(
    enum<Units>("units", "units", { it.units }, { copy(units = it) }),
    bool("units_auto", "unitsAuto", { it.unitsAuto }, { copy(unitsAuto = it) }),
    bool("voice", "voiceOn", { it.voiceOn }, { copy(voiceOn = it) }),
    double("overspeed_pct", "overspeedPct", -0.05..0.20, { it.overspeedPct }, { copy(overspeedPct = it) }),
    int("final_alert_seconds", "finalAlertSeconds", LEAD_SECONDS, { it.finalAlertSeconds }, { copy(finalAlertSeconds = it) }),
    bool("announce_limit_changes", "announceLimitChanges", { it.announceLimitChanges }, { copy(announceLimitChanges = it) }),
    int("limit_lead_seconds", "limitLeadSeconds", LEAD_SECONDS, { it.limitLeadSeconds }, { copy(limitLeadSeconds = it) }),
    enum<SpeedSource>("speed_source", "speedSource", { it.speedSource }, { copy(speedSource = it) }),
    bool("speed_panel", "speedPanelOn", { it.speedPanelOn }, { copy(speedPanelOn = it) }),
    enum<CameraIconStyle>("camera_icons", "cameraIcons", { it.cameraIcons }, { copy(cameraIcons = it) }),
    bool("ev_efficient_routes", "evEfficientRoutes", { it.evEfficientRoutes }, { copy(evEfficientRoutes = it) }),
    bool("avoid_tolls", "avoidTolls", { it.avoidTolls }, { copy(avoidTolls = it) }),
    Field(stringPreferencesKey("route_options"), "routeOptions", { it.routeOptions }, { copy(routeOptions = it) }, ::routeOptionsText, ::routeOptionsOf,
        { j, k -> if (j.has(k)) routeOptionsOf(j.optString(k)) else null }, ::routeOptionsText, { it - RouteOption.TOLLS }),
    bool("pgw_auto", "pgwAutoSync", { it.pgwAutoSync }, { copy(pgwAutoSync = it) }),
    bool("pgw_wifi_only", "pgwWifiOnly", { it.pgwWifiOnly }, { copy(pgwWifiOnly = it) }),
    int("vehicle_height_cm", "vehicleHeightCm", 0..600, { it.vehicleHeightCm }, { copy(vehicleHeightCm = it) }),
    int("bridge_margin_cm", "bridgeMarginCm", io.autonav.alerts.core.poi.BridgeHeight.MARGIN_RANGE_CM, { it.bridgeMarginCm }, { copy(bridgeMarginCm = it) }),
    enum<HeightUnits>("height_units", "heightUnits", { it.heightUnits }, { copy(heightUnits = it) }),
    enum<FuelType>("fuel_type", "fuelType", { it.fuelType }, { copy(fuelType = it) }),
    plain(longPreferencesKey("muted_until"), { it.mutedUntilMs }, { copy(mutedUntilMs = it) }),
    plain(floatPreferencesKey("sim_speed"), { it.simulationSpeed }, { copy(simulationSpeed = it) }),
    Field(stringPreferencesKey("vehicles"), null, { it.vehicles }, { copy(vehicles = it) }, ::vehiclesJson, ::vehiclesOf, noJson, ::vehiclesJson, { it }),
    bool("ev_set_auto", null, { it.evSetAuto }, { copy(evSetAuto = it) }),
    bool("share_with_mapbox", null, { it.shareWithMapbox }, { copy(shareWithMapbox = it) }),
    bool("diagnostics", "diagnosticsOn", { it.diagnosticsOn }, { copy(diagnosticsOn = it) }),
    bool("drive_recording", null, { it.driveRecordingOn }, { copy(driveRecordingOn = it) }),
)

/** One [PgwState] field under [key]; a null value removes the key, and an absent key reads as null (0 for the two times, via [set]). */
private class PgwField<R : Any>(val key: Preferences.Key<R>, val get: (PgwState) -> R?, val set: PgwState.(R?) -> PgwState) {
    fun read(p: Preferences, s: PgwState): PgwState = s.set(p[key])
    fun write(p: MutablePreferences, s: PgwState) { get(s)?.let { p[key] = it } ?: p.remove(key) }
}

/** Every [PgwState] field and its DataStore key (stable storage). */
private val PGW_FIELDS = listOf(
    PgwField(stringPreferencesKey("pgw_installed"), { it.installedVersion }, { copy(installedVersion = it) }),
    PgwField(intPreferencesKey("pgw_installed_layout"), { it.installedLayout }, { copy(installedLayout = it) }),
    PgwField(stringPreferencesKey("pgw_latest"), { it.latestVersion }, { copy(latestVersion = it) }),
    PgwField(stringPreferencesKey("pgw_latest_summary"), { it.latestSummary }, { copy(latestSummary = it) }),
    PgwField(stringPreferencesKey("pgw_pending"), { it.pendingVersion }, { copy(pendingVersion = it) }),
    PgwField(longPreferencesKey("pgw_feed_check"), { it.lastFeedCheckMs }, { copy(lastFeedCheckMs = it ?: 0) }),
    PgwField(longPreferencesKey("pgw_last_sync"), { it.lastSyncMs }, { copy(lastSyncMs = it ?: 0) }),
    PgwField(stringPreferencesKey("pgw_result"), { it.lastResult }, { copy(lastResult = it) }),
    PgwField(stringPreferencesKey("pgw_etag"), { it.feedEtag }, { copy(feedEtag = it) }),
    PgwField(stringPreferencesKey("pgw_last_modified"), { it.feedLastModified }, { copy(feedLastModified = it) }),
) + poiFields("bridge", PgwPois.LOW_BRIDGES) + poiFields("zone", PgwPois.CHARGING_ZONES)

/** One POI-database download's keys, all starting [prefix] ("bridge_installed", as since 2026-11-01). */
private fun poiFields(prefix: String, pois: PgwPois) = listOf(
    PgwField(stringPreferencesKey("${prefix}_installed"), { it.of(pois).installed }, { v -> with(pois) { copy(installed = v) } }),
    PgwField(stringPreferencesKey("${prefix}_site"), { it.of(pois).site }, { v -> with(pois) { copy(site = v) } }),
    PgwField(longPreferencesKey("${prefix}_last"), { it.of(pois).lastMs }, { v -> with(pois) { copy(lastMs = v ?: 0) } }),
    PgwField(stringPreferencesKey("${prefix}_result"), { it.of(pois).result }, { v -> with(pois) { copy(result = v) } }),
)

/**
 * [AppSettings] and [PgwState] to and from DataStore `Preferences`, row by row of the tables above; shared by
 * [SettingsStore] and tested on the JVM without a DataStore (`SettingsBackupJsonTest`). Pure functions, any thread.
 */
internal object SettingsCodec {
    /** Preferences → [AppSettings]: the defaults, then every stored value that reads, clamped. */
    fun read(p: Preferences): AppSettings = SETTINGS_FIELDS.fold(AppSettings()) { s, f -> f.read(p, s) }
    /** [AppSettings] → Preferences, every field written. */
    fun write(p: MutablePreferences, s: AppSettings) = SETTINGS_FIELDS.forEach { it.write(p, s) }
    /** Preferences → [PgwState]. */
    fun readPgw(p: Preferences): PgwState = PGW_FIELDS.fold(PgwState()) { s, f -> f.read(p, s) }
    /** [PgwState] → Preferences; a null field removes its key. */
    fun writePgw(p: MutablePreferences, s: PgwState) = PGW_FIELDS.forEach { it.write(p, s) }
}
