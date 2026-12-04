// Media frame: photos, videos, GIFs, albums, map and UPI cards meet the glass bubble's edge, one clip owns that edge, and the row's outer edge sits where text glass ends.
package com.wathemer.app.hooks.glass

import android.app.Application
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import com.wathemer.app.hooks.ChatBubbles
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.WaIds
import com.wathemer.app.hooks.dexkit.Deobfuscator
import com.wathemer.app.hooks.dispatch.ForegroundKillDispatcher
import com.wathemer.app.hooks.dispatch.ViewThemeDispatcher
import com.wathemer.app.hooks.waId
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier

private const val ARM = "glass/mediaFrame"

private const val HIT_PHOTO = "glass/mediaFrame/photo"

private const val HIT_ALBUM = "glass/mediaFrame/album"

private const val HIT_MAP = "glass/mediaFrame/map"

private const val HIT_DOCUMENT = "glass/mediaFrame/document"

private const val HIT_LINK = "glass/mediaFrame/link"

private const val HIT_CHIP = "glass/mediaFrame/timeChip"

private const val HIT_UPI = "glass/mediaFrame/upi"

private const val HIT_STICKER = "glass/mediaFrame/sticker"

private const val HIT_EDGE = "glass/mediaFrame/edge"

private const val IMAGE_VIEW = "com.whatsapp.conversation.ui.conversationrow.views.RowImageView"

private const val VIDEO_VIEW = "com.whatsapp.conversation.ui.conversationrow.views.RowVideoView"

private const val WDS_FRAME = "com.whatsapp.ui.wds.components.rounded.frameLayout.WDSRoundedFrameLayout"

/** The stock gap WhatsApp leaves between media and its bubble's edge. */
private const val RING_DP = 4f

/** How far a time chip reaches past its text and tick. */
private const val CHIP_EXT_DP = 4f

/** A corner never goes sharper than this once a card's inset is taken off the radius. */
private const val MIN_CORNER_DP = 1f

/** A bubble inset deeper than this is not read as one. */
private const val MAX_INSET_DP = 24f

/** A row's content anchor, the child of the row that holds the media; its outline is the bubble's silhouette. */
private val frameAnchorTag = tagKey("wathemer-frame-anchor")

/** The view whose box is the media itself, which the time chip and the rim are measured against. */
private val frameMediaTag = tagKey("wathemer-frame-media")

/** A document's own card, clipped inside the silhouette. */
private val frameCardTag = tagKey("wathemer-frame-card")

/** Set on a view whose own stock clip WhatsApp would put back at every bind. */
private val frameWdsTag = tagKey("wathemer-frame-wds")

private val frameRimTag = tagKey("wathemer-frame-rim")

private val frameChipTag = tagKey("wathemer-frame-chip")

private val frameChipListenerTag = tagKey("wathemer-frame-chip-listener")

/** A UPI strip whose corners were squared. */
private val frameStripTag = tagKey("wathemer-frame-strip")

/** On a row: its sticker root, which moves out to the edge text glass reaches although the row draws no bubble. */
private val frameStickerTag = tagKey("wathemer-frame-sticker")

/** On an anchor: whether its row is outgoing, taken from what its layout holds at every attach; absent when it holds neither mark. */
private val frameSideTag = tagKey("wathemer-frame-side")

private val frameEdgeTag = tagKey("wathemer-frame-edge")

/** Set on an anchor once it has asked for the layout that applies an inset learned after its first one. */
private val frameWaitTag = tagKey("wathemer-frame-wait")

/** The root ids of the rows this frames; template and interactive cards that also carry media keep WhatsApp's own frame. */
private var frameRowIds = IntArray(0)

/** The delivery tick, inflated only in outgoing rows. */
private var statusId = 0

/** The date wrapper, which a row has in both directions; with no delivery tick it marks an incoming row. */
private var dateWrapperId = 0

private var stickerImageId = 0

/** How far WhatsApp's bubble inset reaches on its tail side, px, per direction, as its own calls last read it; 0 until one is seen. */
@Volatile private var tailInsetOut = 0

@Volatile private var tailInsetIn = 0

