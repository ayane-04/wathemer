// The test surface's tiles, their colours and the verdict on what the GPU drew.
package com.wathemer.app.glass

import kotlin.math.abs

internal object EffectCanary {

    const val TILE = 8
    const val COLS = 3
    const val ROWS = 2
    const val WIDTH = TILE * COLS
    const val HEIGHT = TILE * ROWS
    const val TILES = COLS * ROWS

    /** Tiles in reading order; each pair below is two ways to draw one picture, so the pixels must agree. */
    const val PLAIN = 0
    const val CLEAR = 1
    const val OTHER = 2
    const val OPAQUE = 3
    const val HALF = 4
    const val MIXED = 5

    /** Straight ARGB; MIX is what the half copy over IMAGE comes to. */
    const val IMAGE = 0xFFC85028.toInt()
    const val COPY = 0xFF1E78DC.toInt()
    const val COPY_HALF = 0x801E78DC.toInt()
    const val MIX = 0xFF736482.toInt()
    const val BACKGROUND = 0xFF000000.toInt()

    /** The most a channel may differ between pixels that must agree, and the least between pixels that must not. */
    private const val SAME = 12
    private const val APART = 24

    /** Null when the six tile centres (ARGB, in tile order) read as they must, else what was wrong. */
    fun judge(px: IntArray): String? {
        if (px.size < TILES) return "the picture had ${px.size} tiles"
        if (apart(px[PLAIN], BACKGROUND) < APART) return "the plain program drew nothing"
        if (apart(px[PLAIN], px[OTHER]) < APART) return "the program did not follow its picture: ${hex(px[PLAIN])} and ${hex(px[OTHER])}"
        if (apart(px[CLEAR], px[PLAIN]) > SAME) return "a clear copy changed the picture: ${hex(px[CLEAR])} for ${hex(px[PLAIN])}"
        if (apart(px[OPAQUE], px[OTHER]) > SAME) return "an opaque copy did not replace the picture: ${hex(px[OPAQUE])} for ${hex(px[OTHER])}"
        if (apart(px[HALF], px[MIXED]) > SAME) return "a half copy did not mix: ${hex(px[HALF])} for ${hex(px[MIXED])}"
        return null
    }

    /** The largest difference in any channel, alpha too. */
    private fun apart(a: Int, b: Int): Int {
        var most = 0
        var shift = 0
        while (shift < 32) {
            val d = abs(((a ushr shift) and 0xFF) - ((b ushr shift) and 0xFF))
            if (d > most) most = d
            shift += 8
        }
        return most
    }

    private fun hex(c: Int): String = "#" + Integer.toHexString(c).uppercase().padStart(8, '0')
}
