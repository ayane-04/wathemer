// A plain glass bubble's content keeps the place WhatsApp gives it inside its own body: the glass fills the whole bubble box, which WhatsApp pads unevenly round that body.
package com.wathemer.app.hooks.glass

import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.util.MediaFrameRules
import java.lang.reflect.Method

private const val HIT_CONTENT = "glass/bubbleContent"

/** A bubble padding deeper than this is not read as one. */
private const val CONTENT_PAD_CAP_DP = 24f

/** On a row: the view WhatsApp builds its bubble round, once found. */
private val contentAnchorTag = tagKey("wathemer-content-anchor")

/** On an anchor: how far its row's glass asks the content to move right, as WhatsApp draws the bubble. */
private val contentShiftTag = tagKey("wathemer-content-shift")

/** On an anchor: how far its children sit right of where it last laid them out. */
private val contentMovedTag = tagKey("wathemer-content-moved")

private val contentWatchTag = tagKey("wathemer-content-watch")

/** WhatsApp's own getter for the view a row's bubble is built round, from the first row that has it. */
private var anchorGetter: Method? = null

/** The last row class found without that getter, so it is not looked up again. */
private var anchorMissClass: Class<*>? = null

/** The ledger line for the content shift, once the bubble glass hook is in. */
internal fun armBubbleContent() = HookLog.arm(HIT_CONTENT)

/** How far the content of a row drawn with WhatsApp's [d] moves right, from that drawable's own padding; 0 for one with none or out of range. */
internal fun contentShiftOf(d: Drawable?, density: Float): Int {
    if (d == null) return 0
    val pad = Rect()
    if (!d.getPadding(pad)) return 0
    return MediaFrameRules.contentShift(pad.left, pad.right, (CONTENT_PAD_CAP_DP * density).toInt())
}

/** At each draw of a row's own bubble, before its content draws: the content moves as its glass asks, and its anchor keeps it there through later layouts. */
internal fun placeBubbleContent(row: View, shift: Int, mirrored: Boolean) {
    // Inside the row's draw, where a throw takes the traversal down.
    try {
        // A row that moved before is still visited, so its content can go back.
        if (shift == 0 && row.getTag(contentAnchorTag) == null) return
        val anchor = bubbleAnchorOf(row) ?: return
        val drawn = MediaFrameRules.drawnShift(shift, mirrored)
        if (anchor.getTag(contentShiftTag) != drawn) anchor.setTag(contentShiftTag, drawn)
        if (anchor.getTag(contentWatchTag) == null) {
            anchor.setTag(contentWatchTag, true)
            anchor.addOnLayoutChangeListener(contentListener)
        }
        moveContent(row, anchor)
    } catch (t: Throwable) {
        logOnce("bubble content threw: $t")
    }
}

/** A row's own bubble that is not plain glass asks for no move, so a row it takes over from plain glass puts its content back. */
internal fun keepBubbleContent(row: View) = placeBubbleContent(row, 0, false)

/** The view WhatsApp builds the row's bubble round, through its own getter; null where that cannot be read or is not the row's child. */
private fun bubbleAnchorOf(row: View): ViewGroup? {
    (row.getTag(contentAnchorTag) as? ViewGroup)?.let { if (it.parent === row) return it }
    val m = anchorGetter ?: anchorGetterOf(row) ?: return null
    if (!m.declaringClass.isInstance(row)) return null
    val a = runCatching { m.invoke(row) }.getOrNull() as? ViewGroup ?: return null
    if (a.parent !== row) return null
    row.setTag(contentAnchorTag, a)
    return a
}

/** Looks the getter up on [row]'s class, skipping the class last found without it. */
private fun anchorGetterOf(row: View): Method? {
    val cls = row.javaClass
    if (cls === anchorMissClass) return null
    val m = runCatching { cls.getMethod("getBubbleAnchorView") }.getOrNull()
    if (m == null) {
        anchorMissClass = cls
        logOnce("bubble content: no bubble anchor getter on ${cls.name}")
        return null
    }
    anchorGetter = m
    return m
}

/** Moves the anchor's laid-out children by what is still owed; nothing moves in a row that shows no bubble or whose content the frame keeps. */
private fun moveContent(row: View, anchor: ViewGroup) {
    val drawn = anchor.getTag(contentShiftTag) as? Int ?: 0
    val moves = !isBubblelessRow(row) && !keepsContent(row, anchor)
    val want = MediaFrameRules.contentOffset(drawn, moves)
    val by = want - (anchor.getTag(contentMovedTag) as? Int ?: 0)
    if (by == 0) return
    // A gone child is neither laid out nor drawn, so it keeps the offset it had.
    for (i in 0 until anchor.childCount) {
        val c = anchor.getChildAt(i) ?: continue
        if (c.visibility != View.GONE) c.offsetLeftAndRight(by)
    }
    anchor.setTag(contentMovedTag, want)
    if (want != 0 && !HookLog.isHit(HIT_CONTENT)) HookLog.hit(HIT_CONTENT, "${if (want < 0) "left" else "right"} ${Math.abs(want)} px")
}

/** The anchor has just put its children where WhatsApp lays them, so they move by the whole offset again. */
private val contentListener = View.OnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
    // Inside the row's layout pass, where a throw takes the UI thread down.
    try {
        val anchor = v as? ViewGroup ?: return@OnLayoutChangeListener
        anchor.setTag(contentMovedTag, 0)
        val row = anchor.parent as? View ?: return@OnLayoutChangeListener
        moveContent(row, anchor)
    } catch (t: Throwable) {
        logOnce("bubble content layout threw: $t")
    }
}
