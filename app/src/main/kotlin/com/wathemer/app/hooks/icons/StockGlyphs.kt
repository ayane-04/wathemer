// A pack glyph that takes the place of one of WhatsApp's own drawables: same class family, same size, same colour when nothing tints it.
package com.wathemer.app.hooks.icons

import android.content.res.ColorStateList
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import com.wathemer.app.hooks.GlyphProbe
import com.wathemer.app.util.WeakKeyMap
import kotlin.math.roundToInt

/** For a vector the host asked for: the pack's glyph fitted into the box WhatsApp's own would have filled, or into the share of it a slot is given. */
internal class StockSizedGlyph private constructor(private var state: State, private val inner: Drawable) : Drawable(), Drawable.Callback {

    /** What a copy is made from; a new one stands in whenever mirroring or a tint is set, so a copy of this glyph matches it. */
    class State(
        val source: GlyphSource,
        val width: Int,
        val height: Int,
        ink: Int,
        val mirrors: Boolean,
        private val changing: Int,
        val tint: ColorStateList?,
        val blend: BlendMode?,
        /** How much of the bounds the glyph is fitted into, about their centre. */
        val share: Float,
    ) : ConstantState() {

        private val inkColour = ink

        /** What WhatsApp's own glyph showed when nothing tinted it; null when that was white, which the pack's glyph already is. */
        val defaultTint: ColorStateList? = if (ink != 0 && ink != WHITE) ColorStateList.valueOf(ink) else null

        fun make(): StockSizedGlyph {
            val glyph = source.newDrawable()
            val shown = tint ?: defaultTint
            if (shown != null) glyph.setTintList(shown)
            if (blend != null) glyph.setTintBlendMode(blend)
            if (glyph.isAutoMirrored != mirrors) glyph.isAutoMirrored = mirrors
            val made = StockSizedGlyph(this, glyph)
            made.changingConfigurations = changing
            return made
        }

        fun copy(mirrors: Boolean = this.mirrors, tint: ColorStateList? = this.tint, blend: BlendMode? = this.blend): State =
            State(source, width, height, inkColour, mirrors, changing, tint, blend, share)

        override fun newDrawable(): Drawable = make()

        override fun getChangingConfigurations(): Int = changing
    }

    init {
        inner.callback = this
    }

    override fun getIntrinsicWidth(): Int = state.width

    override fun getIntrinsicHeight(): Int = state.height

    override fun draw(canvas: Canvas) = inner.draw(canvas)

    override fun onBoundsChange(bounds: Rect) {
        val iw = inner.intrinsicWidth
        val ih = inner.intrinsicHeight
        if (iw <= 0 || ih <= 0 || bounds.isEmpty) {
            inner.bounds = bounds
            return
        }
        val s = state.share * minOf(bounds.width().toFloat() / iw, bounds.height().toFloat() / ih)
        val w = (iw * s).roundToInt()
        val h = (ih * s).roundToInt()
        val l = bounds.left + (bounds.width() - w) / 2
        val t = bounds.top + (bounds.height() - h) / 2
        inner.setBounds(l, t, l + w, t + h)
    }

    override fun setAlpha(alpha: Int) {
        inner.alpha = alpha
    }

    override fun getAlpha(): Int = inner.alpha

    override fun setColorFilter(colorFilter: ColorFilter?) {
        inner.colorFilter = colorFilter
    }

    override fun getColorFilter(): ColorFilter? = inner.colorFilter

    // Clearing a tint brings back the colour WhatsApp's own glyph had, as clearing one does for a vector that carries its own fill.
    override fun setTintList(tint: ColorStateList?) {
        inner.setTintList(tint ?: state.defaultTint)
        state = state.copy(tint = tint)
    }

