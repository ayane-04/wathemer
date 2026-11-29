// iOS style's scroll edge: the home pages' lists fade into what is behind them toward the screen's bottom, under the tab bar.
package com.wathemer.app.hooks.glass

import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.Log
import android.view.View
import com.wathemer.app.hooks.HookLog
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.lang.reflect.InvocationTargetException
import java.util.WeakHashMap

internal object GlassScrollEdge {

    /** How far above the screen's bottom the fade starts, in points, as Apple's under a tab bar. */
    private const val EDGE_DP = 115f

    /** Apple's page-colour opacity down the fade, top to bottom, at [STOPS]; here it is how much of the list goes. */
    private val ALPHAS = floatArrayOf(0f, 0.06f, 0.14f, 0.3f, 0.64f, 0.74f, 0.88f)

    private val STOPS = floatArrayOf(0f, 16f / 115f, 27f / 115f, 73f / 115f, 83f / 115f, 90f / 115f, 1f)

    private val SCROLLERS = listOf("androidx.recyclerview.widget.RecyclerView", "androidx.core.widget.NestedScrollView")

    private val decided = WeakHashMap<View, Boolean>()
    private val paint = Paint().apply { blendMode = BlendMode.DST_OUT }
    private var shaderTop = Float.NaN
    private var shaderBottom = Float.NaN
    private val band = RectF()
    private val at = IntArray(2)
    private val rootAt = IntArray(2)
    private var broken = false

    /** Hooks each scroller's draw; WhatsApp's own draw runs untouched for every list that is not a home page's. */
    fun install(classLoader: ClassLoader) {
        if (!IOS_STYLE) return
        var n = 0
        for (name in SCROLLERS) {
            val cls = runCatching { XposedHelpers.findClass(name, classLoader) }.getOrNull() ?: continue
            val m = runCatching { cls.getDeclaredMethod("draw", Canvas::class.java) }.getOrNull() ?: continue
            XposedBridge.hookMethod(m, hook)
            n++
        }
        if (n == 0) HookLog.skip("glass/scrollEdge", "no scroller draw to hook") else HookLog.arm("glass/scrollEdge", "$n scrollers")
    }

    private val hook = object : XC_MethodHook() {
        override fun beforeHookedMethod(param: MethodHookParam) {
            if (broken) return
            val v = param.thisObject as? View ?: return
            val c = param.args[0] as? Canvas ?: return
            // A software canvas is a snapshot, drawn as WhatsApp draws it.
            if (!c.isHardwareAccelerated) return
            val b = try {
                bandFor(v)
            } catch (t: Throwable) {
                fail(t)
                null
            } ?: return
            val base = c.saveCount
            try {
                // Twice: once clipped out of the band, once into a band-sized layer the fade takes from, so no full-size layer is made.
                c.save()
                c.clipOutRect(b)
                XposedBridge.invokeOriginalMethod(param.method, v, param.args)
                c.restoreToCount(base)
                c.saveLayer(b, null)
                XposedBridge.invokeOriginalMethod(param.method, v, param.args)
                c.drawRect(b, paint)
                c.restoreToCount(base)
                param.result = null
            } catch (e: InvocationTargetException) {
                // WhatsApp's own draw threw: it surfaces as it would have.
                c.restoreToCount(base)
                param.throwable = e.cause ?: e
            } catch (t: Throwable) {
                c.restoreToCount(base)
                fail(t)
                param.result = null
            }
        }
    }

    /** The fade's box in [v]'s drawing coordinates for this draw, with the paint's gradient set; null when [v] takes none. */
    private fun bandFor(v: View): RectF? {
        if (!isHomeScroller(v)) return null
        val root = v.rootView ?: return null
        v.getLocationOnScreen(at)
        root.getLocationOnScreen(rootAt)
        // The window's bottom: the fade belongs to the screen's edge, as Apple's, not to the list's.
        val bottom = (rootAt[1] + root.height - at[1] + v.scrollY).toFloat()
        val top = bottom - EDGE_DP * v.resources.displayMetrics.density
        val t = maxOf(top, v.scrollY.toFloat())
        val b = minOf(bottom, (v.scrollY + v.height).toFloat())
        if (b <= t) return null
        band.set(v.scrollX.toFloat(), t, (v.scrollX + v.width).toFloat(), b)
        if (top != shaderTop || bottom != shaderBottom) {
            shaderTop = top
            shaderBottom = bottom
            val colors = IntArray(ALPHAS.size) { i -> (Math.round(ALPHAS[i] * 255f) shl 24) }
            paint.shader = LinearGradient(0f, top, 0f, bottom, colors, STOPS, Shader.TileMode.CLAMP)
        }
        return band
    }

    /** A home page's own list: under the home pager, at least half its height, and inside no other list. */
    private fun isHomeScroller(v: View): Boolean {
        decided[v]?.let { return it }
        val pager = pagerHolderRef?.get() ?: return false
        if (v.height <= 0 || !pager.isAttachedToWindow) return false
        var ok = pager.rootView === v.rootView && isAncestorOf(pager, v) && v.height >= pager.height / 2
        var p = v.parent as? View
        while (ok && p != null && p !== pager) {
            if (isScroller(p)) ok = false
            p = p.parent as? View
        }
        decided[v] = ok
        return ok
    }

    /** By name up the class chain: WhatsApp's androidx classes live in its own classloader. */
    private fun isScroller(v: View): Boolean {
        var c: Class<*>? = v.javaClass
        while (c != null) {
            if (c.name in SCROLLERS) return true
            c = c.superclass
        }
        return false
    }

    private fun fail(t: Throwable) {
        // Latched: every list then draws as WhatsApp draws it.
        broken = true
        Log.w("WaThemer.ScrollEdge", "scroll edge threw, lists draw as WhatsApp's", t)
        HookLog.fail("glass/scrollEdge", t)
    }
}
