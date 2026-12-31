// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.map

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import android.graphics.Rect
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.RelativeSizeSpan
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import com.mapbox.navigation.base.ExperimentalMapboxNavigationAPI
import com.mapbox.navigation.base.ExperimentalPreviewMapboxNavigationAPI
import com.mapbox.navigation.base.formatter.DistanceFormatterOptions
import com.mapbox.navigation.base.formatter.UnitType
import com.mapbox.navigation.base.road.model.Road
import com.mapbox.navigation.base.speed.model.SpeedLimitSign
import com.mapbox.navigation.base.trip.model.RouteProgress
import com.mapbox.navigation.core.formatter.MapboxDistanceFormatter
import com.mapbox.navigation.core.trip.session.LocationMatcherResult
import com.mapbox.navigation.tripdata.maneuver.api.MapboxManeuverApi
import com.mapbox.navigation.tripdata.progress.api.MapboxTripProgressApi
import com.mapbox.navigation.tripdata.progress.model.DistanceRemainingFormatter
import com.mapbox.navigation.tripdata.progress.model.EstimatedTimeOfArrivalFormatter
import com.mapbox.navigation.tripdata.progress.model.TimeRemainingFormatter
import com.mapbox.navigation.tripdata.progress.model.TripProgressUpdateFormatter
import com.mapbox.navigation.tripdata.speedlimit.api.MapboxSpeedInfoApi
import com.mapbox.navigation.ui.components.MapboxExtendableButton
import com.mapbox.navigation.ui.components.maneuver.view.MapboxManeuverView
import com.mapbox.navigation.ui.components.maps.roadname.view.MapboxRoadNameView
import com.mapbox.navigation.ui.components.speedlimit.model.CurrentSpeedDirection
import com.mapbox.navigation.ui.components.speedlimit.model.MapboxSpeedInfoOptions
import com.mapbox.navigation.ui.components.speedlimit.view.MapboxSpeedInfoView
import com.mapbox.navigation.ui.components.status.model.StatusFactory
import com.mapbox.navigation.ui.components.status.view.MapboxStatusView
import com.mapbox.navigation.ui.components.tripprogress.view.MapboxTripProgressView
import com.mapbox.navigation.ui.components.voice.view.MapboxAudioGuidanceButton
import io.autonav.alerts.R
import io.autonav.alerts.core.nav.BottomRow
import com.mapbox.navigation.ui.components.R as Ui

/**
 * Mapbox's own navigation views on the car map (DESIGN.md §19.5a): the turn banner with lanes, trip progress, speed and
 * limit, road name and buttons, in the car's light or dark. A new one for each surface and each change of light.
 *
 * No touch reaches a view on Android Auto: [tap] says which button a tap on the surface hit. Hard rules it upholds: the
 * buttons are on the right, Stop alone on the left (rule 4); a value that hasn't changed is not drawn again (rule 3).
 * Main thread.
 *
 * @param narrow the map is too narrow for the host's button (§8): every button is ours.
 * @param scale the car screen's own scale for our overlays, over its density.
 */
@OptIn(ExperimentalPreviewMapboxNavigationAPI::class, ExperimentalMapboxNavigationAPI::class)
class MapboxPanels(base: Context, scale: Float, dark: Boolean, imperial: Boolean, private val withButtons: Boolean, private val narrow: Boolean, private val act: Actions) {
    /** What the buttons do. */
    interface Actions {
        fun toggleSound()
        fun zoom(by: Float)
        fun recenter()
        fun stop()
        fun report()
        fun search()
        fun reportCamera()
        fun more()
        /** The trip card is another width, so the road's name has more or less room. */
        fun rowChanged()
    }

    /** Mapbox made these for a phone held upright; here they are whole but slimmer, each at its own scale. */
    private val ctx = context(base, scale, dark)
    private val small = context(base, scale * SMALL, dark)
    /** The trip, the road's name and the speed are bigger than the rest (owner, 2026-12-31). */
    private val tripCtx = context(base, scale * SMALL * TRIP_SCALE, dark)
    private val d = ctx.resources.displayMetrics.density

