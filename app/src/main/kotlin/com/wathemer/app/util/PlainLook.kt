// What the screen options draw with glass off: neutral fills by night mode and a photo film by the ink, in colours no colour seed matches.
package com.wathemer.app.util

import com.wathemer.app.settings.photo.ColorMath
import kotlin.math.abs

object PlainLook {

    /** A tile, chip, capsule or rail at rest: near-white over the dark page, near-black over the light one. */
    const val LIFT_NIGHT = 0x1FFEFEFE

    const val LIFT_DAY = 0x0F000001

    /** Under a finger, a badge on a tile, the letter the rail stands on. */
    const val PRESSED_NIGHT = 0x3DFEFEFE

    const val PRESSED_DAY = 0x1E000001

    /** A hairline round a fill that floats over rows. */
    const val RIM_NIGHT = 0x33FEFEFE

    const val RIM_DAY = 0x24000001

    /** The film over the info header's photo: the dark one under a light ink, the light one under a dark ink, so the icons stay readable on any picture. */
    const val VEIL_NIGHT = 0x7808060E

    const val VEIL_DAY = 0x64FEFEFE

    /** WhatsApp's own ink on the info header's bar before any theme, by night and by day. */
    const val INK_NIGHT = 0xFFF7F8FA.toInt()

    const val INK_DAY = 0xFF0A1014.toInt()

    fun lift(night: Boolean): Int = if (night) LIFT_NIGHT else LIFT_DAY

    fun pressed(night: Boolean): Int = if (night) PRESSED_NIGHT else PRESSED_DAY

    fun rim(night: Boolean): Int = if (night) RIM_NIGHT else RIM_DAY

    fun ink(night: Boolean): Int = if (night) INK_NIGHT else INK_DAY

    /** The film for [ink] as the colour engine leaves it, so a dark theme by day still gets the dark film under its light ink. */
    fun veilUnder(ink: Int): Int = if (ColorMath.contrast(ink, BLACK) >= ColorMath.contrast(ink, WHITE)) VEIL_NIGHT else VEIL_DAY

    /** A capsule round the words' box, padded evenly and kept inside a [w] by [h] host; [out] is left, top, right, bottom, radius. */
    fun capsule(left: Float, top: Float, right: Float, bottom: Float, padX: Float, padY: Float, w: Float, h: Float, out: FloatArray): Boolean {
        if (right <= left || bottom <= top) return false
        // The same pad on both sides, so the words stay centred when the host is tight.
        val px = minOf(padX, left, w - right).coerceAtLeast(0f)
        val py = minOf(padY, top, h - bottom).coerceAtLeast(0f)
        val l = (left - px).coerceAtLeast(0f)
        val t = (top - py).coerceAtLeast(0f)
        val r = (right + px).coerceAtMost(w)
        val b = (bottom + py).coerceAtMost(h)
        if (r - l < MIN_SIDE_PX || b - t < MIN_SIDE_PX) return false
        out[0] = l
        out[1] = t
        out[2] = r
        out[3] = b
        out[4] = (b - t) / 2f
        return true
    }

    /** How far a collapsing header has gone, 0 open and 1 at the bar's own height, from the tallest it has been. */
    fun collapse(tallest: Int, now: Int, barPx: Float): Float =
        ((tallest - now).toFloat() / (tallest - barPx).coerceAtLeast(1f)).coerceIn(0f, 1f)

    /** How far a backdrop may run up past its header: the whole way only when the status bar is all that is above it. */
    fun reachUp(headerTop: Int, statusBarTop: Int): Int =
        if (headerTop > 0 && abs(headerTop - statusBarTop) <= 1) headerTop else 0

    private const val MIN_SIDE_PX = 4f

    private const val BLACK = 0xFF000000.toInt()

    private const val WHITE = 0xFFFFFFFF.toInt()
}
