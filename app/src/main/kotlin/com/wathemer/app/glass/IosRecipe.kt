// iOS style Liquid Glass: Apple's material as adaptive_liquid_glass measured it (MIT, Ayman Omara; the notice
// ships in res/raw/open_source_licences.txt). Lengths are dp, read as Apple's points.
package com.wathemer.app.glass

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/** One iOS material; compared by identity, so each recipe is a single shared instance. */
class IosRecipe(
    val lensBand: Float,
    val lensDecay: Float,
    val lensStrength: Float,
    val lensSizeRef: Float,
    val blurSigma: Float,
    val blurSizeRef: Float,
    val blurAspectPower: Float,
    val wideSigma: Float,
    val wideMixEdge: Float,
    val wideMixCentre: Float,
    val wideSizeRef: Float,
    val wideSizeDrop: Float,
    val saturation: Float,
    val tone: FloatArray,
    val fillColor: Int,
    val fillOpacity: Float,
    val fillSizeRef: Float,
    val fillSizeDrop: Float,
    val dim: Float,
    val ambientLift: Float,
    val rimMix: Float,
    val rimMixWidth: Float,
    val rimMixCut: Float,
    // The bar while a lens is held: its fill held and dragged, the fill's opacity and the tone; null tone keeps the glass at rest.
    val litFill: Int,
    val litDraggedFill: Int,
    val litFillOpacity: Float,
    val litTone: FloatArray?,
    // The tab row over this glass: an unselected glyph's lightness gain, reference and chroma, the selected tint's, and the pill's tone.
    val labelGain: Float,
    val labelReference: Float,
    val labelChroma: Float,
    val tintGain: Float,
    val tintReference: Float,
    val pillScale: Float,
    val pillGamma: Float,
    val pillLift: Float,
) {
    /** Apple's frost across glass [w] by [h] px, in px: smaller glass frosts less, and a wide shape less along its length. */
    fun sigmaX(density: Float, w: Int, h: Int): Float = baseSigma(density, w, h) * aspect(w, h)

    /** The same frost down the glass. */
    fun sigmaY(density: Float, w: Int, h: Int): Float = baseSigma(density, w, h) / aspect(w, h)

    /** The frost without its stretch, for a stamp whose copies blur evenly. */
    fun sigma(density: Float, w: Int, h: Int): Float = baseSigma(density, w, h)

    private fun baseSigma(density: Float, w: Int, h: Int): Float {
        val halfMinDp = minOf(w, h) * 0.5f / density
        val k = if (blurSizeRef > 0f) minOf(1f, halfMinDp / blurSizeRef) else 1f
        return blurSigma * k * density
    }

    private fun aspect(w: Int, h: Int): Float = if (blurAspectPower != 0f) (h.toFloat() / w).pow(blurAspectPower) else 1f

    /** The fill for glass whose shorter half side is [halfMinDp], under the bar's [light]: smaller glass takes less, as Apple's does. */
    fun fillOpacityAt(halfMinDp: Float, light: Float = 0f): Float {
        val base = if (litTone == null || light <= 0f) fillOpacity else fillOpacity + (litFillOpacity - fillOpacity) * light.coerceIn(0f, 1f)
        val scale = if (fillSizeRef > 0f) 1f - fillSizeDrop * (1f - minOf(1f, halfMinDp / fillSizeRef)) else 1f
        return base * scale
    }

    /** The fill's colour under the bar's light: 0 at rest, 1 while a lens is held, 2 while it is dragged. */
    fun fillAt(light: Float): Int {
        if (litTone == null || light <= 0f) return fillColor
        return lerpColour(fillColor, lerpColour(litFill, litDraggedFill, (light - 1f).coerceIn(0f, 1f)), light.coerceIn(0f, 1f))
    }

    /** The tone knots under the bar's [light], written into [out]. */
    fun toneAt(light: Float, out: FloatArray): FloatArray {
        val lit = litTone
        val p = if (lit == null) 0f else light.coerceIn(0f, 1f)
        for (i in 0 until 9) out[i] = if (lit == null || p <= 0f) tone[i] else tone[i] + (lit[i] - tone[i]) * p
        return out
    }

    /** This glass with a lighter hand on its fill, everything else the same. */
    private fun withFill(opacity: Float): IosRecipe = IosRecipe(
        lensBand, lensDecay, lensStrength, lensSizeRef, blurSigma, blurSizeRef, blurAspectPower,
        wideSigma, wideMixEdge, wideMixCentre, wideSizeRef, wideSizeDrop, saturation, tone,
        fillColor, opacity, fillSizeRef, fillSizeDrop, dim, ambientLift, rimMix, rimMixWidth, rimMixCut,
        litFill, litDraggedFill, litFillOpacity, litTone, labelGain, labelReference, labelChroma,
        tintGain, tintReference, pillScale, pillGamma, pillLift,
    )

    private fun lerpColour(a: Int, b: Int, t: Float): Int =
        (lerpByte(a, b, 24, t) shl 24) or (lerpByte(a, b, 16, t) shl 16) or (lerpByte(a, b, 8, t) shl 8) or lerpByte(a, b, 0, t)

    private fun lerpByte(a: Int, b: Int, shift: Int, t: Float): Int {
        val ca = (a ushr shift) and 0xFF
        val cb = (b ushr shift) and 0xFF
        return (ca + (cb - ca) * t).roundToInt().coerceIn(0, 255)
    }

    companion object {
        private val IDENTITY_TONE = floatArrayOf(0f, 0.125f, 0.25f, 0.375f, 0.5f, 0.625f, 0.75f, 0.875f, 1f)

        /** The dark tab bar: regular dark glass with the tab bar's own fit. */
        val TAB_BAR_DARK = IosRecipe(
            lensBand = 18.8261f, lensDecay = 5.9001f, lensStrength = -2.6267f, lensSizeRef = 38.791f,
            blurSigma = 9.0f, blurSizeRef = 78.0334f, blurAspectPower = 0.2f,
            wideSigma = 7.556f, wideMixEdge = 1.0836f, wideMixCentre = 0.908f, wideSizeRef = 79.2109f,
            wideSizeDrop = 2.7378f,
            saturation = 1.85f, tone = IDENTITY_TONE,
            // Fill and pill lift set to WhatsApp for iOS's own dark bar and pill; the rest is the library's fit.
            fillColor = 0xFF242424.toInt(), fillOpacity = 0.70f, fillSizeRef = 36.0728f, fillSizeDrop = 0.798f,
            dim = 0.001f, ambientLift = 0.45f,
            rimMix = 0.144f, rimMixWidth = 1.33f, rimMixCut = 1.0f,
            litFill = 0xFF4C4C4C.toInt(), litDraggedFill = 0xFF585858.toInt(), litFillOpacity = 0.35f,
            litTone = floatArrayOf(0.031f, 0.135f, 0.255f, 0.38f, 0.5f, 0.625f, 0.75f, 0.875f, 1f),
            labelGain = -0.03f, labelReference = 0.075f, labelChroma = 0.37f,
            tintGain = 0.5f, tintReference = 0.208f,
            pillScale = 0.877f, pillGamma = 1f, pillLift = 0.114f,
        )

        /** The light tab bar: regular glass with the tab bar's own fit. */
        val TAB_BAR_LIGHT = IosRecipe(
            lensBand = 18.2615f, lensDecay = 6.1712f, lensStrength = -2.6351f, lensSizeRef = 38.2208f,
            blurSigma = 7.0f, blurSizeRef = 59.9762f, blurAspectPower = 0.2f,
            wideSigma = 7.0367f, wideMixEdge = 0.4052f, wideMixCentre = 0.9298f, wideSizeRef = 75.4199f,
            wideSizeDrop = 1.1423f,
            saturation = 1.45f, tone = IDENTITY_TONE,
            fillColor = 0xFFDDDDDD.toInt(), fillOpacity = 0.70f, fillSizeRef = 43.9952f, fillSizeDrop = 0.1268f,
            dim = 0.0046f, ambientLift = 0.27f,
            rimMix = 0.144f, rimMixWidth = 1.33f, rimMixCut = 1.0f,
            litFill = 0, litDraggedFill = 0, litFillOpacity = 0f, litTone = null,
            labelGain = 0.065f, labelReference = 0.992f, labelChroma = 1f,
            tintGain = 0.5f, tintReference = 0.922f,
            pillScale = 0.932f, pillGamma = 1.3f, pillLift = 0f,
        )

        /** The dark bar's glass for buttons and the other pieces, at half its fill so the page shows through. */
        val BUTTON_DARK: IosRecipe = TAB_BAR_DARK.withFill(TAB_BAR_DARK.fillOpacity * 0.5f)
    }
}

