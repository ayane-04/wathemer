// Per-chat wallpapers on the hook side: the map from the store, the provider road into WhatsApp's own files, what each chat
// shows, and a prefetch that starts inside the chat's onCreate so the image is decoded before the first frame.
package com.wathemer.app.hooks.wallpaper

import android.app.Activity
import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.view.View
import com.wathemer.app.BuildConfig
import com.wathemer.app.hooks.ActivityLifecycle
import com.wathemer.app.hooks.ChatThemes
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.ModulePrefs
import com.wathemer.app.hooks.ThemeHook
import com.wathemer.app.hooks.glass.GlassHook
import com.wathemer.app.hooks.glass.armed
import com.wathemer.app.settings.prefs.ChatWallpaperLibrary
import com.wathemer.app.settings.prefs.ChatWallpaperLibrary.ChatBackdrop
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.util.HostCopies
import de.robv.android.xposed.XposedBridge
import java.io.File
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

object ChatWallpapers {

    private const val TAG = "WaThemer.ChatWP"
    const val CONVERSATION = "com.whatsapp.Conversation"
    private const val CACHE_PREFIX = "wt_chatwp_"

    /** How long the first resume waits for a decode still in flight; past it the chat opens on the picture it falls back to. */
    private const val WAIT_MS = 400L

    /** A chat is never started over twice within this long. */
    private const val RESTART_GAP_MS = 5_000L

    /** A chat entry with its bitmap decoded, ready to inject. */
    class Prepared(val entry: ChatWallpaperLibrary.Entry, val bitmap: Bitmap)

    /** What one chat shows and the switch it was decided under, both fixed for the chat's life; [early] when taken in its create. */
    class Decision(val homeOnly: Boolean, val backdrop: ChatBackdrop, val early: Boolean, shared: ChatWallpaperLibrary.Entry? = null) {
        /** The chat screen wallpaper it took: fixed as a picture, with the Dim and Blur the chat last showed it at. */
        @Volatile var shared: ChatWallpaperLibrary.Entry? = shared

        /** Set once the chat has been told to start over, so a second resume cannot ask again. */
        @Volatile var restarted = false
    }

    /** Weak and synchronised: written in each chat's create, read by view hooks that ask from wherever they run. */
    private val decisions: MutableMap<Activity, Decision> = Collections.synchronizedMap(WeakHashMap())

    /** Set by the first chat that keeps WhatsApp's own look, so the per-view test costs nothing until one does. */
    @Volatile private var anyStock = false

    /** The chat last told to start over, and when: a backstop, so no chat can be rebuilt in a loop. */
    private var lastRestartJid: String? = null
    private var lastRestartAt = 0L

    private val xprefs: ModulePrefs.WtPrefs by lazy { ModulePrefs.open() }

    /** One thread: a decode and a provider copy are both bulk work, and two at once would only fight for the disk. */
    private val worker = Executors.newSingleThreadExecutor { r ->
        Thread(r, "wathemer-wallpaper").apply { isDaemon = true }
    }

    /** Main thread only, like the lifecycle callbacks that fill and drain it. Weak: a finished Activity leaves no trace. */
    private val pending = WeakHashMap<Activity, Future<Prepared?>>()

    @Volatile private var mapJson: String? = null
    @Volatile private var map: List<ChatWallpaperLibrary.Entry> = emptyList()

    @Volatile private var screenJson: String? = null
    @Volatile private var screen: ChatWallpaperLibrary.Entry? = null

    /** Only WhatsApp's main process shows chats; set in [install]. */
    private var mainProcess = false

    /** The chat screen wallpaper's stamp last queued for its warm-up. Main thread only, like the early clients. */
    private var warmedStamp = 0

