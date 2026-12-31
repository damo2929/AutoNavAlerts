// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.nav

import io.autonav.alerts.settings.AppSettings

/**
 * Everything Mapbox can avoid or allow on a route (DESIGN.md §19.6 "route options"): the words on the car screen and
 * the phone, and Mapbox's own name for it. The names are stored, so never rename one. In the order shown. Unpaved roads aren't here:
 * they are always avoided ([ALWAYS_AVOID]; owner, 2026-12-30). Pure data.
 */
enum class RouteOption(val title: String, val detail: String, val param: String, val allows: Boolean = false) {
    TOLLS("Avoid tolls", "Where there's a way round", "toll"),
    MOTORWAYS("Avoid motorways", "Where there's a way round", "motorway"),
    FERRIES("Avoid ferries", "Where there's a way round", "ferry"),
    TUNNELS("Avoid tunnels", "Where there's a way round", "tunnel"),
    CASH_TOLLS("Avoid cash-only tolls", "Tolls that take no card", "cash_only_tolls"),
    COUNTRY_BORDERS("Avoid country borders", "Not between Schengen countries", "country_border"),
    STATE_BORDERS("Avoid state borders", "Where a country has states", "state_border"),
    LANES_2("Use 2+ lanes", "Only with 2 or more in the car", "hov2", allows = true),
    LANES_3("Use 3+ lanes", "Only with 3 or more in the car", "hov3", allows = true),
    LANES_TOLL("Use toll car-share lanes", "They charge if you have too few in the car", "hot", allows = true);

    companion object {
        /** Avoided on every request, with no setting: tracks and gravel. */
        const val ALWAYS_AVOID = "unpaved"

        /** The car's first page; the rest are on the second (six rows at most while driving). */
        val FIRST_PAGE = entries.take(5)
        val SECOND_PAGE = entries.drop(5)
    }
}

/** What the driver has on. Tolls keep the setting they always had. */
val AppSettings.routeChoices: Set<RouteOption> get() = if (avoidTolls) routeOptions + RouteOption.TOLLS else routeOptions - RouteOption.TOLLS

fun AppSettings.withRoute(o: RouteOption, on: Boolean): AppSettings = when {
    o == RouteOption.TOLLS -> copy(avoidTolls = on)
    on -> copy(routeOptions = routeOptions + o)
    else -> copy(routeOptions = routeOptions - o)
}
