// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.car.screens

import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.ItemList
import androidx.car.app.model.Template
import io.autonav.alerts.car.CarScreenHost
import io.autonav.alerts.nav.TrafficReport

/**
 * Traffic and road reports to Mapbox (DESIGN.md §19.5b): one tap sends one, for the place where the map's button was
 * pressed, and goes back to the map. Never a camera report (hard rule 8). One template, never re-sent (hard rule 3).
 * Main thread.
 */
@OptIn(com.mapbox.navigation.base.ExperimentalPreviewMapboxNavigationAPI::class)
class TrafficReportScreen(carContext: CarContext, private val session: CarScreenHost) : Screen(carContext) {
    private val place = session.deps.mapbox().reportPlace()

    override fun onGetTemplate(): Template {
        val list = ItemList.Builder()
        TrafficReport.entries.forEach { r ->
            list.addItem(CarUi.row(r.title) {
                val sent = session.deps.mapbox().report(r, place)
                CarToast.makeText(carContext, if (sent) "Reported to Mapbox: ${r.title.removeSuffix(" here").lowercase()}" else "Couldn't report it. Navigation isn't running.", CarToast.LENGTH_LONG).show()
                screenManager.pop()
            })
        }
        return CarUi.list(CarUi.header("Tell Mapbox about this road"), list.build())
    }
}
