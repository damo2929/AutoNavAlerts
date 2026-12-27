// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0
// Joint co-developed by Damien Dye and AI assistants (Claude, Qwen3.5 4B)

package io.autonav.alerts.car.screens

import android.os.SystemClock
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.navigation.model.RoutingInfo
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import io.autonav.alerts.R
import io.autonav.alerts.diag.EventLog
import io.autonav.alerts.map.MapSurface
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Makes the host say how much of the screen our map gets (DESIGN.md §8 "The car centres itself" 1;
 * owner, 2026-10-27: "on connect open and close the route planner"): Android Auto 18.0 often sends no
 * visible area to the first map screen, and does once a template with a left card goes up. Pushed by
 * `NavSession` when none came: the route planner's template, loading, with no destination and no route
 * request. Pops itself on the host's report or after [MAX_MS]. Main thread. Hard rule 13; its own card
 * never teaches the map panel ([MapSurface.probeEndsAt]).
 */
class LayoutProbeScreen(carContext: CarContext, private val surface: MapSurface, private val eventLog: EventLog) : Screen(carContext) {
    private var closed = false

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) {
                surface.probeEndsAt = Long.MAX_VALUE
                surface.onAreaReport = { lifecycleScope.launch { close("report") } }
                lifecycleScope.launch { delay(MAX_MS); close("timeout") }
            }

            // However it goes (popped by the driver too), reports count again afterwards.
            override fun onDestroy(owner: LifecycleOwner) {
                surface.onAreaReport = null
                if (surface.probeEndsAt == Long.MAX_VALUE) surface.probeEndsAt = SystemClock.elapsedRealtime() + LATE_MS
            }
        })
    }

    private fun close(why: String) {
        if (closed) return
        closed = true
        eventLog.record(EventLog.Channel.NAV, "Map", "layout probe closed ($why)")
        if (screenManager.top === this) screenManager.pop() else screenManager.remove(this)
    }

    /** The map's own template with its turn card loading: a left card, which makes the host report the areas. */
    override fun onGetTemplate(): Template =
        NavigationTemplate.Builder()
            .setActionStrip(ActionStrip.Builder().addAction(CarUi.action(carContext, R.drawable.ic_action_search) {}).build())
            .setNavigationInfo(RoutingInfo.Builder().setLoading(true).build())
            .build()

    companion object {
        /** The longest the probe stays up when no report comes. */
        const val MAX_MS = 250L
        /** How long after the probe closes a report still counts as its card (the host can answer late). */
        const val LATE_MS = 1_000L
        /** The waits before each ask while no visible area has been reported. */
        val WAITS_MS = longArrayOf(500, 3_000, 10_000)
    }
}
