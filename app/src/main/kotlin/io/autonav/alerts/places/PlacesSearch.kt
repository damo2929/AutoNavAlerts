// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.places

import android.location.Location
import android.os.SystemClock
import io.autonav.alerts.core.geo.Geo
import io.autonav.alerts.data.AppDatabase
import io.autonav.alerts.data.PlaceEntity
import io.autonav.alerts.data.PlaceKind
import io.autonav.alerts.diag.EventLog
import io.autonav.alerts.nav.Destination
import io.autonav.alerts.settings.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * One row of the car's search list: a suggestion (no position yet, [placeId] only), a search result (position known),
 * or a contact address turned into a hit. [distanceM] from the car, when known.
 */
data class SearchHit(val placeId: String?, val title: String, val subtitle: String?, val distanceM: Int?, val lat: Double? = null, val lon: Double? = null)

/** Whole metres from this fix to ([lat], [lon]), as `Location.distanceBetween` gives it: the rows' distance text (§8.2, §8.3). */
internal fun Location.metresTo(lat: Double, lon: Double): Int = FloatArray(1).also { Location.distanceBetween(latitude, longitude, lat, lon, it) }[0].toInt()

/**
 * Search for the car's Search screen, on Mapbox (DESIGN.md §19.7), and the recents it feeds (§8.2). A Hilt singleton.
 * Called by `SearchScreen` (suggestions as you type, a search on submit or voice, resolve on a tap),
 * `ContactsSource.locate` (an address, §8.3) and the phone's Places screen (recents). Suspend functions, callable from
 * any coroutine; the network is on `Dispatchers.IO`, and any failure is no results, never a crash on the car screen.
 *
 * Billed to the user's own Mapbox account (hard rule 5): without their token nothing is sent. Typing and the pick that
 * ends it are one Search Box session. The token is never logged.
 */
