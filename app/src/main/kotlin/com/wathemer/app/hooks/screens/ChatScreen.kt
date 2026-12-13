// The chat screen's options: header style, input bar, send button, name, spacing, date pill and bubble corners.
package com.wathemer.app.hooks.screens

import android.app.Application
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.widget.AbsListView
import android.widget.ListView
import android.widget.TextView
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.glass.IOS_STYLE
import com.wathemer.app.hooks.glass.activityOf
import com.wathemer.app.hooks.glass.dp
import com.wathemer.app.hooks.glass.inEditMessage
import com.wathemer.app.hooks.glass.keepStockPadding
import com.wathemer.app.hooks.glass.sendColored
import com.wathemer.app.hooks.glass.tagKey
import com.wathemer.app.util.ScreenOptions
import kotlin.math.roundToInt

internal object ChatScreen {

    private const val OFF = 0
    private const val CAPSULE = 1
    private const val SPLIT = 2
    private const val BAR = 3

    private const val ARM_HEADER = "screens/chat/header"
    private const val ARM_INPUT = "screens/chat/input"
    private const val ARM_SEND = "screens/chat/send"
    private const val ARM_NAME = "screens/chat/name"
    private const val ARM_SPACING = "screens/chat/spacing"
    private const val ARM_DATE = "screens/chat/date"
    private const val ARM_CORNERS = "screens/chat/corners"

    private const val HIT_SEND = 1
    private const val HIT_SPACING = 2
    private const val HIT_DATE = 4
    private const val HIT_CORNERS = 8
    private const val HIT_HEADER = 16
    private const val HIT_INPUT = 32
    private const val HIT_NAME = 64

    /** The rounded square's corner as a share of the button's side. */
    private const val SEND_CORNER_FRACTION = 0.31f

    /** Blank air added between every two message rows. */
    private const val ROOMY_GAP_DP = 7f

    /** Soft corners: the bubble radius and the join corner kept where grouped bubbles meet. */
    private const val SOFT_RADIUS_DP = 10f
    private const val SOFT_FLAT_DP = 3f

    private const val DATE_SHADOW_DP = 3f
    private const val DATE_SHADOW_ON_LIGHT_TEXT = 0x99000000.toInt()
    private const val DATE_SHADOW_ON_DARK_TEXT = 0x66FFFFFF

    private var header = OFF
    private var sendRounded = false
    private var nameCentred = false
    private var spaceRoomy = false
    private var dateText = false
    private var cornersSoft = false

    private var hits = 0

    private val plainDateTag = tagKey("wathemer-chat-plain-date")

    fun install(app: Application) {
        header = when (ScreenOpts.of(ScreenOptions.CHAT_HEADER)) {
            "capsule" -> CAPSULE
            "separate" -> SPLIT
            "full" -> BAR
            else -> OFF
        }
        sendRounded = ScreenOpts.on(ScreenOptions.CHAT_SEND)
        nameCentred = ScreenOpts.on(ScreenOptions.CHAT_NAME)
        spaceRoomy = ScreenOpts.on(ScreenOptions.CHAT_SPACING)
        dateText = ScreenOpts.on(ScreenOptions.CHAT_DATE)
        cornersSoft = ScreenOpts.on(ScreenOptions.CHAT_CORNERS)
        when {
            headerChanges() -> HookLog.arm(ARM_HEADER, ScreenOpts.of(ScreenOptions.CHAT_HEADER))
            header == CAPSULE -> HookLog.skip(ARM_HEADER, "WaThemer's own glass already draws one capsule")
        }
        if (ScreenOpts.on(ScreenOptions.CHAT_INPUT)) HookLog.arm(ARM_INPUT)
        if (sendRounded) HookLog.arm(ARM_SEND)
        if (nameCentred) HookLog.arm(ARM_NAME)
        if (spaceRoomy) HookLog.arm(ARM_SPACING)
        if (dateText) HookLog.arm(ARM_DATE)
        if (cornersSoft) HookLog.arm(ARM_CORNERS)
        // After the arms: a resolver that finds nothing records its skip over the armed entry.
        ChatScreenInput.resolve(app)
        if (!ScreenOpts.glass) ScreensPlainChat.install(app)
    }

    /** True in the conversation Activity; the status reply sheet and Send money borrow the chat's footer id and keep the stock shapes. */
    fun inChat(v: View): Boolean = activityOf(v)?.javaClass?.name?.endsWith(".Conversation") == true

    private fun hit(bit: Int, name: String) {
        if (hits and bit != 0) return
        hits = hits or bit
        HookLog.hit(name)
    }

    /** The ledger lines for what ran; each logs once. */
    fun noteHeader() {
        if (header == SPLIT || header == BAR) hit(HIT_HEADER, ARM_HEADER)
    }

