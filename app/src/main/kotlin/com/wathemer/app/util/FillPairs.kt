// The ready-made gradient pairs the colour sheet offers, and the second colour it suggests when a solid colour becomes a gradient.
package com.wathemer.app.util

import com.wathemer.app.settings.photo.ColorMath
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** A From and a To, both opaque. */
class FillPair(val from: Int, val to: Int)

object FillPairs {

    val ALL: List<FillPair> = listOf(
        FillPair(0xFF7B5CFF.toInt(), 0xFFFF4F9A.toInt()),
        FillPair(0xFF00B09B.toInt(), 0xFF96C93D.toInt()),
        FillPair(0xFFFF7E5F.toInt(), 0xFFFEB47B.toInt()),
        FillPair(0xFF2193B0.toInt(), 0xFF6DD5ED.toInt()),
        FillPair(0xFFEE0979.toInt(), 0xFFFF6A00.toInt()),
        FillPair(0xFF1D2B64.toInt(), 0xFFF8CDDA.toInt()),
        FillPair(0xFF11998E.toInt(), 0xFF38EF7D.toInt()),
        FillPair(0xFF232526.toInt(), 0xFF5A5F63.toInt()),
    )

    /** Below this OKLab chroma a colour has no hue worth turning. */
    private const val NEUTRAL = 0.03

    private const val TURN_DEGREES = 40.0

    private const val SHIFT = 0.14

    /** The colour a gradient from [from] ends on until the person picks one: its hue turned, or it lightened or darkened when it has none; alpha is kept. */
    fun second(from: Int): Int {
        val lab = ColorMath.toOklab(from)
        val chroma = hypot(lab[1], lab[2])
        val rgb = if (chroma < NEUTRAL) {
            ColorMath.fromOklab(if (lab[0] < 0.6) lab[0] + SHIFT else lab[0] - SHIFT, lab[1], lab[2])
        } else {
            val hue = atan2(lab[2], lab[1]) + Math.toRadians(TURN_DEGREES)
            ColorMath.fromOklab(lab[0], chroma * cos(hue), chroma * sin(hue))
        }
        return (from and 0xFF000000.toInt()) or (channel(rgb[0]) shl 16) or (channel(rgb[1]) shl 8) or channel(rgb[2])
    }

    private fun channel(v: Double): Int = Math.round(v).toInt().coerceIn(0, 255)
}