@Singleton
class PlacesSearch internal constructor(
    private val settings: SettingsStore, private val db: AppDatabase, private val eventLog: EventLog, private val base: String,
) {
    @Inject constructor(settings: SettingsStore, db: AppDatabase, eventLog: EventLog) : this(settings, db, eventLog, "https://api.mapbox.com")

    private val http = OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).build()

    /** From the first keystroke until [resolve] fetches the pick, so Mapbox counts it all as one session. */
    private var session: String? = null

    /** Suggestions for [query], nearest [near] first, at most [LIMIT] (the car list is short). Empty below 3 characters. */
    suspend fun autocomplete(query: String, near: Location?): List<SearchHit> {
        if (query.trim().length < 3) return emptyList()
        val id = session ?: UUID.randomUUID().toString().also { session = it }
        val reply = get("search/searchbox/v1/suggest", near, "q" to query.take(MAX_QUERY), "session_token" to id)
        return reply?.let(::suggestions).orEmpty()
    }

    /** Places and addresses for a submitted or spoken query, with positions, at most [LIMIT]. */
    suspend fun textSearch(query: String, near: Location?): List<SearchHit> = find("search/searchbox/v1/forward", query, near)

    /** Where the postal [address] is, best first (§8.3 "Geocoding"). */
    suspend fun geocode(address: String, near: Location?): List<SearchHit> = find("search/geocode/v6/forward", address, near)

    private suspend fun find(path: String, query: String, near: Location?): List<SearchHit> {
        val t0 = SystemClock.elapsedRealtime()
        val reply = get(path, near, "q" to query.take(MAX_QUERY))
        val hits = reply?.let { features(it, near) }.orEmpty()
        val status = if (reply == null) "error" else if (hits.isEmpty()) "empty" else "OK"
        eventLog.record(EventLog.Channel.NAV, "Search", "${path.substringAfter("search/").substringBefore('/')} n=${hits.size} ms=${SystemClock.elapsedRealtime() - t0} status=$status")
        return hits
    }

    /** A hit with a position as it is; a suggestion is fetched, which ends the session. Null when it can't be. */
    suspend fun resolve(hit: SearchHit): Destination? {
        if (hit.lat != null && hit.lon != null) return Destination(hit.title, hit.lat, hit.lon, hit.placeId, hit.subtitle)
        val id = hit.placeId ?: return null
        val used = session ?: UUID.randomUUID().toString()
        session = null
        val found = get("search/searchbox/v1/retrieve/$id", null, "session_token" to used)?.let { features(it, null) }?.firstOrNull() ?: return null
        return Destination(found.title, found.lat!!, found.lon!!, found.placeId, found.subtitle ?: hit.subtitle)
    }

    /**
     * [d] with a name and address when it was opened by its position alone (§8.2), at that same position. Never holds the
     * route up for more than [NAMING_MS]: with no answer it is named by its position.
     */
    suspend fun named(d: Destination): Destination {
        if (d.title != Destination.UNNAMED) return d
        val at = withTimeoutOrNull(NAMING_MS) { addressAt(d.lat, d.lon) }
        return d.copy(title = at?.title ?: "Place at %.5f, %.5f".format(Locale.ROOT, d.lat, d.lon), address = at?.subtitle ?: d.address)
    }

    /** The address at a position, or null. */
    private suspend fun addressAt(lat: Double, lon: Double): SearchHit? =
        get("search/geocode/v6/reverse", null, "latitude" to "%.6f".format(Locale.ROOT, lat), "longitude" to "%.6f".format(Locale.ROOT, lon))
            ?.let { features(it, null) }?.firstOrNull()

    /** One request, or null without a token, a connection or a good answer. */
    private suspend fun get(path: String, near: Location?, vararg query: Pair<String, String>): JSONObject? {
        val token = settings.mapboxToken() ?: return null
        val url = "$base/$path".toHttpUrl().newBuilder().apply {
            query.forEach { (k, v) -> addQueryParameter(k, v) }
            if (!path.contains("retrieve")) {
                // One answer for a position: Mapbox refuses more without a type.
                addQueryParameter("limit", if (path.endsWith("reverse")) "1" else "$LIMIT")
                addQueryParameter("language", Locale.getDefault().language)
                near?.let { addQueryParameter("proximity", "%.5f,%.5f".format(Locale.ROOT, it.longitude, it.latitude)) }
            }
            addQueryParameter("access_token", token)
        }.build()
        return withContext(Dispatchers.IO) {
            runCatching { http.newCall(Request.Builder().url(url).build()).execute().use { r -> if (r.isSuccessful) JSONObject(r.body.string()) else null } }.getOrNull()
        }
    }

    internal companion object {
        const val LIMIT = 6
        /** Mapbox takes no longer a query. */
        private const val MAX_QUERY = 256
        private const val NAMING_MS = 1_500L
        /** Old recents filled in each time a list is opened. */
        private const val FILL = 6
        /** Two positions this close under one name are one place. */
        private const val SAME_M = 50.0

        private fun JSONObject.text(key: String): String? = optString(key).ifBlank { null }
        private fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull(::optJSONObject)

        /** A Search Box `suggest` reply; what has no id can't be fetched, so it isn't offered. */
        fun suggestions(reply: JSONObject): List<SearchHit> = reply.optJSONArray("suggestions")?.objects().orEmpty().mapNotNull { s ->
            SearchHit(
                s.text("mapbox_id") ?: return@mapNotNull null, s.text("name") ?: return@mapNotNull null,
                s.text("full_address") ?: s.text("place_formatted"), s.optDouble("distance").takeIf { !it.isNaN() }?.toInt(),
            )
        }

        /** The places in a Search Box or geocoding reply, at the point a car drives to when Mapbox has one. */
        fun features(reply: JSONObject, near: Location?): List<SearchHit> = reply.optJSONArray("features")?.objects().orEmpty().mapNotNull { f ->
            val p = f.optJSONObject("properties") ?: return@mapNotNull null
            val c = p.optJSONObject("coordinates") ?: return@mapNotNull null
            val at = c.optJSONArray("routable_points")?.objects()?.firstOrNull() ?: c
            val lat = at.optDouble("latitude"); val lon = at.optDouble("longitude")
            if (lat.isNaN() || lon.isNaN()) return@mapNotNull null
            SearchHit(p.text("mapbox_id"), p.text("name") ?: return@mapNotNull null, p.text("full_address") ?: p.text("place_formatted"), near?.metresTo(lat, lon), lat, lon)
        }
    }

    // --- Recents -----------------------------------------------------------------------------

    /** Favourites then recents, newest first (§8.2 "Car screen use"); the caller passes the host's list limit. */
    suspend fun recents(limit: Int = 50): List<PlaceEntity> {
        val list = db.places().list(limit)
        val bare = list.filter { it.address == null && it.name == Destination.UNNAMED }.take(FILL)
        if (bare.isEmpty()) return onePerPlace(list)
        // Saved before places were named: looked up once, together.
        withTimeoutOrNull(NAMING_MS) {
            coroutineScope {
                bare.forEach { p -> launch { addressAt(p.lat, p.lon)?.let { db.places().update(p.copy(name = it.title, address = it.subtitle)) } } }
            }
        }
        return onePerPlace(db.places().list(limit))
    }

    /** [list] with each place once (§8.2): of recents with the same name within [SAME_M], the newest stays and the others are deleted. */
    private suspend fun onePerPlace(list: List<PlaceEntity>): List<PlaceEntity> {
        val kept = mutableListOf<PlaceEntity>()
        for (p in list) {
            val again = p.kind == PlaceKind.RECENT && kept.any { it.name == p.name && Geo.distanceM(it.lat, it.lon, p.lat, p.lon) < SAME_M }
            if (again) db.places().delete(p) else kept += p
        }
        return kept
    }

    /**
     * Records a destination the user navigated to (§8.2 "Our own app"): the same search result bumps the
     * existing row's time and count, anything else is a new recent; then the list is trimmed to 200.
     * Without a place id it is a new row, and [onePerPlace] keeps the newest when the list is next opened.
     */
    suspend fun remember(dest: Destination, address: String? = null) {
        val now = System.currentTimeMillis()
        val existing = dest.placeId?.let { db.places().byPlaceId(it) }
        if (existing != null) db.places().update(existing.copy(lastUsedAt = now, useCount = existing.useCount + 1))
        else db.places().insert(PlaceEntity(placeId = dest.placeId, name = dest.title, address = address, lat = dest.lat, lon = dest.lon, lastUsedAt = now))
        db.places().trimRecents()
    }

    /** Delete from the car row's action or the phone's swipe (§8.2 "Deleting"). */
    suspend fun delete(p: PlaceEntity) = db.places().delete(p)
    /** "Clear all recents" after its confirmation (§8.2). */
    suspend fun clearRecents() = db.places().clearRecents()
}
