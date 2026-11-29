package com.wathemer.app.glass

import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.Shader

/** iOS style where Apple's programs cannot run, below Android 13: a recipe's frost and colour as plain effects, its hairline as a stroke; nothing bends. */
object IosFrost {

    // The program's luma weights, so the saturation matches Apple's and not the framework's rounder ones.
    private const val LUMA_R = 0.2126f

    private const val LUMA_G = 0.7152f

    private const val LUMA_B = 0.0722f

    /** The recipe's frost for glass [w] by [h] px, drawn at 1/[scale]; null when there is nothing to blur. */
    fun blur(ios: IosRecipe, density: Float, w: Int, h: Int, scale: Float): RenderEffect? {
        val rx = BackdropCapture.radiusOf(ios.sigmaX(density, w, h) / scale)
        val ry = BackdropCapture.radiusOf(ios.sigmaY(density, w, h) / scale)
        return if (rx <= 0f && ry <= 0f) null else RenderEffect.createBlurEffect(rx, ry, Shader.TileMode.CLAMP)
    }

    /** The recipe's colour over [input]: its saturation, then its fill and dim under the bar's [light], in the program's order; the tone is left out. */
    fun colour(ios: IosRecipe, density: Float, w: Int, h: Int, input: RenderEffect?, light: Float = 0f): RenderEffect {
        val s = ios.saturation
        val t = 1f - s
        val sat = ColorMatrixColorFilter(
            floatArrayOf(
                s + t * LUMA_R, t * LUMA_G, t * LUMA_B, 0f, 0f,
                t * LUMA_R, s + t * LUMA_G, t * LUMA_B, 0f, 0f,
                t * LUMA_R, t * LUMA_G, s + t * LUMA_B, 0f, 0f,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
        val o = ios.fillOpacityAt(minOf(w, h) * 0.5f / density, light)
        val keep = (1f - ios.dim) * (1f - o)
        val add = (1f - ios.dim) * o
        val c = ios.fillAt(light)
        val fill = ColorMatrixColorFilter(
            floatArrayOf(
                keep, 0f, 0f, 0f, add * ((c shr 16) and 0xFF),
                0f, keep, 0f, 0f, add * ((c shr 8) and 0xFF),
                0f, 0f, keep, 0f, add * (c and 0xFF),
                0f, 0f, 0f, 1f, 0f,
            ),
        )
        val saturated = if (input == null) {
            RenderEffect.createColorFilterEffect(sat)
        } else {
            RenderEffect.createColorFilterEffect(sat, input)
        }
        return RenderEffect.createColorFilterEffect(fill, saturated)
    }

    /** A stamp's colour where its program cannot run, as one matrix: the copy's own [copyDim], the saturation, then the fill at [fill] and the dim. */
    fun stampFilter(ios: IosRecipe, fill: Float, copyDim: Float): ColorMatrixColorFilter {
        val s = ios.saturation
        val t = 1f - s
        val keep = (1f - ios.dim) * (1f - fill) * (1f - copyDim)
        val add = (1f - ios.dim) * fill
        val c = ios.fillColor
        return ColorMatrixColorFilter(
            floatArrayOf(
                keep * (s + t * LUMA_R), keep * t * LUMA_G, keep * t * LUMA_B, 0f, add * ((c shr 16) and 0xFF),
                keep * t * LUMA_R, keep * (s + t * LUMA_G), keep * t * LUMA_B, 0f, add * ((c shr 8) and 0xFF),
                keep * t * LUMA_R, keep * t * LUMA_G, keep * (s + t * LUMA_B), 0f, add * (c and 0xFF),
                0f, 0f, 0f, 1f, 0f,
            ),
        )
    }

    /** A rim ramp's band, up to its cut, in the unit given. */
    fun rimBand(width: Float, cut: Float): Float = minOf(width, cut)

    /** The ramp's average over that band, which a flat stroke as wide as the band draws. */
    fun rimAverage(mix: Float, width: Float, cut: Float): Float {
        if (width <= 0f) return 0f
        return mix * (1f - rimBand(width, cut) / (2f * width))
    }
}
