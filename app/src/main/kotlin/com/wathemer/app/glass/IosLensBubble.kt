package com.wathemer.app.glass

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RecordingCanvas
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.ViewTreeObserver
import kotlin.math.ceil

/** iOS style's clear lens on a round button, worn as its foreground: what lies under it and just past its rim, bent outward there, with a plus on top. */
class IosLensBubble(
    private val host: View,
    private val recipe: IosLensRecipe,
    private val glyphColour: Int,
) : Drawable() {

    /** Drawn over [underlay] in the host's own space; it must not hold the host. */
    var source: View? = null

    /** Drawn first, each at its own place on screen, as a pane's wallpaper is. */
    var underlay: List<View> = emptyList()

    /** The lens's radius in px, centred on the host; 0 fills the host. */
    var radius = 0f
        set(v) {
            if (field == v) return
            field = v
            // A new size is a new program: the window and the bend both follow it.
            keyW = -1
            lastW = -1
        }

    private val density = host.resources.displayMetrics.density

    private val shader: RuntimeShader? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) GlassShader.newIosLensShader() else null

    /** The program compiled; without it the button keeps its own look and this draws nothing. */
    val optics: Boolean get() = shader != null

    private val windowNode = RenderNode("wathemer-ios-bubble-window")
    private val lensNode = RenderNode("wathemer-ios-bubble")

    private var recorded = false
    private var broken = false
    private var margin = 0
    private var keyW = -1
    private var keyH = -1
    private val hostAt = IntArray(2)
    private val at = IntArray(2)
    private var lastX = Int.MIN_VALUE
    private var lastY = Int.MIN_VALUE
    private var lastW = -1
    private var lastH = -1
    private var lastMs = 0L

    private val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = glyphColour
    }

    /** Re-records while the button moves and on a heartbeat at rest, so the lens follows the tray's own glass. */
    private val preDraw = ViewTreeObserver.OnPreDrawListener {
        // Guarded whole: the capture draws WhatsApp's own views, and an escape here takes every frame down.
        try {
            step()
        } catch (t: Throwable) {
            broken = true
            recorded = false
            Log.w(LOG_TAG, "plus lens threw, the button keeps its own look", t)
        }
        true
    }

    private val attachListener = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) {
            v.viewTreeObserver.addOnPreDrawListener(preDraw)
        }

        override fun onViewDetachedFromWindow(v: View) {
            v.viewTreeObserver.removeOnPreDrawListener(preDraw)
            windowNode.discardDisplayList()
            lensNode.discardDisplayList()
            recorded = false
        }
    }

    init {
        if (shader != null) {
            host.addOnAttachStateChangeListener(attachListener)
            if (host.isAttachedToWindow) host.viewTreeObserver.addOnPreDrawListener(preDraw)
        }
    }

    private fun step() {
        if (broken || shader == null || !host.isAttachedToWindow) return
        val w = host.width
        val h = host.height
        if (w <= 0 || h <= 0) return
        host.getLocationOnScreen(hostAt)
        val now = SystemClock.uptimeMillis()
        val moved = hostAt[0] != lastX || hostAt[1] != lastY || w != lastW || h != lastH
        if (recorded && !moved && now - lastMs < HEARTBEAT_MS) return
        lastX = hostAt[0]
        lastY = hostAt[1]
        lastW = w
        lastH = h
        lastMs = now
        recorded = record(w, h)
        invalidateSelf()
    }

    /** The window around the button, then the lens over it; false draws the button's own look this frame. */
    private fun record(w: Int, h: Int): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        val rs = shader ?: return false
        // A scaled ancestor shrinks the button on screen; what lies behind it is drawn back at the button's own scale.
        var sx = 1f
        var sy = 1f
        var v: View? = host
        while (v != null) {
            sx *= v.scaleX
            sy *= v.scaleY
            v = v.parent as? View
        }
        if (sx < 0.01f || sy < 0.01f) return false
        val r = if (radius > 0f) minOf(radius, minOf(w, h) / 2f) else minOf(w, h) / 2f
        // A lens smaller than the held tab lens bends as much less, or its rim is all there is of it.
        val bend = (r / (TAB_LENS_HALF_DP * density)).coerceIn(0f, 1f)
        // Room for the outward bend, which reads the page just past the rim.
        val m = ceil(recipe.endReachDp * bend * density).toInt() + 2
        val ww = w + 2 * m
        val wh = h + 2 * m
        windowNode.setPosition(0, 0, ww, wh)
        val c = windowNode.beginRecording(ww, wh)
        BackdropCapture.capturing = true
        try {
            c.translate(m.toFloat(), m.toFloat())
            for (u in underlay) {
                if (u.width <= 0 || u.height <= 0 || u.visibility != View.VISIBLE) continue
                u.getLocationOnScreen(at)
                val save = c.save()
                c.scale(1f / sx, 1f / sy)
                c.translate((at[0] - hostAt[0]).toFloat(), (at[1] - hostAt[1]).toFloat())
                // View.draw skips the view's own alpha, and the wallpaper's dim is carried by it.
                if (u.alpha < 1f) c.saveLayerAlpha(0f, 0f, u.width.toFloat(), u.height.toFloat(), (u.alpha * 255f).toInt().coerceIn(0, 255))
                u.draw(c)
                c.restoreToCount(save)
            }
            source?.takeIf { it.isLaidOut && it.width > 0 && it.height > 0 }?.let { s ->
                s.getLocationOnScreen(at)
                val save = c.save()
                c.translate((at[0] - hostAt[0]) / sx, (at[1] - hostAt[1]) / sy)
                s.draw(c)
                c.restoreToCount(save)
            }
        } finally {
            BackdropCapture.capturing = false
            windowNode.endRecording()
        }
        if (ww != keyW || wh != keyH) {
            keyW = ww
            keyH = wh
            GlassShader.applyIosLensUniforms(rs, recipe, density, ww, wh, r, r, 0f, wh.toFloat(), bend)
            lensNode.setRenderEffect(RenderEffect.createRuntimeShaderEffect(rs, "content"))
        }
        lensNode.setPosition(0, 0, ww, wh)
        val lc = lensNode.beginRecording(ww, wh)
        try {
            lc.drawRenderNode(windowNode)
        } finally {
            lensNode.endRecording()
        }
        margin = m
        return true
    }

    override fun draw(canvas: Canvas) {
        if (!recorded || canvas !is RecordingCanvas) return
        val b = bounds
        val save = canvas.save()
        canvas.translate((b.left - margin).toFloat(), (b.top - margin).toFloat())
        canvas.drawRenderNode(lensNode)
        canvas.restoreToCount(save)
        // The plus over the lens, at WhatsApp's own size; the lens covers WhatsApp's drawing of it.
        val cx = b.exactCenterX()
        val cy = b.exactCenterY()
        val arm = GLYPH_ARM_DP * density
        glyphPaint.strokeWidth = GLYPH_STROKE_DP * density
        canvas.drawLine(cx - arm, cy, cx + arm, cy, glyphPaint)
        canvas.drawLine(cx, cy - arm, cx, cy + arm, glyphPaint)
    }

    override fun setAlpha(alpha: Int) {
        glyphPaint.alpha = alpha * (glyphColour ushr 24) / 255
    }

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    private companion object {
        const val LOG_TAG = "WaThemer.PlusLens"

        /** At rest the lens follows the glass under it this often. */
        const val HEARTBEAT_MS = 250L

        /** Half the held tab lens's height on iOS, the size its bend was fitted at. */
        const val TAB_LENS_HALF_DP = 38f

        /** WhatsApp's own plus, at its own size. */
        const val GLYPH_ARM_DP = 8.17f

        const val GLYPH_STROKE_DP = 2.33f
    }
}
