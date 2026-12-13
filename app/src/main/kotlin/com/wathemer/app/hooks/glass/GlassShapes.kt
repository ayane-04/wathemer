// Small drawing and observation types the glass surfaces share; only SelectionPane runs the bubble program.
// Each is a plain framework subclass: an outline provider, a drawable, or a pre-draw position watch.
package com.wathemer.app.hooks.glass

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableWrapper
import android.graphics.drawable.LayerDrawable
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import com.wathemer.app.glass.BubbleGlassPainter
import com.wathemer.app.glass.FrostDrawable
import com.wathemer.app.glass.GlassParams
import com.wathemer.app.glass.IosRecipe
import com.wathemer.app.glass.WallpaperRecord

/** Mutable and reused: the provider is asked for the outline on every invalidateOutline. */
internal class CardOutline(
    private var l: Int,
    private var t: Int,
    private var r: Int,
    private var b: Int,
    private var radius: Float,
) : ViewOutlineProvider() {
    /** True only when something moved; an unconditional invalidateOutline from a pre-draw path schedules the next frame forever. */
    fun set(l: Int, t: Int, r: Int, b: Int, radius: Float): Boolean {
        if (this.l == l && this.t == t && this.r == r && this.b == b && this.radius == radius) {
            return false
        }
        this.l = l; this.t = t; this.r = r; this.b = b; this.radius = radius
        return true
    }

    override fun getOutline(view: View, outline: Outline) {
        outline.setRoundRect(l, t, r, b, radius)
    }
}

internal class PaneRound(
    private val insetX: Float,
    private val insetY: Float,
    private val radius: Float,
) : ViewOutlineProvider() {
    private var builtW = -1
    private var builtH = -1
    private var top = insetY.toInt()

    /** True when the view's size, or the outline's [top] in the view's pixels, has moved since the outline was last rebuilt for it. */
    fun needsRebuild(w: Int, h: Int, top: Int = insetY.toInt()): Boolean {
        if (w == builtW && h == builtH && top == this.top) return false
        builtW = w
        builtH = h
        this.top = top
        return true
    }

    override fun getOutline(view: View, outline: Outline) {
        val l = insetX.toInt()
        val r = view.width - l
        val b = view.height - insetY.toInt()
        if (r <= l || b <= top) return
        outline.setRoundRect(l, top, r, b, radius)
    }
}

internal class InnerRound(private val radius: Float) : ViewOutlineProvider() {
    override fun getOutline(view: View, outline: Outline) {
        outline.setRoundRect(0, 0, view.width, view.height, radius)
    }
}

