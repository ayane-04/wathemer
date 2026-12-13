// The full emoji list on its own page: WhatsApp's keyboard tabs folded, each emoji in the phone's own font with its file name, skin tones under a chip, and a search.
package com.wathemer.app.settings.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.tonal.LeadFrame
import com.wathemer.app.settings.tonal.NoteRow
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalPage
import com.wathemer.app.settings.tonal.TonalType
import com.wathemer.app.settings.tonal.foldToggle
import com.wathemer.app.util.EmojiGuide
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ── The page ──

/** Extras > Emoji > How to make an emoji set > All emoji. */
@Composable
fun ExtrasEmojiListPage() {
    val copy = rememberNameCopier(EMOJI_CLIP_LABEL)
    EmojiListContent(onCopy = copy)
}

private const val EMOJI_CLIP_LABEL = "Emoji file name"
private const val SEARCH_KEY = "search"

// One bit per section, so the open ones are a plain number that survives a rotation.
private fun Int.isOpen(section: Int): Boolean = ((this shr section) and 1) == 1

private fun Int.toggled(section: Int): Int = this xor (1 shl section)

// The emoji whose skin tones are open, as one line of their names, so it survives a rotation too.
private fun String.holds(sequence: String): Boolean = sequence in split(' ')

private fun String.flipped(sequence: String): String =
    (if (holds(sequence)) split(' ').filter { it != sequence } else split(' ') + sequence).filter { it.isNotEmpty() }.joinToString(" ")

/** The list for one query, worked out in one go, so a search's sections and whether it searches always agree. */
internal class Listed(val searching: Boolean, val sections: List<EmojiGuide.Section>)

/** The list for [query]; it reads the table and, at the first search, every emoji's names, so never call it on the main thread. */
internal fun listedOf(query: String): Listed = Listed(EmojiGuide.searching(query), EmojiGuide.sections(query))

/** The page without its actions, so a preview can open it with a search typed, sections open ([initialOpen] has a bit per section), tones open, or its list worked out already. */
@Composable
internal fun EmojiListContent(onCopy: (String) -> Unit, initialQuery: String = "", initialOpen: Int = 0, initialTones: String = "", initialListed: Listed? = null) {
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    var open by rememberSaveable { mutableIntStateOf(initialOpen) }
    var tones by rememberSaveable { mutableStateOf(initialTones) }
    // The list is worked out off the main thread; the whole list is kept once the Emoji page has read it.
    val listed by produceState(initialListed ?: EmojiGuidePrep.sections?.takeIf { query.isBlank() }?.let { Listed(false, it) }, query) {
        value = withContext(Dispatchers.Default) { listedOf(query) }
    }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    // Keeps the list above the keyboard, as the icon list's does.
    Box(Modifier.fillMaxSize().imePadding()) {
        TonalPage(Screen.ExtrasEmojiList, listState = listState) {
            block(SEARCH_KEY) { GuideSearchField(query, { query = it }, EmojiGuide.SEARCH_HINT) { scope.launch { listState.scrollToSearch() } } }
            note("note") { NoteRow(EmojiGuide.LIST_NOTE) }
            val shown = listed ?: return@TonalPage
            if (shown.sections.isEmpty()) note("none") { NoteRow(EmojiGuide.NO_MATCH) }
            for (section in shown.sections) {
                // A search opens every section it found something in, and gives its skin tones rows of their own.
                val isOpen = shown.searching || open.isOpen(section.index)
                val toggle = if (shown.searching) null else ({ open = open.toggled(section.index) })
                val count = section.rows.size
                group {
                    tile("group:${section.index}") { GuideGroupHeader(section.title, count, if (count == 1) "1 emoji" else "$count emoji", isOpen, toggle) }
                    if (isOpen) {
                        for (row in section.rows) {
                            val sequence = row.entry.sequence
                            val tonesOpen = row.tones.isNotEmpty() && tones.holds(sequence)
                            val chip = if (row.tones.isEmpty()) null else tonesOpen
                            tile("emoji:${section.index}:$sequence", onClick = { onCopy(row.file) }) { EmojiRow(row, chip) { tones = tones.flipped(sequence) } }
                            if (tonesOpen) {
                                for (tone in row.tones) tile("tone:${section.index}:${tone.entry.sequence}", onClick = { onCopy(tone.file) }) { EmojiRow(tone, null) {} }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Puts the field at the top, where the results it makes stay above the keyboard. */
private suspend fun LazyListState.scrollToSearch() {
    val item = layoutInfo.visibleItemsInfo.firstOrNull { it.key == SEARCH_KEY } ?: return
    scrollToItem(item.index)
}

// ── A row of the list ──

private val EmojiSide = 30.dp
private val ChipPadH = 12.dp
private val ChipPadV = 6.dp

/** The emoji in the phone's own font, its name, and the name to give its picture; [tonesOpen] is null for one with no skin tones, else whether its chip is open. */
@Composable
private fun EmojiRow(row: EmojiGuide.Row, tonesOpen: Boolean?, onTones: () -> Unit) {
    // The glyph keeps its size whatever the font scale, so it always fits its frame.
    val glyph = with(LocalDensity.current) { TextStyle(fontSize = EmojiSide.toSp()) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = TonalDims.RowMin).padding(horizontal = TonalDims.RowPadH, vertical = TonalDims.RowPadV),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TonalDims.RowGap),
    ) {
        LeadFrame(ring = false) {
            // The name beside it says what it is, so a screen reader does not hear it twice.
            Box(Modifier.fillMaxSize().background(TonalColors.PreviewBg).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
                Text(row.entry.text, style = glyph)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TonalDims.RowTextGap)) {
            Text(row.entry.name.replaceFirstChar { it.uppercaseChar() }, style = TonalType.RowTitle)
            Text(row.file, style = GuideFileName)
        }
        if (tonesOpen != null) TonesChip(tonesOpen, onTones)
    }
}

/** Opens and folds the skin tones under their emoji; the pill is smaller than a finger, so its target is the minimum interactive size. */
@Composable
private fun TonesChip(open: Boolean, onToggle: () -> Unit) {
    val pill = RoundedCornerShape(50)
    Box(
        Modifier
            .minimumInteractiveComponentSize()
            .clip(pill)
            .foldToggle(open, onToggle)
            .background(if (open) TonalColors.CoralTonal else TonalColors.ChipNeutral)
            .padding(horizontal = ChipPadH, vertical = ChipPadV),
    ) {
        Text(EmojiGuide.TONES, style = TonalType.RowState)
    }
}
