// The Full photo header's picture: the round photo's bitmap across the header, fading at its foot, folding into the small photo.
package com.wathemer.app.hooks.screens

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import com.wathemer.app.util.InfoPhotoRules
import kotlin.math.roundToInt

@SuppressLint("ViewConstructor")
internal class InfoPhotoView(context: Context) : View(context) {

    /** One picture: its bitmap, its shader and the paint that draws it through the bottom fade. */
    private class Layer(val bitmap: Bitmap, fade: Shader) {
        val shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            shader = ComposeShader(this@Layer.shader, fade, PorterDuff.Mode.DST_IN)
        }
    }

    /** The bottom fade in the frame's own unit square, so it never moves while the frame only grows or shrinks. */
    private val fade = LinearGradient(0f, InfoPhotoRules.FADE_FROM, 0f, 1f, FADE_ALPHAS, FADE_STOPS, Shader.TileMode.CLAMP)

    private val fadeMatrix = Matrix()

    private var fadeAt = 0f

    private var current: Layer? = null

    private var previous: Layer? = null

    private var swapStart = 0L

    private val frame = RectF()

    private var radius = 0f

    private var drawn = 1f

    private var top = 0f

    private val topPaint = Paint()

    private var topHold = -1f

    private var topEnd = -1f

    private val photoMatrix = Matrix()

    private val crop = FloatArray(3)

    private val at = IntArray(2)

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        isClickable = false
        isFocusable = false
    }

    // Each draw carries its own alpha, so no layer is ever made for a fade.
    override fun hasOverlappingRendering(): Boolean = false

    val bitmap: Bitmap? get() = current?.bitmap

    /** Shows [b]; a picture already showing fades out under it, so a sharp photo replaces a soft one without a jump. */
    fun show(b: Bitmap, crossFade: Boolean) {
        if (current?.bitmap === b || b.isRecycled) return
        val old = current
        previous = if (crossFade && old != null && !old.bitmap.isRecycled) old else null
        current = Layer(b, fade)
        swapStart = SystemClock.uptimeMillis()
        invalidate()
    }

    /** Lets go of every picture, so a recycled bitmap can never reach a shader. */
    fun clear() {
        if (current == null && previous == null) return
        current = null
        previous = null
        invalidate()
    }

    /** Places the frame in this view's pixels; true when anything changed, and only then is a frame asked for. */
    fun place(l: Float, t: Float, r: Float, b: Float, corner: Float, fadeShift: Float, drawnAlpha: Float, topFade: Float): Boolean {
        if (frame.left == l && frame.top == t && frame.right == r && frame.bottom == b &&
            radius == corner && fadeAt == fadeShift && drawn == drawnAlpha && top == topFade
        ) return false
        frame.set(l, t, r, b)
        radius = corner
        if (fadeAt != fadeShift) {
            fadeAt = fadeShift
            fadeMatrix.setTranslate(0f, fadeShift)
            fade.setLocalMatrix(fadeMatrix)
        }
        drawn = drawnAlpha
        top = topFade
        invalidate()
        return true
    }

    /** True when a point on the screen lies on the photo as it is drawn now. */
    fun hits(screenX: Float, screenY: Float): Boolean {
        if (current == null || drawn <= 0f || visibility != VISIBLE) return false
        getLocationOnScreen(at)
        return InfoPhotoRules.onPhoto(screenX - at[0], screenY - at[1], frame.left, frame.top, frame.right, frame.bottom, radius)
    }

    /** The top fade's shape, from the view's top; it changes only with the bar or the strip above the header. */
    fun topFadeShape(hold: Float, end: Float) {
        if (hold == topHold && end == topEnd) return
        topHold = hold
        topEnd = end
        if (end <= 0f) {
            topPaint.shader = null
        } else {
            val full = (InfoPhotoRules.TOP_FADE_ALPHA shl 24) or InfoPhotoRules.TOP_FADE_RGB
            topPaint.shader = LinearGradient(
                0f, 0f, 0f, end, intArrayOf(full, full, InfoPhotoRules.TOP_FADE_RGB), floatArrayOf(0f, (hold / end).coerceIn(0f, 1f), 1f),
                Shader.TileMode.CLAMP,
            )
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val cur = current ?: return
        // A recycled bitmap must never reach a shader again: rebuilding the shader would throw inside the draw.
        if (cur.bitmap.isRecycled) {
            current = null
            previous = null
            return
        }
        val w = frame.width()
        val h = frame.height()
        if (w < 1f || h < 1f || drawn <= 0f) return
        if (!InfoPhotoRules.centreCrop(w, h, cur.bitmap.width, crop)) return
        // The canvas is the frame's unit square, so only the bitmap's own matrix follows the crop.
        photoMatrix.setScale(crop[0] / w, crop[0] / h)
        photoMatrix.postTranslate(crop[1] / w, crop[2] / h)
        val now = SystemClock.uptimeMillis()
        val t = ((now - swapStart).toFloat() / InfoPhotoRules.CROSSFADE_MS).coerceIn(0f, 1f)
        val prev = previous?.takeIf { t < 1f && !it.bitmap.isRecycled }
        if (prev == null) previous = null
        val save = canvas.save()
        canvas.translate(frame.left, frame.top)
        canvas.scale(w, h)
        val rx = radius / w
        val ry = radius / h
        if (prev != null) {
            prev.shader.setLocalMatrix(photoMatrix)
            prev.paint.alpha = (255f * drawn).toInt()
            canvas.drawRoundRect(0f, 0f, 1f, 1f, rx, ry, prev.paint)
        }
        cur.shader.setLocalMatrix(photoMatrix)
        cur.paint.alpha = (255f * drawn * (if (prev != null) t else 1f)).toInt()
        canvas.drawRoundRect(0f, 0f, 1f, 1f, rx, ry, cur.paint)
        canvas.restoreToCount(save)
        if (top > 0f && topEnd > 0f) {
            topPaint.alpha = (255f * top).toInt()
            canvas.drawRect(0f, 0f, width.toFloat(), topEnd, topPaint)
        }
        // A bounded fade: it asks for frames only until the new picture is all there.
        if (prev != null) postInvalidateOnAnimation()
    }

    private companion object {
        /** Enough stops that the fade's eased curve shows no corners. */
        const val FADE_STEPS = 9

        val FADE_STOPS = FloatArray(FADE_STEPS) { it / (FADE_STEPS - 1f) }

        /** Only their alpha matters to DST_IN; the colour stays off the seeds. */
        val FADE_ALPHAS = IntArray(FADE_STEPS) { ((InfoPhotoRules.fadeOut(FADE_STOPS[it]) * 255f).roundToInt() shl 24) or 0x000001 }
    }
}