    /** Capsule changes a pixel only under New Glass Style, which splits the header by default. */
    fun noteCapsule() {
        if (header == CAPSULE && IOS_STYLE) hit(HIT_HEADER, ARM_HEADER)
    }

    fun noteInput() = hit(HIT_INPUT, ARM_INPUT)

    fun noteName() = hit(HIT_NAME, ARM_NAME)

    fun noteSend() = hit(HIT_SEND, ARM_SEND)

    // ── Header ──
    /** Back and the actions as their own glass pieces over a live band; Off draws this under New Glass Style. */
    fun splitHeader(): Boolean = if (header == OFF) IOS_STYLE else header == SPLIT

    /** One straight glass bar from the screen's top edge, no pieces. */
    fun barHeader(): Boolean = header == BAR

    /** The band behind the header frosts the messages and the list is clipped at its bottom edge. */
    fun liveBand(): Boolean = IOS_STYLE || header == SPLIT || header == BAR

    /** Capsule under WaThemer's own glass is Off's look, so only the other cases change a pixel. */
    private fun headerChanges(): Boolean = header == SPLIT || header == BAR || (header == CAPSULE && IOS_STYLE)

    /** The name and the status line sit on the bar's middle. */
    fun centredName(): Boolean = nameCentred

    // ── Send ──
    /** The send pane's corner in px for a pane [h] tall, in the chat or its edit screen with an uncoloured send button; negative keeps the pill's own. */
    fun sendCorner(footer: View, h: Int): Float {
        if (!sendRounded || sendColored || !(inChat(footer) || inEditMessage(footer))) return -1f
        hit(HIT_SEND, ARM_SEND)
        return h * SEND_CORNER_FRACTION
    }

    /** The rounded square's corner in px for a send disc [h] tall, the same share of the side the glass pane takes. */
    fun sendCornerPx(h: Int): Float = h * SEND_CORNER_FRACTION

    // ── Bubbles ──
    /** The glass bubble radius in dp; [base] is the default. */
    fun bubbleRadiusDp(base: Float): Float {
        if (!cornersSoft) return base
        hit(HIT_CORNERS, ARM_CORNERS)
        return SOFT_RADIUS_DP
    }

    /** The flat corner kept where grouped bubbles meet, in dp; roomy spacing leaves them nothing to meet. */
    fun bubbleFlatDp(base: Float): Float = when {
        spaceRoomy -> 0f
        cornersSoft -> minOf(base, SOFT_FLAT_DP)
        else -> base
    }

    // ── Spacing ──
    /** Roomy: the list's divider becomes blank air between rows; the theme's grey divider is dropped, WhatsApp only zeroes its height. */
    fun spaceList(list: AbsListView) {
        if (!spaceRoomy) return
        val lv = list as? ListView ?: return
        val want = lv.dp(ROOMY_GAP_DP).roundToInt()
        if (lv.dividerHeight == want && lv.divider == null) return
        lv.divider = null
        lv.dividerHeight = want
        hit(HIT_SPACING, ARM_SPACING)
    }

    /** True when [list] needs no write: roomy spacing is off, or its blank gap is in place. */
    fun spaced(list: ListView): Boolean = !spaceRoomy || (list.divider == null && list.dividerHeight == list.dp(ROOMY_GAP_DP).roundToInt())

    // ── Date ──
    /** The date label's fill goes and its stock padding stays, so the row keeps its height; false leaves the view to the glass pill. */
    fun plainDate(v: View): Boolean {
        if (!dateText) return false
        paintPlainDate(v)
        // WhatsApp sets the label's fill at every bind, so the paint re-runs on layout.
        if (v.getTag(plainDateTag) == null) {
            v.setTag(plainDateTag, true)
            v.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ -> runCatching { paintPlainDate(view) } }
        }
        hit(HIT_DATE, ARM_DATE)
        return true
    }

    private fun paintPlainDate(v: View) {
        keepStockPadding(v)
        val bg = v.background
        if (!(bg is ColorDrawable && bg.color == Color.TRANSPARENT)) v.background = ColorDrawable(Color.TRANSPARENT)
        val tv = v as? TextView ?: return
        // Plain text floats over wallpaper and bubbles, so it gets a soft shadow of the opposite brightness.
        val shade = if (Color.luminance(tv.currentTextColor) < 0.5f) DATE_SHADOW_ON_DARK_TEXT else DATE_SHADOW_ON_LIGHT_TEXT
        val radius = v.dp(DATE_SHADOW_DP)
        if (tv.shadowColor != shade || tv.shadowRadius != radius) tv.setShadowLayer(radius, 0f, v.dp(1f), shade)
    }
}
