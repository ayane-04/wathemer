// The chosen emoji set where WhatsApp draws its own emoji: WhatsApp's emoji code found by DexKit once per build, four hooks under its loader, and the size hooks.
package com.wathemer.app.hooks.emoji

import android.app.Application
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.os.SystemClock
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.ModulePrefs
import com.wathemer.app.hooks.dexkit.Deobfuscator
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.util.EmojiMap
import com.wathemer.app.util.EmojiSetFile
import com.wathemer.app.util.EmojiSets
import com.wathemer.app.util.EmojiShapes
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindClass
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.matchers.ClassMatcher
import org.luckypray.dexkit.query.matchers.MethodMatcher
import org.luckypray.dexkit.result.ClassData
import org.luckypray.dexkit.result.MethodData

internal object EmojiStyle {

    private const val SET = "emoji/set"
    private const val RESOLVE = "emoji/resolve"
    private const val SOURCE = "emoji/source"
    private const val HIGHRES = "emoji/highres"
    private const val COMPOSE = "emoji/compose"
    private const val ANIMATED = "emoji/animated"
    private const val ANIMATED_PLAYS = "emoji/animated/plays"
    private const val ANIMATED_EARLY = "emoji/animated/early"

    private const val SOURCE_STRING = "Dim bytes read not 8"
    private const val HIGHRES_STRING = "DoodleEmojiManager/getBitmap/Downloadable files are not ready"
    private const val LOADER_STRING = "EmojiLoader/getEmojiIcon/failed to load emoji"
    private const val ID_LIST_STRING = "EmojiIdList(ids="
    private const val ANIMATED_STRING = "ConversationRowSingleEmoji/setLottieAnimationView/failed to load animated emoji"

    /** The call the composer makes and the single-picture maker beside it does not. */
    private const val COPY_OF = "Ljava/util/Arrays;->copyOf([Ljava/lang/Object;I)[Ljava/lang/Object;"

    /** The row's own getter for its animated provider. */
    private const val PROVIDER_GETTER = "getAnimatedEmojiFileProvider"

    // A changed query takes a new suffix so it never trusts an old answer, and TRIED_KEY takes one too, or the new key never runs before WhatsApp updates.
    private const val SOURCE_KEY = "emoji_source_v1"
    private const val HIGHRES_KEY = "emoji_highres_v1"
    private const val COMPOSE_KEY = "emoji_compose_v1"
    private const val IDS_KEY = "emoji_ids_v1"
    private const val LOOKUP_KEY = "emoji_lookup_v1"
    private const val DECODE_KEY = "emoji_decode_v1"
    private const val WALKER_KEY = "emoji_walker_v1"
    private const val ANIMATED_KEY = "emoji_animated_v1"
    private const val SPAN_KEY = "emoji_span_v1"
    private const val ROW_KEY = "emoji_row_v1"

    /** Saved before a WhatsApp build's first try; on later starts a key with nothing saved is not queried again. */
    private const val TRIED_KEY = "emoji_probe_tried_v2"

    /** Raise it with every key added above, or the resolver's ledger line miscounts. */
    private const val KEYS = 10

    /** The text span's constructor as DexKit names its parameter types. */
    private val SPAN_PARAMS = arrayOf("android.content.Context", "android.graphics.Paint\$FontMetricsInt", "android.graphics.drawable.Drawable", "java.lang.CharSequence")

    /** What one query saw, for its ledger line; it stays unset when the answer came from the cache. */
    private class Seen {
        var ran = false
        var found = 0
        var kept = 0
        var note = ""
        var threw: Throwable? = null
    }

    /** What the ids, lookup, decode and walker queries share, found once per open bridge. */
    private class Anchors(val bridge: DexKitBridge, val loaders: List<ClassData>, val idList: ClassData?, val ids: List<MethodData>)

    private var anchorsMemo: Anchors? = null

