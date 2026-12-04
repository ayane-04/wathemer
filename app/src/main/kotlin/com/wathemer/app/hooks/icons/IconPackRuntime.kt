// Which icon pack this process draws with, chosen once: an imported file, read in the main process only.
package com.wathemer.app.hooks.icons

import android.app.Application
import android.net.Uri
import android.os.Process
import android.os.SystemClock
import com.wathemer.app.BuildConfig
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.ModulePrefs
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.util.IconBalance
import com.wathemer.app.util.IconPacks
import de.robv.android.xposed.XposedBridge
import java.io.File
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import kotlin.math.max

internal object IconPackRuntime {

    private const val TAG = "WaThemer.IconPack"
    private const val HOOK = "icons/pack"
    private const val PICTURES_HOOK = "icons/pictures"
    private const val CACHE_PREFIX = "wt_iconpack_"

    /** The process of WhatsApp's UPI library, which shows none of these icons and gets nothing from this. */
    private const val NPCI_SUFFIX = ":npci"

    /** How long the first consumer waits for an imported pack still decoding; past it this process keeps WhatsApp's own icons. */
    private const val WAIT_MS = 700L

    /** How long a background thread waits for an imported pack to decode. */
    private const val AWAIT_S = 60L

    private val xprefs: ModulePrefs.WtPrefs by lazy { ModulePrefs.open() }

