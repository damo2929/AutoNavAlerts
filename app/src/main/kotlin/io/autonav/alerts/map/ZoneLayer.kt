// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.map

import android.graphics.Bitmap
import com.mapbox.geojson.Feature
import com.mapbox.geojson.FeatureCollection
import com.mapbox.geojson.MultiPolygon
import com.mapbox.geojson.Point
import com.mapbox.maps.MapView
import com.mapbox.maps.extension.style.expressions.dsl.generated.get
import com.mapbox.maps.extension.style.layers.Layer
import com.mapbox.maps.extension.style.layers.addLayer
import com.mapbox.maps.extension.style.layers.addLayerBelow
import com.mapbox.maps.extension.style.layers.generated.fillLayer
import com.mapbox.maps.extension.style.layers.generated.lineLayer
import com.mapbox.maps.extension.style.layers.generated.symbolLayer
import com.mapbox.maps.extension.style.layers.properties.generated.IconRotationAlignment
import com.mapbox.maps.extension.style.layers.properties.generated.SymbolPlacement
import com.mapbox.maps.extension.style.sources.addSource
import com.mapbox.maps.extension.style.sources.generated.geoJsonSource
import io.autonav.alerts.core.geo.LatLngLike

/**
 * The charging zones on the map (DESIGN.md §6.6): a light tint and the edge, under the roads' traffic and names, and the zone's
 * road sign along the edge, over those and under our markers, whose lowest layer is [below]. Drawn once for each style and again only when the zones change (no shake, hard rule 3).
 * Main thread; goes with its map.
 */
class ZoneLayer(private val view: MapView, private val below: String) {
    /** One zone to draw: its set's [key], its road [sign] with the sign's [icon] id, and its area. */
    class Shape(val key: Long, val icon: String, val sign: Bitmap, polygons: List<List<List<LatLngLike>>>) {
        internal val area: Feature = Feature.fromGeometry(
            MultiPolygon.fromLngLats(polygons.map { p -> p.map { ring -> ring.map { Point.fromLngLat(it.lon, it.lat) } } }),
        ).apply { addStringProperty(SIGN, NAME + icon) }
    }

    private var shapes: List<Shape> = emptyList()
    /** The night map: a lighter purple, or the edge is lost on it. For the next [draw]. */
    var dark = false

    /** Draws [now] in place of what was there; the same zones with the same signs change nothing. */
    fun show(now: List<Shape>) {
        if (now.map { it.key to it.icon } == shapes.map { it.key to it.icon }) return
        shapes = now
        draw()
    }

    /** Draws them again: a new style (day or night) has none. */
    fun draw() {
        val style = view.mapboxMap.style ?: return
        for (layer in LAYERS) if (style.styleLayerExists(layer)) style.removeStyleLayer(layer)
        if (style.styleSourceExists(NAME)) style.removeStyleSource(NAME)
        if (shapes.isEmpty()) return
        for (s in shapes.distinctBy { it.icon }) style.addImage(NAME + s.icon, s.sign)
        style.addSource(geoJsonSource(NAME) { featureCollection(FeatureCollection.fromFeatures(shapes.map { it.area })) })
        val purple = if (dark) NIGHT else DAY
        // The first of the map's own symbols, which is under its traffic.
        val ground = style.styleLayers.firstOrNull { it.type == "symbol" }?.id
        fun add(layer: Layer, under: String?) = if (under != null && style.styleLayerExists(under)) style.addLayerBelow(layer, under) else style.addLayer(layer)
        add(fillLayer(LAYERS[0], NAME) { fillColor(purple); fillOpacity(0.14) }, ground)
        add(lineLayer(LAYERS[1], NAME) { lineColor(purple); lineWidth(4.0); lineOpacity(0.9) }, ground)
        add(symbolLayer(LAYERS[2], NAME) {
            iconImage(get(SIGN)); symbolPlacement(SymbolPlacement.LINE); symbolSpacing(SIGN_EVERY)
            iconRotationAlignment(IconRotationAlignment.VIEWPORT); iconAllowOverlap(true); iconIgnorePlacement(true)
        }, below)
    }

    private companion object {
        const val NAME = "autonav-zones"
        const val SIGN = "sign"
        val LAYERS = listOf("$NAME-area", "$NAME-edge", "$NAME-signs")
        /** Not a colour of the traffic (green, amber, red) or the route (blue). */
        const val DAY = "#7B3FC4"
        const val NIGHT = "#B58CFF"
        /** Pixels from one sign to the next along the edge. */
        const val SIGN_EVERY = 300.0
    }
}
