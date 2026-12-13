// Structural resolution of WhatsApp's obfuscated names via DexKit, with a self-healing name cache.
// Obfuscated names must be spelled as ART sees them, never jadx's C-prefixed display form.
package com.wathemer.app.hooks.dexkit

import android.app.Application
import android.content.Context
import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.drawable.NinePatchDrawable
import android.text.TextPaint
import android.text.style.ReplacementSpan
import de.robv.android.xposed.XposedBridge
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.matchers.ClassMatcher
import org.luckypray.dexkit.query.matchers.MethodMatcher
import org.luckypray.dexkit.result.ClassData
import org.luckypray.dexkit.result.MethodData

private const val TAG = "WaThemer.Deob"

object Deobfuscator {

    @Volatile private var bridge: DexKitBridge? = null
    private val cache = DeobfuscatorCache()
    private var app: Application? = null

    private fun dlog(m: String) { XposedBridge.log("$TAG: $m") }

    /** Loaded with the first bridge, so a warm cache never maps the library. */
    private var libraryLoaded = false

    @Volatile private var cacheLoaded = false

    /** Load the name cache; separate from [ensureBridge] so a warm cache never pays to open DexKit. */
    @Synchronized
    fun ensureCache(application: Application) {
        if (cacheLoaded) return
        cacheLoaded = true
        app = application
        cache.load(application)
    }

    /** Opens the bridge at most once per process; private, so only a resolver's own cache miss ever opens it. */
    @Synchronized
    private fun ensureBridge(application: Application): Boolean {
        ensureCache(application)
        if (bridge != null) return true
        if (!libraryLoaded) {
            libraryLoaded = true
            runCatching { System.loadLibrary("dexkit") }
                .onFailure { dlog("failed to load libdexkit: $it") }
        }
        val path = application.applicationInfo.sourceDir
        return runCatching {
            bridge = DexKitBridge.create(path)
            dlog("DexKitBridge opened on $path")
            true
        }.getOrElse {
            dlog("ensureBridge failed on $path: ${it.stackTraceToString()}")
            false
        }
    }

    /** Persist the cache; each installer calls this after its own loads. */
    fun saveCache() {
        app?.let { cache.save(it) }
    }

    /** What [key] holds for this WhatsApp build, read without opening DexKit; null when nothing is saved under it. */
    @Synchronized
    fun savedString(application: Application, key: String): String? {
        ensureCache(application)
        return cache.getString(key)
    }

    /** Saves [value] under [key] for this WhatsApp build and writes the cache to disk before returning, so it outlives a crash. */
    @Synchronized
    fun saveStringNow(application: Application, key: String, value: String) {
        ensureCache(application)
        cache.putString(key, value)
        cache.save(application, now = true)
    }

    /** Release the native dex index after install; nulled so [ensureBridge] can re-open if ever needed. */
    @Synchronized
    fun closeBridge() {
        val b = bridge ?: return
        bridge = null
        runCatching { b.close() }
            .onSuccess { dlog("DexKitBridge closed; native dex index released") }
            .onFailure { dlog("DexKitBridge close failed: $it") }
    }

    /** Null when no bridge is open; a resolver must then come back empty, never throw. */
    private fun bridgeOrNull(): DexKitBridge? = bridge

    // ── Bubble provider resolution ────────────────────────────────────────

    @Volatile private var bubbleProviderResolved = false
    private var bubbleProviderClass: Class<*>? = null
    private var bubbleDrawableMethod: Method? = null
    private var balloonDateDrawableMethod: Method? = null
    private var balloonBorderDrawableMethod: Method? = null
    private var balloonInsetMethod: Method? = null

    private var reactionsTrayClass: Class<*>? = null
    private var reactionsTrayResolved = false

    /** The reaction tray's class: the one LinearLayout whose code carries the tray's own id number. Idempotent. */
    @Synchronized
    fun loadReactionsTrayClass(application: Application, classLoader: ClassLoader, trayId: Int): Class<*>? {
        if (reactionsTrayResolved) return reactionsTrayClass
        reactionsTrayResolved = true
        ensureCache(application)
        cache.getString("reactions_tray_class")?.let { name ->
            try {
                val cls = Class.forName(name, false, classLoader)
                reactionsTrayClass = cls
                dlog("reactions tray via cache -> $name")
                return cls
            } catch (_: Throwable) {
                cache.remove("reactions_tray_class")
            }
        }
        // Only a cache miss opens DexKit, so a warm start never does.
        val bridge = (if (ensureBridge(application)) bridgeOrNull() else null) ?: run {
            dlog("reactions tray UNRESOLVED; DexKit bridge not open")
            return null
        }
        val hits = bridge.findMethod(
            FindMethod.create().matcher(MethodMatcher.create().addUsingNumber(trayId)),
        )
        for (h in hits) {
            val cls = runCatching { Class.forName(h.declaredClassName, false, classLoader) }.getOrNull() ?: continue
            if (!android.widget.LinearLayout::class.java.isAssignableFrom(cls)) continue
            reactionsTrayClass = cls
            cache.putString("reactions_tray_class", cls.name)
            dlog("reactions tray via id number -> ${cls.name}")
            return cls
        }
        dlog("reactions tray UNRESOLVED; ${hits.size} methods use the id, none on a LinearLayout")
        return null
    }

