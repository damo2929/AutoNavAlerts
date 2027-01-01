// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.nav

import io.autonav.alerts.core.alerts.AlertEngine
import io.autonav.alerts.core.geo.Geo
import kotlin.math.cos
import kotlin.math.sin

/**
 * When to say "Speed limit changes to thirty ahead" (DESIGN.md §8.4a, "Limit changes ahead").
 * Pure, so it's unit-tested: once per change, keyed by the new limit and where the change is
 * (its own position when the lookahead gives one, else the car's position moved [distanceM] along
 * its heading, matched within [sameChangeM]), and
 * only once the change is within [triggerM]: the final camera alert's own rule, with [leadS]
 * from the settings. Null speed or heading → never.
 * A parked car (speed 0) → never (B16, 2026-12-27).
 *
 * Owned by `NavSession`, which evaluates the lookahead on the alert engine's own fixes (hard rule, §1.3) and,
 * when this says yes, speaks [text] through `NavTts` as `AlertKind.LIMIT_CHANGE` at a camera
 * FIRST's priority: a limit change is never reported as a camera (owner, 2026-10-13). Not thread
 * safe; the session calls it from one collector.
 *
 * Defaults are the design's numbers (§8.4a): [sameChangeM] 200 m is how far apart two changes to the same limit must be
 * to count as different changes.
 */
