// One store entry's page, a theme, an icon pack, a wallpaper or an emoji set, and the action pinned under it.
package com.wathemer.app.settings.pages

import android.content.Context
import android.graphics.Bitmap
import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wathemer.app.hooks.wallpaper.BitmapDecoder
import com.wathemer.app.settings.prefs.ThemeDoc
import com.wathemer.app.settings.prefs.ThemeLibrary
import com.wathemer.app.settings.preview.ChatWallpaper
import com.wathemer.app.settings.preview.LocalPreviewWallpaper
import com.wathemer.app.settings.preview.ThemeSnapshot
import com.wathemer.app.settings.preview.Tokens
import com.wathemer.app.settings.preview.WaHomePreview
import com.wathemer.app.settings.preview.WaPreview
import com.wathemer.app.settings.preview.WaPreviewKind
import com.wathemer.app.settings.preview.snapshotFromPrefs
import com.wathemer.app.settings.preview.toTokens
import com.wathemer.app.settings.tonal.DialogTextButton
import com.wathemer.app.settings.tonal.Glyph
import com.wathemer.app.settings.tonal.GlyphIcon
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.PreviewCard
import com.wathemer.app.settings.tonal.SideSwitch
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalPress
import com.wathemer.app.settings.tonal.TonalType
import com.wathemer.app.store.StoreAsset
import com.wathemer.app.store.StoreCategory
import com.wathemer.app.store.StoreEmoji
import com.wathemer.app.store.StoreIndex
import com.wathemer.app.store.StoreItem
import com.wathemer.app.store.StorePack
import com.wathemer.app.store.StoreSession
import com.wathemer.app.store.StoreTheme
import com.wathemer.app.store.StoreWallpaper
import com.wathemer.app.store.storeContents
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The scrolling body of an entry's page; the caller pins [StoreActionBar] under it. */
@Composable
internal fun StoreItemPage(
    item: StoreItem,
    index: StoreIndex,
    have: StoreHave,
    downloads: Map<String, StoreSession.Download>,
    onOpen: (StoreItem) -> Unit,
    onMore: () -> Unit,
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = TonalDims.PageBottom)) {
        when (item) {
            is StoreTheme -> ThemeEntry(item, index, have, downloads, onOpen, onMore)
            is StorePack -> PackEntry(item, index, have, downloads, onOpen, onMore)
            is StoreWallpaper -> WallpaperEntry(item, index, have, downloads, onOpen, onMore)
            is StoreEmoji -> EmojiEntry(item, index, have, downloads, onOpen, onMore)
        }
    }
}

/** Get, then Apply, for every kind; the first state that holds decides what the bar shows. */
@Composable
internal fun StoreActionBar(
    item: StoreItem,
    have: StoreHave,
    download: StoreSession.Download?,
    onGet: () -> Unit,
    onApply: () -> Unit,
    onCancel: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(TonalColors.Bg)
            .drawBehind { drawRect(TonalColors.Line9, size = Size(size.width, 1.dp.toPx())) }
            .padding(start = TonalDims.PageSide, top = BarPadTop, end = TonalDims.PageSide, bottom = BarPadBottom),
    ) {
        val held = have.versionOf(item)
        when {
            download is StoreSession.Download.Running -> EntryProgress(download, onCancel)
            !item.usable -> Text("Needs a newer WaThemer.", style = TonalType.RowSub, modifier = Modifier.padding(vertical = NeedsPadV))
            have.inUse(item) -> EntryInUse()
            have.holds(item) && held >= item.version -> EntryButton("Apply", onApply)
            have.holds(item) -> {
                EntryButton("Update", onGet)
                if (held > 0) Text("You have version $held.", style = TonalType.ResultPath, modifier = Modifier.padding(top = HeldTop))
            }
            else -> EntryButton("Get", onGet)
        }
    }
}

// ── A theme ──────────────────────────────────────────────────────────────

/** A store theme's header, and the snapshot it would give over this phone's settings; null when it cannot be had. */
private class ThemePreviewState(val doc: ThemeDoc, val snapshot: ThemeSnapshot?)

