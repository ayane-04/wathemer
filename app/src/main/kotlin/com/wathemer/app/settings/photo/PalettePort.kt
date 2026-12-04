// Derived from AndroidX Palette, Copyright 2018 The Android Open Source Project, Apache License 2.0: http://www.apache.org/licenses/LICENSE-2.0
package com.wathemer.app.settings.photo

import java.util.Arrays
import java.util.PriorityQueue

/** Palette's six picks for a picture, found the way Palette finds them, so Bold keeps the colours Palette would choose. */
internal object PalettePort {

    /** Palette shrinks to this many pixels and asks the quantizer for this many colours. */
    private const val AREA = 112 * 112
    private const val MAX_COLORS = 16

    private const val WORD_WIDTH = 5
    private const val WORD_MASK = (1 shl WORD_WIDTH) - 1
    private const val RED = -3
    private const val GREEN = -2
    private const val BLUE = -1

    /** [rgb] is opaque ARGB; hue is 0 up to 360, saturation and lightness 0 to 1, all kept in Float as Palette keeps them. */
    class Swatch(val rgb: Int, val population: Int) {
        val hsl: FloatArray = FloatArray(3).also { rgbToHsl(ColorMath.red(rgb), ColorMath.green(rgb), ColorMath.blue(rgb), it) }
    }

    /** The swatch each target won, or null where nothing in the picture qualified. */
    class Picks(
        val vibrant: Swatch?,
        val lightVibrant: Swatch?,
        val darkVibrant: Swatch?,
        val muted: Swatch?,
        val lightMuted: Swatch?,
        val darkMuted: Swatch?,
        val swatches: List<Swatch>,
    )

    /** Null when the picture has no pixels. */
    fun generate(work: Pixels): Picks? {
        val pixels = PixelOps.paletteScale(work, AREA).opaqueArgb()
        if (pixels.isEmpty()) return null
        val swatches = ColorCut(pixels, MAX_COLORS).swatches
        val dominant = swatches.fold(null as Swatch?) { best, s -> if (best == null || s.population > best.population) s else best }
        val used = HashSet<Int>()
        val won = HashMap<Target, Swatch?>()
        for (target in TARGETS) {
            target.normalizeWeights()
            val pick = best(swatches, target, dominant?.population ?: 1, used)
            // Every default target is exclusive, so a winner is spent for the targets after it.
            if (pick != null) used.add(pick.rgb)
            won[target] = pick
        }
        return Picks(
            won[VIBRANT], won[LIGHT_VIBRANT], won[DARK_VIBRANT], won[MUTED], won[LIGHT_MUTED], won[DARK_MUTED], swatches,
        )
    }

    /** Palette's own order of preference for an accent, each next pick [gap] degrees of OKLCH hue from those taken and not grey. */
    fun accentChain(picks: Picks, gap: Double = 40.0, count: Int = 3): List<Int> {
        val out = ArrayList<Int>()
        for (swatch in listOf(picks.vibrant, picks.lightVibrant, picks.darkVibrant, picks.muted, picks.lightMuted, picks.darkMuted)) {
            val c = swatch?.rgb ?: continue
            if (out.isNotEmpty()) {
                val hue = ColorMath.oklchHue(c)
                if (ColorMath.oklchChroma(c) < 0.05 || out.any { ColorMath.hueDiff(hue, ColorMath.oklchHue(it)) < gap }) continue
            }
            out.add(c)
            if (out.size == count) break
        }
        return out
    }

    // ── Targets ──

    private class Target(
        val minSaturation: Float,
        val targetSaturation: Float,
        val maxSaturation: Float,
        val minLightness: Float,
        val targetLightness: Float,
        val maxLightness: Float,
    ) {
        // Saturation, lightness, population.
        val weights = floatArrayOf(0.24f, 0.52f, 0.24f)

        fun normalizeWeights() {
            var sum = 0f
            for (w in weights) if (w > 0) sum += w
            if (sum != 0f) for (i in weights.indices) if (weights[i] > 0) weights[i] /= sum
        }
    }

    private val LIGHT_VIBRANT = Target(0.35f, 1f, 1f, 0.55f, 0.74f, 1f)
    private val VIBRANT = Target(0.35f, 1f, 1f, 0.3f, 0.5f, 0.7f)
    private val DARK_VIBRANT = Target(0.35f, 1f, 1f, 0f, 0.26f, 0.45f)
    private val LIGHT_MUTED = Target(0f, 0.3f, 0.4f, 0.55f, 0.74f, 1f)
    private val MUTED = Target(0f, 0.3f, 0.4f, 0.3f, 0.5f, 0.7f)
    private val DARK_MUTED = Target(0f, 0.3f, 0.4f, 0f, 0.26f, 0.45f)

    // The order Palette generates them in, which decides who wins a swatch two targets want.
    private val TARGETS = listOf(LIGHT_VIBRANT, VIBRANT, DARK_VIBRANT, LIGHT_MUTED, MUTED, DARK_MUTED)

