// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0
package io.autonav.alerts.settings

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.autonav.alerts.data.IconRepository
import io.autonav.alerts.data.PoiRepository
import io.autonav.alerts.testing.DataFixtures
import io.autonav.alerts.testing.FakeAndroidKeyStore
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Logging in with the user's own Mapbox token (DESIGN.md §19.7a) against a made-up Mapbox on MockWebServer: only a
 * public token Mapbox calls valid is saved, a secret one never leaves the phone, and a refusal keeps the
 * token already there. The tokens are invented; storage is the real `SettingsStore` with a software Keystore.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class)
class MapboxAccountTest {
    private val server = MockWebServer()
    private lateinit var context: Context
    private lateinit var settings: SettingsStore
    private lateinit var account: MapboxAccount

    @Before fun setUp() = runBlocking<Unit> {
        FakeAndroidKeyStore.install()
        context = ApplicationProvider.getApplicationContext()
        settings = SettingsStore(context)
        settings.setMapbox(null, null)
        server.start()
        account = MapboxAccount(settings, server.url("/").toString().trimEnd('/'))
    }

    @After fun tearDown() = server.shutdown()

    private fun reply(code: String, usage: String = "pk", user: String = "driver") =
        server.enqueue(MockResponse().setBody("""{"code":"$code","token":{"usage":"$usage","user":"$user"}}"""))

    private fun refused(r: MapboxAccount.Result) = (r as MapboxAccount.Result.Refused).reason

    @Test fun aValidPublicTokenIsSavedWithTheAccountThatPays() = runBlocking<Unit> {
        reply("TokenValid")
        assertEquals(MapboxAccount.Result.LoggedIn("driver"), account.logIn("  pk.made+up/one \n"))
        assertEquals("pk.made+up/one", settings.mapboxToken())
        assertEquals("driver", settings.mapboxAccount())
        // Trimmed, and escaped so a + isn't read as a space.
        assertEquals("pk.made+up/one", server.takeRequest().requestUrl!!.queryParameter("access_token"))
    }

    @Test fun aSecretTokenIsNeverSentOrSaved() = runBlocking<Unit> {
        assertTrue(refused(account.logIn("sk.made.up")).startsWith("That's a secret token"))
        assertEquals(0, server.requestCount)
        assertNull(settings.mapboxToken())
    }

    @Test fun anythingElseIsRefusedWithoutAskingMapbox() = runBlocking<Unit> {
        for (t in listOf("", "   ", "tk.temporary", "AIzaSomeGoogleKey", "pk.two words", "https://mapbox.com")) refused(account.logIn(t))
        assertEquals(0, server.requestCount)
    }

    @Test fun aRefusalByMapboxKeepsTheTokenAlreadyThere() = runBlocking<Unit> {
        settings.setMapbox("pk.old", "driver")
        for (code in listOf("TokenMalformed", "TokenInvalid", "TokenExpired", "TokenRevoked", "SomethingNew")) {
            reply(code)
            refused(account.logIn("pk.new"))
        }
        // Valid, but not a public token: Mapbox's word is taken over the prefix.
        reply("TokenValid", usage = "sk")
        refused(account.logIn("pk.new"))
        assertEquals("pk.old", settings.mapboxToken())
        assertEquals("driver", settings.mapboxAccount())
    }

    @Test fun noConnectionOrASignInPageSavesNothing() = runBlocking<Unit> {
        server.enqueue(MockResponse().setBody("<html>Welcome to the hotel Wi-Fi</html>"))
        assertEquals(MapboxAccount.OFFLINE, refused(account.logIn("pk.new")))
        server.shutdown()
        assertEquals(MapboxAccount.OFFLINE, refused(account.logIn("pk.new")))
        assertNull(settings.mapboxToken())
    }

    @Test fun logOutRemovesBoth() = runBlocking<Unit> {
        settings.setMapbox("pk.old", "driver")
        account.logOut()
        assertNull(settings.mapboxToken())
        assertNull(settings.mapboxAccount())
    }

    @Test fun theBackupCarriesThePublicTokenOnly() = runBlocking<Unit> {
        val db = DataFixtures.memoryDb(context)
        val icons = IconRepository(context)
        val backup = SettingsBackup(settings, PoiRepository(context, db, icons), icons)
        assertFalse(JSONObject(backup.toJson()).getJSONObject("secrets").has("mapboxToken"))

        settings.setMapbox("pk.old", "driver")
        val text = backup.toJson()
        assertTrue(backup.preview(text).hasMapbox)
        settings.setMapbox(null, null)
        assertTrue(backup.restore(text).mapbox)
        assertEquals("pk.old", settings.mapboxToken())

        // A secret token edited into the file isn't taken, and the one here stays.
        assertFalse(backup.restore(text.replace("pk.old", "sk.old")).mapbox)
        assertEquals("pk.old", settings.mapboxToken())
        db.close()
    }
}
