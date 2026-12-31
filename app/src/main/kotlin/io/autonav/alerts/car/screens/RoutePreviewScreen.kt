// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.car.screens

import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarText
import android.text.SpannableString
import android.text.Spanned
import androidx.car.app.model.DistanceSpan
import androidx.car.app.model.DurationSpan
import androidx.car.app.model.ItemList
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.RoutePreviewNavigationTemplate
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import io.autonav.alerts.App
import io.autonav.alerts.BuildConfig
import io.autonav.alerts.R
import io.autonav.alerts.car.CarScreenHost
import io.autonav.alerts.diag.EventLog
import io.autonav.alerts.nav.CarDataSource
import io.autonav.alerts.nav.Destination
import io.autonav.alerts.settings.FuelType
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Route preview with ETA and distance, then Go (DESIGN.md §8). Uses RoutePreviewNavigationTemplate,
 * deprecated in Car App 1.7 in favour of MapWithContentTemplate, which needs car API level 7; the
 * older template keeps the preview working on older head units.
 *
 * Back (the header's `Action.BACK`, the error screen's Back, or the session ending with the
 * preview up) reaches `onDestroy`, which abandons the preview unless Go was pressed: the
 * destination and its route are cleared, or while guiding the guided route is put back (§8). While the screen is on screen `MapSurface.previewShowing`
 * is set, so the camera stays on the route overview (§8).
 *
 * Pushed by Search, Recents, Contacts, the place detail and a navigate intent (§9.1), always with
 * a resolved [destination]; it pops to the root on Go. The rows are up to three routes
 * with their traffic, the Go button names the selected
 * one, and the map draws it. Main thread
 * (`lifecycleScope`); `GuidanceController` asks Mapbox for the routes off it.
 *
 * Hard rule 2: the one Go is the host's navigate action; there is no Stop here
 * either. The template is re-sent on load, on a selection and on error only (hard rule 3).
 */
