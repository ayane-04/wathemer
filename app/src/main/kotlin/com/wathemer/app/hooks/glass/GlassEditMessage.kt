// Edit message is a translucent window over its chat: WhatsApp's own dim stays, and the chat's glass dresses this screen's pieces.
package com.wathemer.app.hooks.glass

import android.app.Activity
import android.content.res.ColorStateList
import android.content.res.Resources
import android.graphics.Color
import android.graphics.RectF
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.ImageView
import com.wathemer.app.hooks.ActivityLifecycle
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.ModulePrefs
import com.wathemer.app.hooks.screens.ChatScreen
import com.wathemer.app.hooks.waId
import com.wathemer.app.settings.prefs.Prefs
import java.lang.ref.WeakReference
import kotlin.math.roundToInt

/** The edit screen's Activity: its views carry the chat's own ids, so a treatment keyed on them reaches it unless scoped. */
internal const val EDIT_MESSAGE_ACTIVITY = "com.whatsapp.conversation.EditMessageActivity"

/** True for a view of the edit screen's window, or of a dialog it raises. */
internal fun inEditMessage(v: View): Boolean = activityOf(v)?.javaClass?.name == EDIT_MESSAGE_ACTIVITY

internal object GlassEditMessage {

    private const val LABEL = "edit message"

    /** True once the glass is installed to dress the edit screen; without it the screen keeps every stock fill. */
    @Volatile
    var dressed = false
        private set

    private var barId = 0
    private var rowId = 0
    private var inputId = 0
    private var sendOwnerId = 0
    private var sendId = 0
    private var bubblesId = 0

    private val armedTag = tagKey("wathemer-edit-message")

    /** On the send glyph once its own listener keeps its colour. */
    private val glyphTag = tagKey("wathemer-edit-message-glyph")

    /** The send glyph's colour on glass: the user's send icon colour where one is set, else the chat's white. */
    private var glyph = Color.WHITE

    private val inputAt = IntArray(2)
    private val rowAt = IntArray(2)
    private val ownerAt = IntArray(2)

    fun install(res: Resources, pkg: String) {
        barId = res.waId("toolbar", pkg)
        rowId = res.waId("edit_layout", pkg)
        inputId = res.waId("input_layout", pkg)
        sendOwnerId = res.waId("conversation_entry_action_button", pkg)
        sendId = res.waId("send", pkg)
        bubblesId = res.waId("message_bubble_container", pkg)
        if (barId == 0 || rowId == 0 || inputId == 0) {
            HookLog.skip("glass/editMessage", "the edit screen's ids did not resolve")
            return
        }
        runCatching {
            val p = ModulePrefs.open()
            p.reload()
            p.getInt(Prefs.COMPOSE_SEND_ICON, 0).takeIf { it != 0 }?.let { glyph = it }
        }.onFailure { logOnce("$LABEL: send icon colour unreadable, the glyph stays white: $it") }
        // The first resume comes before the first traversal, so every pane the window builds finds the chat's wallpaper.
        ActivityLifecycle.onCreated("glassEditMessage") { a ->
            if (a.javaClass.name == EDIT_MESSAGE_ACTIVITY) arm(a)
        }
        dressed = true
        HookLog.arm("glass/editMessage")
    }

    /** The edit screen's bar: WhatsApp picks its title colour from the bar's stock fill, so that fill must land before the glass clears it. */
    fun isBar(v: View): Boolean = barId != 0 && v.id == barId

    /** The edit screen's bar under the glass: cleared here once its chat's wallpaper can stand behind it, never by the page handler. */
    fun ownsBar(v: View): Boolean = dressed && isBar(v) && inEditMessage(v)

    /** The edit screen's send glyph once its own listener keeps its colour; a white set once at attach would fight it. */
    fun ownsGlyph(v: View): Boolean = v.getTag(glyphTag) != null

