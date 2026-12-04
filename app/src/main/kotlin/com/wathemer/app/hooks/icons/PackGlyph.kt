// The drawables an icon pack draws with: a template takes the host's tint like any glyph, a colour glyph keeps its own colours whatever is done to it.
package com.wathemer.app.hooks.icons

import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.BlendModeColorFilter
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.View
import androidx.core.graphics.PathParser
import com.wathemer.app.util.IconBalance
import com.wathemer.app.util.IconSvg
import kotlin.math.max
import kotlin.math.roundToInt

/** One shape of a vector glyph; the path is read once and never changed, so every copy shares it. */
internal class GlyphShape(
    val path: Path,
    val fill: Int,
    val stroke: Int,
    val strokeWidth: Float,
    val cap: Paint.Cap,
    val join: Paint.Join,
    val matrix: Matrix?,
)

/** What a glyph draws, shared by every copy and never changed after it is built. */
internal sealed class GlyphArt {
    abstract val aspectWidth: Float
    abstract val aspectHeight: Float

    /** Shapes on a [width] by [height] viewport. */
    class Paths(val width: Float, val height: Float, val shapes: Array<GlyphShape>) : GlyphArt() {
        override val aspectWidth get() = width
        override val aspectHeight get() = height
    }

    /** A picture; with [mask] only its alpha counts and the paint's colour fills it. */
    class Pixels(val bitmap: Bitmap, val mask: Boolean) : GlyphArt() {
        override val aspectWidth get() = bitmap.width.toFloat()
        override val aspectHeight get() = bitmap.height.toFloat()
    }
}

