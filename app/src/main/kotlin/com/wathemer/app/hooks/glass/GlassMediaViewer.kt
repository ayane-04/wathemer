// The media viewer's top strip and footer as live glass over the photo, its Reply pill frosted on it, and the status viewer's controls on glass; switched off, the stock look stays.
// The media editor's glass is not under the viewer's switch.
package com.wathemer.app.hooks.glass

import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import com.wathemer.app.glass.FrostDrawable
import com.wathemer.app.glass.GlassView
import com.wathemer.app.glass.IosRecipe
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.dispatch.ViewThemeDispatcher
import com.wathemer.app.hooks.waId
import com.wathemer.app.settings.prefs.GlassDefaults
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import kotlin.math.abs
import kotlin.math.roundToInt

/** Read at install with the other glass switches. */
internal var MEDIA_VIEWER = GlassDefaults.MEDIA_VIEWER

/** How far a strip reaches past the screen's edges, where its corners and side bevels are clipped away. */
private const val OVERHANG_DP = 24f

/** WhatsApp's own Reply pill colour, see-through, so the footer's glass shows under it. */
internal const val REPLY_FROST = 0x99202C33.toInt()

private val topPaneTag = tagKey("wathemer-media-top")
private val footerPaneTag = tagKey("wathemer-media-footer")
private val replyFrostTag = tagKey("wathemer-media-reply-frost")
private val replyPadTag = tagKey("wathemer-media-pill-pad")
private val syncTag = tagKey("wathemer-media-sync")

private class MediaIds(
    val layout: Int,
    val container: Int,
    val toolbar: Int,
    val pager: Int,
    val background: Int,
    val footer: Int,
    val pill: Int,
)

internal fun installMediaViewerGlass(res: Resources, pkg: String) {
    installStatusReplyFrost(res, pkg)
    val ids = MediaIds(
        layout = res.waId("media_view_layout", pkg),
        container = res.waId("toolbar_container", pkg),
        toolbar = res.waId("toolbar", pkg),
        pager = res.waId("pager_container", pkg),
        background = res.waId("background", pkg),
        footer = res.waId("footer", pkg),
        pill = res.waId("quick_reactions_reply_container", pkg),
    )
    if (ids.layout == 0 || ids.container == 0 || ids.toolbar == 0 || ids.pager == 0 || ids.footer == 0) {
        XposedBridge.log("[$TAG] media viewer ids missing; its glass stays off")
        HookLog.skip("glass/mediaViewer", "ids missing")
        return
    }
    ViewThemeDispatcher.onId(ids.container) { v ->
        if (insideId(v, ids.layout, 2)) {
            runCatching { (v as? ViewGroup)?.let { armTop(it, ids) } }.onFailure { HookLog.fail("glass/mediaViewer/top", it) }
        }
    }
    // A generic id: only a footer inside the viewer counts, a few levels down through the pager.
    ViewThemeDispatcher.onId(ids.footer) { v ->
        if (insideId(v, ids.layout, 8)) {
            runCatching { armFooter(v, ids) }.onFailure { HookLog.fail("glass/mediaViewer/footer", it) }
        }
    }
    if (ids.pill != 0) {
        ViewThemeDispatcher.onId(ids.pill) { v ->
            if (insideId(v, ids.layout, 14)) {
                runCatching { armPill(v) }.onFailure { HookLog.fail("glass/mediaViewer/pill", it) }
            }
        }
    }
    HookLog.arm("glass/mediaViewer")
}

/** The user's own glass, tint included, as on every other surface. */
private fun newPane(host: View): GlassView = GlassView(host.context).apply {
    params.apply {
        downsample = DOWNSAMPLE
        blurRadius = host.dp(BLUR_DP)
        refractionEnabled = true
        bevelFraction = BEVEL_FRACTION
        depthRatio = DEPTH_RATIO
        maxDisplacePx = host.dp(DISPLACE_DP)
        fresnelStrength = 0.4f
        tintColor = glassTintColor
    }
}

private fun armTop(container: ViewGroup, ids: MediaIds) {
    val layout = ancestorWithId(container, ids.layout) ?: return
    val pager = layout.findViewById<View>(ids.pager) ?: return
    val toolbar = container.findViewById<View>(ids.toolbar) ?: return
    var pane = container.getTag(topPaneTag) as? GlassView
    if (pane == null || pane.parent !== container) {
        pane = newPane(container)
        // Explicit size: the container wraps its children, a MATCH_PARENT pane would take the window.
        container.addView(pane, 0, FrameLayout.LayoutParams(0, 0, Gravity.TOP or Gravity.START))
        container.setTag(topPaneTag, pane)
        // The strip covers the status bar, which sits in the container's padding.
        container.clipToPadding = false
        XposedBridge.log("[$TAG] media viewer top glass inserted")
    }
    val p = pane
    // Resolved on every attach: a rebuilt viewer brings a new pager.
    p.backdrop = pager
    p.underlay = listOfNotNull(layout.findViewById(ids.background))
    p.sourceChanged = pagerPhotoProbe(pager)
    clearBg(container, "media toolbar_container")
    armSync(container) { syncTop(container, toolbar, p); true }
}