/** The inset hook is in, so a layout listener has something to read. */
private var edgeArmed = false

private var edgeHit = false

private var maskFieldImage: Field? = null

private var maskFieldVideo: Field? = null

private var wdsClass: Class<*>? = null

private var wdsClipPath: Method? = null

/** Hooks and handlers for the media frame, each standing down by itself where its anchor is missing; true once the frame is in. */
internal fun installMediaFrame(app: Application): Boolean {
    val res = app.resources
    val pkg = app.packageName
    val loader = app.classLoader
    val wrapperId = res.waId("media_container_wrapper", pkg)
    val containerId = res.waId("media_container", pkg)
    val gridId = res.waId("media_grid", pkg)
    val mapId = res.waId("map_frame", pkg)
    val cardId = res.waId("document_frame", pkg)
    val pinId = res.waId("location_bubble_frame", pkg)
    val dateId = res.waId("date_wrapper", pkg)
    val upiTitleId = res.waId("upi_media_surface_title", pkg)
    val stickerRootId = res.waId("sticker_root", pkg)
    statusId = res.waId("status", pkg)
    dateWrapperId = dateId
    stickerImageId = res.waId("sticker_image", pkg)
    frameRowIds = listOf(
        "conversation_row_image", "conversation_row_video", "conversation_row_gif", "conversation_row_image_and_video_album",
        "conversation_row_album", "conversation_row_location", "conversation_row_document",
    ).map { res.waId(it, pkg) }.filter { it != 0 }.toIntArray()
    if (frameRowIds.isEmpty()) {
        HookLog.skip(ARM, "no media row id resolved")
        return false
    }
    if (wrapperId == 0 && gridId == 0 && mapId == 0 && cardId == 0) {
        HookLog.skip(ARM, "no media frame id resolved")
        return false
    }
    // Set before the handlers below exist, so no row can be framed while the glass still draws the whole box.
    MEDIA_FRAME_ARMED = true
    if (wrapperId != 0) ViewThemeDispatcher.onId(wrapperId) { v ->
        runCatching { frameMedia(v, childWithId(v, containerId), HIT_PHOTO) }
            .onFailure { logOnce("media frame (photo) threw: $it") }
    }
    // The inner box attaches after its wrapper, and a colour theme's clip lands then; the release has to come after it.
    if (containerId != 0 && wrapperId != 0) ViewThemeDispatcher.onId(containerId) { v ->
        if ((v.parent as? View)?.id == wrapperId && inFramedRow(v)) releaseClip(v)
    }
    // The UPI QR card has no media wrapper and its row has no root id, so its container is told apart by the strip it holds.
    if (containerId != 0 && upiTitleId != 0) ViewThemeDispatcher.onId(containerId) { v ->
        runCatching { frameUpi(v, upiTitleId) }.onFailure { logOnce("media frame (UPI) threw: $it") }
    }
    if (gridId != 0) ViewThemeDispatcher.onId(gridId) { v ->
        runCatching { (v.parent as? View)?.let { frameMedia(it, v, HIT_ALBUM) } }
            .onFailure { logOnce("media frame (album) threw: $it") }
    }
    if (mapId != 0) ViewThemeDispatcher.onId(mapId) { v ->
        runCatching { frameMedia(v, null, HIT_MAP) }
            .onFailure { logOnce("media frame (map) threw: $it") }
    }
    if (cardId != 0) {
        // Only a framed card loses its mask; another row that carries the id keeps its own.
        ForegroundKillDispatcher.killWhen(cardId) { v -> isFramedCard(v) }
        ViewThemeDispatcher.onId(cardId) { v ->
            runCatching { frameCard(v) }.onFailure { logOnce("media frame (document) threw: $it") }
        }
    }
    val linkId = res.waId("link_preview_frame", pkg)
    if (linkId != 0) runCatching {
        // WhatsApp sets this mask again at every press of the row, so the kill is by id and not only at attach.
        ForegroundKillDispatcher.killWhen(linkId) { v -> anchorOf(v) != null && !chatKeepsFrame(v) }
        ViewThemeDispatcher.onId(linkId) { v ->
            runCatching { frameLink(v) }.onFailure { logOnce("media frame (link) threw: $it") }
        }
    }.onFailure { HookLog.fail("$ARM/link", it) }
    if (pinId != 0) {
        ForegroundKillDispatcher.killWhen(pinId) { v -> inFramedRow(v) }
        ViewThemeDispatcher.onId(pinId) { v -> if (inFramedRow(v) && v.foreground != null) v.foreground = null }
    }
    if (dateId != 0) ViewThemeDispatcher.onId(dateId) { v ->
        runCatching { dateChip(v) }.onFailure { logOnce("media frame (time chip) threw: $it") }
    }
    // Before the sticker handler, which has nothing to do without the inset hook.
    hookInsets(app)
    if (stickerRootId != 0 && edgeArmed) ViewThemeDispatcher.onId(stickerRootId) { v ->
        runCatching { frameSticker(v) }.onFailure { logOnce("media frame (sticker) threw: $it") }
    }
    hookMask(loader, IMAGE_VIEW, true)
    hookMask(loader, VIDEO_VIEW, false)
    hookWdsClip(loader)
    HookLog.arm(ARM)
    return true
}

