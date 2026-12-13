// The chat's typing dots take the Text colour: WhatsApp draws them in greys of its own that no colour seed covers.
package com.wathemer.app.hooks

import android.app.Application
import com.wathemer.app.hooks.dexkit.Deobfuscator
import com.wathemer.app.util.TypingDotRules
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.matchers.MethodMatcher
import org.luckypray.dexkit.result.MethodData

object TypingDotColors {

    private const val HOOK = "TypingDotColors"
    private const val KEY = "colours_typing_dots_v1"

    /** Set by the first throw, so a broken hook stands down instead of failing at every call. */
    @Volatile private var broken = false

    fun install(app: Application) {
        // Without a Text colour there is nothing to do, and DexKit stays shut.
        if (ColorMap.substitute(TypingDotRules.RECORDING) == TypingDotRules.RECORDING) {
            HookLog.skip(HOOK, "no Text colour set, or it is #8D9599")
            return
        }
        val getter = Deobfuscator.loadUniqueMethod(app, app.classLoader, KEY) { b -> findGetter(b, app.classLoader) }
        Deobfuscator.saveCache()
        if (getter == null) {
            HookLog.skip(HOOK, "the typing dots' colour getter is unresolved, so they keep WhatsApp's grey")
            return
        }
        // WhatsApp asks this getter on every path that gives the dots their grey, the wave animation's clear tint included.
        XposedBridge.hookMethod(getter, object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (broken) return
                try {
                    val stock = param.result as? Int ?: return
                    val dot = TypingDotRules.colour(stock, ColorMap.substitute(TypingDotRules.RECORDING))
                    if (dot == stock) return
                    param.result = dot
                    if (HookLog.isHit(HOOK)) HookLog.hit(HOOK) else HookLog.hit(HOOK, "stock #%08x".format(stock))
                } catch (t: Throwable) {
                    broken = true
                    HookLog.fail(HOOK, t)
                }
            }
        })
        HookLog.arm(HOOK, "${getter.declaringClass.name}#${getter.name}")
    }

    /** The getter of WhatsApp's typing view; Business has a second class with the same getter and no Lottie view. */
    private fun findGetter(bridge: DexKitBridge, loader: ClassLoader): List<MethodData> =
        bridge.findMethod(
            FindMethod.create().matcher(MethodMatcher.create().name(TypingDotRules.GETTER).returnType("int").paramCount(0)),
        ).filter { m -> TypingDotRules.isTypingView(fieldTypes(m, loader)) }

    /** The types of the fields the getter's class declares, read from the class itself; empty, with a FAIL line, when it will not load. */
    private fun fieldTypes(m: MethodData, loader: ClassLoader): List<String> =
        runCatching { Class.forName(m.declaredClassName, false, loader).declaredFields.map { it.type.name } }
            .onFailure { HookLog.fail("$HOOK/lookup", it) }
            .getOrDefault(emptyList())
}
