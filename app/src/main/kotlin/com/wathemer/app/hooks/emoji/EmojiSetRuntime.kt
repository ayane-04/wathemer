// The chosen emoji set inside WhatsApp's main process: its copy, its map and a fresh picture for each hook that asks.
package com.wathemer.app.hooks.emoji

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Process
import android.os.SystemClock
import com.wathemer.app.BuildConfig
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.util.EmojiHostFiles
import com.wathemer.app.util.EmojiMap
import com.wathemer.app.util.EmojiMapFile
import com.wathemer.app.util.EmojiSetFile
import com.wathemer.app.util.EmojiSets
import com.wathemer.app.util.EmojiZoom
import com.wathemer.app.util.SharedDeadline
import java.io.File
import java.io.FileNotFoundException
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.util.Collections
import java.util.Locale
import java.util.WeakHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

internal object EmojiSetRuntime {

    private const val SET = "emoji/set"
    private const val COPY = "emoji/copy"
    private const val MAP = "emoji/map"
    private const val WAIT = "emoji/wait"
    private const val PICTURE = "emoji/picture"
    private const val PRUNE = "emoji/prune"
    private const val DECODE = "emoji/decode"
    private const val STOCK = "emoji/stock"
    private const val ANIMATED_LOOKUP = "emoji/animated/lookup"
    private const val INK = "emoji/size/ink"

    /** How long the hooks wait, all of them together, for a set still being copied or mapped, from the first emoji WhatsApp asks for. */
    private const val WAIT_MS = 700L

    /** A set that keeps failing switches itself off, so a bad file costs a few emoji and never every one. */
    private const val MAX_FAILURES = 5

    private val DECODE_MARKS = intArrayOf(50, 500)
    private val STOCK_MARKS = intArrayOf(10, 100)

    /** WhatsApp's own lookup, reached by reflection: the walker made from text, the lookup, the decoder, the id list's numbers and the ids method for the swaps. */
    class Lookup(val walker: Constructor<*>, val lookup: Method, val decode: Method, val pictures: Field, val ids: Method?)

    /** A set the hooks can draw from: the reader on WhatsApp's copy, the map, and each picture's ink once a size has asked for it. */
    class Live(val reader: EmojiSetFile.Reader, val map: EmojiMapFile.Map, val table: EmojiMap.Table, val shapes: LongArray = LongArray(map.entries))

