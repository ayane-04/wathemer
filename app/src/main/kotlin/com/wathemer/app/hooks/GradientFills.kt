// Fills the hooks draw as a gradient: one drawable no tint can flatten, and the ways a fill stays on a view WhatsApp repaints.
package com.wathemer.app.hooks

import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import com.wathemer.app.hooks.glass.canStack
import com.wathemer.app.hooks.glass.tagKey
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.util.FillGradient
import de.robv.android.xposed.XposedBridge
import java.lang.ref.WeakReference

/** A fill drawn as a linear gradient; it ignores tints and colour filters, since a tint flattens a gradient to one colour. */
class GradientFill private constructor(
    val gradient: FillGradient,
    private val shape: Int,
    private val radius: Float,
    private val radii: FloatArray?,
    private val pad: Rect?,
) : Drawable() {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)

    private val rect = RectF()

    private val path = Path()

    /** The box the gradient spans, in this drawable's own coordinates; null spans the bounds. */
    private var box: RectF? = null

    private val ends = intArrayOf(gradient.from, gradient.to)

    override fun onBoundsChange(bounds: Rect) {
        rect.set(bounds)
        if (radii != null) {
            path.reset()
            path.addRoundRect(rect, radii, Path.Direction.CW)
        }
        build()
    }

    /** Spans the gradient over a box of its own instead of the bounds, so two views can show one gradient between them. */
    fun setBox(l: Float, t: Float, r: Float, b: Float) {
        val cur = box
        if (cur != null && cur.left == l && cur.top == t && cur.right == r && cur.bottom == b) return
        box = RectF(l, t, r, b)
        build()
        invalidateSelf()
    }

    fun clearBox() {
        if (box == null) return
        box = null
        build()
        invalidateSelf()
    }

    /** The colours at the two ends of the stretch of the gradient the bounds show; a shared box shows only part of it. */
    fun shownEnds(): IntArray = ends

    /** Built when the bounds or the box change, never in draw: every new shader is a new native object. */
    private fun build() {
        val area = box ?: rect
        if (rect.isEmpty || area.width() <= 0f || area.height() <= 0f) {
            paint.shader = null
            return
        }
        val a = FillGradient.axis(gradient.dir, area.width(), area.height())
        val x0 = area.left + a[0]
        val y0 = area.top + a[1]
        val x1 = area.left + a[2]
        val y1 = area.top + a[3]
        paint.shader = LinearGradient(x0, y0, x1, y1, gradient.from, gradient.to, Shader.TileMode.CLAMP)
        // The colour changes along the axis only, so the bounds show their extremes at two of their corners.
        val dx = x1 - x0
        val dy = y1 - y0
        val len2 = dx * dx + dy * dy
        fun at(x: Float, y: Float) = (((x - x0) * dx + (y - y0) * dy) / len2).coerceIn(0f, 1f)
        val t1 = at(rect.left, rect.top)
        val t2 = at(rect.right, rect.top)
        val t3 = at(rect.left, rect.bottom)
        val t4 = at(rect.right, rect.bottom)
        ends[0] = GradientFills.mix(gradient.from, gradient.to, minOf(minOf(t1, t2), minOf(t3, t4)))
        ends[1] = GradientFills.mix(gradient.from, gradient.to, maxOf(maxOf(t1, t2), maxOf(t3, t4)))
    }

    override fun draw(canvas: Canvas) {
        if (paint.shader == null) return
        when {
            shape == OVAL -> canvas.drawOval(rect, paint)
            radii != null -> canvas.drawPath(path, paint)
            shape == ROUND -> {
                val r = minOf(radius, rect.width() / 2f, rect.height() / 2f)
                canvas.drawRoundRect(rect, r, r, paint)
            }
            else -> canvas.drawRect(rect, paint)
        }
    }

    override fun setAlpha(alpha: Int) {
        if (paint.alpha == alpha) return
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun getAlpha(): Int = paint.alpha

    /** A no-op, as the base class's tint setters are: nothing outside can recolour this fill. */
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int =
        if (shape == RECT && paint.alpha == 255 && Color.alpha(gradient.from) == 255 && Color.alpha(gradient.to) == 255) {
            PixelFormat.OPAQUE
        } else {
            PixelFormat.TRANSLUCENT
        }

    override fun getOutline(outline: Outline) {
        val b = bounds
        when {
            shape == OVAL -> outline.setOval(b)
            radii != null -> outline.setPath(path)
            shape == ROUND -> outline.setRoundRect(b, minOf(radius, b.width() / 2f, b.height() / 2f))
            else -> outline.setRect(b)
        }
        // As a ColorDrawable answers: the fainter stop's alpha, so a see-through fill casts a fainter shadow.
        outline.alpha = minOf(Color.alpha(gradient.from), Color.alpha(gradient.to)) / 255f * paint.alpha / 255f
    }

    /** The padding of the drawable this one replaced, so a view that takes its padding from its background keeps it. */
    override fun getPadding(padding: Rect): Boolean {
        val p = pad ?: return super.getPadding(padding)
        padding.set(p)
        return true
    }

    override fun getConstantState(): ConstantState = State(gradient, shape, radius, radii, pad, changingConfigurations)

    /** A container that copies its children copies this one too, so a ripple around the fill keeps it. */
    private class State(
        val gradient: FillGradient,
        val shape: Int,
        val radius: Float,
        val radii: FloatArray?,
        val pad: Rect?,
        val changing: Int,
    ) : ConstantState() {
        override fun newDrawable(): Drawable =
            GradientFill(gradient, shape, radius, radii, pad).also { it.changingConfigurations = changing }

        override fun getChangingConfigurations(): Int = changing
    }

    companion object {
        private const val RECT = 0
        private const val ROUND = 1
        private const val OVAL = 2

        fun rect(g: FillGradient): GradientFill = GradientFill(g, RECT, 0f, null, null)

        /** Corners of [radius], held to half the shorter side as a GradientDrawable holds them; Float.MAX_VALUE is a capsule. */
        fun round(g: FillGradient, radius: Float): GradientFill = GradientFill(g, ROUND, radius, null, null)

        /** Eight corner radii in GradientDrawable's order. */
        fun radii(g: FillGradient, radii: FloatArray): GradientFill =
            if (radii.size >= 8) GradientFill(g, ROUND, 0f, radii.copyOf(8), null) else rect(g)

        /** The shape, corners, padding and changing configurations of [stock]; null when it is no rectangle or oval shape. */
        fun like(g: FillGradient, stock: Drawable?): GradientFill? {
            val gd = stock as? GradientDrawable ?: return null
            val pad = Rect().takeIf { gd.getPadding(it) }
            val fill = when (gd.shape) {
                GradientDrawable.OVAL -> GradientFill(g, OVAL, 0f, null, pad)
                GradientDrawable.RECTANGLE -> {
                    val corners = runCatching { gd.cornerRadii }.getOrNull()
                    val r = gd.cornerRadius
                    when {
                        corners != null && corners.size >= 8 -> GradientFill(g, ROUND, 0f, corners.copyOf(8), pad)
                        r > 0f -> GradientFill(g, ROUND, r, null, pad)
                        else -> GradientFill(g, RECT, 0f, null, pad)
                    }
                }
                else -> return null
            }
            fill.changingConfigurations = gd.changingConfigurations
            return fill
        }
    }
}

