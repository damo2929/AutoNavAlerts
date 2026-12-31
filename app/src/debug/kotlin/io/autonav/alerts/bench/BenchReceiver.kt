// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.bench

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.ScreenManager
import io.autonav.alerts.App
import io.autonav.alerts.car.CarDeps
import io.autonav.alerts.car.NavSession
import io.autonav.alerts.car.screens.MoreScreen
import io.autonav.alerts.car.screens.PoiLayersScreen
import io.autonav.alerts.car.screens.RoutePreviewScreen
import io.autonav.alerts.car.screens.SearchScreen
import io.autonav.alerts.contacts.Located
import io.autonav.alerts.core.geo.Geo
import io.autonav.alerts.core.poi.importers.CsvProfile
import io.autonav.alerts.data.IconRepository
import io.autonav.alerts.diag.EventLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.util.Random

/**
 * Debug builds only (TESTING.md §3 step 5a, §15; DESIGN.md §15.5): a `BroadcastReceiver` that
 * drives the car screen and a few app internals from adb, because the DHU's window can't be
 * clicked from a script and its dpad commands don't reach the app's screens. Lives in
 * `app/src/debug`, so release builds don't have it; declared in the debug manifest behind the
 * `android.permission.DUMP` permission, which only adb's shell holds, so nothing else on the
 * phone can send these. Sends the same navigate intent Assistant would.
 *
 * Called by Android on the main thread for every `io.autonav.alerts.BENCH` broadcast, a new
 * instance each time, so it keeps no state. Work that must leave the main thread goes to
 * [App.appScope] (with `goAsync()` where the receiver has to outlive `onReceive`); anything on
 * the Car App Library or the map is posted to the main looper (DESIGN.md §2 threads).
 *
 * Commands, one per broadcast (the first matching extra wins, in the order of the two `when`s in [onReceive] and [onCar]):
 *
 *   adb shell am broadcast -a io.autonav.alerts.BENCH --es q "Mum"        # Search with "Mum" typed in
 *   adb shell am broadcast -a io.autonav.alerts.BENCH --es geo "53.38,-1.47"  # route preview there
 *   adb shell am broadcast -a io.autonav.alerts.BENCH --es contact "Mum"  # as if the first "Mum" contact row was tapped
 *   adb shell am broadcast -a io.autonav.alerts.BENCH --es zoom -2       # like tapping − twice
 *   adb shell am broadcast -a io.autonav.alerts.BENCH --ez views true      # log the car map window's views
 *   adb shell am broadcast -a io.autonav.alerts.BENCH --ez overlays false  # hide our overlays (true shows)
 *   adb shell am broadcast -a io.autonav.alerts.BENCH --ez search true  # the empty search screen
 *   adb shell am broadcast -a io.autonav.alerts.BENCH --ez layers true  # More → POI layers
 *   adb shell am broadcast -a io.autonav.alerts.BENCH --ez more true    # the More screen
 *   adb shell am broadcast -a io.autonav.alerts.BENCH --es banner "'Speed camera'"  # a test alert banner for 8 s
 *   adb shell am broadcast -a io.autonav.alerts.BENCH --ez tolls true  # route options
 *   adb shell am broadcast -a io.autonav.alerts.BENCH --ez diag true  # last 100 lines of each debug log to logcat
 *   adb shell am broadcast -a io.autonav.alerts.BENCH --ez go true    # Go on the route preview that's showing, once its route is there
 *   adb shell am broadcast -a io.autonav.alerts.BENCH --ez route true   # the current route to files/bench/route.csv (drive.py --route app)
 *   adb shell am broadcast -a io.autonav.alerts.BENCH --ez engine true  # the alert engine's snapshot to alert-debug and logcat
 *   adb shell am broadcast -a io.autonav.alerts.BENCH --es import f.gpx  # import files/bench/f.gpx as a set (see the import branch)
 *   adb shell am broadcast -a io.autonav.alerts.BENCH --es bridges b.zip --ei vehicle 320  # made-up low bridges from files/bench/b.zip, vehicle 3.2 m
 *   adb shell am broadcast -a io.autonav.alerts.BENCH --es zones z.zip  # made-up charging zones from files/bench/z.zip
 *   adb shell am broadcast -a io.autonav.alerts.BENCH --ez follow false  # stop the map following (true: like recenter)
 *   adb shell am broadcast -a io.autonav.alerts.BENCH --ef zoomcap 21     # lift the zoom cap for a look above 17.5 (17.5 restores it)
 *   (add -p uk.damiendye.autonav, the application ID: Android only delivers explicit broadcasts to manifest receivers)
 *   Every command lands in debug-nav.log as a `Bench` line (DESIGN.md §15.5).
 *
 * The commands up to `engine` work with no car session; the rest need the DHU connected and
 * log "No car session" otherwise.
 */
