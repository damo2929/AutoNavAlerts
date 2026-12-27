// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0
// Joint co-developed by Damien Dye and AI assistants (Claude, Qwen3.5 4B)

package io.autonav.alerts.core.alerts

import io.autonav.alerts.core.alerts.AlertCardQueue.Card
import io.autonav.alerts.core.alerts.AlertCardQueue.Show
import io.autonav.alerts.core.alerts.SpeechScheduler.Outcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** One alert card at a time, most important first, in step with the voice (DESIGN.md §12.1; owner, 2026-12-24). */
class AlertCardQueueTest {
    private var nextId = 1L
    private val q = AlertCardQueue()

    private fun card(kind: AlertKind, poi: Long = 1, speak: Boolean = true, distanceM: Double = 0.0) = Card(nextId++, poi, kind, speak, distanceM)

    @Test
    fun theFirstCardShowsAtOnceForItsTime() {
        val a = card(AlertKind.FIRST)
        assertEquals(Show(a, 8_000), q.offer(a, 0))
        assertEquals(8_000L, q.nextWakeMs)
        assertNull("not yet", q.tick(7_999))
        assertEquals(a, q.showing)
        assertNull(q.tick(8_000))
        assertNull(q.showing)
        assertNull(q.nextWakeMs)
        val p = card(AlertKind.PASSING)
        assertEquals(Show(p, 7_000), q.offer(p, 9_000))
    }

    @Test
    fun aLesserAlertNeverCoversThePassingOneAndShowsAsItsWordsStart() {
        val p = card(AlertKind.PASSING, poi = 1); val f = card(AlertKind.FIRST, poi = 2)
        q.offer(p, 0)
        assertNull(q.offer(f, 0))
        assertEquals(p, q.showing)
        assertNull("its own words", q.onSpeechStart(p.id, 50))
        q.onSpeechEnd(p.id, Outcome.SPOKEN)
        assertEquals(Show(f, 8_000), q.onSpeechStart(f.id, 2_400))
        assertNull("the passing card was said: it doesn't come back", q.tick(10_400))
    }

    @Test
    fun passingTakesTheScreenAndTheOtherReturnsWithItsRepeat() {
        val f = card(AlertKind.FIRST, poi = 2); val p = card(AlertKind.PASSING, poi = 1)
        q.offer(f, 0)
        q.onSpeechStart(f.id, 10)
        assertEquals(Show(p, 7_000), q.offer(p, 1_000))
        assertEquals(listOf(f), q.waiting)
        q.onSpeechEnd(p.id, Outcome.SPOKEN)
        assertEquals(Show(f, 8_000), q.onSpeechStart(f.id, 3_400))
    }

    @Test
    fun aDisplacedCardAlreadySaidDoesNotComeBack() {
        val f = card(AlertKind.FIRST, poi = 2)
        q.offer(f, 0)
        q.onSpeechEnd(f.id, Outcome.SPOKEN)
        q.offer(card(AlertKind.PASSING, poi = 1), 3_000)
        assertEquals(emptyList<Card>(), q.waiting)
    }

    @Test
    fun aLaterStageUpdatesInPlaceAndRestartsTheTime() {
        q.offer(card(AlertKind.FIRST), 0)
        val s = card(AlertKind.SECOND)
        assertEquals(Show(s, 8_000), q.offer(s, 6_000))
        assertEquals(14_000L, q.nextWakeMs)
        val p = card(AlertKind.PASSING)
        assertEquals(Show(p, 7_000), q.offer(p, 9_000))
        assertEquals(emptyList<Card>(), q.waiting)
    }

    @Test
    fun aLaterStageReplacesAWaitingEarlierOne() {
        q.offer(card(AlertKind.PASSING, poi = 1), 0)
        q.offer(card(AlertKind.FIRST, poi = 2), 0)
        val s = card(AlertKind.SECOND, poi = 2)
        q.offer(s, 500)
        assertEquals(listOf(s), q.waiting)
    }

    @Test
    fun aZoneMessageForTheSameCameraWaitsBehindItsPassing() {
        val p = card(AlertKind.PASSING); val z = card(AlertKind.ZONE_EXIT)
        q.offer(p, 0)
        assertNull(q.offer(z, 0))
        assertEquals(p, q.showing)
        assertEquals(Show(z, 8_000), q.onSpeechStart(z.id, 2_000))
    }