    /** Resolve the bubble provider class + 4 methods. Idempotent. */
    @Synchronized
    fun loadBubbleProviderClass(application: Application, classLoader: ClassLoader): Class<*>? {
        if (bubbleProviderResolved) return bubbleProviderClass
        bubbleProviderResolved = true

        ensureCache(application)
        // Self-healing: try cached name first.
        cache.getString("bubble_provider_class")?.let { name ->
            try {
                val cls = Class.forName(name, false, classLoader)
                bubbleProviderClass = cls
                resolveBubbleMethods(cls)
                dlog("bubble provider via cache -> $name")
                return cls
            } catch (_: Throwable) {
                cache.remove("bubble_provider_class")
            }
        }

        // Only a cache miss opens DexKit, so a warm start never does.
        val bridge = (if (ensureBridge(application)) bridgeOrNull() else null) ?: run {
            dlog("bubble provider UNRESOLVED; DexKit bridge not open")
            return null
        }

        val q1 = bridge.findMethod(
            FindMethod.create().matcher(
                MethodMatcher.create()
                    .addUsingString("Unreachable code: direction=")
                    .returnType(Drawable::class.java),
            ),
        )
        if (q1.isNotEmpty()) {
            val methodInstance = q1[0].getMethodInstance(classLoader).also { it.isAccessible = true }
            bubbleDrawableMethod = methodInstance
            val declaringClass = methodInstance.declaringClass
            bubbleProviderClass = declaringClass
            cache.putString("bubble_provider_class", declaringClass.name)
            resolveBubbleMethods(declaringClass)
            dlog("bubble provider via Drawable-anchor -> ${declaringClass.name}")
            return declaringClass
        }

        // Fallback: same anchor + returnType=Rect -> declaring class is still the provider.
        val q2 = bridge.findMethod(
            FindMethod.create().matcher(
                MethodMatcher.create()
                    .addUsingString("Unreachable code: direction=")
                    .returnType(Rect::class.java),
            ),
        )
        if (q2.isEmpty()) {
            dlog("bubble provider UNRESOLVED; both Drawable + Rect queries empty")
            return null
        }
        val declaringClass = q2[0].getMethodInstance(classLoader).declaringClass
        bubbleProviderClass = declaringClass
        cache.putString("bubble_provider_class", declaringClass.name)
        resolveBubbleMethods(declaringClass)
        dlog("bubble provider via Rect-fallback -> ${declaringClass.name}")
        return declaringClass
    }

    fun loadBubbleDrawableMethod(application: Application, classLoader: ClassLoader): Method? {
        loadBubbleProviderClass(application, classLoader)
        return bubbleDrawableMethod
    }

    fun loadBalloonDateDrawableMethod(application: Application, classLoader: ClassLoader): Method? {
        loadBubbleProviderClass(application, classLoader)
        return balloonDateDrawableMethod
    }

    fun loadBalloonBorderDrawableMethod(application: Application, classLoader: ClassLoader): Method? {
        loadBubbleProviderClass(application, classLoader)
        return balloonBorderDrawableMethod
    }

    /** The bubble content-inset method: WA reads text padding here, not from the drawable's getPadding. */
    fun loadBalloonInsetMethod(application: Application, classLoader: ClassLoader): Method? {
        loadBubbleProviderClass(application, classLoader)
        return balloonInsetMethod
    }

