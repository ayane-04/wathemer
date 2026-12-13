// The .wtpack file: a zip holding pack.json and the pictures it names. Packs arrive from strangers, so everything is capped, checked and whitelisted.
package com.wathemer.app.util

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile
import org.json.JSONObject

object IconPackFile {

    const val EXTENSION = ".wtpack"

    /** The highest format this reader takes; a newer file is refused rather than half read. */
    const val FORMAT = 1

    const val ENTRY_JSON = "pack.json"

    /** pack.json's `size` for a pack whose pictures are sized by the app. */
    const val SIZE_AUTO = "auto"
    const val ENTRY_PREVIEW = "preview.png"

    /** Room for an idle and a selected picture of every slot there is, plus pack.json and the preview. */
    const val MAX_ENTRIES = 2048
    const val MAX_JSON_BYTES = 256 * 1024
    const val MAX_SVG_BYTES = 256 * 1024
    const val MAX_IMAGE_BYTES = 2 * 1024 * 1024

    /** Everything one archive may hand out, counted as it is read; the zip's own size fields are only a claim. */
    const val MAX_TOTAL_BYTES = 40L * 1024 * 1024

    private const val MAX_PATH_CHARS = 120
    private const val MAX_NAME_CHARS = 40

    enum class FileType { SVG, PNG, WEBP }

    /** One slot's files: [colour] keeps the picture's own colours, a template takes the theme's tint; [selected] is only read for a slot with a twin. */
    data class Slot(val colour: Boolean, val idle: String, val selected: String?)

    /** [problems] are things the reader coped with; [autoSize] sizes each picture like WhatsApp's own glyph for its slot. */
    data class Manifest(
        val id: String,
        val name: String,
        val author: String,
        val slots: Map<String, Slot>,
        val problems: List<String>,
        val autoSize: Boolean = false,
    )

    sealed interface Parse {
        data class Ok(val manifest: Manifest) : Parse
        data class Refused(val reason: String) : Parse
    }

    /** The picture type a file name says, or null for one this reader does not draw. */
    fun typeOf(path: String): FileType? = when (path.substringAfterLast('.', "").lowercase()) {
        "svg" -> FileType.SVG
        "png" -> FileType.PNG
        "webp" -> FileType.WEBP
        else -> null
    }

    /** A relative path inside the archive with no way out of it; names are only ever compared, never joined onto a directory. */
    fun cleanPath(raw: String?): String? {
        val p = raw?.trim() ?: return null
        if (p.isEmpty() || p.length > MAX_PATH_CHARS || p.startsWith("/") || p.contains('\\')) return null
        if (p.any { it.isISOControl() }) return null
        if (p.split('/').any { it.isEmpty() || it == "." || it == ".." }) return null
        return p.takeIf { typeOf(it) != null }
    }

    private fun oneLine(raw: String?, max: Int): String = raw.orEmpty()
        .map { if (it.isISOControl()) ' ' else it }
        .joinToString("")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(max)

