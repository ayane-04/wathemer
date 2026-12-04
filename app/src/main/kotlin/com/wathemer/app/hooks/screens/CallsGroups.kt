// Today and Recent: WhatsApp already splits the call log in two behind one server setting, so the boolean funnel answers true for that number alone.
package com.wathemer.app.hooks.screens

import android.app.Application
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.dexkit.Deobfuscator
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.lang.reflect.Modifier
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.matchers.MethodMatcher
import org.luckypray.dexkit.result.MethodData

internal object CallsGroups {

    /** The call log's split into Today and Recent; its one reader is the Calls view model's list builder. */
    private const val GROUPS_SETTING = 0x5295

    private const val CACHE_KEY = "screens_calls_groups_funnel_v1"

    private const val HELPER_STRING = "Unknown BooleanField"

    private var hit = false

    private var reads = 0

    private const val READS_MASK = 1023

    /** Before the Calls tab builds its list, which reads the setting on every rebuild. */
    fun install(app: Application) {
        val funnel = Deobfuscator.loadUniqueMethod(app, app.classLoader, CACHE_KEY) { bridge -> find(bridge) }
        // A clean miss is cached too, so it is saved either way and DexKit does not open again on every launch.
        Deobfuscator.saveCache()
        if (funnel == null) {
            HookLog.skip("screens/calls/groups", "the boolean setting funnel is unresolved")
            return
        }
        // After the method and last of every module's callbacks, so a value forced elsewhere cannot undo it.
        XposedBridge.hookMethod(
            funnel,
            object : XC_MethodHook(PRIORITY_HIGHEST) {
                override fun afterHookedMethod(param: MethodHookParam) {
                    // Every read counts, before the id test, so the ledger shows the funnel's traffic; a race only loses counts.
                    if ((++reads and READS_MASK) == 0) HookLog.hit("screens/calls/groups/reads", "one hit per 1024 boolean setting reads")
                    if (param.args.size != 4 || (param.args[3] as? Int) != GROUPS_SETTING) return
                    if (!hit) {
                        hit = true
                        HookLog.hit("screens/calls/groups", "setting 0x${Integer.toHexString(GROUPS_SETTING)} read, the server's answer was ${param.result}")
                    }
                    if (param.result != true) param.result = true
                }
            },
        )
        HookLog.arm("screens/calls/groups", "${funnel.declaringClass.name}#${funnel.name}")
    }

    /** In the class whose helper says "Unknown BooleanField", the static (kind, props, default, number) method that does not say it. */
    private fun find(bridge: DexKitBridge): List<MethodData> {
        val holders = bridge.findMethod(
            FindMethod.create().matcher(MethodMatcher.create().addUsingString(HELPER_STRING)),
        )
        val out = ArrayList<MethodData>()
        val seen = HashSet<String>()
        for (h in holders) {
            val cls = h.declaredClass ?: continue
            if (!seen.add(cls.name)) continue
            for (m in cls.methods) if (shaped(m)) out.add(m)
        }
        return out
    }

    private fun shaped(m: MethodData): Boolean {
        if (!m.isMethod) return false
        val mod = m.modifiers
        if (!Modifier.isPublic(mod) || !Modifier.isStatic(mod)) return false
        if (m.returnTypeName != "boolean") return false
        val p = m.paramTypeNames
        if (p.size != 4 || p[2] != "java.lang.Boolean" || p[3] != "int") return false
        // The helper beside it has the same shape and carries the string, so the string tells the two apart.
        return m.usingStrings.none { it.contains(HELPER_STRING) }
    }
}
