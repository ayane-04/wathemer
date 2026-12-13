// The theme store's lists: a sorted page for a theme tab or a See all, and the shelves of wallpapers, icon packs and emoji sets.
package com.wathemer.app.settings.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import com.wathemer.app.settings.tonal.Glyph
import com.wathemer.app.settings.tonal.GlyphIcon
import com.wathemer.app.settings.tonal.MenuAction
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalMenu
import com.wathemer.app.settings.tonal.TonalPress
import com.wathemer.app.settings.tonal.TonalShapes
import com.wathemer.app.settings.tonal.TonalType
import com.wathemer.app.store.StoreCategory
import com.wathemer.app.store.StoreItem
import com.wathemer.app.store.StoreKind
import com.wathemer.app.store.StoreSession
import com.wathemer.app.store.StoreTheme
import kotlin.math.roundToInt

private val SortTop = 14.dp
private val SortSide = 18.dp
private val SortBottom = 12.dp
private val ActionPadH = 6.dp
private val ActionPadV = 12.dp
private val ActionGlyph = 18.dp
private val ActionGap = 2.dp
private val MoreTop = 18.dp
private val ShelfHeadHeight = 44.dp
private val ShelfHeadStart = 18.dp
private val ShelfHeadEnd = 16.dp
private val PortraitShelfInset = 76.dp
private val PackShelfInset = 70.dp
private val WallpaperShelfFirst = 12.dp
private val WallpaperShelfGap = 18.dp
private val PackShelfGap = 14.dp
private val InUseTop = 14.dp
private val InUseBottom = 10.dp
private val PageBottomPadding = PaddingValues(bottom = TonalDims.PageBottom)
private val ShelfPadding = PaddingValues(horizontal = TonalDims.PageSide)
private val CardSpacing = Arrangement.spacedBy(TonalDims.GridGap)

/** Cards in a row of the sorted page: landscape kinds go two to a row. */
private fun columnsOf(kind: StoreKind): Int = if (landscape(kind)) 2 else 3

/** How many cards a shelf shows whole; a third card or a fourth peeks past the edge. */
private fun shelfFit(kind: StoreKind): Int = if (landscape(kind)) 2 else 3

private fun shelfCardWidth(kind: StoreKind, page: Dp): Dp {
    val inset = if (landscape(kind)) PackShelfInset else PortraitShelfInset
    return ((page - inset) / shelfFit(kind)).coerceAtLeast(0.dp)
}

/** The page's width; a list measured with no bound takes the screen's, so a card never asks for an endless width. */
@Composable
private fun BoxWithConstraintsScope.pageWidth(): Dp =
    if (constraints.hasBoundedWidth) maxWidth else LocalConfiguration.current.screenWidthDp.dp

// ── The sorted page ──────────────────────────────────────────────────────

private enum class StoreSort(val label: String) {
    Newest("Newest"),
    Updated("Updated"),
    Name("Name"),
    Size("Size");

    // Stable sorts, so entries of one date keep the catalogue's order, and the publish tool puts a new entry first.
    fun sorted(items: List<StoreItem>): List<StoreItem> = when (this) {
        Newest -> items.sortedByDescending { it.added }
        Updated -> items.sortedByDescending { it.updated }
        Name -> items.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        Size -> items.sortedBy { it.fileSize }
    }
}

/** A theme tab: its themes sorted, two rows of cards, and Show more for the rest. */
@Composable
internal fun StoreThemeTab(
    themes: List<StoreTheme>,
    have: StoreHave,
    downloads: Map<String, StoreSession.Download>,
    onOpen: (StoreItem) -> Unit,
    modifier: Modifier,
    sortMenuOpen: Boolean = false,
) {
    SortedPage(StoreKind.THEME, themes, have, downloads, onOpen, modifier, sortMenuOpen)
}

/** Every entry of one shelf, as a sorted page. */
@Composable
internal fun StoreSeeAllPage(
    kind: StoreKind,
    items: List<StoreItem>,
    have: StoreHave,
    downloads: Map<String, StoreSession.Download>,
    onOpen: (StoreItem) -> Unit,
    modifier: Modifier,
    sortMenuOpen: Boolean = false,
) {
    SortedPage(kind, items, have, downloads, onOpen, modifier, sortMenuOpen)
}

