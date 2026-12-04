// Read receipts (ticks) and clickable-link colours.
// Links hook the span base's updateDrawState via DexKit: WA's span overwrites setLinkTextColor.
package com.wathemer.app.hooks

import android.app.Application
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.PorterDuff
import android.graphics.drawable.Drawable
import android.text.TextPaint
import android.widget.ImageView
import com.wathemer.app.hooks.dexkit.Deobfuscator
import com.wathemer.app.settings.prefs.Prefs
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.lang.reflect.Method

private const val TAG = "WaThemer.TickLink"

// WhatsApp's stock seen-blue palette. An incoming color matching any of these exactly is "seen".
private val KNOWN_BLUES = setOf(-11289109, -13322255, -10569232, -9910027)

/** Blue dominant and bright: catches custom-theme variants of WA's blue. */
private fun isBlueish(color: Int): Boolean {
    val r = (color shr 16) and 0xFF
    val g = (color shr 8) and 0xFF
    val b = color and 0xFF
    return b > 150 && b > r * 1.3 && b > g
}

/** Whether a tint WhatsApp hands a tick means read, for TickShapes too; a token colour never does, as no seed is blue. */
internal fun isTickReadColour(color: Int): Boolean =
    KNOWN_BLUES.contains(color) || (!ColorMap.isTokenColour(color) && isBlueish(color))

object TickAndLinkColors {

    private val xprefs: ModulePrefs.WtPrefs by lazy { ModulePrefs.open() }

    fun install(app: Application, classLoader: ClassLoader) {
        xprefs.reload()
        val pkg = app.packageName
        val res = app.resources

        val tickSeen   = xprefs.getInt(Prefs.TICK_SEEN_COLOR, 0)
        val tickUnseen = xprefs.getInt(Prefs.TICK_UNSEEN_COLOR, 0)
        val linkColor  = xprefs.getInt(Prefs.LINK_COLOR, 0)

        if ((tickSeen or tickUnseen or linkColor) == 0 && !ChatThemes.enabled) {
            XposedBridge.log("$TAG: no tokens set; skipping all hooks")
            HookLog.skip("install/TickAndLinkColors", "no tokens set")
            return
        }

        // ── Tick hooks ──
        // A tick style is colour art and a tint would ruin it, so the colour tokens stand down while one is set.
        if (xprefs.getInt(Prefs.TICK_STYLE, 0) != 0) {
            XposedBridge.log("$TAG: a tick style is set; tick colour hooks stand down")
            HookLog.skip("TickAndLinkColors/ticks", "a tick style owns the ticks")
        } else if (tickSeen != 0 || tickUnseen != 0) {
            val statusId = res.waId("status", pkg)
            val statusIndicatorId = res.waId("status_indicator", pkg)
            if (statusId == 0 && statusIndicatorId == 0) {
                XposedBridge.log("$TAG: no status/status_indicator id; tick hooks NOT installed")
                HookLog.skip("TickAndLinkColors/ticks", "no status/status_indicator id")
            } else {
                installTickHooks(statusId, statusIndicatorId, tickSeen, tickUnseen)
            }
            installChatListTickHooks(app, classLoader, tickSeen, tickUnseen)
        }

        // ── Link color ──
        if (linkColor != 0 || ChatThemes.enabled) {
            installLinkColorHook(app, linkColor, classLoader)
        }
    }

    private fun installTickHooks(statusId: Int, statusIndicatorId: Int, tickSeen: Int, tickUnseen: Int) {
        fun isTarget(id: Int): Boolean =
            (statusId != 0 && id == statusId) || (statusIndicatorId != 0 && id == statusIndicatorId)

        fun classify(incoming: Int): Int? = when {
            isTickReadColour(incoming) ->
                if (tickSeen != 0) tickSeen else null
            else ->
                if (tickUnseen != 0) tickUnseen else null
        }

        runCatching {
            XposedHelpers.findAndHookMethod(
                ImageView::class.java, "setImageTintList", ColorStateList::class.java,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(p: MethodHookParam) {
                        val v = p.thisObject as? ImageView ?: return
                        if (!isTarget(v.id)) return
                        val csl = p.args[0] as? ColorStateList ?: return
                        val replacement = classify(csl.defaultColor) ?: return
                        p.args[0] = ColorStateList.valueOf(replacement)
                    }
                },
            )
        }.onFailure { XposedBridge.log("$TAG: setImageTintList hook FAILED: $it") }

