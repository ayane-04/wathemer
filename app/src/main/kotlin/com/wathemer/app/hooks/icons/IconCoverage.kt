// Puts the chosen pack's glyph wherever WhatsApp loads one of its own icon drawables, found by resource id so no screen needs its own hook.
package com.wathemer.app.hooks.icons

import android.app.Application
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.drawable.AnimatedVectorDrawable
import android.graphics.drawable.Animatable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.VectorDrawable
import android.os.SystemClock
import android.util.TypedValue
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.dexkit.Deobfuscator
import com.wathemer.app.util.IconBalance
import com.wathemer.app.util.IconCoverageTable
import com.wathemer.app.util.IconIdsFile
import com.wathemer.app.util.IdTable
import com.wathemer.app.util.WeakKeyMap
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.matchers.MethodMatcher

internal object IconCoverage {

    private const val TAG = "WaThemer.IconCoverage"
    private const val HOOK = "icons/coverage"
    private const val MAX_FAILURES = 5
    private const val MAX_LISTED = 20
    private const val ALPHA8_KEY = "icons_alpha8_decoder_v2"
    private const val ALPHA8_SUFFIX = "_alpha8"
    private const val ALPHA8_STRING = "Alpha8MaskCache/decode/failed resId="

    /** The most that loads wait for ids still being looked up, all of them together, from before the hook is armed and again from the end of [install]. */
    private const val TABLE_WAIT_NS = 150_000_000L

    private const val ROW_UNASKED: Byte = 0
    private const val ROW_YES: Byte = 1
    private const val ROW_NO: Byte = 2

    /** Android's own arrow and three dots, which most toolbars and every selection bar take from the theme, by the key each stands for. */
    private val SYSTEM_GLYPHS = arrayOf("back" to "ic_ab_back_material", "menu" to "ic_menu_moreoverflow_material")

    private const val SYSTEM_PACKAGE = 0x01

    private val armed = AtomicBoolean(false)
    private val failures = AtomicInteger(0)

    /** Resource id to a row of [chains]; null until the ids are known, and again once the hook has failed too often. */
    @Volatile private var table: IdTable? = null
    @Volatile private var chains: Array<Array<String>> = emptyArray()

    /** Per row, whether the pack has a glyph for any of its keys; asked the first time a load of that row needs it. */
    @Volatile private var wanted = ByteArray(0)
    @Volatile private var present = 0
    @Volatile private var hostPackage = ""
    @Volatile private var host: Application? = null

    /** Counts down once the ids are published or could not be found. */
    private val ready = CountDownLatch(1)
    @Volatile private var waitUntil = 0L

    // Whether a resource set is WhatsApp's own: the module's are loaded through this same method and share the id numbers.
    private val sets = WeakKeyMap<Boolean>()

    private val listed = HashSet<String>()

    /** The keys that have been swapped at least once, so the log names each the first time and not again. */
    private val swapped: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private class Depth {
        var n = 0
    }

    /** Set while this hook builds its answer; a load made meanwhile passes through, so one swap never runs inside another. */
    private val busy = ThreadLocal.withInitial { Depth() }

    /** Set while the framework inflates an animated vector, which casts the vector it loads and would fail on anything else. */
    private val inAnimated = ThreadLocal.withInitial { Depth() }

    /** Installs the hook once; call only when a pack is chosen, since Default must install nothing. */
    fun install(app: Application) {
        if (!armed.compareAndSet(false, true)) return
        if (Application.getProcessName() != app.packageName) {
            HookLog.skip(HOOK, "only the main process is dressed")
            return
        }
        val began = SystemClock.elapsedRealtime()
        host = app
        hostPackage = app.packageName
        val rows = Array(IconCoverageTable.chains.size) { IconCoverageTable.keysOf(IconCoverageTable.chains[it]).toTypedArray() }
        chains = rows
        wanted = ByteArray(rows.size)
        // The ids come first: what takes time starts first, and a build seen before has them before WhatsApp runs.
        val known = runCatching { IconIds.read(app) }.onFailure { HookLog.fail("$HOOK/ids", it) }.getOrNull()
        if (known != null) {
            publish(known)
            HookLog.arm("$HOOK/ids", "read from the file kept for this build")
            thread(isDaemon = true, name = "wathemer-iconrows") { summarise() }
        } else {
            thread(isDaemon = true, name = "wathemer-iconids") { resolveIds(app) }
        }
        // Set before the hook can see a load, and again once install is done, so no load ever has a wait of its own.
        waitUntil = System.nanoTime() + TABLE_WAIT_NS
        // Before the load hook, so no glyph is made that the copy hook does not know.
        runCatching { hookCopies(app) }.onFailure { HookLog.fail("$HOOK/copies", it) }
        try {
            hookLoad(app.classLoader)
        } catch (t: Throwable) {
            HookLog.fail(HOOK, t)
            return
        }
        runCatching { hookAnimatedGuard() }.onFailure { HookLog.fail("$HOOK/animated", it) }
        runCatching { standDownAlpha8(app) }.onFailure { HookLog.fail("$HOOK/alpha8", it) }
        runCatching { PaymentLetters.install(app) }.onFailure { HookLog.fail("icons/paymentLetters", it) }
        waitUntil = System.nanoTime() + TABLE_WAIT_NS
        HookLog.arm("$HOOK/install", "${SystemClock.elapsedRealtime() - began} ms on the calling thread")
    }

