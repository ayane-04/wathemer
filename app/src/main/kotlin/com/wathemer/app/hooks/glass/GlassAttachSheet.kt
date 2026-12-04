// The chat's attach sheet as an inset glass card: the pane's rect, the content's clip, the dead strips round it, its rise and the tiles' shape.
package com.wathemer.app.hooks.glass

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.res.Resources
import android.graphics.Outline
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowInsets
import android.view.animation.PathInterpolator
import com.wathemer.app.glass.GlassView
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.dispatch.ViewThemeDispatcher
import com.wathemer.app.hooks.waId
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.lang.reflect.Method
import kotlin.math.abs
import kotlin.math.roundToInt

internal object GlassAttachSheet {

    /** Gap between the card and the screen's sides and bottom. */
    private const val GAP_DP = 10f

    /** How far the panel's bottom may lie below the screen's before the card is fully inset; the gallery's tray and button sit at that bottom. */
    private const val EXPAND_DP = 128f

    /** WhatsApp's own popup tiles are this size. */
    private const val TILE_DP = 54f

    /** The stock pill's height, the least a tile shrinks to. */
    private const val PILL_DP = 32f

    /** Everything in the card but the two tile edges: handle, spacers, labels, gap and a strip of photos. */
    private const val CARD_REST_DP = 124f

    /** On a phone WhatsApp opens the sheet at least this share of the window high. */
    private const val PEEK_FLOOR = 0.3f

    /** How far the sheet rises as it opens: a short slide with a fade, not its own height. */
    private const val RISE_DP = 24f

    /** Material's emphasized decelerate: quick off the mark and a long settle. */
    private val riseCurve = PathInterpolator(0.05f, 0.7f, 0.1f, 1f)

    private val cardTag = tagKey("wathemer-sheet-card")

    private val tileTag = tagKey("wathemer-sheet-tile")

    private val scratch = Rect()

    private val hookedRoots = HashSet<Class<*>>()

    /** True from a touch that began outside the card until its last event, so the whole gesture is dropped. */
    private var stripGesture = false

    private var stripHit = false

    /** The card twice over: the pane takes the host's pixels, the clip takes the panel's, read back from here so nothing is written twice. */
    private class Card {
        var x = 0
        var y = 0
        var w = 0
        var h = 0
        var end = 0
        var radius = 0f
        var left = 0
        var top = 0
        var right = 0
        var bottom = 0
        var aLeft = 0
        var aTop = 0
        var aRight = 0
        var aBottom = 0
        var aRadius = 0f
        var live = false
        var announced = false

        /** True while the panel shows, so the rise starts on the frame the sheet appears. */
        var shown = false
        var rise: Rise? = null

        /** True when the clip differs from the one the outline last held. */
        fun clip(): Boolean {
            if (aLeft == left && aTop == top && aRight == right && aBottom == bottom && abs(aRadius - radius) <= 0.5f) return false
            aLeft = left
            aTop = top
            aRight = right
            aBottom = bottom
            aRadius = radius
            return true
        }

        /** True for a point of the panel that is not the card: the strips and the wedges its corners leave. */
        fun outside(px: Float, py: Float): Boolean {
            if (!live || aRight <= aLeft || aBottom <= aTop) return false
            if (px < aLeft || px > aRight || py < aTop || py > aBottom) return true
            val cx = if (px < aLeft + aRadius) aLeft + aRadius else if (px > aRight - aRadius) aRight - aRadius else px
            val cy = if (py < aTop + aRadius) aTop + aRadius else if (py > aBottom - aRadius) aBottom - aRadius else py
            val dx = px - cx
            val dy = py - cy
            return dx * dx + dy * dy > aRadius * aRadius
        }
    }

    /** The slide up as the sheet opens; the content's fade follows the glass's own forming when Assemble is on, else the slide's clock. Transforms only. */
    private class Rise(private val panel: View, private val glass: GlassView) : AnimatorListenerAdapter(), ValueAnimator.AnimatorUpdateListener {
        private val clock = ValueAnimator.ofFloat(0f, 1f).apply {
            interpolator = riseCurve
            addUpdateListener(this@Rise)
            addListener(this@Rise)
        }
        private var root: View? = null
        private var distance = 0f
        private var forms = false

        fun start() {
            if (!ValueAnimator.areAnimatorsEnabled()) return
            // Over the keyboard WhatsApp animates the sheet root itself, and a rise would fight it for translationY.
            if (panel.rootWindowInsets?.isVisible(WindowInsets.Type.ime()) == true) return
            val sheet = panel.parent as? View ?: return
            val ms = panel.resources.getInteger(android.R.integer.config_shortAnimTime).toLong()
            root = sheet
            distance = panel.dp(RISE_DP)
            forms = GlassView.assembleOnAppear
            clock.duration = ms
            // With Assemble on the glass forms on a clock of its own, which also replaces the pane's first appear instead of running beside it.
            if (forms) {
                glass.setMaterialize(0f)
                glass.materializeTo(1f, ms)
            }
            clock.start()
            HookLog.hit("glass/attachRise")
        }

