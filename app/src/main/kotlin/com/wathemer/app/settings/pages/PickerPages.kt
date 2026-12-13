// The Bubble shape, Tick style and Font pickers: a pinned preview over a grid of thumbnails, and a searchable list of faces.
package com.wathemer.app.settings.pages

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wathemer.app.settings.components.ConfirmDialog
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.prefs.BubbleStyles
import com.wathemer.app.settings.prefs.FontLibrary
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.prefs.TickStyles
import com.wathemer.app.settings.preview.BubbleThumb
import com.wathemer.app.settings.preview.SingleBubblePreview
import com.wathemer.app.settings.preview.ThemeSnapshot
import com.wathemer.app.settings.preview.TickStylePreview
import com.wathemer.app.settings.preview.TickThumb
import com.wathemer.app.settings.preview.fillOf
import com.wathemer.app.settings.preview.updateBubbleStyleIncoming
import com.wathemer.app.settings.preview.updateBubbleStyleOutgoing
import com.wathemer.app.settings.preview.updateTickStyle
import com.wathemer.app.settings.tonal.Glyph
import com.wathemer.app.settings.tonal.GlyphIcon
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.NoteRow
import com.wathemer.app.settings.tonal.PickCell
import com.wathemer.app.settings.tonal.PreviewCard
import com.wathemer.app.settings.tonal.RadioRow
import com.wathemer.app.settings.tonal.SideSwitch
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalPage
import com.wathemer.app.settings.tonal.TonalType
import com.wathemer.app.settings.tonal.actionRow
import com.wathemer.app.settings.tonal.radioRow
import com.wathemer.app.util.FillGradient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Sides = listOf("Incoming", "Outgoing")

private val StockWord = TextStyle(fontSize = 13.sp, color = TonalColors.Muted)

// Fills the cell's art area the way the mockup's thumbnails do.
private val ThumbBox = Modifier.padding(horizontal = 6.dp).widthIn(max = 108.dp).fillMaxWidth().height(TonalDims.CellArt - 14.dp)

// ── Bubble shape ──

/** [openAtSelection] false leaves the list at its top, for a preview that compares with the mockup. */
@Composable
fun ChatBubbleShapesPage(openAtSelection: Boolean = true) {
    val host = LocalPageHost.current
    val prefs = host.prefs
    val snapshot = host.snapshot
    // The side being edited, kept across a rotation.
    var outgoing by rememberSaveable { mutableStateOf(false) }
    PickerPage(
        screen = Screen.ChatBubbleShapes,
        count = BubbleStyles.NAMES.size,
        selected = { styleOf(snapshot.value, outgoing) },
        scrollKey = outgoing,
        openAtSelection = openAtSelection,
        noteText = glassNote(prefs),
        top = {
            Column(verticalArrangement = Arrangement.spacedBy(TonalDims.BlockGap)) {
                PreviewCard(TonalDims.PreviewPicker, TonalColors.PreviewBg, TonalDims.PreviewPicker) {
                    val snap = snapshot.value
                    SingleBubblePreview(
                        isOutgoing = outgoing,
                        style = styleOf(snap, outgoing),
                        tint = Color(tintOf(snap, outgoing)),
                        gradient = fillOf(snap, outgoing),
                    )
                }
                SideSwitch(Sides, if (outgoing) 1 else 0) { outgoing = it == 1 }
            }
        },
    ) { index -> BubbleCell(index, outgoing, snapshot, prefs) }
}

private fun styleOf(snap: ThemeSnapshot, outgoing: Boolean): Int =
    if (outgoing) snap.bubbleStyleOutgoing else snap.bubbleStyleIncoming

// Unset falls back to stock dark bubble colours to match the hook; do not cascade to the global tokens.
private fun tintOf(snap: ThemeSnapshot, outgoing: Boolean): Int = if (outgoing) {
    snap.bubbleRightBg.let { if (it != 0) it else BubbleStyles.STOCK_DARK_OUTGOING }
} else {
    snap.bubbleLeftBg.let { if (it != 0) it else BubbleStyles.STOCK_DARK_INCOMING }
}

