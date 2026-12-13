// Compose/input bar theming, five tokens plus the custom icon pack.
// SRC_IN on the existing background keeps WA's rounded pill; replacing the drawable loses the shape.
package com.wathemer.app.hooks

import android.app.Application
import android.content.res.ColorStateList
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableWrapper
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import com.wathemer.app.hooks.dispatch.TextColorDispatcher
import com.wathemer.app.hooks.dispatch.ViewThemeDispatcher
import com.wathemer.app.hooks.icons.IconPack
import com.wathemer.app.hooks.icons.IconPackRuntime
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.util.FillGradient
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers

private const val TAG = "WaThemer.ComposeBar"

private const val BAR_FILL = "fills/input_layout"

private const val SEND_FILL = "fills/send_container"

private const val SCHEDULE_TINT = "tint/scheduleSend"

private const val WDS_BUTTON = "com.whatsapp.ui.wds.components.button.WDSButton"

object ComposeBarColors {

    private val xprefs: ModulePrefs.WtPrefs by lazy { ModulePrefs.open() }

    /** The send button's gradient, read at install; null while solid or under Liquid Glass. */
    private var sendGrad: FillGradient? = null

    fun install(app: Application) {
        xprefs.reload()
        val barBg     = xprefs.getInt(Prefs.COMPOSE_BAR_BG, 0)
        val entryText = xprefs.getInt(Prefs.COMPOSE_ENTRY_TEXT, 0)
        val sendBg    = xprefs.getInt(Prefs.COMPOSE_SEND_BG, 0)
        val sendIcon  = xprefs.getInt(Prefs.COMPOSE_SEND_ICON, 0)
        val iconTint  = xprefs.getInt(Prefs.COMPOSE_ICON_TINT, 0)
        val barGrad = GradientFills.read(xprefs, Prefs.COMPOSE_BAR_BG)
        sendGrad = GradientFills.read(xprefs, Prefs.COMPOSE_SEND_BG)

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

        // ── The bar's gradient: WhatsApp sets its shape again on focus, so each shape is swapped for the gradient as it is set ──
        if (barGrad != null && inputLayoutId != 0) {
            XposedHelpers.findAndHookMethod(
                View::class.java, "setBackgroundDrawable", Drawable::class.java,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(p: MethodHookParam) {
                        val v = p.thisObject as? View ?: return
                        // Nearly every view is not the bar, so the id answers before anything else is read.
                        if (v.id != inputLayoutId) return
                        val incoming = barShape(p.args[0] as? Drawable) ?: return
                        // A view still being built has no parent, and only its parents tell the home search's bar apart.
                        if (v.parent == null || isHomeActivitySearchBar(v, res) || ChatThemes.owner(v) != null) return
                        p.args[0] = GradientFill.like(barGrad, incoming) ?: return
                        HookLog.hit(BAR_FILL)
                    }
                },
            )
            HookLog.arm(BAR_FILL, barGrad.toString())
        }

        // ── Bar bg ── (attach-time + global setBackground hook above)
        if (inputLayoutId != 0) {
            ViewThemeDispatcher.onId(inputLayoutId) { v ->
                if (isHomeActivitySearchBar(v, res)) return@onId
                // A chat whose theme answers keeps its solid colour; a shape that is no rectangle or oval keeps the first colour.
                if (barGrad != null && ChatThemes.owner(v) == null) {
                    if (v.background is GradientFill) return@onId
                    val fill = GradientFill.like(barGrad, barShape(v.background))
                    if (fill != null) {
                        v.background = fill
                        HookLog.hit(BAR_FILL)
                        return@onId
                    }
                }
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
                    if (fillSend(v, v.background)) return@onId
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

        // ── The two-row composer's schedule-send button draws its own icon, so it takes the tint as it styles its content ──
        if (iconTint != 0 || chat) hookScheduleSend(app, sideIconTint)

        // ── The pack's input-bar glyphs; a template still takes the tint tokens, a colour glyph keeps its own colours ──
        if (pack != null) installCustomEntryIcons(app, pack)
    }

    /** The button is a WDSButton, which paints its icon in the colour it is styled with, so that colour is swapped for the side icon tint. */
    private fun hookScheduleSend(app: Application, tint: ColorStateList?) {
        // Not waId: only some builds have the button, so a miss is not a lost anchor.
        val id = runCatching { app.resources.getIdentifier("composer_schedule_send_button", "id", app.packageName) }.getOrDefault(0)
        if (id == 0) {
            HookLog.skip(SCHEDULE_TINT, "this WhatsApp has no composer_schedule_send_button")
            return
        }
        val cls = WaIds.clazz(app.classLoader, WDS_BUTTON, "schedule send tint") ?: return
        runCatching {
            XposedHelpers.findAndHookMethod(
                cls, "setupContentStyle", ColorStateList::class.java,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(p: MethodHookParam) {
                        val v = p.thisObject as? View ?: return
                        if (v.id != id) return
                        val look = ChatThemes.owner(v)
                        p.args[0] = (if (look != null) look.iconTintList else tint) ?: return
                        HookLog.hit(SCHEDULE_TINT)
                    }
                },
            )
            HookLog.arm(SCHEDULE_TINT, "composer_schedule_send_button")
        }.onFailure { HookLog.fail(SCHEDULE_TINT, it) }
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
                if (fillSend(v, bg)) return
                val filter = sendOf(v) ?: return
                bg.mutate()
                bg.colorFilter = filter
            }
        }
    }

    /** The send circle's gradient inside WhatsApp's own ripple, so a press still ripples; false leaves the button to the solid filter. */
    private fun fillSend(v: View, bg: Drawable?): Boolean {
        val g = sendGrad ?: return false
        val ripple = bg as? RippleDrawable ?: return false
        if (ChatThemes.owner(v) != null) return false
        for (i in 0 until ripple.numberOfLayers) if (ripple.getDrawable(i) is GradientFill) return true
        // Mutated before the swap, as every write into a drawable of WhatsApp's is.
        ripple.mutate()
        for (i in 0 until ripple.numberOfLayers) {
            if (ripple.getId(i) == android.R.id.mask) continue
            val fill = GradientFill.like(g, ripple.getDrawable(i)) ?: continue
            ripple.setDrawable(i, fill)
            ripple.invalidateSelf()
            HookLog.hit(SEND_FILL)
            return true
        }
        return false
    }

    /** The bar's shape, bare or in WhatsApp's wrapper; the fill replaces both, so a gradient never mirrors in a right-to-left language. */
    private fun barShape(d: Drawable?): GradientDrawable? = d as? GradientDrawable ?: (d as? DrawableWrapper)?.drawable as? GradientDrawable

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
