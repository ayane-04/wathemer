// The You tab shows the user's photo; the pack's You glyph takes its place only for someone who has no profile photo.
package com.wathemer.app.hooks.icons

import android.app.Application
import android.graphics.drawable.Drawable
import android.view.MenuItem
import android.view.View
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.dexkit.Deobfuscator
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.io.File
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.matchers.MethodMatcher
import org.luckypray.dexkit.result.MethodData

internal object YouTab {

    /** The id WhatsApp gives the You tab in its bottom bar. */
    const val TAB_ID = 900

    private const val HOOK = "icons/youTab"
    private const val KEY = "icons_you_tab_v1"
    private const val SLOT = "nav_you"

    /** WhatsApp's own file for the user's photo; it tests for the same file to tell whether there is one. */
    private const val PHOTO = "me.jpg"

    private var files: File? = null

    /** True while there is no profile photo, by WhatsApp's own test. */
    fun noPhoto(): Boolean = files?.let { !File(it, PHOTO).exists() } == true

    /** Arms the guard that swaps the avatar WhatsApp hands the tab for the pack's glyph; the bar's first build is the caller's. */
    fun install(app: Application, pack: IconPack) {
        if (!pack.has(SLOT)) {
            HookLog.skip(HOOK, "the pack has no You glyph")
            return
        }
        files = app.filesDir
        runCatching { hookSetter(app, pack) }.onFailure { HookLog.fail(HOOK, it) }
    }

    private fun hookSetter(app: Application, pack: IconPack) {
        val setter = Deobfuscator.loadUniqueMethod(app, app.classLoader, KEY, ::findSetter)
        Deobfuscator.saveCache()
        if (setter == null) {
            HookLog.skip(HOOK, "the tab's icon setter is unresolved, so the glyph is set when the bar builds and not after")
            return
        }
        XposedBridge.hookMethod(setter, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                runCatching {
                    if (!noPhoto()) return@runCatching
                    val item = XposedHelpers.callMethod(param.thisObject as? View ?: return@runCatching, "getItemData") as? MenuItem
                    if (item?.itemId != TAB_ID) return@runCatching
                    val glyph = pack.tab(SLOT) ?: return@runCatching
                    // The bar's setIcon applies its tint, which this direct setter skips.
                    XposedHelpers.callMethod(param.thisObject, "setIcon", glyph)
                    param.result = null
                    HookLog.hit(HOOK)
                }.onFailure { HookLog.fail(HOOK, it) }
            }
        })
        HookLog.arm(HOOK, "${setter.declaringClass.name}#${setter.name}")
    }

    /** The one method named for putting a drawable straight onto a bottom bar tab's image. */
    private fun findSetter(bridge: DexKitBridge): List<MethodData> =
        bridge.findMethod(
            FindMethod.create().matcher(MethodMatcher.create().name("setIconImageDirectly").paramTypes(Drawable::class.java)),
        )
}
