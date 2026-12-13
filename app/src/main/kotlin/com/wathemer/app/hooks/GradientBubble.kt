// Gradient bubbles without glass: the bubble's own shape rasterised as an alpha mask, coloured inside the bubble or across its list.
package com.wathemer.app.hooks

import android.app.Activity
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableWrapper
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.AbsListView
import com.wathemer.app.hooks.glass.tagKey
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.util.FillGradient
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.sqrt

/** Bounds one mask's memory and raster time; a bigger bubble's mask is built smaller and stretched, its edge a little softer. */
private const val MAX_MASK_TEXELS = 2_000_000L

/** What all masks together may hold; a scroll through a long chat meets many sizes. */
private const val MASK_BUDGET = 12 * 1024 * 1024

/** A side has a twenty-bit field in a mask's key. */
private const val MAX_SIDE = (1 shl 20) - 1

/** One side's gradient, read once at install; [ledger] is the side's line in the log. */
internal class BubbleGradient private constructor(private val fill: FillGradient, val ledger: String) {

    /** Fixed to the screen: one gradient across the list the bubbles sit in, not one per bubble. */
    val screen: Boolean = fill.mode == FillGradient.MODE_SCREEN

    private var acrossShader: LinearGradient? = null
    private var acrossL = 0
    private var acrossT = 0
    private var acrossR = 0
    private var acrossB = 0

    /** Logs the side as armed; a fixed side also arms the search for the row class. */
    fun arm(classLoader: ClassLoader) {
        HookLog.arm(ledger, if (screen) "fixed to the screen" else "inside each bubble")
        if (screen) BubbleRows.prepare(classLoader)
    }

    /** From at the start of the picked direction, across a box [w] by [h] cornered at the origin. */
    fun over(w: Float, h: Float): LinearGradient = between(FillGradient.axis(fill.dir, w, h), 0, 0)

    /** The gradient across [list]'s content box in the list's own pixels, rebuilt only when that box changes; null for an empty list. */
    fun across(list: View): LinearGradient? {
        var l = list.paddingLeft
        var t = list.paddingTop
        var r = list.width - list.paddingRight
        var b = list.height - list.paddingBottom
        if (r <= l || b <= t) {
            l = 0
            t = 0
            r = list.width
            b = list.height
        }
        if (r <= l || b <= t) return null
        val kept = acrossShader
        if (kept != null && l == acrossL && t == acrossT && r == acrossR && b == acrossB) return kept
        val made = between(FillGradient.axis(fill.dir, (r - l).toFloat(), (b - t).toFloat()), l, t)
        acrossShader = made
        acrossL = l
        acrossT = t
        acrossR = r
        acrossB = b
        return made
    }

    private fun between(a: FloatArray, dx: Int, dy: Int): LinearGradient =
        LinearGradient(a[0] + dx, a[1] + dy, a[2] + dx, a[3] + dy, fill.from, fill.to, Shader.TileMode.CLAMP)

    companion object {
        /** The gradient [key] holds for bubbles WhatsApp draws; null under glass bubbles, for a solid fill or for two equal stops. */
        fun read(p: SharedPreferences, key: String, ledger: String): BubbleGradient? = try {
            // A gradient on glass bubbles is the glass's to draw.
            if (ModulePrefs.glassDrawsBubbles(p)) {
                null
            } else {
                val fill = FillGradient.read(key, p.getBoolean(Prefs.KEY_GLASS_ENABLED, false)) { p.getInt(it, 0) }
                if (fill == null || fill.from == fill.to) null else BubbleGradient(fill, ledger)
            }
        } catch (t: Throwable) {
            // A stored value of the wrong type costs this side its gradient, not the hooks installed beside it.
            HookLog.fail(ledger, t)
            null
        }
    }
}