/** The gradient of the side's bubble colour, when it has one. */
private fun fillOf(snap: ThemeSnapshot, outgoing: Boolean): FillGradient? =
    if (outgoing) snap.fillOf(Prefs.BUBBLE_RIGHT_BG, snap.bubbleRightBg) else snap.fillOf(Prefs.BUBBLE_LEFT_BG, snap.bubbleLeftBg)

/** What a choice does depends on the pack's kind and the glass switches, so one line says which. */
private fun glassNote(prefs: Prefs): String? {
    // Solid bubbles draw their styles as they do without glass, so there is nothing to say.
    if (!prefs.glassEnabled || !prefs.glassBubbles) return null
    val what = when {
        // Mask shaping needs the fused program, which exists from Android 13 on.
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ->
            "With Liquid Glass, colour styles keep their look; mask styles get plain rounded glass on Android 12."
        prefs.glassShapedBubbles ->
            "With Liquid Glass, mask styles shape the glass; colour styles keep their look."
        else ->
            "With Liquid Glass, mask styles need \"Glass fills shaped bubbles\" on the Liquid Glass page."
    }
    return "$what Photos and videos run edge to edge only while both sides are Stock."
}

/** One cell, tinted the way WhatsApp will tint it; colour-artwork styles stay deliberately untinted. */
@Composable
private fun BubbleCell(index: Int, outgoing: Boolean, snapshot: MutableState<ThemeSnapshot>, prefs: Prefs) {
    val snap = snapshot.value
    PickCell(
        label = BubbleStyles.NAMES[index],
        selected = index == styleOf(snap, outgoing),
        onClick = {
            if (outgoing) snapshot.updateBubbleStyleOutgoing(prefs, index) else snapshot.updateBubbleStyleIncoming(prefs, index)
        },
    ) {
        if (index == 0) {
            Text("Stock", style = StockWord)
        } else {
            BubbleThumb(style = index, isOutgoing = outgoing, tint = Color(tintOf(snap, outgoing)), modifier = ThumbBox, gradient = fillOf(snap, outgoing))
        }
    }
}

// ── Tick style ──

/** [openAtSelection] false leaves the list at its top, for a preview that compares with the mockup. */
@Composable
fun ChatTickStylesPage(openAtSelection: Boolean = true) {
    val host = LocalPageHost.current
    val prefs = host.prefs
    val snapshot = host.snapshot
    PickerPage(
        screen = Screen.ChatTickStyles,
        count = TickStyles.NAMES.size,
        selected = { snapshot.value.tickStyle },
        scrollKey = Unit,
        openAtSelection = openAtSelection,
        noteText = "Tick colours only apply to stock ticks.",
        top = { TickPreviewCard(TonalDims.PreviewPicker, snapshot) },
    ) { index -> TickCell(index, snapshot, prefs) }
}

/** The tick preview on a plain card; the style is read in here, so a pick repaints the card and not the page. */
@Composable
internal fun TickPreviewCard(height: Dp, snapshot: MutableState<ThemeSnapshot>) {
    PreviewCard(height, TonalColors.PreviewBg, height) {
        TickStylePreview(style = snapshot.value.tickStyle)
    }
}

/** One cell: the style's delivered and read glyphs side by side, as the rows will show them. */
@Composable
private fun TickCell(index: Int, snapshot: MutableState<ThemeSnapshot>, prefs: Prefs) {
    PickCell(
        label = TickStyles.NAMES[index],
        selected = index == snapshot.value.tickStyle,
        onClick = { snapshot.updateTickStyle(prefs, index) },
    ) {
        if (index == 0) Text("Stock", style = StockWord) else TickThumb(style = index)
    }
}

// ── The page both pickers share ──

