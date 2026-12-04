// The photo theme: one picture in, three looks out, each with its seeds, its thirteen checks and the wallpaper dim it needs.
@file:Suppress("RestrictedApi")

package com.wathemer.app.settings.photo

import com.google.android.material.color.utilities.QuantizerCelebi
import com.google.android.material.color.utilities.Score
import com.wathemer.app.hooks.ColorSeeds
import com.wathemer.app.settings.prefs.Prefs
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.min

/** The three ways one photo becomes a theme. */
internal enum class PhotoStyle(val label: String) {
    Accurate("Accurate"),
    MaterialYou("Material You"),
    Bold("Bold"),
}

/** The dim a wallpaper needs so the text stays readable over its brightest tenth; [enough] is false when even the most allowed falls short. */
internal class Dim(val percent: Int, val enough: Boolean) {

    /** At [HIDES_AT] or more the picture is mostly hidden, and glass or colours only are offered beside it. */
    val hidesPicture: Boolean get() = percent >= HIDES_AT

    /** Under glass the text sits on the panes, so the need counts only up to what the published glass themes use. */
    val underGlass: Int get() = min(percent, GLASS_MAX)

    companion object {
        const val HIDES_AT = 50
        const val GLASS_MAX = 20
    }
}

/** One finished look: the 26 colours, what the solver moved, the checks, and the dim when a picture is behind it. */
internal class PhotoLook(
    val label: String,
    val seeds: List<Int>,
    val colors: LinkedHashMap<String, Int>,
    val moved: List<Move>,
    val pairs: List<PairCheck>,
    val separation: List<PairCheck>,
    val dim: Dim?,
) {
    val fails: Int get() = pairs.count { !it.ok }

    companion object {

        /** Solves, checks and packs a table's colours; [dimOf] reads the dim off the solved text colour, for a look with a picture behind it. */
        fun of(label: String, seeds: List<Int>, raw: Map<String, Int>, dimOf: ((Int) -> Dim)? = null): PhotoLook {
            val solved = Contrast.solve(raw)
            // Applying moves a global that equals another token's seed one blue step, so the checks run on the colours as they will be stored.
            val colors = solved.colors
            colors[Prefs.KEY_PRIMARY] = ColorSeeds.dodgeCollision(colors.getValue(Prefs.KEY_PRIMARY), ColorSeeds.PRIMARY)
            colors[Prefs.KEY_BACKGROUND] = ColorSeeds.dodgeCollision(colors.getValue(Prefs.KEY_BACKGROUND), ColorSeeds.BACKGROUND)
            colors[Prefs.KEY_TEXT] = ColorSeeds.dodgeCollision(colors.getValue(Prefs.KEY_TEXT), ColorSeeds.TEXT)
            val dim = dimOf?.invoke(colors.getValue(Prefs.KEY_TEXT))
            return PhotoLook(label, seeds, colors, solved.moved, Contrast.check(colors), Contrast.separation(colors), dim)
        }
    }
}

