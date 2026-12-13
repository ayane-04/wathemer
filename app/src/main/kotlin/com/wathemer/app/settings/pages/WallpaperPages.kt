// The Wallpaper and Chat wallpapers pages: each a route that owns launchers, effects and library calls over a content a preview can draw.
package com.wathemer.app.settings.pages

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.wathemer.app.hooks.wallpaper.BitmapDecoder
import com.wathemer.app.hooks.wallpaper.WallpaperImage
import com.wathemer.app.settings.components.ConfirmDialog
import com.wathemer.app.settings.components.DialogAction
import com.wathemer.app.settings.components.DialogDismiss
import com.wathemer.app.settings.components.ThemeDialog
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.prefs.ChatThemeLibrary
import com.wathemer.app.settings.prefs.ChatWallpaperLibrary
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.prefs.WallpaperAsset
import com.wathemer.app.settings.preview.LocalPreviewWallpaper
import com.wathemer.app.settings.preview.ThemeSnapshot
import com.wathemer.app.settings.preview.WallpaperThumbnail
import com.wathemer.app.settings.preview.updateChatScreen
import com.wathemer.app.settings.preview.updateWallpaperBlur
import com.wathemer.app.settings.preview.updateWallpaperDim
import com.wathemer.app.settings.preview.updateWallpaperEnabled
import com.wathemer.app.settings.preview.updateWallpaperHomeOnly
import com.wathemer.app.settings.preview.updateWallpaperPath
import com.wathemer.app.settings.registry.Setting
import com.wathemer.app.settings.tonal.ActionRow
import com.wathemer.app.settings.tonal.ChatWallLead
import com.wathemer.app.settings.tonal.ChatWallRow
import com.wathemer.app.settings.tonal.Glyph
import com.wathemer.app.settings.tonal.GlyphChip
import com.wathemer.app.settings.tonal.LeadFrame
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.MainSwitchBar
import com.wathemer.app.settings.tonal.NoteRow
import com.wathemer.app.settings.tonal.PreviewCard
import com.wathemer.app.settings.tonal.TilePosition
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalPage
import com.wathemer.app.settings.tonal.TonalShapes
import com.wathemer.app.settings.tonal.TonalSlider
import com.wathemer.app.settings.tonal.TonalType
import com.wathemer.app.settings.tonal.Tone
import com.wathemer.app.settings.tonal.actionRow
import com.wathemer.app.settings.tonal.pageRow
import com.wathemer.app.settings.tonal.sliderRow
import com.wathemer.app.settings.tonal.switchRow
import com.yalantis.ucrop.UCrop
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val WALLPAPER_TAG = "WaThemer.Wallpaper"
private const val CHAT_TAG = "WaThemer.ChatWP"

/** UCrop locked to the screen's aspect and size, into a new temp under [prefix]; no caller's prefix may start another's, or its sweep takes their temp. */
private fun screenCrop(context: Context, uri: Uri, prefix: String): Intent {
    // Sweep leftover crops first: a pick that never came back left its temp behind.
    context.cacheDir.listFiles()?.forEach { if (it.name.startsWith(prefix)) it.delete() }
    val temp = File(context.cacheDir, "$prefix${System.currentTimeMillis()}.png")
    val dm = context.resources.displayMetrics
    return UCrop.of(uri, Uri.fromFile(temp))
        .withAspectRatio(dm.widthPixels.toFloat(), dm.heightPixels.toFloat())
        .withMaxResultSize(dm.widthPixels, dm.heightPixels)
        .getIntent(context)
}

// ── Wallpaper ──

