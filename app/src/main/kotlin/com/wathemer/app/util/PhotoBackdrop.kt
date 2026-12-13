// The photo viewer backdrop's rules: which photos get one, the size and colours of its blurred picture, and how two pages share it.
// Nothing Android in it, so the desktop harness checks the same arithmetic the hook runs.
package com.wathemer.app.util

import kotlin.math.abs
import kotlin.math.roundToInt

object PhotoBackdrop {

    /** The longer side of the blurred picture; it is stretched over the screen, so it is soft by design. */
    const val TEXELS = 160

    /** The longer side of the copy a worker blurs: twice the blur's, so one true halving averages what the scaling skipped. */
    const val COPY_TEXELS = 2 * TEXELS

    /** The box blur on that picture; three passes are a close Gaussian. */
    const val BLUR_RADIUS = 3
    const val BLUR_PASSES = 3

    /** Saturation raised about the luma, so the blur does not read grey. */
    const val SATURATION = 1.3f

    /** The share of the blurred colour kept: a dark film, so the sharp photo stays the brightest thing on screen. */
    const val KEEP = 0.5f

    /** A photo fitted to this share of the view on both sides already fills it, and keeps the stock look. */
    const val FILLS = 0.97f

    /** A new picture this close to the shape of the one blurred keeps the blur, so the full photo after its thumbnail costs nothing. */
    const val SAME_SHAPE = 0.02f

    /** A software picture up to this many pixels, on the page on screen, is blurred in the frame that finds it. */
    const val INLINE_PIXELS = 160_000

    /** How long a backdrop that arrives while its page shows bare takes to fade in. */
    const val FADE_MS = 250L

    // Rec. 709 luma in parts of ten thousand: ColorMatrix.setSaturation rounds these, and whole parts keep a grey exact.
    private const val LUMA_R = 2126
    private const val LUMA_G = 7152
    private const val LUMA_B = 722
    private const val LUMA_PARTS = 10_000f

    /** True when a [bw] by [bh] picture, fitted inside a [vw] by [vh] view, covers nearly all of it. */
    fun fills(vw: Int, vh: Int, bw: Int, bh: Int): Boolean {
        if (vw <= 0 || vh <= 0 || bw <= 0 || bh <= 0) return false
        val fit = minOf(vw.toFloat() / bw, vh.toFloat() / bh)
        return bw * fit / vw >= FILLS && bh * fit / vh >= FILLS
    }

    /** True when the second picture's width over height is within [SAME_SHAPE] of the first's. */
    fun sameShape(w0: Int, h0: Int, w1: Int, h1: Int): Boolean {
        if (w0 <= 0 || h0 <= 0 || w1 <= 0 || h1 <= 0) return false
        val a0 = w0.toFloat() / h0
        val a1 = w1.toFloat() / h1
        return abs(a1 - a0) <= SAME_SHAPE * a0
    }

    /** How many 2x2 halvings keep the longer side at [TEXELS] or more; BitmapBlur.halveTo given 1 shl this makes exactly that many. */
    fun halvings(w: Int, h: Int): Int {
        var cw = w
        var ch = h
        var n = 0
        // By the longer side: a divisor taken from the width alone stops a tall picture short.
        while (maxOf(cw, ch) / 2 >= TEXELS && cw / 2 >= 1 && ch / 2 >= 1) {
            cw /= 2
            ch /= 2
            n++
        }
        return n
    }

    /** The blurred picture's size into [out]: the source's shape with the longer side at [TEXELS], never larger than the source. */
    fun bakeSize(w: Int, h: Int, out: IntArray) = fit(w, h, TEXELS, out)

    /** The worker's copy's size into [out]: the source's shape with the longer side at [COPY_TEXELS], never larger than the source. */
    fun copySize(w: Int, h: Int, out: IntArray) = fit(w, h, COPY_TEXELS, out)

    private fun fit(w: Int, h: Int, longest: Int, out: IntArray) {
        val long = maxOf(w, h)
        if (long <= longest) {
            out[0] = w.coerceAtLeast(1)
            out[1] = h.coerceAtLeast(1)
            return
        }
        val s = longest.toFloat() / long
        out[0] = (w * s).roundToInt().coerceIn(1, longest)
        out[1] = (h * s).roundToInt().coerceIn(1, longest)
    }

