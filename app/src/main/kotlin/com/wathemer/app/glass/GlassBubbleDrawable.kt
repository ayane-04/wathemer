package com.wathemer.app.glass

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.util.Log
import android.view.View

/** Replaces WhatsApp's bubble background: reports (row, bounds) to the list's bubble layer and paints only where there is none, since anything drawn from a row freezes on scroll. */
class GlassBubbleDrawable(
    private val params: GlassParams,
    /** Pulled, not pushed: the tint resolves after WhatsApp asks for this drawable. */
    private val tint: () -> Int,
    private val density: Float,
    private val rimColor: Int,
    private val rimWidth: Float,
    /** The row's window wallpaper record: the bitmap, its screen matrix and the dim still to paint, read per draw. */
    private val source: (View) -> WallpaperRecord?,
    /** The row being drawn: the only live route to a screen position; callback and canvas matrix are dead. */
    private val rowProvider: () -> View?,
    /** Hands the row, its bubble's raw bounds and the flags to the hook that feeds the list's bubble layer. */
    private val report: (View, Rect, Int) -> Unit,
    /** True when the list's own layer draws this row's bubble, so this draws nothing. */
    private val listDraws: (View) -> Boolean,
    /** GlassBubblePane.FLAG_* bits; fresh per factory call, so it is per-message state the layer cannot hold. */
    private val flag: Int = 0,
    /** Flattened-corner radius px for a grouped continuation; 0 turns merging off. */
    private val flatRadiusPx: Float = 0f,
    /** The pack silhouette for this bubble's flag and size, when its side is a mask pack; null keeps the rounded rect. */
    private val maskFor: ((flag: Int, w: Int, h: Int) -> MaskRef?)? = null,
    /** iOS style's recipe for the row's window, read per draw; null is WaThemer's own glass. */
    private val ios: ((View) -> IosRecipe?)? = null,
    /** Cuts the clamped rect to the content a framed row shows edge to edge, given the row, the raw bounds and the rect; true for a framed row, whose corners are all round. */
    private val fit: ((View, Rect, RectF) -> Boolean)? = null,
) : Drawable() {

    companion object {
        /** Process-wide latch: the factory builds a fresh drawable per bind, so a per-instance latch logs per message. */
        private var loggedThrow = false

        /** Main thread only, like every draw; the list's layer already proves one painter serves every bubble. */
        private val painters = HashMap<Float, BubbleGlassPainter>()

        fun sharedPainter(density: Float): BubbleGlassPainter =
            painters.getOrPut(density) { BubbleGlassPainter(density) }

        /** A bubble's rect inside its row, both ends clamped and inset so overhanging grouped bubbles do not draw two rims through each other. */
        fun clamp(b: Rect, rowHeight: Int, insetX: Float, insetY: Float, out: RectF) {
            val top = maxOf(b.top, 0).toFloat() + insetY
            var bot = minOf(
                b.bottom.toFloat(),
                if (rowHeight > 0) rowHeight.toFloat() else Float.MAX_VALUE,
            ) - insetY
            if (bot - top < 4f) bot = b.bottom.toFloat()
            out.set(b.left.toFloat() + insetX, top, b.right.toFloat() - insetX, bot)
        }
    }

    private val clip = RectF()
    private val loc = IntArray(2)
    private val reported = Rect()
    private val radiiBuf = FloatArray(4)
    /** Shared per density and built on first paint: a painter per drawable would compile its program on every bind. */
    private val painter: BubbleGlassPainter get() = sharedPainter(density)

    private val insetX = rimWidth
    private val insetY = 2f * density
    private var ownMask: MaskRef? = null

    override fun draw(canvas: Canvas) {
        // Guarded whole: this runs inside WhatsApp's draw pass, and anything that escapes takes the traversal down.
        try {
            drawInner(canvas)
        } catch (t: Throwable) {
            if (!loggedThrow) {
                loggedThrow = true
                Log.w("WaThemer.Bubble", "draw threw, bubble skipped", t)
            }
        }
    }

    private fun drawInner(canvas: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return

        val row = rowProvider()
        if (row != null && ios != null) params.ios = ios.invoke(row)
        // Report first, whether or not this draws: the only moment the bubble's rect inside its row is observable.
        if (row != null) {
            reported.set(b)
            report(row, reported, flag)
        }
        // Skip a row the list's layer draws, or the material doubles; asked per row, since Message info's row is not one of the layer's.
        if (row != null && listDraws(row)) return

        // Resolved before the clip: whether the pack can be the edge at all decides which box this bubble keeps.
        val rec: WallpaperRecord? = if (row != null) source(row) else null
        val bmp: Bitmap? = rec?.bubble

        // Where the pack is the edge, keep the whole box for the overhang WhatsApp draws past the row; elsewhere rounded glass would stretch over the padding.
        var framed = false
        if (maskFor != null && bmp != null && painter.shapesMasks(params.ios != null)) {
            clip.set(b)
        } else {
            clamp(b, row?.height ?: 0, insetX, insetY, clip)
            if (row != null && fit != null) framed = fit.invoke(row, b, clip)
        }
        if (clip.width() <= 0f || clip.height() <= 0f) return

        // Sampled at the row's true screen position, so the clip's offset is added; getLocationOnScreen, never InWindow: the two agree only within one window.
        var screenX = 0f
        var screenY = 0f
        if (row != null) {
            row.getLocationOnScreen(loc)
            screenX = loc[0] + clip.left
            screenY = loc[1] + clip.top
        }
        var radii: FloatArray? = null
        if (!framed && flatRadiusPx > 0f && (flag and GlassBubblePane.FLAG_EXT) != 0) {
            val rr = params.cornerRadius
            radiiBuf[0] = if (flag and GlassBubblePane.FLAG_OUTGOING == 0) flatRadiusPx else rr
            radiiBuf[1] = if (flag and GlassBubblePane.FLAG_OUTGOING != 0) flatRadiusPx else rr
            radiiBuf[2] = rr
            radiiBuf[3] = rr
            radii = radiiBuf
        }
        painter.paint(
            canvas, clip, params, tint(), bmp,
            if (bmp != null) rec.bubblePlacement else null,
            screenX = screenX, screenY = screenY,
            dim = rec?.bubbleDim ?: 0f, rimColor = rimColor, rimWidth = rimWidth,
            radii = radii,
            sharp = rec?.src, sharpPlace = rec?.srcPlacement,
            sharpDim = if (rec != null && rec.bubbleDimFolded) rec.dimAlpha / 255f else 0f,
            // Rasterised on this thread, so built only where a program will read it.
            mask = if (bmp != null && painter.shapesMasks(params.ios != null)) maskAt(b) else null,
            rec = rec,
        )
    }

    /** The field for these bounds, rebuilt only when the size changes. */
    private fun maskAt(b: Rect): MaskRef? {
        val provider = maskFor ?: return null
        val w = b.width()
        val h = b.height()
        val cur = ownMask
        if (cur != null && cur.w == w && cur.h == h) return cur
        val next = provider(flag, w, h)
        ownMask = next
        return next
    }

    /** Deliberate no-op: BubbleColors' SRC_IN filter would flatten the glass into a solid colour. */
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    override fun setAlpha(alpha: Int) = Unit

    @Deprecated("Deprecated in Drawable", ReplaceWith("PixelFormat.TRANSLUCENT"))
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