    /** Shape-pick the three Drawable methods and the Rect inset; the main painter is the max-arity (int,int,...) one. */
    private fun resolveBubbleMethods(clazz: Class<*>) {
        val intType = Int::class.javaPrimitiveType
        val drawableMethods = clazz.declaredMethods.filter { it.returnType == Drawable::class.java }

        if (bubbleDrawableMethod == null) {
            bubbleDrawableMethod = drawableMethods
                .filter { m ->
                    m.parameterCount >= 2 &&
                        m.parameterTypes[0] == intType &&
                        m.parameterTypes[1] == intType
                }
                .maxByOrNull { it.parameterCount }
                ?.also { it.isAccessible = true }
        }

        balloonDateDrawableMethod = drawableMethods.firstOrNull { m ->
            m.parameterCount == 1 &&
                m.parameterTypes[0] == intType &&
                m != bubbleDrawableMethod
        }?.also { it.isAccessible = true }

        // Arg 1 pinned: the direction is read from it, and a future 3-arg drawable method would otherwise match on count alone.
        balloonBorderDrawableMethod = drawableMethods.firstOrNull { m ->
            m.parameterCount == 3 &&
                m.parameterTypes[1] == intType &&
                m != bubbleDrawableMethod &&
                m != balloonDateDrawableMethod
        }?.also { it.isAccessible = true }

        balloonInsetMethod = clazz.declaredMethods.firstOrNull { m ->
            m.returnType == Rect::class.java &&
                m.parameterCount == 2 &&
                m.parameterTypes[0] == intType &&
                m.parameterTypes[1] == Boolean::class.javaPrimitiveType
        }?.also { it.isAccessible = true }

        dlog(
            "methods on ${clazz.name} -> " +
                "drawable=${bubbleDrawableMethod?.name} " +
                "date=${balloonDateDrawableMethod?.name} " +
                "border=${balloonBorderDrawableMethod?.name} " +
                "inset=${balloonInsetMethod?.name}",
        )
    }

    // ── Bubble leaf builders (DynamicBubbleProvider) ──────────────────────

    private const val BUBBLE_LEAF_CACHE_KEY = "bubble_leaf_class"

    @Volatile private var bubbleLeafResolved = false
    private var bubbleTailedBuilder: Method? = null
    private var bubbleExtBuilder: Method? = null

    /** Resolve the two leaf nine-patch builders; the static NinePatchDrawable(Paint, ...) anchor is unique app-wide. */
    @Synchronized
    fun loadBubbleLeafBuilders(application: Application, classLoader: ClassLoader): Pair<Method?, Method?> {
        if (bubbleLeafResolved) return bubbleTailedBuilder to bubbleExtBuilder
        bubbleLeafResolved = true

        ensureCache(application)
        cache.getString(BUBBLE_LEAF_CACHE_KEY)?.let { name ->
            val cls = runCatching { Class.forName(name, false, classLoader) }.getOrNull()
            if (cls != null && pickBubbleLeafMethods(cls)) {
                dlog("bubble leaf builders via cache -> $name")
                return bubbleTailedBuilder to bubbleExtBuilder
            }
            cache.remove(BUBBLE_LEAF_CACHE_KEY)
        }

        if (ensureBridge(application)) {
            val bridge = bridgeOrNull()
            val hits = if (bridge == null) null else runCatching {
                bridge.findMethod(
                    FindMethod.create().matcher(
                        MethodMatcher.create().returnType(NinePatchDrawable::class.java),
                    ),
                )
            }.getOrElse {
                dlog("bubble leaf query threw: ${it.stackTraceToString()}")
                null
            }
            val owners = hits.orEmpty()
                .mapNotNull { runCatching { it.getMethodInstance(classLoader) }.getOrNull() }
                .filter {
                    Modifier.isStatic(it.modifiers) &&
                        it.parameterTypes.firstOrNull() == Paint::class.java
                }
                .map { it.declaringClass }
                .distinct()
            when {
                owners.isEmpty() -> dlog("bubble leaf builders UNRESOLVED; no NinePatchDrawable(Paint, ...) statics")
                owners.size > 1 ->
                    dlog("bubble leaf builders AMBIGUOUS: ${owners.size} owners ${owners.map { it.name }}")
                else -> {
                    val cls = owners[0]
                    if (pickBubbleLeafMethods(cls)) {
                        cache.putString(BUBBLE_LEAF_CACHE_KEY, cls.name)
                        dlog("bubble leaf builders via DexKit -> ${cls.name}")
                    } else {
                        dlog("bubble leaf shape-pick failed on ${cls.name}")
                    }
                }
            }
        }
        return bubbleTailedBuilder to bubbleExtBuilder
    }

    /** The two builders differ only in arity; the tail-less one carries an extra tag argument. */
    private fun pickBubbleLeafMethods(clazz: Class<*>): Boolean {
        val intType = Int::class.javaPrimitiveType
        val boolType = Boolean::class.javaPrimitiveType
        val candidates = clazz.declaredMethods.filter { m ->
            m.returnType == NinePatchDrawable::class.java &&
                Modifier.isStatic(m.modifiers) &&
                m.parameterTypes.firstOrNull() == Paint::class.java
        }
        bubbleTailedBuilder = candidates.firstOrNull { m ->
            m.parameterCount == 4 &&
                m.parameterTypes[2] == intType && m.parameterTypes[3] == boolType
        }?.apply { isAccessible = true }
        bubbleExtBuilder = candidates.firstOrNull { m ->
            m.parameterCount == 5 &&
                m.parameterTypes[3] == intType && m.parameterTypes[4] == boolType
        }?.apply { isAccessible = true }
        dlog(
            "bubble leaf pick on ${clazz.name} -> tailed=${bubbleTailedBuilder?.name} " +
                "ext=${bubbleExtBuilder?.name} (of ${candidates.size} candidates)",
        )
        return bubbleTailedBuilder != null && bubbleExtBuilder != null
    }

