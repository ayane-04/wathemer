// The conversation's bubble glass as the list's own background, so whatever the list's render node does to its content, the overscroll stretch above all, carries the glass with the text.
package com.wathemer.app.glass

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.util.Log
import android.view.View
import android.view.ViewTreeObserver

/** Every visible bubble's glass, painted behind the rows from inside the list's own display list; in-row glass freezes on scroll. */
class GlassBubbleBackground(private val host: View) : Drawable() {

    var params: GlassParams = GlassParams(host.resources.displayMetrics.density)
    var tint: () -> Int = { 0 }
    var backdrop: () -> Bitmap? = { null }
    var placement: () -> Matrix? = { null }
    var dim: () -> Float = { 0f }
    var rimColor: Int = 0
    var rimWidth: Float = 0f

    /** Screen y where bubbles start dissolving as they rise, and the ramp's length. 0 disables. */
    var fadeLineScreenY: Float = 0f
    var fadeLen: Float = 0f

    /** Flattened-corner radius for grouped continuations, px; 0 turns merging off and the flags are ignored. */
    var flatRadiusPx: Float = 0f
    private val radiiBuf = FloatArray(4)

    /** Fills the list with every visible bubble's rect, in screen pixels. */
    var collect: ((RectList) -> Unit)? = null

    /** A side's own colour, asked per bubble with its flag; null, or a null answer, keeps [tint]. */
    var colourOf: BubbleColourOf? = null
    private val axisBuf = FloatArray(4)

    /** Fired when the host resizes, the cheapest signal that the backdrop mapping went stale. */
    var onGeometryChanged: (() -> Unit)? = null

    /** Drawn after the glass in the same pass, in the host's own coordinates, so it rides whatever the host's node does. */
    var overlay: ((Canvas) -> Unit)? = null

    /** The rects are read against the host's origin in the same pre-draw, so a page that moves before the draw cannot part them from the rows. */
    var originFromPreDraw = false

    /** A glint over one bubble, drawn after the glass in the same pass; made when the first one asks, the driver moves it. */
    private var glintKit: GlintKit? = null

    fun glint(): GlintState = (glintKit ?: GlintKit().also { glintKit = it }).state

    fun clearGlint() {
        glintKit?.state?.clear()
    }

    private val painter = BubbleGlassPainter(host.resources.displayMetrics.density)
    private val shown = RectList()
    private val pending = RectList()
    private val at = IntArray(2)
    private val preAt = IntArray(2)
    private val shownAt = IntArray(2)
    private val local = RectF()
    private var lastBitmap: Bitmap? = null
    private var lastTint = 0
    private var loggedFirst = false
    private var loggedThrow = false
    private var loggedCollectThrow = false
    private var effectShown = false

    /** The host re-records on every scroll frame by itself; this asks for one more when a swipe moved a rect or the backdrop changed, which alone would not. */
    private val preDraw = ViewTreeObserver.OnPreDrawListener {
        // Guarded: collect and backdrop walk live WhatsApp views, and an escape here takes the traversal down.
        try {
            val c = collect
            if (c != null) {
                pending.clear()
                c(pending)
                if (originFromPreDraw) host.getLocationOnScreen(preAt)
                val bmp = backdrop()
                val t = tint()
                val moved = originFromPreDraw && (preAt[0] != shownAt[0] || preAt[1] != shownAt[1])
                if (!pending.contentEquals(shown) || bmp !== lastBitmap || t != lastTint || moved) {
                    shown.copyFrom(pending)
                    shownAt[0] = preAt[0]
                    shownAt[1] = preAt[1]
                    lastBitmap = bmp
                    lastTint = t
                    invalidateSelf()
                }
            }
            // The glass records every frame while an effect plays behind it, and once more after.
            val effect = shown.size > 0 && EffectBackdrop.copyWanted(host, params.ios != null)
            if (effect || effectShown) invalidateSelf()
            effectShown = effect
        } catch (t: Throwable) {
            if (!loggedCollectThrow) {
                loggedCollectThrow = true
                Log.w("WaThemer.Bubble", "background pre-draw collect threw, frame skipped", t)
            }
        }
        true
    }

