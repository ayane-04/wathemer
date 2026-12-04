// WhatsApp's own Lottie, reached by class and method name so a build that renames or drops it stands an effect down.
package com.wathemer.app.hooks.effects

import android.content.Context
import android.widget.ImageView
import com.wathemer.app.hooks.HookLog
import java.lang.reflect.Constructor
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONObject

internal object LottieBridge {

    private const val VIEW = "com.airbnb.lottie.LottieAnimationView"

    /** The slate grey of WhatsApp's sparkle star, the gold it is turned into, and the green of its like-button heart. */
    private val SLATE = floatArrayOf(0.41568628f, 0.44313726f, 0.47843137f)
    private val GOLD = floatArrayOf(1f, 0.80f, 0.30f)
    private val BUTTON_GREEN = floatArrayOf(0.14509805f, 0.827451f, 0.4f)

    /** The reds a heart's gradient runs through, tip to lobes: darker first, lighter last. */
    private val HEART_RED = arrayOf(floatArrayOf(0.878f, 0.141f, 0.243f), floatArrayOf(0.925f, 0.184f, 0.282f), floatArrayOf(0.973f, 0.251f, 0.353f))

    private var tried = false
    private var ctor: Constructor<*>? = null
    private var setAnimation: Method? = null
    private var setJson: Method? = null
    private var setRepeat: Method? = null
    private var setFailure: Method? = null
    private val missing = HashSet<String>()
    private val fellBack = HashSet<String>()

    /** Files whose parse or edit failed once, as raw and tweak; they stand down for the rest of the process. */
    private val broken = HashSet<String>()

    /** Raw ids and tweaked files, each looked up or made once; main thread only. */
    private val rawIds = HashMap<String, Int>()
    private val changed = HashMap<String, String>()

    private fun resolve(ctx: Context): Boolean {
        if (tried) return ctor != null
        tried = true
        runCatching {
            val cls = Class.forName(VIEW, false, ctx.classLoader)
            val int = Int::class.javaPrimitiveType
            ctor = cls.getConstructor(Context::class.java)
            setAnimation = cls.getMethod("setAnimation", int)
            setJson = cls.getMethod("setAnimationFromJson", String::class.java, String::class.java)
            setRepeat = runCatching { cls.getMethod("setRepeatCount", int) }.getOrNull()
            // Without our own failure listener a failed parse throws on the main thread, so no listener means no Lottie.
            setFailure = failureSetter(cls) ?: error("no setFailureListener that takes a void listener")
        }.onFailure {
            ctor = null
            HookLog.skip("messagefx/lottie", "WhatsApp's Lottie not reachable: $it")
        }
        return ctor != null
    }

    private fun keyOf(raw: String, tweak: Tweak) = raw + '/' + tweak.name

    /** What [create] plays for [tweak] now: the original hearts once their red edit has failed to be made or to load. */
    private fun variantOf(raw: String, tweak: Tweak): Tweak = if (tweak == Tweak.RED && keyOf(raw, tweak) in broken) Tweak.NONE else tweak

    /** True once the file [raw], as [tweak] plays it now, has failed. */
    fun isBroken(raw: String, tweak: Tweak): Boolean = keyOf(raw, variantOf(raw, tweak)) in broken

    /** A view set to the raw named [raw], not yet playing, or null when this build has no Lottie, no such raw, or the file failed before. */
    fun create(ctx: Context, raw: String, repeats: Int, tweak: Tweak): ImageView? {
        if (!resolve(ctx) || isBroken(raw, tweak)) return null
        val id = rawIds.getOrPut(raw) { ctx.resources.getIdentifier(raw, "raw", ctx.packageName) }
        if (id == 0) {
            if (missing.add(raw)) HookLog.skip("messagefx/lottie/$raw", "no raw named $raw in this build")
            return null
        }
        return runCatching {
            var use = variantOf(raw, tweak)
            var json: String? = null
            if (use != Tweak.NONE) {
                json = edited(ctx, id, raw, use)
                if (json == null) {
                    if (use != Tweak.RED) return@runCatching null
                    use = Tweak.NONE
                }
            }
            if (tweak == Tweak.RED && use == Tweak.NONE && fellBack.add(raw)) HookLog.skip("messagefx/lottie/red/fallback", "the red hearts failed, so the original hearts play")
            val played = use
            val v = ctor!!.newInstance(ctx) as ImageView
            val listener = setFailure!!
            listener.invoke(v, swallowing(listener.parameterTypes[0]) { t ->
                broken.add(keyOf(raw, played))
                failOnce("messagefx/lottie/$raw", t ?: IllegalStateException("Lottie reported a failed load"))
            })
            if (json == null) setAnimation!!.invoke(v, id) else setJson!!.invoke(v, json, "wt_${played.name}_$raw")
            if (repeats > 0) setRepeat?.invoke(v, repeats)
            HookLog.hit("messagefx/lottie/$raw")
            v
        }.getOrElse {
            failOnce("messagefx/lottie/$raw", it)
            null
        }
    }

    /** The file [id] edited as [tweak], made once per process; null when the edit failed, which stands that variant down. */
    private fun edited(ctx: Context, id: Int, raw: String, tweak: Tweak): String? = runCatching {
        changed.getOrPut("wt_${tweak.name}_$raw") { tweaked(ctx.resources.openRawResource(id).use { String(it.readBytes(), Charsets.UTF_8) }, tweak) }
    }.onFailure {
        broken.add(keyOf(raw, tweak))
        failOnce("messagefx/lottie/$raw/edit", it)
    }.getOrNull()

