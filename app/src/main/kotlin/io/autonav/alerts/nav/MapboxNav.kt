// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.nav

import android.Manifest
import android.annotation.SuppressLint
import android.app.Application
import android.content.pm.PackageManager
import com.mapbox.bindgen.ExpectedFactory
import com.mapbox.common.MapboxOptions
import com.mapbox.common.location.Location
import com.mapbox.navigation.base.options.EHorizonOptions
import com.mapbox.navigation.base.options.LocationOptions
import com.mapbox.navigation.base.options.NavigationOptions
import com.mapbox.navigation.base.options.RoutingTilesOptions
import com.mapbox.navigation.core.MapboxNavigation
import com.mapbox.navigation.core.MapboxNavigationProvider
import com.mapbox.common.TelemetryUtils
import com.mapbox.navigation.core.telemetry.UserFeedback
import com.mapbox.navigation.core.telemetry.events.FeedbackMetadataWrapper
import com.mapbox.navigation.core.trip.session.LocationMatcherResult
import com.mapbox.navigation.core.trip.session.LocationObserver
import com.mapbox.navigation.core.trip.session.TripSessionState
import io.autonav.alerts.App
import io.autonav.alerts.diag.EventLog
import io.autonav.alerts.settings.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Why there is no map or navigation, shown on the car's home screen. */
enum class NavUnavailable { NOT_LOGGED_IN, LOCATION_PERMISSION, UNKNOWN }

/** The car on its road: where it is ([at] is [match]'s own place, with the last heading held while parked), and all Mapbox knows of the road there. */
data class CarPosition(val at: Location, val match: LocationMatcherResult)

/**
 * The one owner of Mapbox in the app (DESIGN.md §19.6): the user's token, the one [MapboxNavigation] and its trip
 * session, and the car's position on the road, worked out from our own fixes ([MapboxLocationFeed], §19.4).
 *
 * Rule upheld here (AGENTS.md §3.1 rule 5; DESIGN.md §19.7a): the token is the user's own. Every use of Mapbox goes
 * through [applyToken] first, and without a token nothing of Mapbox's is touched.
 *
 * A Hilt singleton shared by the car session and the phone app. [MapboxNavigation] is made and used on the main
 * thread; the flows are safe to read from any.
 */