/** What reading a picture found: its clusters, its seeds under each style, and its pixels for the dim. */
internal class PhotoAnalysis private constructor(
    private val clusters: List<AccentSeeds.Cluster>,
    private val small: IntArray,
    private val accurate: List<Int>,
    private val scores: List<Int>,
    private val bold: List<Int>,
) {
    private val dims = ConcurrentHashMap<Int, Dim>()

    /** No colour worth a seed: Accurate and Bold come out neutral, and Material You falls back to Android's blue. */
    val colourless: Boolean get() = accurate.isEmpty()

    /** The accent seeds a style offers, best first. */
    fun seeds(style: PhotoStyle): List<Int> = when (style) {
        PhotoStyle.Accurate -> accurate
        PhotoStyle.MaterialYou -> scores.take(MAX_SEEDS)
        PhotoStyle.Bold -> bold
    }

    /** The look of [style] with the [accent]th of its seeds as the accent. */
    fun look(style: PhotoStyle, accent: Int = 0): PhotoLook {
        val candidates = seeds(style)
        val chosen = accent.coerceIn(0, max(candidates.size - 1, 0))
        val used: List<Int>
        val raw: LinkedHashMap<String, Int>
        if (style == PhotoStyle.MaterialYou) {
            used = listOf(candidates[chosen])
            raw = MaterialYouTable.fromRoles(MaterialYouTable.tonalSpot(used[0]))
        } else {
            used = withLink(candidates, chosen)
            raw = DarkTable.build(clusters, used)
        }
        return PhotoLook.of(style.label, used, raw, ::dimFor)
    }

    /** The accent seed, then the best other seed at least [SEED_GAP] degrees of hue away from it; the table makes its own link when there is none. */
    private fun withLink(candidates: List<Int>, chosen: Int): List<Int> {
        if (candidates.isEmpty()) return emptyList()
        val accent = candidates[chosen]
        val hue = ColorMath.oklchHue(accent)
        val link = candidates.firstOrNull { it != accent && ColorMath.hueDiff(hue, ColorMath.oklchHue(it)) >= SEED_GAP }
        return listOfNotNull(accent, link)
    }

    /** The smallest dim, up to [DIM_MAX], at which the brightest tenth of the picture keeps readable contrast with [text]. */
    private fun dimFor(text: Int): Dim = dims.getOrPut(text) { measureDim(small, text) }

    companion object {
        /** Celebi is meant to run at this many clusters and be ranked afterwards. */
        private const val CLUSTERS = 128

        /** The work copy's pixel count, the size the colour rules were tuned at; Celebi reads [SMALL_AREA] of them. */
        const val WORK_AREA = 414_720
        private const val SMALL_AREA = 50_176
        private const val MAX_SEEDS = 3
        private const val SEED_GAP = 40.0
        private const val DIM_MAX = 70

        private fun measureDim(small: IntArray, text: Int): Dim {
            val textLight = ColorMath.luminance(text)
            val lum = DoubleArray(small.size)
            var dim = 0
            while (dim <= DIM_MAX) {
                val keep = 1 - dim / 100.0
                for (i in small.indices) {
                    val p = small[i]
                    lum[i] = ColorMath.luminance(ColorMath.red(p) * keep, ColorMath.green(p) * keep, ColorMath.blue(p) * keep)
                }
                if ((textLight + 0.05) / (ColorMath.percentile(lum, 90.0) + 0.05) >= 4.5) return Dim(dim, true)
                dim += 5
            }
            return Dim(DIM_MAX, false)
        }

        /** The dim a wallpaper already in use needs for [text]; null when it has no pixels. Reads no colours, so it is cheap. */
        fun wallpaperDim(work: Pixels, text: Int): Dim? {
            val small = PixelOps.areaAverage(work, SMALL_AREA).opaqueArgb()
            return if (small.isEmpty()) null else measureDim(small, text)
        }

        /** Null when the picture has no pixels to read. [work] is the picture at about [WORK_AREA] pixels. */
        fun of(work: Pixels): PhotoAnalysis? = of(work, PixelOps.areaAverage(work, SMALL_AREA))

        /** The same with the shrunk copy given, so a caller can hold it to another resampler's. */
        fun of(work: Pixels, shrunk: Pixels): PhotoAnalysis? {
            val small = shrunk.opaqueArgb()
            if (small.isEmpty()) return null
            val celebi = QuantizerCelebi.quantize(small, CLUSTERS)
            val total = celebi.values.sum().toDouble()
            val clusters = celebi.entries.sortedByDescending { it.value }.map { AccentSeeds.Cluster(it.key, it.value / total) }
            val picks = PalettePort.generate(work)
            return PhotoAnalysis(
                clusters = clusters,
                small = small,
                accurate = AccentSeeds.seeds(clusters, SEED_GAP, MAX_SEEDS),
                scores = Score.score(celebi),
                bold = picks?.let { PalettePort.accentChain(it, SEED_GAP, MAX_SEEDS) } ?: emptyList(),
            )
        }
    }
}
