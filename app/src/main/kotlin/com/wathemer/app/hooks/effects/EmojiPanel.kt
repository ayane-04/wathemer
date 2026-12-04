// WhatsApp's own emoji, sticker and GIF panel: a sheet inside the chat's coordinator, which no IME inset reports.
package com.wathemer.app.hooks.effects

import android.view.View
import android.view.ViewGroup

/** Finds the panel among the children of the chat's [home] coordinator by either id it can carry, and reads where its top is on screen. */
internal class EmojiPanel(private val home: ViewGroup, private val trayId: Int, private val dynamicId: Int) {

    companion object {
        /** No panel is covering the chat. */
        const val NONE = Int.MAX_VALUE
    }

    private var view: View? = null
    private var count = 0
    private var last: View? = null
    private val loc = IntArray(2)

    /** The panel's view once a look has found it, for the ledger. */
    val found: View? get() = view

    /** Screen y of the panel's top while it is up and laid out, else [NONE]; allocates nothing and looks through the children only when they change. */
    fun top(): Int {
        val v = built() ?: return NONE
        // Hidden, or built and not laid out yet.
        if (!v.isShown || v.height <= 0) return NONE
        // Closed, the sheet is parked at the coordinator's bottom edge and stays in the tree.
        if (v.y >= home.height) return NONE
        v.getLocationOnScreen(loc)
        return loc[1]
    }

    /** WhatsApp builds the panel at its first use and may drop it later; it is added last, so a new last child or a new count means look again. */
    private fun built(): View? {
        val had = view
        if (had != null && had.parent === home) return had
        val n = home.childCount
        val tail = if (n > 0) home.getChildAt(n - 1) else null
        if (had == null && n == count && tail === last) return null
        count = n
        last = tail
        view = null
        var i = n
        while (--i >= 0) {
            val child = home.getChildAt(i)
            val id = child.id
            if (id != View.NO_ID && id != 0 && (id == trayId || id == dynamicId)) {
                view = child
                break
            }
        }
        return view
    }
}

/** Passes a new reading on only once it has held for two reads in a row, so a slide or a drag is applied when it stops and not at every frame of it. */
internal class Settle {
    private var seen = 0

    /** Starts from [value], the reading that was applied without waiting. */
    fun start(value: Int) {
        seen = value
    }

    /** True when [now] differs from the [applied] value and is the same as the read before. */
    fun ready(now: Int, applied: Int): Boolean {
        if (now == applied) {
            seen = now
            return false
        }
        if (now != seen) {
            seen = now
            return false
        }
        return true
    }
}
