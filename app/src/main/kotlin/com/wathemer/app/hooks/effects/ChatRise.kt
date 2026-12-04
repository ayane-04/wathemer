// Tells a chat that rose to the top of the Chats list from a scroll or a filter, by comparing two looks at the visible rows.
package com.wathemer.app.hooks.effects

internal object ChatRise {

    /** The slot that took a chat from lower down, or a new one, with the rows between moved down one; -1 for anything else. */
    fun slot(prevKeys: Array<String?>, prevTops: IntArray, prevN: Int, curKeys: Array<String?>, curTops: IntArray, n: Int): Int {
        if (prevN <= 0 || n <= 0) return -1
        var j = 0
        val same = minOf(n, prevN)
        while (j < same && curKeys[j] == prevKeys[j]) j++
        if (j >= same || curTops[j] != prevTops[j]) return -1
        var from = -1
        for (k in j + 1 until prevN) {
            if (prevKeys[k] == curKeys[j]) {
                from = k
                break
            }
        }
        val last = if (from >= 0) minOf(from, n - 1) else minOf(n - 1, prevN)
        for (i in j + 1..last) {
            if (curKeys[i] != prevKeys[i - 1] || curTops[i] != prevTops[i]) return -1
        }
        return j
    }
}
