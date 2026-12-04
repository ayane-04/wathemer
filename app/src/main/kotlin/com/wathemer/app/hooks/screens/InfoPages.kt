// Info pages: the photo backdrop behind the header and the action buttons as glass tiles.
package com.wathemer.app.hooks.screens

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import com.wathemer.app.glass.BitmapBlur
import com.wathemer.app.glass.GlassView
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.glass.clearBg
import com.wathemer.app.hooks.glass.dp
import com.wathemer.app.hooks.glass.frost
import com.wathemer.app.hooks.glass.logOnce
import com.wathemer.app.hooks.glass.tagKey
import com.wathemer.app.hooks.waId
import com.wathemer.app.util.ScreenOptions
import java.lang.ref.WeakReference
import kotlin.math.roundToInt

internal object InfoPages {

    /** Read by the shared info header sync on every step, so it stays a plain field. */
    @JvmField var backdrop = false

    private var tiles = false

    private var photoId = 0

    private var tileGroupIds = IntArray(0)

    private val tileListenerTag = tagKey("wathemer-info-tile")

    private val backdropTag = tagKey("wathemer-info-backdrop")

    private val photoTag = tagKey("wathemer-info-backdrop-photo")

    private val sourceTag = tagKey("wathemer-info-backdrop-source")

    private val headerAt = IntArray(2)

    private const val TILE_RADIUS_DP = 16f

    /** Width in pixels of the image the blur is made from; it is stretched over the header, so it is soft by design. */
    private const val TEXELS = 160

    private const val BLUR_RADIUS = 3

    private const val BLUR_PASSES = 3

    private const val SATURATION = 1.35f

    /** A dark film over the blur, so the circle and the bar's glyphs keep their contrast. */
    private const val DIM = 0x4D08060E

    fun install(app: Application) {
        val res = app.resources
        val pkg = app.packageName
        backdrop = ScreenOpts.on(ScreenOptions.INFO_HEADER)
        tiles = ScreenOpts.on(ScreenOptions.INFO_BUTTONS)
        photoId = res.waId("wds_profile_picture", pkg)
        tileGroupIds = intArrayOf(
            res.waId("business_details_actions", pkg), res.waId("group_details_actions", pkg),
            res.waId("newsletter_details_actions", pkg), res.waId("community_home_header_actions", pkg),
        ).filter { it != 0 }.toIntArray()
        if (backdrop) {
            if (photoId != 0) HookLog.arm("screens/infoBackdrop") else {
                backdrop = false
                HookLog.skip("screens/infoBackdrop", "wds_profile_picture did not resolve")
            }
        }
        if (tiles) {
            if (tileGroupIds.isNotEmpty()) HookLog.arm("screens/infoTiles") else {
                tiles = false
                HookLog.skip("screens/infoTiles", "the action tile groups did not resolve")
            }
        }
    }

    // ── Action tiles ───────────────────────────────────────────────────────────────

