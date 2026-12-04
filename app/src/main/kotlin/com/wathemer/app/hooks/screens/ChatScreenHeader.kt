// The chat header's extras: the full bar's bottom edge and the centred contact name.
package com.wathemer.app.hooks.screens

import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.wathemer.app.hooks.glass.chipRim
import com.wathemer.app.hooks.glass.chipRimWidth
import com.wathemer.app.hooks.glass.logOnce
import com.wathemer.app.hooks.glass.offsetDescendantRect
import com.wathemer.app.hooks.glass.tagKey
import com.wathemer.app.hooks.waId
import kotlin.math.abs
import kotlin.math.roundToInt

internal object ChatScreenHeader {

    /** Room kept between a centred line and the call buttons. */
    private const val NAME_EDGE_DP = 4f

    /** On the window's root: the full bar's hairline, one per window, which lives beside the band. */
    private val edgeTag = tagKey("wathemer-chat-bar-edge")

    private var contactId = 0

    private val box = Rect()
    private var unionLeft = 0
    private var unionRight = 0

    /** The full bar's lit lower edge: one hairline along the band's bottom, which no pane has to draw. */
    fun placeEdge(abr: FrameLayout, band: View, solid: Int) {
        val line = chipRimWidth(band).roundToInt().coerceAtLeast(1)
        var edge = abr.getTag(edgeTag) as? View
        if (edge == null || edge.parent !== abr) {
            edge = View(abr.context)
            val fresh = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, line).apply { gravity = Gravity.TOP }
            // Just above the band, so the chat's own content still draws over it.
            abr.addView(edge, abr.indexOfChild(band) + 1, fresh)
            abr.setTag(edgeTag, edge)
        }
        val lp = edge.layoutParams as? FrameLayout.LayoutParams ?: return
        val top = (solid - line).coerceAtLeast(0)
        if (lp.height != line || lp.topMargin != top) {
            lp.height = line
            lp.topMargin = top
            edge.layoutParams = lp
        }
        val colour = chipRim(band)
        if ((edge.background as? ColorDrawable)?.color != colour) edge.setBackgroundColor(colour)
        if (edge.visibility != View.VISIBLE) edge.visibility = View.VISIBLE
        ChatScreen.noteHeader()
    }

    /** Gone while the band is: the recorder covers the chat and a lone hairline would cross it. */
    fun hideEdge(abr: View?) {
        val edge = abr?.getTag(edgeTag) as? View ?: return
        if (edge.visibility != View.GONE) edge.visibility = View.GONE
    }

    /** Centres the name and the status line on the bar, each by its own width, by translation only; the photo stays beside Back. */
    fun centreName(holder: ViewGroup, toolbar: ViewGroup) {
        if (!ChatScreen.centredName()) return
        runCatching { centre(holder, toolbar) }.onFailure { logOnce("chat name centring threw: $it") }
    }

    private fun centre(holder: ViewGroup, toolbar: ViewGroup) {
        if (contactId == 0) contactId = holder.resources.waId("conversation_contact", holder.context.packageName)
        if (contactId == 0) return
        val block = toolbar.findViewById<View>(contactId) as? ViewGroup ?: return
        if (block.width <= 0 || !block.isShown) return
        box.set(0, 0, block.width, block.height)
        if (!holder.offsetDescendantRect(block, box)) return
        // The block spans the room between the photo and the call buttons, so its padded box bounds the line; their side keeps a little air.
        val air = (NAME_EDGE_DP * holder.resources.displayMetrics.density).roundToInt()
        val rtl = holder.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val low = box.left + block.paddingLeft + if (rtl) air else 0
        val high = box.right - block.paddingRight - if (rtl) 0 else air
        val centre = holder.width / 2f
        for (i in 0 until block.childCount) {
            val row = block.getChildAt(i) ?: continue
            if (!row.isShown || row.width <= 0) continue
            shiftRow(holder, row, centre, low, high)
        }
    }

    /** The row's content moves as one unit; a wider line than the room, or an unplaceable one, stays where WhatsApp put it. */
    private fun shiftRow(holder: ViewGroup, row: View, centre: Float, low: Int, high: Int) {
        unionLeft = Int.MAX_VALUE
        unionRight = Int.MIN_VALUE
        eachContent(row) { grow(holder, it) }
        if (unionLeft > unionRight) return
        val lowest = (low - unionLeft).toFloat()
        val highest = (high - unionRight).toFloat()
        val shift = if (highest < lowest) 0f else (centre - (unionLeft + unionRight) / 2f).coerceIn(lowest, highest)
        eachContent(row) { if (abs(it.translationX - shift) > 0.5f) it.translationX = shift }
        if (shift != 0f) ChatScreen.noteName()
    }

    private fun grow(holder: ViewGroup, v: View) {
        box.set(0, 0, v.width, v.height)
        if (!holder.offsetDescendantRect(v, box)) return
        if (box.left < unionLeft) unionLeft = box.left
        if (box.right > unionRight) unionRight = box.right
    }

    /** A plain label is its own content; a row of views gives the shown ones, minus the weighted filler that pushes a row's content to its start. */
    private inline fun eachContent(row: View, action: (View) -> Unit) {
        val group = row as? ViewGroup
        if (group == null) {
            action(row)
            return
        }
        for (i in 0 until group.childCount) {
            val c = group.getChildAt(i) ?: continue
            if (!c.isShown || c.width <= 0) continue
            if (((c.layoutParams as? LinearLayout.LayoutParams)?.weight ?: 0f) > 0f) continue
            action(c)
        }
    }
}
