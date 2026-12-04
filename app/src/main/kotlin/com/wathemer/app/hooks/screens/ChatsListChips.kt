// Segmented filter chips: the chips become bare labels in one glass capsule, with a pill that slides to the selected one.
package com.wathemer.app.hooks.screens

import android.animation.ValueAnimator
import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import com.wathemer.app.glass.FrostDrawable
import com.wathemer.app.glass.WallpaperRecord
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.glass.CHIP_ALPHA
import com.wathemer.app.hooks.glass.CHIP_ALPHA_SELECTED
import com.wathemer.app.hooks.glass.IOS_STYLE
import com.wathemer.app.hooks.glass.WAE_FILTERS_TAG
import com.wathemer.app.hooks.glass.chipRim
import com.wathemer.app.hooks.glass.chipRimWidth
import com.wathemer.app.hooks.glass.chipTint
import com.wathemer.app.hooks.glass.frost
import com.wathemer.app.hooks.glass.iosChip
import com.wathemer.app.hooks.glass.iosChipColours
import com.wathemer.app.hooks.glass.isNight
import com.wathemer.app.hooks.glass.searchInterp
import com.wathemer.app.hooks.glass.tagKey
import com.wathemer.app.hooks.glass.wallpaperRecordOf
import com.wathemer.app.hooks.waId
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.util.Arrays
import kotlin.math.roundToInt

internal object ChatsListChips {

    /** Every filter chip's id name but the "+" one, which stays a button of its own. */
    private val CHIP_NAMES = listOf(
        "all", "unread", "favorite", "groups", "archived", "drafts", "locked", "custom_list", "contacts", "channels",
        "communities", "business", "one_on_one", "mentions", "priority", "requests", "invites", "interop", "lead",
        "new_order", "ai_handoff", "ai_responding", "ad_replies",
    )

    /** Room between the capsule's edge and the pill inside it, on every side. */
    private const val CAPSULE_PAD_DP = 3f

    private const val SLIDE_MS = 240L

    /** The most chips one capsule dresses; a longer row stands down. */
    private const val MAX_SEGS = 8

    /** A scan's answers: one capsule's worth, not laid out yet, or a row that has no capsule. */
    private const val SCAN_OK = 0

    private const val SCAN_WAIT = 1

    private const val SCAN_OUT = 2

    private val rowTag = tagKey("wathemer-chats-segmented")

    private val bareTag = tagKey("wathemer-chats-segment-bare")

    /** On a chip: its outline paint's alpha before it was hidden, or [NO_OUTLINE] when it has none. */
    private val outlineTag = tagKey("wathemer-chats-segment-outline")

    /** On a chip: how many looks for an outline paint came back empty. */
    private val outlineTriesTag = tagKey("wathemer-chats-segment-outline-tries")

    private val NO_OUTLINE = Any()

    /** A paint that is not built yet is looked for a few frames, then given up on. */
    private const val OUTLINE_TRIES = 3

    private val outlineFields = HashMap<Class<*>, Field>()

    private val outlineAbsent = HashSet<Class<*>>()

    private var hostId = 0

    private var addId = 0

    private var chipIds = IntArray(0)

    /** True when no card sits behind the chips, so the capsule carries its own blurred wallpaper. */
    private var sampled = false

    /** False stands the option down: the row host's id is the only handle the chips have. */
    fun arm(res: Resources, pkg: String, rowHostId: Int, wallpaperUnderChips: Boolean): Boolean {
        if (rowHostId == 0) {
            HookLog.skip("screens/chatsList/chips", "filter row id missing")
            return false
        }
        hostId = rowHostId
        sampled = wallpaperUnderChips
        addId = res.waId("conversations_filter_debug_view_id_add_list", pkg)
        chipIds = CHIP_NAMES.map { res.waId("conversations_filter_debug_view_id_$it", pkg) }.filter { it != 0 }.sorted().toIntArray()
        if (chipIds.isEmpty()) {
            HookLog.skip("screens/chatsList/chips", "no chip ids resolved")
            return false
        }
        HookLog.arm("screens/chatsList/chips", "${chipIds.size} chip ids")
        return true
    }

