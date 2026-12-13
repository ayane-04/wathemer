// What a bar's plain plate is with glass off: its colour by night, its box inside the bar, and when it goes on at all.
package com.wathemer.app.util

import com.wathemer.app.settings.photo.ColorMath

object PlateRules {

    /** WhatsApp's own ink on these bars, before the colour engine can rewrite it. */
    const val INK = 0xFFFFFFFF.toInt()

    /** The least contrast the ink may have against the plate, WCAG's mark for text. */
    private const val MIN_INK_CONTRAST = 4.5

    /** A step above WhatsApp's dark page, as dark as its own call band so the tonal discs on it still read, and off every colour seed. */
    const val NIGHT = 0xE8161C21.toInt()

    /** Dark by day too, since WhatsApp's own ink on these bars is light, and off every colour seed. */
    const val DAY = 0xF713191E.toInt()

    fun colour(night: Boolean): Int = if (night) NIGHT else DAY

    /** Whether [ink], as the colour engine leaves it, reads on [night]'s plate; a theme that turns the light ink dark does not. */
    fun inkReads(ink: Int, night: Boolean): Boolean = ColorMath.contrast(ink, colour(night)) >= MIN_INK_CONTRAST

    /** Fills [out] with the capsule's left, top, right, bottom and corner radius inside the bounds less the insets; false when nothing is left to draw. */
    fun capsule(
        left: Int, top: Int, right: Int, bottom: Int,
        insetLeft: Int, insetTop: Int, insetRight: Int, insetBottom: Int,
        out: FloatArray,
    ): Boolean {
        val l = (left + insetLeft).toFloat()
        val t = (top + insetTop).toFloat()
        val r = (right - insetRight).toFloat()
        val b = (bottom - insetBottom).toFloat()
        if (r <= l || b <= t) return false
        out[0] = l
        out[1] = t
        out[2] = r
        out[3] = b
        out[4] = minOf(r - l, b - t) / 2f
        return true
    }

    /** Why no plate goes on, or null when one does: glass dresses the bars itself, and a phone with no colour theme and no wallpaper keeps WhatsApp's own. */
    fun skipReason(glassOn: Boolean, wallpaperOn: Boolean, tokenSet: Boolean): String? = when {
        glassOn -> "Liquid Glass is on"
        !wallpaperOn && !tokenSet -> "no colour theme and no wallpaper"
        else -> null
    }
}
