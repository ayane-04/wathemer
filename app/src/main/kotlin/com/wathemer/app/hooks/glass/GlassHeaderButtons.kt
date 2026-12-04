// Glass behind a bar's Back and actions on screens other than the chat: the chat header's circle and capsule.
package com.wathemer.app.hooks.glass

import android.graphics.PointF
import android.graphics.RectF
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import com.wathemer.app.glass.GlassView
import com.wathemer.app.hooks.waId
import de.robv.android.xposed.XposedBridge
import java.lang.ref.WeakReference
import kotlin.math.roundToInt

internal val headerBackPaneTag = tagKey("wathemer-header-back-pane")

internal val headerActionsPaneTag = tagKey("wathemer-header-actions-pane")

/** WhatsApp's own start padding on the bar, read before Back was moved in. */
private val headerStartBaseTag = tagKey("wathemer-header-start-base")

private var headerNavId = 0

/** A circle behind the bar's Back and a capsule behind its actions, in [host] under [below]. */
internal fun syncHeaderButtons(host: FrameLayout, toolbar: ViewGroup, source: View?, below: View = toolbar) {
    if (!toolbar.isShown || toolbar.width <= 0 || toolbar.height <= 0) {
        hideHeaderPane(toolbar, headerBackPaneTag)
        hideHeaderPane(toolbar, headerActionsPaneTag)
        return
    }
    val d = host.resources.displayMetrics.density
    val size = (IOS_BUTTON_DP * d).roundToInt()
    val half = size / 2f
    if (headerNavId == 0) headerNavId = host.resources.waId("wds_toolbar_nav_button", host.context.packageName)
    var back: View? = null
    var actions: ViewGroup? = null
    for (i in 0 until toolbar.childCount) {
        val c = toolbar.getChildAt(i) ?: continue
        if (headerNavId != 0 && c.id == headerNavId) {
            back = c
        } else if (c is ViewGroup && c.javaClass.name.contains("ActionMenuView")) {
            actions = c
        }
    }

    // The actions as the chat header has them: one cell width for single glyphs, each end padded as far as one glyph is.
    val icons = actions?.let { a ->
        (0 until a.childCount).mapNotNull { a.getChildAt(it) }.filter { it.isShown && it.width > 0 && it.height > 0 }
    }.orEmpty()
    var capL = 0
    var capT = 0
    var capR = 0
    if (icons.isNotEmpty()) {
        val box = RectF()
        val single = host.dp(IOS_GLYPH_DP + 2f)
        val singles = icons.filter { glyphBox(host, it, box) && box.width() <= single }
        if (singles.isNotEmpty()) evenIconCells(singles, singles.maxOf { it.width })
        val pad = half - host.dp(IOS_GLYPH_DP / 2f)
        var minX = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var sumY = 0f
        var n = 0
        for (v in icons) {
            if (!glyphBox(host, v, box)) continue
            minX = minOf(minX, box.centerX() - half, box.left - pad)
            maxX = maxOf(maxX, box.centerX() + half, box.right + pad)
            sumY += box.centerY()
            n++
        }
        if (n > 0) {
            capL = minX.roundToInt()
            capR = maxX.roundToInt()
            capT = (sumY / n - half).roundToInt()
        }
    }
    if (capR - capL >= size) {
        placeHeaderPane(host, toolbar, headerActionsPaneTag, capL, capT, capR, capT + size, source, below, null)
    } else {
        hideHeaderPane(toolbar, headerActionsPaneTag)
    }

    val b = back
    if (b == null || b.width <= 0 || b.height <= 0 || !b.isShown) {
        hideHeaderPane(toolbar, headerBackPaneTag)
        return
    }
    val at = PointF()
    if (!glyphCentre(host, b, at)) return
    // Back sits against the edge; the bar's own start padding moves it in, from WhatsApp's value, never ours.
    val base = toolbar.getTag(headerStartBaseTag) as? Int
        ?: toolbar.paddingStart.also { toolbar.setTag(headerStartBaseTag, it) }
    val rtl = toolbar.layoutDirection == View.LAYOUT_DIRECTION_RTL
    // The padding Back was last laid out with, read off Back itself; the bar's value may be a write still waiting for its pass.
    val blp = b.layoutParams as? ViewGroup.MarginLayoutParams
    val laid = if (rtl) toolbar.width - b.right - maxOf(0, blp?.rightMargin ?: 0) else b.left - maxOf(0, blp?.leftMargin ?: 0)
    val fromStart = (if (rtl) host.width - at.x else at.x) - (laid - base)
    val shift = ((IOS_BACK_EDGE_DP * d) + half - fromStart).roundToInt().coerceIn(0, (IOS_BACK_SHIFT_MAX_DP * d).roundToInt())
    if (toolbar.paddingStart != base + shift) {
        toolbar.setPaddingRelative(base + shift, toolbar.paddingTop, toolbar.paddingEnd, toolbar.paddingBottom)
    }
    val cx = if (rtl) host.width - (fromStart + shift) else fromStart + shift
    val l = (cx - half).roundToInt()
    val t = (at.y - half).roundToInt()
    placeHeaderPane(host, toolbar, headerBackPaneTag, l, t, l + size, t + size, source, below, b)
}