/** A pack glyph at icon size on its longer side, drawn [zoom] times that about the middle of its bounds. */
internal abstract class PackGlyph(
    protected val art: GlyphArt,
    private val density: Float,
    private var mirrors: Boolean,
    private val zoom: Float,
) : Drawable() {

    private var alphaValue = 255
    private var paint: Paint? = null
    private var shared: Shared? = null

    // The bounds grown by the zoom about their centre: where the art is drawn, while the bounds stay the host's.
    private val target = RectF()

    /** The filter this copy draws through, or null for the glyph's own colours. */
    protected abstract fun filter(): ColorFilter?

    private fun scale(): Float = LONG_SIDE_DP * density / max(art.aspectWidth, art.aspectHeight)

    override fun onBoundsChange(bounds: Rect) {
        val halfW = bounds.width() * zoom / 2f
        val halfH = bounds.height() * zoom / 2f
        target.set(bounds.exactCenterX() - halfW, bounds.exactCenterY() - halfH, bounds.exactCenterX() + halfW, bounds.exactCenterY() + halfH)
    }

    override fun getIntrinsicWidth(): Int = (art.aspectWidth * scale()).roundToInt().coerceAtLeast(1)

    override fun getIntrinsicHeight(): Int = (art.aspectHeight * scale()).roundToInt().coerceAtLeast(1)

    override fun setAlpha(alpha: Int) {
        if (alpha == alphaValue) return
        alphaValue = alpha
        invalidateSelf()
    }

    override fun getAlpha(): Int = alphaValue

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    override fun isAutoMirrored(): Boolean = mirrors

    override fun setAutoMirrored(mirrored: Boolean) {
        if (mirrors == mirrored) return
        mirrors = mirrored
        shared = null
        invalidateSelf()
    }

    override fun onLayoutDirectionChanged(layoutDirection: Int): Boolean = mirrors

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        val flip = mirrors && getLayoutDirection() == View.LAYOUT_DIRECTION_RTL
        val saved = canvas.save()
        try {
            if (flip) canvas.scale(-1f, 1f, b.exactCenterX(), b.exactCenterY())
            when (val a = art) {
                is GlyphArt.Paths -> drawPaths(canvas, a, paintOf(), target.left, target.top, target.width() / a.width, target.height() / a.height)
                is GlyphArt.Pixels -> drawPixels(canvas, a.bitmap, a.mask)
            }
        } finally {
            canvas.restoreToCount(saved)
        }
    }

    private fun paintOf(): Paint = paint ?: Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG).also { paint = it }

    private fun drawPixels(canvas: Canvas, bitmap: Bitmap, mask: Boolean) {
        val p = paintOf()
        p.colorFilter = filter()
        // A mask is filled with white at the copy's alpha, which the tint then recolours; a picture only takes the alpha.
        if (mask) p.color = (alphaValue shl 24) or 0xFFFFFF else p.alpha = alphaValue
        canvas.drawBitmap(bitmap, null, target, p)
    }

    private fun drawPaths(canvas: Canvas, a: GlyphArt.Paths, p: Paint, left: Float, top: Float, sx: Float, sy: Float) {
        canvas.translate(left, top)
        canvas.scale(sx, sy)
        val f = filter()
        for (s in a.shapes) {
            val own = s.matrix
            val inner = if (own != null) canvas.save() else 0
            if (own != null) canvas.concat(own)
            if (s.fill != 0) {
                p.style = Paint.Style.FILL
                p.colorFilter = f
                p.color = faded(s.fill)
                canvas.drawPath(s.path, p)
            }
            if (s.stroke != 0) {
                p.style = Paint.Style.STROKE
                p.strokeWidth = s.strokeWidth
                p.strokeCap = s.cap
                p.strokeJoin = s.join
                p.colorFilter = f
                p.color = faded(s.stroke)
                canvas.drawPath(s.path, p)
            }
            if (own != null) canvas.restoreToCount(inner)
        }
    }

    /** [argb] with this copy's alpha folded in. */
    private fun faded(argb: Int): Int {
        val a = ((argb ushr 24) * alphaValue + 127) / 255
        return (a shl 24) or (argb and 0xFFFFFF)
    }

    /** A copy shares the art and nothing else, so each view's bounds, alpha and tint stay its own. */
    private class Shared(val art: GlyphArt, val density: Float, val mirrors: Boolean, val colour: Boolean, val zoom: Float) : Drawable.ConstantState() {
        override fun newDrawable(): Drawable = create(art, density, mirrors, colour, zoom)

        override fun getChangingConfigurations(): Int = 0
    }

    override fun getConstantState(): Drawable.ConstantState =
        shared ?: Shared(art, density, mirrors, this is ColourGlyph, zoom).also { shared = it }

    companion object {
        /** The longer side of every pack glyph, whatever the file's own size. */
        const val LONG_SIDE_DP = 24f

        fun create(art: GlyphArt, density: Float, mirrors: Boolean, colour: Boolean, zoom: Float): PackGlyph =
            if (colour) ColourGlyph(art, density, mirrors, zoom) else TemplateGlyph(art, density, mirrors, zoom)
    }
}

/** A glyph that keeps its own colours. It inherits the base class's empty tint methods and ignores every colour filter, so no tint anywhere can reach it. */
internal class ColourGlyph(art: GlyphArt, density: Float, mirrors: Boolean, zoom: Float) : PackGlyph(art, density, mirrors, zoom) {

    override fun filter(): ColorFilter? = null

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit
}

/** A one-colour glyph: its alpha is the shape, and the host's tint fills it the way it fills any vector. */
internal class TemplateGlyph(art: GlyphArt, density: Float, mirrors: Boolean, zoom: Float) : PackGlyph(art, density, mirrors, zoom) {

    private var tint: ColorStateList? = null
    private var mode: PorterDuff.Mode = PorterDuff.Mode.SRC_IN
    private var blend: BlendMode? = null
    private var explicit: ColorFilter? = null
    private var made: ColorFilter? = null
    private var madeColour = 0

    override fun filter(): ColorFilter? = explicit ?: made

    override fun setColorFilter(colorFilter: ColorFilter?) {
        explicit = colorFilter
        invalidateSelf()
    }

    override fun setTintList(tint: ColorStateList?) {
        this.tint = tint
        refresh()
        invalidateSelf()
    }

    override fun setTintMode(tintMode: PorterDuff.Mode?) {
        mode = tintMode ?: PorterDuff.Mode.SRC_IN
        blend = null
        made = null
        refresh()
        invalidateSelf()
    }

    override fun setTintBlendMode(blendMode: BlendMode?) {
        blend = blendMode
        made = null
        refresh()
        invalidateSelf()
    }