private fun syncTop(container: ViewGroup, toolbar: View, pane: GlassView) {
    if (toolbar.height <= 0) return
    val r = container.dp(OVERHANG_DP).toInt()
    val lp = pane.layoutParams as? FrameLayout.LayoutParams ?: return
    // From the toolbar, never from the container that wraps the pane, or each grows the other.
    val w = container.width + 2 * r
    val h = toolbar.bottom + r
    val left = -(container.paddingLeft + r)
    val top = -(container.paddingTop + r)
    if (lp.width != w || lp.height != h || lp.leftMargin != left || lp.topMargin != top) {
        lp.width = w
        lp.height = h
        lp.leftMargin = left
        lp.topMargin = top
        pane.layoutParams = lp
    }
    if (pane.params.cornerRadius != r.toFloat()) pane.params.cornerRadius = r.toFloat()
}

private fun armFooter(footer: View, ids: MediaIds) {
    val page = pageOf(footer, ids.pager) as? FrameLayout ?: run {
        logOnce("media viewer footer: its page is not a FrameLayout; footer stays stock")
        return
    }
    val layer = directChildOf(page, footer) ?: return
    val photo = photoOf(page, layer) ?: run {
        logOnce("media viewer footer: no photo beside it; footer stays stock")
        return
    }
    val layout = ancestorWithId(page, ids.layout) ?: return
    var pane = page.getTag(footerPaneTag) as? GlassView
    if (pane == null || pane.parent !== page) {
        pane = newPane(page).apply { skipOffscreen = true }
        // Just below the footer's layer, so the caption and the Reply bar draw and take touches above it.
        page.addView(pane, page.indexOfChild(layer), FrameLayout.LayoutParams(0, 0, Gravity.TOP or Gravity.START))
        page.setTag(footerPaneTag, pane)
        XposedBridge.log("[$TAG] media viewer footer glass inserted")
    }
    val p = pane
    p.backdrop = photo
    p.underlay = listOfNotNull(layout.findViewById(ids.background))
    p.sourceChanged = photoProbe { photo }
    // One writer for its visibility: the footer's own state, through the sweep.
    bindPane(p, footer, "media footer")
    clearBg(footer, "media footer")
    armSync(page) { syncFooter(page, footer, p); true }
}

private fun syncFooter(page: ViewGroup, footer: View, pane: GlassView) {
    // The viewer is its own Activity, where no other driver runs the sweep, so a pane hidden at attach would stay hidden.
    syncPaneVisibility()
    if (footer.width <= 0 || footer.height <= 0 || !footer.isAttachedToWindow) return
    val box = Rect(0, 0, footer.width, footer.height)
    // Within the page only, never across the pager, whose paging moves pages without a layout pass.
    if (!page.offsetDescendantRect(footer, box)) return
    val r = page.dp(OVERHANG_DP).toInt()
    val lp = pane.layoutParams as? FrameLayout.LayoutParams ?: return
    val w = box.width() + 2 * r
    val h = box.height() + r
    val left = box.left - r
    val top = box.top
    if (lp.width != w || lp.height != h || lp.leftMargin != left || lp.topMargin != top) {
        lp.width = w
        lp.height = h
        lp.leftMargin = left
        lp.topMargin = top
        pane.layoutParams = lp
    }
    if (pane.params.cornerRadius != r.toFloat()) pane.params.cornerRadius = r.toFloat()
    // A sibling inherits nothing, so the fade and slide of the footer and its layer are copied by hand.
    var alpha = 1f
    var tx = 0f
    var ty = 0f
    var v: View? = footer
    while (v != null && v !== page) {
        alpha *= v.alpha
        tx += v.translationX
        ty += v.translationY
        v = v.parent as? View
    }
    if (pane.alpha != alpha) pane.alpha = alpha
    if (pane.translationX != tx) pane.translationX = tx
    if (pane.translationY != ty) pane.translationY = ty
}

private fun armPill(text: View) {
    // Recorded before the nine-patch goes: a padding re-resolve reads any undeclared inset off the background.
    if (text.getTag(replyPadTag) == null) {
        text.setTag(replyPadTag, intArrayOf(text.paddingLeft, text.paddingTop, text.paddingRight, text.paddingBottom))
    }
    // Frost, not a second pane: two panes over one photo blur alike and the pill disappears into the footer.
    val frost = text.getTag(replyFrostTag) as? FrostDrawable ?: FrostDrawable(
        text, null, text.height / 2f, REPLY_FROST,
        strokeWidth = text.dp(1f), strokeColor = Color.argb(CHIP_RIM_ALPHA, 255, 255, 255),
        ignorePadding = true,
    ).also { text.setTag(replyFrostTag, it) }
    forceBg(text, frost, "media reply pill")
    // WhatsApp's grey hint has no contrast on a see-through pill over a busy photo.
    (text as? TextView)?.setTextColor(Color.WHITE)
    armSync(text) { syncPill(text, frost) }
}

