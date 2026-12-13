// Per-side nine-patch bubble substitution, hooked at DynamicBubbleProvider's leaf builders.
// Hooking the factory on direction alone collapses its 16 drawable slots, so grouped rows get tails.
package com.wathemer.app.hooks

import android.app.Application
import android.content.Context
import android.content.res.Resources
import android.graphics.BitmapFactory
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.drawable.Drawable
import com.wathemer.app.BuildConfig
import com.wathemer.app.hooks.dexkit.Deobfuscator
import com.wathemer.app.settings.prefs.BubbleStyles
import com.wathemer.app.settings.prefs.Prefs
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap

object BubbleShapes {

    private const val TAG = "WaThemer.BubbleShapes"

    // Fallback tint when no per-side colour is set: masks must be tinted to be visible. Shared via BubbleStyles.
    private val STOCK_DARK_INCOMING = BubbleStyles.STOCK_DARK_INCOMING
    private val STOCK_DARK_OUTGOING = BubbleStyles.STOCK_DARK_OUTGOING

    private val xprefs: ModulePrefs.WtPrefs by lazy { ModulePrefs.open() }

    private var incomingStyle = 0   // 0 = off (stock); else nine-patch index = style - 1
    private var outgoingStyle = 0
    private var incomingTint = 0
    private var outgoingTint = 0

    /** What the glass hook does with a side: nothing, fill the pack's silhouette with glass, or hand back its colour art. */
    enum class GlassKind { NONE, MASK, ART }

    private var underGlass = false
    private val glassKinds = arrayOf(GlassKind.NONE, GlassKind.NONE)

    /** A mask side's gradient, incoming then outgoing; colour art takes none, as it takes no colour. */
    private val gradients = arrayOfNulls<BubbleGradient>(2)

    /** The factory fallback's one wrapper per side, as it makes a fresh copy on every call. */
    private val fallbackWraps = arrayOfNulls<Drawable>(2)

    /** True when glass takes a mask pack as its edge: the switch is on and the phone is on Android 13 or later. */
    @Volatile private var glassMasks = false

    private var moduleRes: Resources? = null
    private val pkg = BuildConfig.APPLICATION_ID

    // Concurrent, not HashMap: pool threads rasterise bubbles in parallel and a racing HashMap can corrupt.
    // CHM forbids null values, so missingAssets records failures separately (log once, never retry).
    private val baseCache = ConcurrentHashMap<String, Drawable>()
    private val missingAssets: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val colourArtCache = ConcurrentHashMap<String, Boolean>()
    private val padIncoming = Rect()
    private val padOutgoing = Rect()

    /** Finished colour artwork must not be tinted. Both tests are needed; keep in step with BubbleStyles' grouping. */
    private fun isColourArtwork(name: String): Boolean = colourArtCache.getOrPut(name) {
        val res = moduleRes ?: return@getOrPut false
        val id = res.getIdentifier(name, "drawable", pkg)
        if (id == 0) return@getOrPut false
        val bmp = runCatching {
            BitmapFactory.decodeResource(res, id, BitmapFactory.Options().apply { inSampleSize = 4 })
        }.getOrNull() ?: return@getOrPut false
        var opaque = 0
        var saturated = 0
        var sr = 0L; var sg = 0L; var sb = 0L
        for (y in 0 until bmp.height) {
            for (x in 0 until bmp.width) {
                val p = bmp.getPixel(x, y)
                if ((p ushr 24) < 128) continue
                opaque++
                val r = (p shr 16) and 0xFF; val g = (p shr 8) and 0xFF; val b = p and 0xFF
                sr += r; sg += g; sb += b
                if (maxOf(r, g, b) - minOf(r, g, b) > 40) saturated++
            }
        }
        bmp.recycle()
        if (opaque == 0) return@getOrPut false
        val satPct = saturated * 100 / opaque
        val mr = (sr / opaque).toInt(); val mg = (sg / opaque).toInt(); val mb = (sb / opaque).toInt()
        val meanSpread = maxOf(mr, mg, mb) - minOf(mr, mg, mb)
        // Strong colour, or a deliberate flat hue.
        val verdict = satPct > 5 || meanSpread > 12
        XposedBridge.log("$TAG: $name -> ${if (verdict) "COLOUR ARTWORK (no tint)" else "mask (tintable)"}" +
            " [sat=$satPct% meanSpread=$meanSpread]")
        verdict
    }

