// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.map

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.StyleSpan
import android.view.Gravity
import android.widget.FrameLayout
import com.mapbox.navigation.base.ExperimentalMapboxNavigationAPI
import com.mapbox.navigation.base.ExperimentalPreviewMapboxNavigationAPI
import com.mapbox.navigation.ui.components.status.model.StatusFactory
import com.mapbox.navigation.ui.components.status.view.MapboxStatusView
import io.autonav.alerts.R
import com.mapbox.navigation.ui.components.R as Ui

/**
 * The camera alert on the car map (DESIGN.md §12.1, §19.5a): Mapbox's status message with the camera's icon, the alert's
 * text and, under it, the distance and limit. The one alert surface (hard rule 2), drawn once per alert (rule 3).
 *
 * Made by `MapSurface` with each surface and placed by it. `NavSession.showCard` calls [show] when it is this card's
 * turn; a tap on it calls [dismiss]. Main thread.
 */
@OptIn(ExperimentalPreviewMapboxNavigationAPI::class, ExperimentalMapboxNavigationAPI::class)
class CameraAlertView(context: Context) : FrameLayout(context) {
    private val d = resources.displayMetrics.density
    private val status = MapboxStatusView(context).apply {
        messageTextView.apply {
            maxLines = 2
            textSize = TEXT_SP
            includeFontPadding = false
        }
        setPadding((6 * d).toInt(), (5 * d).toInt(), (6 * d).toInt(), (5 * d).toInt())
        alpha = 0f
    }
    private val hideRunnable = Runnable { hide() }

    init { addView(status, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER)) }

    /** The POI the alert is about, or null when none is showing. */
    var showing: Long? = null
        private set(v) { field = v; onChanged?.invoke() }

    /** An alert came, changed its text or went: `MapSurface` places it again. */
    var onChanged: (() -> Unit)? = null
    /** Called after a tap dismissed the alert, so the next waiting card can show (§12.1). */
    var onDismissed: (() -> Unit)? = null

    /** Shows [title] over [subtitle] for [durationMs]; the same [id] (a later stage) changes it in place. */
    fun show(id: Long, icon: Bitmap?, title: String, subtitle: String, durationMs: Long) {
        removeCallbacks(hideRunnable)
        val text = SpannableStringBuilder(title)
        if (subtitle.isNotEmpty()) text.append("\n").append(subtitle, StyleSpan(Typeface.BOLD), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        status.render(StatusFactory.buildStatus(title, 0, false, false, R.drawable.ic_action_report))
        status.messageTextView.text = text
        icon?.let { status.iconImage.imageTintList = null; status.iconImage.setImageBitmap(it) }
        status.alpha = 1f
        showing = id
        postDelayed(hideRunnable, durationMs)
    }

    /** A tap: hides the alert and says so. */
    fun dismiss() {
        hide()
        onDismissed?.invoke()
    }

    /** Safe when already hidden. */
    fun hide() {
        removeCallbacks(hideRunnable)
        status.cancel(false)
        status.alpha = 0f
        showing = null
    }

    /** Light or dark by [themed]'s own setting, also while an alert is showing. */
    fun recolour(themed: Context) {
        val text = themed.getColor(Ui.color.mapbox_status_view_foreground)
        status.background = themed.getDrawable(Ui.drawable.mapbox_bg_rounded)
        status.messageTextView.setTextColor(text)
        // A camera's own picture keeps its colours.
        if (status.iconImage.imageTintList != null) status.iconImage.imageTintList = ColorStateList.valueOf(text)
    }

    /** What the icon and the edges take of the width, once measured. */
    private var beside = (ICON_DP * d).toInt()

    /** Its words [scale] times their first size; the picture is as high as both lines already: bigger than Mapbox made them (owner, 2026-12-31; DESIGN.md §12.1). */
    fun grow(scale: Float) {
        status.messageTextView.textSize = TEXT_SP * scale
        fun px(dp: Int) = (dp * d * scale).toInt()
        status.setPadding(px(6), px(5), px(6), px(5))
        onChanged?.invoke()
    }

    private fun measureWhole() = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED).let { status.measure(it, it) }

    /** As wide as [px] at most, icon and all. */
    fun fit(px: Int) { status.messageTextView.maxWidth = (px - beside).coerceAtLeast(0) }

    /** The width its whole text takes, up to [MAX_WIDTH_DP]. */
    fun wantedPx(): Int {
        fit((MAX_WIDTH_DP * d).toInt())
        measureWhole()
        // Measured, not a fixed number: with one too big the last words were cut off with room to spare (2026-12-31).
        beside = status.measuredWidth - status.messageTextView.measuredWidth
        return status.measuredWidth
    }

    companion object {
        private const val TEXT_SP = 16f
        /** The same before it is measured. */
        private const val ICON_DP = 74
        /** Its height, which the car is kept above. */
        const val HEIGHT_DP = 52
        private const val MAX_WIDTH_DP = 520
    }
}
