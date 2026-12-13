// A gradient as a wallpaper picture, for the Background colour's Gradient side; the picture takes the road a picked image takes.
package com.wathemer.app.settings.prefs

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.wathemer.app.util.FillGradient
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

object WallpaperGradient {

    private const val TAG = "WaThemer.Wallpaper"

    /** The limits a theme's wallpaper is held to: a side, and a pixel count that still decodes whole inside WhatsApp. */
    private const val MAX_SIDE = 8192
    private const val MAX_PIXELS = 8L * 1024 * 1024

    /** Rows worked out at a time, so the pixels never exist whole beside the bitmap. */
    private const val BAND = 64

    /** The ordered dither matrix, in sixteenths. */
    private val BAYER = intArrayOf(0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5)

    /** The picture's width and height for a screen: portrait always, as a wallpaper fit is, and inside the limits. */
    fun sizeFor(screenW: Int, screenH: Int): IntArray {
        var w = min(screenW, screenH).coerceAtLeast(1).toDouble()
        var h = max(screenW, screenH).coerceAtLeast(1).toDouble()
        val shrink = min(1.0, min(MAX_SIDE / h, sqrt(MAX_PIXELS / (w * h))))
        w *= shrink
        h *= shrink
        return intArrayOf(w.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1))
    }

    /** Rows [y0] up to [y0] + [rows] of a [w] by [h] picture, written into [out] from its start: opaque, [from] to [to] along [dir], dithered. */
    fun fillRows(out: IntArray, y0: Int, rows: Int, w: Int, h: Int, from: Int, to: Int, dir: Int) {
        val axis = FillGradient.axis(dir, w.toFloat(), h.toFloat())
        val dx = axis[2] - axis[0]
        val dy = axis[3] - axis[1]
        val span = dx * dx + dy * dy
        val stepX = if (span > 0f) dx / span else 0f
        val stepY = if (span > 0f) dy / span else 0f
        val fr = (from shr 16) and 0xFF
        val fg = (from shr 8) and 0xFF
        val fb = from and 0xFF
        val dr = ((to shr 16) and 0xFF) - fr
        val dg = ((to shr 8) and 0xFF) - fg
        val db = (to and 0xFF) - fb
        for (row in 0 until rows) {
            val y = y0 + row
            val base = (y + 0.5f - axis[1]) * stepY - axis[0] * stepX
            for (x in 0 until w) {
                val t = (base + (x + 0.5f) * stepX).coerceIn(0f, 1f)
                // A fraction in (0, 1) added before the floor rounds a channel up with that chance.
                val d = (BAYER[(y and 3) * 4 + (x and 3)] + 0.5f) / 16f
                val r = (fr + dr * t + d).toInt().coerceIn(0, 255)
                val g = (fg + dg * t + d).toInt().coerceIn(0, 255)
                val b = (fb + db * t + d).toInt().coerceIn(0, 255)
                out[row * w + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
    }

    /** The picture, or null when it cannot be made. */
    fun render(w: Int, h: Int, from: Int, to: Int, dir: Int): Bitmap? = try {
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val band = IntArray(w * min(BAND, h))
        var y = 0
        while (y < h) {
            val rows = min(BAND, h - y)
            fillRows(band, y, rows, w, h, from, to, dir)
            bitmap.setPixels(band, 0, w, 0, y, w, rows)
            y += rows
        }
        bitmap
    } catch (t: Throwable) {
        Log.w(TAG, "gradient: could not draw the picture: $t")
        null
    }

    /** Draws the picture for a screen and saves it as the wallpaper file; the caller sets the prefs. Null when it could not be drawn or saved. */
    fun write(context: Context, screenW: Int, screenH: Int, from: Int, to: Int, dir: Int): File? {
        val size = sizeFor(screenW, screenH)
        val bitmap = render(size[0], size[1], from, to, dir) ?: return null
        val bytes = try {
            val out = ByteArrayOutputStream()
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) return null
            out.toByteArray()
        } finally {
            bitmap.recycle()
        }
        return WallpaperAsset.persist(context) { ByteArrayInputStream(bytes) }
    }
}
