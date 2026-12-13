// Search bar at the bottom: WhatsApp's own bar is moved above the tab bar, so its click, hint and glass stay as they are.
package com.wathemer.app.hooks.screens

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Rect
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.glass.ChatsPage
import com.wathemer.app.hooks.glass.applyLifts
import com.wathemer.app.hooks.glass.bottomInset
import com.wathemer.app.hooks.glass.chatsPages
import com.wathemer.app.hooks.glass.contentRef
import com.wathemer.app.hooks.glass.homeBarHeight
import com.wathemer.app.hooks.glass.homeBarTop
import com.wathemer.app.hooks.glass.navHostRef
import com.wathemer.app.hooks.glass.offsetDescendantRect
import com.wathemer.app.hooks.glass.searchInterp
import com.wathemer.app.hooks.glass.tagKey
import com.wathemer.app.hooks.glass.titleTag
import com.wathemer.app.util.ScreenOptions
import java.lang.ref.WeakReference
import kotlin.math.abs
import kotlin.math.roundToInt

internal object ChatsSearchBottom {

    private const val GAP_DP = 8f
    private const val FAB_MS = 220L
    private const val HAND_OFF_SHARE = 0.9f
    private const val QUIET_SLACK_MS = 100L

    var active = false
        private set

    private val shiftTag = tagKey("wathemer-search-bottom-shift")
    private val at = Rect()
    private val loc = IntArray(2)
    private var wantFab = 0
    private var snapFab = false
    private var fabNow = 0
    private var fabTarget = 0
    private var fabAnim: ValueAnimator? = null
    private var seenContent: WeakReference<ViewGroup>? = null
    private var homeAnim: ValueAnimator? = null
    private var quietUntil = 0L
    private var loggedSeated = false
    private var loggedMoved = false

    fun arm() {
        active = ScreenOpts.on(ScreenOptions.SEARCH_POSITION)
        if (active) HookLog.arm("screens/searchBottom")
    }

    /** Opens a pass over the pages, which ends in [end] with what the floating buttons should do. */
    fun begin() {
        if (!active) return
        wantFab = 0
        // A new window starts with its buttons down, whatever the last one left lifted.
        val content = contentRef?.get()
        if (content !== seenContent?.get()) {
            seenContent = content?.let { WeakReference(it) }
            fabAnim?.cancel()
            fabAnim = null
            fabNow = 0
            fabTarget = 0
        }
    }

    /** Moves this page's bar, whose layout place stays under the title, to just above the tab bar and gives its footprint back to the list. */
    fun syncPage(page: ChatsPage, host: ViewGroup, st: HeaderState) {
        if (!active) return
        val bar = page.bar?.get()
        val container = bar?.parent as? ViewGroup
        val content = contentRef?.get()
        val nav = navHostRef?.get()
        val inset = bottomInset
        // A bar that something else has hidden keeps its last size, so it would still hold its room.
        if (bar == null || container == null || content == null || nav == null || inset <= 0 || bar.visibility == View.GONE) {
            release(st, bar)
            return
        }
        // Without the big title the bar's margin is still the header's clearance, and the rows would slide under the toolbar.
        if (container.getTag(titleTag) == null) {
            release(st, bar)
            return
        }
        if (!container.javaClass.name.endsWith("ConversationsContainer")) {
            release(st, bar)
            if (!loggedSeated) {
                loggedSeated = true
                HookLog.skip("screens/searchBottom", "the bar is a row of the list on this build")
            }
            return
        }
        if (nav.parent !== content.parent) {
            release(st, bar)
            if (!loggedMoved) {
                loggedMoved = true
                HookLog.skip("screens/searchBottom", "the tab bar is not where WhatsApp puts it")
            }
            return
        }
        val lp = bar.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        if (bar.height <= 0 || container.height <= 0) return
        val gap = (GAP_DP * bar.resources.displayMetrics.density).roundToInt()
        if (!st.bottomApplied) {
            st.barMargin = lp.bottomMargin
            st.bottomApplied = true
            snapFab = true
            HookLog.hit("screens/searchBottom")
        }
        // The bar's whole footprint comes off the list's way, so the rows start under the title.
        val footprint = -(bar.height + lp.topMargin)
        if (lp.bottomMargin != footprint) {
            lp.bottomMargin = footprint
            bar.layoutParams = lp
        }
        // Kept inside the page, so a stale inset can never put the bar out of reach.
        val top = (container.height - inset - gap - bar.height).coerceIn(0, (container.height - bar.height).coerceAtLeast(0))
        // A page that slides (a pulled status strip) takes the bar along, so its slide comes off to keep the bar on the tab bar.
        val shift = top - bar.top - container.translationY
        val known = bar.getTag(shiftTag) as? Float
        if (known != shift) bar.setTag(shiftTag, shift)
        // Not written while a hand-off glide runs: it reads the tag each frame and lands on it.
        val gliding = homeAnim?.isRunning == true || SystemClock.uptimeMillis() < quietUntil
        if (!gliding && (known != shift || bar.translationY != shift)) bar.translationY = shift
        at.set(0, 0, bar.width, bar.height)
        if (content.offsetDescendantRect(bar, at)) {
            homeBarTop = at.top + shift.roundToInt()
            homeBarHeight = at.height()
        }
        st.extra = bar.height + gap
        // By place, not by shown: while search covers the page the buttons stay where they are.
        if (host.width > 0) {
            host.getLocationInWindow(loc)
            if (abs(loc[0]) < host.width / 2) wantFab = maxOf(wantFab, st.extra)
        }
    }

