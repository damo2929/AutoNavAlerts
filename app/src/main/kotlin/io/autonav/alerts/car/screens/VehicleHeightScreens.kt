// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.car.screens

import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ItemList
import androidx.car.app.model.SearchTemplate
import androidx.car.app.model.Template
import androidx.lifecycle.lifecycleScope
import io.autonav.alerts.car.CarScreenHost
import io.autonav.alerts.core.poi.BridgeHeight
import io.autonav.alerts.phone.heightText
import io.autonav.alerts.settings.AppSettings
import io.autonav.alerts.core.alerts.Units
import io.autonav.alerts.settings.Vehicles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Above this the car is moving (the engine's own "stopped" mark, DESIGN.md §11). */
private const val MOVING_MPS = 1.0

/** Whether the car is moving now, by the engine's last fix. */
internal fun CarScreenHost.moving(): Boolean = (deps.alerts().lastFix.value?.speedMps ?: 0.0) > MOVING_MPS

/**
 * Closes this page once the car moves, saying [why] when given: for pages only meant for a parked car (DESIGN.md §8
 * "POI layers", §6.5a). Posted, not run at once (lifecycleScope is Main.immediate): with the car already moving it
 * would run before the push, and there would be no page to remove yet.
 */
internal fun Screen.closeOnMoving(session: CarScreenHost, why: String? = null) {
    lifecycleScope.launch(Dispatchers.Main) {
        session.deps.alerts().lastFix.first { it != null && it.speedMps > MOVING_MPS }
        why?.let { CarToast.makeText(carContext, it, CarToast.LENGTH_SHORT).show() }
        screenManager.remove(this@closeOnMoving)
    }
}

/**
 * Asks how tall a vehicle seen for the first time is (DESIGN.md §6.5a, owner 2026-12-30), in feet and inches or in metres.
 * `NavSession` pushes it over the clear map while the car is still and no route runs; it closes when the car moves, and
 * is asked again at the next connection. [inUse] is the settings as it opened. One template, never re-sent (hard rule 3).
 * Main thread.
 */
class NewVehicleScreen(carContext: CarContext, private val session: CarScreenHost, private val inUse: AppSettings) : Screen(carContext) {
    init { closeOnMoving(session) }

    override fun onGetTemplate(): Template {
        val list = ItemList.Builder()
        // The driver's own unit first.
        Units.entries.sortedByDescending { it == inUse.heightIn }.forEach { u ->
            list.addItem(CarUi.row(heightUnitName(u), "Include a roof box or bikes") { screenManager.push(HeightEntryScreen(carContext, session, u, inUse.heightIn)) })
        }
        inUse.vehicleHeightCm.takeIf { it > 0 }?.let { cm ->
            list.addItem(CarUi.row("Same as now: ${heightText(cm, inUse.heightIn)}") { saveHeight(session, cm, inUse.heightIn) })
        }
        list.addItem(CarUi.row("Don't ask for this vehicle", "No low-bridge alerts in it") { saveHeight(session, 0, inUse.heightIn) })
        val name = inUse.vehicles.current.orEmpty().ifEmpty { "vehicle" }
        return CarUi.list(CarUi.header("How tall is your $name?"), list.build())
    }
}

/** How a height is asked for in [units] (DESIGN.md §6.5a), in the car and on the phone. */
internal fun heightUnitName(units: Units) = if (units == Units.METRIC) "Metres" else "Feet and inches"

/**
 * The typed height in [units] (DESIGN.md §6.5a): what was understood is shown, converted to [shownIn], as the row that saves it. The host blocks
 * its keyboard while driving, and the page closes when the car moves. Re-sent only as the text changes (hard rule 3).
 * Main thread.
 */
class HeightEntryScreen(carContext: CarContext, private val session: CarScreenHost, private val units: Units, private val shownIn: Units) : Screen(carContext) {
    private var typed = ""

    init { closeOnMoving(session) }

    override fun onGetTemplate(): Template {
        val metric = units == Units.METRIC
        val cm = BridgeHeight.typedCm(typed, metric)
        val list = ItemList.Builder()
        when {
            cm != null -> list.addItem(CarUi.row("Save ${heightText(cm, shownIn)}", heightText(cm, units).takeIf { units != shownIn }) { saveHeight(session, cm, shownIn) })
            typed.isBlank() -> list.setNoItemsMessage(if (metric) "Type the height in metres, like 1.62" else "Type feet, a space, then inches, like 5 4")
            else -> list.setNoItemsMessage("Type a height from ${heightText(100, units)} to ${heightText(600, units)}")
        }
        return SearchTemplate.Builder(object : SearchTemplate.SearchCallback {
            override fun onSearchTextChanged(searchText: String) = show(searchText)
            override fun onSearchSubmitted(searchText: String) = show(searchText)
        })
            .setHeaderAction(Action.BACK)
            .setSearchHint(heightUnitName(units))
            .setShowKeyboardByDefault(true)
            .setItemList(list.build())
            .build()
    }

    private fun show(text: String) {
        if (text == typed) return
        typed = text
        invalidate()
    }
}

/** Keeps [cm] (0 for none) for the connected vehicle and goes back to the map, saying what was saved in [units]. */
private fun Screen.saveHeight(session: CarScreenHost, cm: Int, units: Units) {
    lifecycleScope.launch {
        session.deps.settings().update { Vehicles.withHeight(it, cm) }
        CarToast.makeText(carContext, if (cm > 0) "Vehicle height: ${heightText(cm, units)}" else "No height kept for this vehicle", CarToast.LENGTH_SHORT).show()
        screenManager.popToRoot()
    }
}