@Composable
fun WallpaperRoute() {
    val host = LocalPageHost.current
    val prefs = host.prefs
    val snapshot = host.snapshot
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Read once on entry: entries are only made from WhatsApp's chat menu, never from this page.
    val chatCount = remember { ChatWallpaperLibrary.list(context, prefs).size }
    val chatThemes = remember { if (!prefs.chatThemesEnabled) "Off" else ChatThemeLibrary.all(prefs).size.let { if (it == 0) "None" else "$it" } }
    val path by remember { derivedStateOf { snapshot.value.wallpaperPath } }

    // Self-repair once per entry; keyed on the path so a re-pick re-checks.
    LaunchedEffect(path) {
        // The restore copy must run off main; the pref write after it must stay on main for Compose state.
        val hadGlass = prefs.glassEnabled
        val settled = withContext(Dispatchers.IO) { WallpaperAsset.reconcile(context, prefs) }
        if (settled != snapshot.value.wallpaperPath) snapshot.updateWallpaperPath(prefs, settled)
        // The prune takes glass with it, so say so here; the toggle below announces the same thing.
        if (hadGlass && !prefs.glassEnabled) {
            host.onLongMessage("Liquid Glass turned off too.")
        }
    }

    val cropLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        // Every failure gets a message; only RESULT_CANCELED stays silent, there silence is right.
        when {
            result.resultCode == Activity.RESULT_OK && result.data != null -> {
                val cropped = UCrop.getOutput(result.data!!)
                if (cropped == null) {
                    Log.w(WALLPAPER_TAG, "crop returned OK with no output Uri")
                    host.onLongMessage("Couldn't read the cropped image.")
                } else scope.launch {
                    // Off main, the save copies the image twice; NonCancellable, or leaving the screen saves the file and skips the setting.
                    withContext(NonCancellable) {
                        val app = context.applicationContext
                        val dest = withContext(Dispatchers.IO) {
                            WallpaperAsset.persist(app) { app.contentResolver.openInputStream(cropped) }
                                .also { cropped.path?.let { p -> File(p).delete() } }
                        }
                        if (dest == null) {
                            host.onLongMessage("Couldn't save the wallpaper. Storage may be full.")
                        } else {
                            snapshot.updateWallpaperPath(prefs, dest.absolutePath)
                            if (!snapshot.value.wallpaperEnabled) snapshot.updateWallpaperEnabled(prefs, true)
                        }
                    }
                }
            }
            // UCrop shows nothing itself on failure; without this arm a bad image closes the crop screen unexplained.
            result.resultCode == UCrop.RESULT_ERROR -> {
                Log.w(WALLPAPER_TAG, "crop failed: ${result.data?.let { UCrop.getError(it) }}")
                host.onLongMessage("Couldn't crop that image. Try another one.")
            }
        }
    }
    val pickLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri != null) cropLauncher.launch(screenCrop(context, uri, "ucrop_wallpaper_"))
    }

    // The chat screen wallpaper: picked, cropped, stored and edited as the Chat wallpapers page does a chat's picture.
    var chatScreen by remember { mutableStateOf(ChatWallpaperLibrary.chatScreen(context, prefs)) }
    var editingChatScreen by remember { mutableStateOf(false) }
    var removingChatScreen by remember { mutableStateOf(false) }
    var savingChatScreen by remember { mutableStateOf(false) }

    fun showChatScreen(entry: ChatWallpaperLibrary.Entry?) {
        chatScreen = entry
        snapshot.updateChatScreen(entry)
    }

    val chatScreenCropLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        when {
            result.resultCode == Activity.RESULT_OK && result.data != null -> {
                val cropped = UCrop.getOutput(result.data!!)
                if (cropped == null) {
                    Log.w(CHAT_TAG, "crop returned OK with no output Uri for the chat screen wallpaper")
                    host.onMessage("Couldn't read the cropped image.")
                } else {
                    savingChatScreen = true
                    scope.launch {
                        // Off main, and NonCancellable: leaving the screen must not save the file and skip the store write.
                        withContext(NonCancellable) {
                            val app = context.applicationContext
                            val outcome = withContext(Dispatchers.IO) {
                                ChatWallpaperLibrary.putChatScreen(app, prefs) { app.contentResolver.openInputStream(cropped) }
                                    .also { cropped.path?.let { p -> File(p).delete() } }
                            }
                            savingChatScreen = false
                            when (outcome) {
                                is ChatWallpaperLibrary.PutResult.Done -> {
                                    showChatScreen(outcome.entry)
                                    editingChatScreen = true
                                    // The editor opens at once and its scrim would cover a snackbar, so this one is a Toast.
                                    Toast.makeText(context, "${outcome.entry.name} set.", Toast.LENGTH_SHORT).show()
                                }
                                ChatWallpaperLibrary.PutResult.Unreadable -> host.onMessage("Couldn't read that image.")
                                ChatWallpaperLibrary.PutResult.TooLarge -> host.onMessage("Image too big (24 MB max).")
                                // No cap counts the chat screen wallpaper, so this never comes back.
                                ChatWallpaperLibrary.PutResult.Full -> Unit
                            }
                        }
                    }
                }
            }
            // UCrop shows nothing itself on failure; without this arm a bad image closes the crop screen unexplained.
            result.resultCode == UCrop.RESULT_ERROR -> {
                Log.w(CHAT_TAG, "chat screen crop failed: ${result.data?.let { UCrop.getError(it) }}")
                host.onMessage("Couldn't crop that image. Try another one.")
            }
        }
    }
    val chatScreenPickLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        // A cancelled pick stays silent: the row was tapped here, nothing was handed over from a chat.
        if (uri != null) chatScreenCropLauncher.launch(screenCrop(context, uri, "ucrop_chatscreen_"))
    }
    fun pickChatScreen() {
        runCatching { chatScreenPickLauncher.launch("image/*") }.onFailure { host.onMessage("No image picker on this phone.") }
    }

    WallpaperContent(
        chatCount = chatCount,
        chatThemes = chatThemes,
        onToggle = { newChecked ->
            snapshot.updateWallpaperEnabled(prefs, newChecked)
            // The glass switch refuses to turn on without a wallpaper; this keeps that true the other way, never silently.
            if (!newChecked && prefs.glassEnabled) {
                prefs.glassEnabled = false
                host.onLongMessage("Liquid Glass turned off too.")
            }
        },
        onChoose = {
            if (!WallpaperAsset.hasAllFilesAccess()) {
                if (!WallpaperAsset.requestAllFilesAccess(context)) host.onLongMessage("Allow all-files access for WaThemer in the phone's settings.")
            } else {
                runCatching { pickLauncher.launch("image/*") }.onFailure { host.onLongMessage("No image picker on this phone.") }
            }
        },
        onExplore = { host.nav.push(Screen.ThemeStoreWallpapers) },
        chatScreen = chatScreen,
        savingChatScreen = savingChatScreen,
        onChatScreen = {
            if (!savingChatScreen) {
                if (chatScreen == null) pickChatScreen() else editingChatScreen = true
            }
        },
    )

    if (editingChatScreen) {
        chatScreen?.let { entry ->
            ChatWallpaperEditor(
                context = context,
                entry = entry,
                prefs = prefs,
                onReplace = {
                    editingChatScreen = false
                    pickChatScreen()
                },
                onRemove = { removingChatScreen = true },
                onChanged = { showChatScreen(it) },
                onDismiss = { editingChatScreen = false },
                support = null,
                write = { dim, blur -> ChatWallpaperLibrary.setChatScreenDimBlur(prefs, entry, dim, blur) },
            )
        }
    }

    if (removingChatScreen) {
        chatScreen?.let { entry ->
            ConfirmDialog(
                title = "Remove the ${entry.name}?",
                body = "",
                confirmLabel = "Remove",
                onConfirm = {
                    removingChatScreen = false
                    editingChatScreen = false
                    scope.launch {
                        withContext(Dispatchers.IO) { ChatWallpaperLibrary.removeChatScreen(context, prefs, entry) }
                        showChatScreen(null)
                        host.onMessage("Removed the ${entry.name}.")
                    }
                },
                onDismiss = { removingChatScreen = false },
            )
        }
    }
}

