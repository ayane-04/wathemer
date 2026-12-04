// The Big title's scroll collapse: the title docks beside Back as the list scrolls, and the header's glass comes in behind it.
package com.wathemer.app.hooks.screens

import android.graphics.Rect
import android.graphics.Typeface
import android.os.SystemClock
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ListView
import android.widget.TextView
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.glass.BLUR_DP
import com.wathemer.app.hooks.glass.TOOLBAR_TITLE_SP
import com.wathemer.app.hooks.glass.dp
import com.wathemer.app.hooks.glass.headerBackPaneTag
import com.wathemer.app.hooks.glass.logOnce
import com.wathemer.app.hooks.glass.offsetDescendantRect
import com.wathemer.app.hooks.glass.tagKey
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import kotlin.math.abs

/** One picker window's collapse. */
internal class PickerCollapse(
    private val st: NewChatState,
    private val list: ListView,
    private val listHost: FrameLayout,
    private val block: PickerTitleBlock,
) {
    private val dm = list.resources.displayMetrics
    private val overlay = TextView(list.context)
    private val box = Rect()
    private val copyAt = IntArray(2)
    private val titleAt = IntArray(2)
    private var ready = false
    private var broken = false
    private var reachSkipped = false
    private var mismatchLogged = false
    private var verified = false
    private var bandLogged = false
    private var inSearch = false
    private var fadeAt = 0L
    private var fadeFrom = 0f
    private var waits = 0
    private var dx = 0f
    private var dockMiddle = 0f
    private var middleInBlock = 0f
    private var span = 1f
    private var dockScale = 1f
    private var half = 0f
    private var base = -1
    private var fix: Field? = null

    init {
        (listHost.getTag(OVERLAY_KEY) as? View)?.let { listHost.removeView(it) }
        overlay.apply {
            includeFontPadding = false
            maxLines = 1
            isAccessibilityHeading = true
            visibility = View.INVISIBLE
        }
        listHost.addView(overlay, FrameLayout.LayoutParams(0, 0))
        listHost.setTag(OVERLAY_KEY, overlay)
        // The copy docks above the host's top edge, so the host's parent must not cut it off.
        (listHost.parent as? ViewGroup)?.let { if (it.clipChildren) it.clipChildren = false }
    }

    // ── Per layout pass ──
    /** From the window's layout pass: how far the list runs behind the header, then where the title will travel. */
    fun layout(tb: ViewGroup, searching: Boolean) {
        if (broken) return
        st.searchingNow = searching
        // The copy leaves with the search field or with a list that is off screen, not a frame later.
        if (ready && (searching || !list.isShown)) show(false)
        runCatching { reach() }.onFailure { logOnce("picker list reach threw: $it") }
        if (!searching) aim(tb)
    }

    /** Pulls the list up to the window's top and pads it the same distance, so its rows rest where they did and scroll behind the header. */
    private fun reach() {
        val lp = list.layoutParams as? FrameLayout.LayoutParams ?: return
        if (!listHost.isLaidOut || listHost.height <= 0) return
        // From layout offsets, so a transform running on the window's views while this reads cannot skew it.
        val root = listHost.rootView as? ViewGroup ?: return
        box.set(0, 0, listHost.width, listHost.height)
        if (!root.offsetDescendantRect(listHost, box)) return
        val up = box.top
        if (up <= 0 || up > dm.heightPixels / 2) {
            skipReach { "the list starts ${up}px down its window" }
            return
        }
        if (!switchOffFix()) {
            skipReach { "the list's parent resets its height and could not be told not to" }
            return
        }
        if (base < 0) base = list.paddingTop
        if (lp.topMargin == -up && list.paddingTop == base + up) {
            insetScroller()
            // Logged once when the list does not span its host plus the reach, the one number that says the reach took.
            if (!mismatchLogged && list.isLaidOut && !list.isLayoutRequested && list.height != listHost.height + up) {
                mismatchLogged = true
                logOnce("picker list is ${list.height}px tall under a host of ${listHost.height}px reaching ${up}px")
            }
            return
        }
        val old = list.paddingTop
        val atTop = list.childCount == 0 || (list.firstVisiblePosition == 0 && (list.getChildAt(0)?.top ?: 0) >= old - 2)
        lp.topMargin = -up
        list.layoutParams = lp
        list.setPaddingRelative(list.paddingStart, base + up, list.paddingEnd, list.paddingBottom)
        insetScroller()
        // The list still measures against its old padding here, so the offset is the difference.
        if (atTop && list.adapter != null) list.setSelectionFromTop(0, base + up - old)
        HookLog.hit("$NAME/reach", "the list runs ${up}px behind the header")
    }

    private inline fun skipReach(why: () -> String) {
        if (reachSkipped) return
        reachSkipped = true
        HookLog.skip("$NAME/reach", why())
    }

    /** The stock fast scroller insets itself by the list's padding only in the inside styles, and WhatsApp asks for an outside one. */
    private fun insetScroller() {
        if (list.scrollBarStyle != View.SCROLLBARS_INSIDE_OVERLAY) list.scrollBarStyle = View.SCROLLBARS_INSIDE_OVERLAY
    }

    /** WhatsApp's parent of the list sets the list's height back to its own on every layout; clearing the list it keeps ends that. */
    private fun switchOffFix(): Boolean {
        if (!listHost.javaClass.name.endsWith(FIX_CLASS)) return true
        val f = fix ?: runCatching { listHost.javaClass.getDeclaredField(FIX_FIELD).apply { isAccessible = true } }.getOrNull()
        if (f == null) return false
        fix = f
        if (f.get(listHost) != null) f.set(listHost, null)
        return true
    }

    /** Works out where the title ends up beside Back; if its copy stays unready the picker's plain band comes back after a few passes. */
    private fun aim(tb: ViewGroup) {
        if (place(tb)) {
            waits = 0
            return
        }
        if (block.titleView.width > 0 && waits < NO_READY_PASSES && ++waits == NO_READY_PASSES) {
            st.releaseBand()
            HookLog.skip("$NAME/collapse", "the title's copy was not ready after $NO_READY_PASSES layout passes")
        }
    }

    /** True once the copy is sized to the big title's box and aimed at the dock; a pass that is not there yet answers false. */
    private fun place(tb: ViewGroup): Boolean {
        val title = block.titleView
        val pane = (tb.getTag(headerBackPaneTag) as? WeakReference<*>)?.get() as? View
        if (title.width <= 0 || title.height <= 0 || !listHost.isLaidOut || pane == null || !pane.isShown || pane.width <= 0) return false
        val rtl = list.layoutDirection == View.LAYOUT_DIRECTION_RTL
        // The circle sits in the content frame, which also holds the list's host: layout offsets in that frame, never screen positions.
        box.set(0, 0, listHost.width, listHost.height)
        if (!st.host.offsetDescendantRect(listHost, box)) return false
        val far = if (rtl) pane.left - box.left else pane.right - box.left
        dockMiddle = pane.top + pane.height / 2f - box.top
        val gap = listHost.dp(DOCK_GAP_DP)
        val dockStart = if (rtl) far - gap else far + gap
        val restLeft = list.left + block.left + block.titleLeft()
        val restStart = if (rtl) restLeft + title.width else restLeft
        dx = dockStart - restStart
        middleInBlock = block.titleMiddle()
        span = ((if (base >= 0) base else list.paddingTop) + middleInBlock - dockMiddle).coerceAtLeast(1f)
        val dockPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, TOOLBAR_TITLE_SP, dm)
        dockScale = (dockPx / title.textSize).coerceIn(MIN_DOCK_SCALE, 1f)
        copyLook(title)
        val lp = overlay.layoutParams as? FrameLayout.LayoutParams ?: return false
        val left = restLeft - listHost.paddingLeft
        if (lp.width != title.width || lp.height != title.height || lp.leftMargin != left || lp.topMargin != 0) {
            lp.width = title.width
            lp.height = title.height
            lp.leftMargin = left
            lp.topMargin = 0
            lp.gravity = Gravity.TOP or Gravity.LEFT
            overlay.layoutParams = lp
        }
        val placed = overlay.isLaidOut && !overlay.isLayoutRequested && overlay.width == title.width && overlay.height == title.height
        if (!placed) {
            ready = false
            show(false)
            return false
        }
        val pivotX = if (rtl) overlay.width.toFloat() else 0f
        if (overlay.pivotX != pivotX) overlay.pivotX = pivotX
        half = overlay.height / 2f
        if (overlay.pivotY != half) overlay.pivotY = half
        if (!ready) {
            ready = true
            HookLog.hit("$NAME/collapse", "the big title docks beside Back")
        }
        st.holdBand()
        return true
    }

    /** The copy says and looks as the big title does; it writes only on a change, as each write lays the copy out again. */
    private fun copyLook(title: TextView) {
        val words = title.text
        if (!TextUtils.equals(overlay.text, words)) overlay.text = words.toString()
        if (overlay.textSize != title.textSize) overlay.setTextSize(TypedValue.COMPLEX_UNIT_PX, title.textSize)
        if (overlay.currentTextColor != title.currentTextColor) overlay.setTextColor(title.currentTextColor)
        val face: Typeface? = title.typeface
        if (overlay.typeface !== face) overlay.typeface = face
    }

    // ── Per frame ──
    /** From the picker's pre-draw: the title and the header's glass follow how far the list has scrolled. */
    fun follow() {
        if (!ready || broken) return
        // A layout is pending: the list's numbers still describe the last one.
        if (list.isLayoutRequested) return
        try {
            step()
        } catch (t: Throwable) {
            fail(t)
        }
    }

    private fun step() {
        val searching = st.searchingNow
        val now = SystemClock.uptimeMillis()
        if (searching != inSearch) {
            // The field opening or closing eases the header glass in or out rather than switching it.
            inSearch = searching
            fadeAt = now
            fadeFrom = st.band?.get()?.materialized ?: 0f
        }
        if (searching) {
            show(false)
            drive(eased(1f, now))
            return
        }
        var p = 1f
        var middle = dockMiddle
        if (block.parent === list) {
            p = ((list.paddingTop - block.top) / span).coerceIn(0f, 1f)
            val rowsMiddle = list.top + block.top + middleInBlock
            if (rowsMiddle > middle) middle = rowsMiddle
        }
        // At rest the block's own title draws, so a pull past the top stretches it with the rows.
        show(p > 0f)
        val k = 1f + (dockScale - 1f) * p
        overlay.scaleX = k
        overlay.scaleY = k
        overlay.translationX = dx * p
        overlay.translationY = middle - half
        if (!verified && p == 0f) verify()
        drive(eased(p, now))
    }

    /** The glass's material: [target], or on the way to it for a moment after the search field opened or closed. */
    private fun eased(target: Float, now: Long): Float {
        val t = (now - fadeAt) / SEARCH_FADE_MS.toFloat()
        if (t >= 1f) return target
        return fadeFrom + (target - fadeFrom) * t
    }

    /** Once, at rest: the copy must sit on the title it stands in for, or it is not trusted and the block's own title stays. */
    private fun verify() {
        verified = true
        overlay.getLocationOnScreen(copyAt)
        block.titleView.getLocationOnScreen(titleAt)
        val offX = copyAt[0] - titleAt[0]
        val offY = copyAt[1] - titleAt[1]
        check(abs(offX) <= MATCH_PX && abs(offY) <= MATCH_PX) { "the title's copy sits ${offX}px across and ${offY}px down from the title" }
    }

    /** One of the two titles draws: the copy while the title travels, the block's own at rest and while the search field has the bar. */
    private fun show(copy: Boolean) {
        val own = block.titleView
        val copyWant = if (copy) View.VISIBLE else View.INVISIBLE
        if (overlay.visibility != copyWant) overlay.visibility = copyWant
        val ownWant = if (copy) View.INVISIBLE else View.VISIBLE
        if (own.visibility != ownWant) own.visibility = ownWant
    }

    /** The header's glass comes in as the title docks: none at rest, and the list's rows blurred behind it once the list runs there. */
    private fun drive(m: Float) {
        if (!st.bandHeld) return
        val band = st.band?.get() ?: return
        if (m <= 0.002f) {
            if (band.params.enabled) band.params.enabled = false
            return
        }
        if (!band.params.enabled) band.params.enabled = true
        if (!bandLogged) {
            bandLogged = true
            HookLog.hit("$NAME/band", if (list.top < 0) "blurs the list behind it" else "over the wallpaper only")
        }
        if (list.top < 0) {
            if (band.backdrop !== list) band.backdrop = list
            val blur = listHost.dp(BLUR_DP) * BLUR_BOOST
            if (band.params.blurRadius != blur) band.params.blurRadius = blur
        }
        band.setMaterialize(m)
    }

    private fun fail(t: Throwable) {
        broken = true
        HookLog.fail("$NAME/collapse", t)
        runCatching {
            overlay.visibility = View.INVISIBLE
            block.titleView.visibility = View.VISIBLE
            st.releaseBand()
        }
    }

    private companion object {
        const val NAME = "screens/newChat"
        const val FIX_CLASS = "LayoutIssueFixListViewParentLayout"
        const val FIX_FIELD = "A00"

        /** Room between Back's circle and the docked title. */
        const val DOCK_GAP_DP = 6f

        /** The docked title is never smaller than this fraction of the big one. */
        const val MIN_DOCK_SCALE = 0.3f

        /** The info pages' blur boost: the header's glass is there to bury what slides under it. */
        const val BLUR_BOOST = 1.8f

        /** Layout passes with the title laid out and its copy not ready before the header keeps the picker's plain band. */
        const val NO_READY_PASSES = 12

        /** How long the header glass takes to come in or go out when the search field opens or closes. */
        const val SEARCH_FADE_MS = 150L

        /** How far the copy may sit from the title at rest before it is not trusted. */
        const val MATCH_PX = 2

        /** On the list's host: the one title copy it carries, so a rebuilt list leaves no second one behind. */
        val OVERLAY_KEY = tagKey("wathemer-picker-title-overlay")
    }
}