    private fun tintUnlessColourArt(shaped: Drawable, dir: Int, name: String) {
        if (isColourArtwork(name)) return
        shaped.colorFilter = PorterDuffColorFilter(tintFor(dir), PorterDuff.Mode.SRC_IN)
    }

    /** `<prefix>_balloon_<dir>_normal[_ext]`, prefix resolved via the shared registry. */
    private fun assetName(styleValue: Int, dir: Int, ext: Boolean): String? {
        val prefix = BubbleStyles.assetPrefix(styleValue) ?: return null
        return "${prefix}_balloon_${if (dir == 3) "outgoing" else "incoming"}_normal${if (ext) "_ext" else ""}"
    }

    fun install(app: Application, classLoader: ClassLoader) {
        xprefs.reload()
        // The leaf hooks stand down while glass draws the bubbles: nothing arbitrates factory vs leaf hooks, so the glass factory hook owns the drawable.
        if (ModulePrefs.glassDrawsBubbles(xprefs)) {
            XposedBridge.log("$TAG: Liquid Glass draws the bubbles; only the packs load, through installUnderGlass")
            HookLog.skip("install/BubbleShapes", "Liquid Glass draws the bubbles; packs load through installUnderGlass")
            return
        }
        incomingStyle = xprefs.getInt(Prefs.BUBBLE_STYLE_INCOMING, 0)
        outgoingStyle = xprefs.getInt(Prefs.BUBBLE_STYLE_OUTGOING, 0)
        if (incomingStyle == 0 && outgoingStyle == 0) {
            XposedBridge.log("$TAG: no bubble shape set; skipping")
            HookLog.skip("install/BubbleShapes", "no bubble shape set")
            return
        }
        val leftBg = xprefs.getInt(Prefs.BUBBLE_LEFT_BG, 0)
        val rightBg = xprefs.getInt(Prefs.BUBBLE_RIGHT_BG, 0)
        incomingTint = if (leftBg != 0) leftBg else STOCK_DARK_INCOMING
        outgoingTint = if (rightBg != 0) rightBg else STOCK_DARK_OUTGOING

        if (!loadModuleResources(app)) return

        // Resolved first, as it gates the prewarm; each resolver opens DexKit only on its own cache miss.
        val (tailed, extBuilder) = Deobfuscator.loadBubbleLeafBuilders(app, classLoader)
        if ((tailed == null || extBuilder == null) && Deobfuscator.loadBubbleProviderClass(app, classLoader) == null) {
            XposedBridge.log("$TAG: leaf builders and bubble provider both unresolved; shapes off")
            HookLog.skip("install/BubbleShapes", "leaf builders and bubble provider unresolved")
            return
        }

        // Pre-warm so the inset hook has padding before the first bubble and pool threads never decode mid-build.
        if (incomingStyle != 0) prewarm(incomingStyle, dir = 2)
        if (outgoingStyle != 0) prewarm(outgoingStyle, dir = 3)
        gradients[0] = maskGradient(incomingStyle, dir = 2, Prefs.BUBBLE_LEFT_BG, "bubble/gradientIn")
        gradients[1] = maskGradient(outgoingStyle, dir = 3, Prefs.BUBBLE_RIGHT_BG, "bubble/gradientOut")

        if (tailed != null && extBuilder != null) {
            // dir is arg 2 on the tailed builder, arg 3 on ext (extra tag argument ahead of it).
            hookLeafBuilder(tailed, dirArgIndex = 2, ext = false)
            hookLeafBuilder(extBuilder, dirArgIndex = 3, ext = true)
            XposedBridge.log(
                "$TAG: leaf hooks armed; tailed=${tailed.name} ext=${extBuilder.name} " +
                    "(in=$incomingStyle out=$outgoingStyle)",
            )
            if (gradients[0] != null || gradients[1] != null) installGradientWrap(app, classLoader)
        } else {
            installFactoryFallback(app, classLoader)
        }

        installInsetOverride(app, classLoader)
        Deobfuscator.saveCache()
    }

