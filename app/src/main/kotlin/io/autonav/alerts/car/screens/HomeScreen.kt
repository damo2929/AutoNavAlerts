// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.car.screens

import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.MessageInfo
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import io.autonav.alerts.R
import io.autonav.alerts.car.CarScreenHost
import io.autonav.alerts.nav.NavFeed
import io.autonav.alerts.nav.NavState
import io.autonav.alerts.nav.NavUnavailable
import io.autonav.alerts.nav.StopReason
import io.autonav.alerts.reports.toSnapshot
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.launch

/**
 * The map screen: free drive, or guidance with turn cards (DESIGN.md §8). Action strip:
 * Search · Report · More (recents are in Search). The turn, the trip and Stop are Mapbox's own
 * views on the map (§19.5a), and arrival ends guidance by itself
 * (§9.3). The host's trip feed is the session's `TripPublisher`, not this screen's (§9.3), so it
 * never stalls while another screen is up.
 *
 * It is the root screen for the whole session: `NavSession.onCreateScreen` creates it and every
 * other screen is pushed over it, so `popToRoot()` always lands on the map. A
 * `NavigationTemplate`, which keeps the map (our surface) behind it. All on the main thread (the collector runs on `lifecycleScope`).
 *
 * Hard rules it upholds: one element per job (rule 2): one stop, beside the trip, no message card for the
 * next camera (the banner on the map is the only alert surface, §12.1), zoom and recenter only on
 * the host's strip when the surface can't take taps; and no shake (rule 3): the template is
 * re-sent only when what the host's cards display has changed, never
 * on every turn-by-turn update.
 */
class HomeScreen(carContext: CarContext, private val session: CarScreenHost) : Screen(carContext), DefaultLifecycleObserver {
    private val deps get() = session.deps
    private var guiding = false
    /** Our buttons on the map take taps, the Stop X included; below that Stop, zoom and recenter are on the host's strips (§8). */
    private val surfaceTaps get() = CarUi.surfaceTakesTaps(carContext)
    /** Why navigation can't run (not logged in, no permission), shown as the set-up message card. */
    private var unavailable: NavUnavailable? = null
    private var lastInvalidate = 0L
    /** What the last sent template showed (guiding and unavailable). */
    private var shownKey: String? = null
    private var pendingInvalidate: Job? = null

    init {
        lifecycle.addObserver(this)
    }

    /** Collects the turn-by-turn feed, the guiding flag and whether navigation can run for the life of the screen. */
    override fun onCreate(owner: LifecycleOwner) {
        combine(NavFeed.navInfo, deps.guidance().guiding, deps.mapbox().unavailable) { info, g, u ->
            guiding = g
            unavailable = u
            session.surface.guiding = g
            session.surface.rerouting = g && info?.navState == NavState.REROUTING
            // Only when what the template shows changes (DESIGN.md §8, no shake).
            val key = "$g|$u"
            if (key != shownKey) {
                shownKey = key
                invalidateThrottled()
            }
        }.launchIn(lifecycleScope)
        lifecycleScope.launch { deps.mapbox().ensure(); invalidateThrottled() }
        session.surface.onStopTap = ::stop
        session.surface.onReportTap = ::reportTraffic
        // The map is under every screen: its buttons are Home's only while Home is on top.
        session.surface.onSearchTap = { if (screenManager.top === this) openSearch() }
        session.surface.onMoreTap = { if (screenManager.top === this) openMore() }
        // The host's button is sent another way on a narrow map ([actionStrip]).
        session.surface.onNarrow = { invalidateThrottled() }
        session.surface.onCameraReportTap = { if (screenManager.top === this) openReport() }
    }

    /** The driver's one way to end a route (DESIGN.md §8, §9.3; owner, 2026-10-27). */
    private fun stop() = deps.guidance().stopGuidance(StopReason.DRIVER)

    // At most one re-send a second, and only for a change the collector has already found: a burst
    // of changed updates is folded into one re-send with the newest content, never dropped.
    private fun invalidateThrottled() {
        val now = System.currentTimeMillis()
        if (now - lastInvalidate >= 1_000) {
            lastInvalidate = now
            invalidate()
        } else if (pendingInvalidate?.isActive != true) {
            pendingInvalidate = lifecycleScope.launch {
                delay(1_000 - (now - lastInvalidate))
                lastInvalidate = System.currentTimeMillis()
                invalidate()
            }
        }
    }

