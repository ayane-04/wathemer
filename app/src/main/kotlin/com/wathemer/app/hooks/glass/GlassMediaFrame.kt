// Media frame: photos, videos, GIFs, albums, map and UPI cards and a link card's large picture meet the glass bubble's edge, one clip owns that edge, and the row's outer edge sits where text glass ends.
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
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.ViewStub
import android.widget.FrameLayout
import com.wathemer.app.hooks.ChatBubbles
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.WaIds
import com.wathemer.app.hooks.dexkit.Deobfuscator
import com.wathemer.app.hooks.dispatch.ForegroundKillDispatcher
import com.wathemer.app.hooks.dispatch.ViewThemeDispatcher
import com.wathemer.app.hooks.waId
import com.wathemer.app.util.MediaFrameRules
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.WeakHashMap
import org.luckypray.dexkit.query.FindClass
import org.luckypray.dexkit.query.matchers.ClassMatcher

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

private const val HIT_BORDERLESS = "glass/mediaFrame/borderless"

private const val HIT_ALBUM_STRIP = "glass/mediaFrame/albumStrip"

private const val HIT_NO_ROW_ID = "glass/mediaFrame/noRowId"

private const val HIT_LINK_LARGE = "glass/mediaFrame/linkLarge"

private const val HIT_LINK_BACK = "glass/mediaFrame/linkBack"

private const val IMAGE_VIEW = "com.whatsapp.conversation.ui.conversationrow.views.RowImageView"

private const val VIDEO_VIEW = "com.whatsapp.conversation.ui.conversationrow.views.RowVideoView"

private const val WDS_FRAME = "com.whatsapp.ui.wds.components.rounded.frameLayout.WDSRoundedFrameLayout"

private const val WDS_IMAGE = "com.whatsapp.ui.wds.components.rounded.imageview.WDSRoundedImageView"

/** A log line of WhatsApp's bot image row, which no other class carries. */
private const val BOT_IMAGE_STRING = "ConversationRowBotImage/ensureReadableByComposer failed"

/** The query's version is in the key, so a changed query never trusts an old answer. */
private const val BOT_IMAGE_KEY = "glass_media_bot_image_row_v1"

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

/** On an anchor: what gives its tail strip, the borderless box padded by it, a borderless album's strip in px or a link card's watch; absent in a classic row. */
private val frameStripBoxTag = tagKey("wathemer-frame-strip-box")

private val frameStripListenerTag = tagKey("wathemer-frame-strip-listener")

/** On an album's anchor: its strip as read at its first frame, before the ring could go; 0 for a classic album. */
private val frameAlbumStripTag = tagKey("wathemer-frame-album-strip")

/** On a borderless text row's anchor: the watch over its link card, which frames the row while the card shows a large picture. */
private val frameLinkTag = tagKey("wathemer-frame-link")

/** On an overlay of a link card's large picture: moved in from the strip by the frame. */
private val frameOverlayTag = tagKey("wathemer-frame-overlay")

/** The root ids of the rows this frames; template and interactive cards that also carry media keep WhatsApp's own frame. */
private var frameRowIds = IntArray(0)

/** The boxes whose media can reach WhatsApp's tail strip; a row holding one keeps its content where WhatsApp lays it, framed or not. */
private var mediaBoxIds = IntArray(0)

private val mediaRowCache = WeakHashMap<View, Boolean>()

/** The delivery tick, inflated only in outgoing rows. */
private var statusId = 0

/** The date wrapper, which a row has in both directions; with no delivery tick it marks an incoming row. */
private var dateWrapperId = 0

private var stickerImageId = 0

/** The frame a bot's answer adds under its row, which keeps that row WhatsApp's own. */
private var botFrameId = 0

/** WhatsApp's bot image row, which takes the photo row's layout and adds its bot frame only once its answer is in; null while unresolved. */
private var botImageClass: Class<*>? = null

/** WhatsApp's own tail strip width getter, which every row inherits; looked up once. */
private var stripWidthGetter: Method? = null

private var stripWidthLooked = false

/** A link card's text part, which WhatsApp pads by the tail strip when the card shows a large picture. */
private var linkTextId = 0

private var linkCardId = 0

private var linkImageFrameId = 0

private var linkVideoFrameId = 0

/** The logo's shadow on a link card's large picture, which fills the picture and is drawn at its end. */
private var linkShadowId = 0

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

private var wdsImageClass: Class<*>? = null