private fun childWithId(group: View, id: Int): View? {
    val g = group as? ViewGroup ?: return null
    if (id == 0) return null
    for (i in 0 until g.childCount) {
        val c = g.getChildAt(i)
        if (c != null && c.id == id) return c
    }
    return null
}

/** The child of a message row that holds [v]; null where [v] sits in no row. */
private fun anchorOf(v: View): View? {
    var c: View = v
    for (i in 0 until 8) {
        val p = c.parent as? View ?: return null
        if (isMessageRow(p)) return c
        c = p
    }
    return null
}

/** [v]'s top inside [anchor], from layout positions alone. */
private fun topIn(anchor: View, v: View): Int {
    var y = 0
    var c: View = v
    for (i in 0 until 8) {
        if (c === anchor) return y
        y += c.top
        c = c.parent as? View ?: return y
    }
    return y
}

/** WhatsApp's newer borderless layouts mark their frames as overflowing; those keep WhatsApp's own frame. */
private fun overflows(v: View): Boolean = (v as? ViewGroup)?.clipChildren == false

/** A chat whose own bubble shape glass draws keeps WhatsApp's own frame, as the main look does with a shape set. */
private fun chatKeepsFrame(v: View): Boolean = ChatBubbles.shapesGlass(v)

/** Media meets the bubble's edge: the stock ring goes, the bubble's silhouette becomes the clip, and the glass fits the content. */
private fun frameMedia(media: View, host: View?, hit: String, ownRow: Boolean = false) {
    if (overflows(media) || (host != null && overflows(host))) {
        logOnce("media frame: a borderless layout keeps WhatsApp's own frame")
        return
    }
    if (chatKeepsFrame(media)) {
        logOnce("media frame: a chat whose own bubble shape is drawn keeps WhatsApp's own frame")
        return
    }
    val anchor = anchorOf(media)
    if (anchor == null) {
        logOnce("media frame: a media view with no message row above it was left alone")
        return
    }
    val row = anchor.parent as? View ?: return
    if (!ownRow && !frameRowIds.contains(row.id)) {
        logOnce("media frame: a card that is not a media row keeps WhatsApp's own frame")
        return
    }
    val ring = Math.round(RING_DP * media.resources.displayMetrics.density)
    dropRing(media, ring)
    if (host != null) dropRing(host, ring)
    // The silhouette is the only clip: WhatsApp's, the glass's inner round and a colour theme's on these views all go.
    releaseClip(media)
    if (host != null) releaseClip(host)
    row.setTag(frameAnchorTag, anchor)
    row.setTag(frameMediaTag, host ?: media)
    clipTo(anchor, false)
    installRim(anchor)
    installEdge(anchor)
    HookLog.hit(hit)
}

