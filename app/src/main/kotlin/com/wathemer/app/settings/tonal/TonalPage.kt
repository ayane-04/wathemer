// The Tonal page shell: bar, collapsing title, preview slot and the segmented tile list every settings page is built from.
package com.wathemer.app.settings.tonal

import android.os.Parcelable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.registry.Setting
import java.io.Serializable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

sealed interface PageTitle {
    data class Text(val text: String) : PageTitle
    data object Wordmark : PageTitle
}

/** Stops a lambda inside a group from calling the page's own members. */
@DslMarker
annotation class TonalPageDsl

@TonalPageDsl
interface PageScope {
    fun heading(text: String, root: Boolean = false)

    /** Everything declared after the bar dims while the page says its switch is off. */
    fun mainSwitch(setting: Setting, content: @Composable () -> Unit)

    fun group(content: GroupScope.() -> Unit)

    fun note(key: Any, content: @Composable () -> Unit)

    /** [settings] are the controls the block holds, so a search result scrolls to it; the content tints itself from [LocalHighlight]. */
    fun block(key: Any, settings: List<Setting> = emptyList(), content: @Composable () -> Unit)

    /** Sticks under the bar once the large title has scrolled away; a second pinned block would push the first off. */
    fun pinned(key: Any, content: @Composable () -> Unit)

    /** One row of a picker grid; rows that follow each other sit a grid gap apart, not a block gap. */
    fun cells(key: Any, content: @Composable () -> Unit)
}

@TonalPageDsl
interface GroupScope {
    fun tile(key: Any, setting: Setting? = null, onClick: (() -> Unit)? = null, content: @Composable () -> Unit)
}

