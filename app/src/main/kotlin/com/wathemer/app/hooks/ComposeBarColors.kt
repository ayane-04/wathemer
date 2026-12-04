// Compose/input bar theming, five tokens plus the custom icon pack.
// SRC_IN on the existing background keeps WA's rounded pill; replacing the drawable loses the shape.
package com.wathemer.app.hooks

import android.app.Application
import android.content.res.ColorStateList
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.drawable.Drawable
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import com.wathemer.app.hooks.dispatch.TextColorDispatcher
import com.wathemer.app.hooks.dispatch.ViewThemeDispatcher
import com.wathemer.app.hooks.icons.IconPack
import com.wathemer.app.hooks.icons.IconPackRuntime
import com.wathemer.app.settings.prefs.Prefs
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers

private const val TAG = "WaThemer.ComposeBar"

object ComposeBarColors {

    private val xprefs: ModulePrefs.WtPrefs by lazy { ModulePrefs.open() }

    fun install(app: Application) {
        xprefs.reload()
        val barBg     = xprefs.getInt(Prefs.COMPOSE_BAR_BG, 0)
        val entryText = xprefs.getInt(Prefs.COMPOSE_ENTRY_TEXT, 0)
        val sendBg    = xprefs.getInt(Prefs.COMPOSE_SEND_BG, 0)
        val sendIcon  = xprefs.getInt(Prefs.COMPOSE_SEND_ICON, 0)
        val iconTint  = xprefs.getInt(Prefs.COMPOSE_ICON_TINT, 0)

        val pack = IconPackRuntime.pack(app)
        // A chat theme can carry any of the tokens, so with Chat themes on each surface is armed and asks its chat.
        val chat = ChatThemes.enabled
        if (barBg == 0 && entryText == 0 && sendBg == 0 && sendIcon == 0 && iconTint == 0 && pack == null && !chat) {
            XposedBridge.log("$TAG: no compose tokens set; skipping all hooks")
            HookLog.skip("install/ComposeBarColors", "no compose tokens set")
            return
        }

        val pkg = app.packageName
        val res = app.resources

        val inputLayoutId = if (barBg != 0 || chat) res.waId("input_layout", pkg) else 0
        val sendActionId  = if (sendBg != 0 || chat) res.waId("conversation_entry_action_button", pkg) else 0
        val sendContainerId = if (sendBg != 0 || chat) res.waId("send_container", pkg) else 0

        val barFilter  = if (barBg != 0) PorterDuffColorFilter(barBg, PorterDuff.Mode.SRC_IN) else null
        val sendFilter = if (sendBg != 0) PorterDuffColorFilter(sendBg, PorterDuff.Mode.SRC_IN) else null
        val sendIconTint = if (sendIcon != 0) ColorStateList.valueOf(sendIcon) else null
        val sideIconTint = if (iconTint != 0) ColorStateList.valueOf(iconTint) else null

        // A chat whose theme carries colours answers for itself; a colour it leaves unset is WhatsApp's, never the main one.
        val barOf = { v: View ->
            val look = ChatThemes.owner(v)
            if (look != null) look.barBgFilter else barFilter
        }
        val sendOf = { v: View ->
            val look = ChatThemes.owner(v)
            if (look != null) look.sendBgFilter else sendFilter
        }

        // ── Global setBackground hook: WA re-applies backgrounds on focus change, undoing our tint ──
        if (barFilter != null || sendFilter != null || chat) {
            XposedHelpers.findAndHookMethod(
                View::class.java, "setBackground", Drawable::class.java,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(p: MethodHookParam) {
                        val v = p.thisObject as? View ?: return
                        applyBgTint(v, inputLayoutId, barOf, sendActionId, sendContainerId, sendOf, res)
                    }
                },
            )
        }

        // ── Bar bg ── (attach-time + global setBackground hook above)
        if (inputLayoutId != 0) {
            ViewThemeDispatcher.onId(inputLayoutId) { v ->
                if (isHomeActivitySearchBar(v, res)) return@onId
                val filter = barOf(v) ?: return@onId
                val bg = v.background ?: return@onId
                bg.mutate()
                bg.colorFilter = filter
            }
            XposedBridge.log("$TAG: bar bg armed -> input_layout (id=0x${inputLayoutId.toString(16)})")
        }

        // ── Entry text (TextColorDispatcher catches WA's repaints) ──
        if (entryText != 0 || chat) {
            val entryId = res.waId("entry", pkg)
            if (entryId != 0) {
                if (chat) {
                    val entryOf = { tv: TextView ->
                        val look = ChatThemes.owner(tv)
                        if (look != null) look.entryText else entryText
                    }
                    // A handler rather than a fixed colour for the id, so a chat can answer with its own.
                    TextColorDispatcher.addHandler { tv -> if (tv.id == entryId) entryOf(tv) else 0 }
                    ViewThemeDispatcher.onId(entryId) { v ->
                        val tv = v as? TextView ?: return@onId
                        val color = entryOf(tv)
                        if (color != 0) tv.setTextColor(color)
                    }
                } else {
                    // With Chat themes off the colour is one fixed value for the id.
                    TextColorDispatcher.mapColor(entryId, entryText)
                    ViewThemeDispatcher.onId(entryId) { v -> (v as? TextView)?.setTextColor(entryText) }
                }
                XposedBridge.log("$TAG: entry text armed (id=0x${entryId.toString(16)})")
            }
        }

        // No entry-hint token: WA repaints the hint after attach, so it needs a hint-colour dispatcher.

