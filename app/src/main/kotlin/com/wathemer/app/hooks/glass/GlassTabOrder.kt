// The home tabs in the order chosen on the Tab order page, or iOS's under New Glass Style; the bar and the pages follow the list.
package com.wathemer.app.hooks.glass

import android.app.Application
import android.util.Log
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.dexkit.Deobfuscator
import com.wathemer.app.util.TabOrder
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.lang.ref.WeakReference

internal object GlassTabOrder {

    /** Each id's place in the chosen order; an id it does not know keeps to the tab before it. */
    private var rank: Map<Int, Int> = emptyMap()

    /** This app's own sort keys. */
    private var keys = TabOrder.CONSUMER_SORT

    /** An arranged list read again would pass for WhatsApp's own, so the instance last arranged is skipped. */
    private var lastArranged: WeakReference<java.util.ArrayList<*>>? = null

    private var hit = false
    private var loggedThrow = false

    /** Before the home screen asks for its tabs; WhatsApp then lays out its bar and pages from the list it gets. */
    fun install(app: Application) {
        val order = TabOrder.effective(TAB_ORDER, IOS_STYLE) ?: return
        rank = TabOrder.rank(order)
        keys = if (app.packageName.endsWith(".w4b")) TabOrder.BUSINESS_SORT else TabOrder.CONSUMER_SORT
        val m = Deobfuscator.loadTabListMethod(app, app.classLoader) ?: run {
            HookLog.skip("glass/tabOrder", "the home tab list is unresolved")
            return
        }
        Deobfuscator.saveCache()
        // After the method and last of every module's callbacks, so a tab another module adds is placed too.
        XposedBridge.hookMethod(
            m,
            object : XC_MethodHook(PRIORITY_HIGHEST) {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val list = param.result as? java.util.ArrayList<*> ?: return
                    try {
                        reorder(list)
                    } catch (t: Throwable) {
                        failOnce(t)
                    }
                }
            },
        )
        HookLog.arm("glass/tabOrder", "${m.declaringClass.name}#${m.name} ${TabOrder.encode(order)}")
    }

    /** In place, never a new list: WaEnhancer keeps this very instance and indexes it. */
    private fun reorder(list: java.util.ArrayList<*>) {
        if (lastArranged?.get() === list) return
        val ids = ArrayList<Int>(list.size)
        for (e in list) ids.add(e as? Int ?: return)
        val out = TabOrder.arrange(ids, keys, rank) ?: return
        @Suppress("UNCHECKED_CAST")
        val target = list as java.util.ArrayList<Int>
        target.clear()
        target.addAll(out)
        lastArranged = WeakReference(list)
        if (!hit) {
            hit = true
            HookLog.hit("glass/tabOrder", out.joinToString(","))
        }
    }

    private fun failOnce(t: Throwable) {
        if (loggedThrow) return
        loggedThrow = true
        Log.w("WaThemer.TabOrder", "tab order threw, WhatsApp's own order kept", t)
        HookLog.fail("glass/tabOrder", t)
    }
}
