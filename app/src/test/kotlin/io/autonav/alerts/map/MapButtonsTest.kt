// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0
// Joint co-developed by Damien Dye and AI assistants (Claude, Qwen3.5 4B)

package io.autonav.alerts.map

import android.app.Application
import android.content.Context
import android.graphics.Color
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.autonav.alerts.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The map buttons down the right of the car map (DESIGN.md §8 "Map buttons", "Satellite view") and the
 * limit-change marker's no-shake rule (§8.4a): sizes in dp, the day and night palette, the zoom pill's two
 * tap halves, the satellite pill's label, and a redraw only on a change. Runs on the Robolectric main thread at
 * xhdpi (2 px per dp). Hard rules 3 (no redraw with unchanged content) and 4: the right-hand placement is
 * `MapSurface`'s; here the measured sizes it stacks the column with.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class, qualifiers = "xhdpi")
class MapButtonsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val night = Color.argb(235, 32, 33, 36)

    @Test fun recenterIsA56DpDisc() {
        val b = MapButtonView(context, R.drawable.ic_action_zoom_in) {}
        RecordingCanvas.frameOf(b)
        assertEquals(112, b.measuredWidth)
        assertEquals(112, b.measuredHeight)
        assertEquals(MapButtonView.SIZE_DP, b.heightDp)
    }

    @Test fun zoomPillIs56By112DpTheWidthOfRecenter() {
        val z = ZoomPillView(context) {}
        RecordingCanvas.frameOf(z)
        assertEquals(112, z.measuredWidth)
        assertEquals(224, z.measuredHeight)
        assertEquals(ZoomPillView.HEIGHT_DP, z.heightDp)
        assertEquals(MapButtonView.SIZE_DP, ZoomPillView.WIDTH_DP)
    }

    @Test fun satellitePillIs150By52Dp() {
        val t = MapTypeButtonView(context)
        RecordingCanvas.frameOf(t)
        assertEquals(300, t.measuredWidth)
        assertEquals(104, t.measuredHeight)
        assertEquals(52, t.heightDp)
    }

    @Test fun sizeIsFixedWhateverTheParentOffers() {
        val b = MapButtonView(context, R.drawable.ic_action_zoom_in) {}
        RecordingCanvas.frameOf(b, w = 500, h = 40)
        assertEquals(112, b.measuredWidth)
        assertEquals(112, b.measuredHeight)
    }

    private fun all() = listOf(MapButtonView(context, R.drawable.ic_action_zoom_in) {}, ZoomPillView(context) {}, MapTypeButtonView(context))

    /** All our buttons change together with the host's (owner, 2026-12-26). */
    @Test fun everyButtonIsDarkByNightAndLightWithAnEdgeByDay() {
        for (b in all()) {
            assertEquals(listOf(night), RecordingCanvas.frameOf(b).roundRects.map { it.color })
            b.dark = false
            assertEquals(listOf(MapButton.DAY_BG, MapButton.DAY_EDGE), RecordingCanvas.frameOf(b).roundRects.map { it.color })
            b.dark = true
            assertEquals(listOf(night), RecordingCanvas.frameOf(b).roundRects.map { it.color })
        }
    }

    @Test fun aButtonRedrawsOnlyWhenTheColoursChange() {
        for (b in all()) {
            shadowOf(b).clearWasInvalidated()
            b.dark = true
            assertFalse("unchanged (hard rule 3)", shadowOf(b).wasInvalidated())
            b.dark = false
            assertTrue(shadowOf(b).wasInvalidated())
        }
    }

    @Test fun byDayTheLabelAndHairlineAreDark() {
        val t = MapTypeButtonView(context).apply { dark = false }
        assertEquals(MapButton.DAY_INK, RecordingCanvas.frameOf(t).texts.single().color)
        val z = ZoomPillView(context) {}.apply { dark = false }
        assertEquals(Color.argb(90, 24, 26, 28), RecordingCanvas.frameOf(z).ops.single { it.kind == "rect" }.color)
    }

    @Test fun recenterRunsItsTapAction() {
        var taps = 0
        val b = MapButtonView(context, R.drawable.ic_action_zoom_in) { taps++ }
        b.onTap()
        assertEquals(1, taps)
    }

    @Test fun zoomPillTopHalfZoomsInBottomHalfOut() {
        val steps = ArrayList<Float>()
        val z = ZoomPillView(context) { steps += it }
        RecordingCanvas.frameOf(z)
        assertEquals("zoomIn", z.tap(1f))
        assertEquals("zoomIn", z.tap(111.9f))
        assertEquals("the middle line belongs to zoom out", "zoomOut", z.tap(112f))
        assertEquals("zoomOut", z.tap(223f))
        assertEquals(listOf(1f, 1f, -1f, -1f), steps)
    }

    @Test fun zoomPillHasAHairlineBetweenItsHalves() {
        val line = RecordingCanvas.frameOf(ZoomPillView(context) {}).ops.single { it.kind == "rect" }
        assertEquals(Color.argb(90, 255, 255, 255), line.color)
        // Over the middle 60 % of the width.
        assertEquals(112 * 0.2f, line.x, 0.01f)
        assertEquals(112 * 0.6f, line.size, 0.01f)
    }

    @Test fun satellitePillNamesTheTypeATapSwitchesTo() {
        val t = MapTypeButtonView(context)
        assertEquals("Satellite", RecordingCanvas.frameOf(t).texts.single().text)
        t.satellite = true
        assertEquals("Map", RecordingCanvas.frameOf(t).texts.single().text)
    }

    @Test fun satellitePillIsDarkWithAWhiteLabel() {
        val f = RecordingCanvas.frameOf(MapTypeButtonView(context))
        assertEquals(Color.WHITE, f.texts.single().color)
        assertEquals(night, f.roundRects.single().color)
    }

    @Test fun satellitePillRedrawsOnEverySetEvenUnchanged() {
        // Pinned as built: the `satellite` setter redraws on an unchanged value. The one caller
        // (`MapSurface.satellite`, guarded in NavSession by `if (surface.satellite != …)`) only sets it on a
        // change, so hard rule 3 holds in practice; reported as a gap.
        val t = MapTypeButtonView(context)
        t.satellite = false
        shadowOf(t).clearWasInvalidated()
        t.satellite = false
        assertTrue(shadowOf(t).wasInvalidated())
    }

    @Test fun limitChangeMarkerPostsOnlyForANewValueOrAMoveOverFifteenMetres() {
        val looper = shadowOf(Looper.getMainLooper())
        val marker = LimitChangeMarker(2f)
        looper.idle()
        marker.show(30, 53.0, -1.5)
        assertFalse("the first value is posted", looper.isIdle)
        looper.idle()
        marker.show(30, 53.00005, -1.5)
        assertTrue("about 5 m of drift: no map call (hard rule 3)", looper.isIdle)
        marker.show(30, 53.0003, -1.5)
        assertFalse("about 33 m: moved", looper.isIdle)
        looper.idle()
        marker.show(40, 53.0003, -1.5)
        assertFalse("a new value at the same place", looper.isIdle)
        looper.idle()
    }

    @Test fun limitChangeMarkerClearsOnNullOrNaNAndOnlyOnce() {
        val looper = shadowOf(Looper.getMainLooper())
        val marker = LimitChangeMarker(2f)
        marker.clear()
        assertTrue("already clear: nothing posted", looper.isIdle)
        marker.show(30, 53.0, -1.5)
        looper.idle()
        marker.show(null, 53.0, -1.5)
        assertFalse(looper.isIdle)
        looper.idle()
        marker.show(30, Double.NaN, -1.5)
        assertTrue("NaN after a clear: nothing to clear again", looper.isIdle)
        marker.show(30, 53.0, -1.5)
        looper.idle()
        marker.show(30, 53.0, Double.NaN)
        assertFalse(looper.isIdle)
        looper.idle()
    }
}