class LimitAnnouncer(
    private val sameChangeM: Double = 200.0,
) {
    /** Seconds ahead a change is said: Speed limit lead time (§8.4a). */
    var leadS: Double = io.autonav.alerts.settings.DEFAULT_LIMIT_LEAD_SECONDS.toDouble()

    /** The distance that gives at [speedMps]: the cameras' own rule. */
    fun triggerM(speedMps: Double): Double = AlertEngine.passingTriggerM(speedMps, leadS)

    /** The last announced limit (mph) and where its change was, so the same change isn't said twice. */
    private var lastMph: Int? = null
    private var lastAt = 0.0 to 0.0

    /**
     * True when [newMph] at [distanceM] ahead should be announced now. Records it when true.
     *
     * [newMph] is the upcoming limit in mph (the limit file's unit); [distanceM] the distance to
     * the change along the road or route, metres; [lat]/[lon] the car's position, degrees;
     * [speedMps] the engine's speed, m/s; [headingDeg] the engine's heading, degrees true, or
     * null (then never: with no heading there is no "ahead"); [changeLat]/[changeLon] the change's
     * own position when the lookahead found one, else NaN and the position is projected.
     */
    fun shouldAnnounce(
        newMph: Int, distanceM: Double, lat: Double, lon: Double, speedMps: Double, headingDeg: Double?,
        changeLat: Double = Double.NaN, changeLon: Double = Double.NaN,
    ): Boolean {
        if (headingDeg == null) return false
        // B16: don't announce while parked (speed 0 with a held heading).
        if (speedMps <= 0.0) return false
        // As good as here: said by [turnedInto] if we do go under it (§8.4a).
        if (distanceM < HERE_M) return false
        // Not yet (§8.4a).
        if (distanceM > triggerM(speedMps)) return false
        // The change's own position: a projection along the heading moves when the road turns
        // (bench 2026-10-23: the same 50 said twice, 3 s apart, after a right turn).
        val at = if (!changeLat.isNaN() && !changeLon.isNaN()) changeLat to changeLon else project(lat, lon, headingDeg, distanceM)
        // The same limit within 200 m of the last announced change is the same change, already said.
        if (lastMph == newMph && Geo.distanceM(lastAt.first, lastAt.second, at.first, at.second) < sameChangeM) return false
        lastMph = newMph
        lastAt = at
        return true
    }

    /** The change ahead on the fix before: [confirmed]. */
    private var seen: LimitChangeAt? = null
    private class LimitChangeAt(val mph: Int, val distanceM: Double, val lat: Double, val lon: Double)

    /**
     * True when the change to [newMph] at [lat]/[lon] was there on the fix before too, and further off: at a junction Mapbox
     * can take the car straight on for one fix, and its road ahead can be a fix behind a turn (§8.4a). Call it on every fix with a change; [nothingAhead] on one without.
     */
    fun confirmed(newMph: Int, distanceM: Double, lat: Double, lon: Double): Boolean {
        val before = seen
        seen = LimitChangeAt(newMph, distanceM, lat, lon)
        return before != null && before.mph == newMph && distanceM < before.distanceM && Geo.distanceM(before.lat, before.lon, lat, lon) < sameChangeM
    }

    /** No change ahead on this fix. */
    fun nothingAhead() { seen = null }

    /** The limit last shown on the road (display units), and a different one waiting to be steady, with when it came. */
    private var onRoad: Int? = null
    private var waiting: Pair<Int, Long>? = null
    /** The change last announced ahead, in display units, so it isn't said again on reaching it. */
    private var saidAhead: Int? = null
    private var saidAtMs = 0L
    private var nowMs = 0L
    /** The same, kept until the car has been under it and left it: then the change may be said again (a second pass). */
    private var lastShown: Int? = null
    private var reached = false

    /** The short step passed over on the way to [saidAhead], which isn't said either (§8.4a). */
    private var step: Int? = null

    /** The announced limit can't be here before this: half the time it takes to get there. */
    private var notBeforeMs = 0L

    /** [limit] (display units) was announced ahead, [etaMs] away at this speed, passing over the short [step] before it. */
    fun announcedAhead(limit: Int, step: Int? = null, etaMs: Long = 0) {
        this.step = step; saidAhead = limit; saidAtMs = nowMs; lastShown = limit; reached = false
        notBeforeMs = nowMs + etaMs / 2
    }

    /**
     * True when the road's own [limit] (display units) is new to the driver: they turned onto a road with another one
     * (DESIGN.md §19.6c). Once it has shown for [steadyMs], moving, and not when it was announced ahead. Never for the
     * first limit. Call it with every fix; null (none known) changes nothing.
     */
    fun turnedInto(limit: Int?, nowMs: Long, speedMps: Double, steadyMs: Long = STEADY_MS): Boolean {
        this.nowMs = nowMs
        if (nowMs - saidAtMs > REMEMBER_MS) saidAhead = null
        if (limit == null) return false
        // Far too soon: Mapbox has us on another road for a moment (§8.4a).
        if (limit == saidAhead && nowMs < notBeforeMs) { waiting = null; return false }
        if (limit == lastShown) reached = true else if (reached) { reset(); reached = false }
        if (limit == onRoad) { waiting = null; return false }
        if (onRoad == null) { onRoad = limit; return false }
        val w = waiting?.takeIf { it.first == limit } ?: (limit to nowMs).also { waiting = it }
        if (nowMs - w.second < steadyMs || speedMps <= 0.0) return false
        onRoad = limit
        waiting = null
        if (saidAhead != null && limit == step) return false
        if (saidAhead != limit) return true
        saidAhead = null
        return false
    }

    /** Forget the last announcement (a new route, a stop). */
    fun reset() {
        lastMph = null
    }

    companion object {
        /**
         * A point [distanceM] from (lat, lon) along [bearingDeg]; flat-earth, fine under a few km.
         *
         * Parameters: degrees, degrees true, metres. 111,320 m is one degree of latitude; longitude shrinks by cos(lat).
         */
        fun project(lat: Double, lon: Double, bearingDeg: Double, distanceM: Double): Pair<Double, Double> {
            val b = Math.toRadians(bearingDeg)
            val dLat = distanceM * cos(b) / 111_320.0
            val dLon = distanceM * sin(b) / (111_320.0 * cos(Math.toRadians(lat)))
            return (lat + dLat) to (lon + dLon)
        }

        /** "Speed limit changes to thirty ahead": the usual UK limits as words, others as digits. */
        fun text(mph: Int): String = "Speed limit changes to ${WORDS[mph] ?: mph.toString()} ahead"

        /** "Speed limit thirty", on turning onto a road with another limit (§19.6c). */
        fun turnedInText(limit: Int): String = "Speed limit ${WORDS[limit] ?: limit.toString()}"

        /** A limit that shows for this long is the road's: the next fix at one a second, which can come a little early (§19.6c). */
        private const val STEADY_MS = 800L
        /** How long an announcement is remembered (§8.4a). */
        private const val REMEMBER_MS = 60_000L

        /** Nearer than this a change is here, not ahead (§8.4a). */
        private const val HERE_M = 30.0

        private val WORDS = mapOf(
            10 to "ten", 15 to "fifteen", 20 to "twenty", 30 to "thirty", 40 to "forty", 50 to "fifty",
            60 to "sixty", 70 to "seventy",
        )
    }
}
