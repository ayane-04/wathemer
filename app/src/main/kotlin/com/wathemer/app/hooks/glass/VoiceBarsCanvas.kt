// The stand-in canvas for the voice note waveform: it thins each bar and keeps the bar's height.
package com.wathemer.app.hooks.glass

import android.graphics.Canvas
import android.graphics.Paint

/** A bar's thickness as a share of WhatsApp's; its height is kept. */
private const val BAR_SHARE = 0.65f

/** Stands in for the canvas while the waveform paints: it calls only getWidth, getHeight, save, clipRect, restore, drawCircle, and drawLine or drawLines by build. */
internal class VoiceBarsCanvas(private val onBars: () -> Unit) : Canvas() {
    @JvmField var target: Canvas? = null

    /** One draw's bars with their ends moved out, grown only when a draw has more bars than any before it. */
    private var ends = FloatArray(0)

    override fun getWidth(): Int = target?.width ?: 0

    override fun getHeight(): Int = target?.height ?: 0

    override fun save(): Int = target?.save() ?: 0

    override fun restore() {
        target?.restore()
    }

    override fun clipRect(left: Float, top: Float, right: Float, bottom: Float): Boolean =
        target?.clipRect(left, top, right, bottom) ?: false

    override fun drawCircle(cx: Float, cy: Float, radius: Float, paint: Paint) {
        target?.drawCircle(cx, cy, radius, paint)
    }

    override fun drawLine(startX: Float, startY: Float, stopX: Float, stopY: Float, paint: Paint) {
        val out = target ?: return
        val was = paint.strokeWidth
        // A bar is a vertical line; anything else is not WhatsApp's waveform and draws as it came.
        if (startX != stopX || !(was > 0f)) {
            out.drawLine(startX, startY, stopX, stopY, paint)
            return
        }
        // The round caps shrink with the stroke, so the line grows by the difference to keep the bar's height.
        val grow = was * (1f - BAR_SHARE) / 2f
        val down = if (stopY >= startY) 1f else -1f
        paint.strokeWidth = was * BAR_SHARE
        try {
            out.drawLine(startX, startY - down * grow, stopX, stopY + down * grow, paint)
        } finally {
            paint.strokeWidth = was
        }
        onBars()
    }

    override fun drawLines(pts: FloatArray, offset: Int, count: Int, paint: Paint) {
        val out = target ?: return
        val was = paint.strokeWidth
        val bars = if (offset >= 0 && count >= 0 && count <= pts.size - offset) count / 4 else 0
        // The bars come as one batch of vertical lines; anything else is not WhatsApp's waveform and draws as it came.
        if (bars == 0 || !(was > 0f) || !allVertical(pts, offset, bars)) {
            out.drawLines(pts, offset, count, paint)
            return
        }
        if (ends.size < bars * 4) ends = FloatArray(maxOf(bars * 4, ends.size * 2))
        // The round caps shrink with the stroke, so each line grows by the difference to keep the bar's height.
        val grow = was * (1f - BAR_SHARE) / 2f
        for (i in 0 until bars) {
            val at = offset + i * 4
            val down = if (pts[at + 3] >= pts[at + 1]) 1f else -1f
            ends[i * 4] = pts[at]
            ends[i * 4 + 1] = pts[at + 1] - down * grow
            ends[i * 4 + 2] = pts[at + 2]
            ends[i * 4 + 3] = pts[at + 3] + down * grow
        }
        paint.strokeWidth = was * BAR_SHARE
        try {
            out.drawLines(ends, 0, bars * 4, paint)
        } finally {
            paint.strokeWidth = was
        }
        onBars()
    }

    private fun allVertical(pts: FloatArray, offset: Int, bars: Int): Boolean {
        for (i in 0 until bars) if (pts[offset + i * 4] != pts[offset + i * 4 + 2]) return false
        return true
    }
}