private fun syncPill(text: View, frost: FrostDrawable): Boolean {
    // An inset lost to a re-resolve gets the stock one back, and this frame is dropped rather than shown cramped.
    (text.getTag(replyPadTag) as? IntArray)?.let { pad ->
        if (text.paddingLeft != pad[0] || text.paddingTop != pad[1] || text.paddingRight != pad[2] || text.paddingBottom != pad[3]) {
            text.setPadding(pad[0], pad[1], pad[2], pad[3])
            return false
        }
    }
    if (text.height > 0) frost.setRadius(text.height / 2f)
    (text as? TextView)?.let { if (it.currentTextColor != Color.WHITE) it.setTextColor(Color.WHITE) }
    return true
}

private val statusFrostTag = tagKey("wathemer-status-frost")

/** The status viewer's controls as live glass over the media; a page that cannot hold a pane keeps tint and rim. */
private fun installStatusReplyFrost(res: Resources, pkg: String) {
    statusIds = StatusIds(
        res.waId("content_sheet", pkg), res.waId("video_outer_container", pkg), res.waId("video_playback_container_overlay", pkg),
    ).takeIf { it.content != 0 }
    HookLog.arm("glass/statusPane")
    for (n in listOf("reply_bar_background", "status_like_button_container", "status_reshare_button_container_inline")) {
        val id = res.waId(n, pkg)
        if (id == 0) continue
        ViewThemeDispatcher.onId(id) { v ->
            runCatching { armStatusFrost(v, n) }.onFailure { HookLog.fail("glass/statusReply", it) }
        }
    }
    // Your own status's views pill and round buttons; the stubs carry these ids onto the views they inflate.
    for (n in listOf("views_pill", "share_to_facebook", "share_to_instagram", "share_to_foa", "self_viewer_add_status")) {
        val id = res.waId(n, pkg)
        if (id == 0) continue
        ViewThemeDispatcher.onId(id) { v ->
            // Only WhatsApp's dark shape is swapped: a stub, a pill it left bare and the ripple-only labelled button keep what they have.
            if (v.background !is GradientDrawable) return@onId
            runCatching { armStatusFrost(v, n) }.onFailure { HookLog.fail("glass/statusReply", it) }
        }
    }
    // The "See more statuses" card has no id, so it is found through its text column.
    val feedbackTextId = res.waId("text_container", pkg)
    if (feedbackTextId != 0) ViewThemeDispatcher.onId(feedbackTextId) { v ->
        runCatching { armFeedbackCard(v) }.onFailure { HookLog.fail("glass/statusReply", it) }
    }
    // Back and the menu at the top, named through their row: back and menu are generic ids.
    val headerId = res.waId("status_header", pkg)
    val backId = res.waId("back", pkg)
    val menuId = res.waId("menu", pkg)
    if (headerId != 0 && backId != 0 && menuId != 0) ViewThemeDispatcher.onId(headerId) { v ->
        runCatching { armStatusHeader(v, backId, menuId) }.onFailure { HookLog.fail("glass/statusHeader", it) }
    }
}

private const val FEEDBACK_GROUP = "com.whatsapp.ui.coreui.actionfeedback.view.ActionFeedbackViewGroup"

private const val STATUS_VIEWER = "com.whatsapp.status.playback.StatusPlaybackActivity"

/** text_container is shared by four layouts, so only the card two levels up inside the status viewer's feedback group is taken. */
private fun armFeedbackCard(column: View) {
    val card = (column.parent as? View)?.parent as? View ?: return
    if (card.parent?.javaClass?.name != FEEDBACK_GROUP) return
    if (activityOf(card)?.javaClass?.name != STATUS_VIEWER) return
    armStatusFrost(card, "feedback card")
}

private val statusHeaderTag = tagKey("wathemer-status-header")

private val statusHeaderPadTag = tagKey("wathemer-status-header-pad")

/** The status viewer's Back and menu on see-through discs like its Reply bar's buttons. */
private fun armStatusHeader(statusHeader: View, backId: Int, menuId: Int) {
    val bar = statusHeader.parent as? ViewGroup ?: return
    val back = bar.findViewById<View>(backId)?.takeIf { it.parent === bar } ?: return
    val menu = bar.findViewById<View>(menuId)?.takeIf { it.parent === bar } ?: return
    val host = bar.parent as? View ?: return
    if (bar.getTag(statusHeaderTag) != null) return
    bar.setTag(statusHeaderTag, true)
    // From the row's parent: a padding write from the row's own layout callback is dropped with that pass.
    host.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
        runCatching { syncStatusHeader(bar, back, menu) }.onFailure { logOnce("status header discs threw: $it") }
    }
    bar.post { runCatching { syncStatusHeader(bar, back, menu) } }
}