/** The page without its launchers and effect, so a preview can give it a count and no activity. */
@Composable
internal fun WallpaperContent(
    chatCount: Int,
    onToggle: (Boolean) -> Unit,
    onChoose: () -> Unit,
    chatThemes: String = "None",
    onExplore: () -> Unit = {},
    chatScreen: ChatWallpaperLibrary.Entry? = null,
    savingChatScreen: Boolean = false,
    onChatScreen: () -> Unit = {},
) {
    val host = LocalPageHost.current
    val prefs = host.prefs
    val snapshot = host.snapshot
    // Flips only when the switch does, so a slider step does not rebuild the page.
    val dimmed by remember { derivedStateOf { !snapshot.value.wallpaperEnabled } }
    val homeOnly by remember { derivedStateOf { snapshot.value.wallpaperHomeOnly } }
    TonalPage(screen = Screen.Wallpaper, preview = { WallpaperPreview(snapshot) }, dimmed = dimmed) {
        mainSwitch(Setting.WALLPAPER_USE_WALLPAPER) {
            MainSwitchBar(Setting.WALLPAPER_USE_WALLPAPER, null, snapshot.value.wallpaperEnabled, onToggle)
        }
        group {
            tile(Setting.WALLPAPER_CHOOSE_AN_IMAGE, Setting.WALLPAPER_CHOOSE_AN_IMAGE) { ImageRow(snapshot, onChoose) }
            actionRow("explore", { "Explore" }, lead = { GlyphChip(Glyph.Store, Tone.forKey("store")) }, setting = Setting.WALLPAPER_EXPLORE) { onExplore() }
            sliderRow(
                Setting.WALLPAPER_DIM,
                value = { snapshot.value.wallpaperDim.toFloat() },
                onValueChange = { v -> snapshot.updateWallpaperDim(prefs, v.roundToInt()) },
                range = 0f..100f,
                steps = 99,
                valueLabel = { "${it.toInt()}%" },
            )
            // Range 0-150 must match Prefs.wallpaperBlur and WallpaperImage.
            sliderRow(
                Setting.WALLPAPER_BLUR,
                value = { snapshot.value.wallpaperBlur.toFloat() },
                onValueChange = { v -> snapshot.updateWallpaperBlur(prefs, v.roundToInt()) },
                range = 0f..150f,
                steps = 149,
                valueLabel = { "${it.toInt()}" },
            )
            switchRow(
                Setting.WALLPAPER_HOME_ONLY,
                checked = { snapshot.value.wallpaperHomeOnly },
                onCheckedChange = { snapshot.updateWallpaperHomeOnly(prefs, it) },
                // Once a chat screen wallpaper is set, chats without their own show that, not WhatsApp's.
                subtitle = { if (chatScreen == null) Setting.WALLPAPER_HOME_ONLY.subtitle else "Chats without their own wallpaper show the ${ChatWallpaperLibrary.CHAT_SCREEN_NAME}" },
            )
            // Only while the switch is on, right under it; a search for it meanwhile opens the page and flashes nothing.
            if (homeOnly) {
                tile(Setting.WALLPAPER_CHAT_SCREEN, Setting.WALLPAPER_CHAT_SCREEN) { ChatScreenRow(chatScreen, savingChatScreen, onChatScreen) }
            }
            pageRow(Screen.ChatWallpapers, state = { if (chatCount == 0) "None" else "$chatCount" })
            pageRow(Screen.ChatThemes, state = { chatThemes })
        }
    }
}

