// The emoji guide's wording, its list of every emoji, the template zip and the sentences of an import; nothing Android in it.
package com.wathemer.app.util

import java.io.OutputStream
import java.text.Normalizer
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object EmojiGuide {

    const val TEMPLATE_FILE = "WaThemer emoji set template.zip"
    const val README_FILE = "READ ME.txt"

    /** The ending the list and the template give every name; WebP works with its own. */
    private const val ENDING = ".png"

    // ── The limits the guide states; the import holds pictures to these same numbers ──

    const val MIN_SIDE = 64
    const val MAX_SIDE = 4096
    const val MAX_PICTURE_BYTES = 8L * 1024 * 1024
    const val SOFT_BELOW = 160
    const val MAX_FILES = 10_000
    const val MAX_ZIP_BYTES = 2L * 1024 * 1024 * 1024
    const val MAX_SET_BYTES = EmojiSetFile.MAX_FILE_BYTES
    private const val MB = 1024L * 1024
    private const val GB = MB * 1024

    val STEPS: List<String> = listOf(
        "Get your pictures: draw them, make them with AI, or take them from a free emoji set.",
        "Name each picture after its emoji, like 1f602.png for 😂. The full list at the bottom has every name: tap one to copy it. Or save the template: it has an empty file for every emoji, already named.",
        "Put the pictures in a zip file and tap Import emoji set.",
    )

    val RULES: List<String> = listOf(
        "PNG or WebP. JPG doesn't work: it has no transparent background.",
        "One emoji per picture, on a transparent background. 512 pixels is plenty.",
        "Each emoji is trimmed, centred and sized like WhatsApp's own.",
        "Emoji you leave out stay WhatsApp's own, and so do skin tones you leave out.",
        "A picture can also be named with the emoji itself, like 😂.png, or its name, like face with tears of joy.png.",
        "Emoji in your set don't animate. WhatsApp's other animated emoji keep playing.",
    )

    /** What the guide says of a whole set. */
    val WHOLE_SET: String
        get() = "A whole set is ${grouped(count())} pictures, or about ${grouped(roundedHundreds(untonedCount()))} without skin tones. " +
            "Keep the zip under ${MAX_ZIP_BYTES / GB} GB, and keep WaThemer open while it works: it takes a few minutes."

    /** The line above the list: what its pictures are. */
    const val LIST_NOTE = "Shown in your phone's own emoji. Your set replaces WhatsApp's pictures of them."

    const val MOST_USED = "Most used"
    const val OTHER = "Other"
    const val SKIN_TONES = "Skin tones"

    /** How many of the most used emoji the list and the READ ME start with. */
    const val MOST_USED_COUNT = 100

    const val SEARCH_HINT = "Search emoji"
    const val NO_MATCH = "No emoji match."
    const val TONES = "Tones"
    const val SEE_ALL_SUMMARY = "Every file name, in WhatsApp's keyboard order"

    /** The row that opens the list, before its count is known. */
    const val SEE_ALL = "See all emoji"

    /** The row that opens the list. */
    fun seeAll(count: Int): String = "See all ${grouped(count)} emoji"

    // ── Numbers as the guide writes them ──

    /** [n] with a comma between each three digits, whatever the phone's language. */
    fun grouped(n: Long): String {
        val digits = kotlin.math.abs(n).toString()
        val out = StringBuilder()
        for ((i, c) in digits.withIndex()) {
            if (i > 0 && (digits.length - i) % 3 == 0) out.append(',')
            out.append(c)
        }
        return (if (n < 0) "-" else "") + out
    }

    fun grouped(n: Int): String = grouped(n.toLong())

    private fun roundedHundreds(n: Int): Int = (n + 50) / 100 * 100

    // ── The list ──

    /** One emoji of the list: [file] is the name to give its picture, [tones] its skin tones when the list is browsed. */
    class Row internal constructor(val entry: EmojiGuideTable.Entry, val file: String, val tones: List<Row>) {
        // Made at the first search, so a list shown whole folds no name.
        internal val haystack: String by lazy { haystackOf(entry) }
    }

    /** One part of the list: [index] is its place among [titles], [title] its heading. */
    class Section internal constructor(val index: Int, val title: String, val rows: List<Row>)

    /** Every heading the list can show, in order: the most used, WhatsApp's tabs, then what its keyboard leaves out; made when first asked for, so the guide's words never load the table. */
    val titles: List<String> by lazy { listOf(MOST_USED) + EmojiGuideTable.TABS + OTHER }

    private fun sectionOf(tab: Int): Int = if (tab == EmojiGuideTable.NO_TAB) titles.lastIndex else tab + 1

    /** The name to give the picture of [entry]: its code points, fully qualified, and the ending. */
    fun fileOf(entry: EmojiGuideTable.Entry): String = entry.sequence + ENDING

    private fun haystackOf(e: EmojiGuideTable.Entry): String =
        (listOf(e.name) + e.aliases).joinToString(" ") { EmojiNames.fold(it).replace('_', ' ') } + " " + e.sequence + " " + EmojiNames.keyOf(e.points)

    private fun rowOf(e: EmojiGuideTable.Entry, withTones: Boolean): Row =
        Row(e, fileOf(e), if (withTones) e.tones.filter { it.drawn }.map { rowOf(it, false) } else emptyList())

    /** The emoji WhatsApp draws without a skin tone, in its keyboard's order. */
    private val bases: List<EmojiGuideTable.Entry> by lazy { EmojiGuideTable.entries.filter { it.drawn && it.base == null } }

    private val all: List<Section> by lazy {
        val rows = bases.associateWith { rowOf(it, true) }
        val out = ArrayList<Section>()
        val used = bases.filter { it.rank > 0 }.sortedBy { it.rank }.take(MOST_USED_COUNT)
        if (used.isNotEmpty()) out += Section(0, MOST_USED, used.map { rows.getValue(it) })
        for (index in 1 until titles.size) {
            val list = bases.filter { sectionOf(it.tab) == index }
            if (list.isNotEmpty()) out += Section(index, titles[index], list.map { rows.getValue(it) })
        }
        out
    }

    // Every emoji WhatsApp draws, tones included, as rows of their own for a search.
    private val flat: List<Pair<Int, Row>> by lazy {
        EmojiGuideTable.entries.filter { it.drawn }.map { sectionOf(it.tab) to rowOf(it, false) }
    }

    private const val MAX_QUERY_CHARS = 100
    private const val MAX_EMOJI_POINTS = 12

    // A pasted name keeps its ending; it is no word of an emoji's name.
    private val ENDING_WORDS = setOf("png", "webp")

    private fun isEmojiStart(points: IntArray, i: Int): Boolean {
        val cp = points[i]
        if (cp >= 0xA9) return true
        val keycap = cp in '0'.code..'9'.code || cp == '#'.code || cp == '*'.code
        return keycap && i + 1 < points.size && (points[i + 1] == 0xFE0F || points[i + 1] == 0x20E3)
    }

    private class Query(val words: List<String>, val emoji: List<String>)

    // The emoji pasted into [query], each the longest that reads as one, and the words of the rest.
    private fun parse(query: String): Query {
        val points = query.take(MAX_QUERY_CHARS).codePoints().toArray()
        val text = StringBuilder()
        val emoji = ArrayList<String>()
        var i = 0
        while (i < points.size) {
            var found: EmojiGuideTable.Entry? = null
            var end = i
            if (isEmojiStart(points, i)) {
                for (j in minOf(points.size, i + MAX_EMOJI_POINTS) downTo i + 1) {
                    val e = EmojiNames.entryOf(points.copyOfRange(i, j))
                    if (e != null) {
                        found = e
                        end = j
                        break
                    }
                }
            }
            if (found != null) {
                emoji += EmojiNames.keyOf(found.points)
                text.append(' ')
                i = end
            } else {
                text.appendCodePoint(points[i])
                i++
            }
        }
        val words = EmojiNames.fold(text.toString()).split('_').filter { it.isNotEmpty() && it !in ENDING_WORDS }
        return Query(words, emoji)
    }

    /** Whether [query] has a word or an emoji to look for; without one the list is shown whole, skin tones folded. */
    fun searching(query: String): Boolean = parse(query).let { it.words.isNotEmpty() || it.emoji.isNotEmpty() }

    private fun hits(row: Row, q: Query): Boolean {
        val key = EmojiNames.keyOf(row.entry.points)
        val baseKey = row.entry.base?.let { EmojiNames.keyOf(it.points) }
        return (q.emoji.isEmpty() || q.emoji.any { it == key || it == baseKey }) && q.words.all { it in row.haystack }
    }

    /** The list for [query]: all of it, tones folded, for nothing to look for; else each emoji WhatsApp draws, tones as rows, with every word or a pasted emoji. */
    fun sections(query: String): List<Section> {
        val q = parse(query)
        if (q.words.isEmpty() && q.emoji.isEmpty()) return all
        val found = flat.filter { (_, row) -> hits(row, q) }
        return (1 until titles.size).mapNotNull { index ->
            val rows = found.filter { it.first == index }.map { it.second }
            if (rows.isEmpty()) null else Section(index, titles[index], rows)
        }
    }

    private val bySequence: Map<String, Row> by lazy { flat.associate { it.second.entry.sequence to it.second } }

    /** The row of the emoji spelt [sequence] fully qualified, when WhatsApp draws it, or null. */
    fun row(sequence: String): Row? = bySequence[sequence]

    /** How many emoji WhatsApp draws, skin tones included: the pictures a whole set has. */
    fun count(): Int = flat.size

    private fun untonedCount(): Int = bases.size

    // ── The template ──

    private const val MAX_TEMPLATE_NAME = 60

    // Two names that fold to one, said as their keycaps are read.
    private val KEYCAP_NAMES = mapOf("keycap: #" to "keycap hash", "keycap: *" to "keycap asterisk")

    // Characters no file manager on any system refuses: plain ASCII, nothing Windows keeps out of a name.
    private fun fileNameOf(name: String): String {
        KEYCAP_NAMES[name]?.let { return it }
        val out = StringBuilder()
        for (ch in Normalizer.normalize(name.replace('\u2019', '\''), Normalizer.Form.NFKD)) {
            if (ch.code in 0x20..0x7E && ch !in "\\/:*?\"<>|") out.append(ch)
        }
        val tidy = out.toString().replace(Regex(" +"), " ").trim()
        if (tidy.length <= MAX_TEMPLATE_NAME) return tidy
        val cut = tidy.take(MAX_TEMPLATE_NAME)
        val space = cut.lastIndexOf(' ')
        return (if (space >= MAX_TEMPLATE_NAME / 2) cut.substring(0, space) else cut).trimEnd(' ', ',', '.')
    }

    /** The empty file the template holds for [entry]: its code points, then its name in plain ASCII. */
    fun templateFile(entry: EmojiGuideTable.Entry): String = "${entry.sequence} ${fileNameOf(entry.name)}$ENDING"

    /** The folder of [entry] in the template: its tab, and Skin tones inside it for a toned emoji. */
    fun templateFolder(entry: EmojiGuideTable.Entry): String =
        titles[sectionOf(entry.tab)] + if (entry.base != null) "/$SKIN_TONES" else ""

    // The same steps, said for a file read away from the app: nothing to tap, and the template is already in hand.
    private val README_STEPS: List<String> = listOf(
        STEPS[0],
        "Name each picture after its emoji, like 1f602.png for 😂. This template has an empty file named for every emoji: put each picture over its empty file and leave the rest empty. The list at the end of this file has every name.",
        "Put the pictures in a zip file. In WaThemer, open Extras, then Emoji, and tap Import emoji set.",
    )

    private fun listed(e: EmojiGuideTable.Entry): String = "${e.sequence} | ${e.text} | ${e.name}"

    /** The text of [README_FILE]: the steps, the rules, the most used and every emoji by tab, with the line ends Windows readers expect. */
    fun readme(): String = buildString {
        fun line(text: String = "") {
            append(text).append("\r\n")
        }
        line("WaThemer emoji set template")
        line()
        line("How to make an emoji set")
        README_STEPS.forEachIndexed { i, step -> line("${i + 1}. $step") }
        line()
        line("Rules")
        RULES.forEach { line("- $it") }
        line()
        line("A whole set")
        line(WHOLE_SET)
        line()
        line("Each line below reads: code points | emoji | name. Name each picture with its code points, like 1f602.png; .webp works too.")
        all.firstOrNull { it.index == 0 }?.let { used ->
            line()
            line("Start with these")
            line("The emoji people send most, by Unicode's count, most used first.")
            used.rows.forEach { line(listed(it.entry)) }
        }
        line()
        line("Every emoji")
        for (section in all) {
            if (section.index == 0) continue
            line()
            line(section.title)
            section.rows.forEach { line(listed(it.entry)) }
            val toned = section.rows.flatMap { it.tones }
            if (toned.isNotEmpty()) {
                line()
                line("${section.title}, ${SKIN_TONES.lowercase()}")
                toned.forEach { line(listed(it.entry)) }
            }
        }
    }

    /** Writes the template zip to [out], closing it: [README_FILE], then one empty file per emoji WhatsApp draws, in a folder for its tab. */
    fun writeTemplate(out: OutputStream) {
        ZipOutputStream(out).use { zip ->
            put(zip, README_FILE, readme().toByteArray(Charsets.UTF_8))
            for (section in all) {
                if (section.index == 0) continue
                for (row in section.rows) put(zip, "${templateFolder(row.entry)}/${templateFile(row.entry)}", EMPTY)
                for (row in section.rows.flatMap { it.tones }) put(zip, "${templateFolder(row.entry)}/${templateFile(row.entry)}", EMPTY)
            }
        }
    }

    private val EMPTY = ByteArray(0)

    private fun put(zip: ZipOutputStream, name: String, bytes: ByteArray) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(bytes)
        zip.closeEntry()
    }

    // ── While an import works ──

    const val PROGRESS_COPYING = "Copying the zip"
    const val PROGRESS_CHECKING = "Checking the set"
    const val KEEP_OPEN = "Keep WaThemer open until it's done."

    fun progressMaking(done: Int, total: Int): String = "Making pictures: ${grouped(done)} of ${grouped(total)}"

    /** The count after a set too big at first is made again from its first picture. */
    fun progressRemaking(done: Int, total: Int): String = "Making pictures again at a lower quality: ${grouped(done)} of ${grouped(total)}"

    // ── The set an import makes ──

    const val AUTHOR = "You"
    const val LICENCE = "Personal use"

    /** LICENSE.txt of a set made from a zip that brought none of its own. */
    const val LICENCE_TEXT = "Pictures from your zip, made into an emoji set on this phone by WaThemer, for your own use. WaThemer does not share or upload them."

    private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    /** NOTICE.txt of a set made from a zip that brought none of its own. */
    fun noticeText(name: String, count: Int, zipName: String, made: LocalDate): String =
        "${plain(name)}: ${emojiCount(count)} made from ${plain(zipName)} on ${made.dayOfMonth} ${MONTHS[made.monthValue - 1]} ${made.year}. " +
            "Each picture was trimmed, centred, sized like WhatsApp's own emoji and saved at ${EmojiSetFile.SMALL} and ${EmojiSetFile.LARGE} pixels."

    private fun emojiCount(n: Int): String = "${grouped(n)} emoji"

    // ── The import report ──

    /** Under the report: where the set can be chosen later. */
    const val REPORT_HINT = "Choose it under Emoji style whenever you like."

    /** Why a file of the zip made no picture. */
    enum class Reason { NOT_AN_EMOJI_NAME, NO_TONES, JPG, SVG, ANIMATED, NOT_A_PICTURE, TOO_BIG, TOO_SMALL, EMPTY_PICTURE, UNREADABLE, DUPLICATE }

    /** One file left out: [file] its name, [folder] where it sat, [entry] the emoji it was read as, or the one without tones for [Reason.NO_TONES]. */
    class Skip(val file: String, val reason: Reason, val folder: String? = null, val entry: EmojiGuideTable.Entry? = null)

    /** What an import of pictures made: [used] emoji, how many lack tones or WhatsApp lacks, the pictures to look at, and the files left out. */
    class Report(
        val used: Int,
        val tonesLeftOut: Int = 0,
        val notShownYet: Int = 0,
        val soft: List<String> = emptyList(),
        val glow: List<String> = emptyList(),
        val opaque: List<String> = emptyList(),
        val lowerQuality: Boolean = false,
        val skipped: List<Skip> = emptyList(),
        val empty: Int = 0,
    )

    // File names come from a stranger's zip, so a line shows a bounded, plain version of them.
    private const val MAX_NAME_CHARS = 60
    private const val MAX_SKIP_LINES = 30
    private const val MAX_OPAQUE_LINES = 30
    private const val NAMED_FILES = 2

    private fun plain(raw: String): String = raw.map { if (it.isISOControl() || it.category == CharCategory.FORMAT) ' ' else it }.joinToString("").trim()

    private fun shown(raw: String): String = plain(raw).let { if (it.length > MAX_NAME_CHARS) it.take(MAX_NAME_CHARS) + "..." else it }

    /** An emoji as a line names it: the emoji, then its name. */
    private fun said(e: EmojiGuideTable.Entry): String = "${e.text} ${e.name}"

    // "a.png", "a.png and b.png", "a.png, b.png and 3 more".
    private fun some(files: List<String>): String {
        val named = files.take(NAMED_FILES).map(::shown)
        val more = files.size - named.size
        return when {
            more > 0 -> named.joinToString(", ") + " and ${grouped(more)} more"
            named.size == 2 -> "${named[0]} and ${named[1]}"
            else -> named.firstOrNull().orEmpty()
        }
    }

    /** What the report says, line by line; it looks up a suggestion for each name it shows, so make it off the main thread. */
    fun reportLines(name: String, report: Report, replaced: Boolean = false): List<String> {
        val lines = ArrayList<String>()
        lines += "${if (replaced) "Updated" else "Imported"} ${shown(name)}: ${emojiCount(report.used)}."
        if (report.tonesLeftOut > 0) {
            lines += if (report.tonesLeftOut == 1) "1 comes in skin tones you left out: WhatsApp's own pictures show for those tones."
            else "${grouped(report.tonesLeftOut)} come in skin tones you left out: WhatsApp's own pictures show for those tones."
        }
        if (report.notShownYet > 0) {
            lines += if (report.notShownYet == 1) "1 is an emoji WhatsApp doesn't show yet: it is kept for when it does."
            else "${grouped(report.notShownYet)} are emoji WhatsApp doesn't show yet: they are kept for when it does."
        }
        if (report.soft.isNotEmpty()) {
            lines += if (report.soft.size == 1) "1 drawing is under $SOFT_BELOW pixels across, so it looks soft as a big emoji: ${some(report.soft)}."
            else "${grouped(report.soft.size)} drawings are under $SOFT_BELOW pixels across, so they look soft as big emoji: ${some(report.soft)}."
        }
        if (report.glow.isNotEmpty()) {
            lines += if (report.glow.size == 1) "1 picture has a faint glow round it, so its emoji looks smaller: ${some(report.glow)}."
            else "${grouped(report.glow.size)} pictures have a faint glow round them, so their emoji look smaller: ${some(report.glow)}."
        }
        report.opaque.take(MAX_OPAQUE_LINES).forEach { lines += "${shown(it)} has no transparent background, so it shows as a square. Remove the background and import again." }
        val moreOpaque = report.opaque.size - MAX_OPAQUE_LINES
        if (moreOpaque > 0) lines += "And ${grouped(moreOpaque)} more have no transparent background."
        if (report.lowerQuality) lines += "Big emoji were saved at a lower quality to keep the set under ${MAX_SET_BYTES / MB} MB."
        lines += skipLines(report.skipped)
        if (report.used == 0 && report.empty > 0) lines += emptyLine(report.empty)
        return lines
    }

    private fun emptyLine(n: Int): String = if (n == 1) "1 empty template file was left out." else "${grouped(n)} empty template files were left out."

    // One line per file, up to the cap; a reason with more files than the cap says only its count.
    private fun skipLines(skipped: List<Skip>): List<String> {
        val byReason = skipped.groupBy { it.reason }
        val lines = ArrayList<String>()
        var left = MAX_SKIP_LINES
        var unsaid = 0
        for (reason in Reason.entries) {
            val files = byReason[reason] ?: continue
            if (files.size > MAX_SKIP_LINES) {
                lines += countLine(reason, files.size)
                continue
            }
            for (skip in files) {
                if (left > 0) {
                    lines += skipLine(skip)
                    left--
                } else {
                    unsaid++
                }
            }
        }
        if (unsaid > 0) lines += "And ${grouped(unsaid)} more files were left out."
        return lines
    }

    private fun countLine(reason: Reason, n: Int): String {
        val count = grouped(n)
        return when (reason) {
            Reason.NOT_AN_EMOJI_NAME -> "$count files were left out: no emoji has their names. How to make an emoji set lists every name."
            Reason.NO_TONES -> "$count files were left out: their emoji don't come in skin tones."
            Reason.JPG -> "$count JPG files were left out: JPG doesn't work, it has no transparent background. Save them as PNG."
            Reason.SVG -> "$count SVG files were left out: SVG doesn't work here, so save them as PNG."
            Reason.ANIMATED -> "$count animated pictures were left out: animated pictures don't work. Save still ones."
            Reason.NOT_A_PICTURE -> "$count files were left out: they aren't PNG or WebP pictures."
            Reason.TOO_BIG -> "$count pictures were left out: too big. Pictures can be up to ${grouped(MAX_SIDE)} pixels a side and ${MAX_PICTURE_BYTES / MB} MB."
            Reason.TOO_SMALL -> "$count pictures were left out: too small. Pictures need at least $MIN_SIDE pixels a side."
            Reason.EMPTY_PICTURE -> "$count pictures were left out: they are empty."
            Reason.UNREADABLE -> "$count pictures were left out: they couldn't be read. They may be damaged."
            Reason.DUPLICATE -> "$count files were left out: their emoji already have a picture."
        }
    }

    private fun skipLine(skip: Skip): String {
        val file = shown(skip.file)
        return when (skip.reason) {
            Reason.NOT_AN_EMOJI_NAME -> {
                val hint = EmojiNames.suggest(skip.file)
                "$file: no emoji has that name." + if (hint == null) "" else " Did you mean ${fileOf(hint)} (${said(hint)})?"
            }
            Reason.NO_TONES ->
                if (skip.entry == null) "$file: that emoji doesn't come in skin tones." else "$file: ${said(skip.entry)} doesn't come in skin tones."
            Reason.JPG -> "$file: JPG doesn't work, it has no transparent background. Save it as a PNG."
            Reason.SVG -> "$file: SVG doesn't work here. Save it as a PNG of 512 pixels."
            Reason.ANIMATED -> "$file: animated pictures don't work. Save a still one."
            Reason.NOT_A_PICTURE -> "$file: not a PNG or WebP picture."
            Reason.TOO_BIG -> "$file: too big. Pictures can be up to ${grouped(MAX_SIDE)} pixels a side and ${MAX_PICTURE_BYTES / MB} MB."
            Reason.TOO_SMALL -> "$file: too small. Pictures need at least $MIN_SIDE pixels a side."
            Reason.EMPTY_PICTURE -> "$file: the picture is empty."
            Reason.UNREADABLE -> "$file: couldn't be read. The picture may be damaged."
            Reason.DUPLICATE -> {
                val folder = skip.folder?.let { shown(it).trimEnd('/') }?.takeIf { it.isNotEmpty() }
                "${if (folder == null) "" else "$folder/"}$file: left out, ${skip.entry?.let(::said) ?: "that emoji"} already has a picture."
            }
        }
    }

    // ── When nothing is made ──

    const val TEMPLATE_EMPTY = "The template is still empty: put your pictures over its empty files, then import it."
    val ZIP_TOO_BIG = "That zip is over ${MAX_ZIP_BYTES / GB} GB. Pictures of 256 to 512 pixels are plenty: make them smaller and zip again."
    val TOO_MANY_FILES = "That zip holds more than ${grouped(MAX_FILES)} files."
    val SET_TOO_BIG = "The set came out over ${MAX_SET_BYTES / MB} MB. Use simpler pictures, or leave some out."
    const val NOT_A_SET = "That isn't an emoji set or a zip of pictures."
    const val TOO_MUCH = "That zip holds far more than an emoji set needs."
    const val STOPPED = "Import stopped. Nothing was changed."

    private const val NAME_EACH = "Name each picture after its emoji, like 1f602.png for 😂. How to make an emoji set lists every name."

    /** Not enough room on the phone: [missing] is how many bytes more the import needs. */
    fun noSpace(missing: Long): String = "Not enough free space: the import needs about ${bytes(missing)} more."

    // One decimal below ten of a unit, whole numbers from ten up, and never zero.
    private fun bytes(n: Long): String {
        val kb = 1024.0
        val units = listOf("KB" to kb, "MB" to kb * kb, "GB" to kb * kb * kb)
        val (unit, size) = units.lastOrNull { n >= it.second } ?: units.first()
        val v = maxOf(n / size, 0.1)
        val text = if (v < 10) String.format(java.util.Locale.ROOT, "%.1f", v).removeSuffix(".0") else Math.round(v).toString()
        return "$text $unit"
    }

    /** Why a zip made no set at all, from what was left out and how many template files were empty. */
    fun refusal(skipped: List<Skip>, empty: Int): String {
        if (skipped.isEmpty() && empty > 0) return TEMPLATE_EMPTY
        val reasons = skipped.mapTo(HashSet()) { it.reason }
        val naming = setOf(Reason.NOT_AN_EMOJI_NAME, Reason.NO_TONES, Reason.DUPLICATE)
        val text = ArrayList<String>()
        if (reasons.all { it in naming }) {
            text += "None of the pictures is named after an emoji. $NAME_EACH"
        } else {
            text += "None of the pictures could be used."
            if (Reason.JPG in reasons) text += "JPG has no transparent background: use PNG or WebP."
            if (Reason.SVG in reasons) text += "SVG doesn't work here: save the pictures as PNG."
            if (Reason.ANIMATED in reasons) text += "Animated pictures don't work: save still ones."
            if (Reason.NOT_A_PICTURE in reasons) text += "Pictures must be PNG or WebP."
            if (Reason.TOO_BIG in reasons || Reason.TOO_SMALL in reasons) {
                text += "A picture must be $MIN_SIDE to ${grouped(MAX_SIDE)} pixels a side and up to ${MAX_PICTURE_BYTES / MB} MB."
            }
            if (Reason.EMPTY_PICTURE in reasons) text += "Some pictures are empty."
            if (Reason.UNREADABLE in reasons) text += "Some pictures can't be read."
            if (Reason.NOT_AN_EMOJI_NAME in reasons) text += NAME_EACH
        }
        if (empty > 0) text += emptyLine(empty)
        return text.joinToString(" ")
    }
}
