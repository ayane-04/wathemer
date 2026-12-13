// Squircle photos: the contact photo loader bakes a photo's shape into its bitmap, so the loader is asked for a squircle as well as the view.
package com.wathemer.app.hooks.screens

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.dexkit.Deobfuscator
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.enums.StringMatchType
import org.luckypray.dexkit.query.matchers.MethodMatcher

/** WhatsApp's own squircle outline, so anything we draw for a squircle photo is the same shape. */
internal object Squircle {

    /** Fills [path] with the outline of the square of side 2 * [half] round the centre. */
    fun set(path: Path, cx: Float, cy: Float, half: Float) {
        val l = cx - half
        val t = cy - half
        val r = cx + half
        val b = cy + half
        path.rewind()
        path.moveTo(cx, t)
        path.cubicTo(l, t, l, t, l, cy)
        path.cubicTo(l, b, l, b, cx, b)
        path.cubicTo(r, b, r, b, r, cy)
        path.cubicTo(r, t, r, t, cx, t)
        path.close()
    }

    /** The same outline walked clockwise from the top centre, the way Canvas.drawArc runs, for the square at [left], [top]. */
    fun ring(path: Path, left: Float, top: Float, side: Float) {
        val r = left + side
        val b = top + side
        val cx = left + side / 2f
        val cy = top + side / 2f
        path.rewind()
        path.moveTo(cx, top)
        path.cubicTo(r, top, r, top, r, cy)
        path.cubicTo(r, b, r, b, cx, b)
        path.cubicTo(left, b, left, b, left, cy)
        path.cubicTo(left, top, left, top, cx, top)
        path.close()
    }
}

internal object PhotoBake {

    private const val LOADER_ANCHOR = "contactPhotos/attempting to display invalid size="
    private const val ROUNDING_ANCHOR = "bitmaputils/getRoundedCornerBitmap"
    private const val LOADER_KEY = "screens_photo_loader_v1"
    private const val ROUNDING_KEY = "screens_photo_rounding_v2"
    private const val LOG = "screens/photoBake"
    private const val LOG_PHONEBOOK = "screens/photoBake/phonebook"

    /** The radius WhatsApp's rounding and its thumbnails read as a squircle: Integer.MIN_VALUE as a float. */
    val SQUIRCLE_RADIUS = Int.MIN_VALUE.toFloat()

    /** Names of the loaders whose photos are baked as squircles; filled before any loader is built. */
    private val loaders = ConcurrentHashMap.newKeySet<String>()

    private var tried = false
    private var armed = false
    private var loggedThrow = false
    private var loggedPhonebook = false

    /** Asks the loader called [loader] for squircle bitmaps; false when the hook could not be placed, and then nothing was changed. */
    @Synchronized
    fun arm(app: Application, loader: String): Boolean {
        if (!tried) {
            tried = true
            armed = runCatching { install(app) }.onFailure { HookLog.fail(LOG, it) }.getOrDefault(false)
        }
        // Armed per name, so a loader that is never built under it shows in the ledger as armed and never hit.
        if (armed && loaders.add(loader)) HookLog.arm("$LOG/$loader", "squircle radius")
        return armed
    }

    private fun install(app: Application): Boolean {
        val cls = Deobfuscator.loadUniqueMethod(app, app.classLoader, LOADER_KEY) { b ->
            b.findMethod(FindMethod.create().matcher(MethodMatcher.create().addUsingString(LOADER_ANCHOR))).toList()
        }?.declaringClass
        // The loader's one constructor takes its name and its radius, the only String and the only float.
        val ctor = cls?.declaredConstructors?.singleOrNull { c ->
            c.parameterTypes.count { it == String::class.java } == 1 && c.parameterTypes.count { it == java.lang.Float.TYPE } == 1
        }
        if (cls == null || ctor == null) {
            HookLog.skip(LOG, "the contact photo loader or its constructor is unresolved")
            Deobfuscator.saveCache()
            return false
        }
        val nameAt = ctor.parameterTypes.indexOf(String::class.java)
        val radiusAt = ctor.parameterTypes.indexOf(java.lang.Float.TYPE)
        XposedBridge.hookMethod(
            ctor,
            object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val name = param.args[nameAt] as? String ?: return
                    if (name !in loaders) return
                    param.args[radiusAt] = SQUIRCLE_RADIUS
                    HookLog.hit("$LOG/$name", "squircle radius")
                }
            },
        )
        HookLog.arm(LOG, cls.name)
        // A photo from the phone book is the one path that can miss; the rest still bakes.
        runCatching { hookPhonebook(app) }.onFailure { HookLog.fail(LOG_PHONEBOOK, it) }
        Deobfuscator.saveCache()
        return true
    }

    /** The phone book path rounds through a routine with no squircle, so a squircle radius is given its own bake. */
    private fun hookPhonebook(app: Application) {
        val m = Deobfuscator.loadUniqueMethod(app, app.classLoader, ROUNDING_KEY) { b ->
            // Case ignored: builds spell the anchor with and without capitals.
            b.findMethod(FindMethod.create().matcher(MethodMatcher.create().addUsingString(ROUNDING_ANCHOR, StringMatchType.Contains, true))).toList()
        }
        val shape: List<Class<*>> = listOf(Bitmap::class.java, java.lang.Float.TYPE, Int::class.javaPrimitiveType!!)
        if (m == null || !Modifier.isStatic(m.modifiers) || m.returnType != Bitmap::class.java || m.parameterTypes.toList() != shape) {
            HookLog.skip(LOG_PHONEBOOK, "the rounding routine is unresolved")
            return
        }
        XposedBridge.hookMethod(
            m,
            object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if ((param.args[1] as? Float) != SQUIRCLE_RADIUS) return
                    try {
                        val src = param.args[0] as? Bitmap ?: return
                        val size = param.args[2] as? Int ?: return
                        param.result = bake(src, size) ?: return
                        if (!loggedPhonebook) {
                            loggedPhonebook = true
                            HookLog.hit(LOG_PHONEBOOK, "squircle bake")
                        }
                    } catch (t: Throwable) {
                        // Left to the stock routine, which rounds it to a circle.
                        if (!loggedThrow) {
                            loggedThrow = true
                            HookLog.fail(LOG_PHONEBOOK, t)
                        }
                    }
                }
            },
        )
        HookLog.arm(LOG_PHONEBOOK, m.declaringClass.name)
    }

    /** What the stock rounding does for a circle, with the squircle outline: centre crop to a square, then the mask. */
    private fun bake(src: Bitmap, size: Int): Bitmap? {
        if (size <= 0 || src.isRecycled) return null
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG or Paint.FILTER_BITMAP_FLAG)
        paint.color = -1
        val side = size.toFloat()
        val outline = Path()
        Squircle.set(outline, side / 2f, side / 2f, side / 2f)
        canvas.drawPath(outline, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        val w = src.width
        val h = src.height
        val crop = if (w >= h) Rect((w - h) / 2, 0, w - (w - h) / 2, h) else Rect(0, (h - w) / 2, w, h - (h - w) / 2)
        canvas.drawBitmap(src, crop, RectF(0f, 0f, side, side), paint)
        return out
    }
}
