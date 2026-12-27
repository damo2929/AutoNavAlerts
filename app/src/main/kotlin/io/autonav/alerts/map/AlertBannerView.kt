// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0
// Joint co-developed by Damien Dye and AI assistants (Claude, Qwen3.5 4B)

package io.autonav.alerts.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.text.TextPaint
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout

/**
 * The alert banner at the bottom of the car map (DESIGN.md §12.1): icon, text, subtitle and a
 * progress bar for the alert's time. Shown and hidden in place with a short fade; tapping it
 * (via the surface's onClick) dismisses it.
 *
 * The icon and text are centred together in the banner, which sits at the bottom centre of the map.
 *
 * GPU work (§12.1): the background, icon and text are drawn once per alert into a hardware layer
 * (a GPU texture); the progress bar is its own view whose scale is animated on the render thread,
 * so nothing is redrawn while the bar runs.
 *
 * Lifecycle: created by `MapSurface.attach` as a child of the map window's frame (after the
 * SDK view and the speed panel) and placed by `MapSurface.layoutOverlays` at the bottom centre of
 * the visible area, 16 px up; it goes with the surface on release. `NavSession.showCard`
 * calls [show] on the main thread when `AlertCards` gives a card its turn (§12.1); `MapSurface.onClick`
 * hit-tests the tap and calls [dismiss].
 *
 * Hard rules: the one alert surface on the map, with no buttons on it (rule 2; Mute is in More);
 * drawn once per alert and otherwise only animated on the render thread, never redrawn on a
 * timer (rule 3).
 */
class AlertBannerView(context: Context, scale: Float = 1f) : FrameLayout(context) {
    private var icon: Bitmap? = null
    private var title = ""
    private var subtitle = ""
    /** The title and subtitle after ellipsising to the width, done once in [fitText]. */
    private var titleShown: CharSequence = ""
    private var subtitleShown: CharSequence = ""
    /** Where the icon starts, so the icon and text sit centred in the banner. */
    private var contentX = 0f
    private var alertId: Long? = null

