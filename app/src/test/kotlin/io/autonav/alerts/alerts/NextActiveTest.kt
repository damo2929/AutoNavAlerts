// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0
// Joint co-developed by Damien Dye and AI assistants (Claude, Qwen3.5 4B)

package io.autonav.alerts.alerts

import io.autonav.alerts.core.alerts.AlertKind
import org.junit.Assert.assertSame
import org.junit.Test

/** Which alert is the active one when several fire together (DESIGN.md §12.1; owner, 2026-12-24). */
class NextActiveTest {
    private fun alert(poi: Long, kind: AlertKind, timeMs: Long = 0) = ActiveAlert(poi, kind, "", "", "x", 0.0, 30, 1, timeMs)
    private val passing = alert(1, AlertKind.PASSING)

    @Test fun aLesserAlertOfAnotherPoiWaitsForThePassingsTime() {
        assertSame(passing, AlertCoordinator.nextActive(passing, alert(2, AlertKind.FIRST)))
        assertSame(passing, AlertCoordinator.nextActive(passing, alert(2, AlertKind.SECOND, 6_999)))
        val later = alert(2, AlertKind.FIRST, 7_000)
        assertSame(later, AlertCoordinator.nextActive(passing, later))
    }

    @Test fun anAlertAtLeastAsImportantTakesOver() {
        val other = alert(2, AlertKind.PASSING)
        assertSame(other, AlertCoordinator.nextActive(passing, other))
        assertSame(passing, AlertCoordinator.nextActive(alert(2, AlertKind.SECOND), passing))
        assertSame(passing, AlertCoordinator.nextActive(null, passing))
    }

    @Test fun theSamePoisNewerAlertAlwaysTakesOver() {
        val exit = alert(1, AlertKind.ZONE_EXIT)
        assertSame(exit, AlertCoordinator.nextActive(passing, exit))
    }
}
