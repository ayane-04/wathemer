// The store as the screen sees it: one catalogue per process, the check and the downloads behind it, off the main thread.
package com.wathemer.app.store

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import com.wathemer.app.settings.prefs.Prefs
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

object StoreSession {

    private const val TAG = "WaThemer.Store"

    /** The list on screen and what the last check said about it. */
    data class View(val loaded: StoreRepository.Loaded?, val status: Status)

    sealed interface Status {
        data object Idle : Status
        data object Checking : Status
        data object NewerSchema : Status
        data object NotAvailable : Status
        data object Busy : Status
        data object Unreachable : Status
        data object Unverified : Status
    }

    sealed interface Download {
        data class Running(val received: Long, val size: Long) : Download
        /** Waits here until the screen has said what happened. */
        data class Finished(val item: StoreItem, val result: StoreInstall.Result) : Download
    }

    // Process-wide, so leaving the screen and coming back finds the list and the downloads where they were.
    val view = mutableStateOf(View(null, Status.Idle))

    /** By StoreItem.key, kind and id, so two kinds can share an id. */
    val downloads = mutableStateMapOf<String, Download>()

    private val jobs = ConcurrentHashMap<String, StoreJob>()
    private val shas = ConcurrentHashMap<String, String>()
    // Downloads the system cut off, by key; the caller's Prefs is not kept, so no screen outlives its download.
    private val paused = ConcurrentHashMap<String, StoreItem>()
    private val main = Handler(Looper.getMainLooper())
    private val checking = AtomicBoolean(false)
    private val loading = AtomicBoolean(false)
    private val watching = AtomicInteger(0)
    private val tidied = AtomicBoolean(false)
    private val worker = Executors.newCachedThreadPool { r -> Thread(r, "wathemer-store") }
    private val realHttp by lazy { StoreConfig.http() }
    @Volatile
    private var testHttp: StoreHttp? = null
    private val http: StoreHttp get() = testHttp ?: realHttp

    /** Sends every request through [client] until called with null; for checks that run against a local server. */
    @VisibleForTesting
    internal fun useHttp(client: StoreHttp?) {
        testHttp = client
    }

    /** The screen came up: the cached list at once, then the site when that list is stale or missing. */
    fun open(context: Context) {
        val app = context.applicationContext
        val shown = view.value.loaded
        if (shown != null) {
            if (!StoreRepository.isFresh(shown, System.currentTimeMillis())) refresh(app)
            return
        }
        if (!loading.compareAndSet(false, true)) return
        worker.execute {
            val cached = runCatching { StoreRepository.cached(app, StoreConfig.TARGET) }
                .onFailure { Log.w(TAG, "cached catalogue unreadable: $it") }.getOrNull()
            main.post {
                loading.set(false)
                if (view.value.loaded == null && cached != null) view.value = view.value.copy(loaded = cached)
                if (cached == null || !StoreRepository.isFresh(cached, System.currentTimeMillis())) refresh(app) else tidyOnce(app)
            }
        }
    }

    fun refresh(context: Context) {
        val app = context.applicationContext
        if (!checking.compareAndSet(false, true)) return
        view.value = view.value.copy(status = Status.Checking)
        worker.execute {
            val result = runCatching { StoreRepository.refresh(app, StoreConfig.TARGET, http, System.currentTimeMillis()) }
                .getOrElse { StoreRepository.Refreshed.Unreachable(it.javaClass.simpleName) }
            main.post {
                checking.set(false)
                val shown = view.value.loaded
                view.value = when (result) {
                    is StoreRepository.Refreshed.Ok -> View(result.loaded, Status.Idle)
                    StoreRepository.Refreshed.NewerSchema -> View(shown, Status.NewerSchema)
                    StoreRepository.Refreshed.NotAvailable -> View(shown, Status.NotAvailable)
                    is StoreRepository.Refreshed.Busy -> View(shown, Status.Busy)
                    is StoreRepository.Refreshed.Unreachable -> View(shown, Status.Unreachable)
                    is StoreRepository.Refreshed.Unverified -> View(shown, Status.Unverified)
                }
                if (result !is StoreRepository.Refreshed.Ok) Log.w(TAG, "catalogue check: $result")
                tidyOnce(app)
            }
        }
    }