    private val maneuver = MapboxManeuverView(context(base, scale * SLIM * TURN_SCALE, dark)).apply { upcomingManeuverRenderingEnabled = false }
    private val status = MapboxStatusView(ctx).apply { isVisible = false }
    /** Top left: the turn, or the reroute message. */
    private val turn = FrameLayout(ctx).apply {
        addView(maneuver, FrameLayout.LayoutParams(MATCH, WRAP))
        addView(status, FrameLayout.LayoutParams(WRAP, WRAP))
        isVisible = false
    }
    private val trip = MapboxTripProgressView(tripCtx)
    private val stop = button(R.drawable.ic_action_close, tripCtx)
    /** Bottom left: the trip, and Stop at its end. */
    private val info = LinearLayout(ctx).apply {
        gravity = Gravity.CENTER_VERTICAL
        setBackgroundResource(Ui.drawable.mapbox_bg_button)
        setPadding(tripPx(10), tripPx(3), tripPx(4), tripPx(3))
        addView(trip, LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = tripPx(8) })
        if (withButtons) addView(stop.apply { background = null }, LinearLayout.LayoutParams(WRAP, WRAP))
        isVisible = false
    }

    private val speed = MapboxSpeedInfoView(context(base, scale * SLIM * ROW_SCALE, dark)).apply {
        applyOptions(
            MapboxSpeedInfoOptions.Builder().renderWithSpeedSign(SpeedLimitSign.VIENNA).showUnit(true).showSpeedWhenUnavailable(true)
                .currentSpeedDirection(CurrentSpeedDirection.END).build(),
        )
        isVisible = false
    }

    private val roadName = MapboxRoadNameView(context(base, scale * ROAD_SCALE, dark)).apply {
        setBackgroundResource(Ui.drawable.mapbox_road_name_view_background)
        setPadding(roadPx(12), roadPx(4), roadPx(12), roadPx(4))
        setTextColor(ctx.getColor(Ui.color.colorOnSurface))
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        isVisible = false
    }
    /** At the right end of the bottom row, so a camera alert has the middle (§19.5a). */
    private val roadBox = FrameLayout(ctx).apply { addView(roadName, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.END or Gravity.CENTER_VERTICAL)) }

    private val sound = MapboxAudioGuidanceButton(small).apply { unmute() }
    /** Traffic and road reports to Mapbox (§19.5b): [showReport]. */
    private val report = button(R.drawable.ic_action_feedback).apply { isVisible = false }
    private val zoomIn = button(R.drawable.ic_action_zoom_in)
    private val zoomOut = button(R.drawable.ic_action_zoom_out)
    private val recenter = button(R.drawable.ic_action_recenter).apply { isVisible = false }
    /** Search and the camera report, beside the host's More (§8 "Action strip"). */
    private val search = button(R.drawable.ic_action_search)
    private val camera = button(R.drawable.ic_action_add_camera)
    private val strip = LinearLayout(ctx).apply { isVisible = false }
    /** The 3 dots, on a narrow map only, where the host's own is not shown (§8). */
    private val more = button(R.drawable.ic_action_more)
    /** Down the right: sound, + and − at the edge, always there; the traffic report, and recentre when it is needed, beside them (owner, 2026-12-31). */
    private val column = LinearLayout(ctx)

    init {
        // Search and the camera report beside the host's 3 dots, or on a [narrow] map everything in two columns (§8).
        if (withButtons && narrow) { column.addView(stack(search, camera, report, recenter)); column.addView(stack(more, sound, zoomIn, zoomOut)) }
        else if (withButtons) { strip.addView(search); strip.addView(camera); column.addView(stack(report, recenter)); column.addView(stack(sound, zoomIn, zoomOut)) }
    }


    private val buttons: List<Triple<View, String, () -> Unit>> = if (!withButtons) emptyList() else listOf(
        Triple(search, "search", act::search), Triple(camera, "camera", act::reportCamera), Triple(more, "more", act::more), Triple(stop, "stop", act::stop), Triple(sound, "sound", act::toggleSound), Triple(report, "report", act::report), Triple(zoomIn, "zoom+") { act.zoom(1f) },
        Triple(zoomOut, "zoom-") { act.zoom(-1f) }, Triple(recenter, "recenter", act::recenter),
    )

    private val units = DistanceFormatterOptions.Builder(ctx).unitType(if (imperial) UnitType.IMPERIAL else UnitType.METRIC)
        // Yards, as on British signs, whatever the phone's language: an American one gives feet (hard rule 15).
        .locale(java.util.Locale.UK).build()
    private val maneuvers = MapboxManeuverApi(MapboxDistanceFormatter(units))
    private val progress = MapboxTripProgressApi(
        TripProgressUpdateFormatter.Builder(ctx)
            .distanceRemainingFormatter(DistanceRemainingFormatter(units))
            .timeRemainingFormatter(TimeRemainingFormatter(ctx))
            .estimatedTimeOfArrivalFormatter(EstimatedTimeOfArrivalFormatter(ctx))
            .build(),
    )

    private val unit = if (imperial) "mph" else "km/h"

    private fun px(dp: Int) = (dp * d).toInt()
    private fun tripPx(dp: Int) = px(dp * TRIP_SCALE)
    private fun roadPx(dp: Int) = px(dp * ROAD_SCALE)
    private fun px(dp: Float) = (dp * d).toInt()
    private fun button(icon: Int, of: Context = small) = MapboxExtendableButton(of).apply {
        setState(MapboxExtendableButton.State(icon, null, 0))
        iconImage.imageTintList = ColorStateList.valueOf(ctx.getColor(Ui.color.colorOnSurface))
    }

    private fun stack(vararg views: View) = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; views.forEach(::addView) }

    /** The one look of every button on the right (§8 "Action strip"): the host's shape and its size, [size] across. */
    private fun shape(v: View, size: Int, gap: Int) {
        v.background = GradientDrawable().apply { setColor(ctx.getColor(Ui.color.colorSurface)); cornerRadius = size * CORNER }
        v.elevation = px(2).toFloat()
        // Mapbox's padding is for a button wider than it is high: it pushes the icon off the middle of a square one.
        v.setPadding(0, 0, 0, 0)
        v.findViewById<View>(Ui.id.iconImage)?.updateLayoutParams { width = size / 2; height = size / 2 }
        v.layoutParams = LinearLayout.LayoutParams(size, size).apply { marginEnd = if (v in inRow) gap else 0; bottomMargin = if (!narrow && (v === search || v === camera)) 0 else px(GAP_DP) }
    }
    private val inRow = setOf<View>(search, camera, report, recenter)

    /** Puts the views on [root], under anything added after. */
    fun addTo(root: FrameLayout) {
        root.addView(turn, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP or Gravity.START))
        root.addView(info, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.START))
        root.addView(speed, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.END))
        root.addView(roadBox, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.START))
        root.addView(strip, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP or Gravity.END))
        root.addView(column, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP or Gravity.END))
    }

    fun removeFrom(root: FrameLayout) {
        maneuvers.cancel()
        listOf(turn, info, roadBox, speed, strip, column).forEach(root::removeView)
    }

    /**
     * The two rows and the buttons (§19.5a), in surface pixels. [map] is the part of the surface our map shows in; the
     * rest are distances from the surface's edges: [top] and [bottom] clear of the host, [columnTop] under its
     * buttons, [stripWidth] what those take of the top right. [host] is the host's
     * button at the top right, whose size ours beside it take, and [columnButton] that of those below; [beside] shows Search and the camera report next to it, or in
     * its place when it is at the bottom ([hostBelow]); on a [narrow] map there is none of the host's and [host] is ours. The bottom row ends at [rowRight], clear of it there.
     */
    fun place(map: Rect, top: Int, bottom: Int, columnTop: Int, stripWidth: Int, host: Rect, columnButton: Int, hostGap: Int, beside: Boolean, hostBelow: Boolean, rowRight: Int, surfaceWidth: Int) {
        val edge = px(EDGE_DP)
        val left = map.left + edge
        turn.updateLayoutParams<FrameLayout.LayoutParams> {
            width = (map.right - stripWidth - edge - left).coerceIn(px(TURN_MIN_DP * TURN_SCALE), px(TURN_MAX_DP * TURN_SCALE))
            leftMargin = left
            topMargin = top
        }
        // Always over the road's name, on every screen (owner, 2026-12-31), and clear of an alert beside it.
        speed.updateLayoutParams<FrameLayout.LayoutParams> { rightMargin = surfaceWidth - rowRight + edge }
        info.updateLayoutParams<FrameLayout.LayoutParams> { leftMargin = left; bottomMargin = bottom }
        rowLeft = left
        // The road's name has what the trip or Mapbox's logo leaves of the row. No room to read it, no name.
        rowEnd = rowRight - edge
        rowBottom = bottom
        // The trip as it is now, or as long as it gets before it has anything in it.
        val before = if (!routeShown) px(LOGO_DP) else tripWidth.takeIf { it > 0 } ?: px(INFO_DP * TRIP_SCALE)
        val room = rowEnd - (left + before) - edge
        roadFits = room >= px(ROAD_MIN_DP * ROAD_SCALE)
        roadName.maxWidth = room.coerceIn(px(ROAD_MIN_DP * ROAD_SCALE), px(ROAD_MAX_DP * ROAD_SCALE))
        roadBox.updateLayoutParams<FrameLayout.LayoutParams> {
            width = room.coerceAtLeast(px(ROAD_MIN_DP * ROAD_SCALE))
            leftMargin = rowEnd - width
        }
        lift()
        column.updateLayoutParams<FrameLayout.LayoutParams> { rightMargin = surfaceWidth - host.right; topMargin = columnTop }
        val inStrip = beside && !narrow
        if (strip.isVisible != inStrip) strip.isVisible = inStrip
        val dots = beside && narrow && !hostBelow
        if (more.isVisible != dots) more.isVisible = dots
        val inColumn = beside || !narrow
        for (v in listOf(search, camera)) if (v.isVisible != inColumn) v.isVisible = inColumn
        for (v in listOf(search, camera, more)) shape(v, host.width(), hostGap)
        for (v in listOf(sound, report, recenter, zoomIn, zoomOut)) shape(v, columnButton, hostGap)
        strip.updateLayoutParams<FrameLayout.LayoutParams> { rightMargin = surfaceWidth - if (hostBelow) host.right + hostGap else host.left; topMargin = host.top }
    }
    private var roadFits = true
    private var rowLeft = 0
    private var rowEnd = 0
    private var rowBottom = 0
    private var roadUp = false

    /** The road's name on the row or, for an alert that needs its place, a line [up], the limit and speed always over it (§12.1). */
    fun raiseRoad(up: Boolean) {
        if (roadUp == up) return
        roadUp = up
        lift()
    }

    private fun lift() {
        val line = if (roadUp) tripPx(ROW_DP) + px(EDGE_DP) / 2 else 0
        speed.updateLayoutParams<FrameLayout.LayoutParams> { bottomMargin = rowBottom + tripPx(ROW_DP) + px(EDGE_DP) / 2 + line }
        roadBox.updateLayoutParams<FrameLayout.LayoutParams> { bottomMargin = rowBottom + line }
    }

    /** An alert [want] wide by the car at [carX]: beside what is in the bottom row now, from [start] with no trip there. */
    fun rowFor(want: Int, carX: Int, start: Int): BottomRow {
        val any = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        val tripEnd = if (routeShown) { info.measure(any, any); rowLeft + info.measuredWidth } else 0
        val roadStart = if (roadFits && roadShown != null) { roadName.measure(View.MeasureSpec.makeMeasureSpec(roadName.maxWidth, View.MeasureSpec.AT_MOST), any); rowEnd - roadName.measuredWidth } else rowEnd
        val from = if (routeShown) rowLeft else start
        return BottomRow.of(want, carX, from, maxOf(tripEnd, from), roadStart, rowEnd, px(EDGE_DP), px(CAR_DP))
    }

    /** The bottom row's height with a gap over it. */
    val rowHeight: Int get() = tripPx(ROW_DP) + px(EDGE_DP)

    /** Makes way for a camera alert on the trip's row. */
    fun coverTrip(covered: Boolean) {
        val on = routeShown && !covered
        if (info.isVisible != on) info.isVisible = on
    }

    /** The button at ([x], [y]) on the surface, or the nearest within [slop]: it acts, and its name comes back. */
    fun tap(root: ViewGroup, x: Float, y: Float, slop: Float): String? {
        val boxes = buttons.mapIndexedNotNull { i, (v, _, _) ->
            if (!v.isShown) return@mapIndexedNotNull null
            val b = Rect(0, 0, v.width, v.height).also { root.offsetDescendantRectToMyCoords(v, it) }
            io.autonav.alerts.core.nav.TapTargets.Box(i, b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())
        }
        val (_, name, action) = io.autonav.alerts.core.nav.TapTargets.pick(x, y, boxes, slop)?.let(buttons::get) ?: return null
        action()
        return name
    }

    /** The guided route's views, or none. Lay out again after a change. */
    fun showRoute(on: Boolean) {
        if (routeShown == on) return
        routeShown = on
        turn.isVisible = on
        info.isVisible = on
    }
    private var routeShown = false

    /** The traffic report button, or not. */
    fun showReport(on: Boolean) { if (report.isVisible != on) report.isVisible = on }

    /** The sound button's picture. */
    fun showSound(muted: Boolean) {
        if (muted == soundMuted) return
        soundMuted = muted
        if (muted) sound.mute() else sound.unmute()
    }
    private var soundMuted = false

    /** The trip card's own width, 0 before it has anything in it. */
    private var tripWidth = 0

    /** The car moved along the route: the turn, its lanes, and what is left of the trip. */
    fun onProgress(p: RouteProgress) {
        val turns = maneuvers.getManeuvers(p)
        maneuver.renderManeuvers(turns)
        // Mapbox's whole sentence for the end doesn't fit a slim banner.
        turns.onValue { list ->
            val end = list.firstOrNull()?.primary?.takeIf { it.type == "arrive" } ?: return@onValue
            val side = end.modifier?.takeIf { it == "left" || it == "right" }
            maneuver.findViewById<TextView>(Ui.id.primaryManeuverText)?.text = if (side == null) "Destination" else "Destination on $side"
        }
        turns.onValue { list ->
            val key = list.firstOrNull()?.primary?.id
            if (key != shieldsFor) { shieldsFor = key; maneuvers.getRoadShields(list) { maneuver.renderManeuverWith(it) } }
        }
        trip.render(progress.getTripProgress(p))
        info.measure(0, 0)
        if (info.measuredWidth != tripWidth) { tripWidth = info.measuredWidth; act.rowChanged() }
    }
    private var shieldsFor: String? = null

    /** "Rerouting…" while a new route is fetched. */
    fun rerouting(on: Boolean) {
        if (on == status.isVisible) return
        status.isVisible = on
        maneuver.isVisible = !on
        if (on) status.render(StatusFactory.buildStatus("Rerouting…", 0, false, true)) else status.cancel(false)
    }

    /**
     * The speed and the limit in the driver's units; hidden with null [now]. Mapbox draws them from [match], its own limit
     * for the road. The numbers put in are the car's own speed, and [limit], which can be a camera's where Mapbox has none.
     */
    fun showSpeed(match: LocationMatcherResult?, now: Int?, limit: Int?) {
        if (match == null || now == null) { if (speed.isVisible) speed.isVisible = false; shown = null; return }
        if (shown == now to limit) return
        shown = now to limit
        speeds.updatePostedAndCurrentSpeed(match, units)?.let(speed::render)
        // The unit under the number, as on Mapbox's American sign (owner, 2026-12-30); its round one has none.
        speed.speedInfoPostedSpeedVienna.apply {
            maxLines = 2
            setTextColor(ctx.getColor(R.color.sign_number))
            text = SpannableStringBuilder(limit?.toString() ?: "–").append("\n").append(unit, RelativeSizeSpan(UNIT_SIZE), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        speed.speedInfoCurrentSpeedVienna.text = now.toString()
        // Red for being over the limit.
        speed.speedInfoCurrentSpeedVienna.setTextColor(ctx.getColor(if (limit != null && now > limit) R.color.speed_over else R.color.speed_ok))
        // Always next to the limit, not only over it (§8.4).
        speed.speedInfoCurrentSpeedVienna.isVisible = true
        speed.isVisible = true
    }
    private var shown: Pair<Int, Int?>? = null
    private val speeds = MapboxSpeedInfoApi()

    /** The road the car is on; not while an alert is over it ([covered]). True when it is another road than before. */
    fun showRoad(road: Road?, covered: Boolean): Boolean {
        val name = road?.takeIf { it.components.isNotEmpty() }
        val changed = name != null && name != roadShown
        if (changed) { roadShown = name; roadName.renderRoadName(name!!) }
        val on = name != null && roadName.text.isNotBlank() && roadFits && !covered
        if (roadName.isVisible != on) roadName.isVisible = on
        return changed
    }
    private var roadShown: Road? = null

    /** Recentre only while the map isn't on the car, route or not (owner, 2026-12-31). */
    fun showRecenter(on: Boolean) { if (recenter.isVisible != on) recenter.isVisible = on }

    companion object {
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        /** How much of their phone size the turn and the speed have, and the trip and the buttons. */
        private const val SLIM = 0.62f
        private const val SMALL = 0.78f
        /** From the map's edges, and between buttons. */
        private const val EDGE_DP = 8
        private const val GAP_DP = 6
        /** Every button's corner as a share of its size: the host's own. */
        private const val CORNER = 0.3f
        private const val ROW_DP = 48
        /** How far the car's marker reaches from its middle. */
        private const val CAR_DP = 44
        /** The trip card, the road's name and the speed with its limit, over their first size: owner, 2026-12-31, "15% bigger". */
        private const val ROW_SCALE = 1.15f
        /** The trip and the road's name also take the 16 dp that was kept under the row (owner, 2026-12-31): each that much higher. */
        private const val TRIP_SCALE = 1.54f
        private const val ROAD_SCALE = 1.92f
        /** The turn, over its first size: owner, 2026-12-31, "12% bigger". */
        private const val TURN_SCALE = 1.12f
        private const val TURN_MIN_DP = 110
        private const val TURN_MAX_DP = 300
        /** The trip at its longest ("12 hr 59 min"). */
        private const val INFO_DP = 236
        /** The least and most a road name takes, and what the logo does. */
        private const val ROAD_MIN_DP = 108
        private const val ROAD_MAX_DP = 320
        private const val LOGO_DP = 110
        private const val UNIT_SIZE = 0.38f

        /** [base] at the car screen's own scale for what we draw, light or dark: for these views and the map itself. */
        fun context(base: Context, scale: Float, dark: Boolean): Context {
            val c = Configuration(base.resources.configuration)
            c.densityDpi = (c.densityDpi * scale).toInt()
            // Mapbox's landscape turn banner is 375 dp wide whatever the room; the other one fits its width.
            c.orientation = Configuration.ORIENTATION_PORTRAIT
            c.uiMode = (c.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or (if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO)
            return ContextThemeWrapper(base.createConfigurationContext(c), R.style.MapboxPanels)
        }
    }
}
