package com.wathemer.app.glass

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** One bubble of glass, a rounded rect or a pack silhouette, shared by every stamping surface and GlassBubbleDrawable so the material cannot drift; never cache a position here. */
class BubbleGlassPainter(private val density: Float) {

    /** Transmission, dim and light in one pass, built on first use; null falls back to the panes' two programs below. */
    private val fused: RuntimeShader? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) GlassShader.newBubbleShader() else null
    }

    /** The pack's outline is only the glass edge where a program that reads it runs; without one the bubble keeps the rounded rect. */
    fun shapesMasks(ios: Boolean): Boolean = if (ios) iosShader != null else fused != null

    // Compiled only when a bubble has no bitmap to transmit or the fused program failed.
    private val light: RuntimeShader? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) GlassShader.newLightShader() else null
    }
    private val refract: RuntimeShader? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) GlassShader.newRefractShader() else null
    }

    private val fusedPaint = Paint()
    private val lightPaint = Paint()
    private val refractPaint = Paint()
    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dimPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    // Unit-space highlight for the asked-for stroke, aimed by a matrix so a moving pill allocates nothing.
    private var rimShader: LinearGradient? = null
    private var rimShaderColor = 0
    private var rimAngle = Float.NaN
    private var rimCos = 0f
    private var rimSin = 0f
    private val rimMatrix = Matrix()
    private val local = Matrix()
    private val matrix = Matrix()

    private var content: BitmapShader? = null
    private var contentOf: Bitmap? = null
    private var sharpShader: BitmapShader? = null
    private var sharpOf: Bitmap? = null
    private val sharpMatrix = Matrix()

    // What each child reads the wallpaper through while a reaction plays; one each, since uniforms live on the program, made when one first plays.
    private var reactContent: ReactionShader? = null
    private var reactSharp: ReactionShader? = null
    private var reactSoft: ReactionShader? = null

    private fun readContent(child: Shader, x: Float, y: Float): Shader {
        if (!ReactionFx.reads()) return child
        return (reactContent ?: ReactionShader(REACT_STRENGTH).also { reactContent = it }).wrap(child, x, y)
    }

    private fun readSharp(child: Shader, x: Float, y: Float): Shader {
        if (!ReactionFx.reads()) return child
        return (reactSharp ?: ReactionShader(REACT_STRENGTH).also { reactSharp = it }).wrap(child, x, y)
    }

    private fun readSoft(child: Shader, x: Float, y: Float): Shader {
        if (!ReactionFx.reads()) return child
        return (reactSoft ?: ReactionShader(REACT_STRENGTH).also { reactSoft = it }).wrap(child, x, y)
    }

    // One per painter, made when the first copy arrives.
    private var overlay: EffectOverlay? = null

    /** The overlay placed for this surface, or null with no copy to show; it lets go once the effect has left. */
    private fun overlayFor(fx: EffectBackdrop.Frame?, screenX: Float, screenY: Float): EffectOverlay? {
        if (fx == null) {
            overlay?.clear()
            return null
        }
        val o = overlay ?: EffectOverlay().also { overlay = it }
        return if (o.place(fx, screenX, screenY)) o else null
    }

    /** Binds [laid] as [name], or [plain] for good when a program with the effect over it is refused. */
    private fun bind(rs: RuntimeShader, name: String, laid: Shader, plain: Shader) {
        if (laid === plain) {
            rs.setInputShader(name, plain)
            return
        }
        try {
            rs.setInputShader(name, laid)
        } catch (t: Throwable) {
            EffectBackdrop.programFailed(t)
            rs.setInputShader(name, plain)
        }
    }

    private var uniformSharpDim = -1f
    private var uniformDetail = -1f
    private val fieldMatrix = Matrix()
    private var uniformUseField = -1f
    private var uniformFieldRange = -1f

    /** Each draw op snapshots the shader, so per-bubble re-pushes are safe; the guard skips them when nothing changed. */
    private var uniformW = 0f
    // Identity too: a painter shared across drawables must re-push when it is handed another params object.
    private var lastParams: GlassParams? = null
    private var uniformH = 0f
    private var uniformTint = 0
    private var uniformFade = 0f
    private var uniformFadeLen = 0f
    private var uniformDim = -1f
    /** The radii the shader last got, clamped to half the size. */
    private val lastRadii = FloatArray(4)
    private val curRadii = FloatArray(4)
    private val pathRadii = FloatArray(8)
    private var pushedOnce = false
    // Which programs hold the current uniforms; a bubble may switch paths between draws with nothing else changed.
    private var fusedPushed = false
    private var lightPushed = false
    private var refractPushed = false

    /** The per-draw geometry the uniforms derive from; the programs themselves are pushed on demand. */
    private fun prepareParams(params: GlassParams, w: Float, h: Float, tint: Int) {
        params.tintColor = tint
        // Density is the surface's own, so the painter's wins over whatever the params were built with.
        params.density = density
        // Same rule as GlassView.deriveBevel: a fixed dp band is a rim on small surfaces, a hairline on large.
        val frac = params.bevelFraction
        if (frac > 0f) params.bevelThickness = (minOf(w, h) * frac).coerceAtLeast(1f)
    }

    /** The one BitmapShader for this bitmap, linear because a RuntimeShader child never sees the paint's filter flag. */
    private fun contentShaderFor(bmp: Bitmap): BitmapShader {
        var cs = content
        if (cs == null || contentOf !== bmp) {
            cs = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) cs.filterMode = BitmapShader.FILTER_MODE_LINEAR
            content = cs
            contentOf = bmp
        }
        return cs
    }

    /** The sharp source's shader, the same way; the wallpaper bitmap is shared, so this caches per painter like the copy's. */
    private fun sharpShaderFor(bmp: Bitmap): BitmapShader {
        var ss = sharpShader
        if (ss == null || sharpOf !== bmp) {
            ss = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) ss.filterMode = BitmapShader.FILTER_MODE_LINEAR
            sharpShader = ss
            sharpOf = bmp
        }
        return ss
    }

    /** This draw's gradient axis in the bubble's own pixels: its start, then its direction over its length squared. */
    private val axisNow = FloatArray(4)

    // One per program: each holds its own uniforms.
    private val fusedGradient = GradientSent()
    private val iosGradient = GradientSent()

    /** Fills [axisNow] from [a], screen x0 y0 x1 y1, for a bubble at [sx], [sy]; false for an axis with no length. */
    private fun axisFor(a: FloatArray, sx: Float, sy: Float): Boolean {
        val dx = a[2] - a[0]
        val dy = a[3] - a[1]
        val l2 = dx * dx + dy * dy
        if (l2 < 1e-4f) return false
        axisNow[0] = a[0] - sx
        axisNow[1] = a[1] - sy
        axisNow[2] = dx / l2
        axisNow[3] = dy / l2
        return true
    }

    /** The two tints mixed straight at [x], [y] along [axisNow], as the programs mix them. */
    private fun mixAt(from: Int, to: Int, x: Float, y: Float): Int {
        val t = ((x - axisNow[0]) * axisNow[2] + (y - axisNow[1]) * axisNow[3]).coerceIn(0f, 1f)
        return (mixByte(from, to, 24, t) shl 24) or (mixByte(from, to, 16, t) shl 16) or
            (mixByte(from, to, 8, t) shl 8) or mixByte(from, to, 0, t)
    }

    private fun mixByte(a: Int, b: Int, shift: Int, t: Float): Int {
        val ca = (a ushr shift) and 0xFF
        val cb = (b ushr shift) and 0xFF
        return (ca + (cb - ca) * t + 0.5f).toInt().coerceIn(0, 255)
    }

    /** What one program holds of a gradient tint, so a draw sends only what moved; a zero axis is the one tint. */
    private class GradientSent {
        private var on = false
        private var to = 0
        private val axis = FloatArray(4)

        // The first draw states the axis either way, so a new program never rests on its uniforms' starting values.
        private var stated = false

        fun send(rs: RuntimeShader, grad: Boolean, tint2: Int, ax: FloatArray) {
            if (!grad) {
                if (on || !stated) rs.setFloatUniform("tintAxis", 0f, 0f, 0f, 0f)
                on = false
                stated = true
                return
            }
            stated = true
            if (!on || tint2 != to) {
                rs.setFloatUniform(
                    "tint2",
                    ((tint2 shr 16) and 0xFF) / 255f, ((tint2 shr 8) and 0xFF) / 255f, (tint2 and 0xFF) / 255f, (tint2 ushr 24) / 255f,
                )
                to = tint2
            }
            if (!on || !ax.contentEquals(axis)) {
                rs.setFloatUniform("tintAxis", ax[0], ax[1], ax[2], ax[3])
                ax.copyInto(axis)
            }
            on = true
        }
    }

    /** Paint one bubble; screenX/screenY are [clip]'s screen position, passed per draw and never cached. */
    fun paint(
        canvas: Canvas,
        clip: RectF,
        params: GlassParams,
        tint: Int,
        bmp: Bitmap?,
        place: Matrix?,
        screenX: Float,
        screenY: Float,
        dim: Float,
        rimColor: Int,
        rimWidth: Float,
        /** Screen y where the dissolve begins, plus length; the list's fading edge cannot reach the glass layer. */
        fadeLineScreenY: Float = 0f,
        fadeLen: Float = 0f,
        /** Per-corner radii (TL, TR, BR, BL) in px; null keeps the uniform radius. Caller-owned scratch, copied here. */
        radii: FloatArray? = null,
        /** The wallpaper source and its screen placement for the rim, and the dim the copy carries that the source does not. */
        sharp: Bitmap? = null,
        sharpPlace: Matrix? = null,
        sharpDim: Float = 0f,
        /** Draw the stroke even with the light program present; for a surface that transmits nothing. */
        forceRim: Boolean = false,
        /** The pack silhouette this bubble takes as its edge, fused path only; null keeps the rounded rect. */
        mask: MaskRef? = null,
        /** The window's record, for iOS style's two copies; null leaves it [bmp] alone. */
        rec: WallpaperRecord? = null,
        /** A colour iOS style lays over its glass, straight; only a selection carries one. */
        iosTint: Int = 0,
        /** The playing effect's copy, seen through the glass over the wallpaper; null leaves the wallpaper alone. */
        fx: EffectBackdrop.Frame? = null,
        /** A gradient's second tint and its axis in screen pixels, x0 y0 x1 y1; null keeps the one tint. */
        tint2: Int = 0,
        tintAxis: FloatArray? = null,
    ) {
        if (clip.width() <= 0f || clip.height() <= 0f) return
        val grad = tintAxis != null && axisFor(tintAxis, screenX, screenY)
        val ios = params.ios
        if (ios != null) {
            paintIos(canvas, clip, ios, params.cornerRadius, bmp, place, rec, screenX, screenY, dim, fadeLineScreenY, fadeLen, radii, mask, iosTint, fx, grad, tint2)
            return
        }
        // Where no program mixes the two, the bubble takes the colour at its middle.
        val mixes = fused != null && bmp != null && place != null && bmp.width > 0 && bmp.height > 0
        val tintNow = if (grad && !mixes) mixAt(tint, tint2, clip.width() / 2f, clip.height() / 2f) else tint
        val rcap = minOf(clip.height() / 2f, clip.width() / 2f)
        val r = minOf(params.cornerRadius, rcap)
        // The shader's shape is its radii, so they are clamped like the path's; unclamped, a short bubble bulges past its clip.
        if (radii == null) {
            curRadii[0] = r
            curRadii[1] = r
            curRadii[2] = r
            curRadii[3] = r
        } else {
            for (i in 0 until 4) curRadii[i] = minOf(radii[i], rcap)
        }
        val radiiChanged = !pushedOnce || curRadii[0] != lastRadii[0] || curRadii[1] != lastRadii[1] ||
            curRadii[2] != lastRadii[2] || curRadii[3] != lastRadii[3]
        // The fade offset moves with the bubble, so it belongs in the change test, not a per-size push.
        val fadeOffset = if (fadeLen > 0f) fadeLineScreenY - screenY else 0f
        val dimNow = dim.coerceIn(0f, 1f)
        val sharpDimNow = sharpDim.coerceIn(0f, 1f)
        // No source means no rim for this draw, so the detail is pushed as zero.
        val hasSharp = sharp != null && sharpPlace != null && sharp.width > 0 && sharp.height > 0 && !sharp.isRecycled
        val detailNow = if (hasSharp) params.detail else 0f
        // The field is a fused-path input; the two-program path keeps the rounded rect whatever the pack says.
        val useFieldNow = if (mask != null && fused != null) 1f else 0f
        val fieldRangeNow = if (mask != null && useFieldNow > 0f) mask.field.rangePxFor(mask.w) else 0f
        if (params !== lastParams || clip.width() != uniformW || clip.height() != uniformH || tintNow != uniformTint ||
            fadeOffset != uniformFade || fadeLen != uniformFadeLen || radiiChanged || dimNow != uniformDim ||
            sharpDimNow != uniformSharpDim || detailNow != uniformDetail ||
            useFieldNow != uniformUseField || fieldRangeNow != uniformFieldRange
        ) {
            lastParams = params
            uniformW = clip.width()
            uniformH = clip.height()
            uniformTint = tintNow
            uniformFade = fadeOffset
            uniformFadeLen = fadeLen
            uniformDim = dimNow
            uniformSharpDim = sharpDimNow
            uniformDetail = detailNow
            uniformUseField = useFieldNow
            uniformFieldRange = fieldRangeNow
            curRadii.copyInto(lastRadii)
            pushedOnce = true
            params.cornerRadii = lastRadii
            tintPaint.color = tintNow
            params.fadeTopOffsetPx = fadeOffset
            params.fadeTopLenPx = fadeLen
            prepareParams(params, uniformW, uniformH, tintNow)
            fusedPushed = false
            lightPushed = false
            refractPushed = false
        }
        val iw = uniformW.toInt().coerceAtLeast(1)
        val ih = uniformH.toInt().coerceAtLeast(1)
        // Translate the shader, not the canvas: on the fallback path moving the canvas would move the clip path too.
        local.setTranslate(clip.left, clip.top)

        val fs = fused
        if (fs != null && bmp != null && place != null && bmp.width > 0 && bmp.height > 0) {
            if (!fusedPushed) {
                GlassShader.applyBubbleUniforms(
                    fs, params, iw, ih, density, dimNow, sharpDimNow, detailNow, useFieldNow, fieldRangeNow,
                )
                fusedPushed = true
            }
            fusedGradient.send(fs, grad, tint2, axisNow)
            fs.setLocalMatrix(local)
            // Bitmap to shader space: place maps bitmap to screen; subtract the bubble's screen origin.
            matrix.set(place)
            ReactionFx.nudge(matrix)
            matrix.postTranslate(-screenX, -screenY)
            val cs = contentShaderFor(bmp)
            cs.setLocalMatrix(matrix)
            val reactX = screenX - ReactionFx.viewX
            val reactY = screenY - ReactionFx.viewY
            val over = overlayFor(fx, screenX, screenY)
            val contentPlain = readContent(cs, reactX, reactY)
            // The program dims after the children, so the effect is given back what it will lose.
            val contentLaid = over?.over(EffectOverlay.CONTENT, contentPlain, EffectOverlay.gainFor(dimNow)) ?: contentPlain
            // Rebind every draw, after setLocalMatrix: it discards the native instance the binding stored.
            bind(fs, "content", contentLaid, contentPlain)
            // The sharp child the same way; with no source the copy stands in, so the child is never unbound.
            if (hasSharp) {
                sharpMatrix.set(sharpPlace)
                ReactionFx.nudge(sharpMatrix)
                sharpMatrix.postTranslate(-screenX, -screenY)
                val ss = sharpShaderFor(sharp)
                ss.setLocalMatrix(sharpMatrix)
                val sharpPlain = readSharp(ss, reactX, reactY)
                val sharpLaid = over?.over(EffectOverlay.SHARP, sharpPlain, EffectOverlay.gainFor(dimNow) * EffectOverlay.gainFor(sharpDimNow)) ?: sharpPlain
                bind(fs, "sharp", sharpLaid, sharpPlain)
            } else {
                bind(fs, "sharp", contentLaid, contentPlain)
            }
            // Bound every draw like the others; with no pack it points at the copy and is never read.
            if (mask != null && useFieldNow > 0f) {
                val f = mask.field
                fieldMatrix.setScale(mask.w.toFloat() / f.bitmap.width, mask.h.toFloat() / f.bitmap.height)
                f.shader.setLocalMatrix(fieldMatrix)
                fs.setInputShader("field", f.shader)
            } else {
                fs.setInputShader("field", cs)
            }
            // Re-assigned every draw: the Paint must snapshot this bubble's uniforms, not the last one's.
            fusedPaint.shader = fs
            // One pixel past the rect, so edge pixels whose centres fall outside still get their coverage; the shader returns 0 there.
            canvas.drawRect(clip.left - 1f, clip.top - 1f, clip.right + 1f, clip.bottom + 1f, fusedPaint)
            return
        }

        // Two-program path: a bubble with nothing to transmit or no fused program; below Tiramisu neither program exists and the copy is drawn plain.
        val ls = light
        val rs = refract
        if (ls != null && !lightPushed) {
            GlassShader.applyLightUniforms(ls, params, iw, ih, density = density)
            lightPushed = true
        }
        if (rs != null && !refractPushed) {
            GlassShader.applyRefractUniforms(rs, params, iw, ih)
            refractPushed = true
        }
        path.reset()
        if (radii == null) {
            path.addRoundRect(clip, r, r, Path.Direction.CW)
        } else {
            for (i in 0 until 4) {
                pathRadii[i * 2] = curRadii[i]
                pathRadii[i * 2 + 1] = curRadii[i]
            }
            path.addRoundRect(clip, pathRadii, Path.Direction.CW)
        }
        ls?.setLocalMatrix(local)
        rs?.setLocalMatrix(local)

        val save = canvas.save()
        canvas.clipPath(path)

        var transmitted = false
        if (bmp != null && place != null && bmp.width > 0 && bmp.height > 0) {
            matrix.set(place)
            ReactionFx.nudge(matrix)
            matrix.postTranslate(-screenX, -screenY)
            if (rs != null) {
                val cs = contentShaderFor(bmp)
                cs.setLocalMatrix(matrix)
                rs.setInputShader("content", cs)
                refractPaint.shader = rs
                canvas.drawRect(clip, refractPaint)
            } else {
                matrix.postTranslate(clip.left, clip.top)
                canvas.drawBitmap(bmp, matrix, bmpPaint)
            }
            if (dimNow > 0f) {
                dimPaint.color = ((dimNow * 255f).toInt() shl 24)
                if (radii == null) canvas.drawRoundRect(clip, r, r, dimPaint) else canvas.drawPath(path, dimPaint)
            }
            transmitted = true
        }
        // Light and tint on top, as GlassView.onDraw does: the light program reads no image.
        if (ls != null) {
            lightPaint.shader = ls
            canvas.drawRect(clip, lightPaint)
        } else if (tintNow ushr 24 != 0) {
            if (radii == null) canvas.drawRoundRect(clip, r, r, tintPaint) else canvas.drawPath(path, tintPaint)
        }
        canvas.restoreToCount(save)

        // Fallback rim, or one asked for: a surface with nothing to transmit has only the Fresnel ring, and a hard line is what makes it read as glass.
        if ((ls == null || forceRim) && !transmitted && rimWidth > 0f && rimColor ushr 24 != 0) {
            tintPaint.color = rimColor
            tintPaint.style = Paint.Style.STROKE
            tintPaint.strokeWidth = rimWidth
            val h = rimWidth / 2f
            clip.inset(h, h)
            // Lit at both ends of the light axis and clear across the middle, as a pane's own stroke is.
            if (forceRim) aimRimHighlight(clip, params.rimStrokeAngle, rimColor)
            // Uniform corners on purpose: merging is not worth a path stroke here.
            canvas.drawRoundRect(clip, r - h, r - h, tintPaint)
            clip.inset(-h, -h)
            tintPaint.shader = null
            tintPaint.style = Paint.Style.FILL
            // Restore the colour too: a matching-key bubble skips the guarded set and would fill rim-coloured.
            tintPaint.color = tintNow
        }
    }

    // ── iOS style ──────────────────────────────────────────────────────────────────────
    // Apple's material over the same copies, in its own program; a painter that never draws iOS compiles nothing for it.
    private val iosShader: RuntimeShader? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) GlassShader.newIosStampShader() else null
    }
    private val iosPaint = Paint()
    private val flatPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val liftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { blendMode = BlendMode.PLUS }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hairPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val iosRadii = FloatArray(4)
    private var softShader: BitmapShader? = null
    private var softOf: Bitmap? = null
    private val softMatrix = Matrix()
    private val inverse = Matrix()
    private val samplePts = FloatArray(18)
    private var flatFilters = HashMap<Int, ColorFilter>()
    private var flatFiltersOf: IosRecipe? = null

    // What the program last got; each draw op keeps the uniforms it was recorded with, so only what moved is sent.
    private var sentRecipe: IosRecipe? = null
    private var sentW = Float.NaN
    private var sentH = Float.NaN
    private val sentRadii = FloatArray(4) { Float.NaN }
    private var sentFade = Float.NaN
    private var sentFadeLen = Float.NaN
    private var sentDeepMix = Float.NaN
    private var sentCopyDim = Float.NaN
    private var sentFill = Float.NaN
    private var sentAmbient = Float.NaN
    private var sentTint = 0
    private var tintSent = false
    private var sentUseField = Float.NaN
    private var sentFieldRange = Float.NaN

    /** The light copy's shader, cached apart from the deep one's so a stamp binding both rebuilds neither. */
    private fun softShaderFor(bmp: Bitmap): BitmapShader {
        var ss = softShader
        if (ss == null || softOf !== bmp) {
            ss = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) ss.filterMode = BitmapShader.FILTER_MODE_LINEAR
            softShader = ss
            softOf = bmp
        }
        return ss
    }

    /** iOS style: the stamp program over the deep copy and the light one, or Apple's frost without the bend where it cannot run. */
    private fun paintIos(
        canvas: Canvas,
        clip: RectF,
        ios: IosRecipe,
        cornerRadius: Float,
        bmp: Bitmap?,
        place: Matrix?,
        rec: WallpaperRecord?,
        screenX: Float,
        screenY: Float,
        dim: Float,
        fadeLineScreenY: Float,
        fadeLen: Float,
        radii: FloatArray?,
        mask: MaskRef?,
        tint: Int,
        fx: EffectBackdrop.Frame?,
        grad: Boolean,
        tint2: Int,
    ) {
        val w = clip.width()
        val h = clip.height()
        val rcap = minOf(w, h) / 2f
        for (i in 0 until 4) iosRadii[i] = minOf(radii?.get(i) ?: cornerRadius, rcap)
        // The record's copies where it has them; a caller with only its own bitmap gets that bitmap alone.
        val recPlace = rec?.bubblePlacement
        val fromRec = rec?.bubble != null && recPlace != null
        val deep = if (fromRec) rec.bubble else bmp
        val deepPlace = if (fromRec) recPlace else place
        val copyDim = (if (fromRec) rec.bubbleDim else dim).coerceIn(0f, 1f)
        val hasDeep = deep != null && deepPlace != null && deep.width > 0 && deep.height > 0 && !deep.isRecycled
        val soft = if (fromRec) rec.selection else null
        val softPlace = if (fromRec) rec.selectionPlacement else null
        val hasSoft = hasDeep && soft != null && softPlace != null && soft.width > 0 && soft.height > 0 && !soft.isRecycled
        val iw = w.toInt().coerceAtLeast(1)
        val ih = h.toInt().coerceAtLeast(1)
        // Apple's frost for this size, never past the slider's, as the panes are held.
        val cap = GlassParams.iosFrostCap
        val frost = ios.sigma(density, iw, ih).let { if (cap > 0f) minOf(it, cap) else it }
        val deepMix = if (hasSoft && rec != null) mixFor(frost, rec.selectionSigma, rec.bubbleSigma) else 1f
        val fill = ios.fillOpacityAt(minOf(w, h) * 0.5f / density)
        val avg = if (hasDeep) averageLuma(deep, deepPlace, screenX, screenY, w, h) * (1f - copyDim) else 0f
        val ambient = ambientFor(ios, avg)
        val rs = if (canvas.isHardwareAccelerated) iosShader else null
        if (rs == null || !hasDeep) {
            val flatTint = if (grad) mixAt(tint, tint2, w / 2f, h / 2f) else tint
            paintIosFlat(canvas, clip, ios, if (hasDeep) deep else null, deepPlace, screenX, screenY, copyDim, fill, avg, ambient, flatTint)
            return
        }
        if (sentRecipe !== ios) {
            GlassShader.applyIosStampRecipe(rs, ios, density)
            sentRecipe = ios
        }
        if (w != sentW || h != sentH) {
            rs.setFloatUniform("size", w, h)
            sentW = w
            sentH = h
        }
        if (!iosRadii.contentEquals(sentRadii)) {
            rs.setFloatUniform("radii", iosRadii[0], iosRadii[1], iosRadii[2], iosRadii[3])
            iosRadii.copyInto(sentRadii)
        }
        val fadeOffset = if (fadeLen > 0f) fadeLineScreenY - screenY else 0f
        if (fadeOffset != sentFade || fadeLen != sentFadeLen) {
            rs.setFloatUniform("fadeTop", fadeOffset, fadeLen)
            sentFade = fadeOffset
            sentFadeLen = fadeLen
        }
        if (deepMix != sentDeepMix) {
            rs.setFloatUniform("deepMix", deepMix)
            sentDeepMix = deepMix
        }
        if (copyDim != sentCopyDim) {
            rs.setFloatUniform("copyDim", copyDim)
            sentCopyDim = copyDim
        }
        if (fill != sentFill) {
            rs.setFloatUniform("fillOpacity", fill)
            sentFill = fill
        }
        if (ambient != sentAmbient) {
            rs.setFloatUniform("ambient", ambient)
            sentAmbient = ambient
        }
        if (!tintSent || tint != sentTint) {
            rs.setFloatUniform(
                "tint",
                ((tint shr 16) and 0xFF) / 255f, ((tint shr 8) and 0xFF) / 255f, (tint and 0xFF) / 255f, (tint ushr 24) / 255f,
            )
            sentTint = tint
            tintSent = true
        }
        iosGradient.send(rs, grad, tint2, axisNow)
        val useField = if (mask != null) 1f else 0f
        val fieldRange = if (mask != null) mask.field.rangePxFor(mask.w) else 0f
        if (useField != sentUseField || fieldRange != sentFieldRange) {
            rs.setFloatUniform("useField", useField)
            rs.setFloatUniform("fieldRange", fieldRange)
            sentUseField = useField
            sentFieldRange = fieldRange
        }
        local.setTranslate(clip.left, clip.top)
        rs.setLocalMatrix(local)
        matrix.set(deepPlace)
        ReactionFx.nudge(matrix)
        matrix.postTranslate(-screenX, -screenY)
        val cs = contentShaderFor(deep)
        cs.setLocalMatrix(matrix)
        val reactX = screenX - ReactionFx.viewX
        val reactY = screenY - ReactionFx.viewY
        val over = overlayFor(fx, screenX, screenY)
        val contentPlain = readContent(cs, reactX, reactY)
        // The deep copy is dimmed by the program when it was not folded; the light one always carries its dim.
        val contentLaid = over?.over(EffectOverlay.CONTENT, contentPlain, EffectOverlay.gainFor(copyDim)) ?: contentPlain
        // Every child rebound each draw, after its matrix, as the fused path does.
        bind(rs, "content", contentLaid, contentPlain)
        if (hasSoft) {
            softMatrix.set(softPlace)
            ReactionFx.nudge(softMatrix)
            softMatrix.postTranslate(-screenX, -screenY)
            val ss = softShaderFor(soft)
            ss.setLocalMatrix(softMatrix)
            val softPlain = readSoft(ss, reactX, reactY)
            val softLaid = over?.over(EffectOverlay.SOFT, softPlain, 1f) ?: softPlain
            bind(rs, "soft", softLaid, softPlain)
        } else {
            bind(rs, "soft", contentLaid, contentPlain)
        }
        if (mask != null) {
            val f = mask.field
            fieldMatrix.setScale(mask.w.toFloat() / f.bitmap.width, mask.h.toFloat() / f.bitmap.height)
            f.shader.setLocalMatrix(fieldMatrix)
            rs.setInputShader("field", f.shader)
        } else {
            rs.setInputShader("field", cs)
        }
        iosPaint.shader = rs
        canvas.drawRect(clip.left - 1f, clip.top - 1f, clip.right + 1f, clip.bottom + 1f, iosPaint)
    }

    /** The deep copy's share of the frost: where this size's sigma falls between the light copy's and the deep one's. */
    private fun mixFor(target: Float, softSigma: Float, deepSigma: Float): Float {
        if (softSigma <= 0f || deepSigma <= softSigma) return 1f
        return ((target - softSigma) / (deepSigma - softSigma)).coerceIn(0f, 1f)
    }

    /** The copy's mean brightness under the stamp from a 3 by 3 grid, as the panes' program takes it; 0 when it cannot be read. */
    private fun averageLuma(bmp: Bitmap, place: Matrix, sx: Float, sy: Float, w: Float, h: Float): Float {
        if (!place.invert(inverse)) return 0f
        var k = 0
        for (j in 0 until 3) {
            for (i in 0 until 3) {
                samplePts[k++] = sx + w * (i + 0.5f) / 3f
                samplePts[k++] = sy + h * (j + 0.5f) / 3f
            }
        }
        inverse.mapPoints(samplePts)
        val bw = bmp.width
        val bh = bmp.height
        var sum = 0f
        try {
            for (n in 0 until 9) {
                val c = bmp.getPixel(samplePts[2 * n].toInt().coerceIn(0, bw - 1), samplePts[2 * n + 1].toInt().coerceIn(0, bh - 1))
                sum += 0.2126f * ((c shr 16) and 0xFF) + 0.7152f * ((c shr 8) and 0xFF) + 0.0722f * (c and 0xFF)
            }
        } catch (e: IllegalStateException) {
            // A hardware bitmap cannot be read back; the glass then takes no lift.
            return 0f
        }
        return sum / (9f * 255f)
    }

    /** Apple's frost without the bend: the copy through the recipe's colour, its lift laid flat, the tint, then the hairline. */
    private fun paintIosFlat(
        canvas: Canvas,
        clip: RectF,
        ios: IosRecipe,
        deep: Bitmap?,
        deepPlace: Matrix?,
        screenX: Float,
        screenY: Float,
        copyDim: Float,
        fill: Float,
        avg: Float,
        ambient: Float,
        tint: Int,
    ) {
        path.reset()
        for (i in 0 until 4) {
            pathRadii[i * 2] = iosRadii[i]
            pathRadii[i * 2 + 1] = iosRadii[i]
        }
        path.addRoundRect(clip, pathRadii, Path.Direction.CW)
        if (deep != null && deepPlace != null) {
            matrix.set(deepPlace)
            ReactionFx.nudge(matrix)
            matrix.postTranslate(clip.left - screenX, clip.top - screenY)
            val cs = contentShaderFor(deep)
            cs.setLocalMatrix(matrix)
            flatPaint.shader = cs
            flatPaint.colorFilter = flatFilter(ios, fill, copyDim)
            canvas.drawPath(path, flatPaint)
            flatPaint.shader = null
            // The lift is a per-pixel add in the program; flat, it takes the mean brightness for the pixel's own.
            val lift = (ambient * (1f - 0.6f * avg) * 255f).toInt().coerceIn(0, 255)
            if (lift > 0) {
                liftPaint.color = Color.rgb(lift, lift, lift)
                canvas.drawPath(path, liftPaint)
            }
        } else {
            // Nothing to transmit: the recipe's fill alone over whatever is behind.
            fillPaint.color = ((fill * 255f).toInt().coerceIn(0, 255) shl 24) or (ios.fillColor and 0xFFFFFF)
            canvas.drawPath(path, fillPaint)
        }
        if (tint ushr 24 != 0) {
            fillPaint.color = tint
            canvas.drawPath(path, fillPaint)
        }
        val sw = IosFrost.rimBand(ios.rimMixWidth, ios.rimMixCut) * density
        val a = IosFrost.rimAverage(ios.rimMix, ios.rimMixWidth, ios.rimMixCut)
        if (sw > 0f && a > 0f) {
            hairPaint.strokeWidth = sw
            hairPaint.color = Color.argb((a * 255f).toInt().coerceIn(0, 255), 255, 255, 255)
            val hs = sw / 2f
            clip.inset(hs, hs)
            // Uniform corners, as the stroke above draws them.
            val r = (minOf(iosRadii[0], iosRadii[1], minOf(iosRadii[2], iosRadii[3])) - hs).coerceAtLeast(0f)
            canvas.drawRoundRect(clip, r, r, hairPaint)
            clip.inset(-hs, -hs)
        }
    }

    /** The recipe's colour as one matrix, keyed by its fill and the copy's dim in 8 bits each; a few sizes share each. */
    private fun flatFilter(ios: IosRecipe, fill: Float, copyDim: Float): ColorFilter {
        if (flatFiltersOf !== ios) {
            flatFilters = HashMap()
            flatFiltersOf = ios
        }
        val key = ((fill * 255f).toInt() shl 8) or (copyDim * 255f).toInt()
        return flatFilters.getOrPut(key) { IosFrost.stampFilter(ios, (key shr 8) / 255f, (key and 0xFF) / 255f) }
    }

    /** Point the stroke's gradient down the light axis and stretch it across this rect, without allocating. */
    private fun aimRimHighlight(box: RectF, angle: Float, color: Int) {
        var g = rimShader
        if (g == null || rimShaderColor != color) {
            g = LinearGradient(
                0f, 0f, 1f, 0f,
                intArrayOf(color, color and 0x00FFFFFF, color),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP,
            )
            rimShader = g
            rimShaderColor = color
        }
        if (angle != rimAngle) {
            rimAngle = angle
            val rad = Math.toRadians(angle.toDouble())
            rimCos = abs(cos(rad)).toFloat()
            rimSin = abs(sin(rad)).toFloat()
        }
        // The box projected onto the axis, so the ramp spans the surface whatever the angle.
        val len = (rimCos * box.width() + rimSin * box.height()).coerceAtLeast(1f)
        rimMatrix.setScale(len, 1f)
        rimMatrix.postTranslate(-len / 2f, 0f)
        rimMatrix.postRotate(angle)
        rimMatrix.postTranslate(box.centerX(), box.centerY())
        g.setLocalMatrix(rimMatrix)
        tintPaint.shader = g
        // Opaque paint: the gradient's own stops carry the rim alpha, and the colour set above would square it.
        tintPaint.alpha = 255
    }

    companion object {
        /** Under this mean brightness the glass takes no lift, the panes' program's floor. */
        private const val AMBIENT_FLOOR = 0.2f

        /** How much of a water reaction's bend a bubble's glass shows; 1 is all of it. */
        private const val REACT_STRENGTH = 1f

        /** The lift New Glass Style gives a stamp over a copy of mean brightness [avg]. */
        fun ambientFor(ios: IosRecipe, avg: Float): Float = ios.ambientLift * maxOf(avg - AMBIENT_FLOOR, 0f)
    }
}
