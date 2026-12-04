// iOS style's held tab lens: a touch on the tab bar raises Apple's clear lens, which follows the finger and settles into the pill.
// One observing hook on the nav item class drives it; a release stock would not click is clicked on the tab under the finger.
package com.wathemer.app.hooks.glass

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import com.wathemer.app.glass.GlassView
import com.wathemer.app.glass.IosLensRecipe
import com.wathemer.app.glass.IosRecipe
import com.wathemer.app.glass.NavLensBand
import com.wathemer.app.glass.RectList
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.icons.ColourGlyph
import com.wathemer.app.hooks.waId
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.pow
import kotlin.math.roundToInt

internal object GlassNavLens {

    // ── Apple's tab bar as adaptive_liquid_glass fits it (tab_bar_metrics.dart); dp unless named ──
    private const val PILL_EXTRA_DP = 8f

    private const val ROW_INSET_DP = 4f

    private const val GROW_X_DP = 17.9f

    private const val GROW_Y_DP = 22.6f

    private const val DRAG_DROP_Y_DP = 2.6f

    private const val TRAVEL_NARROW_DP = 11f

    private const val GAIN = 1.06f

    private const val REACH_DP = 7.1f

    private const val MAGNIFY_X = 0.21f

    private const val MAGNIFY_Y = 0.19f

    private const val TAP_MAGNIFY = 0.65f

    private const val TAP_LIFT = 0.93f

    private const val TAP_HOLD_MS = 165L

    private const val DRAG_LIGHT_MS = 300L

    private const val RELIFT_MS = 60L

    private const val PILL_IN_MS = 280L

    /** How far a held lens rests inside the swollen bar's end; the resting pill's inset is the other end of the ramp. */
    private const val END_INSET_HELD_DP = 2.9f

    // The bar's swell while held: each side's growth, the height's, and its lean towards the lens.
    private const val SWELL_X_DP = 7f

    private const val SWELL_Y_DP = 1.65f

    private const val SWELL_LEAN = 0.0067f

    /** Peak white of the light a held lens casts on the bar, and the share of it a drag takes away. */
    private const val GLOW = 0.095f

    private const val DRAG_GLOW_DROP = 0.5f

    /** Extra lens height per side, dp, per dp per second squared of sideways acceleration while dragged. */
    private const val WOBBLE_GAIN = 0.002607f

    // The window around the lens: the largest lens with its wobble room, plus the shader's taps past it.
    private const val POP_PEAK = 1.05f

    private const val WOBBLE_ROOM_DP = 4f

    private const val WINDOW_BAR_ROOM_DP = 13.2f

    private const val WINDOW_SLACK_DP = 2f

    /** Past the round ends, room for the bend's blur taps beyond its reach. */
    private const val END_BLUR_ROOM_DP = 3f

    /** Below the window, room for the light lens's shadow: its drop and three of its sigmas. */
    private const val SHADOW_ROOM_DP = 21f

    /** Spare band on each side, so a window at either end of the bar never leaves it. */
    private const val BAND_SPARE_DP = 24f

    /** Kept off the window's own edges. */
    private const val WINDOW_EDGE_DP = 2f

    // Springs as SwiftUI states them: response in seconds, then damping fraction.
    private val PRESS = floatArrayOf(0.381f, 0.752f)

    private val RELEASE = floatArrayOf(0.27f, 0.55f)

    private val POP = floatArrayOf(0.25f, 0.7f)

    private val ARRIVE = floatArrayOf(0.2f, 1f)

    private val TAP_SETTLE = floatArrayOf(0.35f, 0.7f)

    private val TRAVEL = floatArrayOf(0.355f, 0.9f)

    private val SLIDE = floatArrayOf(0.3f, 0.78f)

    private val FOLLOW = floatArrayOf(0.25f, 1f)

    private val MAGNIFY = floatArrayOf(0.35f, 1f)

    private val LIGHT = floatArrayOf(0.18f, 1f)

    private val DRAG_LIGHT = floatArrayOf(0.3f, 1f)

    private val LIGHT_OFF = floatArrayOf(0.45f, 1f)

    private val SWELL = floatArrayOf(0.32f, 0.6f)

    private val WOBBLE = floatArrayOf(1.159f, 0.499f)

    private const val WOBBLE_STEPS = 4

    // Fixed sub-steps keep the springs alike at any refresh rate; a stalled frame is capped, not flung.
    private const val STEP_MS = 4L

    private const val MAX_CATCHUP_MS = 64L

    /** A lens with no touch for this long is ended, whatever its state says; a still finger sends no moves, so it is long. */
    private const val STUCK_MS = 30_000L

    /** WhatsApp's green, until a selected icon has been read. */
    private const val FALLBACK_TINT = 0xFF21C063.toInt()

    private const val SOLID_ALPHA = 200

    /** A tint leaves every solid pixel the same colour up to rounding; more spread than this is a picture. */
    private const val ONE_COLOUR_SPREAD = 24

    /** [drawnColour]'s answer for an icon of many colours; no average of solid pixels is ever transparent. */
    private const val MANY_COLOURS = 0

    /** Flutter's easeInOut, through the pill's late interval. */
    private val pillInEase = PathInterpolator(0.42f, 0f, 0.58f, 1f)

    /** SwiftUI's spring at mass one; a retarget keeps the velocity, as Flutter's restart from value and velocity does. */
    private class Spring {
        var x = 0f
        var v = 0f
        var target = 0f
        var running = false
        private var k = 0f
        private var c = 0f

        fun to(t: Float, spring: FloatArray) {
            if (instant) {
                snap(t)
                return
            }
            target = t
            val w = (2.0 * Math.PI / spring[0]).toFloat()
            k = w * w
            c = (4.0 * Math.PI * spring[1] / spring[0]).toFloat()
            running = true
        }

        fun snap(value: Float) {
            x = value
            v = 0f
            target = value
            running = false
        }

        fun step(dt: Float) {
            if (!running) return
            v += (-k * (x - target) - c * v) * dt
            x += v * dt
        }

