// How far a set's picture may grow where WhatsApp draws it, from the picture's own ink and the room its host leaves round it.
package com.wathemer.app.util

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object EmojiZoom {

    /** Ink is measured in 64ths of its picture's side, so the small and the large picture of one emoji share one shape. */
    const val GRID = 64

    /** A pixel above this alpha is ink, the bar the converter clears haze at. */
    const val INK_ALPHA = 16

    /** The shape of a picture with no ink. */
    const val NONE = 0L

    /** WhatsApp's tone mark in a panel cell: its long side, measured from the cell's centre as across plus down, as a share of the cell. */
    const val MARK_LINE = 0.65f

    private const val HALF = GRID / 2

    /** One step of the grid stays clear round the ink, as the converter keeps one pixel clear round it. */
    private const val MARGIN = 1

    private const val CORNER_BIAS = GRID

    /** A shape from its ink box, in grid steps, and how far its ink reaches toward the bottom right, as across plus down from the centre. */
    fun shapeOf(x0: Int, y0: Int, x1: Int, y1: Int, corner: Int): Long {
        val box = (x0 or (y0 shl 8) or (x1 shl 16) or (y1 shl 24)).toLong() and 0xFFFFFFFFL
        val far = ((corner + CORNER_BIAS).toLong() and 0xFFL) shl 32
        return box or far
    }

    fun x0(shape: Long): Int = (shape and 0xFF).toInt()

    fun y0(shape: Long): Int = ((shape ushr 8) and 0xFF).toInt()

    fun x1(shape: Long): Int = ((shape ushr 16) and 0xFF).toInt()

    fun y1(shape: Long): Int = ((shape ushr 24) and 0xFF).toInt()

    fun corner(shape: Long): Int = ((shape ushr 32) and 0xFF).toInt() - CORNER_BIAS

    /** A picture known as the set's before its ink is measured: its entry, kept below zero where no shape is. */
    fun entryMark(entry: Int): Long = -(entry.toLong() + 1)

    fun isEntry(mark: Long): Boolean = mark < 0

    fun entryOf(mark: Long): Int = (-mark - 1).toInt()

    /** The shape of a [side] by [side] picture's pixels above [INK_ALPHA], rounded outwards to the grid; [NONE] when there are none. */
    fun shapeOf(argb: IntArray, side: Int): Long {
        if (side <= 0 || argb.size < side * side) return NONE
        var x0 = side
        var y0 = side
        var x1 = 0
        var y1 = 0
        var far = -1
        for (y in 0 until side) {
            val row = y * side
            for (x in 0 until side) {
                if ((argb[row + x] ushr 24) <= INK_ALPHA) continue
                if (x < x0) x0 = x
                if (x + 1 > x1) x1 = x + 1
                if (y < y0) y0 = y
                y1 = y + 1
                if (x + y > far) far = x + y
            }
        }
        if (x1 <= x0 || y1 <= y0) return NONE
        return shapeOf(down(x0, side), down(y0, side), up(x1, side), up(y1, side), up(far + 2, side) - GRID)
    }

    private fun down(px: Int, side: Int): Int = (px.toLong() * GRID / side).toInt()

    private fun up(px: Int, side: Int): Int = ((px.toLong() * GRID + side - 1) / side).toInt()

    /** How far the ink reaches from the picture's centre across, in grid steps. */
    fun reachX(shape: Long): Int = max(HALF - x0(shape), x1(shape) - HALF)

    /** How far it reaches from the centre up or down. */
    fun reachY(shape: Long): Int = max(HALF - y0(shape), y1(shape) - HALF)

    fun zoomOf(percent: Int): Float = EmojiSets.clampSize(percent) / 100f

    /** In a line of text whose emoji box is [square] high, the zoom held so the ink stays inside the height the line keeps round the box. */
    fun lineZoom(requested: Float, shape: Long, square: Int, line: Int): Float {
        if (!(requested > 1f)) return requested
        if (shape == NONE || square <= 0) return 1f
        val room = HALF * bandOf(square, line).toFloat() / square - MARGIN
        return min(requested, max(1f, room / reachY(shape)))
    }

    /** The height a line keeps round a [square] box: the font's [line], pushed out by a taller box's excess at the top and again at the bottom. */
    fun bandOf(square: Int, line: Int): Int = when {
        line <= 0 -> square
        square > line -> 2 * square - line
        else -> line
    }

    /** The width a line gives the picture at [zoom]: its box, or wider so the ink keeps its clear step at each side. */
    fun lineWidth(square: Int, zoom: Float, shape: Long): Int {
        if (!(zoom > 1f) || shape == NONE || square <= 0) return square
        return max(square, ceil(square * (reachX(shape) * zoom + MARGIN) / HALF).toInt())
    }

    /** In a box [box] pixels across with [room] pixels clear round it, or cut into it when negative, the zoom held so the ink stays inside that room. */
    fun roomZoom(requested: Float, shape: Long, box: Int, room: Float): Float {
        if (!(requested > 1f)) return requested
        if (shape == NONE || box <= 0) return 1f
        val reach = max(reachX(shape), reachY(shape))
        val cap = (HALF + room * GRID / box - MARGIN) / reach
        return min(requested, max(1f, cap))
    }

    /** In a panel cell, the room's zoom also held so the ink stays clear of the corner where WhatsApp draws its tone mark. */
    fun cellZoom(requested: Float, shape: Long, box: Int, room: Float): Float {
        val zoom = roomZoom(requested, shape, box, room)
        if (!(zoom > 1f)) return zoom
        val corner = corner(shape)
        if (corner <= 0) return zoom
        val cell = (box + 2 * room) * GRID / box
        return min(zoom, max(1f, (MARK_LINE * cell - MARGIN) / corner))
    }

    fun sideOf(side: Int, zoom: Float): Int = (side * zoom).roundToInt()
}
