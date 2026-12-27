// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0
// Joint co-developed by Damien Dye and AI assistants (Claude, Qwen3.5 4B)

package io.autonav.alerts.core.alerts

import kotlin.math.min

/**
 * Which alert card is on the car screen and which wait (DESIGN.md §12.1; owner, 2026-12-24: two
 * alerts at once play "one after another most important 1st", and the cards follow the voice).
 * Pure, with the clock passed in; the app's `AlertCards` drives it and does the drawing.
 *
 * Policy: with nothing showing a card shows at once; otherwise it waits until its own words start
 * ([onSpeechStart]) or the card showing ends, by time ([tick]) or a tap ([onTapped]), when the most
 * important waiting one shows. A PASSING takes the screen at once from anything but another PASSING.
 * A later stage of the POI showing updates it in place. A card displaced before its words were said
 * goes back to waiting. A waiting card is skipped only when its speech was dropped as stale or
 * replaced. Muted cards have no words to follow, so they take [Config.mutedTurnMs] each while others
 * wait; a muted PASSING always keeps its full time.
 *
 * No Android and no threads: every call takes `nowMs` from the caller, on one thread, and returns
 * the card to put on the screen, or null to leave the screen as it is (rule 3: nothing is redrawn
 * unless the card changes). A card whose time ends with none waiting needs no call: it was shown
 * with its duration and hides itself. The caller calls [tick] at [nextWakeMs].
 */
class AlertCardQueue(val config: Config = Config()) {
    data class Config(
        /** A card's time (§12.1): 8 s, or 5 s for the passing alert. */
        val cardMs: Long = CARD_MS,
        val passingMs: Long = PASSING_MS,
        /** A muted card's turn while others wait. */
        val mutedTurnMs: Long = 3_000,
    )

    /** One alert's card. [id] is its own (the utterance carries it too); [speak] false when muted; [distanceM] when it fired. */
    data class Card(val id: Long, val poiId: Long, val kind: AlertKind, val speak: Boolean, val distanceM: Double = 0.0)

    /** Put [card] on the screen for [durationMs], replacing what is there. */
    data class Show(val card: Card, val durationMs: Long)

    /** A card and whether its words are still to come. */
    private class Entry(val card: Card, var muted: Boolean, var saidOrDropped: Boolean = false)

    private val queue = ArrayList<Entry>()
    private var current: Entry? = null
    private var shownMs = 0L
    private var endMs = 0L

    /** The card on the screen, or null. */
    val showing: Card? get() = current?.card
    /** The cards waiting, in the order they would show. */
    val waiting: List<Card> get() = queue.sortedWith(ORDER).map { it.card }
    /** When to call [tick], or null with nothing showing. */
    val nextWakeMs: Long? get() = if (current == null) null else endMs

    /** A new alert. */
    fun offer(card: Card, nowMs: Long): Show? {
        val e = Entry(card, muted = !card.speak)
        // The newest stage of a POI says it all, as in the speech queue.
        if (card.kind.isStage) queue.removeAll { it.card.poiId == card.poiId && it.card.kind.isStage && it.card.kind <= card.kind }
        val now = current ?: return show(e, nowMs)
        val laterStage = now.card.poiId == card.poiId && now.card.kind.isStage && card.kind.isStage && card.kind >= now.card.kind
        if (laterStage) return show(e, nowMs)
        if (card.kind == AlertKind.PASSING && now.card.kind != AlertKind.PASSING) return displaceWith(e, nowMs)
        queue += e
        shortenMutedTurn()
        return null
    }

    /** The words of card [id] started: its turn, unless a muted passing card still has time to run. */
    fun onSpeechStart(id: Long, nowMs: Long): Show? {
        val e = queue.find { it.card.id == id } ?: return null
        val now = current
        if (now != null && now.muted && now.card.kind == AlertKind.PASSING && nowMs < endMs) return null
        queue.remove(e)
        return displaceWith(e, nowMs)
    }

    /**
     * The words of card [id] ended as [outcome]. A waiting card goes when they were dropped as stale
     * or replaced; after anything else (said, muted, an engine error) it still gets its turn.
     */
    fun onSpeechEnd(id: Long, outcome: SpeechScheduler.Outcome) {
        val e = current?.takeIf { it.card.id == id } ?: queue.find { it.card.id == id } ?: return
        when (outcome) {
            SpeechScheduler.Outcome.MUTED -> { e.muted = true; shortenMutedTurn() }
            SpeechScheduler.Outcome.STALE, SpeechScheduler.Outcome.REPLACED -> { e.saidOrDropped = true; queue.remove(e) }
            else -> e.saidOrDropped = true
        }
    }

    /** The card showing was tapped away: the next one shows. */
    fun onTapped(nowMs: Long): Show? = next(nowMs)

    /** The card showing has had its time: the next one shows. Early calls do nothing. */
    fun tick(nowMs: Long): Show? = if (current == null || nowMs < endMs) null else next(nowMs)

    /** The car screen has gone: forget everything. */
    fun clear() {
        queue.clear()
        current = null
    }

    private fun next(nowMs: Long): Show? {
        current = null
        val e = queue.minWithOrNull(ORDER) ?: return null
        queue.remove(e)
        return show(e, nowMs)
    }

    /** Shows [e]; the card it takes the screen from waits again unless it has been said, seen or superseded. */
    private fun displaceWith(e: Entry, nowMs: Long): Show {
        current?.let { old ->
            val superseded = old.card.poiId == e.card.poiId && old.card.kind.isStage && e.card.kind.isStage
            val seen = old.muted && nowMs - shownMs >= config.mutedTurnMs
            if (!superseded && !seen && !old.saidOrDropped) queue += old
        }
        return show(e, nowMs)
    }

    private fun show(e: Entry, nowMs: Long): Show {
        current = e
        shownMs = nowMs
        endMs = nowMs + if (e.card.kind == AlertKind.PASSING) config.passingMs else config.cardMs
        shortenMutedTurn()
        return Show(e.card, endMs - nowMs)
    }

    private fun shortenMutedTurn() {
        val e = current ?: return
        if (e.muted && e.card.kind != AlertKind.PASSING && queue.isNotEmpty()) endMs = min(endMs, shownMs + config.mutedTurnMs)
    }

    companion object {
        const val CARD_MS = 8_000L
        const val PASSING_MS = 7_000L

        /** How long a card for [kind] stays (§12.1). */
        fun durationMs(kind: AlertKind): Long = if (kind == AlertKind.PASSING) PASSING_MS else CARD_MS

        /** Most important first, then the nearer, then the older: the speech queue's order. */
        private val ORDER = compareByDescending<Entry> { it.card.kind.priority }.thenBy { it.card.distanceM }.thenBy { it.card.id }
    }
}
