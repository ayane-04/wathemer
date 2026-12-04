// WhatsApp's currency icon is a letter of its payments font drawn on a canvas, so no resource load ever reaches the coverage hook.
package com.wathemer.app.hooks.icons

import android.app.Application
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.dexkit.Deobfuscator
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.lang.reflect.Field
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.matchers.ClassMatcher
import org.luckypray.dexkit.query.matchers.MethodMatcher
import org.luckypray.dexkit.result.MethodData

internal object PaymentLetters {

    private const val HOOK = "icons/paymentLetters"
    private const val KEY = "icons_payment_letter_draw_v1"
    private const val MAX_FAILURES = 5
    private const val OPAQUE = 0xFF000000.toInt()

    /** The font's letters and the key whose glyph stands for each: the rupee, Brazil's real and the dollar. */
    private val KEYS = mapOf("R" to "rupee", "B" to "real", "D" to "dollar")

    private val failures = AtomicInteger(0)
    @Volatile private var text: Field? = null
    @Volatile private var paint: Field? = null

    /** One glyph per key, null for a key the pack lacks; filled once the pack is ready. */
    private val glyphs = HashMap<String, Drawable?>()

    /** Hooks the letter's draw; call only when a pack is chosen, since Default must install nothing. */
    fun install(app: Application) {
        val pack = IconPackRuntime.peek()
        if (pack != null && KEYS.values.none { pack.owns(it) }) {
            HookLog.skip(HOOK, "the pack has no currency glyph, so the letter is left alone")
            return
        }
        val draw = Deobfuscator.loadUniqueMethod(app, app.classLoader, KEY, ::findDraw)
        Deobfuscator.saveCache()
        if (draw == null) {
            HookLog.skip(HOOK, "no letter drawable of the shape this knows, so the currency icon stays WhatsApp's")
            return
        }
        val cls = draw.declaringClass
        val t = cls.declaredFields.singleOrNull { it.type == CharSequence::class.java }
        val p = cls.declaredFields.singleOrNull { Paint::class.java.isAssignableFrom(it.type) }
        if (t == null || p == null) {
            HookLog.skip(HOOK, "${cls.name} holds no single text and paint, so the currency icon stays WhatsApp's")
            return
        }
        t.isAccessible = true
        p.isAccessible = true
        text = t
        paint = p
        XposedBridge.hookMethod(draw, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                if (failures.get() >= MAX_FAILURES) return
                try {
                    val letter = param.thisObject as? Drawable ?: return
                    val canvas = param.args[0] as? Canvas ?: return
                    if (drawGlyph(letter, canvas)) param.result = null
                } catch (th: Throwable) {
                    HookLog.fail(HOOK, th)
                    failures.incrementAndGet()
                }
            }
        })
        HookLog.arm(HOOK, "${cls.name}#${draw.name}")
    }

    /** Draws the pack's glyph for the letter in the letter's box and colour; false leaves WhatsApp's letter. */
    private fun drawGlyph(letter: Drawable, canvas: Canvas): Boolean {
        val key = KEYS[text?.get(letter)?.toString() ?: return false] ?: return false
        val ink = paint?.get(letter) as? Paint ?: return false
        val b = letter.bounds
        if (b.isEmpty) return false
        val glyph = glyphFor(key) ?: return false
        synchronized(glyph) {
            val w = glyph.intrinsicWidth.takeIf { it > 0 } ?: b.width()
            val h = glyph.intrinsicHeight.takeIf { it > 0 } ?: b.height()
            val s = minOf(b.width().toFloat() / w, b.height().toFloat() / h)
            val gw = (w * s).roundToInt()
            val gh = (h * s).roundToInt()
            val l = b.left + (b.width() - gw) / 2
            val top = b.top + (b.height() - gh) / 2
            glyph.setBounds(l, top, l + gw, top + gh)
            // A one-colour glyph takes the letter's colour and filter; a colour glyph refuses both.
            glyph.setTint(ink.color or OPAQUE)
            glyph.colorFilter = ink.colorFilter
            glyph.alpha = ink.alpha
            glyph.draw(canvas)
        }
        HookLog.hit(HOOK, key)
        return true
    }

    private fun glyphFor(key: String): Drawable? = synchronized(glyphs) {
        if (glyphs.containsKey(key)) return glyphs[key]
        // Not remembered while the pack is still loading, so a later draw asks again.
        val pack = IconPackRuntime.peek() ?: return null
        val g = pack.glyph(key)?.mutate()
        glyphs[key] = g
        g
    }

    /** The one Drawable built from a typeface, a text, a colour and a size: WhatsApp's payment icon letter. */
    private fun findDraw(bridge: DexKitBridge): List<MethodData> {
        val int = Int::class.javaPrimitiveType!!
        return bridge.findMethod(
            FindMethod.create().matcher(
                MethodMatcher.create()
                    .name("draw")
                    .paramTypes(Canvas::class.java)
                    .declaredClass(
                        ClassMatcher.create()
                            .superClass(Drawable::class.java.name)
                            .addMethod(MethodMatcher.create().name("<init>").paramTypes(Typeface::class.java, CharSequence::class.java, int, int)),
                    ),
            ),
        )
    }
}