    /** One thread: a provider copy and a decode are both bulk work. */
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "wathemer-iconpack").apply { isDaemon = true } }

    /** The tab bar's glyphs first, since they are the first on screen, then the rest of the shipped ones. */
    private val WARM_ORDER = (IconPacks.TAB_SLOTS + IconPacks.TAB_SLOTS.map { IconPacks.selectedOf(it) } + IconPacks.SHIPPED).distinct()

    @Volatile private var started = false
    @Volatile private var ready: IconPack? = null
    private var pending: Future<IconPack?>? = null
    private var waited = false
    private var said = false

    /** Reads the choice and opens an imported pack; Default does nothing at all. Safe to call again. */
    @Synchronized
    fun begin(app: Application) {
        if (started) return
        started = true
        runCatching { start(app) }.onFailure { HookLog.fail(HOOK, it) }
    }

    private fun start(app: Application) {
        val process = Application.getProcessName()
        if (process.endsWith(NPCI_SUFFIX)) return
        val main = process == app.packageName
        xprefs.reload()
        val chosen = IconPacks.choice(xprefs.getString(Prefs.KEY_ICON_PACK, null), xprefs.getBoolean(Prefs.KEY_IOS_ICON_PACK, false))
        if (chosen.isEmpty()) {
            HookLog.skip(HOOK, "WhatsApp's own icons")
            return
        }
        if (!main) {
            HookLog.skip(HOOK, "an imported pack is only read in the main process")
            return
        }
        val density = app.resources.displayMetrics.density
        val tabPercent = sizeOf(Prefs.KEY_ICON_SIZE_TAB)
        val appPercent = sizeOf(Prefs.KEY_ICON_SIZE_APP)
        val entry = IconPacks.parseImported(xprefs.getString(Prefs.KEY_ICON_PACKS, "")).firstOrNull { it.id == chosen }
        if (entry == null) {
            HookLog.skip(HOOK, "pack $chosen is not imported, so WhatsApp's own icons stay")
            return
        }
        val copy = File(app.filesDir, CACHE_PREFIX + entry.stamp)
        if (copy.canRead() && copy.length() > 0) {
            // A copy already in WhatsApp's own folder opens in milliseconds, so the pack is here before anything draws.
            ready = loadImported(app, entry, density, tabPercent, appPercent)?.also { warmLater(it) }
        } else {
            pending = worker.submit(Callable {
                loadImported(app, entry, density, tabPercent, appPercent)?.also {
                    ready = it
                    warmLater(it)
                }
            })
        }
        if (ready == null && pending == null) return
        HookLog.arm(HOOK, "imported ${entry.id}, navbar $tabPercent%, app icons $appPercent%")
        IconCoverage.install(app)
    }

    /** A stored size, or the default when the store holds none or one of the wrong type. */
    private fun sizeOf(key: String): Int =
        runCatching { IconBalance.clampSize(xprefs.getInt(key, IconBalance.SIZE_DEFAULT)) }.getOrDefault(IconBalance.SIZE_DEFAULT)

    /** Arms the pictures line before queueing, so a worker that never runs shows in the ledger as a miss. */
    private fun warmLater(pack: IconPack) {
        HookLog.arm(PICTURES_HOOK, "queued")
        worker.execute { warmPictures(pack) }
    }

    /** Decodes a pack's shipped pictures, the tab bar's first, and says in one ledger line what that cost and how many a draw had already taken. */
    private fun warmPictures(pack: IconPack) {
        runCatching {
            val started = SystemClock.elapsedRealtime()
            var decoded = 0
            var drawn = 0
            val broken = ArrayList<String>()
            var slowest = 0L
            for (key in WARM_ORDER) {
                // A key the pack has no glyph for is nothing to decode, and no draw took it either.
                if (!pack.owns(key)) continue
                val took = pack.warm(key)
                when {
                    took < 0L -> broken += key
                    took == 0L -> drawn++
                    else -> {
                        decoded++
                        slowest = max(slowest, took)
                    }
                }
            }
            val ms = SystemClock.elapsedRealtime() - started
            HookLog.hit(
                PICTURES_HOOK,
                String.format(Locale.ROOT, "%d pictures decoded off the main thread in %d ms, slowest %.1f ms, %d already taken by a draw", decoded, ms, slowest / 1e6, drawn) +
                    if (broken.isEmpty()) "" else ", ${broken.size} would not decode: ${broken.joinToString()}",
            )
        }.onFailure { HookLog.fail(PICTURES_HOOK, it) }
    }

    /** The chosen pack, or null for Default or when it could not load; an imported pack is waited for once, up to [WAIT_MS]. */
    fun pack(app: Application): IconPack? {
        if (!started) begin(app)
        val job: Future<IconPack?>
        val wait: Long
        synchronized(this) {
            ready?.let { return it }
            job = pending ?: return null
            // Only the main process waits: its first frame is the one a user sees, and side processes need no icons early.
            wait = if (waited || Application.getProcessName() != app.packageName) 0L else WAIT_MS
            waited = true
        }
        if (wait == 0L && !job.isDone) return null
        val got = try {
            job.get(wait, TimeUnit.MILLISECONDS)
        } catch (e: java.util.concurrent.TimeoutException) {
            if (wait > 0L) HookLog.skip(HOOK, "the imported pack was not ready in ${wait}ms, so WhatsApp's own icons stay")
            return null
        } catch (e: Exception) {
            HookLog.fail(HOOK, e)
            synchronized(this) { pending = null }
            return null
        }
        synchronized(this) {
            pending = null
            ready = got
        }
        return got
    }

    /** The chosen pack if it is ready, never waiting; a decode that finished since the last ask is picked up here. */
    fun peek(): IconPack? {
        ready?.let { return it }
        val job = synchronized(this) { pending } ?: return null
        if (!job.isDone) return null
        return synchronized(this) {
            if (ready == null) ready = runCatching { job.get() }.getOrNull()
            pending = null
            ready
        }
    }

    /** For a background thread: the pack once it is ready, waiting for an imported decode; null when it never loads. */
    fun await(): IconPack? {
        ready?.let { return it }
        val job = synchronized(this) { pending } ?: return null
        runCatching { job.get(AWAIT_S, TimeUnit.SECONDS) }
        return peek()
    }

    /** Logs once how many keys [pack] has, since a key it lacks shows only WhatsApp's own glyph and nothing else on screen says so. */
    fun announce(pack: IconPack) {
        synchronized(this) {
            if (said) return
            said = true
        }
        val keys = IconPacks.SLOTS + IconPacks.TWIN_SLOTS.map { IconPacks.selectedOf(it) }
        val missing = keys.filterNot { pack.owns(it) }
        HookLog.hit(HOOK, "${pack.id}: ${keys.size - missing.size} of ${keys.size} glyphs" + if (missing.isEmpty()) "" else ", ${missing.size} without")
    }

    private fun loadImported(app: Application, entry: IconPacks.Imported, density: Float, tabPercent: Int, appPercent: Int): IconPack? = try {
        val file = fetch(app, entry)
        if (file == null) {
            HookLog.skip(HOOK, "pack ${entry.id} could not be fetched from the settings app")
            null
        } else {
            val opened = PackLoader.open(file, density, tabPercent, appPercent) { problem -> XposedBridge.log("$TAG: ${entry.id}: $problem") }
            when (opened) {
                is PackLoader.Opened.Refused -> {
                    HookLog.skip(HOOK, "pack ${entry.id}: ${opened.reason}")
                    null
                }
                is PackLoader.Opened.Ok -> {
                    val pack = opened.pack
                    val problems = pack.manifest.problems
                    if (problems.isNotEmpty()) XposedBridge.log("$TAG: ${entry.id}: ${problems.size} icon(s) left out, first: ${problems.first()}")
                    // No tab slot is in the coverage table, so only the app icon size can make a copy differ.
                    val zoomed = appPercent != IconBalance.SIZE_DEFAULT
                    IconPack(entry.id, find = { key -> pack.source(key) }, exists = { key -> pack.owns(key) }, copiesMatter = zoomed || pack.manifest.slots.values.any { it.colour })
                }
            }
        }
    } catch (t: Throwable) {
        HookLog.fail(HOOK, t)
        null
    }

    /** WhatsApp's own copy of the pack, fetched once from the settings app's provider; a stamp never changes bytes, so a copy that is there is right. */
    private fun fetch(app: Application, entry: IconPacks.Imported): File? {
        val cache = File(app.filesDir, CACHE_PREFIX + entry.stamp)
        if (cache.canRead() && cache.length() > 0) return cache
        val uri = Uri.parse("content://${BuildConfig.APPLICATION_ID}.iconpacks/${entry.file}")
        // The pid in the name: every WhatsApp process runs this module, and two could race one target.
        val part = File(app.filesDir, "${cache.name}.part${Process.myPid()}")
        return runCatching {
            app.contentResolver.openInputStream(uri)!!.use { input -> part.outputStream().use { out -> input.copyTo(out) } }
            if (!part.renameTo(cache)) {
                cache.delete()
                check(part.renameTo(cache))
            }
            prune(app, cache.name)
            cache
        }.onFailure {
            part.delete()
            XposedBridge.log("$TAG: fetch of ${entry.file} failed: $it")
        }.getOrNull()
    }

    /** Drops the copies of packs that were replaced or removed; the one in use and any being written stay. */
    private fun prune(app: Application, keep: String) {
        app.filesDir.listFiles()?.forEach { f ->
            val n = f.name
            if (n.startsWith(CACHE_PREFIX) && n != keep && !n.contains(".part")) f.delete()
        }
    }
}