    /** Under glass this hook draws nothing; it loads the packs, pads the text and answers [glassKind]. */
    fun installUnderGlass(app: Application, classLoader: ClassLoader, masks: Boolean): Boolean {
        glassMasks = masks
        xprefs.reload()
        incomingStyle = xprefs.getInt(Prefs.BUBBLE_STYLE_INCOMING, 0)
        outgoingStyle = xprefs.getInt(Prefs.BUBBLE_STYLE_OUTGOING, 0)
        if (incomingStyle == 0 && outgoingStyle == 0) return false
        if (!loadModuleResources(app)) return false
        // False on a miss: going on would set underGlass with no inset hook behind it.
        if (Deobfuscator.loadBubbleProviderClass(app, classLoader) == null) {
            XposedBridge.log("$TAG: bubble provider unresolved; packs off under glass")
            return false
        }
        if (incomingStyle != 0) prewarm(incomingStyle, dir = 2)
        if (outgoingStyle != 0) prewarm(outgoingStyle, dir = 3)
        glassKinds[0] = classify(incomingStyle, dir = 2, masks)
        glassKinds[1] = classify(outgoingStyle, dir = 3, masks)
        if (glassKinds[0] == GlassKind.NONE && glassKinds[1] == GlassKind.NONE) return false
        underGlass = true
        installInsetOverride(app, classLoader)
        Deobfuscator.saveCache()
        return true
    }

    /** Loads the pack resources when the main look has no shape; a chat theme may still name one. */
    fun ensureModuleResources(app: Application): Boolean = moduleRes != null || loadModuleResources(app)

    /** Our own resources inside WhatsApp's process. */
    private fun loadModuleResources(app: Application): Boolean {
        moduleRes = runCatching {
            app.createPackageContext(pkg, Context.CONTEXT_IGNORE_SECURITY).resources
        }.getOrElse {
            XposedBridge.log("$TAG: createPackageContext($pkg) failed: $it")
            null
        }
        return moduleRes != null
    }

    /** A side with a pack is colour art or a mask; a mask counts only while the glass switch wants it, on API 33 or later. */
    private fun classify(styleValue: Int, dir: Int, masks: Boolean, writePad: Boolean = true): GlassKind {
        if (styleValue == 0) return GlassKind.NONE
        val name = assetName(styleValue, dir, ext = false) ?: return GlassKind.NONE
        if (loadBase(styleValue, dir, ext = false, writePad = writePad) == null) return GlassKind.NONE
        return when {
            isColourArtwork(name) -> GlassKind.ART
            masks -> GlassKind.MASK
            else -> GlassKind.NONE
        }
    }

    /** What glass draws for a chat's own pack on a side; the main look's padding is left alone. */
    fun chatGlassKind(style: Int, dir: Int): GlassKind = classify(style, dir, glassMasks, writePad = false)

    /** The side's kind under glass; centred rows belong to neither party. */
    fun glassKind(dir: Int): GlassKind = when (BubbleSide.of(dir)) {
        BubbleSide.OUTGOING -> glassKinds[1]
        BubbleSide.INCOMING -> glassKinds[0]
        BubbleSide.CENTERED -> GlassKind.NONE
    }

