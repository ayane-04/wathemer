// Draws a drawable small, so a hook can ask what colour it is and whether it is the glyph it expects.
package com.wathemer.app.hooks

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Drawable
import kotlin.math.abs

object GlyphProbe {

    private const val SIDE = 48

    // Steps of alpha two draws of one glyph may differ by after scaling.
    private const val SLACK = 8

    private val bitmap: Bitmap by lazy { Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888) }
    private val canvas: Canvas by lazy { Canvas(bitmap) }
    private val pixels = IntArray(SIDE * SIDE)

    /** Leaves [d] drawn into [pixels]; false, with them cleared, when it will not draw (a hardware bitmap throws on this canvas). */
    private fun draw(d: Drawable): Boolean {
        val was = d.copyBounds()
        val saved = canvas.save()
        try {
            bitmap.eraseColor(Color.TRANSPARENT)
            d.setBounds(0, 0, SIDE, SIDE)
            d.draw(canvas)
            bitmap.getPixels(pixels, 0, SIDE, 0, 0, SIDE, SIDE)
            return true
        } catch (_: Exception) {
            pixels.fill(0)
            return false
        } finally {
            canvas.restoreToCount(saved)
            d.bounds = was
        }
    }

    /** The colour [d] is drawn in, from its most opaque pixel; null when nothing of it shows. */
    @Synchronized
    fun ink(d: Drawable): Int? {
        if (!draw(d)) return null
        var best = 0
        for (p in pixels) if ((p ushr 24) > (best ushr 24)) best = p
        return if ((best ushr 24) == 0) null else best
    }

    /** [d]'s shape: the alpha of each probe pixel, scaled so the most opaque is full, because a tint can carry alpha of its own; null when nothing shows. */
    @Synchronized
    fun shape(d: Drawable): ByteArray? {
        if (!draw(d)) return null
        var top = 0
        for (p in pixels) top = maxOf(top, p ushr 24)
        if (top == 0) return null
        return ByteArray(pixels.size) { ((pixels[it] ushr 24) * 255 / top).toByte() }
    }

    /** Whether [d] draws the same shape as any of [shapes]. */
    @Synchronized
    fun matches(d: Drawable, shapes: List<ByteArray>): Boolean {
        val s = shape(d) ?: return false
        return shapes.any { r -> r.indices.all { abs((r[it].toInt() and 0xFF) - (s[it].toInt() and 0xFF)) <= SLACK } }
    }
}
