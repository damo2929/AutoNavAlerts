// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.core.nav

import org.junit.Assert.assertEquals
import org.junit.Test

/** The camera alert's place beside the trip and the road's name (DESIGN.md §12.1, §19.5a). */
class BottomRowTest {
    private fun row(want: Int, leftEnd: Int = 300, roadStart: Int = 900) = BottomRow.of(want, centre = 600, start = 0, leftEnd = leftEnd, roadStart = roadStart, end = 1_200, gap = 10)

    @Test fun whereItAllFitsNothingGoesAndItIsCentredOnTheCar() = assertEquals(BottomRow(450, 300, false, false), row(300))

    @Test fun itMovesOffTheCarsMiddleBeforeAnythingGoes() =
        assertEquals(BottomRow(410, 480, false, false), row(480, leftEnd = 400))

    @Test fun theRoadsNameGoesBeforeTheTrip() = assertEquals(BottomRow(310, 700, false, true, roadUp = true), row(700))

    @Test fun onlyARowTooNarrowForBothLosesTheTrip() {
        assertEquals(BottomRow(100, 1_000, true, true, roadUp = true), row(1_000))
        assertEquals("never wider than the row", BottomRow(0, 1_200, true, true, roadUp = true), row(2_000))
    }

    @Test fun withNothingBesideItNothingIsCovered() =
        assertEquals(BottomRow(100, 1_000, false, false), row(1_000, leftEnd = 0, roadStart = 1_200))

    @Test fun theRoadsNameGoesOnlyWhereALineUpItWouldReachTheCar() {
        fun long(roadStart: Int) = BottomRow.of(700, centre = 600, start = 0, leftEnd = 300, roadStart = roadStart, end = 1_200, gap = 10, car = 60)
        assertEquals(true, long(670).roadUp)
        assertEquals(false, long(669).roadUp)
    }
}
