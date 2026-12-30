// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.nav

import com.mapbox.bindgen.Value
import com.mapbox.common.TileStore
import com.mapbox.common.TileStoreOptions
import com.mapbox.maps.MapboxMap
import com.mapbox.maps.MapboxMapsOptions
import com.mapbox.navigation.base.options.PredictiveCacheLocationOptions
import com.mapbox.navigation.base.options.PredictiveCacheMapsOptions
import com.mapbox.navigation.base.options.PredictiveCacheNavigationOptions
import com.mapbox.navigation.base.options.PredictiveCacheOptions
import com.mapbox.navigation.core.MapboxNavigation
import com.mapbox.navigation.ui.maps.NavigationStyles
import com.mapbox.navigation.ui.maps.PredictiveCacheController

/**
 * Keeps the map and the roads ahead on the phone, so a drive goes on where there is no signal (DESIGN.md §19.5c): Mapbox's
 * own predictive cache, around the car, along the route and around its end.
 *
 * The map and the navigation share one [store]. The day and night maps are cached, satellite never (it is large, and
 * Mapbox refuses too many of its pictures, ISSUES B30). Nothing of ours goes to Mapbox: no camera, only which map tiles.
 *
 * [MapboxNav] owns it. Main thread only; [store] is first touched after the user's token is set (AGENTS.md §3.1 rule 5).
 */
class OfflineCache(private val log: (String) -> Unit) {
    /** The one tile store, limited to [QUOTA_BYTES]. */
    val store: TileStore by lazy {
        TileStore.create().also { it.setOption(TileStoreOptions.DISK_QUOTA, Value.valueOf(QUOTA_BYTES)) }
    }
    private var controller: PredictiveCacheController? = null
    private var map: MapboxMap? = null

    /** Before any map is made: the map reads and fills the same store as the navigation. */
    fun share() { MapboxMapsOptions.tileStore = store }

    /** The navigation is there: caching starts, for the map too when one is on screen. */
    fun start(nav: MapboxNavigation) {
        stop()
        controller = PredictiveCacheController(nav, OPTIONS).also { c ->
            c.predictiveCacheControllerErrorHandler =
                com.mapbox.navigation.ui.maps.PredictiveCacheControllerErrorHandler { log("error ${it?.take(160)}") }
        }
        log("started quota=${QUOTA_BYTES shr 20} MB")
        map?.let(::cacheMap)
    }

    /** The navigation is about to go. */
    fun stop() { controller?.onDestroy(); controller = null }

    /** A new map on the car's screen; every surface brings one (§19.5). */
    fun onMap(m: MapboxMap) { map = m; cacheMap(m) }

    /** Call before [m] is destroyed. */
    fun onMapGone(m: MapboxMap) {
        controller?.removeMapControllers(m)
        if (map === m) map = null
    }

    private fun cacheMap(m: MapboxMap) {
        controller?.createStyleMapControllers(m, false, listOf(NavigationStyles.NAVIGATION_DAY_STYLE, NavigationStyles.NAVIGATION_NIGHT_STYLE))
    }

    companion object {
        /** All the map and road data kept. Mapbox drops the oldest first. */
        const val QUOTA_BYTES = 500L * 1024 * 1024

        private fun around(car: Int, route: Int, end: Int) = PredictiveCacheLocationOptions.Builder()
            .currentLocationRadiusInMeters(car).routeBufferRadiusInMeters(route).destinationLocationRadiusInMeters(end).build()

        /** Metres (§19.5c). The roads reach further than the map: they are smaller, and a new route needs them. */
        internal val OPTIONS: PredictiveCacheOptions = PredictiveCacheOptions.Builder()
            .predictiveCacheNavigationOptions(PredictiveCacheNavigationOptions.Builder().predictiveCacheLocationOptions(around(20_000, 5_000, 20_000)).build())
            .predictiveCacheMapsOptionsList(listOf(PredictiveCacheMapsOptions.Builder().predictiveCacheLocationOptions(around(5_000, 2_000, 5_000)).build()))
            .build()
    }
}