@Composable
private fun ThemeEntry(
    theme: StoreTheme,
    index: StoreIndex,
    have: StoreHave,
    downloads: Map<String, StoreSession.Download>,
    onOpen: (StoreItem) -> Unit,
    onMore: () -> Unit,
) {
    val context = LocalContext.current
    val prefs = LocalPageHost.current.prefs
    val source = LocalStoreSource.current
    val preview by produceState<ThemePreviewState?>(null, theme.id, theme.version) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                source.preview(context, theme)?.let { ready ->
                    val after = ThemeLibrary.previewPrefs(prefs, ready.doc, ready.wallpaper?.absolutePath)
                    ThemePreviewState(ready.doc, after?.let { snapshotFromPrefs(it) })
                }
            }.getOrNull()
        }
    }
    val category = remember(theme, index) { categoryName(index.categories, theme.category) }
    val shots = remember(theme) { theme.shots.ifEmpty { listOf(theme.thumb) } }
    val doc = preview?.doc
    // Until the header is here, or when it never comes, the chips are the catalogue's marks.
    val contents = remember(doc, theme) { storeContents(doc, theme.carries) }
    val facts = remember(theme) { entryFacts(context, "Version ${theme.version}", theme.fileSize, "Updated", theme.updated) }
    val more = remember(theme, index) { index.themes.filter { it.category == theme.category && it.id != theme.id }.take(MAX_MORE) }

    Spacer(Modifier.height(StripTop))
    ShotStrip(shots)
    EntryText(
        title = theme.name,
        byline = if (category != null) "by ${theme.author} · $category" else "by ${theme.author}",
        description = theme.description,
        descriptionTop = DescriptionTop,
        chips = contents,
        chipsKey = theme.key,
        facts = facts,
        top = TextTop,
    )
    val snapshot = preview?.snapshot
    if (snapshot != null) {
        Spacer(Modifier.height(PreviewTop))
        ThemePreview(theme.key, snapshot)
    }
    EntryShelf("More in ${category ?: theme.category}", more, if (snapshot != null) ShelfTopAfterPreview else ShelfTop, have, downloads, onOpen, onMore)
}

@Composable
private fun ShotStrip(shots: List<StoreAsset>) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = TonalDims.PageSide),
        horizontalArrangement = Arrangement.spacedBy(StripGap),
    ) {
        items(shots.size, key = { it }) { i ->
            StoreImage(shots[i], ShotFrame.semantics { contentDescription = "Screenshot ${i + 1} of ${shots.size}" }, ContentScale.Crop)
        }
    }
}

/** The theme over this phone's settings, Home or Chat, as Apply would leave it. */
@Composable
private fun ThemePreview(key: String, snapshot: ThemeSnapshot) {
    var tab by rememberSaveable(key) { mutableStateOf(0) }
    val height = (LocalConfiguration.current.screenHeightDp * PREVIEW_SHARE).dp
    Column(Modifier.fillMaxWidth().padding(horizontal = TonalDims.PageSide)) {
        SideSwitch(PreviewTabs, tab) { tab = it }
        Spacer(Modifier.height(SwitchGap))
        PreviewCard(height, Color(snapshot.background), height) {
            WaPreview(if (tab == 0) WaPreviewKind.HomeFull else WaPreviewKind.ChatBubbles, snapshot, Modifier.fillMaxSize())
        }
        Text(
            "No glass or font in this preview.",
            style = TonalType.ResultPath,
            color = TonalColors.Subtle,
            modifier = Modifier.padding(start = PreviewNoteSide, top = PreviewNoteTop, end = PreviewNoteSide),
        )
    }
}

// ── An icon pack ─────────────────────────────────────────────────────────

