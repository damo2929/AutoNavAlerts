// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.map

import android.content.Context
import com.mapbox.geojson.Point
import com.mapbox.maps.MapView
import com.mapbox.navigation.base.route.NavigationRoute
import com.mapbox.navigation.base.trip.model.RouteProgress
import com.mapbox.navigation.ui.maps.route.arrow.api.MapboxRouteArrowApi
import com.mapbox.navigation.ui.maps.route.arrow.api.MapboxRouteArrowView
import com.mapbox.navigation.ui.maps.route.arrow.model.RouteArrowOptions
import com.mapbox.navigation.ui.maps.route.line.api.MapboxRouteLineApi
import com.mapbox.navigation.ui.maps.route.line.api.MapboxRouteLineView
import com.mapbox.navigation.ui.maps.route.line.model.MapboxRouteLineApiOptions
import com.mapbox.navigation.ui.maps.route.line.model.MapboxRouteLineViewOptions

/**
 * The route on the map, all Mapbox's own (DESIGN.md §19.5a): coloured by its traffic, the chosen one over the others, the
 * part already driven gone, and an arrow at the next turn. Under the markers. Main thread; goes with its map.
 */
class RouteLine(context: Context, private val view: MapView, below: String) {
    private val api = MapboxRouteLineApi(MapboxRouteLineApiOptions.Builder().vanishingRouteLineEnabled(true).build())
    private val drawing = MapboxRouteLineView(MapboxRouteLineViewOptions.Builder(context).routeLineBelowLayerId(below).build())
    private val arrows = MapboxRouteArrowApi()
    private val arrowDrawing = MapboxRouteArrowView(RouteArrowOptions.Builder(context).build())
    private var routes: List<NavigationRoute> = emptyList()

    /** Draws [now], the chosen route first; the same ones again change nothing (hard rule 3). */
    fun show(now: List<NavigationRoute>) {
        if (now == routes) return
        routes = now
        draw()
    }

    /** Draws the routes again: a new style (day, night, satellite) has none. */
    fun draw() {
        val style = view.mapboxMap.style ?: return
        if (routes.isEmpty()) api.clearRouteLine { drawing.renderClearRouteLineValue(style, it) }
        else api.setNavigationRoutes(routes) { drawing.renderRouteDrawData(style, it) }
        arrowDrawing.render(style, arrows.clearArrows())
    }

    /** The car moved along the guided route: the arrow at the turn ahead. */
    fun onProgress(p: RouteProgress) {
        if (routes.firstOrNull()?.id != p.navigationRoute.id) return
        val style = view.mapboxMap.style ?: return
        api.updateWithRouteProgress(p) { drawing.renderRouteLineUpdate(style, it) }
        arrowDrawing.renderManeuverUpdate(style, arrows.addUpcomingManeuverArrow(p))
    }

    /** The car marker is drawn at [at]: the line ends there. */
    fun onMarker(at: Point) {
        if (routes.isEmpty()) return
        val style = view.mapboxMap.style ?: return
        drawing.renderRouteLineUpdate(style, api.updateTraveledRouteLine(at))
    }

    fun close() {
        api.cancel()
        drawing.cancel()
    }
}
