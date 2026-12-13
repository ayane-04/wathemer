// Debug only: the real settings root over the mock state, to see what the app draws around a page and that each screen reaches its page.
package com.wathemer.app.settings.previews

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import com.wathemer.app.settings.PendingRestart
import com.wathemer.app.settings.TonalRoot
import com.wathemer.app.settings.UiFlags
import com.wathemer.app.settings.nav.NavController
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.pages.ChatRequest
import com.wathemer.app.settings.pages.pendingChatRequest
import com.wathemer.app.settings.pages.pendingThemeFile
import com.wathemer.app.settings.prefs.MemoryPrefs
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.preview.LocalPreviewWallpaper
import com.wathemer.app.settings.preview.ThemeSnapshotHost
import com.wathemer.app.settings.tonal.MessageHost
import com.wathemer.app.settings.tonal.SearchHighlight
import com.wathemer.app.settings.tonal.TonalTheme
import com.wathemer.app.settings.tonal.rememberMessageHost
import java.io.File

/** Real folders under the temp dir and preference files in memory, so the routes that read a library or keep a flag run in the renderer. */
internal class RootContext(base: Context, val files: File, val cache: File) : ContextWrapper(base) {
    private val kept = HashMap<String, MemoryPrefs>()

    override fun getFilesDir(): File = files
    override fun getCacheDir(): File = cache
    override fun getApplicationContext(): Context = this
    override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences =
        kept.getOrPut(name.orEmpty()) { MemoryPrefs(emptyMap<String, Any>()) }
}

private var scenes = 0

/** Draws [TonalRoot] as MainActivity does, inside the theme and the snapshot host, over a fresh copy of the mock state. */
@Composable
internal fun RootHost(
    nav: NavController,
    importWarn: Boolean = false,
    active: Boolean = true,
    restartPending: Boolean = false,
    messages: MessageHost = rememberMessageHost(),
    chat: ChatRequest? = null,
    theme: Uri? = null,
    extra: Map<String, Any> = emptyMap(),
    dir: File? = null,
) {
    val base = LocalContext.current
    val context = remember {
        val root = dir ?: File(System.getProperty("java.io.tmpdir"), "wt15/${scenes++}-${System.nanoTime()}")
        RootContext(base, File(root, "files").also { it.mkdirs() }, File(root, "cache").also { it.mkdirs() })
    }
    val prefs = remember { Prefs(MemoryPrefs(MockState.map + extra), context, moduleStoreActive = active) }
    val wallpaper = remember { decodeFixture(MockState.WALLPAPER_PATH) }
    // The renderer draws every preview in one process, so each one starts these from its own state.
    remember {
        UiFlags.movedDismissed.value = false
        UiFlags.screensMovedDismissed.value = false
        PendingRestart.pending.value = restartPending
        SearchHighlight.target.value = null
        pendingChatRequest.value = chat
        pendingThemeFile.value = theme
    }
    CompositionLocalProvider(LocalContext provides context, LocalPreviewWallpaper provides wallpaper) {
        TonalTheme { ThemeSnapshotHost(prefs) { TonalRoot(nav, prefs, importWarn, messages) } }
    }
}

@Composable
internal fun RootHost(screen: Screen, importWarn: Boolean = false, active: Boolean = true, restartPending: Boolean = false, messages: MessageHost = rememberMessageHost()) {
    RootHost(remember { NavController(screen.chain) }, importWarn, active, restartPending, messages)
}

// ── What the app draws around a page ──

@Preview(name = "00 app root", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_AppRoot() = RootHost(Screen.CategoryList)

// A change waits for WhatsApp: the bar sits under the page and owns the navigation inset.
@Preview(name = "00 app restart bar", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_AppRestartBar() = RootHost(Screen.CategoryList, restartPending = true)

// The module is not active: the standing banner shows and the import warning stays hidden.
@Preview(name = "00 app inactive", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_AppInactive() = RootHost(Screen.CategoryList, active = false, importWarn = true, restartPending = true)

// The module is active and the settings were not carried over: the warning alone.
@Preview(name = "00 app import warning", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_AppImportWarning() = RootHost(Screen.CategoryList, importWarn = true)

// A message over the real root, held against shot 46.
@Preview(name = "00 app message", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_AppMessage() {
    val messages = rememberMessageHost()
    LaunchedEffect(Unit) { messages.show("Bordeaux applied.", long = true) }
    RootHost(Screen.CategoryList, messages = messages)
}

// The message above the restart bar, which owns the inset the message would otherwise clear.
@Preview(name = "00 app message restart", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_AppMessageRestart() {
    val messages = rememberMessageHost()
    LaunchedEffect(Unit) { messages.show("Bordeaux applied.", long = true) }
    RootHost(Screen.CategoryList, restartPending = true, messages = messages)
}

// A page deep in the tree, with a banner over it: the page's bar clears the banner and not the clock.
@Preview(name = "00 app deep banner", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_AppDeepBanner() = RootHost(Screen.GlassSurface, active = false)
