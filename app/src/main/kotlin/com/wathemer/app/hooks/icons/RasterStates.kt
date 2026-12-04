// Keeps a RasterGlyph a RasterGlyph through the copies WhatsApp makes of it, since a bitmap drawable's constant state is not ours to replace.
package com.wathemer.app.hooks.icons

import android.content.res.Resources
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.util.WeakKeyMap
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.util.concurrent.atomic.AtomicInteger

internal object RasterStates {

    private const val HOOK = "icons/coverage/copies"
    private const val MAX_FAILURES = 5

    private val specs = WeakKeyMap<RasterSpec>()
    private val failures = AtomicInteger(0)

    /** True once the hook is in, since nothing is kept for a hook that is not there. */
    @Volatile private var hooked = false

    /** Remembers what [state], the constant state of a glyph, was made from. */
    fun put(state: Any?, spec: RasterSpec) {
        if (hooked && state != null) specs.put(state, spec)
    }

    /** Hooks the copy a bitmap drawable's state makes of itself; false when the platform has no such state or method. */
    fun install(loader: ClassLoader): Boolean {
        val state = XposedHelpers.findClassIfExists("android.graphics.drawable.BitmapDrawable\$BitmapState", loader) ?: return false
        val hooks = XposedBridge.hookAllMethods(state, "newDrawable", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) = remake(param)
        })
        hooked = hooks.isNotEmpty()
        return hooked
    }

    /** After every copy of any bitmap's state: one lookup, and only a copy of one of ours is made again as a glyph. */
    private fun remake(p: XC_MethodHook.MethodHookParam) {
        if (failures.get() >= MAX_FAILURES) return
        val spec = p.thisObject?.let { specs.get(it) } ?: return
        if (p.hasThrowable()) return
        try {
            p.result = RasterGlyph.from(spec, p.args.firstOrNull() as? Resources)
            HookLog.hit(HOOK, "a copy of a glyph made through its constant state")
        } catch (t: Throwable) {
            HookLog.fail(HOOK, t)
            failures.incrementAndGet()
        }
    }
}
