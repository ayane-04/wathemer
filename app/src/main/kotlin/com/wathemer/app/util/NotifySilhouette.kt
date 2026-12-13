// Turns a picture into the one-colour shape Android draws for a small icon: white pixels with the shape in the alpha channel.
package com.wathemer.app.util

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

object NotifySilhouette {

    /** The mask's side; Android shrinks it to the status bar's box. */
    const val SIZE = 96

    /** The clear border around the figure inside the mask. */
    const val MARGIN = 3

    const val DETAIL_MIN = 0
    const val DETAIL_MAX = 100
    const val DETAIL_DEFAULT = 50

    /** The widest a figure may be against its height, or the other way round. */
    const val MAX_ASPECT = 2.2f

    /** The share of the mask the shape must ink, and the most it may. */
    const val MIN_COVERAGE = 0.02f
    const val MAX_COVERAGE = 0.80f

    /** More separate pieces than this, or a boundary longer than [MAX_EDGE_RATIO] times the inked area, is too busy for one colour. */
    const val MAX_PARTS = 16
    const val MAX_EDGE_RATIO = 1.0f

    /** A picture whose pixels sit this much between the background and the figure, rather than on one or the other, is a photo and not a shape. */
    const val MAX_SOFT_SHARE = 0.07f

    enum class Refusal { UNREADABLE, NOTHING, WIDE, FILLED, BUSY }

    /** [pixels] are [SIZE] by [SIZE] ARGB, white with the shape in alpha; [coverage] is the share of the square the shape inks. */
    class Mask(val pixels: IntArray, val coverage: Float)

    sealed interface Result {
        class Ok(val mask: Mask) : Result
        class Refused(val why: Refusal) : Result
    }

    private const val MIN_SIDE = 8
    private const val MAX_PIXELS = 4_000_000

    /** A picture has its own transparency when this many in a thousand of its pixels are mostly clear. */
    private const val OWN_ALPHA_PERMILLE = 15

    /** Fewer inked source pixels than this many in a thousand is no shape at all. */
    private const val MIN_INK_PERMILLE = 2

    /** A pixel at or above this level of the shape counts as ink when the figure's box is measured. */
    private const val INK_LEVEL = 0.5f

    /** A part smaller than this many pixels is dust, not a piece. */
    private const val MIN_PART = 4

    /** A corner patch with fewer opaque pixels than this says nothing about the plate. */
    private const val MIN_PATCH = 4

    /** A pixel at or above this alpha is solid: its colour is what it shows. */
    private const val SOLID_ALPHA = 250

    /** Pixels at half alpha or more that fill this many in a thousand of their box make a plate, such as a disc or a rounded square, that may carry a figure. */
    private const val PLATE_FILL_PERMILLE = 700

    /** The colour distance, on a 0 to 255 scale, below which a pixel is the plate and above which it is the figure, at Detail 50. */
    private const val NOISE_FLOOR = 28f
    private const val FIGURE_DISTANCE = 70f

    /** The plate of a picture whose corners say nothing. */
    private val WHITE = intArrayOf(255, 255, 255)

    /** Makes the mask of [pixels], [width] by [height] ARGB; [detail] moves the cut and [invert] swaps the shape and its background. */
    fun make(pixels: IntArray, width: Int, height: Int, detail: Int = DETAIL_DEFAULT, invert: Boolean = false): Result {
        if (width < MIN_SIDE || height < MIN_SIDE || width.toLong() * height > MAX_PIXELS || pixels.size != width * height) {
            return Result.Refused(Refusal.UNREADABLE)
        }
        val level = detail.coerceIn(DETAIL_MIN, DETAIL_MAX)
        if (!hasOwnAlpha(pixels)) {
            return shapeOf(colourPlane(pixels, width, height, level, plateOf(pixels, width, height) ?: WHITE), invert, width, height)
        }
        // Only a clean figure on a plate beats its alpha; Invert may also refuse a plate it barely cuts.
        if (isPlate(pixels, width, height)) {
            val figure = figureOnPlate(pixels, width, height, level, invert)
            if (figure is Result.Ok || (invert && figure is Result.Refused && figure.why == Refusal.FILLED)) return figure
        }
        return shapeOf(alphaPlane(pixels, level), invert, width, height)
    }