@Composable
private fun PackEntry(
    pack: StorePack,
    index: StoreIndex,
    have: StoreHave,
    downloads: Map<String, StoreSession.Download>,
    onOpen: (StoreItem) -> Unit,
    onMore: () -> Unit,
) {
    val context = LocalContext.current
    val pages = remember(pack) { pack.shots.ifEmpty { listOf(pack.thumb) } }
    val pager = rememberPagerState { pages.size }
    val chips = remember(pack, index) {
        listOfNotNull(
            categoryName(index.packCategories, pack.category),
            if (pack.colour) "Colour" else "One colour",
            if (pack.icons > 0) "${pack.icons} icons" else null,
        )
    }
    val facts = remember(pack) { entryFacts(context, "Version ${pack.version}", pack.fileSize, "Updated", pack.updated) }
    val more = remember(pack, index) { index.packs.filter { it.id != pack.id }.take(MAX_MORE) }

    Spacer(Modifier.height(StripTop))
    HorizontalPager(
        state = pager,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = PagerSide),
        pageSpacing = PagerGap,
        key = { it },
    ) { page ->
        StoreImage(pages[page], PackFrame.semantics { contentDescription = "Screenshot ${page + 1} of ${pages.size}" }, ContentScale.Crop)
    }
    if (pages.size > 1) EntryDots(pager, pages.size)
    // The bar already carries the pack's name, so its words start at the author.
    EntryText(
        title = null,
        byline = "by ${pack.author}",
        description = pack.description,
        descriptionTop = 0.dp,
        chips = chips,
        chipsKey = pack.key,
        facts = facts,
        top = PackTextTop,
    )
    EntryShelf("More icon packs", more, ShelfTop, have, downloads, onOpen, onMore)
}

/** Read here, so a swipe recomposes the dots and not the page. */
@Composable
private fun EntryDots(pager: PagerState, count: Int) {
    val current = pager.currentPage
    Row(
        Modifier.fillMaxWidth().padding(top = DotsTop),
        horizontalArrangement = Arrangement.spacedBy(Dot, Alignment.CenterHorizontally),
    ) {
        repeat(count) { i ->
            val on = i == current
            Box(Modifier.size(if (on) DotOn else Dot, Dot).background(if (on) TonalColors.Fg else TonalColors.Subtle, CircleShape))
        }
    }
}

// ── An emoji set ─────────────────────────────────────────────────────────

@Composable
private fun EmojiEntry(
    set: StoreEmoji,
    index: StoreIndex,
    have: StoreHave,
    downloads: Map<String, StoreSession.Download>,
    onOpen: (StoreItem) -> Unit,
    onMore: () -> Unit,
) {
    val context = LocalContext.current
    val shots = remember(set) { set.shots.ifEmpty { listOf(set.thumb) } }
    val chips = remember(set, index) { emojiChips(set, categoryName(index.emojiCategories, set.category)) }
    val facts = remember(set) { entryFacts(context, "Version ${set.version}", set.fileSize, "Updated", set.updated) }
    val more = remember(set, index) { index.emojis.filter { it.id != set.id }.take(MAX_MORE) }

    Spacer(Modifier.height(StripTop))
    ShotStrip(shots)
    // The bar already carries the set's name, so its words start at the author.
    EntryText(
        title = null,
        byline = "by ${set.author}",
        description = set.description,
        descriptionTop = 0.dp,
        chips = chips,
        chipsKey = set.key,
        facts = facts,
        top = TextTop,
    )
    EntryShelf("More emoji sets", more, ShelfTop, have, downloads, onOpen, onMore)
}

// ── A wallpaper ──────────────────────────────────────────────────────────

@Composable
private fun WallpaperEntry(
    wallpaper: StoreWallpaper,
    index: StoreIndex,
    have: StoreHave,
    downloads: Map<String, StoreSession.Download>,
    onOpen: (StoreItem) -> Unit,
    onMore: () -> Unit,
) {
    val context = LocalContext.current
    val category = remember(wallpaper, index) { categoryName(index.wallpaperCategories, wallpaper.category) }
    val chips = remember(category) { listOfNotNull(category) }
    val facts = remember(wallpaper) {
        val pixels = if (wallpaper.width > 0 && wallpaper.height > 0) "${wallpaper.width} x ${wallpaper.height}" else null
        entryFacts(context, pixels, wallpaper.fileSize, "Added", wallpaper.added)
    }
    val more = remember(wallpaper, index) {
        index.wallpapers.filter { it.category == wallpaper.category && it.id != wallpaper.id }.take(MAX_MORE)
    }

    Spacer(Modifier.height(StripTop))
    WallpaperStrip(wallpaper)
    EntryText(
        title = wallpaper.name,
        byline = "by ${wallpaper.author}",
        description = "",
        descriptionTop = 0.dp,
        chips = chips,
        chipsKey = wallpaper.key,
        facts = facts,
        top = TextTop,
    )
    EntryShelf("More in ${category ?: wallpaper.category}", more, ShelfTop, have, downloads, onOpen, onMore)
}