    override fun isStateful(): Boolean = tint?.isStateful == true

    override fun onStateChange(stateSet: IntArray): Boolean {
        val before = made
        refresh(stateSet)
        return before !== made
    }

    /** Rebuilds the tint's filter for [stateSet], only when its colour or mode changed. */
    private fun refresh(stateSet: IntArray = state) {
        val t = tint
        if (t == null) {
            made = null
            return
        }
        val colour = t.getColorForState(stateSet, t.defaultColor)
        if (made != null && madeColour == colour) return
        madeColour = colour
        val b = blend
        made = if (b != null) BlendModeColorFilter(colour, b) else PorterDuffColorFilter(colour, mode)
    }
}

/** Turns a parsed SVG into shapes the drawable draws; null when any path cannot be read, so half a picture is never drawn. */
internal fun IconSvg.Doc.toArt(): GlyphArt.Paths? {
    val out = ArrayList<GlyphShape>(shapes.size)
    for (s in shapes) {
        val path = runCatching { PathParser.createPathFromPathData(s.d) }.getOrNull() ?: return null
        path.fillType = if (s.evenOdd) Path.FillType.EVEN_ODD else Path.FillType.WINDING
        val m = s.matrix?.let { v ->
            Matrix().apply { setValues(floatArrayOf(v[0], v[2], v[4], v[1], v[3], v[5], 0f, 0f, 1f)) }
        }
        val cap = when (s.cap) {
            IconSvg.CAP_ROUND -> Paint.Cap.ROUND
            IconSvg.CAP_SQUARE -> Paint.Cap.SQUARE
            else -> Paint.Cap.BUTT
        }
        val join = when (s.join) {
            IconSvg.JOIN_ROUND -> Paint.Join.ROUND
            IconSvg.JOIN_BEVEL -> Paint.Join.BEVEL
            else -> Paint.Join.MITER
        }
        out += GlyphShape(path, s.fill, s.stroke, s.strokeWidth, cap, join, m)
    }
    return GlyphArt.Paths(width, height, out.toTypedArray())
}

/** How far this art can be zoomed about its centre before its ink meets an edge of its box; no limit when that cannot be told. */
internal fun GlyphArt.inkFit(): Float = when (this) {
    is GlyphArt.Paths -> pathsFit(this)
    is GlyphArt.Pixels -> pixelsFit(this)
}

private fun pathsFit(a: GlyphArt.Paths): Float {
    val r = RectF()
    val all = RectF()
    var any = false
    for (s in a.shapes) {
        if (s.fill == 0 && s.stroke == 0) continue
        s.path.computeBounds(r, true)
        s.matrix?.mapRect(r)
        if (s.stroke != 0) {
            val half = s.matrix?.mapRadius(s.strokeWidth / 2f) ?: (s.strokeWidth / 2f)
            r.inset(-half, -half)
        }
        if (any) all.union(r) else all.set(r)
        any = true
    }
    return if (any) IconBalance.inkFit(all.left, all.top, all.right, all.bottom, a.width, a.height) else Float.MAX_VALUE
}

private fun pixelsFit(a: GlyphArt.Pixels): Float {
    val w = a.bitmap.width
    val h = a.bitmap.height
    if (w <= 0 || h <= 0) return Float.MAX_VALUE
    val px = IntArray(w * h)
    a.bitmap.getPixels(px, 0, w, 0, 0, w, h)
    var x0 = w
    var y0 = h
    var x1 = 0
    var y1 = 0
    for (y in 0 until h) {
        for (x in 0 until w) {
            if ((px[y * w + x] ushr 24) < INK_ALPHA) continue
            if (x < x0) x0 = x
            if (x + 1 > x1) x1 = x + 1
            if (y < y0) y0 = y
            if (y + 1 > y1) y1 = y + 1
        }
    }
    return IconBalance.inkFit(x0.toFloat(), y0.toFloat(), x1.toFloat(), y1.toFloat(), w.toFloat(), h.toFloat())
}

/** A pixel is ink from a quarter covered, so a glow's faint edge does not hold a glyph back. */
private const val INK_ALPHA = 64
