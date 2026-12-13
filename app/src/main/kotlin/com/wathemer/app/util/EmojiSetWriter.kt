// Writes a .wtemoji as EmojiSetFile reads it: stored entries end to end, then the directory and the end record, and nothing else.
package com.wathemer.app.util

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32

class EmojiSetWriter(private val out: OutputStream) : Closeable {

    private val directory = ByteArrayOutputStream()
    private val names = HashSet<String>()
    private var finished = false

    /** The bytes written so far. */
    var size = 0L
        private set

    /** The entries added so far. */
    val count: Int get() = names.size

    /** Appends [bytes] as the stored entry [name], which must be printable ASCII with no space, given once. */
    fun add(name: String, bytes: ByteArray) {
        check(!finished) { "the set is finished" }
        require(name.length in 1..EmojiSetFile.MAX_PATH_CHARS && name.all { it in '!'..'~' }) { "a name the reader refuses" }
        require(name !in names) { "a name given twice" }
        check(names.size < EmojiSetFile.MAX_ENTRIES) { "more entries than a set holds" }
        val header = size
        val length = LOCAL_FIXED + name.length + bytes.size.toLong()
        check(header + length < ZIP64) { "past what a plain zip can say" }
        val crc = CRC32().apply { update(bytes) }.value.toInt()
        val ascii = name.toByteArray(Charsets.US_ASCII)
        val local = ByteBuffer.allocate(LOCAL_FIXED).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(LOCAL_SIGNATURE).putShort(VERSION).putShort(0).putShort(STORED).putShort(0).putShort(DATE)
            .putInt(crc).putInt(bytes.size).putInt(bytes.size).putShort(ascii.size.toShort()).putShort(0)
        out.write(local.array())
        out.write(ascii)
        out.write(bytes)
        val central = ByteBuffer.allocate(CENTRAL_FIXED).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(CENTRAL_SIGNATURE).putShort(VERSION).putShort(VERSION).putShort(0).putShort(STORED).putShort(0).putShort(DATE)
            .putInt(crc).putInt(bytes.size).putInt(bytes.size).putShort(ascii.size.toShort())
            .putShort(0).putShort(0).putShort(0).putShort(0).putInt(0).putInt(header.toInt())
        directory.write(central.array())
        directory.write(ascii)
        names += name
        size += length
    }

    /** Writes the directory and the end record; nothing can be added after. */
    fun finish() {
        check(!finished) { "the set is finished" }
        finished = true
        val start = size
        check(start + directory.size() + END_FIXED < ZIP64) { "past what a plain zip can say" }
        directory.writeTo(out)
        val end = ByteBuffer.allocate(END_FIXED).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(END_SIGNATURE).putShort(0).putShort(0).putShort(names.size.toShort()).putShort(names.size.toShort())
            .putInt(directory.size()).putInt(start.toInt()).putShort(0)
        out.write(end.array())
        out.flush()
        size = start + directory.size() + END_FIXED
    }

    override fun close() = out.close()

    private companion object {
        const val LOCAL_SIGNATURE = 0x04034b50
        const val CENTRAL_SIGNATURE = 0x02014b50
        const val END_SIGNATURE = 0x06054b50
        const val LOCAL_FIXED = 30
        const val CENTRAL_FIXED = 46
        const val END_FIXED = 22

        /** Version 1.0, which a stored entry needs, made and read on any system. */
        const val VERSION: Short = 10
        const val STORED: Short = 0

        /** The first day a zip can say, so the same pictures always make the same bytes. */
        const val DATE: Short = 0x21

        /** A field of all ones marks zip64, which the reader refuses. */
        const val ZIP64 = 0xffffffffL
    }
}