private fun syncStatusHeader(bar: ViewGroup, back: View, menu: View) {
    if (back.width <= 0 || back.height <= 0 || menu.width <= 0 || menu.height <= 0) return
    val size = minOf(back.width, back.height, menu.width, menu.height)
    val half = size / 2f
    val edge = IOS_BACK_EDGE_DP * bar.resources.displayMetrics.density
    val base = bar.getTag(statusHeaderPadTag) as? IntArray
        ?: intArrayOf(bar.paddingStart, bar.paddingEnd).also { bar.setTag(statusHeaderPadTag, it) }
    // Each disc keeps the chat header's margin from its edge; the row's own padding moves Back, the photo and the menu in.
    val start = base[0] + maxOf(0, (edge + half - (base[0] + back.width / 2f)).roundToInt())
    val end = base[1] + maxOf(0, (edge + half - (base[1] + menu.width / 2f)).roundToInt())
    if (bar.paddingStart != start || bar.paddingEnd != end) bar.setPaddingRelative(start, bar.paddingTop, end, bar.paddingBottom)
    for (v in arrayOf(back, menu)) {
        // Where the disc sits in its view, for the pane behind it.
        statusDiscPlace(bar, v, size)?.let { if (!it.contentEquals(v.getTag(statusDiscTag) as? IntArray)) v.setTag(statusDiscTag, it) }
        if (v.getTag(statusFrostTag) != null) continue
        // With a pane behind it the disc keeps only the press ripple; the pane draws the fill and the rim.
        val seat = if (v.getTag(statusDiscTag) != null) statusSeatOf(v) else null
        val frost = FrostDrawable(
            v, null, half, if (seat != null) 0 else REPLY_FROST,
            strokeWidth = if (seat != null) 0f else v.dp(1f), strokeColor = Color.argb(CHIP_RIM_ALPHA, 255, 255, 255),
            ignorePadding = true,
        )
        val disc = glyphDisc(v, size, frost) ?: continue
        v.setTag(statusFrostTag, frost)
        forceBg(v, disc, "status header button")
        if (seat != null) seatStatusPane(v, if (v === back) "back" else "menu", seat, ::statusDiscBox) { tintStatusDisc(v, size) }
    }
}

// ── The status viewer's live panes ─────────────────────────────────────────────────

/** The page's content sheet and the activity's video layers, by id. */
private class StatusIds(val content: Int, val video: Int, val cover: Int)

private var statusIds: StatusIds? = null

/** Where a pane can sit: a stacking host, its child holding the control, and the page content behind. */
private class StatusSeat(val host: ViewGroup, val below: View, val content: View)

/** One pane per control name on a page; WhatsApp rebuilds a bar's views, so the control is looked up here and the pane never remembers one. */
private class StatusSlot(var control: WeakReference<View>, var content: WeakReference<View>)

private class StatusSlots : HashMap<String, StatusSlot>()

private val statusSlotsTag = tagKey("wathemer-status-slots")

private val statusDiscTag = tagKey("wathemer-status-disc")

private val statusAt = IntArray(2)

/** The page's coordinator when the control sits under one, else its nearest stacking ancestor; the control's own parents lay out rows and take no pane. */
private fun statusHostOf(v: View): ViewGroup? {
    var first: ViewGroup? = null
    var p = v.parent as? ViewGroup
    var hops = 0
    while (p != null && hops < 8) {
        if (canStack(p)) {
            // A coordinator beats a nearer FrameLayout, which would sit inside the bar.
            if (p !is FrameLayout) return p
            if (first == null) first = p
        }
        p = p.parent as? ViewGroup
        hops++
    }
    return first
}

private fun statusSeatOf(v: View): StatusSeat? {
    val id = statusIds?.content ?: return null
    val host = statusHostOf(v) ?: return null
    val below = directChildOf(host, v) ?: return null
    // The nearest ancestor holding a content sheet is the control's own page, never a neighbour's.
    var p = v.parent as? ViewGroup
    var hops = 0
    while (p != null && hops < 10) {
        p.findViewById<View>(id)?.let { return StatusSeat(host, below, it) }
        p = p.parent as? ViewGroup
        hops++
    }
    return null
}

/** The control's fill goes and a live pane takes its place behind it; false when the page cannot hold one. */
private fun liveStatusGlass(v: View, label: String): Boolean {
    val seat = statusSeatOf(v) ?: return false
    clearBg(v, "status $label")
    clearStatusTint(v)
    seatStatusPane(v, label, seat, ::statusBox) { tintStatusFrost(v, label) }
    return true
}

/** A tint left on the view would colour any fill WhatsApp sets next. */
private fun clearStatusTint(v: View) {
    if (v.backgroundTintList != null) v.backgroundTintList = null
}

private fun statusBox(c: View, out: RectF): Boolean {
    if (!c.isShown || c.width <= 0 || c.height <= 0) return false
    c.getLocationOnScreen(statusAt)
    out.set(statusAt[0].toFloat(), statusAt[1].toFloat(), (statusAt[0] + c.width).toFloat(), (statusAt[1] + c.height).toFloat())
    return true
}

