// The Chat themes page; entries only come from WhatsApp's chat menu, which hands over the chat, as this app cannot list chats itself.
package com.wathemer.app.settings.pages

import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.wathemer.app.settings.components.ConfirmDialog
import com.wathemer.app.settings.components.DialogAction
import com.wathemer.app.settings.components.DialogDismiss
import com.wathemer.app.settings.components.NoticeDialog
import com.wathemer.app.settings.components.ThemeDialog
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.prefs.BubbleStyles
import com.wathemer.app.settings.prefs.ChatThemeLibrary
import com.wathemer.app.settings.prefs.ChatWallpaperLibrary
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.prefs.ThemeDoc
import com.wathemer.app.settings.prefs.ThemeFile
import com.wathemer.app.settings.prefs.ThemeLibrary
import com.wathemer.app.settings.prefs.TickStyles
import com.wathemer.app.settings.preview.ThemeSnapshot
import com.wathemer.app.settings.preview.WaPreview
import com.wathemer.app.settings.preview.WaPreviewKind
import com.wathemer.app.settings.registry.Setting
import com.wathemer.app.settings.tonal.DialogButtons
import com.wathemer.app.settings.tonal.DialogTextButton
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.MainSwitchBar
import com.wathemer.app.settings.tonal.NoteRow
import com.wathemer.app.settings.tonal.PreviewCard
import com.wathemer.app.settings.tonal.ThemeRow
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalPage
import com.wathemer.app.settings.tonal.TonalType
import com.wathemer.app.settings.tonal.designHeightOf
import com.wathemer.app.settings.tonal.rememberPref
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Set by MainActivity from the hand-off Intent, taken once by the screen. Process-level, so an Activity recreation keeps it. */
internal val pendingChatThemeRequest = mutableStateOf<ChatRequest?>(null)

private val BodyGap = 14.dp
private val PreviewHeight = 200.dp

/** The mock that shows a chat's header, bubbles, ticks, wallpaper and input bar at once. */
private val PreviewKind = WaPreviewKind.ChatInputBar

@Composable
fun ChatThemesRoute() {
    val host = LocalPageHost.current
    val prefs = host.prefs
    val onMessage = host.onMessage
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val enabled = rememberPref({ prefs.chatThemesEnabled }, { prefs.chatThemesEnabled = it })
    var entries by remember { mutableStateOf(ChatThemeLibrary.all(prefs)) }
    // Null while the saved themes are read, so the chooser does not flash its empty state.
    var themes by remember { mutableStateOf<List<ThemeLibrary.Slot>?>(null) }
    var editing by remember { mutableStateOf<ChatThemeLibrary.Entry?>(null) }
    var removing by remember { mutableStateOf<ChatThemeLibrary.Entry?>(null) }
    // The chat a theme is being chosen for, then the theme it is previewed with.
    var choosing by remember { mutableStateOf<ChatRequest?>(null) }
    var previewing by remember { mutableStateOf<Pair<ChatRequest, ThemeLibrary.Slot>?>(null) }
    var notice by remember { mutableStateOf<List<String>>(emptyList()) }
    var saving by remember { mutableStateOf(false) }
    // What this phone shows of a theme: glass bubbles take no fills, a shape only where glass shapes masks, and the wallpaper has its own switch.
    val solidBubbles = !(prefs.glassEnabled && prefs.glassBubbles)
    val wallpaperOn = prefs.wallpaperEnabled
    val shapedGlass = prefs.glassShapedBubbles && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    fun refresh() { entries = ChatThemeLibrary.all(prefs) }

    LaunchedEffect(Unit) { themes = withContext(Dispatchers.IO) { ThemeLibrary.list(context) } }

    // The hand-off, taken once: a chat already here opens its editor, a new one goes straight to the chooser.
    val pending by pendingChatThemeRequest
    LaunchedEffect(pending) {
        val request = pending ?: return@LaunchedEffect
        pendingChatThemeRequest.value = null
        val existing = entries.firstOrNull { it.jid == request.jid }
        if (existing != null) editing = existing else choosing = request
    }

    fun apply(chat: ChatRequest, slot: ThemeLibrary.Slot) {
        saving = true
        scope.launch {
            // Off main, and NonCancellable: leaving the screen must not save the picture and skip the list write.
            withContext(NonCancellable) {
                val app = context.applicationContext
                val outcome = withContext(Dispatchers.IO) { ChatThemeLibrary.put(app, prefs, chat.jid, chat.name, slot.file) }
                saving = false
                when (outcome) {
                    is ChatThemeLibrary.PutResult.Done -> {
                        refresh()
                        editing = outcome.entry
                        // The editor reopens at once and its scrim would cover a snackbar, so this one is a Toast.
                        Toast.makeText(context, "${outcome.entry.theme} set for ${outcome.entry.name}.", Toast.LENGTH_SHORT).show()
                        if (outcome.problems.isNotEmpty()) notice = outcome.problems
                    }
                    ChatThemeLibrary.PutResult.Unreadable -> onMessage("Couldn't read that theme.")
                    ChatThemeLibrary.PutResult.Full -> onMessage("Max ${ChatThemeLibrary.MAX_ENTRIES} chat themes. Remove one first.")
                }
            }
        }
    }

    ChatThemesContent(
        enabled = enabled.value,
        onToggle = { enabled.set(it) },
        entries = entries,
        solidBubbles = solidBubbles,
        wallpaperOn = wallpaperOn,
        shapedGlass = shapedGlass,
        saving = saving,
        onOpen = { editing = it },
    )

    editing?.let { entry ->
        ChatThemeEditor(
            entry = entry,
            base = host.snapshot.value,
            solidBubbles = solidBubbles,
            wallpaperOn = wallpaperOn,
            shapedGlass = shapedGlass,
            onChoose = {
                editing = null
                choosing = ChatRequest(entry.jid, entry.name)
            },
            onRemove = { removing = entry },
            onDismiss = { editing = null },
        )
    }

    choosing?.let { chat ->
        ChatThemeChooser(
            chat = chat,
            themes = themes,
            solidBubbles = solidBubbles,
            wallpaperOn = wallpaperOn,
            shapedGlass = shapedGlass,
            onPick = { slot ->
                choosing = null
                previewing = chat to slot
            },
            onOpenSaved = {
                choosing = null
                host.nav.push(Screen.Themes)
            },
            onDismiss = { choosing = null },
        )
    }

    previewing?.let { (chat, slot) ->
        ChatThemeConfirm(
            chat = chat,
            slot = slot,
            base = host.snapshot.value,
            solidBubbles = solidBubbles,
            wallpaperOn = wallpaperOn,
            onUse = {
                previewing = null
                apply(chat, slot)
            },
            onBack = {
                previewing = null
                choosing = chat
            },
            onDismiss = { previewing = null },
        )
    }

    removing?.let { entry ->
        ConfirmDialog(
            title = "Remove ${entry.name}'s theme?",
            body = "",
            confirmLabel = "Remove",
            onConfirm = {
                removing = null
                editing = null
                scope.launch {
                    withContext(Dispatchers.IO) { ChatThemeLibrary.remove(context.applicationContext, prefs, entry) }
                    refresh()
                    onMessage("Removed ${entry.name}'s theme.")
                }
            },
            onDismiss = { removing = null },
        )
    }

    if (notice.isNotEmpty()) NoticeDialog(notice) { notice = emptyList() }
}