    /** True when the row is dressed as one capsule; false leaves it to the pills pass. */
    fun dressRow(host: ViewGroup): Boolean {
        if (host.id != hostId) return false
        var row = host.getTag(rowTag) as? SegmentedChips
        if (row == null) {
            row = SegmentedChips()
            host.setTag(rowTag, row)
            row.arm(host)
        }
        return row.refresh(host)
    }

    /** Watches one chip row every frame while it is attached: a handful of reads, no allocation at rest. */
    private class SegmentedChips : ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {

        private var hostRef: WeakReference<ViewGroup>? = null

        private val segs = arrayOfNulls<View>(MAX_SEGS)

        /** A scan fills this and publishes to [segs] only when it succeeds, so a stand-down never walks a half-written list. */
        private val found = arrayOfNulls<View>(MAX_SEGS)

        private var segCount = 0

        private var add: View? = null

        private var selected: View? = null

        private var capL = 0f

        private var capT = 0f

        private var capR = 0f

        private var capB = 0f

        private var selL = 0f

        private var selT = 0f

        private var selR = 0f

        private var selB = 0f

        private var active = false

        private var observing = false

        private var pills: SegmentedBackground? = null

        private var loggedThrow = false

        private val at = IntArray(2)

        private var lastX = Int.MIN_VALUE

        private var lastY = Int.MIN_VALUE

        fun arm(host: ViewGroup) {
            hostRef = WeakReference(host)
            host.addOnAttachStateChangeListener(this)
            if (host.isAttachedToWindow) attach(host)
        }

        private fun attach(host: View) {
            if (observing) return
            host.viewTreeObserver.addOnPreDrawListener(this)
            observing = true
        }

        override fun onViewAttachedToWindow(v: View) = attach(v)

        override fun onViewDetachedFromWindow(v: View) {
            if (!observing) return
            runCatching { v.viewTreeObserver.removeOnPreDrawListener(this) }
            observing = false
            pills?.stop()
        }

        override fun onPreDraw(): Boolean {
            val host = hostRef?.get() ?: return true
            try {
                step(host)
            } catch (t: Throwable) {
                if (!loggedThrow) {
                    loggedThrow = true
                    HookLog.fail("screens/chatsList/chips", t)
                }
            }
            return true
        }

        /** From the chip pass: scans the row at once, and dresses the "+" chip as a button while the capsule stands. */
        fun refresh(host: ViewGroup): Boolean {
            step(host)
            if (active) {
                add?.let { chip ->
                    showOutline(chip)
                    if (IOS_STYLE) iosChip(chip) else frost(chip, sampled = sampled)
                }
            } else {
                // A chip that left the capsule while hidden comes back through here, so no outline stays off for good.
                for (i in 0 until host.childCount) host.getChildAt(i)?.let { showOutline(it) }
            }
            return active
        }

        private fun step(host: ViewGroup) {
            if (!host.isAttachedToWindow) return
            when (scan(host)) {
                SCAN_WAIT -> return
                SCAN_OUT -> {
                    if (active) standDown(host)
                    return
                }
            }
            if (!active) activate(host)
            // A rebind makes WhatsApp set a chip's own pill back; before the frame is where to undo it.
            for (i in 0 until segCount) {
                val chip = segs[i] ?: continue
                val bare = bareOf(chip)
                if (chip.background !== bare) chip.background = bare
                hideOutline(chip)
            }
            val bg = pills ?: return
            if (host.background !== bg) host.background = bg
            // A capsule over bare wallpaper samples it by screen position, which a scroll moves without a redraw.
            if (sampled && !IOS_STYLE) {
                host.getLocationOnScreen(at)
                if (at[0] != lastX || at[1] != lastY) {
                    lastX = at[0]
                    lastY = at[1]
                    bg.invalidateSelf()
                }
            }
            bg.update(capL, capT, capR, capB, selected != null, selL, selT, selR, selB, selected)
        }

