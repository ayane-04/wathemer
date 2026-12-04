// The Updates tab's options: status layout, cards, photo shape and ring.
package com.wathemer.app.hooks.screens

import android.app.Application
import android.view.View
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.dexkit.Deobfuscator
import com.wathemer.app.util.ScreenOptions
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.math.roundToInt
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.matchers.MethodMatcher

internal object UpdatesScreen {

    /** The server setting that picks the style when the account follows no channel; the getter that reads it is the one to override. */
    private const val STYLE_SETTING = 8522

    /** The server setting behind the rule that turns cards on for a recent status, whatever the style says. */
    private const val RECENT_RULE_SETTING = 22609

    private const val SPEC_STRING = "UpdatesAdapter/creating tile spec hasNewsletters = "

    /** Only the builder of one contact's status item logs this. */
    private const val ITEM_STRING = "StatusDataMapper/statusPSA hidden: no playable PSA"

    /** Activity mode forces this style before any setting is read, and no other layout can stand in for it. */
    private const val ACTIVITY_STYLE = 4

    /** Large is one card fewer across in a row of four. */
    private const val LARGE_FACTOR = 4f / 3f

    /** Height a card gives its name when the name sits under the picture. */
    internal const val UNDER_NAME_DP = 48f

    private const val LAYOUT = "screens/updates/layout"
    private const val SPEC_LOG = "screens/updates/layout/spec"

    private var styleHit = false
    private var activityLogged = false

    fun install(app: Application) {
        if (!ScreenOpts.anyOn(ScreenOptions.Page.Updates)) return
        step("layout") { installLayout(app) }
        step("tiles") { UpdatesTiles.install(app) }
        step("ring") { UpdatesRing.install(app) }
    }

    /** True for the stock hidden-entry disc and false for a circle's frame in the Circles layout, which has no disc to frost. */
    fun isHiddenDisc(v: View): Boolean = UpdatesTiles.isHiddenDisc(v)