@Composable
fun TonalPage(
    screen: Screen,
    showBack: Boolean = true,
    title: PageTitle = PageTitle.Text(screen.title),
    menu: List<MenuAction> = emptyList(),
    preview: (@Composable () -> Unit)? = null,
    previewHeight: Dp = TonalDims.PreviewPage,
    dimmed: Boolean = false,
    listState: LazyListState = rememberLazyListState(),
    content: PageScope.() -> Unit,
) {
    val host = LocalPageHost.current
    val entries = PageBuilder(preview != null).also { it.content() }.entries
    val density = LocalDensity.current
    val titleHeight = remember { mutableIntStateOf(0) }
    // Both are read in draw and layer lambdas only, so scrolling recomposes nothing here.
    val collapse = remember(listState, density) {
        val start = with(density) { TonalDims.TitleCollapseStart.toPx() }
        val trim = with(density) { TonalDims.TitleCollapseTrim.toPx() }
        val progress: () -> Float = {
            if (listState.firstVisibleItemIndex > 0) {
                1f
            } else {
                ((listState.firstVisibleItemScrollOffset - start) / maxOf(1f, titleHeight.intValue - trim)).coerceIn(0f, 1f)
            }
        }
        progress
    }
    val raised = remember(listState, density) {
        val after = with(density) { TonalDims.BarHairlineAfter.toPx() }
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > after }
    }
    val dim = animateFloatAsState(
        targetValue = if (dimmed) TonalDims.DimmedAlpha else 1f,
        animationSpec = tween(TonalDims.DimMillis, easing = TonalDims.Emphasized),
        label = "dim",
    )
    val highlight = remember { mutableStateOf<Setting?>(null) }
    ScrollToHighlight(screen, listState, entries, if (preview != null) 2 else 1, highlight)

    HighlightProvider(highlight) {
        Scaffold(containerColor = TonalColors.Bg) { inner ->
            Column(Modifier.fillMaxSize().padding(inner)) {
                TonalTopBar(
                    title = title,
                    showBack = showBack,
                    onBack = { host.nav.pop() },
                    menu = menu,
                    collapse = collapse,
                    raised = { raised.value },
                )
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(start = TonalDims.PageSide, end = TonalDims.PageSide, bottom = TonalDims.PageBottom),
                ) {
                    item(key = TITLE_KEY, contentType = TITLE_KEY) {
                        LargeTitle(screen, title) { titleHeight.intValue = it }
                    }
                    if (preview != null) {
                        item(key = PREVIEW_KEY, contentType = PREVIEW_KEY) {
                            Box(Modifier.fillMaxWidth().height(previewHeight)) { preview() }
                        }
                    }
                    for (entry in entries) {
                        if (entry.kind == Kind.Pinned) {
                            stickyHeader(key = entry.key, contentType = entry.kind) { PinnedItem(entry) }
                        } else {
                            item(key = entry.key, contentType = entry.kind) {
                                EntryItem(entry, dim, dimmed && TonalDims.BlockWhenMainSwitchOff)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The bar: back, the small title that fades in as the large one leaves, and the overflow menu. */
@Composable
fun TonalTopBar(
    title: PageTitle,
    showBack: Boolean,
    onBack: () -> Unit,
    menu: List<MenuAction> = emptyList(),
    collapse: () -> Float = { 1f },
    raised: () -> Boolean = { false },
) {
    val line = animateFloatAsState(
        targetValue = if (raised()) 1f else 0f,
        animationSpec = tween(TonalDims.BarMillis, easing = TonalDims.Emphasized),
        label = "barLine",
    )
    val rise = with(LocalDensity.current) { TonalDims.TitleRise.toPx() }
    Row(
        Modifier
            .zIndex(1f)
            .fillMaxWidth()
            .height(TonalDims.BarHeight)
            .drawWithContent {
                drawContent()
                // Just below the bar, over the list, as the mockup's shadow is.
                drawRect(TonalColors.Line9, topLeft = Offset(0f, size.height), size = Size(size.width, 1.dp.toPx()), alpha = line.value)
            }
            .background(TonalColors.Bg)
            .padding(horizontal = TonalDims.BarSide),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showBack) BarButton(Glyph.Back, "Back", onBack)
        Box(Modifier.weight(1f).padding(start = if (showBack) TonalDims.BarTitleStartBack else TonalDims.BarTitleStart)) {
            Box(
                Modifier
                    .graphicsLayer {
                        val p = collapse()
                        alpha = p
                        translationY = rise * (1f - p)
                    }
                    .clearAndSetSemantics {},
            ) {
                when (title) {
                    is PageTitle.Text -> Text(title.text, style = TonalType.BarTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    PageTitle.Wordmark -> Wordmark(TonalDims.WordmarkSmall)
                }
            }
        }
        if (menu.isNotEmpty()) {
            var open by remember { mutableStateOf(false) }
            Box {
                BarButton(Glyph.Menu, "More options") { open = true }
                TonalMenu(open, { open = false }, menu)
            }
        }
    }
}

@Composable
internal fun BarButton(glyph: Glyph, description: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(TonalDims.BarButton)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        GlyphIcon(glyph, TonalColors.Fg, TonalDims.BarGlyph)
    }
}

@Composable
private fun LargeTitle(screen: Screen, title: PageTitle, onHeight: (Int) -> Unit) {
    val root = title is PageTitle.Wordmark
    val side = TonalDims.LargeSide - TonalDims.PageSide
    Box(
        Modifier
            .fillMaxWidth()
            .onSizeChanged { onHeight(it.height) }
            .padding(start = side, end = side, top = if (root) TonalDims.LargeTopRoot else TonalDims.LargeTop, bottom = TonalDims.LargeBottom)
            .semantics(mergeDescendants = true) {
                heading()
                if (root) contentDescription = screen.title
            },
    ) {
        when (title) {
            is PageTitle.Text -> LargeTitleText(title.text)
            PageTitle.Wordmark -> Box(Modifier.height(TonalDims.WordmarkBox), contentAlignment = Alignment.CenterStart) {
                Wordmark(TonalDims.WordmarkLarge)
            }
        }
    }
}

/** A line box exactly as tall as the style says: Compose will not shrink a line below the font's own height. */
@Composable
private fun LargeTitleText(text: String) {
    val line = with(LocalDensity.current) { TonalType.LargeSub.lineHeight.toDp() }
    var lines by remember(text) { mutableIntStateOf(1) }
    Text(
        text,
        style = TonalType.LargeSub,
        onTextLayout = { lines = it.lineCount },
        modifier = Modifier.height(line * lines).wrapContentHeight(Alignment.CenterVertically, unbounded = true),
    )
}

// ── The entries a page declares ──

private const val TITLE_KEY = "title"
private const val PREVIEW_KEY = "preview"

private enum class Kind { Heading, RootHeading, Tile, Note, Block, MainSwitch, Pinned, Cells }

private class Entry(
    val key: Any,
    val kind: Kind,
    val gap: Dp,
    val group: Int,
    val position: TilePosition,
    val settings: List<Setting>,
    val onClick: (() -> Unit)?,
    val dimmable: Boolean,
    val content: @Composable () -> Unit,
)

private class PendingTile(val key: Any, val setting: Setting?, val onClick: (() -> Unit)?, val content: @Composable () -> Unit)

private class PageBuilder(private val hasPreview: Boolean) : PageScope {
    val entries = ArrayList<Entry>()
    private val keys = hashSetOf<Any>(TITLE_KEY, PREVIEW_KEY)
    private var groups = 0
    private var dimmable = false

    override fun heading(text: String, root: Boolean) {
        var key = "heading:$text"
        var n = 1
        while (key in keys) key = "heading:$text#${n++}"
        add(key, if (root) Kind.RootHeading else Kind.Heading) { HeadingText(text, root) }
    }

    override fun mainSwitch(setting: Setting, content: @Composable () -> Unit) {
        add(setting, Kind.MainSwitch, settings = listOf(setting), content = content)
        dimmable = true
    }

    override fun group(content: GroupScope.() -> Unit) {
        val pending = ArrayList<PendingTile>()
        val scope = object : GroupScope {
            override fun tile(key: Any, setting: Setting?, onClick: (() -> Unit)?, content: @Composable () -> Unit) {
                pending += PendingTile(key, setting, onClick, content)
            }
        }
        scope.content()
        val id = groups++
        pending.forEachIndexed { i, t ->
            val position = when {
                pending.size == 1 -> TilePosition.Only
                i == 0 -> TilePosition.First
                i == pending.lastIndex -> TilePosition.Last
                else -> TilePosition.Middle
            }
            add(t.key, Kind.Tile, id, position, listOfNotNull(t.setting), t.onClick, t.content)
        }
    }

    override fun note(key: Any, content: @Composable () -> Unit) = add(key, Kind.Note, content = content)

    override fun block(key: Any, settings: List<Setting>, content: @Composable () -> Unit) =
        add(key, Kind.Block, settings = settings, content = content)

    override fun pinned(key: Any, content: @Composable () -> Unit) = add(key, Kind.Pinned, content = content)

    override fun cells(key: Any, content: @Composable () -> Unit) = add(key, Kind.Cells, content = content)

    private fun add(
        key: Any,
        kind: Kind,
        group: Int = -1,
        position: TilePosition = TilePosition.Only,
        settings: List<Setting> = emptyList(),
        onClick: (() -> Unit)? = null,
        content: @Composable () -> Unit,
    ) {
        // The renderer has no saved-state registry, so a key that would crash on a phone passes every preview.
        require(key is Serializable || key is Parcelable) { "Lazy item key ${key::class.java.name} cannot be saved in a Bundle" }
        require(keys.add(key)) { "Duplicate item key $key" }
        entries += Entry(key, kind, gapBefore(entries.lastOrNull(), kind, group), group, position, settings, onClick, dimmable, content)
    }

    private fun gapBefore(prev: Entry?, kind: Kind, group: Int): Dp = when {
        prev == null -> if (hasPreview) TonalDims.BlockGap else 0.dp
        prev.kind == Kind.Pinned -> 0.dp
        kind == Kind.Tile && prev.kind == Kind.Tile && prev.group == group -> TonalDims.TileGap
        kind == Kind.Tile && prev.kind == Kind.Heading -> TonalDims.HeadingGap
        kind == Kind.Cells && prev.kind == Kind.Cells -> TonalDims.GridGap
        else -> TonalDims.BlockGap
    }
}

// ── Drawing the entries ──

@Composable
private fun EntryItem(entry: Entry, dim: State<Float>, blocked: Boolean) {
    Box(
        Modifier
            .gapAbove(entry.gap)
            .fillMaxWidth()
            .then(if (entry.dimmable) Modifier.graphicsLayer { alpha = dim.value } else Modifier),
    ) {
        if (entry.kind == Kind.Tile) TileSurface(entry) else entry.content()
        if (blocked && entry.dimmable) Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { } })
    }
}

@Composable
private fun PinnedItem(entry: Entry) {
    // It is opaque, so it takes touches too; a bare one reaches the item scrolled under it.
    Box(Modifier.fillMaxWidth().background(TonalColors.Bg).pointerInput(Unit) {}) {
        Box(Modifier.gapAbove(entry.gap).padding(bottom = TonalDims.BlockGap)) { entry.content() }
    }
}

@Composable
private fun HeadingText(text: String, root: Boolean) {
    Text(
        text,
        style = if (root) TonalType.HeadingRoot else TonalType.Heading,
        modifier = Modifier
            .padding(start = TonalDims.HeadingStart, top = if (root) TonalDims.HeadingTopRoot else TonalDims.HeadingTop)
            .semantics { heading() },
    )
}

@Composable
private fun TileSurface(entry: Entry) {
    // The search flash replaces the tile's fill, as the mockup's keyframes replace its background.
    val flash = if (entry.settings.isEmpty()) null else rememberFlash(entry.settings)
    Box(
        Modifier
            .fillMaxWidth()
            .clip(TonalShapes.of(entry.position))
            .then(
                if (flash == null) {
                    Modifier.background(TonalColors.Tile)
                } else {
                    Modifier.drawBehind { drawRect(lerp(FlashStart, TonalColors.Tile, flash.value)) }
                },
            )
            .then(
                if (entry.onClick != null) {
                    Modifier.clickable(interactionSource = null, indication = TonalPress, role = Role.Button, onClick = entry.onClick)
                } else {
                    Modifier
                },
            ),
    ) {
        entry.content()
    }
}

internal val FlashStart = TonalColors.CoralTonal.compositeOver(TonalColors.Bg)

@Composable
private fun rememberFlash(settings: List<Setting>): Animatable<Float, AnimationVector1D> {
    val target = LocalHighlight.current
    return rememberFlash(target != null && target in settings)
}

/** Runs from 0 to 1 while [hit]; a control that is not the target stays at 1. */
@Composable
internal fun rememberFlash(hit: Boolean): Animatable<Float, AnimationVector1D> {
    // A fresh animatable per state, so the first frame of the flash is already the flash colour.
    val fade = remember(hit) { Animatable(if (hit) 0f else 1f) }
    LaunchedEffect(fade) {
        if (hit) fade.animateTo(1f, tween(TonalDims.FlashMillis, easing = TonalDims.Emphasized))
    }
    return fade
}

/** A block that draws nothing takes no space and no gap, so a conditional note leaves no hole. */
private fun Modifier.gapAbove(gap: Dp): Modifier = if (gap == 0.dp) {
    this
} else {
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        if (placeable.height == 0) {
            layout(placeable.width, 0) {}
        } else {
            val g = gap.roundToPx()
            layout(placeable.width, placeable.height + g) { placeable.place(0, g) }
        }
    }
}

/** The tile's white overlay for press, keyboard focus and hover; anything else that taps keeps the theme's ripple. */
internal object TonalPress : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = PressNode(interactionSource)

    override fun hashCode(): Int = -1

    override fun equals(other: Any?): Boolean = other === this
}

private class PressNode(private val source: InteractionSource) : Modifier.Node(), DrawModifierNode {
    private val level = Animatable(0f)
    private var pressed = false
    private var focused = false
    private var hovered = false

    override fun onAttach() {
        coroutineScope.launch {
            source.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> pressed = true
                    is PressInteraction.Release, is PressInteraction.Cancel -> pressed = false
                    is FocusInteraction.Focus -> focused = true
                    is FocusInteraction.Unfocus -> focused = false
                    is HoverInteraction.Enter -> hovered = true
                    is HoverInteraction.Exit -> hovered = false
                    else -> return@collect
                }
                val to = when {
                    pressed || focused -> TonalColors.PressOverlay.alpha
                    hovered -> TonalColors.HoverOverlay.alpha
                    else -> 0f
                }
                launch { level.animateTo(to, tween(PRESS_MILLIS, easing = TonalDims.Emphasized)) }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (level.value > 0f) drawRect(Color.White, alpha = level.value)
    }
}

private const val PRESS_MILLIS = 150

// ── Search highlight ──

@Composable
private fun HighlightProvider(state: State<Setting?>, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalHighlight provides state.value, content = content)
}

@Composable
private fun ScrollToHighlight(
    screen: Screen,
    listState: LazyListState,
    entries: List<Entry>,
    leading: Int,
    highlight: MutableState<Setting?>,
) {
    val latest = rememberUpdatedState(entries)
    val density = LocalDensity.current
    LaunchedEffect(Unit) {
        val target = SearchHighlight.target.value
        if (target == null || target.screen != screen) return@LaunchedEffect
        try {
            snapshotFlow { listState.layoutInfo.totalItemsCount }.first { it > 0 }
            val index = latest.value.indexOfFirst { target in it.settings }
            if (index >= 0) {
                // The item holds its gap above the tile, so its top lands a gap higher than the tile's.
                val row = with(density) { TonalDims.RowMin.roundToPx() }
                val gap = with(density) { latest.value[index].gap.roundToPx() }
                val top = (listState.layoutInfo.viewportSize.height - row) / 2 - gap
                listState.animateScrollToItem(leading + index, -top.coerceAtLeast(0))
                highlight.value = target
                delay(FLASH_HOLD_MILLIS)
            }
        } finally {
            highlight.value = null
            if (SearchHighlight.target.value == target) SearchHighlight.target.value = null
        }
    }
}

private const val FLASH_HOLD_MILLIS = 1400L
