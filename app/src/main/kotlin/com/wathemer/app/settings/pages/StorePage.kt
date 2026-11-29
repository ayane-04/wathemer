// The theme store: everyone's themes by category, a page for each, and Get, Update or Apply.
// The store's state lives in StoreSession, so leaving this screen loses neither the list nor a download.
package com.wathemer.app.settings.pages

import android.content.Context
import android.graphics.Bitmap
import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.wathemer.app.settings.components.ConfirmDialog
import com.wathemer.app.settings.components.NoticeDialog
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.prefs.ThemeDoc
import com.wathemer.app.settings.prefs.ThemeLibrary
import com.wathemer.app.settings.preview.ThemeSnapshot
import com.wathemer.app.settings.preview.WaPreview
import com.wathemer.app.settings.preview.WaPreviewKind
import com.wathemer.app.settings.preview.snapshotFromPrefs
import com.wathemer.app.settings.tonal.DialogTextButton
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.MenuAction
import com.wathemer.app.settings.tonal.NoteRow
import com.wathemer.app.settings.tonal.PageTitle
import com.wathemer.app.settings.tonal.PreviewCard
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalPress
import com.wathemer.app.settings.tonal.TonalTopBar
import com.wathemer.app.settings.tonal.TonalType
import com.wathemer.app.store.StoreAsset
import com.wathemer.app.store.StoreImages
import com.wathemer.app.store.StoreIndex
import com.wathemer.app.store.StoreInstall
import com.wathemer.app.store.StorePreview
import com.wathemer.app.store.StoreSession
import com.wathemer.app.store.StoreTheme
import com.wathemer.app.store.storeContents
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where the store's pictures and theme previews come from; a preview supplies its own so no render reaches the network. */
internal interface StoreSource {
    fun cachedImage(asset: StoreAsset, width: Int): Bitmap?

    suspend fun image(context: Context, asset: StoreAsset, width: Int, height: Int): Bitmap?

    fun preview(context: Context, theme: StoreTheme): StorePreview.Ready?
}

private object LiveStoreSource : StoreSource {
    override fun cachedImage(asset: StoreAsset, width: Int): Bitmap? = StoreImages.cached(asset, width)

    override suspend fun image(context: Context, asset: StoreAsset, width: Int, height: Int): Bitmap? =
        StoreImages.load(context, asset, width, height)

    override fun preview(context: Context, theme: StoreTheme): StorePreview.Ready? = StorePreview.load(context, theme)
}

internal val LocalStoreSource = staticCompositionLocalOf<StoreSource> { LiveStoreSource }