/** The held tab lens: Apple's clear glass under its tab lens constants; compared by identity like [IosRecipe]. */
class IosLensRecipe(
    val band: Float,
    val strength: Float,
    val decay: Float,
    val edge: Float,
    val edgeDecay: Float,
    val dispersion: Float,
    val dispersionTangent: Float,
    val bandSplitDrop: Float,
    val blurSigma: Float,
    val postBlurShare: Float,
    val reach: Float,
    val tone: FloatArray,
    val dim: Float,
    val rimMix: Float,
    val rimWidth: Float,
    val rimCut: Float,
    val rimSide: Float,
    /** How much less the round ends bend than the top and bottom: 1 leaves them clear, the half is the library's note of iOS. */
    val vertical: Float,
) {
    /** How far past its round ends the lens reads at full bend, dp: its outward bend left at the ends, split by the dispersion. */
    val endReachDp: Float get() = (strength * band + abs(edge)) * (1f - vertical) * (1f + dispersion)

    /** This lens on a circle, which has no ends to spare, so it bends evenly all the way round. */
    private fun round(): IosLensRecipe = IosLensRecipe(
        band, strength, decay, edge, edgeDecay, dispersion, dispersionTangent, bandSplitDrop,
        blurSigma, postBlurShare, reach, tone, dim, rimMix, rimWidth, rimCut, rimSide, vertical = 0f,
    )

    companion object {
        private val IDENTITY_TONE = floatArrayOf(0f, 0.125f, 0.25f, 0.375f, 0.5f, 0.625f, 0.75f, 0.875f, 1f)

        /** The dark lens: its overhang stays near black, its rim cool on the left and warm on the right. */
        val DARK = IosLensRecipe(
            band = 8.25f, strength = 0.4f, decay = 1000f, edge = -12f, edgeDecay = 8f,
            dispersion = 0.3f, dispersionTangent = -3f, bandSplitDrop = 1f,
            blurSigma = 0.75f, postBlurShare = 0.9f, reach = 3f,
            tone = floatArrayOf(0.012f, 0.122f, 0.278f, 0.38f, 0.5f, 0.625f, 0.75f, 0.875f, 1f), dim = 0f,
            rimMix = 0.46f, rimWidth = 1.4f, rimCut = 3f, rimSide = 0.2f,
            vertical = 0.5f,
        )

        /** The light lens: rainbow at the band's ends, a faint warm left and cool right rim. */
        val LIGHT = IosLensRecipe(
            band = 8.25f, strength = 0.4f, decay = 1000f, edge = -12f, edgeDecay = 8f,
            dispersion = 0.3f, dispersionTangent = -3f, bandSplitDrop = 0f,
            blurSigma = 0.75f, postBlurShare = 0.9f, reach = 3f,
            tone = IDENTITY_TONE, dim = 0.02f,
            rimMix = 0.85f, rimWidth = 1.4f, rimCut = 3f, rimSide = -0.06f,
            vertical = 0.5f,
        )

        /** The same lenses on a round button: the reactions tray's plus. */
        val ROUND_DARK: IosLensRecipe = DARK.round()

        val ROUND_LIGHT: IosLensRecipe = LIGHT.round()

        // The tabs' own lens under the glass, the same in both modes: pulled toward the round ends and softened there.
        const val INK_DECAY = 6f

        const val INK_BAND = 20f

        const val INK_STRENGTH = -0.4f

        const val INK_DISPERSION = 0.15f

        const val INK_RIM_BLUR = 2.5f
    }
}
