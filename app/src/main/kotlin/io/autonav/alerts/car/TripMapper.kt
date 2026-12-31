// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.car

import android.graphics.Bitmap
import androidx.car.app.CarContext
import androidx.car.app.model.CarIcon
import androidx.car.app.model.DateTimeWithZone
import androidx.car.app.model.Distance
import androidx.car.app.navigation.model.Destination
import androidx.car.app.navigation.model.Lane
import androidx.car.app.navigation.model.LaneDirection
import androidx.car.app.navigation.model.Maneuver
import androidx.car.app.navigation.model.Step
import androidx.car.app.navigation.model.TravelEstimate
import androidx.car.app.navigation.model.Trip
import androidx.core.graphics.drawable.IconCompat
import io.autonav.alerts.R
import io.autonav.alerts.nav.LaneInfo
import io.autonav.alerts.nav.NavInfo
import io.autonav.alerts.nav.StepInfo
import java.util.TimeZone
import io.autonav.alerts.nav.TurnType

/**
 * Our turn-by-turn model ([NavInfo], §19.6) → Car App Library `Trip` for the instrument cluster and the rail (DESIGN.md
 * §12.4), with Mapbox's turn icons and lanes. The map's own turn banner is Mapbox's view (§19.5a), not this. Pure
 * mapping, no state: `TripPublisher` makes one per update, `RoutePreviewScreen` one for its distances. Main thread.
 *
 * @param imperial miles and yards when true, kilometres and metres otherwise (§13 units).
 */
class TripMapper(private val carContext: CarContext, private val imperial: Boolean) {
    private val icons by lazy { TurnIcons(carContext) }

    /**
     * The trip's remaining distance, time and arrival for the cluster and rail's `Trip` (§12.4). Null until we know both the distance and the time to the
     * destination. The arrival is wall-clock time in the phone's zone.
     */
    fun travelEstimate(info: NavInfo): TravelEstimate? {
        val meters = info.distanceToFinalDestinationMeters ?: return null
        val seconds = info.timeToFinalDestinationSeconds ?: return null
        val arrival = DateTimeWithZone.create(System.currentTimeMillis() + seconds * 1000L, TimeZone.getDefault())
        return TravelEstimate.Builder(distance(meters), arrival).setRemainingTimeSeconds(seconds.toLong()).build()
    }

    /**
     * The trip for the host's cluster and rail (DESIGN.md §12.4): the current step with its
     * estimate, the next step as a second `Step` (clusters that show two manoeuvres can), the
     * destination with the trip's estimate, and the current road.
     */
    fun trip(info: NavInfo, destinationName: String?): Trip? {
        val current = info.currentStep ?: return null
        val estimate = travelEstimate(info) ?: return null
        val toStepM = info.distanceToCurrentStepMeters ?: 0
        val toStepS = info.timeToCurrentStepSeconds ?: 0
        val b = Trip.Builder().addStep(step(current, info.lanes), stepEstimate(toStepM, toStepS))
        // The next step's estimate is measured from the car, so it is the current step's plus the leg between them.
        info.remainingSteps.firstOrNull()?.let { next ->
            b.addStep(step(next), stepEstimate(toStepM + (next.distanceFromPrevStepMeters ?: 0), toStepS + (next.timeFromPrevStepSeconds ?: 0)))
        }
        return b.addDestination(Destination.Builder().setName(destinationName ?: "Destination").build(), estimate)
            .apply { current.simpleRoadName?.let { setCurrentRoad(it) } }
            .build()
    }

    private fun stepEstimate(meters: Int, seconds: Int): TravelEstimate = TravelEstimate.Builder(
        distance(meters.coerceAtLeast(0)),
        DateTimeWithZone.create(System.currentTimeMillis() + seconds.coerceAtLeast(0) * 1000L, TimeZone.getDefault()),
    ).setRemainingTimeSeconds(seconds.coerceAtLeast(0).toLong()).build()

    // The road only ("Main Rd / A61"); the full instruction when there's no road (DESIGN.md §8).
    private fun cue(s: StepInfo): String = s.simpleRoadName?.takeIf { it.isNotBlank() }?.let(::spacedRoad) ?: s.fullInstructionText.orEmpty()