/** The store's list, or one theme's page. */
@Composable
fun StorePage() {
    val host = LocalPageHost.current
    val prefs = host.prefs
    val onMessage = host.onMessage
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snapshot = host.snapshot
    val view by StoreSession.view
    val index = view.loaded?.index?.takeIf { view.status != StoreSession.Status.NewerSchema }

    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf<Map<String, ThemeLibrary.Slot>>(emptyMap()) }
    var reloadSaved by remember { mutableIntStateOf(0) }
    var applying by remember { mutableStateOf<ThemeLibrary.Slot?>(null) }
    var updating by remember { mutableStateOf<StoreTheme?>(null) }
    var notice by remember { mutableStateOf<List<String>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        StoreSession.watch(true)
        onDispose { StoreSession.watch(false) }
    }
    LaunchedEffect(Unit) { StoreSession.open(context) }
    LaunchedEffect(reloadSaved) { saved = withContext(Dispatchers.IO) { savedByStoreId(context) } }

    // The system closes a cached app's sockets soon after it leaves the screen, so the screen stays on while one runs.
    val running by remember { derivedStateOf { StoreSession.downloads.values.any { it is StoreSession.Download.Running } } }
    val hostView = LocalView.current
    DisposableEffect(running) {
        hostView.keepScreenOn = running
        onDispose { hostView.keepScreenOn = false }
    }

    val finishedId by remember {
        derivedStateOf { StoreSession.downloads.entries.firstOrNull { it.value is StoreSession.Download.Finished }?.key }
    }
    LaunchedEffect(finishedId) {
        val id = finishedId ?: return@LaunchedEffect
        val done = StoreSession.downloads[id] as? StoreSession.Download.Finished ?: return@LaunchedEffect
        StoreSession.consume(id)
        StoreSession.messageFor(done.theme, done.result, onScreen = true)?.let(onMessage)
        val added = done.result as? StoreInstall.Result.Added ?: return@LaunchedEffect
        reloadSaved++
        // Two dialogs at once reads as a mess; when there is something to say, say it and let them tap Apply.
        if (added.problems.isNotEmpty()) notice = added.problems else applying = added.slot
    }

    fun apply(slot: ThemeLibrary.Slot) {
        if (busy) {
            onMessage("Still finishing the last one.")
            return
        }
        busy = true
        scope.launch {
            try {
                val report = applyThemeFile(context, prefs, snapshot, slot.file, keepUndo = true)
                onMessage(report.message)
                if (report.notes.isNotEmpty()) notice = report.notes
            } finally {
                busy = false
            }
        }
    }

    // After process death the list may not be back yet, or the theme may have left the store: the list shows instead.
    val theme = openId?.let { id -> index?.themes?.firstOrNull { it.id == id } }
    // One back for the arrow and the gesture alike: the page closes first, then the store.
    val onBack: () -> Unit = { if (theme != null) openId = null else host.nav.pop() }
    BackHandler(enabled = theme != null) { openId = null }

    StoreContent(
        view = view,
        index = index,
        theme = theme,
        category = category,
        onCategory = { category = it },
        saved = saved,
        downloads = StoreSession.downloads,
        onOpen = { openId = it.id },
        onBack = onBack,
        onRefresh = { StoreSession.refresh(context) },
        onGet = { theme?.let { t -> if (saved[t.id] != null) updating = t else StoreSession.get(context, t) } },
        onApply = { applying = it },
        onCancel = { theme?.let { t -> StoreSession.cancel(t.id) } },
    )

    applying?.let { slot ->
        ConfirmDialog(
            title = "Apply ${slot.doc.name}?",
            body = applyBody(slot.doc),
            confirmLabel = "Apply",
            onConfirm = { applying = null; apply(slot) },
            onDismiss = { applying = null },
        )
    }

    updating?.let { t ->
        val held = saved[t.id]?.doc?.store?.version
        ConfirmDialog(
            title = "Update ${t.name}?",
            body = held?.let { "Replaces version $it." } ?: "Replaces your saved copy.",
            confirmLabel = "Update",
            onConfirm = { updating = null; StoreSession.get(context, t) },
            onDismiss = { updating = null },
        )
    }

    if (notice.isNotEmpty()) {
        NoticeDialog(notice) { notice = emptyList() }
    }
}

/** The page without its session, effects and dialogs: a preview hands it a list, a theme to open and a state for each download. */
@Composable
internal fun StoreContent(
    view: StoreSession.View,
    index: StoreIndex?,
    theme: StoreTheme?,
    category: String?,
    onCategory: (String) -> Unit,
    saved: Map<String, ThemeLibrary.Slot>,
    downloads: Map<String, StoreSession.Download>,
    onOpen: (StoreTheme) -> Unit,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onGet: () -> Unit,
    onApply: (ThemeLibrary.Slot) -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    val title = theme?.name ?: Screen.ThemeStore.title
    // Above the switch to a theme's page, so the grid is where it was left when back closes the page.
    val gridState = rememberLazyGridState()
    Scaffold(containerColor = TonalColors.Bg) { inner ->
        // The bar hides its title from the tree, and this page has no large title to carry it, so the pane does.
        Column(modifier = Modifier.fillMaxSize().padding(inner).semantics { paneTitle = title }) {
            TonalTopBar(
                title = PageTitle.Text(title),
                showBack = true,
                onBack = onBack,
                menu = listOf(MenuAction("Refresh", onRefresh)),
            )
            if (theme != null) {
                ThemePage(
                    context = context,
                    theme = theme,
                    saved = saved[theme.id],
                    download = downloads[theme.id],
                    onGet = onGet,
                    onApply = onApply,
                    onCancel = onCancel,
                )
            } else {
                StoreList(context, view, index, category, onCategory, saved, downloads, onOpen, gridState)
            }
        }
    }
}

// ── The list ─────────────────────────────────────────────────────────────

private val TileShape = RoundedCornerShape(TonalDims.CellRadius)
private val TileTextH = 14.dp
private val TileTextTop = 10.dp
private val TileTextBottom = 12.dp