private fun statusDiscBox(c: View, out: RectF): Boolean {
    val place = c.getTag(statusDiscTag) as? IntArray ?: return false
    if (!c.isShown || c.width <= 0 || c.height <= 0) return false
    c.getLocationOnScreen(statusAt)
    val l = statusAt[0] + place[0]
    val t = statusAt[1] + place[1]
    out.set(l.toFloat(), t.toFloat(), (l + place[2]).toFloat(), (t + place[2]).toFloat())
    return true
}

/** Placed as glyphDisc places the disc, so the pane lands on it; null until the glyph can be placed. */
private fun statusDiscPlace(bar: ViewGroup, v: View, size: Int): IntArray? {
    if (v.width < size || v.height < size) return null
    val at = PointF()
    if (!glyphCentre(bar, v, at)) return null
    val l = (at.x - v.left - size / 2f).roundToInt().coerceIn(0, v.width - size)
    val t = (at.y - v.top - size / 2f).roundToInt().coerceIn(0, v.height - size)
    return intArrayOf(l, t, size)
}

/** The fade a control carries up to the host, which the pane beside it has to copy. */
private fun statusFadeOf(c: View, host: View): Float {
    var a = 1f
    var v: View? = c
    while (v != null && v !== host) {
        a *= v.alpha
        v = v.parent as? View
    }
    return a
}

/** The video layers behind the pager, drawn under the page content as the window draws them. */
private fun statusUnderlayOf(v: View): List<View> {
    val ids = statusIds ?: return emptyList()
    val act = activityOf(v) ?: return emptyList()
    return listOfNotNull(
        if (ids.video != 0) act.findViewById<View>(ids.video) else null,
        if (ids.cover != 0) act.findViewById<View>(ids.cover) else null,
    )
}

private var statusVideoNoted = false

/** Names the video's surface once, so the log says whether a capture can copy it. */
private fun noteStatusVideo(layer: View?) {
    if (statusVideoNoted || layer == null || !layer.isShown) return
    val surface = statusSurfaceUnder(layer, 0) ?: return
    statusVideoNoted = true
    logOnce("status video surface: ${if (surface is TextureView) "TextureView, a capture copies it" else "SurfaceView, a capture cannot copy it"}")
}

private fun statusSurfaceUnder(v: View, depth: Int): View? {
    if (v is TextureView || v is SurfaceView) return v
    if (v !is ViewGroup || depth > 8) return null
    for (i in 0 until v.childCount) statusSurfaceUnder(v.getChildAt(i) ?: continue, depth + 1)?.let { return it }
    return null
}

/** Posted: this runs inside the attach pass, too early to add a sibling to a parent that is still attaching its children. */
private fun seatStatusPane(v: View, label: String, seat: StatusSeat, place: (View, RectF) -> Boolean, onFail: () -> Unit) {
    v.post {
        val seated = runCatching { raiseStatusPane(v, label, seat, place) }
            .onFailure { HookLog.fail("glass/statusPane", it) }
            .getOrDefault(false)
        if (!seated) runCatching { onFail() }.onFailure { HookLog.fail("glass/statusPane", it) }
    }
}

private fun raiseStatusPane(v: View, label: String, seat: StatusSeat, place: (View, RectF) -> Boolean): Boolean {
    val host = seat.host
    if (!v.isAttachedToWindow) return false
    if (!host.isAttachedToWindow || seat.below.parent !== host) return false
    val slots = host.getTag(statusSlotsTag) as? StatusSlots ?: StatusSlots().also { host.setTag(statusSlotsTag, it) }
    val held = slots[label]
    if (held != null) {
        held.control = WeakReference(v)
        held.content = WeakReference(seat.content)
        return true
    }
    val slot = StatusSlot(WeakReference(v), WeakReference(seat.content))
    lateinit var tracker: TrackingPane
    tracker = TrackingPane(
        host, seat.below, "status $label",
        configure = {
            downsample = DOWNSAMPLE
            blurRadius = host.dp(BLUR_DP)
            refractionEnabled = true
            bevelFraction = BEVEL_FRACTION
            depthRatio = DEPTH_RATIO
            maxDisplacePx = host.dp(DISPLACE_DP)
            fresnelStrength = 0.5f
            // The status is dark media in either theme: a dark scrim and the dark bar glass, as the menus take over content, never the wallpaper's tint.
            tintColor = TRAY_SCRIM
            ios = if (IOS_STYLE) IosRecipe.TAB_BAR_DARK else null
        },
        rect = { out ->
            val c = slot.control.get()
            if (c == null || !place(c, out)) {
                false
            } else {
                clearStatusTint(c)
                noteStatusVideo(tracker.pane.underlay.firstOrNull())
                val fade = statusFadeOf(c, host)
                if (tracker.pane.alpha != fade) tracker.pane.alpha = fade
                fade > 0.02f
            }
        },
        backdrop = { slot.content.get()?.takeIf { it.isAttachedToWindow } },
    )
    slots[label] = slot
    // A neighbour page stays attached off screen and has no use for a capture.
    tracker.pane.skipOffscreen = true
    tracker.pane.underlay = statusUnderlayOf(v)
    // Set at once, or the first frame captures the video layers alone.
    tracker.pane.backdrop = seat.content
    HookLog.hit("glass/statusPane", label)
    return true
}