    /** WhatsApp's emoji code as the resolver found it; any part can be missing, and each hook stands alone. */
    private class Code(
        val source: Method?,
        val highres: Method?,
        val compose: Method?,
        val ids: Method?,
        val lookup: Method?,
        val decode: Method?,
        val walker: Class<*>?,
        val animated: Method?,
        val span: Class<*>?,
        val row: Class<*>?,
    )

    /** Reads the choice; for a set, starts the copy, finds WhatsApp's emoji code and hooks it. WhatsApp's own emoji install nothing. */
    fun install(app: Application) {
        if (Application.getProcessName() != app.packageName) {
            HookLog.skip(SET, "only WhatsApp's main process draws emoji")
            return
        }
        val prefs = ModulePrefs.open()
        prefs.reload()
        val stored = EmojiSets.choice(prefs.getString(Prefs.KEY_EMOJI_SET, null))
        val sets = EmojiSets.parseImported(prefs.getString(Prefs.KEY_EMOJI_SETS, null))
        val id = EmojiSets.resolve(stored, sets.map { it.id })
        val entry = if (id == EmojiSets.DEFAULT) null else sets.firstOrNull { it.id == id }
        // A store that could not be read says nothing about the choice, so it never costs WhatsApp its copy.
        val read = runCatching { prefs.all.isNotEmpty() }.getOrDefault(false)
        EmojiSetRuntime.begin(app, entry, read)
        if (entry == null) {
            HookLog.skip(
                SET,
                when {
                    stored.isNotEmpty() -> "set $stored is not on this phone, so WhatsApp's own emoji stay"
                    !read -> "the settings could not be read or hold nothing, so WhatsApp's own emoji stay and no copy of a set is deleted"
                    else -> "WhatsApp's own emoji"
                },
            )
            return
        }
        HookLog.arm(SET, "${entry.id}, stamp ${entry.stamp}")
        var attached = false
        try {
            val code = resolve(app)
            val idList = code.compose?.parameterTypes?.getOrNull(3) ?: code.ids?.returnType
            val pictures = idList?.let { picturesField(it) }
            EmojiSetRuntime.attach(lookupOf(code, idList, pictures))
            attached = true
            hookAll(app, code, pictures)
        } finally {
            if (!attached) EmojiSetRuntime.attach(null)
        }
    }

    // ── Resolving ──

    private fun resolve(app: Application): Code {
        val began = SystemClock.elapsedRealtime()
        // One try per WhatsApp build, on disk first: a failing query, or a start that dies in DexKit, is not repeated at each start.
        val tried = Deobfuscator.savedString(app, TRIED_KEY) != null
        if (!tried) Deobfuscator.saveStringNow(app, TRIED_KEY, "1")
        val missed = ArrayList<String>()
        try {
            val code = Code(
                source = methodFor(app, tried, SOURCE_KEY, missed) { b, seen -> sources(b, seen, SOURCE_STRING) },
                highres = methodFor(app, tried, HIGHRES_KEY, missed) { b, seen -> sources(b, seen, HIGHRES_STRING) },
                compose = methodFor(app, tried, COMPOSE_KEY, missed, ::composer),
                ids = methodFor(app, tried, IDS_KEY, missed, ::ids),
                lookup = methodFor(app, tried, LOOKUP_KEY, missed) { b, seen -> calledByIds(b, seen) { _, ids, m -> EmojiShapes.isLookup(sig(m), ids.paramTypeNames[1]) } },
                decode = methodFor(app, tried, DECODE_KEY, missed) { b, seen -> calledByIds(b, seen) { a, _, m -> a.idList != null && EmojiShapes.isDecode(sig(m), a.idList.name) } },
                walker = classFor(app, tried, WALKER_KEY, missed, ::walkers),
                animated = methodFor(app, tried, ANIMATED_KEY, missed, ::animated),
                span = classFor(app, tried, SPAN_KEY, missed, ::spans),
                row = classFor(app, tried, ROW_KEY, missed, ::rows),
            )
            Deobfuscator.saveCache()
            val took = SystemClock.elapsedRealtime() - began
            if (missed.isEmpty()) HookLog.hit(RESOLVE, "all $KEYS found in $took ms")
            else HookLog.skip(RESOLVE, "${KEYS - missed.size} of $KEYS found in $took ms; missing ${missed.joinToString()}")
            return code
        } finally {
            anchorsMemo = null
        }
    }

