// The dark table: a photo's shadow tint and its accent and link seeds go in, the 26 colours of a theme come out, every one a fixed HCT tone.
package com.wathemer.app.settings.photo

import kotlin.math.max
import kotlin.math.min

internal object DarkTable {

    private const val NEUTRAL_CHROMA_MAX = 12.0
    private const val BACKGROUND_TONE = 6.0
    private const val BUBBLE_TONE = 17.0
    private const val RAISED_TONE = 22.0
    private const val TEXT_TONE = 92.0
    private const val MUTED_TONE = 78.0
    private const val DIVIDER_TONE = 30.0
    private const val CONTAINER_TONE = 30.0
    private const val ON_CONTAINER_TONE = 92.0
    private const val CONTAINER_DATE_TONE = 78.0
    private const val ON_ACCENT_TONE = 10.0
    private const val LINK_TONE = 80.0
    private const val ACCENT_CHROMA_MAX = 90.0
    private const val LINK_CHROMA_MIN = 36.0
    private const val LINK_CHROMA_MAX = 70.0

    /** The tone an accent gets: blues and violets cannot hold their chroma at 80, warm hues can. */
    private fun accentTone(hue: Double): Double = when {
        hue >= 215 && hue < 335 -> 70.0
        hue >= 335 || hue < 20 -> 72.0
        else -> 76.0
    }

    /** Clear colour is kept up to a cap, a pastel seed is lifted to a readable chroma, and a faint tint stays faint. */
    private fun accentChroma(chroma: Double): Double = when {
        chroma >= 48 -> min(chroma, ACCENT_CHROMA_MAX)
        chroma >= 20 -> 36.0 + (chroma - 20.0) * (12.0 / 28.0)
        else -> chroma * 1.8
    }

    private class Shadow(val hue: Double, val chroma: Double)

    /** The photo's shadow colour: the OKLab mean of its dark clusters weighted by share, as HCT. */
    private fun shadowTint(clusters: List<AccentSeeds.Cluster>): Shadow {
        val toned = clusters.map { Triple(it.rgb, it.share, Hcts.of(it.rgb).tone) }
        var dark = toned.filter { it.third < 30 }
        // Too little shadow in the picture, so its darkest clusters stand in.
        if (dark.sumOf { it.second } < 0.05) dark = toned.sortedBy { it.third }.take(max(4, toned.size / 6))
        val weight = dark.sumOf { it.second }.let { if (it == 0.0) 1.0 else it }
        var l = 0.0
        var a = 0.0
        var b = 0.0
        for ((rgb, share, _) in dark) {
            val lab = ColorMath.toOklab(rgb)
            l += lab[0] * share
            a += lab[1] * share
            b += lab[2] * share
        }
        val rgb = ColorMath.fromOklab(l / weight, a / weight, b / weight)
        val mean = ColorMath.opaque(ColorMath.roundChannel(rgb[0]), ColorMath.roundChannel(rgb[1]), ColorMath.roundChannel(rgb[2]))
        val hct = Hcts.of(mean)
        return Shadow(hct.hue, hct.chroma)
    }

    /** [seeds] are the accent seed then the link seed; none means the picture has no colour and the theme comes out neutral. */
    fun build(clusters: List<AccentSeeds.Cluster>, seeds: List<Int>): LinkedHashMap<String, Int> {
        val shadow = shadowTint(clusters)
        val colour = seeds.isNotEmpty()
        val hue = shadow.hue
        val chroma = if (colour) min(shadow.chroma, NEUTRAL_CHROMA_MAX) else min(shadow.chroma, 3.0)
        val background = Hcts.colour(hue, chroma, BACKGROUND_TONE)
        val bubbleIn = Hcts.colour(hue, min(chroma + 2, 14.0), BUBBLE_TONE)
        val raised = Hcts.colour(hue, min(chroma + 2, 14.0), RAISED_TONE)
        val text = Hcts.colour(hue, min(chroma, 5.0), TEXT_TONE)
        val muted = Hcts.colour(hue, min(chroma + 3, 12.0), MUTED_TONE)
        val divider = Hcts.colour(hue, min(chroma + 3, 14.0), DIVIDER_TONE)
        val accent: Int
        val onAccent: Int
        val bubbleOut: Int
        val onBubbleOut: Int
        val bubbleOutDate: Int
        val link: Int
        if (colour) {
            val a = Hcts.of(seeds[0])
            val lifted = accentChroma(a.chroma)
            accent = Hcts.colour(a.hue, lifted, accentTone(a.hue))
            onAccent = Hcts.colour(a.hue, 18.0, ON_ACCENT_TONE)
            bubbleOut = Hcts.colour(a.hue, min(max(lifted * 0.7, 24.0), 56.0), CONTAINER_TONE)
            onBubbleOut = Hcts.colour(a.hue, 14.0, ON_CONTAINER_TONE)
            bubbleOutDate = Hcts.colour(a.hue, 18.0, CONTAINER_DATE_TONE)
            link = if (seeds.size > 1) {
                val l = Hcts.of(seeds[1])
                Hcts.colour(l.hue, min(max(l.chroma, LINK_CHROMA_MIN), LINK_CHROMA_MAX), LINK_TONE)
            } else {
                Hcts.colour(a.hue + 40, 44.0, LINK_TONE)
            }
        } else {
            accent = Hcts.colour(hue, 3.0, 82.0)
            onAccent = Hcts.colour(hue, 3.0, ON_ACCENT_TONE)
            bubbleOut = Hcts.colour(hue, 4.0, CONTAINER_TONE)
            onBubbleOut = Hcts.colour(hue, 3.0, ON_CONTAINER_TONE)
            bubbleOutDate = Hcts.colour(hue, 4.0, CONTAINER_DATE_TONE)
            link = Hcts.colour(hue, 3.0, 88.0)
        }
        return ThemeKeys.assemble(
            accent = accent, onAccent = onAccent, background = background, text = text, link = link,
            bubbleIn = bubbleIn, bubbleOut = bubbleOut, onBubbleOut = onBubbleOut, bubbleOutDate = bubbleOutDate,
            tickUnseen = bubbleOutDate, quoteBg = raised, muted = muted, divider = divider, miniFab = raised,
        )
    }
}
