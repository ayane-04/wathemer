package com.wathemer.app.glass

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.Log
import android.view.View
import java.lang.ref.WeakReference

/** Frosted glass as a background drawable for surfaces a GlassView child cannot serve; static by design, since the wallpaper does not move and its copy was blurred once when it was built. */
class FrostDrawable(
    view: View,
    /** The window's wallpaper record, resolved per draw through the view; null is right over a live glass surface, which supplies the blur. */
    private val source: ((View) -> WallpaperRecord?)?,
    private var radius: Float,
    private var tint: Int,
    /** A hairline rim echoing the Fresnel highlight the panes draw; zero disables it. */
    private val strokeWidth: Float = 0f,
    private val strokeColor: Int = 0,
    /** Fill the full bounds; the Calls tab discs' own ripple ignores their padding. */
    private val ignorePadding: Boolean = false,
    /** A pill's own recipe for the bubble program; null keeps the bitmap stamp. The painter writes into it, so never share one. */
    private val optics: GlassParams? = null,
    /** Over the screen's content rather than the wallpaper: the menus' glass, as Apple's stamp is near clear at a panel's size and its text needs the scrim. */
    private val overContent: Boolean = false,
) : Drawable() {

    // Weak: forcedBg holds this drawable, and a strong view here would pin its own map key.
    private val viewRef = WeakReference(view)

    private val loc = IntArray(2)
    private val clip = RectF()
    private val opticsClip = RectF()
    private val path = Path()
    private val matrix = Matrix()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tint }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = strokeColor
        this.strokeWidth = strokeWidth
    }

    fun setRadius(r: Float) {
        if (r != radius) {
            radius = r
            invalidateSelf()
        }
    }

    /** Selection is expressed as a brighter pill, so this changes at bind time. */
    fun setTintColor(c: Int) {
        if (c != tint) {
            tint = c
            tintPaint.color = c
            invalidateSelf()
        }
    }

    override fun draw(canvas: Canvas) {
        val view = viewRef.get() ?: return
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        val dm = view.resources.displayMetrics

        // Read once per draw: a wallpaper swap changes the record, and the bitmap and its matrix must come from one record.
        val rec = source?.invoke(view)
        val small = rec?.bubble
        // Matrix, not an integer src rect: the bitmap is not screen-sized and rounding jumped layouts.
        if (small != null) {
            // Screen, not window, position: in a dialog getLocationInWindow sampled well below itself.
            view.getLocationOnScreen(loc)
            val place = rec.bubblePlacement
            if (place != null) {
                // The wallpaper view is CENTER_CROP, so only its own matrix lands the patch that sits behind this view.
                matrix.set(place)
            } else {
                matrix.setScale(
                    dm.widthPixels / small.width.toFloat(),
                    dm.heightPixels / small.height.toFloat(),
                )
            }
            matrix.postTranslate(-loc[0].toFloat(), -loc[1].toFloat())
        }

        // Inset by the view's padding: a chip's touch target is taller than its visible pill.
        if (ignorePadding) {
            clip.set(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())
        } else {
            clip.set(
                (b.left + view.paddingLeft).toFloat(),
                (b.top + view.paddingTop).toFloat(),
                (b.right - view.paddingRight).toFloat(),
                (b.bottom - view.paddingBottom).toFloat(),
            )
        }
        if (clip.width() <= 0f || clip.height() <= 0f) return
        val r = minOf(radius, clip.height() / 2f)
        // iOS style: a stamp over the wallpaper is Apple's glass, with or without a copy to show.
        val ios = if (source != null && !overContent) iosFor?.invoke(view) else null
        if (ios != null && drawIos(canvas, dm.density, rec, ios, r)) return
        // The pill as glass: the program draws the tint and the rim, so nothing below runs for it.
        if (optics != null && small != null && rec.bubblePlacement != null && canvas.isHardwareAccelerated &&
            GlassShader.supported && drawOptics(canvas, dm.density, rec, small, r)
        ) {
            return
        }
        path.reset()
        path.addRoundRect(clip, r, r, Path.Direction.CW)
        val save = canvas.save()
        canvas.clipPath(path)
        // The flat stamp bends nothing but still takes the cap, or it stays brighter than the glass beside it.
        if (small != null && !drawCapped(canvas, small, matrix, clip)) canvas.drawBitmap(small, matrix, paint)
        if (tint ushr 24 != 0) canvas.drawRoundRect(clip, r, r, tintPaint)
        canvas.restoreToCount(save)
        // Outside the clip, inset by half the stroke, so the rim is not sliced in half by the edge.
        if (strokeWidth > 0f && strokeColor ushr 24 != 0) {
            val h = strokeWidth / 2f
            clip.inset(h, h)
            canvas.drawRoundRect(clip, r - h, r - h, strokePaint)
        }
    }

    /** Guarded whole and falling through to the stamp: this runs inside the host's draw pass. */
    private fun drawOptics(canvas: Canvas, density: Float, rec: WallpaperRecord, small: Bitmap, r: Float): Boolean {
        return try {
            val p = optics ?: return false
            // Inset by the stroke, as the bubble drawable is: the painter draws a pixel past its rect and the parent clips at the bounds.
            val inset = strokeWidth.coerceAtLeast(1f)
            opticsClip.set(clip)
            opticsClip.inset(inset, inset)
            if (opticsClip.width() <= 0f || opticsClip.height() <= 0f) return false
            // The painter clamps the radius to the inset rect, so the pill stays a stadium.
            p.cornerRadius = r
            opticsPainter(density).paint(
                canvas, opticsClip, p, tint, small, rec.bubblePlacement,
                screenX = loc[0] + opticsClip.left, screenY = loc[1] + opticsClip.top,
                dim = rec.bubbleDim, rimColor = strokeColor, rimWidth = strokeWidth,
                sharp = rec.src, sharpPlace = rec.srcPlacement,
                sharpDim = if (rec.bubbleDimFolded) rec.dimAlpha / 255f else 0f,
            )
            true
        } catch (t: Throwable) {
            if (!loggedOpticsThrow) {
                loggedOpticsThrow = true
                Log.w("WaThemer.Frost", "optics threw, pill kept its stamp", t)
            }
            false
        }
    }

    /** iOS style's glass for this stamp, its own recipe or the pill's; guarded whole and falling through to the stamp. */
    private fun drawIos(canvas: Canvas, density: Float, rec: WallpaperRecord?, ios: IosRecipe, r: Float): Boolean {
        return try {
            val p = optics ?: iosParams ?: GlassParams(density).also { iosParams = it }
            p.ios = ios
            p.cornerRadius = r
            // A pixel in: the painter draws one past its rect for the edge, and the parent clips at the bounds.
            opticsClip.set(clip)
            opticsClip.inset(1f, 1f)
            if (opticsClip.width() <= 0f || opticsClip.height() <= 0f) return false
            opticsPainter(density).paint(
                canvas, opticsClip, p, 0, rec?.bubble, rec?.bubblePlacement,
                screenX = loc[0] + opticsClip.left, screenY = loc[1] + opticsClip.top,
                dim = rec?.bubbleDim ?: 0f, rimColor = 0, rimWidth = 0f,
                rec = rec,
            )
            true
        } catch (t: Throwable) {
            if (!loggedOpticsThrow) {
                loggedOpticsThrow = true
                Log.w("WaThemer.Frost", "iOS glass threw, stamp kept", t)
            }
            false
        }
    }

    /** The recipe the painter reads for a stamp with no pill recipe of its own; built on the first iOS draw. */
    private var iosParams: GlassParams? = null

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Drawable", ReplaceWith("PixelFormat.TRANSLUCENT"))
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        /** The copy's size: a quarter of the wallpaper, one copy texel to four wallpaper px. */
        const val FROST_SHRINK = 4

        /** Three box passes of this radius at a quarter size: the fixed frost, used when the copies do not follow the slider. */
        const val FROST_RADIUS = 2
        const val FROST_PASSES = 3

        /** Process-wide latch: a pill re-binds often, and a per-instance latch would log per bind. */
        private var loggedOpticsThrow = false

        /** iOS style's recipe for a view's window, set by the hook; null, or a null answer, keeps WaThemer's stamp. */
        @JvmStatic var iosFor: ((View) -> IosRecipe?)? = null

        /** One painter per density for the pills, apart from the bubbles': their params would churn each other's push guard. */
        private val opticsPainters = HashMap<Float, BubbleGlassPainter>()

        /** Main thread only, like every draw; built on the first pill that asks, so an off build never compiles it. */
        fun opticsPainter(density: Float): BubbleGlassPainter =
            opticsPainters.getOrPut(density) { BubbleGlassPainter(density) }

        /** One cap program for every flat stamp, built on first use so a cap at 0 never compiles it. */
        private var capShader: RuntimeShader? = null
        private var capTried = false
        private var capStrength = -1f
        private val capPaint = Paint()
        private var capContent: BitmapShader? = null
        private var capContentOf: Bitmap? = null

        /** A wallpaper copy through the brightness cap into [box]; false when the cap is off or missing, so the caller draws it plain. */
        fun drawCapped(canvas: Canvas, bmp: Bitmap, place: Matrix, box: RectF): Boolean {
            val strength = GlassParams.defaultBrightCap
            if (strength <= 0f || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !canvas.isHardwareAccelerated) {
                return false
            }
            if (!capTried) {
                capTried = true
                capShader = GlassShader.newCapShader()
            }
            val rs = capShader ?: return false
            if (strength != capStrength) {
                GlassShader.setCapUniforms(rs, strength)
                capStrength = strength
            }
            var cs = capContent
            if (cs == null || capContentOf !== bmp) {
                cs = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                // Linear, or the child samples nearest whatever the paint says.
                cs.filterMode = BitmapShader.FILTER_MODE_LINEAR
                capContent = cs
                capContentOf = bmp
            }
            cs.setLocalMatrix(place)
            // Rebound every draw, after the matrix: setting it discards the native instance the binding stored.
            rs.setInputShader("content", cs)
            capPaint.shader = rs
            canvas.drawRect(box, capPaint)
            return true
        }

        /** Build the shared blurred copy: halve to a quarter, then a real blur at [radius]; a stretched shrink shows its grid. */
        fun shrinkOf(source: Bitmap, linear: Boolean = false, radius: Int = FROST_RADIUS): Bitmap? = runCatching {
            // Linear light when asked and the image is opaque; a transparent image keeps the display-space path.
            if (linear) BitmapBlur.shrinkBlurLinear(source, FROST_SHRINK, radius, FROST_PASSES)?.let { return@runCatching it }
            val small = BitmapBlur.halveTo(source, FROST_SHRINK)
            val blurred = BitmapBlur.boxBlur(small, radius, FROST_PASSES)
            if (small !== source) small.recycle()
            blurred
        }.onFailure { Log.w("WaThemer.Frost", "shrinkOf failed; stamps draw tint only", it) }.getOrNull()
    }
}
