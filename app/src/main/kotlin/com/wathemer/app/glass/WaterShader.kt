package com.wathemer.app.glass

import android.graphics.RuntimeShader
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import java.util.concurrent.atomic.AtomicBoolean

/** The programs a reaction reads the wallpaper through: three that move the picture like water and one that brightens it; each wraps one child shader. */
object WaterShader {

    private const val TAG = "WaThemer.Water"

    private val HEAD = """
        uniform shader image;
        uniform float2 size;
        uniform float2 off;
        uniform float2 origin;
        uniform float density;
        uniform float strength;
        uniform float4 clock;
    """.trimIndent()

    /** A read pushed past the edge is mirrored back in, so the edge does not smear into stripes. */
    private val TAIL = """
        float2 inside(float2 c) {
            return clamp(size - abs(size - abs(c)), float2(0.5), size - float2(0.5));
        }

        half4 main(float2 p) {
            float2 q = p + off;
            float2 w = water(q) * strength;
            if (w.x == 0.0 && w.y == 0.0) return image.eval(p);
            return image.eval(inside(q + w) - off);
        }
    """.trimIndent()

    /** A drop on the water: the slope of a damped, dispersive ring wave bends the picture; the time-only terms arrive in `clock` and `hoist`. */
    val RIPPLE_AGSL: String = """
        $HEAD
        uniform float4 hoist;

        const float C1 = 89.1;
        const float C3 = 540.1;
        const float XMIN = 380.0;
        const float EDGE2 = 179.0;
        const float AMP = 14000.0;

        float slope(float r, float t) {
            float x = r * clock.y;
            float s = sqrt(max(x * x - XMIN * XMIN, 0.0));
            float u = (x + s) / (3.0 * C3);
            float k = u * u;
            float th = t * u * (u * x - C1 - C3 * k);
            float d = 3.0 * C3 * k - C1;
            float g = smoothstep(0.0, 30.0, r) / sqrt(1.0 + r / 200.0);
            float a = AMP * g * exp(-k * k * hoist.x) * 2.0 * k * sqrt(u) / sqrt(x * sqrt(d * d + EDGE2));
            float z = max((XMIN * t - r) / hoist.y, 0.0);
            a *= exp(-z * sqrt(z));
            return a * k * cos(th);
        }

        float2 water(float2 p) {
            float2 q = (p - origin) / density;
            float r = max(length(q), 2.0);
            if (r < hoist.z || r > hoist.w) return float2(0.0);
            return -clock.z * slope(r, clock.x) * (q / r) * density;
        }

        $TAIL
    """.trimIndent()

    /** Warm air rising from the bubble: waves heading several ways, carried up in a column that widens and fades. */
    val HEAT_AGSL: String = """
        $HEAD
        uniform float4 phase;

        float2 pattern(float2 q) {
            float y = q.y + clock.x;
            float a = sin(0.105 * y + 0.060 * q.x + phase.x) + 0.7 * sin(0.171 * y - 0.092 * q.x + 4.1) + 0.5 * sin(0.083 * q.x + 0.121 * y + phase.y);
            float b = sin(0.097 * y - 0.071 * q.x + phase.z) + 0.7 * sin(0.147 * y + 0.113 * q.x + 5.3) + 0.5 * sin(0.119 * q.x - 0.157 * y + phase.w);
            return float2(a, b) / 2.2;
        }

        float2 water(float2 p) {
            float2 q = (p - origin) / density;
            float up = -q.y;
            float front = smoothstep(0.0, 1.0, (clock.y - up) / 260.0);
            if (front <= 0.0) return float2(0.0);
            float w = 130.0 + 0.55 * max(up, 0.0);
            float column = exp(-q.x * q.x / (2.0 * w * w));
            float base = smoothstep(-40.0, 40.0, up);
            float k = clock.z * column * front * base * exp(-max(up, 0.0) / 700.0);
            if (k < 0.01) return float2(0.0);
            return k * pattern(q);
        }

        $TAIL
    """.trimIndent()

    /** Water that was just knocked: two smooth displacement fields spread from the bubble and die down. */
    val WOBBLE_AGSL: String = """
        $HEAD
        uniform float4 phase;

        float2 water(float2 p) {
            float2 q = (p - origin) / density;
            float r = length(q);
            float reach = smoothstep(0.0, 1.0, (clock.x - r) / 280.0);
            if (reach <= 0.0) return float2(0.0);
            float amp = clock.y * reach / (1.0 + r / 560.0);
            float2 f;
            f.x = sin(0.021 * q.y + 0.009 * q.x + phase.x + 1.7 * sin(0.013 * q.x + phase.y));
            f.y = sin(0.017 * q.x - 0.012 * q.y + phase.z + 1.2 * sin(0.016 * q.y + phase.w));
            return amp * f;
        }

        $TAIL
    """.trimIndent()

    /** Brightness as one 3 by 3 matrix, applied to the colour the child returns. */
    val LIGHT_AGSL: String = """
        uniform shader image;
        uniform float3 row0;
        uniform float3 row1;
        uniform float3 row2;

        half4 main(float2 p) {
            half4 c = image.eval(p);
            float3 v = float3(c.rgb);
            v = float3(dot(row0, v), dot(row1, v), dot(row2, v));
            return half4(half3(clamp(v, float3(0.0), float3(c.a))), c.a);
        }
    """.trimIndent()

    /** Latched once a program fails to compile, per kind, so the failure is not retried per surface. */
    private val failed = BooleanArray(ReactionFx.KINDS)

    /** Programs built ahead on a worker thread, taken by the surfaces that ask. */
    private val ready = Array(ReactionFx.KINDS) { ArrayDeque<RuntimeShader>() }

    private val topping = AtomicBoolean(false)

    /** Builds programs of [kind] off the main thread until [target] are ready; a kind with no program starts nothing. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun topUp(kind: Int, target: Int) {
        if (kind < ReactionFx.RIPPLE || kind > ReactionFx.BREATH || failed[kind] || !topping.compareAndSet(false, true)) return
        Thread {
            try {
                while (synchronized(ready) { ready[kind].size } < target) {
                    val s = compile(kind) ?: break
                    synchronized(ready) { ready[kind].addLast(s) }
                }
            } finally {
                topping.set(false)
            }
        }.apply { name = "wt-fx-warm"; isDaemon = true }.start()
    }

    /** A fresh program for [kind], never shared: uniforms live on the shader, last caller wins; null when it cannot compile. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun newShader(kind: Int): RuntimeShader? {
        if (kind !in 0 until ReactionFx.KINDS) return null
        synchronized(ready) { ready[kind].removeFirstOrNull() }?.let { return it }
        return compile(kind)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun compile(kind: Int): RuntimeShader? {
        if (kind !in 0 until ReactionFx.KINDS || failed[kind]) return null
        val src = when (kind) {
            ReactionFx.RIPPLE -> RIPPLE_AGSL
            ReactionFx.HEAT -> HEAT_AGSL
            ReactionFx.WOBBLE -> WOBBLE_AGSL
            ReactionFx.BREATH -> LIGHT_AGSL
            else -> return null
        }
        return runCatching { RuntimeShader(src) }
            .onSuccess { runCatching { GlassShader.onCompiled?.invoke("reaction $kind") } }
            .onFailure {
                failed[kind] = true
                Log.e(TAG, "AGSL reaction $kind failed to compile", it)
                runCatching { GlassShader.onCompileFailure?.invoke("reaction $kind", it) }
            }
            .getOrNull()
    }
}
