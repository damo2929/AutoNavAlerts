// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.diag

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** The Diagnostics switch (DESIGN.md §15.5; owner, 2026-12-30). */
@RunWith(RobolectricTestRunner::class)
class EventLogSwitchTest {
    private val log = EventLog(ApplicationProvider.getApplicationContext()).apply { hold() }
    private val ch = EventLog.Channel.ALERT
    private fun text(): String { log.flush("test", wait = false); shadowOf(log.handler.looper).idle(); return log.files(ch).joinToString("") { it.readText() } }

    @Test fun offWritesNothingAndOnWritesAgain() {
        log.record(ch, "App", "start")
        assertEquals("nothing before the setting is read", "", text())
        log.follow(true)
        assertTrue(text().contains("App start"))
        log.follow(false)
        val before = text()
        log.record(ch, "Alerts", "hidden")
        log.onChange("k", 1, ch, "Alerts") { "changed" }
        assertEquals(before, text())
        log.follow(true)
        log.onChange("k", 1, ch, "Alerts") { "changed" }
        val after = text()
        assertFalse(after.contains("hidden"))
        assertTrue("a value first seen while off is told once on", after.contains("changed"))
    }

    @Test fun startedOffNothingIsWritten() {
        log.record(ch, "App", "start")
        log.follow(false)
        assertEquals("", text())
    }
}