    // One host `Step` from one of ours, with Mapbox's picture of the turn and of the lanes before it (§19.5a), else our
    // generic navigate icon; and the host's manoeuvre type for clusters that draw their own arrows.
    private fun step(s: StepInfo, lanes: List<LaneInfo> = emptyList()): Step {
        val icon = s.picture?.let(icons::turn)?.let(::carIcon)
            ?: CarIcon.Builder(IconCompat.createWithResource(carContext, R.drawable.ic_action_navigate)).build()
        val type = maneuverType(s.maneuver)
        val m = Maneuver.Builder(type).setIcon(icon)
        // The host requires an exit number on the enter-and-exit roundabout types and rejects 0.
        if (type in ROUNDABOUT_WITH_EXIT) m.setRoundaboutExitNumber((s.roundaboutTurnNumber ?: 1).coerceAtLeast(1))
        return Step.Builder(cue(s)).setManeuver(m.build()).apply {
            s.simpleRoadName?.let { setRoad(it) }
            // The host takes lanes only with a picture of them, and the other way round.
            if (lanes.isNotEmpty()) {
                lanes.forEach { addLane(lane(it)) }
                setLanesImage(carIcon(icons.lanes(lanes)))
            }
        }.build()
    }

    private fun carIcon(bmp: Bitmap): CarIcon = CarIcon.Builder(IconCompat.createWithBitmap(bmp)).build()

    private fun lane(l: LaneInfo): Lane = Lane.Builder().apply {
        l.directions.ifEmpty { listOf("") }.forEach { addDirection(LaneDirection.create(laneShape(it), l.active && (it == l.activeDirection || l.directions.size == 1))) }
    }.build()

    /**
     * [meters] as the host displays it: whole miles from 10 mi, tenths of a mile from 0.2 mi, else
     * yards to the nearest 10; metric the same way with kilometres and metres to the nearest 10.
     * The host formats the number and unit itself from the `Distance`.
     */
    fun distance(meters: Int): Distance = distance(meters, imperial)

