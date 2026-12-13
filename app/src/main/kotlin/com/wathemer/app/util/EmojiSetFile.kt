// The .wtemoji file: a zip of stored entries holding emoji.json and a picture of each emoji at two sizes; sets come from outside, so everything is capped, checked and whitelisted.
package com.wathemer.app.util

import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.util.zip.CRC32
import org.json.JSONArray
import org.json.JSONObject

object EmojiSetFile {

    const val EXTENSION = ".wtemoji"

    /** The highest format this reader takes; a newer file is refused rather than half read. */
    const val FORMAT = 1

    const val ENTRY_JSON = "emoji.json"
    const val ENTRY_LICENCE = "LICENSE.txt"
    const val ENTRY_NOTICE = "NOTICE.txt"
    const val ENTRY_PREVIEW = "preview.webp"

    /** WhatsApp's own picture size. */
    const val SMALL = 64

    /** The size big emoji, reactions and the editor draw. */
    const val LARGE = 160

    /** Room for both sizes of every emoji and the four named files. */
    const val MAX_ENTRIES = 10000
    const val MAX_COUNT = 4998
    const val MAX_JSON_BYTES = 256 * 1024
    const val MAX_TEXT_BYTES = 256 * 1024
    const val MAX_PREVIEW_BYTES = 256 * 1024
    const val MAX_SMALL_BYTES = 64 * 1024
    const val MAX_LARGE_BYTES = 256 * 1024

    /** Under the catalogue's own limit for one file. */
    const val MAX_FILE_BYTES = 64L * 1024 * 1024

    private const val PICTURE_SUFFIX = ".webp"
    internal const val MAX_PATH_CHARS = 120
    private const val MAX_NAME_CHARS = 40
    private const val MAX_LICENCE_CHARS = 60
    private const val MAX_VERSION_CHARS = 12
    private const val MAX_UPSTREAM_CHARS = 120
    private const val MAX_TAG_CHARS = 60
    private const val MAX_PREVIEW_SIDE = 2048
    private const val LOCAL_SIGNATURE = 0x04034b50
    private const val CENTRAL_SIGNATURE = 0x02014b50
    private const val END_SIGNATURE = 0x06054b50
    private const val LOCAL_FIXED = 30
    private const val CENTRAL_FIXED = 46
    private const val END_FIXED = 22
    private const val STORED = 0

    /** Encrypted, data descriptor, strong encryption and masked headers. */
    private const val REFUSED_FLAGS = 0x2049

    private const val DAMAGED = "That isn't an emoji set, or the file is damaged."

    /** Only for a failure no check expected, so a test can tell it from a refusal. */
    private const val UNREADABLE = "That file could not be read."

    /** One code point as a name spells it: lowercase hex, no leading zero, past the control range. */
    private val POINT = Regex("[1-9a-f][0-9a-f]{1,5}")

    /** What emoji.json says; [count] is the emoji each size holds, not the entries. */
    data class Manifest(
        val id: String,
        val name: String,
        val author: String,
        val licence: String,
        val emojiVersion: String,
        val upstream: String,
        val upstreamTag: String,
        val count: Int,
    )

    sealed interface Parse {
        data class Ok(val manifest: Manifest) : Parse
        data class Refused(val reason: String) : Parse
    }

    /** What a picture's entry name says: its size and its emoji. */
    class PictureName(val size: Int, val sequence: String)

    /** Where an entry's bytes lie in the file. */
    data class Span(val offset: Long, val length: Int)

    data class PictureSize(val width: Int, val height: Int)

    sealed interface Open {
        class Ok(val archive: Archive) : Open
        data class Refused(val reason: String) : Open
    }

    sealed interface Checked {
        class Ok(val manifest: Manifest) : Checked
        data class Refused(val reason: String) : Checked
    }

    // ── Names ──

    /** Private use is where WhatsApp keeps its own legacy emoji, so a set may not name it. */
    private fun isPrivateUse(cp: Int): Boolean = cp in 0xE000..0xF8FF || cp in 0xF0000..0xFFFFD || cp in 0x100000..0x10FFFD

    /** The code points a sequence name spells, or null unless it is the one canonical spelling of them. */
    fun pointsOf(sequence: String): IntArray? {
        if (sequence.isEmpty() || sequence.length > MAX_PATH_CHARS) return null
        val parts = sequence.split('-')
        val out = IntArray(parts.size)
        for ((i, part) in parts.withIndex()) {
            if (!POINT.matches(part)) return null
            val cp = part.toInt(16)
            if (cp < 0x20 || cp > 0x10FFFF || cp in 0xD800..0xDFFF || isPrivateUse(cp)) return null
            out[i] = cp
        }
        return out
    }