    // ── Clickable-link span resolution ────────────────────────────────────

    private const val LINK_SPAN_CACHE_KEY = "link_span_class"
    private const val UPDATE_DRAW_STATE = "updateDrawState"
    private const val LINK_COLOR_FIELD = "linkColor"

    /** Last-resort names, spelled as ART sees them, never jadx's C-prefixed form; neither declares updateDrawState on current builds. */
    private val LEGACY_LINK_SPAN_NAMES = listOf(
        "X.17S",   // the build before the bridge
        "X.1hK",   // the build before that
    )

    @Volatile private var linkSpanResolved = false
    private var linkSpanMethod: Method? = null

    /** Resolve updateDrawState on the span base only (subclass overrides keep their styling); all three anchor parts are needed. */
    @Synchronized
    fun loadLinkSpanDrawStateMethod(application: Application, classLoader: ClassLoader): Method? {
        if (linkSpanResolved) return linkSpanMethod
        linkSpanResolved = true

        // Cheap path first: a warm cache resolves without ever opening DexKit.
        ensureCache(application)
        cache.getString(LINK_SPAN_CACHE_KEY)?.let { name ->
            val cached = loadDrawStateMethod(name, classLoader)
            if (cached != null) {
                linkSpanMethod = cached
                dlog("link span via cache -> $name")
                return cached
            }
            // Stale name from a previous WA build. Drop it and re-run the query.
            cache.remove(LINK_SPAN_CACHE_KEY)
        }

        if (ensureBridge(application)) {
            val resolved = queryLinkSpanMethod(classLoader)
            if (resolved != null) {
                linkSpanMethod = resolved
                cache.putString(LINK_SPAN_CACHE_KEY, resolved.declaringClass.name)
                dlog("link span via DexKit -> ${resolved.declaringClass.name}")
                return resolved
            }
        }

        for (name in LEGACY_LINK_SPAN_NAMES) {
            val legacy = loadDrawStateMethod(name, classLoader) ?: continue
            linkSpanMethod = legacy
            cache.putString(LINK_SPAN_CACHE_KEY, name)
            dlog("link span via legacy name -> $name")
            return legacy
        }

        dlog("link span UNRESOLVED (query + ${LEGACY_LINK_SPAN_NAMES.size} legacy names all missed)")
        return null
    }

    /** Two-stage on purpose: keep the linkColor check as a post-filter; an addUsingField matcher can fail silently. */
    private fun queryLinkSpanMethod(classLoader: ClassLoader): Method? {
        val bridge = bridgeOrNull() ?: return null
        val hits = runCatching {
            bridge.findMethod(
                FindMethod.create().matcher(
                    MethodMatcher.create()
                        .name(UPDATE_DRAW_STATE)
                        .paramTypes(TextPaint::class.java)
                        .returnType(Void.TYPE)
                        .declaredClass(
                            ClassMatcher.create()
                                .superClass("android.text.style.MetricAffectingSpan"),
                        ),
                ),
            )
        }.getOrElse {
            dlog("link span query threw: ${it.stackTraceToString()}")
            return null
        }
        if (hits.isEmpty()) {
            dlog("link span stage-1 query matched nothing")
            return null
        }
        val narrowed = hits.filter { m ->
            runCatching {
                m.usingFields.any { uf ->
                    val f = uf.field
                    // Check both: the aar exposes name and fieldName with no guarantee which is the bare identifier.
                    f.fieldName == LINK_COLOR_FIELD || f.name == LINK_COLOR_FIELD
                }
            }.getOrDefault(false)
        }
        if (narrowed.isEmpty()) {
            dlog("link span stage-2 filter rejected all ${hits.size} hits (no $LINK_COLOR_FIELD read)")
            return null
        }
        if (narrowed.size > 1) {
            // Ambiguous: bail to the legacy ladder rather than silently picking wrong.
            dlog("link span AMBIGUOUS: ${narrowed.size} candidates ${narrowed.map { it.declaredClassName }}")
            return null
        }
        return runCatching {
            narrowed[0].getMethodInstance(classLoader).apply { isAccessible = true }
        }.getOrElse {
            dlog("link span getMethodInstance(${narrowed[0].declaredClassName}) failed: $it")
            null
        }
    }

