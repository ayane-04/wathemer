// The effect overlay programs, shared by every painter, and a painter's use of them.
package com.wathemer.app.glass

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi

/** One program per kind, built once; both inputs are children, so no shipped program changes. */
object EffectShader {

    private const val TAG = "WaThemer.EffectShader"
    private const val KINDS = 3

    /** Copy over child, the copy premultiplied; [gain] undoes a dim the glass program applies afterwards. */
    val OVER_AGSL: String = """
        uniform shader image;
        uniform shader fx;
        uniform float tap;
        uniform float gain;

        float4 tapAt(float2 q) {
            return float4(fx.eval(q));
        }

        half4 main(float2 p) {
            float4 c = float4(image.eval(p));
            float2 u = float2(tap, 0.0);
            float2 v = float2(0.0, tap);
            float4 f = tapAt(p) * 0.25
                + (tapAt(p + u) + tapAt(p - u) + tapAt(p + v) + tapAt(p - v)) * 0.125
                + (tapAt(p + u + v) + tapAt(p + u - v) + tapAt(p - u + v) + tapAt(p - u - v)) * 0.0625;
            float3 rgb = f.rgb * gain + c.rgb * (1.0 - f.a);
            float a = f.a + c.a * (1.0 - f.a);
            return half4(half3(rgb), half(a));
        }
    """.trimIndent()

    /** A program and the uniforms last set on it, so an unchanged one is not set again. */
    class Program(val shader: RuntimeShader) {
        var tap = Float.NaN
        var gain = Float.NaN
    }

    private val programs = arrayOfNulls<Program>(KINDS)
    private var placeholder: BitmapShader? = null

    /** Latched once the program fails to compile, so nothing tries it again. */
    private var failed = false

    /** The program for [kind], built at the first ask; null once it has failed to compile. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun program(kind: Int): Program? {
        programs[kind]?.let { return it }
        if (failed) return null
        val rs = runCatching { RuntimeShader(OVER_AGSL) }
            .onSuccess { runCatching { GlassShader.onCompiled?.invoke("effect overlay") } }
            .onFailure {
                failed = true
                Log.e(TAG, "AGSL effect overlay failed to compile", it)
                runCatching { GlassShader.onCompileFailure?.invoke("effect overlay", it) }
            }
            .getOrNull() ?: return null
        return Program(rs).also { programs[kind] = it }
    }

    /** Builds every kind up front, so no list draw has to; false when one will not compile. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun buildAll(): Boolean {
        for (k in 0 until KINDS) {
            if (program(k) == null) {
                EffectBackdrop.programFailed(IllegalStateException("effect overlay did not compile"))
                return false
            }
        }
        return true
    }

    /** Points both inputs of every built program at a clear one-texel picture, so none holds the last effect. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun park() {
        for (i in 0 until KINDS) {
            val p = programs[i] ?: continue
            val e = placeholder ?: clearShader().also { placeholder = it }
            p.shader.setInputShader("image", e)
            p.shader.setInputShader("fx", e)
        }
    }

    private fun clearShader() = BitmapShader(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
}

/** One painter's copy of the effect, placed for the surface it draws; the programs are shared. */
class EffectOverlay {

    companion object {
        const val CONTENT = 0
        const val SHARP = 1
        const val SOFT = 2

        /** What a dim leaves of a colour, floored so a full dim cannot divide by nothing. */
        private const val MIN_KEEP = 0.05f

        /** The gain that undoes a later dim of [dim], so the effect is not dimmed with the wallpaper. */
        fun gainFor(dim: Float): Float = 1f / maxOf(1f - dim, MIN_KEEP)
    }

    private val bitmaps = arrayOfNulls<Bitmap>(EffectBackdrop.SLOTS)
    private val shaders = arrayOfNulls<BitmapShader>(EffectBackdrop.SLOTS)
    private val matrix = Matrix()
    private var copy: BitmapShader? = null
    private var held = false
    private var tap = 0f

    /** Puts the copy where the surface at ([screenX], [screenY]) sees it; false when there is no copy to read. */
    fun place(fx: EffectBackdrop.Frame, screenX: Float, screenY: Float): Boolean {
        val bmp = fx.bitmap
        copy = null
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || bmp == null || bmp.isRecycled) return false
        var s = shaders[fx.slot]
        if (s == null || bitmaps[fx.slot] !== bmp) {
            s = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            // Linear, or the child samples nearest whatever the paint says.
            s.filterMode = BitmapShader.FILTER_MODE_LINEAR
            shaders[fx.slot] = s
            bitmaps[fx.slot] = bmp
            held = true
        }
        matrix.set(fx.place)
        matrix.postTranslate(-screenX, -screenY)
        s.setLocalMatrix(matrix)
        copy = s
        tap = fx.tapPx
        return true
    }

    /** [child] with the copy over it, ready to bind; [child] itself when the program cannot be made. */
    fun over(kind: Int, child: Shader, gain: Float): Shader {
        val fx = copy ?: return child
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return child
        try {
            val p = EffectShader.program(kind)
            if (p == null) {
                EffectBackdrop.programFailed(IllegalStateException("effect overlay did not compile"))
                return child
            }
            if (p.tap != tap) {
                p.shader.setFloatUniform("tap", tap)
                p.tap = tap
            }
            if (p.gain != gain) {
                p.shader.setFloatUniform("gain", gain)
                p.gain = gain
            }
            p.shader.setInputShader("image", child)
            p.shader.setInputShader("fx", fx)
            return p.shader
        } catch (t: Throwable) {
            EffectBackdrop.programFailed(t)
            return child
        }
    }

    /** The pictures go with the effect. */
    fun clear() {
        if (!held) return
        held = false
        copy = null
        for (i in 0 until EffectBackdrop.SLOTS) {
            shaders[i] = null
            bitmaps[i] = null
        }
    }
}