        /** Reads the chips and their boxes into the fields; the answer says whether this row is one capsule's worth. */
        private fun scan(host: ViewGroup): Int {
            if (host.width <= 0 || host.height <= 0) return SCAN_WAIT
            if (underWae(host)) return SCAN_OUT
            if (host.canScrollHorizontally(1) || host.canScrollHorizontally(-1)) return SCAN_OUT
            val pad = CAPSULE_PAD_DP * host.resources.displayMetrics.density
            var n = 0
            var sel: View? = null
            var selAlpha = 0f
            var addChip: View? = null
            var l = Float.MAX_VALUE
            var t = Float.MAX_VALUE
            var r = -Float.MAX_VALUE
            var b = -Float.MAX_VALUE
            var sl = 0f
            var st = 0f
            var sr = 0f
            var sb = 0f
            for (i in 0 until host.childCount) {
                val c = host.getChildAt(i) ?: continue
                if (c.visibility == View.GONE || c.width <= 0) continue
                val id = c.id
                if (addId != 0 && id == addId) {
                    addChip = c
                    continue
                }
                if (Arrays.binarySearch(chipIds, id) < 0) {
                    // Chip-shaped but not one of ours, such as the split switcher: the padded box is wider than tall, as `frost` tests it.
                    if (c.width - c.paddingLeft - c.paddingRight > c.height - c.paddingTop - c.paddingBottom) return SCAN_OUT
                    continue
                }
                if (n == MAX_SEGS) return SCAN_OUT
                found[n++] = c
                // The padded box is the pill the frost draws, so the capsule hugs the same labels.
                val cl = (c.left + c.paddingLeft).toFloat()
                val ct = (c.top + c.paddingTop).toFloat()
                val cr = (c.right - c.paddingRight).toFloat()
                val cb = (c.bottom - c.paddingBottom).toFloat()
                if (cl < l) l = cl
                if (ct < t) t = ct
                if (cr > r) r = cr
                if (cb > b) b = cb
                // Of two selected chips (a change animation's twins) the more opaque is the real one.
                if ((c.isSelected || c.isActivated) && (sel == null || c.alpha >= selAlpha)) {
                    sel = c
                    selAlpha = c.alpha
                    sl = cl
                    st = ct
                    sr = cr
                    sb = cb
                }
            }
            if (n < 2 || r <= l || b <= t) return SCAN_OUT
            for (i in 0 until MAX_SEGS) segs[i] = if (i < n) found[i] else null
            segCount = n
            add = addChip
            selected = sel
            capL = l - pad
            capT = t - pad
            capR = r + pad
            capB = b + pad
            selL = sl
            selT = st
            selR = sr
            selB = sb
            return SCAN_OK
        }

        /** WaEnhancer re-parents the filter row under its own Chats and Groups pill; the capsule leaves it alone. */
        private fun underWae(host: View): Boolean {
            var p: View? = host.parent as? View
            var hops = 0
            while (p != null && hops < 6) {
                if (p.tag == WAE_FILTERS_TAG) return true
                p = p.parent as? View
                hops++
            }
            return false
        }

        private fun bareOf(chip: View): Drawable {
            (chip.getTag(bareTag) as? Drawable)?.let { return it }
            val d = ColorDrawable(Color.TRANSPARENT)
            chip.setTag(bareTag, d)
            return d
        }

