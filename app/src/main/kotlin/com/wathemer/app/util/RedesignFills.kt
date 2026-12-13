// WhatsApp's redesigned surfaces in the theme's colours with glass off: how far a raised surface sits off its page, and which fill each one takes.
package com.wathemer.app.util

import com.wathemer.app.hooks.ColorSeeds
import com.wathemer.app.settings.photo.ColorMath
import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.roundToInt

object RedesignFills {

    /** WhatsApp's own lightness step from its page to the grouped rows that sit on it. */
    const val ROW_LIFT = 3.4

    /** WhatsApp's own lightness step from its page to its floating tab bar. */
    const val PILL_LIFT = 7.35

    private const val WHITE = 0xFFFFFF

    private const val BLACK = 0x000000

    private const val OPAQUE = 0xFF000000.toInt()

    /** Halvings of the mix, far finer than one step of a colour channel. */
    private const val HALVINGS = 24

    /** CIE lightness of [rgb], from 0 for black to 100 for white; alpha is ignored. */
    fun lightness(rgb: Int): Double {
        val y = ColorMath.luminance(rgb)
        return if (y <= 216.0 / 24389.0) y * 24389.0 / 27.0 else 116.0 * cbrt(y) - 16.0
    }

    /** The page colour the Background colour [background] gives by [night], moved off the seeds as the colour engine moves it: by night, then by day. */
    fun page(background: Int, night: Boolean): Int {
        val b = ColorSeeds.dodgeCollision(background, ColorSeeds.BACKGROUND)
        return if (night) b else ColorSeeds.dodgeDayCollision(b, ColorSeeds.BACKGROUND_DAY)
    }

    /** A surface [lift] lighter than the page by night and darker by day, the other way when the page has no room; opaque and off the seeds. */
    fun raised(background: Int, night: Boolean, lift: Double): Int {
        val base = ColorMath.opaque(page(background, night) and WHITE)
        val step = step(base, if (night) WHITE else BLACK, lift) ?: step(base, if (night) BLACK else WHITE, lift) ?: base
        val off = if (night) ColorSeeds.dodgeCollision(step, emptyList()) else ColorSeeds.dodgeDayCollision(step, emptyList())
        return off or OPAQUE
    }

    /** [base] mixed toward [toward] until its lightness has moved by [lift], or null when [toward] itself is nearer than that. */
    private fun step(base: Int, toward: Int, lift: Double): Int? {
        val start = lightness(base)
        if (abs(lightness(toward) - start) < lift) return null
        var near = 0.0
        var far = 1.0
        repeat(HALVINGS) {
            val mid = (near + far) / 2
            if (abs(lightness(ColorMath.mix(base, toward, mid)) - start) < lift) near = mid else far = mid
        }
        return ColorMath.mix(base, toward, far)
    }

    /** One colour as a fill whose two ends agree, so a tint can neither flatten nor recolour it. */
    fun solid(colour: Int): FillGradient = FillGradient(colour, colour, FillGradient.DIR_DOWN, FillGradient.MODE_INSIDE)

    /** The floating tab bar's pill: the bar's gradient or colour, else a lift off the Background colour, else WhatsApp's own. */
    fun pill(bar: Int, barGradient: FillGradient?, background: Int, night: Boolean): FillGradient? = when {
        barGradient != null -> barGradient
        bar != 0 -> solid(bar)
        background != 0 -> solid(raised(background, night, PILL_LIFT))
        else -> null
    }

    /** [g]'s colour at ([x], [y]) of a [w] by [h] box, as the fill draws it there. */
    fun colourAt(g: FillGradient, x: Float, y: Float, w: Float, h: Float): Int {
        val a = FillGradient.axis(g.dir, w, h)
        val dx = a[2] - a[0]
        val dy = a[3] - a[1]
        val len2 = dx * dx + dy * dy
        val t = if (len2 <= 0f) 0f else (((x - a[0]) * dx + (y - a[1]) * dy) / len2).coerceIn(0f, 1f)
        return mix(g.from, g.to, t)
    }

    /** The one colour [g] shows all along the line from ([x0], [y0]) to ([x1], [y1]) of a [w] by [h] box, or null when it changes along it. */
    fun colourAlong(g: FillGradient, x0: Float, y0: Float, x1: Float, y1: Float, w: Float, h: Float): Int? {
        val c = colourAt(g, x0, y0, w, h)
        return if (colourAt(g, x1, y1, w, h) == c) c else null
    }

    /** [a] to [b] at [t], channel by channel with alpha, as a fill's gradient blends. */
    private fun mix(a: Int, b: Int, t: Float): Int {
        var out = 0
        for (shift in intArrayOf(24, 16, 8, 0)) {
            val x = (a ushr shift) and 0xFF
            val y = (b ushr shift) and 0xFF
            out = out or ((x + (y - x) * t).roundToInt().coerceIn(0, 255) shl shift)
        }
        return out
    }
}
