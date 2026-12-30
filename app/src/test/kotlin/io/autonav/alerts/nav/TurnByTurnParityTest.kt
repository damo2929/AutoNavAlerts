// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.nav

import org.junit.Assert.assertEquals
import org.junit.Test
import com.google.android.libraries.mapsplatform.turnbyturn.model.Maneuver as SdkManeuver
import com.google.android.libraries.mapsplatform.turnbyturn.model.NavInfo as SdkNavInfo
import com.google.android.libraries.mapsplatform.turnbyturn.model.NavState as SdkNavState
import com.google.android.libraries.mapsplatform.turnbyturn.model.StepInfo as SdkStepInfo

/** Our turn-by-turn model against Google's while both are in the build (DESIGN.md §19.6, §19.10 stage 1); goes with the Google SDK. */
class TurnByTurnParityTest {
    // The Compose compiler adds a public `$stable` field to our classes; it isn't a code.
    private fun ints(c: Class<*>) = c.fields.filter { it.type == Int::class.javaPrimitiveType && '$' !in it.name }.associate { it.name to it.getInt(null) }

    @Test fun codesAreGooglesOwn() {
        assertEquals(ints(SdkManeuver::class.java), ints(TurnType::class.java))
        assertEquals(ints(SdkNavState::class.java), ints(NavState::class.java))
    }

    @Test fun everyFieldIsCarriedOver() {
        val sdk = SdkNavInfo.builder().setNavState(SdkNavState.ENROUTE)
            .setCurrentStep(
                SdkStepInfo.builder().setManeuver(SdkManeuver.ROUNDABOUT_LEFT_CLOCKWISE).setStepNumber(4).setSimpleRoadName("Main Rd/A61")
                    .setFullInstructionText("Take the 3rd exit").setRoundaboutTurnNumber(3)
                    .setDistanceFromPrevStepMeters(700).setTimeFromPrevStepSeconds(60).build(),
            )
            .setRemainingSteps(arrayOf(SdkStepInfo.builder().setManeuver(SdkManeuver.TURN_RIGHT).setSimpleRoadName("High St").build()))
            .setDistanceToCurrentStepMeters(150).setTimeToCurrentStepSeconds(20)
            .setDistanceToFinalDestinationMeters(12_000).setTimeToFinalDestinationSeconds(900).build()
        assertEquals(
            NavInfo(
                NavState.ENROUTE,
                StepInfo(TurnType.ROUNDABOUT_LEFT_CLOCKWISE, 4, "Main Rd/A61", "Take the 3rd exit", 3, null, 700, 60),
                listOf(StepInfo(TurnType.TURN_RIGHT, simpleRoadName = "High St")),
                150, 20, 12_000, 900,
            ),
            // Google leaves a step's number unset as null or 0 depending on the version; only the first step's matters here.
            sdk.toNavInfo().let { n -> n.copy(remainingSteps = n.remainingSteps.map { it.copy(stepNumber = null) }) },
        )
    }
}
