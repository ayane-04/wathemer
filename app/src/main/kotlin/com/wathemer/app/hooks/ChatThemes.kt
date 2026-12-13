// Per-chat themes on the hook side: the chat each Conversation and each info screen shows, its look resolved once, and a
// foreground pointer for the link spans. Nothing here installs unless Chat themes was switched on when WhatsApp started.
package com.wathemer.app.hooks

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.ColorStateList
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.View
import com.wathemer.app.hooks.wallpaper.ChatWallpapers
import com.wathemer.app.settings.prefs.BubbleStyles
import com.wathemer.app.settings.prefs.ChatThemeLibrary
import com.wathemer.app.settings.prefs.ChatWallpaperLibrary
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.prefs.TickStyles
import de.robv.android.xposed.XposedBridge
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReferenceArray

object ChatThemes {

    private const val TAG = "WaThemer.ChatThemes"

    /** One slot per side, collapse state and flag combination the bubble factory takes. */
    const val MADE_SLOTS = 80

    /** A drawable made for one factory slot, kept with the instance it came from so a rebuilt provider is noticed. */
    class Made(val source: Drawable, val copy: Drawable)

    /** A chat's own bubble shape for one side under glass: its registry index and what glass makes of it. */
    class GlassSide(val style: Int, val kind: BubbleShapes.GlassKind) {
        /** True when glass draws the shape: a mask it shapes, or colour art. */
        val drawn: Boolean get() = kind != BubbleShapes.GlassKind.NONE
    }

    /** One chat's look; a section the theme never mentioned is off and the main look stays, and an unset colour is 0. */
    class Look internal constructor(
        val jid: String,
        val stamp: Int,
        val colours: Boolean,
        val leftBg: Int,
        val rightBg: Int,
        val leftText: Int,
        val rightText: Int,
        val leftDate: Int,
        val rightDate: Int,
        val toolbarBg: Int,
        val toolbarIcons: Int,
        val headerTitle: Int,
        val headerSubtitle: Int,
        val barBg: Int,
        val entryText: Int,
        val sendBg: Int,
        val sendIcon: Int,
        val iconTint: Int,
        val link: Int,
        val styled: Boolean,
        val styleIn: Int,
        val styleOut: Int,
        val ticked: Boolean,
        val tick: Int,
    ) {
        /** Built once with the look, so a bubble or a bar bind allocates no filter. */
        val leftBgFilter: PorterDuffColorFilter? = filterOf(leftBg)
        val rightBgFilter: PorterDuffColorFilter? = filterOf(rightBg)
        val barBgFilter: PorterDuffColorFilter? = filterOf(barBg)
        val sendBgFilter: PorterDuffColorFilter? = filterOf(sendBg)
        val sendIconTint: ColorStateList? = tintOf(sendIcon)
        val iconTintList: ColorStateList? = tintOf(iconTint)

        /** True when the theme sets a bubble text or time colour; without one the text hooks have nothing to do here. */
        val paintsBubbleText: Boolean = colours && (leftText != 0 || rightText != 0 || leftDate != 0 || rightDate != 0)

        /** The chat's finished bubble drawable per factory slot, so a bind finds it instead of building one. */
        val made = AtomicReferenceArray<Made>(MADE_SLOTS)

        fun bgFilter(outgoing: Boolean): PorterDuffColorFilter? = if (outgoing) rightBgFilter else leftBgFilter

        fun bg(outgoing: Boolean): Int = if (outgoing) rightBg else leftBg

        fun style(outgoing: Boolean): Int = if (outgoing) styleOut else styleIn

        /** True when this chat's bubbles differ from the main look in any way the hooks can draw. */
        val drawsBubbles: Boolean get() = colours || styled

        /** True when the theme sets a bubble fill, which is what the edge-leak fixes exist for. */
        val tintsBubbles: Boolean get() = colours && (leftBg != 0 || rightBg != 0)

        private val glassIn = lazy(LazyThreadSafetyMode.PUBLICATION) { glassSideOf(outgoing = false) }
        private val glassOut = lazy(LazyThreadSafetyMode.PUBLICATION) { glassSideOf(outgoing = true) }

        /** The chat's own shape for a side under glass, worked out on first ask; null leaves the side to the main look. */
        fun glassSide(outgoing: Boolean): GlassSide? = (if (outgoing) glassOut else glassIn).value

        /** True when glass draws a shape of this chat's own on either side; only then does the chat keep WhatsApp's own media frame. */
        val drawsPack: Boolean get() = glassSide(false)?.drawn == true || glassSide(true)?.drawn == true

        /** Set by whoever starts loading this chat's packs, so a second Conversation of the same look does not start it again. */
        val prewarmed = AtomicBoolean(false)

        private fun glassSideOf(outgoing: Boolean): GlassSide? {
            val style = if (styled) style(outgoing) else 0
            if (style <= 0) return null
            val kind = BubbleShapes.chatGlassKind(style, if (outgoing) 3 else 2)
            XposedBridge.log("$TAG: a chat's ${if (outgoing) "outgoing" else "incoming"} side takes style $style; glass draws it as $kind")
            HookLog.hit("chat/glassBubbles", "style $style is $kind")
            return GlassSide(style, kind)
        }
    }

