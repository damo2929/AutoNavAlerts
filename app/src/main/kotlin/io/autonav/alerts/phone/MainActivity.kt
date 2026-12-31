// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.phone

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import dagger.hilt.android.AndroidEntryPoint
import io.autonav.alerts.R
import io.autonav.alerts.data.IconRepository
import io.autonav.alerts.data.PoiRepository
import io.autonav.alerts.nav.MapboxNav
import io.autonav.alerts.pgw.PgwClient
import io.autonav.alerts.pgw.PgwScheduler
import io.autonav.alerts.alerts.NavTts
import io.autonav.alerts.reports.CameraReportRepository
import io.autonav.alerts.settings.SettingsStore
import javax.inject.Inject

/**
 * The phone app's one Activity (DESIGN.md §13; every setting in docs/SETTINGS.md): a Material 3
 * `Scaffold` with six bottom tabs, POIs · Cameras · Bridges · Zones · Reports · Settings, each a composable in
 * PhoneScreens.kt. There is no Setup tab: the setup steps are the first sections of Settings.
 *
 * Started by the launcher, and by the "N camera reports to check" notification with [EXTRA_TAB]
 * set to [TAB_REPORTS] (DESIGN.md §8.5). Runs on the main thread; the screens launch their own
 * coroutines for Room, network and settings writes.
 *
 * Lifecycle: an ordinary Activity, recreated on rotation; the chosen tab survives through
 * `rememberSaveable`. Everything the screens need is built by Hilt as one [PhoneDeps], so the
 * composables stay plain functions.
 *
 * Camera reports are reviewed and sent from here, on the phone, and nowhere else (AGENTS.md §3.1
 * rule 8). No Mapbox call is made before a token is saved (rule 5): the Settings
 * tab's guards and `MapboxNav` see to that (DESIGN.md §19.7a).
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    /** Everything the screens need, one Hilt-built holder (see [PhoneDeps] for what each member is used for). */
    @Inject lateinit var deps: PhoneDeps

    /**
     * Builds the tab scaffold. The tab to open comes from the launching intent, else from the
     * setup state: Settings while setup is unfinished, otherwise POIs (DESIGN.md §13 intro).
     */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // -1 means "no tab asked for" (the launcher); a notification passes the tab it wants (DESIGN.md §8.5).
        val requestedTab = intent?.getIntExtra(EXTRA_TAB, -1) ?: -1
        setContent {
            // Follows the phone's light or dark theme with the stock Material 3 schemes; no custom palette.
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                // Both survive rotation and process death: a requested tab wins at once; -1 shows POIs until the effect below decides.
                var tab by rememberSaveable { mutableIntStateOf(requestedTab.coerceAtLeast(TAB_POIS)) }
                // True once the opening tab is decided, so a rotation doesn't bounce the user back to Settings.
                var chosen by rememberSaveable { mutableStateOf(requestedTab >= 0) }
                // With no tab asked for, open Settings while setup is unfinished (not logged in to Mapbox), else POIs.
                LaunchedEffect(Unit) {
                    if (!chosen) {
                        if (deps.settings.mapboxToken() == null) tab = TAB_SETTINGS
                        chosen = true
                    }
                }
                Scaffold(
                    bottomBar = {
                        // The six tabs in DESIGN.md §13's order; the index is the TAB_* constant.
                        NavigationBar {
                            TABS.forEachIndexed { i, t ->
                                NavigationBarItem(
                                    selected = tab == i, onClick = { tab = i },
                                    icon = { Icon(painterResource(t.icon), contentDescription = null) },
                                    label = { Text(t.label) },
                                )
                            }
                        }
                    },
                ) { pad ->
                    // A tab index past the table (an unknown extra) shows Settings, as before.
                    Box(Modifier.fillMaxSize().padding(pad)) { TABS[tab.coerceIn(TABS.indices)].screen(this@MainActivity) }
                }
            }
        }
    }

    companion object {
        /** Intent extra: which tab to open, one of the `TAB_*` constants. Absent or -1 means "decide from the setup state". */
        const val EXTRA_TAB = "tab"
        /** Tab indexes in bottom-bar order (DESIGN.md §13). */
        const val TAB_POIS = 0
        /** The Cameras tab (PocketGPSWorld and the camera sets). */
        const val TAB_CAMERAS = 1
        /** The Bridges tab: PocketGPSWorld's low bridges (DESIGN.md §6.5). */
        const val TAB_BRIDGES = 2
        /** The Zones tab: its charging zones (DESIGN.md §6.6). */
        const val TAB_ZONES = 3
        /** The Reports tab; the "N camera reports to check" notification opens this one (DESIGN.md §8.5). */
        const val TAB_REPORTS = 4
        /** The Settings tab, where setup lives too. */
        const val TAB_SETTINGS = 5
        /** One bottom-bar tab: its label, icon and screen. */
        private class Tab(val label: String, val icon: Int, val screen: @Composable (MainActivity) -> Unit)

        /** The tabs in bar order; the position is the `TAB_*` constant. */
        private val TABS = listOf(
            Tab("POIs", R.drawable.ic_action_layers) { PoiSetsScreen(it.deps) },
            Tab("Cameras", R.drawable.ic_action_report) { CameraDbScreen(it.deps) },
            Tab("Bridges", R.drawable.ic_action_layers) { BridgesScreen(it.deps) },
            Tab("Zones", R.drawable.ic_action_zone) { ZonesScreen(it.deps) },
            Tab("Reports", R.drawable.ic_action_place) { ReportsScreen(it, it.deps) },
            Tab("Settings", R.drawable.ic_action_more) { SettingsScreen(it, it.deps) },
        )
    }
}