@OptIn(com.mapbox.navigation.base.ExperimentalPreviewMapboxNavigationAPI::class)
@Singleton
class MapboxNav @Inject constructor(
    private val app: Application,
    private val settings: SettingsStore,
    private val location: AdaptiveLocationSource,
    private val eventLog: EventLog,
) {
    private var navigation: MapboxNavigation? = null
    /** The map and roads ahead, kept for when there is no signal (§19.5c). */
    val offline = OfflineCache { eventLog.record(EventLog.Channel.NAV, "Cache", it) }
    private val _unavailable = MutableStateFlow<NavUnavailable?>(null)
    /** Why there is no navigation; null when fine. */
    val unavailable: StateFlow<NavUnavailable?> = _unavailable

    private val _position = MutableStateFlow<CarPosition?>(null)
    /** The car on its road, on every fix while the trip session runs. */
    val position: StateFlow<CarPosition?> = _position

    private val _setupChanges = MutableStateFlow(0)
    /** Bumped when the user logs in or out on the phone, so a connected car follows without a reconnect (§1.4). */
    val setupChanges: StateFlow<Int> = _setupChanges

    /** The road ahead for matching cameras (§19.6a); null with no navigation. Safe from any thread. */
    @Volatile var roadAhead: RoadAheadFeed? = null
        private set

    private var carOpen = false
    private var guiding = false
    @Volatile private var accountListener: (() -> Unit)? = null

    /** Gives Mapbox the user's token. False, and nothing of Mapbox's touched, when they haven't logged in. */
    suspend fun applyToken(): Boolean {
        val token = settings.mapboxToken()
        if (token == null) {
            _unavailable.value = NavUnavailable.NOT_LOGGED_IN
            return false
        }
        withContext(Dispatchers.Main.immediate) { MapboxOptions.accessToken = token; applySharing(settings.settings.first().shareWithMapbox); offline.share() }
        if (_unavailable.value == NavUnavailable.NOT_LOGGED_IN) _unavailable.value = null
        return true
    }

    /** Mapbox's usage statistics on or off (§19.5): kept, and given to Mapbox at once. */
    suspend fun shareStatistics(on: Boolean) {
        settings.update { it.copy(shareWithMapbox = on) }
        applyToken()
    }

    private fun applySharing(on: Boolean) {
        TelemetryUtils.setEventsCollectionState(on, null)
        log("usage statistics on=${TelemetryUtils.getEventsCollectionState()}")
    }

    /** The one [MapboxNavigation], made on first use; null, with [unavailable] saying why, when it can't be. */
    suspend fun ensure(): MapboxNavigation? = withContext(Dispatchers.Main.immediate) {
        navigation?.let { return@withContext it }
        if (!applyToken()) return@withContext null
        if (app.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            _unavailable.value = NavUnavailable.LOCATION_PERMISSION
            return@withContext null
        }
        // Another caller may have made it while the token was read.
        navigation ?: runCatching { create() }
            .onSuccess { _unavailable.value = null }
            .onFailure { log("create failed: $it"); _unavailable.value = NavUnavailable.UNKNOWN }
            .getOrNull()
    }

    private fun create(): MapboxNavigation {
        val feed = MapboxLocationFeed(location.fixes, App.appScope)
        val options = NavigationOptions.Builder(app)
            .locationOptions(
                LocationOptions.Builder()
                    .locationProviderFactory({ ExpectedFactory.createValue(feed) }, LocationOptions.LocationProviderType.MIXED)
                    .build(),
            )
            .routingTilesOptions(RoutingTilesOptions.Builder().tileStore(offline.store).build())
            .eHorizonOptions(EHorizonOptions.Builder().length(RoadAheadFeed.LENGTH_M).build())
            .build()
        return MapboxNavigationProvider.create(options).also {
            it.registerLocationObserver(matched)
            roadAhead = RoadAheadFeed(it, { m -> eventLog.record(EventLog.Channel.NAV, "Horizon", m) }).also(it::registerEHorizonObserver)
            navigation = it
            log("navigation created")
            offline.start(it)
            updateTrip()
        }
    }

    private val matched = object : LocationObserver {
        override fun onNewRawLocation(rawLocation: Location) = Unit
        override fun onNewLocationMatcherResult(locationMatcherResult: LocationMatcherResult) {
            _position.value = CarPosition(locationMatcherResult.enhancedLocation, locationMatcherResult)
        }
    }

    /** Where the car is now, for a report chosen a moment later (§19.5b); null with no navigation running. Main thread. */
    fun reportPlace(): FeedbackMetadataWrapper? = navigation?.let { nav ->
        runCatching { nav.provideFeedbackMetadataWrapper() }.onFailure { log("report place failed: $it") }.getOrNull()
    }

    /** Sends [r] to Mapbox for [place], with no picture and no text of the driver's (§19.5b); false when it couldn't. Main thread. */
    fun report(r: TrafficReport, place: FeedbackMetadataWrapper?): Boolean {
        val nav = navigation ?: return false
        return runCatching {
            val report = UserFeedback.Builder(r.type, r.title).feedbackSubTypes(listOfNotNull(r.subType))
            place?.let { report.feedbackMetadata(it.get()) }
            nav.postUserFeedback(report.build())
        }.onSuccess { log("report ${r.name} placed=${place != null}") }.onFailure { log("report ${r.name} failed: $it") }.isSuccess
    }

    /** A car session opened or closed. */
    fun carSession(open: Boolean) { carOpen = open; updateTrip() }

    /** Guidance started or stopped. */
    fun guiding(on: Boolean) { guiding = on; updateTrip() }

    /**
     * The trip session runs while a car is connected or a route is guided (§19.3). No foreground service of Mapbox's: the
     * host keeps `NavCarAppService` bound while the car is connected (§2).
     */
    @SuppressLint("MissingPermission")
    private fun updateTrip() {
        val nav = navigation ?: return
        val on = nav.getTripSessionState() == TripSessionState.STARTED
        val want = carOpen || guiding
        if (want == on) return
        if (want) nav.startTripSession(withForegroundService = false) else nav.stopTripSession()
        log("trip session ${if (want) "started" else "stopped"}")
    }

    /** Runs [l] before the navigation goes on a log-in or log-out, so guidance stops first (§9.3). */
    fun onAccountChanged(l: () -> Unit) { accountListener = l }

    /** Call after the user logs in or out: guidance stops, and the next use takes the new token. Main thread. */
    fun accountChanged() {
        accountListener?.invoke()
        if (navigation != null) {
            navigation = null
            roadAhead = null
            offline.stop()
            MapboxNavigationProvider.destroy()
        }
        _position.value = null
        _setupChanges.value++
    }

    private fun log(msg: String) = eventLog.record(EventLog.Channel.NAV, "Mapbox", msg)
}