    fun sequenceOf(points: IntArray): String = points.joinToString("-") { Integer.toHexString(it) }

    fun pictureName(size: Int, sequence: String): String = "$size/$sequence$PICTURE_SUFFIX"

    /** The size and sequence a picture's entry name says, or null for any other name. */
    fun pictureOf(name: String): PictureName? {
        if (name.length > MAX_PATH_CHARS || !name.endsWith(PICTURE_SUFFIX)) return null
        val slash = name.indexOf('/')
        if (slash <= 0) return null
        val size = when (name.substring(0, slash)) {
            SMALL.toString() -> SMALL
            LARGE.toString() -> LARGE
            else -> return null
        }
        val sequence = name.substring(slash + 1, name.length - PICTURE_SUFFIX.length)
        return if (pointsOf(sequence) != null) PictureName(size, sequence) else null
    }

    // ── emoji.json ──

    private fun oneLine(raw: String?, max: Int): String = raw.orEmpty()
        .map { if (it.isISOControl()) ' ' else it }
        .joinToString("")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(max)

    /** Whole numbers only: org.json hands back 1.5 and 1 alike as numbers. */
    private fun intOf(value: Any?): Int? {
        val d = (value as? Number)?.toDouble() ?: return null
        return if (d == Math.rint(d) && d >= Int.MIN_VALUE && d <= Int.MAX_VALUE) d.toInt() else null
    }

    /** emoji.json to a manifest; a key it does not know is ignored, anything it needs and does not have refuses the set. */
    fun parse(text: String): Parse {
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return Parse.Refused("Not an emoji set: emoji.json is damaged.")
        val format = intOf(root.opt("format")) ?: 0
        if (format <= 0) return Parse.Refused("Not an emoji set: emoji.json names no format.")
        if (format > FORMAT) return Parse.Refused("Made with a newer WaThemer. Update the app first.")
        val id = (root.opt("id") as? String)?.trim().orEmpty()
        if (!EmojiSets.ID.matches(id)) return Parse.Refused("The set needs an id of lowercase letters, digits and dashes.")
        val author = oneLine(root.opt("author") as? String, MAX_NAME_CHARS)
        if (author.isEmpty()) return Parse.Refused("The set names no author.")
        val licence = oneLine(root.opt("licence") as? String, MAX_LICENCE_CHARS)
        if (licence.isEmpty()) return Parse.Refused("The set names no licence.")
        val sizes = root.opt("sizes") as? JSONArray
        val listed = (0 until (sizes?.length() ?: 0)).map { intOf(sizes?.opt(it)) }
        if (listed.size != 2 || listed.toSet() != setOf(SMALL, LARGE)) {
            return Parse.Refused("The set must hold pictures at $SMALL and $LARGE pixels.")
        }
        val count = intOf(root.opt("count"))?.takeIf { it in 1..MAX_COUNT }
            ?: return Parse.Refused("The set does not say how many emoji it holds, or says too many.")
        return Parse.Ok(
            Manifest(
                id = id,
                name = oneLine(root.opt("name") as? String, MAX_NAME_CHARS).ifBlank { id },
                author = author,
                licence = licence,
                emojiVersion = oneLine(root.opt("emojiVersion") as? String, MAX_VERSION_CHARS),
                upstream = oneLine(root.opt("upstream") as? String, MAX_UPSTREAM_CHARS),
                upstreamTag = oneLine(root.opt("upstreamTag") as? String, MAX_TAG_CHARS),
                count = count,
            ),
        )
    }

    // ── Pictures ──

    private fun byteAt(b: ByteArray, at: Int): Int = b[at].toInt() and 0xff

    private fun le16(b: ByteArray, at: Int): Int = byteAt(b, at) or (byteAt(b, at + 1) shl 8)

    private fun le24(b: ByteArray, at: Int): Int = le16(b, at) or (byteAt(b, at + 2) shl 16)

    private fun le32(b: ByteArray, at: Int): Long = le16(b, at).toLong() or (le16(b, at + 2).toLong() shl 16)

    private fun tagAt(b: ByteArray, at: Int, tag: String): Boolean = tag.indices.all { b[at + it].toInt() == tag[it].code }

