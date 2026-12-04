package com.wathemer.app.glass

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.util.Log
import android.view.View
import androidx.annotation.RequiresApi
import java.lang.ref.WeakReference
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow

/** The one running reaction; the driver writes it, drawing reads it, main thread only. */
object ReactionFx {

    const val NONE = 0
    const val RIPPLE = 1
    const val HEAT = 2
    const val WOBBLE = 3
    const val BREATH = 4
    const val NUDGE = 5
    const val KINDS = 6

    private const val TAG = "WaThemer.Reaction"

    /** Half the side of the patch a warm-up reads through the programs. */
    private const val SILENT_DP = 16f

    /** Set once at start when a wallpaper reaction was asked for and this Android can run it; the wallpaper view is built reacting only then. */
    @JvmField var armed = false

    /** What is playing on the wallpaper; NONE at rest. */
    @JvmField var kind = NONE

    /** Counts the moments, so a consumer pushes its uniforms once per moment however many surfaces it draws. */
    @JvmField var step = 0

    /** A warm-up run: every program draws, nothing moves, and only a small patch around the origin is read through them. */
    @JvmField var silent = false

    private var target: WeakReference<View>? = null

    /** The wallpaper view on screen, px. */
    @JvmField var viewX = 0f
    @JvmField var viewY = 0f
    @JvmField var viewW = 0f
    @JvmField var viewH = 0f

    /** Where the message landed, screen px, and the screen's density. */
    @JvmField var originX = 0f
    @JvmField var originY = 0f
    @JvmField var density = 1f

    /** The part of the wallpaper view the picture moves in, view px; outside it the plain picture is already right. */
    @JvmField var activeL = 0f
    @JvmField var activeT = 0f
    @JvmField var activeR = 0f
    @JvmField var activeB = 0f

    /** The wallpaper's slide and zoom for a Nudge, view px, about the view's centre. */
    @JvmField var nudgeDx = 0f
    @JvmField var nudgeDy = 0f
    @JvmField var nudgeScale = 1f

    private val clock = FloatArray(4)
    private val aux = FloatArray(4)
    private val rows = FloatArray(9)
    private val nudgeM = Matrix()
    private val loc = IntArray(2)

    /** How long each kind plays, ms. */
    fun lengthMs(kind: Int): Int = when (kind) {
        RIPPLE -> 1500
        HEAT -> 1900
        WOBBLE -> 1900
        BREATH -> 800
        NUDGE -> 600
        else -> 0
    }

    /** True when [v] is the wallpaper view the running reaction plays on. */
    fun isTarget(v: View): Boolean = target?.get() === v

    /** True while a program reads the wallpaper through the reaction, so a surface needs a wrapper of its own. */
    fun reads(): Boolean = kind != NONE && kind != NUDGE && !wrapFailed

    /** Starts [k] on [view] with the message at screen ([ox], [oy]), [quiet] for a warm-up; [moment] sets the first frame. */
    fun begin(k: Int, view: View, ox: Float, oy: Float, d: Float, quiet: Boolean = false) {
        target = WeakReference(view)
        originX = ox
        originY = oy
        density = d
        silent = quiet
        place(view)
        kind = k
        moment(0f)
    }

    /** The view's place on screen, read again each moment in case the window moved. */
    fun place(view: View) {
        view.getLocationOnScreen(loc)
        viewX = loc[0].toFloat()
        viewY = loc[1].toFloat()
        viewW = view.width.toFloat()
        viewH = view.height.toFloat()
    }

    /** Back to rest. */
    fun end() {
        kind = NONE
        silent = false
        target = null
        step++
    }

    /** The slide and zoom as a screen matrix, post-multiplied onto a placement; nothing unless a Nudge is playing. */
    fun nudge(m: Matrix) {
        if (kind == NUDGE) m.postConcat(nudgeM)
    }