/** WhatsApp's bubble for one factory slot with its fill drawn as a gradient; everything but the drawing stays the bubble's own. */
internal class GradientBubble private constructor(
    bubble: Drawable,
    /** Masks are rasterised from a copy, so the bubble WhatsApp shares between rows keeps the bounds its row gave it. */
    private val shape: Drawable.ConstantState,
    val gradient: BubbleGradient,
    private val id: Int,
    /** A time pill: a view's background, drawn outside its row's onDraw. */
    private val pill: Boolean,
) : DrawableWrapper(bubble) {

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private var alphaNow = 255
    private var paintAlpha = 255
    private val ctm = Matrix()
    private val ctmValues = FloatArray(9)
    private val place = Matrix()
    private var copy: Drawable? = null
    private var broken = false
    private var drewMask = false
    private var drewRowless = false

    override fun setAlpha(alpha: Int) {
        alphaNow = alpha
        super.setAlpha(alpha)
    }

    override fun getAlpha(): Int = alphaNow

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        // Sticker and video-note rows ask for their bubble at alpha 0: no mask, no shader.
        if (alphaNow == 0) return
        if (!broken) {
            val save = canvas.save()
            try {
                if (fill(canvas, b)) return
            } catch (t: Throwable) {
                // Inside WhatsApp's draw pass, where a throw takes the traversal down; from now on the bubble shows its first colour.
                broken = true
                HookLog.fail(gradient.ledger, t)
            } finally {
                canvas.restoreToCount(save)
            }
        }
        super.draw(canvas)
    }

    /** Draws the gradient through this bubble's mask; false when no mask can be made. */
    private fun fill(canvas: Canvas, b: Rect): Boolean {
        val w = b.width()
        val h = b.height()
        val flipped = flipped(canvas)
        val mask = maskFor(w, h, flipped) ?: return false
        val across = if (!gradient.screen) null else if (pill) acrossHost(b, w, h, mask) else acrossList(b, w, h, mask)
        paint.shader = across ?: mask.inside(gradient)
        if (paintAlpha != alphaNow) {
            paint.alpha = alphaNow
            paintAlpha = alphaNow
        }
        // The mask carries WhatsApp's flip, so undoing it keeps the gradient running the way it was picked.
        if (flipped) canvas.scale(-1f, 1f, b.exactCenterX(), 0f)
        canvas.translate(b.left.toFloat(), b.top.toFloat())
        canvas.scale(w.toFloat() / mask.tw, h.toFloat() / mask.th)
        // At its own size and at the origin, the mask's texels and the shader's coordinates are one space on every backend.
        canvas.drawBitmap(mask.bitmap, 0f, 0f, paint)
        return true
    }

    /** True when the canvas mirrors this bubble, as WhatsApp does for some rows. */
    @Suppress("DEPRECATION")
    private fun flipped(canvas: Canvas): Boolean {
        canvas.getMatrix(ctm)
        ctm.getValues(ctmValues)
        return ctmValues[Matrix.MSCALE_X] < 0f
    }

    /** The list's gradient under this bubble, or null when its row or list is unknown and it takes its own box. */
    private fun acrossList(b: Rect, w: Int, h: Int, mask: BubbleMask): Shader? {
        val row = BubbleRows.drawing
        if (row == null) {
            BubbleRows.learn()
            // Before the first row is known, a bubble drawn ahead of the row hook; after it, one drawn outside its row's onDraw.
            if (BubbleRows.seen && !drewRowless) {
                drewRowless = true
                HookLog.hit("bubble/gradientNoRow", gradient.ledger)
            }
            return null
        }
        BubbleRows.found()
        val list = row.parent as? ViewGroup ?: return null
        FixedRowsWatch.watch(list)
        val across = gradient.across(list) ?: return null
        // List pixels to mask texels: the row's place in the list, the bubble's place in the row, then the bucket's scale.
        place.setScale(mask.tw.toFloat() / w, mask.th.toFloat() / h)
        place.preTranslate(-(row.left + row.translationX + b.left), -(row.top + row.translationY + b.top))
        across.setLocalMatrix(place)
        return across
    }

    /** A pill's slice of the list's gradient, placed by the views between it and the list; null when no list is above it. */
    private fun acrossHost(b: Rect, w: Int, h: Int, mask: BubbleMask): Shader? {
        val host = callback as? View ?: return null
        var v: View = host
        var x = b.left.toFloat()
        var y = b.top.toFloat()
        var list: ViewGroup? = null
        var hops = 0
        while (hops++ < HOST_HOPS) {
            val parent = v.parent as? ViewGroup ?: return null
            x += v.left + v.translationX
            y += v.top + v.translationY
            if (parent is AbsListView) {
                list = parent
                break
            }
            v = parent
        }
        val found = list ?: return null
        FixedRowsWatch.watch(found, host)
        val across = gradient.across(found) ?: return null
        place.setScale(mask.tw.toFloat() / w, mask.th.toFloat() / h)
        place.preTranslate(-x, -y)
        across.setLocalMatrix(place)
        return across
    }

    /** This bubble's alpha at its size bucket, flipped or not, made the first time that bucket is drawn. */
    private fun maskFor(w: Int, h: Int, flipped: Boolean): BubbleMask? {
        val bw = roundUp(w)
        val bh = roundUp(h)
        if (bw > MAX_SIDE || bh > MAX_SIDE) return null
        val key = (id.toLong() shl 41) or (bw.toLong() shl 21) or (bh.toLong() shl 1) or (if (flipped) 1L else 0L)
        BubbleMasks.get(key)?.let { return it }
        val made = raster(bw, bh, flipped)
        BubbleMasks.put(key, made)
        if (!drewMask) {
            drewMask = true
            HookLog.hit(gradient.ledger, if (gradient.screen) "fixed to the screen" else "inside each bubble")
        }
        return made
    }

    /** The shape's alpha, drawn from the private copy into an alpha-only bitmap; a huge bubble gets fewer texels. */
    private fun raster(bw: Int, bh: Int, flipped: Boolean): BubbleMask {
        val texels = bw.toLong() * bh
        val k = if (texels <= MAX_MASK_TEXELS) 1.0 else sqrt(MAX_MASK_TEXELS.toDouble() / texels)
        val tw = maxOf(1, (bw * k).toInt())
        val th = maxOf(1, (bh * k).toInt())
        val bitmap = Bitmap.createBitmap(tw, th, Bitmap.Config.ALPHA_8)
        val c = Canvas(bitmap)
        c.scale(tw.toFloat() / bw, th.toFloat() / bh)
        if (flipped) c.scale(-1f, 1f, bw / 2f, 0f)
        val d = copy ?: shape.newDrawable().also { copy = it }
        d.setBounds(0, 0, bw, bh)
        d.draw(c)
        return BubbleMask(bitmap, tw, th)
    }

    companion object {
        private const val ID_MASK = (1 shl 21) - 1

        /** Every time pill of a side has one shape, so the copies WhatsApp makes per row share these mask ids. */
        private const val PILL_IN = ID_MASK
        private const val PILL_OUT = ID_MASK - 1

        /** The most views between a pill and the list it sits in. */
        private const val HOST_HOPS = 6

        private val ids = AtomicInteger()

        /** One id per bubble WhatsApp keeps for a slot, so a wrapper made again finds its masks; an entry goes with its bubble. */
        private val bubbleIds = WeakHashMap<Drawable, Int>()

        /** Rounds up to a step that grows with the size, so nearby bubbles share a mask and a stretched corner barely bends. */
        private fun roundUp(v: Int): Int {
            val step = maxOf(2, Integer.highestOneBit(v) / 32)
            return (v + step - 1) / step * step
        }

        /** The wrapper for [bubble]: its bubble's callback, held weakly, so a closed chat keeps none and one made again shares the masks. */
        fun of(bubble: Drawable, gradient: BubbleGradient, pill: Boolean = false, outgoing: Boolean = false): Drawable {
            (bubble.callback as? GradientBubble)?.let { if (it.drawable === bubble && it.gradient === gradient) return it }
            val shape = bubble.constantState ?: return bubble
            val id = if (pill) {
                if (outgoing) PILL_OUT else PILL_IN
            } else {
                synchronized(bubbleIds) { bubbleIds.getOrPut(bubble) { ids.incrementAndGet() and ID_MASK } }
            }
            return GradientBubble(bubble, shape, gradient, id, pill)
        }

        /** The bubble a wrapper carries, for whoever copies it: a wrapper built with the public constructor has no constant state. */
        fun unwrap(d: Drawable): Drawable = (d as? GradientBubble)?.drawable ?: d
    }
}