/** One pane per tag on the bar, re-placed in host pixels; left-anchored, as the rect is an absolute left. */
private fun placeHeaderPane(
    host: FrameLayout, toolbar: View, tag: Int, l: Int, t: Int, r: Int, b: Int, source: View?, below: View, press: View?,
) {
    var pane = (toolbar.getTag(tag) as? WeakReference<*>)?.get() as? GlassView
    if (pane == null || pane.parent !== host) {
        pane = GlassView(host.context).apply {
            underlay = wallpaperUnderlayOf(host)
            params.apply {
                downsample = DOWNSAMPLE
                blurRadius = host.dp(BLUR_DP)
                refractionEnabled = true
                bevelFraction = BEVEL_FRACTION
                depthRatio = DEPTH_RATIO
                maxDisplacePx = host.dp(DISPLACE_DP)
                fresnelStrength = 0.5f
                tintColor = glassTintColor
            }
        }
        host.addView(pane, host.indexOfChild(below).coerceAtLeast(0), FrameLayout.LayoutParams(0, 0))
        toolbar.setTag(tag, WeakReference(pane))
        XposedBridge.log("[$TAG] header button glass inserted in ${host.javaClass.simpleName}")
    }
    if (pane.backdrop !== source) pane.backdrop = source
    pane.pressSource = press
    // Every pass: a screen keeps its panes when WhatsApp turns light or dark.
    pane.params.ios = iosGlassFor(host)
    pane.setTag(headerWantedTag, true)
    applyShown(pane, toolbar)
    val lp = pane.layoutParams as? FrameLayout.LayoutParams ?: return
    // Margins count from the host's padding box.
    val ml = l - host.paddingLeft
    val mt = t - host.paddingTop
    if (lp.width != r - l || lp.height != b - t || lp.leftMargin != ml || lp.topMargin != mt) {
        lp.width = r - l
        lp.height = b - t
        lp.leftMargin = ml
        lp.topMargin = mt
        lp.gravity = Gravity.TOP or Gravity.LEFT
        pane.layoutParams = lp
        pane.params.cornerRadius = (b - t) / 2f
    }
}

private fun hideHeaderPane(toolbar: View, tag: Int) {
    val pane = (toolbar.getTag(tag) as? WeakReference<*>)?.get() as? View ?: return
    pane.setTag(headerWantedTag, false)
    applyShown(pane, toolbar)
}

/** On a pane: whether its bar's geometry asks for it at all. */
private val headerWantedTag = tagKey("wathemer-header-pane-wanted")

/** On the bar: how much of its buttons' glass shows, for a header that brings it in as it collapses; 1 when never set. */
private val headerFadeTag = tagKey("wathemer-header-fade")

/** GONE rather than transparent when faded out: a hidden pane must not keep capturing its backdrop. */
private fun applyShown(pane: View, toolbar: View) {
    val fade = toolbar.getTag(headerFadeTag) as? Float ?: 1f
    val vis = if (pane.getTag(headerWantedTag) == true && fade > 0.01f) View.VISIBLE else View.GONE
    if (pane.visibility != vis) pane.visibility = vis
    if (pane.alpha != fade) pane.alpha = fade
}

/** How far Back's circle reaches from the host's start edge, in host pixels; 0 while none is placed. */
internal fun headerBackReach(toolbar: View): Int {
    val pane = (toolbar.getTag(headerBackPaneTag) as? WeakReference<*>)?.get() as? View ?: return 0
    if (pane.getTag(headerWantedTag) != true) return 0
    val lp = pane.layoutParams as? FrameLayout.LayoutParams ?: return 0
    val host = pane.parent as? View ?: return 0
    val left = host.paddingLeft + lp.leftMargin
    return if (toolbar.layoutDirection == View.LAYOUT_DIRECTION_RTL) host.width - left else left + lp.width
}

/** Brings the bar's button glass in by [fade], 0 to 1. */
internal fun fadeHeaderButtons(toolbar: View, fade: Float) {
    val f = fade.coerceIn(0f, 1f)
    if (toolbar.getTag(headerFadeTag) as? Float == f) return
    toolbar.setTag(headerFadeTag, f)
    for (tag in intArrayOf(headerBackPaneTag, headerActionsPaneTag)) {
        val pane = (toolbar.getTag(tag) as? WeakReference<*>)?.get() as? View ?: continue
        applyShown(pane, toolbar)
    }
}