    /** `<class>.updateDrawState(TextPaint)` by class name, or null if either is absent. */
    private fun loadDrawStateMethod(className: String, classLoader: ClassLoader): Method? =
        runCatching {
            Class.forName(className, false, classLoader)
                .getDeclaredMethod(UPDATE_DRAW_STATE, TextPaint::class.java)
                .apply { isAccessible = true }
        }.getOrNull()

    // ── Chat list receipt drawables ───────────────────────────────────────

    private const val TICK_TINTED_CACHE_KEY = "tick_tinted_method"
    private const val TICK_CACHED_CACHE_KEY = "tick_cached_method"

    @Volatile private var chatListTickResolved = false
    private var tickTintedMethod: Method? = null
    private var tickCachedMethod: Method? = null

    /** The chat list's tinted-icon helper and cached double-tick builder, both called by the one Drawable method naming the single tick's id. Idempotent. */
    @Synchronized
    fun loadChatListTickMethods(
        application: Application,
        classLoader: ClassLoader,
        serverReceiveId: Int,
        clientId: Int,
    ): Pair<Method?, Method?> {
        if (chatListTickResolved) return tickTintedMethod to tickCachedMethod
        chatListTickResolved = true

        ensureCache(application)
        tickTintedMethod = cachedStaticMethod(TICK_TINTED_CACHE_KEY, classLoader)
        tickCachedMethod = cachedStaticMethod(TICK_CACHED_CACHE_KEY, classLoader)
        if (tickTintedMethod != null && tickCachedMethod != null) {
            dlog("chat list tick builders via cache")
            return tickTintedMethod to tickCachedMethod
        }

        val bridge = (if (ensureBridge(application)) bridgeOrNull() else null) ?: run {
            dlog("chat list tick builders UNRESOLVED; DexKit bridge not open")
            return tickTintedMethod to tickCachedMethod
        }
        val choosers = runCatching {
            bridge.findMethod(
                FindMethod.create().matcher(
                    MethodMatcher.create().addUsingNumber(serverReceiveId).returnType(Drawable::class.java),
                ),
            )
        }.getOrElse {
            dlog("chat list tick query threw: ${it.stackTraceToString()}")
            null
        }.orEmpty()
        if (choosers.size != 1) {
            dlog(
                "chat list tick chooser " +
                    if (choosers.isEmpty()) "UNRESOLVED; nothing returns a Drawable using the single tick's id"
                    else "AMBIGUOUS: ${choosers.map { it.declaredClassName + "." + it.name }}",
            )
            return tickTintedMethod to tickCachedMethod
        }
        val invokes = runCatching { choosers[0].invokes }.getOrElse {
            dlog("chat list tick invokes threw: $it")
            null
        }.orEmpty()
        val contextName = Context::class.java.name
        for (m in invokes) {
            if (!Modifier.isStatic(m.modifiers) || m.returnTypeName != Drawable::class.java.name) continue
            val params = m.paramTypeNames
            if (params.size != 3 || params[0] != contextName || params[2] != "int") continue
            val inst = runCatching { m.getMethodInstance(classLoader).apply { isAccessible = true } }.getOrNull() ?: continue
            val spec = "${inst.declaringClass.name}#${inst.name}"
            if (params[1] == "int") {
                if (tickTintedMethod == null) { tickTintedMethod = inst; cache.putString(TICK_TINTED_CACHE_KEY, spec) }
            } else if (tickCachedMethod == null) {
                tickCachedMethod = inst; cache.putString(TICK_CACHED_CACHE_KEY, spec)
            }
        }
        // The cached builder also names the double tick's id itself, so it can be found alone if the walk missed it.
        if (tickCachedMethod == null) {
            val direct = runCatching {
                bridge.findMethod(
                    FindMethod.create().matcher(
                        MethodMatcher.create().addUsingNumber(clientId).returnType(Drawable::class.java).paramCount(3),
                    ),
                )
            }.getOrNull().orEmpty()
            if (direct.size == 1) {
                tickCachedMethod = runCatching { direct[0].getMethodInstance(classLoader).apply { isAccessible = true } }.getOrNull()
                tickCachedMethod?.let { cache.putString(TICK_CACHED_CACHE_KEY, "${it.declaringClass.name}#${it.name}") }
            }
        }
        dlog(
            "chat list tick builders via DexKit -> tinted=${tickTintedMethod?.let { it.declaringClass.name + "." + it.name }} " +
                "cached=${tickCachedMethod?.let { it.declaringClass.name + "." + it.name }}",
        )
        return tickTintedMethod to tickCachedMethod
    }

