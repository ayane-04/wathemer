// Emoji sets in the settings app's private dir; EmojiSetProvider serves the files to WhatsApp and the hook reads the same list.
package com.wathemer.app.settings.prefs

import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import com.wathemer.app.util.EmojiGuide
import com.wathemer.app.util.EmojiSetConvert
import com.wathemer.app.util.EmojiSetFile
import com.wathemer.app.util.EmojiSets
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.LocalDate

object EmojiSetLibrary {

    private const val TAG = "WaThemer.EmojiSetLib"

    /** What the picker and the Extras row call WhatsApp's own emoji. */
    const val WHATSAPP = "WhatsApp"

    /** How many emoji a new set is decoded on before it is kept. */
    const val SAMPLE = 24

    private const val UNREADABLE_PICTURE = "A picture in that set could not be read on this phone."

    /** What a keep produced; each failure keeps its own words so the message never blames the file for the wrong reason. */
    sealed class ImportResult {
        /** [report] is what a set made from a zip of pictures says of it; null for a finished set. */
        class Done(val entry: EmojiSets.Imported, val replaced: Boolean, val report: EmojiGuide.Report? = null) : ImportResult()
        class Refused(val reason: String) : ImportResult()
        object Unreadable : ImportResult()
        object Full : ImportResult()
    }

    /** The platform's picture decoder, kept apart so the rules above it run on any JVM. */
    interface Pictures {
        /** The size of the bitmap the bytes decode to; null when they will not decode. */
        fun decode(bytes: ByteArray): EmojiSetFile.PictureSize?
    }