/** A document keeps its inset card; its corner mask goes and its clip sits concentric inside the silhouette. */
private fun frameCard(card: View) {
    if (chatKeepsFrame(card)) return
    if (overflows(card)) {
        logOnce("media frame: a borderless layout keeps WhatsApp's own frame")
        return
    }
    val anchor = anchorOf(card)
    if (anchor == null) {
        logOnce("media frame: a media view with no message row above it was left alone")
        return
    }
    val row = anchor.parent as? View ?: return
    if (!frameRowIds.contains(row.id)) {
        logOnce("media frame: a card that is not a media row keeps WhatsApp's own frame")
        return
    }
    if (card.foreground != null) card.foreground = null
    row.setTag(frameCardTag, card)
    clipTo(card, true)
    HookLog.hit(HIT_DOCUMENT)
}

/** A link preview card in a message row loses its corner mask and sits concentric inside the silhouette, as a document card does. */
private fun frameLink(card: View) {
    if (anchorOf(card) == null) {
        logOnce("media frame: a link preview with no message row above it was left alone")
        return
    }
    if (chatKeepsFrame(card)) return
    if (card.foreground != null) card.foreground = null
    // A card that rounds itself, overflows on purpose or wears another owner's clip keeps its own.
    val own = wdsClass?.isInstance(card) == true || overflows(card) ||
        (card.clipToOutline && card.outlineProvider !is SilhouetteOutline)
    if (own) {
        logOnce("media frame: a link preview with a clip of its own, or one that overflows, keeps WhatsApp's own frame")
        return
    }
    clipTo(card, true)
    HookLog.hit(HIT_LINK)
}

/** The UPI card's media container is framed like a photo although its row has no root id, and its strip loses its rounded bottom corners. */
private fun frameUpi(container: View, titleId: Int) {
    val strip = upiStrip(container, titleId) ?: return
    frameMedia(container, null, HIT_UPI, ownRow = true)
    if (inFramedRow(container)) squareStrip(strip)
}

/** The direct child of [container] that holds the strip's title. */
private fun upiStrip(container: View, titleId: Int): View? {
    val g = container as? ViewGroup ?: return null
    for (i in 0 until g.childCount) {
        val c = g.getChildAt(i)
        if (c is ViewGroup && c.findViewById<View>(titleId) != null) return c
    }
    return null
}

/** The strip fakes its round by painting the surround colour in its corners; with media flush and text below it, the strip goes square. */
private fun squareStrip(strip: View) {
    if (strip.getTag(frameStripTag) != null) return
    strip.setTag(frameStripTag, true)
    squareCorners(strip.background?.mutate())
}

private fun squareCorners(d: Drawable?) {
    when (d) {
        is LayerDrawable -> for (i in 0 until d.numberOfLayers) squareCorners(d.getDrawable(i))
        is GradientDrawable -> d.cornerRadius = 0f
    }
}

/** Zeroes each side of [v]'s padding and margin that is exactly the stock ring; a side that is anything else stays. */
private fun dropRing(v: View, ring: Int) {
    if (ring <= 0) return
    val l = if (isRing(v.paddingLeft, ring)) 0 else v.paddingLeft
    val t = if (isRing(v.paddingTop, ring)) 0 else v.paddingTop
    val r = if (isRing(v.paddingRight, ring)) 0 else v.paddingRight
    val b = if (isRing(v.paddingBottom, ring)) 0 else v.paddingBottom
    if (l != v.paddingLeft || t != v.paddingTop || r != v.paddingRight || b != v.paddingBottom) v.setPadding(l, t, r, b)
    val lp = v.layoutParams as? ViewGroup.MarginLayoutParams ?: return
    val ml = if (isRing(lp.leftMargin, ring)) 0 else lp.leftMargin
    val mt = if (isRing(lp.topMargin, ring)) 0 else lp.topMargin
    val mr = if (isRing(lp.rightMargin, ring)) 0 else lp.rightMargin
    if (ml != lp.leftMargin || mt != lp.topMargin || mr != lp.rightMargin) {
        lp.setMargins(ml, mt, mr, lp.bottomMargin)
        v.layoutParams = lp
    }
}

private fun isRing(px: Int, ring: Int): Boolean = px > 0 && Math.abs(px - ring) <= 1

