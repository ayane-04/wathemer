// The Tonal rows: what goes inside a tile, one composable per kind of row, and the GroupScope helpers that declare a tile for each.
package com.wathemer.app.settings.tonal

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.wathemer.app.hooks.wallpaper.WallpaperImage
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.preview.brush
import com.wathemer.app.settings.registry.Setting
import com.wathemer.app.util.FillGradient
import kotlin.math.ceil
import kotlin.math.roundToInt

// ── Shared pieces ──

@Composable
private fun RowShell(modifier: Modifier, compact: Boolean, gap: Dp = TonalDims.RowGap, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = if (compact) TonalDims.RowMinCompact else TonalDims.RowMin)
            .padding(horizontal = TonalDims.RowPadH, vertical = if (compact) TonalDims.RowPadVCompact else TonalDims.RowPadV),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(gap),
        content = content,
    )
}

private fun Modifier.tap(onClick: () -> Unit): Modifier =
    clickable(interactionSource = null, indication = TonalPress, role = Role.Button, onClick = onClick)

/** The tap and the Expanded or Collapsed state on one node, since Compose gives each accessibility node only its own state. */
internal fun Modifier.foldToggle(open: Boolean, onToggle: () -> Unit): Modifier =
    tap(onToggle).semantics { stateDescription = if (open) "Expanded" else "Collapsed" }