/** The picture's file, and the picture decoded once for both mock cards. */
private class Backdrop(val path: String, val picture: Bitmap?)

/** The picture, then Home and Chat as Apply would leave them: this picture at its own Dim, the user's colours and Blur. */
@Composable
private fun WallpaperStrip(wallpaper: StoreWallpaper) {
    val context = LocalContext.current
    val source = LocalStoreSource.current
    val asset = wallpaper.preview ?: wallpaper.thumb
    // The file blocks on the network, and a decode here spares the main thread one per card.
    val backdrop by produceState<Backdrop?>(null, asset) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                source.file(context, asset)?.let { Backdrop(it.absolutePath, BitmapDecoder.decodeScaled(it, BACKDROP_SIDE, BACKDROP_SIDE)) }
            }.getOrNull()
        }
    }
    val live = LocalPageHost.current.snapshot.value
    val ready = backdrop
    val snap = remember(live, ready, wallpaper) {
        ready?.let {
            live.copy(
                wallpaperEnabled = true,
                wallpaperPath = it.path,
                wallpaperDim = wallpaper.dim,
                wallpaperStamp = wallpaper.version.toLong(),
            )
        }
    }
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = TonalDims.PageSide),
        horizontalArrangement = Arrangement.spacedBy(StripGap),
    ) {
        item(key = 0) { StoreImage(asset, WallFrame, ContentScale.Crop) }
        item(key = 1) { MockCard(snap, ready?.picture) { HomeOverWallpaper(it) } }
        item(key = 2) { MockCard(snap, ready?.picture) { WaPreview(WaPreviewKind.ChatBubbles, it, Modifier.fillMaxSize()) } }
    }
}

/** A mock laid out at a fixed phone-shaped design size and scaled into the card; an empty card until [snap] is there. */
@Composable
private fun MockCard(snap: ThemeSnapshot?, picture: Bitmap?, content: @Composable (ThemeSnapshot) -> Unit) {
    Box(
        Modifier
            .size(WallWidth, WallHeight)
            .clip(CardShape)
            .background(if (snap != null) Color.Black else TonalColors.PreviewBg)
            .border(TonalDims.RingWidth, TonalColors.Line9, CardShape)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        if (snap != null) {
            val density = LocalDensity.current
            // A fixed design size means the mock must not grow with the user's font size.
            val fixed = remember(density.density) { Density(density.density, fontScale = 1f) }
            // ChatWallpaper takes a picture from the seam instead of decoding the path on the main thread.
            CompositionLocalProvider(
                LocalDensity provides fixed,
                LocalPreviewWallpaper provides (picture ?: LocalPreviewWallpaper.current),
            ) {
                Box(
                    Modifier
                        .requiredSize(MockDesignWidth, MockDesignHeight)
                        .graphicsLayer {
                            scaleX = MockScale
                            scaleY = MockScale
                        },
                ) { content(snap) }
            }
        }
    }
}

/** WaHomePreview draws no wallpaper, so the wallpaper goes behind it and Home's own fills give way to it. */
@Composable
private fun HomeOverWallpaper(snap: ThemeSnapshot) {
    val tokens = remember(snap) { tokensOverWallpaper(snap) }
    Box(Modifier.fillMaxSize()) {
        ChatWallpaper(Color(snap.background), Color(snap.text), snap, inChat = false)
        WaHomePreview(tokens)
    }
}

/** As the hook does over a wallpaper: a set fill is painted, an unset one is clear, and its colour still seeds the shades. */
private fun tokensOverWallpaper(snap: ThemeSnapshot): Tokens {
    val t = snap.toTokens()
    return t.copy(
        background = clearFill(t.background),
        toolbarBg = if (snap.homeToolbarBg != 0) t.toolbarBg else clearFill(t.toolbarBg),
        searchBarBg = if (snap.searchBarBg != 0) t.searchBarBg else clearFill(t.searchBarBg),
        chatlistBg = if (snap.chatlistBg != 0) t.chatlistBg else clearFill(t.chatlistBg),
        navbarBg = if (snap.navbarBg != 0) t.navbarBg else clearFill(t.navbarBg),
    )
}

