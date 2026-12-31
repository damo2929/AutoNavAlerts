// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.core.alerts

import io.autonav.alerts.core.poi.SpeedUnit
import org.junit.Assert.assertEquals
import org.junit.Test

class AlertTemplateRendererTest {
    private val r = AlertTemplateRenderer(Units.IMPERIAL)

    @Test
    fun fullTemplate() {
        val out = r.render(AlertTemplateRenderer.DEFAULT_FIRST, TemplateValues(category = "Fixed camera", speed = 30, speedUnit = SpeedUnit.MPH))
        assertEquals("Fixed camera ahead, 30 mph limit", out.display)
        assertEquals("Fixed camera ahead, 30 limit", out.spoken)
    }

    @Test
    fun missingSpeedDropsItsClause() {
        val out = r.render(AlertTemplateRenderer.DEFAULT_FIRST, TemplateValues(category = "Mobile camera site"))
        assertEquals("Mobile camera site ahead", out.display)
    }

    @Test
    fun distanceSpokenAndShort() {
        val out = r.render(AlertTemplateRenderer.DEFAULT_SECOND, TemplateValues(category = "Fixed camera", distanceM = 274.0))
        assertEquals("Fixed camera, 300 yd", out.display)
        assertEquals("Fixed camera, 300 yards", out.spoken)
    }

    @Test
    fun spokenMilesAndFractions() {
        assertEquals("a quarter of a mile", r.spokenDistance(420.0))
        assertEquals("half a mile", r.spokenDistance(800.0))
        assertEquals("1 mile", r.spokenDistance(1_609.0))
        assertEquals("2 miles", r.spokenDistance(3_300.0))
    }

    @Test
    fun metricConvertsMph() {
        val m = AlertTemplateRenderer(Units.METRIC)
        val out = m.render("{category}, {speed} {units}", TemplateValues(category = "Camera", speed = 30, speedUnit = SpeedUnit.MPH))
        assertEquals("Camera, 48 km/h", out.display)
        assertEquals("Camera, 48 kilometres per hour", out.spoken)
    }

    @Test
    fun categoryFallsBackToSetName() {
        val out = r.render("{category} now", TemplateValues(setName = "My POIs"))
        assertEquals("My POIs now", out.display)
    }

    @Test
    fun bridgeHeightsAreSaidInWords() {
        val out = r.render("{category} now", TemplateValues(setName = "Bridge - 12ft 9in"))
        assertEquals("Bridge - 12ft 9in now", out.display)
        assertEquals("Bridge 12 foot 9 inches now", out.spoken)
        assertEquals("Bridge 13 foot, 200 yards", r.render("{category}, {distance}", TemplateValues(setName = "Bridge - 13ft", distanceM = 183.0)).spoken)
        // Whose data it is shows, and isn't said (DESIGN.md §6.5).
        val pgw = r.render("{category} now", TemplateValues(setName = "PGW Bridge - 12ft 9in"))
        assertEquals("PGW Bridge - 12ft 9in now" to "Bridge 12 foot 9 inches now", pgw.display to pgw.spoken)
        assertEquals("Unknown Height ahead", AlertTemplateRenderer.heightsInWords("PGW Unknown Height ahead"))
        assertEquals("Bridge 6 foot 1 inch ahead", AlertTemplateRenderer.heightsInWords("Bridge - 6ft 1in ahead"))
        assertEquals("Bridge 3.9 metres now", r.render("{category} now", TemplateValues(setName = "Bridge - 3.9m")).spoken)
        assertEquals("Bridge 4 metres, M1 at 30 mph", AlertTemplateRenderer.heightsInWords("Bridge - 4 m, M1 at 30 mph"))
        assertEquals("Lift 20 in 5 miles", AlertTemplateRenderer.heightsInWords("Lift 20 in 5 miles"))
    }

    /** The card has the distance and the limit under its title (DESIGN.md §12.1). */
    @Test fun theCardsTitleDoesNotRepeatTheLineUnderIt() {
        assertEquals("Fixed camera ahead", AlertTemplateRenderer.cardTitle("Fixed camera ahead, 30 mph limit"))
        assertEquals("Fixed camera", AlertTemplateRenderer.cardTitle("Fixed camera, 180 yd"))
        assertEquals("Fixed camera", AlertTemplateRenderer.cardTitle("Fixed camera, 1.2 km, 50 km/h limit"))
        assertEquals("PGW Bridge - 13ft 6in ahead", AlertTemplateRenderer.cardTitle("PGW Bridge - 13ft 6in ahead"))
        assertEquals("Average speed zone, you are over the limit", AlertTemplateRenderer.cardTitle("Average speed zone, 50 mph limit, you are over the limit"))
        assertEquals("a title is never left empty", "180 yd", AlertTemplateRenderer.cardTitle("180 yd"))
    }
}