    /** A still WebP's size from its header alone; null for anything else, an animation or a file cut short included. */
    fun webpSize(bytes: ByteArray): PictureSize? {
        if (bytes.size < 30 || !tagAt(bytes, 0, "RIFF") || !tagAt(bytes, 8, "WEBP")) return null
        if (le32(bytes, 4) + 8 != bytes.size.toLong()) return null
        val payload = le32(bytes, 16)
        if (payload > bytes.size - 20) return null
        return when (String(bytes, 12, 4, Charsets.ISO_8859_1)) {
            "VP8 " -> {
                if (payload < 10 || (byteAt(bytes, 20) and 1) != 0) return null
                if (byteAt(bytes, 23) != 0x9d || byteAt(bytes, 24) != 0x01 || byteAt(bytes, 25) != 0x2a) return null
                PictureSize(le16(bytes, 26) and 0x3fff, le16(bytes, 28) and 0x3fff)
            }
            "VP8L" -> {
                if (payload < 5 || byteAt(bytes, 20) != 0x2f) return null
                val bits = le32(bytes, 21)
                if ((bits ushr 29) != 0L) return null
                PictureSize((bits and 0x3fff).toInt() + 1, ((bits ushr 14) and 0x3fff).toInt() + 1)
            }
            "VP8X" -> {
                // Bit 1 of the flags is the animation flag.
                if (payload < 10 || (byteAt(bytes, 20) and 0x02) != 0) return null
                PictureSize(le24(bytes, 24) + 1, le24(bytes, 27) + 1)
            }
            else -> null
        }
    }

    // ── The file ──

    /** An entry as the central directory states it; [header] is where its local header starts and [data] where its bytes do. */
    internal class Entry(val name: String, val header: Long, val size: Int, val crc: Int) {
        val data: Long get() = header + LOCAL_FIXED + name.length
        val span: Span get() = Span(data, size)
    }

    private class Refusal(val reason: String) : RuntimeException(reason, null, false, false)

    private fun fail(reason: String): Nothing = throw Refusal(reason)

    private fun ByteBuffer.u16(at: Int): Int = getShort(at).toInt() and 0xffff

    private fun ByteBuffer.u32(at: Int): Long = getInt(at).toLong() and 0xffffffffL

    /** Reads on one open file, one at a time and never through a channel, which an interrupted thread would close for every thread. */
    class Reader(file: File) : Closeable {
        private val raf = RandomAccessFile(file, "r")
        private val turn = Any()
        val length: Long = try {
            raf.length()
        } catch (e: IOException) {
            raf.close()
            throw e
        }

        /** A new array of the bytes at [offset], or null when the file is shorter than that, closed or unreadable. */
        fun read(offset: Long, size: Int): ByteArray? {
            if (offset < 0 || size < 0 || offset + size > length) return null
            val bytes = ByteArray(size)
            return try {
                synchronized(turn) {
                    raf.seek(offset)
                    raf.readFully(bytes)
                }
                bytes
            } catch (e: IOException) {
                null
            }
        }

        override fun close() {
            runCatching { raf.close() }
        }
    }

