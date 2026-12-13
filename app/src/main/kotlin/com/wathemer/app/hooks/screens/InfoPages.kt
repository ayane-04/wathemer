// Info pages: the photo backdrop behind the header and the action buttons as tiles, glass ones under Liquid Glass.
package com.wathemer.app.hooks.screens

import android.app.Application
import android.content.res.ColorStateList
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
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import com.wathemer.app.glass.BitmapBlur
import com.wathemer.app.glass.GlassView
import com.wathemer.app.hooks.ColorMap
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.dispatch.ViewThemeDispatcher
import com.wathemer.app.hooks.glass.clearBg
import com.wathemer.app.hooks.glass.dp
import com.wathemer.app.hooks.glass.ensureBgHook
import com.wathemer.app.hooks.glass.forceBg
import com.wathemer.app.hooks.glass.frost
import com.wathemer.app.hooks.glass.isNight
import com.wathemer.app.hooks.glass.logOnce
import com.wathemer.app.hooks.glass.tagKey
import com.wathemer.app.hooks.waId
import com.wathemer.app.util.PlainLook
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

    /** The lift [syncBackdrop] is given when the glass header drives it, which reads the screen itself. */
    private const val UNDER_GLASS = -1

    fun install(app: Application) {
        val res = app.resources
        val pkg = app.packageName
        // By its own id: Full photo is a choice past the first as well, and it draws no backdrop.
        backdrop = ScreenOpts.of(ScreenOptions.INFO_HEADER) == "backdrop"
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
        // Glass only: without it the choice gives way to Photo circle before it reaches here.
        if (ScreenOpts.of(ScreenOptions.INFO_HEADER) == "full") {
            try {
                InfoFullPhoto.install(app)
            } catch (t: Throwable) {
                HookLog.fail("screens/infoFullPhoto", t)
            }
        }
        if (ScreenOpts.glass) return
        // Without glass nothing else reaches these views: the header's driver and the tiles' handler are this area's own.
        if (backdrop) ScreensPlainInfo.install(app)
        if (!tiles) return
        val iconId = res.waId("action_tile_icon", pkg)
        if (iconId == 0) {
            tiles = false
            HookLog.skip("screens/infoTiles", "action_tile_icon did not resolve")
            return
        }
        // WhatsApp sets both backgrounds again whenever a tile is enabled or disabled.
        ensureBgHook()
        ViewThemeDispatcher.onId(iconId) { v -> tileFor(v) }
    }

    // ── Action tiles ───────────────────────────────────────────────────────────────

    /** True when the tile took the look, so the shared glass handler must not frost the icon too. */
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
        if (!ScreenOpts.glass) {
            // A solid tile needs no size, so it is forced once; the interceptor holds it from then on.
            if (tile.getTag(tileListenerTag) == null) {
                tile.setTag(tileListenerTag, true)
                forceBg(tile, plainTile(tile), "info tile")
                HookLog.hit("screens/infoTiles", "without glass")
            }
            return true
        }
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

    /** WhatsApp's own corner in the neutral lift, with a ripple, since the press feedback went with the icon's pill. */
    private fun plainTile(tile: View): Drawable {
        val night = isNight(tile)
        val shape = GradientDrawable()
        shape.setColor(PlainLook.lift(night))
        shape.cornerRadius = tile.dp(TILE_RADIUS_DP)
        return RippleDrawable(ColorStateList.valueOf(PlainLook.pressed(night)), shape, null)
    }

    // ── Photo backdrop ─────────────────────────────────────────────────────────────

    /** The blurred photo behind the open header; [progress] is 0 open and 1 collapsed, and [plainLift] how far up it runs with glass off; true while it shows. */
    fun syncBackdrop(header: ViewGroup, progress: Float, plainLift: Int = UNDER_GLASS): Boolean {
        if (!backdrop) return false
        val host = header as? FrameLayout ?: return false
        if (host.width <= 0 || host.height <= 0) return false
        val photo = photoOf(host)
        val bitmap = (photo?.drawable as? BitmapDrawable)?.bitmap?.takeIf { !it.isRecycled }
        val view = (host.getTag(backdropTag) as? WeakReference<*>)?.get() as? ImageView
        if (bitmap == null) {
            if (view != null && view.visibility != View.GONE) view.visibility = View.GONE
            return false
        }
        val glass = plainLift == UNDER_GLASS
        val lift = if (glass) {
            host.getLocationOnScreen(headerAt)
            headerAt[1].coerceAtLeast(0)
        } else {
            plainLift
        }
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
            // Without glass WhatsApp's own ink sits on the photo, dark ink too, so the film follows the ink the theme leaves.
            val film = if (glass) DIM else PlainLook.veilUnder(ColorMap.substitute(PlainLook.ink(isNight(host))))
            val soft = build(bitmap, host.width.toFloat() / (host.height + lift).coerceAtLeast(1), film)
            if (soft == null) {
                back.visibility = View.GONE
                return false
            }
            back.setImageDrawable(BitmapDrawable(host.resources, soft))
            HookLog.hit("screens/infoBackdrop", "${soft.width}x${soft.height}")
        }
        if (back.drawable == null) return false
        val alpha = (1f - progress).coerceIn(0f, 1f)
        val want = if (alpha < 0.01f) View.GONE else View.VISIBLE
        if (back.visibility != want) back.visibility = want
        if (back.alpha != alpha) back.alpha = alpha
        return want == View.VISIBLE
    }

    private fun photoOf(header: FrameLayout): ImageView? {
        var photo = (header.getTag(photoTag) as? WeakReference<*>)?.get() as? ImageView
        if (photo == null || !photo.isAttachedToWindow) {
            photo = header.findViewById<View>(photoId) as? ImageView
            header.setTag(photoTag, photo?.let { WeakReference(it) })
        }
        return photo
    }

    /** A small, blurred copy of the photo under [film], faded out at its bottom edge; null when the bitmap is unreadable. */
    private fun build(photo: Bitmap, aspect: Float, film: Int): Bitmap? = runCatching {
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
        canvas.drawColor(film)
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
