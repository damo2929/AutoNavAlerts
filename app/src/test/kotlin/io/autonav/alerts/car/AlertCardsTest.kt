// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.car

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.autonav.alerts.alerts.ActiveAlert
import io.autonav.alerts.alerts.NavTts
import io.autonav.alerts.core.alerts.AlertKind
import io.autonav.alerts.core.alerts.SpeechScheduler.Outcome
import io.autonav.alerts.diag.EventLog
import io.autonav.alerts.testing.installSpeechEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** The card queue's driver (DESIGN.md §12.1): the timer, the speech callbacks, taps and the session's end. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class)
class AlertCardsTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val looper = shadowOf(Looper.getMainLooper())
    private val tts = NavTts(app, EventLog(app)).also { installSpeechEngine(app) }
    private val shown = ArrayList<String>()
    private val cards = AlertCards(tts) { a, ms -> shown += "${a.display} $ms" }

    private fun offer(id: Long, kind: AlertKind, speak: Boolean = true) {
        cards.offer(ActiveAlert(id, kind, "$kind $id", "", "x", 0.0, null, 1, 0L, cardId = id), speak)
        looper.idle()
    }

    private fun advance(ms: Long) = looper.idleFor(Duration.ofMillis(ms))

    @Test fun theNextCardShowsAsItsWordsStart() {
        offer(1, AlertKind.PASSING)
        offer(2, AlertKind.FIRST)
        advance(2_000)
        assertEquals("nothing is shown twice", listOf("PASSING 1 7000"), shown)
        tts.cardListener!!.onSpeechEnd(1, Outcome.SPOKEN)
        tts.cardListener!!.onSpeechStart(2)
        assertEquals(listOf("PASSING 1 7000", "FIRST 2 8000"), shown)
        advance(20_000)
        assertEquals(2, shown.size)
    }

    @Test fun theTimerShowsTheNextWhenTheVoiceNeverAnswers() {
        offer(1, AlertKind.PASSING)
        offer(2, AlertKind.FIRST)
        advance(6_900)
        assertEquals(1, shown.size)
        advance(200)
        assertEquals("FIRST 2 8000", shown.last())
    }

    @Test fun aTapShowsTheNextAndALateTapOnTheOldCardDoesNothing() {
        offer(1, AlertKind.PASSING)
        offer(2, AlertKind.FIRST)
        offer(3, AlertKind.SECOND)
        cards.onDismissed(1)
        assertEquals("SECOND 3 8000", shown.last())
        cards.onDismissed(1)
        assertEquals(2, shown.size)
    }

    @Test fun aCardWhoseWordsWereDroppedIsSkipped() {
        offer(1, AlertKind.PASSING)
        offer(2, AlertKind.FIRST)
        tts.cardListener!!.onSpeechEnd(2, Outcome.STALE)
        advance(20_000)
        assertEquals(1, shown.size)
    }

    @Test fun closeShowsNothingMoreAndLeavesANewSessionsListenerAlone() {
        offer(1, AlertKind.PASSING)
        offer(2, AlertKind.FIRST)
        cards.close()
        assertNull(tts.cardListener)
        advance(20_000)
        assertEquals(1, shown.size)
        val next = AlertCards(tts) { _, _ -> }
        cards.close()
        assertSame(next, tts.cardListener)
    }
}