@Composable
private fun SortedPage(
    kind: StoreKind,
    items: List<StoreItem>,
    have: StoreHave,
    downloads: Map<String, StoreSession.Download>,
    onOpen: (StoreItem) -> Unit,
    modifier: Modifier,
    sortMenuOpen: Boolean,
) {
    val columns = columnsOf(kind)
    // Two rows at first and two more per tap, so the page that opens fits the screen.
    val batch = columns * 2
    var sortName by rememberSaveable { mutableStateOf(StoreSort.Newest.name) }
    var shown by rememberSaveable { mutableIntStateOf(batch) }
    val sort = StoreSort.entries.firstOrNull { it.name == sortName } ?: StoreSort.Newest
    val sorted = remember(items, sort) { sort.sorted(items) }
    val rows = remember(sorted, shown, columns) { sorted.take(shown).chunked(columns) }
    val left = sorted.size - shown
    BoxWithConstraints(modifier) {
        val width = ((pageWidth() - TonalDims.PageSide * 2 - TonalDims.GridGap * (columns - 1)) / columns).coerceAtLeast(0.dp)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PageBottomPadding) {
            item(key = "sort", contentType = "sort") {
                SortRow(countOf(kind, items.size), sort, sortMenuOpen) { sortName = it.name }
            }
            itemsIndexed(rows, key = { _, row -> "row:" + row.first().key }, contentType = { _, _ -> "row" }) { i, row ->
                CardRow(row, columns, width, have, downloads, if (i == 0) 0.dp else TonalDims.GridGap, onOpen)
            }
            if (left > 0) {
                item(key = "more", contentType = "more") {
                    ShowMore(minOf(batch, left)) { shown += batch }
                }
            }
        }
    }
}

/** The count, and the sort with its menu; the menu opens under the button it belongs to. */
@Composable
private fun SortRow(count: String, sort: StoreSort, openAtFirst: Boolean, onSort: (StoreSort) -> Unit) {
    var open by remember { mutableStateOf(openAtFirst) }
    val actions = remember(sort, onSort) { StoreSort.entries.map { s -> MenuAction(s.label, { onSort(s) }, checked = s == sort) } }
    // The button's touch padding comes out of the row's, so the glyph and the text sit where the row's padding puts them.
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = SortSide, top = SortTop - ActionPadV, end = SortSide - ActionPadH, bottom = SortBottom - ActionPadV),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(count, style = TonalType.RowState, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false, modifier = Modifier.weight(1f))
        Box {
            TextAction(sort.label, Glyph.Sort, glyphFirst = true, role = Role.DropdownList) { open = true }
            TonalMenu(open, { open = false }, actions)
        }
    }
}