    /** A fresh untinted copy of the side's nine-patch: colour art draws as itself, a mask copy is only rasterised. */
    fun packCopy(dir: Int, ext: Boolean): Drawable? {
        val style = styleFor(dir)
        if (style == 0) return null
        return loadBase(style, dir, ext)?.constantState?.newDrawable()?.mutate()
    }

    /** The same for a chat's own pack, which never writes the main look's padding. */
    fun packCopy(style: Int, dir: Int, ext: Boolean): Drawable? =
        loadBase(style, dir, ext, writePad = false)?.constantState?.newDrawable()?.mutate()

    /** What the main look puts on a side: nothing, a mask that wants a tint, or colour art that wants none. */
    fun mainKind(dir: Int): GlassKind {
        val style = styleFor(dir)
        if (style == 0) return GlassKind.NONE
        val name = assetName(style, dir, ext = false) ?: return GlassKind.NONE
        return if (isColourArtwork(name)) GlassKind.ART else GlassKind.MASK
    }

    /** Filters for the masks a chat theme tints, one per colour, so a bind allocates none. */
    private val chatFilters = ConcurrentHashMap<Int, PorterDuffColorFilter>()

    /** The tint a mask side gets when no bubble colour is set: WhatsApp's own dark one. */
    fun maskFilter(dir: Int): PorterDuffColorFilter = filterOf(if (dir == 3) STOCK_DARK_OUTGOING else STOCK_DARK_INCOMING)

