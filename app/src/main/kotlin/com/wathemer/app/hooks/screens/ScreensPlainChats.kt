// The Chats options with Liquid Glass off: the home page found by its own ids, the marks' seat, the chip row and the strip's place.
package com.wathemer.app.hooks.screens

import android.app.Application
import android.view.View
import android.view.ViewGroup
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.WaIds
import com.wathemer.app.hooks.dispatch.ViewThemeDispatcher
import com.wathemer.app.hooks.glass.tagKey
import com.wathemer.app.hooks.waId
import com.wathemer.app.util.ChatsPlain
import java.lang.ref.WeakReference

internal object ScreensPlainChats {

    private const val MARKS = "screens/chatsList/plainMarks"

    /** The chats page's coordinator, and the home header that Archived's copy of the layout lacks. */
    private var coordId = 0

    private var headerId = 0

    /** On a coordinator: whether it is the home Chats page, kept once its window could answer. */
    private val homeTag = tagKey("wathemer-plain-chats-home")

    /** On a list: its marks were seated, or a seat was tried. */
    private val marksTag = tagKey("wathemer-plain-chats-marks")

    /** On the chip row: its layout listener is in. */
    private val chipRowTag = tagKey("wathemer-plain-chats-chip-row")

    /** The Updates tab's list, the last one attached; it holds WhatsApp's own word for "My status". */
    private var updates: WeakReference<View>? = null

    /** The page's two ids, resolved once; false while either is missing, and then no home page is found. */
    fun arm(app: Application): Boolean {
        if (coordId == 0) coordId = app.resources.waId("conversations_coordinator_layout", app.packageName)
        if (headerId == 0) headerId = app.resources.waId("header", app.packageName)
        return coordId != 0 && headerId != 0
    }

    /** Without glass no card pass seats the marks and no chip pass dresses the row, so these handlers do. */
    fun install(marks: Boolean, chipRowId: Int) {
        if (marks && coordId != 0) {
            ViewThemeDispatcher.onId(coordId) { v -> (v as? ViewGroup)?.let { seatMarks(it) } }
            HookLog.arm(MARKS)
        }
        if (chipRowId != 0) ViewThemeDispatcher.onId(chipRowId) { v -> (v as? ViewGroup)?.let { dressChips(it) } }
    }

    /** The home Chats page's coordinator [v] sits in, else null: search, Archived and every other screen. */
    fun homePageOf(v: View): ViewGroup? {
        if (coordId == 0) return null
        var p: View? = v
        var hops = 0
        while (p != null && hops < 12) {
            if (p.id == coordId && p is ViewGroup) return if (isHome(p)) p else null
            p = p.parent as? View
            hops++
        }
        return null
    }

    /** Whether [coordinator] is the home Chats page; Archived reuses its layout in a window with no home header. */
    fun isHome(coordinator: View): Boolean {
        (coordinator.getTag(homeTag) as? Boolean)?.let { return it }
        // Asked before its window is whole, the answer would stick wrong.
        if (headerId == 0 || !coordinator.isAttachedToWindow) return false
        val home = coordinator.rootView.findViewById<View>(headerId) != null
        coordinator.setTag(homeTag, home)
        return home
    }

    /** The toolbar's inset moves from the list onto the container, as WhatsApp does for its own strip, so ours sits below the toolbar. */
    fun seatStrip(container: ViewGroup, list: View) {
        val move = ChatsPlain.insetToMove(list.paddingTop, container.paddingTop)
        if (move <= 0) return
        container.setPadding(container.paddingLeft, move, container.paddingRight, container.paddingBottom)
        list.setPadding(list.paddingLeft, 0, list.paddingRight, list.paddingBottom)
    }

    /** Keeps the Updates tab's list as it attaches, so "My status" can be read off it. */
    fun watchUpdates(app: Application) {
        val id = app.resources.waId("updates_list", app.packageName)
        if (id != 0) ViewThemeDispatcher.onId(id) { v -> updates = WeakReference(v) }
    }

    fun updatesList(): View? = updates?.get()

    private fun seatMarks(host: ViewGroup) {
        if (!isHome(host)) return
        val list = listIn(host) ?: return
        if (list.getTag(marksTag) != null) return
        // One attempt per list: a throw would otherwise come back on every attach.
        list.setTag(marksTag, true)
        try {
            ChatsListMarks.seatOver(list)
            HookLog.hit(MARKS, "over the list's own fill")
        } catch (t: Throwable) {
            HookLog.fail(MARKS, t)
            // Glow and Edge bar hide the count, so without their drawing the count comes back.
            ChatsListMarks.abandon()
        }
    }

    /** The row is dressed at attach and on every layout, so a chip that left the capsule comes back whole. */
    private fun dressChips(host: ViewGroup) {
        val dress = Runnable { ChatsListScreen.dressChipRow(host) }
        if (host.getTag(chipRowTag) == null) {
            host.setTag(chipRowTag, true)
            host.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> dress.run() }
        }
        host.post(dress)
    }

    private fun listIn(host: ViewGroup): View? {
        for (i in 0 until host.childCount) {
            val c = host.getChildAt(i)
            if (c is ViewGroup && WaIds.classIs(c, "ConversationsContainer")) return c.findViewById(android.R.id.list)
        }
        return null
    }
}