    private inline fun step(name: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            HookLog.fail("screens/updates/$name", t)
        }
    }

    // ── Layout ──
    private fun styleOf(choice: String): Int = when (choice) {
        "cards", "circles" -> 1
        "list" -> 0
        "list_thumbs" -> 3
        "thumb_list" -> 9
        else -> -1
    }

    private fun installLayout(app: Application) {
        val choice = ScreenOpts.of(ScreenOptions.STATUS_LAYOUT)
        val style = styleOf(choice)
        val circles = choice == "circles"
        val cardsShown = choice == "auto" || choice == "cards"
        val resize = cardsShown && (ScreenOpts.on(ScreenOptions.CARD_SIZE) || ScreenOpts.on(ScreenOptions.CARD_NAMES))
        val cl = app.classLoader
        if (style >= 0) {
            val getter = Deobfuscator.loadUniqueMethod(app, cl, "screens_status_style_v1") { b ->
                b.findMethod(FindMethod.create().matcher(MethodMatcher.create().addUsingNumber(STYLE_SETTING).returnType("int"))).toList()
            }?.takeIf { isStyleGetter(it) }
            if (getter == null) HookLog.skip(LAYOUT, "the status style getter is unresolved") else hookStyle(getter, style)
            // Style 1 asks for cards itself; every other layout must also refuse the rule that turns cards on for a recent status.
            if (getter != null && style != 1) {
                val rule = Deobfuscator.loadUniqueMethod(app, cl, "screens_status_recent_rule_v1") { b ->
                    b.findMethod(FindMethod.create().matcher(MethodMatcher.create().addUsingNumber(RECENT_RULE_SETTING).returnType("boolean"))).toList()
                }?.takeIf { isRule(it) }
                if (rule == null) HookLog.skip("$LAYOUT/rule", "the recent status rule is unresolved") else hookRule(rule)
            }
            // WhatsApp gives a contact's item its preview message for styles 1 and 3 only, and style 9 draws that preview.
            if (getter != null && style == 9) {
                val item = Deobfuscator.loadUniqueMethod(app, cl, "screens_status_item_builder_v1") { b ->
                    b.findMethod(FindMethod.create().matcher(MethodMatcher.create().addUsingString(ITEM_STRING))).toList()
                }?.takeIf { isItemBuilder(it) }
                if (item == null) HookLog.skip("$LAYOUT/previews", "the status item builder is unresolved") else hookPreviews(item)
            }
        }
        if (circles || resize) {
            val spec = Deobfuscator.loadUniqueMethod(app, cl, "screens_status_spec_v1") { b ->
                b.findMethod(FindMethod.create().matcher(MethodMatcher.create().addUsingString(SPEC_STRING))).toList()
            }?.takeIf { isSpecGetter(it) }
            if (spec == null) HookLog.skip(SPEC_LOG, "the tile spec getter is unresolved") else hookSpec(spec, circles, app.resources.displayMetrics.density)
        }
        Deobfuscator.saveCache()
    }

    private fun isStyleGetter(m: Method): Boolean = !Modifier.isStatic(m.modifiers) && m.returnType == Int::class.javaPrimitiveType &&
        m.parameterTypes.size == 1 && m.parameterTypes[0] == Boolean::class.javaPrimitiveType

    private fun isRule(m: Method): Boolean = !Modifier.isStatic(m.modifiers) && m.returnType == Boolean::class.javaPrimitiveType && m.parameterTypes.isEmpty()

    /** The contact item builder takes the person, a source, a count and six flags; the third flag asks for the preview message. */
    private fun isItemBuilder(m: Method): Boolean {
        val p = m.parameterTypes
        return !Modifier.isStatic(m.modifiers) && p.size == 9 && p[2] == Int::class.javaPrimitiveType &&
            (3..8).all { p[it] == Boolean::class.javaPrimitiveType }
    }

    private fun isSpecGetter(m: Method): Boolean = Modifier.isStatic(m.modifiers) && m.parameterTypes.size == 1 &&
        m.parameterTypes[0] == m.declaringClass && !m.returnType.isPrimitive

    private fun hookStyle(getter: Method, style: Int) {
        // After the method and last of every module's callbacks, so WaEnhancer's own style cannot win while this option is set.
        XposedBridge.hookMethod(
            getter,
            object : XC_MethodHook(PRIORITY_HIGHEST) {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val was = param.result as? Int ?: return
                    if (was == ACTIVITY_STYLE) {
                        if (!activityLogged) {
                            activityLogged = true
                            HookLog.skip(LAYOUT, "style 4 kept: Activity mode forces it")
                        }
                        return
                    }
                    if (was != style) param.result = style
                    if (!styleHit) {
                        styleHit = true
                        HookLog.hit(LAYOUT, if (was == style) "style $was already" else "style $was read as $style")
                    }
                }
            },
        )
        HookLog.arm(LAYOUT, "${getter.declaringClass.name}#${getter.name} -> $style")
    }

    private fun hookRule(rule: Method) {
        XposedBridge.hookMethod(
            rule,
            object : XC_MethodHook(PRIORITY_HIGHEST) {
                override fun afterHookedMethod(param: MethodHookParam) {
                    if (param.result == true) param.result = false
                }
            },
        )
        HookLog.arm("$LAYOUT/rule", "${rule.declaringClass.name}#${rule.name}")
    }

    private fun hookPreviews(builder: Method) {
        XposedBridge.hookMethod(
            builder,
            object : XC_MethodHook(PRIORITY_HIGHEST) {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (param.args[5] != true) param.args[5] = true
                }
            },
        )
        HookLog.arm("$LAYOUT/previews", "${builder.declaringClass.name}#${builder.name}")
    }

    private fun hookSpec(spec: Method, circles: Boolean, density: Float) {
        val resize = ScreenOpts.on(ScreenOptions.CARD_SIZE)
        val under = ScreenOpts.on(ScreenOptions.CARD_NAMES)
        val underPx = (UNDER_NAME_DP * density).roundToInt()
        XposedBridge.hookMethod(
            spec,
            object : XC_MethodHook(PRIORITY_HIGHEST) {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val result = param.result ?: return
                    // No spec is what makes the nested adapter build circles instead of cards.
                    if (circles) {
                        param.result = null
                        HookLog.hit(SPEC_LOG, "circles")
                        return
                    }
                    SpecResize.apply(result, if (resize) LARGE_FACTOR else 1f, if (under) underPx else 0)
                }
            },
        )
        HookLog.arm(SPEC_LOG, "${spec.declaringClass.name}#${spec.name}")
    }

    /** Scales one spec object in place, once: WhatsApp caches the same instance and hands it back on every call. */
    private object SpecResize {
        private val done = Collections.newSetFromMap(IdentityHashMap<Any, Boolean>())
        private val size = Regex("itemWidth=(\\d+), itemHeight=(\\d+)")

        fun apply(spec: Any, factor: Float, extraPx: Int) {
            synchronized(done) { if (!done.add(spec)) return }
            try {
                val shown = size.find(spec.toString()) ?: return HookLog.skip(SPEC_LOG, "the tile spec prints no size")
                val w = shown.groupValues[1].toInt()
                val h = shown.groupValues[2].toInt()
                val ints = spec.javaClass.declaredFields.filter { !Modifier.isStatic(it.modifiers) && it.type == Int::class.javaPrimitiveType }
                ints.forEach { it.isAccessible = true }
                val wf = ints.singleOrNull { it.getInt(spec) == w }
                val hf = ints.singleOrNull { it.getInt(spec) == h }
                if (wf == null || hf == null || wf == hf) return HookLog.skip(SPEC_LOG, "the tile spec's size fields are not told apart")
                val nw = (w * factor).roundToInt()
                val nh = (h * factor).roundToInt() + extraPx
                wf.setInt(spec, nw)
                hf.setInt(spec, nh)
                HookLog.hit(SPEC_LOG, "${w}x$h to ${nw}x$nh")
            } catch (t: Throwable) {
                HookLog.fail(SPEC_LOG, t)
            }
        }
    }
}
