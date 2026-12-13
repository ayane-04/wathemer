// Turns a plain zip of pictures named after icons into a pack, so nobody has to write pack.json.
package com.wathemer.app.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.math.abs
import org.json.JSONObject

object IconPackConvert {

    /** Why a file in the zip was left out; OPAQUE is the one that is only a warning, on a picture that was used. */
    enum class Reason { NOT_AN_ICON_NAME, JPG, NOT_A_PICTURE, TOO_BIG, UNREADABLE, DUPLICATE, OPAQUE, NEEDS_IDLE, SVG_UNSUPPORTED }

    /** [suggestion] is the icon the file meant, repeats or needs; [detail] is what an SVG uses that can't be drawn; [folder] is where it sat in the zip. */
    data class Skip(val file: String, val reason: Reason, val suggestion: String? = null, val detail: String? = null, val folder: String? = null)

    /** What an import used and left out; [empty] counts untouched template placeholders, [warnings] the used pictures that will not look right. */
    data class Report(val used: Int, val oneColour: Int, val colour: Int, val skipped: List<Skip>, val empty: Int, val warnings: List<Skip> = emptyList())

    /** What a picture's name stands for. */
    sealed interface Named {
        class Key(val key: String) : Named

        /** A selected look for a slot that has none. */
        class NoTwin(val slot: String) : Named

        class Unknown(val suggestion: String?) : Named
    }

    /** What [convert] made of a file; the pack itself is the file it was asked to write. */
    sealed interface Converted {
        class Ok(val report: Report) : Converted
        class Refused(val reason: String) : Converted
    }

    class Size(val width: Int, val height: Int) {
        val longer: Int get() = maxOf(width, height)
        val shorter: Int get() = minOf(width, height)
    }

    /** A decoded picture's pixels as ARGB, row by row, [width] by [height]. */
    class Decoded(val width: Int, val height: Int, val argb: IntArray)

    /** The platform's picture reader, kept apart so everything above it runs on any JVM. */
    interface Pictures {
        /** The pixel size from the header alone; null when the bytes are no picture this platform reads. */
        fun size(bytes: ByteArray): Size?

        /** The picture decoded at no more than [maxSide] on its longer side; null when it will not decode. */
        fun pixels(bytes: ByteArray, maxSide: Int): Decoded?

        /** The picture as a PNG that keeps its alpha, cut down to [maxSide] on its longer side; null when that fails. */
        fun scaled(bytes: ByteArray, maxSide: Int): ByteArray?
    }

    /** Reads with the platform's own decoder, the one the pack loader uses. */
    object AndroidPictures : Pictures {
        override fun size(bytes: ByteArray): Size? = runCatching {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            if (options.outWidth > 0 && options.outHeight > 0) Size(options.outWidth, options.outHeight) else null
        }.getOrNull()

        override fun pixels(bytes: ByteArray, maxSide: Int): Decoded? = runCatching {
            val size = size(bytes) ?: return@runCatching null
            // BitmapFactory rounds a sample size down to a power of two, so ask for one.
            var sample = 1
            while ((size.longer + sample - 1) / sample > maxSide) sample *= 2
            val options = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inSampleSize = sample
            }
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return@runCatching null
            try {
                val w = bitmap.width
                val h = bitmap.height
                if (w <= 0 || h <= 0 || w.toLong() * h > MAX_SIDE_PX.toLong() * MAX_SIDE_PX) {
                    null
                } else {
                    Decoded(w, h, IntArray(w * h).also { bitmap.getPixels(it, 0, w, 0, 0, w, h) })
                }
            } finally {
                bitmap.recycle()
            }
        }.getOrNull()

