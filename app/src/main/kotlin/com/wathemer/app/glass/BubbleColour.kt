// A user's colour on one side's bubble glass, as the glass engine needs it: capped, and for a gradient its axis.
package com.wathemer.app.glass

import com.wathemer.app.util.FillGradient

/** [from] and [to] arrive capped; [to] counts only with [gradient], and [screen] spans the list instead of each bubble. */
class BubbleColour(val from: Int, val to: Int, val gradient: Boolean, val screen: Boolean, dir: Int) {

    /** The axis across a unit box, scaled per draw, so a draw makes no array. */
    private val unit: FloatArray = FillGradient.axis(dir, 1f, 1f)

    /** The axis's ends, x0 y0 x1 y1, across a box at [left], [top] of [w] by [h], written into [out]. */
    fun axisInto(out: FloatArray, left: Float, top: Float, w: Float, h: Float): FloatArray {
        out[0] = left + unit[0] * w
        out[1] = top + unit[1] * h
        out[2] = left + unit[2] * w
        out[3] = top + unit[3] * h
        return out
    }
}

/** A bubble's colour by its flag; a plain Int in, so the call per bubble per frame boxes nothing. */
fun interface BubbleColourOf {
    fun of(flag: Int): BubbleColour?
}
