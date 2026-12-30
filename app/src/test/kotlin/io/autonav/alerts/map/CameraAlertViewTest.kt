// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.map

import android.app.Activity
import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mapbox.navigation.ui.components.R as Ui
import io.autonav.alerts.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** The camera alert on Mapbox's status view (DESIGN.md §12.1, §19.5a). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class)
class CameraAlertViewTest {
    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    // In a window, as on the car: a view outside one never runs its timer.
    private val view = CameraAlertView(MapboxPanels.context(activity, 1f, dark = false)).also(activity::setContentView)
    private val looper = shadowOf(android.os.Looper.getMainLooper())
    private val changes = mutableListOf<Long?>().also { l -> view.onChanged = { l += view.showing } }

    @Test fun itStaysForItsTimeThenGoes() {
        assertNull(view.showing)
        view.show(7, null, "Speed camera ahead", "530 yd · 50 mph", 8_000)
        looper.idleFor(Duration.ofMillis(7_900))
        assertEquals(7L, view.showing)
        looper.idleFor(Duration.ofMillis(200))
        assertNull(view.showing)
        assertEquals(listOf(7L, null), changes)
    }

    @Test fun aLaterStageStartsTheTimeAgainAndIsPlacedAgainForItsOwnText() {
        view.show(7, null, "Speed camera ahead", "530 yd", 8_000)
        looper.idleFor(Duration.ofMillis(5_000))
        view.show(7, null, "Speed camera", "310 yd", 8_000)
        looper.idleFor(Duration.ofMillis(5_000))
        assertEquals(7L, view.showing)
        assertEquals(listOf<Long?>(7L, 7L), changes)
    }

    /** Every panel's text is readable on its own background, by day and by night. */
    @Test fun thePanelColoursFollowTheCar() {
        fun light(c: Int) = androidx.core.graphics.ColorUtils.calculateLuminance(c)
        for (dark in listOf(false, true)) {
            val c = MapboxPanels.context(activity, 1f, dark)
            val plate = c.getColor(Ui.color.colorSurface)
            assertEquals("dark=$dark", dark, light(plate) < 0.1)
            for (text in listOf(Ui.color.colorOnSurface, Ui.color.colorSecondaryVariant, R.color.speed_ok, R.color.speed_over))
                assertTrue("dark=$dark ${c.resources.getResourceEntryName(text)}", androidx.core.graphics.ColorUtils.calculateContrast(c.getColor(text), plate) >= 4.5)
            // The turn card and its next-turn row (owner, 2026-12-30): Mapbox's own are dark by day too.
            for ((back, text) in listOf(
                Ui.color.mapbox_main_maneuver_background_color to Ui.color.mapbox_primary_maneuver_text_color,
                Ui.color.mapbox_main_maneuver_background_color to Ui.color.mapbox_step_distance_text_color,
                Ui.color.mapbox_main_maneuver_background_color to Ui.color.mapbox_turn_icon_color,
                Ui.color.mapbox_sub_maneuver_background_color to Ui.color.mapbox_sub_maneuver_text_color,
                Ui.color.mapbox_upcoming_maneuver_background_color to Ui.color.mapbox_primary_maneuver_text_color,
            )) {
                val name = "dark=$dark ${c.resources.getResourceEntryName(back)}"
                assertEquals(name, dark, light(c.getColor(back)) < 0.1)
                assertTrue(name, androidx.core.graphics.ColorUtils.calculateContrast(androidx.core.graphics.ColorUtils.compositeColors(c.getColor(text), c.getColor(back)), c.getColor(back)) >= 4.5)
            }
        }
    }

    @Test fun aTapSaysSoSoTheNextCardCanComeATimeoutDoesNot() {
        var tapped = 0
        view.onDismissed = { tapped++ }
        view.show(1, null, "a", "", 1_000)
        looper.idleFor(Duration.ofMillis(1_100))
        assertEquals(0, tapped)
        view.show(2, null, "b", "", 1_000)
        view.dismiss()
        assertEquals(1, tapped)
        assertNull(view.showing)
    }
}
