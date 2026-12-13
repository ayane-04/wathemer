// The bytes of the file that keeps a set's map for one WhatsApp build, so only the first start after a choice or an update asks WhatsApp's lookup.
package com.wathemer.app.util

import java.nio.BufferUnderflowException
import java.nio.ByteBuffer
import java.util.zip.CRC32

object EmojiMapFile {

    private const val MAGIC = 0x57544D41

    /** Moves when what a map holds changes, not only its layout, since a phone reads its kept map until WhatsApp or the set changes. */
    const val FORMAT = 1
    private const val MOST_ID_BYTES = 40

    /** What a map holds numbers for: the set, its copy in WhatsApp's folder and the WhatsApp build; a file made for anything else is not read. */
    data class Key(
        val stamp: Int,
        val setId: String,
        val version: Int,
        val versionCode: Long,
        val apkSize: Long,
        val apkTime: Long,
        val copyLength: Long,
    )

    /** A set's map: where each entry's two pictures lie in the copy, and the picture numbers and composed keys that lead to each entry. */
    class Map(
        val smallOffsets: IntArray,
        val smallLengths: IntArray,
        val largeOffsets: IntArray,
        val largeLengths: IntArray,
        val singlePictures: IntArray,
        val singleEntries: IntArray,
        val singleIds: LongArray,
        val swapPictures: IntArray,
        val swapEntries: IntArray,
        val composedKeys: LongArray,
        val composedEntries: IntArray,
        val unknown: Int,
        val byFallback: Int,
        val pieces: Int,
    ) {
        val entries: Int get() = smallOffsets.size

        fun table(): EmojiMap.Table = EmojiMap.Table(singlePictures + swapPictures, singleEntries + swapEntries, composedKeys, composedEntries)

        fun withSwaps(pictures: IntArray, entries: IntArray): Map = Map(
            smallOffsets, smallLengths, largeOffsets, largeLengths, singlePictures, singleEntries, singleIds,
            pictures, entries, composedKeys, composedEntries, unknown, byFallback, pieces,
        )

        fun sameSwaps(pictures: IntArray, entries: IntArray): Boolean = swapPictures.contentEquals(pictures) && swapEntries.contentEquals(entries)
    }

    /** A built map with where each name it keeps lies at both sizes; null when one has no picture of a size or lies past what an int holds. */
    fun of(built: EmojiMap.Built, spanOf: (name: Int, size: Int) -> EmojiSetFile.Span?): Map? {
        val order = LinkedHashMap<Int, Int>()
        for (n in built.singleNames) order.getOrPut(n) { order.size }
        for (n in built.composedNames) order.getOrPut(n) { order.size }
        val names = order.keys.toIntArray()
        val so = IntArray(names.size)
        val sl = IntArray(names.size)
        val lo = IntArray(names.size)
        val ll = IntArray(names.size)
        for ((i, n) in names.withIndex()) {
            val small = spanOf(n, EmojiSetFile.SMALL) ?: return null
            val large = spanOf(n, EmojiSetFile.LARGE) ?: return null
            if (small.offset !in 0..Int.MAX_VALUE || large.offset !in 0..Int.MAX_VALUE) return null
            so[i] = small.offset.toInt()
            sl[i] = small.length
            lo[i] = large.offset.toInt()
            ll[i] = large.length
        }
        return Map(
            so, sl, lo, ll,
            built.singlePictures, IntArray(built.singleNames.size) { order.getValue(built.singleNames[it]) }, built.singleIds,
            IntArray(0), IntArray(0),
            built.composedKeys, IntArray(built.composedNames.size) { order.getValue(built.composedNames[it]) },
            built.unknown, built.byFallback, built.pieces,
        )
    }