    private class Slot(val jid: String, val look: Look?) {
        /** Set once the chat has been told to start over, so a second resume cannot ask again. */
        var restarted = false
    }

    private val xprefs: ModulePrefs.WtPrefs by lazy { ModulePrefs.open() }

    /** True when Chat themes was on at start; every hook for it installs only then. */
    @Volatile var enabled = false
        private set

    /** Bubble fills and solid shapes reach a chat only on solid bubbles; under glass a chat's shape goes through the glass hook. */
    @Volatile var bubblesFollow = false
        private set

    /** The foreground chat's or info screen's look, set on resume; only link spans read it, as they redraw every frame and heal. */
    @Volatile private var active: Look? = null

    @Volatile private var json: String? = null
    @Volatile private var list: List<ChatThemeLibrary.Entry> = emptyList()

    /** Keyed by stamp, which is unique for the life of the store; guarded by the object's lock. */
    private val looks = HashMap<Int, Look>()

    /** Weak: a finished Activity leaves no trace, and no value reaches its key. */
    private val slots: MutableMap<Activity, Slot> = Collections.synchronizedMap(WeakHashMap())

    /** The info screens a chat's theme reaches, each with the Intent extra that names its chat (a raw jid string). */
    private val INFO_EXTRAS = mapOf(
        "com.whatsapp.chatinfo.ContactInfoActivity" to "jid",
        "com.whatsapp.chatinfo.group.GroupChatInfoActivity" to "gid",
        "com.whatsapp.chatinfo.BroadcastListChatInfoActivity" to "gid",
        "com.whatsapp.chatinfo.newsletter.NewsletterInfoActivity" to "jid",
    )

    /** Kept apart from [slots], so no chat-only surface ever mistakes an info window for a chat. */
    private val infoSlots: MutableMap<Activity, Slot> = Collections.synchronizedMap(WeakHashMap())

    /** Module log lines already written, so each distinct case prints once. */
    private val noted: MutableSet<String> = Collections.synchronizedSet(HashSet())

    /** Arms the lifecycle clients when Chat themes is on; off, nothing is installed. */
    fun install() {
        xprefs.reload()
        if (!enabledNow()) {
            HookLog.skip("chat/theme", "Chat themes is off")
            return
        }
        enabled = true
        bubblesFollow = !ModulePrefs.glassDrawsBubbles(xprefs)
        ActivityLifecycle.onCreatedEarly("chatTheme") { a, saved -> onCreate(a, saved) }
        ActivityLifecycle.onResumed("chatTheme") { a -> onResume(a) }
        HookLog.arm("chat/theme", "bubbles follow=$bubblesFollow")
    }

    /** The switch's live value, so a chat opened after turning it off shows the main look. */
    private fun enabledNow(): Boolean = xprefs.getBoolean(Prefs.KEY_CHAT_THEMES_ENABLED, false)

