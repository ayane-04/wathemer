// The theme store; its state lives in StoreSession, so leaving the screen loses neither the list nor a download.
package com.wathemer.app.settings.pages

import android.content.Context
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.wathemer.app.settings.components.ConfirmDialog
import com.wathemer.app.settings.components.NoticeDialog
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.prefs.EmojiSetLibrary
import com.wathemer.app.settings.prefs.IconPackLibrary
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.prefs.ThemeLibrary
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.MenuAction
import com.wathemer.app.settings.tonal.NoteRow
import com.wathemer.app.settings.tonal.PageTitle
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalTopBar
import com.wathemer.app.store.StoreEmoji
import com.wathemer.app.store.StoreFiles
import com.wathemer.app.store.StoreIndex
import com.wathemer.app.store.StoreInstall
import com.wathemer.app.store.StoreItem
import com.wathemer.app.store.StoreKind
import com.wathemer.app.store.StorePack
import com.wathemer.app.store.StoreSession
import com.wathemer.app.store.StoreTheme
import com.wathemer.app.store.StoreWallpaper
import com.wathemer.app.util.EmojiSets
import com.wathemer.app.util.IconPacks
import java.time.Instant
import java.time.LocalDate
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The store on the tab [start] names (the first tab when null): its lists, or one entry's page. */
@Composable
fun StorePage(start: String? = null) {
    val host = LocalPageHost.current
    val prefs = host.prefs
    val onMessage = host.onMessage
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snapshot = host.snapshot
    val view by StoreSession.view
    val index = view.loaded?.index?.takeIf { view.status != StoreSession.Status.NewerSchema }

    var tab by rememberSaveable { mutableStateOf(start) }
    var seeAll by rememberSaveable { mutableStateOf<String?>(null) }
    var openKey by rememberSaveable { mutableStateOf<String?>(null) }
    var have by remember { mutableStateOf(StoreHave()) }
    var reloadHave by remember { mutableIntStateOf(0) }
    var applying by remember { mutableStateOf<ThemeLibrary.Slot?>(null) }
    var updating by remember { mutableStateOf<StoreItem?>(null) }
    var notice by remember { mutableStateOf<List<String>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        StoreSession.watch(true)
        onDispose { StoreSession.watch(false) }
    }
    LaunchedEffect(Unit) { StoreSession.open(context) }
    LaunchedEffect(reloadHave) { have = withContext(Dispatchers.IO) { loadHave(context, prefs) } }

    // The system closes a cached app's sockets soon after it leaves the screen, so the screen stays on while one runs.
    val running by remember { derivedStateOf { StoreSession.downloads.values.any { it is StoreSession.Download.Running } } }
    val hostView = LocalView.current
    DisposableEffect(running) {
        hostView.keepScreenOn = running
        onDispose { hostView.keepScreenOn = false }
    }

    val finishedKey by remember {
        derivedStateOf { StoreSession.downloads.entries.firstOrNull { it.value is StoreSession.Download.Finished }?.key }
    }
    LaunchedEffect(finishedKey) {
        val key = finishedKey ?: return@LaunchedEffect
        val done = StoreSession.downloads[key] as? StoreSession.Download.Finished ?: return@LaunchedEffect
        StoreSession.consume(key)
        StoreSession.messageFor(done.item, done.result, onScreen = true)?.let(onMessage)
        when (val result = done.result) {
            is StoreInstall.Result.Added -> {
                reloadHave++
                // Two dialogs at once reads as a mess; when there is something to say, say it and let them tap Apply.
                if (result.problems.isNotEmpty()) notice = result.problems else applying = result.slot
            }
            is StoreInstall.Result.PackAdded -> {
                reloadHave++
                if (result.problems.isNotEmpty()) notice = result.problems
            }
            is StoreInstall.Result.WallpaperSaved -> reloadHave++
            is StoreInstall.Result.EmojiAdded -> reloadHave++
            else -> Unit
        }
    }

    fun applyTheme(slot: ThemeLibrary.Slot) {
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

    fun applyPack(pack: StorePack) {
        prefs.iconPack = pack.id
        reloadHave++
        onMessage("${pack.name} is your icon pack.")
    }

    fun applyEmoji(set: StoreEmoji) {
        EmojiSetLibrary.pick(prefs, set.id)
        reloadHave++
        onMessage("${set.name} is your emoji style.")
    }

    fun applyWallpaper(wallpaper: StoreWallpaper) {
        if (busy) {
            onMessage("Still finishing the last one.")
            return
        }
        busy = true
        scope.launch {
            try {
                val report = applyStoreWallpaper(context, prefs, snapshot, wallpaper)
                onMessage(report.message)
                if (report.notes.isNotEmpty()) notice = report.notes
                // A copy that has gone from the phone must turn the button back into Get.
                reloadHave++
            } finally {
                busy = false
            }
        }
    }

    // After process death the list may not be back yet, or the entry may have left the store: the list shows instead.
    val open = openKey?.let { key -> index?.items?.firstOrNull { it.key == key } }
    val tabs = remember(index) { index?.let(::storeTabs).orEmpty() }
    val seeAllShown = seeAllOf(index, (tabs.firstOrNull { it.id == tab } ?: tabs.firstOrNull())?.id, seeAll) != null
    // One back for the arrow and the gesture alike: an entry's page closes first, then a see-all page, then the store.
    val onBack: () -> Unit = {
        when {
            open != null -> openKey = null
            seeAllShown -> seeAll = null
            else -> host.nav.pop()
        }
    }
    BackHandler(enabled = open != null || seeAllShown) { onBack() }

    StoreContent(
        view = view,
        index = index,
        tab = tab,
        onTab = { tab = it; seeAll = null },
        seeAll = seeAll,
        onSeeAll = { seeAll = it },
        open = open,
        onOpen = { openKey = it?.key },
        have = have,
        downloads = StoreSession.downloads,
        onBack = onBack,
        onRefresh = { StoreSession.refresh(context) },
        onGet = { item -> if (have.holds(item)) updating = item else StoreSession.get(context, item, prefs) },
        onApply = { item ->
            when (item) {
                is StoreTheme -> have.themes[item.id]?.let { applying = it }
                is StorePack -> applyPack(item)
                is StoreWallpaper -> applyWallpaper(item)
                is StoreEmoji -> applyEmoji(item)
            }
        },
        onCancel = { item -> StoreSession.cancel(item.key) },
    )

    applying?.let { slot ->
        ConfirmDialog(
            title = "Apply ${slot.doc.name}?",
            body = applyBody(slot.doc),
            confirmLabel = "Apply",
            onConfirm = { applying = null; applyTheme(slot) },
            onDismiss = { applying = null },
        )
    }

    updating?.let { item ->
        val held = have.versionOf(item)
        ConfirmDialog(
            title = "Update ${item.name}?",
            body = if (held > 0) "Replaces version $held." else "Replaces your saved copy.",
            confirmLabel = "Update",
            onConfirm = { updating = null; StoreSession.get(context, item, prefs) },
            onDismiss = { updating = null },
        )
    }

    if (notice.isNotEmpty()) {
        NoticeDialog(notice) { notice = emptyList() }
    }
}

/** The page without its session, effects and dialogs: a preview hands it a list, a tab, an entry to open and a state for each download. */
@Composable
internal fun StoreContent(
    view: StoreSession.View,
    index: StoreIndex?,
    tab: String?,
    onTab: (String) -> Unit,
    seeAll: String?,
    onSeeAll: (String?) -> Unit,
    open: StoreItem?,
    onOpen: (StoreItem?) -> Unit,
    have: StoreHave,
    downloads: Map<String, StoreSession.Download>,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onGet: (StoreItem) -> Unit,
    onApply: (StoreItem) -> Unit,
    onCancel: (StoreItem) -> Unit,
    sortMenuOpen: Boolean = false,
) {
    val context = LocalContext.current
    // Above every swap on this page, so a tab left for an entry's page is where it was when back closes the page.
    val holder = rememberSaveableStateHolder()
    val tabs = remember(index) { index?.let(::storeTabs).orEmpty() }
    var lastOpen by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(open?.key) {
        lastOpen?.takeIf { it != open?.key }?.let { holder.removeState("open:$it") }
        lastOpen = open?.key
    }
    val current = tabs.firstOrNull { it.id == tab } ?: tabs.firstOrNull()
    val seeAllPage = seeAllOf(index, current?.id, seeAll)
    val seeAllKind = seeAllPage?.kind
    val seeAllItems = seeAllPage?.items.orEmpty()
    val seeAllName = seeAllPage?.name
    val title = open?.name ?: seeAllName ?: Screen.ThemeStore.title
    Scaffold(containerColor = TonalColors.Bg) { inner ->
        // The bar hides its title from the tree, and this page has no large title to carry it, so the pane does.
        Column(modifier = Modifier.fillMaxSize().padding(inner).semantics { paneTitle = title }) {
            TonalTopBar(
                title = PageTitle.Text(title),
                showBack = true,
                onBack = onBack,
                menu = if (open == null && seeAllName == null) listOf(MenuAction("Refresh", onRefresh)) else emptyList(),
            )
            if (open != null && index != null) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    holder.SaveableStateProvider("open:${open.key}") {
                        StoreItemPage(
                            item = open,
                            index = index,
                            have = have,
                            downloads = downloads,
                            onOpen = { onOpen(it) },
                            onMore = {
                                onOpen(null)
                                when (open) {
                                    is StoreTheme -> onTab(themeTab(open.category))
                                    is StoreWallpaper -> { onTab(TAB_WALLPAPERS); onSeeAll(open.category) }
                                    is StorePack -> { onTab(TAB_PACKS); onSeeAll(null) }
                                    is StoreEmoji -> { onTab(TAB_EMOJI); onSeeAll(null) }
                                }
                            },
                        )
                    }
                }
                val host = LocalPageHost.current
                val density = LocalDensity.current
                // A message would cover the bar's button, so the root raises messages by the bar's height.
                DisposableEffect(Unit) { onDispose { host.messageLift = 0.dp } }
                Box(Modifier.onSizeChanged { host.messageLift = with(density) { it.height.toDp() } }) {
                    StoreActionBar(
                        item = open,
                        have = have,
                        download = downloads[open.key],
                        onGet = { onGet(open) },
                        onApply = { onApply(open) },
                        onCancel = { onCancel(open) },
                    )
                }
                return@Column
            }
            statusLine(context, view, index)?.let { StoreNote(it) }
            if (index == null) return@Column
            if (current == null) {
                StoreNote("No themes yet.")
                return@Column
            }
            if (seeAllName == null) StoreTabStrip(tabs, current.id, onTab)
            val page = Modifier.weight(1f).fillMaxWidth()
            holder.SaveableStateProvider("tab:${current.id}:${if (seeAllName == null) "" else seeAll}") {
                when {
                    seeAllName != null && seeAllKind != null ->
                        StoreSeeAllPage(seeAllKind, seeAllItems, have, downloads, onOpen, page, sortMenuOpen)
                    current.id == TAB_WALLPAPERS ->
                        StoreShelvesTab(StoreKind.WALLPAPER, index.wallpaperCategories, index.wallpapers, have, downloads, onOpen, onSeeAll, page)
                    current.id == TAB_PACKS ->
                        StoreShelvesTab(StoreKind.PACK, index.packCategories, index.packs, have, downloads, onOpen, onSeeAll, page)
                    current.id == TAB_EMOJI ->
                        StoreShelvesTab(StoreKind.EMOJI, index.emojiCategories, index.emojis, have, downloads, onOpen, onSeeAll, page)
                    else -> StoreThemeTab(index.themes.filter { themeTab(it.category) == current.id }, have, downloads, onOpen, page, sortMenuOpen)
                }
            }
        }
    }
}