    private fun filterOf(color: Int): PorterDuffColorFilter =
        chatFilters.getOrPut(color) { PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN) }

    /** A chat theme's pack for a side: a fresh copy, tinted by [tint] when it is a mask; null when the pack cannot load. */
    fun chatShaped(style: Int, dir: Int, ext: Boolean, tint: Int): Drawable? {
        val base = loadBase(style, dir, ext, writePad = false) ?: return null
        val shaped = base.constantState?.newDrawable()?.mutate() ?: return null
        val name = assetName(style, dir, ext) ?: return null
        if (!isColourArtwork(name)) shaped.colorFilter = if (tint != 0) filterOf(tint) else maskFilter(dir)
        return shaped
    }

    /** The text inset the pack asks for on a side, kept per pack so chats with different packs never share one. */
    private val chatInsets = ConcurrentHashMap<String, Rect>()

    /** Loads one side of a chat's pack in both variants with its colour verdict and inset, so the first rows decode nothing; safe off the UI thread. */
    fun prewarmChat(style: Int, dir: Int) {
        for (ext in booleanArrayOf(false, true)) {
            loadBase(style, dir, ext, writePad = false)
            assetName(style, dir, ext)?.let { isColourArtwork(it) }
        }
        chatInset(style, dir)
    }

    /** A chat theme's pack inset, or null when the pack asks for none. */
    fun chatInset(style: Int, dir: Int): Rect? {
        val name = assetName(style, dir, ext = false) ?: return null
        val pad = chatInsets[name] ?: run {
            val base = loadBase(style, dir, ext = false, writePad = false) ?: return null
            Rect().also { base.getPadding(it); chatInsets.putIfAbsent(name, it) }
        }
        return if (pad.left == 0 && pad.top == 0 && pad.right == 0 && pad.bottom == 0) null else pad
    }

    /** Populate both caches for one side's tailed and tail-less variants; the reason is at the calls in [install]. */
    private fun prewarm(styleValue: Int, dir: Int) {
        for (ext in booleanArrayOf(false, true)) {
            loadBase(styleValue, dir, ext)
            assetName(styleValue, dir, ext)?.let { isColourArtwork(it) }
        }
    }

    /** Replace one leaf builder's nine-patch with ours; centered/system stays stock. */
    private fun hookLeafBuilder(method: Method, dirArgIndex: Int, ext: Boolean) {
        XposedBridge.hookMethod(method, object : XC_MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                val dir = p.args.getOrNull(dirArgIndex) as? Int ?: return
                val style = styleFor(dir)
                if (style == 0) return
                val shaped = loadBase(style, dir, ext)
                    ?.constantState?.newDrawable()?.mutate() ?: return
                assetName(style, dir, ext)?.let { tintUnlessColourArt(shaped, dir, it) }
                p.result = shaped
            }
        })
    }

    /** The leaf builders must return a nine-patch, so a mask side's gradient wraps the factory's answer; a failure costs the gradient only. */
    private fun installGradientWrap(app: Application, classLoader: ClassLoader) {
        try {
            val factory = Deobfuscator.loadBubbleDrawableMethod(app, classLoader)
            if (factory == null) {
                XposedBridge.log("$TAG: bubble factory unresolved; a pack's gradient stays at its first colour")
                HookLog.skip("BubbleShapes/gradients", "bubble factory unresolved")
                return
            }
            XposedBridge.hookMethod(factory, object : XC_MethodHook() {
                override fun afterHookedMethod(p: MethodHookParam) {
                    val dir = p.args.getOrNull(0) as? Int ?: return
                    val gradient = gradientFor(dir) ?: return
                    val d = p.result as? Drawable ?: return
                    p.result = GradientBubble.of(d, gradient)
                }
            })
            for (g in gradients) g?.arm(classLoader)
        } catch (t: Throwable) {
            HookLog.fail("BubbleShapes/gradients", t)
        }
    }

    /** Fallback when leaf builders fail to resolve: factory keyed on direction, so grouped messages keep a tail. */
    private fun installFactoryFallback(app: Application, classLoader: ClassLoader) {
        val factory = Deobfuscator.loadBubbleDrawableMethod(app, classLoader)
        if (factory == null) {
            XposedBridge.log("$TAG: leaf builders AND factory both unresolved; shapes off")
            HookLog.skip("BubbleShapes/leafBuilders", "leaf builders and factory both unresolved")
            return
        }
        XposedBridge.hookMethod(factory, object : XC_MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                val dir = p.args.getOrNull(0) as? Int ?: return
                val style = styleFor(dir)
                if (style == 0) return
                val gradient = gradientFor(dir)
                val side = if (dir == 3) 1 else 0
                // One wrapper per side: a fresh copy on every call would give every row masks of its own.
                if (gradient != null) fallbackWraps[side]?.let { p.result = it; return }
                val shaped = loadBase(style, dir, ext = false)
                    ?.constantState?.newDrawable()?.mutate() ?: return
                assetName(style, dir, ext = false)?.let { tintUnlessColourArt(shaped, dir, it) }
                p.result = if (gradient == null) shaped else GradientBubble.of(shaped, gradient).also { fallbackWraps[side] = it }
            }
        })
        XposedBridge.log(
            "$TAG: FALLBACK factory hook armed on ${factory.name}; grouped bubbles will keep a tail",
        )
        for (g in gradients) g?.arm(classLoader)
    }

    /** The gradient a side with a mask pack takes; null for no pack, colour art or a solid fill. */
    private fun maskGradient(style: Int, dir: Int, key: String, ledger: String): BubbleGradient? {
        if (style == 0) return null
        val name = assetName(style, dir, ext = false) ?: return null
        if (isColourArtwork(name)) return null
        return BubbleGradient.read(xprefs, key, ledger)
    }

    private fun gradientFor(dir: Int): BubbleGradient? = when (BubbleSide.of(dir)) {
        BubbleSide.OUTGOING -> gradients[1]
        BubbleSide.INCOMING -> gradients[0]
        BubbleSide.CENTERED -> null
    }

    /** Text-inset override. Known defect kept on purpose; any fix must derive from WA's Rect or the styles that look right today regress. */
    private fun installInsetOverride(app: Application, classLoader: ClassLoader) {
        val inset = Deobfuscator.loadBalloonInsetMethod(app, classLoader)
        if (inset == null) {
            XposedBridge.log("$TAG: inset method unresolved; text padding stays stock")
            return
        }
        XposedBridge.hookMethod(inset, object : XC_MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                val dir = p.args.getOrNull(0) as? Int ?: return
                // Under glass a side pads only when the glass hook draws its pack, and a chat with a pack of its own pads for that.
                if (underGlass) {
                    if (glassKind(dir) == GlassKind.NONE || ChatBubbles.ownsSide(p.thisObject, dir)) return
                } else if (styleFor(dir) == 0) {
                    return
                }
                val pad = if (dir == 3) padOutgoing else padIncoming
                if (pad.left == 0 && pad.top == 0 && pad.right == 0 && pad.bottom == 0) return
                logInsetOnce(p, dir)
                p.result = Rect(pad)
            }
        })
        XposedBridge.log("$TAG: inset hook armed on ${inset.name}")
    }

    /** One slot per (direction, z) pair, so each combination logs once. See [logInsetOnce]. */
    private val insetLogged = BooleanArray(8)

    /** Diagnostic only. Runs per row, so the guard must stay allocation-free; a raced duplicate line is harmless. */
    private fun logInsetOnce(p: XC_MethodHook.MethodHookParam, dir: Int) {
        val z = p.args.getOrNull(1) as? Boolean ?: false
        val slot = (dir and 3) * 2 + if (z) 1 else 0
        if (insetLogged[slot]) return
        insetLogged[slot] = true
        val wa = (p.result as? Rect)?.toShortString() ?: "null"
        val ours = (if (dir == 3) padOutgoing else padIncoming).toShortString()
        val style = styleFor(dir)
        val asset = BubbleStyles.assetPrefix(style) ?: "?"
        XposedBridge.log(
            "$TAG: INSET dir=$dir z=$z style=$style($asset)  WA=$wa  ours=$ours"
        )
    }

    /** Decoding lives in [BubbleSide] so BubbleColors cannot drift from it. */
    private fun styleFor(dir: Int): Int = when (BubbleSide.of(dir)) {
        BubbleSide.OUTGOING -> outgoingStyle
        BubbleSide.INCOMING -> incomingStyle
        BubbleSide.CENTERED -> 0   // leave WA's stock bubble: a tail belongs to neither party
    }

    private fun tintFor(dir: Int): Int = if (dir == 3) outgoingTint else incomingTint

    /** Cached shared bases: copy and mutate() before a filter. Padding comes from non-ext loads, unless [writePad] is off. */
    private fun loadBase(styleValue: Int, dir: Int, ext: Boolean, writePad: Boolean = true): Drawable? {
        val res = moduleRes ?: return null
        val name = assetName(styleValue, dir, ext) ?: run {
            // A removed style leaves a stale index; the once-only set keeps it from logging per row.
            val key = "style#$styleValue"
            if (missingAssets.add(key)) {
                XposedBridge.log(
                    "$TAG: stored bubble style $styleValue has no asset (registry holds " +
                        "${BubbleStyles.ALL.size}); that side stays stock"
                )
            }
            return null
        }
        if (name in missingAssets) return null
        val base = baseCache[name] ?: run {
            val id = res.getIdentifier(name, "drawable", pkg)
            val loaded = if (id == 0) {
                XposedBridge.log("$TAG: asset missing -> $name")
                null
            } else {
                runCatching { res.getDrawable(id, null) }.getOrElse {
                    XposedBridge.log("$TAG: getDrawable($name) failed: $it"); null
                }
            }
            if (loaded == null) {
                // Remember the failure so a broken name is logged once, not once per row.
                missingAssets.add(name)
                return null
            }
            baseCache.putIfAbsent(name, loaded) ?: loaded
        }
        if (!ext && writePad) base.getPadding(if (dir == 3) padOutgoing else padIncoming)
        return base
    }
}