private var wdsImageClipPath: Method? = null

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
    val stickerAlbumId = res.waId("conversation_row_sticker_album_sticker_container", pkg)
    statusId = res.waId("status", pkg)
    dateWrapperId = dateId
    stickerImageId = res.waId("sticker_image", pkg)
    botFrameId = res.waId("conversation_row_bot_frame", pkg)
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
    if (wrapperId != 0) botImageClass = botImageRow(app)
    mediaBoxIds = intArrayOf(wrapperId, containerId, gridId, mapId, pinId).filter { it != 0 }.toIntArray()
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
        linkCardId = linkId
        linkTextId = res.waId("full_shimmer_link_preview", pkg)
        linkImageFrameId = res.waId("webPagePreviewImageLarge_frame", pkg)
        linkVideoFrameId = res.waId("large_thumb_frame", pkg)
        linkShadowId = res.waId("webPagePreviewImageLarge_logo_platform_shadow", pkg)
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
    // Two stickers sent together share one row and, like one sticker, show no bubble.
    if (stickerAlbumId != 0 && edgeArmed) ViewThemeDispatcher.onId(stickerAlbumId) { v ->
        runCatching { frameSticker(v) }.onFailure { logOnce("media frame (sticker album) threw: $it") }
    }
    hookMask(loader, IMAGE_VIEW, true)
    hookMask(loader, VIDEO_VIEW, false)
    hookWdsClip(loader)
    HookLog.arm(ARM)
    return true
}