private fun clearFill(argb: Int): Int = argb and 0x00FFFFFF

// ── What the three pages share ───────────────────────────────────────────

@Composable
private fun EntryText(
    title: String?,
    byline: String,
    description: String,
    descriptionTop: Dp,
    chips: List<String>,
    chipsKey: String,
    facts: String,
    top: Dp,
) {
    Column(
        Modifier.fillMaxWidth().padding(start = TonalDims.PageSide, top = top, end = TonalDims.PageSide),
        verticalArrangement = Arrangement.spacedBy(TextGap),
    ) {
        if (title != null) Text(title, style = TonalType.ItemTitle, modifier = Modifier.semantics { heading() })
        Text(byline, style = TonalType.RowSub)
        if (description.isNotEmpty()) {
            Text(description, style = TonalType.Note, color = TonalColors.Fg, modifier = Modifier.padding(top = descriptionTop))
        }
        EntryChips(chips, chipsKey, Modifier.padding(top = ChipsTop))
        Text(facts, style = TonalType.ResultPath, modifier = Modifier.padding(top = FactsTop))
    }
}

/** Past [MAX_CONTENTS] the rest wait behind "+N more". */
@Composable
private fun EntryChips(items: List<String>, key: String, modifier: Modifier) {
    if (items.isEmpty()) return
    var all by rememberSaveable(key) { mutableStateOf(false) }
    val shown = if (all || items.size <= MAX_CONTENTS) items else items.take(MAX_CONTENTS - 1)
    FlowRow(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(ChipGap),
        verticalArrangement = Arrangement.spacedBy(ChipGap),
    ) {
        for (item in shown) EntryChip(item, TonalColors.Muted, null)
        if (shown.size < items.size) EntryChip("+${items.size - shown.size} more", TonalColors.CoralBright) { all = true }
    }
}

/** A minimum height, not a fixed one, so a large font or a long name wraps inside the chip instead of being cut. */
@Composable
private fun EntryChip(text: String, color: Color, onClick: (() -> Unit)?) {
    Box(
        Modifier
            .heightIn(min = ChipHeight)
            .clip(ChipShape)
            .background(TonalColors.Tile)
            .then(
                if (onClick != null) {
                    Modifier.clickable(interactionSource = null, indication = TonalPress, role = Role.Button, onClick = onClick)
                } else {
                    Modifier
                },
            )
            .padding(horizontal = ChipPadH, vertical = ChipPadV),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = TonalType.Chip, color = color)
    }
}

@Composable
private fun EntryShelf(
    title: String,
    items: List<StoreItem>,
    top: Dp,
    have: StoreHave,
    downloads: Map<String, StoreSession.Download>,
    onOpen: (StoreItem) -> Unit,
    onMore: () -> Unit,
) {
    if (items.isEmpty()) return
    Spacer(Modifier.height(top))
    StoreShelf(title, items, have, downloads, onOpen, onMore)
}

// ── The action ───────────────────────────────────────────────────────────

@Composable
private fun EntryProgress(download: StoreSession.Download.Running, onCancel: () -> Unit) {
    val fraction = if (download.size > 0) (download.received.toFloat() / download.size).coerceIn(0f, 1f) else 0f
    val percent = (fraction * 100).toInt()
    // A plain bar, as the design draws it: no gap between fill and track, no end dot.
    LinearProgressIndicator(
        progress = { fraction },
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Downloading, $percent percent" },
        color = TonalColors.Coral,
        trackColor = TonalColors.Track,
        strokeCap = StrokeCap.Round,
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
    Row(Modifier.fillMaxWidth().padding(top = ProgressGap), verticalAlignment = Alignment.CenterVertically) {
        Text("$percent%", style = TonalType.RowState, modifier = Modifier.weight(1f))
        DialogTextButton("Cancel", onCancel, strong = true)
    }
}

/** At least the button height, so a large font grows it instead of cutting it. */
@Composable
private fun EntryButton(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = TonalDims.ButtonHeight),
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(containerColor = TonalColors.CoralDeep, contentColor = Color.White),
    ) { Text(label, style = TonalType.Button, color = LocalContentColor.current) }
}