    @Test
    fun twoPassingsTakeTurns() {
        val a = card(AlertKind.PASSING, poi = 1); val b = card(AlertKind.PASSING, poi = 2)
        q.offer(a, 0)
        assertNull(q.offer(b, 100))
        assertEquals(Show(b, 7_000), q.onSpeechStart(b.id, 2_400))
    }

    @Test
    fun whenTimeRunsOutTheMostImportantShowsEvenIfTheVoiceNeverAnswers() {
        val far = card(AlertKind.FIRST, poi = 2, distanceM = 400.0); val near = card(AlertKind.FIRST, poi = 3, distanceM = 200.0)
        val z = card(AlertKind.ZONE_ENTER, poi = 4)
        q.offer(card(AlertKind.PASSING, poi = 1), 0)
        for (c in listOf(far, near, z)) q.offer(c, 0)
        assertEquals(listOf(z, near, far), q.waiting)
        assertEquals(z, q.tick(7_000)?.card)
        assertEquals(near, q.tick(15_000)?.card)
        assertEquals(far, q.tick(23_000)?.card)
        assertNull(q.tick(31_000))
        assertNull(q.showing)
    }

    @Test
    fun aTapShowsTheNext() {
        val f = card(AlertKind.FIRST, poi = 2); val p = card(AlertKind.PASSING, poi = 1)
        q.offer(p, 0); q.offer(f, 0)
        assertEquals(f, q.onTapped(1_000)?.card)
        assertNull(q.onTapped(1_500))
        assertNull(q.showing)
        assertNull("a tapped card's words don't bring it back", q.onSpeechStart(f.id, 2_000))
    }

    @Test
    fun onlyAStaleOrReplacedCardIsSkipped() {
        for ((outcome, kept) in listOf(
            Outcome.STALE to false, Outcome.REPLACED to false, Outcome.TTS_ERROR to true,
            Outcome.TIMED_OUT to true, Outcome.INTERRUPTED to true, Outcome.MUTED to true,
        )) {
            val q = AlertCardQueue()
            val f = card(AlertKind.FIRST, poi = 2)
            q.offer(card(AlertKind.PASSING, poi = 1), 0); q.offer(f, 0)
            q.onSpeechEnd(f.id, outcome)
            assertEquals("$outcome", if (kept) f else null, q.tick(7_000)?.card)
        }
    }

    @Test
    fun mutedCardsTakeShortTurnsButThePassingKeepsItsTime() {
        val p = card(AlertKind.PASSING, poi = 1, speak = false)
        val z = card(AlertKind.ZONE_ENTER, poi = 2, speak = false); val f = card(AlertKind.FIRST, poi = 3, speak = false)
        q.offer(p, 0); q.offer(z, 0); q.offer(f, 0)
        assertEquals(7_000L, q.nextWakeMs)
        assertEquals("3 s while another waits", Show(z, 3_000), q.tick(7_000))
        assertEquals("the last has its normal time", Show(f, 8_000), q.tick(10_000))
        // One arriving behind it shortens it, and at once if it has had its turn.
        val g = card(AlertKind.FIRST, poi = 4, speak = false)
        q.offer(g, 14_000)
        assertEquals(g, q.tick(14_000)?.card)
    }

    @Test
    fun aMutedPassingIsNotCutShortByAnotherSetsVoice() {
        val p = card(AlertKind.PASSING, poi = 1, speak = false); val f = card(AlertKind.FIRST, poi = 2)
        q.offer(p, 0); q.offer(f, 0)
        assertNull(q.onSpeechStart(f.id, 100))
        assertEquals(p, q.showing)
        q.onSpeechEnd(f.id, Outcome.SPOKEN)
        assertEquals("said while it waited, but not yet seen", f, q.tick(7_000)?.card)
    }

    @Test
    fun pressingMuteShortensTheCardShowing() {
        val a = card(AlertKind.SECOND, poi = 1); val b = card(AlertKind.FIRST, poi = 2)
        q.offer(a, 0); q.offer(b, 0)
        assertEquals(8_000L, q.nextWakeMs)
        q.onSpeechEnd(a.id, Outcome.MUTED); q.onSpeechEnd(b.id, Outcome.MUTED)
        assertEquals(3_000L, q.nextWakeMs)
        assertEquals(b, q.tick(3_000)?.card)
    }

    @Test
    fun clearForgetsEverything() {
        q.offer(card(AlertKind.PASSING, poi = 1), 0); q.offer(card(AlertKind.FIRST, poi = 2), 0)
        q.clear()
        assertNull(q.showing)
        assertNull(q.nextWakeMs)
        assertNull(q.tick(9_000))
    }
}
