// The icon guide's wording, its list of every icon, the template zip and the sentences of an import report; nothing Android in it.
package com.wathemer.app.util

import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object IconGuide {

    const val TEMPLATE_FILE = "WaThemer icon pack template.zip"
    const val README_FILE = "READ ME.txt"

    /** The ending the list and the template give every name; WebP and SVG work with their own. */
    private const val ENDING = ".png"

    val STEPS: List<String> = listOf(
        "Get your pictures: draw them, make them with AI, or take them from another icon pack.",
        "Name each picture after the icon it replaces, like back.png. The full list at the bottom has every name: tap one to copy it. Or save the template: it has an empty file for every icon, already named.",
        "Put the pictures in a zip file and tap Import icon pack.",
    )

    val RULES: List<String> = listOf(
        "PNG, WebP or SVG. JPG doesn't work: it has no transparent background.",
        "Square pictures with a transparent background, any size from 96 to 1024 pixels.",
        "Icons in one colour follow your theme's colours. Icons in several colours keep their own.",
        "Each icon is sized like WhatsApp's own. Navbar icon size and App icon size fine-tune them.",
        "Icons you leave out stay WhatsApp's own.",
        "For a tab's selected look, add _on to the name, like nav_chats_on.png.",
    )

    // ── The list ──

    /** One icon of the list: [file] is the name to give its picture, [onFile] the one for its selected look when it has one. */
    class Row internal constructor(val entry: IconGuideTable.Entry, val file: String, val onFile: String?, internal val haystack: String)

    /** One group of the list: [index] is its place in [IconGuideTable.GROUPS]. */
    class Section internal constructor(val index: Int, val title: String, val rows: List<Row>)

    // Group, then tier (seen most first), then label.
    private val all: List<Section> by lazy {
        val ordered = IconGuideTable.entries.sortedWith(compareBy({ groupOf(it) }, { it.tier }, { it.label.lowercase() }, { it.key }))
        IconGuideTable.GROUPS.mapIndexedNotNull { g, title ->
            val rows = ordered.filter { groupOf(it) == g }.map(::rowOf)
            if (rows.isEmpty()) null else Section(g, title, rows)
        }
    }

    private fun groupOf(entry: IconGuideTable.Entry): Int = entry.group.coerceIn(0, IconGuideTable.GROUPS.lastIndex)

    private fun rowOf(entry: IconGuideTable.Entry): Row {
        val on = if (IconPacks.hasTwin(entry.key)) IconPacks.selectedOf(entry.key) else null
        return Row(entry, entry.key + ENDING, on?.let { it + ENDING }, "${entry.label} ${entry.key} ${on.orEmpty()} ${entry.description}".lowercase())
    }

    private val SEPARATORS = Regex("[^a-z0-9]+")

    // A name pasted with its ending still finds its icon, whichever picture type it was made as.
    private val ENDING_WORDS = setOf("png", "webp", "svg")

    private const val MAX_QUERY_CHARS = 100

    private fun wordsOf(query: String): List<String> =
        query.take(MAX_QUERY_CHARS).lowercase().split(SEPARATORS).filter { it.isNotEmpty() && it !in ENDING_WORDS }

    /** Whether [query] has a word to look for; without one the list is shown whole. */
    fun searching(query: String): Boolean = wordsOf(query).isNotEmpty()

    /** The groups in order with the rows that hold every word of [query] in their label, name or description; a query with no word keeps all. */
    fun sections(query: String): List<Section> {
        val words = wordsOf(query)
        if (words.isEmpty()) return all
        return all.mapNotNull { section ->
            val rows = section.rows.filter { row -> words.all { it in row.haystack } }
            if (rows.isEmpty()) null else Section(section.index, section.title, rows)
        }
    }

    private val byKey: Map<String, Row> by lazy { all.flatMap { it.rows }.associateBy { it.entry.key } }

    /** The row of the icon [key], or null for a name the table does not have. */
    fun row(key: String): Row? = byKey[key]

    fun count(): Int = IconGuideTable.entries.size

    // ── The main icons ──

    /** One numbered icon of a picture: its table [key] and where its number sits, as fractions (0 to 1) of the picture's width and height. */
    class Mark internal constructor(val key: String, val x: Float, val y: Float)

    /** One picture: [name] is what follows icon_guide_ in its drawable names, [marks] are its icons in number order (1 first), [note] a line under their rows. */
    class Shot internal constructor(val name: String, val title: String, val marks: List<Mark>, val note: String?)

    private const val PICTURE_PREFIX = "icon_guide_"

    /** The drawable names to try for the picture [name], best first: in dark mode its dark one and then its light one, otherwise its light one. */
    fun pictureDrawables(name: String, dark: Boolean): List<String> =
        if (dark) listOf("$PICTURE_PREFIX${name}_dark", PICTURE_PREFIX + name) else listOf(PICTURE_PREFIX + name)

    /** The pictures in page order; the numbers on each follow its marks. */
    val SHOTS: List<Shot> = listOf(
        Shot(
            "navbar", "Bottom bar",
            listOf(
                Mark("nav_chats", 0.061f, 0.160f),
                Mark("nav_updates", 0.261f, 0.160f),
                Mark("nav_comm", 0.461f, 0.160f),
                Mark("nav_calls", 0.661f, 0.160f),
                Mark("nav_you", 0.871f, 0.210f),
            ),
            "The _on name is the selected look: the tab you are on. WhatsApp shows your profile photo on the You tab, so its picture is only used when you have none.",
        ),
        Shot(
            "chats", "Chats screen",
            listOf(
                Mark("rupee", 0.757f, 0.018f),
                Mark("camera", 0.874f, 0.018f),
                Mark("menu", 0.972f, 0.018f),
                Mark("search", 0.058f, 0.083f),
                Mark("add", 0.794f, 0.159f),
                Mark("archive", 0.117f, 0.221f),
                Mark("person", 0.029f, 0.279f),
                Mark("double_check", 0.175f, 0.310f),
                Mark("pin", 0.961f, 0.331f),
                Mark("group", 0.029f, 0.454f),
                Mark("mic", 0.177f, 0.573f),
                Mark("image", 0.177f, 0.661f),
                Mark("compose", 0.922f, 0.843f),
                Mark("nav_chats", 0.139f, 0.922f),
            ),
            null,
        ),
        Shot(
            "chats_selection", "Holding a chat",
            listOf(
                Mark("back", 0.097f, 0.018f),
                Mark("pin", 0.524f, 0.018f),
                Mark("delete", 0.641f, 0.018f),
                Mark("mute_chat", 0.757f, 0.018f),
                Mark("archive", 0.874f, 0.018f),
                Mark("menu", 0.972f, 0.018f),
                Mark("check", 0.141f, 0.419f),
            ),
            null,
        ),
        Shot(
            "updates", "Updates tab",
            listOf(
                Mark("search", 0.874f, 0.018f),
                Mark("menu", 0.972f, 0.018f),
                Mark("padlock", 0.944f, 0.108f),
                Mark("chevron_down", 0.961f, 0.434f),
                Mark("close", 0.961f, 0.659f),
                Mark("edit", 0.932f, 0.791f),
                Mark("camera_add", 0.922f, 0.870f),
                Mark("nav_updates", 0.339f, 0.922f),
            ),
            null,
        ),
        Shot(
            "communities", "Communities tab",
            listOf(
                Mark("community", 0.150f, 0.177f),
                Mark("group", 0.141f, 0.372f),
                Mark("chevron_right", 0.121f, 0.559f),
                Mark("nav_comm", 0.539f, 0.922f),
            ),
            null,
        ),
        Shot(
            "calls", "Calls tab",
            listOf(
                Mark("search", 0.874f, 0.018f),
                Mark("menu", 0.972f, 0.018f),
                Mark("call", 0.176f, 0.097f),
                Mark("calendar", 0.411f, 0.097f),
                Mark("dialpad", 0.646f, 0.097f),
                Mark("heart", 0.882f, 0.097f),
                Mark("person", 0.039f, 0.245f),
                Mark("call_received", 0.214f, 0.271f),
                Mark("group", 0.039f, 0.321f),
                Mark("call_made", 0.175f, 0.366f),
                Mark("videocall", 0.903f, 0.330f),
                Mark("padlock", 0.193f, 0.574f),
                Mark("call_add", 0.864f, 0.870f),
                Mark("nav_calls", 0.739f, 0.922f),
            ),
            null,
        ),
        Shot(
            "you", "You tab",
            listOf(
                Mark("search", 0.738f, 0.018f),
                Mark("qr", 0.854f, 0.018f),
                Mark("edit", 0.971f, 0.018f),
                Mark("add", 0.641f, 0.246f),
                Mark("add_circle", 0.759f, 0.295f),
                Mark("rupee", 0.117f, 0.369f),
                Mark("premium", 0.117f, 0.455f),
                Mark("devices", 0.117f, 0.543f),
                Mark("key", 0.117f, 0.631f),
                Mark("padlock", 0.117f, 0.720f),
                Mark("custom_list", 0.117f, 0.808f),
                Mark("nav_you", 0.929f, 0.926f),
            ),
            null,
        ),
        Shot(
            "you_scrolled", "You tab, further down",
            listOf(
                Mark("message", 0.117f, 0.095f),
                Mark("palette", 0.117f, 0.183f),
                Mark("broadcast", 0.117f, 0.272f),
                Mark("bell", 0.117f, 0.360f),
                Mark("data_usage", 0.117f, 0.448f),
                Mark("parental_controls", 0.117f, 0.536f),
                Mark("accessibility", 0.117f, 0.625f),
                Mark("globe", 0.117f, 0.713f),
                Mark("help_circle", 0.117f, 0.801f),
            ),
            null,
        ),
        Shot(
            "chat", "Chat screen",
            listOf(
                Mark("back", 0.029f, 0.018f),
                Mark("person", 0.131f, 0.014f),
                Mark("videocall", 0.757f, 0.018f),
                Mark("call", 0.874f, 0.018f),
                Mark("menu", 0.972f, 0.018f),
                Mark("padlock", 0.129f, 0.143f),
                Mark("receipt_delivered", 0.898f, 0.261f),
                Mark("emoji_sticker", 0.107f, 0.954f),
                Mark("attach", 0.579f, 0.954f),
                Mark("rupee", 0.696f, 0.954f),
                Mark("camera", 0.812f, 0.954f),
                Mark("mic", 0.948f, 0.952f),
            ),
            "The sticker button uses emoji.png when there is no emoji_sticker.png. The mic turns into send once you type.",
        ),
        Shot(
            "chat_selection", "Holding a message",
            listOf(
                Mark("back", 0.039f, 0.018f),
                Mark("reply", 0.408f, 0.018f),
                Mark("star", 0.524f, 0.018f),
                Mark("info_circle", 0.641f, 0.018f),
                Mark("delete", 0.757f, 0.018f),
                Mark("forward", 0.874f, 0.018f),
                Mark("menu", 0.972f, 0.018f),
                Mark("add", 0.934f, 0.296f),
            ),
            null,
        ),
        Shot(
            "attach", "Attach menu",
            listOf(
                Mark("attach", 0.696f, 0.190f),
                Mark("camera", 0.404f, 0.473f),
                Mark("location_pin", 0.654f, 0.473f),
                Mark("document_audio", 0.154f, 0.744f),
                Mark("poll", 0.404f, 0.744f),
                Mark("event", 0.648f, 0.750f),
                Mark("image_ai", 0.905f, 0.744f),
            ),
            null,
        ),
        Shot(
            "contact", "Contact info",
            listOf(
                Mark("back", 0.087f, 0.018f),
                Mark("menu", 0.972f, 0.018f),
                Mark("person", 0.638f, 0.017f),
                Mark("call", 0.209f, 0.288f),
                Mark("videocall", 0.422f, 0.288f),
                Mark("rupee", 0.636f, 0.288f),
                Mark("search", 0.850f, 0.288f),
                Mark("chevron_right", 0.961f, 0.399f),
                Mark("bell", 0.117f, 0.472f),
                Mark("image", 0.117f, 0.537f),
                Mark("padlock", 0.117f, 0.611f),
                Mark("disappearing_timer", 0.117f, 0.708f),
                Mark("chat_lock", 0.117f, 0.785f),
                Mark("minus", 0.903f, 0.785f),
                Mark("shield_security", 0.117f, 0.863f),
            ),
            null,
        ),
        Shot(
            "contact_bottom", "Contact info, further down",
            listOf(
                Mark("group", 0.117f, 0.123f),
                Mark("group_add", 0.117f, 0.270f),
                Mark("heart", 0.117f, 0.421f),
                Mark("custom_list", 0.117f, 0.542f),
                Mark("remove_circle", 0.117f, 0.663f),
                Mark("block", 0.117f, 0.784f),
                Mark("thumb_down", 0.117f, 0.905f),
            ),
            null,
        ),
    )

    // ── The template ──

    // The same steps, said for a file read away from the app: nothing to tap, and the template is already in hand.
    private val README_STEPS: List<String> = listOf(
        STEPS[0],
        "Name each picture after the icon it replaces, like back.png. This template has an empty file named for every icon: put your picture over the one it replaces and leave the rest empty. The list at the end of this file has every name.",
        "Put the pictures in a zip file. In WaThemer, open Extras, then Icons, and tap Import icon pack.",
    )

    /** The text of [README_FILE]: the steps, the rules and every icon by group, with the line ends Windows readers expect. */
    fun readme(): String = buildString {
        fun line(text: String = "") {
            append(text).append("\r\n")
        }
        line("WaThemer icon pack template")
        line()
        line("How to make an icon pack")
        README_STEPS.forEachIndexed { i, step -> line("${i + 1}. $step") }
        line()
        line("Rules")
        RULES.forEach { line("- $it") }
        line()
        line("Every icon")
        line("Each line reads: file name | label | what it looks like. The picture may end in .webp or .svg instead of .png.")
        for (section in all) {
            line()
            line(section.title)
            for (row in section.rows) {
                val names = if (row.onFile == null) row.file else "${row.file}, ${row.onFile}"
                line("$names | ${row.entry.label} | ${row.entry.description}")
            }
        }
    }

    /** Writes the template zip to [out], closing it: [README_FILE], then one empty file per icon in a folder for its group. */
    fun writeTemplate(out: OutputStream) {
        ZipOutputStream(out).use { zip ->
            put(zip, README_FILE, readme().toByteArray(Charsets.UTF_8))
            for (section in all) {
                for (row in section.rows) {
                    put(zip, "${section.title}/${row.file}", EMPTY)
                    row.onFile?.let { put(zip, "${section.title}/$it", EMPTY) }
                }
            }
        }
    }

    private val EMPTY = ByteArray(0)

    private fun put(zip: ZipOutputStream, name: String, bytes: ByteArray) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(bytes)
        zip.closeEntry()
    }

    // ── The import report ──

    // File names and what a picture's reader says come from a stranger's zip, so a line shows a bounded, plain version of them.
    private const val MAX_NAME_CHARS = 60
    private const val MAX_DETAIL_CHARS = 120
    private const val MAX_SKIP_LINES = 30
    private const val MAX_WARNING_LINES = 30
    private const val MAX_PROBLEM_LINES = 10

    private fun plain(raw: String): String = raw.map { if (it.isISOControl() || it.category == CharCategory.FORMAT) ' ' else it }.joinToString("").trim()

    private fun bounded(raw: String, max: Int): String = plain(raw).let { if (it.length > max) it.take(max) + "..." else it }

    private fun shown(raw: String): String = bounded(raw, MAX_NAME_CHARS)

    /** What the dialog after an import says: the report of a plain zip, else the one sentence of a pack that brought its own pack.json. */
    fun importLines(name: String, replaced: Boolean, report: IconPackConvert.Report?, problems: List<String>): List<String> {
        if (report != null) return reportLines(name, report, problems, replaced)
        val verb = if (replaced) "updated" else "added"
        val first = problems.firstOrNull()?.let { plain(it) }.orEmpty()
        val more = problems.size - 1
        return listOf("${shown(name)} $verb." + (if (first.isEmpty()) "" else " $first") + (if (more > 0) " And $more more." else ""))
    }

    /** What an import of a plain zip says: how much was used, each file left out and why, each picture to look at, then what the pack's own load left out. */
    fun reportLines(name: String, report: IconPackConvert.Report, problems: List<String> = emptyList(), replaced: Boolean = false): List<String> {
        val lines = ArrayList<String>()
        val icons = if (report.used == 1) "1 icon" else "${report.used} icons"
        val follow = if (report.oneColour == 1) "follows" else "follow"
        val verb = if (replaced) "Updated" else "Imported"
        lines += "$verb ${shown(name)}: $icons (${report.oneColour} $follow your theme, ${report.colour} in colour)."
        if (report.used == 0 && report.empty > 0) {
            lines += if (report.empty == 1) "1 empty template file was left out." else "${report.empty} empty template files were left out."
        }
        report.skipped.take(MAX_SKIP_LINES).forEach { lines += skipLine(it) }
        val moreSkipped = report.skipped.size - MAX_SKIP_LINES
        if (moreSkipped > 0) lines += "And $moreSkipped more files were left out."
        report.warnings.take(MAX_WARNING_LINES).forEach { lines += warningLine(it) }
        val moreWarnings = report.warnings.size - MAX_WARNING_LINES
        if (moreWarnings > 0) lines += "And $moreWarnings more have no transparent background."
        problems.take(MAX_PROBLEM_LINES).forEach { lines += plain(it) }
        val moreProblems = problems.size - MAX_PROBLEM_LINES
        if (moreProblems > 0) lines += "And $moreProblems more."
        return lines
    }

    private fun opaqueLine(file: String): String = "$file has no transparent background, so it shows as a square. Remove the background and import again."

    // A picture that was used but should be looked at: the converter names the reason, and only an opaque one has a sentence of its own here.
    private fun warningLine(warning: IconPackConvert.Skip): String =
        if (warning.reason == IconPackConvert.Reason.OPAQUE) opaqueLine(shown(warning.file)) else skipLine(warning)

    private fun skipLine(skip: IconPackConvert.Skip): String {
        val file = shown(skip.file)
        val hint = skip.suggestion?.let { shown(it) }
        return when (skip.reason) {
            IconPackConvert.Reason.NOT_AN_ICON_NAME -> "$file: no icon has that name." + if (hint == null) "" else " Did you mean $hint?"
            IconPackConvert.Reason.JPG -> "$file: JPG doesn't work, it has no transparent background. Save it as a PNG."
            IconPackConvert.Reason.NOT_A_PICTURE -> "$file: not a PNG, WebP or SVG picture."
            IconPackConvert.Reason.TOO_BIG -> "$file: too big. Pictures can be up to 1024 pixels on a side and 2 MB (SVG 256 KB)."
            IconPackConvert.Reason.UNREADABLE -> "$file: couldn't be read. The picture may be damaged."
            IconPackConvert.Reason.DUPLICATE -> {
                val folder = skip.folder?.let { shown(it).trimEnd('/') }?.takeIf { it.isNotEmpty() }
                "${if (folder == null) "" else "$folder/"}$file: left out, ${hint ?: "that icon"} already has a picture."
            }
            IconPackConvert.Reason.OPAQUE -> opaqueLine(file)
            IconPackConvert.Reason.NEEDS_IDLE ->
                if (hint == null) "$file: add the normal picture too. A selected look needs the normal one."
                else "$file: add $hint.png too. A selected look needs the normal one."
            IconPackConvert.Reason.SVG_UNSUPPORTED -> {
                val why = skip.detail?.let { bounded(it, MAX_DETAIL_CHARS).trimEnd('.', ' ') }?.takeIf { it.isNotEmpty() }
                if (why == null) "$file: uses something SVG icons here can't draw. Use plain shapes." else "$file: $why. SVG icons can only use plain shapes."
            }
        }
    }
}