class BenchReceiver : BroadcastReceiver() {
    /** Car App Library and map calls go on the main looper (DESIGN.md §2 threads). */
    private val main = Handler(Looper.getMainLooper())

    /**
     * Dispatches one command. Every broadcast is logged first, so a drive's log shows what the bench
     * did and when. The commands that need no car session are here; the rest are in [onCar]. A broadcast
     * with no known extra ends with a logcat hint.
     * The singletons come through `CarDeps` (a `BroadcastReceiver` isn't a Hilt component, so nothing is injected).
     */
    override fun onReceive(context: Context, intent: Intent) {
        val deps = CarDeps.from(context)
        val eventLog = deps.eventLog()
        eventLog.record(EventLog.Channel.NAV, "Bench", describe(intent))
        val import = intent.getStringExtra("import")
        when {
            intent.getBooleanExtra("diag", false) -> {
                // The end of each debug log to logcat, after a forced write of what's pending.
                eventLog.flush("bench")
                for (c in EventLog.Channel.entries) {
                    Log.i(TAG, "--- ${c.fileName}: ${eventLog.sizeBytes(c)} bytes, oldest ${eventLog.oldest(c) ?: "-"}")
                    eventLog.tail(c, 100).forEach { Log.i(TAG, it) }
                }
            }
            // Route options (DESIGN.md §8.3a), written through SettingsStore like the phone's switches, so the next preview sees them.
            intent.hasExtra("tolls") -> {
                val store = deps.settings()
                App.appScope.launch {
                    store.update { it.copy(avoidTolls = intent.getBooleanExtra("tolls", true)) }
                    Log.i(TAG, "Route options: avoid tolls ${store.current().avoidTolls}")
                }
            }
            import != null -> import(context, deps, intent, import)
            // Made-up low bridges from files/bench/<zip> (one OV2 per height, §6.5), and the vehicle height in cm, for
            // screenshots without anyone's PocketGPSWorld data.
            intent.hasExtra("bridges") -> {
                val zip = File(context.filesDir, "bench/${intent.getStringExtra("bridges")}")
                val cm = intent.getIntExtra("vehicle", 0)
                App.appScope.launch {
                    if (cm > 0) deps.settings().update { io.autonav.alerts.settings.Vehicles.withHeight(it, cm) }
                    val out = deps.pois().importPoiZip(io.autonav.alerts.core.pgw.PgwPois.LOW_BRIDGES, zip, "Demo bridges")
                    Log.i(TAG, "Bridges ${zip.name}: ${out.message}")
                    deps.eventLog().record(EventLog.Channel.NAV, "Bench", "Bridges ${zip.name}: ${out.message}")
                }
            }
            // Made-up charging zones the same way (one OV2 per zone, §6.6).
            intent.hasExtra("zones") -> {
                val zip = File(context.filesDir, "bench/${intent.getStringExtra("zones")}")
                App.appScope.launch {
                    val out = deps.pois().importPoiZip(io.autonav.alerts.core.pgw.PgwPois.CHARGING_ZONES, zip, "Demo zones")
                    deps.eventLog().record(EventLog.Channel.NAV, "Bench", "Zones ${zip.name}: ${out.message}")
                }
            }
            intent.getBooleanExtra("route", false) -> {
                // The current route for tools/drive.py --route (DESIGN.md §15, 2026-11-01), so the bench drive
                // follows the route the app guides on. files/bench/route.csv, "lat,lon" per point; empty with no route.
                val pts = deps.guidance().routePointsNow()
                val out = File(context.filesDir, "bench/route.csv").apply { parentFile?.mkdirs() }
                out.writeText(pts.joinToString("") { "%.6f,%.6f\n".format(java.util.Locale.ROOT, it.lat, it.lon) })
                Log.i(TAG, "Route: ${pts.size} points to ${out.path}")
            }
            intent.getBooleanExtra("engine", false) -> {
                // The alert engine's snapshot (DESIGN.md §15.5): the same text as Settings → Diagnostics → Engine now,
                // to alert-debug and logcat. Needs no car session.
                val text = deps.alerts().snapshot()
                text.lines().filter { it.isNotBlank() }.forEach { line ->
                    eventLog.record(EventLog.Channel.ALERT, "Engine", line)
                    Log.i(TAG, "Engine: $line")
                }
                eventLog.flush("bench")
            }
            // Everything else acts on the car screen, so it needs a live session (the DHU connected).
            else -> {
                val session = NavSession.active
                if (session == null) Log.w(TAG, "No car session") else onCar(session, deps, intent)
            }
        }
    }

