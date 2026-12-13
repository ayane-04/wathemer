// A WDSToolbar's navigation icon becomes the pack's back glyph when it is one of WhatsApp's own back arrows, told by shape.
package com.wathemer.app.hooks

import android.app.Application
import android.content.Context
import android.graphics.drawable.Drawable
import android.view.View
import com.wathemer.app.hooks.dexkit.Deobfuscator
import com.wathemer.app.hooks.glass.activityOf
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.matchers.MethodMatcher
import org.luckypray.dexkit.result.MethodData

object NavArrow {

    private const val HOOK = "icons/navArrow"
    private const val HEADER_HOOK = "icons/navArrow/header"
    private const val HEADER_KEY = "icons_nav_arrow_header_v1"
    private val STOCK_ARROWS = arrayOf("wa_ic_arrow_back", "abc_ic_ab_back_material")

    // These two draw the arrow again over their cover photo, from a drawable they load themselves.
    private val HEADER_SCREENS = arrayOf("ContactInfoActivity", "SettingsTabActivity")

    private var chevron: Drawable? = null
    private var arrowIds: List<Int> = emptyList()

    /** What each stock arrow looks like, drawn on first use in a toolbar's own theme and kept only once every one has drawn. */
    @Volatile private var shapes: List<ByteArray>? = null

    /** Whether the header's own drawing is caught too; when it is not, the toolbar hook leaves its two screens to icon coverage. */
    @Volatile private var headerHooked = false

    fun install(app: Application, glyph: Drawable?) {
        if (glyph == null) return
        val ids = STOCK_ARROWS.map { app.resources.getIdentifier(it, "drawable", app.packageName) }.filter { it != 0 }
        if (ids.isEmpty()) { HookLog.skip(HOOK, "no stock back arrow found"); return }
        chevron = glyph
        arrowIds = ids
        headerHooked = runCatching { hookHeader(app) }.onFailure { HookLog.fail(HEADER_HOOK, it) }.getOrDefault(false)
        runCatching { hookToolbar(app) }.onFailure { HookLog.fail(HOOK, it) }
    }

    private fun hookToolbar(app: Application) {
        val toolbar = XposedHelpers.findClass("com.whatsapp.ui.wds.components.topbar.WDSToolbar", app.classLoader)
        XposedHelpers.findAndHookMethod(toolbar, "setNavigationIcon", Drawable::class.java, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                runCatching {
                    val icon = param.args[0] as? Drawable ?: return@runCatching
                    val bar = param.thisObject as? View ?: return@runCatching
                    if (!headerHooked && onHeaderScreen(bar)) return@runCatching
                    val mine = chevronFor(bar.context, icon) ?: return@runCatching
                    // Drawn in the colour of the arrow it replaces, so no tint is ever guessed.
                    GlyphProbe.ink(icon)?.let { mine.setTint(it) }
                    param.args[0] = mine
                    HookLog.hit(HOOK)
                }.onFailure { HookLog.fail(HOOK, it) }
            }
        })
        HookLog.arm(HOOK, "WDSToolbar.setNavigationIcon")
    }

    /** Contact info and the Settings tab recolour the arrow they load over their photo through one helper, found by shape. */
    private fun hookHeader(app: Application): Boolean {
        val helper = Deobfuscator.loadUniqueMethod(app, app.classLoader, HEADER_KEY, ::findHeaderHelper)
        Deobfuscator.saveCache()
        if (helper == null) { HookLog.skip(HEADER_HOOK, "the header's recolour helper is unresolved; icon coverage still gives these screens the pack's arrow"); return false }
        XposedBridge.hookMethod(helper, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                runCatching {
                    val ctx = param.args[0] as? Context ?: return@runCatching
                    val icon = param.args[1] as? Drawable ?: return@runCatching
                    // The helper puts its own colour filter on whatever it is given, so no tint is set here.
                    param.args[1] = chevronFor(ctx, icon) ?: return@runCatching
                    HookLog.hit(HEADER_HOOK)
                }.onFailure { HookLog.fail(HEADER_HOOK, it) }
            }
        })
        HookLog.arm(HEADER_HOOK, "${helper.declaringClass.name}#${helper.name}")
        return true
    }

    /** The (Context, Drawable) to Drawable methods of the one class that holds a Toolbar, at least two ImageViews and at least four Drawables. */
    private fun findHeaderHelper(bridge: DexKitBridge): List<MethodData> =
        bridge.findMethod(
            FindMethod.create().matcher(
                MethodMatcher.create().returnType(Drawable::class.java).paramTypes(Context::class.java, Drawable::class.java),
            ),
        ).filter { m ->
            val types = m.declaredClass?.fields?.map { it.typeName }.orEmpty()
            "androidx.appcompat.widget.Toolbar" in types &&
                types.count { it == "android.widget.ImageView" } >= 2 &&
                types.count { it == "android.graphics.drawable.Drawable" } >= 4
        }

    private fun onHeaderScreen(bar: View): Boolean {
        val name = activityOf(bar)?.javaClass?.simpleName ?: return false
        return name in HEADER_SCREENS
    }

    /** A fresh copy of the pack's back glyph when [icon] draws one of the stock arrows, else null. */
    private fun chevronFor(ctx: Context, icon: Drawable): Drawable? {
        val known = shapes ?: stockShapes(ctx)
        if (!GlyphProbe.matches(icon, known)) return null
        return chevron?.constantState?.newDrawable()?.mutate()
    }

    private fun stockShapes(ctx: Context): List<ByteArray> {
        val drawn = arrowIds.mapNotNull { id -> runCatching { ctx.getDrawable(id)?.let { GlyphProbe.shape(it) } }.getOrNull() }
        if (drawn.size == arrowIds.size) shapes = drawn
        return drawn
    }
}