    /** Fits [read] into the mask, or says why it cannot be one colour. */
    private fun shapeOf(read: Plane, invert: Boolean, width: Int, height: Int): Result {
        if (read.soft > MAX_SOFT_SHARE) return Result.Refused(Refusal.BUSY)
        val plane = read.shape
        if (invert) for (i in plane.indices) plane[i] = 1f - plane[i]
        val box = inkBox(plane, width, height) ?: return Result.Refused(Refusal.NOTHING)
        val bw = box[2] - box[0] + 1
        val bh = box[3] - box[1] + 1
        if (max(bw, bh).toFloat() > MAX_ASPECT * min(bw, bh)) return Result.Refused(Refusal.WIDE)
        val scale = (SIZE - 2 * MARGIN).toFloat() / max(bw, bh)
        val fitted = resample(plane, width, box[0], box[1], bw, bh, scale)
        val out = IntArray(SIZE * SIZE)
        var sum = 0.0
        for (i in out.indices) {
            val a = (fitted[i].coerceIn(0f, 1f) * 255f + 0.5f).toInt()
            out[i] = (a shl 24) or 0x00FFFFFF
            sum += a / 255.0
        }
        val coverage = (sum / out.size).toFloat()
        if (coverage < MIN_COVERAGE) return Result.Refused(Refusal.NOTHING)
        if (coverage > MAX_COVERAGE) return Result.Refused(Refusal.FILLED)
        if (isBusy(out)) return Result.Refused(Refusal.BUSY)
        return Result.Ok(Mask(out, coverage))
    }

    /** [shape] is how much each pixel belongs to the shape, 0 to 1; [soft] is the share of pixels that sit between background and figure, 0 for a picture with its own alpha. */
    private class Plane(val shape: FloatArray, val soft: Float)

    /** Whether enough of the picture is mostly clear for its alpha to be the shape. */
    private fun hasOwnAlpha(px: IntArray): Boolean {
        var clear = 0
        for (c in px) if ((c ushr 24) < 128) clear++
        return clear.toLong() * 1000 >= px.size.toLong() * OWN_ALPHA_PERMILLE
    }

    /** The picture's own alpha as the shape. */
    private fun alphaPlane(px: IntArray, detail: Int): Plane {
        val out = FloatArray(px.size)
        // At Detail 50 the alpha is used as it stands; more detail lifts the faint parts and less drops them.
        val gamma = 2.0.pow((50 - detail) / 50.0).toFloat()
        for (i in px.indices) {
            val a = (px[i] ushr 24) / 255f
            out[i] = if (gamma == 1f) a else a.pow(gamma)
        }
        return Plane(out, 0f)
    }

    /** Each pixel's distance from [plate] as the shape; a clear pixel counts as the plate. */
    private fun colourPlane(px: IntArray, w: Int, h: Int, detail: Int, plate: IntArray): Plane {
        val n = w * h
        val out = FloatArray(n)
        val lo = NOISE_FLOOR + (50 - detail) * 0.48f
        val hi = FIGURE_DISTANCE + (50 - detail) * 1.2f
        var between = 0
        for (i in 0 until n) {
            val c = px[i]
            val a = (c ushr 24) / 255f
            val dr = (((c shr 16) and 0xFF) - plate[0]) * a
            val dg = (((c shr 8) and 0xFF) - plate[1]) * a
            val db = ((c and 0xFF) - plate[2]) * a
            val dist = sqrt((dr * dr + dg * dg + db * db) / 3f)
            if (dist > lo && dist < hi) between++
            out[i] = ((dist - lo) / (hi - lo)).coerceIn(0f, 1f)
        }
        return Plane(out, between.toFloat() / n)
    }

    /** The plate colour: the middle value of each channel in a small patch at each corner, then the one colour most corners agree with; null when no corner shows a solid pixel. */
    private fun plateOf(px: IntArray, w: Int, h: Int): IntArray? {
        val r = max(2, min(w, h) / 32)
        val corners = ArrayList<IntArray>(4)
        for (corner in 0 until 4) {
            val right = (corner and 1) != 0
            val bottom = (corner and 2) != 0
            val seen = patchAt(px, w, if (right) w - r else 0, if (bottom) h - r else 0, r) ?: patchOnDiagonal(px, w, h, r, right, bottom)
            if (seen != null) corners += seen
        }
        if (corners.isEmpty()) return null
        var best = corners[0]
        var bestVotes = -1
        for (i in corners.indices) {
            var votes = 0
            for (j in corners.indices) if (j != i && distance(corners[i], corners[j]) < NOISE_FLOOR) votes++
            if (votes > bestVotes) {
                best = corners[i]
                bestVotes = votes
            }
        }
        return best
    }

    /** The middle colour of the solid pixels in the [r] by [r] patch at [x0], [y0]; null when too few say anything. */
    private fun patchAt(px: IntArray, w: Int, x0: Int, y0: Int, r: Int): IntArray? {
        val reds = IntArray(r * r)
        val greens = IntArray(r * r)
        val blues = IntArray(r * r)
        var n = 0
        for (y in y0 until y0 + r) for (x in x0 until x0 + r) {
            val c = px[y * w + x]
            if ((c ushr 24) < SOLID_ALPHA) continue
            reds[n] = (c shr 16) and 0xFF
            greens[n] = (c shr 8) and 0xFF
            blues[n] = c and 0xFF
            n++
        }
        return if (n >= MIN_PATCH) intArrayOf(median(reds, n), median(greens, n), median(blues, n)) else null
    }