/** The page without its library and dialogs, so a preview can hand it entries. */
@Composable
internal fun ChatThemesContent(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    entries: List<ChatThemeLibrary.Entry>,
    solidBubbles: Boolean,
    wallpaperOn: Boolean,
    shapedGlass: Boolean = false,
    saving: Boolean,
    onOpen: (ChatThemeLibrary.Entry) -> Unit,
) {
    TonalPage(Screen.ChatThemes, dimmed = !enabled) {
        mainSwitch(Setting.CHAT_THEMES_ENABLE) { MainSwitchBar(Setting.CHAT_THEMES_ENABLE, null, enabled, onToggle) }
        when {
            saving -> note("saving") { NoteRow("Saving") }
            entries.isEmpty() -> note("none") { NoteRow("None yet. In a chat, open the menu, then Theme this chat.") }
            else -> group {
                entries.forEachIndexed { i, entry ->
                    // The index is in the key, so a chat repeated in a stored list cannot crash the page.
                    tile("$i:${entry.jid}") {
                        ThemeRow(entry.name, describe(entry, solidBubbles, wallpaperOn, shapedGlass), badgeOf(entry)) { onOpen(entry) }
                    }
                }
            }
        }
    }
}

// ── The editor ──

@Composable
internal fun ChatThemeEditor(
    entry: ChatThemeLibrary.Entry,
    base: ThemeSnapshot,
    solidBubbles: Boolean,
    wallpaperOn: Boolean,
    shapedGlass: Boolean = false,
    onChoose: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val prefs = LocalPageHost.current.prefs
    val wallpaper = remember(entry.stamp) { ChatThemeLibrary.ownWallpaper(context, prefs, entry) }
    val snapshot = remember(entry.stamp, base, solidBubbles, wallpaperOn) {
        val file = wallpaper?.let { ChatWallpaperLibrary.fileOf(context, it) }
        chatSnapshot(base, entry, file?.absolutePath, wallpaper?.dim ?: 0, wallpaper?.blur ?: 0, solidBubbles, wallpaperOn)
    }
    ThemeDialog(onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(TonalDims.DialogTitleGap)) {
            Text(entry.name, style = TonalType.DialogTitle)
            Text(describe(entry, solidBubbles, wallpaperOn, shapedGlass), style = TonalType.DialogSupport)
        }
        // The body scrolls and the dismiss stays outside it: a tall dialog on a small screen must never lose its button.
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(BodyGap)) {
            ThemePreview(snapshot)
            Column {
                DialogAction("Replace the theme", onChoose)
                DialogAction("Remove the theme", onRemove)
            }
        }
        DialogDismiss("Done", onDismiss)
    }
}

