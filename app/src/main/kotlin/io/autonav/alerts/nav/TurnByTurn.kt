// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.nav

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The turn-by-turn state as the app sees it (DESIGN.md §19.6): what the turn card, the cluster trip and
 * the spoken directions read, whichever navigation engine is behind it. The engine's own classes are
 * turned into these in one place ([MapboxTurns]), so no screen depends on an SDK.
 *
 * Immutable values, safe on any thread. Distances are metres and times seconds, from the car; null = not known yet.
 */
data class NavInfo(
    /** One of [NavState]. */
    val navState: Int = NavState.UNKNOWN,
    /** The manoeuvre the car is heading for; null before the first update. */
    val currentStep: StepInfo? = null,
    /** The steps after [currentStep], nearest first. */
    val remainingSteps: List<StepInfo> = emptyList(),
    val distanceToCurrentStepMeters: Int? = null,
    val timeToCurrentStepSeconds: Int? = null,
    val distanceToFinalDestinationMeters: Int? = null,
    val timeToFinalDestinationSeconds: Int? = null,
    /** The lanes before [currentStep], left to right; empty when Mapbox gives none yet. */
    val lanes: List<LaneInfo> = emptyList(),
)

/** A manoeuvre as Mapbox names it, for its own picture ([degrees]: the way round a roundabout). */
data class TurnPicture(val type: String?, val modifier: String?, val degrees: Double?, val drivingSide: String?)

/** One lane: the ways it goes, whether it is one to take, and which of its ways then. In Mapbox's words ("left", "slight right"). */
data class LaneInfo(val directions: List<String>, val active: Boolean, val activeDirection: String?, val drivingSide: String?)

/** The turn-by-turn feed: written by `GuidanceController`, read by the turn card, the cluster trip and the spoken directions. Null with no route. */
object NavFeed {
    val navInfo = MutableStateFlow<NavInfo?>(null)
}

/** One manoeuvre of the route. */
data class StepInfo(
    /** One of [TurnType]. */
    val maneuver: Int = TurnType.UNKNOWN,
    /** Its place in the route; the spoken directions tell steps apart by it. */
    val stepNumber: Int? = null,
    /** The road turned onto ("Main Rd/A61"), or null when it has no name. */
    val simpleRoadName: String? = null,
    /** The whole instruction, for speech ("Turn left onto Main Rd"). */
    val fullInstructionText: String? = null,
    /** Which exit to take at a roundabout, counted from 1. */
    val roundaboutTurnNumber: Int? = null,
    /** What its picture is drawn from, or null for our generic one. */
    val picture: TurnPicture? = null,
    val distanceFromPrevStepMeters: Int? = null,
    val timeFromPrevStepSeconds: Int? = null,
)

/** What guidance is doing. */
object NavState {
    const val UNKNOWN = 0
    const val ENROUTE = 1
    const val REROUTING = 2
    const val STOPPED = 3
}

/** The kinds of manoeuvre. Each clockwise roundabout kind is followed by its counter-clockwise one, which [MapboxTurns] relies on. */
object TurnType {
    const val UNKNOWN = 0
    const val DEPART = 1
    const val DESTINATION = 2
    const val DESTINATION_LEFT = 3
    const val DESTINATION_RIGHT = 4
    const val STRAIGHT = 5
    const val TURN_LEFT = 6
    const val TURN_RIGHT = 7
    const val TURN_KEEP_LEFT = 8
    const val TURN_KEEP_RIGHT = 9
    const val TURN_SLIGHT_LEFT = 10
    const val TURN_SLIGHT_RIGHT = 11
    const val TURN_SHARP_LEFT = 12
    const val TURN_SHARP_RIGHT = 13
    const val TURN_U_TURN_CLOCKWISE = 14
    const val TURN_U_TURN_COUNTERCLOCKWISE = 15
    const val MERGE_UNSPECIFIED = 16
    const val MERGE_LEFT = 17
    const val MERGE_RIGHT = 18
    const val FORK_LEFT = 19
    const val FORK_RIGHT = 20
    const val ON_RAMP_UNSPECIFIED = 21
    const val ON_RAMP_LEFT = 22
    const val ON_RAMP_RIGHT = 23
    const val ON_RAMP_KEEP_LEFT = 24
    const val ON_RAMP_KEEP_RIGHT = 25
    const val ON_RAMP_SLIGHT_LEFT = 26
    const val ON_RAMP_SLIGHT_RIGHT = 27
    const val ON_RAMP_SHARP_LEFT = 28
    const val ON_RAMP_SHARP_RIGHT = 29
    const val ON_RAMP_U_TURN_CLOCKWISE = 30
    const val ON_RAMP_U_TURN_COUNTERCLOCKWISE = 31
    const val OFF_RAMP_UNSPECIFIED = 32
    const val OFF_RAMP_LEFT = 33
    const val OFF_RAMP_RIGHT = 34
    const val OFF_RAMP_KEEP_LEFT = 35
    const val OFF_RAMP_KEEP_RIGHT = 36
    const val OFF_RAMP_SLIGHT_LEFT = 37
    const val OFF_RAMP_SLIGHT_RIGHT = 38
    const val OFF_RAMP_SHARP_LEFT = 39
    const val OFF_RAMP_SHARP_RIGHT = 40
    const val OFF_RAMP_U_TURN_CLOCKWISE = 41
    const val OFF_RAMP_U_TURN_COUNTERCLOCKWISE = 42
    const val ROUNDABOUT_CLOCKWISE = 43
    const val ROUNDABOUT_COUNTERCLOCKWISE = 44
    const val ROUNDABOUT_STRAIGHT_CLOCKWISE = 45
    const val ROUNDABOUT_STRAIGHT_COUNTERCLOCKWISE = 46
    const val ROUNDABOUT_LEFT_CLOCKWISE = 47
    const val ROUNDABOUT_LEFT_COUNTERCLOCKWISE = 48
    const val ROUNDABOUT_RIGHT_CLOCKWISE = 49
    const val ROUNDABOUT_RIGHT_COUNTERCLOCKWISE = 50
    const val ROUNDABOUT_SLIGHT_LEFT_CLOCKWISE = 51
    const val ROUNDABOUT_SLIGHT_LEFT_COUNTERCLOCKWISE = 52
    const val ROUNDABOUT_SLIGHT_RIGHT_CLOCKWISE = 53
    const val ROUNDABOUT_SLIGHT_RIGHT_COUNTERCLOCKWISE = 54
    const val ROUNDABOUT_SHARP_LEFT_CLOCKWISE = 55
    const val ROUNDABOUT_SHARP_LEFT_COUNTERCLOCKWISE = 56
    const val ROUNDABOUT_SHARP_RIGHT_CLOCKWISE = 57
    const val ROUNDABOUT_SHARP_RIGHT_COUNTERCLOCKWISE = 58
    const val ROUNDABOUT_U_TURN_CLOCKWISE = 59
    const val ROUNDABOUT_U_TURN_COUNTERCLOCKWISE = 60
    const val ROUNDABOUT_EXIT_CLOCKWISE = 61
    const val ROUNDABOUT_EXIT_COUNTERCLOCKWISE = 62
    const val FERRY_BOAT = 63
    const val FERRY_TRAIN = 64
    const val NAME_CHANGE = 65
}