    object AndroidPictures : Pictures {
        override fun decode(bytes: ByteArray): EmojiSetFile.PictureSize? = runCatching {
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options()) ?: return@runCatching null
            try {
                EmojiSetFile.PictureSize(bitmap.width, bitmap.height)
            } finally {
                bitmap.recycle()
            }
        }.getOrNull()
    }

    /** The licence and notice a set carries, for the Credits dialog. */
    class Credits(val name: String, val author: String, val licence: String, val notice: String, val licenceText: String)

    fun dir(context: Context): File = File(context.filesDir, EmojiSets.DIR)

    fun fileOf(context: Context, entry: EmojiSets.Imported): File = File(dir(context), entry.file)

    /** Entries whose file still exists; one without its file reads as gone. */
    fun list(context: Context, prefs: Prefs): List<EmojiSets.Imported> =
        EmojiSets.parseImported(prefs.emojiSets).filter { fileOf(context, it).canRead() }

    /** The name the Extras row shows: the chosen set's, or WhatsApp when none is chosen or the choice is a set this phone does not keep. */
    fun label(context: Context, prefs: Prefs): String {
        val chosen = prefs.emojiSet
        return list(context, prefs).firstOrNull { it.id == chosen }?.name ?: WHATSAPP
    }

    /** Writes the choice only when it changes, since every write owes WhatsApp a restart; true when it wrote. */
    fun pick(prefs: Prefs, id: String): Boolean {
        if (prefs.emojiSet == EmojiSets.choice(id)) return false
        prefs.emojiSet = id
        return true
    }

    /** One more than any stamp the counter, the list or the folder holds, so a stamp is never handed out twice. */
    internal fun nextStamp(counter: Int, entries: List<EmojiSets.Imported>, onDisk: Int = 0): Int =
        maxOf(counter, entries.maxOfOrNull { it.stamp } ?: 0, onDisk) + 1

    /** The highest stamp a set file in [folder] is named by; a store that could not be read starts empty beside the other's files. */
    internal fun highestOnDisk(folder: File): Int = folder.listFiles().orEmpty()
        .filter { it.isFile && it.name.endsWith(EmojiSetFile.EXTENSION) }
        .mapNotNull { it.name.removeSuffix(EmojiSetFile.EXTENSION).toIntOrNull() }
        .maxOrNull() ?: 0

    /** The emoji a set is tried on: spread evenly through its sorted names, the first and the last among them, all of them when there are few. */
    internal fun sampleOf(sequences: List<String>, count: Int = SAMPLE): List<String> {
        if (sequences.size <= count || count < 2) return sequences.take(count)
        return (0 until count).map { sequences[((it.toLong() * (sequences.size - 1)) / (count - 1)).toInt()] }
    }

    // One writer at a time, so a store Get cannot meet a pick or a removal.
    private val importLock = Any()

    // ── A pick from a file ──

    /** A pick is copied one byte past the largest zip an import takes, so a longer one is told by its length alone. */
    internal const val PICK_LIMIT = EmojiGuide.MAX_ZIP_BYTES + 1

    /** A pick killed midway leaves its copy; one this old is cleared by the next pick, a younger one may be another pick's. */
    private const val STALE_TEMP_MS = 60L * 60 * 1000

    private const val TEMP_PREFIX = "emojiset-"
    private const val TEMP_SUFFIX = ".tmp"
    private const val COPY_BUFFER = 64 * 1024

    /** What an entry of a set file takes besides its bytes: its header, its directory record and its name in both. */
    private const val ENTRY_BYTES = 30 + 46 + 2 * EmojiSetFile.MAX_PATH_CHARS

    /** The most one emoji's two pictures take in a set file. */
    private const val EMOJI_BYTES = EmojiSetFile.MAX_SMALL_BYTES + EmojiSetFile.MAX_LARGE_BYTES + 2L * ENTRY_BYTES

    /** The most the strip, the two texts, emoji.json and the end of a set file take. */
    private const val REST_BYTES = EmojiSetFile.MAX_PREVIEW_BYTES + 2L * EmojiSetFile.MAX_TEXT_BYTES + EmojiSetFile.MAX_JSON_BYTES + 4L * ENTRY_BYTES + 22

    /** A file the person picked: its bytes, and its name and length when the provider says them. */
    interface Pick {
        fun open(): InputStream?

        val name: String?

        val size: Long?
    }

    /** A pick through the content resolver; the name and the length are asked for once, and a provider that throws gives neither. */
    class UriPick(private val context: Context, private val uri: Uri) : Pick {
        override fun open(): InputStream? = context.contentResolver.openInputStream(uri)

        override val name: String? by lazy { column(OpenableColumns.DISPLAY_NAME) { it.getString(0) } }

        override val size: Long? by lazy { column(OpenableColumns.SIZE) { c -> if (c.isNull(0)) null else c.getLong(0).takeIf { it >= 0 } } }

        private fun <T> column(name: String, read: (Cursor) -> T?): T? = runCatching {
            context.contentResolver.query(uri, arrayOf(name), null, null, null)?.use { c -> if (c.moveToFirst()) read(c) else null }
        }.getOrNull()
    }

    /** What a pick is doing, for its progress line. */
    enum class Step { COPYING, MAKING, REMAKING, CHECKING }

    /** Hears how a pick goes and says whether it may go on. */
    interface Watch {
        fun step(step: Step, done: Long, total: Long) {}

        /** Asked before each part of the copy and each picture. */
        fun stopped(): Boolean = false

        /** Asked once, right before the set is kept; from a yes on, Stop changes nothing. */
        fun commit(): Boolean = true
    }

    private object Unwatched : Watch

    /** A file of its own in the cache for one pick, so two never share one; null when none can be made. */
    private fun tempFile(context: Context): File? {
        runCatching {
            val stale = System.currentTimeMillis() - STALE_TEMP_MS
            context.cacheDir.listFiles { f -> f.isFile && f.name.startsWith(TEMP_PREFIX) && f.name.endsWith(TEMP_SUFFIX) && f.lastModified() < stale }?.forEach { it.delete() }
        }
        return runCatching { File.createTempFile(TEMP_PREFIX, TEMP_SUFFIX, context.cacheDir) }.getOrNull()
    }

    /** Room a pick of [size] bytes needs before it is copied: its copy and the set kept of it, which past the reader's limit can only be made from pictures. */
    internal fun spaceToCopy(size: Long): Long = if (size > EmojiSetFile.MAX_FILE_BYTES) size + 2 * EmojiSetFile.MAX_FILE_BYTES else 2 * size

    /** The most a set of [count] emoji made on this phone takes; the reader keeps none past its limit. */
    internal fun setBytes(count: Int): Long = minOf(EmojiSetFile.MAX_FILE_BYTES, count * EMOJI_BYTES + REST_BYTES)

    /** Why [need] bytes will not fit in what [free] says is left, or null when they will. */
    private fun shortOf(need: Long, free: () -> Long): ImportResult.Refused? {
        val have = free()
        return if (have < need) ImportResult.Refused(EmojiGuide.noSpace(need - have)) else null
    }

    private fun millisSince(start: Long): Long = (System.nanoTime() - start) / 1_000_000

    /** Copies [pick] aside and keeps it: a finished set as it is, a zip of pictures made into one first; [watch] hears each step and may stop it. */
    internal fun importPick(
        context: Context,
        prefs: Prefs,
        pick: Pick,
        watch: Watch = Unwatched,
        pictures: Pictures = AndroidPictures,
        maker: EmojiSetConvert.Pictures = EmojiPictures,
        today: LocalDate = LocalDate.now(),
        free: () -> Long = { context.cacheDir.usableSpace },
        limit: Long = PICK_LIMIT,
    ): ImportResult {
        val size = pick.size
        watch.step(Step.COPYING, 0, size ?: 0)
        // Refused on the provider's word before minutes of copying; the copy keeps its own cap for one that says nothing.
        if (size != null && size >= limit) return ImportResult.Refused(EmojiGuide.ZIP_TOO_BIG)
        if (size != null) shortOf(spaceToCopy(size), free)?.let { return it }
        val tmp = tempFile(context) ?: return ImportResult.Unreadable
        try {
            val began = System.nanoTime()
            var total = 0L
            var stopped = false
            val copied = runCatching {
                pick.open()!!.use { input ->
                    tmp.outputStream().use { out ->
                        // Bounded by hand: the picker takes any file, and a provider need not say its length.
                        val buffer = ByteArray(COPY_BUFFER)
                        while (total < limit) {
                            if (watch.stopped()) {
                                stopped = true
                                break
                            }
                            val n = input.read(buffer, 0, minOf(buffer.size.toLong(), limit - total).toInt())
                            if (n < 0) break
                            out.write(buffer, 0, n)
                            total += n
                            watch.step(Step.COPYING, total, size ?: 0)
                        }
                    }
                }
            }.isSuccess
            Log.i(TAG, "pick copied: $total bytes in ${millisSince(began)} ms")
            if (stopped) return ImportResult.Refused(EmojiGuide.STOPPED)
            // A copy that failed halfway is the provider's fault or the phone's, never the file's.
            if (!copied) return ImportResult.Unreadable
            if (total >= limit) return ImportResult.Refused(EmojiGuide.ZIP_TOO_BIG)
            return when (EmojiSetConvert.kindOf(tmp)) {
                EmojiSetConvert.Kind.SET -> keepPicked(context, prefs, tmp, watch, pictures, free)
                EmojiSetConvert.Kind.PICTURES -> makePicked(context, prefs, tmp, pick.name, watch, pictures, maker, today, free)
                EmojiSetConvert.Kind.OTHER -> ImportResult.Refused(EmojiGuide.NOT_A_SET)
            }
        } finally {
            tmp.delete()
        }
    }

    /** A finished set, kept as a store set is once there is room for its copy; one past the reader's limit is left to the reader to refuse. */
    private fun keepPicked(context: Context, prefs: Prefs, src: File, watch: Watch, pictures: Pictures, free: () -> Long): ImportResult {
        if (watch.stopped()) return ImportResult.Refused(EmojiGuide.STOPPED)
        shortOf(minOf(src.length(), EmojiSetFile.MAX_FILE_BYTES), free)?.let { return it }
        watch.step(Step.CHECKING, 0, 0)
        val began = System.nanoTime()
        return importFile(context, prefs, src, pictures = pictures, commit = watch::commit).also {
            Log.i(TAG, "set checked and kept in ${millisSince(began)} ms: ${it.javaClass.simpleName}")
        }
    }

    /** A zip of pictures, made into a set beside it and then kept as a finished one. */
    private fun makePicked(
        context: Context,
        prefs: Prefs,
        src: File,
        name: String?,
        watch: Watch,
        pictures: Pictures,
        maker: EmojiSetConvert.Pictures,
        today: LocalDate,
        free: () -> Long,
    ): ImportResult {
        val made = tempFile(context) ?: return ImportResult.Unreadable
        try {
            var furthest = 0
            var again = false
            val began = System.nanoTime()
            val converted = EmojiSetConvert.convert(
                src,
                name,
                made,
                maker,
                today,
                gate = { id, count -> gateOf(context, prefs, id, count, free) },
                progress = { done, total ->
                    // A count that starts over is the set being made again at the lower quality.
                    if (done == 0 && furthest > 0) again = true
                    furthest = maxOf(furthest, done)
                    watch.step(if (again) Step.REMAKING else Step.MAKING, done.toLong(), total.toLong())
                },
                stop = watch::stopped,
            )
            Log.i(TAG, "pictures made into a set in ${millisSince(began)} ms: ${converted.javaClass.simpleName}")
            val ok = when (converted) {
                is EmojiSetConvert.Converted.Ok -> converted
                is EmojiSetConvert.Converted.Refused -> return ImportResult.Refused(converted.reason)
                EmojiSetConvert.Converted.Stopped -> return ImportResult.Refused(EmojiGuide.STOPPED)
                EmojiSetConvert.Converted.Failed -> return ImportResult.Unreadable
            }
            return when (val kept = keepPicked(context, prefs, made, watch, pictures, free)) {
                is ImportResult.Done -> ImportResult.Done(kept.entry, kept.replaced, ok.report)
                else -> kept
            }
        } finally {
            made.delete()
        }
    }

    /** Why a set of [count] emoji under [id] cannot be kept, said before any picture is made; null when nothing stands in the way. */
    internal fun gateOf(context: Context, prefs: Prefs, id: String, count: Int, free: () -> Long): String? {
        val entries = EmojiSets.parseImported(prefs.emojiSets)
        val existing = entries.firstOrNull { it.id == id }
        if (existing != null && existing.version > 0 && fileOf(context, existing).canRead()) return storeSetReason(existing.name)
        if (existing == null && entries.size >= EmojiSets.MAX_IMPORTED) return importMessage(ImportResult.Full)
        return shortOf(2 * setBytes(count), free)?.reason
    }

    /** What a pick says to the person; the page and its preview shots both ask here, so they use the same words. */
    fun importMessage(result: ImportResult): String = when (result) {
        is ImportResult.Done -> if (result.replaced) "${result.entry.name} updated." else "${result.entry.name} added to your emoji sets."
        is ImportResult.Refused -> result.reason
        ImportResult.Unreadable -> "Couldn't import that file."
        ImportResult.Full -> "You can keep ${EmojiSets.MAX_IMPORTED} emoji sets. Remove one first."
    }

    /** The refusal for a pick whose id is a set the store gave. */
    internal fun storeSetReason(name: String): String = "$name is already in your emoji sets from the store. Remove it first to import this file."

    /** Checks [src] once, decodes a sample of it, then keeps it once [commit] agrees; [expectedId] is the store entry's id, which the file must carry too. */
    fun importFile(
        context: Context,
        prefs: Prefs,
        src: File,
        version: Int = 0,
        expectedId: String? = null,
        pictures: Pictures = AndroidPictures,
        commit: () -> Boolean = { true },
    ): ImportResult {
        val manifest = when (val checked = EmojiSetFile.check(src)) {
            is EmojiSetFile.Checked.Refused -> return ImportResult.Refused(checked.reason)
            is EmojiSetFile.Checked.Ok -> checked.manifest
        }
        if (expectedId != null && manifest.id != expectedId) return ImportResult.Refused("That file is not the set the store listed.")
        sampleProblem(src, pictures)?.let { return it }
        if (!commit()) return ImportResult.Refused(EmojiGuide.STOPPED)
        return synchronized(importLock) { keep(context, prefs, src, manifest, version) }
    }

    /** The preview and a sample of the pictures at both sizes must decode to the size their headers state; null when they do. */
    private fun sampleProblem(src: File, pictures: Pictures): ImportResult? {
        val archive = (EmojiSetFile.open(src) as? EmojiSetFile.Open.Ok)?.archive ?: return ImportResult.Unreadable
        return archive.use { a ->
            val preview = a.preview() ?: return@use ImportResult.Unreadable
            if (pictures.decode(preview) != EmojiSetFile.webpSize(preview)) return@use ImportResult.Refused(UNREADABLE_PICTURE)
            for (sequence in sampleOf(a.sequences)) {
                for (size in listOf(EmojiSetFile.SMALL, EmojiSetFile.LARGE)) {
                    val bytes = a.read(size, sequence) ?: return@use ImportResult.Unreadable
                    if (pictures.decode(bytes) != EmojiSetFile.webpSize(bytes)) return@use ImportResult.Refused(UNREADABLE_PICTURE)
                }
            }
            null
        }
    }

    private fun keep(context: Context, prefs: Prefs, src: File, manifest: EmojiSetFile.Manifest, version: Int): ImportResult {
        val entries = EmojiSets.parseImported(prefs.emojiSets)
        val existing = entries.firstOrNull { it.id == manifest.id }
        // A pick never replaces a store set the page lists; one whose file is gone lists nowhere and has nothing to Remove.
        if (version == 0 && existing != null && existing.version > 0 && fileOf(context, existing).canRead()) return ImportResult.Refused(storeSetReason(existing.name))
        if (existing == null && entries.size >= EmojiSets.MAX_IMPORTED) return ImportResult.Full
        val entry = EmojiSets.Imported(manifest.id, manifest.name, nextStamp(prefs.emojiSetSeq, entries, highestOnDisk(dir(context))), version)
        val target = fileOf(context, entry)
        val staged = runCatching {
            target.parentFile!!.mkdirs()
            val part = File(target.parentFile, "${target.name}.part")
            try {
                src.copyTo(part, overwrite = true)
                Files.move(part.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
            } finally {
                part.delete()
            }
        }.onFailure { Log.w(TAG, "keep copy failed for '${manifest.id}'", it) }.isSuccess
        if (!staged) return ImportResult.Unreadable
        // Counter before the list: a crash between the two loses an entry, the other order could hand a stamp out twice.
        prefs.emojiSetSeq = entry.stamp
        prefs.emojiSets = EmojiSets.serializeImported(entries.filter { it.id != manifest.id } + entry)
        // The list names the new file, so the old bytes can go.
        existing?.let { fileOf(context, it).delete() }
        // A set replaced under its own id owes WhatsApp a restart, as a new choice does.
        if (prefs.emojiSet == entry.id) prefs.emojiSet = entry.id
        Log.i(TAG, "kept '${entry.id}' as ${entry.file} (replaced=${existing != null})")
        return ImportResult.Done(entry, existing != null)
    }

    /** Takes an entry and its file out; a chosen set also puts the choice back to WhatsApp's own. True when it was the chosen one. */
    fun remove(context: Context, prefs: Prefs, entry: EmojiSets.Imported): Boolean = synchronized(importLock) {
        val entries = EmojiSets.parseImported(prefs.emojiSets)
        prefs.emojiSets = EmojiSets.serializeImported(entries.filter { it.id != entry.id })
        // The page may hold an older copy of the entry than the list does, and both files are this set's.
        (entries.filter { it.id == entry.id } + entry).forEach { fileOf(context, it).delete() }
        val wasChosen = prefs.emojiSet == entry.id
        if (wasChosen) prefs.emojiSet = EmojiSets.DEFAULT
        Log.i(TAG, "removed '${entry.id}' (chosen=$wasChosen)")
        wasChosen
    }

    /** The set's strip of emoji for the picker, halved while it still fills a box of [width] by [height] pixels; null when it has none or it will not decode. */
    fun preview(context: Context, entry: EmojiSets.Imported, width: Int, height: Int): Bitmap? = runCatching {
        val archive = (EmojiSetFile.open(fileOf(context, entry)) as? EmojiSetFile.Open.Ok)?.archive ?: return@runCatching null
        archive.use { a ->
            val bytes = a.preview() ?: return@use null
            val size = EmojiSetFile.webpSize(bytes) ?: return@use null
            val options = BitmapFactory.Options().apply { inSampleSize = maxOf(sampleSize(size.width, width), sampleSize(size.height, height)) }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        }
    }.getOrNull()

    /** The power of two to shrink a picture [wide] pixels across by, keeping it at least [wanted] across. */
    internal fun sampleSize(wide: Int, wanted: Int): Int {
        var sample = 1
        while (wanted > 0 && wide / (sample * 2) >= wanted) sample *= 2
        return sample
    }

    /** The set's notice and licence texts; null when its file will not open or holds no text for either. */
    fun credits(context: Context, entry: EmojiSets.Imported): Credits? {
        val archive = (EmojiSetFile.open(fileOf(context, entry)) as? EmojiSetFile.Open.Ok)?.archive ?: return null
        return archive.use { a ->
            val notice = a.text(EmojiSetFile.ENTRY_NOTICE) ?: return@use null
            val licence = a.text(EmojiSetFile.ENTRY_LICENCE) ?: return@use null
            val m = a.manifest
            Credits(m.name, m.author, m.licence, notice.trim(), licence.trim())
        }
    }
}
