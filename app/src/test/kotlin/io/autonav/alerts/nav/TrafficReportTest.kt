// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.nav

import com.mapbox.navigation.core.telemetry.events.FeedbackHelper
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every report is one Mapbox knows, with or without a route (DESIGN.md §19.5b). */
class TrafficReportTest {
    @Test fun mapboxKnowsEveryTypeAndSubType() = TrafficReport.entries.forEach {
        assertTrue(it.name, it.type in FeedbackHelper.getFreeDriveFeedbackTypes())
        it.subType?.let { sub -> assertTrue(it.name, sub in FeedbackHelper.getFeedbackSubTypes(it.type)) }
    }

    /** A head unit shows six rows at most while driving. */
    @Test fun theyAllFitOnTheCarsList() = assertTrue(TrafficReport.entries.size <= 6)
}
