// Makes a .wtemoji from a zip of pictures named after emoji, each picture trimmed, centred and sized like WhatsApp's own picture of its emoji.
package com.wathemer.app.util

import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.Callable
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

object EmojiSetConvert {

    // ── The numbers ──

    /** A pixel at or under this alpha is haze and is cleared; above it is ink, the bar WhatsApp's own pictures were measured at. */
    const val HAZE_ALPHA = 16

    /** The most of the small square an emoji's ink spans, so one clear pixel stays round it. */
    const val MOST_INK = 62

    /** A picture longer than this is decoded at the power-of-two sample that brings it under. */
    const val MAX_DECODE_SIDE = 2048

    /** Pictures decoded for one zip: a whole set with room for some that fail, so a hostile zip costs what an honest one does. */
    const val MAX_DECODES = 6000

    /** What a zip may unpack to beyond twice its own size. */
    const val SPARE_BYTES = 64L * 1024 * 1024

    /** The effort of the lossless small pictures. */
    const val SMALL_EFFORT = 100

    /** The quality of the lossy large pictures, and the lower one a set that would be too big is made again at. */
    const val LARGE_QUALITY = 90
    const val LOWER_QUALITY = 80

    /** After this many emoji the set's size is projected, and a projection past the limit makes it again at the lower quality. */
    const val PROJECT_AFTER = 300
    const val PROJECT_LIMIT = 60L * 1024 * 1024

    /** Ink on an outermost pixel shrinks the emoji by one part in this many and draws it again, at most [EDGE_TRIES] draws in all. */
    const val EDGE_PARTS = 128
    const val EDGE_TRIES = 8

    /** A glow is faint ink round the solid ink on every side, each side at least this share of the ink's longer side and [GLOW_MIN_PX]. */
    const val GLOW_SHARE = 0.04f
    const val GLOW_MIN_PX = 2

    /** The picker's strip: each emoji's side, the gap between them, how many, and how many are drawn for it in case some fail. */
    const val STRIP_SIDE = 96
    const val STRIP_GAP = 16
    const val STRIP_COUNT = 6
    const val STRIP_PLAN = 12
    const val STRIP_WIDTH = STRIP_COUNT * STRIP_SIDE + (STRIP_COUNT - 1) * STRIP_GAP

    /** The strip's emoji when the set has them, the store sets' six. */
    val STRIP_FIRST: List<String> = listOf("1f600", "2764-fe0f", "1f44d", "1f525", "1f389", "1f64f")

    /** Every made set's id starts with this, to keep it apart from the store's ids. */
    const val ID_PREFIX = "my-"
    const val DEFAULT_ID = "my-emoji"
    const val DEFAULT_NAME = "My emoji"

    const val WORKERS = 2

    private const val MAX_ID_CHARS = 40
    private const val PROBE_BYTES = 4096
    private const val MAX_LABEL_CHARS = 200
    private const val FACING_RIGHT = "-200d-27a1-fe0f"
    private const val MACOS_DIR = "__MACOSX"

    /** What macOS calls the file that holds a folder's custom icon: Icon and a carriage return. */
    private const val FOLDER_ICON = "Icon\r"

    // ── What the converter needs of the platform ──

    /** A decoded picture as straight ARGB, row by row. */
    class Decoded(val width: Int, val height: Int, val argb: IntArray)

    /** The platform's decoder and WebP encoder, kept apart so everything else runs on any JVM. */
    interface Pictures {
        /** The picture decoded at [sample], a power of two, as straight ARGB; null when it will not decode. */
        fun pixels(bytes: ByteArray, sample: Int): Decoded?

        /** [argb] as a still WebP, lossless at an effort of [quality] or lossy at that quality; null when that fails. */
        fun webp(argb: IntArray, width: Int, height: Int, lossless: Boolean, quality: Int): ByteArray?
    }

    /** What a picked file is: a finished set, a zip of pictures, or neither. */
    enum class Kind { SET, PICTURES, OTHER }

    sealed interface Converted {
        /** The set was written: [id] and [name] are its own, [report] is what the import says. */
        class Ok(val id: String, val name: String, val report: EmojiGuide.Report) : Converted

        /** Nothing was made, for [reason]. */
        class Refused(val reason: String) : Converted

        data object Stopped : Converted

        /** The encoder or the disk failed, so nothing was made. */
        data object Failed : Converted
    }

    /** A finished set has emoji.json at its top; any other zip is pictures. */
    fun kindOf(file: File): Kind = try {
        // Latin-1 takes any byte, so no name fails to decode; Android 14 and later still refuse a name with a ".." part or a leading "/".
        ZipFile(file, Charsets.ISO_8859_1).use { if (it.getEntry(EmojiSetFile.ENTRY_JSON) != null) Kind.SET else Kind.PICTURES }
    } catch (e: Exception) {
        Kind.OTHER
    }

    // ── Names ──