@Composable
private fun ColumnScope.StoreList(
    context: Context,
    view: StoreSession.View,
    index: StoreIndex?,
    category: String?,
    onCategory: (String) -> Unit,
    saved: Map<String, ThemeLibrary.Slot>,
    downloads: Map<String, StoreSession.Download>,
    onOpen: (StoreTheme) -> Unit,
    gridState: LazyGridState,
) {
    statusLine(context, view, index)?.let { StoreNote(it) }
    if (index == null) return
    if (index.themes.isEmpty()) {
        StoreNote("No themes yet.")
        return
    }
    val current = index.categories.firstOrNull { it.id == category } ?: index.categories.first()
    PillTabs(index.categories.map { it.id to it.name }, current.id, onCategory)
    val themes = index.themes.filter { it.category == current.id }
    if (themes.isEmpty()) {
        StoreNote("No ${current.name} themes yet.")
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        state = gridState,
        modifier = Modifier.weight(1f).fillMaxWidth(),
        contentPadding = PaddingValues(start = TonalDims.PageSide, end = TonalDims.PageSide, top = 4.dp, bottom = TonalDims.PageBottom),
        horizontalArrangement = Arrangement.spacedBy(TonalDims.GridGap),
        verticalArrangement = Arrangement.spacedBy(TonalDims.GridGap),
    ) {
        items(themes, key = { it.id }, contentType = { "theme" }) { t ->
            ThemeTile(t, saved[t.id], downloads[t.id]) { onOpen(t) }
        }
    }
}

/** A status or empty line, with the room a note gets above and below it. */
@Composable
private fun StoreNote(text: String) {
    Box(Modifier.padding(vertical = TonalDims.NoteGap)) { NoteRow(text) }
}