        fun stop() = clock.cancel()

        override fun onAnimationUpdate(animation: ValueAnimator) = move(animation.animatedFraction)

        override fun onAnimationEnd(animation: Animator) {
            root?.let {
                it.translationY = 0f
                it.alpha = 1f
            }
            root = null
            glass.translationY = 0f
            if (forms) glass.materializeTo(1f, 0L)
        }

        private fun move(fraction: Float) {
            val ty = (1f - fraction) * distance
            root?.let {
                it.translationY = ty
                // With Assemble on the content follows the glass's own forming, so the two arrive together.
                it.alpha = if (forms) glass.materialized else fraction
            }
            glass.translationY = ty
        }
    }

    /** A pure function of the card's own fields, so an invalidate is needed only when [Card.clip] says so. */
    private object CardOutline : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            val c = view.getTag(cardTag) as? Card
            if (c == null || c.aRight <= c.aLeft || c.aBottom <= c.aTop) {
                outline.setRect(0, 0, view.width, view.height)
            } else {
                outline.setRoundRect(c.aLeft, c.aTop, c.aRight, c.aBottom, c.aRadius)
            }
        }
    }

    /** After panelGlass's own handler for the same id, so the pane already exists when the card arms. */
    fun install(res: Resources, pkg: String) {
        val panelId = res.waId("media_picker_popup_content", pkg)
        if (panelId == 0) {
            HookLog.skip("glass/attachCard", "media_picker_popup_content is no id in this build")
            return
        }
        ViewThemeDispatcher.onId(panelId) { v ->
            runCatching { arm(v) }.onFailure { HookLog.fail("glass/attachCard", it) }
        }
        HookLog.arm("glass/attachCard")
        HookLog.arm("glass/attachRise")
    }

    private fun arm(panel: View) {
        if (panel.getTag(cardTag) != null) return
        // The chat's own sheet only; any other screen hosting this layout keeps its full-width panel.
        if (activityOf(panel)?.javaClass?.name?.endsWith(".Conversation") != true) return
        if (panel.getTag(panelGlassTag) !is GlassView) {
            HookLog.skip("glass/attachCard", "panelGlass made no pane for the sheet")
            return
        }
        panel.setTag(cardTag, Card())
        panel.outlineProvider = CardOutline
        panel.clipToOutline = true
        (panel.parent as? ViewGroup)?.let { root -> runCatching { hookStrips(root) }.onFailure { HookLog.fail("glass/attachStrips", it) } }
    }

    /** Takes over the pane's sync for a card panel; false leaves every other panel to panelGlass, and a card that throws goes back to the full-width panel. */
    fun sync(panel: View, glass: GlassView, host: ViewGroup): Boolean {
        val card = panel.getTag(cardTag) as? Card ?: return false
        return try {
            syncCard(panel, glass, host, card)
            true
        } catch (t: Throwable) {
            card.live = false
            runCatching { card.rise?.stop() }
            panel.setTag(cardTag, null)
            panel.clipToOutline = false
            panel.outlineProvider = ViewOutlineProvider.BACKGROUND
            HookLog.fail("glass/attachCard", t)
            false
        }
    }

    private fun syncCard(panel: View, glass: GlassView, host: ViewGroup, card: Card) {
        val shown = paneShouldShow(panel)
        // The frame the sheet appears starts its rise, and the frame it goes ends one still running.
        if (shown != card.shown) {
            card.shown = shown
            if (shown) (card.rise ?: Rise(panel, glass).also { card.rise = it }).start() else card.rise?.stop()
        }
        val show = shown && place(panel, host, card)
        card.live = show
        val want = if (show) View.VISIBLE else View.GONE
        if (glass.visibility != want) glass.visibility = want
        if (!show) return
        val lp = glass.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        // Both side margins: a right-to-left layout places the pane from its end, so the card would drift by the gap with one.
        if (lp.width != card.w || lp.height != card.h || lp.leftMargin != card.x || lp.rightMargin != card.end || lp.topMargin != card.y) {
            lp.width = card.w
            lp.height = card.h
            lp.leftMargin = card.x
            lp.rightMargin = card.end
            lp.topMargin = card.y
            glass.layoutParams = lp
        }
        if (abs(glass.params.cornerRadius - card.radius) > 0.5f) glass.params.cornerRadius = card.radius
        if (card.clip()) panel.invalidateOutline()
        if (!card.announced) {
            card.announced = true
            HookLog.hit("glass/attachCard")
        }
    }

    /** The card inside the panel's box in both coordinate systems; false while the sheet has no room to show one. */
    private fun place(panel: View, host: ViewGroup, card: Card): Boolean {
        val r = scratch
        r.set(0, 0, panel.width, panel.height)
        if (!host.offsetDescendantRect(panel, r)) return false
        val d = panel.resources.displayMetrics.density
        // 1 while the panel's bottom lies far below the screen (the sheet at its height), 0 once it reaches it (expanded), eased between.
        val f = ((r.bottom - host.height) / (EXPAND_DP * d)).coerceIn(0f, 1f)
        val inset = f * f * (3f - 2f * f)
        val gap = (GAP_DP * d * inset).roundToInt()
        val left = r.left + gap
        val right = r.right - gap
        // The panel runs on below the screen; the card ends the gap above the host's own edge.
        val low = host.height - gap
        if (right <= left || low - r.top < GAP_DP * d) return false
        val radius = (minOf(right - left, low - r.top) * PANEL_RADIUS_FRACTION).coerceIn(panel.dp(16f), panel.dp(PANEL_RADIUS_MAX_DP))
        // Pushed below the screen as the card runs out, the bottom corners leave it and the card ends square.
        val bottom = low + (radius * (1f - inset)).roundToInt()
        card.x = left
        card.y = r.top
        card.w = right - left
        card.h = bottom - r.top
        card.end = host.width - right
        card.radius = radius
        card.left = left - r.left
        card.top = 0
        card.right = right - r.left
        card.bottom = bottom - r.top
        return true
    }

    /** The sheet root's touch method, found from the live root and hooked once per class; the module never names the obfuscated class. */
    private fun hookStrips(root: ViewGroup) {
        if (!hookedRoots.add(root.javaClass)) return
        val m = touchMethod(root.javaClass)
        if (m == null) {
            HookLog.skip("glass/attachStrips", "no touch method below the framework on ${root.javaClass.name}")
            return
        }
        XposedBridge.hookMethod(
            m,
            object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    // Never a throw into WhatsApp's dispatch; a failure leaves the touch as it was.
                    try {
                        val v = param.thisObject as? ViewGroup ?: return
                        val ev = param.args[0] as? MotionEvent ?: return
                        if (swallows(v, ev)) param.result = true
                    } catch (t: Throwable) {
                        stripGesture = false
                        logOnce("attach strips threw: $t")
                    }
                }
            },
        )
        HookLog.arm("glass/attachStrips", "${m.declaringClass.name}.${m.name}")
    }

    private fun touchMethod(cls: Class<*>): Method? {
        var c: Class<*>? = cls
        while (c != null && !c.name.startsWith("android.") && !c.name.startsWith("java.")) {
            val m = runCatching { c.getDeclaredMethod("dispatchTouchEvent", MotionEvent::class.java) }.getOrNull()
            if (m != null) return m
            c = c.superclass
        }
        return null
    }

    /** A touch that begins outside the card is consumed whole, so no tile or photo under the strips fires; one that begins inside is left alone. */
    private fun swallows(root: ViewGroup, ev: MotionEvent): Boolean {
        val panel = root.getChildAt(0) ?: return false
        val card = panel.getTag(cardTag) as? Card ?: return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                stripGesture = card.outside(ev.x - panel.left, ev.y - panel.top)
                if (stripGesture && !stripHit) {
                    stripHit = true
                    HookLog.hit("glass/attachStrips")
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val was = stripGesture
                stripGesture = false
                return was
            }
        }
        return stripGesture
    }

    /** The inline sheet's pill grows to a square once, before its first layout, as far as the smallest peek lets the rows fit. */
    fun squareTile(icon: View) {
        if (icon.getTag(tileTag) != null) return
        icon.setTag(tileTag, true)
        val lp = icon.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        // Only a pill: the popup tiles are square already, and an unknown shape is left as built.
        if (lp.width <= 0 || lp.height <= 0 || lp.width <= lp.height) return
        val edge = edgePx(icon)
        lp.width = edge
        lp.height = edge
        icon.layoutParams = lp
    }

    /** The tile edge in px: the popup's size, less on a window so short that the rows would not fit above the grid. */
    private fun edgePx(icon: View): Int {
        val d = icon.resources.displayMetrics.density
        val rootH = icon.rootView.height
        val floorDp = if (rootH > 0) PEEK_FLOOR * rootH / d else Float.MAX_VALUE
        return (((floorDp - CARD_REST_DP) / 2f).coerceIn(PILL_DP, TILE_DP) * d).roundToInt()
    }

    /** A rounded square for a square tile, the pill for any other shape; ignorePadding because an icon button's padding is glyph space. */
    fun frostTile(icon: View) {
        val square = icon.width > 0 && abs(icon.width - icon.height) <= 1
        frost(icon, allowSquare = true, ignorePadding = true, radiusOverride = if (square) icon.width / 3f else null)
    }
}
