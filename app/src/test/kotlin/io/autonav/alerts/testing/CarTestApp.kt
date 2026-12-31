// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.testing

import android.app.Application
import dagger.hilt.internal.GeneratedComponent
import dagger.hilt.internal.GeneratedComponentManager
import io.autonav.alerts.car.CarDeps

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