    /** Runs [query] through the resolver under [key] and answers the method when exactly one matched; a query that ran gets its own line. */
    private fun methodFor(app: Application, tried: Boolean, key: String, missed: MutableList<String>, query: (DexKitBridge, Seen) -> List<MethodData>): Method? {
        if (untried(app, tried, key)) return null.also { missed += key }
        val seen = Seen()
        return try {
            val method = Deobfuscator.loadUniqueMethod(app, app.classLoader, key) { b ->
                counted(seen) { loadable(seen, query(b, seen)) { it.getMethodInstance(app.classLoader) } }
            }
            report(key, method?.let { "${it.declaringClass.name}#${it.name}" }, seen)
            if (method == null) missed += key
            method
        } catch (t: Throwable) {
            HookLog.fail("$RESOLVE/$key", t)
            missed += key
            null
        }
    }

    /** The same for a query that finds a class. */
    private fun classFor(app: Application, tried: Boolean, key: String, missed: MutableList<String>, query: (DexKitBridge, Seen) -> List<ClassData>): Class<*>? {
        if (untried(app, tried, key)) return null.also { missed += key }
        val seen = Seen()
        return try {
            val found = Deobfuscator.loadUniqueClass(app, app.classLoader, key) { b ->
                counted(seen) { loadable(seen, query(b, seen)) { it.getInstance(app.classLoader) } }
            }
            report(key, found?.name, seen)
            if (found == null) missed += key
            found
        } catch (t: Throwable) {
            HookLog.fail("$RESOLVE/$key", t)
            missed += key
            null
        }
    }

    /** True when this WhatsApp build's first try saved no answer under [key], so DexKit stays shut for it. */
    private fun untried(app: Application, tried: Boolean, key: String): Boolean {
        if (!tried || Deobfuscator.savedString(app, key) != null) return false
        HookLog.skip("$RESOLVE/$key", "no answer was saved at this WhatsApp build's first try, so it is not tried again")
        return true
    }

    /** Marks that the query ran and notes a throw for the ledger; the throw goes on, so the resolver saves nothing under the key. */
    private fun <T> counted(seen: Seen, block: () -> List<T>): List<T> {
        seen.ran = true
        return try {
            block()
        } catch (t: Throwable) {
            seen.threw = t
            throw t
        }
    }

    /** A single match that does not load is noted and passed on, so the resolver's own load fails and saves nothing under the key. */
    private fun <T> loadable(seen: Seen, kept: List<T>, load: (T) -> Any): List<T> {
        val only = kept.singleOrNull() ?: return kept
        try {
            load(only)
        } catch (t: Throwable) {
            seen.threw = t
        }
        return kept
    }

    /** A line for a query that ran or missed; an answer from the cache is only counted in the summary. */
    private fun report(key: String, found: String?, seen: Seen) {
        val name = "$RESOLVE/$key"
        val threw = seen.threw
        val counts = "candidates ${seen.found}, kept ${seen.kept}${if (seen.note.isEmpty()) "" else ", ${seen.note}"}"
        when {
            threw != null -> HookLog.fail(name, threw)
            found != null -> if (seen.ran) HookLog.hit(name, "one match $found ($counts)")
            seen.ran -> HookLog.skip(
                name,
                when (seen.kept) {
                    0 -> "no match"
                    1 -> "one match that did not load"
                    else -> "${seen.kept} matches, refused"
                } + " ($counts)",
            )
            else -> HookLog.skip(name, "no answer: kept as not found for this build, or DexKit did not open")
        }
    }