/** A row of pills, one selected: the store's categories, and the preview's Home and Chat. */
@Composable
private fun PillTabs(
    tabs: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    padding: PaddingValues = PaddingValues(horizontal = TonalDims.PageSide, vertical = 8.dp),
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(padding),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for ((id, label) in tabs) {
            val on = id == selected
            Text(
                label,
                style = if (on) TonalType.SegmentSelected else TonalType.Segment,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (on) TonalColors.CoralTonal else TonalColors.Tile)
                    .clickable(interactionSource = null, indication = TonalPress, role = Role.Tab) { onSelect(id) }
                    .semantics { this.selected = on }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun ThemeTile(theme: StoreTheme, saved: ThemeLibrary.Slot?, download: StoreSession.Download?, onClick: () -> Unit) {
    val state = stateOf(theme, saved, download)
    val marks = marksOf(theme)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(TileShape)
            .background(TonalColors.Tile)
            .clickable(interactionSource = null, indication = TonalPress, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = "${theme.name} by ${theme.author}" + (state?.let { ", $it" } ?: "")
            },
    ) {
        StoreImage(theme.thumb, Modifier.fillMaxWidth().aspectRatio(9f / 16f), ContentScale.Crop)
        Column(Modifier.padding(start = TileTextH, end = TileTextH, top = TileTextTop, bottom = TileTextBottom)) {
            Text(theme.name, style = TonalType.SliderTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("by ${theme.author}", style = TonalType.ResultPath, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val line = state ?: marks
            if (line.isNotEmpty()) {
                Text(
                    line,
                    style = TonalType.PickLabel,
                    color = if (state != null) TonalColors.CoralBright else TonalColors.Subtle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// ── One theme ────────────────────────────────────────────────────────────

/** A store theme's header, and the snapshot it would give over this phone's settings; null when it cannot be had. */
private class PreviewState(val doc: ThemeDoc, val snapshot: ThemeSnapshot?)

@Composable
private fun ThemePage(
    context: Context,
    theme: StoreTheme,
    saved: ThemeLibrary.Slot?,
    download: StoreSession.Download?,
    onGet: () -> Unit,
    onApply: (ThemeLibrary.Slot) -> Unit,
    onCancel: () -> Unit,
) {
    val prefs = LocalPageHost.current.prefs
    val source = LocalStoreSource.current
    val pages = theme.shots.ifEmpty { listOf(theme.thumb) }
    val pager = rememberPagerState { pages.size }
    val pagerHeight = (LocalConfiguration.current.screenHeightDp * 0.55f).dp
    val preview by produceState<PreviewState?>(null, theme.id, theme.version) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                source.preview(context, theme)?.let { ready ->
                    val after = ThemeLibrary.previewPrefs(prefs, ready.doc, ready.wallpaper?.absolutePath)
                    PreviewState(ready.doc, after?.let { snapshotFromPrefs(it) })
                }
            }.getOrNull()
        }
    }
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = TonalDims.PageBottom)) {
        HorizontalPager(
            state = pager,
            contentPadding = PaddingValues(horizontal = 48.dp),
            pageSpacing = 12.dp,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(pagerHeight),
        ) { page ->
            StoreImage(
                pages[page],
                Modifier
                    .fillMaxSize()
                    .clip(TileShape)
                    .semantics { contentDescription = "Screenshot ${page + 1} of ${pages.size}" },
                ContentScale.Fit,
            )
        }
        if (pages.size > 1) PageDots(pages.size, pager.currentPage)
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = TonalDims.PageSide, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("by ${theme.author}", style = TonalType.RowSub)
            if (theme.description.isNotEmpty()) {
                Text(theme.description, style = TonalType.Note, color = TonalColors.Fg)
            }
            ContentsChips(storeContents(preview?.doc, theme.carries), theme.id)
            Text(factsOf(context, theme), style = TonalType.ResultPath)
            Spacer(Modifier.height(8.dp))
            ThemeAction(theme, saved, download, onGet, onApply, onCancel)
            preview?.snapshot?.let { PreviewPanel(theme.id, it) }
        }
    }
}

/** What the theme brings, as chips; past [MAX_CONTENTS] the rest wait behind "+N more". */
@Composable
private fun ContentsChips(items: List<String>, key: String) {
    if (items.isEmpty()) return
    var all by rememberSaveable(key) { mutableStateOf(false) }
    val shown = if (all || items.size <= MAX_CONTENTS) items else items.take(MAX_CONTENTS - 1)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (item in shown) Chip(item, TonalColors.Fg)
        if (shown.size < items.size) Chip("+${items.size - shown.size} more", TonalColors.CoralBright) { all = true }
    }
}

@Composable
private fun Chip(text: String, color: Color, onClick: (() -> Unit)? = null) {
    Text(
        text,
        style = TonalType.Chip,
        color = color,
        modifier = Modifier
            .clip(CircleShape)
            .background(TonalColors.Tile)
            .let { if (onClick != null) it.clickable(interactionSource = null, indication = TonalPress, role = Role.Button, onClick = onClick) else it }
            .padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

/** The theme over this phone's settings, Home or Chat, as Apply would leave it. */
@Composable
private fun PreviewPanel(key: String, snapshot: ThemeSnapshot) {
    var tab by rememberSaveable(key) { mutableStateOf("home") }
    val height = (LocalConfiguration.current.screenHeightDp * 0.45f).dp
    Spacer(Modifier.height(8.dp))
    PillTabs(listOf("home" to "Home", "chat" to "Chat"), tab, { tab = it }, PaddingValues(vertical = 4.dp))
    PreviewCard(height, Color(snapshot.background), height) {
        WaPreview(if (tab == "home") WaPreviewKind.HomeFull else WaPreviewKind.ChatBubbles, snapshot, Modifier.fillMaxSize())
    }
    Text("No glass or font in this preview.", style = TonalType.ResultPath, color = TonalColors.Subtle)
}

private const val MAX_CONTENTS = 4

@Composable
private fun PageDots(count: Int, current: Int) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        repeat(count) { i ->
            Box(
                Modifier
                    .size(6.dp)
                    .background(if (i == current) TonalColors.Fg else TonalColors.Subtle, CircleShape),
            )
        }
    }
}

@Composable
private fun ThemeAction(
    theme: StoreTheme,
    saved: ThemeLibrary.Slot?,
    download: StoreSession.Download?,
    onGet: () -> Unit,
    onApply: (ThemeLibrary.Slot) -> Unit,
    onCancel: () -> Unit,
) {
    val held = saved?.doc?.store?.version ?: 0
    when {
        download is StoreSession.Download.Running -> {
            val fraction = if (download.size > 0) (download.received.toFloat() / download.size).coerceIn(0f, 1f) else 0f
            val percent = (fraction * 100).toInt()
            LinearProgressIndicator(
                progress = { fraction },
                color = TonalColors.Coral,
                trackColor = TonalColors.Track,
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Downloading, $percent percent" },
            )
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("$percent%", style = TonalType.RowState, modifier = Modifier.weight(1f))
                DialogTextButton("Cancel", onCancel, strong = true)
            }
        }
        !theme.usable -> Text("Needs a newer WaThemer.", style = TonalType.RowSub)
        saved != null && held >= theme.version -> CoralButton("Apply") { onApply(saved) }
        saved != null -> {
            CoralButton("Update", onGet)
            Text("You have version $held.", style = TonalType.ResultPath)
        }
        else -> CoralButton("Get", onGet)
    }
}