private fun clipTo(v: View, card: Boolean) {
    if (v.outlineProvider !is SilhouetteOutline) v.outlineProvider = SilhouetteOutline(card)
    v.clipToOutline = true
    v.invalidateOutline()
}

/** True for a row that has its media framed, whose glass has the media's edge and every corner round. */
internal fun inFramedRow(v: View): Boolean {
    val anchor = anchorOf(v) ?: return false
    val row = anchor.parent as? View ?: return false
    return row.getTag(frameAnchorTag) === anchor
}

private fun isFramedCard(v: View): Boolean {
    val anchor = anchorOf(v) ?: return false
    val row = anchor.parent as? View ?: return false
    return row.getTag(frameCardTag) === v
}

/** The glass of a framed row is the bubble's bounds cut to its content, so none shows around the media; true for a framed row. */
internal fun fitToFrame(row: View, b: Rect, out: RectF): Boolean {
    val a = row.getTag(frameAnchorTag) as? View ?: return false
    if (a.parent === row && a.visibility != View.GONE) {
        val l = maxOf(b.left, a.left).toFloat()
        val t = maxOf(maxOf(b.top, 0), a.top).toFloat()
        val r = minOf(b.right, a.right).toFloat()
        val bt = minOf(b.bottom, a.bottom).toFloat()
        if (r - l >= 4f && bt - t >= 4f) out.set(l, t, r, bt)
    }
    return true
}

/** The glass bubble's corner radius less [gap], never sharper than the floor. */
private fun silhouetteRadius(density: Float, gap: Float): Float =
    (bubbleCornerPx(density) - gap).coerceAtLeast(MIN_CORNER_DP * density)

/** The glass bubble's outline with all four corners round, which clips in one analytic round rect; a joined bubble's flat corner would not. */
private class SilhouetteOutline(private val card: Boolean) : ViewOutlineProvider() {

    override fun getOutline(view: View, outline: Outline) {
        // The framework calls this during layout, where a throw takes the UI thread down.
        try {
            shape(view, outline)
        } catch (t: Throwable) {
            logOnce("media frame outline threw: $t")
            outline.setRect(0, 0, maxOf(view.width, 1), maxOf(view.height, 1))
        }
    }

    private fun shape(view: View, outline: Outline) {
        val w = view.width
        val h = view.height
        if (w <= 0 || h <= 0) {
            outline.setRect(0, 0, 1, 1)
            return
        }
        // A card sits inside the anchor; its corners are the silhouette's less the gap to it.
        var gap = 0f
        if (card) {
            val anchor = anchorOf(view) ?: view
            var x = 0
            var y = 0
            var c: View = view
            for (i in 0 until 8) {
                if (c === anchor) break
                x += c.left
                y += c.top
                c = c.parent as? View ?: break
            }
            gap = minOf(x, y).coerceAtLeast(0).toFloat()
        }
        outline.setRoundRect(0, 0, w, h, silhouetteRadius(view.resources.displayMetrics.density, gap))
    }
}

