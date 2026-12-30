// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.car.screens

import android.app.Application
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.SearchTemplate
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.autonav.alerts.alerts.MarkerState
import io.autonav.alerts.core.alerts.Fix
import io.autonav.alerts.settings.AppSettings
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
    private fun MessageTemplate.titles() = actions.map { it.title.toString() }

    @Test fun sameHeightKeepsItForTheNewVehicle() {
        val t = ask(AppSettings(vehicleHeightCm = 163)).onGetTemplate() as MessageTemplate
        assertEquals("New vehicle: Example Wagon", t.header!!.title.toString())
        assertEquals(listOf("Enter height", "Same: 5ft 4in"), t.titles())
        t.actions[1].tap()
        rig.awaitUntil { !now().vehicles.needsHeight }
        assertEquals(163, now().vehicleHeightCm)
        rig.awaitUntil { rig.screens.top !is NewVehicleScreen }
    }

    @Test fun notNowLeavesItToBeAskedAgain() {
        val t = ask(AppSettings()).onGetTemplate() as MessageTemplate
        assertEquals(listOf("Enter height", "Not now"), t.titles())
        t.actions[1].tap()
        rig.idle()
        assertFalse(rig.screens.top is NewVehicleScreen)
        assertTrue(now().vehicles.needsHeight)
    }

    @Test fun aTypedHeightIsShownThenSaved() {
        ask(AppSettings())
        val entry = HeightEntryScreen(rig.car, rig.host).also { rig.start(it) }
        fun template() = entry.onGetTemplate() as SearchTemplate
        fun rows() = template().itemList!!.items.map { it as androidx.car.app.model.Row }
        assertEquals("Don't ask for this vehicle", rows().single().title.toString())
        template().searchCallbackDelegate.sendSearchTextChanged("99 9", done)
        rig.idle()
        assertTrue("not a height: nothing to save", rows().isEmpty())
        template().searchCallbackDelegate.sendSearchTextChanged("8 6", done)
        rig.idle()
        assertEquals("Save 8ft 6in", rows().single().title.toString())
        rows().single().tap()
        rig.awaitUntil { now().vehicles.heights["Example Wagon"] == 259 }
        assertEquals(259, now().vehicleHeightCm)
    }

    @Test fun itClosesWhenTheCarMoves() {
        ask(AppSettings())
        rig.deps.coordinator.privateFlow<MarkerState>("_markers").value = MarkerState(lastFix = Fix(52.5, -1.5, 3.0, null, 0L))
        rig.awaitUntil { rig.screens.top !is NewVehicleScreen }
        assertTrue(now().vehicles.needsHeight)
    }
}