/** A pinned block, a note, then one lazy item per row of three cells; opens with the selection in view. */
@Composable
private fun PickerPage(
    screen: Screen,
    count: Int,
    selected: () -> Int,
    scrollKey: Any,
    openAtSelection: Boolean,
    noteText: String?,
    top: @Composable () -> Unit,
    cell: @Composable (Int) -> Unit,
) {
    val listState = rememberLazyListState()
    var topHeight by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val columns = TonalDims.GridColumns
    // Items before the first row: the large title, the pinned block and the note.
    val before = if (noteText != null) 3 else 2
    if (openAtSelection) {
        LaunchedEffect(scrollKey) {
            snapshotFlow { topHeight }.first { it > 0 }
            val row = (selected() / columns - 1).coerceAtLeast(0)
            if (row == 0) {
                listState.scrollToItem(0)
            } else {
                // The pinned block covers the top of the list, so the row opens just under it.
                val covered = with(density) { topHeight + TonalDims.BlockGap.roundToPx() - TonalDims.GridGap.roundToPx() }
                listState.scrollToItem(before + row, -covered)
            }
        }
    }
    TonalPage(screen, listState = listState) {
        pinned("top") { Box(Modifier.onSizeChanged { topHeight = it.height }) { top() } }
        if (noteText != null) note("note") { NoteRow(noteText) }
        for (r in 0 until (count + columns - 1) / columns) {
            cells("row$r") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(TonalDims.GridGap)) {
                    for (c in 0 until columns) {
                        val index = r * columns + c
                        Box(Modifier.weight(1f)) { if (index < count) cell(index) }
                    }
                }
            }
        }
    }
}

// ── Font ──

/** A pick writes the choice and leaves the page; Add and Remove stay on it. */
@Composable
fun FontPickerRoute() {
    val host = LocalPageHost.current
    val prefs = host.prefs
    val onMessage = host.onMessage
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var importing by remember { mutableStateOf(false) }
    var fontChoice by remember { mutableStateOf(prefs.customFont) }
    var library by remember { mutableStateOf(FontLibrary.list(context, prefs)) }

    val fontPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        // Off main: the picker accepts any file of any size, and the copy plus the Typeface parse both block.
        if (importing) return@rememberLauncherForActivityResult
        importing = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { FontLibrary.import(context, prefs, uri) }
            importing = false
            when (result) {
                is FontLibrary.ImportResult.Unreadable ->
                    onMessage("Couldn't read that font. Use TTF, OTF or TTC.")
                is FontLibrary.ImportResult.TooLarge ->
                    onMessage("Font too big (32 MB max).")
                is FontLibrary.ImportResult.Done -> {
                    val outcome = result.outcome
                    if (outcome.duplicate) {
                        onMessage("${outcome.entry.name} is already in your fonts.")
                    } else {
                        library = FontLibrary.list(context, prefs)
                        onMessage("${outcome.entry.name} added to your fonts.")
                    }
                }
            }
        }
    }

    FontPickerContent(
        fontChoice = fontChoice,
        fontUserFile = prefs.fontUserFile,
        library = library,
        familyOf = { entry -> remember(entry.stamp) { FontLibrary.typeface(context, entry)?.let { FontFamily(it) } } },
        onPick = { choice, entry ->
            when {
                entry != null -> {
                    FontLibrary.select(prefs, entry)
                    fontChoice = "user"
                    onMessage("${entry.name} applied.")
                }
                choice.isBlank() -> {
                    fontChoice = ""; prefs.customFont = ""
                    onMessage("Font reset.")
                }
                else -> {
                    fontChoice = choice; prefs.customFont = choice
                    onMessage("${FONT_CHOICES.first { it.id == choice }.label} applied.")
                }
            }
            // A second tap before the page has gone must not pop the page below it.
            if (host.nav.current == Screen.FontPicker) host.nav.pop()
        },
        onAdd = { fontPicker.launch("*/*") },
        onRemove = { entry ->
            val wasSelected = FontLibrary.remove(context, prefs, entry)
            library = FontLibrary.list(context, prefs)
            if (wasSelected) fontChoice = ""
            onMessage(if (wasSelected) "${entry.name} removed. Font reset." else "${entry.name} removed.")
        },
    )
}

private const val FONT_SEARCH_LABEL = "Search fonts"

// The mockup holds its field a little further from the list than a block gap.
private val FieldGap = 4.dp

