// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0
// Joint co-developed by Damien Dye and AI assistants (Claude, Qwen3.5 4B)

package io.autonav.alerts.car

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import io.autonav.alerts.alerts.ActiveAlert
import io.autonav.alerts.alerts.NavTts
import io.autonav.alerts.core.alerts.AlertCardQueue
import io.autonav.alerts.core.alerts.SpeechScheduler.Outcome

/**
 * Shows the alert cards one after another, the most important first, in step with the voice
 * (DESIGN.md §12.1; owner, 2026-12-24). The policy is the core [AlertCardQueue]; this drives it from
 * new alerts, [NavTts]'s callbacks, taps and one timer, and calls [show] when a card's turn comes.
 *
 * Lifecycle: made by `NavSession` on create and [close]d on destroy. Threads (§2): [offer] may be
 * called from the alert thread; everything else, the queue and [show] run on the main thread.
 *
 * Hard rule it upholds: no shake (rule 3): [show] is called only when the card changes, and the timer
 * fires once per card, never on an interval.
 */
class AlertCards(private val tts: NavTts, private val show: (alert: ActiveAlert, durationMs: Long) -> Unit) : NavTts.CardListener {
    private val main = Handler(Looper.getMainLooper())
    private val queue = AlertCardQueue()
    /** The alerts behind the cards the queue still holds, by card id. */
    private val alerts = HashMap<Long, ActiveAlert>()
    private var closed = false
    private val tick = Runnable { run { queue.tick(now()) } }

    init {
        tts.cardListener = this
    }

    /** A new alert: shown now, or when its turn comes. [speak] is false when it is muted. */
    fun offer(alert: ActiveAlert, speak: Boolean) {
        main.post {
            if (closed) return@post
            alerts[alert.cardId] = alert
            run { queue.offer(AlertCardQueue.Card(alert.cardId, alert.poiId, alert.kind, speak, alert.distanceM), now()) }
        }
    }

    override fun onSpeechStart(cardId: Long) = run { queue.onSpeechStart(cardId, now()) }

    override fun onSpeechEnd(cardId: Long, outcome: Outcome) = run { queue.onSpeechEnd(cardId, outcome); null }

    /** The driver dismissed card [cardId]; ignored if another has taken its place meanwhile. */
    fun onDismissed(cardId: Long) = run { if (queue.showing?.id == cardId) queue.onTapped(now()) else null }

    /** The session ends: nothing more is shown. */
    fun close() {
        closed = true
        main.removeCallbacks(tick)
        // A new session may already have taken over.
        if (tts.cardListener === this) tts.cardListener = null
        queue.clear()
        alerts.clear()
    }

    /** One queue step: shows the card it returns, if any, and sets the timer for the next change. */
    private fun run(step: () -> AlertCardQueue.Show?) {
        if (closed) return
        step()?.let { s -> alerts[s.card.id]?.let { show(it, s.durationMs) } }
        alerts.keys.retainAll((queue.waiting + listOfNotNull(queue.showing)).mapTo(HashSet()) { it.id })
        main.removeCallbacks(tick)
        queue.nextWakeMs?.let { main.postDelayed(tick, (it - now()).coerceAtLeast(0)) }
    }

    private fun now() = SystemClock.elapsedRealtime()
}
