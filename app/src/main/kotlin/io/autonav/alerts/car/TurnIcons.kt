// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.car

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.ContextThemeWrapper
import androidx.core.graphics.createBitmap
import com.mapbox.navigation.tripdata.maneuver.api.MapboxLaneIconsApi
import com.mapbox.navigation.tripdata.maneuver.api.MapboxTurnIconsApi
import com.mapbox.navigation.tripdata.maneuver.model.LaneIndicator
import com.mapbox.navigation.tripdata.maneuver.model.TurnIconResources
import io.autonav.alerts.R
import io.autonav.alerts.nav.LaneInfo
import io.autonav.alerts.nav.TurnPicture

/**
 * Mapbox's pictures of turns and lanes, white, for Android Auto's turn card and the cluster (DESIGN.md §19.5a). No state;
 * any thread.
 */
class TurnIcons(context: Context) {
    private val themed = ContextThemeWrapper(context, R.style.TurnIcons)

    /** The picture of [p], or null when Mapbox has none for it. */
    fun turn(p: TurnPicture): Bitmap? {
        val icon = turns.generateTurnIcon(p.type, p.degrees?.toFloat(), p.modifier, p.drivingSide).value ?: return null
        return createBitmap(TURN_PX, TURN_PX).also { draw(Canvas(it), icon.icon ?: return null, icon.shouldFlipIcon, 0, TURN_PX) }
    }

    /** [lanes] side by side, the ones to take bright. */
    fun lanes(lanes: List<LaneInfo>): Bitmap {
        val bmp = createBitmap(LANE_PX * lanes.size, LANE_PX)
        val canvas = Canvas(bmp)
        lanes.forEachIndexed { i, l ->
            val icon = laneIcons.getTurnLane(
                LaneIndicator.Builder().isActive(l.active).directions(l.directions).drivingSide(l.drivingSide ?: "right")
                    .apply { l.activeDirection?.let(::activeDirection) }.build(),
            )
            draw(canvas, icon.drawableResId, icon.shouldFlip, i * LANE_PX, LANE_PX, if (l.active) 255 else DIM)
        }
        return bmp
    }

    private fun draw(c: Canvas, res: Int, flip: Boolean, x: Int, side: Int, alpha: Int = 255) {
        val d = themed.getDrawable(res)?.mutate() ?: return
        c.save()
        c.translate(x.toFloat(), 0f)
        if (flip) c.scale(-1f, 1f, side / 2f, side / 2f)
        d.alpha = alpha
        d.setBounds(0, 0, side, side)
        d.draw(c)
        c.restore()
    }

    private companion object {
        /** Big enough for a card at the densest car screen. */
        const val TURN_PX = 192
        const val LANE_PX = 96
        const val DIM = 110
        val turns = MapboxTurnIconsApi(TurnIconResources.defaultIconSet())
        val laneIcons = MapboxLaneIconsApi()
    }
}
