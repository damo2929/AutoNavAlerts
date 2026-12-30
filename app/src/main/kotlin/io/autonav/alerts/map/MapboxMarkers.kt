// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.map

import android.graphics.Bitmap
import android.util.Size
import com.mapbox.geojson.Point
import com.mapbox.maps.MapView
import com.mapbox.maps.ScreenCoordinate
import com.mapbox.maps.extension.style.layers.properties.generated.IconPitchAlignment
import com.mapbox.maps.extension.style.layers.properties.generated.IconRotationAlignment
import com.mapbox.maps.plugin.annotation.AnnotationConfig
import com.mapbox.maps.plugin.annotation.annotations
import com.mapbox.maps.plugin.annotation.generated.PointAnnotation
import com.mapbox.maps.plugin.annotation.generated.PointAnnotationManager
import com.mapbox.maps.plugin.annotation.generated.PointAnnotationOptions
import com.mapbox.maps.plugin.annotation.generated.createPointAnnotationManager

/**
 * [MarkerMap] on a Mapbox map (DESIGN.md §19.5): one annotation layer for upright icons and, under it, one for the flat
 * direction arrows. Each annotation call sends Mapbox the whole layer, so changes are held until [commit] and go as one.
 * Main thread; goes with its map.
 *
 * @param name tells this one's layers from another's on the same map.
 * @param below the layer to stay under, or null for on top.
 */
class MapboxMarkers(private val view: MapView, name: String, below: String? = null, private val screen: () -> Size?) : MarkerMap {
    /** The lowest layer here: what must stay under the markers goes below it. */
    val lowest = "$name-flat"
    private val icons = Layer(view.annotations.createPointAnnotationManager(AnnotationConfig(belowLayerId = below, layerId = "$name-icons")))
    private val flat = Layer(
        view.annotations.createPointAnnotationManager(AnnotationConfig(belowLayerId = "$name-icons", layerId = lowest)).apply {
            iconRotationAlignment = IconRotationAlignment.MAP
            iconPitchAlignment = IconPitchAlignment.MAP
        },
    )

    override val zoom: Float get() = (view.mapboxMap.cameraState.zoom + MapSurface.ZOOM_OFFSET).toFloat()

    override fun screenBounds(): GeoBox? {
        val size = screen() ?: return null
        val w = size.width.toDouble(); val h = size.height.toDouble()
        // Not coordinateBoundsForRect, which is wrong on a turned map (DESIGN.md §19.5).
        val corners = listOf(ScreenCoordinate(0.0, 0.0), ScreenCoordinate(w, 0.0), ScreenCoordinate(w, h), ScreenCoordinate(0.0, h))
        return runCatching { view.mapboxMap.coordinatesForPixels(corners) }.getOrNull()?.let { p -> GeoBox.around(p.map { it.latitude() to it.longitude() }) }
    }

    override fun addMarker(spec: MarkerSpec): MarkerMap.Drawn = (if (spec.flat) flat else icons).add(spec)

    override fun commit() { flat.commit(); icons.commit() }

    private class Layer(private val manager: PointAnnotationManager) {
        private val added = ArrayList<One>()
        private val changed = LinkedHashSet<One>()
        private val removed = ArrayList<PointAnnotation>()

        init {
            // Every marker is always drawn: Mapbox would hide overlapping ones.
            manager.iconAllowOverlap = true
            manager.iconIgnorePlacement = true
        }

        fun add(s: MarkerSpec): MarkerMap.Drawn = One(
            PointAnnotationOptions().withPoint(Point.fromLngLat(s.lon, s.lat)).withIconImage(s.icon)
                .withIconRotate(s.rotation.toDouble()).withSymbolSortKey(s.z.toDouble()),
        ).also(added::add)

        fun commit() {
            if (removed.isNotEmpty()) manager.delete(removed.toList())
            if (added.isNotEmpty()) manager.create(added.map { it.options }).forEachIndexed { i, a -> added[i].drawn = a }
            if (changed.isNotEmpty()) manager.update(changed.mapNotNull { it.drawn })
            removed.clear(); added.clear(); changed.clear()
        }

        private inner class One(val options: PointAnnotationOptions) : MarkerMap.Drawn {
            var drawn: PointAnnotation? = null

            override fun remove() {
                added.remove(this); changed.remove(this)
                drawn?.let(removed::add)
            }
            override fun setIcon(icon: Bitmap) = change({ iconImageBitmap = icon }) { withIconImage(icon) }
            override fun setZIndex(z: Float) = change({ symbolSortKey = z.toDouble() }) { withSymbolSortKey(z.toDouble()) }
            override fun setRotation(degrees: Float) = change({ iconRotate = degrees.toDouble() }) { withIconRotate(degrees.toDouble()) }

            /** On the marker once it is drawn, else on what will be. */
            private inline fun change(now: PointAnnotation.() -> Unit, later: PointAnnotationOptions.() -> Unit) {
                val d = drawn
                if (d == null) options.later() else { d.now(); changed += this }
            }
        }
    }
}
