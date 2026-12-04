package com.wathemer.app.settings

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.wathemer.app.settings.nav.rememberNavController
import com.wathemer.app.settings.pages.ChatRequest
import com.wathemer.app.settings.pages.pendingChatRequest
import com.wathemer.app.settings.pages.pendingChatThemeRequest
import com.wathemer.app.settings.pages.pendingThemeFile
import com.wathemer.app.settings.prefs.ChatThemeLibrary
import com.wathemer.app.settings.prefs.ChatWallpaperLibrary
import com.wathemer.app.settings.prefs.FontLibrary
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.prefs.ServiceBridge
import com.wathemer.app.settings.preview.ThemeSnapshotHost
import com.wathemer.app.settings.tonal.TonalTheme
import com.wathemer.app.store.StoreSession
import java.io.File

/** Hosts the settings UI over an in-memory nav stack; system back pops until the root, then Android closes the activity. */
class MainActivity : ComponentActivity() {

    // Held only so onStop can re-snapshot; the UI keeps using the local below.
    private var openPrefs: Prefs? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        armCropInsetFix()
        // Wired before the store opens: the reconcile and the migrations below are writes WhatsApp has not seen either.
        PendingRestart.load(this)
        // Read before the reconcile writes the marker: no marker means a first launch, which never shows the What moved card.
        UiFlags.load(this, File(filesDir, "install.marker").exists())
        Prefs.onWrite = { PendingRestart.mark(applicationContext) }
        val prefs = Prefs.open(this, ServiceBridge.awaitPrefs())
        openPrefs = prefs
        // Before the reconcile: an update hands over through the snapshot, an uninstall leaves none to import.
        val carried = runCatching { prefs.importSnapshotIfEmpty() }
            .onFailure { Log.w("WaThemer.Prefs", "importSnapshotIfEmpty threw: $it") }
            .getOrNull()
        carried?.let {
            if (it.imported > 0) Log.i("WaThemer.Prefs", "carried over ${it.imported} settings from ${it.source}")
        }
        importWarn = carried?.warn == true
        // Reconcile before the UI reads anything: a store a prior install left behind must not leak into this one.
        prefs.reconcileFreshInstall()?.let { r ->
            if (r.deferred) {
                Log.i(
                    "WaThemer.Prefs",
                    "fresh-install check deferred: framework store not visible yet",
                )
            } else if (r.cleared > 0) {
                val msg = if (r.writeFailed) {
                    "Couldn't clear ${r.cleared} settings from a previous install (LSPosed didn't take the change)."
                } else {
                    "Cleared ${r.cleared} settings from the previous install."
                }
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                Log.i(
                    "WaThemer.Prefs",
                    "fresh install: cleared=${r.cleared} writeFailed=${r.writeFailed} " +
                        "backup=${r.backup}",
                )
            }
        }
        // Must run after the fresh-install clear: running it first would migrate values about to be deleted.
        runCatching { prefs.migrateRemovedBubbleStyle4() }
            .onSuccess { n ->
                if (n != null && n > 0) {
                    Log.i("WaThemer.Prefs", "bubble-style migration: rewrote $n side(s)")
                }
            }
            .onFailure { Log.w("WaThemer.Prefs", "bubble-style migration threw: $it") }
        runCatching { prefs.migrateCollidingTokens() }
            .onSuccess { n ->
                if (n > 0) Log.i("WaThemer.Prefs", "token-collision migration: dodged $n token(s)")
            }
            .onFailure { Log.w("WaThemer.Prefs", "token-collision migration threw: $it") }
        // The hook reads the old and the new ids alike, so this owes WhatsApp no restart.
        runCatching { prefs.migrateIconPack() }
            .onSuccess { moved -> if (moved) Log.i("WaThemer.Prefs", "icon pack migration: the retired flag or pack id was rewritten") }
            .onFailure { Log.w("WaThemer.Prefs", "icon pack migration threw: $it") }
        // Moves the pre-library Downloads font into the library; WhatsApp could never read it there.
        runCatching { FontLibrary.migrateLegacyDownloadsFont(this, prefs) }
            .onSuccess { e ->
                if (e != null) Log.i("WaThemer.Prefs", "legacy user font imported: ${e.name}")
            }
            .onFailure { Log.w("WaThemer.Prefs", "legacy font import threw: $it") }
        // Last, so the snapshot holds the reconciled and migrated state rather than what preceded it.
        runCatching { prefs.exportForMigration() }
            .onSuccess { n -> if (n != null) Log.i("WaThemer.Prefs", "migration snapshot: $n settings") }
        // Only a fresh Activity takes a hand-off: a recreation carries the same Intent and must not replay it.
        if (savedInstanceState == null) {
            takeChatRequest(intent)
            takeThemeFile(intent)
        }
        setContent {
            TonalTheme {
                ThemeSnapshotHost(prefs) {
                    val nav = rememberNavController()
                    BackHandler(enabled = nav.canPop()) { nav.pop() }
                    TonalRoot(nav, prefs, importWarn)
                }
            }
        }
    }

    /** Back from elsewhere: a store download the system cut off while the app was away picks up where it stopped. */
    override fun onResume() {
        super.onResume()
        openPrefs?.let { StoreSession.resumePaused(this, it) }
    }

    /** Edits made this session postdate the launch snapshot, and leaving for the installer lands here. */
    override fun onStop() {
        super.onStop()
        runCatching { openPrefs?.exportForMigration() }
    }

    /** A hand-off while this Activity is already on top; singleTop delivers it here instead of recreating. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        takeChatRequest(intent)
        takeThemeFile(intent)
    }

    /** A theme file opened from another app, taken once; the read grant lives only while this task does. */
    private fun takeThemeFile(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val uri = intent.data ?: return
        // Recents replays the task's root Intent long after the sender's grant is gone.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        setIntent(Intent(intent).setAction(Intent.ACTION_MAIN).setData(null))
        pendingThemeFile.value = uri
    }

    /** Reads and consumes the chat extras; aged out, or recents re-delivers a task root intent. */
    private fun takeChatRequest(intent: Intent?) {
        val jid = intent?.getStringExtra(ChatWallpaperLibrary.EXTRA_JID) ?: return
        val name = intent.getStringExtra(ChatWallpaperLibrary.EXTRA_NAME)
        val sentAt = intent.getLongExtra(ChatWallpaperLibrary.EXTRA_SENT_AT, 0L)
        val kind = intent.getStringExtra(ChatThemeLibrary.EXTRA_KIND)
        intent.removeExtra(ChatWallpaperLibrary.EXTRA_JID)
        intent.removeExtra(ChatWallpaperLibrary.EXTRA_NAME)
        intent.removeExtra(ChatWallpaperLibrary.EXTRA_SENT_AT)
        intent.removeExtra(ChatThemeLibrary.EXTRA_KIND)
        setIntent(intent)
        if (jid.isBlank() || System.currentTimeMillis() - sentAt > ChatWallpaperLibrary.HANDOFF_MAX_AGE_MS) return
        val request = ChatRequest(jid, ChatWallpaperLibrary.sanitizeName(name, null, jid))
        // The chat menu's theme item says so in the Intent; the wallpaper item says nothing.
        if (kind == ChatThemeLibrary.KIND_THEME) pendingChatThemeRequest.value = request else pendingChatRequest.value = request
    }
}

private const val UCROP_ACTIVITY = "com.yalantis.ucrop.UCropActivity"
private var cropInsetFixArmed = false

/** Pads UCrop's content by the system-bar insets: enforced edge-to-edge buries its toolbar, and a fitsSystemWindows theme cannot fix that. */
private fun ComponentActivity.armCropInsetFix() {
    if (cropInsetFixArmed) return
    cropInsetFixArmed = true
    application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
            if (activity.javaClass.name != UCROP_ACTIVITY) return
            val content = activity.findViewById<View>(android.R.id.content) ?: return
            ViewCompat.setOnApplyWindowInsetsListener(content) { v, insets ->
                val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            }
            ViewCompat.requestApplyInsets(content)
        }

        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    })
}

/** Set once at launch, before setContent, so the root takes it as a plain value. */
private var importWarn = false