    /** Puts the bar back where WhatsApp laid it, for a page that stops qualifying. */
    private fun release(st: HeaderState, bar: View?) {
        if (!st.bottomApplied) return
        st.bottomApplied = false
        st.extra = 0
        if (bar == null) return
        (bar.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
            if (lp.bottomMargin != st.barMargin) {
                lp.bottomMargin = st.barMargin
                bar.layoutParams = lp
            }
        }
        bar.translationY = 0f
        bar.setTag(shiftTag, null)
    }

    /** After a throw: this half goes off for the process, and every bar, its list room and the floating buttons are given back. */
    fun stop() {
        active = false
        homeAnim?.cancel()
        homeAnim = null
        for (page in chatsPages.values.toMutableList()) {
            val st = ChatsHeaderScreen.peek(page.host.get() ?: continue) ?: continue
            runCatching { release(st, page.bar?.get()) }
        }
        fabAnim?.cancel()
        fabNow = 0
        fabTarget = 0
        runCatching { applyLifts() }
    }

    /** The floating buttons rise by the bar's room only while a page with its bar down is the one on screen. */
    fun end() {
        if (!active) return
        val want = wantFab
        // The first lift of a window is a seat, not a move.
        val snap = snapFab
        snapFab = false
        if (want == fabTarget) {
            // A glide that stopped short of its target settles there.
            if (fabNow != fabTarget && fabAnim?.isRunning != true) fabNow = fabTarget
            return
        }
        fabTarget = want
        fabAnim?.cancel()
        val content = contentRef?.get()
        if (snap || content == null || !content.isAttachedToWindow) {
            fabNow = want
            runCatching { applyLifts() }
            return
        }
        fabAnim = ValueAnimator.ofInt(fabNow, want).apply {
            duration = FAB_MS
            interpolator = searchInterp
            addUpdateListener {
                fabNow = it.animatedValue as Int
                runCatching { applyLifts() }
            }
            start()
        }
    }

    fun fabExtra(): Int = fabNow

    fun restShift(bar: View): Int = (bar.getTag(shiftTag) as? Float)?.roundToInt() ?: 0

    /** Glides the incoming bar from the field's place to its rest, read each frame; false when the bar is not at the bottom. */
    fun glideHome(bar: View, fieldCenter: Float, durationMs: Long): Boolean {
        if (!active || bar.getTag(shiftTag) !is Float) return false
        val content = contentRef?.get() ?: return false
        at.set(0, 0, bar.width, bar.height)
        if (!content.offsetDescendantRect(bar, at)) return false
        val start = fieldCenter - (at.top + at.height() / 2f)
        homeAnim?.cancel()
        bar.animate().cancel()
        quietUntil = SystemClock.uptimeMillis() + durationMs + QUIET_SLACK_MS
        bar.translationY = start
        val glide = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = durationMs
            interpolator = searchInterp
            addUpdateListener {
                val rest = bar.getTag(shiftTag) as? Float ?: 0f
                bar.translationY = start + (rest - start) * (it.animatedValue as Float)
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    bar.translationY = bar.getTag(shiftTag) as? Float ?: 0f
                    // Not kept: the animator holds the bar, and the bar holds the window's views.
                    if (homeAnim === animation) homeAnim = null
                }
            })
        }
        homeAnim = glide
        glide.start()
        return true
    }

    /** Wide only while the page on screen has its bar down, so a hand-off from any other top bar keeps the stock limit. */
    fun handOffLimit(heightPx: Int): Float = if (active && fabTarget > 0) heightPx * HAND_OFF_SHARE else heightPx / 2f
}