    /** How much of the window from [winLeft] to [winRight] a page at [left], [width] wide, covers, as a share of the window. */
    fun cover(left: Int, width: Int, winLeft: Int, winRight: Int): Float {
        val win = winRight - winLeft
        if (win <= 0 || width <= 0) return 0f
        val overlap = minOf(left + width, winRight) - maxOf(left, winLeft)
        return if (overlap <= 0) 0f else overlap.toFloat() / win
    }

    /** True for a page on screen or within one window of it: the one a swipe brings in next. */
    fun nearby(left: Int, width: Int, winLeft: Int, winRight: Int): Boolean {
        val win = winRight - winLeft
        if (win <= 0 || width <= 0) return false
        return left < winRight + win && left + width > winLeft - win
    }

    /** A page's share of the backdrop: its cover over both pages' cover, scaled by how far its picture has faded in. */
    fun weight(cover: Float, other: Float, appear: Float): Float {
        val total = cover + other
        if (total <= 0f || cover <= 0f) return 0f
        return (cover / total * appear).coerceIn(0f, 1f)
    }

    /** The alphas into [out] to draw the first picture and then the second over it, so each shows at its weight over the stock fill. */
    fun alphas(first: Float, second: Float, out: FloatArray) {
        val b = second.coerceIn(0f, 1f)
        val a = first.coerceIn(0f, 1f - b)
        out[1] = b
        // The second covers the first by its own alpha, so the first is drawn stronger to come out at its weight.
        out[0] = if (1f - b <= 1e-4f) 0f else (a / (1f - b)).coerceIn(0f, 1f)
    }

    /** How far a fade that began at [start] has come at [now], 0 to 1; a start of 0 means it showed at once. */
    fun appear(start: Long, now: Long): Float {
        if (start <= 0L) return 1f
        return ((now - start).toFloat() / FADE_MS).coerceIn(0f, 1f)
    }

    /** The profile viewer's backdrop alpha: its black's own, which WhatsApp fades as the photo is dragged away, times its fade-in. */
    fun stageAlpha(blackAlpha: Int, appear: Float): Int = (blackAlpha.coerceIn(0, 255) * appear.coerceIn(0f, 1f)).roundToInt()

    /** The scale and the offsets into [out] that make a [tw] by [th] picture fill a [w] by [h] box, centred, cropping what spills over. */
    fun crop(w: Int, h: Int, tw: Int, th: Int, out: FloatArray) {
        if (w <= 0 || h <= 0 || tw <= 0 || th <= 0) {
            out[0] = 0f
            out[1] = 0f
            out[2] = 0f
            return
        }
        val s = maxOf(w.toFloat() / tw, h.toFloat() / th)
        out[0] = s
        out[1] = (w - tw * s) / 2f
        out[2] = (h - th * s) / 2f
    }

    /** Straight ARGB as it shows on black, in place, so the blur that follows never reads a transparent pixel's colour. */
    fun onBlack(px: IntArray) {
        for (i in px.indices) {
            val p = px[i]
            val a = p ushr 24
            if (a == 0xFF) continue
            val r = (((p shr 16) and 0xFF) * a + 127) / 255
            val g = (((p shr 8) and 0xFF) * a + 127) / 255
            val b = ((p and 0xFF) * a + 127) / 255
            px[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
    }

    /** Saturation raised by [SATURATION] about the luma and clamped, then darkened to [KEEP], in place; the output is opaque. */
    fun grade(px: IntArray) {
        for (i in px.indices) {
            val p = px[i]
            val ri = (p shr 16) and 0xFF
            val gi = (p shr 8) and 0xFF
            val bi = p and 0xFF
            val l = (LUMA_R * ri + LUMA_G * gi + LUMA_B * bi) / LUMA_PARTS
            val r = ri.toFloat()
            val g = gi.toFloat()
            val b = bi.toFloat()
            // Clamped before the film, as two filters with a clamp between them would.
            val rr = ((l + SATURATION * (r - l)).coerceIn(0f, 255f) * KEEP).roundToInt()
            val gg = ((l + SATURATION * (g - l)).coerceIn(0f, 255f) * KEEP).roundToInt()
            val bb = ((l + SATURATION * (b - l)).coerceIn(0f, 255f) * KEEP).roundToInt()
            px[i] = (0xFF shl 24) or (rr shl 16) or (gg shl 8) or bb
        }
    }
}