    companion object {
        /** Mapbox's name for a lane's way as the host's. */
        internal fun laneShape(direction: String): Int = when (direction) {
            "straight" -> LaneDirection.SHAPE_STRAIGHT
            "slight left" -> LaneDirection.SHAPE_SLIGHT_LEFT
            "slight right" -> LaneDirection.SHAPE_SLIGHT_RIGHT
            "left" -> LaneDirection.SHAPE_NORMAL_LEFT
            "right" -> LaneDirection.SHAPE_NORMAL_RIGHT
            "sharp left" -> LaneDirection.SHAPE_SHARP_LEFT
            "sharp right" -> LaneDirection.SHAPE_SHARP_RIGHT
            "uturn" -> LaneDirection.SHAPE_U_TURN_LEFT
            else -> LaneDirection.SHAPE_UNKNOWN
        }

        /** [d] as the host writes it: "25 mi", "0.7 mi", "160 yd", "3.4 km". */
        fun text(d: Distance): String {
            val (unit, tenths) = when (d.displayUnit) {
                Distance.UNIT_MILES -> "mi" to false
                Distance.UNIT_MILES_P1 -> "mi" to true
                Distance.UNIT_YARDS -> "yd" to false
                Distance.UNIT_KILOMETERS -> "km" to false
                Distance.UNIT_KILOMETERS_P1 -> "km" to true
                else -> "m" to false
            }
            return (if (tenths) "%.1f" else "%.0f").format(java.util.Locale.ROOT, d.displayDistance) + " $unit"
        }

        /** [TripMapper.distance] for either unit system; in the companion for `TripMapperDistanceTest`. */
        fun distance(meters: Int, imperial: Boolean): Distance = if (imperial) {
            val miles = meters / 1609.344
            when {
                miles >= 10 -> Distance.create(Math.round(miles).toDouble(), Distance.UNIT_MILES)
                miles >= 0.2 -> Distance.create(Math.round(miles * 10) / 10.0, Distance.UNIT_MILES_P1)
                else -> Distance.create((Math.round(meters / 0.9144 / 10) * 10).toDouble(), Distance.UNIT_YARDS)
            }
        } else {
            when {
                meters >= 10_000 -> Distance.create(Math.round(meters / 1000.0).toDouble(), Distance.UNIT_KILOMETERS)
                meters >= 1_000 -> Distance.create(Math.round(meters / 100.0) / 10.0, Distance.UNIT_KILOMETERS_P1)
                else -> Distance.create((Math.round(meters / 10.0) * 10).toDouble(), Distance.UNIT_METERS)
            }
        }

        /** "Main Rd/A61" → "Main Rd / A61". */
        fun spacedRoad(road: String): String = road.trim().replace(Regex("\\s*/\\s*"), " / ")

        private val ROUNDABOUT_WITH_EXIT = setOf(Maneuver.TYPE_ROUNDABOUT_ENTER_AND_EXIT_CW, Maneuver.TYPE_ROUNDABOUT_ENTER_AND_EXIT_CCW)

        /**
         * The Car App Library manoeuvre type for one of our [TurnType] codes [m] (§19.6). The host's set
         * is smaller than ours, so the sharp and U-turn off-ramps fold into the plain off-ramp
         * of their side, and every roundabout entry folds into enter-and-exit for its direction (the
         * exit number carries the detail). Anything unmapped is `TYPE_UNKNOWN`, which the host
         * still draws with our picture.
         */
        fun maneuverType(m: Int): Int = when (m) {
            TurnType.DEPART -> Maneuver.TYPE_DEPART
            TurnType.DESTINATION -> Maneuver.TYPE_DESTINATION
            TurnType.DESTINATION_LEFT -> Maneuver.TYPE_DESTINATION_LEFT
            TurnType.DESTINATION_RIGHT -> Maneuver.TYPE_DESTINATION_RIGHT
            TurnType.STRAIGHT -> Maneuver.TYPE_STRAIGHT
            TurnType.TURN_LEFT -> Maneuver.TYPE_TURN_NORMAL_LEFT
            TurnType.TURN_RIGHT -> Maneuver.TYPE_TURN_NORMAL_RIGHT
            TurnType.TURN_KEEP_LEFT -> Maneuver.TYPE_KEEP_LEFT
            TurnType.TURN_KEEP_RIGHT -> Maneuver.TYPE_KEEP_RIGHT
            TurnType.TURN_SLIGHT_LEFT -> Maneuver.TYPE_TURN_SLIGHT_LEFT
            TurnType.TURN_SLIGHT_RIGHT -> Maneuver.TYPE_TURN_SLIGHT_RIGHT
            TurnType.TURN_SHARP_LEFT -> Maneuver.TYPE_TURN_SHARP_LEFT
            TurnType.TURN_SHARP_RIGHT -> Maneuver.TYPE_TURN_SHARP_RIGHT
            TurnType.TURN_U_TURN_CLOCKWISE -> Maneuver.TYPE_U_TURN_RIGHT
            TurnType.TURN_U_TURN_COUNTERCLOCKWISE -> Maneuver.TYPE_U_TURN_LEFT
            TurnType.MERGE_LEFT -> Maneuver.TYPE_MERGE_LEFT
            TurnType.MERGE_RIGHT -> Maneuver.TYPE_MERGE_RIGHT
            TurnType.MERGE_UNSPECIFIED -> Maneuver.TYPE_MERGE_SIDE_UNSPECIFIED
            TurnType.FORK_LEFT -> Maneuver.TYPE_FORK_LEFT
            TurnType.FORK_RIGHT -> Maneuver.TYPE_FORK_RIGHT
            TurnType.ON_RAMP_LEFT, TurnType.ON_RAMP_KEEP_LEFT -> Maneuver.TYPE_ON_RAMP_NORMAL_LEFT
            TurnType.ON_RAMP_RIGHT, TurnType.ON_RAMP_KEEP_RIGHT, TurnType.ON_RAMP_UNSPECIFIED -> Maneuver.TYPE_ON_RAMP_NORMAL_RIGHT
            TurnType.ON_RAMP_SLIGHT_LEFT -> Maneuver.TYPE_ON_RAMP_SLIGHT_LEFT
            TurnType.ON_RAMP_SLIGHT_RIGHT -> Maneuver.TYPE_ON_RAMP_SLIGHT_RIGHT
            TurnType.ON_RAMP_SHARP_LEFT -> Maneuver.TYPE_ON_RAMP_SHARP_LEFT
            TurnType.ON_RAMP_SHARP_RIGHT -> Maneuver.TYPE_ON_RAMP_SHARP_RIGHT
            TurnType.ON_RAMP_U_TURN_CLOCKWISE -> Maneuver.TYPE_ON_RAMP_U_TURN_RIGHT
            TurnType.ON_RAMP_U_TURN_COUNTERCLOCKWISE -> Maneuver.TYPE_ON_RAMP_U_TURN_LEFT
            TurnType.OFF_RAMP_LEFT, TurnType.OFF_RAMP_KEEP_LEFT -> Maneuver.TYPE_OFF_RAMP_NORMAL_LEFT
            TurnType.OFF_RAMP_RIGHT, TurnType.OFF_RAMP_KEEP_RIGHT, TurnType.OFF_RAMP_UNSPECIFIED -> Maneuver.TYPE_OFF_RAMP_NORMAL_RIGHT
            TurnType.OFF_RAMP_SLIGHT_LEFT -> Maneuver.TYPE_OFF_RAMP_SLIGHT_LEFT
            TurnType.OFF_RAMP_SLIGHT_RIGHT -> Maneuver.TYPE_OFF_RAMP_SLIGHT_RIGHT
            TurnType.OFF_RAMP_SHARP_LEFT, TurnType.OFF_RAMP_U_TURN_COUNTERCLOCKWISE -> Maneuver.TYPE_OFF_RAMP_NORMAL_LEFT
            TurnType.OFF_RAMP_SHARP_RIGHT, TurnType.OFF_RAMP_U_TURN_CLOCKWISE -> Maneuver.TYPE_OFF_RAMP_NORMAL_RIGHT
            TurnType.ROUNDABOUT_CLOCKWISE, TurnType.ROUNDABOUT_STRAIGHT_CLOCKWISE, TurnType.ROUNDABOUT_LEFT_CLOCKWISE, TurnType.ROUNDABOUT_RIGHT_CLOCKWISE,
            TurnType.ROUNDABOUT_SLIGHT_LEFT_CLOCKWISE, TurnType.ROUNDABOUT_SLIGHT_RIGHT_CLOCKWISE, TurnType.ROUNDABOUT_SHARP_LEFT_CLOCKWISE,
            TurnType.ROUNDABOUT_SHARP_RIGHT_CLOCKWISE, TurnType.ROUNDABOUT_U_TURN_CLOCKWISE -> Maneuver.TYPE_ROUNDABOUT_ENTER_AND_EXIT_CW
            TurnType.ROUNDABOUT_COUNTERCLOCKWISE, TurnType.ROUNDABOUT_STRAIGHT_COUNTERCLOCKWISE, TurnType.ROUNDABOUT_LEFT_COUNTERCLOCKWISE, TurnType.ROUNDABOUT_RIGHT_COUNTERCLOCKWISE,
            TurnType.ROUNDABOUT_SLIGHT_LEFT_COUNTERCLOCKWISE, TurnType.ROUNDABOUT_SLIGHT_RIGHT_COUNTERCLOCKWISE, TurnType.ROUNDABOUT_SHARP_LEFT_COUNTERCLOCKWISE,
            TurnType.ROUNDABOUT_SHARP_RIGHT_COUNTERCLOCKWISE, TurnType.ROUNDABOUT_U_TURN_COUNTERCLOCKWISE -> Maneuver.TYPE_ROUNDABOUT_ENTER_AND_EXIT_CCW
            TurnType.ROUNDABOUT_EXIT_CLOCKWISE -> Maneuver.TYPE_ROUNDABOUT_EXIT_CW
            TurnType.ROUNDABOUT_EXIT_COUNTERCLOCKWISE -> Maneuver.TYPE_ROUNDABOUT_EXIT_CCW
            TurnType.FERRY_BOAT -> Maneuver.TYPE_FERRY_BOAT
            TurnType.FERRY_TRAIN -> Maneuver.TYPE_FERRY_TRAIN
            TurnType.NAME_CHANGE -> Maneuver.TYPE_NAME_CHANGE
            else -> Maneuver.TYPE_UNKNOWN
        }
    }
}
