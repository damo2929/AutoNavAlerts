// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.core.alerts

/**
 * One warning per charging zone per approach (DESIGN.md §6.6). A zone's file marks many roads into it, so the first
 * point to alert speaks for the zone, each of its stages once, and the others stay quiet until the car has been
 * away from all of them for [AWAY_MS]. Only charging zones are asked about here: a camera's or a bridge's events are
 * never held back (§11 step 7), and the engine itself is unchanged.
 *
 * Pure, no threads of its own: `AlertCoordinator` calls it from its one fix collector. Times are the fixes' own
 * clock ([Fix.timeMs]).
 */
class ZoneWarnings {
    /** The point speaking for a zone, the stages it has said, and when the car was last near any of the zone's points. */
    private class Told(val poiId: Long, var nearMs: Long) { val said = HashSet<AlertKind>() }

    private val told = HashMap<Long, Told>()

    /** The zones (set ids) already warned of: the ones [onFix] needs to know the car's nearness to. */
    val warned: Set<Long> get() = told.keys

    /** One fix at [nowMs], with the zones of [warned] that have a point within [NEAR_M]; one left long enough is forgotten. */
    fun onFix(nowMs: Long, near: Set<Long>) {
        told.entries.removeAll { (id, t) ->
            if (id in near) { t.nearMs = nowMs; false } else nowMs - t.nearMs >= AWAY_MS
        }
    }

    /** Whether zone [setId]'s event [kind] from its point [poiId] is told; one that is, is remembered. */
    fun tells(setId: Long, poiId: Long, kind: AlertKind, nowMs: Long): Boolean {
        val t = told.getOrPut(setId) { Told(poiId, nowMs) }
        return t.poiId == poiId && AlertKind.PASSING !in t.said && t.said.add(kind)
    }

    companion object {
        /** "Near" a zone's point: wide enough that the middle of a city's zone still is. */
        const val NEAR_M = 3_000.0
        const val AWAY_MS = 10 * 60_000L
    }
}