    private fun best(swatches: List<Swatch>, target: Target, maxPopulation: Int, used: Set<Int>): Swatch? {
        var maxScore = 0f
        var winner: Swatch? = null
        for (s in swatches) {
            val hsl = s.hsl
            val eligible = hsl[1] >= target.minSaturation && hsl[1] <= target.maxSaturation &&
                hsl[2] >= target.minLightness && hsl[2] <= target.maxLightness && s.rgb !in used
            if (!eligible) continue
            val score = score(s, target, maxPopulation)
            if (winner == null || score > maxScore) {
                winner = s
                maxScore = score
            }
        }
        return winner
    }

    private fun score(s: Swatch, target: Target, maxPopulation: Int): Float {
        var saturation = 0f
        var lightness = 0f
        var population = 0f
        if (target.weights[0] > 0) saturation = target.weights[0] * (1f - Math.abs(s.hsl[1] - target.targetSaturation))
        if (target.weights[1] > 0) lightness = target.weights[1] * (1f - Math.abs(s.hsl[2] - target.targetLightness))
        if (target.weights[2] > 0) population = target.weights[2] * (s.population / maxPopulation.toFloat())
        return saturation + lightness + population
    }

    // ── Colour space ──

    private fun constrain(v: Float, low: Float, high: Float): Float = if (v < low) low else if (v > high) high else v

    private fun rgbToHsl(r: Int, g: Int, b: Int, out: FloatArray) {
        val rf = r / 255f
        val gf = g / 255f
        val bf = b / 255f
        val max = Math.max(rf, Math.max(gf, bf))
        val min = Math.min(rf, Math.min(gf, bf))
        val delta = max - min
        var h: Float
        val s: Float
        val l = (max + min) / 2f
        if (max == min) {
            h = 0f
            s = 0f
        } else {
            h = when {
                max == rf -> ((gf - bf) / delta) % 6f
                max == gf -> ((bf - rf) / delta) + 2f
                else -> ((rf - gf) / delta) + 4f
            }
            s = delta / (1f - Math.abs(2f * l - 1f))
        }
        h = (h * 60f) % 360f
        if (h < 0) h += 360f
        out[0] = constrain(h, 0f, 360f)
        out[1] = constrain(s, 0f, 1f)
        out[2] = constrain(l, 0f, 1f)
    }

    /** The colours Palette never offers: near black, near white, and the red side of the I line (skin, wood). */
    private fun ignored(hsl: FloatArray): Boolean =
        hsl[2] >= 0.95f || hsl[2] <= 0.05f || (hsl[0] >= 10f && hsl[0] <= 37f && hsl[1] <= 0.82f)

    private fun quantizedRed(c: Int): Int = (c shr (WORD_WIDTH + WORD_WIDTH)) and WORD_MASK

    private fun quantizedGreen(c: Int): Int = (c shr WORD_WIDTH) and WORD_MASK

    private fun quantizedBlue(c: Int): Int = c and WORD_MASK

    private fun modifyWordWidth(value: Int, current: Int, target: Int): Int {
        val v = if (target > current) value shl (target - current) else value shr (current - target)
        return v and ((1 shl target) - 1)
    }

    private fun quantizeFromRgb888(c: Int): Int {
        val r = modifyWordWidth(ColorMath.red(c), 8, WORD_WIDTH)
        val g = modifyWordWidth(ColorMath.green(c), 8, WORD_WIDTH)
        val b = modifyWordWidth(ColorMath.blue(c), 8, WORD_WIDTH)
        return (r shl (WORD_WIDTH + WORD_WIDTH)) or (g shl WORD_WIDTH) or b
    }

    private fun approximateToRgb888(r: Int, g: Int, b: Int): Int =
        ColorMath.opaque(modifyWordWidth(r, WORD_WIDTH, 8), modifyWordWidth(g, WORD_WIDTH, 8), modifyWordWidth(b, WORD_WIDTH, 8))

    private fun approximateToRgb888(c: Int): Int = approximateToRgb888(quantizedRed(c), quantizedGreen(c), quantizedBlue(c))

    /** Sorting on one channel is done by moving it to the top word and back. */
    private fun modifySignificantOctet(a: IntArray, dimension: Int, lower: Int, upper: Int) {
        when (dimension) {
            GREEN -> for (i in lower..upper) {
                val c = a[i]
                a[i] = (quantizedGreen(c) shl (WORD_WIDTH + WORD_WIDTH)) or (quantizedRed(c) shl WORD_WIDTH) or quantizedBlue(c)
            }
            BLUE -> for (i in lower..upper) {
                val c = a[i]
                a[i] = (quantizedBlue(c) shl (WORD_WIDTH + WORD_WIDTH)) or (quantizedGreen(c) shl WORD_WIDTH) or quantizedRed(c)
            }
        }
    }