    /** True when the tile took the glass, so the shared handler must not frost the icon too. */
    fun tileFor(icon: View): Boolean {
        if (!tiles) return false
        var p: Any? = icon.parent
        var hops = 0
        var known = false
        while (p is View && hops < 6) {
            if (p.id in tileGroupIds) {
                known = true
                break
            }
            p = p.parent
            hops++
        }
        if (!known) return false
        val tile = icon.parent as? ViewGroup ?: return false
        // WhatsApp gives the icon its own pill and ripple at bind; transparent and forced, the tile is the only glass.
        clearBg(icon, "info tile icon")
        val apply = Runnable {
            runCatching {
                frost(tile, allowSquare = true, ignorePadding = true, radiusOverride = tile.dp(TILE_RADIUS_DP), forceLabel = "info tile")
            }
        }
        apply.run()
        if (tile.getTag(tileListenerTag) == null) {
            tile.setTag(tileListenerTag, true)
            tile.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> apply.run() }
            HookLog.hit("screens/infoTiles")
        }
        return true
    }

    // ── Photo backdrop ─────────────────────────────────────────────────────────────

    /** The blurred photo behind the open header; [progress] is 0 open and 1 collapsed. */
    fun syncBackdrop(header: ViewGroup, progress: Float) {
        if (!backdrop) return
        val host = header as? FrameLayout ?: return
        if (host.width <= 0 || host.height <= 0) return
        val photo = photoOf(host)
        val bitmap = (photo?.drawable as? BitmapDrawable)?.bitmap?.takeIf { !it.isRecycled }
        val view = (host.getTag(backdropTag) as? WeakReference<*>)?.get() as? ImageView
        if (bitmap == null) {
            if (view != null && view.visibility != View.GONE) view.visibility = View.GONE
            return
        }
        host.getLocationOnScreen(headerAt)
        val lift = headerAt[1].coerceAtLeast(0)
        var back = view?.takeIf { it.parent === host }
        if (back == null) {
            back = ImageView(host.context).apply {
                scaleType = ImageView.ScaleType.FIT_XY
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            // Over the covering pane at index 0, under every view WhatsApp draws in the header.
            val index = if (host.childCount > 0 && host.getChildAt(0) is GlassView) 1 else 0
            host.addView(back, index, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            host.setTag(backdropTag, WeakReference(back))
            logOnce("info photo backdrop inserted")
        }
        // Up over the status bar, as the covering pane runs; a MATCH_PARENT height then follows the collapse with no write.
        val lp = back.layoutParams as? FrameLayout.LayoutParams
        if (lp != null && lp.topMargin != -lift) {
            lp.topMargin = -lift
            back.layoutParams = lp
        }
        if ((back.getTag(sourceTag) as? WeakReference<*>)?.get() !== bitmap) {
            back.setTag(sourceTag, WeakReference(bitmap))
            val soft = build(bitmap, host.width.toFloat() / (host.height + lift).coerceAtLeast(1))
            if (soft == null) {
                back.visibility = View.GONE
                return
            }
            back.setImageDrawable(BitmapDrawable(host.resources, soft))
            HookLog.hit("screens/infoBackdrop", "${soft.width}x${soft.height}")
        }
        if (back.drawable == null) return
        val alpha = (1f - progress).coerceIn(0f, 1f)
        val want = if (alpha < 0.01f) View.GONE else View.VISIBLE
        if (back.visibility != want) back.visibility = want
        if (back.alpha != alpha) back.alpha = alpha
    }

    private fun photoOf(header: FrameLayout): ImageView? {
        var photo = (header.getTag(photoTag) as? WeakReference<*>)?.get() as? ImageView
        if (photo == null || !photo.isAttachedToWindow) {
            photo = header.findViewById<View>(photoId) as? ImageView
            header.setTag(photoTag, photo?.let { WeakReference(it) })
        }
        return photo
    }

    /** A small, blurred, dimmed copy of the photo, faded out at its bottom edge; null when the bitmap is unreadable. */
    private fun build(photo: Bitmap, aspect: Float): Bitmap? = runCatching {
        // A hardware bitmap cannot be read or drawn into a software canvas, so it is copied first.
        val readable = if (photo.config == Bitmap.Config.HARDWARE) photo.copy(Bitmap.Config.ARGB_8888, false) else photo
        if (readable == null) return@runCatching null
        val small = BitmapBlur.halveTo(readable, 4)
        val w = TEXELS
        val h = (w / aspect).roundToInt().coerceIn(24, TEXELS)
        val crop = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val scale = maxOf(w / small.width.toFloat(), h / small.height.toFloat())
        val m = Matrix().apply {
            setScale(scale, scale)
            postTranslate((w - small.width * scale) / 2f, (h - small.height * scale) / 2f)
        }
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(SATURATION) })
        }
        Canvas(crop).drawBitmap(small, m, paint)
        if (small !== readable) small.recycle()
        if (readable !== photo) readable.recycle()
        val soft = BitmapBlur.boxBlur(crop, BLUR_RADIUS, BLUR_PASSES)
        crop.recycle()
        val canvas = Canvas(soft)
        canvas.drawColor(DIM)
        // Full for the upper half, then out to nothing at the bottom edge, where the glass card takes over.
        val fade = Paint().apply {
            shader = LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                intArrayOf(0xFF000000.toInt(), 0xFF000000.toInt(), 0x8C000000.toInt(), 0),
                floatArrayOf(0f, 0.48f, 0.72f, 1f), Shader.TileMode.CLAMP,
            )
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), fade)
        soft
    }.onFailure { logOnce("info photo backdrop could not be built: $it") }.getOrNull()
}