/** A view of ours behind [target] in its parent, drawing the fill the target's own was cleared for; it takes the target's box, transforms and shadow every frame. */
class FillPane private constructor(
    private val target: View,
    private val ledger: String,
    private val clear: (View) -> Boolean,
    private val restore: (View) -> Unit,
) : ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {

    private val pane = View(target.context).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }

    private var vto: ViewTreeObserver? = null

    private var placing = false

    /** Set once [clear] refuses or the parent cannot stack: the target keeps its own fill and shadow from then on. */
    private var gone = false

    /** The target's own fill is cleared only while the pane stands behind it, so no frame shows the bare glyph. */
    private var cleared = false

    private var ownOutline: ViewOutlineProvider? = null

    /** The target's own outline at zero alpha: the pane casts the shadow, and none darkens the pane through the cleared fill. */
    private val quiet = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            (ownOutline ?: ViewOutlineProvider.BACKGROUND).getOutline(view, outline)
            outline.alpha = 0f
        }
    }

    override fun onPreDraw(): Boolean {
        runCatching { sync() }.onFailure { HookLog.fail(ledger, it) }
        return true
    }

    /** Writes only what moved, so a still button costs a few compares a frame and no invalidate. */
    private fun sync() {
        if (gone) return
        val parent = target.parent as? ViewGroup ?: return
        if (pane.parent !== parent) {
            if (cleared) release()
            place()
            return
        }
        if (!clear(target)) {
            giveUp()
            return
        }
        cleared = true
        if (target.outlineProvider !== quiet) {
            ownOutline = target.outlineProvider
            target.outlineProvider = quiet
        }
        val w = target.width
        val h = target.height
        val lp = pane.layoutParams
        if (lp.width != w || lp.height != h) {
            lp.width = w
            lp.height = h
            pane.layoutParams = lp
        }
        // From the pane's own laid-out place, so its parent's gravity, padding and layout direction cannot shift it.
        val tx = target.left + target.translationX - pane.left
        if (pane.translationX != tx) pane.translationX = tx
        val ty = target.top + target.translationY - pane.top
        if (pane.translationY != ty) pane.translationY = ty
        if (pane.scaleX != target.scaleX) pane.scaleX = target.scaleX
        if (pane.scaleY != target.scaleY) pane.scaleY = target.scaleY
        if (pane.pivotX != target.pivotX) pane.pivotX = target.pivotX
        if (pane.pivotY != target.pivotY) pane.pivotY = target.pivotY
        if (pane.rotation != target.rotation) pane.rotation = target.rotation
        if (pane.alpha != target.alpha) pane.alpha = target.alpha
        // The same elevation as the target, which comes after it and so still draws on top.
        if (pane.elevation != target.elevation) pane.elevation = target.elevation
        if (pane.translationZ != target.translationZ) pane.translationZ = target.translationZ
        val vis = if (target.isShown && w > 0 && h > 0) View.VISIBLE else View.INVISIBLE
        if (pane.visibility != vis) pane.visibility = vis
    }

    /** Joins the target's parent just before it, posted: an insert during the parent's attach loop would shift that loop. */
    private fun place() {
        if (placing) return
        placing = true
        target.post {
            placing = false
            runCatching {
                val parent = target.parent as? ViewGroup ?: return@runCatching
                if (gone || pane.parent === parent) return@runCatching
                if (!canStack(parent)) {
                    giveUp()
                    return@runCatching
                }
                (pane.parent as? ViewGroup)?.removeView(pane)
                parent.addView(pane, parent.indexOfChild(target).coerceAtLeast(0), ViewGroup.LayoutParams(target.width, target.height))
                HookLog.hit(ledger, "pane placed")
            }.onFailure { HookLog.fail(ledger, it) }
        }
    }

    /** The target's own fill and shadow back, while the pane is away from it or gone. */
    private fun release() {
        cleared = false
        if (target.outlineProvider === quiet) target.outlineProvider = ownOutline
        runCatching { restore(target) }.onFailure { HookLog.fail(ledger, it) }
    }

    private fun giveUp() {
        gone = true
        pane.visibility = View.GONE
        release()
        XposedBridge.log("[WaThemer.Fills] $ledger: no pane behind the button; it keeps its own fill")
    }

    override fun onViewAttachedToWindow(view: View) {
        if (vto != null) return
        vto = view.viewTreeObserver.also { it.addOnPreDrawListener(this) }
    }

    override fun onViewDetachedFromWindow(view: View) {
        // Hidden until the target comes back, or it would show a fill for a button that is gone.
        if (!gone) pane.visibility = View.INVISIBLE
        val o = vto ?: return
        vto = null
        // The observer taken at attach: a detached view hands back a different one.
        if (o.isAlive) o.removeOnPreDrawListener(this)
    }

    companion object {
        private val paneTag = tagKey("wathemer-fill-pane")

        /** Puts [fill] on a pane behind [target]; with the pane in place [clear] runs every frame and false gives up for good, and [restore] gives the target its fill back. */
        fun attach(target: View, fill: GradientFill, ledger: String, clear: (View) -> Boolean, restore: (View) -> Unit) {
            val parent = target.parent as? ViewGroup ?: return
            if (!canStack(parent)) return
            val p = target.getTag(paneTag) as? FillPane ?: FillPane(target, ledger, clear, restore).also {
                target.setTag(paneTag, it)
                target.addOnAttachStateChangeListener(it)
                if (target.isAttachedToWindow) it.onViewAttachedToWindow(target)
            }
            if (p.gone) return
            if ((p.pane.background as? GradientFill)?.gradient != fill.gradient) p.pane.background = fill
        }
    }
}

