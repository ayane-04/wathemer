// Squircle status rows: the classic thumbnail masks its photo by radius and paints its ring with oval calls, so both are bent to WhatsApp's squircle.
package com.wathemer.app.hooks.screens

import android.app.Application
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.view.View
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.glass.tagKey
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import kotlin.math.abs
import kotlin.math.floor

internal object UpdatesSquircle {

    private const val ROWS = "screens/updates/rows"
    private const val RING = "screens/updates/rows/ring"

    private val maskKey = tagKey("wathemer-screens-squircle-mask")
    private val ringKey = tagKey("wathemer-screens-squircle-ring")

    private var setRadius: Method? = null
    private var tried = false
    private var armed = false
    private var ringLogged = false

    /** Hooks the thumbnail's ring painter; false when it cannot be found, and then nothing was changed. */
    fun install(app: Application): Boolean {
        if (armed) return true
        try {
            val thumb = Class.forName(UpdatesTiles.THUMBNAIL, false, app.classLoader)
            val painter = thumb.declaredMethods.singleOrNull {
                Modifier.isPublic(it.modifiers) && !Modifier.isStatic(it.modifiers) && it.returnType == Void.TYPE &&
                    it.parameterTypes.size == 1 && it.parameterTypes[0] == Canvas::class.java
            }
            if (painter == null) {
                HookLog.skip(ROWS, "the row ring painter is unresolved")
                return false
            }
            XposedBridge.hookMethod(
                painter,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val rows = (param.thisObject as? View)?.getTag(ringKey) as? RingCanvas ?: return
                        val real = param.args[0] as? Canvas ?: return
                        rows.target = real
                        param.args[0] = rows
                    }

                    override fun afterHookedMethod(param: MethodHookParam) {
                        ((param.thisObject as? View)?.getTag(ringKey) as? RingCanvas)?.target = null
                    }
                },
            )
            HookLog.arm(ROWS, "${painter.declaringClass.name}#${painter.name}")
            HookLog.arm(RING, "squircle ring")
            armed = true
        } catch (t: Throwable) {
            HookLog.fail(ROWS, t)
        }
        return armed
    }

    /** Gives a row's thumbnail the squircle mask and ring together, so neither is left round beside the other. */
    fun apply(v: View) {
        if (!armed || v.getTag(ringKey) != null || !resolve(v, ROWS)) return
        val canvas = RingCanvas()
        mask(v, ROWS)
        v.setTag(ringKey, canvas)
    }

    /** The photo is masked by the thumbnail's own corner radius, and WhatsApp reads this one as a squircle. */
    fun mask(v: View, log: String) {
        if (v.getTag(maskKey) != null || !resolve(v, log)) return
        setRadius?.invoke(v, PhotoBake.SQUIRCLE_RADIUS)
        v.setTag(maskKey, true)
        HookLog.hit(log, "squircle mask")
    }

    private fun resolve(v: View, log: String): Boolean {
        if (setRadius != null) return true
        if (tried) return false
        tried = true
        val set = runCatching { v.javaClass.getMethod("setCornerRadius", java.lang.Float.TYPE) }.getOrNull()
        if (set == null) {
            HookLog.skip(log, "the thumbnail's setCornerRadius is unresolved")
            return false
        }
        setRadius = set
        return true
    }

    /** Stands in for the canvas while the thumbnail paints its ring: that method calls only drawOval and drawArc, which become squircle paths. */
    private class RingCanvas : Canvas() {
        @JvmField var target: Canvas? = null

        private val contour = Path()
        private val piece = Path()
        private val measure = PathMeasure()
        private var length = 0f
        private var left = 0f
        private var top = 0f
        private var side = 0f
        private var measured = false
        private var failed = false

        override fun drawOval(oval: RectF, paint: Paint) {
            val out = target ?: return
            if (!failed) {
                try {
                    if (fit(oval)) {
                        out.drawPath(contour, paint)
                        seen()
                        return
                    }
                } catch (t: Throwable) {
                    giveUp(t)
                }
            }
            out.drawOval(oval, paint)
        }

        override fun drawArc(oval: RectF, startAngle: Float, sweepAngle: Float, useCenter: Boolean, paint: Paint) {
            val out = target ?: return
            if (!failed && !useCenter) {
                try {
                    if (arc(out, oval, startAngle, sweepAngle, paint)) return
                } catch (t: Throwable) {
                    giveUp(t)
                }
            }
            out.drawArc(oval, startAngle, sweepAngle, useCenter, paint)
        }

        private fun arc(out: Canvas, oval: RectF, startAngle: Float, sweepAngle: Float, paint: Paint): Boolean {
            if (!fit(oval) || !startAngle.isFinite() || !sweepAngle.isFinite()) return false
            val sweep = abs(sweepAngle)
            // A full sweep is drawn closed, so the stroke has no seam where the stock arc's two halves meet.
            if (sweep >= 360f) {
                out.drawPath(contour, paint)
            } else if (sweep > 0f) {
                if (!measured) {
                    measure.setPath(contour, false)
                    length = measure.length
                    measured = true
                }
                if (!(length > 0f)) return false
                // Angles run clockwise from 3 o'clock, the contour from 12 o'clock, and a segment may cross its start.
                var from = ((if (sweepAngle < 0f) startAngle + sweepAngle else startAngle) + 90f) / 360f
                from -= floor(from)
                val to = from + sweep / 360f
                piece.rewind()
                if (to <= 1f) {
                    measure.getSegment(from * length, to * length, piece, true)
                } else {
                    measure.getSegment(from * length, length, piece, true)
                    measure.getSegment(0f, (to - 1f) * length, piece, true)
                }
                out.drawPath(piece, paint)
            }
            seen()
            return true
        }

        /** Rebuilds the contour only when the rectangle moved, as the painter asks for the same one many times a draw. */
        private fun fit(r: RectF): Boolean {
            val s = minOf(r.width(), r.height())
            if (!(s > 0f) || !s.isFinite() || !r.left.isFinite() || !r.top.isFinite()) return false
            if (s != side || r.left != left || r.top != top) {
                Squircle.ring(contour, r.left, r.top, s)
                left = r.left
                top = r.top
                side = s
                measured = false
            }
            return true
        }

        private fun seen() {
            if (ringLogged) return
            ringLogged = true
            HookLog.hit(RING, "squircle ring")
        }

        private fun giveUp(t: Throwable) {
            failed = true
            HookLog.fail(RING, t)
        }
    }
}