    private fun arm(a: Activity) {
        val decor = a.window?.decorView ?: return
        if (decor.getTag(armedTag) != null) return
        decor.setTag(armedTag, true)
        val content = decor.findViewById<View>(android.R.id.content) as? FrameLayout ?: return
        val observer = decor.viewTreeObserver
        // First: GlassHook leaves this glyph to it, so no later piece may cost the send button.
        runCatching { keepGlyph(content, observer) }.onFailure { logOnce("$LABEL glyph threw: $it") }
        var lentImage = lend(decor)
        val bar = content.findViewById<View>(barId) as? ViewGroup
        if (lentImage != null && bar != null) clearBg(bar, "edit message bar")
        val row = content.findViewById<View>(rowId)
        val input = content.findViewById<View>(inputId)
        val owner = if (sendOwnerId != 0) content.findViewById<View>(sendOwnerId) else null
        var host: WeakReference<View>? = null
        val backdrop = {
            host?.get()?.takeIf { it.isAttachedToWindow && it.isShown }
                ?: chatListHost()?.also { host = WeakReference(it) }
        }
        // Each piece stands alone: a layout WhatsApp changes costs that piece, never the others.
        val panes = ArrayList<TrackingPane>(2)
        runCatching {
            val page = if (row != null && input != null) pageOf(content, input) else null
            if (row == null || input == null || page == null) {
                logOnce("$LABEL: no compose row found, so no glass pill")
            } else {
                panes.add(
                    TrackingPane(
                        content, page, "$LABEL pill", { composeRecipe(content) },
                        { out -> pillRect(row, input, owner, out) }, backdrop,
                        { box -> composeRadius(content, box.height()) },
                    ),
                )
                clearBg(input, "edit message input")
            }
        }.onFailure { logOnce("$LABEL pill threw: $it") }
        if (owner != null) runCatching {
            val page = pageOf(content, owner) ?: return@runCatching
            panes.add(
                TrackingPane(
                    content, page, "$LABEL send", { composeRecipe(content) },
                    { out -> boxOf(owner, out) }, backdrop,
                    { box -> composeRadius(content, box.height(), ChatScreen.sendCorner(owner, box.height().roundToInt())) },
                ),
            )
        }.onFailure { logOnce("$LABEL send pane threw: $it") }
        val barPage = bar?.let { pageOf(content, it) }
        observer.addOnGlobalLayoutListener {
            runCatching {
                // Asked again while no lent picture is shown: the chat can come up after this window, or be rebuilt under it.
                if (lentImage?.parent == null) lend(decor)?.let { image ->
                    lentImage = image
                    // Every pane built before it takes the chat's wallpaper now, and the bar clears over it.
                    GlassHook.reresolveUnderlays(decor)
                    if (bar != null) clearBg(bar, "edit message bar")
                }
                val ios = iosGlassFor(content)
                for (p in panes) p.pane.params.ios = ios
                if (lentImage != null && bar != null && barPage != null) syncHeader(content, bar, barPage)
            }.onFailure { logOnce("$LABEL sync threw: $it") }
        }
        if (GLASS_BUBBLES && bubblesId != 0) runCatching {
            val bubbles = content.findViewById<View>(bubblesId) as? ViewGroup ?: return@runCatching
            registerMessageList(bubbles)
            var scrolled = bubbles.scrollY
            observer.addOnScrollChangedListener {
                // A scroll inside this box moves the bubble without redrawing it, and its glass reads its place as it draws.
                if (bubbles.scrollY != scrolled) {
                    scrolled = bubbles.scrollY
                    for (i in 0 until bubbles.childCount) bubbles.getChildAt(i)?.invalidate()
                }
            }
        }.onFailure { logOnce("$LABEL bubble threw: $it") }
        val lent = lentImage != null
        HookLog.hit("glass/editMessage", if (lent) "over its chat's wallpaper" else "no chat window yet")
        if (!lent) logOnce("$LABEL: no chat window found yet, so its bar stays stock and its panes show the home wallpaper")
    }

    /** Keeps the enabled send glyph in the chat's colour, as WhatsApp tints it again whenever it can or cannot send. */
    private fun keepGlyph(content: View, observer: ViewTreeObserver) {
        if (sendId == 0) return
        val send = content.findViewById<View>(sendId) as? ImageView ?: return
        val want = glyph
        observer.addOnPreDrawListener {
            runCatching {
                if (send.isEnabled && send.imageTintList?.defaultColor != want) send.imageTintList = ColorStateList.valueOf(want)
            }
            true
        }
        send.setTag(glyphTag, true)
    }

    /** The page's own frame in [content] holding [v]: panes go in under it, so WhatsApp's icons and text draw over them. */
    private fun pageOf(content: ViewGroup, v: View): View? {
        var p: View = v
        while (p.parent !== content) p = p.parent as? View ?: return null
        return p
    }

    /** Hands this window the chat's wallpaper, as it has none of its own: its glass then shows what the chat behind it shows. */
    private fun lend(decor: View): ImageView? {
        val chat = convCoordRef?.get()?.takeIf { it.isAttachedToWindow && it.rootView !== decor } ?: return null
        val image = wallpaperImageOf(chat) ?: return null
        decor.setTag(wallpaperImageTag, image)
        return image
    }

    /** The chat's message list host, its compose pill's own backdrop, found as its footer sync finds it. */
    private fun chatListHost(): View? {
        val footer = convFooterRef?.get()?.takeIf { it.isAttachedToWindow } ?: return null
        return (footer.parent as? ViewGroup)?.let { convListHost(it) }?.takeIf { it.isShown }
    }

    /** The chat's header in its chosen form: the band and one capsule, the band and Back's circle, or the band alone. */
    private fun syncHeader(content: FrameLayout, bar: ViewGroup, page: View) {
        when {
            ChatScreen.barHeader() -> syncLocationBand(bar, LABEL)
            ChatScreen.splitHeader() -> {
                syncLocationBand(bar, LABEL)
                syncHeaderButtons(content, bar, null, page)
            }
            else -> ensureFolderHeader(bar, LABEL)
        }
    }

    /** The chat's pill in screen px: the input grown by the chat's pad, inside the row, its start no nearer the edge than the send's end. */
    private fun pillRect(row: View, input: View, owner: View?, out: RectF): Boolean {
        if (!input.isShown || input.width <= 0 || input.height <= 0 || row.width <= 0) return false
        input.getLocationOnScreen(inputAt)
        row.getLocationOnScreen(rowAt)
        val pad = input.dp(COMPOSE_PILL_PAD_DP)
        val rowRight = (rowAt[0] + row.width).toFloat()
        var floor = rowAt[0].toFloat()
        if (owner != null && owner.isShown && owner.width > 0) {
            owner.getLocationOnScreen(ownerAt)
            floor += (rowRight - (ownerAt[0] + owner.width)).coerceAtLeast(0f)
        }
        out.set(
            maxOf(inputAt[0] - pad, floor),
            maxOf(inputAt[1] - pad, rowAt[1].toFloat()),
            minOf(inputAt[0] + input.width + pad, rowRight),
            minOf(inputAt[1] + input.height + pad, (rowAt[1] + row.height).toFloat()),
        )
        return true
    }

    /** [v]'s own box in screen px; false while it is not on screen. */
    private fun boxOf(v: View, out: RectF): Boolean {
        if (!v.isShown || v.width <= 0 || v.height <= 0) return false
        v.getLocationOnScreen(ownerAt)
        out.set(ownerAt[0].toFloat(), ownerAt[1].toFloat(), (ownerAt[0] + v.width).toFloat(), (ownerAt[1] + v.height).toFloat())
        return true
    }
}
