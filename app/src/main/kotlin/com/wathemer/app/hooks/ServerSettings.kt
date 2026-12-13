// WhatsApp's server settings answered from one table in either glass mode: the redesign rows and their guard, Today and Recent and the You tab.
package com.wathemer.app.hooks

import android.app.Application
import com.wathemer.app.hooks.dexkit.Deobfuscator
import com.wathemer.app.settings.prefs.GlassDefaults
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.util.Redesign
import com.wathemer.app.util.ScreenOptions
import com.wathemer.app.util.ServerLedger
import com.wathemer.app.util.TabOrder
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.lang.reflect.Modifier
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.matchers.MethodMatcher
import org.luckypray.dexkit.result.MethodData

internal object ServerSettings {

    private const val LOG = ServerLedger.LOG

    private const val FUNNEL = "$LOG/switches"

    private const val GETTER = "$LOG/numbers"

    private const val READS = "$LOG/reads"

    private const val UNSEEN = "$LOG/unseen"

    /** Today and Recent's key: kept, so a cache that already holds the funnel for this WhatsApp build is not searched again. */
    private const val CACHE_KEY = "screens_calls_groups_funnel_v1"

    private const val HELPER_STRING = "Unknown BooleanField"

    private const val READS_MASK = 1023

    private var reads = 0

    @Volatile private var book: ServerLedger.Book? = null

    @Volatile private var switchesHooked = false

    @Volatile private var numbersHooked = false

    /** At app create, before the glass and before any screen reads a setting: most of these numbers are read once per process. */
    fun install(app: Application) {
        if (Application.getProcessName() != app.packageName) {
            HookLog.skip(LOG, "only the main process shows the screens these settings shape")
            return
        }
        val p = ModulePrefs.open()
        // A value that cannot be read counts as never set, so one bad key cannot cost the guard.
        fun <T> read(def: T, get: () -> T): T = runCatching(get).getOrNull() ?: def
        val table = Redesign.table(
            { row -> Redesign.Choice.of(read(null) { p.getString(row.key, null) }) },
            read(false) { p.getBoolean(Prefs.KEY_GLASS_ENABLED, false) },
            read(GlassDefaults.IOS_STYLE) { p.getBoolean(Prefs.KEY_GLASS_IOS_STYLE, GlassDefaults.IOS_STYLE) },
            read(TabOrder.YOU_DEFAULT) { p.getInt(Prefs.KEY_GLASS_YOU_TAB, TabOrder.YOU_DEFAULT) },
            read(null) { p.getString(ScreenOptions.CALLS_GROUPS.key, null) },
        )
        if (!table.hooksSwitches && !table.hooksNumbers) {
            HookLog.skip(LOG, "nothing to answer: no redesign row, Today and Recent or You tab choice acts")
            return
        }
        val b = ServerLedger.Book(table)
        book = b
        // Each hook in its own try, so a getter that fails cannot cost the guard.
        if (table.hooksSwitches) {
            try {
                hookSwitches(app, b)
            } catch (t: Throwable) {
                HookLog.fail(FUNNEL, t)
            }
        }
        if (table.hooksNumbers) {
            try {
                hookNumbers(app, table, b)
            } catch (t: Throwable) {
                HookLog.fail(GETTER, t)
            }
        }
        if (switchesHooked || numbersHooked) HookLog.arm(UNSEEN, "reported at +120 s")
    }

    /** The boolean funnel every on/off read ends in; one table lookup per read, and the answer replaced only for a held number. */
    private fun hookSwitches(app: Application, b: ServerLedger.Book) {
        val funnel = Deobfuscator.loadUniqueMethod(app, app.classLoader, CACHE_KEY) { bridge -> find(bridge) }
        // A clean miss is cached too, so it is saved either way and DexKit does not open again on every launch.
        Deobfuscator.saveCache()
        if (funnel == null) {
            HookLog.skip(FUNNEL, "the boolean setting funnel is unresolved")
            return
        }
        // After the method at the highest priority, and outside the methods WaEnhancer forces, so this answer comes last.
        XposedBridge.hookMethod(
            funnel,
            object : XC_MethodHook(PRIORITY_HIGHEST) {
                override fun afterHookedMethod(param: MethodHookParam) {
                    // Every read counts, before any test, so the ledger shows the funnel's traffic; a race only loses counts.
                    if ((++reads and READS_MASK) == 0) HookLog.hit(READS, "one hit per 1024 boolean setting reads")
                    // A read that threw is left alone and does not use up its number's line.
                    if (param.throwable != null) return
                    val args = param.args
                    if (args.size != 4) return
                    val id = args[3] as? Int ?: return
                    val slot = b.switchSlot(id)
                    if (slot < 0) return
                    val read = param.result
                    // Before the answer changes, so the line says what WhatsApp and the other modules gave.
                    b.switchLine(slot, read)?.let { HookLog.hit(it.name, it.detail) }
                    val held = b.held(slot) ?: return
                    if (read != held) param.result = held
                }
            },
        )
        switchesHooked = true
        HookLog.arm(FUNNEL, "${funnel.declaringClass.name}#${funnel.name} ${b.switchesSummary()}")
    }

    /** The number getter: the Buttons row and the You tab's rule, which answers from what the server sent. */
    private fun hookNumbers(app: Application, table: Redesign.Table, b: ServerLedger.Book) {
        val getter = Deobfuscator.loadSettingIntGetter(app, app.classLoader)
        Deobfuscator.saveCache()
        if (getter == null) {
            HookLog.skip(GETTER, "the server setting getter is unresolved")
            return
        }
        // After the method at the highest priority, and outside the methods WaEnhancer forces, so this answer comes last.
        XposedBridge.hookMethod(
            getter,
            object : XC_MethodHook(PRIORITY_HIGHEST) {
                override fun afterHookedMethod(param: MethodHookParam) {
                    if (param.throwable != null) return
                    val id = param.args[0] as? Int ?: return
                    val slot = b.numberSlot(id)
                    if (slot < 0) return
                    val read = param.result as? Int ?: return
                    val want = table.number(id, read)
                    b.numberLine(slot, read, want)?.let { HookLog.hit(it.name, it.detail) }
                    if (want != null && want != read) param.result = want
                }
            },
        )
        numbersHooked = true
        HookLog.arm(GETTER, "${getter.declaringClass.name}#${getter.name} ${b.numbersSummary()}")
    }

    /** The last look, once a session has opened its screens: which named numbers nobody read. */
    fun reportUnseen() {
        val b = book ?: return
        if (!switchesHooked && !numbersHooked) return
        HookLog.hit(UNSEEN, ServerLedger.unseenText(b.unseen(switchesHooked, numbersHooked)))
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