    // ── The server settings' number getter and the home tab list ──────────

    private const val SETTING_INT_CACHE_KEY = "setting_int_class"

    private var settingIntResolved = false
    private var settingIntMethod: Method? = null

    /** WhatsApp's server-setting number getter: in the class whose code says "Unknown IntField", its one public int-to-int method. Idempotent. */
    @Synchronized
    fun loadSettingIntGetter(application: Application, classLoader: ClassLoader): Method? {
        if (settingIntResolved) return settingIntMethod
        settingIntResolved = true
        ensureCache(application)
        cache.getString(SETTING_INT_CACHE_KEY)?.let { name ->
            val m = runCatching { settingIntGetterOf(Class.forName(name, false, classLoader)) }.getOrNull()
            if (m != null) {
                settingIntMethod = m
                dlog("setting int getter via cache -> $name#${m.name}")
                return m
            }
            cache.remove(SETTING_INT_CACHE_KEY)
        }
        // Only a cache miss opens DexKit, so a warm start never does.
        val bridge = (if (ensureBridge(application)) bridgeOrNull() else null) ?: run {
            dlog("setting int getter UNRESOLVED; DexKit bridge not open")
            return null
        }
        val hits = bridge.findMethod(
            FindMethod.create().matcher(MethodMatcher.create().addUsingString("Unknown IntField")),
        )
        for (h in hits) {
            val cls = runCatching { Class.forName(h.declaredClassName, false, classLoader) }.getOrNull() ?: continue
            val m = settingIntGetterOf(cls) ?: continue
            settingIntMethod = m
            cache.putString(SETTING_INT_CACHE_KEY, cls.name)
            dlog("setting int getter via string -> ${cls.name}#${m.name}")
            return m
        }
        dlog("setting int getter UNRESOLVED; ${hits.size} methods carry the string")
        return null
    }

    private const val TAB_LIST_CACHE_KEY = "tab_list_method"

    private var tabListResolved = false
    private var tabListMethod: Method? = null

    /** WhatsApp's home tab list: the one method taking nothing and returning an ArrayList that uses the chats, updates and calls tab ids. Idempotent. */
    @Synchronized
    fun loadTabListMethod(application: Application, classLoader: ClassLoader): Method? {
        if (tabListResolved) return tabListMethod
        tabListResolved = true
        ensureCache(application)
        cache.getString(TAB_LIST_CACHE_KEY)?.let { spec ->
            val parts = spec.split('#')
            val m = if (parts.size != 2) null else runCatching {
                tabListOf(Class.forName(parts[0], false, classLoader).getDeclaredMethod(parts[1]))
            }.getOrNull()
            if (m != null) {
                tabListMethod = m
                dlog("tab list via cache -> $spec")
                return m
            }
            cache.remove(TAB_LIST_CACHE_KEY)
        }
        // Only a cache miss opens DexKit, so a warm start never does.
        val bridge = (if (ensureBridge(application)) bridgeOrNull() else null) ?: run {
            dlog("tab list UNRESOLVED; DexKit bridge not open")
            return null
        }
        val hits = bridge.findMethod(
            FindMethod.create().matcher(
                MethodMatcher.create()
                    .returnType(java.util.ArrayList::class.java)
                    .addUsingNumber(200)
                    .addUsingNumber(300)
                    .addUsingNumber(400),
            ),
        ).mapNotNull { h -> runCatching { tabListOf(h.getMethodInstance(classLoader)) }.getOrNull() }
        // Exactly one, or nothing: a second candidate means the shape moved, and a wrong hook reorders the wrong list.
        val m = hits.singleOrNull() ?: run {
            dlog("tab list UNRESOLVED; ${hits.size} candidates")
            return null
        }
        tabListMethod = m
        cache.putString(TAB_LIST_CACHE_KEY, "${m.declaringClass.name}#${m.name}")
        dlog("tab list via numbers -> ${m.declaringClass.name}#${m.name}")
        return m
    }

    /** [m] when it takes nothing and returns an ArrayList, as the tab list does. */
    private fun tabListOf(m: Method): Method? =
        m.takeIf { it.parameterTypes.isEmpty() && it.returnType == java.util.ArrayList::class.java && !Modifier.isStatic(it.modifiers) }

    // ── The group mention pill ───────────────────────────────────────────

    // The query's version is in the key, so a changed query never trusts an old answer.
    private const val MENTION_PILL_CACHE_KEY = "mention_pill_class_v1"
    private const val ROUND_RECT = "Landroid/graphics/Canvas;->drawRoundRect(Landroid/graphics/RectF;FFLandroid/graphics/Paint;)V"
    private const val LAYOUT_DRAW = "Landroid/text/Layout;->draw(Landroid/graphics/Canvas;)V"

