// The search overlay: type a word, see the pages and controls it names with where they live, tap one to open it.
package com.wathemer.app.settings.pages

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import com.wathemer.app.settings.registry.SearchHit
import com.wathemer.app.settings.registry.SearchIndex
import com.wathemer.app.settings.tonal.BarButton
import com.wathemer.app.settings.tonal.Glyph
import com.wathemer.app.settings.tonal.GlyphIcon
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.SearchHighlight
import com.wathemer.app.settings.tonal.TilePosition
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalPress
import com.wathemer.app.settings.tonal.TonalShapes
import com.wathemer.app.settings.tonal.TonalType

internal const val SEARCH_LABEL = "Search settings"

private const val SEPARATOR = "›"

/** Full screen above the page host; [initialQuery] and [autoFocus] are for previews, where a raised keyboard would hide the picture. */
@Composable
fun SearchOverlay(onClose: () -> Unit, initialQuery: String = "", autoFocus: Boolean = true) {
    val host = LocalPageHost.current
    var query by remember { mutableStateOf(initialQuery) }
    val hits = remember(query) { SearchIndex.query(query) }
    val fade = remember { Animatable(0f) }
    LaunchedEffect(Unit) { fade.animateTo(1f, tween(TonalDims.SearchFadeMillis, easing = TonalDims.Emphasized)) }
    BackHandler(onBack = onClose)
    Scaffold(containerColor = TonalColors.Bg, modifier = Modifier.graphicsLayer { alpha = fade.value }) { inner ->
        Column(Modifier.fillMaxSize().padding(inner).consumeWindowInsets(inner)) {
            SearchTop(query, { query = it }, onClose, autoFocus)
            SearchResults(query, hits, Modifier.weight(1f)) { hit ->
                // The page flashes the row once it has opened over its own parents.
                SearchHighlight.target.value = hit.entry.setting
                host.nav.open(hit.entry.screen)
                onClose()
            }
        }
    }
}

@Composable
private fun SearchTop(query: String, onQueryChange: (String) -> Unit, onBack: () -> Unit, autoFocus: Boolean) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    if (autoFocus) LaunchedEffect(Unit) { focus.requestFocus() }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = TonalDims.SearchTopPadH, vertical = TonalDims.SearchTopPadV),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TonalDims.SearchTopGap),
    ) {
        BarButton(Glyph.Back, "Back", onBack)
        Row(
            Modifier
                .weight(1f)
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
                    .focusRequester(focus)
                    .semantics { contentDescription = SEARCH_LABEL },
                textStyle = TonalType.SearchInput,
                cursorBrush = SolidColor(TonalColors.Fg),
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Search,
                ),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                decorationBox = { field ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) Text(SEARCH_LABEL, style = TonalType.SearchHint)
                        field()
                    }
                },
            )
        }
    }
}

@Composable
private fun SearchResults(query: String, hits: List<SearchHit>, modifier: Modifier, onOpen: (SearchHit) -> Unit) {
    val state = rememberLazyListState()
    // A new query starts at the top, not where the last list was scrolled to.
    LaunchedEffect(query) { state.scrollToItem(0) }
    LazyColumn(
        state = state,
        modifier = modifier.fillMaxWidth().imePadding(),
        contentPadding = PaddingValues(
            start = TonalDims.ResultsPadH,
            top = TonalDims.ResultsPadTop,
            end = TonalDims.ResultsPadH,
            bottom = TonalDims.ResultsPadBottom,
        ),
        verticalArrangement = Arrangement.spacedBy(TonalDims.TileGap),
    ) {
        if (hits.isEmpty() && query.isNotBlank()) {
            item(key = "empty") {
                Text(
                    "No results",
                    style = TonalType.SearchEmpty,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = TonalDims.SearchEmptyPadV),
                )
            }
        }
        itemsIndexed(hits, key = { _, hit -> "${hit.entry.screen.name}:${hit.entry.setting?.name.orEmpty()}" }) { index, hit ->
            val position = when {
                hits.size == 1 -> TilePosition.Only
                index == 0 -> TilePosition.First
                index == hits.lastIndex -> TilePosition.Last
                else -> TilePosition.Middle
            }
            ResultTile(hit, position, onOpen)
        }
    }
}

@Composable
private fun ResultTile(hit: SearchHit, position: TilePosition, onOpen: (SearchHit) -> Unit) {
    val entry = hit.entry
    Column(
        Modifier
            .fillMaxWidth()
            .clip(TonalShapes.of(position))
            .background(TonalColors.Tile)
            .clickable(interactionSource = null, indication = TonalPress, role = Role.Button) { onOpen(hit) }
            .padding(horizontal = TonalDims.ResultPadH, vertical = TonalDims.ResultPadV),
        verticalArrangement = Arrangement.spacedBy(TonalDims.ResultGap),
    ) {
        Text(entry.title, style = TonalType.ResultTitle)
        // A page directly under the root has no path: the line draws nothing but keeps its gap, as the mockup's empty line does.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(TonalDims.ResultPathGap),
            verticalArrangement = Arrangement.spacedBy(TonalDims.ResultPathGap),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            entry.path.forEachIndexed { i, part ->
                if (i > 0) Text(SEPARATOR, style = TonalType.ResultPath, modifier = Modifier.clearAndSetSemantics {})
                Text(part, style = TonalType.ResultPath)
            }
        }
    }
}