    /** Arms the early prefetch and the chat screen wallpaper's warm-up, warms the global wallpaper off the main thread, and prunes stale copies. */
    fun install(app: Application) {
        mainProcess = Application.getProcessName() == app.packageName
        ActivityLifecycle.onCreatedEarly("chatWallpaper") { a, saved -> prefetch(a, saved) }
        // Registered after the prefetch, so it runs after it in every create and queues behind that screen's own decode.
        ActivityLifecycle.onCreatedEarly("chatScreenWarm") { a, _ -> warmChatScreen(a.application) }
        HookLog.arm("chat/wallpaperPrefetch")
        worker.execute {
            runCatching { warmGlobal(app) }.onFailure { HookLog.fail("chat/wallpaperWarm", it) }
            runCatching { prune(app) }.onFailure { HookLog.fail("chat/wallpaperPrune", it) }
        }
    }

    /** The store's list, parsed once per change; the caller decides whether a reload preceded this. */
    private fun entries(): List<ChatWallpaperLibrary.Entry> {
        val json = xprefs.getString(Prefs.KEY_CHAT_WALLPAPERS, "") ?: ""
        if (json != mapJson) {
            map = ChatWallpaperLibrary.parse(json)
            mapJson = json
        }
        return map
    }

    /** The chat screen wallpaper from the store, parsed once per change; null when none is set. */
    private fun chatScreen(): ChatWallpaperLibrary.Entry? {
        val json = xprefs.getString(Prefs.KEY_CHAT_SCREEN_WALLPAPER, "") ?: ""
        if (json != screenJson) {
            screen = ChatWallpaperLibrary.chatScreenOf(json)
            screenJson = json
        }
        return screen
    }

    /** The chat this Conversation shows, from its Intent; WhatsApp writes the same key into the saved state. */
    fun jidOf(a: Activity, saved: Bundle?): String? =
        a.intent?.getStringExtra("jid")?.takeIf { it.isNotBlank() } ?: saved?.getString("jid")

    /** The entry for this Conversation's chat, or for the chat behind an info screen whose chat has a theme; null when there is none. */
    fun entryFor(a: Activity, saved: Bundle?): ChatWallpaperLibrary.Entry? {
        val jid = (if (a.javaClass.name == CONVERSATION) jidOf(a, saved) else ChatThemes.infoChatOf(a)) ?: return null
        val entry = entries().firstOrNull { it.jid == jid } ?: return null
        // A picture a chat theme made goes with the theme: it shows only while Chat themes is on.
        return entry.takeUnless { ChatThemes.hidesWallpaper(it) }
    }

    /** Inside the chat's onCreate, or its info screen's: read the Intent, hand the decode off, return. Nothing here may touch a view. */
    private fun prefetch(a: Activity, saved: Bundle?) {
        val cls = a.javaClass.name
        if (cls != CONVERSATION && !ChatThemes.isInfoScreen(cls)) return
        // Snapshot reads only: the reload belongs to the first resume, where it already happens.
        if (!xprefs.getBoolean(Prefs.KEY_WALLPAPER_ENABLED, false)) return
        val entry = entryFor(a, saved)
        // By the Intent alone, as the first resume and every resume look the entry up, so they can never disagree.
        val decided = if (cls == CONVERSATION) decide(a, entryFor(a, null)) else null
        val picture = entry ?: decided?.shared ?: return
        val app = a.applicationContext
        val started = SystemClock.uptimeMillis()
        pending[a] = worker.submit(Callable { prepare(app, picture, started) })
        HookLog.hit("chat/wallpaperPrefetch", "stamp ${picture.stamp}")
    }

    /** Taken before the chat's layout inflates: a fill the wallpaper clears while it does cannot be given back at first resume. */
    private fun decide(a: Activity, own: ChatWallpaperLibrary.Entry?): Decision {
        val homeOnly = xprefs.getBoolean(Prefs.KEY_WALLPAPER_HOME_ONLY, false)
        val shared = if (homeOnly) chatScreen() else null
        val d = Decision(homeOnly, ChatWallpaperLibrary.backdropFor(own, shared, homeOnly, armed), early = true, shared)
        decisions[a] = d
        if (d.backdrop == ChatBackdrop.STOCK) anyStock = true
        return d
    }