    /** A clear corner reads the patch, running inward, where its diagonal first meets a solid pixel, so a disc or a rounded square gives its own colour. */
    private fun patchOnDiagonal(px: IntArray, w: Int, h: Int, r: Int, right: Boolean, bottom: Boolean): IntArray? {
        for (k in 0 until min(w, h) / 2) {
            val x = if (right) w - 1 - k else k
            val y = if (bottom) h - 1 - k else k
            if ((px[y * w + x] ushr 24) < SOLID_ALPHA) continue
            return patchAt(px, w, (if (right) x - r + 1 else x).coerceIn(0, w - r), (if (bottom) y - r + 1 else y).coerceIn(0, h - r), r)
        }
        return null
    }

    private fun distance(a: IntArray, b: IntArray): Float {
        val dr = (a[0] - b[0]).toFloat()
        val dg = (a[1] - b[1]).toFloat()
        val db = (a[2] - b[2]).toFloat()
        return sqrt((dr * dr + dg * dg + db * db) / 3f)
    }

    private fun median(v: IntArray, n: Int): Int {
        java.util.Arrays.sort(v, 0, n)
        return v[n / 2]
    }

    /** Whether the pixels at half alpha or more fill most of their own box, as a disc, a rounded square or a speech bubble does and a line drawing never does. */
    private fun isPlate(px: IntArray, w: Int, h: Int): Boolean {
        var x0 = w
        var y0 = h
        var x1 = -1
        var y1 = -1
        var solid = 0L
        for (y in 0 until h) for (x in 0 until w) {
            if ((px[y * w + x] ushr 24) < 128) continue
            solid++
            if (x < x0) x0 = x
            if (x > x1) x1 = x
            if (y < y0) y0 = y
            if (y > y1) y1 = y
        }
        if (x1 < 0) return false
        return solid * 1000 >= (x1 - x0 + 1).toLong() * (y1 - y0 + 1) * PLATE_FILL_PERMILLE
    }

    /** What stands out from a plate's own colour, or with [invert] the plate with that cut out; null when the picture has no plate colour or nothing stands out on it. */
    private fun figureOnPlate(px: IntArray, w: Int, h: Int, detail: Int, invert: Boolean): Result? {
        val plate = plateOf(px, w, h) ?: return null
        val read = colourPlane(px, w, h, detail, plate)
        if (inkBox(read.shape, w, h) == null) return null
        if (invert) for (i in read.shape.indices) read.shape[i] = (px[i] ushr 24) / 255f * (1f - read.shape[i])
        return shapeOf(read, false, w, h)
    }

    /** The box of the pixels that are ink as left, top, right, bottom inclusive; null when there are too few to be a shape. */
    private fun inkBox(plane: FloatArray, w: Int, h: Int): IntArray? {
        var x0 = w
        var y0 = h
        var x1 = -1
        var y1 = -1
        var ink = 0L
        for (y in 0 until h) for (x in 0 until w) {
            if (plane[y * w + x] < INK_LEVEL) continue
            ink++
            if (x < x0) x0 = x
            if (x > x1) x1 = x
            if (y < y0) y0 = y
            if (y > y1) y1 = y
        }
        if (x1 < 0 || ink * 1000 < w.toLong() * h * MIN_INK_PERMILLE) return null
        return intArrayOf(x0, y0, x1, y1)
    }

    /** The source samples behind each output sample along one axis: [start] and [count] pick them and [weight] from [offset] weighs them. */
    private class Taps(val start: IntArray, val count: IntArray, val offset: IntArray, val weight: FloatArray)

    /** Shrinking averages the area each output sample covers; enlarging blends the two nearest source samples. Outside the box is clear. */
    private fun taps(lo: Int, len: Int, scale: Float, off: Float): Taps {
        val per = if (scale <= 1f) ceil(1f / scale).toInt() + 2 else 2
        val start = IntArray(SIZE)
        val count = IntArray(SIZE)
        val offset = IntArray(SIZE)
        val weight = FloatArray(SIZE * per)
        val end = lo + len
        for (i in 0 until SIZE) {
            offset[i] = i * per
            val a = lo + (i - off) / scale
            val b = lo + (i + 1 - off) / scale
            if (scale <= 1f) {
                val first = max(floor(a).toInt(), lo)
                val last = min(ceil(b).toInt(), end)
                start[i] = first
                var k = 0
                var j = first
                while (j < last && k < per) {
                    val overlap = min(b, j + 1f) - max(a, j.toFloat())
                    weight[offset[i] + k] = if (overlap > 0f) overlap / (b - a) else 0f
                    k++
                    j++
                }
                count[i] = k
                continue
            }
            val centre = (a + b) / 2f
            if (centre < lo || centre >= end) {
                start[i] = lo
                count[i] = 0
                continue
            }
            val u = centre - 0.5f
            val j0 = floor(u).toInt()
            val t = u - j0
            val ja = j0.coerceIn(lo, end - 1)
            val jb = (j0 + 1).coerceIn(lo, end - 1)
            start[i] = ja
            if (ja == jb) {
                count[i] = 1
                weight[offset[i]] = 1f
            } else {
                count[i] = 2
                weight[offset[i]] = 1f - t
                weight[offset[i] + 1] = t
            }
        }
        return Taps(start, count, offset, weight)
    }

