// Spotlight: while messages are selected, the rest of the chat dims and the selected rows' panels stay lit.
package com.wathemer.app.hooks.glass

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import com.wathemer.app.glass.RectList
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.waId
import java.lang.ref.WeakReference

/** The dim at full strength. */
private const val SPOTLIGHT_ALPHA = 102

private const val SPOTLIGHT_IN_MS = 160L

private const val SPOTLIGHT_OUT_MS = 120L

/** Once no selected row is on screen the last panels stay lit this long, so a row just deselected is not dimmed as the bar leaves. */
private const val SPOTLIGHT_HOLD_MS = 120L

/** The selection bar fades in when the mode starts and out when it ends, so a bar below this alpha is on its way in or out. */
private const val BAR_UP_ALPHA = 0.99f

/** Selected rows on screen at once; more than this are dimmed with the rest. */
private const val SPOTLIGHT_HOLES = 48

/** One step off true black: black is a colour seed, and setColor would hand it to the user's background token. */
private const val SCRIM_COLOUR = 0xFF000001.toInt()

private val spotlightTag = tagKey("wathemer-spotlight")

/** Plain fills round the selected panels, nothing else: a fade or a scroll re-records only these few rects. */
internal class SpotlightScrim(context: Context, private val radius: Float) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = SCRIM_COLOUR }

    /** Left, top, right, bottom per selected panel, in screen px, in list order. */
    private val holes = FloatArray(SPOTLIGHT_HOLES * 4)
    private var count = 0
    private val outer = RectF()
    private val inner = RectF()
    private val at = IntArray(2)

    private var shown = false
    private var fading = false
    private var from = 0f
    private var start = 0L
    private var announced = false

    /** When the last selected row left the screen, 0 while one is on it. */
    private var lostAt = 0L
    private var bar: WeakReference<View>? = null
    private var barId = -1

    init {
        // Out of the accessibility tree; a plain View is not clickable, so touches reach the rows.
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** Called from the selection pane's pre-draw every frame; returns at once unless a row is selected or the dim is up. */
    fun follow(out: RectList) {
        val rows = out.size > 0
        if (!shown) {
            if (!rows) return
            lostAt = 0L
            take(out)
            retarget(true)
            return
        }
        if (rows) {
            lostAt = 0L
            take(out)
            return
        }
        // The mode outlives the rows on screen: while the selection bar is up the whole chat stays dim, and it fades only when the bar goes.
        if (!barUp()) {
            retarget(false)
            return
        }
        val now = SystemClock.uptimeMillis()
        if (lostAt == 0L) {
            lostAt = now
        } else if (count != 0 && now - lostAt >= SPOTLIGHT_HOLD_MS) {
            count = 0
            invalidate()
        }
    }

    private fun take(out: RectList) {
        val n = minOf(out.size, SPOTLIGHT_HOLES)
        var same = n == count
        for (i in 0 until n) {
            val r = out[i]
            val k = i * 4
            if (holes[k] != r.left || holes[k + 1] != r.top || holes[k + 2] != r.right || holes[k + 3] != r.bottom) {
                same = false
                holes[k] = r.left
                holes[k + 1] = r.top
                holes[k + 2] = r.right
                holes[k + 3] = r.bottom
            }
        }
        count = n
        if (!same) invalidate()
    }

    /** The selection bar, found by id from this window's root once and kept; with no bar up the rows alone decide. */
    private fun barUp(): Boolean {
        var b = bar?.get()
        if (b == null || !b.isAttachedToWindow) {
            if (barId == -1) barId = resources.waId("action_mode_bar", context.packageName)
            b = if (barId != 0) rootView.findViewById<View>(barId) else null
            bar = if (b != null) WeakReference(b) else null
        }
        return b != null && b.isShown && b.alpha >= BAR_UP_ALPHA
    }

    /** Fades from wherever the dim is now; the last panels stay as holes while it fades out. */
    private fun retarget(on: Boolean) {
        val now = SystemClock.uptimeMillis()
        from = levelAt(now)
        shown = on
        start = now
        fading = true
        if (on && !announced) {
            announced = true
            HookLog.hit("glass/spotlight")
        }
        invalidate()
    }

    private fun levelAt(now: Long): Float {
        val target = if (shown) 1f else 0f
        if (!fading) return target
        val t = ((now - start).toFloat() / (if (shown) SPOTLIGHT_IN_MS else SPOTLIGHT_OUT_MS)).coerceIn(0f, 1f)
        return from + (target - from) * (1f - (1f - t) * (1f - t))
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        shown = false
        fading = false
        count = 0
        lostAt = 0L
        bar = null
    }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        val level = levelAt(now)
        if (fading) {
            if (now - start < (if (shown) SPOTLIGHT_IN_MS else SPOTLIGHT_OUT_MS)) postInvalidateOnAnimation() else fading = false
        }
        val a = (level * SPOTLIGHT_ALPHA).toInt()
        if (a <= 0 || width <= 0 || height <= 0) return
        // Guarded: a throw here would take the whole draw traversal down.
        try {
            paintBands(canvas, a)
        } catch (t: Throwable) {
            logOnce("spotlight draw threw: $t")
        }
    }

    private fun paintBands(canvas: Canvas, alpha: Int) {
        paint.alpha = alpha
        getLocationOnScreen(at)
        val w = width.toFloat()
        val h = height.toFloat()
        // Whole pixels throughout: the strips meet along shared edges, and a fractional edge would leave a seam.
        var y = 0f
        for (i in 0 until count) {
            val k = i * 4
            val l = Math.round(holes[k] - at[0]).toFloat()
            val t = Math.round(holes[k + 1] - at[1]).toFloat()
            val r = Math.round(holes[k + 2] - at[0]).toFloat()
            val b = Math.round(holes[k + 3] - at[1]).toFloat()
            if (b <= y) continue
            val top = maxOf(t, y)
            if (top >= h) break
            if (top > y) canvas.drawRect(0f, y, w, top, paint)
            val bottom = minOf(b, h)
            if (l > 0f) canvas.drawRect(0f, top, minOf(l, w), bottom, paint)
            if (r < w) canvas.drawRect(maxOf(r, 0f), top, w, bottom, paint)
            // The panel's rounded corners: the ring between its box and its shape is dim too.
            val rad = minOf(radius, (b - t) / 2f, (r - l) / 2f)
            if (rad > 0.5f) {
                outer.set(l, t, r, b)
                inner.set(l, t, r, b)
                canvas.drawDoubleRoundRect(outer, 0f, 0f, inner, rad, rad, paint)
            }
            y = maxOf(y, b)
        }
        if (y < h) canvas.drawRect(0f, y, w, h, paint)
    }
}

/** Above the list in its host, once per chat; idempotent, because the list's clearance pass calls this every footer layout. */
internal fun ensureSpotlight(listHost: ViewGroup, radius: Float) {
    val held = listHost.getTag(spotlightTag) as? SpotlightScrim
    if (held != null && held.parent === listHost) return
    if (listHost !is FrameLayout) {
        logOnce("spotlight skipped: ${listHost.javaClass.simpleName} does not stack")
        return
    }
    val scrim = SpotlightScrim(listHost.context, radius)
    // Tagged first: a throw after the add must not leave one scrim more on every footer layout.
    listHost.setTag(spotlightTag, scrim)
    listHost.addView(scrim, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
    HookLog.arm("glass/spotlight")
}

/** The selection pane's per-frame collector hands over the selected panels, to the scrim of its own host; a throw is logged once and never reaches the traversal. */
internal fun followSpotlight(listHost: ViewGroup, out: RectList) {
    val scrim = listHost.getTag(spotlightTag) as? SpotlightScrim ?: return
    try {
        scrim.follow(out)
    } catch (t: Throwable) {
        logOnce("spotlight follow threw: $t")
    }
}