    /** The decision this chat's create took, or one taken now: that late its fills may be cleared already, so it never keeps WhatsApp's own look. */
    fun decisionAt(a: Activity, own: ChatWallpaperLibrary.Entry?): Decision? {
        decisions[a]?.let { return it }
        if (a.javaClass.name != CONVERSATION) return null
        val homeOnly = xprefs.getBoolean(Prefs.KEY_WALLPAPER_HOME_ONLY, false)
        val shared = if (homeOnly) chatScreen() else null
        return Decision(homeOnly, ChatWallpaperLibrary.lateBackdropFor(own, shared, homeOnly), early = false, shared).also { decisions[a] = it }
    }

    fun decisionOf(a: Activity): Decision? = decisions[a]

    /** The picture of this app's a chat shows at its first resume: its own, else the chat screen wallpaper its decision took. */
    fun pictureOf(own: ChatWallpaperLibrary.Entry?, d: Decision?): ChatWallpaperLibrary.Entry? =
        ChatWallpaperLibrary.pictureFor(own, d?.shared, d?.homeOnly == true)

    /** The picture at a later resume: its own, else the chat screen wallpaper as [ChatWallpaperLibrary.chatScreenOnShow] keeps it for a chat showing [shownStamp]. */
    fun pictureAt(own: ChatWallpaperLibrary.Entry?, d: Decision?, shownStamp: Int): ChatWallpaperLibrary.Entry? {
        if (d == null) return own
        val taken = d.shared
        val shared = ChatWallpaperLibrary.chatScreenOnShow(taken, taken?.let { chatScreen() }, shownStamp)
        // Kept at the Dim and Blur it is shown at, so a picture removed later stays as the chat last showed it.
        if (shared != null) d.shared = shared
        return ChatWallpaperLibrary.pictureFor(own, shared, d.homeOnly)
    }

    /** True for a view of a chat that keeps WhatsApp's own wallpaper and fills; the wallpaper's clears stand down there. */
    fun keepsStock(v: View): Boolean {
        if (!anyStock) return false
        val a = ChatThemes.activityOf(v.context) ?: return false
        return decisions[a]?.backdrop == ChatBackdrop.STOCK
    }

    /** True when its own picture coming or going would move the chat between WhatsApp's look and this app's layer; a late decision never moves. */
    fun crosses(d: Decision, own: ChatWallpaperLibrary.Entry?): Boolean =
        ChatWallpaperLibrary.crossesFor(d.backdrop, d.early, own, d.shared, d.homeOnly, armed)

    /** Rebuilds the chat once, as a changed chat theme does: its fills are settled at create, so nothing less can move it across. */
    fun restart(a: Activity, d: Decision) {
        if (d.restarted) return
        d.restarted = true
        val jid = jidOf(a, null)
        val now = SystemClock.uptimeMillis()
        if (jid != null && jid == lastRestartJid && now - lastRestartAt < RESTART_GAP_MS) {
            // Straight to the log: the ledger keeps no skip for a key that has already hit, and this one always has.
            XposedBridge.log("$TAG: the same chat started over a moment ago; it keeps this look until it is opened again")
            return
        }
        lastRestartJid = jid
        lastRestartAt = now
        XposedBridge.log("$TAG: a chat crossed between WhatsApp's wallpaper and this app's; it starts over")
        HookLog.hit("chat/homeOnlyRestart")
        ThemeHook.holdNextRelaunch()
        a.recreate()
    }

    /** At first resume: the prefetched bitmap, waited for briefly, else prepared here; null means the chat's fallback this time. */
    fun take(a: Activity, entry: ChatWallpaperLibrary.Entry): Prepared? {
        val future = pending[a]
        if (future != null) {
            val t0 = SystemClock.uptimeMillis()
            val ready = runCatching { future.get(WAIT_MS, TimeUnit.MILLISECONDS) }.getOrNull()
            val waited = SystemClock.uptimeMillis() - t0
            if (ready != null && ready.entry.stamp == entry.stamp) {
                pending.remove(a)
                XposedBridge.log("$TAG: stamp ${entry.stamp} ready at first resume after ${waited}ms wait")
                return ready
            }
            if (!future.isDone) {
                // Left in place on purpose: the re-check that follows must find it rather than start the decode again.
                XposedBridge.log("$TAG: stamp ${entry.stamp} not ready after ${waited}ms; the fallback this time")
                HookLog.hit("chat/wallpaperWaitTimeout", "stamp ${entry.stamp}")
                return null
            }
            pending.remove(a)
        }
        return prepareHere(a, entry)
    }

