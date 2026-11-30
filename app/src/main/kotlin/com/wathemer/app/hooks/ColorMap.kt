package com.wathemer.app.hooks

import android.app.Activity
import android.content.res.Configuration
import de.robv.android.xposed.XposedBridge
import java.util.concurrent.atomic.AtomicInteger

/** Substitution map keyed on 24-bit RGB so one seed catches every alpha variant; lookup re-applies the original alpha. */
object ColorMap {

    private const val TAG = "WaThemer"

    /** Night seeds to token RGB, 24-bit key and value. */
    @Volatile private var nightMap: Map<Int, Int> = emptyMap()

    /** Day seeds to token RGB. */
    @Volatile private var dayMap: Map<Int, Int> = emptyMap()

    /** WhatsApp's own light or dark, as the foreground Activity carries it; dark until one says otherwise. */
    @Volatile private var night = true

    /** The day set's token colours; a token that is another token's day seed sits a step off its night colour. */
    @Volatile private var tokenRgbDay: Set<Int> = emptySet()

    /** The night set's token colours as 24-bit RGB: what every rewritten seed comes out as. */
    @Volatile private var tokenRgb: Set<Int> = emptySet()

    /** The mention pill's fill by night and by day; 0 without a primary token. */
    @Volatile private var pillNight = 0
    @Volatile private var pillDay = 0

    /** Mention pills drawing on any thread; while none is, the pill check costs one read. */
    private val pillsDrawing = AtomicInteger()

    /** Per thread: pill draws in progress, and the colours the outermost one has resolved. */
    private val pillState = object : ThreadLocal<IntArray>() {
        override fun initialValue() = IntArray(2)
    }

    /** WhatsApp's label green on its container green, light at night and dark by day; both greens are accent seeds. */
    private const val ON_CONTAINER_NIGHT = 0xd9fdd3
    private const val ON_CONTAINER_DAY = 0x15603e

    /** A token of 0 contributes nothing; that per-token opt-in is what lets one element be themed without repainting the app. */
    fun rebuild(primaryArgb: Int, backgroundArgb: Int, textArgb: Int, solidContainers: Boolean = false) {
        // Dodge before seeding: a stale store can still carry a colliding token until the settings app migrates it.
        val p = if (primaryArgb != 0) ColorSeeds.dodgeCollision(primaryArgb, ColorSeeds.PRIMARY) else 0
        val b = if (backgroundArgb != 0) ColorSeeds.dodgeCollision(backgroundArgb, ColorSeeds.BACKGROUND) else 0
        val t = if (textArgb != 0) ColorSeeds.dodgeCollision(textArgb, ColorSeeds.TEXT) else 0
        val m = HashMap<Int, Int>(
            ColorSeeds.PRIMARY.size + ColorSeeds.BACKGROUND.size + ColorSeeds.TEXT.size
        )
        if (p != 0) ColorSeeds.PRIMARY.forEach { m[it] = p and 0xFFFFFF }
        if (b != 0) ColorSeeds.BACKGROUND.forEach { m[it] = b and 0xFFFFFF }
        if (t != 0) ColorSeeds.TEXT.forEach { m[it] = t and 0xFFFFFF }
        // Without glass the selected chip and tab pill stay solid, and their label as the accent itself would vanish on them.
        if (solidContainers && p != 0) m[ON_CONTAINER_NIGHT] = tone(p, light = true, night = true)
        nightMap = m
        // The day set takes the same tokens; one that is another token's day seed shifts a step there.
        val pd = if (p != 0) ColorSeeds.dodgeDayCollision(p, ColorSeeds.PRIMARY) else 0
        val bd = if (b != 0) ColorSeeds.dodgeDayCollision(b, ColorSeeds.BACKGROUND_DAY) else 0
        val td = if (t != 0) ColorSeeds.dodgeDayCollision(t, ColorSeeds.TEXT_DAY) else 0
        val d = HashMap<Int, Int>(
            ColorSeeds.PRIMARY.size + ColorSeeds.BACKGROUND_DAY.size + ColorSeeds.TEXT_DAY.size
        )
        if (pd != 0) ColorSeeds.PRIMARY.forEach { d[it] = pd and 0xFFFFFF }
        if (bd != 0) ColorSeeds.BACKGROUND_DAY.forEach { d[it] = bd and 0xFFFFFF }
        if (td != 0) ColorSeeds.TEXT_DAY.forEach { d[it] = td and 0xFFFFFF }
        if (solidContainers && pd != 0) d[ON_CONTAINER_DAY] = tone(pd, light = false, night = false)
        dayMap = d
        tokenRgbDay = d.values.toHashSet()
        tokenRgb = m.values.toHashSet()
        pillNight = if (p != 0) tone(p, light = false, night = true) else 0
        pillDay = if (pd != 0) tone(pd, light = true, night = false) else 0
        if (solidContainers && p != 0) {
            XposedBridge.log("[$TAG] ColorMap labels on solid containers: night=#%06x day=#%06x".format(m[ON_CONTAINER_NIGHT], d[ON_CONTAINER_DAY]))
        }

        XposedBridge.log(
            "[$TAG] ColorMap rebuilt: primary=%s bg=%s text=%s -> size=${m.size} day=${d.size}".format(
                if (p != 0) "#%06x".format(p and 0xFFFFFF) else "unset",
                if (b != 0) "#%06x".format(b and 0xFFFFFF) else "unset",
                if (t != 0) "#%06x".format(t and 0xFFFFFF) else "unset",
            )
        )
        warnOnTokenCollision(m)
        warnOnTokenCollision(d)
    }