/** A plain Drawable on purpose: an InsetDrawable reports its inset as padding and the row walks away from itself. */
internal class SelectionPane(
    private val host: View,
    private val insetX: Float,
    private val insetY: Float,
    private val radius: Float,
    private val fill: Int,
    private val lift: Int,
    private val rim: Int,
    private val rimWidth: Float,
    private val sharp: () -> Bitmap?,
    private val placement: () -> Matrix?,
    /** The row's window record and iOS style's recipe for it; a null recipe keeps WaThemer's row. */
    private val record: () -> WallpaperRecord? = { null },
    private val ios: () -> IosRecipe? = { null },
) : Drawable() {
    private val box = RectF()
    private val path = Path()
    private val at = IntArray(2)
    private val m = Matrix()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bmpPaint = Paint(
        Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG,
    )

    /** The row's own recipe for the bubble program, built on the first draw that can use it; the painter writes into it. */
    private var optics: GlassParams? = null

    /** The fill over the lift as one straight colour: the program takes a straight tint and multiplies it itself. */
    private val compositeTint: Int = run {
        val af = (fill ushr 24 and 0xFF) / 255f
        val al = (lift ushr 24 and 0xFF) / 255f
        val a = af + al * (1f - af)
        if (a <= 0f) {
            0
        } else {
            val wf = af / a
            val wl = al * (1f - af) / a
            fun ch(shift: Int) =
                ((fill shr shift and 0xFF) * wf + (lift shr shift and 0xFF) * wl + 0.5f).toInt().coerceIn(0, 255)
            ((a * 255f + 0.5f).toInt().coerceIn(0, 255) shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        box.set(b)
        box.inset(insetX, insetY)
        if (box.width() <= 0f || box.height() <= 0f) return
        val r = minOf(radius, box.height() / 2f)
        // iOS style: Apple's glass with the selection colour over it, so the row still reads as chosen.
        val recipe = runCatching { ios() }.getOrNull()
        if (recipe != null && canvas.isHardwareAccelerated && drawIos(canvas, recipe, r)) return

        val bmp = runCatching { sharp() }.getOrNull()
        val place = if (bmp != null) placement() else null
        // The row as glass: the program draws the copy, the tint and the rim, so nothing below runs for it.
        if (ROW_OPTICS && bmp != null && place != null && canvas.isHardwareAccelerated &&
            drawOptics(canvas, bmp, place, r)
        ) {
            return
        }
        val save = canvas.save()
        path.reset()
        path.addRoundRect(box, r, r, Path.Direction.CW)
        canvas.clipPath(path)
        if (bmp != null && place != null) {
            host.getLocationOnScreen(at)
            m.set(place)
            m.postTranslate(-at[0].toFloat(), -at[1].toFloat())
            if (!FrostDrawable.drawCapped(canvas, bmp, m, box)) canvas.drawBitmap(bmp, m, bmpPaint)
        }
        paint.style = Paint.Style.FILL
        if (lift ushr 24 != 0) {
            paint.color = lift
            canvas.drawRoundRect(box, r, r, paint)
        }
        paint.color = fill
        canvas.drawRoundRect(box, r, r, paint)
        canvas.restoreToCount(save)

        if (rimWidth > 0f && rim ushr 24 != 0) {
            val h = rimWidth / 2f
            box.inset(h, h)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = rimWidth
            paint.color = rim
            canvas.drawRoundRect(box, r - h, r - h, paint)
        }
    }

    /** Guarded whole and falling through to the fills: this runs inside the row's draw pass. */
    private fun drawOptics(canvas: Canvas, bmp: Bitmap, place: Matrix, r: Float): Boolean {
        return try {
            val density = host.resources.displayMetrics.density
            val p = optics ?: GlassParams(density).apply {
                refractionEnabled = true
                bevelFraction = ROW_OPTICS_BEVEL_FRACTION
                depthRatio = DEPTH_RATIO
                maxDisplacePx = DISPLACE_DP * density
                fresnelStrength = 0.5f
                // No fringe over a copy, as the bubbles and pills have it.
                dispersion = 0f
            }.also { optics = it }
            p.cornerRadius = r
            host.getLocationOnScreen(at)
            // No stroke and no fills: the program's edge is the rim, and the copy carries its dim already.
            selectionPainter(density).paint(
                canvas, box, p, compositeTint, bmp, place,
                screenX = at[0] + box.left, screenY = at[1] + box.top,
                dim = 0f, rimColor = 0, rimWidth = 0f,
            )
            true
        } catch (t: Throwable) {
            if (!loggedOpticsThrow) {
                loggedOpticsThrow = true
                Log.w("WaThemer.Select", "row optics threw, fills kept", t)
            }
            false
        }
    }

    /** The row as iOS style's glass through the selection painter; guarded whole and falling through to the fills. */
    private fun drawIos(canvas: Canvas, recipe: IosRecipe, r: Float): Boolean {
        return try {
            val density = host.resources.displayMetrics.density
            val p = iosParams ?: GlassParams(density).also { iosParams = it }
            p.ios = recipe
            p.cornerRadius = r
            val rec = record()
            host.getLocationOnScreen(at)
            selectionPainter(density).paint(
                canvas, box, p, 0, rec?.bubble, rec?.bubblePlacement,
                screenX = at[0] + box.left, screenY = at[1] + box.top,
                dim = rec?.bubbleDim ?: 0f, rimColor = 0, rimWidth = 0f,
                rec = rec, iosTint = fill,
            )
            true
        } catch (t: Throwable) {
            if (!loggedOpticsThrow) {
                loggedOpticsThrow = true
                Log.w("WaThemer.Select", "row iOS glass threw, fills kept", t)
            }
            false
        }
    }

    /** The recipe the painter reads for this row; built on the first iOS draw. */
    private var iosParams: GlassParams? = null

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Drawable", ReplaceWith("PixelFormat.TRANSLUCENT"))
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        /** A row's band as a fraction of its smaller side, the pills' figure. */
        private const val ROW_OPTICS_BEVEL_FRACTION = 0.15f

        /** Process-wide latch: a fresh pane per selection would log per row. */
        private var loggedOpticsThrow = false

        /** Its own painter per density: this binds the selection copy, the pills the bubble copy, and a painter caches one. */
        private val painters = HashMap<Float, BubbleGlassPainter>()

        private fun selectionPainter(density: Float): BubbleGlassPainter =
            painters.getOrPut(density) { BubbleGlassPainter(density) }
    }
}

/** Scrolling repositions rows without re-recording, freezing the sampled wallpaper; the pre-draw listener detaches with its view, the attach watcher stays. */
internal class RowScrollWatch(private val host: View) :
    ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
    private val at = IntArray(2)
    private var lastX = Int.MIN_VALUE
    private var lastY = Int.MIN_VALUE
    private var observing = false

    fun arm() {
        host.addOnAttachStateChangeListener(this)
        if (host.isAttachedToWindow) attach()
    }

    private fun attach() {
        if (observing) return
        host.viewTreeObserver.addOnPreDrawListener(this)
        observing = true
    }

    override fun onViewAttachedToWindow(v: View) = attach()

    override fun onViewDetachedFromWindow(v: View) {
        if (!observing) return
        host.viewTreeObserver.removeOnPreDrawListener(this)
        observing = false
    }

    override fun onPreDraw(): Boolean {
        if (host.background !is SelectionPane) return true
        host.getLocationOnScreen(at)
        if (at[0] != lastX || at[1] != lastY) {
            lastX = at[0]
            lastY = at[1]
            host.invalidate()
        }
        return true
    }
}

