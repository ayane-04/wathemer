// The bytes of a file that keeps the resource ids of the coverage table's names, so a launch need not look every name up again.
package com.wathemer.app.util

import java.nio.ByteBuffer
import java.util.zip.CRC32

object IconIdsFile {

    private const val MAGIC = 0x57544944
    private const val HEADER = 16

    /** Whether at least half of [ids] resolved, the least that makes a file worth keeping or reading. */
    fun enough(ids: IntArray): Boolean = ids.count { it != 0 } * 2 >= ids.size

    /** Magic, the table's signature, the count, a checksum of the ids, then the ids. */
    fun encode(signature: Int, ids: IntArray): ByteArray {
        val buf = ByteBuffer.allocate(HEADER + ids.size * 4)
        buf.putInt(MAGIC).putInt(signature).putInt(ids.size).putInt(checksum(ids))
        for (id in ids) buf.putInt(id)
        return buf.array()
    }

    /** The ids in [bytes], or null when they are not for this table, are damaged, or are not [enough]. */
    fun decode(bytes: ByteArray, signature: Int, count: Int): IntArray? {
        if (bytes.size != HEADER + count * 4) return null
        val buf = ByteBuffer.wrap(bytes)
        if (buf.getInt() != MAGIC || buf.getInt() != signature || buf.getInt() != count) return null
        val sum = buf.getInt()
        val ids = IntArray(count) { buf.getInt() }
        return if (checksum(ids) == sum && enough(ids)) ids else null
    }

    private fun checksum(ids: IntArray): Int {
        val buf = ByteBuffer.allocate(ids.size * 4)
        for (id in ids) buf.putInt(id)
        val crc = CRC32()
        crc.update(buf.array())
        return crc.value.toInt()
    }
}