    private fun sm(a: Float, b: Float, x: Float): Float {
        val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** Up to 1 at [peak] of the run and back to 0, each leg eased. */
    private fun bump(x: Float, peak: Float): Float = if (x < peak) sm(0f, 1f, x / peak) else 1f - sm(0f, 1f, (x - peak) / (1f - peak))

    /** Sets everything the kind depends on for [t] seconds in. */
    fun moment(t: Float) {
        val d = density
        val ox = originX - viewX
        val oy = originY - viewY
        var l = 0f
        var tp = 0f
        var r = viewW
        var b = viewH
        when (kind) {
            RIPPLE -> {
                val tt = max(t, 0.02f)
                val env = sm(0f, 0.06f, t) * exp(-t / 0.8f) * (1f - sm(1.1f, 1.5f, t))
                val pw = (tt / 0.3f).pow(0.3333f)
                clock[0] = tt
                clock[1] = 1f / tt
                clock[2] = 36f * env
                clock[3] = 0f
                aux[0] = 18f + 5f * tt
                aux[1] = 25f * pw
                aux[2] = 380f * tt - 125f * pw
                aux[3] = 820f * tt
                val reach = aux[3] * d
                l = ox - reach
                tp = oy - reach
                r = ox + reach
                b = oy + reach
            }
            HEAT -> {
                clock[0] = 160f * t
                clock[1] = 700f * t
                clock[2] = 5.5f * d * sm(0f, 0.25f, t) * (1f - sm(1.2f, 1.9f, t))
                clock[3] = 0f
                aux[0] = 1.3f + 1.1f * t
                aux[1] = 2.2f - 1.7f * t
                aux[2] = 0.4f - 0.9f * t
                aux[3] = 3.1f + 1.3f * t
                tp = oy - clock[1] * d
                b = oy + 40f * d
            }
            WOBBLE -> {
                val env = (1f - exp(-t / 0.10f)) * exp(-t / 0.62f) * (1f - sm(1.4f, 1.9f, t))
                clock[0] = 520f * t
                clock[1] = 10f * env * d
                clock[2] = 0f
                clock[3] = 0f
                aux[0] = -7.5f * t
                aux[1] = -3.1f * t
                aux[2] = -6.1f * t + 1f
                aux[3] = 2.3f * t
                val reach = clock[0] * d
                l = ox - reach
                tp = oy - reach
                r = ox + reach
                b = oy + reach
            }
            BREATH -> {
                val g = 1f + 0.55f * bump(t / 0.8f, 0.42f)
                rows.fill(0f)
                rows[0] = g
                rows[4] = g
                rows[8] = g
            }
            NUDGE -> nudgeAt(t, ox, oy)
        }
        if (silent) {
            val s = SILENT_DP * d
            l = ox - s
            tp = oy - s
            r = ox + s
            b = oy + s
        }
        activeL = l.coerceIn(0f, viewW)
        activeT = tp.coerceIn(0f, viewH)
        activeR = r.coerceIn(0f, viewW)
        activeB = b.coerceIn(0f, viewH)
        step++
    }

    /** Toward the message and back, eased, zoomed just enough that no edge shows. */
    private fun nudgeAt(t: Float, ox: Float, oy: Float) {
        val x = t / 0.6f
        val a = if (x < 0.38f) 1f - (1f - x / 0.38f).pow(3) else 1f - sm(0f, 1f, (x - 0.38f) / 0.62f)
        val cx = viewW / 2f
        val cy = viewH / 2f
        val ux = ((ox - cx) / (0.35f * viewW)).coerceIn(-1f, 1f)
        val uy = ((oy - cy) / (0.4f * viewH)).coerceIn(-1f, 1f)
        nudgeDx = a * ux * 5f * density
        nudgeDy = a * uy * 7f * density
        val grow = max(abs(nudgeDx) / cx, abs(nudgeDy) / cy)
        nudgeScale = 1f + grow + 0.002f * a
        nudgeM.setScale(nudgeScale, nudgeScale, viewX + cx, viewY + cy)
        nudgeM.postTranslate(nudgeDx, nudgeDy)
    }

    /** Fills [out] with the part of the wallpaper view the picture moves in. */
    fun activeRect(out: RectF) {
        out.set(activeL, activeT, activeR, activeB)
    }

    /** Pushes the moment to one program; the program was built for [k]. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun push(rs: RuntimeShader, k: Int) {
        when (k) {
            RIPPLE, HEAT, WOBBLE -> {
                rs.setFloatUniform("size", viewW, viewH)
                rs.setFloatUniform("origin", originX - viewX, originY - viewY)
                rs.setFloatUniform("density", density)
                rs.setFloatUniform("clock", clock[0], clock[1], clock[2], clock[3])
                rs.setFloatUniform(if (k == RIPPLE) "hoist" else "phase", aux[0], aux[1], aux[2], aux[3])
            }
            BREATH -> {
                rs.setFloatUniform("row0", rows[0], rows[1], rows[2])
                rs.setFloatUniform("row1", rows[3], rows[4], rows[5])
                rs.setFloatUniform("row2", rows[6], rows[7], rows[8])
            }
        }
    }

    /** The colour matrix of a Breath, row by row. */
    fun row(i: Int, j: Int): Float = rows[i * 3 + j]

    /** Latched when a program cannot be read through, so no frame tries it again. */
    @JvmField var wrapFailed = false

    private val probe by lazy(LazyThreadSafetyMode.NONE) { Paint() }

    /** Only hands [s] to a paint: Android builds the native shader at the first draw, where each surface's net catches a refusal. */
    internal fun check(s: Shader) {
        probe.shader = s
        probe.shader = null
    }

    /** Logs the first failure and stops every surface from trying again. */
    internal fun logWrapFailure(t: Throwable) {
        if (wrapFailed) return
        wrapFailed = true
        Log.w(TAG, "a surface could not read the wallpaper through the reaction", t)
        runCatching { GlassShader.onCompileFailure?.invoke("reaction wrap", t) }
    }
}

/** One surface's reading of a child through the reaction; never shared, since uniforms live on the program; [strength] scales a water bend. */
class ReactionShader(private val strength: Float = 1f) {

    private var rs: RuntimeShader? = null
    private var built = ReactionFx.NONE
    private var pushed = -1

    /** [child] seen through the reaction, or [child] itself when none applies; ([offX], [offY]) is this surface's origin on the wallpaper view, px. */
    fun wrap(child: Shader, offX: Float, offY: Float): Shader {
        if (!ReactionFx.reads() || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return child
        return wrapApi33(child, ReactionFx.kind, offX, offY)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun wrapApi33(child: Shader, kind: Int, offX: Float, offY: Float): Shader {
        try {
            var s = rs
            if (s == null || built != kind) {
                s = WaterShader.newShader(kind)
                rs = s
                built = kind
                pushed = -1
            }
            if (s == null) return child
            if (pushed != ReactionFx.step) {
                ReactionFx.push(s, kind)
                if (kind != ReactionFx.BREATH) s.setFloatUniform("strength", strength)
                pushed = ReactionFx.step
            }
            if (kind != ReactionFx.BREATH) s.setFloatUniform("off", offX, offY)
            s.setInputShader("image", child)
            ReactionFx.check(s)
            return s
        } catch (t: Throwable) {
            ReactionFx.logWrapFailure(t)
            return child
        }
    }
}