    // ── Queries ──

    private fun anchored(b: DexKitBridge, text: String): List<MethodData> =
        b.findMethod(FindMethod.create().matcher(MethodMatcher.create().addEqString(text))).toList()

    private fun sig(m: MethodData) = EmojiShapes.Sig(Modifier.isStatic(m.modifiers), m.returnTypeName, m.paramTypeNames)

    private fun sig(m: Method) = EmojiShapes.Sig(Modifier.isStatic(m.modifiers), m.returnType.name, m.parameterTypes.map { it.name })

    /** The loader and the id list by their own log strings, and the loader's one method that maps a walker to an id list. */
    private fun anchors(b: DexKitBridge): Anchors {
        anchorsMemo?.let { if (it.bridge === b) return it }
        val loaders = anchored(b, LOADER_STRING).mapNotNull { it.declaredClass }.distinctBy { it.name }
        val idList = anchored(b, ID_LIST_STRING).mapNotNull { it.declaredClass }.distinctBy { it.name }.singleOrNull()
        val ids = if (idList == null) emptyList() else loaders.flatMap { c ->
            c.methods.filter { it.isMethod && EmojiShapes.isIds(sig(it), c.name, idList.name) }
        }
        return Anchors(b, loaders, idList, ids).also { anchorsMemo = it }
    }

    /** A picture source: the one method carrying [text] that takes a picture number and returns a bitmap. */
    private fun sources(b: DexKitBridge, seen: Seen, text: String): List<MethodData> {
        val hits = anchored(b, text)
        val kept = hits.filter { it.isMethod && EmojiShapes.isSource(sig(it)) }
        seen.found = hits.size
        seen.kept = kept.size
        return kept
    }

    /** The composer: of the loader's drawable makers, the one that copies the pieces it draws into an array. */
    private fun composer(b: DexKitBridge, seen: Seen): List<MethodData> {
        val makers = anchors(b).loaders.flatMap { c -> c.methods.filter { it.isMethod && EmojiShapes.isDrawableMaker(sig(it)) } }
        val copies = makers.filter { m -> m.invokes.any { it.descriptor == COPY_OF } }
        val callers = makers.count { m ->
            m.invokes.any { it.declaredClassName == m.declaredClassName && it.descriptor != m.descriptor && EmojiShapes.isDrawableMaker(sig(it)) }
        }
        seen.found = makers.size
        seen.kept = copies.size
        seen.note = "$callers call a sibling maker"
        return copies
    }

    private fun ids(b: DexKitBridge, seen: Seen): List<MethodData> {
        val a = anchors(b)
        seen.found = a.loaders.size
        seen.kept = a.ids.size
        seen.note = "id list class ${a.idList?.name ?: "not found"}"
        return a.ids
    }

    /** From the methods the ids method calls, the ones [wanted] accepts. */
    private fun calledByIds(b: DexKitBridge, seen: Seen, wanted: (Anchors, MethodData, MethodData) -> Boolean): List<MethodData> {
        val a = anchors(b)
        val ids = a.ids.singleOrNull()
        if (ids == null) {
            seen.note = "the ids method is not one"
            return emptyList()
        }
        val calls = ids.invokes.filter { it.isMethod }.distinctBy { it.descriptor }
        val kept = calls.filter { wanted(a, ids, it) }
        seen.found = calls.size
        seen.kept = kept.size
        return kept
    }

    /** The code point walker: the subclass of the lookup's walker type that is built from text. */
    private fun walkers(b: DexKitBridge, seen: Seen): List<ClassData> {
        val ids = anchors(b).ids.singleOrNull()
        if (ids == null) {
            seen.note = "the ids method is not one"
            return emptyList()
        }
        val subs = b.findClass(FindClass.create().matcher(ClassMatcher.create().superClass(ids.paramTypeNames[1]))).toList()
        val kept = subs.filter { c -> c.methods.any { it.isConstructor && EmojiShapes.isWalkerConstructor(it.paramTypeNames) } }
        seen.found = subs.size
        seen.kept = kept.size
        return kept
    }