/** Reading a fill's gradient on the hook side, and keeping a fill on a view that WhatsApp repaints. */
object GradientFills {

    /** The gradient stored for [key], or null when it is solid; under Liquid Glass every fill but a bubble reads solid. */
    fun read(p: SharedPreferences, key: String): FillGradient? = runCatching {
        FillGradient.read(key, p.getBoolean(Prefs.KEY_GLASS_ENABLED, false)) { p.getInt(it, 0) }
    }.getOrNull()

    /** [a] to [b] at [t], channel by channel, as the gradient itself blends. */
    fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(shift: Int): Int {
            val x = (a ushr shift) and 0xFF
            val y = (b ushr shift) and 0xFF
            return Math.round(x + (y - x) * t).coerceIn(0, 255) shl shift
        }
        return ch(24) or ch(16) or ch(8) or ch(0)
    }

    /** The lowest contrast [ink] has along the gradient, sampled: a blend of two colours can read worse than either stop. */
    fun worstContrast(ink: Int, g: FillGradient): Float {
        var worst = Float.MAX_VALUE
        for (i in 0..4) worst = minOf(worst, ColorMap.contrastRatio(ink, mix(g.from, g.to, i / 4f)))
        return worst
    }

    /** A shader across a [w] by [h] box at the origin, for a paint of WhatsApp's own. */
    fun shader(g: FillGradient, w: Float, h: Float): Shader {
        val a = FillGradient.axis(g.dir, w, h)
        return LinearGradient(a[0], a[1], a[2], a[3], g.from, g.to, Shader.TileMode.CLAMP)
    }

    // ── Holding a fill on a view ──

    private val holdTag = tagKey("wathemer-fill-hold")

    /** Keeps one view's background, a fill or clear, checked before every frame while it is attached. */
    private class Hold(private val v: View) : ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
        var fill: Drawable? = null

        var ledger = ""

        /** False until [hold] or [clear] says what to keep, so a fresh hold never clears a view it is about to fill. */
        var ready = false

        /** A shape set on the view later gives the fill its corners, instead of being covered by it. */
        var follow = false

        private var vto: ViewTreeObserver? = null

        /** One comparison a frame: WhatsApp's repaints come without a layout, which a layout listener never sees. */
        override fun onPreDraw(): Boolean {
            runCatching { apply() }.onFailure { HookLog.fail(ledger, it) }
            return true
        }

        fun apply() {
            if (!ready) return
            val f = fill
            if (f != null) {
                if (v.background === f) return
                val bg = v.background
                val shaped = if (follow && f is GradientFill && bg is GradientDrawable) GradientFill.like(f.gradient, bg) else null
                if (shaped != null) fill = shaped
                v.background = shaped ?: f
            } else {
                val bg = v.background
                // setBackgroundColor recolours a ColorDrawable in place, so a clear one is told by its colour.
                if (bg is ColorDrawable && bg.color == Color.TRANSPARENT) return
                v.setBackgroundColor(Color.TRANSPARENT)
            }
            HookLog.hit(ledger)
        }

        override fun onViewAttachedToWindow(view: View) {
            if (vto != null) return
            vto = view.viewTreeObserver.also { it.addOnPreDrawListener(this) }
            apply()
        }

        override fun onViewDetachedFromWindow(view: View) {
            val o = vto ?: return
            vto = null
            // The observer taken at attach: a detached view hands back a different one.
            if (o.isAlive) o.removeOnPreDrawListener(this)
        }
    }

    private fun holdOf(v: View): Hold = v.getTag(holdTag) as? Hold ?: Hold(v).also {
        v.setTag(holdTag, it)
        v.addOnAttachStateChangeListener(it)
        if (v.isAttachedToWindow) it.onViewAttachedToWindow(v)
    }

    /** Holds a fill of [g] on [v], made once by [make]; a view that already holds one of the same gradient keeps it. With [follow] it takes the corners of a shape set later. */
    fun hold(v: View, g: FillGradient, ledger: String, follow: Boolean = false, make: () -> GradientFill) {
        val h = holdOf(v)
        val cur = h.fill as? GradientFill
        h.fill = if (cur != null && cur.gradient == g) cur else make()
        h.ledger = ledger
        h.follow = follow
        h.ready = true
        h.apply()
    }

    /** Holds [v] clear, a transparent ColorDrawable and never null, for a layer under a gradient another view draws. */
    fun clear(v: View, ledger: String) {
        val h = holdOf(v)
        h.fill = null
        h.ledger = ledger
        h.follow = false
        h.ready = true
        // A tint of WhatsApp's goes too: under some tint modes a clear ColorDrawable paints the tint.
        if (v.backgroundTintList != null) v.backgroundTintList = null
        h.apply()
    }

    fun heldFill(v: View): GradientFill? = (v.getTag(holdTag) as? Hold)?.fill as? GradientFill

    // ── The status strip and the home header: one gradient between them ──

    /** Per window, on the root view: the strip that shows the header's gradient, the header's host and where the header ends. */
    private class Band {
        var strip: WeakReference<View>? = null
        var host: WeakReference<View>? = null
        var bottom = 0
    }

    private val bandTag = tagKey("wathemer-fill-band")

    private val at = IntArray(2)

    private fun bandOf(root: View): Band = root.getTag(bandTag) as? Band ?: Band().also { root.setTag(bandTag, it) }

    /** [strip] shows the header's gradient in [root]'s window; null when the strip there shows anything else. */
    fun stripCarries(root: View, strip: View?) {
        val b = root.getTag(bandTag) as? Band ?: if (strip == null) return else bandOf(root)
        b.strip = strip?.let { WeakReference(it) }
        // A header already laid out takes the change now, since a strip painted on resume brings no layout with it.
        val host = b.host?.get()
        if (host != null) runBand(host) else if (strip != null && b.bottom > 0) fitStrip(strip, b.bottom)
    }

    /** From the header's layouts: with a strip carrying its gradient, the two share one box from the window's top to the header's bottom. */
    fun runBand(host: View) {
        val fill = heldFill(host) ?: return
        val root = host.rootView
        // Not laid out yet: the next layout runs this again.
        if (host.height <= 0 || root.width <= 0) return
        val b = bandOf(root)
        if (b.host?.get() !== host) b.host = WeakReference(host)
        val strip = b.strip?.get()
        if (strip == null || !strip.isShown) {
            fill.clearBox()
            return
        }
        host.getLocationInWindow(at)
        fill.setBox(-at[0].toFloat(), -at[1].toFloat(), (root.width - at[0]).toFloat(), host.height.toFloat())
        b.bottom = at[1] + host.height
        fitStrip(strip, b.bottom)
    }

    private fun fitStrip(strip: View, bottom: Int) {
        val f = strip.background as? GradientFill ?: return
        strip.getLocationInWindow(at)
        f.setBox(-at[0].toFloat(), -at[1].toFloat(), (strip.rootView.width - at[0]).toFloat(), (bottom - at[1]).toFloat())
    }

    /** The colours at the ends of what the carrying strip shows, for its icons; null without one. */
    fun stripEnds(root: View): IntArray? {
        val strip = (root.getTag(bandTag) as? Band)?.strip?.get() ?: return null
        return (strip.background as? GradientFill)?.shownEnds()
    }
}