    /** A copy WhatsApp makes of a bitmap glyph's constant state must stay a glyph, or a colour pack's pictures take a tint. */
    private fun hookCopies(app: Application) {
        // Decided here and not when the first glyph is made, which would hook inside a load; a pack not ready yet gets the hook.
        val pack = IconPackRuntime.peek()
        if (pack != null && !pack.copiesMatter) {
            HookLog.skip("$HOOK/copies", "no glyph of the pack is a colour glyph or zoomed, so a plain copy of a bitmap glyph is as good")
            return
        }
        if (RasterStates.install(app.classLoader)) HookLog.arm("$HOOK/copies", "BitmapState.newDrawable")
        else HookLog.skip("$HOOK/copies", "no bitmap state to hook, so a copy of a bitmap glyph is a plain bitmap")
    }

    /** WhatsApp can decode alpha-only icons without a resource load; a decoder that answers nothing makes every caller load the resource. */
    private fun standDownAlpha8(app: Application) {
        val pack = IconPackRuntime.peek()
        if (pack != null && !alpha8Wanted(pack)) {
            HookLog.skip("$HOOK/alpha8", "the pack has no glyph for an icon WhatsApp decodes that way, so its decoder is left alone")
            return
        }
        val integer = Int::class.javaPrimitiveType!!
        val decoder = Deobfuscator.loadUniqueMethod(app, app.classLoader, ALPHA8_KEY) { bridge ->
            bridge.findMethod(
                FindMethod.create().matcher(
                    MethodMatcher.create()
                        .returnType(Drawable.ConstantState::class.java)
                        .paramTypes(Resources::class.java, integer, integer, Boolean::class.javaPrimitiveType!!)
                        .usingStrings(ALPHA8_STRING),
                ),
            )
        }
        Deobfuscator.saveCache()
        if (decoder == null) {
            HookLog.skip("$HOOK/alpha8", "no alpha-only icon decoder of the shape this knows, so an icon that is decoded that way is not covered")
            return
        }
        XposedBridge.hookMethod(decoder, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                param.result = null
            }
        })
        HookLog.arm("$HOOK/alpha8", "${decoder.declaringClass.name}#${decoder.name}")
    }

    /** Whether the pack has a glyph for any icon of the kind that decoder serves, which the table names with an `_alpha8` ending. */
    private fun alpha8Wanted(pack: IconPack): Boolean {
        val names = IconCoverageTable.names
        val rows = IconCoverageTable.keyIndex
        val asked = HashSet<Int>()
        for (i in names.indices) {
            if (!names[i].endsWith(ALPHA8_SUFFIX) || !asked.add(rows[i])) continue
            if (IconCoverageTable.keysOf(IconCoverageTable.chains[rows[i]]).any { pack.owns(it) }) return true
        }
        return false
    }

    private fun hookLoad(loader: ClassLoader) {
        val impl = XposedHelpers.findClass("android.content.res.ResourcesImpl", loader)
        val hooks = XposedBridge.hookAllMethods(impl, "loadDrawable", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) = onLoaded(param)
        })
        check(hooks.isNotEmpty()) { "ResourcesImpl has no loadDrawable to hook" }
        HookLog.arm(HOOK, "ResourcesImpl.loadDrawable")
    }

    private fun hookAnimatedGuard() {
        val hooks = XposedBridge.hookAllMethods(AnimatedVectorDrawable::class.java, "inflate", object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                inAnimated.get()!!.n++
            }

            override fun afterHookedMethod(param: MethodHookParam) {
                val d = inAnimated.get()!!
                if (d.n > 0) d.n--
            }
        })
        if (hooks.isEmpty()) HookLog.skip("$HOOK/animated", "AnimatedVectorDrawable has no inflate to guard") else HookLog.arm("$HOOK/animated", "inflate")
    }

    /** Builds the table from the ids of every name in this build; the file that keeps them is written once they are in use. */
    private fun publish(ids: IntArray) {
        present = ids.count { it != 0 }
        // Android's ids belong to the ROM, so they are looked up on every start and never kept in the file.
        val (systemIds, systemRows) = systemEntries()
        table = IdTable.build(ids + systemIds, IconCoverageTable.values() + systemRows)
        ready.countDown()
    }

    /** The ids of [SYSTEM_GLYPHS] on this ROM, with the row each stands for; a name the ROM lacks is left out. */
    private fun systemEntries(): Pair<IntArray, IntArray> {
        val ids = ArrayList<Int>(SYSTEM_GLYPHS.size)
        val rows = ArrayList<Int>(SYSTEM_GLYPHS.size)
        for ((key, name) in SYSTEM_GLYPHS) {
            val row = IconCoverageTable.chains.indexOfFirst { IconCoverageTable.keysOf(it).first() == key }
            val id = runCatching { Resources.getSystem().getIdentifier(name, "drawable", "android") }.getOrDefault(0)
            if (row < 0 || id == 0) continue
            ids += id
            rows += row
        }
        if (ids.isEmpty()) HookLog.skip("$HOOK/system", "none of Android's own icons found, so its arrow and three dots stay")
        else HookLog.arm("$HOOK/system", "${ids.size} of ${SYSTEM_GLYPHS.size} of Android's own icons found")
        return ids.toIntArray() to rows.toIntArray()
    }

    /** Off the main thread, for a build whose ids are not kept yet: looks every name up, lets the hook work, keeps the ids for the next launch. */
    private fun resolveIds(app: Application) {
        try {
            val names = IconCoverageTable.names
            val res = app.resources
            val pkg = app.packageName
            val started = SystemClock.elapsedRealtime()
            val ids = IntArray(names.size) { res.getIdentifier(names[it], "drawable", pkg) }
            val took = SystemClock.elapsedRealtime() - started
            publish(ids)
            val kept = runCatching { IconIds.write(app, ids) }.onFailure { HookLog.fail("$HOOK/ids", it) }.getOrDefault(false)
            val outcome = when {
                kept -> "kept for the next launch of this build"
                IconIdsFile.enough(ids) -> "not kept, the file could not be written"
                else -> "too few resolved to keep"
            }
            HookLog.arm("$HOOK/ids", "looked up ${names.size} names in $took ms, $outcome")
        } catch (t: Throwable) {
            HookLog.fail("$HOOK/table", t)
            return
        } finally {
            ready.countDown()
        }
        summarise()
    }

    /** Off the main thread: waits for the pack, asks which rows it has a glyph for, and says so once in the log. */
    private fun summarise() {
        try {
            val pack = IconPackRuntime.await()
            if (pack == null) {
                HookLog.skip("$HOOK/table", "the pack never loaded, so there is nothing to cover with")
                return
            }
            var inPack = 0
            for (k in chains.indices) if (rowWanted(k, pack)) inPack++
            HookLog.arm("$HOOK/table", "$inPack of ${chains.size} rows are in pack ${pack.id}, $present of ${IconCoverageTable.names.size} names are in this build")
            IconPackRuntime.announce(pack)
        } catch (t: Throwable) {
            HookLog.fail("$HOOK/table", t)
        }
    }

    /** Whether [pack] has a glyph for any key of row [k]; asked once per row, and not at all for a pack that is not ready. */
    private fun rowWanted(k: Int, pack: IconPack): Boolean {
        val rows = wanted
        val seen = rows[k]
        if (seen != ROW_UNASKED) return seen == ROW_YES
        val yes = chains[k].any { pack.owns(it) }
        rows[k] = if (yes) ROW_YES else ROW_NO
        return yes
    }

    /** The table, waited for a little when the ids are still being looked up; null once the wait has run out or the ids could not be found. */
    private fun tableOrWait(): IdTable? {
        if (ready.count == 0L) return table
        val left = waitUntil - System.nanoTime()
        if (left <= 0L) return null
        try {
            ready.await(left, TimeUnit.NANOSECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            return null
        }
        return table
    }

    /** After every drawable load: one table probe, and only a hit goes any further. */
    private fun onLoaded(p: XC_MethodHook.MethodHookParam) {
        val t = table ?: tableOrWait() ?: return
        val args = p.args
        if (args.size < 5) return
        val value = args[1] as? TypedValue ?: return
        val id = args[2] as? Int ?: return
        // The resolved id comes first: a name that is an alias answers there, with the requested id only the alias.
        var v = t.get(value.resourceId)
        if (v < 0 && id != value.resourceId) v = t.get(id)
        if (v < 0) return
        try {
            // A pack that is still being fetched is waited for once, as every other place that draws with it does.
            val pack = IconPackRuntime.peek() ?: host?.let { IconPackRuntime.pack(it) } ?: return
            val row = IconCoverageTable.rowOf(v)
            if (!rowWanted(row, pack)) return
            swap(p, pack, row, IconCoverageTable.hasRtlVariant(v), id)
        } catch (th: Throwable) {
            fail(th)
        }
    }

    private fun swap(p: XC_MethodHook.MethodHookParam, pack: IconPack, row: Int, rtlVariant: Boolean, id: Int) {
        if (p.hasThrowable()) return
        val stock = p.result as? Drawable ?: return
        // Only the two plain kinds an icon is: anything animated, layered or stateful stays WhatsApp's own.
        if (stock is Animatable || (stock !is BitmapDrawable && stock !is VectorDrawable)) return
        val depth = busy.get()!!
        if (depth.n != 0 || inAnimated.get()!!.n != 0) return
        depth.n++
        try {
            val res = p.args[0] as? Resources ?: return
            // Android's ids mean the same in every resource set, and one asked first would mark WhatsApp's set as not its own.
            if ((id ushr 24) != SYSTEM_PACKAGE && !isHost(p.thisObject, res, id)) return
            // A chain names a preferred key and what to settle for, for a place that shows the first one a pack has.
            val chain = chains[row]
            var key = chain[0]
            var source: GlyphSource? = null
            for (candidate in chain) {
                source = pack.sourceOf(candidate)
                if (source != null) {
                    key = candidate
                    break
                }
            }
            if (source == null) {
                noGlyph(key, pack.id)
                return
            }
            val w = stock.intrinsicWidth
            val h = stock.intrinsicHeight
            if (w <= 0 || h <= 0) return
            // A stock box that is a whole button gets the glyph at icon size, not stretched to the box.
            val share = IconBalance.boxShare(key, maxOf(w, h), res.displayMetrics.density)
            val night = (res.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            val ink = if (source.colour) 0 else StockInk.of(stock, id, p.args[4] as? Resources.Theme, night)
            // Mirrors where WhatsApp's own glyph does, which is also where a second flip by a wrapper around it would undo the first.
            val mirrors = stock.isAutoMirrored || rtlVariant
            val changing = stock.changingConfigurations
            if (stock is BitmapDrawable) {
                val dpi = res.displayMetrics.densityDpi
                val bitmap = RasterCache.get(key, source, w, h, dpi, ink, share) ?: return
                p.result = RasterGlyph.of(bitmap, dpi, source.zoom, source.colour, mirrors, changing, res)
            } else {
                p.result = StockSizedGlyph.of(source, w, h, ink, mirrors, changing, share)
            }
            HookLog.hit(HOOK, key)
            if (swapped.add(key)) logFirst(key, res, id, share)
        } finally {
            depth.n--
        }
    }

    /** Whether [impl] belongs to WhatsApp's own resources; decided once per set from the package that owns [id]. */
    private fun isHost(impl: Any?, res: Resources, id: Int): Boolean {
        if (impl == null) return false
        sets.get(impl)?.let { return it }
        val ok = try {
            res.getResourcePackageName(id) == hostPackage
        } catch (_: Exception) {
            false
        }
        sets.put(impl, ok)
        return ok
    }

    /** The first few keys to be swapped are named once, with the drawable that was replaced, so the log shows the hook working. */
    private fun logFirst(key: String, res: Resources, id: Int, share: Float) {
        val n = swapped.size
        val fitted = if (share < 1f) ", fitted to an icon-sized square" else ""
        if (n <= MAX_LISTED * 5) XposedBridge.log("$TAG: first swap of $key for ${runCatching { res.getResourceEntryName(id) }.getOrDefault("#$id")}$fitted")
        else if (n == MAX_LISTED * 5 + 1) XposedBridge.log("$TAG: more keys are swapped than are listed")
    }

    /** A key the pack has no glyph for stays WhatsApp's own; the first few are named once, since nothing else on screen says so. */
    private fun noGlyph(key: String, pack: String) {
        val n = synchronized(listed) { if (listed.add(key)) listed.size else 0 }
        if (n in 1..MAX_LISTED) HookLog.skip("$HOOK/$key", "pack $pack has no glyph for it")
        if (n == MAX_LISTED + 1) HookLog.skip("$HOOK/more", "more keys without a glyph are not listed")
    }

    /** A hook that keeps throwing stops itself, so a bad drawable can cost a few icons and never every load. */
    private fun fail(t: Throwable) {
        HookLog.fail(HOOK, t)
        if (failures.incrementAndGet() >= MAX_FAILURES) {
            table = null
            XposedBridge.log("$TAG: stopped after $MAX_FAILURES failures, WhatsApp's own icons show from here")
        }
    }
}