    /** The name a made set takes from the zip's, or [DEFAULT_NAME] when that gives none. */
    fun nameOf(fileName: String?): String = IconPackConvert.packName(fileName).ifBlank { DEFAULT_NAME }

    /** The id a made set takes from the zip's name: [ID_PREFIX] and the name's letters and digits, or [DEFAULT_ID]. */
    fun idOf(fileName: String?): String {
        val slug = EmojiNames.fold(IconPackConvert.packName(fileName)).replace('_', '-').take(MAX_ID_CHARS - ID_PREFIX.length).trimEnd('-')
        val id = ID_PREFIX + slug
        return if (slug.isNotEmpty() && EmojiSets.ID.matches(id)) id else DEFAULT_ID
    }

    /** The longer side, in small pixels, of [entry]'s ink in WhatsApp's pictures ([inkOf]): its own, else the same emoji facing left, else its untoned one, at most [MOST_INK]. */
    fun targetOf(entry: EmojiGuideTable.Entry, inkOf: (String) -> Int? = EmojiGuideTable::inkOf): Int {
        val ink = inkOf(entry.sequence)
            ?: entry.sequence.takeIf { it.endsWith(FACING_RIGHT) }?.let { inkOf(it.removeSuffix(FACING_RIGHT)) }
            ?: entry.base?.let { inkOf(it.sequence) }
            ?: MOST_INK
        return min(ink, MOST_INK)
    }

    /** The emoji the strip is drawn from, best first: the store sets' six when the set has them, then its most used. */
    internal fun stripPlan(named: Collection<EmojiGuideTable.Entry>): List<EmojiGuideTable.Entry> {
        val first = STRIP_FIRST.mapNotNull { seq -> named.firstOrNull { it.sequence == seq } }
        val rest = named.filter { it !in first }.sortedWith(compareBy({ (it.base ?: it).rank.takeIf { r -> r > 0 } ?: Int.MAX_VALUE }, { it.index }))
        return (first + rest).take(STRIP_PLAN)
    }

    // ── What a picture's bytes say ──

    internal enum class Type { PNG, WEBP, ANIMATED, JPEG, OTHER }

    /** A picture's type and size from its first bytes, before any decode. */
    internal class Head(val type: Type, val width: Int, val height: Int)

    private fun byteAt(b: ByteArray, at: Int): Int = b[at].toInt() and 0xff

    private fun le16(b: ByteArray, at: Int): Int = byteAt(b, at) or (byteAt(b, at + 1) shl 8)

    private fun le24(b: ByteArray, at: Int): Int = le16(b, at) or (byteAt(b, at + 2) shl 16)

    private fun be32(b: ByteArray, at: Int): Long = (byteAt(b, at).toLong() shl 24) or (byteAt(b, at + 1).toLong() shl 16) or (byteAt(b, at + 2).toLong() shl 8) or byteAt(b, at + 3).toLong()

    private fun tagAt(b: ByteArray, at: Int, tag: String): Boolean = at + tag.length <= b.size && tag.indices.all { b[at + it].toInt() == tag[it].code }

    private fun side(v: Long): Int = min(v, Int.MAX_VALUE.toLong()).toInt()

