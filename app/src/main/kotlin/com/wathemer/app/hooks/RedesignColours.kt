// WhatsApp's redesign in the theme's colours with glass off: the floating tab bar's pill and the grouped rows of its Settings pages.
package com.wathemer.app.hooks

import android.app.Application
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.content.res.Resources
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.View
import com.wathemer.app.hooks.dispatch.ViewThemeDispatcher
import com.wathemer.app.hooks.glass.isNight
import com.wathemer.app.hooks.glass.tagKey
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.util.FillGradient
import com.wathemer.app.util.Redesign
import com.wathemer.app.util.RedesignFills
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge

object RedesignColours {

    private const val PILL = "redesign/tabBarPill"

    private const val ROWS = "redesign/settingsRows"

    private const val LIST_ITEM = "com.whatsapp.ui.wds.components.list.listitem.WDSListItem"

    /** The pill WhatsApp floats its tab bar on, by resource name. */
    private const val FLOAT_PILL = "home_floating_nav_background"

    /** On the pill's holder once its own layouts are watched for the pill WhatsApp gives it. */
    private val watchTag = tagKey("wathemer-redesign-pill")

    @Volatile private var rowsFailed = false

    /** [row] acts as New: stored so, with glass off, since under glass the guard holds it at Classic. */
    fun isNew(p: SharedPreferences, row: Redesign.Row): Boolean =
        Redesign.acting(row, Redesign.Choice.of(p.getString(row.key, null)), p.getBoolean(Prefs.KEY_GLASS_ENABLED, false)) == Redesign.Choice.NEW

    // ── The floating tab bar ──

    /** The Tab bar row acts as New in a WhatsApp that can float the bar; Business has no floating bar, so its bar keeps the old rule. */
    fun tabBarFloats(p: SharedPreferences, pkg: String, res: Resources): Boolean {
        if (!isNew(p, Redesign.TAB_BAR)) return false
        if (runCatching { res.getIdentifier(FLOAT_PILL, "drawable", pkg) }.getOrDefault(0) != 0) return true
        HookLog.skip(PILL, "this WhatsApp has no floating tab bar")
        return false
    }

    /** The bar colour, or a lift off the Background colour, on the pill WhatsApp floats, as the capsule WhatsApp keeps it. */
    fun holdPill(bar: Int, barGradient: FillGradient?, background: Int, pkg: String, res: Resources) {
        if (bar == 0 && background == 0) {
            HookLog.skip(PILL, "no bar colour and no Background colour")
            return
        }
        val id = res.waId("nav_phoenix_rounded_background_container", pkg)
        if (id == 0) {
            HookLog.skip(PILL, "the pill's holder did not resolve")
            return
        }
        ViewThemeDispatcher.onId(id) { v -> runCatching { watchPill(v, bar, barGradient, background) }.onFailure { HookLog.fail(PILL, it) } }
        HookLog.arm(PILL, barGradient?.toString() ?: if (bar != 0) "%08x".format(bar) else "lift off %08x".format(background))
    }

    private fun watchPill(v: View, bar: Int, barGradient: FillGradient?, background: Int) {
        // WaEnhancer's Floating Bottom Bar moves this holder into the window's root and keeps it clear.
        if (v.parent === v.rootView) {
            if (GradientFills.heldFill(v) != null) GradientFills.clear(v, PILL)
            return
        }
        startPill(v, bar, barGradient, background)
        if (v.getTag(watchTag) != null) return
        v.setTag(watchTag, true)
        // WhatsApp shapes the holder into its pill after the attach, and that new fill lays the holder out.
        v.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
            runCatching { startPill(view, bar, barGradient, background) }.onFailure { HookLog.fail(PILL, it) }
        }
    }

    /** Starts the hold once WhatsApp's pill is there; a bar that never floats keeps its plain holder. */
    private fun startPill(v: View, bar: Int, barGradient: FillGradient?, background: Int) {
        if (GradientFills.heldFill(v) != null || v.parent === v.rootView || v.background !is GradientDrawable) return
        val g = RedesignFills.pill(bar, barGradient, background, isNight(v)) ?: return
        // WhatsApp keeps its pill's corners at half its height as it lays out, so the fill is a capsule at any height.
        GradientFills.hold(v, g, PILL) { GradientFill.round(g, Float.MAX_VALUE) }
    }

    // ── The grouped Settings rows ──

    /** With the Settings row at New and a Background colour, each grouped row sits a step off its page, as WhatsApp's own rows do. */
    fun install(app: Application) {
        val p = ModulePrefs.open()
        p.reload()
        if (!isNew(p, Redesign.SETTINGS)) {
            HookLog.skip(ROWS, "the Settings row is not acting as New")
            return
        }
        val background = p.getInt(Prefs.KEY_BACKGROUND, 0)
        if (background == 0) {
            HookLog.skip(ROWS, "no Background colour")
            return
        }
        val cls = runCatching { app.classLoader.loadClass(LIST_ITEM) }.getOrNull()
        if (cls == null) {
            HookLog.skip(ROWS, "WDSListItem is not in this build")
            return
        }
        val night = ColorStateList.valueOf(RedesignFills.raised(background, true, RedesignFills.ROW_LIFT))
        val day = ColorStateList.valueOf(RedesignFills.raised(background, false, RedesignFills.ROW_LIFT))
        val hooks = XposedBridge.hookAllMethods(cls, "setGroupPosition", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                val row = param.thisObject as? View ?: return
                try {
                    lift(row, param.args.getOrNull(0), night, day)
                } catch (t: Throwable) {
                    if (!rowsFailed) {
                        rowsFailed = true
                        HookLog.fail(ROWS, t)
                    }
                }
            }
        })
        if (hooks.isEmpty()) {
            HookLog.skip(ROWS, "WDSListItem has no setGroupPosition")
            return
        }
        HookLog.arm(ROWS, "night %06x, day %06x".format(night.defaultColor and 0xFFFFFF, day.defaultColor and 0xFFFFFF))
    }

    /** A grouped row's fill is a ripple over its rounded shape; the tint goes on that shape alone, so the corners and the press stay WhatsApp's. */
    private fun lift(row: View, position: Any?, night: ColorStateList, day: ColorStateList) {
        // NONE hands the row its own background back.
        if ((position as? Enum<*>)?.name == "NONE") return
        val ripple = row.background as? RippleDrawable ?: return
        for (i in 0 until ripple.numberOfLayers) {
            if (ripple.getId(i) == android.R.id.mask) continue
            val shape = ripple.getDrawable(i) ?: continue
            shape.setTintList(if (isNight(row)) night else day)
            HookLog.hit(ROWS)
            return
        }
    }
}