    /** The animated provider's method the single-emoji row calls, found through the row's own getter for the provider. */
    private fun animated(b: DexKitBridge, seen: Seen): List<MethodData> {
        val rows = anchored(b, ANIMATED_STRING)
        val kept = rows.flatMap { providerCalls(it) }
        seen.found = rows.size
        seen.kept = kept.size
        return kept
    }

    private fun providerCalls(row: MethodData): List<MethodData> {
        val getter = row.declaredClass?.methods?.singleOrNull { it.isMethod && it.name == PROVIDER_GETTER && it.paramCount == 0 }
        val provider = getter?.returnTypeName ?: return emptyList()
        return row.invokes.filter { it.isMethod && EmojiShapes.isAnimated(it.declaredClassName, sig(it), provider) }.distinctBy { it.descriptor }
    }

    /** WhatsApp's text span for an emoji: the class whose constructor takes a context, the line's font metrics, the picture and its text. */
    private fun spans(b: DexKitBridge, seen: Seen): List<ClassData> {
        val made = b.findMethod(FindMethod.create().matcher(MethodMatcher.create().name("<init>").paramTypes(*SPAN_PARAMS))).toList()
        val kept = made.filter { it.isConstructor && EmojiShapes.isSpanConstructor(it.paramTypeNames) }.mapNotNull { it.declaredClass }.distinctBy { it.name }
        seen.found = made.size
        seen.kept = kept.size
        return kept
    }

    /** The big emoji row: the class whose own method logs the animated emoji failure. */
    private fun rows(b: DexKitBridge, seen: Seen): List<ClassData> {
        val logs = anchored(b, ANIMATED_STRING)
        val kept = logs.mapNotNull { it.declaredClass }.distinctBy { it.name }
        seen.found = logs.size
        seen.kept = kept.size
        return kept
    }

    // ── What the answers lead to, by reflection ──

    /** The id list's one array of picture numbers. */
    private fun picturesField(idList: Class<*>): Field? =
        idList.declaredFields.singleOrNull { !Modifier.isStatic(it.modifiers) && it.type == IntArray::class.java }?.apply { isAccessible = true }

    /** The one field of a picture source that holds the loader, which the map build needs for WhatsApp's swaps. */
    private fun loaderField(source: Class<*>, loader: Class<*>?): Field? {
        if (loader == null) return null
        return source.declaredFields.singleOrNull { !Modifier.isStatic(it.modifiers) && it.type == loader }?.apply { isAccessible = true }
    }

    /** The provider's static loader, which every animation passes through on its way into WhatsApp's cache. */
    private fun lottieLoader(provider: Method): Method? {
        val owner = provider.declaringClass
        return owner.declaredMethods.filter { EmojiShapes.isLottieLoader(sig(it), owner.name, provider.returnType.name) }
            .singleOrNull()?.apply { isAccessible = true }
    }

    /** WhatsApp's lookup for the map build, or null when a part is missing or the parts do not fit together. */
    private fun lookupOf(code: Code, idList: Class<*>?, pictures: Field?): EmojiSetRuntime.Lookup? {
        val lookup = code.lookup ?: return null
        val decode = code.decode ?: return null
        val walker = code.walker ?: return null
        if (idList == null || pictures == null) {
            HookLog.skip("$RESOLVE/fit", "the id list has no array of picture numbers, so the set cannot be mapped")
            return null
        }
        val fits = decode.returnType == idList && lookup.parameterTypes.size == 2 && lookup.parameterTypes[0].isAssignableFrom(walker) &&
            (code.ids == null || code.ids.returnType == idList)
        if (!fits) {
            HookLog.skip("$RESOLVE/fit", "the lookup, the decoder and the walker do not fit together, so the set cannot be mapped")
            return null
        }
        val make = runCatching { walker.getDeclaredConstructor(CharSequence::class.java).apply { isAccessible = true } }.getOrNull() ?: run {
            HookLog.skip("$RESOLVE/fit", "the walker cannot be made from text, so the set cannot be mapped")
            return null
        }
        return EmojiSetRuntime.Lookup(make, lookup, decode, pictures, code.ids)
    }

