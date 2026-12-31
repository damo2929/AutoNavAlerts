// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.core.alerts

/**
 * One warning per charging zone per approach (DESIGN.md §6.6): each stage once, and none again until the car has been away
 * from the zone for [AWAY_MS], so parking just outside or going round it doesn't repeat it. Only charging zones are asked
 * about here: a camera's or a bridge's events are never held back (§11 step 7), and the engine itself is unchanged.
 *
 * Pure, no threads of its own: `AlertCoordinator` calls it from its one fix collector. Times are the fixes' own
 * clock ([Fix.timeMs]).
 */
class ZoneWarnings {
    /** The stages said of a zone, and when the car was last near it. */
    private class Told(var nearMs: Long) { val said = HashSet<AlertKind>() }

    private val told = HashMap<Long, Told>()

    /** The zones (set ids) already warned of: the ones [onFix] needs to know the car's nearness to. */
    val warned: Set<Long> get() = told.keys

    /** One fix at [nowMs], with the zones of [warned] the car is in or within [NEAR_M] of; one left long enough is forgotten. */
    fun onFix(nowMs: Long, near: Set<Long>) {
        told.entries.removeAll { (id, t) ->
            if (id in near) { t.nearMs = nowMs; false } else nowMs - t.nearMs >= AWAY_MS
        }
    }

    /** Whether zone [setId]'s event [kind] is told; one that is, is remembered. */
    fun tells(setId: Long, kind: AlertKind, nowMs: Long): Boolean {
        val said = told.getOrPut(setId) { Told(nowMs) }.said
        return AlertKind.PASSING !in said && said.add(kind)
    }

    companion object {
        const val NEAR_M = 3_000.0
        const val AWAY_MS = 10 * 60_000L
    }
}