/** The glass bubble's rim carried over the media, so the outline that runs down the glass does not stop at the picture's edge. */
private class RimOverlay(private val anchor: ViewGroup) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val box = RectF()

    override fun draw(canvas: Canvas) {
        // Inside WhatsApp's draw pass, where anything that escapes takes the traversal down.
        try {
            drawRim(canvas)
        } catch (t: Throwable) {
            logOnce("media frame rim threw: $t")
        }
    }

    private fun drawRim(canvas: Canvas) {
        val row = anchor.parent as? View ?: return
        val media = row.getTag(frameMediaTag) as? View ?: return
        val w = anchor.width
        val h = anchor.height
        if (w <= 0 || h <= 0 || media.width <= 0 || media.height <= 0) return
        var x = 0
        var y = 0
        var c: View = media
        for (i in 0 until 8) {
            if (c === anchor) break
            x += c.left
            y += c.top
            c = c.parent as? View ?: break
        }
        val density = anchor.resources.displayMetrics.density
        val stroke = if (IOS_STYLE) chipRimWidth(anchor) else density
        paint.strokeWidth = stroke
        paint.color = if (IOS_STYLE) chipRim(anchor) else glassTint(BUBBLE_RIM_ALPHA)
        val r = (silhouetteRadius(density, 0f) - stroke / 2f).coerceAtLeast(0f)
        box.set(stroke / 2f, stroke / 2f, w - stroke / 2f, h - stroke / 2f)
        canvas.save()
        canvas.clipRect(x.toFloat(), y.toFloat(), (x + media.width).toFloat(), (y + media.height).toFloat())
        canvas.drawRoundRect(box, r, r, paint)
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Drawable", ReplaceWith("PixelFormat.TRANSLUCENT"))
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

private fun installRim(anchor: View) {
    val g = anchor as? ViewGroup ?: return
    if (g.getTag(frameRimTag) != null) return
    g.setTag(frameRimTag, true)
    g.overlay.add(RimOverlay(g))
}

// ── Where text glass ends ──────────────────────────────────────────────────────────────

/** A sticker row draws no bubble, so only its content moves out, to the edge text bubbles' glass reaches. */
private fun frameSticker(root: View) {
    // A chat whose glass bubbles take its theme's shape keeps its stickers where WhatsApp puts them.
    if (!edgeArmed || anchorOf(root) !== root || chatKeepsFrame(root)) return
    val row = root.parent as? View ?: return
    row.setTag(frameStickerTag, root)
    if (installEdge(root)) HookLog.hit(HIT_STICKER)
}

/** The anchor is nudged after each layout of its row, so what the row lays out beside it follows; true once its side is known and the listener is on. */
private fun installEdge(anchor: View): Boolean {
    if (!edgeArmed) return false
    val side = sideOf(anchor)
    anchor.setTag(frameSideTag, side)
    if (side == null) return false
    if (anchor.getTag(frameEdgeTag) == null) {
        anchor.setTag(frameEdgeTag, true)
        anchor.addOnLayoutChangeListener(edgeListener)
    }
    return true
}

/** The delivery tick means outgoing, a date wrapper without one incoming, and a row with neither is left where it is. */
private fun sideOf(anchor: View): Boolean? = when {
    anchor.findViewById<View>(statusId) != null -> true
    anchor.findViewById<View>(dateWrapperId) != null -> false
    else -> null
}

private val edgeListener = View.OnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
    // Inside the row's layout pass, where a throw takes the UI thread down.
    try {
        nudgeEdge(v)
    } catch (t: Throwable) {
        logOnce("media frame edge threw: $t")
    }
}

/** Text glass reaches the tail side's inset past the content, less its own side clamp; a framed row's content goes out as far, so both edges meet. */
private fun nudgeEdge(a: View) {
    if (!MEDIA_FRAME_ARMED) return
    val row = a.parent as? View ?: return
    val sticker = row.getTag(frameStickerTag) === a
    if (!sticker && row.getTag(frameAnchorTag) !== a) return
    val outgoing = a.getTag(frameSideTag) as? Boolean ?: return
    val inset = if (outgoing) tailInsetOut else tailInsetIn
    if (inset <= 0) {
        // A row laid out before WhatsApp read its inset waits for one more layout, asked for once and outside this pass.
        if (a.getTag(frameWaitTag) == null) {
            a.setTag(frameWaitTag, true)
            a.post { a.requestLayout() }
        }
        return
    }
    // An outgoing bubble sits on the end side, an incoming one on the start side.
    val right = outgoing != (row.layoutDirection == View.LAYOUT_DIRECTION_RTL)
    var by = Math.round(inset - a.resources.displayMetrics.density)
    if (sticker) by += contentGap(a, right)
    // Never past the row's own edge.
    by = minOf(by, if (right) row.width - a.right else a.left)
    if (by <= 0) return
    a.offsetLeftAndRight(if (right) by else -by)
    if (!edgeHit) {
        edgeHit = true
        HookLog.hit(HIT_EDGE, "${if (outgoing) "outgoing" else "incoming"} inset $inset px")
    }
}

