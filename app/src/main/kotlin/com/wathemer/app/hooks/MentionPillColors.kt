// Group mention pills: WhatsApp pairs its accent with a container green there, and the primary token alone would make the two one colour.
package com.wathemer.app.hooks

import android.app.Application
import com.wathemer.app.hooks.dexkit.Deobfuscator
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge

object MentionPillColors {

    fun install(app: Application, classLoader: ClassLoader) {
        if (!ColorMap.hasPillTones()) {
            HookLog.skip("MentionPillColors", "no primary token")
            return
        }
        val draw = Deobfuscator.loadMentionPillDrawMethod(app, classLoader)
        // Saved either way: a build searched and found without a pill must not open DexKit again.
        Deobfuscator.saveCache()
        if (draw == null) {
            HookLog.skip("MentionPillColors", "mention pill span unresolved")
            return
        }
        // The pill resolves its colours inside draw, so its fill takes the tone there and nowhere else.
        runCatching {
            XposedBridge.hookMethod(
                draw,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        ColorMap.enterPill()
                        HookLog.hit("MentionPillColors")
                    }

                    override fun afterHookedMethod(param: MethodHookParam) {
                        ColorMap.exitPill()
                    }
                },
            )
        }.onSuccess { HookLog.arm("MentionPillColors", draw.declaringClass.name) }
            .onFailure { HookLog.fail("MentionPillColors", it) }
    }
}