// ── The chooser and the preview ──

@Composable
internal fun ChatThemeChooser(
    chat: ChatRequest,
    themes: List<ThemeLibrary.Slot>?,
    solidBubbles: Boolean,
    wallpaperOn: Boolean,
    shapedGlass: Boolean = false,
    onPick: (ThemeLibrary.Slot) -> Unit,
    onOpenSaved: () -> Unit,
    onDismiss: () -> Unit,
) {
    ThemeDialog(onDismiss) {
        Text("Theme for ${chat.name}", style = TonalType.DialogTitle)
        if (themes != null) {
            if (themes.isEmpty()) {
                DialogAction("Open Saved themes", onOpenSaved)
            } else {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    for (slot in themes) {
                        ThemeRow(slot.doc.name, describeTheme(slot.doc, solidBubbles, wallpaperOn, shapedGlass), themeBadge(slot.doc)) { onPick(slot) }
                    }
                }
            }
        }
        DialogDismiss("Cancel", onDismiss)
    }
}

/** The chat as it would look with the theme, over this phone's settings; nothing is written until Use. */
@Composable
private fun ChatThemeConfirm(
    chat: ChatRequest,
    slot: ThemeLibrary.Slot,
    base: ThemeSnapshot,
    solidBubbles: Boolean,
    wallpaperOn: Boolean,
    onUse: () -> Unit,
    onBack: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    // The theme's picture is read from its file once, off main, under a name of its own so themes never share one.
    val loaded by produceState<LoadedTheme?>(null, slot.file.path) { value = withContext(Dispatchers.IO) { loadTheme(context, slot) } }
    val draft = loaded?.let { ChatThemeLibrary.draft(it.doc, chat.jid, chat.name) }
    ThemeDialog(onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(TonalDims.DialogTitleGap)) {
            Text("Use ${slot.doc.name}?", style = TonalType.DialogTitle)
            Text("For ${chat.name}", style = TonalType.DialogSupport)
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(BodyGap)) {
            val data = loaded
            if (data != null && draft != null) {
                val look = data.doc.wallpaper
                val image = data.wallpaper
                ThemePreview(chatSnapshot(base, draft, image?.absolutePath, look?.dim ?: 0, look?.blur ?: 0, solidBubbles, wallpaperOn))
            } else {
                Text("Loading", style = TonalType.Note)
            }
        }
        DialogButtons(Modifier.padding(top = TonalDims.DialogSupportGap)) {
            DialogTextButton("Back", onBack)
            DialogTextButton("Use", onUse, enabled = loaded != null, strong = true)
        }
    }
}

/** The card both dialogs show: the mock, laid out at its design height and scaled to the card. */
@Composable
private fun ColumnScope.ThemePreview(snapshot: ThemeSnapshot) {
    PreviewCard(PreviewHeight, Color(snapshot.background), designHeightOf(PreviewKind)) {
        WaPreview(PreviewKind, snapshot)
    }
}

// ── What a chat takes ──

/** A theme read out of its file for the preview: its header and, when it had one switched on, its wallpaper. */
private class LoadedTheme(val doc: ThemeDoc, val wallpaper: File?)

private fun loadTheme(context: Context, slot: ThemeLibrary.Slot): LoadedTheme? {
    val stage = File(context.cacheDir, "$PREVIEW_PREFIX${slot.stamp}.png")
    context.cacheDir.listFiles()?.forEach { if (it.name.startsWith(PREVIEW_PREFIX) && it != stage) it.delete() }
    val ok = runCatching { ThemeFile.load(slot.file.inputStream(), stage) }.getOrNull() as? ThemeFile.Load.Ok
    if (ok == null) {
        stage.delete()
        return null
    }
    ok.font?.delete()
    val image = ok.wallpaper?.takeIf { ok.doc.wallpaper?.enabled == true }
    if (image == null) stage.delete()
    return LoadedTheme(ok.doc, image)
}

private const val PREVIEW_PREFIX = "chat_theme_preview_"

