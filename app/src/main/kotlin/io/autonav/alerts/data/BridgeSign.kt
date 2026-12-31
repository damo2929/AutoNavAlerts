// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import androidx.core.graphics.createBitmap
import io.autonav.alerts.core.poi.BridgeHeight
import org.json.JSONObject
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Every low bridge's icon (DESIGN.md §6.5b "Signs", owner 2026-12-31): the Highway Code's "No vehicles over height
 * shown", with the bridge's own signed height. To the Department for Transport's drawing P 629.2A, in units of its
 * 750 mm sign and its Transport Heavy figures (`assets/transport-heavy.json`); `tools/bridge-signs.py` draws the same
 * sign as SVG: change both together. The height comes from the set's name (`BridgeHeight`), in feet and inches or in metres as the
 * source gives it, never converted; with no height known the sign has no figures. Hard rule 6: nothing is
 * PocketGPSWorld's artwork. Any thread; `IconRepository` caches the bitmaps.
 */
class BridgeSignPainter(private val context: Context) {
    /** One character: its tile's width and its outlines, in stroke widths from the tile's left and the line it stands on. */
    private class Glyph(val width: Float, val shapes: List<FloatArray>)

    private val glyphs: Map<Char, Glyph> by lazy {
        val all = JSONObject(context.assets.open("transport-heavy.json").bufferedReader().use { it.readText() })
        all.keys().asSequence().filter { it != "_" }.associate { k ->
            val g = all.getJSONObject(k)
            val shapes = g.getJSONArray("shapes")
            k.single() to Glyph(g.getDouble("width").toFloat(), (0 until shapes.length()).map { i ->
                val s = shapes.getJSONArray(i)
                FloatArray(s.length() * 2) { n -> s.getJSONArray(n / 2).getDouble(n % 2).toFloat() }
            })
        }
    }

    /** The sign for the bridge set named [name] ("PGW Bridge - 13ft 6in"), [sizePx] square. */
    fun draw(name: String, sizePx: Int): Bitmap {
        val out = createBitmap(sizePx, sizePx)
        val c = Canvas(out).apply { scale(sizePx / SIGN, sizePx / SIGN) }
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        c.drawCircle(MID, MID, MID, p.apply { color = RED })
        c.drawCircle(MID, MID, MID - BORDER, p.apply { color = Color.WHITE })
        val ink = Path().apply { fillType = Path.FillType.EVEN_ODD }
        // The two arrowheads, 60 degrees, 25 inside the ring.
        ink.moveTo(MID - HEAD / 2, 100f); ink.rLineTo(HEAD, 0f); ink.rLineTo(-HEAD / 2, HEAD * sqrt(3f) / 2); ink.close()
        ink.moveTo(MID - HEAD / 2, 650f); ink.rLineTo(HEAD, 0f); ink.rLineTo(-HEAD / 2, -HEAD * sqrt(3f) / 2); ink.close()
        addFigures(ink, figures(name))
        c.drawPath(ink, p.apply { color = Color.BLACK })
        return out
    }

    /** The one line of [figures], each run with its size, the tiles centred across the sign. */
    private fun addFigures(ink: Path, figures: List<Pair<String, Float>>) {
        var x = MID - figures.sumOf { (text, stroke) -> text.sumOf { glyphs.getValue(it).width.toDouble() } * stroke }.toFloat() / 2
        for ((text, stroke) in figures) for (ch in text) {
            val g = glyphs.getValue(ch)
            for (s in g.shapes) {
                for (i in s.indices step 2) {
                    val px = x + s[i] * stroke
                    val py = BASELINE + s[i + 1] * stroke
                    if (i == 0) ink.moveTo(px, py) else ink.lineTo(px, py)
                }
                ink.close()
            }
            x += g.width * stroke
        }
    }

    companion object {
        private const val SIGN = 750f
        private const val MID = SIGN / 2
        private const val BORDER = 75f
        private const val HEAD = 110f
        /** A stroke width: a quarter of the 100 x-height, the larger of the drawing's two. */
        private const val STROKE = 25f
        private const val BASELINE = MID + 70f
        /** The red GOV.UK gives for sign images. */
        val RED = 0xFFE31017.toInt()

        /**
         * "PGW Bridge - 13ft 6in" → `13-6"`, the drawing's characters: '-' is its feet mark with the hyphen. "NR Bridge - 4.1m"
         * → `4.` with a smaller `1m`, as the drawing has metres. In the unit the source gives, never converted. Empty with no height. Pure.
         */
        fun figures(name: String): List<Pair<String, Float>> {
            val cm = BridgeHeight.parseCm(name) ?: return emptyList()
            val metres = BridgeHeight.SIGNED_METRES.find(name)?.groupValues?.get(1)
            if (metres == null || name.contains("ft", ignoreCase = true)) return (cm / 2.54).roundToInt().let { listOf("${it / 12}-${it % 12}\"" to STROKE) }
            val whole = metres.substringBefore('.')
            return if ('.' in metres) listOf("$whole." to STROKE, metres.substringAfter('.') + "m" to STROKE * 0.8f) else listOf(whole to STROKE, "m" to STROKE * 0.8f)
        }
    }
}