    /** An opened set: the manifest and where every picture lies, and no picture held in memory. */
    class Archive internal constructor(
        private val reader: Reader,
        val manifest: Manifest,
        private val entries: Map<String, Entry>,
        /** One per name, sorted, the same at both sizes; two names can spell one emoji, which the map builder settles. */
        val sequences: List<String>,
    ) : Closeable {

        fun span(size: Int, sequence: String): Span? = entries[pictureName(size, sequence)]?.span

        /** A picture's bytes in a new array for each call; null when there is none or the file cannot be read. */
        fun read(size: Int, sequence: String): ByteArray? {
            val entry = entries[pictureName(size, sequence)] ?: return null
            return reader.read(entry.data, entry.size)
        }

        fun preview(): ByteArray? = entries[ENTRY_PREVIEW]?.let { reader.read(it.data, it.size) }

        /** The licence or the notice; null for any other name, or when the bytes are not text. */
        fun text(name: String): String? {
            if (name != ENTRY_LICENCE && name != ENTRY_NOTICE) return null
            val entry = entries[name] ?: return null
            return decode(reader.read(entry.data, entry.size) ?: return null)
        }

        /** Reads every entry whole: its local header, its checksum and what its header says it is. */
        internal fun verify(): Checked {
            for (entry in entries.values.sortedBy { it.header }) {
                val prefix = LOCAL_FIXED + entry.name.length
                val whole = reader.read(entry.header, prefix + entry.size)
                    ?: return Checked.Refused("Not an emoji set: ${entry.name} cannot be read.")
                val head = ByteBuffer.wrap(whole).order(ByteOrder.LITTLE_ENDIAN)
                val local = head.getInt(0) == LOCAL_SIGNATURE &&
                    (head.u16(6) and REFUSED_FLAGS) == 0 &&
                    head.u16(8) == STORED &&
                    head.getInt(14) == entry.crc &&
                    head.u32(18) == entry.size.toLong() &&
                    head.u32(22) == entry.size.toLong() &&
                    head.u16(26) == entry.name.length &&
                    head.u16(28) == 0 &&
                    String(whole, LOCAL_FIXED, entry.name.length, Charsets.ISO_8859_1) == entry.name
                if (!local) return Checked.Refused("Not an emoji set: the header of ${entry.name} is wrong.")
                val sum = CRC32().apply { update(whole, prefix, entry.size) }
                if (sum.value.toInt() != entry.crc) return Checked.Refused("Not an emoji set: ${entry.name} is damaged.")
                val bytes = whole.copyOfRange(prefix, whole.size)
                val problem = when (entry.name) {
                    ENTRY_JSON -> null
                    ENTRY_LICENCE, ENTRY_NOTICE -> "is not text".takeIf { decode(bytes)?.isBlank() != false }
                    ENTRY_PREVIEW -> {
                        val size = webpSize(bytes)
                        "is not a picture".takeIf { size == null || size.width !in 1..MAX_PREVIEW_SIDE || size.height !in 1..MAX_PREVIEW_SIDE }
                    }
                    else -> {
                        val picture = pictureOf(entry.name)
                        "is not a picture of its size".takeIf { picture == null || webpSize(bytes) != PictureSize(picture.size, picture.size) }
                    }
                }
                if (problem != null) return Checked.Refused("Not an emoji set: ${entry.name} $problem.")
            }
            return Checked.Ok(manifest)
        }

        override fun close() = reader.close()
    }

