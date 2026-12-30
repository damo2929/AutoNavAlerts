// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.car.screens

import android.app.Application
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.SearchTemplate
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.autonav.alerts.alerts.MarkerState
import io.autonav.alerts.core.alerts.Fix
import io.autonav.alerts.core.alerts.Units
import io.autonav.alerts.settings.AppSettings
import io.autonav.alerts.settings.HeightUnits
import io.autonav.alerts.settings.Vehicles
import io.autonav.alerts.testing.CarScreenRig
import io.autonav.alerts.testing.privateFlow
import io.autonav.alerts.testing.tap
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The new-vehicle height question (DESIGN.md §6.5a): its buttons, typed entry, saving for that vehicle, closing on the move. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class)
class VehicleHeightScreensTest {
    private val rig = CarScreenRig()
    private val done = object : androidx.car.app.OnDoneCallback {}
    private fun now() = runBlocking { rig.deps.store.current() }

    private fun ask(before: AppSettings): NewVehicleScreen {
        rig.settings { Vehicles.connected(before, "Example Wagon") }
        rig.root()
        return NewVehicleScreen(rig.car, rig.host, now()).also { rig.start(it) }
    }
    private fun NewVehicleScreen.rows() = (onGetTemplate() as ListTemplate).singleList!!.items.map { it as Row }
    private fun List<Row>.titles() = map { it.title.toString() }

    @Test fun sameHeightKeepsItForTheNewVehicle() {
        val s = ask(AppSettings(vehicleHeightCm = 163))
        assertEquals("How tall is your Example Wagon?", (s.onGetTemplate() as ListTemplate).header!!.title.toString())
        assertEquals(listOf("Feet and inches", "Metres", "Same as now: 5ft 4in", "Don't ask for this vehicle"), s.rows().titles())
        s.rows()[2].tap()
        rig.awaitUntil { !now().vehicles.needsHeight }
        assertEquals(163, now().vehicleHeightCm)
        rig.awaitUntil { rig.screens.top !is NewVehicleScreen }
    }

    @Test fun theAppsUnitsComeFirstAndNoHeightMeansNoSame() {
        assertEquals(listOf("Metres", "Feet and inches", "Don't ask for this vehicle"), ask(AppSettings(units = Units.METRIC)).rows().titles())
    }

    @Test fun heightsAreShownInTheDriversOwnUnit() {
        val s = AppSettings(vehicleHeightCm = 163, heightUnits = HeightUnits.METRES)
        assertEquals("mph, but heights in metres", listOf("Metres", "Feet and inches", "Same as now: 1.63 m", "Don't ask for this vehicle"), ask(s).rows().titles())
        assertEquals(Units.IMPERIAL, AppSettings(units = Units.METRIC, heightUnits = HeightUnits.FEET).heightIn)
        assertEquals(Units.METRIC, AppSettings(units = Units.METRIC).heightIn)
    }

    @Test fun notAskingAgainLeavesItWithoutAHeight() {
        ask(AppSettings(vehicleHeightCm = 163)).rows().last().tap()
        rig.awaitUntil { !now().vehicles.needsHeight }
        assertEquals(0, now().vehicleHeightCm)
    }

    @Test fun eitherUnitCanBeTypedWhateverTheAppUses() {
        // Shown in feet and inches, whichever it is typed in.
        for ((row, text, typed) in listOf(Triple(1, "2.59", listOf("2.59 m")), Triple(0, "8 6", emptyList()))) {
            ask(AppSettings()).rows()[row].tap()
            rig.idle()
            val entry = rig.screens.top as HeightEntryScreen
            fun template() = entry.onGetTemplate() as SearchTemplate
            fun rows() = template().itemList!!.items.map { it as Row }
            assertTrue("nothing to save yet", rows().isEmpty())
            template().searchCallbackDelegate.sendSearchTextChanged("99 9", done)
            rig.idle()
            assertTrue("not a height", rows().isEmpty())
            template().searchCallbackDelegate.sendSearchTextChanged(text, done)
            rig.idle()
            assertEquals("Save 8ft 6in", rows().single().title.toString())
            assertEquals("the typed unit too, when it differs", typed, rows().single().texts.map { it.toString() })
            rows().single().tap()
            rig.awaitUntil { now().vehicles.heights["Example Wagon"] == 259 }
            assertEquals(259, now().vehicleHeightCm)
        }
    }

    @Test fun itClosesWhenTheCarMoves() {
        ask(AppSettings())
        rig.deps.coordinator.privateFlow<MarkerState>("_markers").value = MarkerState(lastFix = Fix(52.5, -1.5, 3.0, null, 0L))
        rig.awaitUntil { rig.screens.top !is NewVehicleScreen }
        assertTrue(now().vehicles.needsHeight)
    }
}