        // ── Send button bg: two views, SRC_IN on the existing rounded drawable ──
        if (sendFilter != null || chat) {
            for (id in listOf(sendActionId, sendContainerId)) {
                if (id == 0) continue
                ViewThemeDispatcher.onId(id) { v ->
                    val filter = sendOf(v) ?: return@onId
                    val bg = v.background ?: return@onId
                    bg.mutate()
                    bg.colorFilter = filter
                }
            }
            XposedBridge.log("$TAG: send bg armed (action=0x${sendActionId.toString(16)} container=0x${sendContainerId.toString(16)})")
        }

        // ── Mic/Send icon: the morphing icon inside the send button ──
        if (sendIcon != 0 || chat) {
            for (idName in SEND_ICON_IDS) {
                val id = res.waId(idName, pkg)
                if (id != 0) {
                    ViewThemeDispatcher.onId(id) { v ->
                        val look = ChatThemes.owner(v)
                        val tint = if (look != null) look.sendIconTint else sendIconTint
                        if (tint != null) (v as? ImageView)?.imageTintList = tint
                    }
                    XposedBridge.log("$TAG: send icon armed -> $idName (id=0x${id.toString(16)})")
                }
            }
        }

        // ── Side-button icon tints (emoji/attach/camera/payment, not mic) ──
        if (iconTint != 0 || chat) {
            for (idName in SIDE_ICON_IDS) {
                val id = res.waId(idName, pkg)
                if (id != 0) {
                    ViewThemeDispatcher.onId(id) { v ->
                        val look = ChatThemes.owner(v)
                        val tint = if (look != null) look.iconTintList else sideIconTint
                        if (tint != null) (v as? ImageView)?.imageTintList = tint
                    }
                    XposedBridge.log("$TAG: icon tint armed -> $idName (id=0x${id.toString(16)})")
                }
            }
        }

        // ── The pack's input-bar glyphs; a template still takes the tint tokens, a colour glyph keeps its own colours ──
        if (pack != null) installCustomEntryIcons(app, pack)
    }

    // WA entry-button id -> pack slots, the first the pack has.
    private val ENTRY_ICON_MAP = listOf(
        "input_attach_button"       to listOf("attach"),
        "input_attach_button_start" to listOf("attach"),
        "camera_btn"                to listOf("camera"),
        "emoji_picker_btn"          to listOf("emoji_sticker", "emoji"),
        "voice_note_btn"            to listOf("mic"),
        "payment_button"            to listOf("rupee"),
        "send"                      to listOf("send"),
        "send_btn"                  to listOf("send"),
        "keyboard_btn"              to listOf("keyboard"),
        "voice_input_button"        to listOf("mic"),
    )

    private fun installCustomEntryIcons(app: Application, pack: IconPack) {
        val waRes = app.resources; val pkg = app.packageName
        for ((idName, slots) in ENTRY_ICON_MAP) {
            val id = waRes.waId(idName, pkg)
            if (id == 0) continue
            val base = pack.glyphOf(*slots.toTypedArray()) ?: continue
            ViewThemeDispatcher.onId(id) { v ->
                (v as? ImageView)?.setImageDrawable(base.constantState?.newDrawable()?.mutate() ?: base)
            }
        }
        XposedBridge.log("$TAG: custom entry icons armed")
    }

    /** setBackground fan-out for every View; cheap because it only compares ids before doing anything. */
    private fun applyBgTint(
        v: View,
        inputLayoutId: Int, barOf: (View) -> PorterDuffColorFilter?,
        sendActionId: Int, sendContainerId: Int, sendOf: (View) -> PorterDuffColorFilter?,
        res: android.content.res.Resources,
    ) {
        val id = v.id
        // Nearly every view is none of the three, so the id answers before anything else is read.
        if (id != inputLayoutId && id != sendActionId && id != sendContainerId) return
        val bg = v.background ?: return
        // mutate() before the filter: shared ConstantState would recolour every view sharing the drawable.
        when {
            id == inputLayoutId && inputLayoutId != 0 -> {
                val filter = barOf(v) ?: return
                if (isHomeActivitySearchBar(v, res)) return
                bg.mutate()
                bg.colorFilter = filter
            }
            (id == sendActionId || id == sendContainerId) && id != 0 -> {
                val filter = sendOf(v) ?: return
                bg.mutate()
                bg.colorFilter = filter
            }
        }
    }

    /** input_layout is shared with the Home search bar; the search variant sits under search_input_layout. */
    private fun isHomeActivitySearchBar(v: View, res: android.content.res.Resources): Boolean {
        var node: View? = v.parent as? View
        var hops = 0
        while (node != null && hops < 6) {
            if (node.id != View.NO_ID && node.id != 0) {
                val name = runCatching { res.getResourceEntryName(node.id) }.getOrNull()
                if (name == "search_input_layout") return true
            }
            node = node.parent as? View
            hops++
        }
        return false
    }

    /** Side icons; mic and send live in [SEND_ICON_IDS]. */
    private val SIDE_ICON_IDS = arrayOf(
        "emoji_picker_btn",
        "input_attach_button",
        "input_attach_button_start",     // the attach button in its start-side position
        "camera_btn",
        "payment_button",
    )

    /** Mic, send and dictation icons inside conversation_entry_action_button, plus the footer's slide-to-cancel mic handle. */
    private val SEND_ICON_IDS = arrayOf(
        "voice_note_btn",        // mic icon (when entry is empty)
        "send",                  // send arrow (inflates when typing)
        "voice_input_button",    // dictation mic
        "voice_note_btn_slider", // long-press slide-to-cancel handle
    )
}