/** One bubble's alpha at one size bucket, [tw] by [th] texels, with the inside gradient last drawn through it. */
private class BubbleMask(val bitmap: Bitmap, val tw: Int, val th: Int) {
    private var insideOf: BubbleGradient? = null
    private var insideShader: LinearGradient? = null

    fun inside(g: BubbleGradient): LinearGradient {
        val kept = insideShader
        if (kept != null && insideOf === g) return kept
        return g.over(tw.toFloat(), th.toFloat()).also {
            insideShader = it
            insideOf = g
        }
    }
}

/** Every bubble mask, by the bubble it shapes, size bucket and flip, bounded by bytes. */
private object BubbleMasks : LruCache<Long, BubbleMask>(MASK_BUDGET) {
    override fun sizeOf(key: Long, value: BubbleMask): Int = value.bitmap.allocationByteCount
}

/** The row whose onDraw is running, so a bubble fixed to the screen can find its place in the list. */
internal object BubbleRows {

    private const val LEDGER = "bubble/gradientRow"

    /** The most rowless draws whose stacks are read before the search stops. */
    private const val MAX_WALKS = 32

    /** Written around the row class's onDraw and read by the bubbles it draws, on the thread that draws. */
    @JvmField var drawing: View? = null

    private var depth = 0

    @Volatile private var loader: ClassLoader? = null

