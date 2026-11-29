package com.wathemer.app.glass

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RecordingCanvas
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.util.Log
import android.view.View
import android.view.ViewTreeObserver
import kotlin.math.roundToInt

/** iOS style's held tab lens: a still band over the tab bar that draws the lens and the tab copy in a window at the lens; it captures its source whole, so the bar's own glass is what the lens bends. */
class NavLensBand(context: Context, private val recipe: IosLensRecipe, private val bar: IosRecipe) : View(context) {

    private val density = resources.displayMetrics.density

    /** Full resolution, no blur and no bend: only the capture's sharp node is used. */
    private val stripParams = GlassParams(density).apply {
        downsample = 1f
        blurRadius = 0f
        refractionEnabled = false
        detail = 0f
        tintColor = 0
    }

    private val capture = BackdropCapture(this, stripParams)

    /** What the lens bends; it must not hold this band. */
    var source: View?
        get() = capture.source
        set(value) { capture.source = value }

    /** The wallpaper views, drawn beneath [source] as every pane does. */
    var underlay: List<View>
        get() = capture.underlay
        set(value) { capture.underlay = value }

    private val lensShader: RuntimeShader? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) GlassShader.newIosLensShader() else null
    private val inkShader: RuntimeShader? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) GlassShader.newIosLensInkShader() else null

    /** Both programs compiled; without them the lens is a capsule of the bar's frost, which bends nothing. */
    val optics: Boolean get() = lensShader != null && inkShader != null

    private val windowNode = RenderNode("wathemer-ios-lens")
    private val inkNode = RenderNode("wathemer-ios-lens-ink")

    /** The frost's lens: the window, its hairline and the tab copy, clipped to the capsule. */
    private val capsuleNode = RenderNode("wathemer-ios-lens-capsule")
    private val capsule = Outline()
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
    }

    // ── Set by the controller each frame, in this view's pixels ──
    var lensShown = false
    var winLeft = 0f
    var winTop = 0f
    var winW = 0
    var winH = 0
    var halfW = 0f
    var halfH = 0f
    var bend = 0f
    var bandTop = 0f
    var bandBottom = 0f

    /** The bar's size; the frost takes its sigma and fill from it, so the lens frosts as the bar does. */
    var barW = 0
    var barH = 0

    /** Apple's light lens casts a soft shadow on the bar, drawn under the lens; the band is that much taller below the window. */
    var shadowed = false

    private val shadowNode = RenderNode("wathemer-ios-lens-shadow")
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = SHADOW_ARGB }
    private var shadowSigma = -1f
    private var shadowLeft = 0f
    private var shadowTop = 0f
    private var shadowRecorded = false

    /** Draws the tinted tab copy in window coordinates. */
    var ink: ((Canvas) -> Unit)? = null

    /** The controller's step for this frame; true while it wants frames. */
    var onFrame: (() -> Boolean)? = null

    // Rebuilt only when the quantised lens or its window changes; the lens moving never rebuilds them.
    private var keyW = Int.MIN_VALUE
    private var keyH = Int.MIN_VALUE
    private var keyBend = Int.MIN_VALUE
    private var keyWinW = -1
    private var keyWinH = -1
    private var keyBandTop = Float.NaN
    private var keyBandBottom = Float.NaN

    // The frost changes only with the bar.
    private var frostW = -1
    private var frostH = -1

    private var recorded = false
    private var drawn = false
    private var loggedThrow = false

    init {
        setWillNotDraw(false)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** Steps the controller before draw, and keeps asking for frames only while it moves; a still band costs a field read. */
    private val preDraw = ViewTreeObserver.OnPreDrawListener {
        // Guarded whole: the capture draws WhatsApp's own views, and an escape here takes the frame down.
        try {
            if (onFrame?.invoke() == true) {
                recorded = record()
                invalidate()
            } else if (drawn) {
                recorded = false
                invalidate()
            }
        } catch (t: Throwable) {
            recorded = false
            if (!loggedThrow) {
                loggedThrow = true
                Log.w(LOG_TAG, "lens frame threw, frame skipped", t)
            }
        }
        true
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        capture.register()
        viewTreeObserver.addOnPreDrawListener(preDraw)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnPreDrawListener(preDraw)
        capture.unregister()
        capture.release()
        windowNode.discardDisplayList()
        inkNode.discardDisplayList()
        capsuleNode.discardDisplayList()
        shadowNode.discardDisplayList()
        shadowRecorded = false
        recorded = false
        super.onDetachedFromWindow()
    }

    /** The page behind the band, then the window around the lens through each program, or through the frost without them; false draws nothing this frame. */
    private fun record(): Boolean {
        if (!lensShown || winW <= 0 || winH <= 0 || halfW <= 0f || halfH <= 0f) return false
        if (!capture.capture()) return false
        shadowRecorded = shadowed && recordShadow()
        return if (optics) recordOptics() else recordFrost()
    }

    /** The lens's capsule dropped and blurred, black, in a node just big enough for the blur; the opaque lens covers its middle. */
    private fun recordShadow(): Boolean {
        val sigma = SHADOW_SIGMA_DP * density
        val room = (sigma * 3f).roundToInt() + 1
        val w = (2f * halfW).roundToInt() + 2 * room
        val h = (2f * halfH).roundToInt() + 2 * room
        if (w <= 0 || h <= 0) return false
        if (sigma != shadowSigma) {
            shadowSigma = sigma
            val r = BackdropCapture.radiusOf(sigma)
            shadowNode.setRenderEffect(if (r > 0f) RenderEffect.createBlurEffect(r, r, Shader.TileMode.DECAL) else null)
        }
        shadowLeft = winLeft + winW / 2f - halfW - room
        shadowTop = winTop + winH / 2f - halfH - room + SHADOW_DROP_DP * density
        shadowNode.setPosition(0, 0, w, h)
        val c = shadowNode.beginRecording(w, h)
        try {
            val rr = minOf(halfW, halfH)
            c.drawRoundRect(room.toFloat(), room.toFloat(), room + 2f * halfW, room + 2f * halfH, rr, rr, shadowPaint)
        } finally {
            shadowNode.endRecording()
        }
        return true
    }

    private fun recordOptics(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        val ls = lensShader ?: return false
        val ks = inkShader ?: return false
        val q = QUANT_DP * density
        val kw = (halfW / q).roundToInt()
        val kh = (halfH / q).roundToInt()
        val kb = (bend.coerceIn(0f, 1f) * BEND_STEPS).roundToInt()
        if (kw != keyW || kh != keyH || kb != keyBend || winW != keyWinW || winH != keyWinH ||
            bandTop != keyBandTop || bandBottom != keyBandBottom
        ) {
            keyW = kw
            keyH = kh
            keyBend = kb
            keyWinW = winW
            keyWinH = winH
            keyBandTop = bandTop
            keyBandBottom = bandBottom
            val hw = (kw * q).coerceAtLeast(1f)
            val hh = (kh * q).coerceAtLeast(1f)
            GlassShader.applyIosLensUniforms(ls, recipe, density, winW, winH, hw, hh, bandTop, bandBottom, kb / BEND_STEPS)
            windowNode.setRenderEffect(RenderEffect.createRuntimeShaderEffect(ls, "content"))
            GlassShader.applyIosLensInkUniforms(ks, density, winW, winH, hw, hh)
            inkNode.setRenderEffect(RenderEffect.createRuntimeShaderEffect(ks, "content"))
        }
        recordWindow()
        recordInk()
        return true
    }

    /** Below Android 13: the bar's frost in the window, clipped to the lens with its hairline, and the tab copy unbent over it. */
    private fun recordFrost(): Boolean {
        if (barW <= 0 || barH <= 0) return false
        if (barW != frostW || barH != frostH) {
            frostW = barW
            frostH = barH
            windowNode.setRenderEffect(IosFrost.colour(bar, density, barW, barH, IosFrost.blur(bar, density, barW, barH, 1f)))
        }
        recordWindow()
        recordInk()
        // Whole pixels, because an outline takes no other; the hairline is drawn on the same box.
        val l = (winW / 2f - halfW).roundToInt()
        val t = (winH / 2f - halfH).roundToInt()
        val r = (winW / 2f + halfW).roundToInt()
        val b = (winH / 2f + halfH).roundToInt()
        if (r <= l || b <= t) return false
        val radius = minOf(r - l, b - t) / 2f
        capsule.setRoundRect(l, t, r, b, radius)
        capsuleNode.setPosition(0, 0, winW, winH)
        capsuleNode.setOutline(capsule)
        capsuleNode.setClipToOutline(true)
        val c = capsuleNode.beginRecording(winW, winH)
        try {
            c.drawRenderNode(windowNode)
            drawFrostRim(c, l, t, r, b, radius)
            c.drawRenderNode(inkNode)
        } finally {
            capsuleNode.endRecording()
        }
        return true
    }

    /** The lens's hairline as a stroke as wide as its band at the band's average, growing in with the bend as the program's rim does. */
    private fun drawFrostRim(c: Canvas, l: Int, t: Int, r: Int, b: Int, radius: Float) {
        val sw = IosFrost.rimBand(recipe.rimWidth, recipe.rimCut) * density
        val a = IosFrost.rimAverage(recipe.rimMix, recipe.rimWidth, recipe.rimCut) * bend.coerceIn(0f, 1f)
        if (sw <= 0f || a <= 0f) return
        rimPaint.strokeWidth = sw
        rimPaint.alpha = (a * 255f).roundToInt().coerceIn(0, 255)
        val inset = sw / 2f
        val rr = (radius - inset).coerceAtLeast(0f)
        c.drawRoundRect(l + inset, t + inset, r - inset, b - inset, rr, rr, rimPaint)
    }

    private fun recordWindow() {
        windowNode.setPosition(0, 0, winW, winH)
        val c = windowNode.beginRecording(winW, winH)
        try {
            c.translate(-winLeft, -winTop)
            c.drawRenderNode(capture.node)
        } finally {
            windowNode.endRecording()
        }
    }

    private fun recordInk() {
        inkNode.setPosition(0, 0, winW, winH)
        val ic = inkNode.beginRecording(winW, winH)
        try {
            ink?.invoke(ic)
        } finally {
            inkNode.endRecording()
        }
    }

    override fun onDraw(canvas: Canvas) {
        drawn = false
        if (!recorded || !lensShown) return
        val rc = canvas as? RecordingCanvas ?: return
        if (shadowRecorded) {
            val s = rc.save()
            rc.translate(shadowLeft, shadowTop)
            rc.drawRenderNode(shadowNode)
            rc.restoreToCount(s)
        }
        val save = rc.save()
        rc.translate(winLeft, winTop)
        if (optics) {
            rc.drawRenderNode(windowNode)
            rc.drawRenderNode(inkNode)
        } else {
            rc.drawRenderNode(capsuleNode)
        }
        rc.restoreToCount(save)
        drawn = true
    }

    private companion object {
        const val LOG_TAG = "WaThemer.Lens"

        /** The lens size is quantised before an effect rebuild; finer reads no differently and rebuilds more. */
        const val QUANT_DP = 0.5f

        const val BEND_STEPS = 50f

        // The light lens's shadow, as the library's bar paints it: black at a tenth, dropped and blurred.
        const val SHADOW_ARGB = 0x1A000000

        const val SHADOW_DROP_DP = 6f

        const val SHADOW_SIGMA_DP = 5f
    }
}
