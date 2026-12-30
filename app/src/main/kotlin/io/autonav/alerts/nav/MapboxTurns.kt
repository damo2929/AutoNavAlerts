// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.nav

import com.mapbox.api.directions.v5.models.BannerComponents
import com.mapbox.api.directions.v5.models.BannerInstructions
import com.mapbox.api.directions.v5.models.LegStep
import com.mapbox.navigation.base.trip.model.RouteProgress

/**
 * Mapbox's route progress as our own [NavInfo] (DESIGN.md §19.6): the only place its manoeuvres are read. Pure.
 *
 * Mapbox reports the step being driven; we report the manoeuvre ahead, so the current step here is Mapbox's next one.
 */
object MapboxTurns {
    fun navInfo(p: RouteProgress, state: Int = NavState.ENROUTE): NavInfo {
        val leg = p.currentLegProgress
        val step = leg?.currentStepProgress
        return navInfo(
            steps = leg?.routeLeg?.steps().orEmpty(), driving = step?.stepIndex ?: 0,
            toTurnM = step?.distanceRemaining?.toInt(), toTurnS = step?.durationRemaining?.toInt(),
            toEndM = p.distanceRemaining.toInt(), toEndS = p.durationRemaining.toInt(), state = state,
        ).copy(lanes = lanes(p.bannerInstructions, step?.step?.drivingSide()))
    }

    /** The lanes in Mapbox's banner for the turn ahead; it sends them when they matter. */
    internal fun lanes(banner: BannerInstructions?, drivingSide: String?): List<LaneInfo> =
        banner?.sub()?.components().orEmpty().filter { it.type() == BannerComponents.LANE }
            .map { LaneInfo(it.directions().orEmpty(), it.active() == true, it.activeDirection(), banner?.primary()?.drivingSide() ?: drivingSide) }

    /** [driving] is the index in [steps] of the step the car is on. */
    internal fun navInfo(steps: List<LegStep>, driving: Int, toTurnM: Int?, toTurnS: Int?, toEndM: Int, toEndS: Int, state: Int = NavState.ENROUTE): NavInfo {
        // On the last step (the arrival itself) there is nothing after it: it stays the one ahead.
        val next = (driving + 1).coerceAtMost(steps.size - 1)
        return NavInfo(
            navState = state,
            currentStep = steps.getOrNull(next)?.let { info(it, next, steps.getOrNull(next - 1)) },
            remainingSteps = (next + 1 until steps.size).map { info(steps[it], it, steps[it - 1]) },
            distanceToCurrentStepMeters = toTurnM, timeToCurrentStepSeconds = toTurnS,
            distanceToFinalDestinationMeters = toEndM, timeToFinalDestinationSeconds = toEndS,
        )
    }

    private fun info(s: LegStep, index: Int, before: LegStep?): StepInfo {
        val m = s.maneuver()
        val name = s.name()?.ifBlank { null }
        val ref = s.ref()?.ifBlank { null }
        return StepInfo(
            maneuver = turnType(m.type(), m.modifier(), clockwise = s.drivingSide() != "right"),
            stepNumber = index,
            // "Main Rd/A61", the form the turn card splits; the signposted place when the road has no name.
            simpleRoadName = listOfNotNull(name, ref.takeIf { it != name }).joinToString("/").ifEmpty { s.destinations()?.ifBlank { null } },
            fullInstructionText = m.instruction(),
            roundaboutTurnNumber = m.exit(),
            picture = TurnPicture(m.type(), m.modifier(), before?.bannerInstructions()?.lastOrNull()?.primary()?.degrees(), s.drivingSide()),
            distanceFromPrevStepMeters = before?.distance()?.toInt(),
            timeFromPrevStepSeconds = before?.duration()?.toInt(),
        )
    }