/** Title with an optional summary under it, taking the row's remaining width. */
@Composable
private fun RowScope.RowText(title: String, summary: String, modifier: Modifier = Modifier) {
    Column(modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TonalDims.RowTextGap)) {
        Text(title, style = TonalType.RowTitle)
        if (summary.isNotEmpty()) Text(summary, style = TonalType.RowSub, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** A trailing text may take only part of the room, so the title beside it is never squeezed out. */
private fun Modifier.limitShare(): Modifier = layout { measurable, constraints ->
    val cap = if (constraints.hasBoundedWidth) (constraints.maxWidth * TonalDims.StateMaxShare).roundToInt().coerceAtLeast(constraints.minWidth) else constraints.maxWidth
    val placeable = measurable.measure(constraints.copy(maxWidth = cap))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

private val NeutralTone = Tone(TonalColors.ChipNeutral, TonalColors.ChipNeutralFg)

// ── Page row ──

/** [state] shows on the right; the row opens [screen] through the page host; [title] names it differently; [dimmed] fades it and still opens. */
@Composable
fun PageRow(
    screen: Screen,
    state: String? = null,
    summary: String = screen.summary,
    compact: Boolean = false,
    glyph: Boolean = true,
    title: String = screen.title,
    dimmed: Boolean = false,
) {
    val open = LocalPageHost.current.let { host -> { host.nav.push(screen) } }
    RowShell(Modifier.tap(open).alpha(if (dimmed) TonalDims.DimmedAlpha else 1f), compact) {
        if (glyph) {
            val chip = remember(screen) { (Glyph.byKey(screen.glyph) ?: Glyph.Misc) to Tone.forScreen(screen) }
            GlyphChip(chip.first, chip.second)
        }
        RowText(title, summary)
        if (!state.isNullOrBlank()) {
            Text(
                state,
                style = if (state == "On") TonalType.RowStateOn else TonalType.RowState,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                softWrap = false,
                modifier = Modifier.padding(start = TonalDims.StatePadStart).limitShare(),
            )
        }
    }
}

// ── Switch row ──

/** The whole tile toggles, note included; [note] sits inside the tile under the row, and [enabled] false dims it and takes no touch. */
@Composable
fun SwitchRow(
    setting: Setting,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    note: String? = null,
    subtitle: String = setting.subtitle,
    enabled: Boolean = true,
) {
    Column(
        Modifier
            .toggleable(value = checked, enabled = enabled, interactionSource = null, indication = TonalPress, role = Role.Switch, onValueChange = onCheckedChange)
            .alpha(if (enabled) 1f else TonalDims.DimmedAlpha),
    ) {
        RowShell(Modifier, compact = false) {
            RowText(setting.title, subtitle, Modifier.padding(vertical = TonalDims.RowMainPadV))
            TonalSwitch(checked, null)
        }
        if (note != null) InlineNote(note)
    }
}

/** A note inside a tile, under its row, drawn the same for every kind of row that has one. */
@Composable
private fun InlineNote(note: String) {
    Text(
        note,
        style = TonalType.NoteInline,
        modifier = Modifier
            .pullUp(TonalDims.InlineNoteOffset)
            .padding(start = TonalDims.InlineNotePadH, end = TonalDims.InlineNotePadH, bottom = TonalDims.InlineNotePadBottom),
    )
}

/** A negative margin: the content moves up by [offset] and the space it takes shrinks with it. */
private fun Modifier.pullUp(offset: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val shift = offset.roundToPx()
    layout(placeable.width, placeable.height + shift) { placeable.place(0, shift) }
}

// ── Picker row and colour row ──

/** A row that opens a picker page; [value] is the current choice, on the right. */
@Composable
fun PickerRow(setting: Setting, value: String, onClick: () -> Unit) {
    RowShell(Modifier.tap(onClick), compact = false) {
        Text(setting.title, style = TonalType.RowTitle, modifier = Modifier.weight(1f))
        Text(
            value,
            style = TonalType.RowState,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            softWrap = false,
            modifier = Modifier.padding(start = TonalDims.StatePadStart).limitShare(),
        )
    }
}

/** [global] is null for a core colour, true when the row follows the global colour, false when it holds its own; a [gradient] fills the swatch. */
@Composable
fun ColourRow(setting: Setting, color: Int, global: Boolean?, onClick: () -> Unit, onReset: () -> Unit, gradient: FillGradient? = null) {
    RowShell(Modifier.tap(onClick), compact = false, gap = TonalDims.ColourRowGap) {
        Swatch(color, gradient)
        Text(setting.title, style = TonalType.RowTitle, modifier = Modifier.weight(1f).padding(vertical = TonalDims.RowMainPadV))
        when (global) {
            true -> GlobalChip()
            false -> ResetButton(onReset)
            null -> Unit
        }
    }
}

/** The colour over a checkerboard and a ring; an opaque colour hides both, so they are only drawn for a translucent one, or a translucent end of a gradient. */
@Composable
internal fun Swatch(argb: Int, gradient: FillGradient? = null) {
    val fill = Color(argb)
    val translucent = fill.alpha < 1f || (gradient != null && Color(gradient.to).alpha < 1f)
    Box(
        Modifier
            .size(TonalDims.SwatchSize)
            .clip(CircleShape)
            .drawBehind {
                if (translucent) {
                    val cell = (TonalDims.SwatchChecker / 2).toPx()
                    val steps = ceil(size.width / cell).toInt()
                    for (x in 0 until steps) {
                        for (y in 0 until steps) {
                            if ((x + y) % 2 == 1) drawRect(TonalColors.Line14, Offset(x * cell, y * cell), Size(cell, cell))
                        }
                    }
                    val ring = TonalDims.SwatchRing.toPx()
                    drawCircle(TonalColors.Line14, radius = size.minDimension / 2f - ring / 2f, style = Stroke(ring))
                }
                if (gradient == null) drawRect(fill) else drawRect(gradient.brush())
            },
    )
}

// ── Action row and list rows ──

/** A tile that does something: a neutral chip from [glyph] or any [lead], then the title and a summary; a [note] under them taps with them. */
@Composable
fun ActionRow(
    title: String,
    summary: String? = null,
    glyph: Glyph? = null,
    lead: (@Composable () -> Unit)? = null,
    note: String? = null,
    onClick: () -> Unit,
) {
    if (note == null) {
        RowShell(Modifier.tap(onClick), compact = false) {
            ActionLead(glyph, lead)
            RowText(title, summary.orEmpty())
        }
        return
    }
    Column(Modifier.tap(onClick)) {
        RowShell(Modifier, compact = false) {
            ActionLead(glyph, lead)
            RowText(title, summary.orEmpty())
        }
        InlineNote(note)
    }
}

@Composable
private fun ActionLead(glyph: Glyph?, lead: (@Composable () -> Unit)?) {
    if (lead != null) lead() else if (glyph != null) GlyphChip(glyph, NeutralTone)
}

// ── Fold row ──

/** A tile that opens in place: the row toggles and turns its chevron, and [content] shows under it while [open]. */
@Composable
fun FoldRow(title: String, summary: String, glyph: Glyph?, open: Boolean, onToggle: () -> Unit, content: @Composable () -> Unit) {
    Column {
        RowShell(Modifier.foldToggle(open, onToggle), compact = false) {
            ActionLead(glyph, null)
            RowText(title, summary)
            GlyphIcon(Glyph.ChevronRight, TonalColors.Muted, TonalDims.NoteGlyph, Modifier.rotate(if (open) 90f else 0f))
        }
        if (open) content()
    }
}

/** The rounded square at the start of a list row; [ring] draws a hairline over the picture. */
@Composable
fun LeadFrame(modifier: Modifier = Modifier, ring: Boolean = true, content: @Composable BoxScope.() -> Unit) {
    val shape = RoundedCornerShape(TonalDims.LeadRadius)
    Box(
        modifier
            .size(TonalDims.LeadSize)
            .clip(shape)
            .drawWithContent {
                drawContent()
                if (ring) {
                    val w = TonalDims.RingWidth.toPx()
                    drawRoundRect(
                        color = TonalColors.Line9,
                        topLeft = Offset(w / 2f, w / 2f),
                        size = Size(size.width - w, size.height - w),
                        cornerRadius = CornerRadius(TonalDims.LeadRadius.toPx() - w / 2f),
                        style = Stroke(w),
                    )
                }
            },
        content = content,
    )
}

/** A saved theme; [badge] is its accent and background, drawn as two halves. */
@Composable
fun ThemeRow(name: String, description: String, badge: Pair<Int, Int>, onClick: () -> Unit) {
    RowShell(Modifier.tap(onClick), compact = false) {
        LeadFrame(ring = false) {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxSize().background(Color(badge.first)))
                Box(Modifier.weight(1f).fillMaxSize().background(Color(badge.second)))
            }
        }
        RowText(name, description)
    }
}

/** A chat wallpaper: its picture under the dim it will get, then the chat's name and [description]. */
@Composable
fun ChatWallRow(name: String, description: String, bitmap: ImageBitmap?, dim: Int, onClick: () -> Unit) {
    RowShell(Modifier.tap(onClick), compact = false) {
        ChatWallLead(bitmap, dim)
        RowText(name, description)
    }
}

/** A chat wallpaper's picture under the dim it will get, on the plain surface. */
@Composable
fun ChatWallLead(bitmap: ImageBitmap?, dim: Int) {
    LeadFrame {
        Box(Modifier.fillMaxSize().background(TonalColors.PreviewBg))
        if (bitmap != null) {
            Image(bitmap, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (dim > 0) Box(Modifier.fillMaxSize().background(Color(WallpaperImage.DIM_COLOR).copy(alpha = dim / 100f)))
        }
    }
}

// ── Radio row and note ──

/** A font choice: the name and the sample in [family] (null is the system face), a radio at the end, and an optional [trailing] control before it. */
@Composable
fun RadioRow(
    title: String,
    sample: String,
    family: FontFamily?,
    selected: Boolean,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    RowShell(
        Modifier.selectable(selected = selected, interactionSource = null, indication = TonalPress, role = Role.RadioButton, onClick = onClick),
        compact = false,
        gap = TonalDims.FontRowGap,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TonalDims.RowTextGap)) {
            Text(title, style = TonalType.FontName, fontFamily = family)
            Text(sample, style = TonalType.FontSample, fontFamily = family)
        }
        if (trailing != null) trailing()
        RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(selectedColor = TonalColors.Coral, unselectedColor = TonalColors.Muted),
        )
    }
}

