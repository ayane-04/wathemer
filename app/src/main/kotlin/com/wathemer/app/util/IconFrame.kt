// The maths of sizing a picture like WhatsApp's own glyph: where its ink is, the square that puts the ink at the right size, and that square's pixels.
package com.wathemer.app.util

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

object IconFrame {

    /** A pixel is ink from this alpha, a lower bar than the fit's so a faint edge is framed and never cut. */
    const val MIN_ALPHA = 24

    /** The share of its box the ink fills when WhatsApp's own glyph for a slot was never measured. */
    const val UNKNOWN_SHARE = 0.8f

    /** Ink shorter than this many pixels on its longer side is a speck, and nothing is framed round it. */
    const val MIN_INK_PX = 2f

    /** A framed picture is never smaller than this across. */
    const val MIN_OUT_PX = 8

    /** The least share a frame is asked for, so a bad row cannot ask for a frame many times the ink. */
    private const val LEAST_SHARE = 0.1f

    /** A second decode pays only when it gives this much more of the picture. */
    private const val REDECODE_GAIN = 1.3f

    /** How much of its box WhatsApp's own glyph for [key] fills on its longer side, alike for a slot's idle and `_on` look. */
    fun shareOf(key: String): Float = IconGuideTable.inkOf(key) ?: UNKNOWN_SHARE

    /** A square in the units of what it frames: where it starts and how long its side is. */
    class Frame(val left: Float, val top: Float, val side: Float)

    /** The square, centred on ink spanning [x0],[y0] to [x1],[y1], whose side makes the ink's longer side [share] of it; null for no ink, a speck under [minLong] or a number that is not one. */
    fun frameOf(x0: Float, y0: Float, x1: Float, y1: Float, share: Float, minLong: Float): Frame? {
        val long = max(x1 - x0, y1 - y0)
        if (!long.isFinite() || !(long > 0f) || !(long >= minLong) || !share.isFinite()) return null
        val side = long / share.coerceIn(LEAST_SHARE, 1f)
        val cx = (x0 + x1) / 2f
        val cy = (y0 + y1) / 2f
        if (!side.isFinite() || !cx.isFinite() || !cy.isFinite()) return null
        return Frame(cx - side / 2f, cy - side / 2f, side)
    }

    // ── Pixels ──

    /** A scan that has seen no ink yet: x0, y0, x1, y1 with the last two one past the ink. */
    fun emptyInk(width: Int, height: Int): IntArray = intArrayOf(width, height, 0, 0)

    /** Widens [ink] by the ink in one row of [width] ARGB pixels that starts at [offset] of [px] and lies at row [y]. */
    fun widen(ink: IntArray, px: IntArray, offset: Int, width: Int, y: Int) {
        var first = -1
        var last = -1
        for (x in 0 until width) {
            if ((px[offset + x] ushr 24) < MIN_ALPHA) continue
            if (first < 0) first = x
            last = x
        }
        if (first < 0) return
        if (first < ink[0]) ink[0] = first
        if (last + 1 > ink[2]) ink[2] = last + 1
        if (y < ink[1]) ink[1] = y
        if (y + 1 > ink[3]) ink[3] = y + 1
    }

    /** The ink of a whole [width] by [height] picture as x0, y0, x1, y1 with the last two one past it; null when it has none. */
    fun inkOf(px: IntArray, width: Int, height: Int): IntArray? {
        val ink = emptyInk(width, height)
        for (y in 0 until height) widen(ink, px, y * width, width, y)
        return ink.takeIf { it[2] > it[0] && it[3] > it[1] }
    }

    /** The frame for a finished scan; null when it found no ink worth framing. */
    fun frameOfInk(ink: IntArray, share: Float): Frame? =
        if (ink[2] > ink[0] && ink[3] > ink[1]) frameOf(ink[0].toFloat(), ink[1].toFloat(), ink[2].toFloat(), ink[3].toFloat(), share, MIN_INK_PX) else null

    /** The whole pixels of a [width] by [height] picture that [frame] covers, as x0, y0, x1, y1 with the last two one past; null when it covers none. */
    fun windowOf(frame: Frame, width: Int, height: Int): IntArray? {
        val x0 = max(floor(frame.left), 0f).toInt()
        val y0 = max(floor(frame.top), 0f).toInt()
        val x1 = min(ceil(frame.left + frame.side), width.toFloat()).toInt()
        val y1 = min(ceil(frame.top + frame.side), height.toFloat()).toInt()
        return if (x1 > x0 && y1 > y0) intArrayOf(x0, y0, x1, y1) else null
    }

    /** The pixels a framed picture keeps across: all its frame has, so nothing is enlarged, between [MIN_OUT_PX] and [cap]. */
    fun outSide(frameSide: Float, cap: Int): Int = ceil(frameSide).toInt().coerceIn(MIN_OUT_PX, max(cap, MIN_OUT_PX))

