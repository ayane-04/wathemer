// The wallpaper behind WhatsApp's design-system Compose pages: their Scaffold and top bar fill turn transparent where a View page's shell would.
// Only a page in its Activity's own window qualifies; a sheet, dialog or popup has no wallpaper behind it and keeps its fill.
package com.wathemer.app.hooks.wallpaper

import android.app.Application
import android.view.View
import android.view.ViewGroup
import com.wathemer.app.glass.GlassView
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.ModulePrefs
import com.wathemer.app.hooks.dexkit.Deobfuscator
import com.wathemer.app.hooks.glass.activityOf
import com.wathemer.app.hooks.glass.wallpaperImageTag
import com.wathemer.app.hooks.waId
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.util.ComposePageRules
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.WeakHashMap
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.matchers.MethodMatcher
import org.luckypray.dexkit.result.MethodData

object ComposeShellClearer {

    private const val TAG = "WaThemer.ComposeShells"
    private const val PAGE_HOOK = "wallpaper/composePage"
    private const val BAR_HOOK = "wallpaper/composeTopBar"
    private const val BAR_COLOURS_HOOK = "wallpaper/composeTopBarColours"
    private const val OPS_HOOK = "wallpaper/composeFragmentOps"

    // A renamed query needs a renamed key: the cache keeps a miss for the WhatsApp build.
    private const val SCAFFOLD_KEY = "compose_page_scaffold_v1"
    private const val TOP_BAR_KEY = "compose_page_top_bar_v1"
    private const val BAR_COLOURS_KEY = "compose_page_bar_colours_v1"
    private const val ADD_OP_KEY = "compose_page_add_op_v1"

    /** androidx's own message in the transaction's add op, kept by R8 like every string. */
    private const val ADD_OP_ANCHOR = "Can't change container ID of fragment"

    private const val OWNER_VIEW = "androidx.compose.ui.platform.AndroidComposeView"

    /** Composer, applier, root node, owner: three hops. */
    private const val OWNER_DEPTH = 3

    /** The command each fragment was last added or replaced with; weak, so a fragment that is gone leaves no entry. */
    private val ops = WeakHashMap<Any, Int>()

    /** Each page's answer, kept on its owner view: its Scaffold and its top bars clear together or not at all. */
    private val owners = WeakHashMap<View, Boolean>()

    /** One answer per Scaffold composition, so a recomposition never walks the fields again. */
    private val pages = WeakHashMap<Any, Boolean>()

    /** One answer per top bar composition, so a bar never flips between clear and filled. */
    private val bars = WeakHashMap<Any, Boolean>()

    /** The Composer of the top bar running on this thread, until the bar has made its colours. */
    private val barComposer = ThreadLocal<Any?>()

    /** True once the Scaffold, its top bar and the bar's colours are all hooked, so pages can clear. */
    @Volatile
    var active = false
        private set

    /** Told of each owner view whose page clears, while it composes; the glass puts its card in from there. */
    @Volatile
    var pageListener: ((View) -> Unit)? = null

    /** Told of each owner view whose top bar clears with its page, while the bar composes. */
    @Volatile
    var barListener: ((View) -> Unit)? = null

    private val logged = HashSet<String>()

    private var pathLogged = false

    private var fragmentTagId = 0

    /** A fill-taking composable, resolved: where its Composer and its colour sit among the arguments. */
    private class Fill(val method: Method, val composerAt: Int, val colourAt: Int)