    @Volatile private var searching = false

    /** True while a learnt class waits for its hook, so the rest of that frame reads no more stacks. */
    @Volatile private var pending = false

    /** True once a fixed bubble has found its row. */
    @Volatile var seen = false
        private set

    private var walks = 0

    private val hooked = HashSet<Class<*>>()

    /** The class whose onDraw went in last, for the ledger's HIT. */
    @Volatile private var rowClass = ""

    /** The screen that resumed last: its rows are drawn again once the hook is in. */
    @Volatile private var resumed: WeakReference<Activity>? = null

    private val main by lazy { Handler(Looper.getMainLooper()) }

    /** Arms the search; the class is learnt from the first fixed bubble drawn without a row. */
    fun prepare(classLoader: ClassLoader) {
        if (loader != null) return
        loader = classLoader
        searching = true
        ActivityLifecycle.onResumed("gradientRows") { a -> if (resumed?.get() !== a) resumed = WeakReference(a) }
        HookLog.arm(LEDGER, "waiting for the first fixed bubble")
    }

    /** Learns the row class off this draw's own stack, so no name of WhatsApp's is needed, and hooks its onDraw after the frame. */
    fun learn() {
        if (!searching || pending) return
        synchronized(this) {
            if (!searching || pending) return
            if (++walks >= MAX_WALKS) {
                searching = false
                if (hooked.isEmpty()) HookLog.skip(LEDGER, "no view draws a fixed bubble from its onDraw; those keep their own box")
            }
            val cl = loader ?: return
            val frame = Throwable().stackTrace.firstOrNull { it.methodName == "onDraw" } ?: return
            val cls = runCatching { Class.forName(frame.className, false, cl) }.getOrNull() ?: return
            // Only WhatsApp's own views: a framework onDraw would be every view in the process.
            if (!View::class.java.isAssignableFrom(cls) || cls.classLoader === View::class.java.classLoader) return
            if (!hooked.add(cls)) return
            val m = runCatching { cls.getDeclaredMethod("onDraw", Canvas::class.java) }.getOrNull() ?: return
            // Hooked once this draw is over: ART reads a running call's frame through its method's entry point, which a hook replaces.
            pending = true
            main.post { hookRows(cls, m) }
        }
    }