    /** The box of [plane] fitted into the mask by [scale], centred; rows first as columns, then the other way. */
    private fun resample(plane: FloatArray, w: Int, x0: Int, y0: Int, bw: Int, bh: Int, scale: Float): FloatArray {
        val across = taps(x0, bw, scale, (SIZE - bw * scale) / 2f)
        val down = taps(y0, bh, scale, (SIZE - bh * scale) / 2f)
        val mid = FloatArray(bh * SIZE)
        for (y in 0 until bh) {
            val row = (y0 + y) * w
            for (i in 0 until SIZE) {
                var s = 0f
                val o = across.offset[i]
                val st = across.start[i]
                for (k in 0 until across.count[i]) s += plane[row + st + k] * across.weight[o + k]
                mid[y * SIZE + i] = s
            }
        }
        val out = FloatArray(SIZE * SIZE)
        for (j in 0 until SIZE) {
            val o = down.offset[j]
            val st = down.start[j]
            for (i in 0 until SIZE) {
                var s = 0f
                for (k in 0 until down.count[j]) s += mid[(st - y0 + k) * SIZE + i] * down.weight[o + k]
                out[j * SIZE + i] = s
            }
        }
        return out
    }

    /** Too many pieces, or too much boundary for the area inked, for one colour at this size. */
    private fun isBusy(mask: IntArray): Boolean = edgeRatio(mask) > MAX_EDGE_RATIO || partCount(mask) > MAX_PARTS

    /** The length of the shape's boundary over its inked area, counting a pixel at alpha 128 or more; 0 for no shape. */
    fun edgeRatio(mask: IntArray): Float {
        var area = 0
        var edges = 0
        for (y in 0 until SIZE) for (x in 0 until SIZE) {
            val i = y * SIZE + x
            if (!isOn(mask, i)) continue
            area++
            if (x == 0 || !isOn(mask, i - 1)) edges++
            if (x == SIZE - 1 || !isOn(mask, i + 1)) edges++
            if (y == 0 || !isOn(mask, i - SIZE)) edges++
            if (y == SIZE - 1 || !isOn(mask, i + SIZE)) edges++
        }
        return if (area == 0) 0f else edges.toFloat() / area
    }

    /** The pieces of the shape, pixels that touch along a side counted as one, that are bigger than dust. */
    fun partCount(mask: IntArray): Int {
        val seen = BooleanArray(mask.size)
        val stack = IntArray(mask.size)
        var parts = 0
        for (start in mask.indices) {
            if (!isOn(mask, start) || seen[start]) continue
            var size = 0
            var top = 0
            stack[top++] = start
            seen[start] = true
            while (top > 0) {
                val i = stack[--top]
                size++
                val x = i % SIZE
                val y = i / SIZE
                if (x > 0 && isOn(mask, i - 1) && !seen[i - 1]) { seen[i - 1] = true; stack[top++] = i - 1 }
                if (x < SIZE - 1 && isOn(mask, i + 1) && !seen[i + 1]) { seen[i + 1] = true; stack[top++] = i + 1 }
                if (y > 0 && isOn(mask, i - SIZE) && !seen[i - SIZE]) { seen[i - SIZE] = true; stack[top++] = i - SIZE }
                if (y < SIZE - 1 && isOn(mask, i + SIZE) && !seen[i + SIZE]) { seen[i + SIZE] = true; stack[top++] = i + SIZE }
            }
            if (size >= MIN_PART) parts++
        }
        return parts
    }

    /** Whether two masks ink the same shape: the same alpha at every pixel, whatever their colour. */
    fun sameShape(a: IntArray, b: IntArray): Boolean {
        if (a.size != b.size) return false
        for (i in a.indices) if ((a[i] ushr 24) != (b[i] ushr 24)) return false
        return true
    }

    private fun isOn(mask: IntArray, i: Int): Boolean = (mask[i] ushr 24) >= 128
}