@Composable
private fun CardRow(
    row: List<StoreItem>,
    columns: Int,
    width: Dp,
    have: StoreHave,
    downloads: Map<String, StoreSession.Download>,
    top: Dp,
    onOpen: (StoreItem) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(start = TonalDims.PageSide, top = top, end = TonalDims.PageSide),
        horizontalArrangement = CardSpacing,
    ) {
        for (item in row) {
            // Keyed, so a card that changes place after a sort keeps its own picture.
            key(item.key) {
                // The column's exact width is passed on, so rounding never leaves a pixel between a card and its column.
                Box(Modifier.weight(1f), propagateMinConstraints = true) {
                    StoreCard(item, have, downloads[item.key], width) { onOpen(item) }
                }
            }
        }
        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
private fun ShowMore(n: Int, onClick: () -> Unit) {
    Box(
        Modifier
            .padding(start = TonalDims.PageSide, top = MoreTop, end = TonalDims.PageSide)
            .fillMaxWidth()
            .heightIn(min = TonalDims.ButtonHeight)
            .clip(CircleShape)
            .background(TonalColors.CoralTonal)
            .clickable(interactionSource = null, indication = TonalPress, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text("Show $n more", style = TonalType.Button, color = TonalColors.CoralBright, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun TextAction(label: String, glyph: Glyph, glyphFirst: Boolean, role: Role, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(CircleShape)
            .clickable(interactionSource = null, indication = TonalPress, role = role, onClick = onClick)
            .padding(horizontal = ActionPadH, vertical = ActionPadV),
        horizontalArrangement = Arrangement.spacedBy(ActionGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (glyphFirst) GlyphIcon(glyph, TonalColors.CoralBright, ActionGlyph)
        Text(label, style = TonalType.TextAction, maxLines = 1, softWrap = false)
        if (!glyphFirst) GlyphIcon(glyph, TonalColors.CoralBright, ActionGlyph)
    }
}

// ── Shelves ──────────────────────────────────────────────────────────────

/** A titled row of cards under an entry's page; the card width follows the kind of [items], and See all shows with a callback. */
@Composable
internal fun StoreShelf(
    title: String,
    items: List<StoreItem>,
    have: StoreHave,
    downloads: Map<String, StoreSession.Download>,
    onOpen: (StoreItem) -> Unit,
    onSeeAll: (() -> Unit)?,
) {
    val kind = items.firstOrNull()?.kind ?: StoreKind.THEME
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        Shelf(title, items, shelfCardWidth(kind, pageWidth()), have, downloads, 0.dp, onOpen, onSeeAll)
    }
}

/** Wallpapers, icon packs or emoji sets: a shelf per category that has something, in the catalogue's order; packs and emoji sets open with the one in use. */
@Composable
internal fun StoreShelvesTab(
    kind: StoreKind,
    categories: List<StoreCategory>,
    items: List<StoreItem>,
    have: StoreHave,
    downloads: Map<String, StoreSession.Download>,
    onOpen: (StoreItem) -> Unit,
    onSeeAll: (String) -> Unit,
    modifier: Modifier,
) {
    val shelves = remember(categories, items) {
        categories.mapNotNull { c -> items.filter { it.category == c.id }.takeIf { it.isNotEmpty() }?.let { c to it } }
    }
    val wide = landscape(kind)
    BoxWithConstraints(modifier) {
        val width = shelfCardWidth(kind, pageWidth())
        val fit = shelfFit(kind)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PageBottomPadding) {
            if (wide) {
                item(key = "inuse", contentType = "inuse") { InUseRow(if (kind == StoreKind.EMOJI) have.emojiInUseName else have.packInUseName) }
            }
            itemsIndexed(shelves, key = { _, shelf -> "shelf:" + shelf.first.id }, contentType = { _, _ -> "shelf" }) { i, (category, list) ->
                val top = when {
                    wide -> if (i == 0) 0.dp else PackShelfGap
                    i == 0 -> WallpaperShelfFirst
                    else -> WallpaperShelfGap
                }
                val seeAll: (() -> Unit)? = if (list.size > fit) { { onSeeAll(category.id) } } else null
                Shelf(category.name, list, width, have, downloads, top, onOpen, seeAll)
            }
        }
    }
}

@Composable
private fun Shelf(
    title: String,
    cards: List<StoreItem>,
    width: Dp,
    have: StoreHave,
    downloads: Map<String, StoreSession.Download>,
    top: Dp,
    onOpen: (StoreItem) -> Unit,
    onSeeAll: (() -> Unit)?,
) {
    Column(Modifier.fillMaxWidth().padding(top = top)) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = ShelfHeadHeight)
                .padding(start = ShelfHeadStart, end = ShelfHeadEnd - ActionPadH),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                title,
                style = TonalType.ShelfTitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                softWrap = false,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            if (onSeeAll != null) TextAction("See all", Glyph.ChevronRight, glyphFirst = false, role = Role.Button, onClick = onSeeAll)
        }
        LazyRow(contentPadding = ShelfPadding, horizontalArrangement = CardSpacing) {
            items(cards, key = { it.key }, contentType = { "card" }) { item ->
                StoreCard(item, have, downloads[item.key], width) { onOpen(item) }
            }
        }
    }
}

/** The icon pack or emoji set in use; it opens nothing. */
@Composable
private fun InUseRow(name: String) {
    Row(
        Modifier
            .padding(start = TonalDims.PageSide, top = InUseTop, end = TonalDims.PageSide, bottom = InUseBottom)
            .fillMaxWidth()
            .heightIn(min = TonalDims.RowMinCompact)
            .background(TonalColors.Tile, TonalShapes.Only)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = TonalDims.RowPadH, vertical = TonalDims.RowPadVCompact),
        horizontalArrangement = Arrangement.spacedBy(TonalDims.RowGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("In use", style = TonalType.RowTitle, modifier = Modifier.weight(1f))
        Text(
            name,
            style = TonalType.RowState,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            softWrap = false,
            modifier = Modifier.padding(start = TonalDims.StatePadStart).limitShare(),
        )
    }
}

/** A trailing text may take only part of the row, so the title beside it is never squeezed out. */
private fun Modifier.limitShare(): Modifier = layout { measurable, constraints ->
    val cap = if (constraints.hasBoundedWidth) (constraints.maxWidth * TonalDims.StateMaxShare).roundToInt().coerceAtLeast(constraints.minWidth) else constraints.maxWidth
    val placeable = measurable.measure(constraints.copy(maxWidth = cap))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}