/** Searchable list of every selectable face: stock, bundled, then the user's imports with a remove control, and the way to add one. */
@Composable
internal fun FontPickerContent(
    fontChoice: String,
    fontUserFile: String,
    library: List<FontLibrary.Entry>,
    familyOf: @Composable (FontLibrary.Entry) -> FontFamily?,
    onPick: (choice: String, entry: FontLibrary.Entry?) -> Unit,
    onAdd: () -> Unit,
    onRemove: (FontLibrary.Entry) -> Unit,
    initialQuery: String = "",
) {
    var query by remember { mutableStateOf(initialQuery) }
    var pendingRemove by remember { mutableStateOf<FontLibrary.Entry?>(null) }
    val q = query.trim()
    fun matches(s: String) = q.isEmpty() || s.contains(q, ignoreCase = true)
    val faces = remember { FONT_CHOICES.associate { it.id to FontFamily(Font(it.res)) } }
    // The query decides which rows exist, so it is read here and the page is rebuilt on each key.
    val userMatches = library.filter { matches(it.name) }
    val builtinMatches = FONT_CHOICES.filter { matches(it.label) }
    val stockMatches = matches("System default")

    // Keeps the list above the keyboard, as the search overlay's does.
    Box(Modifier.fillMaxSize().imePadding()) {
        TonalPage(Screen.FontPicker) {
            block("search") { FontSearchField(query) { query = it } }
            if (stockMatches || builtinMatches.isNotEmpty()) {
                group {
                    if (stockMatches) {
                        radioRow("stock", "System default", "Stock font", null, { fontChoice.isBlank() }, onClick = { onPick("", null) })
                    }
                    for (fc in builtinMatches) {
                        radioRow("font:${fc.id}", fc.label, FONT_SAMPLE, faces.getValue(fc.id), { fontChoice == fc.id }, onClick = { onPick(fc.id, null) })
                    }
                }
            }
            if (!stockMatches && builtinMatches.isEmpty() && userMatches.isEmpty()) {
                note("empty") { Text("No fonts match.", style = TonalType.Note, modifier = Modifier.padding(horizontal = TonalDims.NoteSide)) }
            }
            heading("Your fonts")
            group {
                for (entry in userMatches) {
                    tile("user:${entry.stamp}") {
                        RadioRow(
                            title = entry.name,
                            sample = FONT_SAMPLE,
                            family = familyOf(entry),
                            selected = fontChoice == "user" && fontUserFile == entry.file,
                            onClick = { onPick("user", entry) },
                            trailing = { TapGlyph(Glyph.Close, "Remove ${entry.name}") { pendingRemove = entry } },
                        )
                    }
                }
                // Import-only control; the pick lands in the library and the list, never straight onto WhatsApp.
                actionRow("add", { "Add a font file" }, glyph = Glyph.Plus) { onAdd() }
            }
        }
    }

    pendingRemove?.let { entry ->
        ConfirmDialog(
            title = "Remove ${entry.name}?",
            body = "",
            confirmLabel = "Remove",
            onConfirm = { onRemove(entry); pendingRemove = null },
            onDismiss = { pendingRemove = null },
        )
    }
}

/** The overlay's search pill, with a clear button once there is something to clear. */
@Composable
private fun FontSearchField(query: String, onQueryChange: (String) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = FieldGap)
            .height(TonalDims.SearchFieldHeight)
            .clip(RoundedCornerShape(TonalDims.SearchFieldHeight / 2))
            .background(TonalColors.Raised)
            .padding(start = TonalDims.SearchFieldPadStart, end = TonalDims.SearchFieldPadEnd),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(TonalDims.SearchMagnifierBox), contentAlignment = Alignment.Center) {
            GlyphIcon(Glyph.Search, TonalColors.Muted, TonalDims.SearchPillGlyph)
        }
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = TonalDims.SearchInputPadH)
                .semantics { contentDescription = FONT_SEARCH_LABEL },
            textStyle = TonalType.SearchInput,
            cursorBrush = SolidColor(TonalColors.Fg),
            singleLine = true,
            decorationBox = { field ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) Text(FONT_SEARCH_LABEL, style = TonalType.SearchHint)
                    field()
                }
            },
        )
        if (query.isNotEmpty()) TapGlyph(Glyph.Close, "Clear") { onQueryChange("") }
    }
}

/** A round glyph button the size of the colour rows' reset: the search field's clear and a font or icon pack row's remove. */
@Composable
internal fun TapGlyph(glyph: Glyph, description: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(TonalDims.ResetSize)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        GlyphIcon(glyph, TonalColors.Muted, TonalDims.ResetGlyph)
    }
}