/** A row whose children carry glass placed by screen position: on any move each child re-records; detaches with its view. */
internal class RowMoveWatch(private val host: ViewGroup) :
    ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
    private val at = IntArray(2)
    private var lastX = Int.MIN_VALUE
    private var lastY = Int.MIN_VALUE
    private var observing = false

    fun arm() {
        host.addOnAttachStateChangeListener(this)
        if (host.isAttachedToWindow) attach()
    }

    private fun attach() {
        if (observing) return
        host.viewTreeObserver.addOnPreDrawListener(this)
        observing = true
    }

    override fun onViewAttachedToWindow(v: View) = attach()

    override fun onViewDetachedFromWindow(v: View) {
        if (!observing) return
        host.viewTreeObserver.removeOnPreDrawListener(this)
        observing = false
    }

    override fun onPreDraw(): Boolean {
        if (!host.isShown || host.width <= 0) return true
        host.getLocationOnScreen(at)
        if (at[0] != lastX || at[1] != lastY) {
            lastX = at[0]
            lastY = at[1]
            for (i in 0 until host.childCount) host.getChildAt(i)?.invalidate()
        }
        return true
    }
}

/** A list whose rows carry glass placed by screen position: a scroll offsets rows without a redraw, so all re-record once the first moves. */
internal class ListRowsMoveWatch(private val list: ViewGroup) :
    ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
    private val at = IntArray(2)
    private var lastX = Int.MIN_VALUE
    private var lastY = Int.MIN_VALUE
    private var lastFirst = 0
    private var lastTop = Int.MIN_VALUE
    private var lastCount = -1
    private var observing = false

    fun arm() {
        list.addOnAttachStateChangeListener(this)
        if (list.isAttachedToWindow) attach()
    }

    private fun attach() {
        if (observing) return
        list.viewTreeObserver.addOnPreDrawListener(this)
        observing = true
    }

    override fun onViewAttachedToWindow(v: View) = attach()

    override fun onViewDetachedFromWindow(v: View) {
        if (!observing) return
        list.viewTreeObserver.removeOnPreDrawListener(this)
        observing = false
    }

    override fun onPreDraw(): Boolean {
        if (!list.isShown || list.width <= 0) return true
        list.getLocationOnScreen(at)
        val n = list.childCount
        val first = if (n > 0) list.getChildAt(0) else null
        // By hash, not a held reference, so a dropped row is never pinned.
        val id = System.identityHashCode(first)
        val top = first?.top ?: 0
        if (at[0] != lastX || at[1] != lastY || id != lastFirst || top != lastTop || n != lastCount) {
            lastX = at[0]
            lastY = at[1]
            lastFirst = id
            lastTop = top
            lastCount = n
            for (i in 0 until n) list.getChildAt(i)?.invalidate()
        }
        return true
    }
}

/** Detaches with its view: one listener per recycled row, left registered, accumulates for the window's life. */
internal class FrostMoveWatch(private val host: View) :
    ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
    private val at = IntArray(2)
    private var lastX = Int.MIN_VALUE
    private var lastY = Int.MIN_VALUE
    private var observing = false

    fun arm() {
        host.addOnAttachStateChangeListener(this)
        if (host.isAttachedToWindow) attach()
    }

    private fun attach() {
        if (observing) return
        host.viewTreeObserver.addOnPreDrawListener(this)
        observing = true
    }

    override fun onViewAttachedToWindow(v: View) = attach()

    override fun onViewDetachedFromWindow(v: View) {
        if (!observing) return
        host.viewTreeObserver.removeOnPreDrawListener(this)
        observing = false
    }

    override fun onPreDraw(): Boolean {
        // A frost inset into part of the view still samples by position.
        val bg = host.background
        val frosted = isFrost(bg) || (bg is LayerDrawable && frostLayer(bg))
        if (!frosted || !host.isShown || host.width <= 0) return true
        host.getLocationOnScreen(at)
        if (at[0] != lastX || at[1] != lastY) {
            lastX = at[0]
            lastY = at[1]
            host.invalidate()
        }
        return true
    }

    private fun isFrost(d: Drawable?): Boolean = d is FrostDrawable || (d is DrawableWrapper && d.drawable is FrostDrawable)

    /** A press ripple over a frost, as a call chip wears, samples by position all the same. */
    private fun frostLayer(bg: LayerDrawable): Boolean {
        for (i in 0 until bg.numberOfLayers) if (isFrost(bg.getDrawable(i))) return true
        return false
    }
}