    /** True for a picture a chat theme made while Chat themes is off: that chat then falls back like one with no picture. */
    fun hidesWallpaper(entry: ChatWallpaperLibrary.Entry): Boolean {
        if (enabledNow()) return false
        return entries().any { it.jid == entry.jid && it.wallpaper == entry.stamp }
    }

    /** The foreground chat's or info screen's look, for the link spans only. */
    fun active(): Look? = active

    /** The Activity [c] belongs to, through at most eight wrappers, or null. */
    fun activityOf(c: Context?): Activity? {
        var ctx = c
        var hops = 0
        while (ctx != null && hops < 8) {
            if (ctx is Activity) return ctx
            ctx = (ctx as? ContextWrapper)?.baseContext
            hops++
        }
        return null
    }

    /** The look of a chat Activity; null for any other screen and for a chat with no theme. */
    fun lookOf(a: Activity): Look? = slots[a]?.look

    /** The look of the chat whose window [c] belongs to, or null for any other screen. */
    fun of(c: Context?): Look? {
        if (!enabled) return null
        return activityOf(c)?.let { slots[it]?.look }
    }

    fun of(v: View): Look? = of(v.context)

    /** The look, only when its theme carries colours; the surfaces a colour token paints ask for this. */
    fun owner(v: View): Look? = of(v.context)?.takeIf { it.colours }

    /** True when this view's chat theme sets a send fill, so the glass stands down as it does for the main look's. */
    fun sendOwned(v: View): Boolean = owner(v)?.let { it.sendBg != 0 } == true

    /** The same for the send button's glyph. */
    fun sendIconOwned(v: View): Boolean = owner(v)?.let { it.sendIcon != 0 } == true

    /** True for a screen that shows a chat's info and takes its theme. */
    fun isInfoScreen(cls: String): Boolean = enabled && cls in INFO_EXTRAS

    /** The chat whose theme the info screen [a] wears, from the screen's own Intent; null when that chat has none. */
    fun infoChatOf(a: Activity): String? = infoSlot(a)?.look?.jid

    /** The look of the chat whose info screen holds [v], only when its theme carries colours. */
    fun infoOwner(v: View): Look? {
        if (!enabled) return null
        val a = activityOf(v.context) ?: return null
        return infoSlots[a]?.look?.takeIf { it.colours }
    }

    /** Made on first ask from the screen's own Intent, so create-client order does not matter; null for every other Activity. */
    private fun infoSlot(a: Activity): Slot? {
        if (!enabled) return null
        val cls = a.javaClass.name
        val key = INFO_EXTRAS[cls] ?: return null
        infoSlots[a]?.let { return it }
        val jid = a.intent?.getStringExtra(key)?.takeIf { it.isNotBlank() } ?: return null
        xprefs.reload()
        val look = if (enabledNow()) lookFor(jid) else null
        note("info ${cls.substringAfterLast('.')}", jid, look != null)
        if (look != null) HookLog.hit("chat/infoTheme", "stamp ${look.stamp}")
        return Slot(jid, look).also { infoSlots[a] = it }
    }

    /** One module log line per distinct case, with only the jid's server part, so a log shows which jid forms meet which screens. */
    private fun note(what: String, jid: String, themed: Boolean) {
        val line = "$what: jid form ${jid.substringAfter('@', "none")}, theme ${if (themed) "found" else "none"}"
        if (noted.add(line)) XposedBridge.log("$TAG: $line")
    }

    /** The store's list, parsed once per change. */
    private fun entries(): List<ChatThemeLibrary.Entry> {
        val raw = xprefs.getString(Prefs.KEY_CHAT_THEMES, "") ?: ""
        if (raw != json) {
            list = ChatThemeLibrary.parse(raw)
            json = raw
        }
        return list
    }

    @Synchronized
    private fun lookFor(jid: String): Look? {
        val all = entries()
        looks.keys.retainAll(all.map { it.stamp }.toSet())
        val e = all.firstOrNull { it.jid == jid } ?: return null
        return looks.getOrPut(e.stamp) { build(e) }
    }