/** [base] with what the chat will take from [entry] laid over it; the rest stays as it is. */
internal fun chatSnapshot(
    base: ThemeSnapshot,
    entry: ChatThemeLibrary.Entry,
    wallpaperPath: String?,
    dim: Int,
    blur: Int,
    solidBubbles: Boolean,
    wallpaperOn: Boolean,
): ThemeSnapshot {
    var snap = base
    val c = entry.colors
    if (c != null) {
        fun colour(key: String): Int = c[key] ?: 0
        val accent = colour(Prefs.KEY_PRIMARY)
        // The accent is not laid over the mock: a chat takes it only as the send button's fill and the link colour.
        snap = snap.copy(
            bubbleLeftText = colour(Prefs.BUBBLE_LEFT_TEXT),
            bubbleRightText = colour(Prefs.BUBBLE_RIGHT_TEXT),
            bubbleLeftDate = colour(Prefs.BUBBLE_LEFT_DATE),
            bubbleRightDate = colour(Prefs.BUBBLE_RIGHT_DATE),
            chatToolbarBg = colour(Prefs.CHAT_TOOLBAR_BG),
            chatToolbarIcons = colour(Prefs.CHAT_TOOLBAR_ICONS),
            chatHeaderTitle = colour(Prefs.CHAT_HEADER_TITLE),
            chatHeaderSubtitle = colour(Prefs.CHAT_HEADER_SUBTITLE),
            composeBarBg = colour(Prefs.COMPOSE_BAR_BG),
            composeEntryText = colour(Prefs.COMPOSE_ENTRY_TEXT),
            composeSendBg = colour(Prefs.COMPOSE_SEND_BG).takeIf { it != 0 } ?: accent,
            composeSendIcon = colour(Prefs.COMPOSE_SEND_ICON),
            composeIconTint = colour(Prefs.COMPOSE_ICON_TINT),
            linkColor = colour(Prefs.LINK_COLOR).takeIf { it != 0 } ?: accent,
        )
        if (solidBubbles) {
            snap = snap.copy(bubbleLeftBg = colour(Prefs.BUBBLE_LEFT_BG), bubbleRightBg = colour(Prefs.BUBBLE_RIGHT_BG))
        }
    }
    if (solidBubbles) {
        entry.bubbles?.let { b -> snap = snap.copy(bubbleStyleIncoming = BubbleStyles.styleOf(b.incoming), bubbleStyleOutgoing = BubbleStyles.styleOf(b.outgoing)) }
    }
    entry.ticks?.let { t -> snap = snap.copy(tickStyle = TickStyles.styleOf(t.style)) }
    if (wallpaperOn && wallpaperPath != null) {
        // A path unique to this look, so the card decodes it afresh.
        snap = snap.copy(
            wallpaperEnabled = true,
            wallpaperPath = wallpaperPath,
            wallpaperStamp = base.wallpaperStamp + entry.stamp + 1L,
            wallpaperDim = dim.coerceIn(0, 100),
            wallpaperBlur = blur.coerceIn(0, 150),
            // The chat's own picture, which Only enable for homescreen never keeps out.
            wallpaperHomeOnly = false,
        )
    }
    return snap
}

/** The line under a chat's name: the theme, then what the chat takes from it. */
private fun describe(entry: ChatThemeLibrary.Entry, solidBubbles: Boolean, wallpaperOn: Boolean, shapedGlass: Boolean): String =
    (listOf(entry.theme) + ChatThemeLibrary.parts(entry, solidBubbles, wallpaperOn, shapedGlass)).joinToString(" · ")

/** What a theme file brings, for the chooser; the same words the rows use. */
private fun describeTheme(doc: ThemeDoc, solidBubbles: Boolean, wallpaperOn: Boolean, shapedGlass: Boolean): String {
    val wallpaper = doc.wallpaper
    val parts = buildList {
        if (wallpaperOn && wallpaper != null && wallpaper.hasImage && wallpaper.enabled) add("Wallpaper")
        addAll(ChatThemeLibrary.parts(ChatThemeLibrary.draft(doc, "", ""), solidBubbles, wallpaperOn, shapedGlass))
    }
    return parts.ifEmpty { listOf("None") }.joinToString(" · ")
}

/** The accent and the incoming bubble, as two halves, the way a saved theme's row shows its accent and background. */
private fun badgeOf(entry: ChatThemeLibrary.Entry): Pair<Int, Int> {
    val c = entry.colors.orEmpty()
    val accent = c[Prefs.KEY_PRIMARY] ?: c[Prefs.BUBBLE_RIGHT_BG] ?: Prefs.DEFAULT_PRIMARY
    return accent to (c[Prefs.BUBBLE_LEFT_BG] ?: Prefs.DEFAULT_BACKGROUND)
}

private fun themeBadge(doc: ThemeDoc): Pair<Int, Int> = Pair(
    doc.colors?.get(Prefs.KEY_PRIMARY) ?: Prefs.DEFAULT_PRIMARY,
    doc.colors?.get(Prefs.KEY_BACKGROUND) ?: Prefs.DEFAULT_BACKGROUND,
)