    fun install(app: Application) {
        if (!ModulePrefs.open().getBoolean(Prefs.KEY_WALLPAPER_ENABLED, false)) {
            HookLog.skip(PAGE_HOOK, "no wallpaper")
            return
        }
        val page = runCatching { resolve(app, SCAFFOLD_KEY, PAGE_HOOK, 3, ::findScaffold, "the Scaffold") }
            .onFailure { HookLog.fail(PAGE_HOOK, it) }.getOrNull()
        val bar = runCatching { resolve(app, TOP_BAR_KEY, BAR_HOOK, 4, ::findTopBar, "the top bar") }
            .onFailure { HookLog.fail(BAR_HOOK, it) }.getOrNull()
        val colours = bar?.let { b ->
            runCatching { resolveBarColours(app, b.method) }.onFailure { HookLog.fail(BAR_COLOURS_HOOK, it) }.getOrNull()
        }
        if (page == null || bar == null || colours == null) {
            Deobfuscator.saveCache()
            val why = "the Scaffold and its top bar clear together, so Compose pages keep their own fill"
            if (page != null) HookLog.skip(PAGE_HOOK, why)
            if (bar != null) HookLog.skip(BAR_HOOK, why)
            return
        }
        // androidx tags a fragment's root view with the fragment; a build without the id falls back to the view order alone.
        fragmentTagId = app.resources.waId("fragment_container_view_tag", app.packageName)
        runCatching { hookAddOp(app) }.onFailure { HookLog.fail(OPS_HOOK, it) }
        // After the last query, so a warm start finds every key saved and never opens DexKit.
        Deobfuscator.saveCache()
        val armed = ComposePageRules.armInOrder(listOf({ armBarColours(colours) }, { armBar(bar) }, { armPage(page) }))
        active = armed == 3
        if (armed < 3) HookLog.skip(PAGE_HOOK, "the top bar did not hook, so Compose pages keep their own fill")
    }