    /** Inside the chat's onCreate: the Intent names the chat; no view is touched, no pointer moves, and its packs load on another thread. */
    private fun onCreate(a: Activity, saved: Bundle?) {
        if (a.javaClass.name != ChatWallpapers.CONVERSATION) {
            // An info screen names its chat in its own Intent and gets its look the same way.
            infoSlot(a)
            return
        }
        val jid = ChatWallpapers.jidOf(a, saved) ?: return
        xprefs.reload()
        val look = if (enabledNow()) lookFor(jid) else null
        slots[a] = Slot(jid, look)
        note("chat", jid, look != null)
        if (look != null) {
            HookLog.hit("chat/theme", "stamp ${look.stamp}")
            ChatBubbles.prewarm(look)
        }
    }

    /** Each resume re-points the link spans at this chat; a chat whose theme changed while away starts over. */
    private fun onResume(a: Activity) {
        val slot = slots[a]
        // An info screen points the link spans at its chat's look too, so its links wear that chat's colour.
        active = (slot ?: infoSlots[a])?.look
        if (slot == null || slot.restarted) return
        xprefs.reload()
        val now = if (enabledNow()) lookFor(slot.jid)?.stamp ?: 0 else 0
        val was = slot.look?.stamp ?: 0
        if (now == was) return
        slot.restarted = true
        XposedBridge.log("$TAG: an open chat's theme went from stamp $was to $now; it starts over")
        HookLog.hit("chat/themeRestart", "stamp $was to $now")
        // Rows, bars and ticks are built once, so a new theme reaches them only through a fresh Activity.
        ThemeHook.holdNextRelaunch()
        a.recreate()
    }

    private fun build(e: ChatThemeLibrary.Entry): Look {
        val c = e.colors
        fun colour(key: String): Int = c?.get(key) ?: 0
        val accent = colour(Prefs.KEY_PRIMARY)
        return Look(
            jid = e.jid,
            stamp = e.stamp,
            colours = c != null,
            leftBg = colour(Prefs.BUBBLE_LEFT_BG),
            rightBg = colour(Prefs.BUBBLE_RIGHT_BG),
            leftText = colour(Prefs.BUBBLE_LEFT_TEXT),
            rightText = colour(Prefs.BUBBLE_RIGHT_TEXT),
            leftDate = colour(Prefs.BUBBLE_LEFT_DATE),
            rightDate = colour(Prefs.BUBBLE_RIGHT_DATE),
            toolbarBg = colour(Prefs.CHAT_TOOLBAR_BG),
            toolbarIcons = colour(Prefs.CHAT_TOOLBAR_ICONS),
            headerTitle = colour(Prefs.CHAT_HEADER_TITLE),
            headerSubtitle = colour(Prefs.CHAT_HEADER_SUBTITLE),
            barBg = colour(Prefs.COMPOSE_BAR_BG),
            entryText = colour(Prefs.COMPOSE_ENTRY_TEXT),
            // The accent is what the send button and the links wear when the theme names no colour for them.
            sendBg = colour(Prefs.COMPOSE_SEND_BG).takeIf { it != 0 } ?: accent,
            sendIcon = colour(Prefs.COMPOSE_SEND_ICON),
            iconTint = colour(Prefs.COMPOSE_ICON_TINT),
            link = colour(Prefs.LINK_COLOR).takeIf { it != 0 } ?: accent,
            styled = e.bubbles != null,
            styleIn = BubbleStyles.styleOf(e.bubbles?.incoming),
            styleOut = BubbleStyles.styleOf(e.bubbles?.outgoing),
            ticked = e.ticks != null,
            tick = TickStyles.styleOf(e.ticks?.style),
        )
    }

    private fun filterOf(color: Int): PorterDuffColorFilter? =
        if (color == 0) null else PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN)

    private fun tintOf(color: Int): ColorStateList? = if (color == 0) null else ColorStateList.valueOf(color)
}
