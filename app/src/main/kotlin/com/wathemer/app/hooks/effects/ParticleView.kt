// A fixed pool of sprite particles placed by closed-form motion, so nothing is integrated or allocated per frame.
package com.wathemer.app.hooks.effects

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.wathemer.app.glass.EffectBackdrop
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** A bitmap and the point of it that sits on the particle's position, as fractions of its size. */
internal class Sprite(val bmp: Bitmap, val pivotX: Float = 0.5f, val pivotY: Float = 0.5f)

/** Position after [s] seconds under constant acceleration [a] with linear drag [k] on the velocity. */
internal fun motion(p0: Float, v0: Float, a: Float, k: Float, s: Float): Float {
    if (k <= 0f) return p0 + v0 * s + 0.5f * a * s * s
    val e = exp(-k * s)
    val ak = a / k
    return p0 + ak * s + (v0 - ak) * (1f - e) / k
}

internal class ParticleView(
    ctx: Context,
    private val sprites: Array<Sprite>,
    capacity: Int,
    private val fill: (ParticleView, Int, Int) -> Unit,
) : View(ctx) {

    companion object {
        /** Brightness flickers through the particle's life. */
        const val TWINKLE = 1

        /** Size swells and falls back over the life instead of running from the first size to the last. */
        const val PULSE = 2

        private const val TRAIL_STEP_MS = 30f
    }

    private var n = 0
    private val spr = IntArray(capacity)
    private val delay = FloatArray(capacity)
    private val life = FloatArray(capacity)
    private val px = FloatArray(capacity)
    private val py = FloatArray(capacity)
    private val vx = FloatArray(capacity)
    private val vy = FloatArray(capacity)
    private val ax = FloatArray(capacity)
    private val ay = FloatArray(capacity)
    private val drag = FloatArray(capacity)
    private val rot = FloatArray(capacity)
    private val spin = FloatArray(capacity)
    private val lean = FloatArray(capacity)
    private val s0 = FloatArray(capacity)
    private val s1 = FloatArray(capacity)
    private val peak = FloatArray(capacity)
    private val fadeIn = FloatArray(capacity)
    private val fadeOut = FloatArray(capacity)
    private val swayA = FloatArray(capacity)
    private val swayF = FloatArray(capacity)
    private val swayP = FloatArray(capacity)
    private val flipF = FloatArray(capacity)
    private val flipP = FloatArray(capacity)
    private val flags = IntArray(capacity)
    private val trail = IntArray(capacity)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dst = RectF()
    private var built = false
    private var ticking = false
    private var startMs = -1L
    private var endAt = 0f
    private var finished = false

    /** Called once, on the main thread, after the last particle has gone; the owner removes the view. */
    var onFinished: (() -> Unit)? = null

    private val tick = object : Runnable {
        override fun run() {
            if (!ticking) return
            invalidate()
            postOnAnimation(this)
        }
    }

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onTouchEvent(event: MotionEvent): Boolean = false

    /** Width and height in pixels of sprite [i], for the emitters that size particles by it. */
    fun spriteWidth(i: Int): Float = sprites[i].bmp.width.toFloat()

    fun spriteHeight(i: Int): Float = sprites[i].bmp.height.toFloat()

    fun spritePivotY(i: Int): Float = sprites[i].pivotY

    /** Adds one particle; positions are pixels, velocities pixels per second, [drag] a decay per second, angles degrees. */
    fun add(
        sprite: Int, delayMs: Float, lifeMs: Float,
        x: Float, y: Float, vx: Float = 0f, vy: Float = 0f, ax: Float = 0f, ay: Float = 0f, drag: Float = 0f,
        rot: Float = 0f, spin: Float = 0f, lean: Float = 0f,
        s0: Float = 1f, s1: Float = 1f, alpha: Float = 1f, fadeIn: Float = 0f, fadeOut: Float = 0f,
        swayA: Float = 0f, swayF: Float = 0f, swayP: Float = 0f, flipF: Float = 0f, flipP: Float = 0f,
        flags: Int = 0, trail: Int = 0,
    ) {
        val i = n
        if (i >= spr.size) return
        n = i + 1
        this.spr[i] = sprite; this.delay[i] = delayMs; this.life[i] = lifeMs
        this.px[i] = x; this.py[i] = y; this.vx[i] = vx; this.vy[i] = vy; this.ax[i] = ax; this.ay[i] = ay; this.drag[i] = drag
        this.rot[i] = rot; this.spin[i] = spin; this.lean[i] = lean
        this.s0[i] = s0; this.s1[i] = s1; this.peak[i] = alpha; this.fadeIn[i] = fadeIn; this.fadeOut[i] = fadeOut
        this.swayA[i] = swayA; this.swayF[i] = swayF; this.swayP[i] = swayP; this.flipF[i] = flipF; this.flipP[i] = flipP
        this.flags[i] = flags; this.trail[i] = trail
        if (delayMs + lifeMs > endAt) endAt = delayMs + lifeMs
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        ticking = true
        postOnAnimation(tick)
    }

    override fun onDetachedFromWindow() {
        ticking = false
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (!built && w > 0 && h > 0) {
            built = true
            fill(this, w, h)
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (startMs < 0L) startMs = drawingTime
        val now = (drawingTime - startMs).toFloat()
        for (i in 0 until n) {
            val tt = now - delay[i]
            if (tt < 0f || tt > life[i]) continue
            drawOne(canvas, i, tt)
        }
        if (!finished && built && now > endAt) {
            finished = true
            ticking = false
            // Not removed here: a view cannot leave its parent in the middle of being drawn.
            post { onFinished?.invoke() }
        }
    }

    private fun drawOne(c: Canvas, i: Int, tt: Float) {
        val p = tt / life[i]
        var a = peak[i] * envelope(p, fadeIn[i], fadeOut[i])
        if (flags[i] and TWINKLE != 0) a *= 0.62f + 0.38f * sin(0.045f * tt + swayP[i])
        if (a <= 0.004f) return
        val sprite = sprites[spr[i]]
        val bw = sprite.bmp.width.toFloat()
        val bh = sprite.bmp.height.toFloat()
        dst.set(-bw * sprite.pivotX, -bh * sprite.pivotY, bw * (1f - sprite.pivotX), bh * (1f - sprite.pivotY))
        val scale = if (flags[i] and PULSE != 0) s1[i] * sin(PI.toFloat() * p) else s0[i] + (s1[i] - s0[i]) * p
        if (scale <= 0.002f) return
        val k = drag[i]
        // The glass's blurred copy of the stage has no use for a spark's tail, and each one is another draw.
        val trails = if (EffectBackdrop.capturing) 0 else trail[i]
        // Oldest ghost first, so the head of a spark is the last thing drawn over its own tail.
        for (j in trails downTo 0) {
            val tj = tt - j * TRAIL_STEP_MS
            if (tj < 0f) continue
            val s = tj / 1000f
            val phase = swayF[i] * s + swayP[i]
            val x = motion(px[i], vx[i], ax[i], k, s) + swayA[i] * sin(phase)
            val y = motion(py[i], vy[i], ay[i], k, s)
            val deg = rot[i] + spin[i] * s + lean[i] * cos(phase)
            val fx = if (flipF[i] != 0f) max(abs(cos(flipF[i] * s + flipP[i])), 0.14f) else 1f
            val ghost = if (j == 0) 1f else 0.55f * (1f - j.toFloat() / (trails + 1))
            val sj = if (j == 0) scale else scale * (1f - 0.1f * j)
            paint.alpha = (a * ghost * 255f).toInt().coerceIn(0, 255)
            c.save()
            c.translate(x, y)
            c.rotate(deg)
            c.scale(fx * sj, sj)
            c.drawBitmap(sprite.bmp, null, dst, paint)
            c.restore()
        }
    }

    /** Smoothed in and out, so a particle appears and leaves without a pop. */
    private fun envelope(p: Float, fi: Float, fo: Float): Float {
        var e = 1f
        if (fi > 0f && p < fi) e = p / fi
        if (fo > 0f && p > 1f - fo) e = min(e, (1f - p) / fo)
        e = e.coerceIn(0f, 1f)
        return e * e * (3f - 2f * e)
    }
}
