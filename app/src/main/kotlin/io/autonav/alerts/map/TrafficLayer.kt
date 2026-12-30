// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.map

import com.mapbox.bindgen.Value
import com.mapbox.maps.Style

/**
 * Mapbox's traffic on the satellite style, which has none of its own (DESIGN.md §19.5: traffic is on in both). Its road
 * styles draw it already. Under the road names.
 */
object TrafficLayer {
    private const val ID = "autonav-traffic"

    fun add(style: Style) {
        if (style.styleLayerExists(ID)) return
        style.addStyleSource(ID, json("""{"type":"vector","url":"mapbox://mapbox.mapbox-traffic-v1"}"""))
        style.addStyleLayer(json(LAYER), null)
        style.styleLayers.firstOrNull { it.type == "symbol" }?.let { style.moveStyleLayer(ID, com.mapbox.maps.LayerPosition(null, it.id, null)) }
    }

    private fun json(s: String): Value = Value.fromJson(s).value!!

    private const val LAYER = """{
        "id":"$ID","type":"line","source":"$ID","source-layer":"traffic",
        "layout":{"line-cap":"round","line-join":"round"},
        "paint":{
          "line-width":["interpolate",["linear"],["zoom"],8,1.5,14,3,18,8],
          "line-offset":["interpolate",["linear"],["zoom"],8,1,14,2,18,6],
          "line-color":["match",["get","congestion"],"low","#39c66d","moderate","#ff8c1a","heavy","#ff0015","severe","#981b25","#39c66d"]
        }}"""
}
