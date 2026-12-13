// Imported icon packs in the settings app's private dir; IconPackProvider serves the files to WhatsApp and the hook reads the same list.
package com.wathemer.app.settings.prefs

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import com.wathemer.app.IconPackProvider
import com.wathemer.app.hooks.icons.PackLoader
import com.wathemer.app.util.IconPackConvert
import com.wathemer.app.util.IconPackFile
import com.wathemer.app.util.IconPacks
import java.io.File
import java.io.InputStream

object IconPackLibrary {

    private const val TAG = "WaThemer.IconPackLib"

    /** The copy stops here; a pack is a few dozen small pictures, so anything far past it is not one. */
    const val MAX_PACK_BYTES = 16L * 1024 * 1024

    /** What a pick produced; each failure keeps its own words so the message never blames the file for the wrong reason. */
    sealed class ImportResult {
        /** [problems] are icons that were left out and why; [loaded] counts the slots that will draw; [report] is set for a plain zip of pictures. */
        class Done(
            val entry: IconPacks.Imported,
            val replaced: Boolean,
            val loaded: Int,
            val problems: List<String>,
            val report: IconPackConvert.Report? = null,
        ) : ImportResult()
        class Refused(val reason: String) : ImportResult()
        object Unreadable : ImportResult()
        object TooLarge : ImportResult()
        object Full : ImportResult()
    }

    fun dir(context: Context): File = File(context.filesDir, IconPackProvider.DIR)

    fun fileOf(context: Context, entry: IconPacks.Imported): File = File(dir(context), entry.file)

    /** Entries whose file still exists; one without its file reads as gone. */
    fun list(context: Context, prefs: Prefs): List<IconPacks.Imported> =
        IconPacks.parseImported(prefs.iconPacks).filter { fileOf(context, it).canRead() }

    /** An import killed midway leaves its file; one this old is cleared by the next import, a younger one may be another import's. */
    private const val STALE_TEMP_MS = 60L * 60 * 1000

    /** A file of its own in the cache for one import's work, so two imports never share one; null when none can be made. */
    private fun tempFile(context: Context, kind: String): File? {
        runCatching {
            val stale = System.currentTimeMillis() - STALE_TEMP_MS
            context.cacheDir.listFiles { f -> f.isFile && f.name.startsWith("iconpack-") && f.name.endsWith(".tmp") && f.lastModified() < stale }?.forEach { it.delete() }
        }
        return runCatching { File.createTempFile("iconpack-$kind-", ".tmp", context.cacheDir) }.getOrNull()
    }

    /** Copy the pick aside, capped at [MAX_PACK_BYTES], then check and store it; the choice is never changed here. */
    fun import(context: Context, prefs: Prefs, uri: Uri): ImportResult =
        importStream(context, prefs, { context.contentResolver.openInputStream(uri) }) { displayName(context, uri) }

