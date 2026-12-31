// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.testing

import android.app.Application
import com.mapbox.api.directions.v5.models.DirectionsRoute
import com.mapbox.geojson.Point
import com.mapbox.geojson.utils.PolylineUtils
import com.mapbox.navigation.base.route.NavigationRoute
import dagger.hilt.internal.GeneratedComponent
import dagger.hilt.internal.GeneratedComponentManager
import io.autonav.alerts.core.nav.ZoneOutlines
import io.autonav.alerts.car.CarDeps
import io.autonav.alerts.data.PoiRepository
import io.autonav.alerts.data.PoiSourceType
import kotlinx.coroutines.runBlocking

/**
 * The test phone's `Application` for a whole car session (DESIGN.md §2, §15.1): `NavSession` asks Hilt for its
 * [CarDeps], and this answers with [deps], the real singletons a [CarScreenRig] built. Main thread; pins no hard rule.
 */
class CarTestApp : Application(), GeneratedComponentManager<Any> {
    lateinit var deps: CarDeps
    override fun generatedComponent(): Any = Component(deps)
    private class Component(d: CarDeps) : CarDeps by d, GeneratedComponent
}

/**
 * One of Mapbox's data classes with only [fields] set, made without its constructor, which wants native objects a JVM
 * test hasn't got. For reading back what we read from it, nothing else.
 */
inline fun <reified T : Any> bare(vararg fields: Pair<String, Any?>): T {
    val unsafe = sun.misc.Unsafe::class.java.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null) as sun.misc.Unsafe
    return (unsafe.allocateInstance(T::class.java) as T).also { o -> fields.forEach { (n, v) -> o.setPrivate(n, v) } }
}

/** A route of Mapbox's along [places] (latitude to longitude), as far as we read it: its id and its line. */
fun mapboxRoute(vararg places: Pair<Double, Double>): NavigationRoute {
    val line = PolylineUtils.encode(places.map { (lat, lon) -> Point.fromLngLat(lon, lat) }, 6)
    val (lat, lon) = places.first()
    val step = """{"distance":1,"duration":1,"weight":1,"geometry":"$line","mode":"driving","maneuver":{"location":[$lon,$lat],"type":"depart"}}"""
    val route = """{"distance":1,"duration":1,"weight":1,"weight_name":"auto","geometry":"$line","legs":[{"steps":[$step]}]}"""
    return bare("id" to places.joinToString(), "directionsRoute" to DirectionsRoute.fromJson(route))
}

/** A made-up charging zone (§6.6) round ([lat], [lon]): a square reaching [half] metres each way, with its set. */
fun CarScreenRig.zone(name: String, lat: Double, lon: Double, on: Boolean = true, half: Double = 300.0): Long = runBlocking {
    val n = half / 111_195.0; val e = n / kotlin.math.cos(Math.toRadians(lat))
    val square = listOf(-1 to -1, -1 to 1, 1 to 1, 1 to -1).map { (a, b) -> io.autonav.alerts.core.geo.LatLngPoint(lat + a * n, lon + b * e) }
    val repo = deps.pois()
    if (repo.outlines === ZoneOutlines.zones) repo.outlines = emptyMap()
    repo.outlines = repo.outlines!! + (name to ZoneOutlines.Zone(name, "Made up", null, "", listOf(square)))
    repo.addOfficialZones()
    val set = repo.sets().values.single { it.source == PoiSourceType.OFFICIAL_ZONE && it.name == name }
    repo.updateSet(set.copy(enabled = on))
    set.id
}