    /** The longer side to decode again at so a frame [frameSide] wide in a [decoded] picture gets [cap] pixels, or all a [source] holds; 0 when the first decode is enough. */
    fun redecodeSide(frameSide: Float, decoded: Int, source: Int, cap: Int): Int {
        if (!(frameSide > 0f) || decoded <= 0 || source <= decoded || cap <= 0) return 0
        val part = frameSide / decoded
        val wanted = min(ceil(cap / part), source.toFloat()).toInt()
        return if (wanted > decoded * REDECODE_GAIN) wanted else 0
    }

    /** [frame] laid on an [out] by [out] picture, area averaged from the [width] by [height] pixels of [px] that start at ([originX], [originY]) of the picture; transparent where the frame passes them. */
    fun resample(px: IntArray, width: Int, height: Int, originX: Int, originY: Int, frame: Frame, out: Int): IntArray {
        val result = IntArray(max(out, 0) * max(out, 0))
        if (width <= 0 || height <= 0 || out <= 0 || !frame.side.isFinite() || !(frame.side > 0f)) return result
        val step = frame.side / out
        val taps = ceil(step).toInt() + 2
        val colFirst = IntArray(out)
        val colCount = IntArray(out)
        val colWeight = FloatArray(out * taps)
        val rowFirst = IntArray(out)
        val rowCount = IntArray(out)
        val rowWeight = FloatArray(out * taps)
        spans(frame.left - originX, step, width, taps, colFirst, colCount, colWeight)
        spans(frame.top - originY, step, height, taps, rowFirst, rowCount, rowWeight)
        for (oy in 0 until out) {
            for (ox in 0 until out) {
                var a = 0f
                var r = 0f
                var g = 0f
                var b = 0f
                for (j in 0 until rowCount[oy]) {
                    val wy = rowWeight[oy * taps + j]
                    val line = (rowFirst[oy] + j) * width + colFirst[ox]
                    for (i in 0 until colCount[ox]) {
                        val p = px[line + i]
                        val w = (p ushr 24) * wy * colWeight[ox * taps + i]
                        a += w
                        r += w * ((p shr 16) and 0xFF)
                        g += w * ((p shr 8) and 0xFF)
                        b += w * (p and 0xFF)
                    }
                }
                result[oy * out + ox] = if (a < 0.5f) 0 else pack(a, r / a, g / a, b / a)
            }
        }
        return result
    }

    /** For each output position, the first source cell its span touches, how many it touches, and the share of the span each one fills. */
    private fun spans(start: Float, step: Float, size: Int, taps: Int, first: IntArray, count: IntArray, weight: FloatArray) {
        for (o in first.indices) {
            val lo = start + o * step
            val hi = lo + step
            val c0 = max(floor(lo), 0f).toInt()
            val c1 = min(ceil(hi), size.toFloat()).toInt()
            first[o] = c0
            val n = (c1 - c0).coerceIn(0, taps)
            count[o] = n
            for (k in 0 until n) {
                val c = (c0 + k).toFloat()
                weight[o * taps + k] = (min(hi, c + 1f) - max(lo, c)) / step
            }
        }
    }

    private fun pack(a: Float, r: Float, g: Float, b: Float): Int =
        (channel(a) shl 24) or (channel(r) shl 16) or (channel(g) shl 8) or channel(b)

    private fun channel(v: Float): Int = (v + 0.5f).toInt().coerceIn(0, 255)

    // ── Shapes ──

    /** The box a shape fills as x0, y0, x1, y1: its own bounds [l],[t],[r],[b] through [m] (a, b, c, d, e, f, or null for none), widened by a stroke of half-width [half] in the shape's own units. */
    fun shapeBox(l: Float, t: Float, r: Float, b: Float, m: FloatArray?, half: Float): FloatArray {
        if (m == null) return floatArrayOf(l - half, t - half, r + half, b + half)
        var x0 = Float.POSITIVE_INFINITY
        var y0 = Float.POSITIVE_INFINITY
        var x1 = Float.NEGATIVE_INFINITY
        var y1 = Float.NEGATIVE_INFINITY
        for (k in 0 until 4) {
            val x = if ((k and 1) == 0) l else r
            val y = if (k < 2) t else b
            val px = m[0] * x + m[2] * y + m[4]
            val py = m[1] * x + m[3] * y + m[5]
            x0 = min(x0, px)
            y0 = min(y0, py)
            x1 = max(x1, px)
            y1 = max(y1, py)
        }
        val grow = half * scaleOf(m)
        return floatArrayOf(x0 - grow, y0 - grow, x1 + grow, y1 + grow)
    }

    /** How much [m] (a, b, c, d, e, f) scales a length that has no direction, as a circle's radius: the geometric mean of its two axes' scales. */
    fun scaleOf(m: FloatArray): Float = sqrt(hypot(m[0], m[1]) * hypot(m[2], m[3]))

    /** The box that holds [a] and [b], both x0, y0, x1, y1; a box with no area adds nothing, and [a] is null until one that has some comes. */
    fun union(a: FloatArray?, b: FloatArray): FloatArray? {
        if (!(b[2] > b[0]) || !(b[3] > b[1])) return a
        return if (a == null) b.copyOf() else floatArrayOf(min(a[0], b[0]), min(a[1], b[1]), max(a[2], b[2]), max(a[3], b[3]))
    }
}
