// Material's HCT (hue, chroma, tone) for the photo theme's tables, through the colour utilities Material already ships.
@file:Suppress("RestrictedApi")

package com.wathemer.app.settings.photo

import com.google.android.material.color.utilities.Hct
import kotlin.math.max
import kotlin.math.min

/** A colour as HCT: hue in degrees, chroma and tone as Material measures them (tone is CIE L*). */
internal class HctColor(val hue: Double, val chroma: Double, val tone: Double)

internal object Hcts {

    fun of(argb: Int): HctColor {
        val h = Hct.fromInt(argb)
        return HctColor(h.hue, h.chroma, h.tone)
    }

    /** The opaque colour closest to the request that sRGB can show; chroma gives way first. */
    fun colour(hue: Double, chroma: Double, tone: Double): Int =
        Hct.from((hue % 360.0 + 360.0) % 360.0, max(chroma, 0.0), min(max(tone, 0.0), 100.0)).toInt()
}