    // The mode of a tint reaches here through the base class, which turns a PorterDuff mode into a blend mode.
    override fun setTintBlendMode(blendMode: BlendMode?) {
        inner.setTintBlendMode(blendMode)
        state = state.copy(blend = blendMode)
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    override fun isStateful(): Boolean = inner.isStateful

    override fun onStateChange(stateSet: IntArray): Boolean = inner.setState(stateSet)

    override fun onLevelChange(level: Int): Boolean = inner.setLevel(level)

    override fun isAutoMirrored(): Boolean = inner.isAutoMirrored

    override fun setAutoMirrored(mirrored: Boolean) {
        inner.isAutoMirrored = mirrored
        state = state.copy(mirrors = mirrored)
    }

    override fun onLayoutDirectionChanged(layoutDirection: Int): Boolean = inner.setLayoutDirection(layoutDirection)

    override fun setVisible(visible: Boolean, restart: Boolean): Boolean {
        inner.setVisible(visible, restart)
        return super.setVisible(visible, restart)
    }

    override fun getConstantState(): ConstantState = state

    override fun invalidateDrawable(who: Drawable) = invalidateSelf()

    override fun scheduleDrawable(who: Drawable, what: Runnable, time: Long) = scheduleSelf(what, time)

    override fun unscheduleDrawable(who: Drawable, what: Runnable) = unscheduleSelf(what)

    companion object {
        const val WHITE = -1

        fun of(source: GlyphSource, width: Int, height: Int, ink: Int, mirrors: Boolean, changing: Int, share: Float): StockSizedGlyph =
            State(source, width, height, ink, mirrors, changing, null, null, share).make()
    }
}

/** What a [RasterGlyph] is made of, kept beside its constant state so a copy made through that state can be made the same. */
internal class RasterSpec(
    val bitmap: Bitmap,
    val densityDpi: Int,
    val zoom: Float,
    val colour: Boolean,
    val mirrors: Boolean,
    val changing: Int,
) {
    var tint: ColorStateList? = null
    var blend: BlendMode? = null

    fun copy(): RasterSpec = RasterSpec(bitmap, densityDpi, zoom, colour, mirrors, changing).also {
        it.tint = tint
        it.blend = blend
    }
}

/** For a bitmap the host asked for: a bitmap drawable too, because code that casts the answer to BitmapDrawable must keep working. */
internal class RasterGlyph private constructor(private var spec: RasterSpec, res: Resources?) : BitmapDrawable(res, spec.bitmap) {

    init {
        // The bitmap carries a density tag, so at the density of the resources it is made for it reads as WhatsApp's own size; with none given it is set here.
        if (res == null) setTargetDensity(spec.densityDpi)
        isAutoMirrored = spec.mirrors
        changingConfigurations = spec.changing
        RasterStates.put(constantState, spec)
    }

    val colour: Boolean get() = spec.colour

    // The size choice grows the picture about the middle of its bounds, as it does every other pack glyph.
    override fun draw(canvas: Canvas) {
        val zoom = spec.zoom
        if (zoom == 1f) {
            super.draw(canvas)
            return
        }
        val b = bounds
        val saved = canvas.save()
        canvas.scale(zoom, zoom, b.exactCenterX(), b.exactCenterY())
        try {
            super.draw(canvas)
        } finally {
            canvas.restoreToCount(saved)
        }
    }

    // A copy made through the constant state is made again by RasterStates, so it refuses tints too.
    override fun setTintList(tint: ColorStateList?) {
        if (spec.colour) return
        super.setTintList(tint)
        spec.tint = tint
    }

    override fun setTintBlendMode(blendMode: BlendMode?) {
        if (spec.colour) return
        super.setTintBlendMode(blendMode)
        spec.blend = blendMode
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        if (!spec.colour) super.setColorFilter(colorFilter)
    }

    // The copy of the state this makes is registered under a copy of the spec.
    override fun mutate(): Drawable {
        val before = constantState
        super.mutate()
        val after = constantState
        if (after !== before) {
            spec = spec.copy()
            RasterStates.put(after, spec)
        }
        return this
    }

    companion object {
        fun of(bitmap: Bitmap, densityDpi: Int, zoom: Float, colour: Boolean, mirrors: Boolean, changing: Int, res: Resources?): RasterGlyph =
            RasterGlyph(RasterSpec(bitmap, densityDpi, zoom, colour, mirrors, changing), res)

        /** A glyph made from [spec] as it stands, with the tint it carries. */
        fun from(spec: RasterSpec, res: Resources?): RasterGlyph {
            val glyph = RasterGlyph(spec.copy(), res)
            spec.tint?.let { glyph.setTintList(it) }
            spec.blend?.let { glyph.setTintBlendMode(it) }
            return glyph
        }
    }
}

/** Pack glyphs drawn once into device-pixel bitmaps, by key and size; the cache is small, a screen asks for a few dozen. */
internal object RasterCache {

    private const val MAX_ENTRIES = 96
    private const val MAX_BYTES = 6 * 1024 * 1024
    private const val MAX_SIDE = 640

    private val cache = LinkedHashMap<String, Bitmap>(32, 0.75f, true)
    private var bytes = 0L