        // The 1-arg overload delegates here. Do not add a 1-arg hook: no coverage, only a second classify pass.
        runCatching {
            XposedHelpers.findAndHookMethod(
                ImageView::class.java, "setColorFilter",
                Int::class.javaPrimitiveType, PorterDuff.Mode::class.java,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(p: MethodHookParam) {
                        val v = p.thisObject as? ImageView ?: return
                        if (!isTarget(v.id)) return
                        val incoming = p.args[0] as? Int ?: return
                        val replacement = classify(incoming) ?: return
                        p.args[0] = replacement
                    }
                },
            )
        }.onFailure { XposedBridge.log("$TAG: setColorFilter(Int,Mode) hook FAILED: $it") }

        XposedBridge.log("$TAG: tick hooks armed (status=0x${statusId.toString(16)} statusIndicator=0x${statusIndicatorId.toString(16)})")
    }

    /** The chat list tints its tick inside the drawable its builders return, so no view-level tint call ever happens. */
    private fun installChatListTickHooks(app: Application, classLoader: ClassLoader, tickSeen: Int, tickUnseen: Int) {
        val res = app.resources
        val pkg = app.packageName
        fun drawable(name: String): Int = runCatching { res.getIdentifier(name, "drawable", pkg) }.getOrDefault(0)
        val serverReceiveId = drawable("msg_status_server_receive")
        val clientId = drawable("msg_status_client")
        if (serverReceiveId == 0 || clientId == 0) {
            HookLog.skip("TickAndLinkColors/chatList", "chat list receipt drawables unresolved")
            return
        }
        val scheduleId = drawable("ic_schedule_small")
        val (tinted, cached) = Deobfuscator.loadChatListTickMethods(app, classLoader, serverReceiveId, clientId)
        if (tinted == null && cached == null) {
            HookLog.skip("TickAndLinkColors/chatList", "status drawable builders unresolved")
            return
        }
        tinted?.let { m ->
            hookAfter(m) { p ->
                val drawableId = p.args.getOrNull(1) as? Int ?: return@hookAfter
                // The double tick's id stays out: Message info builds its ticks through this helper too.
                if (drawableId != serverReceiveId && (scheduleId == 0 || drawableId != scheduleId)) return@hookAfter
                retint(p, tickSeen, tickUnseen)
            }
        }
        cached?.let { m -> hookAfter(m) { p -> retint(p, tickSeen, tickUnseen) } }
        HookLog.arm("TickAndLinkColors/chatList", "tinted=${tinted?.name} cached=${cached?.name}")
        Deobfuscator.saveCache()
    }

    private fun hookAfter(m: Method, after: (XC_MethodHook.MethodHookParam) -> Unit) {
        runCatching {
            XposedBridge.hookMethod(m, object : XC_MethodHook() {
                override fun afterHookedMethod(p: MethodHookParam) = after(p)
            })
        }.onFailure { XposedBridge.log("$TAG: ${m.declaringClass.name}.${m.name} hook FAILED: $it") }
    }

    /** The builders take a colour resource id, never a value; a read tick resolves to WhatsApp's blue. */
    private fun retint(p: XC_MethodHook.MethodHookParam, tickSeen: Int, tickUnseen: Int) {
        val ctx = p.args.getOrNull(0) as? Context ?: return
        val colourRes = p.args.getOrNull(2) as? Int ?: return
        val colour = runCatching { ctx.getColor(colourRes) }.getOrNull() ?: return
        val tint = if (isTickReadColour(colour)) tickSeen else tickUnseen
        if (tint == 0) return
        val d = p.result as? Drawable ?: return
        // Mutate first: a result the builder left untinted still shares its state with every other copy.
        val own = d.mutate()
        own.setTint(tint)
        if (own !== d) p.result = own
        HookLog.hit("TickAndLinkColors/chatList")
    }

    /** Hook the span base's updateDrawState, never setLinkTextColor: WA's span overwrites what that writes. */
    private fun installLinkColorHook(app: Application, linkColor: Int, classLoader: ClassLoader) {
        val method = Deobfuscator.loadLinkSpanDrawStateMethod(app, classLoader)
        if (method == null) {
            XposedBridge.log("$TAG: link color chokepoint UNRESOLVED; link colour is off")
            return
        }
        runCatching {
            XposedBridge.hookMethod(
                method,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(p: MethodHookParam) {
                        val tp = p.args.getOrNull(0) as? TextPaint ?: return
                        // A span's draw has no view, so the foreground chat answers; a chat with colours has its own link.
                        val look = ChatThemes.active()
                        val color = if (look != null && look.colours) look.link else linkColor
                        if (color != 0) tp.color = color
                    }
                },
            )
            XposedBridge.log(
                "$TAG: link color armed via ${method.declaringClass.name}.${method.name} (#%08x)".format(linkColor)
            )
        }.onFailure {
            XposedBridge.log("$TAG: ${method.declaringClass.name}.${method.name} hook FAILED: $it")
        }
        Deobfuscator.saveCache()
    }
}
