// The ink that reads on a glass bubble a user's colour tints, worked out from the glass programs' own arithmetic.
package com.wathemer.app.util

import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sqrt

/** Pure arithmetic with no Android type, so a desktop check can hold it against the programs. */
object GlassInk {

    /** Off every seed list, so the colour substitution leaves both alone. */
    const val LIGHT = 0xFFFEFEFE.toInt()
    const val DARK = 0xFF101417.toInt()

    /** The time's alpha, so it reads quieter than the message beside it. */
    private const val TIME_ALPHA = 0xB3

    /** Points sampled along a gradient; luminance dips inside an sRGB blend, so the ends alone are not enough. */
    private const val SAMPLES = 5

    private val LIGHT_LUMINANCE = luminance(LIGHT)
    private val DARK_LUMINANCE = luminance(DARK)

    /** The time's ink for a message [ink], 0 for none. */
    fun time(ink: Int): Int = if (ink == 0) 0 else (TIME_ALPHA shl 24) or (ink and 0xFFFFFF)

    /** LIGHT or DARK, whichever keeps more contrast at its worst over the tint on each grey of [backdrops]. */
    fun pick(from: Int, to: Int, gradient: Boolean, backdrops: FloatArray): Int {
        var light = Float.MAX_VALUE
        var dark = Float.MAX_VALUE
        val steps = if (gradient) SAMPLES else 1
        for (i in 0 until steps) {
            val t = if (steps == 1) 0f else i / (steps - 1f)
            // Mixed straight, as the programs mix the two tints.
            val a = mix(channel(from, 24), channel(to, 24), t)
            val r = mix(channel(from, 16), channel(to, 16), t)
            val g = mix(channel(from, 8), channel(to, 8), t)
            val b = mix(channel(from, 0), channel(to, 0), t)
            for (bd in backdrops) {
                // The glass blends in the display's encoded values, so the mix is per channel there, not of luminances.
                val l = luminance(over(r, a, bd), over(g, a, bd), over(b, a, bd))
                light = minOf(light, contrast(LIGHT_LUMINANCE, l))
                dark = minOf(dark, contrast(DARK_LUMINANCE, l))
            }
        }
        return if (light >= dark) LIGHT else DARK
    }

    /** WaThemer's glass over a grey [g]: the transmission's gamma, glow and bright cap, as the bubble program grades it. */
    fun waGrade(g: Float, gamma: Float, bloom: Float, bloomThreshold: Float, capCeil: Float, capKnee: Float): Float {
        var v = g.coerceIn(0f, 1f)
        if (gamma < 0.999f) v = v.pow(gamma)
        var lin = v * v
        if (bloom > 0f) lin += bloom * maxOf(lin - bloomThreshold, 0f)
        lin = lin.coerceIn(0f, 1f)
        if (capCeil > 0f && lin > capKnee) {
            val span = maxOf(capCeil - capKnee, 0.001f)
            lin = capKnee + span * (1f - exp(-(lin - capKnee) / span))
        }
        return sqrt(lin)
    }

    /** New Glass Style over a grey [g]: the tone, Apple's fill, the dim, then the stamp's [ambient] lift, as its program adds it. */
    fun iosGrade(g: Float, tone: FloatArray, fillGrey: Float, fillOpacity: Float, dim: Float, ambient: Float): Float {
        val toned = toneOf(g.coerceIn(0f, 1f), tone)
        return (toned + (fillGrey - toned) * fillOpacity) * (1f - dim) + ambient * (1f - 0.6f * toned)
    }

    /** The programs' nine-knot tone curve for a grey; fewer knots leave it as it is. */
    private fun toneOf(c: Float, tone: FloatArray): Float {
        if (tone.size < 9) return c
        val c8 = c * 8f
        var v = tone[0]
        for (k in 1..8) v += (tone[k] - tone[k - 1]) * (c8 - (k - 1)).coerceIn(0f, 1f)
        return v
    }

    private fun over(c: Float, a: Float, backdrop: Float): Float = (c * a + backdrop * (1f - a)).coerceIn(0f, 1f)

    private fun channel(c: Int, shift: Int): Float = ((c ushr shift) and 0xFF) / 255f

    private fun mix(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun contrast(x: Float, y: Float): Float = (maxOf(x, y) + 0.05f) / (minOf(x, y) + 0.05f)

    private fun luminance(c: Int): Float = luminance(channel(c, 16), channel(c, 8), channel(c, 0))

    /** WCAG relative luminance of an encoded sRGB colour. */
    private fun luminance(r: Float, g: Float, b: Float): Float = 0.2126f * linear(r) + 0.7152f * linear(g) + 0.0722f * linear(b)

    private fun linear(c: Float): Float = if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
}