    private var mentionPillResolved = false
    private var mentionPillDraw: Method? = null

    /** The group mention pill's draw: the one ReplacementSpan draw that rounds a rect and draws a Layout, on a (Resources, _, _, CharSequence) span. Idempotent. */
    @Synchronized
    fun loadMentionPillDrawMethod(application: Application, classLoader: ClassLoader): Method? {
        if (mentionPillResolved) return mentionPillDraw
        mentionPillResolved = true
        ensureCache(application)
        cache.getString(MENTION_PILL_CACHE_KEY)?.let { name ->
            // Empty: this WhatsApp build was searched and has no pill, so DexKit stays shut.
            if (name.isEmpty()) {
                dlog("mention pill absent on this WhatsApp (cached)")
                return null
            }
            val m = runCatching { pillDrawOf(Class.forName(name, false, classLoader)) }.getOrNull()
            if (m != null) {
                mentionPillDraw = m
                dlog("mention pill via cache -> $name")
                return m
            }
            cache.remove(MENTION_PILL_CACHE_KEY)
        }
        // Only a cache miss opens DexKit, so a warm start never does.
        val bridge = (if (ensureBridge(application)) bridgeOrNull() else null) ?: run {
            dlog("mention pill UNRESOLVED; DexKit bridge not open")
            return null
        }
        val hits = runCatching {
            bridge.findMethod(
                FindMethod.create().matcher(
                    MethodMatcher.create()
                        .name("draw")
                        .declaredClass(ClassMatcher.create().superClass("android.text.style.ReplacementSpan")),
                ),
            )
        }.getOrElse {
            dlog("mention pill query threw: ${it.stackTraceToString()}")
            return null
        }
        // The shape decides; the calls only break a tie, so a DexKit that lists no framework calls still resolves it.
        val shaped = hits.mapNotNull { h ->
            runCatching { pillDrawOf(Class.forName(h.declaredClassName, false, classLoader)) }.getOrNull()?.let { m -> h to m }
        }
        val picked = if (shaped.size <= 1) shaped else shaped.filter { (h, _) ->
            runCatching { h.invokes.map { it.descriptor }.let { ROUND_RECT in it && LAYOUT_DRAW in it } }
                .onFailure { dlog("mention pill: invokes of ${h.declaredClassName} threw: $it") }
                .getOrDefault(false)
        }
        // Exactly one, or nothing: a second candidate means the shape moved.
        val m = picked.singleOrNull()?.second ?: run {
            dlog("mention pill UNRESOLVED; ${picked.size} candidates of ${hits.size} ReplacementSpan draws")
            cache.putString(MENTION_PILL_CACHE_KEY, "")
            return null
        }
        mentionPillDraw = m
        cache.putString(MENTION_PILL_CACHE_KEY, m.declaringClass.name)
        dlog("mention pill via DexKit -> ${m.declaringClass.name}")
        return m
    }

    /** [cls]'s own draw when it is a ReplacementSpan built from (Resources, _, _, CharSequence), as the pill is. */
    private fun pillDrawOf(cls: Class<*>): Method? {
        if (!ReplacementSpan::class.java.isAssignableFrom(cls)) return null
        val shaped = cls.declaredConstructors.any { c ->
            val p = c.parameterTypes
            p.size == 4 && p[0] == Resources::class.java && p[3] == CharSequence::class.java
        }
        if (!shaped) return null
        val int = Int::class.javaPrimitiveType
        return cls.getDeclaredMethod(
            "draw", Canvas::class.java, CharSequence::class.java, int, int, Float::class.javaPrimitiveType, int, int, int, Paint::class.java,
        ).apply { isAccessible = true }
    }

    /** The class's one public instance method taking and returning an int; two or more leaves it unresolved. */
    private fun settingIntGetterOf(cls: Class<*>): Method? =
        cls.declaredMethods.singleOrNull { m ->
            Modifier.isPublic(m.modifiers) && !Modifier.isStatic(m.modifiers) &&
                m.returnType == Int::class.javaPrimitiveType &&
                m.parameterTypes.size == 1 && m.parameterTypes[0] == Int::class.javaPrimitiveType
        }

    /** `class#name` from the cache back to that class's one static three-parameter method of the name, else the key is dropped. */
    private fun cachedStaticMethod(key: String, classLoader: ClassLoader): Method? {
        val spec = cache.getString(key) ?: return null
        val parts = spec.split('#')
        val m = if (parts.size != 2) null else runCatching {
            Class.forName(parts[0], false, classLoader).declaredMethods.singleOrNull {
                it.name == parts[1] && it.parameterCount == 3 && Modifier.isStatic(it.modifiers)
            }
        }.getOrNull()
        if (m == null) cache.remove(key) else m.isAccessible = true
        return m
    }