    /** The commands that act on the car screen, with the DHU connected. */
    private fun onCar(session: NavSession, deps: CarDeps, intent: Intent) {
        val banner = intent.getStringExtra("banner")
        val contact = intent.getStringExtra("contact")
        val zoom = intent.getStringExtra("zoom")?.toFloatOrNull()
        when {
            intent.getBooleanExtra("go", false) -> main.post {
                // Go on the showing route preview (DESIGN.md §15.5): remembers, starts guidance, pops.
                val preview = RoutePreviewScreen.showing
                if (preview == null) {
                    Log.w(TAG, "No route preview showing (guiding=${deps.guidance().guiding.value}, dest=${deps.guidance().destination.value?.title})")
                } else {
                    val title = deps.guidance().destination.value?.title
                    if (preview.go()) Log.i(TAG, "Go on the preview for $title")
                    else Log.w(TAG, "Go not pressed: the route to $title is still loading or wasn't found; ask again once routeStatus=OK")
                }
            }
            intent.getBooleanExtra("views", false) -> main.post {
                // What's in the car map window, to see what draws (and how the map renders).
                fun walk(v: View, depth: Int) {
                    Log.i(TAG, "  ".repeat(depth) + "${v.javaClass.name} vis=${v.visibility} hw=${v.isHardwareAccelerated} layer=${v.layerType} bounds=${v.left},${v.top}-${v.right},${v.bottom}")
                    if (v is ViewGroup && depth < 6) for (i in 0 until v.childCount) walk(v.getChildAt(i), depth + 1)
                }
                session.surface.overlayRoot?.let { walk(it, 0) } ?: Log.w(TAG, "No map window")
            }
            intent.hasExtra("zoomcap") -> main.post {
                // The zoom cap for a look above it (DESIGN.md §8 "Zoom cap 17.5"); release builds keep 17.5, which puts it back.
                session.surface.zoomCap = intent.getFloatExtra("zoomcap", io.autonav.alerts.map.MapSurface.MAX_ZOOM)
                Log.i(TAG, "Zoom cap ${session.surface.zoomCap}")
            }
            intent.hasExtra("follow") -> main.post {
                // false: like a tiny drag (the map stops following); true: like recenter.
                if (intent.getBooleanExtra("follow", true)) session.surface.recenter() else session.surface.onScroll(0f, 0f)
                Log.i(TAG, "Following: ${session.surface.isFollowing}")
            }
            intent.hasExtra("overlays") -> main.post {
                // Show or hide our own overlays (speed panel, buttons, banner), leaving only the map.
                val show = intent.getBooleanExtra("overlays", true)
                val root = session.surface.overlayRoot ?: return@post
                for (i in 1 until root.childCount) root.getChildAt(i).visibility = if (show) View.VISIBLE else View.GONE
                Log.i(TAG, "Overlays ${if (show) "shown" else "hidden"}")
            }
            banner != null -> main.post {
                // A test alert banner (DESIGN.md §12.1), to check its place and size without a camera nearby.
                val b = session.surface.alertBanner ?: run { Log.w(TAG, "No map window"); return@post }
                b.show(-1L, null, banner, "Test card · 300 yd", 8_000)
                b.post { Log.i(TAG, "Banner at x=${b.left} y=${b.top} ${b.width}x${b.height} in ${(b.parent as View).width}x${(b.parent as View).height}") }
            }
            // A tap on the map at x,y in surface pixels, as the host delivers one (the DHU has no tap command): the Stop X, the pills.
            intent.hasExtra("tap") -> main.post {
                val (x, y) = intent.getStringExtra("tap").orEmpty().split(',').map { it.trim().toFloat() }
                session.surface.onClick(x, y)
            }
            // The More screen (DESIGN.md §8), for screenshots and the no-shake check (TESTING.md U2).
            intent.getBooleanExtra("more", false) -> push(session) { MoreScreen(session.carContext, session) }
            // More → Alerts (the speech records) and Recents, each with its last row (DESIGN.md §8, §8.2).
            intent.getBooleanExtra("records", false) -> push(session) { io.autonav.alerts.car.screens.AlertsRecordsScreen(session.carContext, session.deps.tts()) }
            intent.getBooleanExtra("recents", false) -> push(session) { io.autonav.alerts.car.screens.RecentsScreen(session.carContext, session) }
            // More → POI layers: each set with its map icon (DESIGN.md §8).
            intent.getBooleanExtra("layers", false) -> push(session) { PoiLayersScreen(session.carContext, session) }
            // The search screen with nothing typed: Home, Work, then recents (DESIGN.md §8.2).
            intent.getBooleanExtra("search", false) -> push(session) { SearchScreen(session.carContext, session) }
            contact != null -> pickContact(session, contact)
            // Like tapping the zoom pill (DESIGN.md §8, zoom capped at 17); the zoom is read back after the map's animation.
            zoom != null -> {
                main.post { session.surface.zoom(zoom) }
                main.postDelayed({ Log.i(TAG, "Zoom now ${session.surface.currentZoom}") }, 1_500)
            }
            else -> navigate(session, intent)
        }
    }