    /**
     * The `NavigationTemplate`: the buttons along the top, and the set-up message when navigation can't run.
     */
    override fun onGetTemplate(): Template {
        val b = NavigationTemplate.Builder()
            .setActionStrip(actionStrip())
            .setMapActionStrip(
                // From car API 5 the map gets taps (onClick), so zoom and recenter are our own buttons
                // down the right (DESIGN.md §8); Pan stays for rotary cars.
                ActionStrip.Builder()
                    .addAction(Action.PAN)
                    .apply {
                        if (!surfaceTaps) {
                            addAction(CarUi.action(carContext, R.drawable.ic_action_zoom_in) { session.surface.zoom(1f) })
                            addAction(CarUi.action(carContext, R.drawable.ic_action_zoom_out) { session.surface.zoom(-1f) })
                            addAction(CarUi.action(carContext, R.drawable.ic_action_recenter) { session.surface.recenter() })
                        }
                    }
                    .build(),
            )
            // Pan mode is handled on the surface (onScroll turns follow off, §8 "Gestures"); the host
            // only needs a listener to offer Pan at all.
            .setPanModeListener { }

        // Told before the template goes out: the host's report that follows is read against it (DESIGN.md §8).
        session.surface.homeCard = unavailable != null
        // While guiding, the turn, the trip and Stop are Mapbox's own views on the map (§19.5a), so no card of the host's.
        unavailable?.let {
            b.setNavigationInfo(
                MessageInfo.Builder(carContext.getString(R.string.car_setup_title))
                    .setText(setupText(it))
                    .setImage(CarUi.icon(carContext, R.drawable.ic_action_report))
                    .build(),
            )
        }
        return b.build()
    }

    // What the driver can do about it, on the phone: the car screen never asks for a log-in itself (§13).
    private fun setupText(u: NavUnavailable) = when (u) {
        NavUnavailable.NOT_LOGGED_IN -> "Log in to Mapbox in the phone app's Settings."
        NavUnavailable.LOCATION_PERMISSION -> "Allow location access in the phone app."
        NavUnavailable.UNKNOWN -> "Navigation isn't available right now."
    }

    // Every action here is persistent: the user wants the top-right buttons always on screen, not
    // faded out after a few seconds (DESIGN.md §8).
    /**
     * Search · Report · More (DESIGN.md §8). Recents are in Search (owner, 2026-12-30). Stop is on the map beside the trip
     * (§19.5a); below car API 5, where the map takes no taps, it is here while a route is set.
     */
    private fun actionStrip(): ActionStrip {
        // Search and Report are our own buttons beside it: the host colours only one of its own (§8 "Action strip").
        // On a narrow map the host puts a primary one over the bottom row and shows another nowhere, so ours is on the map (§8).
        if (surfaceTaps) return ActionStrip.Builder().addAction(
            if (session.surface.narrow) CarUi.action(carContext, R.drawable.ic_action_more, persistent = true, onClick = ::openMore)
            else CarUi.dayNightAction(carContext, R.drawable.ic_action_more, ::openMore),
        ).build()
        val buttons = listOfNotNull(
            R.drawable.ic_action_search to ::openSearch,
            R.drawable.ic_action_add_camera to ::openReport,
            (R.drawable.ic_action_close to ::stop).takeIf { guiding },
            R.drawable.ic_action_more to ::openMore,
        )
        return ActionStrip.Builder().apply { buttons.forEach { (res, onClick) -> addAction(CarUi.action(carContext, res, persistent = true, onClick = onClick)) } }.build()
    }

    private fun openMore() = screenManager.push(MoreScreen(carContext, session))

    private fun openSearch() = screenManager.push(SearchScreen(carContext, session))

    /** Traffic and road reports to Mapbox (§19.5b); the button is there only while sharing with Mapbox is on. */
    private fun reportTraffic() {
        if (screenManager.top !== this) return
        screenManager.push(TrafficReportScreen(carContext, session))
    }

    /**
     * The camera button (DESIGN.md §8.5): takes position, speed, direction and the best-known speed limit at the moment
     * of the tap, then asks which camera it is; nothing is saved without an answer. Review and Send are phone-only.
     */
    private fun openReport() {
        val fix = deps.alerts().lastFix.value ?: return CarToast.makeText(carContext, "Waiting for a GPS fix", CarToast.LENGTH_SHORT).show()
        // Everything is captured at the moment of the tap (§8.5 step 1), before any screen or coroutine.
        val snap = fix.toSnapshot()
        val (limit, source) = session.currentLimit()
        // Only cameras a report can be about: never a crossing, a bridge or OpenStreetMap's, which PocketGPSWorld doesn't have (§6.8).
        val candidates = deps.alerts().nearby.value.filter { it.set.source.isOwnCamera }.map { it.poi.id to (it.poi.lat to it.poi.lon) }
        // The camera this report is about, for "not there" or "seen again": the one being alerted
        // (last 20 s), else one just passed; none for a new site.
        val related = deps.alerts().active.value?.takeIf { System.currentTimeMillis() - it.timeMs < 20_000 }?.poiId?.takeIf { id -> candidates.any { it.first == id } }
            ?: deps.reports().justPassed(fix, candidates)
        screenManager.push(CameraTypeScreen(carContext, session, CameraCapture(snap, limit, source, related)))
    }
}