    fun encode(key: Key, map: Map): ByteArray {
        val id = key.setId.toByteArray(Charsets.US_ASCII)
        require(EmojiSets.ID.matches(key.setId) && id.size <= MOST_ID_BYTES) { "not a set id" }
        val size = 4 * 4 + 1 + id.size + 8 * 4 + 4 * 7 + map.entries * 16 + map.singlePictures.size * 16 +
            map.swapPictures.size * 8 + map.composedKeys.size * 12 + 4
        val buf = ByteBuffer.allocate(size)
        buf.putInt(MAGIC).putInt(FORMAT).putInt(key.stamp).putInt(key.version)
        buf.put(id.size.toByte()).put(id)
        buf.putLong(key.versionCode).putLong(key.apkSize).putLong(key.apkTime).putLong(key.copyLength)
        buf.putInt(map.entries).putInt(map.singlePictures.size).putInt(map.swapPictures.size).putInt(map.composedKeys.size)
        buf.putInt(map.unknown).putInt(map.byFallback).putInt(map.pieces)
        for (i in 0 until map.entries) {
            buf.putInt(map.smallOffsets[i]).putInt(map.smallLengths[i]).putInt(map.largeOffsets[i]).putInt(map.largeLengths[i])
        }
        for (i in map.singlePictures.indices) buf.putInt(map.singlePictures[i]).putInt(map.singleEntries[i]).putLong(map.singleIds[i])
        for (i in map.swapPictures.indices) buf.putInt(map.swapPictures[i]).putInt(map.swapEntries[i])
        for (i in map.composedKeys.indices) buf.putLong(map.composedKeys[i]).putInt(map.composedEntries[i])
        buf.putInt(crcOf(buf.array(), size - 4))
        return buf.array()
    }

    /** The map in [bytes], or null unless it was written for [key] and every number in it holds. */
    fun decode(bytes: ByteArray, key: Key): Map? = try {
        read(bytes, key)
    } catch (e: BufferUnderflowException) {
        null
    }

    private fun read(bytes: ByteArray, key: Key): Map? {
        if (bytes.size < 4 || crcOf(bytes, bytes.size - 4) != ByteBuffer.wrap(bytes, bytes.size - 4, 4).int) return null
        val buf = ByteBuffer.wrap(bytes, 0, bytes.size - 4)
        if (buf.int != MAGIC || buf.int != FORMAT || buf.int != key.stamp || buf.int != key.version) return null
        val id = ByteArray(buf.get().toInt() and 0xff).also { buf.get(it) }
        if (String(id, Charsets.US_ASCII) != key.setId) return null
        if (buf.long != key.versionCode || buf.long != key.apkSize || buf.long != key.apkTime || buf.long != key.copyLength) return null
        val entries = buf.int
        val singles = buf.int
        val swaps = buf.int
        val composed = buf.int
        val unknown = buf.int
        val byFallback = buf.int
        val pieces = buf.int
        if (entries !in 0..EmojiSetFile.MAX_COUNT || singles < 0 || swaps < 0 || composed < 0 || singles + composed == 0) return null
        if (unknown < 0 || byFallback < 0 || pieces < 0) return null
        if (buf.remaining().toLong() != entries * 16L + singles * 16L + swaps * 8L + composed * 12L) return null
        val so = IntArray(entries)
        val sl = IntArray(entries)
        val lo = IntArray(entries)
        val ll = IntArray(entries)
        for (i in 0 until entries) {
            so[i] = buf.int
            sl[i] = buf.int
            lo[i] = buf.int
            ll[i] = buf.int
            if (!within(so[i], sl[i], EmojiSetFile.MAX_SMALL_BYTES, key.copyLength) || !within(lo[i], ll[i], EmojiSetFile.MAX_LARGE_BYTES, key.copyLength)) return null
        }
        val sp = IntArray(singles)
        val se = IntArray(singles)
        val si = LongArray(singles)
        for (i in 0 until singles) {
            sp[i] = buf.int
            se[i] = buf.int
            si[i] = buf.long
            if (!picture(sp[i]) || se[i] !in 0 until entries || si[i] <= 0L || (i > 0 && sp[i] <= sp[i - 1])) return null
        }
        val wp = IntArray(swaps)
        val we = IntArray(swaps)
        for (i in 0 until swaps) {
            wp[i] = buf.int
            we[i] = buf.int
            if (!picture(wp[i]) || we[i] !in 0 until entries || (i > 0 && wp[i] <= wp[i - 1]) || sp.binarySearch(wp[i]) >= 0) return null
        }
        val ck = LongArray(composed)
        val ce = IntArray(composed)
        for (i in 0 until composed) {
            ck[i] = buf.long
            ce[i] = buf.int
            if (!EmojiMap.isKey(ck[i]) || ce[i] !in 0 until entries || (i > 0 && ck[i] <= ck[i - 1])) return null
        }
        return Map(so, sl, lo, ll, sp, se, si, wp, we, ck, ce, unknown, byFallback, pieces)
    }

    private fun picture(p: Int): Boolean = p in 1..EmojiMap.LAST_PICTURE

    private fun within(offset: Int, length: Int, cap: Int, file: Long): Boolean =
        offset >= 0 && length in 1..cap && offset.toLong() + length <= file

    private fun crcOf(bytes: ByteArray, length: Int): Int = CRC32().apply { update(bytes, 0, length) }.value.toInt()
}
