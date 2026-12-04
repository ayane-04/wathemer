package com.wathemer.app.glass

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import java.util.concurrent.atomic.AtomicBoolean

/** A highlight that crosses a glass edge once; its program reads the glass programs' own bevel and normals, so it bends with the shape. */
object GlassGlint {

    private const val TAG = "WaThemer.Glint"

    /** The shared prelude gives the rounded box and its lens profile; a pack's silhouette is read as the bubble program reads it. */
    val GLINT_AGSL: String = """
        ${GlassShader.sharedPrelude()}

        uniform shader field;
        uniform float  useField;
        uniform float  fieldRange;
        uniform float4 sweep;
        uniform float4 look;

        float fieldInward(float2 p) { return float(field.eval(p).g) * fieldRange; }

        float4 surfaceAtField(float2 fragCoord) {
            float din = fieldInward(fragCoord);
            float t = clamp(din / max(bevel, 1.0), 0.0, 1.0);
            if (t >= 1.0) return float4(0.0, 0.0, 1.0, -din);
            float2 g = -float2(
                fieldInward(fragCoord + float2(1.0, 0.0)) - fieldInward(fragCoord - float2(1.0, 0.0)),
                fieldInward(fragCoord + float2(0.0, 1.0)) - fieldInward(fragCoord - float2(0.0, 1.0))
            );
            float gl = length(g);
            float2 n2 = gl > 0.0001 ? g / gl : float2(0.0, -1.0);
            float2 hp = lensProfile(t);
            float s = (depth / max(bevel, 1.0)) * hp.y;
            float3 n = normalize(float3(n2 * s, 1.0));
            return float4(n.xy, t, -din);
        }

        float bandAt(float s) {
            float a = s > 0.0 ? s / 0.7 : -s / 1.25;
            float k = clamp(1.0 - a, 0.0, 1.0);
            return k * k * (3.0 - 2.0 * k);
        }

        half4 main(float2 fragCoord) {
            float4 sf = useField > 0.5 ? surfaceAtField(fragCoord) : surfaceAt(fragCoord);
            float t = sf.z;
            if (t >= 0.98) return half4(0.0);
            float cov = (useField > 0.5 ? float(field.eval(fragCoord).r) : clamp(0.5 - sf.w, 0.0, 1.0)) * fadeAt(fragCoord);
            if (cov <= 0.002) return half4(0.0);

            float s = ((fragCoord.x - sweep.x) + sweep.z * (fragCoord.y - size.y * 0.5)) * sweep.w / max(sweep.y, 1.0);
            float pr = bandAt(s - look.z);
            float pg = bandAt(s);
            float pb = bandAt(s + look.z);
            if (max(pr, max(pg, pb)) <= 0.002) return half4(0.0);

            float nz = normalZ(sf.xy);
            float tilt = 1.0 - nz;
            float e = max(-sf.w, 0.0);
            float cw = max(look.y, 0.5);
            float core = exp(-e * e / (2.0 * cw * cw));
            float sheen = pow(clamp(tilt * 1.25, 0.0, 1.0), 1.6);
            float q = (t - 0.42) / 0.075;
            float arc = exp(-q * q);
            float spot = exp(-s * s * 16.0);
            float lobe = (core * 0.9 + sheen * 0.34 + arc * 0.12) * (1.0 + 0.85 * spot);

            float len = length(sf.xy);
            float across = len > 0.0001 ? abs(sf.y) / len : 0.5;
            float up = len > 0.0001 ? clamp(-sf.y / len, -1.0, 1.0) : 0.0;
            float dirW = mix(0.2, 1.0, across * across) * (1.0 + look.w * up);

            float3 warm = float3(1.0, 0.972, 0.925);
            float3 c = clamp(warm * float3(pr, pg, pb) * (lobe * dirW * look.x), 0.0, 1.0);
            float a = max(c.r, max(c.g, c.b));
            return half4(half3(c * cov), half(a * cov));
        }
    """.trimIndent()

    private var failed = false

    /** Programs built ahead on a worker thread, taken by the painters that ask. */
    private val ready = ArrayDeque<RuntimeShader>()

    private val topping = AtomicBoolean(false)

    /** Builds programs off the main thread until [target] are ready, so no glint compiles one while it draws. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun topUp(target: Int) {
        if (failed || !topping.compareAndSet(false, true)) return
        Thread {
            try {
                while (synchronized(ready) { ready.size } < target) {
                    val s = compile() ?: break
                    synchronized(ready) { ready.addLast(s) }
                }
            } finally {
                topping.set(false)
            }
        }.apply { name = "wt-glint-warm"; isDaemon = true }.start()
    }

    /** A fresh program for one painter; null when it cannot compile, and the glint is not drawn. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun newShader(): RuntimeShader? {
        synchronized(ready) { ready.removeFirstOrNull() }?.let { return it }
        return compile()
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun compile(): RuntimeShader? {
        if (failed) return null
        return runCatching { RuntimeShader(GLINT_AGSL) }
            .onSuccess { runCatching { GlassShader.onCompiled?.invoke("glint") } }
            .onFailure {
                failed = true
                Log.e(TAG, "AGSL glint failed to compile", it)
                runCatching { GlassShader.onCompileFailure?.invoke("glint", it) }
            }
            .getOrNull()
    }
}

/** One glint over one surface: [u] runs 0 to 1, negative when none; [bandX] and [half] place the band in its px. */
class GlintState {
    @JvmField var u = -1f
    @JvmField var bandX = 0f
    @JvmField var half = 0f