/** How far a sticker's picture sits inside its own box on the side the row moves toward; 0 when it is gone or has no width. */
private fun contentGap(root: View, right: Boolean): Int {
    if (stickerImageId == 0) return 0
    val img = root.findViewById<View>(stickerImageId) ?: return 0
    val box = img.parent as? View ?: return 0
    if (img.visibility == View.GONE || img.width <= 0) return 0
    return maxOf(0, if (right) box.width - img.right else img.left)
}

/** WhatsApp reads a bubble's inset when it builds or binds a row, before any layout, so the tail side's depth is known by the first one. */
private fun hookInsets(app: Application) {
    if (statusId == 0 || dateWrapperId == 0) {
        HookLog.skip(HIT_EDGE, "the delivery tick or date wrapper id is unresolved, so a row's side is unknown")
        return
    }
    val inset = runCatching { Deobfuscator.loadBalloonInsetMethod(app, app.classLoader) }.getOrNull()
    if (inset == null) {
        HookLog.skip(HIT_EDGE, "the bubble inset method is unresolved")
        return
    }
    val cap = (MAX_INSET_DP * app.resources.displayMetrics.density).toInt()
    runCatching {
        XposedBridge.hookMethod(
            inset,
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val rect = param.result as? Rect ?: return
                    // Only the plain bubble: the tail-less variant is another box.
                    if (param.args.getOrNull(1) != false) return
                    val tail = maxOf(rect.left, rect.right)
                    if (tail <= 0 || tail > cap) return
                    when (param.args.getOrNull(0)) {
                        3 -> tailInsetOut = tail
                        2 -> tailInsetIn = tail
                    }
                }
            },
        )
        edgeArmed = true
        HookLog.arm(HIT_EDGE)
    }.onFailure { HookLog.fail(HIT_EDGE, it) }
}

// ── The stock corner mask ──────────────────────────────────────────────────────────────

/** WhatsApp paints a photo's corners by drawing the bubble colour over them; that drawable is dropped just before each draw. */
private fun hookMask(loader: ClassLoader, name: String, image: Boolean) {
    val cls = WaIds.clazz(loader, name, "media frame mask") ?: return
    // Found by shape: the class holds exactly one Drawable, and its obfuscated name changes between builds.
    val drawables = cls.declaredFields.filter { it.type == Drawable::class.java && !Modifier.isStatic(it.modifiers) }
    val field = drawables.singleOrNull() ?: run {
        HookLog.skip("$ARM/mask", "${cls.simpleName} has ${drawables.size} Drawable fields")
        return
    }
    field.isAccessible = true
    if (image) maskFieldImage = field else maskFieldVideo = field
    runCatching {
        XposedHelpers.findAndHookMethod(
            cls, "onDraw", Canvas::class.java,
            object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val v = param.thisObject as? View ?: return
                    val f = if (image) maskFieldImage else maskFieldVideo
                    if (f == null || f.get(v) == null || !inFramedRow(v)) return
                    f.set(v, null)
                }
            },
        )
    }.onFailure { HookLog.fail("$ARM/mask", it) }
}

// ── WhatsApp's own rounded frames ──────────────────────────────────────────────────────

/** A WDS rounded frame installs its own clip when WhatsApp picks its corner type and, below Android 13, again at a size change; inside a framed row that clip is turned off again. */
private fun hookWdsClip(loader: ClassLoader) {
    val cls = WaIds.clazz(loader, WDS_FRAME, "media frame WDS clip") ?: return
    wdsClass = cls
    wdsClipPath = runCatching { cls.getMethod("setClipPath", Path::class.java) }.getOrNull()
    val reopen = object : XC_MethodHook() {
        override fun afterHookedMethod(param: MethodHookParam) {
            val v = param.thisObject as? View ?: return
            if (v.getTag(frameWdsTag) != null) openClip(v)
        }
    }
    for (name in arrayOf("setRoundedCornerType", "onSizeChanged")) {
        if (XposedBridge.hookAllMethods(cls, name, reopen).isEmpty()) HookLog.skip("$ARM/wdsClip/$name", "not on the WDS frame")
    }
}

