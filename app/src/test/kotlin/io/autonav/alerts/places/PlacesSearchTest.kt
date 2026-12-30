// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.places

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.autonav.alerts.data.AppDatabase
import io.autonav.alerts.diag.EventLog
import io.autonav.alerts.nav.Destination
import io.autonav.alerts.settings.SettingsStore
import org.json.JSONObject
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Search on Mapbox (DESIGN.md §19.7), against a local server with made-up places. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class)
class PlacesSearchTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val server = MockWebServer().apply { start() }
    private val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
    private val search = PlacesSearch(SettingsStore(app), db, EventLog(app), server.url("/").toString().trimEnd('/'))

    @After fun stop() { server.shutdown(); db.close() }

    @Test fun withoutALoginNothingIsSent() = runBlocking {
        assertTrue(search.autocomplete("example", null).isEmpty())
        assertTrue(search.textSearch("example", null).isEmpty())
        assertEquals(0, server.requestCount)
    }

    @Test fun suggestionsAreRowsWithoutAPosition() {
        val hits = PlacesSearch.suggestions(JSONObject("""{"suggestions":[
            {"name":"Example Cafe","mapbox_id":"id1","full_address":"1 Made Up Road, Anytown","distance":1234.5},
            {"name":"Anytown","mapbox_id":"id2","place_formatted":"England"},
            {"name":"cafe","feature_type":"category"}]}"""))
        assertEquals(listOf(SearchHit("id1", "Example Cafe", "1 Made Up Road, Anytown", 1234), SearchHit("id2", "Anytown", "England", null)), hits)
    }

    @Test fun aPlaceIsWhereACarCanDriveToIt() {
        val hits = PlacesSearch.features(JSONObject("""{"features":[
            {"properties":{"name":"Example Park","mapbox_id":"a","full_address":"Anytown","coordinates":{"latitude":52.5,"longitude":-1.5,"routable_points":[{"name":"default","latitude":52.51,"longitude":-1.51}]}}},
            {"properties":{"name":"1 Made Up Road","mapbox_id":"b","place_formatted":"Anytown","coordinates":{"latitude":52.6,"longitude":-1.6}}},
            {"properties":{"name":"nowhere"}}]}"""), null)
        assertEquals(listOf(52.51 to -1.51, 52.6 to -1.6), hits.map { it.lat to it.lon })
        assertEquals("Anytown", hits[1].subtitle)
    }

    @Test fun anEmptyOrOddReplyIsNoResults() {
        assertTrue(PlacesSearch.suggestions(JSONObject("{}")).isEmpty())
        assertTrue(PlacesSearch.features(JSONObject("""{"message":"Not Authorized"}"""), null).isEmpty())
    }

    private val address = """{"features":[{"properties":{"name":"1 Made Up Road","mapbox_id":"b","full_address":"1 Made Up Road, Anytown","coordinates":{"latitude":52.6,"longitude":-1.6}}}]}"""

    @Test fun aPlaceOpenedByPositionGetsItsAddressAndKeepsItsPosition() = runBlocking {
        SettingsStore(app).setMapbox("made-up", null)
        server.enqueue(okhttp3.mockwebserver.MockResponse().setBody(address))
        val d = search.named(Destination(Destination.UNNAMED, 52.5, -1.5))
        assertEquals(Destination("1 Made Up Road", 52.5, -1.5, address = "1 Made Up Road, Anytown"), d)
        val asked = server.takeRequest().requestUrl!!
        assertEquals("/search/geocode/v6/reverse", asked.encodedPath)
        assertEquals(listOf("52.500000", "-1.500000", "1"), listOf("latitude", "longitude", "limit").map(asked::queryParameter))
        assertEquals("one with a name is left alone", "Tesco", search.named(Destination("Tesco", 52.5, -1.5)).title)
        assertEquals(1, server.requestCount)
        SettingsStore(app).setMapbox("", null)
    }

    @Test fun withNoAnswerAPlaceIsNamedByItsPosition() = runBlocking {
        assertEquals("Place at 52.50000, -1.50000", search.named(Destination(Destination.UNNAMED, 52.5, -1.5)).title)
    }

    @Test fun oldRecentsCalledDestinationAreFilledInOnce() = runBlocking {
        SettingsStore(app).setMapbox("made-up", null)
        search.remember(Destination(Destination.UNNAMED, 52.5, -1.5))
        search.remember(Destination("Tesco", 52.4, -1.4))
        server.enqueue(okhttp3.mockwebserver.MockResponse().setBody(address))
        assertEquals(setOf("1 Made Up Road" to "1 Made Up Road, Anytown", "Tesco" to null), search.recents().map { it.name to it.address }.toSet())
        search.recents()
        assertEquals(1, server.requestCount)
        SettingsStore(app).setMapbox("", null)
    }

    @Test fun aPlaceIsInRecentsOnce() = runBlocking {
        listOf("Tesco" to 52.5, "Mum" to 52.5, "Tesco" to 52.50001, "Tesco" to 52.6).forEach { (n, lat) -> search.remember(Destination(n, lat, -1.5)); Thread.sleep(2) }
        val want = listOf("Tesco" to 52.6, "Tesco" to 52.50001, "Mum" to 52.5)
        assertEquals(want, search.recents().map { it.name to it.lat })
        assertEquals("gone for good, so deleting one doesn't bring an older one up", want.size, db.places().list(50).size)
    }

    @Test fun aHitWithAPositionNeedsNoFetch() = runBlocking {
        val d = search.resolve(SearchHit("x", "Here", "1 Made Up Road, Anytown", null, 52.5, -1.5))!!
        assertEquals("the recent keeps it", "1 Made Up Road, Anytown", d.address)
        assertEquals(52.5 to -1.5, d.lat to d.lon)
        assertNull("one that can't be fetched", search.resolve(SearchHit(null, "Gone", null, null)))
        assertEquals(0, server.requestCount)
    }
}
