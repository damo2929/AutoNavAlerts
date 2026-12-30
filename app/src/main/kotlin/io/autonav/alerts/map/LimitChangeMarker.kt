// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.model.BitmapDescriptor
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
import io.autonav.alerts.data.CameraIconPainter

/**
 * The next speed-limit change on the map (DESIGN.md §8.4a, owner 2026-12-30): the new limit as a
 * European-style sign, a red ring round its number, where the change starts. One marker, its image made
 * once per value; [show] moves or redraws it only when the value or the position changed (no shake,
 * hard rule 3). Called once a second at most; map calls are posted to the main thread.
 *
 * Lifecycle: created by `NavSession.onCreateScreen`, given the map in `MapSurface.onMapReady`,
 * fed from the session's once-a-second `tickLimitAhead` (never per fix, §8.4a) and cleared in the
 * session's `onDestroy`. It replaced the panel's "→ 30" chevron: one element per job (hard rule 2).
 * The number is in the display units; it reads upright at any map rotation (the marker isn't flat).
 *
 * @param density the car display's density, for the 36 dp sign.
 */
class LimitChangeMarker(private val density: Float) {
    /** The map to draw on; null before the map is ready or after the surface is released. */
    var map: GoogleMap? = null
    private val main = Handler(Looper.getMainLooper())
    private var marker: Marker? = null
    private var shownValue: Int? = null
    private var shownAt: LatLng? = null
    /** One image per limit value, made on first use and kept (a few values over a drive). */
    private val images = HashMap<Int, BitmapDescriptor>()

    /**
     * Shows [value] at ([lat], [lon]), or clears the marker with a null [value].
     *
     * @param value the new limit in the display units (mph or km/h), or null for no change ahead.
     * @param lat latitude and [lon] longitude in degrees of where the new limit starts.
     */
    fun show(value: Int?, lat: Double, lon: Double) {
        if (value == null || lat.isNaN() || lon.isNaN()) { clear(); return }
        val at = LatLng(lat, lon)
        // A few metres of drift between evaluations isn't a change worth a redraw.
        val moved = shownAt?.let { io.autonav.alerts.core.geo.Geo.distanceM(it.latitude, it.longitude, lat, lon) > MOVE_M } ?: true
        if (value == shownValue && !moved) return
        shownValue = value
        shownAt = at
        main.post {
            val m = map ?: return@post
            val icon = images.getOrPut(value) { BitmapDescriptorFactory.fromBitmap(draw(value)) }
            marker = marker?.apply {
                position = at
                setIcon(icon)
            } ?: m.addMarker(MarkerOptions().position(at).icon(icon).anchor(0.5f, 0.5f).zIndex(Z))
        }
    }

    /** Removes the marker: no change ahead, limits off, no heading, or the session ending. No-op when already clear. */
    fun clear() {
        if (shownValue == null && marker == null) return
        shownValue = null
        shownAt = null
        main.post { marker?.remove(); marker = null }
    }

    /**
     * The look of §8.4a (owner, 2026-12-30): a European-style limit sign, the number on white in a red ring, in the
     * camera icons' own ring and ink. It has no camera tab, which is what tells it from a camera.
     */
    internal fun draw(value: Int): Bitmap {
        val side = (SIZE_DP * density).toInt()
        val bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val mid = side / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        // The white disc is the face and, just outside the ring, a thin edge against the map.
        paint.color = Color.WHITE
        c.drawCircle(mid, mid, mid, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = side * RING_WIDTH
        paint.color = CameraIconPainter.RING
        c.drawCircle(mid, mid, mid - side * EDGE_WIDTH - paint.strokeWidth / 2, paint)
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = CameraIconPainter.INK
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
            textSize = side * (if (value >= 100) 0.34f else 0.46f)
        }
        c.drawText(value.toString(), mid, mid - (text.descent() + text.ascent()) / 2, text)
        return bmp
    }

    private companion object {
        /** The sign's diameter, the size of a camera icon (§8.1). */
        const val SIZE_DP = 36
        /** The ring and the white edge outside it, as shares of the diameter. */
        const val RING_WIDTH = 0.10f
        const val EDGE_WIDTH = 0.03f
        /** The change's point must move more than this (metres) before the marker is moved. */
        const val MOVE_M = 15.0
        /** Under every camera marker (they start at 1). */
        const val Z = 0.5f
    }
}