/** The plain wallpaper thumbnail on a plain card; the snapshot is read in here, so a slider step repaints the card and not the page. */
@Composable
private fun WallpaperPreview(snapshot: MutableState<ThemeSnapshot>) {
    PreviewCard(TonalDims.PreviewPage, TonalColors.PreviewBg, TonalDims.PreviewPage) {
        val snap = snapshot.value
        WallpaperThumbnail(snap.wallpaperPath, snap.wallpaperStamp, snap.wallpaperDim, snap.wallpaperBlur)
    }
}

/** The label follows the path; the lead is the picture, or the wallpaper glyph while there is none. */
@Composable
private fun ImageRow(snapshot: MutableState<ThemeSnapshot>, onChoose: () -> Unit) {
    val path by remember { derivedStateOf { snapshot.value.wallpaperPath } }
    val stamp by remember { derivedStateOf { snapshot.value.wallpaperStamp } }
    val picture = rememberLeadPicture(path, stamp)
    val title = if (path.isNullOrBlank()) Setting.WALLPAPER_CHOOSE_AN_IMAGE.title else "Replace the image"
    if (picture == null) {
        ActionRow(title = title, glyph = Glyph.Wallpaper, onClick = onChoose)
    } else {
        ActionRow(
            title = title,
            lead = { LeadFrame { Image(picture, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } },
            onClick = onChoose,
        )
    }
}

@Composable
private fun rememberLeadPicture(path: String?, stamp: Long): ImageBitmap? {
    val seam = LocalPreviewWallpaper.current
    if (path.isNullOrBlank() || !File(path).canRead()) return null
    // Keyed on the stamp too: the picker always writes the same file, so the path alone never changes.
    return remember(path, stamp, seam) { (seam ?: BitmapDecoder.decodeScaled(File(path), 240, 240))?.asImageBitmap() }
}

/** Select Chat Screen Wallpaper: the picture under its dim once there is one, else the chat wallpapers glyph, with the note under both. */
@Composable
private fun ChatScreenRow(entry: ChatWallpaperLibrary.Entry?, saving: Boolean, onClick: () -> Unit) {
    val setting = Setting.WALLPAPER_CHAT_SCREEN
    val picture = rememberChatScreenPicture(entry)
    val summary = if (saving) "Saving" else null
    if (entry == null || picture == null) {
        ActionRow(setting.title, summary, glyph = Glyph.ChatWalls, note = setting.subtitle, onClick = onClick)
    } else {
        ActionRow(setting.title, summary, lead = { ChatWallLead(picture, entry.dim) }, note = setting.subtitle, onClick = onClick)
    }
}

@Composable
private fun rememberChatScreenPicture(entry: ChatWallpaperLibrary.Entry?): ImageBitmap? {
    val seam = LocalPreviewWallpaper.current
    val context = LocalContext.current
    if (entry == null) return null
    // Keyed on the file name, as a chat's row is: a replaced picture has a new stamp and so a new name.
    return remember(entry.file, seam) { (seam ?: BitmapDecoder.decodeScaled(ChatWallpaperLibrary.fileOf(context, entry), 240, 240))?.asImageBitmap() }
}

// ── Chat wallpapers ──

/** The chat WhatsApp's menu handed over: its jid as the chat's own Intent carries it, and its title for the list. */
class ChatRequest(val jid: String, val name: String)

/** Set by MainActivity from the hand-off Intent, taken once by the screen. Process-level, so an Activity recreation keeps it. */
internal val pendingChatRequest = mutableStateOf<ChatRequest?>(null)

@Composable
fun ChatWallpapersRoute() {
    val host = LocalPageHost.current
    val prefs = host.prefs
    val onMessage = host.onMessage
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf(ChatWallpaperLibrary.list(context, prefs)) }
    var editing by remember { mutableStateOf<ChatWallpaperLibrary.Entry?>(null) }
    var removing by remember { mutableStateOf<ChatWallpaperLibrary.Entry?>(null) }
    // The chat a pick is for: set before the picker opens, read when the crop comes back.
    var target by remember { mutableStateOf<ChatRequest?>(null) }
    var saving by remember { mutableStateOf(false) }
    val wallpaperOn = prefs.wallpaperEnabled && !prefs.wallpaperPath.isNullOrBlank()

    fun refresh() { entries = ChatWallpaperLibrary.list(context, prefs) }

    val cropLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val forChat = target
        target = null
        when {
            result.resultCode == Activity.RESULT_OK && result.data != null -> {
                val cropped = UCrop.getOutput(result.data!!)
                if (cropped == null || forChat == null) {
                    Log.w(CHAT_TAG, "crop returned OK with no output Uri or no target chat")
                    onMessage("Couldn't read the cropped image.")
                } else {
                    saving = true
                    scope.launch {
                        // Off main, and NonCancellable: leaving the screen must not save the file and skip the list write.
                        withContext(NonCancellable) {
                            val app = context.applicationContext
                            val outcome = withContext(Dispatchers.IO) {
                                ChatWallpaperLibrary.put(app, prefs, forChat.jid, forChat.name) {
                                    app.contentResolver.openInputStream(cropped)
                                }.also { cropped.path?.let { p -> File(p).delete() } }
                            }
                            saving = false
                            when (outcome) {
                                is ChatWallpaperLibrary.PutResult.Done -> {
                                    refresh()
                                    editing = outcome.entry
                                    // The editor reopens at once and its scrim would cover a snackbar, so this one is a Toast.
                                    Toast.makeText(context, "Wallpaper set for ${outcome.entry.name}.", Toast.LENGTH_SHORT).show()
                                }
                                ChatWallpaperLibrary.PutResult.Unreadable -> onMessage("Couldn't read that image.")
                                ChatWallpaperLibrary.PutResult.TooLarge ->
                                    onMessage("Image too big (24 MB max).")
                                ChatWallpaperLibrary.PutResult.Full ->
                                    onMessage("Max ${ChatWallpaperLibrary.MAX_ENTRIES} chat wallpapers. Remove one first.")
                            }
                        }
                    }
                }
            }
            // UCrop shows nothing itself on failure; without this arm a bad image closes the crop screen unexplained.
            result.resultCode == UCrop.RESULT_ERROR -> {
                Log.w(CHAT_TAG, "crop failed: ${result.data?.let { UCrop.getError(it) }}")
                onMessage("Couldn't crop that image. Try another one.")
            }
            forChat != null && entries.none { it.jid == forChat.jid } -> onMessage("No image chosen for ${forChat.name}.")
        }
    }
    val pickLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri == null) {
            val t = target
            target = null
            if (t != null && entries.none { it.jid == t.jid }) onMessage("No image chosen for ${t.name}.")
            return@rememberLauncherForActivityResult
        }
        cropLauncher.launch(screenCrop(context, uri, "ucrop_chat_"))
    }
    fun pickFor(chat: ChatRequest) {
        target = chat
        runCatching { pickLauncher.launch("image/*") }.onFailure { target = null; onMessage("No image picker on this phone.") }
    }

    // The hand-off, taken once: a chat already here opens its editor, a new one goes straight to the picker.
    val pending by pendingChatRequest
    LaunchedEffect(pending) {
        val request = pending ?: return@LaunchedEffect
        pendingChatRequest.value = null
        val existing = entries.firstOrNull { it.jid == request.jid }
        if (existing != null) editing = existing else pickFor(request)
    }

    ChatWallpapersContent(
        entries = entries,
        wallpaperOn = wallpaperOn,
        saving = saving,
        bitmapOf = { entry ->
            val file = ChatWallpaperLibrary.fileOf(context, entry)
            // Keyed on the file name: a replaced image has a new stamp and so a new name.
            remember(entry.file) { BitmapDecoder.decodeScaled(file, 240, 240)?.asImageBitmap() }
        },
        onOpen = { editing = it },
    )

    editing?.let { entry ->
        ChatWallpaperEditor(
            context = context,
            entry = entry,
            prefs = prefs,
            onReplace = {
                editing = null
                pickFor(ChatRequest(entry.jid, entry.name))
            },
            onRemove = { removing = entry },
            onChanged = { updated ->
                editing = updated
                refresh()
            },
            onDismiss = { editing = null },
        )
    }

    removing?.let { entry ->
        ConfirmDialog(
            title = "Remove ${entry.name}'s wallpaper?",
            body = "",
            confirmLabel = "Remove",
            onConfirm = {
                removing = null
                editing = null
                scope.launch {
                    withContext(Dispatchers.IO) { ChatWallpaperLibrary.remove(context, prefs, entry) }
                    refresh()
                    onMessage("Removed ${entry.name}'s wallpaper.")
                }
            },
            onDismiss = { removing = null },
        )
    }
}