private fun armStatusFrost(v: View, label: String) {
    if (liveStatusGlass(v, label)) return
    tintStatusFrost(v, label)
}

/** The disc with its own tint and rim, for a header that cannot hold a pane. */
private fun tintStatusDisc(v: View, size: Int) {
    val frost = FrostDrawable(
        v, null, size / 2f, REPLY_FROST,
        strokeWidth = v.dp(1f), strokeColor = Color.argb(CHIP_RIM_ALPHA, 255, 255, 255),
        ignorePadding = true,
    )
    forceBg(v, glyphDisc(v, size, frost) ?: return, "status header button")
}

/** The tint and rim for a page that cannot hold a pane. */
private fun tintStatusFrost(v: View, label: String) {
    val frost = v.getTag(statusFrostTag) as? FrostDrawable ?: FrostDrawable(
        v, null, minOf(v.width, v.height) / 2f, REPLY_FROST,
        strokeWidth = v.dp(1f), strokeColor = Color.argb(CHIP_RIM_ALPHA, 255, 255, 255),
        ignorePadding = true,
    ).also { f ->
        v.setTag(statusFrostTag, f)
        v.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
            if (view.width > 0 && view.height > 0) f.setRadius(minOf(view.width, view.height) / 2f)
        }
    }
    // Forced: WhatsApp sets the Reply bar's fill in code after it attaches.
    forceBg(v, frost, "status $label")
}

/** One pre-draw driver per host, re-pointed on every arm; it leaves with the host's window. False cancels the frame. */
private class SyncHolder(var sync: () -> Boolean)

private fun armSync(host: View, sync: () -> Boolean) {
    (host.getTag(syncTag) as? SyncHolder)?.let {
        it.sync = sync
        return
    }
    val holder = SyncHolder(sync)
    host.setTag(syncTag, holder)
    val observer = host.viewTreeObserver
    observer.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
        override fun onPreDraw(): Boolean {
            if (!host.isAttachedToWindow) {
                if (observer.isAlive) observer.removeOnPreDrawListener(this)
                host.setTag(syncTag, null)
                return true
            }
            return runCatching { holder.sync() }.onFailure { logOnce("media viewer sync threw: $it") }.getOrDefault(true)
        }
    })
}

/** True when what a photo view shows has moved since the last call: its image matrix, its picture or its own transform. */
private fun photoProbe(photo: () -> View?): () -> Boolean {
    val matrix = FloatArray(9)
    val now = FloatArray(15)
    val last = FloatArray(15) { Float.NaN }
    var lastPicture = -1
    return probe@{
        val v = photo() ?: return@probe false
        val image = v as? ImageView
        if (image != null) image.imageMatrix.getValues(matrix) else matrix.fill(0f)
        matrix.copyInto(now)
        now[9] = v.scaleX
        now[10] = v.scaleY
        now[11] = v.translationX
        now[12] = v.translationY
        now[13] = v.scrollX.toFloat()
        now[14] = v.scrollY.toFloat()
        val picture = System.identityHashCode(image?.drawable)
        val changed = !now.contentEquals(last) || picture != lastPicture
        if (changed) {
            now.copyInto(last)
            lastPicture = picture
        }
        changed
    }
}

/** [photoProbe] on the page nearest the screen's left edge, which is the one the top strip shows. */
private fun pagerPhotoProbe(pagerContainer: View): () -> Boolean {
    val loc = IntArray(2)
    var current: View? = null
    val inner = photoProbe { current }
    return {
        current = null
        val pager = (pagerContainer as? ViewGroup)?.getChildAt(0) as? ViewGroup
        var best = Int.MAX_VALUE
        if (pager != null) {
            for (i in 0 until pager.childCount) {
                val page = pager.getChildAt(i) as? ViewGroup ?: continue
                page.getLocationOnScreen(loc)
                if (abs(loc[0]) < best) {
                    best = abs(loc[0])
                    current = photoOf(page, null)
                }
            }
        }
        inner()
    }
}

/** The page's photo or video view: an ImageView child first, else the first child that is not glass or [skip]. */
private fun photoOf(page: ViewGroup, skip: View?): View? {
    var fallback: View? = null
    for (i in 0 until page.childCount) {
        val c = page.getChildAt(i)
        if (c === skip || c is GlassView) continue
        if (c is ImageView) return c
        if (fallback == null) fallback = c
    }
    return fallback
}

/** The pager's page holding [v]: the ancestor whose parent's parent is the pager container. */
private fun pageOf(v: View, pagerId: Int): ViewGroup? {
    var p = v.parent as? View
    var hops = 0
    while (p != null && hops < 8) {
        val pager = p.parent as? View
        if ((pager?.parent as? View)?.id == pagerId) return p as? ViewGroup
        p = pager
        hops++
    }
    return null
}

private fun directChildOf(parent: ViewGroup, descendant: View): View? {
    var v: View? = descendant
    while (v != null) {
        val p = v.parent
        if (p === parent) return v
        v = p as? View
    }
    return null
}

