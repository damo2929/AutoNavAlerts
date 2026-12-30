// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.car

import android.app.Application
import android.graphics.Bitmap
import androidx.car.app.model.Distance
import androidx.car.app.navigation.model.LaneDirection
import androidx.car.app.navigation.model.Maneuver
import androidx.car.app.testing.TestCarContext
import androidx.core.graphics.drawable.IconCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.autonav.alerts.nav.LaneInfo
import io.autonav.alerts.nav.NavInfo
import io.autonav.alerts.nav.NavState
import io.autonav.alerts.nav.StepInfo
import io.autonav.alerts.nav.TurnPicture
import io.autonav.alerts.R
import io.autonav.alerts.testing.apiLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import io.autonav.alerts.nav.TurnType as Sdk

/**
 * `TripMapper` against a real `CarContext` (DESIGN.md §12.4, §19.5a): distances as the cluster shows them (whole miles from
 * 10, tenths from 0.2, yards to the nearest 10; the metric twin), the road-only cue, the roundabout exit the host insists
 * on, Mapbox's turn and lane pictures, and the trip with its second step for two-manoeuvre clusters. JVM test thread.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class)
class TripMapperCarTest {
    private val car = TestCarContext.createCarContext(ApplicationProvider.getApplicationContext()).apply { apiLevel(7) }
    private val miles = TripMapper(car, imperial = true)
    private val km = TripMapper(car, imperial = false)

    private fun step(road: String? = "Main Rd/A61", text: String? = "Turn left onto Main Rd", maneuver: Int = Sdk.TURN_LEFT, block: StepInfo.() -> StepInfo = { this }) =
        StepInfo(maneuver = maneuver, simpleRoadName = road, fullInstructionText = text).block()

    private fun info(
        state: Int = NavState.ENROUTE, current: StepInfo? = step(), next: StepInfo? = null,
        toStep: Int? = 150, toStepS: Int? = 20, toDest: Int? = 12_000, toDestS: Int? = 900,
    ): NavInfo = NavInfo(
        navState = state, currentStep = current, remainingSteps = listOfNotNull(next),
        distanceToCurrentStepMeters = toStep, timeToCurrentStepSeconds = toStepS,
        distanceToFinalDestinationMeters = toDest, timeToFinalDestinationSeconds = toDestS,
    )

    private fun Distance.shown() = displayDistance to displayUnit

    @Test fun imperialWholeMilesFromTen() {
        assertEquals(10.0 to Distance.UNIT_MILES, miles.distance(16_094).shown())
        assertEquals(15.0 to Distance.UNIT_MILES, miles.distance(24_140).shown())
    }

    @Test fun imperialTenthsFromAFifthOfAMileToTen() {
        assertEquals(9.9 to Distance.UNIT_MILES_P1, miles.distance(16_000).shown())
        assertEquals(0.2 to Distance.UNIT_MILES_P1, miles.distance(322).shown())
        assertEquals(3.2 to Distance.UNIT_MILES_P1, miles.distance(5_150).shown())
    }

    @Test fun imperialYardsRoundedToTheNearestTenBelowAFifth() {
        assertEquals(350.0 to Distance.UNIT_YARDS, miles.distance(321).shown())
        assertEquals(110.0 to Distance.UNIT_YARDS, miles.distance(100).shown())
        assertEquals(0.0 to Distance.UNIT_YARDS, miles.distance(0).shown())
    }

    @Test fun metricWholeKilometresFromTen() {
        assertEquals(10.0 to Distance.UNIT_KILOMETERS, km.distance(10_000).shown())
        assertEquals(124.0 to Distance.UNIT_KILOMETERS, km.distance(123_600).shown())
    }

    @Test fun metricTenthsFromOneKilometre() {
        assertEquals(1.0 to Distance.UNIT_KILOMETERS_P1, km.distance(1_000).shown())
        assertEquals(10.0 to Distance.UNIT_KILOMETERS_P1, km.distance(9_999).shown())
        assertEquals(2.5 to Distance.UNIT_KILOMETERS_P1, km.distance(2_460).shown())
    }

    @Test fun metricMetresToTheNearestTenBelowAKilometre() {
        assertEquals(990.0 to Distance.UNIT_METERS, km.distance(994).shown())
        assertEquals(10.0 to Distance.UNIT_METERS, km.distance(5).shown())
        assertEquals(0.0 to Distance.UNIT_METERS, km.distance(4).shown())
        // 995–999 m rounds up to "1000 m" rather than switching to "1.0 km" (pinned as built).
        assertEquals(1000.0 to Distance.UNIT_METERS, km.distance(999).shown())
    }

    @Test fun aStepIsTheRoadElseTheFullInstruction() {
        fun cue(s: StepInfo) = miles.trip(info(current = s), "X")!!.steps[0].cue.toString()
        assertEquals("Arrive at Tesco", cue(step(road = null, text = "Arrive at Tesco", maneuver = Sdk.DESTINATION)))
        assertEquals("Continue", cue(step(road = "  ", text = "Continue")))
        assertEquals("", cue(step(road = null, text = null, maneuver = Sdk.STRAIGHT)))
    }

    @Test fun roundaboutCarriesAnExitNumberNeverZero() {
        fun exit(n: Int?) = miles.trip(info(current = step(maneuver = Sdk.ROUNDABOUT_LEFT_CLOCKWISE) { copy(roundaboutTurnNumber = n) }), "X")!!
            .steps[0].maneuver!!
        assertEquals(Maneuver.TYPE_ROUNDABOUT_ENTER_AND_EXIT_CW, exit(3).type)
        assertEquals(3, exit(3).roundaboutExitNumber)
        assertEquals(1, exit(null).roundaboutExitNumber)
        assertEquals(1, exit(0).roundaboutExitNumber)
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun theTurnsPictureIsMapboxsElseOurNavigateIcon() {
        fun icon(p: TurnPicture?) = miles.trip(info(current = step { copy(picture = p) }), "X")!!.steps[0].maneuver!!.icon!!.icon!!
        val plain = icon(null)
        assertEquals(IconCompat.TYPE_RESOURCE, plain.type)
        assertEquals(R.drawable.ic_action_navigate, plain.resId)
        fun drawn(type: String, modifier: String?, degrees: Double? = null, side: String = "left") = icon(TurnPicture(type, modifier, degrees, side)).also { assertEquals(IconCompat.TYPE_BITMAP, it.type) }.bitmap!!
        val left = drawn("turn", "left"); val right = drawn("turn", "right")
        assertFalse("something is drawn", left.sameAs(Bitmap.createBitmap(left.width, left.height, left.config!!)))
        assertFalse("left is not right", left.sameAs(right))
        assertFalse("a roundabout goes the way the country drives", drawn("roundabout", "straight", 180.0).sameAs(drawn("roundabout", "straight", 180.0, "right")))
    }

    @Test fun lanesGoToTheClusterWithTheirPicture() {
        assertNull(miles.trip(info(), "X")!!.steps[0].lanesImage)
        val lanes = listOf(LaneInfo(listOf("left"), true, "left", "left"), LaneInfo(listOf("straight", "right"), false, null, "left"))
        val s = miles.trip(info().copy(lanes = lanes), "X")!!.steps[0]
        assertEquals(listOf(listOf(true), listOf(false, false)), s.lanes.map { l -> l.directions.map { it.isRecommended } })
        assertEquals(LaneDirection.SHAPE_NORMAL_LEFT, s.lanes[0].directions[0].shape)
        val bmp = s.lanesImage!!.icon!!.bitmap!!
        assertEquals("one square a lane", 2 * bmp.height, bmp.width)
    }

    @Test fun travelEstimateHasDistanceTimeAndArrival() {
        val before = System.currentTimeMillis()
        val e = miles.travelEstimate(info(toDest = 12_000, toDestS = 900))!!
        assertEquals(7.5 to Distance.UNIT_MILES_P1, e.remainingDistance!!.shown())
        assertEquals(900L, e.remainingTimeSeconds)
        val arrival = e.arrivalTimeAtDestination!!.timeSinceEpochMillis
        assertTrue(arrival in before + 900_000..System.currentTimeMillis() + 900_000)
    }

    @Test fun noTravelEstimateUntilBothDistanceAndTimeAreKnown() {
        assertNull(miles.travelEstimate(info(toDest = null)))
        assertNull(miles.travelEstimate(info(toDestS = null)))
    }

    @Test fun tripHasCurrentStepDestinationAndRoad() {
        val t = miles.trip(info(), "Tesco")!!
        assertEquals(1, t.steps.size)
        assertEquals("Main Rd / A61", t.steps[0].cue.toString())
        assertEquals(160.0 to Distance.UNIT_YARDS, t.stepTravelEstimates[0].remainingDistance!!.shown())
        assertEquals(20L, t.stepTravelEstimates[0].remainingTimeSeconds)
        assertEquals("Tesco", t.destinations.single().name.toString())
        assertEquals(900L, t.destinationTravelEstimates.single().remainingTimeSeconds)
        assertEquals("Main Rd/A61", t.currentRoad.toString())
        assertFalse(t.isLoading)
    }

    @Test fun tripAddsTheNextStepMeasuredFromTheCar() {
        val next = step(road = "High St", maneuver = Sdk.TURN_RIGHT) { copy(distanceFromPrevStepMeters = 400, timeFromPrevStepSeconds = 40) }
        val t = miles.trip(info(next = next, toStep = 150, toStepS = 20), "Tesco")!!
        assertEquals(listOf("Main Rd / A61", "High St"), t.steps.map { it.cue.toString() })
        // 150 m + 400 m = 550 m = 0.34 mi; 20 s + 40 s.
        assertEquals(0.3 to Distance.UNIT_MILES_P1, t.stepTravelEstimates[1].remainingDistance!!.shown())
        assertEquals(60L, t.stepTravelEstimates[1].remainingTimeSeconds)
    }

    @Test fun tripDestinationDefaultsToDestinationAndRoadIsLeftOutWithoutOne() {
        val t = miles.trip(info(current = step(road = null, text = "Continue")), null)!!
        assertEquals("Destination", t.destinations.single().name.toString())
        assertNull(t.currentRoad)
    }

    @Test fun tripStepEstimatesNeverGoNegative() {
        val t = miles.trip(info(toStep = -30, toStepS = -5), "X")!!
        assertEquals(0.0 to Distance.UNIT_YARDS, t.stepTravelEstimates[0].remainingDistance!!.shown())
        assertEquals(0L, t.stepTravelEstimates[0].remainingTimeSeconds)
    }

    @Test fun noTripWithoutAStepOrAnEstimate() {
        assertNull(miles.trip(info(current = null), "X"))
        assertNull(miles.trip(info(toDestS = null), "X"))
    }
}