        /** A chip strokes its own outline in onDraw, which a bare label must not show while the capsule stands. */
        private fun hideOutline(chip: View) {
            if (chip.getTag(outlineTag) != null) return
            val paint = outlinePaint(chip)
            if (paint == null) {
                val tries = (chip.getTag(outlineTriesTag) as? Int ?: 0) + 1
                if (tries >= OUTLINE_TRIES) chip.setTag(outlineTag, NO_OUTLINE) else chip.setTag(outlineTriesTag, tries)
                return
            }
            chip.setTag(outlineTag, paint.alpha)
            paint.alpha = 0
            chip.invalidate()
        }

        private fun showOutline(chip: View) {
            val held = chip.getTag(outlineTag) ?: return
            chip.setTag(outlineTag, null)
            val saved = held as? Int ?: return
            outlinePaint(chip)?.alpha = saved
            chip.invalidate()
        }

        /** The paint a chip outlines itself with, found by its stroke style because three paints share one type. */
        private fun outlinePaint(chip: View): Paint? {
            val cls = chip.javaClass
            outlineFields[cls]?.let { return it.get(chip) as? Paint }
            if (cls in outlineAbsent) return null
            var unsure = false
            var c: Class<*>? = cls
            while (c != null && c !== View::class.java) {
                for (f in c.declaredFields) {
                    if (!Paint::class.java.isAssignableFrom(f.type)) continue
                    f.isAccessible = true
                    val p = f.get(chip) as? Paint
                    if (p == null) {
                        unsure = true
                        continue
                    }
                    if (p.style == Paint.Style.STROKE) {
                        outlineFields[cls] = f
                        return p
                    }
                }
                c = c.superclass
            }
            if (!unsure) outlineAbsent.add(cls)
            return null
        }

        private fun activate(host: ViewGroup) {
            active = true
            if (pills == null) pills = SegmentedBackground(host)
            HookLog.hit("screens/chatsList/chips", "capsule over $segCount chips")
        }

        /** Back to pills: the capsule goes, and each chip gets its frost again. */
        private fun standDown(host: ViewGroup) {
            active = false
            pills?.let { if (host.background === it) host.background = null }
            pills?.stop()
            for (i in 0 until host.childCount) host.getChildAt(i)?.let { showOutline(it) }
            for (i in 0 until segCount) {
                val chip = segs[i] ?: continue
                if (IOS_STYLE) iosChip(chip) else frost(chip, sampled = sampled)
            }
        }
    }

    /** The capsule and the selected pill, drawn behind the chips as the row's background. */
    private class SegmentedBackground(host: View) : Drawable() {

        private val hostRef = WeakReference(host)

        private val density = host.resources.displayMetrics.density

        private val ios = IOS_STYLE

        private val wallpaper: ((View) -> WallpaperRecord?)? = if (sampled) ({ v: View -> wallpaperRecordOf(v) }) else null

        private val capsule = if (ios) null else frostFor(host, CHIP_ALPHA)

        private val pill = if (ios) null else frostFor(host, CHIP_ALPHA_SELECTED)

        private val iosColours = if (ios) iosChipColours(isNight(host)) else null

        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = maxOf(1f, density)
        }

        private var capL = 0f

        private var capT = 0f

        private var capR = 0f

        private var capB = 0f

        private var pillShown = false

        private var fromL = 0f

        private var fromR = 0f

        private var toL = 0f

        private var toT = 0f

        private var toR = 0f

        private var toB = 0f

        private var progress = 1f

        private var lastSel: View? = null

        private var loggedThrow = false