    /** The bubble this runs over, screen px, its flag and its pack silhouette; a pane ignores them. */
    @JvmField val rect = RectF()
    @JvmField var flag = 0
    @JvmField var mask: MaskRef? = null

    val running: Boolean get() = u >= 0f

    fun clear() {
        u = -1f
    }
}

/** One surface's glint: its state, its painter and the radii it draws with, made when the first glint asks for them. */
class GlintKit {
    @JvmField val state = GlintState()
    @JvmField val painter = GlintPainter()
    @JvmField val radii = FloatArray(4)
}

/** Draws one glint over one rect; its own program and paint, since uniforms live on the shader. */
class GlintPainter {

    private val shader: RuntimeShader? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) GlassGlint.newShader() else null
    }

    private val paint = Paint().apply { blendMode = BlendMode.PLUS }
    private val local = Matrix()
    private val fieldMatrix = Matrix()
    private val blank: BitmapShader by lazy {
        BitmapShader(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    }

    /** Draws the glint over the rect at ([left], [top]); [bandX] and [half] are in the rect's own px. */
    fun paint(
        canvas: Canvas,
        left: Float,
        top: Float,
        w: Float,
        h: Float,
        radii: FloatArray,
        params: GlassParams,
        bandX: Float,
        half: Float,
        mask: MaskRef?,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || w <= 1f || h <= 1f) return
        val rs = shader ?: return
        paintApi33(rs, canvas, left, top, w, h, radii, params, bandX, half, mask)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun paintApi33(
        rs: RuntimeShader,
        canvas: Canvas,
        left: Float,
        top: Float,
        w: Float,
        h: Float,
        radii: FloatArray,
        params: GlassParams,
        bandX: Float,
        half: Float,
        mask: MaskRef?,
    ) {
        val d = params.density
        val frac = params.bevelFraction
        val thickness = if (frac > 0f) (minOf(w, h) * frac).coerceAtLeast(1f) else params.bevelThickness
        // Apple's edge is a hairline, so its glint hugs it.
        val reach = if (params.ios != null) thickness.coerceAtMost(IOS_BEVEL_DP * d) else thickness
        val bevel = reach.coerceAtMost(maxOf(params.cornerRadius, 12f * d)).coerceIn(1f, maxOf(1f, minOf(w, h) * 0.5f))
        rs.setFloatUniform("size", w, h)
        rs.setFloatUniform("radii", radii[0], radii[1], radii[2], radii[3])
        rs.setFloatUniform("bevel", bevel)
        rs.setFloatUniform("depth", (bevel * params.depthRatio).coerceAtLeast(0.01f))
        rs.setFloatUniform("cornerSmooth", (bevel * 0.35f).coerceIn(2f, 64f))
        rs.setFloatUniform("expand", 0f, 0f, 0f, 0f)
        rs.setFloatUniform("fadeTop", 0f, 0f)
        rs.setFloatUniform("sweep", bandX, half, SLANT, 1f)
        rs.setFloatUniform("look", STRENGTH, CORE_DP * d, DISPERSION, UPPER_BIAS)
        local.setTranslate(left, top)
        rs.setLocalMatrix(local)
        if (mask != null) {
            val f = mask.field
            fieldMatrix.setScale(mask.w.toFloat() / f.bitmap.width, mask.h.toFloat() / f.bitmap.height)
            f.shader.setLocalMatrix(fieldMatrix)
            rs.setFloatUniform("useField", 1f)
            rs.setFloatUniform("fieldRange", f.rangePxFor(mask.w))
            rs.setInputShader("field", f.shader)
        } else {
            rs.setFloatUniform("useField", 0f)
            rs.setFloatUniform("fieldRange", 0f)
            // Never read with no pack, but the child has to be bound.
            rs.setInputShader("field", blank)
        }
        paint.shader = rs
        canvas.drawRect(left - 1f, top - 1f, left + w + 1f, top + h + 1f, paint)
    }

    private companion object {
        const val SLANT = 0.18f
        const val STRENGTH = 0.92f
        const val CORE_DP = 0.8f
        const val DISPERSION = 0.035f
        const val UPPER_BIAS = 0.35f
        const val IOS_BEVEL_DP = 6f
    }
}