    /** What changes WhatsApp's picture numbers: its version and the base APK, which an update replaces even when the version stays. */
    private class Host(val versionCode: Long, val apkSize: Long, val apkTime: Long)

    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "wathemer-emoji").apply { isDaemon = true } }

    private val started = AtomicBoolean(false)
    @Volatile private var live: Live? = null
    @Volatile private var dead = false
    @Volatile private var chosen = false
    private val ready = CountDownLatch(1)
    private val deadline = SharedDeadline(TimeUnit.MILLISECONDS.toNanos(WAIT_MS))
    private val waitSaid = AtomicBoolean(false)
    private val failures = AtomicInteger(0)

    @Volatile private var lookup: Lookup? = null
    private val lookupKnown = CountDownLatch(1)
    private val askedOnce = AtomicBoolean(false)
    @Volatile private var loader: Any? = null
    private val asked = CountDownLatch(1)
    private val animatedFailed = AtomicBoolean(false)
    private val inkFailed = AtomicBoolean(false)

    private val decodeCount = arrayOf(AtomicInteger(), AtomicInteger())
    private val decodeNanos = arrayOf(AtomicLong(), AtomicLong())
    private val decodeSlowest = arrayOf(AtomicLong(), AtomicLong())
    private val stockCount = AtomicInteger()
    private val stockNanos = AtomicLong()
    private val stockSlowest = AtomicLong()

    /** Every bitmap the hooks handed WhatsApp, and every copy WhatsApp made of one, with its entry until a size measures its ink. */
    private val marks: MutableMap<Bitmap, Long> = Collections.synchronizedMap(WeakHashMap())

    /** Whether a set is chosen and has not been switched off; the animated hook reads it. */
    val active: Boolean get() = chosen && !dead

    /** Whether the first emoji has been asked for, so a hook stops reading its loader. */
    val wasAsked: Boolean get() = askedOnce.get()

    /** Tidies WhatsApp's files and, for a chosen set, copies and opens it on a worker; the calling thread does nothing here. Once per process. */
    fun begin(app: Application, entry: EmojiSets.Imported?, storeRead: Boolean) {
        if (!started.compareAndSet(false, true)) return
        chosen = entry != null
        if (entry == null && !storeRead) return
        worker.execute {
            try {
                if (entry == null) prune(app.filesDir, 0) else prepare(app, entry)
            } catch (t: Throwable) {
                HookLog.fail(SET, t)
                giveUp()
            }
        }
    }

    /** The lookup the resolver found, or null; the map build waits for this, so the resolver always calls it. */
    fun attach(found: Lookup?) {
        lookup = found
        lookupKnown.countDown()
    }

    /** For a start where no hook could be placed: the worker stops waiting for an emoji that no hook would report. */
    fun stop() {
        giveUp()
        asked.countDown()
    }

    /** Called by the hooks until the first emoji: WhatsApp's loader is live from here, so its lookup is safe to call. */
    fun ask(fromLoader: Any?) {
        if (!askedOnce.compareAndSet(false, true)) return
        loader = fromLoader
        asked.countDown()
    }

    /** The set, waited for under one deadline that starts at the first emoji; null once it has passed or the set is off. */
    fun live(): Live? {
        if (dead) return null
        live?.let { return it }
        val left = deadline.left()
        if (left > 0L) {
            try {
                ready.await(left, TimeUnit.NANOSECONDS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
        if (dead) return null
        live?.let { return it }
        if (waitSaid.compareAndSet(false, true)) {
            HookLog.skip(WAIT, "the set was not ready $WAIT_MS ms after the first emoji, so WhatsApp's own pictures show for what is asked until it is")
        }
        return null
    }

    /** True to keep WhatsApp's still picture of [text], false to let its animation play, null while the set cannot answer yet; it never waits. */
    fun keepsStill(text: String?): Boolean? {
        val set = live ?: return null
        val lk = lookup ?: return null
        // WhatsApp's lookup is only called once its loader is live, as the map build does.
        if (!askedOnce.get()) return null
        return try {
            EmojiMap.keepsStill(text, set.table) { points -> find(lk, points) }
        } catch (t: Throwable) {
            if (animatedFailed.compareAndSet(false, true)) HookLog.fail(ANIMATED_LOOKUP, t)
            null
        }
    }

    /** Whether the set draws the emoji [text]; false while it cannot answer yet, and it never waits. */
    fun draws(text: String?): Boolean {
        if (dead) return false
        val set = live ?: return false
        val lk = lookup ?: return false
        if (!askedOnce.get()) return false
        return try {
            EmojiMap.draws(text, set.table) { points -> find(lk, points) }
        } catch (t: Throwable) {
            false
        }
    }

    /** A new bitmap for every call, since WhatsApp may recycle what it is handed; null lets WhatsApp's own picture show. */
    fun picture(set: Live, entry: Int, size: Int): Bitmap? {
        val map = set.map
        if (entry < 0 || entry >= map.entries) return null
        val small = size == EmojiSetFile.SMALL
        val offset = if (small) map.smallOffsets[entry] else map.largeOffsets[entry]
        val length = if (small) map.smallLengths[entry] else map.largeLengths[entry]
        val began = SystemClock.elapsedRealtimeNanos()
        val bytes = set.reader.read(offset.toLong(), length)
        if (bytes == null) {
            failed("a picture could not be read from WhatsApp's copy")
            return null
        }
        val options = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = true
        }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        if (bitmap == null || bitmap.width != size || bitmap.height != size) {
            bitmap?.recycle()
            failed("a picture did not decode at $size px")
            return null
        }
        timed(if (small) 0 else 1, size, SystemClock.elapsedRealtimeNanos() - began)
        marks[bitmap] = EmojiZoom.entryMark(entry)
        return bitmap
    }

    /** The ink of a bitmap a hook handed WhatsApp, or of WhatsApp's copy of one, measured the first time a size asks; [EmojiZoom.NONE] for any other. */
    fun shapeOf(bitmap: Bitmap): Long {
        val mark = marks[bitmap] ?: return EmojiZoom.NONE
        if (!EmojiZoom.isEntry(mark)) return mark
        val set = live ?: return EmojiZoom.NONE
        val shape = measured(set, EmojiZoom.entryOf(mark), bitmap)
        if (shape != EmojiZoom.NONE) marks[bitmap] = shape
        return shape
    }

    /** Names a copy WhatsApp made of one of the set's pictures, so it is known as the set's wherever it is drawn. */
    fun markCopy(copy: Bitmap, of: Bitmap) {
        val mark = marks[of] ?: return
        marks[copy] = mark
    }

    /** The entry's ink, measured once from the first of its bitmaps a size asks about; a throw costs only that picture's zoom, never the set. */
    private fun measured(set: Live, entry: Int, bitmap: Bitmap): Long {
        if (entry < 0 || entry >= set.shapes.size) return EmojiZoom.NONE
        val known = set.shapes[entry]
        if (known != EmojiZoom.NONE) return known
        if (bitmap.isRecycled) return EmojiZoom.NONE
        val side = bitmap.width
        if (side <= 0 || bitmap.height != side) return EmojiZoom.NONE
        return try {
            val pixels = IntArray(side * side)
            bitmap.getPixels(pixels, 0, side, 0, 0, side, side)
            EmojiZoom.shapeOf(pixels, side).also { set.shapes[entry] = it }
        } catch (t: Throwable) {
            if (inkFailed.compareAndSet(false, true)) HookLog.fail(INK, t)
            EmojiZoom.NONE
        }
    }

    /** A hook's throw counts against the set like a picture that will not decode. */
    fun failed(name: String, t: Throwable) {
        HookLog.fail(name, t)
        count()
    }

    /** One read of WhatsApp's own archive, timed by the archive hook so the log can set the set's decodes against it. */
    fun stockRead(nanos: Long) {
        val n = stockCount.incrementAndGet()
        stockNanos.addAndGet(nanos)
        raise(stockSlowest, nanos)
        if (n in STOCK_MARKS) {
            HookLog.hit("$STOCK/$n", "WhatsApp's own archive gave $n pictures: ${ms(stockNanos.get() / n)} each, slowest ${ms(stockSlowest.get())}")
        }
    }

    private fun failed(why: String) {
        HookLog.skip(PICTURE, why)
        count()
    }

    private fun count() {
        if (failures.incrementAndGet() == MAX_FAILURES) {
            giveUp()
            HookLog.skip(SET, "switched off after $MAX_FAILURES failures, so WhatsApp's own emoji show from here")
        }
    }

    private fun giveUp() {
        dead = true
        ready.countDown()
    }

    private fun publish(set: Live) {
        live = set
        ready.countDown()
    }

    // ── The copy and the map, on the worker ──

    private fun prepare(app: Application, entry: EmojiSets.Imported) {
        val dir = app.filesDir
        prune(dir, entry.stamp)
        val copy = File(dir, EmojiHostFiles.copyName(entry.stamp))
        val mapFile = File(dir, EmojiHostFiles.mapName(entry.stamp))
        val host = hostOf(app)
        if (host == null) {
            HookLog.skip(MAP, "WhatsApp's own build could not be read, so the set is not used")
            return giveUp()
        }
        if (copy.isFile && copy.length() > 0L) {
            val began = SystemClock.elapsedRealtime()
            val key = keyOf(entry, host, copy.length())
            val kept = runCatching { EmojiMapFile.decode(mapFile.readBytes(), key) }.getOrNull()
            if (kept != null) {
                publish(Live(EmojiSetFile.Reader(copy), kept, kept.table()))
                HookLog.hit(MAP, "read in ${SystemClock.elapsedRealtime() - began} ms: ${counts(kept)}")
                followSwaps(mapFile, key, kept)
                return
            }
            if (mapFile.isFile) HookLog.skip(MAP, "the kept map was made for another WhatsApp build, set version, copy or format, or is damaged, so it is built again")
        }
        val archive = openCopy(app, entry, copy) ?: return giveUp()
        val made = try {
            buildMap(archive)
        } finally {
            archive.close()
        } ?: return giveUp()
        publish(Live(EmojiSetFile.Reader(copy), made.map, made.map.table()))
        val built = "built in ${made.ms} ms at the first emoji"
        if (made.throws > 0) {
            HookLog.hit(MAP, "$built, not kept, since WhatsApp's lookup threw for ${made.throws} names: ${counts(made.map)}")
            return
        }
        val kept = write(mapFile, keyOf(entry, host, copy.length()), made.map)
        HookLog.hit(MAP, "$built${if (kept) " and kept" else ", not kept"}: ${counts(made.map)}")
    }

    /** A map just built, how long WhatsApp's lookup took over the set, and how many names made it throw. */
    private class Made(val map: EmojiMapFile.Map, val ms: Long, val throws: Int)

    /** WhatsApp's copy opened and known to be the chosen set; a copy that is not is fetched again once. */
    private fun openCopy(app: Application, entry: EmojiSets.Imported, copy: File): EmojiSetFile.Archive? {
        var fetched = false
        if (copy.isFile && copy.length() > 0L) {
            // A fresh install of WaThemer hands stamps out from 1 again, so a copy kept from before can be another version of this set.
            val measured = runCatching { sourceLength(app, entry) }
            val length = measured.getOrNull()
            if (length == null) {
                HookLog.skip(COPY, "the settings app's file could not be measured (${measured.exceptionOrNull()}), so WhatsApp's copy is used as it is")
            } else if (length != copy.length()) {
                HookLog.skip(COPY, "WhatsApp's copy is ${copy.length()} bytes and the settings app's file $length, so it is copied again")
                drop(app, entry, copy)
            }
        }
        if (!(copy.isFile && copy.length() > 0L)) {
            if (!fetch(app, entry, copy)) return null
            fetched = true
        }
        while (true) {
            val problem = when (val opened = EmojiSetFile.open(copy)) {
                is EmojiSetFile.Open.Refused -> opened.reason
                is EmojiSetFile.Open.Ok -> {
                    if (opened.archive.manifest.id == entry.id) return opened.archive
                    opened.archive.close()
                    "it is set ${opened.archive.manifest.id}"
                }
            }
            drop(app, entry, copy)
            if (fetched) {
                HookLog.skip(COPY, "WhatsApp's copy is not the chosen set ($problem), so WhatsApp's own emoji stay")
                return null
            }
            HookLog.skip(COPY, "WhatsApp's copy is not the chosen set ($problem), so it is copied again")
            if (!fetch(app, entry, copy)) return null
            fetched = true
        }
    }

    /** The settings app's file of the set, as its provider serves it. */
    private fun sourceOf(entry: EmojiSets.Imported): Uri = Uri.parse("content://${BuildConfig.APPLICATION_ID}.emojisets/${EmojiSets.libraryFile(entry.stamp)}")

    /** The length of the settings app's file of the set, asked of its provider; throws when the provider cannot answer. */
    private fun sourceLength(app: Application, entry: EmojiSets.Imported): Long {
        val uri = sourceOf(entry)
        val fd = app.contentResolver.openFileDescriptor(uri, "r") ?: throw FileNotFoundException(uri.toString())
        val length = fd.use { it.statSize }
        check(length >= 0L) { "the provider gave no file" }
        return length
    }

    /** Deletes WhatsApp's copy of the set and the map made over it. */
    private fun drop(app: Application, entry: EmojiSets.Imported, copy: File) {
        copy.delete()
        File(app.filesDir, EmojiHostFiles.mapName(entry.stamp)).delete()
    }

    /** Copies the set from the settings app's provider into WhatsApp's folder, checks every entry once, and only then gives it its name. */
    private fun fetch(app: Application, entry: EmojiSets.Imported, copy: File): Boolean {
        val uri = sourceOf(entry)
        val part = File(copy.parentFile, EmojiHostFiles.partName(copy.name, Process.myPid()))
        val began = SystemClock.elapsedRealtime()
        try {
            val input = app.contentResolver.openInputStream(uri) ?: throw FileNotFoundException(uri.toString())
            input.use { i -> part.outputStream().use { o -> i.copyTo(o, 64 * 1024) } }
            val copied = SystemClock.elapsedRealtime()
            val problem = when (val checked = EmojiSetFile.check(part)) {
                is EmojiSetFile.Checked.Refused -> checked.reason
                is EmojiSetFile.Checked.Ok -> if (checked.manifest.id == entry.id) null else "it is set ${checked.manifest.id}"
            }
            if (problem != null) {
                HookLog.skip(COPY, "the settings app's file is not the chosen set ($problem), so WhatsApp's own emoji stay")
                return false
            }
            if (!part.renameTo(copy)) {
                copy.delete()
                check(part.renameTo(copy)) { "the copy could not be named" }
            }
            HookLog.hit(COPY, "copied ${copy.length() / 1024} KB in ${copied - began} ms and checked it in ${SystemClock.elapsedRealtime() - copied} ms")
            return true
        } catch (t: Throwable) {
            HookLog.fail(COPY, t)
            return false
        } finally {
            part.delete()
        }
    }

    /** The map through WhatsApp's own lookup at the first emoji it asks for, with how long it took and how many names made the lookup throw. */
    private fun buildMap(archive: EmojiSetFile.Archive): Made? {
        lookupKnown.await()
        val lk = lookup
        if (lk == null) {
            HookLog.skip(MAP, "WhatsApp's emoji lookup was not found, so the set cannot be mapped and WhatsApp's own emoji stay")
            return null
        }
        asked.await()
        if (dead) return null
        val began = SystemClock.elapsedRealtime()
        var threw: Throwable? = null
        var throws = 0
        val names = archive.sequences.map { EmojiSetFile.pointsOf(it) }
        val built = EmojiMap.build(names) { points ->
            try {
                find(lk, points)
            } catch (t: Throwable) {
                if (threw == null) threw = t
                throws++
                null
            }
        }
        threw?.let { HookLog.fail("$MAP/lookup", it) }
        val map = EmojiMapFile.of(built) { name, size -> archive.span(size, archive.sequences[name]) }
        if (map == null) {
            HookLog.skip(MAP, "a picture the map needs has no place in the copy, so the set is not used")
            return null
        }
        val swapped = swapsOf(map) ?: map
        if (swapped.singlePictures.isEmpty() && swapped.composedKeys.isEmpty()) {
            HookLog.skip(MAP, "WhatsApp knows none of the set's emoji, so nothing changes")
            return null
        }
        return Made(swapped, SystemClock.elapsedRealtime() - began, throws)
    }

    /** At a start that read the map from its file: asks WhatsApp again which pictures it swaps today, since server settings decide two of them. */
    private fun followSwaps(mapFile: File, key: EmojiMapFile.Key, kept: EmojiMapFile.Map) {
        lookupKnown.await()
        if (lookup?.ids == null) return
        asked.await()
        if (dead) return
        val now = swapsOf(kept) ?: return
        if (now.sameSwaps(kept.swapPictures, kept.swapEntries)) return
        val current = live ?: return
        publish(Live(current.reader, now, now.table(), current.shapes))
        val written = write(mapFile, key, now)
        HookLog.hit("$MAP/swaps", "WhatsApp swaps ${now.swapPictures.size} pictures now, ${kept.swapPictures.size} before${if (written) "" else "; the file keeps the old ones"}")
    }

    /** The map with the pictures WhatsApp draws in place of its own today; null when the ids method or the loader is not at hand. */
    private fun swapsOf(map: EmojiMapFile.Map): EmojiMapFile.Map? {
        val lk = lookup ?: return null
        val ids = lk.ids ?: return null
        val owner = loader ?: return null
        return try {
            val (pictures, entries) = EmojiMap.swaps(map.singlePictures, map.singleEntries, map.singleIds) { id ->
                ids.invoke(null, owner, null, id, true)?.let { lk.pictures.get(it) as? IntArray }
            }
            map.withSwaps(pictures, entries)
        } catch (t: Throwable) {
            HookLog.fail("$MAP/swaps", unwrap(t))
            null
        }
    }

    /** One name through WhatsApp's walker, its lookup asked for the whole sequence, and its decoder; null when WhatsApp does not know it. */
    private fun find(lk: Lookup, points: IntArray): EmojiMap.Found? {
        try {
            val walker = lk.walker.newInstance(String(points, 0, points.size))
            val id = lk.lookup.invoke(null, walker, true) as? Long ?: return null
            if (id <= 0L) return null
            val list = lk.decode.invoke(null, id) ?: return null
            val pictures = lk.pictures.get(list) as? IntArray ?: return null
            return EmojiMap.Found(id, pictures.copyOf())
        } catch (e: InvocationTargetException) {
            throw unwrap(e)
        }
    }

    // ── WhatsApp's files ──

    /** Drops the copies and maps of every set but the chosen one, so a set chosen away or removed gives its space back. */
    private fun prune(dir: File, keep: Int) {
        val names = dir.list() ?: return
        val now = System.currentTimeMillis()
        val gone = EmojiHostFiles.stale(names.toList(), keep) { now - File(dir, it).lastModified() }
        var freed = 0L
        var deleted = 0
        for (name in gone) {
            val f = File(dir, name)
            val size = f.length()
            if (f.delete()) {
                freed += size
                deleted++
            }
        }
        if (gone.isNotEmpty()) HookLog.hit(PRUNE, "$deleted of ${gone.size} files of sets not in use deleted, ${freed / 1024} KB")
    }

    private fun write(file: File, key: EmojiMapFile.Key, map: EmojiMapFile.Map): Boolean {
        val part = File(file.parentFile, EmojiHostFiles.partName(file.name, Process.myPid()))
        return try {
            part.writeBytes(EmojiMapFile.encode(key, map))
            if (!part.renameTo(file)) {
                file.delete()
                check(part.renameTo(file)) { "the map could not be named" }
            }
            true
        } catch (t: Throwable) {
            HookLog.fail("$MAP/write", t)
            false
        } finally {
            part.delete()
        }
    }

    private fun hostOf(app: Application): Host? = runCatching {
        val info = app.packageManager.getPackageInfo(app.packageName, 0)
        val apk = File(app.applicationInfo.sourceDir)
        Host(info.longVersionCode, apk.length(), apk.lastModified()).takeIf { it.apkSize > 0L }
    }.getOrNull()

    private fun keyOf(entry: EmojiSets.Imported, host: Host, copyLength: Long) =
        EmojiMapFile.Key(entry.stamp, entry.id, entry.version, host.versionCode, host.apkSize, host.apkTime, copyLength)

    private fun counts(map: EmojiMapFile.Map): String =
        "${map.singlePictures.size} one-picture, ${map.composedKeys.size} composed, ${map.swapPictures.size} swaps, " +
            "${map.unknown} names WhatsApp does not know, ${map.byFallback} found without U+FE0F, ${map.pieces} kept out as pieces"

    // ── Timing ──

    private fun timed(slot: Int, size: Int, nanos: Long) {
        val n = decodeCount[slot].incrementAndGet()
        decodeNanos[slot].addAndGet(nanos)
        raise(decodeSlowest[slot], nanos)
        if (n == 1) HookLog.hit("$DECODE/$size/1", "the first picture at $size px read and decoded in ${ms(nanos)}")
        if (n in DECODE_MARKS) {
            HookLog.hit("$DECODE/$size/$n", "$n pictures at $size px: ${ms(decodeNanos[slot].get() / n)} each, slowest ${ms(decodeSlowest[slot].get())}")
        }
    }

    private fun raise(slowest: AtomicLong, nanos: Long) {
        while (true) {
            val was = slowest.get()
            if (nanos <= was || slowest.compareAndSet(was, nanos)) return
        }
    }

    private fun ms(nanos: Long): String = String.format(Locale.ROOT, "%.2f ms", nanos / 1e6)

    private fun unwrap(t: Throwable): Throwable = (t as? InvocationTargetException)?.targetException ?: t
}
