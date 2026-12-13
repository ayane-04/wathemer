// The info pages' header with glass off: the photo backdrop follows the header's collapse, which the glass header drives otherwise.
package com.wathemer.app.hooks.screens

import android.app.Application
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.FrameLayout
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.dispatch.ViewThemeDispatcher
import com.wathemer.app.hooks.glass.dp
import com.wathemer.app.hooks.glass.logOnce
import com.wathemer.app.hooks.glass.tagKey
import com.wathemer.app.hooks.waId
import com.wathemer.app.util.PlainLook

internal object ScreensPlainInfo {

    private const val NAME = "screens/infoBackdrop/plain"

    /** The collapsed header's height when its bar cannot be read: the bar's size on a phone held upright. */
    private const val BAR_DP = 56f

    /** How far up the tree the backdrop may have to be let out, at most. */
    private const val MAX_HOPS = 12

    /** The two clips a parent was let out of, as the bits of [Header.cleared]. */
    private const val CLIP_CHILDREN = 1

    private const val CLIP_PADDING = 2

    /** On the header: what this driver remembers of it. */
    private val stateKey = tagKey("wathemer-plain-info-header")

    private var photoViewId = 0

    private var toolbarId = 0

    private val at = IntArray(2)

    /** One header: the tallest it has been, its collapsed height, where it last sat in its window, how far the backdrop reaches up from there, and the parents let out for it. */
    private class Header {
        var tallest = 0
        var bar = 0f
        var top = Int.MIN_VALUE
        var lift = 0
        var out = false
        var count = 0
        val parents = arrayOfNulls<ViewGroup>(MAX_HOPS)
        val cleared = IntArray(MAX_HOPS)
    }

    fun install(app: Application) {
        val res = app.resources
        val pkg = app.packageName
        val headerId = res.waId("header", pkg)
        photoViewId = res.waId("collapsing_profile_photo_view", pkg)
        toolbarId = res.waId("toolbar", pkg)
        if (headerId == 0 || photoViewId == 0) {
            HookLog.skip(NAME, "the info header's ids did not resolve")
            return
        }
        ViewThemeDispatcher.onId(headerId) { v -> runCatching { arm(v) }.onFailure { HookLog.fail(NAME, it) } }
        HookLog.arm(NAME)
    }

    private fun arm(v: View) {
        val header = v as? FrameLayout ?: return
        // The id is the home screen's too; the collapsing photo marks an info page, as it does for the glass header.
        if (header.findViewById<View>(photoViewId) == null) return
        if (header.getTag(stateKey) == null) {
            header.setTag(stateKey, Header())
            // The header lays out on every step of its collapse, so this listener sees each one.
            header.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> sync(header) }
            HookLog.hit(NAME)
        }
        sync(header)
    }

    private fun sync(header: FrameLayout) {
        val st = header.getTag(stateKey) as? Header ?: return
        val h = header.height
        if (h <= 0) return
        if (h > st.tallest) st.tallest = h
        if (st.bar <= 0f) st.bar = barOf(header)
        header.getLocationInWindow(at)
        if (at[1] != st.top) {
            st.top = at[1]
            st.lift = PlainLook.reachUp(at[1], statusBarTop(header))
        }
        val shows = try {
            InfoPages.syncBackdrop(header, PlainLook.collapse(st.tallest, h, st.bar), st.lift)
        } catch (t: Throwable) {
            logOnce("info photo backdrop without glass threw: $t")
            false
        }
        // Only while the backdrop runs up into the strip: parents that stop clipping let the list's rows into it too.
        val want = shows && st.lift > 0
        if (want == st.out) return
        if (want) letOut(header, st) else takeIn(header, st)
    }

    /** The height WhatsApp collapses the header to, its bar's minimum, which is taller on a tablet; the backdrop is gone exactly there. */
    private fun barOf(header: ViewGroup): Float {
        val bar = if (toolbarId != 0) header.findViewById<View>(toolbarId) else null
        val min = bar?.minimumHeight ?: 0
        return if (min > 0) min.toFloat() else header.dp(BAR_DP)
    }

    private fun statusBarTop(v: View): Int = v.rootWindowInsets?.getInsets(WindowInsets.Type.statusBars())?.top ?: 0

    /** The backdrop reaches up into the status bar, so every parent up to the one that holds the bar's strip stops cutting it off; what each stopped is kept. */
    private fun letOut(header: View, st: Header) {
        st.out = true
        st.count = 0
        var p = header.parent as? ViewGroup
        while (p != null && st.count < MAX_HOPS) {
            var cleared = 0
            if (p.clipChildren) {
                p.clipChildren = false
                cleared = CLIP_CHILDREN
            }
            if (p.clipToPadding) {
                p.clipToPadding = false
                cleared = cleared or CLIP_PADDING
            }
            st.parents[st.count] = p
            st.cleared[st.count] = cleared
            st.count++
            p.getLocationInWindow(at)
            if (at[1] <= 0) break
            p = p.parent as? ViewGroup
        }
        logOnce("info photo backdrop runs up over the status bar, ${st.count} parents let out")
    }

    /** The backdrop has left the strip, so each parent clips again as it did before [letOut]. */
    private fun takeIn(header: ViewGroup, st: Header) {
        st.out = false
        // WhatsApp's About bubble lets every parent out from the header up; a header that no longer clips means it did, so they stay out.
        val restore = header.clipChildren
        for (i in 0 until st.count) {
            val p = st.parents[i] ?: continue
            st.parents[i] = null
            if (!restore) continue
            if (st.cleared[i] and CLIP_CHILDREN != 0) p.clipChildren = true
            if (st.cleared[i] and CLIP_PADDING != 0) p.clipToPadding = true
        }
        st.count = 0
        logOnce(if (restore) "info photo backdrop left the status bar, its parents clip again" else "info photo backdrop left the status bar, WhatsApp keeps the parents let out")
    }
}