        fun rest(eps: Float, epsV: Float) {
            if (running && abs(x - target) < eps && abs(v) < epsV) snap(target)
        }
    }

    // ── State ──
    private val x = Spring()
    private val p = Spring()
    private val m = Spring()
    private val light = Spring()
    private val swell = Spring()
    private var wobble = 0f
    private var wobbleV = 0f
    private var fingerSlot = -1
    private var following = false
    private var xHop = 0f
    private var held = false
    private var lensUp = false
    private var dragging = false
    private var holdAt = 0L
    private var dragLightAt = 0L
    private var reliftTimerAt = 0L
    private var reliftAt = Float.NaN
    private var arrival = Float.NaN
    private var pendingSettle: ((Long) -> Unit)? = null
    private var pillInStart = 0L
    private var lastFrameMs = 0L
    private var lastTouchMs = 0L
    private var active = false
    private var magnify = 0f
    private var pillOpacity = 1f
    private val lensRect = RectF()

    /** The phone's animations are off (Remove animations): every spring lands at once and nothing wobbles, as in the library. */
    private var instant = false

    /** The held lens has risen fully once, so it keeps its whole bend through an arrival dip. */
    private var lifted = false

    /** The bar's held look for its glass: 0 at rest, 1 held, 2 dragged. */
    var barLight = 0f
        private set

    /** The lens's light on the bar, in screen pixels, and its peak white. */
    var glowX = 0f
        private set
    var glowY = 0f
        private set
    var glowOpacity = 0f
        private set

    /** The lens while it shows, in screen pixels, where the bar's row draws no glyphs. */
    val hole = RectF()
    var holeShown = false
        private set

    /** The pill's share while the lens runs; whole otherwise. */
    val pillAmount: Float get() = if (active) pillOpacity.coerceIn(0f, 1f) else 1f

    private var bandRef: WeakReference<NavLensBand>? = null
    private var density = 1f
    private var touchSlop = 0
    private var iconId = 0
    private var labelsId = 0

    // The tabs in visual order, their centres and the bar, in screen pixels, re-read every frame.
    private val items = ArrayList<WeakReference<View>>()
    private var cx = FloatArray(8)
    private var count = 0
    private var cellW = 0f
    private var barL = 0f
    private var barT = 0f
    private var barR = 0f
    private var barB = 0f
    private val barAt = IntArray(2)
    private val itemAt = IntArray(2)
    private val bandAt = IntArray(2)
    private val hostAt = IntArray(2)
    private val rootAt = IntArray(2)
    private val box = Rect()

    // ── The band ───────────────────────────────────────────────────────────────────────
    /** The lens's band at the top of the Activity's own content frame, the one host drawn after the tab bar; idempotent. */
    fun attachBand(content: ViewGroup) {
        if (!IOS_STYLE) return
        // First, so the bar's row can draw the tabs even when the band cannot attach.
        val pkg = content.context.packageName
        iconId = content.resources.waId("navigation_bar_item_icon_view", pkg)
        labelsId = content.resources.waId("navigation_bar_item_labels_group", pkg)
        // WhatsApp's own frame is also android:id/content; the Activity's frame is found first and holds it.
        val host = content.rootView?.findViewById<View>(android.R.id.content) as? FrameLayout ?: return
        if (host === content || !isAncestorOf(host, content)) return
        val existing = bandRef?.get()
        if (existing != null && existing.parent === host) return
        val night = isNight(content)
        val recipe = if (night) IosLensRecipe.DARK else IosLensRecipe.LIGHT
        val band = NavLensBand(content.context, recipe, if (night) IosRecipe.TAB_BAR_DARK else IosRecipe.TAB_BAR_LIGHT)
        // The frost lens frosts what the bar frosts, the page; the programs bend the bar's own glass with it.
        val source = if (band.optics) content else pagerHolderRef?.get()
        if (source == null) {
            HookLog.skip("glass/navLens", "no page for the frost lens")
            return
        }
        density = content.resources.displayMetrics.density
        touchSlop = ViewConfiguration.get(content.context).scaledTouchSlop
        lensReachDp = recipe.reach
        endReachDp = recipe.endReachDp
        // Apple's light lens casts a shadow on the bar; the dark one none.
        band.shadowed = !night
        band.source = source
        band.underlay = wallpaperUnderlay(source)
        band.onFrame = { frame(AnimationUtils.currentAnimationTimeMillis()) }
        band.ink = { c -> drawInk(c) }
        host.addView(band, FrameLayout.LayoutParams(1, 1))
        bandRef = WeakReference(band)
        reset()
        val kind = if (band.optics) "lens" else "frost"
        HookLog.arm("glass/navLens", kind)
        XposedBridge.log("[$TAG] iOS lens band attached ($kind)")
    }

    private var lensReachDp = 0f

    private var endReachDp = 0f

    /** A new band starts from rest: nothing of a previous window's gesture carries over. */
    private fun reset() {
        touchItem = null
        held = false
        lensUp = false
        dragging = false
        active = false
        holdAt = 0L
        dragLightAt = 0L
        reliftTimerAt = 0L
        reliftAt = Float.NaN
        arrival = Float.NaN
        pendingSettle = null
        pillInStart = 0L
        x.snap(0f)
        p.snap(0f)
        m.snap(0f)
        light.snap(0f)
        swell.snap(0f)
        wobble = 0f
        wobbleV = 0f
        fingerSlot = -1
        lifted = false
        barLight = 0f
        glowOpacity = 0f
        holeShown = false
        swellIosBar(0f, 0f, 0f)
    }

