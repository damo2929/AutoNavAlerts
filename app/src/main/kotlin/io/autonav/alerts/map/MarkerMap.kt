// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.map

import android.graphics.Bitmap

/** A box on the map in degrees; it may cross the antimeridian ([west] > [east]). */
data class GeoBox(val south: Double, val west: Double, val north: Double, val east: Double) {
    companion object {
        /** The box round all of [points] (latitude to longitude), however the map is turned (DESIGN.md §19.5); null with none. */
        fun around(points: List<Pair<Double, Double>>): GeoBox? {
            if (points.isEmpty()) return null
            val lons = points.map { it.second }
            // More than half the world wide is the short way round, over the antimeridian.
            val over = lons.max() - lons.min() > 180
            val west = if (over) lons.filter { it > 0 }.min() else lons.min()
            val east = if (over) lons.filter { it <= 0 }.max() else lons.max()
            return GeoBox(points.minOf { it.first }, west, points.maxOf { it.first }, east)
        }
    }
}

/** One marker to draw, centred on its place. [flat] lies on the map and turns with it, by [rotation] degrees from north. */
class MarkerSpec(val lat: Double, val lon: Double, val icon: Bitmap, val z: Float, val flat: Boolean = false, val rotation: Float = 0f)

/**
 * The few map calls the marker layers make (DESIGN.md §8.1, §19.5), so they depend on no map SDK and the JVM tests draw
 * on a fake. Main thread. Changes are drawn at [commit], all at once.
 */
interface MarkerMap {
    /** The map's zoom, on the owner's scale (§19.5). */
    val zoom: Float
    /** What the whole screen shows, or null before the map can say. */
    fun screenBounds(): GeoBox?
    fun addMarker(spec: MarkerSpec): Drawn
    fun commit()

    /** One drawn marker. */
    interface Drawn {
        fun remove()
        fun setIcon(icon: Bitmap)
        fun setZIndex(z: Float)
        fun setRotation(degrees: Float)
    }
}
