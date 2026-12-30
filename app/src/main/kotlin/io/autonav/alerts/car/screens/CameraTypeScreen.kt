// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.car.screens

import androidx.car.app.AppManager
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.ItemList
import androidx.car.app.model.Template
import androidx.car.app.versioning.CarAppApiLevels
import androidx.lifecycle.lifecycleScope
import io.autonav.alerts.App
import io.autonav.alerts.R
import io.autonav.alerts.car.CarScreenHost
import io.autonav.alerts.core.geo.Geo
import io.autonav.alerts.data.LimitSource
import io.autonav.alerts.data.ReportKind
import io.autonav.alerts.phone.compass
import io.autonav.alerts.reports.ReportSnapshot
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** What was known at the moment the camera button was pressed (DESIGN.md §8.5 step 1), held until a type is picked. */
class CameraCapture(val snap: ReportSnapshot, val limit: Int?, val limitSource: LimitSource, val relatedPoiId: Long?)

/**
 * Which camera was it (DESIGN.md §8.5 step 2): Fixed, Mobile or Specs. A pick saves [capture] with that type for review on
 * the phone and goes back to the map; Back, or [WAIT_MS] with no pick, saves nothing. Never a review or a Send (hard rule
 * 8). One template, never re-sent (hard rule 3). Main thread; the database work is Room's.
 */
class CameraTypeScreen(carContext: CarContext, private val session: CarScreenHost, private val capture: CameraCapture) : Screen(carContext) {
    private var picked = false

    init {
        lifecycleScope.launch {
            delay(WAIT_MS)
            if (picked) return@launch
            picked = true
            CarToast.makeText(carContext, "Camera not saved: no type picked.", CarToast.LENGTH_LONG).show()
            screenManager.pop()
        }
    }

    override fun onGetTemplate(): Template {
        val list = ItemList.Builder()
        TYPES.forEach { (kind, title) -> list.addItem(CarUi.row(title) { save(kind, title) }) }
        return CarUi.list(CarUi.header("Which camera?"), list.build())
    }

    private fun save(kind: ReportKind, title: String) {
        if (picked) return
        picked = true
        val reports = session.deps.reports()
        // From the app's scope: this screen is about to go.
        App.appScope.launch {
            val id = reports.capture(kind, capture.snap, capture.limit, capture.limitSource, capture.relatedPoiId)
            // The new "My reports" marker stays quiet until the car is 300 m away (§8.5), or it would alert at once.
            reports.localPoiOf(id)?.let { session.deps.alerts().quietHere(it) }
            carContext.mainExecutor.execute { saved(id, title) }
        }
        screenManager.pop()
    }

    /** What was saved, over the map, with Undo for 5 s (§8.5 step 3); a toast without it on hosts below car API 5. */
    private fun saved(id: Long, title: String) {
        val mph = capture.snap.speedMps / Geo.MPS_PER_MPH
        val speed = if (session.imperial) "%.0f mph".format(mph) else "%.0f km/h".format(mph * Geo.KMH_PER_MPH)
        val way = capture.snap.heading?.let { ", heading ${compass(it.roundToInt())}" }.orEmpty()
        val text = "$title camera saved"
        if (carContext.carAppApiLevel < CarAppApiLevels.LEVEL_5) return CarToast.makeText(carContext, "$text: $speed$way", CarToast.LENGTH_LONG).show()
        // Its own id range, clear of the POI alert ids (`NavSession.showCarAlert` uses poiId % 100 000).
        val alertId = 900_000 + (id % 1000).toInt()
        val am = carContext.getCarService(AppManager::class.java)
        am.showAlert(CarUi.alert(alertId, text, 5_000, icon = CarUi.icon(carContext, R.drawable.ic_action_add_camera), subtitle = "$speed$way", actions = arrayOf("Undo" to {
            App.appScope.launch { session.deps.reports().undo(id) }
            am.dismissAlert(alertId)
        })))
    }

    companion object {
        /** The owner's three (2026-12-30); PocketGPSWorld calls average speed cameras Specs. */
        val TYPES = listOf(ReportKind.NEW_FIXED to "Fixed", ReportKind.MOBILE_SEEN to "Mobile", ReportKind.NEW_AVERAGE to "Specs")
        const val WAIT_MS = 20_000L
    }
}
