// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.nav

import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import io.autonav.alerts.core.geo.Geo
import io.autonav.alerts.core.geo.LatLngPoint
import kotlinx.coroutines.delay

/** Debug Simulate (DESIGN.md §15.3, §19.6): positions along a route, one a second, as if from a GPS. */
object RouteSimulator {
    /** Drives [points] at [mps], giving each position to [emit], until the end. */
    suspend fun drive(points: List<LatLngPoint>, mps: Double, emit: (Location) -> Unit) {
        for ((p, heading) in positions(points, mps)) {
            emit(Location(LocationManager.GPS_PROVIDER).apply {
                latitude = p.lat; longitude = p.lon
                accuracy = 5f; speed = mps.toFloat(); bearing = heading.toFloat()
                time = System.currentTimeMillis(); elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            })
            delay(1_000)
        }
    }

    /** The point every [stepM] metres along [points] with the bearing of the road there, ending on the last point. */
    internal fun positions(points: List<LatLngPoint>, stepM: Double): Sequence<Pair<LatLngPoint, Double>> = sequence {
        var due = 0.0
        var heading = 0.0
        for ((a, b) in points.zipWithNext()) {
            val length = Geo.distanceM(a.lat, a.lon, b.lat, b.lon)
            if (length <= 0) continue
            heading = Geo.bearingDeg(a.lat, a.lon, b.lat, b.lon)
            while (due < length) {
                val f = due / length
                yield(LatLngPoint(a.lat + (b.lat - a.lat) * f, a.lon + (b.lon - a.lon) * f) to heading)
                due += stepM
            }
            due -= length
        }
        points.lastOrNull()?.let { yield(it to heading) }
    }
}