/** The page without its launchers and library: a preview hands it the entries, and [bitmapOf] decodes a row's picture where the row composes. */
@Composable
internal fun ChatWallpapersContent(
    entries: List<ChatWallpaperLibrary.Entry>,
    wallpaperOn: Boolean,
    saving: Boolean,
    bitmapOf: @Composable (ChatWallpaperLibrary.Entry) -> ImageBitmap?,
    onOpen: (ChatWallpaperLibrary.Entry) -> Unit,
) {
    TonalPage(Screen.ChatWallpapers) {
        if (!wallpaperOn) note("off") { NoteRow("These show once the wallpaper is on.") }
        when {
            saving -> note("saving") { NoteRow("Saving") }
            entries.isEmpty() -> note("none") { NoteRow("None yet. In a chat, open the menu, then Chat wallpaper.") }
            else -> group {
                entries.forEachIndexed { i, entry ->
                    // The index is in the key, so a chat repeated in a stored list cannot crash the page.
                    tile("$i:${entry.jid}") {
                        ChatWallRow(entry.name, "Dim ${entry.dim}% · Blur ${entry.blur}", bitmapOf(entry), entry.dim) { onOpen(entry) }
                    }
                }
            }
        }
    }
}

// ── The editor ──

private val BodyGap = 14.dp
private val PictureRadius = 16.dp