        private val slide = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = SLIDE_MS
            interpolator = searchInterp
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidateSelf()
            }
        }

        private fun frostFor(host: View, alpha: Int) = FrostDrawable(
            host, wallpaper, 0f, chipTint(host, alpha),
            strokeWidth = chipRimWidth(host), strokeColor = chipRim(host), ignorePadding = true,
        )

        /** Ends a slide where it is going, so a row that comes back after a detach shows the pill in place. */
        fun stop() {
            slide.cancel()
            progress = 1f
        }

        /** Takes the row's boxes; a changed selection slides the pill, a move with no slide running jumps it. */
        fun update(
            newCapL: Float, newCapT: Float, newCapR: Float, newCapB: Float,
            hasSel: Boolean, selL: Float, selT: Float, selR: Float, selB: Float, sel: View?,
        ) {
            var dirty = false
            if (newCapL != capL || newCapT != capT || newCapR != capR || newCapB != capB) {
                capL = newCapL
                capT = newCapT
                capR = newCapR
                capB = newCapB
                dirty = true
            }
            if (hasSel) {
                if (!pillShown || selL != toL || selT != toT || selR != toR || selB != toB) {
                    if (pillShown && sel !== lastSel) {
                        fromL = currentL()
                        fromR = currentR()
                        progress = 0f
                        slide.cancel()
                        slide.start()
                    } else if (pillShown && slide.isRunning) {
                        // The same chip moved while the pill slides to it, as a chip does that animates its width: the pill keeps chasing it.
                    } else {
                        fromL = selL
                        fromR = selR
                        progress = 1f
                        slide.cancel()
                    }
                    toL = selL
                    toT = selT
                    toR = selR
                    toB = selB
                    pillShown = true
                    dirty = true
                }
            } else if (pillShown) {
                pillShown = false
                slide.cancel()
                dirty = true
            }
            lastSel = sel
            if (dirty) invalidateSelf()
        }

        private fun currentL() = fromL + (toL - fromL) * progress

        private fun currentR() = fromR + (toR - fromR) * progress

        override fun draw(canvas: Canvas) {
            val host = hostRef.get() ?: return
            if (capR - capL < 1f || capB - capT < 1f) return
            // Inside the row's draw pass: nothing may escape.
            try {
                if (ios) drawFlat(canvas) else drawGlass(canvas, host)
            } catch (t: Throwable) {
                if (!loggedThrow) {
                    loggedThrow = true
                    HookLog.fail("screens/chatsList/chips", t)
                }
            }
        }

        private fun drawGlass(canvas: Canvas, host: View) {
            val cap = capsule ?: return
            // The tint follows the wallpaper's resolved channel, which can settle after the capsule is built.
            cap.setTintColor(chipTint(host, CHIP_ALPHA))
            cap.setRadius((capB - capT) / 2f)
            cap.setBounds(capL.roundToInt(), capT.roundToInt(), capR.roundToInt(), capB.roundToInt())
            cap.draw(canvas)
            if (!pillShown) return
            val p = pill ?: return
            p.setTintColor(chipTint(host, CHIP_ALPHA_SELECTED))
            p.setRadius((toB - toT) / 2f)
            p.setBounds(currentL().roundToInt(), toT.roundToInt(), currentR().roundToInt(), toB.roundToInt())
            p.draw(canvas)
        }

        private fun drawFlat(canvas: Canvas) {
            val c = iosColours ?: return
            flatRound(canvas, capL, capT, capR, capB, c[0], c[1])
            if (pillShown) flatRound(canvas, currentL(), toT, currentR(), toB, c[3], c[4])
        }

        private fun flatRound(canvas: Canvas, l: Float, t: Float, r: Float, b: Float, fill: Int, line: Int) {
            val radius = (b - t) / 2f
            if (fill ushr 24 != 0) {
                fillPaint.color = fill
                canvas.drawRoundRect(l, t, r, b, radius, radius, fillPaint)
            }
            if (line ushr 24 != 0) {
                val h = linePaint.strokeWidth / 2f
                linePaint.color = line
                canvas.drawRoundRect(l + h, t + h, r - h, b - h, radius - h, radius - h, linePaint)
            }
        }

        override fun setAlpha(alpha: Int) = Unit

        override fun setColorFilter(colorFilter: ColorFilter?) = Unit

        @Deprecated("Deprecated in Drawable", ReplaceWith("PixelFormat.TRANSLUCENT"))
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
}
