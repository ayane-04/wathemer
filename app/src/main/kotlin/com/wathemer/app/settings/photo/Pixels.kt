// A picture as ARGB pixels, and the two ways the photo theme shrinks one: area average for Celebi, centre sampling for Palette.
package com.wathemer.app.settings.photo

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Row-major ARGB, as Bitmap.getPixels gives them. */
internal class Pixels(val width: Int, val height: Int, val argb: IntArray) {

    val area: Long get() = width.toLong() * height

    /** The pixels that are there: alpha at least half, made fully opaque, in order. */
    fun opaqueArgb(): IntArray {
        var n = 0
        for (p in argb) if ((p ushr 24) >= 128) n++
        val out = IntArray(n)
        var i = 0
        for (p in argb) if ((p ushr 24) >= 128) out[i++] = p or (0xFF shl 24)
        return out
    }
}

internal object PixelOps {

    /** Each destination pixel is the average of the source it covers, partial pixels by their share; a picture already at or under [area] comes back as it is. */
    fun areaAverage(src: Pixels, area: Int): Pixels {
        if (src.area <= area) return src
        val ratio = sqrt(area.toDouble() / src.area.toDouble())
        val dw = min(src.width, ceil(src.width * ratio).toInt()).coerceAtLeast(1)
        val dh = min(src.height, ceil(src.height * ratio).toInt()).coerceAtLeast(1)
        return resample(src, dw, dh)
    }

    /** Skia's unfiltered scale: each destination pixel takes the source pixel under its centre. */
    fun centreSample(src: Pixels, dw: Int, dh: Int): Pixels {
        val out = IntArray(dw * dh)
        for (y in 0 until dh) {
            val sy = min(src.height - 1, floor((y + 0.5) * src.height / dh).toInt())
            for (x in 0 until dw) {
                val sx = min(src.width - 1, floor((x + 0.5) * src.width / dw).toInt())
                out[y * dw + x] = src.argb[sy * src.width + sx]
            }
        }
        return Pixels(dw, dh, out)
    }

    /** Palette's own shrink: centre sampling to [area] pixels with the sizes rounded up, and nothing for a picture already small enough. */
    fun paletteScale(src: Pixels, area: Int): Pixels {
        if (src.area <= area) return src
        val ratio = sqrt(area.toDouble() / src.area.toDouble())
        return centreSample(src, ceil(src.width * ratio).toInt(), ceil(src.height * ratio).toInt())
    }

    /** The source cells under each destination cell along one axis, with weights that add up to one. */
    private class Spans(src: Int, dst: Int) {
        val first = IntArray(dst)
        val offset = IntArray(dst + 1)
        val weights: DoubleArray

        init {
            val step = src.toDouble() / dst
            val w = ArrayList<Double>()
            for (d in 0 until dst) {
                val lo = d * step
                val hi = (d + 1) * step
                val start = floor(lo).toInt().coerceIn(0, src - 1)
                val end = (ceil(hi).toInt() - 1).coerceIn(start, src - 1)
                first[d] = start
                offset[d] = w.size
                for (i in start..end) w.add((min(hi, i + 1.0) - max(lo, i.toDouble())) / step)
            }
            offset[dst] = w.size
            weights = w.toDoubleArray()
        }

        fun count(d: Int): Int = offset[d + 1] - offset[d]
    }

    /** Two passes, across then down; a pixel less than half opaque counts for nothing, and a destination pixel without opaque cover stays transparent. */
    private fun resample(src: Pixels, dw: Int, dh: Int): Pixels {
        val sw = src.width
        val sh = src.height
        val across = Spans(sw, dw)
        // Per cell: red, green and blue summed with their weights, then the opaque weight.
        val mid = FloatArray(dw * sh * 4)
        for (y in 0 until sh) {
            val row = y * sw
            for (x in 0 until dw) {
                var r = 0.0
                var g = 0.0
                var b = 0.0
                var o = 0.0
                for (k in 0 until across.count(x)) {
                    val p = src.argb[row + across.first[x] + k]
                    if ((p ushr 24) < 128) continue
                    val w = across.weights[across.offset[x] + k]
                    r += w * ((p shr 16) and 0xFF)
                    g += w * ((p shr 8) and 0xFF)
                    b += w * (p and 0xFF)
                    o += w
                }
                val at = (y * dw + x) * 4
                mid[at] = r.toFloat()
                mid[at + 1] = g.toFloat()
                mid[at + 2] = b.toFloat()
                mid[at + 3] = o.toFloat()
            }
        }
        val down = Spans(sh, dh)
        val out = IntArray(dw * dh)
        for (y in 0 until dh) {
            for (x in 0 until dw) {
                var r = 0.0
                var g = 0.0
                var b = 0.0
                var o = 0.0
                for (k in 0 until down.count(y)) {
                    val w = down.weights[down.offset[y] + k]
                    val at = ((down.first[y] + k) * dw + x) * 4
                    r += w * mid[at]
                    g += w * mid[at + 1]
                    b += w * mid[at + 2]
                    o += w * mid[at + 3]
                }
                out[y * dw + x] = if (o < 0.5) 0 else ColorMath.opaque(channel(r / o), channel(g / o), channel(b / o))
            }
        }
        return Pixels(dw, dh, out)
    }

    private fun channel(v: Double): Int = (v + 0.5).toInt().coerceIn(0, 255)
}
