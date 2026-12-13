// A set's picture as WhatsApp draws it, which a host hook can let draw larger than its box where the host leaves room.
package com.wathemer.app.hooks.emoji

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import com.wathemer.app.util.EmojiZoom
import kotlin.math.min

/** Draws as a plain bitmap drawable until a host gives it a zoom; [shape] is its ink as [EmojiZoom] measures it. */
internal class SetPicture(res: Resources, bitmap: Bitmap, val shape: Long) : BitmapDrawable(res, bitmap) {

    private var kind = PLAIN
    private var requested = 1f
    private var line = 0
    private var given = 1f
    private var zoom = 1f
    private val dst = RectF()

    /** In a line of text whose own height is [line]: wider than its square where the zoomed ink needs it, never taller. */
    fun inLine(requested: Float, line: Int) {
        if (kind == LINE && this.requested == requested && this.line == line) return
        kind = LINE
        this.requested = requested
        this.line = line
        val b = bounds
        setBounds(b.left, b.top, b.right, b.bottom)
        place(bounds)
    }

    /** In a panel cell, which centres the box in itself, so the room is read from where the box sits; [marked] keeps it off the tone mark. */
    fun inCell(requested: Float, marked: Boolean) {
        kind = if (marked) MARKED else CELL
        this.requested = requested
        place(bounds)
    }

    fun at(zoom: Float) {
        kind = GIVEN
        given = zoom
        place(bounds)
    }

    override fun setBounds(left: Int, top: Int, right: Int, bottom: Int) {
        if (kind != LINE) return super.setBounds(left, top, right, bottom)
        val square = bottom - top
        val z = EmojiZoom.lineZoom(requested, shape, square, line)
        super.setBounds(left, top, left + EmojiZoom.lineWidth(square, z, shape), bottom)
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        place(bounds)
    }

    private fun place(b: Rect) {
        val side = if (kind == LINE) b.height() else min(b.width(), b.height())
        zoom = when (kind) {
            LINE -> EmojiZoom.lineZoom(requested, shape, side, line)
            CELL -> EmojiZoom.roomZoom(requested, shape, side, min(b.left, b.top).toFloat())
            MARKED -> EmojiZoom.cellZoom(requested, shape, side, min(b.left, b.top).toFloat())
            GIVEN -> given
            else -> 1f
        }
        val half = side * zoom / 2f
        dst.set(b.exactCenterX() - half, b.exactCenterY() - half, b.exactCenterX() + half, b.exactCenterY() + half)
    }

    override fun draw(canvas: Canvas) {
        if (zoom == 1f) return super.draw(canvas)
        val picture = bitmap ?: return
        canvas.drawBitmap(picture, null, dst, paint)
    }

    private companion object {
        const val PLAIN = 0
        const val LINE = 1
        const val CELL = 2
        const val MARKED = 3
        const val GIVEN = 4
    }
}