private fun ancestorWithId(v: View, id: Int): ViewGroup? {
    var p = v.parent as? View
    var hops = 0
    while (p != null && hops < 12) {
        if (p.id == id) return p as? ViewGroup
        p = p.parent as? View
        hops++
    }
    return null
}

// ── The media editor ─────────────────────────────────────────────────────────────────
/** The editor's Activities; its caption and title bar ids are shared with the gallery sheet and the status viewer. */
private const val COMPOSER_PACKAGE = "com.whatsapp.mediacomposer."

/** The editor's own title bar, told apart from the status viewer's header by class. */
private const val COMPOSER_TITLE_BAR = "com.whatsapp.mediacomposer.doodle.titlebar.TitleBarView"

/** WhatsApp's own caption pill corner. */
private const val COMPOSER_PILL_DP = 24f

/** The editor's glass over a photo or video, which has no picture to blur: Apple's dark menu fill, neutral in both styles. */
private const val COMPOSER_FILL = IOS_MENU_FILL

/** The circle WhatsApp's tool drawable paints has this fraction of the smaller side of its bounds as its radius. */
private const val TOOL_CIRCLE_RADIUS = 0.4375f

private val composerBgTag = tagKey("wathemer-composer-bg")

private val composerToolsTag = tagKey("wathemer-composer-tools")

/** The hairline round the editor's glass: Apple's under iOS style, else the white edge the other surfaces have. */
private fun composerRim(): Int = if (IOS_STYLE) IOS_MENU_RIM else Color.argb(CHIP_RIM_ALPHA, 255, 255, 255)

/** The editor's bar, caption row and tool buttons as tint and rim only: it draws over a photo or video, in a window with no hardware drawing. */
internal fun installComposerGlass(res: Resources, pkg: String) {
    ensureBgHook()
    // The placeholder shows the same dark fill while the recipients load.
    for (n in listOf("media_recipients", "media_recipients_placeholder")) {
        val id = res.waId(n, pkg)
        if (id != 0) ViewThemeDispatcher.onId(id) { v ->
            if (inComposer(v)) runCatching { armComposerBar(v) }.onFailure { HookLog.fail("glass/composer/bar", it) }
        }
    }
    val captionId = res.waId("caption_input", pkg)
    if (captionId != 0) ViewThemeDispatcher.onId(captionId) { v ->
        if (inComposer(v)) runCatching { armComposerCaption(v) }.onFailure { HookLog.fail("glass/composer/caption", it) }
    }
    // A generic id: the status viewer's header carries it too, so the class decides.
    val titleId = res.waId("title_bar", pkg)
    if (titleId != 0) ViewThemeDispatcher.onId(titleId) { v ->
        if (v is ViewGroup && v.javaClass.name == COMPOSER_TITLE_BAR) {
            runCatching { armComposerTools(v) }.onFailure { HookLog.fail("glass/composer/tools", it) }
        }
    }
    for (n in listOf("bar", "caption", "tools")) HookLog.arm("glass/composer/$n")
}

private fun inComposer(v: View): Boolean = activityOf(v)?.javaClass?.name?.startsWith(COMPOSER_PACKAGE) == true

/** The recipients bar's own dark fill becomes see-through glass that runs flat past the screen's edges. */
private fun armComposerBar(bar: View) {
    val glass = bar.getTag(composerBgTag) as? NoPadInset ?: run {
        val frost = FrostDrawable(
            bar, null, bar.dp(OVERHANG_DP), COMPOSER_FILL,
            strokeWidth = bar.dp(1f), strokeColor = composerRim(),
            ignorePadding = true,
        )
        // Past the sides and the bottom, so only the top edge's rim shows.
        val out = bar.dp(OVERHANG_DP).roundToInt()
        NoPadInset(frost, -out, 0, -out, -out).also { bar.setTag(composerBgTag, it) }
    }
    forceBg(bar, glass, "composer bar")
    HookLog.hit("glass/composer/bar")
}

/** The caption row's own see-through pill: WhatsApp's is opaque, so the wallpaper clear empties it and the icons would sit bare. */
private fun armComposerCaption(row: View) {
    val pill = row.getTag(composerBgTag) as? FrostDrawable ?: FrostDrawable(
        row, null, row.dp(COMPOSER_PILL_DP), COMPOSER_FILL,
        strokeWidth = row.dp(1f), strokeColor = composerRim(),
        ignorePadding = true,
    ).also { row.setTag(composerBgTag, it) }
    forceBg(row, pill, "composer caption")
    HookLog.hit("glass/composer/caption")
}

/** Armed once per title bar; its buttons inflate from stubs one by one, so every layout of the bar looks again. */
private fun armComposerTools(bar: ViewGroup) {
    if (bar.getTag(composerToolsTag) != null) return
    bar.setTag(composerToolsTag, true)
    // A layout runs before the draw it belongs to, so no circle shows stock once the class is hooked.
    bar.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
        runCatching { findToolCircle(bar) }.onFailure { logOnce("composer tool circles threw: $it") }
    }
    runCatching { findToolCircle(bar) }.onFailure { logOnce("composer tool circles threw: $it") }
}