    /** Records whether each fragment came by add or by replace, which the view order alone cannot tell during a transition. */
    private fun hookAddOp(app: Application) {
        val m = Deobfuscator.loadUniqueMethod(app, app.classLoader, ADD_OP_KEY, ::findAddOp)
        if (m == null) {
            HookLog.skip(OPS_HOOK, "the fragment add op is unresolved; a Compose page is told from its view order alone")
            return
        }
        XposedBridge.hookMethod(m, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                runCatching {
                    val fragment = param.args[0] ?: return@runCatching
                    val op = param.args[3] as? Int ?: return@runCatching
                    if (op != ComposePageRules.OP_ADD && op != ComposePageRules.OP_REPLACE) return@runCatching
                    synchronized(ops) { ops[fragment] = op }
                    HookLog.hit(OPS_HOOK)
                }.onFailure { HookLog.fail(OPS_HOOK, it) }
            }
        })
        HookLog.arm(OPS_HOOK, "${m.declaringClass.name}#${m.name}")
    }

    /** The composable [query] finds, with the Composer among its first [heads] parameters and the colour its first long; null and logged otherwise. */
    private fun resolve(app: Application, key: String, hook: String, heads: Int, query: (DexKitBridge) -> List<MethodData>, what: String): Fill? {
        val m = Deobfuscator.loadUniqueMethod(app, app.classLoader, key, query)
        if (m == null) {
            HookLog.skip(hook, "$what is unresolved, so Compose pages keep their own fill")
            return null
        }
        val types = m.parameterTypes
        val composerAt = ComposePageRules.composerIndex(types.take(heads).map { abstractMethods(it) })
        val colourAt = types.indexOfFirst { it == Long::class.javaPrimitiveType }
        if (composerAt == null || colourAt < 0) {
            HookLog.skip(hook, "${m.declaringClass.name}#${m.name} has no single Composer or no colour")
            return null
        }
        return Fill(m, composerAt, colourAt)
    }

    /** The copy the top bar makes of its colours, where its colour arrives resolved whether its caller passed it or took the default. */
    private fun resolveBarColours(app: Application, bar: Method): Method? {
        val m = Deobfuscator.loadUniqueMethod(app, app.classLoader, BAR_COLOURS_KEY) { b -> findBarColours(b, bar) }
        if (m == null) HookLog.skip(BAR_COLOURS_HOOK, "the top bar's colours are unresolved, so Compose pages keep their own fill")
        return m
    }

    /** True once the copy is hooked: the bar's own colour and its scrolled colour turn clear where its page cleared. */
    private fun armBarColours(m: Method): Boolean = runCatching {
        XposedBridge.hookMethod(m, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val composer = barComposer.get() ?: return
                // One copy per bar: a bar in its actions makes its own copy and asks for itself.
                barComposer.set(null)
                runCatching {
                    val container = param.args[0] as? Long ?: return@runCatching
                    val scrolled = param.args[1] as? Long ?: return@runCatching
                    if (!ComposePageRules.barClears(container, scrolled, WallpaperShellClearer::isShellColor)) return@runCatching
                    if (!barFollows(composer)) return@runCatching
                    param.args[0] = 0L
                    param.args[1] = 0L
                    HookLog.hit(BAR_COLOURS_HOOK)
                }.onFailure { HookLog.fail(BAR_COLOURS_HOOK, it) }
            }
        })
        HookLog.arm(BAR_COLOURS_HOOK, "${m.declaringClass.name}#${m.name}")
    }.onFailure { HookLog.fail(BAR_COLOURS_HOOK, it) }.isSuccess

    /** True once the top bar is hooked: it lends its Composer to the copy of its colours, and takes it back when it returns. */
    private fun armBar(bar: Fill): Boolean = runCatching {
        XposedBridge.hookMethod(bar.method, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                runCatching { barComposer.set(param.args[bar.composerAt]) }.onFailure { HookLog.fail(BAR_HOOK, it) }
            }

            override fun afterHookedMethod(param: MethodHookParam) {
                barComposer.set(null)
            }
        })
        HookLog.arm(BAR_HOOK, "${bar.method.declaringClass.name}#${bar.method.name} composer=${bar.composerAt}")
    }.onFailure { HookLog.fail(BAR_HOOK, it) }.isSuccess

    /** True once the Scaffold is hooked; a throw is logged against its surface. */
    private fun armPage(page: Fill): Boolean = runCatching {
        XposedBridge.hookMethod(page.method, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                runCatching {
                    // The colour first: it is the cheapest test and turns away every fill that is no shell.
                    val colour = param.args[page.colourAt] as? Long ?: return@runCatching
                    if (!ComposePageRules.clears(colour, WallpaperShellClearer::isShellColor)) return@runCatching
                    val composer = param.args[page.composerAt] ?: return@runCatching
                    if (!pageClears(composer)) return@runCatching
                    param.args[page.colourAt] = 0L
                    HookLog.hit(PAGE_HOOK)
                }.onFailure { HookLog.fail(PAGE_HOOK, it) }
            }
        })
        HookLog.arm(PAGE_HOOK, "${page.method.declaringClass.name}#${page.method.name} composer=${page.composerAt} colour=${page.colourAt}")
    }.onFailure { HookLog.fail(PAGE_HOOK, it) }.isSuccess

    private fun abstractMethods(c: Class<*>): Int =
        if (c.isInterface) c.declaredMethods.count { Modifier.isAbstract(it.modifiers) } else 0

    /** The Scaffold's answer, once per composition: the one its page settled, else its owner view's window, wallpaper and siblings. */
    private fun pageClears(composer: Any): Boolean {
        synchronized(pages) { pages[composer]?.let { return it } }
        val owner = ownerOf(composer) ?: return record(pages, composer, false, "no owner view")
        val settled = synchronized(owners) { owners[owner] }
        // Not attached means not composing for a window yet; nothing is kept, so the next call decides.
        val page = ComposePageRules.pageAnswer(owner.isAttachedToWindow, settled) { facts(owner) } ?: return false
        if (settled == null) synchronized(owners) { owners[owner] = page }
        // A listener that throws must not cost the page its answer, or its bar would clear alone.
        if (page) runCatching { pageListener?.invoke(owner) }
        return record(pages, composer, page, if (settled == false) "a top bar came before its page" else "")
    }

    /** A top bar's answer, once per composition: it clears only where its page's Scaffold already cleared. */
    private fun barFollows(composer: Any): Boolean {
        synchronized(bars) { bars[composer]?.let { return it } }
        val owner = ownerOf(composer) ?: return record(bars, composer, false, "no owner view")
        val follows = synchronized(owners) { ComposePageRules.barSettles(owners[owner]).also { owners[owner] = it } }
        if (follows) runCatching { barListener?.invoke(owner) }
        return record(bars, composer, follows, "a top bar over a page that keeps its fill")
    }

    /** Whether the owner's page clears: its Activity's own window, with the wallpaper, and nothing of the page under its host. */
    private fun facts(owner: View): Boolean {
        val decor = activityOf(owner)?.window?.decorView
        val ownWindow = decor != null && owner.rootView === decor
        // A chat that keeps WhatsApp's look has no picture of ours, whatever a window kept through a rebuild still names.
        val wallpaper = decor?.getTag(wallpaperImageTag) != null && !ChatWallpapers.keepsStock(owner)
        val host = owner.parent as? View
        val op = host?.let { fragmentOp(it) } ?: 0
        val below = host?.let { shownBelow(it) } ?: true
        val page = ComposePageRules.isPage(ownWindow, wallpaper, op, below)
        if (!page) logOnce(
            when {
                !ownWindow -> "a sheet, dialog or popup window"
                !wallpaper -> "a window with no wallpaper"
                else -> "a page laid over another in its window"
            },
        )
        return page
    }

    private fun record(map: WeakHashMap<Any, Boolean>, composer: Any, clears: Boolean, why: String): Boolean {
        synchronized(map) { map[composer] = clears }
        if (!clears && why.isNotEmpty()) logOnce(why)
        return clears
    }

    private fun logOnce(why: String) {
        if (synchronized(logged) { logged.add(why) }) XposedBridge.log("$TAG: kept its own fill: $why")
    }

    /** The one owner view within reach of this Composer, searched for each composition, since a path learnt on one may run through another's lambdas. */
    private fun ownerOf(composer: Any): View? {
        val path = ComposePageRules.pathTo(composer, OWNER_DEPTH, ::isOwnerView) ?: return null
        if (!pathLogged) {
            pathLogged = true
            XposedBridge.log("$TAG: owner path on ${composer.javaClass.name}: " + path.joinToString(" > ") { "${it.declaringClass.name}.${it.name}" })
        }
        return ComposePageRules.follow(composer, path) as? View
    }

    private fun isOwnerView(o: Any): Boolean = o is View && o.javaClass.name == OWNER_VIEW

    private fun fragmentOp(host: View): Int {
        if (fragmentTagId == 0) return 0
        val fragment = host.getTag(fragmentTagId) ?: return 0
        return synchronized(ops) { ops[fragment] } ?: 0
    }

    /** Anything of the page's window shown under [v] in its parent; the wallpaper's and the glass's own views do not count. */
    private fun shownBelow(v: View): Boolean {
        val parent = v.parent as? ViewGroup ?: return true
        val below = (0 until parent.indexOfChild(v)).mapNotNull { parent.getChildAt(it) }
            .map { ComposePageRules.Sibling(it.visibility == View.VISIBLE, it is GlassView, it.tag) }
        return ComposePageRules.anyShownBelow(below, WallpaperImage.TAG_PREFIX)
    }

    private fun findScaffold(bridge: DexKitBridge): List<MethodData> =
        bridge.findMethod(FindMethod.create().matcher(MethodMatcher.create().returnType(Void.TYPE).paramCount(13)))
            .filter { Modifier.isStatic(it.modifiers) && ComposePageRules.isScaffoldShape(it.paramTypeNames) }

    private fun findTopBar(bridge: DexKitBridge): List<MethodData> =
        bridge.findMethod(FindMethod.create().matcher(MethodMatcher.create().returnType(Void.TYPE).paramCount(16)))
            .filter { Modifier.isStatic(it.modifiers) && ComposePageRules.isTopBarShape(it.paramTypeNames) }

    private fun findBarColours(bridge: DexKitBridge, bar: Method): List<MethodData> =
        (bridge.getMethodData(bar)?.invokes ?: emptyList()).distinctBy { it.descriptor }.filter {
            ComposePageRules.isBarColoursShape(it.paramTypeNames, it.returnTypeName, it.declaredClassName, Modifier.isStatic(it.modifiers))
        }

    private fun findAddOp(bridge: DexKitBridge): List<MethodData> =
        bridge.findMethod(FindMethod.create().matcher(MethodMatcher.create().addUsingString(ADD_OP_ANCHOR)))
            .filter { it.returnTypeName == "void" && ComposePageRules.isAddOpShape(it.paramTypeNames) }
}
