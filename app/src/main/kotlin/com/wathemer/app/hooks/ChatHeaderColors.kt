// Conversation header title/subtitle theming, also on a themed chat's info screens; the bar's fill and icons are CHAT_TOOLBAR_* tokens, applied in HomeActivityHook.
// Do not use WDSToolbar's set(Sub)TitleTextColor: gated on a private field, it can silently no-op.
package com.wathemer.app.hooks

import android.app.Application
import android.widget.TextView
import com.wathemer.app.hooks.dispatch.TextColorDispatcher
import com.wathemer.app.hooks.dispatch.ViewThemeDispatcher
import com.wathemer.app.settings.prefs.Prefs
import de.robv.android.xposed.XposedBridge

private const val TAG = "WaThemer.ChatHeader"

object ChatHeaderColors {

    private val xprefs: ModulePrefs.WtPrefs by lazy { ModulePrefs.open() }

    fun install(app: Application) {
        xprefs.reload()
        val title    = xprefs.getInt(Prefs.CHAT_HEADER_TITLE, 0)
        val subtitle = xprefs.getInt(Prefs.CHAT_HEADER_SUBTITLE, 0)
        // A chat theme can carry either colour, so with Chat themes on both views ask their chat.
        val chat = ChatThemes.enabled

        if (title == 0 && subtitle == 0 && !chat) {
            XposedBridge.log("$TAG: no header text tokens set; skipping")
            HookLog.skip("install/ChatHeaderColors", "no header text tokens set")
            return
        }

        val pkg = app.packageName
        val res = app.resources

        if (title != 0 || chat) {
            val id = res.waId("conversation_contact_name", pkg)
            if (id != 0) {
                arm(id, title) { it.headerTitle }
                XposedBridge.log("$TAG: title armed -> conversation_contact_name (id=0x${id.toString(16)})")
            }
        }

        if (subtitle != 0 || chat) {
            val id = res.waId("conversation_contact_status", pkg)
            if (id != 0) {
                arm(id, subtitle) { it.headerSubtitle }
                XposedBridge.log("$TAG: subtitle armed -> conversation_contact_status (id=0x${id.toString(16)})")
            }
        }
    }

    /** The main colour for [id], or the chat's own where its theme carries colours; other screens keep the main one. */
    private fun arm(id: Int, main: Int, own: (ChatThemes.Look) -> Int) {
        if (!ChatThemes.enabled) {
            // With Chat themes off the colour is one fixed value for the id.
            TextColorDispatcher.mapColor(id, main)
            ViewThemeDispatcher.onId(id) { v -> (v as? TextView)?.setTextColor(main) }
            return
        }
        val colorOf = { tv: TextView ->
            // A chat's own bar, or the info screen of that chat, whose collapsed header carries the same name view.
            val look = ChatThemes.owner(tv) ?: ChatThemes.infoOwner(tv)
            if (look != null) own(look) else main
        }
        // A handler rather than a fixed colour for the id, so a chat can answer with its own.
        TextColorDispatcher.addHandler { tv -> if (tv.id == id) colorOf(tv) else 0 }
        ViewThemeDispatcher.onId(id) { v ->
            val tv = v as? TextView ?: return@onId
            val color = colorOf(tv)
            if (color != 0) tv.setTextColor(color)
        }
    }
}
