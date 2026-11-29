// Message info: the message on the wallpaper as in a chat, its receipts on one glass card, Back in a glass circle.
// The screen is a ListView whose header holds the message row; WhatsApp gives that header the chat's own wallpaper.
package com.wathemer.app.hooks.glass

import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.FrameLayout
import android.widget.ImageView
import com.wathemer.app.glass.GlassBubblePane
import com.wathemer.app.glass.GlassParams
import com.wathemer.app.glass.GlassView
import com.wathemer.app.glass.RectList
import com.wathemer.app.hooks.waId
import de.robv.android.xposed.XposedBridge
import java.lang.ref.WeakReference
import kotlin.math.abs

/** Message info's conversation_row_center: its message is a row to the bubble hooks, so its glass learns where it is. */
internal var messageInfoCenterRef: WeakReference<View>? = null

private val messageInfoCardTag = tagKey("wathemer-message-info-card")

private val messageInfoWatchTag = tagKey("wathemer-message-info-watch")

private val messageInfoBackTag = tagKey("wathemer-message-info-back")

private var sectionPlayedId = 0

private var receiptContentId = 0

private var toolbarId = 0

/** Called for every conversation_row_center; only Message info's is dressed. */
internal fun dressMessageInfo(center: View) {
    if (activityOf(center)?.javaClass?.simpleName != "MessageDetailsActivity") return
    val header = center.parent as? ViewGroup ?: return
    // The chat's wallpaper drawable; ours shows through instead, as in the chat.
    clearBg(header, "message info header")
    if (messageInfoCenterRef?.get() !== center) messageInfoCenterRef = WeakReference(center)
    if (center.getTag(messageInfoWatchTag) == null) {
        center.setTag(messageInfoWatchTag, true)
        // A scroll moves the message without re-recording it; its glass has to see the move.
        RowMoveWatch(center as? ViewGroup ?: return).arm()
    }
    val res = center.resources
    val pkg = center.context.packageName
    if (sectionPlayedId == 0) sectionPlayedId = res.waId("section_played", pkg)
    if (receiptContentId == 0) receiptContentId = res.waId("content", pkg)
    if (toolbarId == 0) toolbarId = res.waId("toolbar", pkg)
    var list: View? = header.parent as? View
    while (list != null && list !is AbsListView) list = list.parent as? View
    if (list != null) ensureReceiptCard(list)
    val toolbar = activityOf(center)?.findViewById<ViewGroup>(toolbarId)
    val bar = toolbar?.parent as? ViewGroup
    if (toolbar != null && bar != null && toolbar.getTag(messageInfoBackTag) == null) {
        toolbar.setTag(messageInfoBackTag, true)
        // On the bar's parent: a padding write from the bar's own layout callback is dropped with that pass.
        bar.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            runCatching { syncMessageInfoBack(toolbar) }.onFailure { logOnce("message info back threw: $it") }
        }
        toolbar.post { runCatching { syncMessageInfoBack(toolbar) } }
    }
}

// ── The receipts' card ──────────────────────────────────────────────────────────────────
/** One stamp under the list for every run of receipt boxes, so a group's rows read as one card as they do stock. */
private fun ensureReceiptCard(list: AbsListView) {
    val host = list.parent as? FrameLayout ?: return
    if (host.getTag(messageInfoCardTag) != null) return
    host.setTag(messageInfoCardTag, true)
    val d = host.resources.displayMetrics.density
    val pane = GlassBubblePane(host.context)
    pane.params = GlassParams(d).apply {
        blurRadius = d * BLUR_DP
        cornerRadius = host.dp(CARD_RADIUS_DP)
        refractionEnabled = true
        bevelFraction = BEVEL_FRACTION
        depthRatio = DEPTH_RATIO
        maxDisplacePx = d * DISPLACE_DP
        fresnelStrength = 0.5f
        tintColor = glassTintColor
        ios = iosGlassFor(host)
    }
    pane.tint = { glassTintColor }
    pane.backdrop = { bubbleBackdrop(pane) }
    pane.placement = { bubblePlacement(pane) }
    pane.dim = { 0f }
    pane.rimColor = glassTint(BUBBLE_RIM_ALPHA)
    pane.rimWidth = d
    pane.collect = { out -> collectReceipts(list, out) }
    pane.onGeometryChanged = { markWallpaperGeometryDirty() }
    host.addView(
        pane, 0,
        FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT),
    )
    XposedBridge.log("[$TAG] message info receipts card inserted")
}

private val receiptAt = IntArray(2)

/** Every pass: the boxes lose their stock fill, the header's shadow goes, and touching boxes join into one rect. */
private fun collectReceipts(list: AbsListView, out: RectList) {
    var open = false
    var l = 0f
    var t = 0f
    var r = 0f
    var b = 0f
    for (i in 0 until list.childCount) {
        val row = list.getChildAt(i) ?: continue
        // The strip of shadow under the message, drawn for the stock header's edge.
        if (row is ImageView) {
            if (row.imageAlpha != 0) row.imageAlpha = 0
            continue
        }
        val box = receiptBox(row) ?: continue
        if (!box.isShown || box.width <= 0 || box.height <= 0) continue
        clearBg(box, "message info receipts")
        box.getLocationOnScreen(receiptAt)
        val bl = receiptAt[0].toFloat()
        val bt = receiptAt[1].toFloat()
        val br = bl + box.width
        val bb = bt + box.height
        if (open && abs(bt - b) <= 2f && abs(bl - l) <= 2f && abs(br - r) <= 2f) {
            b = bb
        } else {
            if (open) out.add(l, t, r, b)
            l = bl
            t = bt
            r = br
            b = bb
            open = true
        }
    }
    if (open) out.add(l, t, r, b)
}

/** A row's receipts box: the one-to-one list's container, or a group row's content. */
private fun receiptBox(row: View): View? {
    if (sectionPlayedId != 0) (row.findViewById<View>(sectionPlayedId)?.parent as? View)?.let { return it }
    if (receiptContentId != 0) row.findViewById<View>(receiptContentId)?.let { return it }
    return null
}

// ── Back's circle ──────────────────────────────────────────────────────────────────────
/** A glass circle behind Back, the chat header's size and recipe; the list behind is live, as the message scrolls under it. */
private fun syncMessageInfoBack(toolbar: ViewGroup) {
    val host = toolbar.parent as? FrameLayout ?: return
    val source = (0 until host.childCount).map { host.getChildAt(it) }.firstOrNull { it !== toolbar && it !is GlassView }
    syncHeaderButtons(host, toolbar, source)
}