    /** Mapbox's manoeuvre [type] and [modifier] as a [TurnType]. [clockwise]: roundabouts where one drives on the left. */
    internal fun turnType(type: String?, modifier: String?, clockwise: Boolean): Int {
        fun by(
            straight: Int, left: Int, right: Int, slightLeft: Int = left, slightRight: Int = right,
            sharpLeft: Int = left, sharpRight: Int = right, uTurn: Int = straight, none: Int = straight,
        ) = when (modifier) {
            "straight" -> straight
            "left" -> left
            "right" -> right
            "slight left" -> slightLeft
            "slight right" -> slightRight
            "sharp left" -> sharpLeft
            "sharp right" -> sharpRight
            "uturn" -> uTurn
            else -> none
        }
        // Driving on the left, a U-turn goes round to the right: clockwise.
        val uTurn = if (clockwise) TurnType.TURN_U_TURN_CLOCKWISE else TurnType.TURN_U_TURN_COUNTERCLOCKWISE
        val turn = by(
            TurnType.STRAIGHT, TurnType.TURN_LEFT, TurnType.TURN_RIGHT, TurnType.TURN_SLIGHT_LEFT, TurnType.TURN_SLIGHT_RIGHT,
            TurnType.TURN_SHARP_LEFT, TurnType.TURN_SHARP_RIGHT, uTurn,
        )
        return when (type) {
            "depart" -> TurnType.DEPART
            "arrive" -> by(TurnType.DESTINATION, TurnType.DESTINATION_LEFT, TurnType.DESTINATION_RIGHT)
            "new name", "continue" -> if (modifier == null || modifier == "straight") (if (type == "new name") TurnType.NAME_CHANGE else TurnType.STRAIGHT) else turn
            "merge" -> by(TurnType.MERGE_UNSPECIFIED, TurnType.MERGE_LEFT, TurnType.MERGE_RIGHT)
            "fork" -> by(TurnType.STRAIGHT, TurnType.FORK_LEFT, TurnType.FORK_RIGHT)
            "on ramp" -> by(
                TurnType.ON_RAMP_UNSPECIFIED, TurnType.ON_RAMP_LEFT, TurnType.ON_RAMP_RIGHT, TurnType.ON_RAMP_SLIGHT_LEFT, TurnType.ON_RAMP_SLIGHT_RIGHT,
                TurnType.ON_RAMP_SHARP_LEFT, TurnType.ON_RAMP_SHARP_RIGHT,
                if (clockwise) TurnType.ON_RAMP_U_TURN_CLOCKWISE else TurnType.ON_RAMP_U_TURN_COUNTERCLOCKWISE,
            )
            "off ramp" -> by(
                TurnType.OFF_RAMP_UNSPECIFIED, TurnType.OFF_RAMP_LEFT, TurnType.OFF_RAMP_RIGHT, TurnType.OFF_RAMP_SLIGHT_LEFT, TurnType.OFF_RAMP_SLIGHT_RIGHT,
                TurnType.OFF_RAMP_SHARP_LEFT, TurnType.OFF_RAMP_SHARP_RIGHT,
                if (clockwise) TurnType.OFF_RAMP_U_TURN_CLOCKWISE else TurnType.OFF_RAMP_U_TURN_COUNTERCLOCKWISE,
            )
            "exit roundabout", "exit rotary" -> if (clockwise) TurnType.ROUNDABOUT_EXIT_CLOCKWISE else TurnType.ROUNDABOUT_EXIT_COUNTERCLOCKWISE
            "roundabout", "rotary", "roundabout turn" -> by(
                TurnType.ROUNDABOUT_STRAIGHT_CLOCKWISE, TurnType.ROUNDABOUT_LEFT_CLOCKWISE, TurnType.ROUNDABOUT_RIGHT_CLOCKWISE,
                TurnType.ROUNDABOUT_SLIGHT_LEFT_CLOCKWISE, TurnType.ROUNDABOUT_SLIGHT_RIGHT_CLOCKWISE,
                TurnType.ROUNDABOUT_SHARP_LEFT_CLOCKWISE, TurnType.ROUNDABOUT_SHARP_RIGHT_CLOCKWISE,
                TurnType.ROUNDABOUT_U_TURN_CLOCKWISE, none = TurnType.ROUNDABOUT_CLOCKWISE,
            // Each clockwise kind has its counter-clockwise one next to it.
            ) + if (clockwise) 0 else 1
            // "turn", "end of road", "notification" and anything new.
            else -> turn
        }
    }
}
