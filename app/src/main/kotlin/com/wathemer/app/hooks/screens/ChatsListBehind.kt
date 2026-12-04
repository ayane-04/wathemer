// Seats what the Chats list options draw behind the rows in the list's own background, so the overscroll stretch carries it with the rows.
package com.wathemer.app.hooks.screens

import android.view.View
import android.view.ViewGroup
import com.wathemer.app.glass.GlassView
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.glass.ChatsPage
import com.wathemer.app.hooks.glass.tagKey

internal object ChatsListBehind {

    private val doneTag = tagKey("wathemer-chats-behind")

    /** The list's tag once tiles stand in for the card. */
    private val held = Any()

    private val rootAt = IntArray(2)

    /** Once per list: the tiles with the marks over them, or the marks alone; the card stops drawing only when tiles take its place. */
    fun ensure(page: ChatsPage, card: GlassView, tiles: Boolean, marks: Boolean) {
        val list = page.list?.get() as? ViewGroup ?: return
        if (!list.isAttachedToWindow || list.width <= 0) return
        val done = list.getTag(doneTag)
        if (done != null) {
            // A card made again for the same list is held again.
            if (done === held && card.getTag(ChatsListTiles.tag) == null) ChatsListTiles.hold(card)
            return
        }
        // One attempt per list: a throw would otherwise come back on every layout.
        list.setTag(doneTag, true)
        try {
            if (tiles) {
                val m = if (marks) ChatsListMarks.marksFor(list) else null
                val bg = ChatsListTiles.glassFor(list)
                bg.overlay = m?.let { it::draw }
                bg.collect = { out ->
                    // Whatever replaced the list's background took the tiles with it.
                    if (list.background !== bg) list.background = bg
                    ChatsListTiles.collectRows(list, out)
                    if (m != null && m.collect()) bg.invalidateSelf()
                }
                bg.install()
                list.setTag(doneTag, held)
                ChatsListTiles.hold(card)
                HookLog.hit("screens/chatsList/tiles", "tiles in the list's background")
            } else if (marks) {
                ChatsListMarks.seatAlone(list)
            }
        } catch (t: Throwable) {
            HookLog.fail("screens/chatsList/behind", t)
            // Glow and Bar hide the count, so without their drawing the count comes back.
            if (marks) ChatsListMarks.abandon()
        }
    }

    /** A list more than a page beside its window's own box; the page about to enter keeps its rects, and a split window starts right of the screen's edge. */
    fun beside(list: View, listAt: IntArray): Boolean {
        val root = list.rootView
        root.getLocationOnScreen(rootAt)
        return listAt[0] >= rootAt[0] + 2 * root.width || listAt[0] + list.width <= rootAt[0] - root.width
    }
}
