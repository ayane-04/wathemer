// A fixed map from resource id to a small number, built once and only read after.
package com.wathemer.app.util

class IdTable private constructor(
    private val keys: IntArray,
    private val values: IntArray,
    private val shift: Int,
    val size: Int,
) {

    /** The value stored for [id], or [MISSING]; reads allocate nothing and are safe from any thread. */
    fun get(id: Int): Int {
        if (id == EMPTY) return MISSING
        val mask = keys.size - 1
        var i = (id * GOLDEN) ushr shift
        while (true) {
            val k = keys[i]
            if (k == id) return values[i]
            if (k == EMPTY) return MISSING
            i = (i + 1) and mask
        }
    }

    companion object {
        const val MISSING = -1
        private const val EMPTY = 0
        private const val GOLDEN = -1640531527

        /** Ids and values side by side; id 0 is skipped, a repeated id keeps its first value, and a value must not be negative. */
        fun build(ids: IntArray, values: IntArray): IdTable {
            require(ids.size == values.size) { "ids and values differ in length" }
            var bits = 4
            while ((1 shl bits) < ids.size * 2) bits++
            val keys = IntArray(1 shl bits)
            val vals = IntArray(1 shl bits)
            val shift = 32 - bits
            val mask = keys.size - 1
            var used = 0
            for (n in ids.indices) {
                val id = ids[n]
                val v = values[n]
                require(v >= 0) { "values must not be negative" }
                if (id == EMPTY) continue
                var i = (id * GOLDEN) ushr shift
                while (true) {
                    val k = keys[i]
                    if (k == id) break
                    if (k == EMPTY) {
                        keys[i] = id
                        vals[i] = v
                        used++
                        break
                    }
                    i = (i + 1) and mask
                }
            }
            return IdTable(keys, vals, shift, used)
        }
    }
}