    /** Places the band over the bar with room for the window at either end; writes only when the box moved. */
    private fun syncBand(band: NavLensBand) {
        val host = band.parent as? FrameLayout ?: return
        if (count == 0 || barR <= barL) return
        val d = density
        val barH = barB - barT
        val pillW = cellW + PILL_EXTRA_DP * d
        val contentH = barH - 2f * ROW_INSET_DP * d
        val winW = ceil(pillW + GROW_X_DP * d * POP_PEAK + 2f * (WINDOW_SLACK_DP + endReachDp + END_BLUR_ROOM_DP) * d).toInt()
        val winH = ceil(
            maxOf(contentH + GROW_Y_DP * d * POP_PEAK + 2f * WOBBLE_ROOM_DP * d, barH + WINDOW_BAR_ROOM_DP * d) +
                2f * WINDOW_SLACK_DP * d,
        ).toInt()
        band.winW = winW
        band.winH = winH
        band.barW = (barR - barL).roundToInt()
        band.barH = barH.roundToInt()
        val spare = BAND_SPARE_DP * d
        val left = barL - winW / 2f - spare
        val top = (barT + barB) / 2f - winH / 2f
        host.getLocationOnScreen(hostAt)
        val w = (barR - barL + winW + 2f * spare).roundToInt()
        val bh = winH + if (band.shadowed) (SHADOW_ROOM_DP * d).roundToInt() else 0
        // Margins count from the host's padding box.
        val ml = (left - hostAt[0] - host.paddingLeft).roundToInt()
        val mt = (top - hostAt[1] - host.paddingTop).roundToInt()
        val lp = band.layoutParams as? FrameLayout.LayoutParams ?: return
        if (lp.width == w && lp.height == bh && lp.leftMargin == ml && lp.topMargin == mt) return
        lp.width = w
        lp.height = bh
        lp.leftMargin = ml
        lp.topMargin = mt
        lp.gravity = android.view.Gravity.TOP or android.view.Gravity.START
        band.layoutParams = lp
    }

    // ── Touch ──────────────────────────────────────────────────────────────────────────
    private val hookedClasses = HashSet<Class<*>>()
    private val walkedClasses = HashSet<Class<*>>()
    private var touchItem: WeakReference<View>? = null
    private var downAt = 0L
    private var pointerId = -1
    private var downRawX = 0f
    private var leftItem = false
    private var moved = false
    private var touchHit = false
    private var touchFailed = false