/** One muted line with an info glyph, outside any tile. */
@Composable
fun NoteRow(text: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = TonalDims.NoteSide), horizontalArrangement = Arrangement.spacedBy(TonalDims.NoteGap)) {
        GlyphIcon(Glyph.Info, TonalColors.Subtle, TonalDims.NoteGlyph, Modifier.padding(top = TonalDims.NoteGlyphTop))
        Text(text, style = TonalType.Note, modifier = Modifier.weight(1f))
    }
}

// ── GroupScope helpers ──
// Changing text and state come in as lambdas, so they are read inside the tile and a change recomposes the tile alone.

fun GroupScope.pageRow(
    screen: Screen,
    state: () -> String? = { null },
    summary: () -> String = { screen.summary },
    compact: Boolean = false,
    glyph: Boolean = true,
    title: String = screen.title,
    dimmed: () -> Boolean = { false },
) {
    tile(screen) { PageRow(screen, state(), summary(), compact, glyph, title, dimmed()) }
}

fun GroupScope.switchRow(
    setting: Setting,
    checked: () -> Boolean,
    onCheckedChange: (Boolean) -> Unit,
    note: () -> String? = { null },
    subtitle: () -> String = { setting.subtitle },
    enabled: () -> Boolean = { true },
) {
    tile(setting, setting) { SwitchRow(setting, checked(), onCheckedChange, note(), subtitle(), enabled()) }
}

fun GroupScope.pickerRow(setting: Setting, value: () -> String, onClick: () -> Unit) {
    tile(setting, setting) { PickerRow(setting, value(), onClick) }
}

fun GroupScope.actionRow(
    key: Any,
    title: () -> String,
    summary: () -> String? = { null },
    glyph: Glyph? = null,
    setting: Setting? = null,
    lead: (@Composable () -> Unit)? = null,
    note: () -> String? = { null },
    onClick: () -> Unit,
) {
    tile(key, setting) { ActionRow(title(), summary(), glyph, lead, note(), onClick) }
}

fun GroupScope.foldRow(setting: Setting, glyph: Glyph, open: () -> Boolean, onToggle: () -> Unit, content: @Composable () -> Unit) {
    tile(setting, setting) { FoldRow(setting.title, setting.subtitle, glyph, open(), onToggle, content) }
}

fun GroupScope.themeRow(key: Any, name: String, description: String, badge: Pair<Int, Int>, onClick: () -> Unit) {
    tile(key) { ThemeRow(name, description, badge, onClick) }
}

fun GroupScope.radioRow(
    key: Any,
    title: String,
    sample: String,
    family: FontFamily?,
    selected: () -> Boolean,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    tile(key) { RadioRow(title, sample, family, selected(), onClick, trailing) }
}
