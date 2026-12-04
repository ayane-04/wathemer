// Gradient status rings: the stock unseen green is drawn as a gradient from the accent to a second hue, on rows, cards and circles.
package com.wathemer.app.hooks.screens

import android.app.Application
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.view.View
import com.wathemer.app.hooks.ColorMap
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.glass.tagKey
import com.wathemer.app.util.ScreenOptions
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier

internal object UpdatesRing {

    private const val ROWS = "screens/updates/ring/rows"
    private const val PHOTOS = "screens/updates/ring/photos"

    /** WhatsApp's unseen green by day and by night, before the theme's accent replaces it. */
    private const val STOCK_GREEN = 0x25D366
    private const val STOCK_GREEN_NIGHT = 0x1DAA61

    private const val SECOND_HUE_SHIFT = 110f

    private val ringKey = tagKey("wathemer-screens-ring-paint")

    /** The reflective way from a WDS photo to its ring paint, found on the first photo; every view after it only follows it. */
    private class WdsPath(val renderer: Method, val drawer: Field, val holder: Field, val getValue: Method, val slot: Field)

    private var wdsPath: WdsPath? = null
    private var thumbPaintField: Field? = null

    /** Set by the first failure of either lookup, so the lookup is not repeated and logged on every avatar attach. */
    private var wdsFailed = false
    private var thumbFailed = false

    /** One gradient per ring size: a shader is a native object, and none may be made while drawing. */
    private val shaders = HashMap<Long, Shader>()

    /** The stock greens as the theme's accent token rewrites them, read on first use; 0 means not read yet. */
    private var accent = 0
    private var accentNight = 0

    fun install(app: Application) {
        if (!ScreenOpts.on(ScreenOptions.STATUS_RING)) return
        val cl = app.classLoader
        runCatching {
            val thumb = Class.forName(UpdatesTiles.THUMBNAIL, false, cl)
            val draw = thumb.declaredMethods.singleOrNull {
                Modifier.isPublic(it.modifiers) && !Modifier.isStatic(it.modifiers) && it.returnType == Void.TYPE &&
                    it.parameterTypes.size == 1 && it.parameterTypes[0] == Canvas::class.java
            }
            if (draw == null) HookLog.skip(ROWS, "the row ring painter is unresolved") else hookDraw(draw, ROWS)
        }.onFailure { HookLog.fail(ROWS, it) }
        runCatching {
            val wds = Class.forName(UpdatesTiles.WDS_PHOTO, false, cl)
            hookDraw(wds.getDeclaredMethod("onDraw", Canvas::class.java), PHOTOS)
        }.onFailure { HookLog.fail(PHOTOS, it) }
    }

