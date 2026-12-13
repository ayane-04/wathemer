// WhatsApp's own chat wallpaper drawn in this app's layer, for a chat that keeps it while the glass needs a picture behind it.
package com.wathemer.app.hooks.wallpaper

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewTreeObserver
import android.widget.ImageView
import com.wathemer.app.glass.WallpaperStill
import de.robv.android.xposed.XposedBridge

/** Draws whatever WhatsApp's own wallpaper view holds, over this view's whole box; WhatsApp's view stays hidden, so only this draws it. */
class StockWallpaper(private val stock: ImageView, private val standIn: Drawable?) : Drawable(), WallpaperStill {

    private val saved = Rect()
    private var still: Bitmap? = null
    private var stillOf: Drawable? = null
    private var stillW = 0
    private var stillH = 0

    /** WhatsApp's drawable as this layer last showed it, and the looks still owed; main thread only. */
    private var seen: Drawable? = null
    private var looks = 0
    private var looking = false

    /** A still, the probe of the picture it was made from, and the view size it was made for. */
    private class Made(val probe: IntArray, val bitmap: Bitmap, val width: Int, val height: Int)

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val count = canvas.save()
        try {
            canvas.clipRect(b)
            canvas.translate(b.left.toFloat(), b.top.toFloat())
            paint(canvas, b.width(), b.height())
        } catch (t: Throwable) {
            // Inside WhatsApp's draw pass: a picture that cannot be drawn is skipped, never a crash.
            logOnce("draw", "WhatsApp's wallpaper could not be drawn: $t")
        } finally {
            canvas.restoreToCount(count)
        }
    }

    /** WhatsApp's picture over [w] by [h], cropped from the top left as WhatsApp's own view crops it; the stand-in until it lands. */
    private fun paint(canvas: Canvas, w: Int, h: Int) {
        val d = stock.drawable
        if (d == null) {
            standIn?.let {
                it.setBounds(0, 0, w, h)
                it.draw(canvas)
            }
            return
        }
        val iw = d.intrinsicWidth
        val ih = d.intrinsicHeight
        // Bounds lent for this one draw and handed back, so WhatsApp's own view finds them as it left them.
        d.copyBounds(saved)
        try {
            if (iw > 0 && ih > 0) {
                val s = maxOf(w / iw.toFloat(), h / ih.toFloat())
                canvas.scale(s, s)
                d.setBounds(0, 0, iw, ih)
            } else {
                d.setBounds(0, 0, w, h)
            }
            d.draw(canvas)
        } finally {
            d.bounds = saved
        }
    }

    override fun still(width: Int, height: Int): Bitmap? {
        // Nothing worth copying until WhatsApp's picture lands, so the glass waits rather than build copies of the stand-in.
        val d = stock.drawable ?: return still
        val kept = still
        if (kept != null && stillOf === d && stillW == width && stillH == height) return kept
        if (width <= 0 || height <= 0) return kept
        val probe = probeOf(width, height)
        val last = lastMade
        val bmp = if (probe != null && last != null && last.width == width && last.height == height && last.probe.contentEquals(probe)) {
            // The last chat's picture again: its still, and the copies the glass keeps for it, serve this chat too.
            last.bitmap
        } else {
            // An empty thumbnail is a picture WhatsApp draws only on a hardware canvas.
            val made = make(width, height, blank = probe?.all { it == 0 } == true) ?: return kept
            if (probe != null) lastMade = Made(probe, made, width, height)
            made
        }
        // The old copy is left to the collector: a record built from it may still be drawn this frame.
        still = bmp
        stillOf = d
        stillW = width
        stillH = height
        return bmp
    }

    /** A software copy of what this layer draws over [width] by [height], [STILL_SHRINK] times smaller a side; the stand-in where software drew nothing. */
    private fun make(width: Int, height: Int, blank: Boolean): Bitmap? {
        val sw = (width / STILL_SHRINK).coerceAtLeast(1)
        val sh = (height / STILL_SHRINK).coerceAtLeast(1)
        val bmp = runCatching { Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888) }.getOrNull() ?: return null
        val c = Canvas(bmp)
        c.scale(sw / width.toFloat(), sh / height.toFloat())
        if (blank) {
            runCatching { standIn?.let { it.setBounds(0, 0, width, height); it.draw(c) } }
            logOnce("blank", "WhatsApp's wallpaper draws nothing in software, so the glass takes the window's colour")
            return bmp
        }
        runCatching { paint(c, width, height) }.onFailure {
            // A picture software cannot draw leaves the glass the window's colour rather than nothing.
            (standIn as? ColorDrawable)?.let { s -> bmp.eraseColor(s.color) }
            logOnce("still", "WhatsApp's wallpaper could not be copied for the glass: $it")
        }
        return bmp
    }

    /** A thumbnail of what this layer draws; WhatsApp loads its picture afresh for every chat, so only this tells a chat it shows the last one's. */
    private fun probeOf(width: Int, height: Int): IntArray? = runCatching {
        val bmp = probeBitmap ?: Bitmap.createBitmap(PROBE_W, PROBE_H, Bitmap.Config.ARGB_8888).also { probeBitmap = it }
        bmp.eraseColor(0)
        val c = Canvas(bmp)
        c.scale(PROBE_W / width.toFloat(), PROBE_H / height.toFloat())
        paint(c, width, height)
        IntArray(PROBE_W * PROBE_H).also { bmp.getPixels(it, 0, PROBE_W, 0, 0, PROBE_W, PROBE_H) }
    }.getOrNull()

    /** Calls [changed] in the frame after WhatsApp's picture lands or changes, which no hook announces, until [image] shows something else or leaves. */
    fun watch(decor: View, image: ImageView, changed: () -> Unit) {
        seen = stock.drawable
        decor.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                // A rebuilt chat keeps its window, so a listener left on it would hold the old chat's views for good.
                if (image.drawable !== this@StockWallpaper || !image.isAttachedToWindow) {
                    runCatching { decor.viewTreeObserver.removeOnPreDrawListener(this) }
                    return true
                }
                val d = stock.drawable
                if (d !== seen) {
                    seen = d
                    image.invalidate()
                    runCatching { changed() }.onFailure { logOnce("change", "WhatsApp's wallpaper change was not passed on: $it") }
                }
                return true
            }
        })
        lookAgain(image)
    }

    /** A hidden view drops its own invalidate, so a picture can land with no frame to show it; a few looks bring one. */
    fun lookAgain(image: ImageView) {
        looks = 0
        if (looking) return
        looking = true
        image.postDelayed(object : Runnable {
            override fun run() {
                val shown = image.drawable === this@StockWallpaper
                if (shown && stock.drawable === seen && ++looks < POLLS) {
                    image.postDelayed(this, POLL_MS)
                    return
                }
                looking = false
                if (shown && stock.drawable !== seen) image.invalidate()
            }
        }, POLL_MS)
    }

    /** A no-op, as is the filter: the picture keeps WhatsApp's own alpha and filters. */
    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    private companion object {
        const val TAG = "WaThemer.Wallpaper"

        /** The copy the glass reads is this many times smaller a side: a quarter of the software drawing, for a slightly softer rim. */
        const val STILL_SHRINK = 2

        /** How often, and how many times, a chat waiting on WhatsApp's picture is looked at again. */
        const val POLL_MS = 100L
        const val POLLS = 30

        /** The probe's size: enough to tell two pictures apart, small enough to cost nothing beside a copy. */
        const val PROBE_W = 32
        const val PROBE_H = 64

        /** The last still made, kept for the next chat; with the probe's own bitmap, main thread only. */
        var lastMade: Made? = null
        var probeBitmap: Bitmap? = null

        /** Main thread only, like every draw. */
        val logged = HashSet<String>()

        fun logOnce(kind: String, msg: String) {
            if (logged.add(kind)) XposedBridge.log("$TAG: $msg")
        }
    }
}
