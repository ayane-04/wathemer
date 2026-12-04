// Fits a picture to this screen as the picker's crop does: the screen's shape, no more pixels than the screen, a JPEG.
package com.wathemer.app.settings.prefs

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object WallpaperFit {

    private const val TAG = "WaThemer.Wallpaper"

    /** The quality the picker's crop writes; the file is read as a JPEG whatever its name. */
    private const val QUALITY = 90

    /** The limits a theme's wallpaper is held to: a side, and a pixel count that still decodes whole inside WhatsApp. */
    private const val MAX_SIDE = 8192
    private const val MAX_PIXELS = 8L * 1024 * 1024

    /** How a fit ended: written, no picture this build takes, or no room to write it. */
    enum class Fit { Done, Unreadable, NotWritten }

    /** Writes the fitted picture to [dest]; nothing is left there unless the result is [Fit.Done]. */
    fun fit(src: File, screenW: Int, screenH: Int, dest: File): Fit {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(src.absolutePath, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0 || max(w, h) > MAX_SIDE || w.toLong() * h > MAX_PIXELS) return Fit.Unreadable
        val plan = plan(w, h, screenW, screenH)
        val outW = plan[1]
        val outH = plan[2]
        val decoded = runCatching {
            BitmapFactory.decodeFile(src.absolutePath, BitmapFactory.Options().apply { inSampleSize = plan[0] })
        }.getOrNull() ?: return Fit.Unreadable
        // A portrait screen always: a phone held sideways while the picture is applied must not make a landscape wallpaper.
        val shape = min(screenW, screenH).toFloat() / max(screenW, screenH)
        val made = ArrayList<Bitmap>()
        made += decoded
        try {
            val part = centreCut(decoded.width, decoded.height, shape)
            val cropped = Bitmap.createBitmap(decoded, part[0], part[1], part[2], part[3])
            made += cropped
            val scaled = if (cropped.width > outW || cropped.height > outH) Bitmap.createScaledBitmap(cropped, outW, outH, true) else cropped
            made += scaled
            val ok = runCatching { FileOutputStream(dest).use { scaled.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) } }
                .onFailure { Log.w(TAG, "fit: the write failed: $it") }.getOrDefault(false)
            if (!ok) dest.delete()
            return if (ok) Fit.Done else Fit.NotWritten
        } catch (t: Throwable) {
            Log.w(TAG, "fit: could not fit the wallpaper: $t")
            dest.delete()
            return Fit.Unreadable
        } finally {
            // The calls above may hand back the very bitmap they were given.
            made.distinct().forEach { it.recycle() }
        }
    }

    /** For a [w] x [h] picture: the decode step (a power of two), then the output's width and height. */
    internal fun plan(w: Int, h: Int, screenW: Int, screenH: Int): IntArray {
        val shape = min(screenW, screenH).toFloat() / max(screenW, screenH)
        val cut = centreCut(w, h, shape)
        val outW = min(min(screenW, screenH), cut[2])
        val outH = (outW / shape).roundToInt().coerceAtMost(cut[3])
        var sample = 1
        while (w / (sample * 2) >= outW && h / (sample * 2) >= outH) sample *= 2
        return intArrayOf(sample, outW, outH)
    }

    /** The biggest rectangle of width to height [shape] that fits a [w] x [h] picture, centred: x, y, width, height. */
    internal fun centreCut(w: Int, h: Int, shape: Float): IntArray {
        val cutW = min(w.toFloat(), h * shape).roundToInt().coerceAtLeast(1)
        val cutH = min(h.toFloat(), w / shape).roundToInt().coerceAtLeast(1)
        return intArrayOf((w - cutW) / 2, (h - cutH) / 2, cutW, cutH)
    }
}