    /** Strict UTF-8 without a NUL, since a licence is shown as text; null for anything else. */
    internal fun decode(bytes: ByteArray): String? = try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
            .takeIf { '\u0000' !in it }
    } catch (e: CharacterCodingException) {
        null
    }

    /** The central directory as entries laid end to end from the first byte to the directory, so none overlaps another and none hides a gap. */
    private fun directory(reader: Reader): List<Entry> {
        val length = reader.length
        if (length < END_FIXED) fail(DAMAGED)
        val end = ByteBuffer.wrap(reader.read(length - END_FIXED, END_FIXED) ?: fail(DAMAGED)).order(ByteOrder.LITTLE_ENDIAN)
        // The record has no comment, so it sits exactly at the end; a comment would push it back and this test refuses it.
        if (end.getInt(0) != END_SIGNATURE || end.u16(4) != 0 || end.u16(6) != 0 || end.u16(8) != end.u16(10) || end.u16(20) != 0) fail(DAMAGED)
        val count = end.u16(10)
        val size = end.u32(12)
        val start = end.u32(16)
        if (count == 0xffff || size == 0xffffffffL || start == 0xffffffffL || count < 1) fail(DAMAGED)
        if (count > MAX_ENTRIES) fail("That file is too big to be an emoji set.")
        if (start + size + END_FIXED != length) fail(DAMAGED)
        if (size < count.toLong() * CENTRAL_FIXED || size > count.toLong() * (CENTRAL_FIXED + MAX_PATH_CHARS)) fail(DAMAGED)
        val cd = ByteBuffer.wrap(reader.read(start, size.toInt()) ?: fail(DAMAGED)).order(ByteOrder.LITTLE_ENDIAN)
        val seen = HashSet<String>(count * 2)
        val out = ArrayList<Entry>(count)
        var at = 0
        repeat(count) {
            if (at + CENTRAL_FIXED > cd.limit() || cd.getInt(at) != CENTRAL_SIGNATURE) fail(DAMAGED)
            val flags = cd.u16(at + 8)
            val nameLength = cd.u16(at + 28)
            val packed = cd.u32(at + 20)
            val plain = cd.u32(at + 24)
            val header = cd.u32(at + 42)
            if ((flags and REFUSED_FLAGS) != 0) fail("Not an emoji set: an entry is encrypted or written as a stream.")
            if (cd.u16(at + 10) != STORED || packed != plain) fail("Not an emoji set: every entry must be stored, none compressed.")
            // No extra field, no comment and one disk: the format has none, and a zip64 marker would claim sizes this reader never reads.
            if (cd.u16(at + 30) != 0 || cd.u16(at + 32) != 0 || cd.u16(at + 34) != 0 || plain == 0xffffffffL || header == 0xffffffffL) fail(DAMAGED)
            if (nameLength < 1 || nameLength > MAX_PATH_CHARS || at + CENTRAL_FIXED + nameLength > cd.limit()) fail(DAMAGED)
            if (plain > MAX_LARGE_BYTES) fail("Not an emoji set: an entry is too big.")
            val name = String(cd.array(), at + CENTRAL_FIXED, nameLength, Charsets.ISO_8859_1)
            if (name.any { it < '!' || it > '~' } || !seen.add(name)) fail(DAMAGED)
            out.add(Entry(name, header, plain.toInt(), cd.getInt(at + 16)))
            at += CENTRAL_FIXED + nameLength
        }
        if (at.toLong() != size) fail(DAMAGED)
        var next = 0L
        for (entry in out.sortedBy { it.header }) {
            if (entry.header != next) fail(DAMAGED)
            next = entry.data + entry.size
        }
        if (next != start) fail(DAMAGED)
        return out
    }

    private fun build(reader: Reader): Archive {
        val listed = directory(reader)
        val entries = HashMap<String, Entry>(listed.size * 2)
        for (entry in listed) entries[entry.name] = entry
        // The format is judged before any other name, so a newer file says to update instead of naming what it holds.
        val json = entries[ENTRY_JSON] ?: fail("Not an emoji set: emoji.json is missing.")
        if (json.size > MAX_JSON_BYTES) fail("Not an emoji set: emoji.json is damaged or too big.")
        val text = reader.read(json.data, json.size)?.toString(Charsets.UTF_8) ?: fail(DAMAGED)
        val manifest = when (val parsed = parse(text)) {
            is Parse.Refused -> fail(parsed.reason)
            is Parse.Ok -> parsed.manifest
        }
        for (name in listOf(ENTRY_LICENCE, ENTRY_NOTICE, ENTRY_PREVIEW)) {
            val entry = entries[name] ?: fail("Not an emoji set: $name is missing.")
            val cap = if (name == ENTRY_PREVIEW) MAX_PREVIEW_BYTES else MAX_TEXT_BYTES
            if (entry.size == 0 || entry.size > cap) fail("Not an emoji set: $name is empty or too big.")
        }
        val small = HashSet<String>()
        val large = HashSet<String>()
        for (entry in listed) {
            if (entry.name == ENTRY_JSON || entry.name == ENTRY_LICENCE || entry.name == ENTRY_NOTICE || entry.name == ENTRY_PREVIEW) continue
            val picture = pictureOf(entry.name) ?: fail("Not an emoji set: it holds a file this version does not know.")
            val cap = if (picture.size == SMALL) MAX_SMALL_BYTES else MAX_LARGE_BYTES
            if (entry.size == 0 || entry.size > cap) fail("Not an emoji set: ${entry.name} is empty or too big.")
            (if (picture.size == SMALL) small else large).add(picture.sequence)
        }
        if (small.size != manifest.count) fail("Not an emoji set: it does not hold as many emoji as it says.")
        if (small != large) fail("Not an emoji set: its two sizes do not hold the same emoji.")
        return Archive(reader, manifest, entries, small.sorted())
    }

    /** Opens [file] as an emoji set: the directory, then emoji.json; no picture is read, and the caller closes the archive. */
    fun open(file: File): Open {
        val reader = try {
            Reader(file)
        } catch (e: IOException) {
            return Open.Refused(DAMAGED)
        }
        var ok = false
        try {
            if (reader.length > MAX_FILE_BYTES) return Open.Refused("That file is too big to be an emoji set.")
            val archive = try {
                build(reader)
            } catch (r: Refusal) {
                return Open.Refused(r.reason)
            } catch (e: RuntimeException) {
                return Open.Refused(UNREADABLE)
            }
            ok = true
            return Open.Ok(archive)
        } finally {
            if (!ok) reader.close()
        }
    }

    /** [open], then every entry read whole and held to its checksum, its header and its size; for the one time a set is taken in. */
    fun check(file: File): Checked {
        val archive = when (val opened = open(file)) {
            is Open.Refused -> return Checked.Refused(opened.reason)
            is Open.Ok -> opened.archive
        }
        return try {
            archive.use { it.verify() }
        } catch (e: RuntimeException) {
            Checked.Refused(UNREADABLE)
        }
    }
}