        override fun scaled(bytes: ByteArray, maxSide: Int): ByteArray? = runCatching {
            val size = size(bytes) ?: return@runCatching null
            val target = fit(size, maxSide)
            // A sample size only skips pixels, so keep the decode larger than the target and let the last step down be a filtered one.
            var sample = 1
            while (size.width / (sample * 2) > target.width && size.height / (sample * 2) > target.height) sample *= 2
            val options = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inSampleSize = sample
            }
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return@runCatching null
            try {
                val fitted = if (decoded.width == target.width && decoded.height == target.height) {
                    decoded
                } else {
                    Bitmap.createScaledBitmap(decoded, target.width, target.height, true)
                }
                try {
                    ByteArrayOutputStream().let { out -> if (fitted.compress(Bitmap.CompressFormat.PNG, 100, out)) out.toByteArray() else null }
                } finally {
                    if (fitted !== decoded) fitted.recycle()
                }
            } finally {
                decoded.recycle()
            }
        }.getOrNull()
    }

    /** [size] cut down in proportion until its longer side is [maxSide], no side under one pixel; [size] itself when it already fits. */
    fun fit(size: Size, maxSide: Int): Size {
        val longer = size.longer
        if (longer <= maxSide) return size
        fun part(side: Int): Int = ((side.toLong() * maxSide + longer / 2) / longer).toInt().coerceAtLeast(1)
        return Size(part(size.width), part(size.height))
    }

    /** A picture's sides must fall between these, as the pack loader holds them. */
    const val MIN_SIDE_PX = 8
    const val MAX_SIDE_PX = 1024

    /** A pixel at this alpha or more counts when judging whether a picture is one colour. */
    const val SOLID_ALPHA = 128

    /** Colours no further apart than this on every channel are taken as one. */
    const val SAME_COLOUR = 40

    /** A corner at this alpha or more is solid enough to show as part of a block. */
    const val OPAQUE_ALPHA = 250

    /** A picture's colour is judged from a decode no larger than this on its longer side. */
    const val CLASSIFY_SIDE_PX = 256

    /** A picture longer than this is cut down to it when that makes it smaller. */
    const val KEPT_SIDE_PX = 512

    /** The id for a file whose name gives none. */
    const val DEFAULT_ID = "my-icons"

    /** Pictures decoded in one file: a full pack's worth with room for a few that fail, so a hostile zip costs no more than a big honest one. */
    const val MAX_DECODES = 800

    private const val MAX_ID_CHARS = 40
    private const val SHORT_NAME = 4
    private const val MAX_NAME_CHARS = 40
    private const val MAX_SHOWN_CHARS = 60
    private const val MAX_SUGGESTED_CHARS = 80
    private const val RGB = 0xFFFFFF
    private const val SELECTED = "_on"

    /** Endings that say a picture is a selected look; the pack format spells it `_on`. */
    private val SELECTED_ENDINGS = listOf(SELECTED, "_selected", "_active", "_checked", "_filled")
    private const val MACOS_DIR = "__MACOSX"

    /** What macOS calls the file that holds a folder's custom icon: Icon and a carriage return. */
    private const val FOLDER_ICON = "Icon\r"

    private const val DAMAGED = "That isn't an icon pack, or the file is damaged."
    private const val TOO_MUCH = "That file is too big to be an icon pack."
    private const val TEMPLATE_EMPTY = "The template is still empty: replace its files with your pictures, then import it."

    private val OTHERS = Regex("[^a-z0-9]+")

    /** What a browser adds to a file it saves again: a short number in brackets at the end of the name. */
    private val COPY_MARK = Regex("\\(\\d{1,2}\\)$")

    /** Words that say how a picture was drawn or what it is, not which icon it is. */
    private val NOISE = setOf("icon", "icons", "ico", "btn", "button", "black", "white", "baseline", "outline", "outlined", "filled", "fill", "round", "rounded", "sharp", "twotone", "solid")

    // ── Names ──

    /** Lower case, every run of other characters one underscore, none at either end. */
    fun normalise(raw: String): String {
        val out = StringBuilder()
        var gap = false
        for (c in raw.lowercase()) {
            if (c in 'a'..'z' || c in '0'..'9') {
                if (gap && out.isNotEmpty()) out.append('_')
                gap = false
                out.append(c)
            } else {
                gap = true
            }
        }
        return out.toString()
    }

    /** What the normalised [name] stands for: a slot key, a WhatsApp drawable name or a label, tried in that order. */
    fun match(name: String): Named {
        if (IconPacks.isSlot(name)) return Named.Key(name)
        val slot = IconPacks.idleOf(name)
        val selected = slot != name
        if (selected && IconPacks.isSlot(slot)) return if (IconPacks.hasTwin(slot)) Named.Key(name) else Named.NoTwin(slot)
        drawables[name]?.let { return Named.Key(it) }
        labels[name]?.let { return Named.Key(it) }
        if (selected) labels[slot]?.let { return if (IconPacks.hasTwin(it)) Named.Key(IconPacks.selectedOf(it)) else Named.NoTwin(it) }
        return Named.Unknown(suggest(name))
    }

    /** The key a normalised name that matches nothing most likely meant, or null. */
    fun suggest(name: String): String? {
        if (name.length > MAX_SUGGESTED_CHARS) return null
        val ending = SELECTED_ENDINGS.firstOrNull { name.length > it.length && name.endsWith(it) }
        val stem = if (ending == null) name else name.removeSuffix(ending)
        val slot = (if (IconPacks.isSlot(stem)) stem else closest(stem)) ?: return null
        return if (ending != null && IconPacks.hasTwin(slot)) IconPacks.selectedOf(slot) else slot
    }

    /** The id a pack gets from the picked file's name. */
    fun slug(fileName: String?): String {
        val id = stemOf(fileName).lowercase().replace(OTHERS, "-").trim('-').take(MAX_ID_CHARS).trim('-')
        return if (IconPacks.ID.matches(id) && !IconPacks.reserved(id)) id else DEFAULT_ID
    }

    /** The name a pack gets from the picked file's name; blank when it has none. */
    fun packName(fileName: String?): String = tidy(stemOf(fileName), MAX_NAME_CHARS)

    private fun stemOf(fileName: String?): String {
        val last = fileName.orEmpty().substringAfterLast('/').substringAfterLast('\\')
        return (if (last.contains('.')) last.substringBeforeLast('.') else last).replace(COPY_MARK, "")
    }

    private fun words(name: String): Set<String> = name.split('_').filterTo(LinkedHashSet()) { it.length >= 3 && !it[0].isDigit() && it !in NOISE }

    /** One clean line: control and invisible characters become spaces, runs of spaces collapse, a long text is cut. */
    private fun tidy(raw: String, max: Int): String {
        val text = StringBuilder()
        var i = 0
        while (i < raw.length) {
            val cp = raw.codePointAt(i)
            i += Character.charCount(cp)
            val hidden = when (Character.getType(cp).toByte()) {
                Character.CONTROL, Character.FORMAT, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR,
                Character.PRIVATE_USE, Character.SURROGATE, Character.UNASSIGNED -> true
                else -> false
            }
            text.appendCodePoint(if (hidden) ' '.code else cp)
        }
        return head(text.toString().replace(Regex("\\s+"), " ").trim(), max).trimEnd()
    }

    /** The first [units] characters of [text], never splitting a surrogate pair. */
    private fun head(text: String, units: Int): String {
        if (text.length <= units) return text
        return text.substring(0, if (units > 0 && Character.isHighSurrogate(text[units - 1])) units - 1 else units)
    }

    /** A file name as the report shows it: one clean line, cut with dots when long. */
    private fun shown(name: String): String {
        val line = tidy(name, Int.MAX_VALUE).ifEmpty { "?" }
        return if (line.length <= MAX_SHOWN_CHARS) line else head(line, MAX_SHOWN_CHARS - 3) + "..."
    }

    // ── Tables ──

    /** WhatsApp's drawable names to the key each stands for: the coverage table first, then the guide's names, which also hold the tabs. */
    private val drawables: Map<String, String> by lazy {
        val map = HashMap<String, String>(4096)
        for (i in IconCoverageTable.names.indices) {
            val chain = IconCoverageTable.chains[IconCoverageTable.keyIndex[i]]
            val name = normalise(IconCoverageTable.names[i])
            if (name !in map) map[name] = IconCoverageTable.keysOf(chain).first()
        }
        for (e in IconGuideTable.entries) {
            for (raw in e.names) {
                val name = normalise(raw)
                // A tab's filled drawable is its selected look.
                val key = if (IconPacks.isTab(e.key) && "filled" in name.split('_')) IconPacks.selectedOf(e.key) else e.key
                if (name !in map) map[name] = key
            }
        }
        map
    }

    /** Each slot's label, as a name, to its key. */
    private val labels: Map<String, String> by lazy {
        val map = HashMap<String, String>(1024)
        for (e in IconGuideTable.entries) {
            val name = normalise(e.label)
            if (name !in map) map[name] = e.key
        }
        map
    }

    private class Candidate(val text: String, val key: String, val tier: Int, val words: Set<String>)

    /** Every key and every label that reads differently, for [suggest]. */
    private val candidates: List<Candidate> by lazy {
        val list = ArrayList<Candidate>(IconGuideTable.entries.size * 2)
        for (e in IconGuideTable.entries) {
            list += Candidate(e.key, e.key, e.tier, words(e.key))
            val label = normalise(e.label)
            if (label != e.key) list += Candidate(label, e.key, e.tier, words(label))
        }
        list
    }

    /** The key nearest to [name], by the first rule that finds one. */
    private fun closest(name: String): String? {
        if (name.isEmpty()) return null
        if (name.length <= SHORT_NAME) startOf(name)?.let { return it }
        return near(name) ?: sharing(name) ?: inside(name) ?: if (name.length > SHORT_NAME) startOf(name) else null
    }

    /** The icon whose name begins with [name], the shortest first: a name cut short. */
    private fun startOf(name: String): String? {
        if (name.length < 3) return null
        var best: Candidate? = null
        for (c in candidates) {
            if (c.text.length > name.length && c.text.startsWith(name) && (best == null || c.text.length < best.text.length || (c.text.length == best.text.length && c.tier < best.tier))) best = c
        }
        return best?.key
    }

    /** The icon spelled nearest to [name], when it is a few letters off; a short name keeps its first letter. */
    private fun near(name: String): String? {
        val limit = minOf(3, name.length / 3)
        if (limit == 0) return null
        var best: Candidate? = null
        var nearest = limit + 1
        for (c in candidates) {
            if (name.length <= SHORT_NAME && c.text.first() != name.first()) continue
            val d = editDistance(name, c.text, limit)
            if (d < nearest || (d == nearest && best != null && c.tier < best.tier)) {
                best = c
                nearest = d
            }
        }
        return best?.key
    }

    /** The icon sharing the most words with [name]. */
    private fun sharing(name: String): String? {
        val mine = words(name)
        if (mine.isEmpty()) return null
        var best: Candidate? = null
        var bestScore = 0f
        for (c in candidates) {
            val shared = mine.count { it in c.words }
            if (shared == 0) continue
            val score = shared.toFloat() / (mine.size + c.words.size - shared)
            if (score > bestScore || (score == bestScore && best != null && c.tier < best.tier)) {
                best = c
                bestScore = score
            }
        }
        return best?.key
    }

    /** The longest icon name that [name] begins or ends with. */
    private fun inside(name: String): String? {
        var best: Candidate? = null
        for (c in candidates) {
            if (c.text.length >= 4 && c.text.length < name.length && (name.startsWith(c.text) || name.endsWith(c.text)) && (best == null || c.text.length > best.text.length)) best = c
        }
        return best?.key
    }

    /** The edit distance between [a] and [b] when it is no more than [max], else one past it. */
    private fun editDistance(a: String, b: String, max: Int): Int {
        if (abs(a.length - b.length) > max) return max + 1
        var previous = IntArray(b.length + 1) { it }
        var current = IntArray(b.length + 1)
        for (i in 1..a.length) {
            current[0] = i
            var floor = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
                if (current[j] < floor) floor = current[j]
            }
            if (floor > max) return max + 1
            val swap = previous
            previous = current
            current = swap
        }
        return minOf(previous[b.length], max + 1)
    }

    // ── Colour ──

    /** Whether every solid pixel of [pixels], as ARGB, sits within [SAME_COLOUR] of the others on each channel; none at all counts as one colour. */
    fun isOneColour(pixels: IntArray): Boolean {
        var loR = 255
        var hiR = 0
        var loG = 255
        var hiG = 0
        var loB = 255
        var hiB = 0
        for (p in pixels) {
            if ((p ushr 24) < SOLID_ALPHA) continue
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            if (r < loR) loR = r
            if (r > hiR) hiR = r
            if (g < loG) loG = g
            if (g > hiG) hiG = g
            if (b < loB) loB = b
            if (b > hiB) hiB = b
        }
        return hiR - loR <= SAME_COLOUR && hiG - loG <= SAME_COLOUR && hiB - loB <= SAME_COLOUR
    }

    /** Whether [decoded] would show as a block: all four corners are [OPAQUE_ALPHA] or more. */
    fun isOpaque(decoded: Decoded): Boolean {
        val w = decoded.width
        val h = decoded.height
        if (w <= 0 || h <= 0 || decoded.argb.size < w * h) return false
        return intArrayOf(0, w - 1, (h - 1) * w, w * h - 1).all { (decoded.argb[it] ushr 24) >= OPAQUE_ALPHA }
    }

    /** The colours an SVG paints, opacity left out; the reader gives currentColor as black. */
    fun svgColours(doc: IconSvg.Doc): Set<Int> {
        val seen = LinkedHashSet<Int>()
        for (s in doc.shapes) {
            if (s.fill != 0) seen += s.fill and RGB
            if (s.stroke != 0) seen += s.stroke and RGB
        }
        return seen
    }

    private fun isJpeg(b: ByteArray): Boolean = b.size >= 3 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() && b[2] == 0xFF.toByte()

    // ── The zip ──

    /** Whether [file] is a zip with no pack.json, which [convert] can turn into a pack. */
    fun isPlainZip(file: File): Boolean = runCatching {
        // Latin-1 takes any byte in a name, so no name can stop the lookup.
        ZipFile(file, Charsets.ISO_8859_1).use { it.getEntry(IconPackFile.ENTRY_JSON) == null }
    }.getOrDefault(false)

    /** The zip and up to one more than [most] of its entries; a name the UTF-8 reading refuses (the JDK at open, Android 12 to 14 while listing) is read as Latin-1, which takes any byte. */
    internal fun openListed(
        file: File,
        most: Int = IconPackFile.MAX_ENTRIES,
        first: (File) -> ZipFile = { ZipFile(it) },
        second: (File) -> ZipFile = { ZipFile(it, Charsets.ISO_8859_1) },
    ): Pair<ZipFile, List<ZipEntry>> = try {
        listed(first(file), most)
    } catch (e: Exception) {
        listed(second(file), most)
    }

    private fun listed(zip: ZipFile, most: Int): Pair<ZipFile, List<ZipEntry>> = try {
        zip to zip.entries().asSequence().take(most + 1).toList()
    } catch (e: Throwable) {
        zip.close()
        throw e
    }

    /** Reads the zip [src] and writes the pack it makes to [out], which is gone again when nothing comes of it; [fileName] is the picked file's. */
    fun convert(src: File, fileName: String?, out: File, pictures: Pictures = AndroidPictures): Converted {
        val result = try {
            build(src, fileName, out, pictures)
        } catch (e: OverBudget) {
            Converted.Refused(TOO_MUCH)
        } catch (e: Throwable) {
            Converted.Refused(DAMAGED)
        }
        if (result !is Converted.Ok) out.delete()
        return result
    }

    /** A file asked for more bytes or more decoding than one import may take. */
    private class OverBudget : Exception()

    /** A picture named after an icon; what is read of it, or why it could not be, is kept once read. */
    private class Found(val order: Int, val entry: ZipEntry, val type: IconPackFile.FileType, val shown: String, val folder: String?) {
        var fetched = false
        var bytes: ByteArray? = null
        var size: Size? = null
        var failure: Verdict.Fail? = null
    }

    /** A picture that passed every check; [type] is the one it is written as, which a cut down picture changes to PNG. */
    private class Kept(val found: Found, val bytes: ByteArray, val type: IconPackFile.FileType, val oneColour: Boolean, val opaque: Boolean)

    private sealed interface Verdict {
        class Fail(val reason: Reason, val detail: String? = null) : Verdict
        class Good(val bytes: ByteArray, val type: IconPackFile.FileType, val oneColour: Boolean, val opaque: Boolean) : Verdict
    }

    /** One slot of the pack to write: its idle picture and, for a twin, its selected one. */
    private class Placed(val slot: String, val idle: Kept, val selected: Kept?) {
        val colour: Boolean get() = !idle.oneColour || selected?.oneColour == false
    }

    /** SVG before PNG before WebP. */
    private val KINDS = listOf(IconPackFile.FileType.SVG, IconPackFile.FileType.PNG, IconPackFile.FileType.WEBP)

    private fun build(src: File, fileName: String?, out: File, pictures: Pictures): Converted {
        val (zip, entries) = try {
            openListed(src)
        } catch (e: Exception) {
            return Converted.Refused(DAMAGED)
        }
        return zip.use {
            if (zip.size() > IconPackFile.MAX_ENTRIES || entries.size > IconPackFile.MAX_ENTRIES) return@use Converted.Refused(TOO_MUCH)
            val reader = Reader(zip, pictures)
            reader.walk(entries.sortedBy { it.name })
            val kept = reader.keep()
            val slots = ArrayList<Placed>()
            for (slot in IconPacks.SLOTS) {
                val idle = kept[slot] ?: continue
                slots += Placed(slot, idle, if (IconPacks.hasTwin(slot)) kept[IconPacks.selectedOf(slot)] else null)
            }
            // The pack format keeps a selected picture only beside an idle one.
            for ((key, k) in kept) {
                if (key.endsWith(SELECTED) && kept[IconPacks.idleOf(key)] == null) reader.skip(k.found, Reason.NEEDS_IDLE, IconPacks.idleOf(key))
            }
            val skipped = reader.skipped()
            if (slots.isEmpty()) return@use Converted.Refused(refusal(skipped, reader.empty))
            write(out, fileName, slots)
            val colour = slots.count { it.colour }
            Converted.Ok(Report(slots.size, slots.size - colour, colour, skipped, reader.empty, warningsOf(slots)))
        }
    }

    /** The used pictures that are opaque, in path order. */
    private fun warningsOf(slots: List<Placed>): List<Skip> = slots
        .flatMap { listOfNotNull(it.idle, it.selected) }
        .filter { it.opaque }
        .sortedBy { it.found.order }
        .map { Skip(it.found.shown, Reason.OPAQUE, folder = it.found.folder) }

    /** Why nothing came of a file, in words that point at what to change. */
    private fun refusal(skipped: List<Skip>, empty: Int): String {
        // Nothing but the placeholders: the template was imported as it came.
        if (skipped.isEmpty() && empty > 0) return TEMPLATE_EMPTY
        val reasons = skipped.mapTo(HashSet()) { it.reason }
        val unusable = Reason.JPG in reasons || Reason.TOO_BIG in reasons || Reason.UNREADABLE in reasons || Reason.SVG_UNSUPPORTED in reasons
        val needsIdle = skipped.firstOrNull { it.reason == Reason.NEEDS_IDLE }
        val text = ArrayList<String>()
        if (unusable) text += "None of the pictures could be used." else if (needsIdle == null) text += "None of the pictures is named after an icon."
        if (Reason.JPG in reasons) text += "JPG has no transparent background: use PNG, WebP or SVG."
        if (Reason.TOO_BIG in reasons) {
            text += "A picture must be $MIN_SIDE_PX to $MAX_SIDE_PX pixels on each side, up to ${IconPackFile.MAX_IMAGE_BYTES / (1024 * 1024)} MB (an SVG up to ${IconPackFile.MAX_SVG_BYTES / 1024} KB)."
        }
        if (Reason.UNREADABLE in reasons) text += "Some pictures can't be read."
        skipped.firstOrNull { it.reason == Reason.SVG_UNSUPPORTED }?.let { text += "An SVG uses something this version can't draw: ${listOfNotNull(it.file, it.detail).joinToString(" ")}." }
        if (needsIdle != null) text += "Add the normal look too: ${needsIdle.suggestion}.png. A selected look needs it."
        if ((!unusable && needsIdle == null) || Reason.NOT_AN_ICON_NAME in reasons) text += "Name each picture after the icon it replaces, like back.png. How to make an icon pack lists every name."
        if (empty > 0) text += "$empty empty template ${if (empty == 1) "file was" else "files were"} left out."
        return text.joinToString(" ")
    }

    private fun pathOf(key: String, type: IconPackFile.FileType): String = "icons/$key." + type.name.lowercase()

    private fun write(out: File, fileName: String?, slots: List<Placed>) {
        val id = slug(fileName)
        val listed = JSONObject()
        for (p in slots) {
            val one = JSONObject().put("kind", if (p.colour) "colour" else "template").put("idle", pathOf(p.slot, p.idle.type))
            p.selected?.let { one.put("selected", pathOf(IconPacks.selectedOf(p.slot), it.type)) }
            listed.put(p.slot, one)
        }
        val json = JSONObject()
            .put("format", IconPackFile.FORMAT)
            .put("id", id)
            .put("name", packName(fileName).ifBlank { id })
            .put("author", "")
            .put("size", IconPackFile.SIZE_AUTO)
            .put("slots", listed)
        ZipOutputStream(out.outputStream().buffered()).use { zip ->
            fun add(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            add(IconPackFile.ENTRY_JSON, json.toString().toByteArray(Charsets.UTF_8))
            for (p in slots) {
                add(pathOf(p.slot, p.idle.type), p.idle.bytes)
                p.selected?.let { add(pathOf(IconPacks.selectedOf(p.slot), it.type), it.bytes) }
            }
        }
    }

    /** One pass over the zip's entries, then over each icon's pictures; every byte it takes is counted against one budget. */
    private class Reader(private val zip: ZipFile, private val pictures: Pictures) {
        private val left = ArrayList<Pair<Int, Skip>>()
        private val groups = LinkedHashMap<String, MutableList<Found>>()
        private var budget = IconPackFile.MAX_TOTAL_BYTES
        private var decodes = 0

        /** Placeholders with nothing in them, which the template is made of. */
        var empty = 0
            private set

        private fun skip(order: Int, file: String, folder: String?, reason: Reason, suggestion: String? = null, detail: String? = null) {
            left += order to Skip(file, reason, suggestion, detail, folder)
        }

        fun skip(found: Found, reason: Reason, suggestion: String? = null, detail: String? = null) =
            skip(found.order, found.shown, found.folder, reason, suggestion, detail)

        /** The left out files, in path order. */
        fun skipped(): List<Skip> = left.sortedBy { it.first }.map { it.second }

        /** The folders a file sat in as the report shows them, cut like a name; null at the top of the zip. */
        private fun folderOf(parts: List<String>): String? = if (parts.size < 2) null else shown(parts.dropLast(1).joinToString("/"))

        /** Sorts each entry into silence, a reason or a group of pictures for one key. */
        fun walk(entries: List<ZipEntry>) {
            for ((order, entry) in entries.withIndex()) {
                val raw = entry.name
                if (raw.endsWith("/") || raw.endsWith("\\")) continue
                val parts = raw.split('/', '\\').filter { it.isNotEmpty() && it != "." }
                if (parts.isEmpty()) continue
                if (parts.any { it != ".." && (it.startsWith(".") || it.equals(MACOS_DIR, ignoreCase = true)) } || parts.last() == FOLDER_ICON) continue
                val file = parts.last()
                val label = shown(file)
                val folder = folderOf(parts)
                if (unsafe(raw)) {
                    skip(order, label, folder, Reason.UNREADABLE)
                    continue
                }
                val extension = file.substringAfterLast('.', "").lowercase()
                if (extension == "txt" || extension == "md") continue
                if (isEmpty(entry)) {
                    empty++
                    continue
                }
                val type = IconPackFile.typeOf(file)
                if (type == null) {
                    skip(order, label, folder, if (extension == "jpg" || extension == "jpeg") Reason.JPG else Reason.NOT_A_PICTURE)
                    continue
                }
                when (val named = match(normalise(file.substringBeforeLast('.')))) {
                    is Named.Key -> groups.getOrPut(named.key) { ArrayList() } += Found(order, entry, type, label, folder)
                    is Named.NoTwin -> skip(order, label, folder, Reason.NOT_AN_ICON_NAME, named.slot)
                    is Named.Unknown -> skip(order, label, folder, Reason.NOT_AN_ICON_NAME, named.suggestion)
                }
            }
        }

        /** Per key, the first picture that passes: SVG, PNG and WebP in turn, the largest first in a kind, then path order; the rest are duplicates. */
        fun keep(): Map<String, Kept> {
            val kept = LinkedHashMap<String, Kept>()
            for ((key, list) in groups) {
                for (kind in KINDS) {
                    for (found in ranked(key in kept, list.filter { it.type == kind })) {
                        if (key in kept) {
                            skip(found, Reason.DUPLICATE, key)
                            continue
                        }
                        when (val verdict = examine(found)) {
                            is Verdict.Fail -> skip(found, verdict.reason, detail = verdict.detail)
                            is Verdict.Good -> kept[key] = Kept(found, verdict.bytes, verdict.type, verdict.oneColour, verdict.opaque)
                        }
                    }
                }
                // Only the picture kept stays in memory.
                for (found in list) found.bytes = null
            }
            return kept
        }

        /** [same], pictures of one kind, in the order to try: the largest first when two or more are still in the running, else path order. */
        private fun ranked(decided: Boolean, same: List<Found>): List<Found> {
            if (decided || same.size < 2 || same[0].type == IconPackFile.FileType.SVG) return same
            same.forEach { fetch(it) }
            return same.sortedWith(compareBy({ -(it.size?.longer ?: 0) }, { it.order }))
        }

        /** Reads the entry once, and a picture's size from its header; what cannot be read is kept as the verdict. */
        private fun fetch(found: Found) {
            if (found.fetched) return
            found.fetched = true
            val svg = found.type == IconPackFile.FileType.SVG
            val bytes = try {
                read(found.entry, if (svg) IconPackFile.MAX_SVG_BYTES else IconPackFile.MAX_IMAGE_BYTES)
            } catch (e: IOException) {
                found.failure = Verdict.Fail(Reason.UNREADABLE)
                return
            }
            if (bytes == null) {
                found.failure = Verdict.Fail(Reason.TOO_BIG)
                return
            }
            found.bytes = bytes
            if (!svg && !isJpeg(bytes)) found.size = pictures.size(bytes)
        }

        private fun examine(found: Found): Verdict {
            fetch(found)
            found.failure?.let { return it }
            val bytes = found.bytes ?: return Verdict.Fail(Reason.UNREADABLE)
            if (found.type == IconPackFile.FileType.SVG) {
                val doc = IconSvg.parse(bytes.toString(Charsets.UTF_8), true) ?: return Verdict.Fail(Reason.UNREADABLE)
                if (doc.incomplete) return Verdict.Fail(Reason.SVG_UNSUPPORTED, doc.problems.firstOrNull())
                if (doc.shapes.isEmpty()) return Verdict.Fail(Reason.UNREADABLE)
                return Verdict.Good(bytes, found.type, svgColours(doc).size <= 1, false)
            }
            if (isJpeg(bytes)) return Verdict.Fail(Reason.JPG)
            val size = found.size ?: return Verdict.Fail(Reason.UNREADABLE)
            if (size.shorter < MIN_SIDE_PX || size.longer > MAX_SIDE_PX) return Verdict.Fail(Reason.TOO_BIG)
            if (++decodes > MAX_DECODES) throw OverBudget()
            val decoded = pictures.pixels(bytes, CLASSIFY_SIDE_PX) ?: return Verdict.Fail(Reason.UNREADABLE)
            val smaller = if (size.longer > KEPT_SIDE_PX) shrunk(bytes, size) else null
            return Verdict.Good(smaller ?: bytes, if (smaller != null) IconPackFile.FileType.PNG else found.type, isOneColour(decoded.argb), isOpaque(decoded))
        }

        /** The picture cut to [KEPT_SIDE_PX] as a PNG, or null when that cannot be done or would not make it smaller. */
        private fun shrunk(bytes: ByteArray, size: Size): ByteArray? {
            // A very thin picture would come out under the least side a pack may hold.
            if (fit(size, KEPT_SIDE_PX).shorter < MIN_SIDE_PX) return null
            val cut = pictures.scaled(bytes, KEPT_SIDE_PX) ?: return null
            val got = pictures.size(cut) ?: return null
            // A pack's pictures are read under one budget, so the pack must never be bigger than the zip it came from.
            return if (got.longer <= KEPT_SIDE_PX && got.shorter >= MIN_SIDE_PX && cut.size < bytes.size) cut else null
        }

        /** Whether the entry holds nothing, by reading it: the zip's own size field is only a claim. */
        private fun isEmpty(entry: ZipEntry): Boolean = try {
            zip.getInputStream(entry).use { it.read() < 0 }
        } catch (e: IOException) {
            false
        }

        /** The entry's bytes, or null past [cap]; what is read, not what the zip claims, is counted. */
        private fun read(entry: ZipEntry, cap: Int): ByteArray? = zip.getInputStream(entry).use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                budget -= n
                if (budget < 0) throw OverBudget()
                total += n
                if (total > cap) return@use null
                out.write(buffer, 0, n)
            }
            out.toByteArray()
        }

        /** A name that could point outside the pack: absolute, a drive, a way up or a control character below space; Latin-1's 0x80 to 0x9F are letters in the code pages that use them. */
        private fun unsafe(name: String): Boolean =
            name.any { it.code < 0x20 || it.code == 0x7F } || name.startsWith("/") || name.startsWith("\\") || (name.length > 1 && name[1] == ':') || name.split('/', '\\').any { it == ".." }
    }
}