    /** pack.json to a manifest; anything it does not know is ignored, a broken slot is dropped, and a pack with no usable slot is refused. */
    fun parse(text: String): Parse {
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return Parse.Refused("Not an icon pack: pack.json is damaged.")
        val format = (root.opt("format") as? Number)?.toInt() ?: 0
        if (format <= 0) return Parse.Refused("Not an icon pack: pack.json names no format.")
        if (format > FORMAT) return Parse.Refused("Made with a newer WaThemer. Update the app first.")
        val id = (root.opt("id") as? String)?.trim().orEmpty()
        if (!IconPacks.ID.matches(id)) return Parse.Refused("The pack needs an id of lowercase letters, digits and dashes.")
        if (IconPacks.reserved(id)) return Parse.Refused("That id belonged to a pack in an older version of the app. Give your pack its own.")
        val name = oneLine(root.opt("name") as? String, MAX_NAME_CHARS).ifBlank { id }
        val author = oneLine(root.opt("author") as? String, MAX_NAME_CHARS)
        val listed = root.optJSONObject("slots") ?: return Parse.Refused("The pack lists no icons.")

        val slots = LinkedHashMap<String, Slot>()
        var unknown = 0
        var broken = 0
        var lostSelected = 0
        var lostOn = 0
        for (key in listed.keys()) {
            if (!IconPacks.isSlot(key)) { unknown++; continue }
            val o = listed.optJSONObject(key)
            if (o == null) { broken++; continue }
            val colour = when ((o.opt("kind") as? String)?.trim()?.lowercase()) {
                null, "template" -> false
                "colour", "color" -> true
                else -> { broken++; continue }
            }
            val idle = cleanPath(o.opt("idle") as? String)
            if (idle == null) { broken++; continue }
            var selected: String? = null
            if (IconPacks.hasTwin(key) && o.has("selected")) {
                selected = cleanPath(o.opt("selected") as? String)
                if (selected == null) {
                    if (IconPacks.isTab(key)) lostSelected++ else lostOn++
                }
            }
            slots[key] = Slot(colour, idle, selected)
        }
        if (slots.isEmpty()) return Parse.Refused("That pack has no icons this version can use.")
        val problems = ArrayList<String>()
        if (unknown > 0) problems += "Skipped $unknown icon(s) this version doesn't have."
        if (broken > 0) problems += "$broken icon(s) are not described properly and stay WhatsApp's own."
        if (lostSelected > 0) problems += "$lostSelected selected tab picture(s) can't be read; the idle one is used."
        if (lostOn > 0) problems += "$lostOn on picture(s) can't be read, so WhatsApp's own shows in that state."
        val autoSize = (root.opt("size") as? String)?.trim()?.lowercase() == SIZE_AUTO
        return Parse.Ok(Manifest(id, name, author, slots, problems, autoSize))
    }

    sealed interface Open {
        class Ok(val archive: Archive) : Open
        data class Refused(val reason: String) : Open
    }

    /** An opened pack; pictures are read by exact name, each under its cap, and the whole archive under one budget. */
    class Archive internal constructor(private val zip: ZipFile, val manifest: Manifest) : Closeable {
        private var spent = 0L

        /** The entry's bytes, or null when it is missing, past [cap], or the budget is gone. */
        @Synchronized
        fun read(name: String, cap: Int): ByteArray? {
            val entry = runCatching { zip.getEntry(name) }.getOrNull() ?: return null
            if (entry.isDirectory) return null
            val bytes = runCatching { zip.getInputStream(entry).use { readCapped(it, cap) } }.getOrNull() ?: return null
            spent += bytes.size
            return if (spent > MAX_TOTAL_BYTES) null else bytes
        }

        override fun close() {
            runCatching { zip.close() }
        }
    }

    /** Opens [file] as a pack: the zip, then pack.json; the caller closes the archive. */
    fun open(file: File): Open {
        val zip = try {
            ZipFile(file)
        } catch (e: Exception) {
            return Open.Refused("That isn't an icon pack, or the file is damaged.")
        }
        var ok = false
        try {
            if (zip.size() > MAX_ENTRIES) return Open.Refused("That file is too big to be an icon pack.")
            val entry = zip.getEntry(ENTRY_JSON) ?: return Open.Refused("Not an icon pack: pack.json is missing.")
            val json = runCatching { zip.getInputStream(entry).use { readCapped(it, MAX_JSON_BYTES) } }.getOrNull()
                ?: return Open.Refused("Not an icon pack: pack.json is damaged or too big.")
            return when (val parsed = parse(json.toString(Charsets.UTF_8))) {
                is Parse.Refused -> Open.Refused(parsed.reason)
                is Parse.Ok -> {
                    ok = true
                    Open.Ok(Archive(zip, parsed.manifest))
                }
            }
        } finally {
            if (!ok) runCatching { zip.close() }
        }
    }

    /** Null once the entry runs past [max]. */
    private fun readCapped(input: InputStream, max: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > max) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}
