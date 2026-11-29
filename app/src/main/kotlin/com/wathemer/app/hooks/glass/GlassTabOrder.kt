// iOS style's tab order: WhatsApp for iOS runs Updates, Calls, Communities, Chats, You, and the home bar and pages follow it.
package com.wathemer.app.hooks.glass

import android.app.Application
import android.util.Log
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.dexkit.Deobfuscator
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge

internal object GlassTabOrder {

    /** iOS's place for each known tab id; any other tab keeps to the tab it followed. */
    private val RANK = mapOf(300 to 0, 400 to 1, 800 to 1, 600 to 2, 1000 to 2, 1300 to 2, 1400 to 2, 200 to 3, 900 to 4)

    private const val CHATS = 200

    /** WhatsApp's own sort keys for its tabs, in the consumer app and in Business. */
    private val CONSUMER = mapOf(200 to 1, 300 to 2, 600 to 3, 1000 to 3, 1300 to 3, 1400 to 3, 400 to 4, 800 to 4, 900 to 5)

    private val BUSINESS = mapOf(200 to 1, 400 to 2, 300 to 3, 700 to 4, 800 to 4, 900 to 5)

    /** This app's own sort keys. */
    private var keys = CONSUMER

    private var hit = false
    private var loggedThrow = false

    /** Before the home screen asks for its tabs; WhatsApp then lays out its bar and pages from the list it gets. */
    fun install(app: Application) {
        if (!IOS_STYLE) return
        keys = if (app.packageName.endsWith(".w4b")) BUSINESS else CONSUMER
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
        HookLog.arm("glass/tabOrder", "${m.declaringClass.name}#${m.name}")
    }

    /** In place, never a new list: WaEnhancer keeps this very instance and indexes it. */
    private fun reorder(list: java.util.ArrayList<*>) {
        val ids = ArrayList<Int>(list.size)
        for (e in list) ids.add(e as? Int ?: return)
        // WhatsApp sorts Chats first and reverses the list for a right-to-left language; anything else is another module's order, left alone.
        val rtl = when (CHATS) {
            ids.firstOrNull() -> false
            ids.lastOrNull() -> true
            else -> return
        }
        val ltr = if (rtl) ids.asReversed() else ids
        // Only WhatsApp's own sort is reordered, so a list already in iOS order, or another module's, stays as it is.
        if (!sortedBy(ltr, keys)) return
        val groups = ArrayList<MutableList<Int>>()
        for (id in ltr) {
            if (id in RANK || groups.isEmpty()) groups.add(mutableListOf(id)) else groups.last().add(id)
        }
        val ordered = groups.sortedBy { RANK[it.first()] ?: Int.MAX_VALUE }.flatten()
        val out = if (rtl) ordered.asReversed() else ordered
        if (out == ids || out.sorted() != ids.sorted()) return
        @Suppress("UNCHECKED_CAST")
        val target = list as java.util.ArrayList<Int>
        target.clear()
        target.addAll(out)
        if (!hit) {
            hit = true
            HookLog.hit("glass/tabOrder", out.joinToString(","))
        }
    }

    /** Whether the ids [keys] knows rise through [ids] as WhatsApp sorts them; ids it does not know are a module's and skipped. */
    private fun sortedBy(ids: List<Int>, keys: Map<Int, Int>): Boolean {
        var last = Int.MIN_VALUE
        for (id in ids) {
            val k = keys[id] ?: continue
            if (k < last) return false
            last = k
        }
        return true
    }

    private fun failOnce(t: Throwable) {
        if (loggedThrow) return
        loggedThrow = true
        Log.w("WaThemer.TabOrder", "tab order threw, WhatsApp's own order kept", t)
        HookLog.fail("glass/tabOrder", t)
    }
}