    /** The gradient is on only while the ring's own draw runs, so the paint's other uses never see it. */
    private fun hookDraw(draw: Method, label: String) {
        XposedBridge.hookMethod(
            draw,
            object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    ((param.thisObject as? View)?.getTag(ringKey) as? RingPaint)?.begin()
                }

                override fun afterHookedMethod(param: MethodHookParam) {
                    ((param.thisObject as? View)?.getTag(ringKey) as? RingPaint)?.end()
                }
            },
        )
        HookLog.arm(label, "${draw.declaringClass.name}#${draw.name}")
    }

    /** A paint that puts the gradient on whichever colours are the unseen one, so WhatsApp's own per-segment colouring stays in charge. */
    private class RingPaint(private val view: View, private val unseen: IntArray) : Paint(Paint.ANTI_ALIAS_FLAG) {
        private var armed = false
        private var lit = false
        private var sizeW = 0
        private var sizeH = 0
        private var sized: Shader? = null

        /** A single-state ring is coloured when its status is set and not while drawing, so the colour already on the paint counts too. */
        fun begin() {
            armed = true
            pick(getColor())
        }

        fun end() {
            armed = false
            if (!lit) return
            lit = false
            setShader(null)
        }

        override fun setColor(color: Int) {
            super.setColor(color)
            if (armed) pick(color)
        }

        private fun pick(color: Int) {
            // This runs inside WhatsApp's own draw, where nothing catches a throw.
            try {
                val rgb = color and 0xFFFFFF
                var on = false
                for (u in unseen) if (u == rgb) on = true
                if (on == lit) return
                lit = on
                setShader(if (on) gradient() else null)
            } catch (t: Throwable) {
                armed = false
                lit = false
                setShader(null)
            }
        }

        /** The map is asked once per size on this paint, so a segment drawn costs a compare. */
        private fun gradient(): Shader? {
            val w = view.width
            val h = view.height
            if (w != sizeW || h != sizeH) {
                sized = shaderFor(w, h)
                sizeW = w
                sizeH = h
            }
            return sized
        }
    }

    private fun shaderFor(w: Int, h: Int): Shader? {
        if (w <= 0 || h <= 0) return null
        val key = (w.toLong() shl 32) or h.toLong()
        shaders[key]?.let { return it }
        val from = accentColor()
        val hsv = FloatArray(3)
        Color.colorToHSV(from, hsv)
        hsv[0] = (hsv[0] + SECOND_HUE_SHIFT) % 360f
        hsv[1] = hsv[1].coerceAtLeast(0.55f)
        hsv[2] = hsv[2].coerceAtLeast(0.85f)
        val gradient = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), from, Color.HSVToColor(hsv), Shader.TileMode.CLAMP)
        shaders[key] = gradient
        return gradient
    }

    private fun accentColor(): Int {
        if (accent == 0) accent = ColorMap.substitute(0xFF000000.toInt() or STOCK_GREEN)
        return accent
    }

    /** Every RGB this phone may draw an unseen ring in: the stock greens, the same through the theme token, and the row's own. */
    private fun unseenColours(own: Int): IntArray {
        if (accentNight == 0) accentNight = ColorMap.substitute(0xFF000000.toInt() or STOCK_GREEN_NIGHT)
        val all = intArrayOf(STOCK_GREEN, STOCK_GREEN_NIGHT, accentColor() and 0xFFFFFF, accentNight and 0xFFFFFF, own and 0xFFFFFF)
        // Black is never an unseen colour, and an unread own colour is 0.
        return all.filter { it != 0 }.toIntArray()
    }

    // ── Rows ──
    /** Swaps the one Paint a row's thumbnail draws everything with for the gradient paint, once. */
    fun armThumb(v: View) {
        if (thumbFailed || v.getTag(ringKey) != null) return
        try {
            val field = thumbPaintField ?: findThumbPaint(v.javaClass) ?: return
            val old = field.get(v) as? Paint ?: return
            val own = runCatching { v.javaClass.getMethod("getUnseenColor").invoke(v) as Int }.getOrDefault(0)
            val ring = RingPaint(v, unseenColours(own))
            ring.set(old)
            field.set(v, ring)
            v.setTag(ringKey, ring)
            HookLog.hit(ROWS)
        } catch (t: Throwable) {
            thumbFailed = true
            HookLog.fail(ROWS, t)
        }
    }

    private fun findThumbPaint(start: Class<*>): Field? {
        var c: Class<*>? = start
        while (c != null && !c.name.endsWith(".ThumbnailButton")) c = c.superclass
        val paints = c?.declaredFields?.filter { !Modifier.isStatic(it.modifiers) && it.type == Paint::class.java }
        val field = paints?.singleOrNull()
        if (field == null) {
            thumbFailed = true
            HookLog.skip(ROWS, "the thumbnail's paint is unresolved")
            return null
        }
        field.isAccessible = true
        thumbPaintField = field
        return field
    }

    // ── Cards and circles ──
    /** Swaps the Paint inside the WDS photo's ring drawer, which holds it in a lazy, for the gradient paint, once. */
    fun armWds(v: View) {
        if (wdsFailed || v.getTag(ringKey) != null) return
        try {
            val path = wdsPath ?: findWdsPath(v) ?: return
            val renderer = path.renderer.invoke(v) ?: return
            val drawer = path.drawer.get(renderer) ?: return
            val lazy = path.holder.get(drawer) ?: return
            val paint = path.getValue.invoke(lazy) as? Paint ?: return
            if (path.slot.get(lazy) !== paint) {
                failWds("the ring drawer's paint is not in its lazy")
                return
            }
            val ring = RingPaint(v, unseenColours(0))
            ring.set(paint)
            path.slot.set(lazy, ring)
            v.setTag(ringKey, ring)
            HookLog.hit(PHOTOS)
        } catch (t: Throwable) {
            wdsFailed = true
            HookLog.fail(PHOTOS, t)
        }
    }

    private fun failWds(why: String): WdsPath? {
        wdsFailed = true
        HookLog.skip(PHOTOS, why)
        return null
    }

    /** The way to the ring paint, by public names and shape: the renderer, its ring drawer, and the drawer's one lazy that holds a Paint. */
    private fun findWdsPath(v: View): WdsPath? {
        val accessor = runCatching { v.javaClass.getDeclaredMethod("getProfilePhotoRenderer").apply { isAccessible = true } }.getOrNull()
            ?: return failWds("the photo renderer accessor is unresolved")
        val renderer = accessor.invoke(v) ?: return failWds("the photo renderer is not built")
        val drawer = ringDrawerField(renderer.javaClass) ?: return failWds("the status ring drawer is unresolved")
        val ring = drawer.get(renderer) ?: return failWds("the status ring drawer is not built")
        var holder: Field? = null
        var getValue: Method? = null
        var lazy: Any? = null
        var paint: Paint? = null
        for (f in ring.javaClass.declaredFields) {
            if (Modifier.isStatic(f.modifiers) || !f.type.isInterface) continue
            val get = f.type.methods.firstOrNull { it.name == "getValue" && it.parameterTypes.isEmpty() } ?: continue
            f.isAccessible = true
            val candidate = f.get(ring) ?: continue
            val value = get.invoke(candidate) as? Paint ?: continue
            // Two paints would be a guess about which one draws the ring.
            if (holder != null) return failWds("the ring drawer holds more than one paint")
            holder = f
            getValue = get
            lazy = candidate
            paint = value
        }
        if (holder == null || getValue == null || lazy == null || paint == null) return failWds("the ring drawer's paint is unresolved")
        val slot = lazy.javaClass.getDeclaredField("_value")
        slot.isAccessible = true
        if (slot.get(lazy) !== paint) return failWds("the ring drawer's paint is not in its lazy")
        val path = WdsPath(accessor, drawer, holder, getValue, slot)
        wdsPath = path
        return path
    }

    /** The renderer's one field whose type draws a ring: it has a method taking a canvas, a path and a flag. */
    private fun ringDrawerField(renderer: Class<*>): Field? {
        val field = renderer.declaredFields.singleOrNull { f ->
            !Modifier.isStatic(f.modifiers) && f.type.declaredMethods.any { m ->
                m.returnType == Void.TYPE && m.parameterTypes.size == 3 && m.parameterTypes[0] == Canvas::class.java &&
                    m.parameterTypes[1] == Path::class.java && m.parameterTypes[2] == java.lang.Boolean.TYPE
            }
        }
        field?.isAccessible = true
        return field
    }
}