    /** The same ACTION_NAVIGATE intent Assistant and other apps send (DESIGN.md §9): geo:lat,lon previews a route; geo:0,0?q= opens Search with the text. */
    private fun navigate(session: NavSession, intent: Intent) {
        val uri = intent.getStringExtra("geo")?.let { Uri.parse("geo:$it") }
            ?: intent.getStringExtra("q")?.let { Uri.parse("geo:0,0?q=" + Uri.encode(it)) }
        if (uri == null) { Log.w(TAG, "Nothing to do: give --es q <text> or --es geo <lat,lon>"); return }
        Log.i(TAG, "Bench: $uri")
        main.post { session.onNewIntent(Intent(CarContext.ACTION_NAVIGATE, uri)) }
    }

    /**
     * Import a POI file from the app's own files/bench/ folder (put there with
     *   adb push f /data/local/tmp/f && adb shell run-as uk.damiendye.autonav sh -c 'mkdir -p files/bench && cp /data/local/tmp/f files/bench/'
     * because a debug app can't read /sdcard/Download without a storage grant). A .csv uses the
     * scenario layout lat,lon,name,speed,heading,dir (0-based columns; override with --es csvcols "0,1,2,3,4,5").
     * Re-importing the same file name replaces that set (TESTING.md §3 step 5, scenarios).
     */
    private fun import(context: Context, deps: CarDeps, intent: Intent, name: String) {
        val file = File(context.filesDir, "bench/$name")
        if (!file.isFile) { Log.w(TAG, "Import: no such file ${file.path}"); return }
        val cols = (intent.getStringExtra("csvcols") ?: "0,1,2,3,4,5").split(',').map { it.trim().toInt() }
        val profile = if (name.endsWith(".csv", true)) CsvProfile(
            latCol = cols[0], lonCol = cols[1], nameCol = cols.getOrNull(2), speedCol = cols.getOrNull(3),
            bearingCol = cols.getOrNull(4), dirTypeCol = cols.getOrNull(5),
        ) else null
        // The import outlives onReceive, so the receiver is kept alive until it finishes (or fails).
        val pending = goAsync()
        App.appScope.launch {
            try {
                val pois = deps.pois()
                // Set names come from the file name (DESIGN.md §5), so the same file name means the same set: replace, don't duplicate.
                val existing = pois.sets().values.firstOrNull { it.name == file.nameWithoutExtension || it.name == file.name }
                val out = pois.importFile(Uri.fromFile(file), csvProfile = profile, replaceSetId = existing?.id)
                // A file import gets the pin by default; the scenarios' points are cameras, so they look like them (owner, 2026-12-24).
                out.setId?.let { pois.sets()[it] }?.let { pois.updateSet(it.copy(defaultIconId = IconRepository.CAMERA_FIXED)) }
                val msg = "Import $name: ${if (out.failed) "FAILED " else ""}${out.imported} imported, ${out.skipped} skipped, set=${out.setId} ${out.message}"
                Log.i(TAG, msg)
                deps.eventLog().record(EventLog.Channel.NAV, "Bench", msg)
            } catch (t: Throwable) {
                Log.w(TAG, "Import $name failed", t)
            } finally { pending.finish() }
        }
    }

