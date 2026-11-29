// iOS style's You tab: WhatsApp ships a profile-photo tab at the end of its bottom bar behind a server setting, and iOS style turns it on.
package com.wathemer.app.hooks.glass

import android.app.Application
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.dexkit.Deobfuscator
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge

internal object GlassYouTab {

    /** WhatsApp's setting for its own You tab: six and seven put it last in the bottom bar, other values elsewhere or nowhere. */
    private const val YOU_TAB_SETTING = 18564

    private const val BOTTOM_TAB = 6

    /** The bottom tab without the toolbar's camera, kept when the server already sends it. */
    private const val BOTTOM_TAB_NO_CAMERA = 7

    private var hit = false

    /** Before the home screen builds its bar, which reads the setting once and keeps the tab list. */
    fun install(app: Application) {
        if (!IOS_STYLE) return
        val getter = Deobfuscator.loadSettingIntGetter(app, app.classLoader) ?: run {
            HookLog.skip("glass/youTab", "the server setting getter is unresolved")
            return
        }
        Deobfuscator.saveCache()
        // After the method and last of every module's callbacks, so a forced value elsewhere cannot hide the tab.
        XposedBridge.hookMethod(
            getter,
            object : XC_MethodHook(PRIORITY_HIGHEST) {
                override fun afterHookedMethod(param: MethodHookParam) {
                    if ((param.args[0] as? Int) != YOU_TAB_SETTING) return
                    val v = param.result as? Int ?: return
                    if (v == BOTTOM_TAB || v == BOTTOM_TAB_NO_CAMERA) return
                    param.result = BOTTOM_TAB
                    if (!hit) {
                        hit = true
                        HookLog.hit("glass/youTab", "setting $v read as $BOTTOM_TAB")
                    }
                }
            },
        )
        HookLog.arm("glass/youTab", "${getter.declaringClass.name}#${getter.name}")
    }
}