/** The filled action of the theme page: deep coral with white text, as the colour sheet's Apply. */
@Composable
private fun CoralButton(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(TonalDims.ButtonHeight),
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(containerColor = TonalColors.CoralDeep, contentColor = Color.White),
    ) { Text(label, style = TonalType.Button, color = LocalContentColor.current) }
}

// ── Pictures ─────────────────────────────────────────────────────────────

/** A store picture decoded at the size it is drawn; a plain surface until it arrives, and if it never does. */
@Composable
private fun StoreImage(asset: StoreAsset, modifier: Modifier, scale: ContentScale) {
    val context = LocalContext.current
    val source = LocalStoreSource.current
    BoxWithConstraints(modifier.background(TonalColors.PreviewBg)) {
        val w = if (constraints.hasBoundedWidth) constraints.maxWidth else 360
        val h = if (constraints.maxHeight != Constraints.Infinity) constraints.maxHeight else w * 16 / 9
        val bitmap by produceState(source.cachedImage(asset, w), asset.sha256, w) {
            if (value == null) value = source.image(context, asset, w, h)
        }
        bitmap?.let { b ->
            val image = remember(b) { b.asImageBitmap() }
            Image(image, contentDescription = null, contentScale = scale, modifier = Modifier.fillMaxSize())
        }
    }
}

// ── Words ────────────────────────────────────────────────────────────────

private fun statusLine(context: Context, view: StoreSession.View, index: StoreIndex?): String? {
    val loaded = view.loaded
    return when (view.status) {
        StoreSession.Status.NewerSchema -> "Update WaThemer to see these themes."
        StoreSession.Status.NotAvailable -> "Store not available right now."
        StoreSession.Status.Busy -> "Store busy. Try again in a few minutes."
        StoreSession.Status.Unreachable ->
            if (loaded == null) "Couldn't reach the store."
            else "Couldn't reach the store. Showing the list from ${dayOf(context, loaded.checkedAt)}."
        StoreSession.Status.Unverified ->
            if (loaded == null) "Couldn't verify the store's list."
            else "Couldn't verify the newest list. Showing the last good one."
        StoreSession.Status.Checking, StoreSession.Status.Idle -> when {
            loaded == null -> "Loading"
            // Informational only: a phone's clock is not trusted to refuse anything.
            index != null && index.expires.isNotEmpty() && LocalDate.now().toString() > index.expires ->
                runCatching { "Not updated since ${dayOf(context, Instant.parse(index.generated).toEpochMilli())}." }
                    .getOrDefault("Not updated for a while.")
            else -> null
        }
    }
}

/** What a tile or the page says about a theme's state here; null when it is simply there to get. */
private fun stateOf(theme: StoreTheme, saved: ThemeLibrary.Slot?, download: StoreSession.Download?): String? {
    val held = saved?.doc?.store?.version ?: 0
    return when {
        download is StoreSession.Download.Running ->
            if (download.size > 0) "${download.received * 100 / download.size}%" else "Downloading"
        !theme.usable -> "Needs a newer WaThemer"
        saved != null && held >= theme.version -> "Saved"
        saved != null -> "Update"
        else -> null
    }
}

private fun marksOf(theme: StoreTheme): String = listOfNotNull(
    "Wallpaper".takeIf { "wallpaper" in theme.carries },
    "Font".takeIf { "font" in theme.carries },
    "Liquid Glass".takeIf { "glass" in theme.carries },
).joinToString(" · ")

private fun factsOf(context: Context, theme: StoreTheme): String {
    val parts = mutableListOf<String>()
    parts += "Version ${theme.version}"
    parts += Formatter.formatShortFileSize(context, theme.fileSize)
    if (theme.updated.isNotEmpty()) {
        runCatching { LocalDate.parse(theme.updated) }.getOrNull()?.let {
            parts += "Updated " + DateFormat.getMediumDateFormat(context).format(Date.from(it.atStartOfDay(ZoneOffset.UTC).toInstant()))
        }
    }
    return parts.joinToString(" · ")
}

private fun dayOf(context: Context, millis: Long): String = DateFormat.getMediumDateFormat(context).format(Date(millis))

/** The newest saved copy of each store theme, by its store id. */
private fun savedByStoreId(context: Context): Map<String, ThemeLibrary.Slot> {
    val out = HashMap<String, ThemeLibrary.Slot>()
    for (slot in ThemeLibrary.list(context)) {
        val ref = slot.doc.store ?: continue
        if (ref.version > (out[ref.id]?.doc?.store?.version ?: 0)) out[ref.id] = slot
    }
    return out
}
