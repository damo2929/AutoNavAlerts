// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0
package io.autonav.alerts.settings

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.autonav.alerts.data.AppDatabase
import io.autonav.alerts.data.IconRepository
import io.autonav.alerts.data.PoiRepository
import io.autonav.alerts.data.PoiSourceType
import io.autonav.alerts.testing.DataFixtures
import io.autonav.alerts.testing.FakeAndroidKeyStore
import kotlinx.coroutines.runBlocking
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
 * The PocketGPSWorld login in the settings backup (DESIGN.md §13.4 "PGW login"; the Settings tab says it is
 * included): written in plain text when saved, left out when not, and put back by a restore. The login is
 * invented (hard rule 6), stored through the real `SettingsStore` with a software Keystore. Test thread.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class)
class SettingsBackupLoginTest {
    private lateinit var db: AppDatabase
    private lateinit var settings: SettingsStore
    private lateinit var backup: SettingsBackup

    @Before fun setUp() = runBlocking<Unit> {
        FakeAndroidKeyStore.install()
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = DataFixtures.memoryDb(context)
        settings = SettingsStore(context)
        settings.setPgwCredentials(null, null)
        val icons = IconRepository(context)
        backup = SettingsBackup(settings, PoiRepository(context, db, icons), icons)
    }

    @After fun tearDown() = db.close()

    @Test fun theLoginIsInTheFileAndARestoreBringsItBack() = runBlocking<Unit> {
        settings.setPgwCredentials("driver", "secret")
        val text = backup.toJson()
        val secrets = JSONObject(text).getJSONObject("secrets")
        assertEquals("driver", secrets.getString("pgwUsername"))
        assertEquals("secret", secrets.getString("pgwPassword"))
        assertEquals("driver", backup.preview(text).pgwUser)

        settings.setPgwCredentials(null, null)
        assertNull(settings.pgwCredentials())
        assertTrue(backup.restore(text).pgwLogin)
        assertEquals("driver" to "secret", settings.pgwCredentials())
    }

    /** A backup from before the bridges said "PGW" (DESIGN.md §6.5) still finds them; no other set is found that way. */
    @Test fun anOlderBackupFindsTheRenamedBridges() = runBlocking<Unit> {
        fun set(name: String, source: PoiSourceType) = PoiRepository.defaultSet(name, source, name, true, 0L)
        val bridge = db.poiSets().insert(set("PGW Bridge - 10ft", PoiSourceType.PGW_BRIDGE))
        val other = db.poiSets().insert(set("PGW Bridge - 11ft", PoiSourceType.FILE))
        val old = JSONObject(backup.toJson())
        for (i in 0 until 2) old.getJSONArray("poiSets").getJSONObject(i).let { it.put("name", it.getString("name").removePrefix("PGW ")).put("enabled", false) }
        val r = backup.restore(old.toString())
        assertEquals(1 to 1, r.sets to r.setsNotFound)
        assertFalse(db.poiSets().get(bridge)!!.enabled)
        assertTrue(db.poiSets().get(other)!!.enabled)
    }

    @Test fun withNoLoginSavedTheFileHasNoneAndARestoreKeepsThePhonesOwn() = runBlocking<Unit> {
        val text = backup.toJson()
        val secrets = JSONObject(text).getJSONObject("secrets")
        assertFalse(secrets.has("pgwUsername") || secrets.has("pgwPassword"))
        settings.setPgwCredentials("other", "login")
        assertFalse(backup.restore(text).pgwLogin)
        assertEquals("other" to "login", settings.pgwCredentials())
    }
}
