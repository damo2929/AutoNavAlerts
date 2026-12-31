// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.nav

import io.autonav.alerts.core.alerts.AlertEngine
import io.autonav.alerts.settings.LEAD_SECONDS
import org.junit.Assert.assertEquals
import org.junit.Test

/** Hard rule (DESIGN.md §1.3, §8.4a; AGENTS.md §3.1 rule 16; owner, 2026-12-30): set alike, a limit change is told as far ahead as a camera's final alert. */
class LimitSharesCameraTimingTest {
    @Test fun aLimitChangeIsToldAtTheFinalAlertsDistanceAtEverySpeedAndLeadTime() {
        val limits = LimitAnnouncer()
        for (lead in LEAD_SECONDS) for (mph in 0..80) {
            limits.leadS = lead.toDouble()
            val speed = mph * 0.44704
            assertEquals("$mph mph, $lead s", AlertEngine.passingTriggerM(speed, lead.toDouble()), limits.triggerM(speed), 0.0)
        }
    }
}
