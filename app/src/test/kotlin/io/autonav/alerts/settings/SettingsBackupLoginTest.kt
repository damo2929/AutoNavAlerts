// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0
// Joint co-developed by Damien Dye and AI assistants (Claude, Qwen3.5 4B)
package io.autonav.alerts.settings

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.autonav.alerts.data.AppDatabase
import io.autonav.alerts.data.IconRepository
import io.autonav.alerts.data.PoiRepository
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
 * The PocketGPSWorld login in the settings backup (DESIGN.md §13.4 "PGW login"; the Cameras tab says it is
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

    @Test fun withNoLoginSavedTheFileHasNoneAndARestoreKeepsThePhonesOwn() = runBlocking<Unit> {
        val text = backup.toJson()
        val secrets = JSONObject(text).getJSONObject("secrets")
        assertFalse(secrets.has("pgwUsername") || secrets.has("pgwPassword"))
        settings.setPgwCredentials("other", "login")
        assertFalse(backup.restore(text).pgwLogin)
        assertEquals("other" to "login", settings.pgwCredentials())
    }
}