    /** The resume re-check's prepare. A decode still in flight for this chat is left to finish, never started a second time. */
    fun prepareNow(a: Activity, entry: ChatWallpaperLibrary.Entry): Prepared? {
        val future = pending[a]
        if (future != null) {
            if (!future.isDone) {
                HookLog.hit("chat/wallpaperStillPreparing", "stamp ${entry.stamp}")
                return null
            }
            pending.remove(a)
            val ready = runCatching { future.get() }.getOrNull()
            if (ready != null && ready.entry.stamp == entry.stamp) return ready
        }
        return prepareHere(a, entry)
    }

    /** On the main thread: a chat's own picture is prepared here; the chat screen wallpaper is only taken decoded, else queued for a later resume. */
    private fun prepareHere(a: Activity, entry: ChatWallpaperLibrary.Entry): Prepared? {
        val app = a.applicationContext
        if (!ChatWallpaperLibrary.isChatScreen(entry)) return prepare(app, entry, SystemClock.uptimeMillis())
        decoded(a, entry)?.let { return it }
        val started = SystemClock.uptimeMillis()
        pending[a] = worker.submit(Callable { prepare(app, entry, started) })
        HookLog.hit("chat/chatScreenQueued", "stamp ${entry.stamp}")
        return null
    }

    /** The entry's picture if a decode already left it in the cache; no wait and no work, so the main thread may always ask. */
    fun decoded(a: Activity, entry: ChatWallpaperLibrary.Entry): Prepared? =
        WallpaperCache.get(copyOf(a.applicationContext, entry).absolutePath, entry.blur)?.let { Prepared(entry, it) }

    private fun prepare(context: Context, entry: ChatWallpaperLibrary.Entry, started: Long): Prepared? {
        val file = resolve(context, entry) ?: return null
        val cached = WallpaperCache.get(file.absolutePath, entry.blur)
        if (cached != null) return Prepared(entry, cached)
        val dm = context.resources.displayMetrics
        val bitmap = BitmapDecoder.decodeScaled(file, dm.widthPixels, dm.heightPixels) ?: run {
            // Only bytes that are no image at all go; a decode that merely ran out of memory must keep its copy.
            val size = file.length()
            val junk = synchronized(lockFor(entry.stamp)) { !BitmapDecoder.isImage(file) && file.delete() }
            XposedBridge.log("$TAG: stamp ${entry.stamp} did not decode ($size bytes), copy dropped=$junk")
            return null
        }
        WallpaperCache.put(file.absolutePath, entry.blur, bitmap, shared = ChatWallpaperLibrary.isChatScreen(entry))
        XposedBridge.log(
            "$TAG: stamp ${entry.stamp} decoded ${bitmap.width}x${bitmap.height} in " +
                "${SystemClock.uptimeMillis() - started}ms on ${Thread.currentThread().name}",
        )
        return Prepared(entry, bitmap)
    }

    /** WhatsApp's own copy of an entry's picture, named by its stamp; its path is the decode cache's key as well. */
    private fun copyOf(context: Context, entry: ChatWallpaperLibrary.Entry): File = File(context.filesDir, CACHE_PREFIX + entry.stamp)

    /** Per stamp, never one lock for all: each stamp names its own file, so no two of them can ever want the same file. */
    private val fetchLocks = ConcurrentHashMap<Int, Any>()

    /** Two threads of one process would write one target and delete each other's copy, which the staging name cannot stop. */
    private fun lockFor(stamp: Int): Any = fetchLocks.getOrPut(stamp) { Any() }

