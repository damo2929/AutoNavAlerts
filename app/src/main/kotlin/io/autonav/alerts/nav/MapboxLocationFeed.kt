// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.nav

import android.app.PendingIntent
import android.os.Handler
import android.os.Looper
import com.mapbox.bindgen.Value
import com.mapbox.common.Cancelable
import com.mapbox.common.location.DeviceLocationProvider
import com.mapbox.common.location.GetLocationCallback
import com.mapbox.common.location.Location
import com.mapbox.common.location.LocationExtraKeys
import com.mapbox.common.location.LocationObserver
import io.autonav.alerts.core.alerts.Fix
import io.autonav.alerts.core.location.LocationSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/**
 * The alert engine's fixes as Mapbox's device location (DESIGN.md §19.4), so the map, the guidance and the alerts
 * always use one position, the car's GPS included (§10.7). It asks for no location itself: [fixes] is
 * `AdaptiveLocationSource.fixes`, at whatever rate the phone or the car gives (AGENTS.md §3.2). Register it as `MIXED`:
 * a simulated drive comes the same way, marked as mock.
 *
 * Collected on [scope] only while Mapbox has an observer. Each observer is called on the looper it asked for, else on
 * the main one. The observer methods may be called from any thread.
 */
class MapboxLocationFeed(private val fixes: Flow<Fix>, private val scope: CoroutineScope) : DeviceLocationProvider {
    private val observers = LinkedHashMap<LocationObserver, Handler>()
    private var job: Job? = null
    @Volatile private var last: Location? = null

    override fun getName() = "AutoNavAlerts"

    override fun addLocationObserver(observer: LocationObserver) = addLocationObserver(observer, Looper.getMainLooper())

    @Synchronized
    override fun addLocationObserver(observer: LocationObserver, looper: Looper) {
        observers[observer] = Handler(looper)
        if (job == null) job = scope.launch { fixes.collect(::deliver) }
    }

    @Synchronized
    override fun removeLocationObserver(observer: LocationObserver) {
        observers.remove(observer)
        if (observers.isEmpty()) { job?.cancel(); job = null }
    }

    /** The last fix delivered, or null before one. Answered at once, so there is nothing to cancel. */
    override fun getLastLocation(callback: GetLocationCallback): Cancelable {
        callback.run(last)
        return Cancelable { }
    }

    // Updates by PendingIntent wake an app that isn't running; ours always is when it navigates.
    override fun requestLocationUpdates(intent: PendingIntent) = Unit
    override fun removeLocationUpdates(intent: PendingIntent) = Unit

    @Synchronized
    private fun deliver(fix: Fix) {
        val batch = listOf(toMapbox(fix).also { last = it })
        observers.forEach { (observer, handler) -> handler.post { observer.onLocationUpdateReceived(batch) } }
    }

    internal companion object {
        /** [fix] in Mapbox's terms: the engine's own speed and heading, not the raw GPS ones (§10.6, §10.6a). */
        fun toMapbox(fix: Fix): Location = Location.Builder()
            .latitude(fix.lat).longitude(fix.lon)
            .timestamp(System.currentTimeMillis())
            // The fix's clock is the time since boot in ms; Mapbox's is the same in ns.
            .monotonicTimestamp(fix.timeMs * 1_000_000)
            .horizontalAccuracy(fix.accuracyM)
            .speed(fix.speedMps)
            .bearing(fix.heading)
            .bearingAccuracy(fix.headingAccuracyDeg)
            .source(fix.locationSource.name.lowercase())
            .extra(Value.valueOf(hashMapOf(LocationExtraKeys.IS_MOCK to Value.valueOf(fix.locationSource == LocationSource.SIM))))
            .build()
    }
}
