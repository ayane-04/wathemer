// Draws the effect programs on a small offscreen surface and reads the pixels back, before a chat meets them.
package com.wathemer.app.glass

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.PixelFormat
import android.graphics.RectF
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.Surface
import android.view.View
import androidx.annotation.RequiresApi

internal object EffectProbe {

    /** How long the picture may take, ms; the programs compile at their first draw, and that is the wait. */
    private const val TIMEOUT_MS = 3_000L

    /** Runs the test; [done] gets null when every tile read right, else the reason, once, on the main thread. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun run(root: View, ios: IosRecipe?, done: (String?) -> Unit) {
        Run(root.resources.displayMetrics.density, ios, done).start()
    }

    private class Run(private val density: Float, private val ios: IosRecipe?, private val done: (String?) -> Unit) {

        private val main = Handler(Looper.getMainLooper())
        private val thread = HandlerThread("wt-fx-probe")
        private var reader: ImageReader? = null
        private var finished = false
        private val timeout = Runnable { finish("no picture came back in $TIMEOUT_MS ms") }

        fun start() {
            try {
                thread.start()
                val r = ImageReader.newInstance(EffectCanary.WIDTH, EffectCanary.HEIGHT, PixelFormat.RGBA_8888, 3)
                reader = r
                r.setOnImageAvailableListener({ onImage(it) }, Handler(thread.looper))
                main.postDelayed(timeout, TIMEOUT_MS)
                draw(r.surface)
            } catch (t: Throwable) {
                finish("the test surface could not draw: $t")
            }
        }

        /** The six tiles, drawn through the painter as a chat draws a bubble. */
        private fun draw(surface: Surface) {
            val painter = BubbleGlassPainter(density)
            val params = GlassParams(density)
            params.ios = ios
            val place = Matrix()
            place.setScale(EffectCanary.TILE / 2f, EffectCanary.TILE / 2f)
            val clip = RectF(0f, 0f, EffectCanary.TILE.toFloat(), EffectCanary.TILE.toFloat())
            val image = pixels(EffectCanary.IMAGE)
            val other = pixels(EffectCanary.COPY)
            val mixed = pixels(EffectCanary.MIX)
            val clear = copyOf(0, Color.TRANSPARENT)
            val opaque = copyOf(1, EffectCanary.COPY)
            val half = copyOf(2, EffectCanary.COPY_HALF)
            val canvas = surface.lockHardwareCanvas()
            try {
                canvas.drawColor(EffectCanary.BACKGROUND)
                tile(canvas, painter, params, clip, place, EffectCanary.PLAIN, image, null)
                tile(canvas, painter, params, clip, place, EffectCanary.CLEAR, image, clear)
                tile(canvas, painter, params, clip, place, EffectCanary.OTHER, other, null)
                tile(canvas, painter, params, clip, place, EffectCanary.OPAQUE, image, opaque)
                tile(canvas, painter, params, clip, place, EffectCanary.HALF, image, half)
                tile(canvas, painter, params, clip, place, EffectCanary.MIXED, mixed, null)
            } finally {
                surface.unlockCanvasAndPost(canvas)
            }
        }

        private fun tile(
            canvas: Canvas, painter: BubbleGlassPainter, params: GlassParams, clip: RectF, place: Matrix,
            index: Int, bmp: Bitmap, fx: EffectBackdrop.Frame?,
        ) {
            val save = canvas.save()
            canvas.translate((index % EffectCanary.COLS * EffectCanary.TILE).toFloat(), (index / EffectCanary.COLS * EffectCanary.TILE).toFloat())
            painter.paint(
                canvas, clip, params, 0, bmp, place, 0f, 0f, 0f, 0, 0f,
                sharp = bmp, sharpPlace = place, rec = record(bmp, place), fx = fx,
            )
            canvas.restoreToCount(save)
        }

        /** iOS style reads its pictures from a window record, with the frost mixing its two copies. */
        private fun record(bmp: Bitmap, place: Matrix): WallpaperRecord? {
            val recipe = ios ?: return null
            val cap = GlassParams.iosFrostCap
            val sigma = recipe.sigma(density, EffectCanary.TILE, EffectCanary.TILE).let { if (cap > 0f) minOf(it, cap) else it }
            val r = WallpaperRecord(bmp, 0, bmp, true, bmp, sigma * 1.5f, sigma * 0.5f)
            r.bubblePlacement = place
            r.selectionPlacement = place
            r.srcPlacement = place
            return r
        }

        private fun pixels(argb: Int): Bitmap {
            val b = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
            b.eraseColor(argb)
            return b
        }

        private fun copyOf(slot: Int, argb: Int): EffectBackdrop.Frame {
            val f = EffectBackdrop.Frame()
            f.bitmap = pixels(argb)
            f.slot = slot
            f.place.setScale(EffectCanary.TILE / 2f, EffectCanary.TILE / 2f)
            f.tapPx = EffectCanary.TILE / 2f
            return f
        }

        /** On the surface's own thread: reads each tile's centre and judges the six. */
        private fun onImage(rd: ImageReader) {
            val why = verdict(rd)
            main.post { finish(why) }
        }

        private fun verdict(rd: ImageReader): String? {
            try {
                val image = rd.acquireLatestImage() ?: return "no picture was waiting"
                try {
                    val plane = image.planes[0]
                    val buf = plane.buffer
                    val px = IntArray(EffectCanary.TILES)
                    for (i in px.indices) {
                        val x = i % EffectCanary.COLS * EffectCanary.TILE + EffectCanary.TILE / 2
                        val y = i / EffectCanary.COLS * EffectCanary.TILE + EffectCanary.TILE / 2
                        val at = y * plane.rowStride + x * plane.pixelStride
                        px[i] = Color.argb(
                            buf.get(at + 3).toInt() and 0xFF, buf.get(at).toInt() and 0xFF,
                            buf.get(at + 1).toInt() and 0xFF, buf.get(at + 2).toInt() and 0xFF,
                        )
                    }
                    return EffectCanary.judge(px)
                } finally {
                    image.close()
                }
            } catch (t: Throwable) {
                return "the pixels could not be read: $t"
            }
        }

        /** Main thread; the first of the picture and the timeout wins. */
        private fun finish(why: String?) {
            if (finished) return
            finished = true
            main.removeCallbacks(timeout)
            runCatching { done(why) }
            // Closed on the worker, which may still be waiting for the GPU.
            if (thread.isAlive) {
                Handler(thread.looper).post {
                    runCatching { reader?.close() }
                    thread.quitSafely()
                }
            }
        }
    }
}
