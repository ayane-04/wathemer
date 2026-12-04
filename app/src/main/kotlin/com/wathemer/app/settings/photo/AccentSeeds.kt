// The accent rule is Palette's Vibrant target ported to doubles, Copyright 2018 The Android Open Source Project, Apache License 2.0: http://www.apache.org/licenses/LICENSE-2.0
package com.wathemer.app.settings.photo

internal object AccentSeeds {

    /** One colour the quantizer found, and its share of the picture's pixels. */
    class Cluster(val rgb: Int, val share: Double)

    private class Round(val minSaturation: Double, val minLightness: Double, val maxLightness: Double, val skipILine: Boolean)

    // Strict first, then wider; a picture with no colour at all has no seed and gets a neutral theme.
    private val ROUNDS = listOf(
        Round(0.35, 0.30, 0.70, true),
        Round(0.20, 0.20, 0.80, false),
        Round(0.12, 0.12, 0.88, false),
    )

    private class Scored(val cluster: Cluster, val score: Double)

    /** Every cluster that qualifies, best first, from the strictest round that finds any. */
    private fun ranked(clusters: List<Cluster>): List<Cluster> {
        for (round in ROUNDS) {
            val found = rank(clusters, round)
            if (found.isNotEmpty()) return found
        }
        return emptyList()
    }

    /** Up to [count] seeds, best first, each at least [gap] degrees of OKLCH hue from the ones before it; empty when the picture has no colour. */
    fun seeds(clusters: List<Cluster>, gap: Double = 40.0, count: Int = 3): List<Int> {
        val out = ArrayList<Int>()
        for (c in ranked(clusters)) {
            val hue = ColorMath.oklchHue(c.rgb)
            if (out.all { ColorMath.hueDiff(hue, ColorMath.oklchHue(it)) >= gap }) out.add(c.rgb)
            if (out.size == count) break
        }
        return out
    }

    private fun rank(clusters: List<Cluster>, round: Round): List<Cluster> {
        val kept = ArrayList<Triple<Cluster, Double, Double>>()
        for (c in clusters) {
            val hsl = hsl(c.rgb)
            val h = hsl[0]
            val s = hsl[1]
            val l = hsl[2]
            if (l >= 0.95 || l <= 0.05) continue
            if (round.skipILine && h >= 10 && h <= 37 && s <= 0.82) continue
            kept.add(Triple(c, s, l))
        }
        if (kept.isEmpty()) return emptyList()
        val largest = kept.maxOf { it.first.share }.let { if (it == 0.0) 1.0 else it }
        val scored = ArrayList<Scored>()
        for ((c, s, l) in kept) {
            if (s < round.minSaturation || l < round.minLightness || l > round.maxLightness) continue
            scored.add(Scored(c, 0.24 * (1 - Math.abs(s - 1)) + 0.52 * (1 - Math.abs(l - 0.5)) + 0.24 * c.share / largest))
        }
        // Stable, so equal scores keep the quantizer's order.
        return scored.sortedByDescending { it.score }.map { it.cluster }
    }

    /** Hue 0 up to 360, then HSL saturation and lightness, as Python's colorsys gives them. */
    private fun hsl(rgb: Int): DoubleArray {
        val r = ColorMath.red(rgb) / 255.0
        val g = ColorMath.green(rgb) / 255.0
        val b = ColorMath.blue(rgb) / 255.0
        val maxc = maxOf(r, g, b)
        val minc = minOf(r, g, b)
        val sumc = maxc + minc
        val rangec = maxc - minc
        val l = sumc / 2.0
        if (minc == maxc) return doubleArrayOf(0.0, 0.0, l)
        val s = if (l <= 0.5) rangec / sumc else rangec / (2.0 - maxc - minc)
        val rc = (maxc - r) / rangec
        val gc = (maxc - g) / rangec
        val bc = (maxc - b) / rangec
        val h = when {
            r == maxc -> bc - gc
            g == maxc -> 2.0 + rc - bc
            else -> 4.0 + gc - rc
        }
        return doubleArrayOf((((h / 6.0) % 1.0 + 1.0) % 1.0) * 360.0, s, l)
    }
}