    /** Pushes a car screen on the main thread (for screenshots); the Car App Library is main-thread only (DESIGN.md §2). */
    private fun push(session: NavSession, screen: () -> Screen) {
        main.post { session.carContext.getCarService(ScreenManager::class.java).push(screen()) }
    }

    /**
     * Same as tapping the first matching contact row in Search (DESIGN.md §8.3): find the contact's
     * address, locate it (cached geocode, biased near the car's last fix) and push the route preview.
     * `goAsync()` keeps the receiver alive while the lookup runs; the whole thing runs on Main because
     * the push must, and the lookups are suspend calls that switch to IO themselves.
     */
    private fun pickContact(session: NavSession, name: String) {
        val pending = goAsync()
        App.appScope.launch(Dispatchers.Main) {
            try {
                val deps = session.deps
                val c = deps.contacts().search(name).firstOrNull()
                if (c == null) { Log.w(TAG, "No contact address matches \"$name\""); return@launch }
                val r = deps.contacts().locate(c, deps.location().lastLocation.value)
                Log.i(TAG, "Contact ${c.title}: $r")
                if (r is Located.Found) {
                    session.carContext.getCarService(ScreenManager::class.java)
                        .push(RoutePreviewScreen(session.carContext, session, r.destination.copy(address = r.address)))
                }
            } finally {
                pending.finish()
            }
        }
    }

    /** The command as typed: its extras, sorted, `key=value`. */
    @Suppress("DEPRECATION")
    private fun describe(intent: Intent): String {
        val b = intent.extras ?: return "(no extras)"
        return b.keySet().sorted().joinToString(" ") { k -> "$k=${b.get(k)}" }.ifEmpty { "(no extras)" }
    }

    /** logcat tag: the bench scripts and TESTING.md grep for `Bench:` lines. */
    private companion object { const val TAG = "Bench" }
}