    private val PNG_SIGNATURE = intArrayOf(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    /** What [bytes] say they are; only a PNG or a WebP gives its size, from its header alone. */
    internal fun headOf(bytes: ByteArray): Head {
        if (bytes.size >= 24 && PNG_SIGNATURE.indices.all { byteAt(bytes, it) == PNG_SIGNATURE[it] } && tagAt(bytes, 12, "IHDR")) {
            return Head(if (animatedPng(bytes)) Type.ANIMATED else Type.PNG, side(be32(bytes, 16)), side(be32(bytes, 20)))
        }
        if (bytes.size >= 30 && tagAt(bytes, 0, "RIFF") && tagAt(bytes, 8, "WEBP")) {
            when {
                tagAt(bytes, 12, "VP8 ") && (byteAt(bytes, 20) and 1) == 0 && byteAt(bytes, 23) == 0x9d && byteAt(bytes, 24) == 0x01 && byteAt(bytes, 25) == 0x2a ->
                    return Head(Type.WEBP, le16(bytes, 26) and 0x3fff, le16(bytes, 28) and 0x3fff)
                tagAt(bytes, 12, "VP8L") && byteAt(bytes, 20) == 0x2f -> {
                    val bits = le16(bytes, 21).toLong() or (le16(bytes, 23).toLong() shl 16)
                    return Head(Type.WEBP, (bits and 0x3fff).toInt() + 1, ((bits ushr 14) and 0x3fff).toInt() + 1)
                }
                // Bit 1 of the extended header's flags is the animation flag.
                tagAt(bytes, 12, "VP8X") -> return Head(if ((byteAt(bytes, 20) and 0x02) != 0) Type.ANIMATED else Type.WEBP, le24(bytes, 24) + 1, le24(bytes, 27) + 1)
            }
        }
        if (bytes.size >= 3 && byteAt(bytes, 0) == 0xFF && byteAt(bytes, 1) == 0xD8 && byteAt(bytes, 2) == 0xFF) return Head(Type.JPEG, 0, 0)
        return Head(Type.OTHER, 0, 0)
    }

    /** Whether a PNG says it is animated: an acTL chunk before its first image data. */
    private fun animatedPng(bytes: ByteArray): Boolean {
        var at = 8L
        while (at + 8 <= bytes.size) {
            val i = at.toInt()
            if (tagAt(bytes, i + 4, "acTL")) return true
            if (tagAt(bytes, i + 4, "IDAT") || tagAt(bytes, i + 4, "IEND")) return false
            at += 12 + be32(bytes, i)
        }
        return false
    }

    /** Why a picture cannot be an emoji before it is decoded, or null when it can be decoded. */
    internal fun refusedBy(head: Head): EmojiGuide.Reason? = when (head.type) {
        Type.JPEG -> EmojiGuide.Reason.JPG
        Type.ANIMATED -> EmojiGuide.Reason.ANIMATED
        Type.OTHER -> EmojiGuide.Reason.NOT_A_PICTURE
        Type.PNG, Type.WEBP -> when {
            head.width <= 0 || head.height <= 0 -> EmojiGuide.Reason.UNREADABLE
            max(head.width, head.height) > EmojiGuide.MAX_SIDE -> EmojiGuide.Reason.TOO_BIG
            min(head.width, head.height) < EmojiGuide.MIN_SIDE -> EmojiGuide.Reason.TOO_SMALL
            else -> null
        }
    }

    /** The power-of-two sample that decodes a picture [longer] across at no more than [MAX_DECODE_SIDE]. */
    internal fun sampleOf(longer: Int): Int {
        var sample = 1
        while ((longer.toLong() + sample - 1) / sample > MAX_DECODE_SIDE) sample *= 2
        return sample
    }

    // ── The sizing ──

    /** One emoji's pictures, the frame and draws they took, and what the report says of its picture. */
    internal class Rendered(
        val small: IntArray,
        val large: IntArray,
        val strip: IntArray?,
        val ink: IntArray,
        val frame: IconFrame.Frame,
        val draws: Int,
        val soft: Boolean,
        val glow: Boolean,
        val opaque: Boolean,
    )

    /** The box of the pixels at [minAlpha] or more as x0, y0, x1, y1, the last two one past; null when there are none. */
    internal fun boxOf(px: IntArray, width: Int, height: Int, minAlpha: Int): IntArray? {
        var x0 = width
        var y0 = height
        var x1 = 0
        var y1 = 0
        for (y in 0 until height) {
            val row = y * width
            var first = -1
            var last = -1
            for (x in 0 until width) {
                if ((px[row + x] ushr 24) < minAlpha) continue
                if (first < 0) first = x
                last = x
            }
            if (first < 0) continue
            if (first < x0) x0 = first
            if (last + 1 > x1) x1 = last + 1
            if (y < y0) y0 = y
            y1 = y + 1
        }
        return if (x1 > x0 && y1 > y0) intArrayOf(x0, y0, x1, y1) else null
    }

    /** Whether faint ink rings the solid ink on every side, wide enough to make the emoji look smaller. */
    internal fun glowOf(ink: IntArray, solid: IntArray?): Boolean {
        solid ?: return false
        val least = max(GLOW_MIN_PX.toFloat(), max(ink[2] - ink[0], ink[3] - ink[1]) * GLOW_SHARE)
        return solid[0] - ink[0] >= least && solid[1] - ink[1] >= least && ink[2] - solid[2] >= least && ink[3] - solid[3] >= least
    }

    /** Whether a square picture [side] across has any alpha on its outermost pixels. */
    internal fun touchesEdge(px: IntArray, side: Int): Boolean {
        val last = side - 1
        for (i in 0 until side) {
            if ((px[i] ushr 24) != 0 || (px[last * side + i] ushr 24) != 0 || (px[i * side] ushr 24) != 0 || (px[i * side + last] ushr 24) != 0) return true
        }
        return false
    }

    /** [frame] of a picture laid on an [out] by [out] square: by area where it is reduced, bilinear where it is enlarged. */
    internal fun picture(px: IntArray, width: Int, height: Int, frame: IconFrame.Frame, out: Int): IntArray =
        if (frame.side < out) enlarge(px, width, height, frame, out) else IconFrame.resample(px, width, height, 0, 0, frame, out)

    /** [frame] laid on an [out] by [out] square by bilinear filtering weighted by alpha, so an edge keeps its colour; transparent past the picture. */
    internal fun enlarge(px: IntArray, width: Int, height: Int, frame: IconFrame.Frame, out: Int): IntArray {
        val result = IntArray(out * out)
        val step = frame.side / out
        for (oy in 0 until out) {
            val sy = frame.top + (oy + 0.5f) * step - 0.5f
            val y0 = floor(sy).toInt()
            val fy = sy - y0
            for (ox in 0 until out) {
                val sx = frame.left + (ox + 0.5f) * step - 0.5f
                val x0 = floor(sx).toInt()
                val fx = sx - x0
                var a = 0f
                var r = 0f
                var g = 0f
                var b = 0f
                for (j in 0..1) {
                    val y = y0 + j
                    if (y < 0 || y >= height) continue
                    val wy = if (j == 0) 1f - fy else fy
                    for (i in 0..1) {
                        val x = x0 + i
                        if (x < 0 || x >= width) continue
                        val p = px[y * width + x]
                        val w = (p ushr 24) * wy * (if (i == 0) 1f - fx else fx)
                        a += w
                        r += w * ((p shr 16) and 0xFF)
                        g += w * ((p shr 8) and 0xFF)
                        b += w * (p and 0xFF)
                    }
                }
                result[oy * out + ox] = if (a < 0.5f) 0 else pack(a, r / a, g / a, b / a)
            }
        }
        return result
    }

    private fun pack(a: Float, r: Float, g: Float, b: Float): Int = (channel(a) shl 24) or (channel(r) shl 16) or (channel(g) shl 8) or channel(b)

    private fun channel(v: Float): Int = (v + 0.5f).toInt().coerceIn(0, 255)

    /** [decoded] with its haze cleared in place, trimmed, centred and sized so its ink's longer side is [target] small pixels; null when it holds no ink. */
    internal fun render(decoded: Decoded, target: Int, strip: Boolean): Rendered? {
        val w = decoded.width
        val h = decoded.height
        val px = decoded.argb
        val opaque = IconPackConvert.isOpaque(IconPackConvert.Decoded(w, h, px))
        for (i in 0 until w * h) if ((px[i] ushr 24) <= HAZE_ALPHA) px[i] = 0
        val ink = boxOf(px, w, h, HAZE_ALPHA + 1) ?: return null
        val glow = glowOf(ink, boxOf(px, w, h, IconPackConvert.SOLID_ALPHA))
        var share = target.toFloat() / EmojiSetFile.SMALL
        var draws = 0
        while (true) {
            val frame = IconFrame.frameOfInk(ink, share) ?: return null
            val small = picture(px, w, h, frame, EmojiSetFile.SMALL)
            val large = picture(px, w, h, frame, EmojiSetFile.LARGE)
            draws++
            if (draws >= EDGE_TRIES || (!touchesEdge(small, EmojiSetFile.SMALL) && !touchesEdge(large, EmojiSetFile.LARGE))) {
                val row = if (strip) picture(px, w, h, frame, STRIP_SIDE) else null
                return Rendered(small, large, row, ink, frame, draws, frame.side < EmojiGuide.SOFT_BELOW, glow, opaque)
            }
            share *= 1f - 1f / EDGE_PARTS
        }
    }

    /** The strip of [cells], each [STRIP_SIDE] across, centred as a group on a canvas [STRIP_WIDTH] wide. */
    internal fun stripOf(cells: List<IntArray>): IntArray {
        val out = IntArray(STRIP_WIDTH * STRIP_SIDE)
        val n = min(cells.size, STRIP_COUNT)
        val start = (STRIP_WIDTH - (n * STRIP_SIDE + max(n - 1, 0) * STRIP_GAP)) / 2
        for (k in 0 until n) {
            val left = start + k * (STRIP_SIDE + STRIP_GAP)
            for (y in 0 until STRIP_SIDE) System.arraycopy(cells[k], y * STRIP_SIDE, out, y * STRIP_WIDTH + left, STRIP_SIDE)
        }
        return out
    }

    // ── The conversion ──

    /** The zip asked for more bytes or more decodes than one import may take. */
    private class OverBudget : Exception()

    /** An encoder or the disk failed. */
    private class Unwritable : Exception()

    /** Reads the zip [src] and writes the set it makes to [out], which is gone again when nothing comes of it; [fileName] is the picked file's. */
    fun convert(
        src: File,
        fileName: String?,
        out: File,
        pictures: Pictures,
        made: LocalDate,
        gate: (id: String, count: Int) -> String? = { _, _ -> null },
        progress: (done: Int, total: Int) -> Unit = { _, _ -> },
        stop: () -> Boolean = { false },
        workers: Int = WORKERS,
    ): Converted {
        val result = try {
            Job(src, fileName, out, pictures, made, gate, progress, stop, max(workers, 1)).run()
        } catch (e: OverBudget) {
            Converted.Refused(EmojiGuide.TOO_MUCH)
        } catch (e: Throwable) {
            Converted.Failed
        }
        if (result !is Converted.Ok) out.delete()
        return result
    }

    /** One picture named after an emoji: where it sits in the zip, and its longer side once probed. */
    private class Found(val order: Int, val entry: ZipEntry, val file: String, val folder: String?) {
        var longer = 0
    }

    /** What an emoji is remembered by once its pictures are written: the picture that made them, the strip's cell and what the report says. */
    private class Kept(val found: Found, val strip: IntArray?, val soft: Boolean, val glow: Boolean, val opaque: Boolean)

    private sealed interface Verdict {
        class Fail(val reason: EmojiGuide.Reason) : Verdict
        class Good(val small: ByteArray, val large: ByteArray, val kept: Kept) : Verdict
    }

    /** A picture read and judged by its header, ready to decode; [verdict] is set instead when it can be no emoji. */
    private class Read(val found: Found, val bytes: ByteArray?, val head: Head?, val verdict: Verdict.Fail?)

    /** One emoji waiting for its picture: [index] is the picture tried, [future] its work, null when none of its pictures was left to try; [strip] whether a strip cell is drawn for it. */
    private class Pending(val emoji: EmojiGuideTable.Entry, val index: Int, val future: Future<Verdict>?, val strip: Boolean)

    private enum class Outcome { DONE, LOWER, TOO_BIG, STOPPED }

    private class Job(
        private val src: File,
        private val fileName: String?,
        private val out: File,
        private val pictures: Pictures,
        private val made: LocalDate,
        private val gate: (String, Int) -> String?,
        private val progress: (Int, Int) -> Unit,
        private val stop: () -> Boolean,
        private val workers: Int,
    ) {
        private lateinit var zip: ZipFile
        private val left = ArrayList<Pair<Int, EmojiGuide.Skip>>()
        private val groups = HashMap<EmojiGuideTable.Entry, MutableList<Found>>()
        private val texts = HashMap<String, Found>()
        private var empty = 0
        private var budget = 0L
        private var decodes = 0
        private val kept = LinkedHashMap<EmojiGuideTable.Entry, Kept>()

        fun run(): Converted {
            if (src.length() > EmojiGuide.MAX_ZIP_BYTES) return Converted.Refused(EmojiGuide.ZIP_TOO_BIG)
            budget = 2 * src.length() + SPARE_BYTES
            val (opened, entries) = try {
                IconPackConvert.openListed(src, EmojiGuide.MAX_FILES)
            } catch (e: Exception) {
                return Converted.Refused(EmojiGuide.NOT_A_SET)
            }
            zip = opened
            return zip.use {
                if (zip.size() > EmojiGuide.MAX_FILES || entries.size > EmojiGuide.MAX_FILES) return@use Converted.Refused(EmojiGuide.TOO_MANY_FILES)
                walk(entries.sortedBy { it.name })
                if (groups.isEmpty()) {
                    return@use Converted.Refused(if (left.isEmpty() && empty == 0) EmojiGuide.NOT_A_SET else EmojiGuide.refusal(skipped(), empty))
                }
                val id = idOf(fileName)
                val name = nameOf(fileName)
                gate(id, groups.size)?.let { return@use Converted.Refused(it) }
                groups.values.forEach { rank(it) }
                val order = groups.keys.sortedBy { it.index }
                val plan = stripPlan(order).toHashSet()
                // A set made again at the lower quality starts afresh: its first pass's skips, bytes and decodes do not count.
                val skips = left.size
                val spare = budget
                var lower = false
                var outcome = make(order, plan, id, name, LARGE_QUALITY)
                if (outcome == Outcome.LOWER) {
                    lower = true
                    while (left.size > skips) left.removeAt(left.size - 1)
                    kept.clear()
                    budget = spare
                    decodes = 0
                    outcome = make(order, plan, id, name, LOWER_QUALITY)
                }
                when (outcome) {
                    Outcome.STOPPED -> Converted.Stopped
                    Outcome.TOO_BIG, Outcome.LOWER -> Converted.Refused(EmojiGuide.SET_TOO_BIG)
                    Outcome.DONE ->
                        if (kept.isEmpty()) Converted.Refused(EmojiGuide.refusal(skipped(), empty)) else Converted.Ok(id, name, report(lower))
                }
            }
        }

        private fun skipped(): List<EmojiGuide.Skip> = left.sortedBy { it.first }.map { it.second }

        private fun skip(order: Int, file: String, folder: String?, reason: EmojiGuide.Reason, entry: EmojiGuideTable.Entry? = null) {
            left += order to EmojiGuide.Skip(label(file), reason, folder?.let(::label), entry)
        }

        private fun skip(found: Found, reason: EmojiGuide.Reason, entry: EmojiGuideTable.Entry? = null) = skip(found.order, found.file, found.folder, reason, entry)

        /** A stranger's name kept short, never splitting a pair of surrogates. */
        private fun label(raw: String): String {
            if (raw.length <= MAX_LABEL_CHARS) return raw
            val end = if (Character.isHighSurrogate(raw[MAX_LABEL_CHARS - 1])) MAX_LABEL_CHARS - 1 else MAX_LABEL_CHARS
            return raw.substring(0, end)
        }

        /** Sorts each entry into silence, a reason, the texts or the pictures of one emoji. */
        private fun walk(entries: List<ZipEntry>) {
            for ((order, entry) in entries.withIndex()) {
                val raw = entry.name
                if (raw.endsWith("/") || raw.endsWith("\\")) continue
                val parts = raw.split('/', '\\').filter { it.isNotEmpty() && it != "." }
                if (parts.isEmpty()) continue
                if (parts.any { it != ".." && (it.startsWith(".") || it.equals(MACOS_DIR, ignoreCase = true)) } || parts.last() == FOLDER_ICON) continue
                val file = parts.last()
                val folder = if (parts.size < 2) null else parts.dropLast(1).joinToString("/")
                if (unsafe(raw)) {
                    skip(order, file, folder, EmojiGuide.Reason.UNREADABLE)
                    continue
                }
                val extension = file.substringAfterLast('.', "").lowercase()
                if (extension == "txt" || extension == "md") {
                    val text = listOf(EmojiSetFile.ENTRY_LICENCE, EmojiSetFile.ENTRY_NOTICE).firstOrNull { it.equals(file, ignoreCase = true) }
                    if (text != null) {
                        val found = Found(order, entry, file, folder)
                        val held = texts[text]
                        if (held == null || parts.size - 1 < depth(held)) texts[text] = found
                    }
                    continue
                }
                if (isEmpty(entry)) {
                    empty++
                    continue
                }
                when (extension) {
                    "png", "webp" -> Unit
                    "jpg", "jpeg" -> {
                        skip(order, file, folder, EmojiGuide.Reason.JPG)
                        continue
                    }
                    "svg", "svgz" -> {
                        skip(order, file, folder, EmojiGuide.Reason.SVG)
                        continue
                    }
                    else -> {
                        skip(order, file, folder, EmojiGuide.Reason.NOT_A_PICTURE)
                        continue
                    }
                }
                when (val named = EmojiNames.match(file)) {
                    is EmojiNames.Named.Emoji -> groups.getOrPut(named.entry) { ArrayList() } += Found(order, entry, file, folder)
                    is EmojiNames.Named.NoTones -> skip(order, file, folder, EmojiGuide.Reason.NO_TONES, named.entry)
                    EmojiNames.Named.Unknown -> skip(order, file, folder, EmojiGuide.Reason.NOT_AN_EMOJI_NAME)
                }
            }
        }

        private fun depth(found: Found): Int = found.folder?.count { it == '/' }?.plus(1) ?: 0

        /** One emoji's pictures in the order to try: the largest first, then by path. */
        private fun rank(list: MutableList<Found>) {
            if (list.size < 2) return
            for (found in list) {
                found.longer = try {
                    probe(found.entry)?.let { headOf(it) }?.takeIf { it.type == Type.PNG || it.type == Type.WEBP }?.let { max(it.width, it.height) } ?: 0
                } catch (e: IOException) {
                    0
                }
            }
            list.sortWith(compareBy({ -it.longer }, { it.order }))
        }

        /** Writes the set at [quality]: every emoji's two pictures in the table's order, then the texts, the strip and emoji.json. */
        private fun make(order: List<EmojiGuideTable.Entry>, plan: Set<EmojiGuideTable.Entry>, id: String, name: String, quality: Int): Outcome {
            progress(0, order.size)
            val pool: ExecutorService? = if (workers > 1) {
                Executors.newFixedThreadPool(workers) { r -> Thread(r, "WaThemer emoji").apply { isDaemon = true } }
            } else {
                null
            }
            try {
                BufferedOutputStream(FileOutputStream(out)).use { stream ->
                    val writer = EmojiSetWriter(stream)
                    val pending = ArrayDeque<Pending>()
                    val inFlight = if (pool == null) 1 else workers + 1
                    var next = 0
                    var done = 0
                    // Cells for the first emoji kept outside the plan, so a plan whose emoji all fail still fills the strip.
                    var spare = 0
                    while (next < order.size || pending.isNotEmpty()) {
                        if (stop()) return Outcome.STOPPED
                        while (next < order.size && pending.size < inFlight) {
                            val emoji = order[next++]
                            pending.addLast(start(pool, emoji, 0, quality, emoji in plan || spare < STRIP_COUNT))
                        }
                        val one = pending.removeFirst()
                        val good = settle(one, quality)
                        if (good != null) {
                            kept[one.emoji] = good.kept
                            if (one.emoji !in plan && good.kept.strip != null) spare++
                            writer.add(EmojiSetFile.pictureName(EmojiSetFile.SMALL, one.emoji.sequence), good.small)
                            writer.add(EmojiSetFile.pictureName(EmojiSetFile.LARGE, one.emoji.sequence), good.large)
                        }
                        done++
                        progress(done, order.size)
                        if (writer.size > EmojiGuide.MAX_SET_BYTES) return if (quality == LARGE_QUALITY) Outcome.LOWER else Outcome.TOO_BIG
                        if (quality == LARGE_QUALITY && done == min(PROJECT_AFTER, order.size) && writer.size * order.size / done > PROJECT_LIMIT) return Outcome.LOWER
                    }
                    if (kept.isEmpty()) return Outcome.DONE
                    writer.add(EmojiSetFile.ENTRY_LICENCE, text(EmojiSetFile.ENTRY_LICENCE) ?: EmojiGuide.LICENCE_TEXT.toByteArray(Charsets.UTF_8))
                    writer.add(EmojiSetFile.ENTRY_NOTICE, text(EmojiSetFile.ENTRY_NOTICE) ?: EmojiGuide.noticeText(name, kept.size, zipName(), made).toByteArray(Charsets.UTF_8))
                    writer.add(EmojiSetFile.ENTRY_PREVIEW, preview(order, plan, quality))
                    writer.add(EmojiSetFile.ENTRY_JSON, manifest(id, name, kept.size).toByteArray(Charsets.UTF_8))
                    writer.finish()
                    if (writer.size > EmojiGuide.MAX_SET_BYTES) return if (quality == LARGE_QUALITY) Outcome.LOWER else Outcome.TOO_BIG
                }
            } catch (e: IOException) {
                throw Unwritable()
            } finally {
                pool?.shutdownNow()
            }
            return Outcome.DONE
        }

        /** The first of [emoji]'s pictures from [from] that can be decoded, handed to a worker; the ones before it are left out for their reasons. */
        private fun start(pool: ExecutorService?, emoji: EmojiGuideTable.Entry, from: Int, quality: Int, strip: Boolean): Pending {
            val list = groups.getValue(emoji)
            for (i in from until list.size) {
                val read = read(list[i])
                if (read.verdict != null) {
                    skip(list[i], read.verdict.reason)
                    continue
                }
                if (++decodes > MAX_DECODES) throw OverBudget()
                val target = targetOf(emoji)
                val future: Future<Verdict> = pool?.submit(Callable { examine(read, target, quality, strip) })
                    ?: CompletableFuture.completedFuture(examine(read, target, quality, strip))
                return Pending(emoji, i, future, strip)
            }
            return Pending(emoji, list.size, null, strip)
        }

        /** What [one] made, trying its next pictures while one fails; every picture after the one kept is a duplicate. */
        private fun settle(one: Pending, quality: Int): Verdict.Good? {
            val list = groups.getValue(one.emoji)
            var current = one
            while (true) {
                val future = current.future ?: return null
                val verdict = try {
                    future.get()
                } catch (e: ExecutionException) {
                    throw e.cause ?: e
                }
                when (verdict) {
                    is Verdict.Good -> {
                        for (i in current.index + 1 until list.size) skip(list[i], EmojiGuide.Reason.DUPLICATE, one.emoji)
                        return verdict
                    }
                    is Verdict.Fail -> {
                        skip(list[current.index], verdict.reason)
                        current = start(null, one.emoji, current.index + 1, quality, one.strip)
                    }
                }
            }
        }

        /** The picture's bytes and header, or why it can be no emoji before a decode. */
        private fun read(found: Found): Read {
            val bytes = try {
                read(found.entry, EmojiGuide.MAX_PICTURE_BYTES.toInt())
            } catch (e: IOException) {
                return Read(found, null, null, Verdict.Fail(EmojiGuide.Reason.UNREADABLE))
            } ?: return Read(found, null, null, Verdict.Fail(EmojiGuide.Reason.TOO_BIG))
            val head = headOf(bytes)
            val refused = refusedBy(head)
            return if (refused != null) Read(found, null, null, Verdict.Fail(refused)) else Read(found, bytes, head, null)
        }

        /** A worker's part: decode, size, draw and encode one picture. */
        private fun examine(read: Read, target: Int, quality: Int, strip: Boolean): Verdict {
            val head = read.head!!
            val decoded = pictures.pixels(read.bytes!!, sampleOf(max(head.width, head.height))) ?: return Verdict.Fail(EmojiGuide.Reason.UNREADABLE)
            val w = decoded.width
            val h = decoded.height
            if (w !in 1..MAX_DECODE_SIDE || h !in 1..MAX_DECODE_SIDE || decoded.argb.size != w * h) return Verdict.Fail(EmojiGuide.Reason.UNREADABLE)
            val r = render(decoded, target, strip) ?: return Verdict.Fail(EmojiGuide.Reason.EMPTY_PICTURE)
            val small = encode(r.small, EmojiSetFile.SMALL, true, SMALL_EFFORT, EmojiSetFile.MAX_SMALL_BYTES)
            val large = encode(r.large, EmojiSetFile.LARGE, false, quality, EmojiSetFile.MAX_LARGE_BYTES)
            return Verdict.Good(small, large, Kept(read.found, r.strip, r.soft, r.glow, r.opaque))
        }

        /** A square picture as a WebP its reader takes: of its size and under its cap. */
        private fun encode(argb: IntArray, side: Int, lossless: Boolean, quality: Int, cap: Int): ByteArray {
            val bytes = pictures.webp(argb, side, side, lossless, quality) ?: throw Unwritable()
            if (bytes.size > cap || EmojiSetFile.webpSize(bytes) != EmojiSetFile.PictureSize(side, side)) throw Unwritable()
            return bytes
        }

        /** The strip of the first kept emoji of the plan, then of the first kept outside it while it has room, as a WebP the reader takes. */
        private fun preview(order: List<EmojiGuideTable.Entry>, plan: Set<EmojiGuideTable.Entry>, quality: Int): ByteArray {
            val cells = (stripPlan(order).mapNotNull { kept[it]?.strip } + order.filter { it !in plan }.mapNotNull { kept[it]?.strip }).take(STRIP_COUNT)
            val strip = stripOf(cells)
            for (lossless in listOf(true, false)) {
                val bytes = pictures.webp(strip, STRIP_WIDTH, STRIP_SIDE, lossless, if (lossless) SMALL_EFFORT else quality) ?: continue
                if (bytes.size <= EmojiSetFile.MAX_PREVIEW_BYTES && EmojiSetFile.webpSize(bytes) == EmojiSetFile.PictureSize(STRIP_WIDTH, STRIP_SIDE)) return bytes
            }
            throw Unwritable()
        }

        /** The zip's own licence or notice when it passes the reader's rule for text, its line ends made plain. */
        private fun text(name: String): ByteArray? {
            val found = texts[name] ?: return null
            val bytes = try {
                read(found.entry, EmojiSetFile.MAX_TEXT_BYTES)
            } catch (e: IOException) {
                null
            } ?: return null
            val text = EmojiSetFile.decode(bytes)?.removePrefix("\uFEFF")?.replace("\r\n", "\n")?.replace('\r', '\n') ?: return null
            return if (text.isBlank()) null else text.toByteArray(Charsets.UTF_8)
        }

        private fun zipName(): String = fileName?.substringAfterLast('/')?.substringAfterLast('\\')?.takeIf { it.isNotBlank() } ?: "a zip"

        private fun manifest(id: String, name: String, count: Int): String =
            "{\"format\":${EmojiSetFile.FORMAT},\"id\":${quoted(id)},\"name\":${quoted(name)},\"author\":${quoted(EmojiGuide.AUTHOR)}," +
                "\"licence\":${quoted(EmojiGuide.LICENCE)},\"sizes\":[${EmojiSetFile.SMALL},${EmojiSetFile.LARGE}],\"count\":$count}\n"

        private fun report(lower: Boolean): EmojiGuide.Report {
            val bases = kept.keys.mapTo(LinkedHashSet()) { it.base ?: it }
            val tonesLeftOut = bases.count { b -> b.tones.any { it.drawn && it !in kept } }
            fun names(pick: (Kept) -> Boolean): List<String> = kept.values.filter(pick).sortedBy { it.found.order }.map { label(it.found.file) }
            return EmojiGuide.Report(
                used = kept.size,
                tonesLeftOut = tonesLeftOut,
                notShownYet = kept.keys.count { !it.drawn },
                soft = names { it.soft },
                glow = names { it.glow },
                opaque = names { it.opaque },
                lowerQuality = lower,
                skipped = skipped(),
                empty = empty,
            )
        }

        /** Whether the entry holds nothing, by reading it: the zip's own size field is only a claim. */
        private fun isEmpty(entry: ZipEntry): Boolean = try {
            zip.getInputStream(entry).use { it.read() < 0 }
        } catch (e: IOException) {
            false
        }

        /** The first bytes of the entry, counted against the budget. */
        private fun probe(entry: ZipEntry): ByteArray? = zip.getInputStream(entry).use { input ->
            val buffer = ByteArray(PROBE_BYTES)
            var got = 0
            while (got < buffer.size) {
                val n = input.read(buffer, got, buffer.size - got)
                if (n < 0) break
                spend(n)
                got += n
            }
            buffer.copyOf(got)
        }

        /** The entry's bytes, or null past [cap]; what is read, not what the zip claims, is counted against the budget. */
        private fun read(entry: ZipEntry, cap: Int): ByteArray? = zip.getInputStream(entry).use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                spend(n)
                total += n
                if (total > cap) return@use null
                out.write(buffer, 0, n)
            }
            out.toByteArray()
        }

        private fun spend(n: Int) {
            budget -= n
            if (budget < 0) throw OverBudget()
        }

        /** A name that could point outside the zip: absolute, a drive, a way up or a control character. */
        private fun unsafe(name: String): Boolean =
            name.any { it.code < 0x20 || it.code == 0x7F } || name.startsWith("/") || name.startsWith("\\") || (name.length > 1 && name[1] == ':') ||
                name.split('/', '\\').any { it == ".." }
    }

    /** [s] as a JSON string: a quote, a backslash and a control character escaped, everything else as it is. */
    private fun quoted(s: String): String = buildString {
        append('"')
        for (c in s) {
            when {
                c == '"' || c == '\\' -> append('\\').append(c)
                c < ' ' -> append("\\u").append(Integer.toHexString(c.code).padStart(4, '0'))
                else -> append(c)
            }
        }
        append('"')
    }
}