/**
 * Everything the phone screens need, built by Hilt and injected into [MainActivity] as one value, so each
 * composable in PhoneScreens.kt takes `deps` instead of a dozen parameters. All members are the
 * process-wide Hilt singletons shared with the car service (DESIGN.md §2).
 */
class PhoneDeps @Inject constructor(
    /** Settings, the encrypted Mapbox token and PGW login, and the setup state (DESIGN.md §13; docs/SETTINGS.md). */
    val settings: SettingsStore,
    /** Mapbox in the app: told when the user logs in or out (DESIGN.md §19.6). */
    val mapboxNav: MapboxNav,
    /** POI sets and import (POIs and Cameras tabs; DESIGN.md §4, §5). */
    val pois: PoiRepository,
    /** Whether a route is being driven: no POIs are imported meanwhile (DESIGN.md §6.2). */
    val guidance: io.autonav.alerts.nav.GuidanceController,
    /** Built-in and user icons, as bitmaps for the set cards and the picker (DESIGN.md §7.1). */
    val icons: IconRepository,
    /** PocketGPSWorld login (Settings tab) and download (Cameras tab; DESIGN.md §6). */
    val pgw: PgwClient,
    /** Sync now / Force re-download and the automatic update schedule (DESIGN.md §6.2). */
    val scheduler: PgwScheduler,
    /** The camera-report drafts reviewed and sent on the Reports tab (DESIGN.md §8.5). */
    val reports: CameraReportRepository,
    /** The real speech output, for Test speak in the template editor (DESIGN.md §13 item 7). */
    val tts: NavTts,
    /** Whether sending reports is blocked (connected to the car or moving; DESIGN.md §8.5). */
    val driving: io.autonav.alerts.reports.DrivingState,
    /** The user's own Mapbox account: the token check, log in and log out (DESIGN.md §19.7a). */
    val mapbox: io.autonav.alerts.settings.MapboxAccount,
    /** The settings backup file: save, preview and restore (DESIGN.md §13.4). */
    val backup: io.autonav.alerts.settings.SettingsBackup,
    /** Contacts' addresses, for Clear contact locations (DESIGN.md §8.3). */
    val contacts: io.autonav.alerts.contacts.ContactsSource,
    /** The connected car's own fuel type, shown beside the setting it overrides (DESIGN.md §10.6b). */
    val carData: io.autonav.alerts.nav.CarDataSource,
    /** The two debug logs shown, saved and shared under Diagnostics (DESIGN.md §15.5). */
    val eventLog: io.autonav.alerts.diag.EventLog,
    /** The opt-in drive recorder: its latest CSV and recording state (DESIGN.md §15.5). */
    val driveRecorder: io.autonav.alerts.diag.DriveRecorder,
    /** Settings → Diagnostics → Engine now: the alert engine's snapshot text (DESIGN.md §15.5). */
    val diagnostics: io.autonav.alerts.diag.DiagnosticsSnapshot,
)