    /** One hook per item class, found by walking up from a live item to the first non-framework declarer; every class is walked once. */
    fun armItem(indicator: View) {
        if (!IOS_STYLE) return
        val item = (indicator.parent as? View)?.parent as? View ?: return
        // Every tab, every refresh: Apple's label size and weight go on before the class is walked once.
        runCatching { GlassNavSize.armItem(item) }
        if (!walkedClasses.add(item.javaClass)) return
        val m = declarer(item.javaClass, "dispatchTouchEvent") ?: declarer(item.javaClass, "onTouchEvent")
        if (m == null) {
            HookLog.skip("glass/navTouch", "no touch method below the framework on ${item.javaClass.name}")
            return
        }
        if (!hookedClasses.add(m.declaringClass)) return
        XposedBridge.hookMethod(
            m,
            object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val v = param.thisObject as? View ?: return
                    val ev = param.args[0] as? MotionEvent ?: return
                    // Observe only: never the result, never a throw into WhatsApp's dispatch.
                    try {
                        onTouch(v, ev)
                    } catch (t: Throwable) {
                        endGesture()
                        if (!touchFailed) {
                            touchFailed = true
                            HookLog.fail("glass/navTouch", t)
                        }
                    }
                }
            },
        )
        HookLog.arm("glass/navTouch", "${m.declaringClass.name}.${m.name}")
    }

    private fun declarer(cls: Class<*>, name: String): Method? {
        var c: Class<*>? = cls
        while (c != null && !c.name.startsWith("android.") && !c.name.startsWith("java.")) {
            val m = runCatching { c.getDeclaredMethod(name, MotionEvent::class.java) }.getOrNull()
            if (m != null) return m
            c = c.superclass
        }
        return null
    }

    private fun onTouch(item: View, ev: MotionEvent) {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!canStart(item, ev)) return
                touchItem = WeakReference(item)
                pointerId = ev.getPointerId(0)
                downRawX = ev.rawX
                leftItem = false
                moved = false
                lastTouchMs = ev.eventTime
                refreshItems(item)
                if (count == 0) {
                    touchItem = null
                    return
                }
                downAt = ev.downTime
                sampleTint()?.let { tint = it }
                if (!touchHit) {
                    touchHit = true
                    HookLog.hit("glass/navTouch")
                }
                muteLongPress(item, ev.downTime)
                bandRef?.get()?.let { syncBand(it) }
                down(toSlots(ev.rawX), ev.eventTime)
                kick()
            }
            MotionEvent.ACTION_MOVE -> {
                if (touchItem?.get() !== item) return
                val i = ev.findPointerIndex(pointerId)
                if (i < 0) return
                lastTouchMs = ev.eventTime
                val rx = ev.getRawX(i)
                val lx = ev.getX(i)
                val ly = ev.getY(i)
                // Out of its own box the release is ours: stock's slop would still click the tab it started on.
                if (lx < 0f || lx >= item.width || ly < 0f || ly >= item.height) leftItem = true
                if (!moved && abs(rx - downRawX) > touchSlop) moved = true
                if (moved) {
                    move(toSlots(rx), ev.eventTime)
                    kick()
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (touchItem?.get() === item && ev.getPointerId(ev.actionIndex) == pointerId) up(item, ev, ev.actionIndex)
            }
            MotionEvent.ACTION_UP -> {
                if (touchItem?.get() === item) up(item, ev, ev.findPointerIndex(pointerId).coerceAtLeast(0))
            }
            MotionEvent.ACTION_CANCEL -> {
                if (touchItem?.get() !== item) return
                // Someone else took the gesture: the lens goes back to the selection and nothing is selected.
                touchItem = null
                release(selectedSlot(), ev.eventTime)
                kick()
            }
        }
    }

    private fun canStart(item: View, ev: MotionEvent): Boolean {
        if (!IOS_STYLE) return false
        val band = bandRef?.get() ?: return false
        if (!band.isAttachedToWindow) return false
        val bar = navBarRef?.get() ?: return false
        if (!bar.isShown || !item.isShown || !item.isEnabled || !isAncestorOf(bar, item)) return false
        val tool = ev.getToolType(0)
        if (tool != MotionEvent.TOOL_TYPE_FINGER && tool != MotionEvent.TOOL_TYPE_STYLUS) return false
        // A gesture still live elsewhere keeps the lens, unless it went silent long ago.
        val live = touchItem?.get()
        return live == null || live === item || ev.eventTime - lastTouchMs > STUCK_MS
    }

    /** At the release: stock clicks only an item still pressed after no long press; any other release is clicked here, one frame on. */
    private fun up(item: View, ev: MotionEvent, i: Int) {
        touchItem = null
        lastTouchMs = ev.eventTime
        val rx = ev.getRawX(i)
        val heldLong = ev.eventTime - ev.downTime >= ViewConfiguration.getLongPressTimeout()
        val slot = nearestSlot(toSlots(rx))
        if (leftItem || heldLong) {
            // Cleared before stock sees the up, a prepress included, so the two paths never both click.
            item.cancelLongPress()
            item.isPressed = false
            val dest = items.getOrNull(slot)?.get()
            if (dest != null && dest.isEnabled && !dest.isSelected) {
                dest.postOnAnimation {
                    if (dest.isAttachedToWindow && dest.isEnabled && !dest.isSelected) dest.performClick()
                }
            }
        }
        release(slot, ev.eventTime)
        kick()
    }

    /** Drops the tab's long press once stock has pressed it, so no tooltip pops over the lens; before the press it would drop the tap too. */
    private fun muteLongPress(item: View, downTime: Long) {
        item.postOnAnimation {
            if (touchItem?.get() !== item || downAt != downTime) return@postOnAnimation
            if (item.isPressed) {
                item.cancelLongPress()
            } else if (SystemClock.uptimeMillis() - downTime < ViewConfiguration.getLongPressTimeout()) {
                muteLongPress(item, downTime)
            }
        }
    }

    private fun kick() {
        bandRef?.get()?.invalidate()
    }

    /** Drops any live gesture and settles the lens where the selection is. */
    private fun endGesture() {
        touchItem = null
        if (held) release(selectedSlot(), lastFrameMs)
    }

    // ── The tabs ───────────────────────────────────────────────────────────────────────
    /** The touched item's siblings of its own class, in screen order; the bar is forced left to right, but order is read, not assumed. */
    private fun refreshItems(item: View) {
        items.clear()
        val menu = item.parent as? ViewGroup ?: return
        val found = ArrayList<View>()
        for (i in 0 until menu.childCount) {
            val c = menu.getChildAt(i) ?: continue
            if (c.javaClass === item.javaClass && c.visibility == View.VISIBLE && c.width > 0) found.add(c)
        }
        found.sortBy { v ->
            v.getLocationOnScreen(itemAt)
            itemAt[0]
        }
        for (v in found) items.add(WeakReference(v))
        measure()
    }

    /** The bar and the tab centres as laid out, without the bar's swell, as the library keeps its lens; false while either is gone. */
    private fun measure(): Boolean {
        val bar = navBarRef?.get() ?: return false
        if (!bar.isAttachedToWindow || bar.width <= 0 || bar.height <= 0) return false
        if (!restLocation(bar, bar, barAt)) return false
        barL = barAt[0].toFloat()
        barT = barAt[1].toFloat()
        barR = barL + bar.width
        barB = barT + bar.height
        if (cx.size < items.size) cx = FloatArray(items.size * 2)
        var n = 0
        var widths = 0f
        for (ref in items) {
            val v = ref.get() ?: continue
            if (!v.isAttachedToWindow || v.width <= 0) continue
            if (!restLocation(bar, v, itemAt)) continue
            cx[n] = itemAt[0] + v.width / 2f
            widths += v.width
            n++
        }
        count = n
        if (n == 0) return false
        cellW = widths / n
        return true
    }

    /** [v]'s top left on screen as WhatsApp's bar lays it out, leaving out the swell put on the bar; false when [v] is not in it. */
    internal fun restLocation(bar: View, v: View, out: IntArray): Boolean {
        var x = 0
        var y = 0
        var c = v
        // Layout offsets, not getLocationOnScreen, up to the bar: that would carry the bar's own scale.
        while (c !== bar) {
            val p = c.parent as? View ?: return false
            x += c.left - p.scrollX
            y += c.top - p.scrollY
            c = p
        }
        val parent = bar.parent as? View ?: return false
        parent.getLocationOnScreen(out)
        out[0] += x + bar.left - parent.scrollX
        out[1] += y + bar.top - parent.scrollY
        return true
    }

    private fun selectedSlot(): Int {
        for (i in items.indices) if (items[i].get()?.isSelected == true) return i
        return 0
    }

    /** Screen x to slots, linear between tab centres and carried on past either end. */
    private fun toSlots(rx: Float): Float {
        val n = count
        if (n <= 1) return 0f
        if (rx <= cx[0]) return (rx - cx[0]) / (cx[1] - cx[0])
        for (i in 0 until n - 1) {
            if (rx <= cx[i + 1]) return i + (rx - cx[i]) / (cx[i + 1] - cx[i])
        }
        return (n - 1) + (rx - cx[n - 1]) / (cx[n - 1] - cx[n - 2])
    }

    /** Slots to screen x, the inverse of [toSlots]. */
    private fun slotX(s: Float): Float {
        val n = count
        if (n <= 1) return cx[0]
        val i = s.toInt().coerceIn(0, n - 2)
        return cx[i] + (s - i) * (cx[i + 1] - cx[i])
    }

    private fun nearestSlot(f: Float): Int = f.roundToInt().coerceIn(0, maxOf(0, count - 1))

    /** Where the lens heads for a finger: ahead of it by the gain, with a little reach past the end tabs. */
    private fun lensTarget(f: Float): Float {
        val n = count
        if (n <= 1) return 0f
        val mid = (n - 1) / 2f
        val pitchDp = (cx[n - 1] - cx[0]) / (n - 1) / density
        val reach = GAIN * mid + REACH_DP / pitchDp
        return mid + (GAIN * (f - mid)).coerceIn(-reach, reach)
    }

    /** The lens centre for slot [s]: on its tab in the middle, eased inside the bar at the end tabs, so the end tabs rest inside as Apple's do. */
    private fun lensCentre(s: Float, w: Float, t: Float): Float {
        val n = count
        val inset = (ROW_INSET_DP + (END_INSET_HELD_DP - ROW_INSET_DP) * t) * density
        // From the bar's ends as it swells and leans now, so a held lens can centre on an end tab as Apple's does.
        val grow = SWELL_X_DP * swell.x * density
        val lean = SWELL_LEAN * (slotX(s) - (barL + barR) / 2f) * swell.x
        val off0 = maxOf(0f, barL - grow + lean + inset + w / 2f - cx[0])
        val offN = minOf(0f, barR + grow + lean - inset - w / 2f - cx[n - 1])
        if (n <= 1) return cx[0] + off0 + offN
        val f0 = (1f - s).coerceAtLeast(0f)
        val fN = (s - (n - 2)).coerceAtLeast(0f)
        return slotX(s) + off0 * f0 + offN * fN
    }

    // ── The gesture (glass_tab_bar.dart _down, _drag, _release, _settle) ───────────────
    private fun down(f: Float, nowMs: Long) {
        instant = !ValueAnimator.areAnimatorsEnabled()
        lifted = false
        if (!active) {
            // From rest the lens grows out of the pill on the selected tab.
            x.snap(selectedSlot().toFloat())
            p.snap(0f)
            m.snap(0f)
            light.snap(0f)
            following = false
            pillInStart = 0L
            lastFrameMs = nowMs
        }
        val wasUp = lensUp
        held = true
        lensUp = true
        cancelPendingRelease()
        cancelRelift()
        holdAt = nowMs + TAP_HOLD_MS
        dragging = false
        dragLightAt = 0L
        // A lens already up keeps its magnification; a new one starts flat, as the library meant and never ran.
        if (!wasUp && p.x <= 0.05f) m.snap(0f)
        m.to(1f, MAGNIFY)
        light.to(1f, LIGHT)
        swell.to(1f, SWELL)
        fingerSlot = nearestSlot(f)
        val target = lensTarget(f)
        val travels = !instant && abs(target - x.x) > 0.5f
        p.to(1f, if (travels) POP else PRESS)
        springX(TRAVEL, target)
        if (travels) reliftAt = target
        active = true
    }

    private fun move(f: Float, nowMs: Long) {
        if (cancelRelift()) p.to(1f, PRESS)
        follow(lensTarget(f))
        val slot = nearestSlot(f)
        if (slot != fingerSlot) {
            fingerSlot = slot
            tick()
        }
        if (!dragging) {
            dragging = true
            dragLightAt = nowMs + DRAG_LIGHT_MS
        }
    }

    /** iOS's selection tick, as the finger crosses onto another tab. */
    private fun tick() {
        val v = touchItem?.get() ?: navBarRef?.get() ?: return
        v.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                HapticFeedbackConstants.SEGMENT_TICK
            } else {
                HapticFeedbackConstants.CLOCK_TICK
            },
        )
    }

    private fun release(slot: Int, nowMs: Long) {
        dragLightAt = 0L
        held = false
        cancelRelift()
        light.to(0f, LIGHT_OFF)
        // The bar holds its swell until the lens settles.
        swell.snap(swell.x)
        // By the clock, not the flag: an up can land after the hold ran out and before a frame cleared it.
        val quick = holdAt != 0L && nowMs < holdAt
        if (quick && !instant) m.to(TAP_MAGNIFY, MAGNIFY)
        val s = slot.toFloat()
        val travelling = abs(x.x - s) > 0.15f
        springX(if (travelling) TRAVEL else SLIDE, s)
        // With animations off the lens has already landed, so nothing waits for it to arrive.
        val moving = travelling && !instant
        when {
            moving && !quick -> arrival = s
            quick -> {
                if (moving) p.to(TAP_LIFT, POP)
                shrink(nowMs) { at ->
                    settle(TAP_SETTLE)
                    if (moving) pillInStart = at
                }
            }
            else -> shrink(nowMs) { settle(RELEASE) }
        }
    }

    private fun settle(spring: FloatArray) {
        lensUp = false
        p.to(0f, spring)
        swell.to(0f, SWELL)
    }

    /** A quick tap's lens stays up its hold from touch-down, then settles wherever it is. */
    private fun shrink(nowMs: Long, settleAt: (Long) -> Unit) {
        if (instant || holdAt == 0L || nowMs >= holdAt) {
            holdAt = 0L
            settleAt(nowMs)
        } else {
            pendingSettle = settleAt
        }
    }

    private fun springX(spring: FloatArray, target: Float) {
        following = false
        xHop = abs(target - x.x)
        x.to(target, spring)
    }

    private fun follow(target: Float) {
        following = true
        x.to(target, FOLLOW)
    }

    private fun cancelRelift(): Boolean {
        val had = reliftTimerAt != 0L
        reliftAt = Float.NaN
        reliftTimerAt = 0L
        return had
    }

    private fun cancelPendingRelease() {
        arrival = Float.NaN
        pendingSettle = null
    }

    /** One while a released lens springs to a tab, easing to nothing over its last tenth of a slot; longer hops travel narrower. */
    private fun travelling(): Float {
        if (following || !x.running) return 0f
        val left = abs(x.target - x.x)
        return xHop.coerceIn(0f, 2f).pow(0.6f) * (left / 0.1f).coerceIn(0f, 1f)
    }

    private fun pillIn(now: Long): Float {
        if (pillInStart == 0L) return 1f
        val v = ((now - pillInStart).toFloat() / PILL_IN_MS).coerceIn(0f, 1f)
        if (v >= 1f) pillInStart = 0L
        return v
    }

    // ── Frames ─────────────────────────────────────────────────────────────────────────
    /** Steps everything once per frame, whichever pre-draw asks first; true while the lens or the pill still moves. */
    private fun frame(now: Long): Boolean {
        if (!active) return false
        if (now == lastFrameMs) return true
        val frameMs = (now - lastFrameMs).coerceIn(1L, MAX_CATCHUP_MS)
        var left = frameMs
        lastFrameMs = now
        val v0 = x.v
        while (left > 0) {
            val stepMs = minOf(left, STEP_MS)
            left -= stepMs
            val dt = stepMs / 1000f
            x.step(dt)
            p.step(dt)
            m.step(dt)
            light.step(dt)
            swell.step(dt)
        }
        x.rest(1e-3f, 1e-2f)
        p.rest(1e-3f, 1e-2f)
        m.rest(1e-3f, 1e-2f)
        light.rest(1e-3f, 1e-2f)
        swell.rest(1e-3f, 1e-2f)
        // Only a dragged lens wobbles, as Apple's does; the oscillator rings down after.
        val dtFrame = frameMs / 1000f
        stepWobble(if (dragging && !instant) (x.v - v0) / dtFrame * (cellW / density) else 0f, dtFrame)
        // A released lens left a hair above nothing would keep drawing over the pill.
        if (!held && !p.running && p.target == 0f) p.snap(0f)

        if (holdAt != 0L && now >= holdAt) {
            holdAt = 0L
            val s = pendingSettle
            pendingSettle = null
            if (!held) s?.invoke(now)
        }
        if (dragLightAt != 0L && now >= dragLightAt) {
            dragLightAt = 0L
            if (held && dragging) light.to(2f, DRAG_LIGHT)
        }
        if (reliftTimerAt != 0L && now >= reliftTimerAt) {
            reliftTimerAt = 0L
            if (held) p.to(1f, PRESS)
        }
        if (!reliftAt.isNaN() && abs(x.x - reliftAt) <= 0.15f) {
            reliftAt = Float.NaN
            if (held) {
                p.to(0f, ARRIVE)
                reliftTimerAt = now + RELIFT_MS
            }
        }
        if (!arrival.isNaN() && abs(x.x - arrival) <= 0.15f) {
            arrival = Float.NaN
            shrink(now) { settle(RELEASE) }
        }
        val bar = navBarRef?.get()
        // The bar left the screen under a finger (search, a recreation): end the gesture rather than strand the lens.
        if (held && (bar == null || !bar.isShown || now - lastTouchMs > STUCK_MS)) endGesture()

        val pillNow = pillIn(now)
        if (!measure()) {
            active = false
            bandRef?.get()?.lensShown = false
            restBar()
            return false
        }
        place(pillNow)
        active = held || lensUp || x.running || p.running || m.running || light.running || pillNow < 1f ||
            holdAt != 0L || dragLightAt != 0L || reliftTimerAt != 0L || !arrival.isNaN() || !reliftAt.isNaN() ||
            swell.running || wobble != 0f
        if (!active) {
            bandRef?.get()?.lensShown = false
            restBar()
        }
        // The bar's own glass shows the lens's light, swell and hole: it follows every frame of it.
        (navGlassRef?.get() as? GlassView)?.noteActivity()
        return true
    }

    /** The lens's height wobbles with its sideways acceleration, a damped oscillator (glass_tab_bar.dart _stepWobble). */
    private fun stepWobble(acceleration: Float, dt: Float) {
        val w = (2.0 * Math.PI / WOBBLE[0]).toFloat()
        val k = w * w
        val c = (4.0 * Math.PI * WOBBLE[1] / WOBBLE[0]).toFloat()
        val h = dt / WOBBLE_STEPS
        for (i in 0 until WOBBLE_STEPS) {
            val a = -k * wobble - c * wobbleV - k * WOBBLE_GAIN * acceleration
            wobbleV += a * h
            wobble += wobbleV * h
        }
        if (!held && !x.running && abs(wobble) < 0.01f && abs(wobbleV) < 0.01f) {
            wobble = 0f
            wobbleV = 0f
        }
    }

    /** The bar back at rest once the lens has gone: no light, no glow, no hole, no swell. */
    private fun restBar() {
        barLight = 0f
        glowOpacity = 0f
        holeShown = false
        swellIosBar(0f, 0f, 0f)
    }

    /** The lens, the pill and the band's window for this frame, from the springs. */
    private fun place(pillNow: Float) {
        val d = density
        val t = p.x.coerceIn(0f, 1f)
        val drag = (light.x - 1f).coerceIn(0f, 1f)
        val tau = travelling()
        val barH = barB - barT
        val pillW = cellW + PILL_EXTRA_DP * d
        val contentH = barH - 2f * ROW_INSET_DP * d
        val growY = (GROW_Y_DP - DRAG_DROP_Y_DP * drag) * d
        val w = (pillW + GROW_X_DP * d * p.x - TRAVEL_NARROW_DP * d * tau * t).coerceAtLeast(1f)
        // The wobble belongs to the held lens: it fades with it, and the window has room for it.
        val wob = wobble.coerceIn(-WOBBLE_ROOM_DP, WOBBLE_ROOM_DP) * t * d
        val h = (contentH + growY * p.x + 2f * wob).coerceAtLeast(1f)
        // The window's own box on screen, not the display width: a floating or split window starts right of the screen's edge.
        val root = navBarRef?.get()?.rootView
        var winL = Float.NEGATIVE_INFINITY
        var winR = Float.POSITIVE_INFINITY
        if (root != null && root.width > 0) {
            root.getLocationOnScreen(rootAt)
            winL = rootAt[0].toFloat()
            winR = winL + root.width
        }
        val edge = WINDOW_EDGE_DP * d
        val lo = winL + w / 2f + edge
        val hi = maxOf(lo, winR - w / 2f - edge)
        val cxL = lensCentre(x.x, w, t).coerceIn(lo, hi)
        val cyL = (barT + barB) / 2f
        lensRect.set(cxL - w / 2f, cyL - h / 2f, cxL + w / 2f, cyL + h / 2f)
        pillOpacity = (1f - maxOf(light.x.coerceIn(0f, 1f), t * tau.coerceIn(0f, 1f))) *
            pillInEase.getInterpolation(((pillNow - 0.48f) / 0.52f).coerceIn(0f, 1f))
        // The tab copy shrinks back with the lens, so the hand-off to the plain tabs never pops.
        magnify = m.x.coerceIn(0f, 1f) * (if (held) 1f else ((p.x - 0.05f) / 0.25f).coerceIn(0f, 1f))

        // What the bar's own glass takes from the lens: its swell, its light and glow, and the lens as a hole in the row.
        val g = swell.x
        swellIosBar(SWELL_X_DP * g * d, SWELL_Y_DP * g * d, SWELL_LEAN * (cxL - (barL + barR) / 2f) * g)
        val lit = light.x
        barLight = lit.coerceAtLeast(0f)
        glowOpacity = GLOW * lit.coerceIn(0f, 1f) * (1f - DRAG_GLOW_DROP * (lit - 1f).coerceIn(0f, 1f))
        glowX = cxL
        glowY = cyL
        val shown = held || lensUp || p.x > 0.05f
        holeShown = shown
        hole.set(lensRect)

        val band = bandRef?.get() ?: return
        syncBand(band)
        band.getLocationOnScreen(bandAt)
        band.lensShown = shown
        band.winLeft = cxL - band.winW / 2f - bandAt[0]
        band.winTop = cyL - band.winH / 2f - bandAt[1]
        band.halfW = w / 2f
        band.halfH = h / 2f
        // Grows in with the lens so a pill-sized lens never rings the page; once risen, a held lens stays fully glass.
        if (held && p.x >= 1f) lifted = true
        band.bend = if (held && lifted) 1f else t
        val overhang = growY * p.x / 2f - ROW_INSET_DP * d
        if (overhang > 0f) {
            val winTopScreen = cyL - band.winH / 2f
            val reach = lensReachDp * d
            band.bandTop = barT - winTopScreen - reach
            band.bandBottom = barB - winTopScreen + reach
        } else {
            // No overhang yet, so nothing is clamped to the bar's band.
            band.bandTop = -1e5f
            band.bandBottom = 1e5f
        }
    }

    // ── The pill hand-off (GlassNavDroplet) ────────────────────────────────────────────
    /** While the lens runs, the iOS pill rides its rect; true when [out] got it. */
    fun drivePill(out: RectList): Boolean {
        frame(AnimationUtils.currentAnimationTimeMillis())
        if (!active) return false
        out.add(lensRect.left, lensRect.top, lensRect.right, lensRect.bottom)
        return true
    }

    /** The pill's last rect left edge, for the droplet's spring to start from. */
    val pillLeft: Float get() = lensRect.left

    /** The pill's tint at the opacity the lens leaves it. */
    fun pillTint(base: Int): Int {
        if (!active) return base
        val a = ((base ushr 24) * pillOpacity.coerceIn(0f, 1f)).roundToInt().coerceIn(0, 255)
        return (a shl 24) or (base and 0x00FFFFFF)
    }

    // ── The tab copy ───────────────────────────────────────────────────────────────────
    private var tint = FALLBACK_TINT
    private var inkTint = 0
    private val inkPaint = Paint()

    /** The bar's swell while the copy draws: a tab's size on screen over its laid-out size. */
    private var inkGrowX = 1f
    private var inkGrowY = 1f

    /** The tabs under the window, each scaled about its own cell, tinted as one layer; photo icons and badges are drawn after, in their own colours. */
    private fun drawInk(c: Canvas) {
        val band = bandRef?.get() ?: return
        if (inkTint != tint || inkPaint.colorFilter == null) {
            inkTint = tint
            inkPaint.colorFilter = PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN)
        }
        band.getLocationOnScreen(bandAt)
        val wl = bandAt[0] + band.winLeft
        val wt = bandAt[1] + band.winTop
        // The copy grows with the bar, as the library's does: each tab is read where the swell has put it.
        val bar = navBarRef?.get()
        inkGrowX = bar?.scaleX ?: 1f
        inkGrowY = bar?.scaleY ?: 1f
        val sx = (1f + MAGNIFY_X * magnify) * inkGrowX
        val sy = (1f + MAGNIFY_Y * magnify) * inkGrowY
        val ww = band.winW.toFloat()
        val save = c.saveLayer(0f, 0f, ww, band.winH.toFloat(), inkPaint)
        try {
            for (ref in items) {
                val item = ref.get() as? ViewGroup ?: continue
                if (!placeItem(c, item, wl, wt, sx, sy, ww)) continue
                drawItemInk(c, item, tinted = true)
                c.restore()
            }
        } finally {
            c.restoreToCount(save)
        }
        for (ref in items) {
            val item = ref.get() as? ViewGroup ?: continue
            if (!placeItem(c, item, wl, wt, sx, sy, ww)) continue
            drawItemInk(c, item, tinted = false)
            c.restore()
        }
    }

    /** Saves and maps [c] into [item]'s own coordinates, magnified about its centre; false, with nothing saved, when it is outside the window. */
    private fun placeItem(c: Canvas, item: View, wl: Float, wt: Float, sx: Float, sy: Float, ww: Float): Boolean {
        if (item.width <= 0 || item.height <= 0) return false
        item.getLocationOnScreen(itemAt)
        val icx = itemAt[0] + item.width * inkGrowX / 2f - wl
        val icy = itemAt[1] + item.height * inkGrowY / 2f - wt
        val half = item.width * sx / 2f
        if (icx + half < 0f || icx - half > ww) return false
        c.save()
        c.translate(icx, icy)
        c.scale(sx, sy)
        c.translate(-item.width / 2f, -item.height / 2f)
        return true
    }

    /** The tinted pass takes a tab's one-colour icon and its labels, the other its many-colour icon and badge; never the icon container, which can hold the tab's ripple. */
    internal fun drawItemInk(c: Canvas, item: ViewGroup, tinted: Boolean) {
        val iconView = item.findViewById<View>(iconId)
        val icon = iconView as? ImageView
        val dr = icon?.drawable
        if (icon != null && dr != null && icon.visibility == View.VISIBLE && isOneColour(icon, dr) == tinted) {
            box.set(0, 0, icon.width, icon.height)
            if (item.offsetDescendantRect(icon, box)) {
                val s = c.save()
                c.translate((box.left + icon.paddingLeft).toFloat(), (box.top + icon.paddingTop).toFloat())
                val mtx = icon.imageMatrix
                if (!mtx.isIdentity) c.concat(mtx)
                GlassNavRow.drawIcon(icon, dr, c)
                c.restoreToCount(s)
            }
        }
        if (tinted) {
            val labels = item.findViewById<View>(labelsId)
            if (labels != null && labels.visibility == View.VISIBLE) {
                box.set(0, 0, labels.width, labels.height)
                if (item.offsetDescendantRect(labels, box)) {
                    val s = c.save()
                    c.translate(box.left.toFloat(), box.top.toFloat())
                    labels.draw(c)
                    c.restoreToCount(s)
                }
            }
        } else if (iconView != null) {
            val badge = badgeFor(iconView) ?: return
            box.set(0, 0, iconView.width, iconView.height)
            if (item.offsetDescendantRect(iconView, box)) {
                val s = c.save()
                c.translate(box.left.toFloat(), box.top.toFloat())
                badge.draw(c)
                c.restoreToCount(s)
            }
        }
    }

    /** Whether each icon state draws in one colour, read once per state's drawable. */
    private val oneColour = WeakHashMap<Drawable, Boolean>()

    /** A tinted icon draws in one colour; a photo, a coloured logo or a colour pack glyph keeps its own colours in the lens, as it does in the bar. */
    internal fun isOneColour(icon: ImageView, dr: Drawable): Boolean =
        oneColour.getOrPut(dr.current) { drawnColour(icon, dr) != MANY_COLOURS }

    /** [icon]'s colour as drawn when it is one colour; null for a picture or an unreadable icon. */
    internal fun oneColourOf(icon: ImageView, dr: Drawable): Int? = drawnColour(icon, dr)?.takeIf { it != MANY_COLOURS }

    /** The selected icon's colour as drawn, so the lens takes WhatsApp's green or the user's own tab colour; null keeps the last. */
    private fun sampleTint(): Int? {
        val sel = items.getOrNull(selectedSlot())?.get() as? ViewGroup ?: return null
        val icon = sel.findViewById<View>(iconId) as? ImageView ?: return null
        val dr = icon.drawable ?: return null
        return drawnColour(icon, dr)?.takeIf { it != MANY_COLOURS }
    }

    /** [icon]'s drawable rendered as it draws: the colour of its solid pixels, [MANY_COLOURS] when they differ, null when unreadable. */
    private fun drawnColour(icon: ImageView, dr: Drawable): Int? {
        // Named, not sampled: a soft colour glyph can pass for one colour, and the lens would then fill its shape with the tint.
        if (dr.current is ColourGlyph) return MANY_COLOURS
        val w = icon.width
        val h = icon.height
        if (w <= 0 || h <= 0) return null
        val bmp = runCatching { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }.getOrNull() ?: return null
        try {
            val c = Canvas(bmp)
            c.translate(icon.paddingLeft.toFloat(), icon.paddingTop.toFloat())
            val mtx = icon.imageMatrix
            if (!mtx.isIdentity) c.concat(mtx)
            GlassNavRow.drawIcon(icon, dr, c)
            val px = IntArray(w * h)
            bmp.getPixels(px, 0, w, 0, 0, w, h)
            var r = 0L
            var g = 0L
            var b = 0L
            var n = 0
            var loR = 255
            var hiR = 0
            var loG = 255
            var hiG = 0
            var loB = 255
            var hiB = 0
            for (v in px) {
                // Solid pixels only: faint rim pixels come back unpremultiplied and rounded off.
                if (Color.alpha(v) < SOLID_ALPHA) continue
                val cr = Color.red(v)
                val cg = Color.green(v)
                val cb = Color.blue(v)
                r += cr
                g += cg
                b += cb
                n++
                loR = minOf(loR, cr)
                hiR = maxOf(hiR, cr)
                loG = minOf(loG, cg)
                hiG = maxOf(hiG, cg)
                loB = minOf(loB, cb)
                hiB = maxOf(hiB, cb)
            }
            if (n < 4) return null
            if (hiR - loR > ONE_COLOUR_SPREAD || hiG - loG > ONE_COLOUR_SPREAD || hiB - loB > ONE_COLOUR_SPREAD) return MANY_COLOURS
            return Color.rgb((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
        } finally {
            bmp.recycle()
        }
    }

    // ── The nav badges ─────────────────────────────────────────────────────────────────
    private val badges = WeakHashMap<View, WeakReference<Drawable>>()

    /** A nav badge as its overlay takes it. */
    fun noteBadge(d: Drawable) {
        if (!IOS_STYLE) return
        val v = navBadgeAnchor(d) ?: return
        badges[v] = WeakReference(d)
    }

    /** The tab icon a badge hangs on, found as the WeakReference field that holds one; null for any other drawable. */
    internal fun navBadgeAnchor(d: Drawable): View? {
        val cls = d.javaClass
        if (cls.superclass != Drawable::class.java) return null
        for (f in cls.declaredFields) {
            if (f.type != WeakReference::class.java) continue
            f.isAccessible = true
            val v = (f.get(d) as? WeakReference<*>)?.get() as? View ?: continue
            // Resolved from the anchor itself: a badge can land before the band exists.
            val id = v.resources.waId("navigation_bar_item_icon_view", v.context.packageName)
            if (id != 0 && v.id == id) return v
        }
        return null
    }

    /** A badge still in its overlay and visible; one removed from the overlay loses its callback. */
    private fun badgeFor(icon: View): Drawable? =
        badges[icon]?.get()?.takeIf { it.callback != null && it.isVisible }
}