/** The pack or emoji set in use says so, with nothing to tap. */
@Composable
private fun EntryInUse() {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = TonalDims.ButtonHeight)
            .background(TonalColors.CoralTonal, CircleShape)
            .semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(InUseGap, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlyphIcon(Glyph.Check, TonalColors.CoralBright, InUseGlyph)
        Text("In use", style = TonalType.Button, color = TonalColors.CoralBright)
    }
}

// ── Words ────────────────────────────────────────────────────────────────

private fun categoryName(categories: List<StoreCategory>, id: String): String? = categories.firstOrNull { it.id == id }?.name

/** The facts line under an entry; a part the catalogue left out is dropped. */
private fun entryFacts(context: Context, lead: String?, size: Long, dateLabel: String, date: String): String {
    val parts = ArrayList<String>(3)
    if (lead != null) parts += lead
    parts += Formatter.formatShortFileSize(context, size)
    entryDay(context, date)?.let { parts += "$dateLabel $it" }
    return parts.joinToString(" · ")
}

/** Midnight in the phone's own zone, so the formatter shows the catalogue's calendar day wherever the phone is. */
private fun entryDay(context: Context, date: String): String? {
    if (date.isEmpty()) return null
    val day = runCatching { LocalDate.parse(date) }.getOrNull() ?: return null
    return DateFormat.getMediumDateFormat(context).format(Date.from(day.atStartOfDay(ZoneId.systemDefault()).toInstant()))
}

// ── Sizes ────────────────────────────────────────────────────────────────

private val CardShape = RoundedCornerShape(TonalDims.CellRadius)
private val ChipShape = RoundedCornerShape(14.dp)

private val StripTop = 8.dp
private val StripGap = 10.dp
private val ShotWidth = 196.dp
private val ShotHeight = 436.dp
private val WallWidth = 190.dp
private val WallHeight = 422.dp

private val TextTop = 18.dp
private val PackTextTop = 18.dp
private val TextGap = 8.dp
private val DescriptionTop = 2.dp
private val ChipsTop = 4.dp
private val FactsTop = 6.dp
private val ChipHeight = 28.dp
private val ChipPadH = 10.dp
private val ChipPadV = 5.dp
private val ChipGap = 6.dp

private val PreviewTop = 22.dp
private val SwitchGap = 10.dp
private val PreviewNoteTop = 8.dp
private val PreviewNoteSide = 2.dp
private val ShelfTopAfterPreview = 26.dp
private val ShelfTop = 24.dp

private val PagerSide = 48.dp
private val PagerGap = 12.dp
private val DotsTop = 12.dp
private val Dot = 6.dp
private val DotOn = 18.dp

private val BarPadTop = 12.dp
private val BarPadBottom = 14.dp
private val ProgressGap = 6.dp
private val NeedsPadV = 14.dp
private val HeldTop = 8.dp
private val InUseGlyph = 20.dp
private val InUseGap = 8.dp

private const val PACK_ASPECT = 330f / 233f
private const val PREVIEW_SHARE = 0.45f
private const val MAX_CONTENTS = 4
private const val MAX_MORE = 8

// ChatWallpaper's own decode size, so the shared picture is the one it would have made.
private const val BACKDROP_SIDE = 600

// Tall enough that the mock is laid out phone-wide, not squeezed into the card's narrow width.
private val MockDesignHeight = 560.dp
private val MockScale = WallHeight / MockDesignHeight
private val MockDesignWidth = WallWidth / MockScale

private val PreviewTabs = listOf("Home", "Chat")

// The hairline is drawn over the picture, so a dark picture still shows the card's edge.
private val ShotFrame = Modifier.size(ShotWidth, ShotHeight).clip(CardShape).border(TonalDims.RingWidth, TonalColors.Line9, CardShape)
private val PackFrame = Modifier.fillMaxWidth().aspectRatio(PACK_ASPECT).clip(CardShape).border(TonalDims.RingWidth, TonalColors.Line9, CardShape)
private val WallFrame = Modifier
    .size(WallWidth, WallHeight)
    .clip(CardShape)
    .background(Color.Black)
    .border(TonalDims.RingWidth, TonalColors.Line9, CardShape)