    private val attach = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) {
            v.viewTreeObserver.addOnPreDrawListener(preDraw)
        }

        override fun onViewDetachedFromWindow(v: View) {
            // The observer belongs to the window; a listener left behind would keep this drawable's host alive.
            v.viewTreeObserver.removeOnPreDrawListener(preDraw)
        }
    }

    /** Becomes the host's background and follows its window. */
    fun install() {
        host.background = this
        host.addOnAttachStateChangeListener(attach)
        if (host.isAttachedToWindow) host.viewTreeObserver.addOnPreDrawListener(preDraw)
    }

    /** True while this is still what the host draws behind its rows. */
    val active: Boolean
        get() = host.background === this && host.isAttachedToWindow

    /** True when [v] is the list this draws behind; one conversation's background must not stand in for another's. */
    fun serves(v: View): Boolean = host === v

    /** Stops a superseded instance collecting: both listeners go; the host's background is left alone, as a finishing chat may still draw it. */
    fun release() {
        host.removeOnAttachStateChangeListener(attach)
        host.viewTreeObserver.removeOnPreDrawListener(preDraw)
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        onGeometryChanged?.invoke()
    }

    override fun draw(canvas: Canvas) {
        if (!params.enabled || shown.size == 0) return
        val bmp: Bitmap?
        val place: Matrix?
        val t: Int
        val d: Float
        val rec: WallpaperRecord?
        // Guarded like painter.paint below: these lambdas walk live WhatsApp views on the draw path.
        try {
            bmp = backdrop()
            place = if (bmp != null) placement() else null
            t = tint()
            d = dim()
            // The sharp source for the rim, and iOS style's second copy, once per draw; the record is the window's own.
            rec = if (params.detail > 0f || params.ios != null) GlassView.wallpaperRecordFor?.invoke(host) else null
        } catch (e: Throwable) {
            if (!loggedThrow) {
                loggedThrow = true
                Log.w("WaThemer.Bubble", "background backdrop lambdas threw, frame skipped", e)
            }
            return
        }
        if (!loggedFirst) {
            loggedFirst = true
            Log.i(
                "WaThemer.Bubble",
                "background drawing ${shown.size} bubbles, size=${bounds.width()}x${bounds.height()} " +
                    "backdrop=${bmp?.width}x${bmp?.height} place=${place != null}",
            )
        }
        host.getLocationOnScreen(at)
        // Once per frame however many draws; null when no effect plays behind this list.
        val fx = runCatching { EffectBackdrop.frameFor(host, params.ios != null) }.getOrNull()
        // The origin the rects were read against: this draw's, or the pre-draw's when the host asked for that.
        val ox = if (originFromPreDraw) shownAt[0] else at[0]
        val oy = if (originFromPreDraw) shownAt[1] else at[1]
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        val colours = colourOf
        // A screen-fixed gradient spans the list's content box, in the screen pixels each bubble is placed by.
        val padL = host.paddingLeft
        val padT = host.paddingTop
        val boxW = w - padL - host.paddingRight
        val boxH = h - padT - host.paddingBottom
        val padded = boxW >= 1f && boxH >= 1f
        for (i in 0 until shown.size) {
            val s = shown[i]
            local.set(s.left - ox, s.top - oy, s.right - ox, s.bottom - oy)
            // A fling reports rows still outside the list; shading them is pure cost.
            if (local.bottom <= 0f || local.top >= h || local.right <= 0f || local.left >= w) continue
            var radii: FloatArray? = null
            val flag = shown.flagAt(i)
            if (flatRadiusPx > 0f && (flag and GlassBubblePane.FLAG_EXT) != 0) {
                val rr = params.cornerRadius
                radiiBuf[0] = if (flag and GlassBubblePane.FLAG_OUTGOING == 0) flatRadiusPx else rr
                radiiBuf[1] = if (flag and GlassBubblePane.FLAG_OUTGOING != 0) flatRadiusPx else rr
                radiiBuf[2] = rr
                radiiBuf[3] = rr
                radii = radiiBuf
            }
            val sx = if (originFromPreDraw) local.left + at[0] else s.left
            val sy = if (originFromPreDraw) local.top + at[1] else s.top
            val col = colours?.of(flag)
            val axis = when {
                col == null || !col.gradient -> null
                !col.screen -> col.axisInto(axisBuf, sx, sy, local.width(), local.height())
                padded -> col.axisInto(axisBuf, (at[0] + padL).toFloat(), (at[1] + padT).toFloat(), boxW, boxH)
                else -> col.axisInto(axisBuf, at[0].toFloat(), at[1].toFloat(), w, h)
            }
            // Guarded: an escape here takes WhatsApp's whole draw traversal down.
            runCatching {
                painter.paint(
                    canvas, local, params, col?.from ?: t, bmp, place,
                    screenX = sx,
                    screenY = sy,
                    dim = d, rimColor = rimColor, rimWidth = rimWidth,
                    fadeLineScreenY = fadeLineScreenY, fadeLen = fadeLen,
                    radii = radii,
                    sharp = rec?.src, sharpPlace = rec?.srcPlacement,
                    // The copy folded its dim, so the sharp tap takes the same; an unfolded copy dims both later in the program.
                    sharpDim = if (rec != null && rec.bubbleDimFolded) rec.dimAlpha / 255f else 0f,
                    mask = shown.refAt(i) as? MaskRef,
                    rec = rec,
                    iosTint = col?.from ?: 0,
                    fx = fx,
                    tint2 = col?.to ?: 0,
                    tintAxis = axis,
                )
            }.onFailure {
                if (!loggedThrow) {
                    loggedThrow = true
                    Log.w("WaThemer.Bubble", "background painter threw, bubble skipped", it)
                }
            }
        }
        val kit = glintKit
        if (kit != null && kit.state.running) {
            runCatching { drawGlint(kit, canvas, ox, oy) }.onFailure {
                if (!loggedThrow) {
                    loggedThrow = true
                    Log.w("WaThemer.Bubble", "background glint threw", it)
                }
            }
        }
        // Guarded here too: a throw from a producer would take WhatsApp's whole draw traversal down.
        overlay?.let { o ->
            runCatching { o(canvas) }.onFailure {
                if (!loggedThrow) {
                    loggedThrow = true
                    Log.w("WaThemer.Bubble", "background overlay threw", it)
                }
            }
        }
    }

    /** The glint over its bubble, with the corners the glass gave that bubble. */
    private fun drawGlint(kit: GlintKit, canvas: Canvas, ox: Int, oy: Int) {
        val g = kit.state
        local.set(g.rect.left - ox, g.rect.top - oy, g.rect.right - ox, g.rect.bottom - oy)
        val w = local.width()
        val h = local.height()
        if (w <= 0f || h <= 0f) return
        val radii = kit.radii
        val cap = minOf(w, h) / 2f
        val round = minOf(params.cornerRadius, cap)
        radii[0] = round
        radii[1] = round
        radii[2] = round
        radii[3] = round
        if (flatRadiusPx > 0f && (g.flag and GlassBubblePane.FLAG_EXT) != 0) {
            val flat = minOf(flatRadiusPx, cap)
            if (g.flag and GlassBubblePane.FLAG_OUTGOING == 0) radii[0] = flat else radii[1] = flat
        }
        kit.painter.paint(canvas, local.left, local.top, w, h, radii, params, g.bandX, g.half, g.mask)
    }

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Drawable", ReplaceWith("PixelFormat.TRANSLUCENT"))
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