    /** Tripwire only: the dodge upstream should make this unreachable, and dropping a key would gut the text token. */
    private fun warnOnTokenCollision(m: Map<Int, Int>) {
        val collisions = m.values.toSet().filter { m.containsKey(it) && m[it] != it }
        if (collisions.isEmpty()) return
        XposedBridge.log(
            "[$TAG] TOKEN COLLISION: " + collisions.joinToString { "#%06x -> #%06x".format(it, m[it]) } +
                ". One token's colour is a substitution seed for another, so surfaces can be " +
                "rewritten twice and land on the wrong token. Pick a value that is not a stock " +
                "WhatsApp colour for one of them (pure white and pure black are both seeds)."
        )
    }

    /** True when [argb]'s RGB is a token colour, so it may be a stock seed the substitution rewrote. */
    fun isTokenColour(argb: Int): Boolean = (argb and 0xFFFFFF) in (if (night) tokenRgb else tokenRgbDay)

    /** True when no global token is set, i.e. nothing should be substituted at all. */
    fun isEmpty(): Boolean = nightMap.isEmpty() && dayMap.isEmpty()

    /** Picks the seed set from [a]'s configuration, which is what the colours its views resolve follow; dark unless it says light. */
    fun follow(a: Activity) {
        val now = (a.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) != Configuration.UI_MODE_NIGHT_NO
        if (now == night) return
        night = now
        XposedBridge.log("[$TAG] ColorMap follows ${if (now) "night" else "day"} (${a.javaClass.simpleName})")
    }

    /** Replacement for [argb] with the original alpha preserved; unchanged when the RGB is not a seed. */
    fun substitute(argb: Int): Int {
        val map = if (night) nightMap else dayMap
        if (map.isEmpty()) return argb
        val rgb = argb and 0xFFFFFF
        val newRgb = map[rgb] ?: return argb
        val alphaMask = argb and 0xFF000000.toInt()
        return alphaMask or newRgb
    }

    fun size(): Int = nightMap.size

    // ── Mention pills ──

    /** True when the primary token is set, which would make the pill's green fill and green name one colour. */
    fun hasPillTones(): Boolean = pillNight != 0 || pillDay != 0

    fun enterPill() {
        val state = pillState.get()!!
        if (state[0]++ == 0) state[1] = 0
        pillsDrawing.incrementAndGet()
    }

    fun exitPill() {
        val state = pillState.get()!!
        if (state[0] == 0) return
        state[0]--
        pillsDrawing.decrementAndGet()
    }

    /** [substitute] for a resolved colour resource; a mention pill's green fill takes the pill tone, so the accent name shows on it. */
    fun substituteResource(argb: Int): Int {
        val out = substitute(argb)
        if (pillsDrawing.get() == 0) return out
        val state = pillState.get()!!
        // WhatsApp resolves a pill's fill before its name and highlight, so the first colour of a draw is the fill.
        if (state[0] == 0 || state[1]++ != 0 || (argb and 0xFFFFFF) !in ColorSeeds.PRIMARY) return out
        val tone = if (night) pillNight else pillDay
        return if (tone == 0) out else (argb and 0xFF000000.toInt()) or tone
    }

    /** [argb] lightened or darkened as [light] asks, unless the other way stands off it better; for [night]'s seed set. */
    private fun tone(argb: Int, light: Boolean, night: Boolean): Int {
        val rgb = argb and 0xFFFFFF
        val darker = mix(rgb, 0x000000, 0.7f)
        val lighter = mix(rgb, 0xFFFFFF, 0.9f)
        val first = if (light) lighter else darker
        val second = if (light) darker else lighter
        val pick = if (contrastRatio(rgb, first) >= 3f || contrastRatio(rgb, first) >= contrastRatio(rgb, second)) first else second
        // Off the seeds, as the tokens are, or Paint.setColor would rewrite it again.
        val opaque = 0xFF000000.toInt() or pick
        val safe = if (night) ColorSeeds.dodgeCollision(opaque, emptyList()) else ColorSeeds.dodgeDayCollision(opaque, emptyList())
        return safe and 0xFFFFFF
    }

    private fun mix(a: Int, b: Int, t: Float): Int {
        fun channel(shift: Int): Int = (((a shr shift) and 0xFF) * (1f - t) + ((b shr shift) and 0xFF) * t + 0.5f).toInt()
        return (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }

    /** WCAG contrast ratio of two RGB colours, 1 to 21. */
    fun contrastRatio(a: Int, b: Int): Float {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
    }

    private fun luminance(rgb: Int): Float {
        fun linear(c: Int): Float {
            val s = c / 255f
            return if (s <= 0.03928f) s / 12.92f else Math.pow((s + 0.055) / 1.055, 2.4).toFloat()
        }
        return 0.2126f * linear((rgb shr 16) and 0xFF) + 0.7152f * linear((rgb shr 8) and 0xFF) + 0.0722f * linear(rgb and 0xFF)
    }
}
