// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0
// Joint co-developed by Damien Dye and AI assistants (Claude, Qwen3.5 4B)

package io.autonav.alerts.map

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.View
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat

/**
 * What the map buttons share (DESIGN.md §8 "Map buttons", "Looking like Google Maps"): a fixed
 * dp size and one palette that follows the car's light or dark mode with the host's own buttons
 * (owner, 2026-12-26): near-white with near-black icons by day, dark grey with white icons by night. The satellite toggle, the zoom pill, recenter and the Stop X extend
 * it; `MapSurface` places them (down the right edge, hard rule 4; the Stop X under the turn card is
 * the owner's one exception) and reads [heightDp] to stack the column. Main thread.
 */
abstract class MapButton(context: Context, private val widthDp: Int, val heightDp: Int) : View(context) {
    protected val density = resources.displayMetrics.density
    protected val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = NIGHT_BG }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = density; color = DAY_EDGE }
    private val shape = RectF()

    /** The icons' and labels' colour on [bg]. */
    protected val ink: Int get() = if (dark) Color.WHITE else DAY_INK

    /** Night colours or day ones; redrawn only on a change (hard rule 3). */
    var dark = true
        set(v) {
            if (v == field) return
            field = v
            bg.color = if (v) NIGHT_BG else DAY_BG
            invalidate()
        }

    /** The button's body: the whole view with round ends, and by day an edge so it shows on a pale map. */
    protected fun drawBody(canvas: Canvas) {
        shape.set(0f, 0f, width.toFloat(), height.toFloat())
        val r = minOf(shape.width(), shape.height()) / 2
        canvas.drawRoundRect(shape, r, r, bg)
        if (dark) return
        // Half the stroke inside, so it isn't cut off at the view's edge.
        shape.inset(density / 2, density / 2)
        canvas.drawRoundRect(shape, r - density / 2, r - density / 2, edge)
    }

    /** A fixed size in dp, whatever the parent offers. */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension((widthDp * density).toInt(), (heightDp * density).toInt())
    }

    /** Draws [icon] in [ink], in the [size] px square whose top-left corner is ([left], [top]). */
    protected fun drawIcon(canvas: Canvas, icon: Drawable, left: Int, top: Int, size: Int) {
        icon.setTint(ink)
        icon.setBounds(left, top, left + size, top + size)
        icon.draw(canvas)
    }

    companion object {
        // Night is our own grey at 92 %; day is the host's button and icon colours, sampled on the bench (§8).
        internal val NIGHT_BG = Color.argb(235, 32, 33, 36)
        internal val DAY_BG = Color.rgb(248, 249, 253)
        internal val DAY_INK = Color.rgb(24, 26, 28)
        internal val DAY_EDGE = Color.argb(50, 0, 0, 0)
    }
}

/**
 * A round map button (DESIGN.md §8): recenter, in the column down the right of the car map under the
 * satellite toggle and the zoom pill, and the Stop X under the turn card while a route is guided.
 * Taps arrive through the surface's onClick and run [onTap].
 *
 * Created by `MapSurface.attach` only from car API 5 (before that there is no `onClick`, so the
 * host's own strip has recenter instead) and released with the surface; main thread. It is the
 * one recenter and the one stop on the car screen (hard rule 2; the SDK's are turned off), and it is
 * drawn once, never on a timer (hard rule 3).
 *
 * @param onTap run by `MapSurface.onClick` when the tap lands inside the button.
 */
class MapButtonView(context: Context, @DrawableRes iconRes: Int, val onTap: () -> Unit) : MapButton(context, SIZE_DP, SIZE_DP) {
    private val icon = ContextCompat.getDrawable(context, iconRes)!!.mutate()

    /** The disc and its tinted icon; runs only on a size or colour change. */
    override fun onDraw(canvas: Canvas) {
        drawBody(canvas)
        // The icon fills the middle half of the disc.
        val inset = (width * 0.25f).toInt()
        drawIcon(canvas, icon, inset, inset, width - 2 * inset)
    }

    companion object {
        /** The round button's diameter (§8 "Map buttons": a 56 dp recenter). */
        const val SIZE_DP = 56
        /** Space between buttons in the column. */
        const val GAP_DP = 10
    }
}
