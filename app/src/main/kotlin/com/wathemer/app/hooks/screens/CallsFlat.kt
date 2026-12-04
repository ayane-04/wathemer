// Rounded rects the Calls list's backdrop fills flat, for panels that sit on the card: a tint and a rim, no second glass.
package com.wathemer.app.hooks.screens

/** One kind of flat panel, redrawn only when what was gathered differs from what was shown. */
internal class FlatLayer(val radiusPx: Float, val strokePx: Float) {

    var count = 0
        private set

    val rects = FloatArray(MAX * 4)

    val fills = IntArray(MAX)

    val edges = IntArray(MAX)

    private val nextRects = FloatArray(MAX * 4)

    private val nextFills = IntArray(MAX)

    private val nextEdges = IntArray(MAX)

    private var nextCount = 0

    fun begin() {
        nextCount = 0
    }

    /** One rect in the list's own px with its fill and rim colours; an empty rect and any past the table are dropped. */
    fun add(l: Float, t: Float, r: Float, b: Float, fill: Int, edge: Int) {
        if (nextCount == MAX || r <= l || b <= t) return
        val k = nextCount * 4
        nextRects[k] = l
        nextRects[k + 1] = t
        nextRects[k + 2] = r
        nextRects[k + 3] = b
        nextFills[nextCount] = fill
        nextEdges[nextCount] = edge
        nextCount++
    }

    /** Makes the gathered rects the shown ones; true when they differ from the ones shown before. */
    fun commit(): Boolean {
        if (nextCount == count) {
            var same = true
            for (i in 0 until count) {
                if (fills[i] != nextFills[i] || edges[i] != nextEdges[i]) {
                    same = false
                    break
                }
            }
            if (same) {
                for (i in 0 until count * 4) {
                    if (rects[i] != nextRects[i]) {
                        same = false
                        break
                    }
                }
            }
            if (same) return false
        }
        System.arraycopy(nextRects, 0, rects, 0, nextCount * 4)
        System.arraycopy(nextFills, 0, fills, 0, nextCount)
        System.arraycopy(nextEdges, 0, edges, 0, nextCount)
        count = nextCount
        return true
    }

    companion object {
        const val MAX = 32
    }
}