@Suppress("DEPRECATION")
class RoutePreviewScreen(
    carContext: CarContext,
    private val session: CarScreenHost,
    private var destination: Destination,
) : Screen(carContext), DefaultLifecycleObserver {
    private val deps get() = session.deps
    /** Why the destination couldn't be set, shown in place of the preview. */
    private var error: String? = null
    private var loading = true
    /** Go was pressed: the preview must not be abandoned in `onDestroy`. */
    private var started = false

    init {
        lifecycle.addObserver(this)
        // The route is asked for at once, while the host shows the loading preview; Back during this
        // still reaches onDestroy, which clears a route that finishes afterwards (§8, code review 2026-10-23).
        lifecycleScope.launch {
            // Named first, so the arrival message and the recent say where it is too (§8.2).
            destination = deps.places().named(destination)
            error = deps.guidance().setDestination(destination)
            loading = false
            invalidate()
            checkRoutes()
        }
    }

    /** The low bridges (DESIGN.md §6.5 "Warned on the route preview") and charging zones (§6.6) on each route, in words. */
    @Volatile private var warnings: List<List<RouteWarning>> = emptyList()

    /**
     * Checks every route for low bridges and charging zones, and shows them on its row, so the driver can choose
     * by them (owner, 2026-12-31). Run once the routes are there and again after the driver picks another.
     */
    private suspend fun checkRoutes() {
        val now = routeWarnings(deps, deps.guidance().previewPoints())
        if (now != warnings) { warnings = now; invalidate() }
        // The row has one line and Android Auto cuts it off, so more than one thing is also told in full (§6.6).
        val sel = deps.guidance().selected.value
        val all = told(sel)
        if (all.size > 1 && warnings.getOrNull(sel)?.isNotEmpty() == true) CarToast.makeText(carContext, "On this route: " + all.joinToString(". ") { it.text }, CarToast.LENGTH_LONG).show()
    }

    /** All there is to say of route [i], what could cost the driver first: the line may be cut off (§6.6). */
    private fun told(i: Int): List<RouteWarning> =
        warnings.getOrNull(i).orEmpty() + listOfNotNull(deps.guidance().choices.value.getOrNull(i)?.note?.let { RouteWarning(it, it, it) })

    /** On screen: the map shows the whole route (§19.5). */
    override fun onStart(owner: LifecycleOwner) {
        session.surface.previewShowing = true
        showing = this
    }

    /** Hidden (another screen over it, or leaving): the map follows the car again. */
    override fun onStop(owner: LifecycleOwner) {
        session.surface.previewShowing = false
        if (showing === this) showing = null
    }

    /** Leaving for good: without Go, the preview is abandoned (the route goes, or the guided one is put back). */
    override fun onDestroy(owner: LifecycleOwner) {
        // Hidden for good: the same stand-down as onStop.
        onStop(owner)
        // Back, or the session ending, without Go: the preview's route goes; while guiding, the
        // guided route is put back (DESIGN.md §8, owner 2026-10-13).
        if (!started) deps.guidance().abandonPreview()
    }

    /**
     * The error message, the loading preview, "Couldn't find a route there", or the preview with
     * a row for each route (§8.3a) and Go.
     */
    override fun onGetTemplate(): Template {
        error?.let { return message(it) }
        val b = RoutePreviewNavigationTemplate.Builder().setHeader(CarUi.header(destination.title))
        if (loading) return b.setLoading(true).build()
        val choices = deps.guidance().choices.value
        if (choices.isEmpty()) return message("Couldn't find a route there")
        val items = ItemList.Builder()
        // The fastest and the alternatives (DESIGN.md §8.3a, §19.6): the driver picks; the map shows the selected one first.
        // Android Auto allows no button on a route row, so the one Go names the selected route
        // and the rows say which is selected (DESIGN.md §8.3a).
        val sel = deps.guidance().selected.value.coerceIn(0, choices.size - 1)
        choices.forEachIndexed { i, c ->
            // A green tick on the selected route, an empty circle on the other: clear before Go.
            val icon = if (choices.size == 1) null else routeIcon(selected = i == sel)
            // The card's width is the host's; keep the text short so it wraps less: the route's
            // name goes on the title line beside the time, the traffic on the line below.
            // What the driver should know of it, before its queues: low bridges, charging zones, and what couldn't be avoided (§6.5, §6.6, §19.6).
            val warning = told(i).takeIf { it.isNotEmpty() }?.let(::warningLine)
            items.addItem(routeRow(c.route.seconds, c.route.meters, routeTraffic(c.route), icon, title = " · ${c.label}", second = warning ?: routeQueue(c.route)?.let(CarText::create)))
        }
        items.setSelectedIndex(sel)
        items.setOnSelectedListener { i ->
            if (!deps.guidance().select(i)) CarToast.makeText(carContext, "Couldn't switch to that route", CarToast.LENGTH_SHORT).show()
            invalidate()
            lifecycleScope.launch { checkRoutes() }
        }
        b.setItemList(items.build())
        b.setNavigateAction(
            Action.Builder().setTitle(goTitle()).setOnClickListener { start(simulate = false) }.build(),
        )
        // Debug builds only: the bench's simulated drive along the route (AGENTS.md §4). Never in a release.
        if (BuildConfig.DEBUG) {
            b.setActionStrip(ActionStrip.Builder().addAction(CarUi.textAction("Simulate") { start(simulate = true) }).build())
        }
        return b.build()
    }

    /** [text] under the destination's header with a Back action: the error, or no route found. */
    private fun message(text: String): Template =
        MessageTemplate.Builder(text).setHeader(CarUi.header(destination.title)).addAction(CarUi.textAction("Back") { screenManager.pop() }).build()

    /** The host requires a duration or distance span on every route row (it throws otherwise). */
    private fun routeRow(
        seconds: Int, meters: Int, extra: String, icon: androidx.car.app.model.CarIcon? = null, title: String = "", second: CarText? = null,
    ): Row {
        // The spans replace the first character with the host's own formatted duration / distance,
        // so the time and distance render in the car's style and units.
        val title = SpannableString("  $title").apply { setSpan(DurationSpan.create(seconds.toLong()), 0, 1, Spanned.SPAN_INCLUSIVE_INCLUSIVE) }
        val text = SpannableString("  $extra").apply {
            setSpan(DistanceSpan.create(io.autonav.alerts.car.TripMapper(carContext, session.imperial).distance(meters)), 0, 1, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        }
        return Row.Builder().setTitle(CarText.create(title)).addText(CarText.create(text))
            .apply { second?.let { addText(it) }; icon?.let(::setImage) }.build()
    }

    /** "Go", or with several routes "Go · Fastest" / "Go · Energy-efficient" / "Go · Via A38", so it's clear which one Go uses. */
    private fun goTitle(): String {
        val go = carContext.getString(R.string.car_go)
        val choices = deps.guidance().choices.value
        val c = choices.getOrNull(deps.guidance().selected.value)?.takeIf { choices.size >= 2 } ?: return go
        return "$go · ${c.short}"
    }

    /**
     * The tick / circle drawn here as a bitmap, coloured: a resource icon is loaded by the host from
     * its own copy of our resources, which after an update can still be the old APK's (it showed
     * other icons on the bench).
     */
    private fun routeIcon(selected: Boolean): androidx.car.app.model.CarIcon {
        val d = androidx.core.content.ContextCompat.getDrawable(carContext, if (selected) R.drawable.ic_route_selected else R.drawable.ic_route_option)!!.mutate()
        androidx.core.graphics.drawable.DrawableCompat.setTint(d, if (selected) 0xFF34A853.toInt() else 0xFFBDC1C6.toInt())
        val bmp = android.graphics.Bitmap.createBitmap(96, 96, android.graphics.Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, 96, 96)
        d.draw(android.graphics.Canvas(bmp))
        return CarUi.icon(bmp)
    }

    /** First line after the distance: " · heavy traffic +12 min", so the routes can be compared (DESIGN.md §8.3a). */
    private fun routeTraffic(r: io.autonav.alerts.nav.RouteInfo): String = trafficLine(r.traffic, r.delayMinutes)

    /**
     * Second line: how far to the first queue, and about
     * when ("Queue in 12 mi · ~20 min"), or "No queues expected" (DESIGN.md §8.3a).
     */
    private fun routeQueue(r: io.autonav.alerts.nav.RouteInfo): String? {
        val m = r.firstJamMeters
        if (m == null) return if (r.traffic != io.autonav.alerts.nav.RouteInfo.Traffic.UNKNOWN) "No queues expected" else null
        val mins = maxOf(r.minutesToFirstJam ?: 0, 1)
        return "Queue in ${CarUi.formatDistance(m, session.imperial)} · ~$mins min"
    }

    /**
     * The bench's `--ez go true`: Go on the showing preview (TESTING.md §3), only once a route is there,
     * as the screen itself offers Go; false while the route is loading or when none was found (bench
     * 2026-11-01: a Go 0.2 s after the destination started guidance with no route under it).
     */
    fun go(): Boolean {
        if (loading || deps.guidance().choices.value.isEmpty()) return false
        start(simulate = false)
        return true
    }

    /**
     * Go. The destination is remembered in Recents first, from the app scope and not cancellable
     * (a `lifecycleScope` insert was cancelled by `popToRoot()` and Recents stayed empty after a
     * real drive, DESIGN.md §8), and awaited before guidance starts and the screen pops. Guidance
     * starts inside the same non-cancellable block, so a Back pressed meanwhile can't leave the
     * route set with nothing guiding it.
     */
    private fun start(simulate: Boolean) {
        if (started) return
        started = true
        lifecycleScope.launch {
            withContext(NonCancellable) {
                App.appScope.async { runCatching { deps.places().remember(destination, destination.address) } }.await()
                deps.eventLog().record(EventLog.Channel.NAV, "Guidance", "Recents remember \"${destination.title}\"")
            }
            // Only on a route that was found (DESIGN.md §9.3); otherwise say so and stay on the preview (hard rule 2).
            if (!deps.guidance().startGuidance(simulate)) {
                started = false
                CarToast.makeText(carContext, carContext.getString(R.string.car_route_not_ready), CarToast.LENGTH_LONG).show()
                return@launch
            }
            screenManager.popToRoot()
        }
    }

    companion object {
        /**
         * What the driver should know of each of [routes], by its points: its low bridges, in one line (DESIGN.md §6.5), then each charging
         * zone it goes through, the nearest first (§6.6). Empty with none. Shared by the preview and the reroute
         * check in `NavSession`. Any thread; the maths runs on Default.
         */
        suspend fun routeWarnings(deps: io.autonav.alerts.car.CarDeps, routes: List<List<io.autonav.alerts.core.geo.LatLngPoint>>): List<List<RouteWarning>> {
            val s = deps.settings().current()
            val bridges = deps.pois().alertingBridges(s.vehicleHeightCm.takeIf { it > 0 }, s.bridgeMarginCm)
            val zones = deps.pois().zones(electric = CarDataSource.fuel(s, deps.carData().fuel.value) == FuelType.ELECTRIC)
                .map { (set, outline) -> io.autonav.alerts.core.nav.RouteZones.Zone(set.name, outline) }
            if (bridges.isEmpty() && zones.isEmpty()) return routes.map { emptyList() }
            return withContext(kotlinx.coroutines.Dispatchers.Default) { routes.map { points ->
                listOfNotNull(io.autonav.alerts.core.nav.RouteBridges.onRoute(points, bridges)?.let {
                    RouteWarning(it.count to it.lowestCm, bridgeLineText(it, s.units, s.heightIn), bridgeLineText(it, s.units, s.heightIn, spoken = true))
                }) + io.autonav.alerts.core.nav.RouteZones.onRoute(points, zones).map {
                    RouteWarning(it.name, zoneLineText(it, s.units), zoneLineText(it, s.units, spoken = true), zoneShortText(it, s.units), red = it.congestionCharge)
                }
            } }
        }

        /**
         * One warning about the route: [text] for the row and toast, [spoken] in words, and [same] (the bridges' count and lowest
         * height, or the zone) for the reroute check, which ignores the distance as it shrinks on the drive (DESIGN.md §6.5, §6.6);
         * [short] for a row where [text] doesn't fit; [red] on the card, for a congestion charge (§6.6).
         */
        data class RouteWarning(val same: Any, val text: String, val spoken: String, val short: String = text, val red: Boolean = false)

        /** "3.2 mi: Bath Clean Air Zone", the distance first so that a cut takes only the end of the name (owner, 2026-12-31), or [spoken] "Bath Clean Air Zone, in 3 miles" (DESIGN.md §6.6). */
        internal fun zoneLineText(on: io.autonav.alerts.core.nav.RouteZones.OnRoute, units: io.autonav.alerts.core.alerts.Units, spoken: Boolean = false): String =
            if (spoken) (if (on.alongM < HERE_M) "${on.name}, here" else "${on.name}, in ${distance(on.alongM, units, spoken = true)}") else "${zoneDistance(on, units)}: ${on.name}"

        /** How far off the zone is, or that the car is in it. */
        private fun zoneDistance(on: io.autonav.alerts.core.nav.RouteZones.OnRoute, units: io.autonav.alerts.core.alerts.Units) =
            if (on.alongM < HERE_M) "Here" else distance(on.alongM, units, spoken = false)
        private const val HERE_M = 50.0

        /** The same where that is too long: "2.9 mi: Birmingham Clean Air", "8.0 mi: Edinburgh LEZ". */
        internal fun zoneShortText(on: io.autonav.alerts.core.nav.RouteZones.OnRoute, units: io.autonav.alerts.core.alerts.Units): String =
            "${zoneDistance(on, units)}: ${on.name.replace("Low Emission Zone", "LEZ").removeSuffix(" Zone").removeSuffix(" Charge")}"

        /**
         * A route's warnings as its one line, in every length worth having: Android Auto fixes the card's width and takes the
         * longest that fits (§6.6). All of them; the first and how many more; the first, shortened.
         */
        internal fun warningLine(all: List<RouteWarning>): CarText {
            val more = if (all.size > 1) " +${all.size - 1}" else ""
            val first = all.first()
            fun red(s: SpannableString, from: Int, to: Int) =
                s.setSpan(androidx.car.app.model.ForegroundCarColorSpan.create(CHARGE_RED), from, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            fun one(text: String) = SpannableString(text + more).apply { if (first.red) red(this, 0, text.length) }
            val whole = SpannableString(all.joinToString(" · ") { it.text })
            var at = 0
            for (w in all) { if (w.red) red(whole, at, at + w.text.length); at += w.text.length + " · ".length }
            val lengths = listOf(whole, one(first.text), one(first.short)).distinctBy { it.toString() }
            return CarText.Builder(lengths.first()).apply { lengths.drop(1).forEach { addVariant(it) } }.build()
        }

        /** For a congestion charge, which every car pays (§6.6). Light enough for Android Auto's dark grey card, by day too; its own `CarColor.RED` can hardly be read there (owner, 2026-12-31). */
        internal val CHARGE_RED = 0xFFFF8A80.toInt().let { androidx.car.app.model.CarColor.createCustom(it, it) }

        private fun distance(m: Double, units: io.autonav.alerts.core.alerts.Units, spoken: Boolean) =
            if (spoken) io.autonav.alerts.core.alerts.AlertTemplateRenderer(units).spokenDistance(m)
            else CarUi.formatDistance(m.roundToInt(), units == io.autonav.alerts.core.alerts.Units.IMPERIAL)

        /**
         * The preview's low-bridge line (DESIGN.md §6.5): "Low bridge 6ft 3in in 3.2 mi", "3 low bridges, first in
         * 3.2 mi, lowest 6ft 3in", or without a height when none is known; the distance in [units], the height in [heightIn]. [spoken] gives it in
         * words for the reroute speech: "3 low bridges, the first in 3 miles, lowest 6 foot 3 inches".
         */
        internal fun bridgeLineText(
            on: io.autonav.alerts.core.nav.RouteBridges.OnRoute, units: io.autonav.alerts.core.alerts.Units,
            heightIn: io.autonav.alerts.core.alerts.Units = units, spoken: Boolean = false,
        ): String {
            val h = on.lowestName?.let { io.autonav.alerts.core.poi.BridgeHeight.heightIn(it, heightIn == io.autonav.alerts.core.alerts.Units.METRIC) }?.let { h -> if (spoken) io.autonav.alerts.core.alerts.AlertTemplateRenderer.heightsInWords(h) else h }
            val d = distance(on.firstAlongM, units, spoken)
            return when {
                on.count == 1 && h != null -> if (spoken) "Low bridge, $h, in $d" else "Low bridge $h in $d"
                on.count == 1 -> "Low bridge in $d"
                h != null -> "${on.count} low bridges, ${if (spoken) "the " else ""}first in $d, lowest $h"
                else -> "${on.count} low bridges, ${if (spoken) "the " else ""}first in $d"
            }
        }

        /** The preview on screen, if any, for the debug bench's `--ez go true`. */
        @Volatile var showing: RoutePreviewScreen? = null
            private set

        /** " · light traffic", " · heavy traffic +12 min" (the delay only when there is one), nothing when the traffic is unknown (§8.3a). */
        internal fun trafficLine(traffic: io.autonav.alerts.nav.RouteInfo.Traffic, delayMinutes: Int): String {
            if (traffic == io.autonav.alerts.nav.RouteInfo.Traffic.UNKNOWN) return ""
            return " · ${traffic.name.lowercase()} traffic" + if (delayMinutes > 0) " +$delayMinutes min" else ""
        }
    }
}