    // ── One method by a query, for the Customize Screens installers ──

    private val uniqueMethods = HashMap<String, Method?>()

    /** The single method [query] finds, remembered under [key] per WhatsApp build; null when it finds none or several. Idempotent per key. */
    @Synchronized
    fun loadUniqueMethod(application: Application, classLoader: ClassLoader, key: String, query: (DexKitBridge) -> List<MethodData>): Method? {
        if (uniqueMethods.containsKey(key)) return uniqueMethods[key]
        ensureCache(application)
        cache.getString(key)?.let { saved ->
            // Empty: this build was searched and has no single match, so DexKit stays shut.
            if (saved.isEmpty()) {
                uniqueMethods[key] = null
                return null
            }
            val m = runCatching { methodFromSaved(saved, classLoader) }.getOrNull()
            if (m != null) {
                uniqueMethods[key] = m
                dlog("$key via cache -> $saved")
                return m
            }
            cache.remove(key)
        }
        val bridge = (if (ensureBridge(application)) bridgeOrNull() else null) ?: run {
            dlog("$key UNRESOLVED; DexKit bridge not open")
            uniqueMethods[key] = null
            return null
        }
        val hits = runCatching { query(bridge) }.onFailure { dlog("$key query threw: $it") }.getOrNull()
        val m = hits?.singleOrNull()?.let { h -> runCatching { h.getMethodInstance(classLoader) }.getOrNull() }
        if (m == null) {
            dlog("$key UNRESOLVED; " + (hits?.let { "${it.size} hits" } ?: "query threw"))
            // Remember only a clean miss for the build; a query that threw may pass next launch.
            if (hits != null && hits.size != 1) cache.putString(key, "")
            uniqueMethods[key] = null
            return null
        }
        m.isAccessible = true
        val saved = m.declaringClass.name + "#" + m.name + "#" + m.parameterTypes.joinToString(",") { it.name }
        cache.putString(key, saved)
        uniqueMethods[key] = m
        dlog("$key via DexKit -> $saved")
        return m
    }

    /** "class#name#param,param" back to the method; null when it is malformed or the method is absent, and a missing class throws. */
    private fun methodFromSaved(saved: String, classLoader: ClassLoader): Method? {
        val parts = saved.split('#')
        if (parts.size != 3) return null
        val cls = Class.forName(parts[0], false, classLoader)
        val params = if (parts[2].isEmpty()) emptyList() else parts[2].split(',')
        return cls.declaredMethods.firstOrNull { m ->
            m.name == parts[1] && m.parameterTypes.size == params.size && m.parameterTypes.map { it.name } == params
        }?.apply { isAccessible = true }
    }

    // ── One class by a query ──

    private val uniqueClasses = HashMap<String, Class<*>?>()

    /** The single class [query] finds, remembered under [key] per WhatsApp build; null when it finds none or several. Idempotent per key. */
    @Synchronized
    fun loadUniqueClass(application: Application, classLoader: ClassLoader, key: String, query: (DexKitBridge) -> List<ClassData>): Class<*>? {
        if (uniqueClasses.containsKey(key)) return uniqueClasses[key]
        ensureCache(application)
        cache.getString(key)?.let { saved ->
            // Empty: this build was searched and has no single match, so DexKit stays shut.
            if (saved.isEmpty()) {
                uniqueClasses[key] = null
                return null
            }
            val c = runCatching { Class.forName(saved, false, classLoader) }.getOrNull()
            if (c != null) {
                uniqueClasses[key] = c
                dlog("$key via cache -> $saved")
                return c
            }
            cache.remove(key)
        }
        val bridge = (if (ensureBridge(application)) bridgeOrNull() else null) ?: run {
            dlog("$key UNRESOLVED; DexKit bridge not open")
            uniqueClasses[key] = null
            return null
        }
        val hits = runCatching { query(bridge) }.onFailure { dlog("$key query threw: $it") }.getOrNull()
        val c = hits?.singleOrNull()?.let { h -> runCatching { h.getInstance(classLoader) }.getOrNull() }
        if (c == null) {
            dlog("$key UNRESOLVED; " + (hits?.let { "${it.size} hits" } ?: "query threw"))
            // Remember only a clean miss for the build; a query that threw may pass next launch.
            if (hits != null && hits.size != 1) cache.putString(key, "")
            uniqueClasses[key] = null
            return null
        }
        cache.putString(key, c.name)
        uniqueClasses[key] = c
        dlog("$key via DexKit -> ${c.name}")
        return c
    }
}
