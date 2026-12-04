// WhatsApp's own inset grouped list, held off on the pages that carry our cards, which do the grouping.
package com.wathemer.app.hooks.glass

import android.view.View
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.wallpaper.WallpaperImage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers

internal object GlassInsetList {

    private const val GROUP = "com.whatsapp.ui.wds.components.list.group.WDSListGroup"

    private const val HEADER = "com.whatsapp.ui.wds.components.list.header.WDSSectionHeader"

    fun install(loader: ClassLoader) {
        hold(loader, GROUP, "setInsetEnabled", "glass/insetGroups")
        hold(loader, HEADER, "setInsetListStyleEnabled", "glass/insetHeaders")
    }

    /** Where a card page asks for the inset look, the setter gets the plain one; every other page and every other value goes through. */
    private fun hold(loader: ClassLoader, cls: String, setter: String, ledger: String) {
        val c = runCatching { loader.loadClass(cls) }.getOrNull()
        if (c == null || runCatching { c.getMethod(setter, java.lang.Boolean.TYPE) }.isFailure) {
            HookLog.skip(ledger, "${cls.substringAfterLast('.')}.$setter is not in this build")
            return
        }
        runCatching {
            XposedHelpers.findAndHookMethod(
                c, setter, java.lang.Boolean.TYPE,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (!armed || param.args[0] != true) return
                        val view = param.thisObject as? View ?: return
                        // A ViewHolder builds its views before the RecyclerView attaches them; their inset is the adapter's own.
                        if (view.parent == null) return
                        val page = activityOf(view) ?: return
                        // The page's own window, in WhatsApp's dark over our wallpaper; a sheet, a dialog and the light theme keep WhatsApp's look.
                        if (view.rootView !== page.window?.peekDecorView() || !isNight(view)) return
                        if (WallpaperImage.INSTANCE?.isWallpaperActive() != true) return
                        if (!GlassHook.carriesCard(page) || inRecycler(view)) return
                        param.args[0] = false
                        HookLog.hit(ledger, page.javaClass.simpleName)
                    }
                },
            )
            HookLog.arm(ledger)
        }.onFailure { HookLog.fail(ledger, it) }
    }

    /** A row of a RecyclerView gets its inset through classes of its own, so a group or header there keeps what WhatsApp asked for. */
    private fun inRecycler(v: View): Boolean {
        var p: Any? = v.parent
        var hops = 0
        while (p is View && hops < 8) {
            var c: Class<*>? = p.javaClass
            while (c != null) {
                if (c.name == "androidx.recyclerview.widget.RecyclerView") return true
                c = c.superclass
            }
            p = p.parent
            hops++
        }
        return false
    }
}
