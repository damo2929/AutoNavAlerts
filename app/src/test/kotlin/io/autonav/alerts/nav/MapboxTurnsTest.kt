// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.nav

import com.mapbox.api.directions.v5.models.DirectionsRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Mapbox's steps as our turn-by-turn model (DESIGN.md §19.6), on a made-up route. */
class MapboxTurnsTest {
    private fun step(type: String, modifier: String?, text: String, name: String, ref: String? = null, exit: Int? = null, metres: Int, side: String = "left") = """{
        "distance":$metres,"duration":${metres / 10},"geometry":"","name":"$name",${ref?.let { "\"ref\":\"$it\"," } ?: ""}"mode":"driving","weight":1,"driving_side":"$side","intersections":[],
        "maneuver":{"type":"$type",${modifier?.let { "\"modifier\":\"$it\"," } ?: ""}${exit?.let { "\"exit\":$it," } ?: ""}"instruction":"$text","location":[-1.5,52.5],"bearing_before":0,"bearing_after":0}}"""

    private val steps = DirectionsRoute.fromJson("""{"distance":1600,"duration":160,"legs":[{"distance":1600,"duration":160,"summary":"A999","steps":[
        ${step("depart", null, "Drive north.", "Made Up Road", metres = 500)},
        ${step("roundabout", "left", "Enter the roundabout and take the 2nd exit onto A999.", "Example Way", "A999", 2, 800)},
        ${step("turn", "right", "Turn right.", "", metres = 300)},
        ${step("arrive", "left", "Your destination is on the left.", "", metres = 0)}]}]}""").legs()!!.single().steps()!!

    @Test fun theCurrentStepIsTheTurnAhead() {
        val i = MapboxTurns.navInfo(steps, driving = 0, toTurnM = 420, toTurnS = 42, toEndM = 1520, toEndS = 152)
        val s = i.currentStep!!
        assertEquals(TurnType.ROUNDABOUT_LEFT_CLOCKWISE, s.maneuver)
        assertEquals(2, s.roundaboutTurnNumber)
        assertEquals("Example Way/A999", s.simpleRoadName)
        assertEquals("Enter the roundabout and take the 2nd exit onto A999.", s.fullInstructionText)
        assertEquals(500, s.distanceFromPrevStepMeters)
        assertEquals(420, i.distanceToCurrentStepMeters)
        assertEquals(1520 to 152, i.distanceToFinalDestinationMeters to i.timeToFinalDestinationSeconds)
        assertEquals(listOf(TurnType.TURN_RIGHT, TurnType.DESTINATION_LEFT), i.remainingSteps.map { it.maneuver })
        assertNull("a road with no name", i.remainingSteps[0].simpleRoadName)
        assertEquals("steps are told apart", listOf(1, 2, 3), (listOf(s) + i.remainingSteps).map { it.stepNumber })
    }

    @Test fun onTheLastStepTheDestinationStaysAhead() {
        for (driving in 2..3) {
            val i = MapboxTurns.navInfo(steps, driving, 0, 0, 0, 0)
            assertEquals(TurnType.DESTINATION_LEFT, i.currentStep!!.maneuver)
            assertEquals(0, i.remainingSteps.size)
        }
    }

    @Test fun roundaboutsAndUTurnsGoTheWayTheCountryDrives() {
        assertEquals(TurnType.ROUNDABOUT_STRAIGHT_CLOCKWISE, MapboxTurns.turnType("roundabout", "straight", clockwise = true))
        assertEquals(TurnType.ROUNDABOUT_STRAIGHT_COUNTERCLOCKWISE, MapboxTurns.turnType("rotary", "straight", clockwise = false))
        assertEquals(TurnType.ROUNDABOUT_COUNTERCLOCKWISE, MapboxTurns.turnType("roundabout", null, clockwise = false))
        assertEquals(TurnType.TURN_U_TURN_CLOCKWISE, MapboxTurns.turnType("turn", "uturn", clockwise = true))
        assertEquals(TurnType.TURN_U_TURN_COUNTERCLOCKWISE, MapboxTurns.turnType("continue", "uturn", clockwise = false))
    }

    @Test fun theOtherKinds() {
        for ((given, want) in mapOf(
            ("turn" to "sharp left") to TurnType.TURN_SHARP_LEFT, ("end of road" to "right") to TurnType.TURN_RIGHT, ("fork" to "slight left") to TurnType.FORK_LEFT,
            ("merge" to "slight right") to TurnType.MERGE_RIGHT, ("on ramp" to "slight left") to TurnType.ON_RAMP_SLIGHT_LEFT, ("off ramp" to "left") to TurnType.OFF_RAMP_LEFT,
            ("new name" to "straight") to TurnType.NAME_CHANGE, ("continue" to "straight") to TurnType.STRAIGHT, ("something new" to "left") to TurnType.TURN_LEFT,
        )) assertEquals("$given", want, MapboxTurns.turnType(given.first, given.second, clockwise = true))
    }
}