@Composable
private fun ChatWallpaperEditor(
    context: Context,
    entry: ChatWallpaperLibrary.Entry,
    prefs: Prefs,
    onReplace: () -> Unit,
    onRemove: () -> Unit,
    onChanged: (ChatWallpaperLibrary.Entry) -> Unit,
    onDismiss: () -> Unit,
    support: String? = ChatWallpaperLibrary.displayJid(entry.jid),
    write: (dim: Int, blur: Int) -> ChatWallpaperLibrary.Entry = { dim, blur -> ChatWallpaperLibrary.setDimBlur(prefs, entry, dim, blur) },
) {
    val file = ChatWallpaperLibrary.fileOf(context, entry)
    val bitmap = remember(entry.file) { BitmapDecoder.decodeScaled(file, 600, 600)?.asImageBitmap() }
    ThemeDialog(onDismiss) { ChatWallpaperEditorContent(entry, bitmap, prefs, onReplace, onRemove, onChanged, onDismiss, support, write) }
}

/** The editor without its window or its file read, so a preview can hand it the picture; the sliders keep their own values and write through [write]. */
@Composable
internal fun ColumnScope.ChatWallpaperEditorContent(
    entry: ChatWallpaperLibrary.Entry,
    bitmap: ImageBitmap?,
    prefs: Prefs,
    onReplace: () -> Unit,
    onRemove: () -> Unit,
    onChanged: (ChatWallpaperLibrary.Entry) -> Unit,
    onDone: () -> Unit,
    support: String? = ChatWallpaperLibrary.displayJid(entry.jid),
    write: (dim: Int, blur: Int) -> ChatWallpaperLibrary.Entry = { dim, blur -> ChatWallpaperLibrary.setDimBlur(prefs, entry, dim, blur) },
) {
    var dim by remember(entry.stamp) { mutableIntStateOf(entry.dim) }
    var blur by remember(entry.stamp) { mutableIntStateOf(entry.blur) }
    // Read once as the editor opens: the switch and the chat screen wallpaper are on the Wallpaper page, so neither changes under it.
    val fallback = remember(entry.jid) {
        ChatWallpaperLibrary.fallbackFor(entry, prefs.wallpaperHomeOnly, ChatWallpaperLibrary.chatScreenEntry(prefs) != null)
    }
    Column(verticalArrangement = Arrangement.spacedBy(TonalDims.DialogTitleGap)) {
        Text(entry.name, style = TonalType.DialogTitle)
        if (support != null) Text(support, style = TonalType.DialogSupport)
    }
    // The body scrolls and the dismiss stays outside it: a tall dialog on a small screen must never lose its button.
    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(BodyGap)) {
        EditorPicture(bitmap, dim)
        Column(verticalArrangement = Arrangement.spacedBy(TonalDims.TileGap)) {
            EditorTile(TilePosition.First) {
                TonalSlider(
                    Setting.WALLPAPER_DIM,
                    value = dim.toFloat(),
                    onValueChange = { v ->
                        dim = v.roundToInt()
                        onChanged(write(dim, blur))
                    },
                    range = 0f..100f,
                    steps = 99,
                    valueLabel = { "${it.toInt()}%" },
                )
            }
            // Range 0-150 matches the global blur slider and the hook.
            EditorTile(TilePosition.Last) {
                TonalSlider(
                    Setting.WALLPAPER_BLUR,
                    value = blur.toFloat(),
                    onValueChange = { v ->
                        blur = v.roundToInt()
                        onChanged(write(dim, blur))
                    },
                    range = 0f..150f,
                    steps = 149,
                    valueLabel = { "${it.toInt()}" },
                )
            }
        }
        Column {
            DialogAction("Replace the picture", onReplace)
            // The action names where the chat goes: the wallpaper, or under Only enable for homescreen the chat screen wallpaper or WhatsApp's.
            DialogAction(fallback.label, onRemove)
        }
    }
    DialogDismiss("Done", onDone)
}

@Composable
private fun EditorPicture(bitmap: ImageBitmap?, dim: Int) {
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(PictureRadius))
            .background(TonalColors.PreviewBg),
    ) {
        if (bitmap != null) {
            Image(bitmap, contentDescription = "Chat wallpaper preview", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (dim > 0) {
                Box(Modifier.fillMaxSize().background(Color(WallpaperImage.DIM_COLOR).copy(alpha = dim / 100f)))
            }
        }
    }
}

/** A slider tile in the page's own tile shapes, so the editor's sliders look like the page's. */
@Composable
private fun EditorTile(position: TilePosition, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().clip(TonalShapes.of(position)).background(TonalColors.Tile)) { content() }
}