    private fun hookRows(cls: Class<*>, m: Method) {
        // Run from the looper, where a throw would end WhatsApp; a hook that cannot go in costs only the fixed look.
        try {
            XposedBridge.hookMethod(m, RowDraw)
            rowClass = cls.name
            HookLog.arm(LEDGER, cls.name)
            resumed?.get()?.window?.peekDecorView()?.let { redraw(it, cls) }
        } catch (t: Throwable) {
            HookLog.fail(LEDGER, t)
        } finally {
            pending = false
        }
    }

    /** Invalidates every [cls] under [v], so rows recorded before the hook draw again, this time in their place in the list. */
    private fun redraw(v: View, cls: Class<*>) {
        if (cls.isInstance(v)) {
            v.invalidate()
            return
        }
        val g = v as? ViewGroup ?: return
        for (i in 0 until g.childCount) g.getChildAt(i)?.let { redraw(it, cls) }
    }

    /** The first fixed bubble that knew its row ends the search: later rowless ones are drawn outside any row's onDraw. */
    fun found() {
        if (seen) return
        seen = true
        searching = false
        HookLog.hit(LEDGER, rowClass)
    }

    private object RowDraw : XC_MethodHook() {
        override fun beforeHookedMethod(param: MethodHookParam) {
            if (depth++ == 0) drawing = param.thisObject as? View
        }

        override fun afterHookedMethod(param: MethodHookParam) {
            if (--depth <= 0) {
                depth = 0
                drawing = null
            }
        }
    }
}

/** Re-records every row of a list holding fixed bubbles when a row moves or the list's box changes: a list moves rows without redrawing them. */
private class FixedRowsWatch(private val list: ViewGroup) :
    ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
    private var last = Long.MIN_VALUE
    private var observing = false

    /** Views whose background is a fixed pill: a row's redraw leaves its children's recorded backgrounds alone. */
    private val hosts = WeakHashMap<View, Boolean>()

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
        if (!list.isShown) return true
        var sig = list.width.toLong()
        sig = sig * 31 + list.height
        sig = sig * 31 + list.paddingLeft
        sig = sig * 31 + list.paddingTop
        sig = sig * 31 + list.paddingRight
        sig = sig * 31 + list.paddingBottom
        val n = list.childCount
        for (i in 0 until n) {
            val c = list.getChildAt(i) ?: continue
            // By hash, not a held reference, so a dropped row is never pinned.
            sig = sig * 31 + System.identityHashCode(c)
            // Every field acrossList places a slice by: a row moved on either axis keeps its old record.
            sig = sig * 31 + c.left
            sig = sig * 31 + c.top
            sig = sig * 31 + c.translationX.toRawBits()
            sig = sig * 31 + c.translationY.toRawBits()
        }
        if (sig == last) return true
        last = sig
        for (i in 0 until n) list.getChildAt(i)?.invalidate()
        for (h in hosts.keys) if (h.isAttachedToWindow) h.invalidate()
        return true
    }

    companion object {
        private val WATCHED = tagKey("wathemer-gradient-rows")

        /** One watch per list, armed by the first fixed bubble drawn in it; a pill also names its [host] view. */
        fun watch(list: ViewGroup, host: View? = null) {
            (list.getTag(WATCHED) as? FixedRowsWatch)?.let { known ->
                if (host != null) known.hosts[host] = true
                return
            }
            val made = FixedRowsWatch(list)
            list.setTag(WATCHED, made)
            if (host != null) made.hosts[host] = true
            made.arm()
            // Rows drawn before the watch took their own box; its first look re-records them.
            list.postInvalidateOnAnimation()
        }
    }
}
