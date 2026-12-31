// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.diag

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import io.autonav.alerts.core.diag.DriveLog
import io.autonav.alerts.settings.AppSettings
import io.autonav.alerts.settings.SettingsStore
import io.autonav.alerts.testing.setPrivate
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/** The drive recorder's file (DESIGN.md §15.5): only with a session, its own switch and Diagnostics all on; three kept; a cap. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class DriveRecorderTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val log = EventLog(app)
    private val store = SettingsStore(app)
    init { set { AppSettings() } }
    private val rec = DriveRecorder(app, log, store)
    private val row = DriveLog.RecordedFix(tMs = 1, kind = DriveLog.KIND_FIX, src = DriveLog.SRC_PHONE, used = true, lat = 53.0, lon = -1.5)

    @After fun end() = rec.stop()

    private fun set(change: (AppSettings) -> AppSettings) = runBlocking { store.update(change); Unit }
    private fun await(what: String, done: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (true) { shadowOf(Looper.getMainLooper()).idle(); shadowOf(log.handler.looper).idle(); if (done()) return; check(System.currentTimeMillis() < end) { what }; Thread.sleep(5) }
    }

    @Test fun itRecordsWhileASessionIsUpAndTheSwitchIsOn() {
        rec.record(row)
        assertNull("nothing yet", rec.latest())
        set { it.copy(driveRecordingOn = true) }
        rec.start("car")
        await("recording") { rec.isRecording }
        repeat(3) { rec.record(row.copy(tMs = it.toLong())) }
        rec.flush()
        val lines = rec.latest()!!.readLines()
        assertEquals(DriveLog.HEADER, lines.first())
        assertEquals(4, lines.size)
        rec.stop()
        assertFalse(rec.isRecording)
        rec.record(row)
        assertEquals("nothing after the end", 4, rec.latest()!!.readLines().size)
    }

    @Test fun diagnosticsOffStopsItWhateverItsOwnSwitchSays() {
        set { it.copy(driveRecordingOn = true) }
        rec.start("car")
        await("recording") { rec.isRecording }
        set { it.copy(diagnosticsOn = false) }
        await("stopped") { !rec.isRecording }
        set { it.copy(diagnosticsOn = true) }
        await("and again") { rec.isRecording }
        assertEquals("a new file, not the same one", 2, rec.files().size)
    }

    @Test fun onlyTheNewestThreeAreKept() {
        val dir = File(app.filesDir, "diag").apply { mkdirs() }
        for (d in 1..4) File(dir, "drive-2026010$d-1200.csv").writeText("old")
        File(dir, "debug-nav.log").writeText("not ours to delete")
        set { it.copy(driveRecordingOn = true) }
        rec.start("car")
        await("recording") { rec.isRecording }
        assertEquals(3, rec.files().size)
        assertEquals(listOf("drive-20260104-1200.csv", "drive-20260103-1200.csv"), rec.files().drop(1).map { it.name })
        assertTrue(File(dir, "debug-nav.log").exists())
    }

    @Test fun itStopsAtTheCap() {
        set { it.copy(driveRecordingOn = true) }
        rec.start("car")
        await("recording") { rec.isRecording }
        rec.setPrivate("bytes", DriveRecorder.MAX_BYTES)
        rec.record(row)
        assertFalse(rec.isRecording)
        log.flush("test")
        assertTrue(log.tail(EventLog.Channel.NAV, 50).any { "50 MB cap" in it })
    }
}