    private fun tweaked(json: String, tweak: Tweak): String {
        val root = JSONObject(json)
        when (tweak) {
            Tweak.GOLD -> recolour(root)
            Tweak.NO_BUTTON -> dropLayersFilled(root.optJSONArray("layers"), BUTTON_GREEN)
            Tweak.RED -> {
                val n = redden(root)
                if (n > 0) HookLog.hit("messagefx/lottie/red", "$n gradients") else HookLog.skip("messagefx/lottie/red", "no green gradient fill to turn red")
            }
            Tweak.NONE -> Unit
        }
        return root.toString()
    }

    /** Turns every gradient fill of green stops into [HEART_RED], each stop by its place along the gradient; returns how many it changed. */
    private fun redden(node: Any?): Int {
        var n = 0
        when (node) {
            is JSONObject -> {
                if (node.optString("ty") == "gf" && redGradient(node)) n++
                val keys = node.keys()
                while (keys.hasNext()) n += redden(node.opt(keys.next()))
            }
            is JSONArray -> for (i in 0 until node.length()) n += redden(node.opt(i))
        }
        return n
    }

    private fun redGradient(fill: JSONObject): Boolean {
        val gradient = fill.optJSONObject("g") ?: return false
        val stops = gradient.optInt("p")
        val colours = gradient.optJSONObject("k") ?: return false
        val v = colours.optJSONArray("k")
        if (colours.optInt("a") != 0 || v == null || stops < 1 || v.length() < stops * 4) return false
        for (i in 0 until stops) if (!greenStop(v, i * 4)) return false
        for (i in 0 until stops) {
            val at = v.optDouble(i * 4, 0.0).coerceIn(0.0, 1.0) * (HEART_RED.size - 1)
            val lo = at.toInt().coerceAtMost(HEART_RED.size - 2)
            for (c in 0..2) v.put(i * 4 + 1 + c, HEART_RED[lo][c] + (HEART_RED[lo + 1][c] - HEART_RED[lo][c]) * (at - lo))
        }
        return true
    }

    /** True when the stop that starts at [i] (its place, then red, green, blue) is a clear green. */
    private fun greenStop(v: JSONArray, i: Int): Boolean {
        val green = v.optDouble(i + 2, 0.0)
        return green - v.optDouble(i + 1, 0.0) > 0.3 && green - v.optDouble(i + 3, 0.0) > 0.2
    }

    /** Every fill and stroke of the slate grey becomes gold; a colour of any other value is left as drawn. */
    private fun recolour(node: Any?) {
        when (node) {
            is JSONObject -> {
                val k = colourOf(node)
                if (k != null && isColour(k, SLATE)) for (i in 0..2) k.put(i, GOLD[i].toDouble())
                val keys = node.keys()
                while (keys.hasNext()) recolour(node.opt(keys.next()))
            }
            is JSONArray -> for (i in 0 until node.length()) recolour(node.opt(i))
        }
    }

    /** Drops each layer holding a fill of [rgb], last first so the indexes it has yet to visit stay put. */
    private fun dropLayersFilled(layers: JSONArray?, rgb: FloatArray) {
        if (layers == null) return
        for (i in layers.length() - 1 downTo 0) if (fills(layers.opt(i), rgb)) layers.remove(i)
    }

    private fun fills(node: Any?, rgb: FloatArray): Boolean {
        when (node) {
            is JSONObject -> {
                val k = colourOf(node)
                if (k != null && isColour(k, rgb)) return true
                val keys = node.keys()
                while (keys.hasNext()) if (fills(node.opt(keys.next()), rgb)) return true
            }
            is JSONArray -> for (i in 0 until node.length()) if (fills(node.opt(i), rgb)) return true
        }
        return false
    }

    /** The colour array of a fill or stroke, else null. */
    private fun colourOf(node: JSONObject): JSONArray? {
        val ty = node.optString("ty")
        if (ty != "fl" && ty != "st") return null
        return node.optJSONObject("c")?.optJSONArray("k")
    }

    private fun isColour(k: JSONArray, rgb: FloatArray): Boolean {
        if (k.length() < 3) return false
        for (i in 0..2) if (abs(k.optDouble(i, -1.0) - rgb[i]) > 0.004) return false
        return true
    }
}

/** A listener of the interface [type] that takes every call, hands a failure to [onFail] and never throws; WhatsApp's own default throws on a failed parse. */
internal fun swallowing(type: Class<*>, onFail: (Throwable?) -> Unit): Any =
    Proxy.newProxyInstance(type.classLoader ?: ClassLoader.getSystemClassLoader(), arrayOf(type)) { proxy, method, args ->
        when (method.name) {
            "hashCode" -> System.identityHashCode(proxy)
            "equals" -> proxy === args?.getOrNull(0)
            "toString" -> "WaThemer Lottie failure listener"
            else -> {
                runCatching { onFail(args?.getOrNull(0) as? Throwable) }
                null
            }
        }
    }

/** The one public setFailureListener whose parameter is an interface of void methods only, so the proxy is never asked for a primitive; null when none or several. */
internal fun failureSetter(cls: Class<*>): Method? = cls.methods.singleOrNull { m ->
    m.name == "setFailureListener" && m.parameterTypes.size == 1 && m.parameterTypes[0].let { t -> t.isInterface && t.methods.all { it.returnType == Void.TYPE } }
}