    // ── The hooks ──

    private fun hookAll(app: Application, code: Code, pictures: Field?) {
        val loader = code.compose?.declaringClass ?: code.ids?.parameterTypes?.getOrNull(0)
        val sourceType = code.compose?.parameterTypes?.getOrNull(2)
        var placed = 0
        code.source?.let { m ->
            if (fitsSource(m, sourceType, SOURCE) && hook(m, SourceHook(EmojiSetFile.SMALL, SOURCE, loaderField(m.declaringClass, loader), true), SOURCE)) placed++
        } ?: HookLog.skip(SOURCE, "WhatsApp's archive source is unresolved, so one-picture emoji stay WhatsApp's")
        code.highres?.let { m ->
            if (fitsSource(m, sourceType, HIGHRES) && hook(m, SourceHook(EmojiSetFile.LARGE, HIGHRES, loaderField(m.declaringClass, loader), false), HIGHRES)) placed++
        } ?: HookLog.skip(HIGHRES, "WhatsApp's high-res source is unresolved, so big emoji keep WhatsApp's own large pictures where it has them")
        val compose = code.compose
        if (compose == null || pictures == null) {
            HookLog.skip(COMPOSE, "the composer or its id list is unresolved, so multi-person emoji stay WhatsApp's")
        } else if (hook(compose, ComposeHook(pictures, code.source?.declaringClass, code.highres?.declaringClass), COMPOSE)) {
            placed++
        }
        if (placed == 0) {
            HookLog.skip(SET, "no picture hook could be placed, so WhatsApp's own emoji stay")
            EmojiSetRuntime.stop()
            return
        }
        val provider = code.animated
        val loaderOfLottie = provider?.let { lottieLoader(it) }
        if (loaderOfLottie == null) {
            HookLog.skip(ANIMATED, "WhatsApp's animation loader is unresolved, so its animated emoji still play")
        } else {
            hook(loaderOfLottie, AnimatedHook(), ANIMATED)
        }
        try {
            EmojiSizing.install(app, code.compose, code.span, code.row)
        } catch (t: Throwable) {
            HookLog.fail("emoji/size", t)
        }
    }

    /** A source is hooked only while the composer's own parameter type says it is one of the loader's sources. */
    private fun fitsSource(m: Method, sourceType: Class<*>?, name: String): Boolean {
        if (sourceType == null || sourceType.isAssignableFrom(m.declaringClass)) return true
        HookLog.skip(name, "${m.declaringClass.name} is not a source the composer takes, so it is left alone")
        return false
    }

    private fun hook(m: Method, hook: XC_MethodHook, name: String): Boolean = try {
        XposedBridge.hookMethod(m, hook)
        HookLog.arm(name, "${m.declaringClass.name}#${m.name}")
        true
    } catch (t: Throwable) {
        HookLog.fail(name, t)
        false
    }

    /** Before a picture source: the set's picture for a number the map has, a new bitmap each time; any other number reads WhatsApp's own. */
    private class SourceHook(private val size: Int, private val name: String, private val loaderField: Field?, private val timesStock: Boolean) : XC_MethodHook() {

