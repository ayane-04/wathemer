// Imported icon packs in the settings app's private dir; IconPackProvider serves the files to WhatsApp and the hook reads the same list.
package com.wathemer.app.settings.prefs

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import com.wathemer.app.IconPackProvider
import com.wathemer.app.hooks.icons.PackLoader
import com.wathemer.app.util.IconPackFile
import com.wathemer.app.util.IconPacks
import java.io.File

object IconPackLibrary {

    private const val TAG = "WaThemer.IconPackLib"

    /** The copy stops here; a pack is a few dozen small pictures, so anything far past it is not one. */
    const val MAX_PACK_BYTES = 16L * 1024 * 1024

    /** What a pick produced; each failure keeps its own words so the message never blames the file for the wrong reason. */
    sealed class ImportResult {
        /** [problems] are icons that were left out and why; [loaded] counts the slots that will draw. */
        class Done(val entry: IconPacks.Imported, val replaced: Boolean, val loaded: Int, val problems: List<String>) : ImportResult()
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

    /** Copy the pick aside, capped at [MAX_PACK_BYTES], then check and store it; the choice is never changed here. */
    fun import(context: Context, prefs: Prefs, uri: Uri): ImportResult {
        val tmp = File(context.cacheDir, "iconpack-import.tmp")
        var total = 0L
        var overflow = false
        val copied = runCatching {
            context.contentResolver.openInputStream(uri)!!.use { input ->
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
        if (overflow) { tmp.delete(); return ImportResult.TooLarge }
        if (!copied || total == 0L) { tmp.delete(); return ImportResult.Unreadable }
        val result = importFile(context, prefs, tmp)
        tmp.delete()
        return result
    }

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

    private fun keep(context: Context, prefs: Prefs, src: File, loaded: PackLoader.Result.Ok, version: Int): ImportResult {
        val manifest = loaded.manifest
        val entries = IconPacks.parseImported(prefs.iconPacks)
        val existing = entries.firstOrNull { it.id == manifest.id }
        if (existing == null && entries.size >= IconPacks.MAX_IMPORTED) return ImportResult.Full
        val stamp = prefs.iconPackSeq + 1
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
