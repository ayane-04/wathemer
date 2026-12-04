// Colour maths for the photo theme: sRGB light, WCAG contrast, OKLab hue and the percentile the dim rule reads.
package com.wathemer.app.settings.photo

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** Every colour is an Int; the channel helpers ignore alpha, and results that are colours come back opaque. */
internal object ColorMath {

    fun red(c: Int): Int = (c shr 16) and 0xFF

    fun green(c: Int): Int = (c shr 8) and 0xFF

    fun blue(c: Int): Int = c and 0xFF

    fun opaque(r: Int, g: Int, b: Int): Int = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    fun opaque(rgb: Int): Int = rgb or (0xFF shl 24)

    /** A channel in 0..255, possibly between steps, to linear light. */
    fun toLinear(v: Double): Double {
        val c = v / 255.0
        return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    /** Linear light back to a channel in 0..255, unclamped. */
    fun fromLinear(l: Double): Double {
        val c = if (l <= 0.0031308) l * 12.92 else 1.055 * max(l, 0.0).pow(1.0 / 2.4) - 0.055
        return c * 255.0
    }

    fun luminance(r: Double, g: Double, b: Double): Double = toLinear(r) * 0.2126 + toLinear(g) * 0.7152 + toLinear(b) * 0.0722

    fun luminance(c: Int): Double = luminance(red(c).toDouble(), green(c).toDouble(), blue(c).toDouble())

    /** WCAG 2 contrast ratio, 1 to 21. */
    fun contrast(a: Int, b: Int): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    /** Python's round: halves go to the even neighbour, which the theme tables were tuned with. */
    fun roundChannel(v: Double): Int = Math.rint(min(255.0, max(0.0, v))).toInt()

    /** [a] toward [b] by [t], channel by channel in sRGB. */
    fun mix(a: Int, b: Int, t: Double): Int = opaque(
        roundChannel(red(a) * (1 - t) + red(b) * t),
        roundChannel(green(a) * (1 - t) + green(b) * t),
        roundChannel(blue(a) * (1 - t) + blue(b) * t),
    )

    // ── OKLab ──

    private val M1 = arrayOf(
        doubleArrayOf(0.4122214708, 0.5363325363, 0.0514459929),
        doubleArrayOf(0.2119034982, 0.6806995451, 0.1073969566),
        doubleArrayOf(0.0883024619, 0.2817188376, 0.6299787005),
    )
    private val M2 = arrayOf(
        doubleArrayOf(0.2104542553, 0.7936177850, -0.0040720468),
        doubleArrayOf(1.9779984951, -2.4285922050, 0.4505937099),
        doubleArrayOf(0.0259040371, 0.7827717662, -0.8086757660),
    )
    private val M1I = invert(M1)
    private val M2I = invert(M2)

    private fun invert(m: Array<DoubleArray>): Array<DoubleArray> {
        val a = m[0][0]; val b = m[0][1]; val c = m[0][2]
        val d = m[1][0]; val e = m[1][1]; val f = m[1][2]
        val g = m[2][0]; val h = m[2][1]; val i = m[2][2]
        val det = a * (e * i - f * h) - b * (d * i - f * g) + c * (d * h - e * g)
        return arrayOf(
            doubleArrayOf((e * i - f * h) / det, (c * h - b * i) / det, (b * f - c * e) / det),
            doubleArrayOf((f * g - d * i) / det, (a * i - c * g) / det, (c * d - a * f) / det),
            doubleArrayOf((d * h - e * g) / det, (b * g - a * h) / det, (a * e - b * d) / det),
        )
    }

    /** L, a, b of a colour. */
    fun toOklab(c: Int): DoubleArray = toOklab(red(c).toDouble(), green(c).toDouble(), blue(c).toDouble())

    fun toOklab(r: Double, g: Double, b: Double): DoubleArray {
        val lin = doubleArrayOf(toLinear(r), toLinear(g), toLinear(b))
        val lms = DoubleArray(3) { i -> cbrt(M1[i][0] * lin[0] + M1[i][1] * lin[1] + M1[i][2] * lin[2]) }
        return DoubleArray(3) { i -> M2[i][0] * lms[0] + M2[i][1] * lms[1] + M2[i][2] * lms[2] }
    }

    /** OKLab back to sRGB channels in 0..255, unclamped. */
    fun fromOklab(l: Double, a: Double, b: Double): DoubleArray {
        val lms = DoubleArray(3) { i -> (M2I[i][0] * l + M2I[i][1] * a + M2I[i][2] * b).let { it * it * it } }
        return DoubleArray(3) { i -> fromLinear(M1I[i][0] * lms[0] + M1I[i][1] * lms[1] + M1I[i][2] * lms[2]) }
    }

    /** The colour's OKLCH hue in degrees, 0 up to 360. */
    fun oklchHue(c: Int): Double {
        val lab = toOklab(c)
        return (Math.toDegrees(atan2(lab[2], lab[1])) % 360.0 + 360.0) % 360.0
    }

    fun oklchChroma(c: Int): Double {
        val lab = toOklab(c)
        return hypot(lab[1], lab[2])
    }

    /** The shorter way round between two hues, 0 to 180. */
    fun hueDiff(a: Double, b: Double): Double {
        val d = abs(a - b) % 360.0
        return min(d, 360.0 - d)
    }

    /** The [p]th percentile (0 to 100) the way numpy's default does: linear between the two nearest ranks. */
    fun percentile(values: DoubleArray, p: Double): Double {
        val sorted = values.copyOf()
        sorted.sort()
        val virtual = (sorted.size - 1) * (p / 100.0)
        val previous = floor(virtual).toInt().coerceIn(0, sorted.size - 1)
        val next = min(previous + 1, sorted.size - 1)
        val t = virtual - previous
        val lo = sorted[previous]
        val hi = sorted[next]
        val diff = hi - lo
        return if (t >= 0.5) hi - diff * (1 - t) else lo + diff * t
    }
}