    /** Get or Update; a second tap while one runs does nothing. [prefs] is only for the kind whose install writes a setting. */
    fun get(context: Context, item: StoreItem, prefs: Prefs) {
        val app = context.applicationContext
        val key = item.key
        val job = StoreJob()
        if (jobs.putIfAbsent(key, job) != null) return
        // Two entries with the very same file would share one part on disk.
        if (shas.putIfAbsent(item.fileSha256, key) != null) {
            jobs.remove(key)
            return
        }
        paused.remove(key)
        downloads[key] = Download.Running(0L, item.fileSize)
        worker.execute {
            var shownAt = 0L
            var shownPercent = -1
            val progress = { received: Long ->
                val percent = (received * 100 / item.fileSize).toInt()
                val now = SystemClock.uptimeMillis()
                // Each percent at most, and no more than four times a second: a tick redraws one tile, not the grid.
                if (percent != shownPercent && now - shownAt >= 250) {
                    shownPercent = percent
                    shownAt = now
                    main.post { if (jobs[key] === job) downloads[key] = Download.Running(received, item.fileSize) }
                }
            }
            val result = runCatching {
                when (item) {
                    is StoreTheme -> StoreInstall.get(app, item, http, job, progress)
                    is StorePack -> StorePackInstall.get(app, prefs, item, http, job, progress)
                    is StoreWallpaper -> StoreInstall.getWallpaper(app, item, http, job, progress)
                    is StoreEmoji -> StoreEmojiInstall.get(app, prefs, item, http, job, progress)
                }
            }.getOrElse { StoreInstall.Result.Failed(it.javaClass.simpleName) }
            main.post { finish(app, item, job, result) }
        }
    }

    // On the worker, never the main thread: closing a connection is socket work too.
    fun cancel(key: String) {
        val job = jobs[key] ?: return
        worker.execute { job.cancel() }
    }

    /** The screen has shown what happened to [key]. */
    fun consume(key: String) {
        if (downloads[key] is Download.Finished) downloads.remove(key)
    }

    /** Counts the store screens on display; a result nobody is there to see becomes a toast. */
    fun watch(on: Boolean) {
        if (on) watching.incrementAndGet() else watching.decrementAndGet()
    }

    /** Back in the app: downloads the system cut off while it was away pick up where they stopped, with the live [prefs]. */
    fun resumePaused(context: Context, prefs: Prefs) {
        for (item in paused.values.toList()) get(context, item, prefs)
    }

    /** What to tell the user about [result], on the store screen or, when [onScreen] is false, in a toast; null for nothing. */
    fun messageFor(item: StoreItem, result: StoreInstall.Result, onScreen: Boolean): String? = when (result) {
        is StoreInstall.Result.Added -> "${item.name} added to your themes."
        is StoreInstall.Result.PackAdded -> if (result.replaced) "${item.name} updated." else "${item.name} added to your icon packs."
        is StoreInstall.Result.WallpaperSaved -> if (result.replaced) "${item.name} updated." else "${item.name} saved."
        is StoreInstall.Result.EmojiAdded -> if (result.replaced) "${item.name} updated." else "${item.name} added to your emoji sets."
        StoreInstall.Result.AlreadySaved -> when (item.kind) {
            StoreKind.THEME -> "${item.name} is already in your themes."
            StoreKind.PACK -> "${item.name} is already in your icon packs."
            StoreKind.WALLPAPER -> "${item.name} is already saved."
            StoreKind.EMOJI -> "${item.name} is already in your emoji sets."
        }
        StoreInstall.Result.NeedsNewerApp -> "${item.name} needs a newer WaThemer."
        StoreInstall.Result.NoSpace -> "Not enough free space for ${item.name}."
        StoreInstall.Result.Missing -> "${item.name} is no longer in the store."
        is StoreInstall.Result.Busy -> "Store busy. Try again in a few minutes."
        StoreInstall.Result.Interrupted ->
            if (onScreen) "Download stopped. Tap Get to resume."
            else "${item.name}: download paused, resumes when you're back."
        StoreInstall.Result.Cancelled -> null
        is StoreInstall.Result.Refused -> result.reason
        is StoreInstall.Result.Failed -> "Couldn't download ${item.name}."
    }

    private fun finish(app: Context, item: StoreItem, job: StoreJob, result: StoreInstall.Result) {
        val key = item.key
        if (jobs[key] !== job) return
        jobs.remove(key)
        shas.remove(item.fileSha256)
        if (result is StoreInstall.Result.Interrupted) paused[key] = item
        if (result is StoreInstall.Result.Failed) Log.w(TAG, "get $key v${item.version}: ${result.reason}")
        if (watching.get() > 0) {
            downloads[key] = Download.Finished(item, result)
        } else {
            downloads.remove(key)
            messageFor(item, result, onScreen = false)?.let { Toast.makeText(app, it, Toast.LENGTH_SHORT).show() }
        }
    }

    /** Once per process, after the first list: leftovers no catalogue names, and the library's own. */
    private fun tidyOnce(app: Context) {
        val index = view.value.loaded?.index ?: return
        if (!tidied.compareAndSet(false, true)) return
        val busy = index.items.filter { it.key in jobs.keys }.mapTo(HashSet()) { it.fileSha256 }
        worker.execute {
            runCatching { StoreFiles.tidy(app, index, busy, System.currentTimeMillis()) }
                .onFailure { Log.w(TAG, "tidy failed: $it") }
        }
    }
}