        override fun beforeHookedMethod(param: MethodHookParam) {
            try {
                if (!EmojiSetRuntime.wasAsked) EmojiSetRuntime.ask(loaderField?.get(param.thisObject))
                val picture = param.args[0] as? Int ?: return
                val set = EmojiSetRuntime.live()
                val entry = set?.table?.single(picture) ?: EmojiMap.NONE
                if (set == null || entry == EmojiMap.NONE) {
                    if (timesStock) started.get()!![0] = SystemClock.elapsedRealtimeNanos()
                    return
                }
                val bitmap = EmojiSetRuntime.picture(set, entry, size) ?: return
                param.result = bitmap
                EmojiSizing.answered(bitmap)
                if (HookLog.isHit(name)) HookLog.hit(name) else HookLog.hit(name, "picture $picture at $size px")
            } catch (t: Throwable) {
                EmojiSetRuntime.failed(name, t)
            }
        }

        override fun afterHookedMethod(param: MethodHookParam) {
            if (!timesStock) return
            try {
                val mark = started.get()!!
                val began = mark[0]
                if (began == 0L) return
                mark[0] = 0L
                if (param.result is Bitmap) EmojiSetRuntime.stockRead(SystemClock.elapsedRealtimeNanos() - began)
            } catch (_: Throwable) {
                // A timing line is never worth a failure count.
            }
        }

        /** When WhatsApp's own read began on this thread, for the after-hook's timing line; 0 while none is running. */
        private val started = ThreadLocal.withInitial { LongArray(1) }
    }

    /** Before the composer: a multi-person emoji the set has whole, as one picture at the size the source asks for; everything else is WhatsApp's own work. */
    private class ComposeHook(private val pictures: Field, private val archive: Class<*>?, private val highres: Class<*>?) : XC_MethodHook() {

        override fun beforeHookedMethod(param: MethodHookParam) {
            try {
                if (!EmojiSetRuntime.wasAsked) EmojiSetRuntime.ask(param.thisObject)
                val list = param.args[3] ?: return
                val ids = pictures.get(list) as? IntArray ?: return
                if (ids.size < 2) return
                val size = EmojiMap.sizeFor(param.args[2]?.javaClass, archive, highres, EmojiSetFile.SMALL, EmojiSetFile.LARGE)
                if (size == EmojiMap.PASS) return
                val set = EmojiSetRuntime.live() ?: return
                val entry = set.table.composed(ids)
                if (entry == EmojiMap.NONE) return
                val res = param.args[0] as? Resources ?: return
                val bitmap = EmojiSetRuntime.picture(set, entry, size) ?: return
                param.result = if (EmojiSizing.sizing) SetPicture(res, bitmap, EmojiSetRuntime.shapeOf(bitmap)) else BitmapDrawable(res, bitmap)
                if (HookLog.isHit(COMPOSE)) HookLog.hit(COMPOSE) else HookLog.hit(COMPOSE, "pictures ${ids.joinToString("+")} at $size px")
            } catch (t: Throwable) {
                EmojiSetRuntime.failed(COMPOSE, t)
            }
        }
    }

    /** Before WhatsApp's animation loader: none for an emoji the set draws, so it takes WhatsApp's own path to the set's still picture; the rest animate. */
    private class AnimatedHook : XC_MethodHook() {

        override fun beforeHookedMethod(param: MethodHookParam) {
            if (!EmojiSetRuntime.active) return
            val text = param.args.getOrNull(2) as? String
            val still = EmojiSetRuntime.keepsStill(text)
            if (still == false) {
                if (HookLog.isHit(ANIMATED_PLAYS)) HookLog.hit(ANIMATED_PLAYS) else HookLog.hit(ANIMATED_PLAYS, "WhatsApp's own animation of $text plays, as the set has no picture of it")
                return
            }
            param.result = null
            if (still == null) {
                if (HookLog.isHit(ANIMATED_EARLY)) HookLog.hit(ANIMATED_EARLY) else HookLog.hit(ANIMATED_EARLY, "the still picture of $text, as the set could not answer yet")
                return
            }
            if (HookLog.isHit(ANIMATED)) HookLog.hit(ANIMATED) else HookLog.hit(ANIMATED, "the still picture in place of the animation of $text")
        }
    }
}