    /** Pixels per dp of this card: the screen's, times its scale (`OverlayScale`, §12.1). */
    private val density = resources.displayMetrics.density * scale
    // The look of §12.1: #202124 at 92 % (235/255), title white, subtitle grey, the two lines as high as the icon.
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(235, 32, 33, 36) }
    private val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = TITLE_DP * this@AlertBannerView.density }
    private val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(200, 202, 206); textSize = SUBTITLE_DP * this@AlertBannerView.density }
    private val rect = RectF()
    private val hideRunnable = Runnable { hide() }

    /** Left and right of the content, and between the icon and the text. */
    private val pad = 12 * density
    /** Above the icon and the text: they sit at the top, so no height is wasted on a small screen (§12.1). */
    private val padTop = TOP_DP * density
    // The progress bar: 4 dp, #8AB4F8 on a dark track, straight under the icon (§12.1).
    private val barH = (BAR_DP * density).toInt()
    private fun pill(color: Int) = GradientDrawable().apply { setColor(color); cornerRadius = barH / 2f }
    private val track = View(context).apply { background = pill(Color.argb(255, 70, 72, 77)) }
    private val bar = View(context).apply { background = pill(Color.rgb(138, 180, 248)); pivotX = 0f; scaleX = 0f }

    init {
        setWillNotDraw(false)
        val lp = { LayoutParams(LayoutParams.MATCH_PARENT, barH, Gravity.BOTTOM).apply {
            leftMargin = pad.toInt(); rightMargin = pad.toInt(); bottomMargin = (BAR_BOTTOM_DP * density).toInt()
        } }
        addView(track, lp())
        addView(bar, lp())
        visibility = GONE
        alpha = 0f
    }

    /** The POI the banner is showing, or null when hidden. */
    val showing: Long? get() = alertId

    /**
     * Shows or updates the banner. The same [id] (a later stage for the same POI) updates it in place.
     *
     * @param id the POI id, the banner's identity (§12.1 "Identity").
     * @param icon the set's icon bitmap (128 px from `IconRepository`), or none.
     * @param title the alert text; [subtitle] the distance and limit line, may be empty.
     * @param durationMs how long it stays: 8 s, or 7 s for a passing alert (§12.1); restarted by every call.
     */
    fun show(id: Long, icon: Bitmap?, title: String, subtitle: String, durationMs: Long) {
        // A different POI, or a return from hidden, fades in; the same POI changes text with no fade (§12.1).
        val fresh = alertId != id || visibility != VISIBLE
        alertId = id
        this.icon = icon
        this.title = title
        this.subtitle = subtitle
        fitText()
        removeCallbacks(hideRunnable)
        postDelayed(hideRunnable, durationMs)
        if (fresh) {
            visibility = VISIBLE
            // The static content lives in a GPU texture while the banner is up.
            setLayerType(LAYER_TYPE_HARDWARE, null)
            animate().cancel()
            animate().alpha(1f).setDuration(FADE_MS).start()
        }
        // The bar fills over the alert's time, animated on the render thread (no redraws here).
        bar.animate().cancel()
        bar.scaleX = 0f
        bar.animate().scaleX(1f).setDuration(durationMs).setInterpolator(LinearInterpolator()).start()
        invalidate() // the new text, drawn once into the layer
    }

    /** Called after a tap dismissed the banner, so the next waiting card can show (§12.1); set by `AlertCards`' show step. */
    var onDismissed: (() -> Unit)? = null

    /** A tap: hides the banner and says so. */
    fun dismiss() {
        hide()
        onDismissed?.invoke()
    }

    /** Hides the banner with the 150 ms fade: on a tap, or when its time runs out. Safe when already hidden. */
    fun hide() {
        removeCallbacks(hideRunnable)
        alertId = null
        bar.animate().cancel()
        animate().cancel()
        animate().alpha(0f).setDuration(FADE_MS).withEndAction {
            visibility = GONE
            setLayerType(LAYER_TYPE_NONE, null) // free the texture while hidden
        }.start()
    }

    /** Always [heightPx] high; the width is whatever `MapSurface` lays out (up to [MAX_WIDTH_DP]). */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(heightPx(density), MeasureSpec.EXACTLY))
    }

    /** A new width (the host's visible area changed): the text is fitted and centred again, once. */
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        fitText()
    }

    private val iconSize = ICON_DP * density
    private val iconSpace get() = if (icon != null) iconSize + pad else 0f

    /**
     * Shortens the text to the width and centres the icon and text in the banner, once per alert
     * or size change, not on every frame.
     */
    private fun fitText() {
        val textWidth = (width - iconSpace - pad * 2).coerceAtLeast(0f)
        titleShown = TextUtils.ellipsize(title, titlePaint, textWidth, TextUtils.TruncateAt.END)
        subtitleShown = if (subtitle.isEmpty()) "" else TextUtils.ellipsize(subtitle, subPaint, textWidth, TextUtils.TruncateAt.END)
        val used = maxOf(titlePaint.measureText(titleShown, 0, titleShown.length),
            subPaint.measureText(subtitleShown, 0, subtitleShown.length))
        contentX = ((width - iconSpace - used) / 2).coerceAtLeast(pad)
    }

    // Runs once per show (into the hardware layer), not per frame: the bar animates on its own.
    override fun onDraw(canvas: Canvas) {
        // 12 dp corners (§12.1).
        val r = 12 * density
        rect.set(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawRoundRect(rect, r, r, bg)
        icon?.let { b ->
            rect.set(contentX, padTop, contentX + iconSize, padTop + iconSize)
            canvas.drawBitmap(b, null, rect, null)
        }
        val x = contentX + iconSpace
        // Baselines from the text's own size: the title's capitals start at the icon's top, the subtitle right under it.
        val titleY = padTop + titlePaint.textSize * 0.82f
        canvas.drawText(titleShown, 0, titleShown.length, x, titleY, titlePaint)
        if (subtitleShown.isNotEmpty()) {
            canvas.drawText(subtitleShown, 0, subtitleShown.length, x, titleY + subPaint.textSize * 1.12f, subPaint)
        }
    }

    companion object {
        /** The banner's height (§12.1); `MapSurface.applyPadding` keeps the car above it. */
        fun heightPx(density: Float): Int = ((TOP_DP + ICON_DP + BAR_GAP_DP + BAR_DP + BAR_BOTTOM_DP) * density).toInt()
        /** The icon's side (owner, 2026-12-26: 15 % smaller than 48). */
        const val ICON_DP = 41
        private const val TOP_DP = 6
        private const val BAR_DP = 4
        private const val TITLE_DP = 22f
        private const val SUBTITLE_DP = 17f
        /** Under the timer bar, and between it and the icon. */
        private const val BAR_BOTTOM_DP = 4
        private const val BAR_GAP_DP = 2
        /** Narrower than this its text is cut short: on a small map it then takes all the free width instead of centring on the car. */
        const val MIN_WIDTH_DP = 300
        /** Widest the banner gets, so it stays a banner on wide screens. */
        const val MAX_WIDTH_DP = 544
        /** Fade in and out, never a slide (§12.1). */
        private const val FADE_MS = 150L
    }
}
