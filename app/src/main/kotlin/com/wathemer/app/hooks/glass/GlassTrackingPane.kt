// A live pane for a surface WhatsApp moves or resizes on its own: it follows a screen rect every frame.
package com.wathemer.app.hooks.glass

import android.graphics.RectF
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import com.wathemer.app.glass.GlassParams
import com.wathemer.app.glass.GlassView
import de.robv.android.xposed.XposedBridge
import kotlin.math.abs
import kotlin.math.roundToInt

/** A live pane in [host] under [below] that follows [rect] in screen px each frame; sized by layout, placed by translation, GONE while [rect] says false. */
internal class TrackingPane(
    private val host: ViewGroup,
    below: View?,
    private val label: String,
    configure: GlassParams.() -> Unit,
    private val rect: (RectF) -> Boolean,
    private val backdrop: () -> View?,
    private val radius: (RectF) -> Float = { it.height() / 2f },
) : ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {

    val pane: GlassView = GlassView(host.context).apply {
        underlay = wallpaperUnderlayOf(host)
        params.apply(configure)
    }

    private val box = RectF()
    private val at = IntArray(2)
    private var observing = false

    init {
        val index = if (below != null && below.parent === host) host.indexOfChild(below) else 0
        host.addView(pane, index.coerceAtLeast(0), ViewGroup.MarginLayoutParams(0, 0))
        pane.visibility = View.GONE
        host.addOnAttachStateChangeListener(this)
        if (host.isAttachedToWindow) attach()
        XposedBridge.log("[$TAG] $label: live pane inserted in ${host.javaClass.simpleName}")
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
        runCatching { sync() }.onFailure { logOnce("$label pane threw: $it") }
        return true
    }

    private fun sync() {
        if (pane.parent !== host) return
        if (!host.isShown || !rect(box) || box.width() < 1f || box.height() < 1f) {
            if (pane.visibility != View.GONE) pane.visibility = View.GONE
            return
        }
        val back = backdrop()
        // Never its own ancestor: a capture of a view that holds the pane recurses, and the pane would only drop to the wallpaper.
        if (back != null && !isAncestorOf(back, pane) && pane.backdrop !== back) pane.backdrop = back
        val w = box.width().roundToInt()
        val h = box.height().roundToInt()
        val lp = pane.layoutParams
        if (lp.width != w || lp.height != h) {
            lp.width = w
            lp.height = h
            pane.layoutParams = lp
        }
        val r = radius(box)
        if (pane.params.cornerRadius != r) pane.params.cornerRadius = r
        host.getLocationOnScreen(at)
        val tx = box.left - at[0] - pane.left
        val ty = box.top - at[1] - pane.top
        if (abs(pane.translationX - tx) > 0.5f) pane.translationX = tx
        if (abs(pane.translationY - ty) > 0.5f) pane.translationY = ty
        if (pane.visibility != View.VISIBLE) pane.visibility = View.VISIBLE
    }
}
