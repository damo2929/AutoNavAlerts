// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.nav

import com.mapbox.navigation.core.telemetry.events.FeedbackEvent

/**
 * What a driver can tell Mapbox about the road they are on (DESIGN.md §19.5b): the words on the car screen, and Mapbox's
 * own type and sub-type for it. Not a camera report, which is only ever sent from the phone (§8.5, hard rule 8). Pure data.
 */
enum class TrafficReport(val title: String, val type: String, val subType: String?) {
    JAM("Traffic jam here", FeedbackEvent.TRAFFIC_ISSUE, FeedbackEvent.TRAFFIC_CONGESTION),
    SLOW("Slow traffic here", FeedbackEvent.TRAFFIC_ISSUE, FeedbackEvent.TRAFFIC_MODERATE),
    CLEAR("No traffic here", FeedbackEvent.TRAFFIC_ISSUE, FeedbackEvent.TRAFFIC_NO),
    CLOSED("Road closed here", FeedbackEvent.ROAD_ISSUE, FeedbackEvent.STREET_TEMPORARILY_BLOCKED_OFF),
    LIMIT("Wrong speed limit here", FeedbackEvent.INCORRECT_VISUAL, FeedbackEvent.INCORRECT_SPEED_LIMIT),
    /** Mapbox has no type for this: it goes as a comment, in these words. */
    ACCIDENT("Accident here", FeedbackEvent.OTHER_ISSUE, null),
}