    /** WhatsApp's own copy, fetched once from the settings app's provider; within the store's life a stamp never changes bytes, so a hit is right. */
    private fun resolve(context: Context, entry: ChatWallpaperLibrary.Entry): File? = synchronized(lockFor(entry.stamp)) {
        val cache = copyOf(context, entry)
        if (cache.canRead() && cache.length() > 0) return cache
        val uri = Uri.parse("content://${BuildConfig.APPLICATION_ID}.wallpapers/${entry.file}")
        // The pid in the name: every WhatsApp process runs this module, and two could race one target.
        val part = File(context.filesDir, "${cache.name}.part${Process.myPid()}")
        return runCatching {
            context.contentResolver.openInputStream(uri)!!.use { input ->
                part.outputStream().use { out -> input.copyTo(out) }
            }
            if (!part.renameTo(cache)) {
                cache.delete()
                check(part.renameTo(cache))
            }
            HookLog.hit("chat/wallpaperFetch", "stamp ${entry.stamp}")
            cache
        }.onFailure {
            part.delete()
            XposedBridge.log("$TAG: fetch of stamp ${entry.stamp} failed: $it")
            HookLog.hit("chat/wallpaperFetchFailed", "stamp ${entry.stamp}: $it")
        }.getOrNull()
    }

    /** Decodes the global wallpaper into the pinned slot, so no first resume pays for it, and hands the glass its brightness. */
    private fun warmGlobal(app: Application) {
        xprefs.reload()
        if (!xprefs.getBoolean(Prefs.KEY_WALLPAPER_ENABLED, false)) return
        val file = WallpaperResolver.resolve(app, xprefs) ?: return
        val blur = xprefs.getInt(Prefs.KEY_WALLPAPER_BLUR, 0)
        val bitmap = WallpaperCache.get(file.absolutePath, blur) ?: run {
            val dm = app.resources.displayMetrics
            val t0 = SystemClock.uptimeMillis()
            BitmapDecoder.decodeScaled(file, dm.widthPixels, dm.heightPixels)?.also {
                WallpaperCache.put(file.absolutePath, blur, it, pinned = true)
                XposedBridge.log("$TAG: global wallpaper warmed in ${SystemClock.uptimeMillis() - t0}ms")
            }
        } ?: return
        val dim = xprefs.getInt(Prefs.KEY_WALLPAPER_DIM, 0).coerceIn(0, 100) / 100f
        GlassHook.noteGlobalWallpaper(bitmap, dim)
        HookLog.hit("chat/wallpaperWarm")
    }

    /** Queues the chat screen wallpaper's decode into its pinned slot once per picture, as a screen of the main process opens; a start that opens none never decodes it. */
    private fun warmChatScreen(app: Application) {
        if (!mainProcess) return
        if (!xprefs.getBoolean(Prefs.KEY_WALLPAPER_ENABLED, false) || !xprefs.getBoolean(Prefs.KEY_WALLPAPER_HOME_ONLY, false)) return
        val entry = chatScreen() ?: return
        if (entry.stamp == warmedStamp) return
        warmedStamp = entry.stamp
        worker.execute {
            runCatching { if (prepare(app, entry, SystemClock.uptimeMillis()) != null) HookLog.hit("chat/chatScreenWarm", "stamp ${entry.stamp}") }
                .onFailure { HookLog.fail("chat/chatScreenWarm", it) }
        }
    }

    /** Deletes cached copies no entry names, and part files a cut-short copy left. Only with the feature on: an absent store reads as an empty list. */
    private fun prune(app: Application) {
        if (!xprefs.getBoolean(Prefs.KEY_WALLPAPER_ENABLED, false)) return
        val live = entries().mapTo(HashSet()) { CACHE_PREFIX + it.stamp }
        // The chat screen wallpaper's copy stays with the switch off too: the picture is kept for when it comes back on.
        chatScreen()?.let { live += CACHE_PREFIX + it.stamp }
        val removed = HostCopies.prune(app.filesDir, CACHE_PREFIX, live)
        if (removed > 0) XposedBridge.log("$TAG: pruned $removed stale chat wallpaper copies")
    }
}