    /** The glyph fitted into the middle [share] of a bitmap for a [width] by [height] box, in [ink] when it is one colour; null when no icon is that size. */
    fun get(key: String, source: GlyphSource, width: Int, height: Int, densityDpi: Int, ink: Int, share: Float): Bitmap? {
        if (width <= 0 || height <= 0 || width > MAX_SIDE || height > MAX_SIDE) return null
        // A glyph drawn larger gets more pixels under a denser density tag, so the box it reads as is unchanged.
        val more = maxOf(1f, source.zoom)
        val bw = (width * more).roundToInt()
        val bh = (height * more).roundToInt()
        val id = "$key|$width|$height|$densityDpi|${(more * 100).roundToInt()}|$ink|${(share * 1000).roundToInt()}"
        synchronized(cache) { cache[id]?.let { return it } }
        val glyph = source.newPlain()
        if (!source.colour && ink != 0) glyph.setTint(ink)
        val iw = glyph.intrinsicWidth
        val ih = glyph.intrinsicHeight
        // The bitmap keeps the box's size so it still reads as the stock's; only the glyph in it takes the share.
        val fitW = bw * share
        val fitH = bh * share
        val s = if (iw > 0 && ih > 0) minOf(fitW / iw, fitH / ih) else 1f
        val w = if (iw > 0) (iw * s).roundToInt().coerceAtLeast(1) else fitW.roundToInt().coerceAtLeast(1)
        val h = if (ih > 0) (ih * s).roundToInt().coerceAtLeast(1) else fitH.roundToInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        bitmap.density = (densityDpi * more).roundToInt()
        val l = (bw - w) / 2
        val t = (bh - h) / 2
        glyph.setBounds(l, t, l + w, t + h)
        glyph.draw(Canvas(bitmap))
        synchronized(cache) {
            cache.put(id, bitmap)?.let { bytes -= it.byteCount }
            bytes += bitmap.byteCount
            // Oldest first; a drawable that still holds an evicted bitmap keeps it alive.
            while ((cache.size > MAX_ENTRIES || bytes > MAX_BYTES) && cache.size > 1) {
                val eldest = cache.entries.iterator()
                bytes -= eldest.next().value.byteCount
                eldest.remove()
            }
        }
        return bitmap
    }
}

/** The colour WhatsApp's own drawable shows when nothing tints it, found once for each thing that can change it. */
internal object StockInk {

    // A bitmap's state is shared by every copy of it, so the state is the key.
    private val byState = WeakKeyMap<Int>()

    // A vector's state is copied for each load, so the key is the resource, the theme (equal styles, equal themes) and the day or night look.
    private val byTheme = WeakKeyMap<HashMap<Long, Int>>()
    private val noTheme = Any()

    /** 0 when the drawable shows nothing or cannot be drawn. */
    fun of(stock: Drawable, id: Int, theme: Resources.Theme?, night: Boolean): Int = if (stock is BitmapDrawable) ofBitmap(stock) else ofVector(stock, id, theme, night)

    private fun ofBitmap(stock: BitmapDrawable): Int {
        val cs = stock.constantState
        if (cs != null) byState.get(cs)?.let { return it }
        // A copy of its own is drawn: the paint inside a bitmap's state is shared, and this may run off the main thread.
        val probed = probe(cs?.newDrawable()?.mutate() ?: stock)
        if (cs != null) byState.put(cs, probed)
        return probed
    }

    private fun ofVector(stock: Drawable, id: Int, theme: Resources.Theme?, night: Boolean): Int {
        val key = (id.toLong() shl 1) or (if (night) 1L else 0L)
        val seen = byTheme.getOrPut(theme ?: noTheme) { HashMap() }
        synchronized(seen) { seen[key]?.let { return it } }
        val probed = probe(stock)
        synchronized(seen) { seen[key] = probed }
        return probed
    }

    private fun probe(d: Drawable): Int = runCatching { GlyphProbe.ink(d) }.getOrNull() ?: 0
}

/** Whether [d] is a pack glyph in its own colours, which a white tint would flatten to a silhouette. */
internal fun keepsOwnColours(d: Drawable?): Boolean = when (d) {
    is ColourGlyph -> true
    is StockSizedGlyph -> (d.constantState as? StockSizedGlyph.State)?.source?.colour == true
    is RasterGlyph -> d.colour
    else -> false
}

/** Whether [d] is what the coverage hook put in place of one of WhatsApp's own drawables. */
internal fun isCoverageGlyph(d: Drawable?): Boolean = d is StockSizedGlyph || d is RasterGlyph