    /** [import] for any source of bytes: [open] gives the stream and [name] the picked file's own name, asked for once the copy is whole. */
    internal fun importStream(context: Context, prefs: Prefs, open: () -> InputStream?, name: () -> String?): ImportResult {
        val tmp = tempFile(context, "import") ?: return ImportResult.Unreadable
        try {
            var total = 0L
            var overflow = false
            val copied = runCatching {
                open()!!.use { input ->
                    tmp.outputStream().use { out ->
                        // Bounded by hand: the picker takes any file, and a provider need not declare a size up front.
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > MAX_PACK_BYTES) { overflow = true; break }
                            out.write(buf, 0, n)
                        }
                    }
                }
            }.isSuccess
            if (overflow) return ImportResult.TooLarge
            if (!copied || total == 0L) return ImportResult.Unreadable
            return importPicked(context, prefs, tmp, name())
        } finally {
            tmp.delete()
        }
    }

    /** A pick already copied to [src]: a pack goes in as it is, a plain zip of pictures is made into one first, named after [fileName]. */
    fun importPicked(context: Context, prefs: Prefs, src: File, fileName: String?, pictures: IconPackConvert.Pictures = IconPackConvert.AndroidPictures): ImportResult {
        if (!IconPackConvert.isPlainZip(src)) return importFile(context, prefs, src)
        val made = tempFile(context, "converted") ?: return ImportResult.Unreadable
        try {
            return when (val converted = IconPackConvert.convert(src, fileName, made, pictures)) {
                is IconPackConvert.Converted.Refused -> ImportResult.Refused(converted.reason)
                is IconPackConvert.Converted.Ok -> when (val imported = importFile(context, prefs, made)) {
                    is ImportResult.Done -> ImportResult.Done(imported.entry, imported.replaced, imported.loaded, imported.problems, converted.report)
                    else -> imported
                }
            }
        } finally {
            made.delete()
        }
    }

    /** The picked file's own name, or null when the provider gives none. */
    private fun displayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()

    /** Decodes every icon as WhatsApp will and refuses a pack where none loads; [version] is the store's, 0 for a pick. */
    fun importFile(context: Context, prefs: Prefs, src: File, version: Int = 0): ImportResult {
        val loaded = when (val r = PackLoader.load(src, context.resources.displayMetrics.density, prefs.iconSizeTab, prefs.iconSizeApp)) {
            is PackLoader.Result.Refused -> return ImportResult.Refused(r.reason)
            is PackLoader.Result.Ok -> r
        }
        return synchronized(importLock) { keep(context, prefs, src, loaded, version) }
    }

    // One writer at a time, so a store Get cannot meet a pick or a removal.
    private val importLock = Any()

    /** One more than any stamp the counter, the list or the folder holds, so a stamp is never handed out twice. */
    internal fun nextStamp(counter: Int, entries: List<IconPacks.Imported>, onDisk: Int = 0): Int =
        maxOf(counter, entries.maxOfOrNull { it.stamp } ?: 0, onDisk) + 1

    /** The highest stamp a pack file in [folder] is named by; a store that could not be read starts empty beside the other's files. */
    internal fun highestOnDisk(folder: File): Int = folder.listFiles().orEmpty()
        .filter { it.isFile && it.name.endsWith(IconPackFile.EXTENSION) }
        .mapNotNull { it.name.removeSuffix(IconPackFile.EXTENSION).toIntOrNull() }
        .maxOrNull() ?: 0

    private fun keep(context: Context, prefs: Prefs, src: File, loaded: PackLoader.Result.Ok, version: Int): ImportResult {
        val manifest = loaded.manifest
        val entries = IconPacks.parseImported(prefs.iconPacks)
        val existing = entries.firstOrNull { it.id == manifest.id }
        if (existing == null && entries.size >= IconPacks.MAX_IMPORTED) return ImportResult.Full
        val stamp = nextStamp(prefs.iconPackSeq, entries, highestOnDisk(dir(context)))
        val entry = IconPacks.Imported(manifest.id, manifest.name, "$stamp${IconPackFile.EXTENSION}", stamp, version)
        val target = fileOf(context, entry)
        val staged = runCatching {
            target.parentFile!!.mkdirs()
            val part = File(target.parentFile, "${target.name}.part")
            src.copyTo(part, overwrite = true)
            if (!part.renameTo(target)) {
                target.delete()
                check(part.renameTo(target))
            }
        }.isSuccess
        if (!staged) {
            Log.w(TAG, "import copy failed for '${manifest.id}'")
            return ImportResult.Unreadable
        }
        // Counter before the list: a crash between the two loses an entry, the other order loses stamp uniqueness.
        prefs.iconPackSeq = stamp
        prefs.iconPacks = IconPacks.serializeImported(entries.filter { it.id != manifest.id } + entry)
        // The list names the new file, so the old bytes can go.
        existing?.let { fileOf(context, it).delete() }
        // A pack replaced under the same id owes WhatsApp a restart, as a new choice does.
        if (prefs.iconPack == entry.id) prefs.iconPack = entry.id
        val slots = loaded.sources.keys.count { !it.endsWith("_on") }
        Log.i(TAG, "imported '${entry.id}' as ${entry.file} ($slots icons, replaced=${existing != null})")
        return ImportResult.Done(entry, existing != null, slots, loaded.problems)
    }

    /** Remove an entry and its file; a chosen pack also puts the choice back to Default. True when it was the chosen one. */
    fun remove(context: Context, prefs: Prefs, entry: IconPacks.Imported): Boolean = synchronized(importLock) {
        prefs.iconPacks = IconPacks.serializeImported(IconPacks.parseImported(prefs.iconPacks).filter { it.id != entry.id })
        fileOf(context, entry).delete()
        val wasChosen = prefs.iconPack == entry.id
        if (wasChosen) prefs.iconPack = IconPacks.DEFAULT
        Log.i(TAG, "removed '${entry.id}' (chosen=$wasChosen)")
        wasChosen
    }

    /** The picture the pack carries for the picker, at most [side] pixels; null when it has none. */
    fun preview(context: Context, entry: IconPacks.Imported, side: Int): Bitmap? =
        runCatching { PackLoader.preview(fileOf(context, entry), side) }.getOrNull()
}