/** A framed view is clipped by the anchor alone, so whatever clip it had goes; WhatsApp's rounded frames are marked so theirs stays off. */
private fun releaseClip(v: View) {
    if (wdsClass?.isInstance(v) == true) v.setTag(frameWdsTag, true)
    openClip(v)
}

private fun openClip(v: View) {
    if (v.clipToOutline) v.clipToOutline = false
    if (v.outlineProvider !== ViewOutlineProvider.BOUNDS) v.outlineProvider = ViewOutlineProvider.BOUNDS
    // Below Android 13 a rounded frame clips through a path in dispatchDraw as well.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && wdsClass?.isInstance(v) == true) {
        runCatching { wdsClipPath?.invoke(v, null) }
    }
}

// ── The time on a picture ──────────────────────────────────────────────────────────────

/** The time and tick of a picture sit on a small glass chip, a flat tint with a rim; where they sit below the media they stay on the glass. */
private fun dateChip(v: View) {
    // Every text bubble has a date wrapper; only a framed row's costs a listener.
    if (!inFramedRow(v)) return
    syncChip(v)
    if (v.getTag(frameChipListenerTag) == null) {
        v.setTag(frameChipListenerTag, true)
        // On the parent: a background written from the wrapper's own layout callback asks for a layout that is dropped.
        (v.parent as? View)?.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> runCatching { syncChip(v) } }
    }
}

private fun syncChip(v: View) {
    val have = v.getTag(frameChipTag) as? MediaChip
    if (!MEDIA_FRAME_ARMED || !overMedia(v)) {
        if (have != null && v.background === have) v.background = null
        return
    }
    if (v.width <= 0 || v.height <= 0) return
    val chip = have ?: MediaChip().also { v.setTag(frameChipTag, it) }
    chip.fit(v)
    if (v.background !== chip) {
        v.background = chip
        HookLog.hit(HIT_CHIP)
    }
}

/** The date starts above the media's bottom edge: the time lies over the picture. */
private fun overMedia(v: View): Boolean {
    val anchor = anchorOf(v) ?: return false
    val row = anchor.parent as? View ?: return false
    if (row.getTag(frameAnchorTag) !== anchor) return false
    val media = row.getTag(frameMediaTag) as? View ?: return false
    if (media.height <= 0) return false
    return topIn(anchor, v) < topIn(anchor, media) + media.height - v.resources.displayMetrics.density
}

private class MediaChip : Drawable() {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = CHIP_FILL }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val box = RectF()
    private val inner = RectF()
    private var stroke = 1f

    /** The chip hugs what the wrapper holds: its visible children, reached a little further each side. */
    fun fit(v: View) {
        val g = v as? ViewGroup
        var l = Int.MAX_VALUE
        var r = Int.MIN_VALUE
        if (g != null) {
            for (i in 0 until g.childCount) {
                val c = g.getChildAt(i)
                if (c == null || c.visibility == View.GONE || c.width <= 0) continue
                l = minOf(l, c.left + c.paddingLeft)
                r = maxOf(r, c.right - c.paddingRight)
            }
        }
        if (l >= r) {
            l = v.paddingLeft
            r = v.width - v.paddingRight
        }
        val ext = v.dp(CHIP_EXT_DP)
        box.set(maxOf(0f, l - ext), 0f, minOf(v.width.toFloat(), r + ext), v.height.toFloat())
        stroke = chipRimWidth(v)
        rim.strokeWidth = stroke
        rim.color = chipRim(v)
        invalidateSelf()
    }

    override fun draw(canvas: Canvas) {
        if (box.width() <= 0f || box.height() <= 0f) return
        val r = minOf(box.width(), box.height()) / 2f
        canvas.drawRoundRect(box, r, r, fill)
        inner.set(box)
        inner.inset(stroke / 2f, stroke / 2f)
        canvas.drawRoundRect(inner, r - stroke / 2f, r - stroke / 2f, rim)
    }

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Drawable", ReplaceWith("PixelFormat.TRANSLUCENT"))
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    private companion object {
        /** Dark smoke, in either mode: the time and tick over a picture are light. */
        const val CHIP_FILL = 0x66121819
    }
}