    // ── Median cut, as Palette's ColorCutQuantizer does it ──

    private class ColorCut(pixels: IntArray, maxColors: Int) {
        private val hist = IntArray(1 shl (WORD_WIDTH * 3))
        private val tempHsl = FloatArray(3)
        private val colors: IntArray
        val swatches: List<Swatch>

        init {
            for (i in pixels.indices) {
                val q = quantizeFromRgb888(pixels[i])
                pixels[i] = q
                hist[q]++
            }
            var distinct = 0
            for (c in hist.indices) {
                if (hist[c] > 0 && ignore(c)) hist[c] = 0
                if (hist[c] > 0) distinct++
            }
            colors = IntArray(distinct)
            var next = 0
            for (c in hist.indices) if (hist[c] > 0) colors[next++] = c
            swatches = if (distinct <= maxColors) colors.map { Swatch(approximateToRgb888(it), hist[it]) } else quantize(maxColors)
        }

        private fun ignore(color555: Int): Boolean {
            val rgb = approximateToRgb888(color555)
            rgbToHsl(ColorMath.red(rgb), ColorMath.green(rgb), ColorMath.blue(rgb), tempHsl)
            return ignored(tempHsl)
        }

        private fun quantize(maxColors: Int): List<Swatch> {
            val queue = PriorityQueue<Vbox>(maxColors, Comparator<Vbox> { l, r -> r.volume() - l.volume() })
            queue.offer(Vbox(0, colors.size - 1))
            while (queue.size < maxColors) {
                val box = queue.poll()
                if (box != null && box.canSplit()) {
                    queue.offer(box.splitBox())
                    queue.offer(box)
                } else {
                    break
                }
            }
            // The queue is walked in its own order, which decides the swatch order and so every tie after it.
            val out = ArrayList<Swatch>(queue.size)
            for (box in queue) {
                val s = box.averageColor()
                if (!ignored(s.hsl)) out.add(s)
            }
            return out
        }

        private inner class Vbox(private var lower: Int, private var upper: Int) {
            private var population = 0
            private var minRed = 0
            private var maxRed = 0
            private var minGreen = 0
            private var maxGreen = 0
            private var minBlue = 0
            private var maxBlue = 0

            init {
                fit()
            }

            fun volume(): Int = (maxRed - minRed + 1) * (maxGreen - minGreen + 1) * (maxBlue - minBlue + 1)

            fun canSplit(): Boolean = 1 + upper - lower > 1

            private fun fit() {
                var minR = Int.MAX_VALUE
                var minG = Int.MAX_VALUE
                var minB = Int.MAX_VALUE
                var maxR = Int.MIN_VALUE
                var maxG = Int.MIN_VALUE
                var maxB = Int.MIN_VALUE
                var count = 0
                for (i in lower..upper) {
                    val c = colors[i]
                    count += hist[c]
                    val r = quantizedRed(c)
                    val g = quantizedGreen(c)
                    val b = quantizedBlue(c)
                    if (r > maxR) maxR = r
                    if (r < minR) minR = r
                    if (g > maxG) maxG = g
                    if (g < minG) minG = g
                    if (b > maxB) maxB = b
                    if (b < minB) minB = b
                }
                minRed = minR
                maxRed = maxR
                minGreen = minG
                maxGreen = maxG
                minBlue = minB
                maxBlue = maxB
                population = count
            }

            fun splitBox(): Vbox {
                val point = splitPoint()
                val box = Vbox(point + 1, upper)
                upper = point
                fit()
                return box
            }

            private fun longestDimension(): Int {
                val red = maxRed - minRed
                val green = maxGreen - minGreen
                val blue = maxBlue - minBlue
                return when {
                    red >= green && red >= blue -> RED
                    green >= red && green >= blue -> GREEN
                    else -> BLUE
                }
            }

            private fun splitPoint(): Int {
                val dimension = longestDimension()
                modifySignificantOctet(colors, dimension, lower, upper)
                Arrays.sort(colors, lower, upper + 1)
                modifySignificantOctet(colors, dimension, lower, upper)
                val mid = population / 2
                var count = 0
                for (i in lower..upper) {
                    count += hist[colors[i]]
                    if (count >= mid) return Math.min(upper - 1, i)
                }
                return lower
            }

            fun averageColor(): Swatch {
                var redSum = 0
                var greenSum = 0
                var blueSum = 0
                var total = 0
                for (i in lower..upper) {
                    val c = colors[i]
                    val p = hist[c]
                    total += p
                    redSum += p * quantizedRed(c)
                    greenSum += p * quantizedGreen(c)
                    blueSum += p * quantizedBlue(c)
                }
                val redMean = Math.round(redSum / total.toFloat())
                val greenMean = Math.round(greenSum / total.toFloat())
                val blueMean = Math.round(blueSum / total.toFloat())
                return Swatch(approximateToRgb888(redMean, greenMean, blueMean), total)
            }
        }
    }
}