private var toolCircleHooked = false

private var toolCircleLogged = false

/** The circle being drawn with our fill; one draw at a time, on the main thread. */
private var toolCircleHeld: Drawable? = null

private var toolCircleField: Field? = null

private var toolCircleScale: Field? = null

private var toolCircleStock = 0

/** Looks for WhatsApp's circle drawable until its class is hooked; the title bar says which colour its circles have. */
private fun findToolCircle(bar: ViewGroup) {
    if (toolCircleHooked) return
    val stock = runCatching { bar.javaClass.getMethod("getIconBackgroundColor").invoke(bar) as Int }.getOrNull()
    if (stock == null) {
        logOnce("composer tool circles: the title bar names no icon colour, so they stay stock")
        return
    }
    if (scanToolCircle(bar, stock, 0)) bar.invalidate()
}

private fun scanToolCircle(group: ViewGroup, stock: Int, depth: Int): Boolean {
    for (i in 0 until group.childCount) {
        val c = group.getChildAt(i) ?: continue
        // An image button holds the circle as its picture, the Aa as its background.
        if ((c as? ImageView)?.drawable?.let { hookToolCircle(it, stock) } == true) return true
        if (c.background?.let { hookToolCircle(it, stock) } == true) return true
        if (c is ViewGroup && depth < 3 && scanToolCircle(c, stock, depth + 1)) return true
    }
    return false
}

/** Hooks the draw of the drawable class that paints the circle: WhatsApp's own, with one int field holding the title bar's circle colour. */
private fun hookToolCircle(d: Drawable, stock: Int): Boolean {
    val cls = d.javaClass
    // A framework drawable reports the boot loader, so its class is never the circle.
    if (cls.classLoader === Drawable::class.java.classLoader || cls.superclass != Drawable::class.java) return false
    val holders = cls.declaredFields.filter { f ->
        !Modifier.isStatic(f.modifiers) && f.type == Int::class.javaPrimitiveType &&
            runCatching { f.isAccessible = true; f.getInt(d) == stock }.getOrDefault(false)
    }
    // Refuse to guess: a later layout may bring a button in its stock state.
    if (holders.size != 1) {
        logOnce("composer tool circles: ${holders.size} int fields of ${cls.name} hold the circle colour, so none is taken yet")
        return false
    }
    val draw = runCatching { cls.getDeclaredMethod("draw", Canvas::class.java) }.getOrNull() ?: return false
    // At the colour's stock state the circle is at full size, so the one float field reading 1 is its scale.
    val scales = cls.declaredFields.filter { f ->
        !Modifier.isStatic(f.modifiers) && !Modifier.isFinal(f.modifiers) && f.type == Float::class.javaPrimitiveType &&
            runCatching { f.isAccessible = true; f.getFloat(d) == 1f }.getOrDefault(false)
    }
    toolCircleField = holders[0]
    toolCircleScale = scales.singleOrNull()
    toolCircleStock = stock
    XposedBridge.hookMethod(draw, ToolCircleHook)
    toolCircleHooked = true
    logOnce("composer tool circles: ${cls.name}.${holders[0].name} holds the colour, scale ${toolCircleScale?.name}, draw hooked")
    return true
}

private object ToolCircleHook : XC_MethodHook() {
    override fun beforeHookedMethod(param: MethodHookParam) {
        val field = toolCircleField ?: return
        val d = param.thisObject as? Drawable ?: return
        val host = d.callback as? View ?: return
        // Only the default circle: a colour WhatsApp set for a state carries its meaning.
        if (!inComposer(host) || field.getInt(d) != toolCircleStock) return
        field.setInt(d, COMPOSER_FILL)
        toolCircleHeld = d
    }

    override fun afterHookedMethod(param: MethodHookParam) {
        val d = toolCircleHeld ?: return
        toolCircleHeld = null
        runCatching { toolCircleField?.setInt(d, toolCircleStock) }
        runCatching {
            val canvas = param.args[0] as? Canvas ?: return@runCatching
            val host = d.callback as? View ?: return@runCatching
            ringToolCircle(canvas, d, host)
        }
        if (!toolCircleLogged) {
            toolCircleLogged = true
            HookLog.hit("glass/composer/tools")
        }
    }
}

private val toolRim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

/** The hairline just inside the circle WhatsApp painted, at the centre and radius it used. */
private fun ringToolCircle(canvas: Canvas, d: Drawable, host: View) {
    val scale = toolCircleScale?.let { runCatching { it.getFloat(d) }.getOrNull() } ?: 1f
    if (scale <= 0f || scale > 1f) return
    val bounds = d.bounds
    val width = host.dp(1f)
    toolRim.strokeWidth = width
    toolRim.color = composerRim()
    val radius = scale * TOOL_CIRCLE_RADIUS * minOf(bounds.width(), bounds.height()) - width / 2f
    canvas.drawCircle(bounds.centerX().toFloat(), bounds.centerY().toFloat(), radius, toolRim)
}