/** A see-all page: one category of wallpapers, icon packs or emoji sets, with a name and something in it. */
private class SeeAllPage(val kind: StoreKind, val items: List<StoreItem>, val name: String)

/** The see-all page of [category] on tab [tabId]; only wallpapers, icon packs and emoji sets have one, and only for a non-empty category. */
private fun seeAllOf(index: StoreIndex?, tabId: String?, category: String?): SeeAllPage? {
    if (index == null || category == null) return null
    val kind = seeAllKind(tabId) ?: return null
    val (all, categories) = shelfOf(index, kind)
    val items = all.filter { it.category == category }
    val name = categories.firstOrNull { it.id == category }?.name
    return if (items.isEmpty() || name == null) null else SeeAllPage(kind, items, name)
}

// ── Words ────────────────────────────────────────────────────────────────

/** A status or empty line, with the room a note gets above and below it. */
@Composable
private fun StoreNote(text: String) {
    Box(Modifier.padding(vertical = TonalDims.NoteGap)) { NoteRow(text) }
}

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

private fun dayOf(context: Context, millis: Long): String = DateFormat.getMediumDateFormat(context).format(Date(millis))

// ── What this phone keeps ────────────────────────────────────────────────

/** What the phone keeps of every kind, read off the main thread. */
private fun loadHave(context: Context, prefs: Prefs): StoreHave {
    val imported = IconPackLibrary.list(context, prefs)
    val inUse = IconPacks.resolve(prefs.iconPack, imported.map { it.id })
    val name = imported.firstOrNull { it.id == inUse }?.name ?: "Default"
    val sets = EmojiSetLibrary.list(context, prefs)
    val setInUse = EmojiSets.resolve(prefs.emojiSet, sets.map { it.id })
    return StoreHave(
        themes = savedByStoreId(context),
        packs = imported.associateBy { it.id },
        wallpapers = StoreFiles.savedWallpaperVersions(context),
        packInUse = inUse,
        packInUseName = name,
        emoji = sets.associateBy { it.id },
        emojiInUse = setInUse,
        emojiInUseName = sets.firstOrNull { it.id == setInUse }?.name ?: EmojiSetLibrary.WHATSAPP,
    )
}

/** The newest saved copy of each store theme, by its store id. */
private fun savedByStoreId(context: Context): Map<String, ThemeLibrary.Slot> {
    val out = HashMap<String, ThemeLibrary.Slot>()
    for (slot in ThemeLibrary.list(context)) {
        val ref = slot.doc.store ?: continue
        if (ref.version > (out[ref.id]?.doc?.store?.version ?: 0)) out[ref.id] = slot
    }
    return out
}