/** The bot image row, the one class carrying its log line; null where the query finds none or several, which keeps every row with no id out. */
private fun botImageRow(app: Application): Class<*>? {
    val cls = try {
        Deobfuscator.loadUniqueClass(app, app.classLoader, BOT_IMAGE_KEY) { b ->
            b.findClass(FindClass.create().matcher(ClassMatcher.create().usingStrings(BOT_IMAGE_STRING))).toList()
        }
    } catch (t: Throwable) {
        HookLog.fail(HIT_NO_ROW_ID, t)
        return null
    }
    Deobfuscator.saveCache()
    if (cls == null) HookLog.skip(HIT_NO_ROW_ID, "the bot image row is unresolved, so rows with no id keep WhatsApp's own frame")
    return cls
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

/** [v]'s left inside [anchor], from layout positions alone. */
private fun leftIn(anchor: View, v: View): Int {
    var x = 0
    var c: View = v
    for (i in 0 until 8) {
        if (c === anchor) return x
        x += c.left
        c = c.parent as? View ?: return x
    }
    return x
}

/** WhatsApp marks a box whose content overflows on purpose; of those only its borderless media box is framed. */
private fun overflows(v: View): Boolean = (v as? ViewGroup)?.clipChildren == false

/** WhatsApp's borderless media box: its picture overflows, and its one padded side is the tail strip the frame leaves out. */
private fun isBorderless(box: View): Boolean = MediaFrameRules.isBorderless(
    !overflows(box), box.paddingLeft, box.paddingTop, box.paddingRight, box.paddingBottom, stripCap(box),
    // A box taken once stays taken: WhatsApp turns its clipping on when a GIF starts playing in place.
    box.getTag(frameStripListenerTag) != null,
)

/** The tail strip a framed anchor leaves out: its box's padding as it stands, a borderless album's, or a link card's while it shows a large picture; 0 in a classic row. */
private fun stripOf(anchor: View): Int = stripFrom(anchor.getTag(frameStripBoxTag))

private fun stripFrom(held: Any?): Int = when (held) {
    // Not the clip flag: WhatsApp turns the box's clipping on when a GIF starts playing in place, and the strip stays.
    is View -> paddedStrip(held)
    is Int -> held
    is LinkFrame -> held.liveStrip()
    else -> 0
}

private fun paddedStrip(v: View): Int = MediaFrameRules.tailStrip(v.paddingLeft, v.paddingTop, v.paddingRight, v.paddingBottom, stripCap(v))

private fun stripCap(v: View): Int = (MAX_INSET_DP * v.resources.displayMetrics.density).toInt()

/** A chat whose own bubble shape glass draws keeps WhatsApp's own frame, as the main look does with a shape set. */
private fun chatKeepsFrame(v: View): Boolean = ChatBubbles.shapesGlass(v)

/** Media meets the bubble's edge: the stock ring goes, the bubble's silhouette becomes the clip, and the glass fits the content. */
private fun frameMedia(media: View, host: View?, hit: String, ownRow: Boolean = false) {
    val stripBox = host?.takeIf { isBorderless(it) }
    if (MediaFrameRules.keepsOwnFrame(overflows(media), media === stripBox, host != null && overflows(host), stripBox != null)) {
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
    val rowId = row.id
    // A media row's subclasses carry no id, so in the borderless layouts the box vouches for them; a bot's image keeps its own frame.
    val bot = if (rowId == View.NO_ID && stripBox != null) botRow(row) else false
    if (!MediaFrameRules.takesRow(ownRow, frameRowIds.contains(rowId), rowId == View.NO_ID, stripBox != null, bot)) {
        logOnce("media frame: a card that is not a media row keeps WhatsApp's own frame")
        return
    }
    val albumStrip = if (hit == HIT_ALBUM) albumStripOf(media, anchor, row) else 0
    val ring = Math.round(RING_DP * media.resources.displayMetrics.density)
    dropRing(media, ring)
    if (host != null && host !== media) dropRing(host, ring)
    // The silhouette is the only clip: WhatsApp's, the glass's inner round and a colour theme's on these views all go.
    releaseClip(media)
    if (host != null && host !== media) releaseClip(host)
    row.setTag(frameAnchorTag, anchor)
    row.setTag(frameMediaTag, host ?: media)
    val strip: Any? = stripBox ?: albumStrip.takeIf { it != 0 }
    if (strip != null || anchor.getTag(frameStripBoxTag) != null) anchor.setTag(frameStripBoxTag, strip)
    if (stripBox != null) holdStrip(anchor, stripBox)
    clipTo(anchor, false)
    installRim(anchor)
    installEdge(anchor)
    HookLog.hit(hit)
    if (!ownRow && rowId == View.NO_ID && !HookLog.isHit(HIT_NO_ROW_ID)) HookLog.hit(HIT_NO_ROW_ID, row.javaClass.name)
    if (stripBox != null && !HookLog.isHit(HIT_BORDERLESS)) {
        val s = stripOf(anchor)
        HookLog.hit(HIT_BORDERLESS, "tail strip ${Math.abs(s)} px on the ${if (s > 0) "right" else "left"}")
    }
    if (albumStrip != 0 && !HookLog.isHit(HIT_ALBUM_STRIP)) {
        HookLog.hit(HIT_ALBUM_STRIP, "tail strip ${Math.abs(albumStrip)} px on the ${if (albumStrip > 0) "right" else "left"}")
    }
}

/** A bot's row, by the bot image's class or a bot frame it already holds; null while that class is unresolved, so no row is taken on doubt. */
private fun botRow(row: View): Boolean? {
    val cls = botImageClass ?: return null
    return cls.isInstance(row) || (botFrameId != 0 && row.findViewById<View>(botFrameId) != null)
}

/** WhatsApp leaves a borderless album's box unpadded and clips it less the tail strip; read once, before a classic box loses its ring. */
private fun albumStripOf(box: View, anchor: View, row: View): Int {
    (anchor.getTag(frameAlbumStripTag) as? Int)?.let { return it }
    val padded = box.paddingLeft != 0 || box.paddingTop != 0 || box.paddingRight != 0 || box.paddingBottom != 0
    val s = MediaFrameRules.albumStrip(
        padded, if (padded) 0 else tailStripWidth(row), stripCap(box), sideOf(anchor), row.layoutDirection == View.LAYOUT_DIRECTION_RTL,
    )
    anchor.setTag(frameAlbumStripTag, s)
    return s
}

/** WhatsApp's own tail strip in px, from the named getter every row inherits; 0 where it cannot be read. */
private fun tailStripWidth(row: View): Int {
    if (!stripWidthLooked) {
        stripWidthLooked = true
        stripWidthGetter = runCatching { row.javaClass.getMethod("getBorderlessTailStripWidthPx") }.getOrNull()
        if (stripWidthGetter == null) HookLog.skip(HIT_ALBUM_STRIP, "no tail strip getter on ${row.javaClass.name}")
    }
    val m = stripWidthGetter ?: return 0
    if (!m.declaringClass.isInstance(row)) return 0
    return runCatching { m.invoke(row) as? Int }.onFailure { logOnce("media frame strip width threw: ${it.cause ?: it}") }.getOrNull() ?: 0
}

/** WhatsApp picks the strip's side at bind and can inflate the picture late, so each layout of the box refreshes the outline and the picture's clip. */
private fun holdStrip(anchor: View, box: View) {
    releaseImages(box)
    if (box.getTag(frameStripListenerTag) != null) return
    box.setTag(frameStripListenerTag, true)
    box.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
        // Inside the row's layout pass, where a throw takes the UI thread down.
        try {
            if (anchor.getTag(frameStripBoxTag) === v) {
                releaseImages(v)
                anchor.invalidateOutline()
            }
        } catch (t: Throwable) {
            logOnce("media frame strip threw: $t")
        }
    }
}

/** A picture that rounds itself loses that clip too, so the silhouette stays the only one. */
private fun releaseImages(box: View) {
    val g = box as? ViewGroup ?: return
    val cls = wdsImageClass ?: return
    for (i in 0 until g.childCount) {
        val c = g.getChildAt(i) ?: continue
        if (cls.isInstance(c) && c.getTag(frameWdsTag) == null) releaseClip(c)
    }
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

/** A link preview card in a message row loses its corner mask and sits concentric inside the silhouette, as a document card does; a borderless text row's is watched. */
private fun frameLink(card: View) {
    if (anchorOf(card) == null) {
        // A recycled row is bound while out of its list, so a card it gains then is tried again at its first layout, back in the list.
        if (wdsClass?.isInstance(card) == true) {
            card.addOnLayoutChangeListener(linkRetry)
        } else {
            logOnce("media frame: a link preview with no message row above it was left alone")
        }
        return
    }
    if (chatKeepsFrame(card)) return
    if (card.foreground != null) card.foreground = null
    // A card that rounds itself, overflows on purpose or wears another owner's clip keeps its own.
    val own = wdsClass?.isInstance(card) == true || overflows(card) ||
        (card.clipToOutline && card.outlineProvider !is SilhouetteOutline)
    if (own) {
        // A borderless text row's card rounds itself to WhatsApp's bubble; its row is framed while the card shows a large picture.
        if (wdsClass?.isInstance(card) == true && watchLink(card)) return
        logOnce("media frame: a link preview with a clip of its own, or one that overflows, keeps WhatsApp's own frame")
        return
    }
    clipTo(card, true)
    HookLog.hit(HIT_LINK)
}

/** The UPI card's media container is framed like a photo although its row has no root id, and its strip loses its rounded bottom corners. */
private fun frameUpi(container: View, titleId: Int) {
    val strip = upiStrip(container, titleId) ?: return
    // The box is its own host, so a borderless card's tail strip is read from its padding as a photo's is.
    frameMedia(container, container, HIT_UPI, ownRow = true)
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

/** True where a row's content stays where WhatsApp lays it: without the frame, in a row the frame places itself, and in one holding media that can reach WhatsApp's tail strip. */
internal fun keepsContent(row: View, anchor: View): Boolean {
    if (!MEDIA_FRAME_ARMED) return true
    val held = row.getTag(frameAnchorTag)
    val link = anchor.getTag(frameLinkTag) as? LinkFrame
    if (link != null && (held == null || (held === anchor && anchor.getTag(frameStripBoxTag) === link))) {
        // Asked as the link's own layout step asks, so the answer holds whichever listener runs first.
        link.refresh()
        if (link.live()) return true
    } else if (held != null) {
        return true
    }
    if (row.getTag(frameStickerTag) != null || holdsMedia(row)) return true
    // A chat that keeps WhatsApp's own frame watches no link card, so its large picture is looked for here.
    return chatKeepsFrame(row) && showsLargeLink(anchor)
}

/** True while [anchor]'s link card shows a large picture, found through its views. */
private fun showsLargeLink(anchor: View): Boolean {
    if (linkCardId == 0) return false
    val card = anchor.findViewById<View>(linkCardId) ?: return false
    return card.visibility == View.VISIBLE && (shownFrame(card, linkVideoFrameId) || shownFrame(card, linkImageFrameId))
}

private fun shownFrame(card: View, id: Int): Boolean {
    if (id == 0) return false
    val f = card.findViewById<View>(id) ?: return false
    return f !is ViewStub && f.visibility == View.VISIBLE
}

/** True for a row that holds a media box; its layout is built with the row, so the answer is kept. */
private fun holdsMedia(row: View): Boolean {
    mediaRowCache[row]?.let { return it }
    val found = mediaBoxIds.any { row.findViewById<View>(it) != null }
    mediaRowCache[row] = found
    return found
}

/** The glass of a framed row is the bubble's bounds cut to its content, so none shows around the media; true for a framed row. */
internal fun fitToFrame(row: View, b: Rect, out: RectF): Boolean {
    val a = row.getTag(frameAnchorTag) as? View ?: return false
    val held = a.getTag(frameStripBoxTag)
    val strip = stripFrom(held)
    // A reused text row whose card no longer shows a large picture keeps its stock glass until its next layout unframes it.
    if (held is LinkFrame && strip == 0) return false
    if (a.parent === row && a.visibility != View.GONE) {
        val l = maxOf(b.left, MediaFrameRules.frameLeft(a.left, a.right, strip)).toFloat()
        val t = maxOf(maxOf(b.top, 0), a.top).toFloat()
        val r = minOf(b.right, MediaFrameRules.frameRight(a.left, a.right, strip)).toFloat()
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
        // A borderless anchor holds WhatsApp's tail strip on one side, which the silhouette leaves out.
        val strip = if (card) 0 else stripOf(view)
        outline.setRoundRect(
            MediaFrameRules.frameLeft(0, w, strip), 0, MediaFrameRules.frameRight(0, w, strip), h,
            silhouetteRadius(view.resources.displayMetrics.density, gap),
        )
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
        val held = anchor.getTag(frameStripBoxTag)
        val strip = stripFrom(held)
        if (held is LinkFrame && strip == 0) return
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
        box.set(
            MediaFrameRules.frameLeft(0, w, strip) + stroke / 2f, stroke / 2f,
            MediaFrameRules.frameRight(0, w, strip) - stroke / 2f, h - stroke / 2f,
        )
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
    val rim = RimOverlay(g)
    g.setTag(frameRimTag, rim)
    g.overlay.add(rim)
}

/** A row given back drops its rim, so its draws cost nothing. */
private fun removeRim(anchor: View) {
    val rim = anchor.getTag(frameRimTag) as? Drawable ?: return
    anchor.setTag(frameRimTag, null)
    (anchor as? ViewGroup)?.overlay?.remove(rim)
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

/** A WDS rounded frame or picture installs its own clip when WhatsApp picks its corner type and, below Android 13, again at a size change; inside a framed row that clip is turned off again. */
private fun hookWdsClip(loader: ClassLoader) {
    val reopen = object : XC_MethodHook() {
        override fun afterHookedMethod(param: MethodHookParam) {
            val v = param.thisObject as? View ?: return
            val mark = v.getTag(frameWdsTag) ?: return
            // A link card's mark lasts while its row is framed; once its large picture goes, WhatsApp's clip stays.
            if (MediaFrameRules.reopensClip(mark is LinkFrame, mark is LinkFrame && mark.framed())) openClip(v) else v.setTag(frameWdsTag, null)
        }
    }
    WaIds.clazz(loader, WDS_FRAME, "media frame WDS clip")?.let { cls ->
        wdsClass = cls
        wdsClipPath = clipPathOf(cls, "wdsClip", "frame")
        hookReopen(cls, reopen, "wdsClip", "frame")
    }
    // A borderless row's picture can round itself the same way.
    WaIds.clazz(loader, WDS_IMAGE, "media frame WDS image clip")?.let { cls ->
        wdsImageClass = cls
        wdsImageClipPath = clipPathOf(cls, "wdsImageClip", "image")
        hookReopen(cls, reopen, "wdsImageClip", "image")
    }
}

/** A WDS class's own clip path setter; below Android 13 a missing one leaves WhatsApp's path clip on, so the ledger says so. */
private fun clipPathOf(cls: Class<*>, label: String, what: String): Method? {
    val m = runCatching { cls.getMethod("setClipPath", Path::class.java) }.getOrNull()
    if (m == null && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) HookLog.skip("$ARM/$label/setClipPath", "not on the WDS $what")
    return m
}

private fun hookReopen(cls: Class<*>, reopen: XC_MethodHook, label: String, what: String) {
    for (name in arrayOf("setRoundedCornerType", "onSizeChanged")) {
        if (XposedBridge.hookAllMethods(cls, name, reopen).isEmpty()) HookLog.skip("$ARM/$label/$name", "not on the WDS $what")
    }
}

/** A framed view is clipped by the anchor alone, so whatever clip it had goes; WhatsApp's rounded views are marked so theirs stays off. */
private fun releaseClip(v: View) {
    if (wdsClass?.isInstance(v) == true || wdsImageClass?.isInstance(v) == true) v.setTag(frameWdsTag, true)
    openClip(v)
}

private fun openClip(v: View) {
    if (v.clipToOutline) v.clipToOutline = false
    if (v.outlineProvider !== ViewOutlineProvider.BOUNDS) v.outlineProvider = ViewOutlineProvider.BOUNDS
    // Below Android 13 WhatsApp's rounded views clip through a path in their own draw as well.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        val clear = if (wdsClass?.isInstance(v) == true) wdsClipPath else if (wdsImageClass?.isInstance(v) == true) wdsImageClipPath else null
        if (clear != null) runCatching { clear.invoke(v, null) }.onFailure { logOnce("media frame clip path threw: ${it.cause ?: it}") }
    }
}

// ── A link card's large picture ────────────────────────────────────────────────────────

/** A borderless text row holds its card unpadded under its content; the row is watched at every layout, since WhatsApp reuses it for other messages. */
private fun watchLink(card: View): Boolean {
    if (linkTextId == 0 || (linkImageFrameId == 0 && linkVideoFrameId == 0)) return false
    val holder = card.parent as? View ?: return false
    val anchor = holder.parent as? View ?: return false
    if (anchorOf(card) !== anchor) return false
    if (holder.paddingLeft != 0 || holder.paddingTop != 0 || holder.paddingRight != 0 || holder.paddingBottom != 0) return false
    val link = anchor.getTag(frameLinkTag) as? LinkFrame ?: LinkFrame(anchor).also {
        anchor.setTag(frameLinkTag, it)
        // Before the edge nudge's listener, so each layout nudges by what this one decided.
        anchor.addOnLayoutChangeListener(linkListener)
        installEdge(anchor)
    }
    link.adopt(card)
    syncLink(anchor, link)
    return true
}

private val linkListener = View.OnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
    // Inside the row's layout pass, where a throw takes the UI thread down.
    try {
        (v.getTag(frameLinkTag) as? LinkFrame)?.let { syncLink(v, it) }
    } catch (t: Throwable) {
        logOnce("media frame link threw: $t")
    }
}

/** Once, at a card's first layout: inside its anchor's, so the watch it starts takes this same layout and nudges in it. */
private val linkRetry = object : View.OnLayoutChangeListener {
    override fun onLayoutChange(v: View, left: Int, top: Int, right: Int, bottom: Int, oldLeft: Int, oldTop: Int, oldRight: Int, oldBottom: Int) {
        v.removeOnLayoutChangeListener(this)
        // Inside the row's layout pass, where a throw takes the UI thread down.
        try {
            if (anchorOf(v) != null) frameLink(v) else logOnce("media frame: a link preview with no message row above it was left alone")
        } catch (t: Throwable) {
            logOnce("media frame link threw: $t")
        }
    }
}

/** The row is framed while its card shows a large picture, and gets its stock frame back at the first layout where it does not. */
private fun syncLink(anchor: View, link: LinkFrame) {
    val row = anchor.parent as? View ?: return
    link.refresh()
    val held = row.getTag(frameAnchorTag)
    val mine = held === anchor && anchor.getTag(frameStripBoxTag) === link
    when (MediaFrameRules.linkStep(mine, link.live(), held != null && !mine)) {
        1 -> frameLinkRow(anchor, row, link)
        -1 -> unframeLinkRow(anchor, row, link)
        else -> if (mine) holdLinkRow(row, link)
    }
}

/** Framed as a captioned borderless photo is: the large picture meets the glass, less WhatsApp's tail strip, and the text below sits on the glass. */
private fun frameLinkRow(anchor: View, row: View, link: LinkFrame) {
    if (link.shown() == null) return
    if (anchor.outlineProvider !is SilhouetteOutline) link.keep(anchor)
    row.setTag(frameAnchorTag, anchor)
    anchor.setTag(frameStripBoxTag, link)
    holdLinkRow(row, link)
    clipTo(anchor, false)
    installRim(anchor)
    installEdge(anchor)
    HookLog.hit(HIT_LINK_LARGE)
}

/** The picture on show is the media the rim follows, and its clip and the card's stay off, a picture inflated late included. */
private fun holdLinkRow(row: View, link: LinkFrame) {
    val shown = link.shown() ?: return
    if (row.getTag(frameMediaTag) !== shown) row.setTag(frameMediaTag, shown)
    link.placeOverlays(link.liveStrip())
    link.card?.let { if (it.getTag(frameWdsTag) !== link) releaseLink(it, link) }
    val g = shown as? ViewGroup ?: return
    for (i in 0 until g.childCount) {
        val c = g.getChildAt(i) ?: continue
        if (wdsImageClass?.isInstance(c) == true && c.getTag(frameWdsTag) !== link) releaseLink(c, link)
    }
}

/** A reused row gets its stock frame back: the tags and the rim go and the anchor's own outline and clip return. */
private fun unframeLinkRow(anchor: View, row: View, link: LinkFrame) {
    row.setTag(frameAnchorTag, null)
    row.setTag(frameMediaTag, null)
    anchor.setTag(frameStripBoxTag, null)
    link.giveBack(anchor)
    link.placeOverlays(0)
    removeRim(anchor)
    HookLog.hit(HIT_LINK_BACK)
}

/** A link picture's overlays that hang from the strip's side move in by it, so each keeps WhatsApp's inset from the part the frame shows. */
private fun placeOverlaysIn(frame: View?, strip: Int) {
    val g = frame as? ViewGroup ?: return
    for (i in 0 until g.childCount) {
        val c = g.getChildAt(i) ?: continue
        val tx = MediaFrameRules.overlayShift(strip, overlaySide(c, g)).toFloat()
        if (tx == 0f && c.getTag(frameOverlayTag) == null) continue
        // A translation, so the picture's own layout passes leave it where it is.
        if (c.translationX != tx) c.translationX = tx
        c.setTag(frameOverlayTag, if (tx != 0f) true else null)
    }
}

/** The edge an overlay hangs from by its gravity, -1 left, 1 right, 0 neither; the logo's shadow fills the picture and is drawn at its end. */
private fun overlaySide(c: View, frame: View): Int {
    if (linkShadowId != 0 && c.id == linkShadowId) return if (frame.layoutDirection == View.LAYOUT_DIRECTION_RTL) -1 else 1
    val lp = c.layoutParams as? FrameLayout.LayoutParams ?: return 0
    val g = lp.gravity
    if (g == FrameLayout.LayoutParams.UNSPECIFIED_GRAVITY) {
        // Read as filling the frame, as the picture does; a narrower one would hang from the start and is only reported.
        if (lp.width != ViewGroup.LayoutParams.MATCH_PARENT) logOnce("media frame: a link picture overlay with no gravity stays where WhatsApp lays it")
        return 0
    }
    return when (Gravity.getAbsoluteGravity(g, frame.layoutDirection) and Gravity.HORIZONTAL_GRAVITY_MASK) {
        Gravity.LEFT -> -1
        Gravity.RIGHT -> 1
        else -> 0
    }
}

/** Marked with its watch, so the reopen hook keeps the clip off only while the row is framed. */
private fun releaseLink(v: View, link: LinkFrame) {
    if (wdsClass?.isInstance(v) == true || wdsImageClass?.isInstance(v) == true) v.setTag(frameWdsTag, link)
    openClip(v)
}

/** A borderless text row's link card and the views that decide its frame; WhatsApp builds a new card after binding a message without one. */
private class LinkFrame(private val anchor: View) {
    var card: View? = null
        private set
    private var text: View? = null
    private var image: View? = null
    private var video: View? = null
    private var outline: ViewOutlineProvider? = null
    private var clips = false

    fun adopt(c: View) {
        if (card === c) return
        card = c
        text = null
        image = null
        video = null
    }

    /** Finds the card's views again where a stub has inflated since; a card WhatsApp took out is let go, pictures and all. */
    fun refresh() {
        val c = card ?: return
        if (c.parent == null) {
            card = null
            text = null
            image = null
            video = null
            return
        }
        if (stale(text)) text = find(c, linkTextId)
        if (stale(image)) image = find(c, linkImageFrameId)
        if (stale(video)) video = find(c, linkVideoFrameId)
    }

    private fun stale(v: View?): Boolean = v == null || v is ViewStub || v.parent == null

    private fun find(c: View, id: Int): View? = if (id == 0) null else c.findViewById(id)

    /** The frame of the large picture on show, or null. */
    fun shown(): View? = video?.takeIf { it.visibility == View.VISIBLE } ?: image?.takeIf { it.visibility == View.VISIBLE }

    /** The picture on show moves its overlays in by [strip]; the other picture's go back. */
    fun placeOverlays(strip: Int) {
        val s = shown()
        placeOverlaysIn(video, if (video === s) strip else 0)
        placeOverlaysIn(image, if (image === s) strip else 0)
    }

    private fun strip(): Int = text?.let { paddedStrip(it) } ?: 0

    /** The strip while the card frames its row, else 0; the glass and the rim read it once a frame. */
    fun liveStrip(): Int {
        val c = card ?: return 0
        val holder = c.parent as? View
        val s = strip()
        val framing = MediaFrameRules.linkFramed(
            holder != null && holder.parent === anchor,
            c.visibility == View.VISIBLE && holder?.visibility == View.VISIBLE,
            shown() != null,
            s,
        )
        return if (framing) s else 0
    }

    fun live(): Boolean = liveStrip() != 0

    /** True while the row is framed for this card and the card still shows a large picture. */
    fun framed(): Boolean =
        live() && (anchor.parent as? View)?.getTag(frameAnchorTag) === anchor && anchor.getTag(frameStripBoxTag) === this

    /** The anchor's own outline and clip, given back when the row is unframed. */
    fun keep(a: View) {
        outline = a.outlineProvider
        clips = a.clipToOutline
    }

    fun giveBack(a: View) {
        a.outlineProvider = outline ?: ViewOutlineProvider.BACKGROUND
        a.clipToOutline = clips
        outline = null
        clips = false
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
        (v.parent as? View)?.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            runCatching { syncChip(v) }.onFailure { logOnce("media frame (time chip) threw: $it") }
        }
    }
}

private fun syncChip(v: View) {
    val have = v.getTag(frameChipTag) as? MediaChip
    val anchor = anchorOf(v)
    val media = if (MEDIA_FRAME_ARMED && anchor != null) mediaUnder(anchor, v) else null
    if (anchor == null || media == null) {
        if (have != null && v.background === have) v.background = null
        have?.hide()
        return
    }
    if (v.width <= 0 || v.height <= 0) return
    val chip = have ?: MediaChip().also { v.setTag(frameChipTag, it) }
    // A borderless row's wrapper ends at the time itself, so there the chip lies on the picture, which has room past it.
    val bed = if (anchor.getTag(frameStripBoxTag) is View) media else null
    chip.fit(v, bed, anchor)
    if (bed != null) {
        if (v.background === chip) v.background = null
        if (chip.place(bed)) HookLog.hit(HIT_CHIP)
    } else if (v.background !== chip) {
        chip.place(null)
        v.background = chip
        HookLog.hit(HIT_CHIP)
    }
}

/** The framed media whose bottom edge the date starts above, so the time lies over the picture; null otherwise. */
private fun mediaUnder(anchor: View, v: View): View? {
    val row = anchor.parent as? View ?: return null
    if (row.getTag(frameAnchorTag) !== anchor) return null
    val media = row.getTag(frameMediaTag) as? View ?: return null
    if (media.height <= 0) return null
    return if (topIn(anchor, v) < topIn(anchor, media) + media.height - v.resources.displayMetrics.density) media else null
}

private class MediaChip : Drawable() {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = CHIP_FILL }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val box = RectF()
    private val inner = RectF()
    private var stroke = 1f

    /** The media box whose overlay draws this chip; null while the chip is its wrapper's background. */
    private var bed: View? = null

    /** The chip hugs what the wrapper [v] holds, a little further each side; on a [media] box, it sits where [v] lies over it. */
    fun fit(v: View, media: View?, anchor: View) {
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
        val inWrapper = media == null
        box.set(
            MediaFrameRules.chipLeft(l.toFloat(), ext, inWrapper), 0f,
            MediaFrameRules.chipRight(r.toFloat(), ext, v.width.toFloat(), inWrapper), v.height.toFloat(),
        )
        if (media != null) {
            box.offset((leftIn(anchor, v) - leftIn(anchor, media)).toFloat(), (topIn(anchor, v) - topIn(anchor, media)).toFloat())
            // An overlay is invalidated by its drawable's bounds, and nothing else sets them.
            setBounds(box.left.toInt() - 1, box.top.toInt() - 1, box.right.toInt() + 1, box.bottom.toInt() + 1)
        }
        stroke = chipRimWidth(v)
        rim.strokeWidth = stroke
        rim.color = chipRim(v)
        invalidateSelf()
    }

    /** Moves the chip onto [to]'s overlay, or off the one it was on for null; true when it lands on a box it was not on. */
    fun place(to: View?): Boolean {
        if (bed === to) return false
        bed?.overlay?.remove(this)
        bed = to
        to?.overlay?.add(this)
        return to != null
    }

    /** Draws nothing until the next fit. */
    fun hide() {
        if (box.isEmpty) return
        box.setEmpty()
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
