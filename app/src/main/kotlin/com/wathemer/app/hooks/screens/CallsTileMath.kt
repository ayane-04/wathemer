// The tile rules on plain ints, so they run on a desktop JVM: which children share a card, where each card ends, what gap sits between.
package com.wathemer.app.hooks.screens

internal object TileMath {

    // What a list child is to the tiles: a header or the strip starts one, a bare child keeps none, the rest join the open one.
    const val K_ROW = 0

    const val K_HEADER = 1

    const val K_SHELF = 2

    const val K_BARE = 3

    const val K_VIEWALL = 4

    /** The tile begins with a header or the strip, so its top edge is real. */
    const val F_START = 1

    /** A boundary follows the tile, so its bottom edge is real. */
    const val F_CLOSED = 2

    const val F_SHELF = 4

    const val F_HEADER_ONLY = 8

    /** Children ordered by top, by insertion over indices: no allocation, and a list has few children. */
    fun sort(n: Int, tops: IntArray, order: IntArray) {
        for (i in 0 until n) order[i] = i
        for (i in 1 until n) {
            val v = order[i]
            val top = tops[v]
            var j = i - 1
            while (j >= 0 && tops[order[j]] > top) {
                order[j + 1] = order[j]
                j--
            }
            order[j + 1] = v
        }
    }

    /** Fills the tile arrays from the [n] children in [order] and returns the count; Calls tiles run to the next boundary, Communities to View all. */
    fun build(
        n: Int,
        calls: Boolean,
        order: IntArray,
        kinds: IntArray,
        tops: IntArray,
        bottoms: IntArray,
        tileTop: IntArray,
        tileBottom: IntArray,
        tileFlags: IntArray,
        gap: Int,
        shelfUp: Int,
    ): Int {
        val max = tileTop.size
        var t = 0
        var cur = -1
        for (s in 0 until n) {
            if (t == max) break
            val j = order[s]
            when (kinds[j]) {
                K_SHELF -> {
                    if (cur >= 0) tileFlags[cur] = tileFlags[cur] or F_CLOSED
                    tileTop[t] = tops[j] - shelfUp
                    tileBottom[t] = bottoms[j]
                    tileFlags[t] = F_START or F_CLOSED or F_SHELF
                    t++
                    cur = -1
                }
                K_HEADER -> {
                    if (cur >= 0) tileFlags[cur] = tileFlags[cur] or F_CLOSED
                    tileTop[t] = tops[j]
                    tileBottom[t] = bottoms[j]
                    tileFlags[t] = if (calls) F_START else F_START or F_HEADER_ONLY
                    cur = t
                    t++
                }
                K_BARE -> {
                    if (cur >= 0) tileFlags[cur] = tileFlags[cur] or F_CLOSED
                    cur = -1
                }
                K_VIEWALL -> {
                    if (cur >= 0) {
                        tileBottom[cur] = bottoms[j]
                        tileFlags[cur] = (tileFlags[cur] and F_HEADER_ONLY.inv()) or F_CLOSED
                    } else {
                        tileTop[t] = tops[j]
                        tileBottom[t] = bottoms[j]
                        tileFlags[t] = F_CLOSED
                        t++
                    }
                    cur = -1
                }
                else -> {
                    if (cur >= 0) {
                        tileBottom[cur] = bottoms[j]
                        tileFlags[cur] = tileFlags[cur] and F_HEADER_ONLY.inv()
                    } else {
                        tileTop[t] = tops[j]
                        tileBottom[t] = bottoms[j]
                        tileFlags[t] = 0
                        cur = t
                        t++
                    }
                }
            }
        }
        // A header with nothing under it and a boundary after it is the New community row or a collapsed community: bare.
        var w = 0
        for (i in 0 until t) {
            val f = tileFlags[i]
            if ((f and F_HEADER_ONLY) != 0 && (f and F_CLOSED) != 0) continue
            tileTop[w] = tileTop[i]
            tileBottom[w] = tileBottom[i]
            tileFlags[w] = f
            w++
        }
        t = w
        // Tiles that touch share the gap between them; the strip's margin is its own padding, so it gives a quarter and the rest give half.
        for (i in 1 until t) {
            val need = gap - (tileTop[i] - tileBottom[i - 1])
            if (need <= 0) continue
            val give = if ((tileFlags[i - 1] and F_SHELF) != 0) need / 4 else need / 2
            tileBottom[i - 1] -= give
            tileTop[i] += need - give
        }
        return t
    }
}
