// Debug only: one picture of every Tonal token, glyph and shape, to hold the build against the mockup.
package com.wathemer.app.settings.previews

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.wathemer.app.settings.tonal.Glyph
import com.wathemer.app.settings.tonal.GlyphChip
import com.wathemer.app.settings.tonal.GlyphIcon
import com.wathemer.app.settings.tonal.TilePosition
import com.wathemer.app.settings.tonal.Tone
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalShapes
import com.wathemer.app.settings.tonal.TonalType
import com.wathemer.app.settings.tonal.Wordmark

private const val SHEET_HEIGHT = 2980

@Preview(
    name = "00 design sheet",
    widthDp = 412,
    heightDp = SHEET_HEIGHT,
    device = "spec:width=412dp,height=${SHEET_HEIGHT}dp,dpi=320",
    showBackground = true,
    backgroundColor = 0xFF0A0A0A,
)
@Composable
fun Shot00_DesignSheet() = PreviewHost { DesignSheet() }

private val caption = TextStyle(fontSize = 10.sp, color = TonalColors.Muted)
private val captionSubtle = TextStyle(fontSize = 8.sp, color = TonalColors.Subtle)

// Chrome glyphs sit bare on the page; every other glyph wears its category's chip.
private class GlyphGroup(val label: String, val glyphs: List<Glyph>, val tone: Tone?)

private val neutral = Tone(TonalColors.ChipNeutral, TonalColors.ChipNeutralFg)

private val glyphGroups = listOf(
    GlyphGroup("chrome", listOf(Glyph.Back, Glyph.Menu, Glyph.Search, Glyph.Close, Glyph.Info, Glyph.Check, Glyph.Reset, Glyph.Plus, Glyph.Swap, Glyph.Arrow), null),
    GlyphGroup("colours", listOf(Glyph.Colours, Glyph.Unread, Glyph.Selection, Glyph.StatusBar), Tone.forKey("colours")),
    GlyphGroup("home", listOf(Glyph.Home, Glyph.ChatList, Glyph.SearchBar, Glyph.BottomNav, Glyph.Header, Glyph.Fab, Glyph.MiniFab), Tone.forKey("home")),
    GlyphGroup("chats", listOf(Glyph.Chats, Glyph.Bubbles, Glyph.Ticks, Glyph.Compose, Glyph.ChatHeader, Glyph.Quotes, Glyph.Misc, Glyph.Tray), Tone.forKey("chats")),
    GlyphGroup("wallpaper", listOf(Glyph.Wallpaper, Glyph.ChatWalls), Tone.forKey("wallpaper")),
    GlyphGroup("glass", listOf(Glyph.Glass, Glyph.Surface, Glyph.Edges, Glyph.Effects, Glyph.Advanced), Tone.forKey("glass")),
    GlyphGroup("extras", listOf(Glyph.Extras, Glyph.Fonts, Glyph.Icons, Glyph.Fx, Glyph.Wae), Tone.forKey("extras")),
    GlyphGroup("themes", listOf(Glyph.Themes), Tone.forKey("themes")),
    GlyphGroup("store", listOf(Glyph.Store), Tone.forKey("store")),
    GlyphGroup("default", listOf(Glyph.Misc), Tone.Default),
    GlyphGroup("neutral", listOf(Glyph.Save, Glyph.Folder, Glyph.Undo, Glyph.Cloud, Glyph.Link, Glyph.Chats, Glyph.Plus), neutral),
)

private class TypeSample(val name: String, val style: TextStyle, val backdrop: Color? = null)

private val typeScale = listOf(
    TypeSample("BarTitle", TonalType.BarTitle),
    TypeSample("LargeRoot", TonalType.LargeRoot),
    TypeSample("LargeSub", TonalType.LargeSub),
    TypeSample("RowTitle", TonalType.RowTitle),
    TypeSample("RowSub", TonalType.RowSub),
    TypeSample("RowState", TonalType.RowState),
    TypeSample("RowStateOn", TonalType.RowStateOn),
    TypeSample("SliderTitle", TonalType.SliderTitle),
    TypeSample("SliderValue 1234567890", TonalType.SliderValue),
    TypeSample("Bubble 1234567890", TonalType.Bubble, TonalColors.CoralDeep),
    TypeSample("Heading", TonalType.Heading),
    TypeSample("HeadingRoot", TonalType.HeadingRoot),
    TypeSample("MainTitle", TonalType.MainTitle),
    TypeSample("MainSub", TonalType.MainSub),
    TypeSample("Note", TonalType.Note),
    TypeSample("NoteInline", TonalType.NoteInline),
    TypeSample("Chip", TonalType.Chip),
    TypeSample("PresetName", TonalType.PresetName),
    TypeSample("PickLabel", TonalType.PickLabel),
    TypeSample("PickLabelSelected", TonalType.PickLabelSelected),
    TypeSample("SearchInput", TonalType.SearchInput),
    TypeSample("SearchHint", TonalType.SearchHint),
    TypeSample("ResultTitle", TonalType.ResultTitle),
    TypeSample("ResultPath", TonalType.ResultPath),
    TypeSample("SheetTitle", TonalType.SheetTitle),
    TypeSample("RailLabel", TonalType.RailLabel),
    TypeSample("RailValue", TonalType.RailValue),
    TypeSample("CompareCaption", TonalType.CompareCaption),
    TypeSample("Button", TonalType.Button),
    TypeSample("DialogTitle", TonalType.DialogTitle),
    TypeSample("DialogSupport", TonalType.DialogSupport),
    TypeSample("HexInput 0123ABCDEF", TonalType.HexInput),
    TypeSample("Menu", TonalType.Menu),
    TypeSample("FontName", TonalType.FontName),
    TypeSample("FontSample", TonalType.FontSample),
    TypeSample("Snack", TonalType.Snack, TonalColors.SnackBg),
    TypeSample("MovedTitleStyle", TonalType.MovedTitleStyle),
    TypeSample("MovedLine", TonalType.MovedLine),
)

private val swatches = listOf(
    "Bg" to TonalColors.Bg, "Tile" to TonalColors.Tile, "Raised" to TonalColors.Raised, "Menu" to TonalColors.Menu,
    "Coral" to TonalColors.Coral, "CoralDeep" to TonalColors.CoralDeep, "CoralBright" to TonalColors.CoralBright,
    "CoralTonal" to TonalColors.CoralTonal, "CoralTonalSoft" to TonalColors.CoralTonalSoft,
    "Fg" to TonalColors.Fg, "Muted" to TonalColors.Muted, "Subtle" to TonalColors.Subtle,
    "Line9" to TonalColors.Line9, "Line14" to TonalColors.Line14,
    "Track" to TonalColors.Track, "SwitchOff" to TonalColors.SwitchOff, "SwitchThumbOn" to TonalColors.SwitchThumbOn,
    "PreviewBg" to TonalColors.PreviewBg, "ChipGlobal" to TonalColors.ChipGlobal,
    "ChipNeutral" to TonalColors.ChipNeutral, "ChipNeutralFg" to TonalColors.ChipNeutralFg,
    "MovedTitle" to TonalColors.MovedTitle, "MovedText" to TonalColors.MovedText,
    "SnackBg" to TonalColors.SnackBg, "SnackText" to TonalColors.SnackText,
    "Scrim" to TonalColors.Scrim, "PressOverlay" to TonalColors.PressOverlay, "HoverOverlay" to TonalColors.HoverOverlay,
    "Error" to TonalColors.Error,
)

@Composable
private fun DesignSheet() {
    val shown = glyphGroups.flatMap { it.glyphs }.toSet()
    check(shown.size == Glyph.entries.size) { "not on the sheet: ${Glyph.entries - shown}" }
    check(Glyph.entries.all { Glyph.byKey(it.key) == it }) { "two glyphs share a key" }
    Column(
        Modifier
            .fillMaxSize()
            .background(TonalColors.Bg)
            .padding(horizontal = TonalDims.PageSide, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(TonalDims.BlockGap),
    ) {
        Section("Wordmark") { WordmarkSample() }
        Section("Glyphs") { GlyphSamples() }
        Section("Rows") { RowSamples() }
        Section("Tile shapes") { ShapeSamples() }
        Section("Colours") { SwatchSamples() }
        Section("Material defaults") { ThemeSamples() }
        Section("Type") { TypeSamples() }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(TonalDims.HeadingGap)) {
        Text(title, style = TonalType.Heading, modifier = Modifier.padding(start = TonalDims.HeadingStart))
        content()
    }
}

@Composable
private fun WordmarkSample() {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.height(TonalDims.WordmarkBox), contentAlignment = Alignment.CenterStart) { Wordmark(TonalDims.WordmarkLarge) }
            Text("large", style = caption)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Wordmark(TonalDims.WordmarkSmall)
            Text("small", style = caption)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GlyphSamples() {
    Column(
        Modifier
            .fillMaxWidth()
            .background(TonalColors.Tile, TonalShapes.Only)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (group in glyphGroups) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.width(56.dp).height(TonalDims.ChipSize), contentAlignment = Alignment.CenterStart) {
                    val labelColor = group.tone?.glyph ?: TonalColors.Muted
                    Text(group.label, style = caption.copy(fontWeight = FontWeight.SemiBold, color = labelColor), maxLines = 1)
                }
                FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (glyph in group.glyphs) GlyphCell(glyph, group.tone)
                }
            }
        }
    }
}

@Composable
private fun GlyphCell(glyph: Glyph, tone: Tone?) {
    Column(Modifier.width(TonalDims.ChipSize), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (tone != null) {
            GlyphChip(glyph, tone)
        } else {
            val tint = when (glyph) {
                Glyph.Info -> TonalColors.Subtle
                Glyph.Reset -> TonalColors.Muted
                else -> TonalColors.Fg
            }
            Box(Modifier.size(TonalDims.ChipSize), contentAlignment = Alignment.Center) { GlyphIcon(glyph, tint, TonalDims.BarGlyph) }
        }
        Text(glyph.key, style = captionSubtle, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible)
    }
}

@Composable
private fun RowSamples() {
    Column(verticalArrangement = Arrangement.spacedBy(TonalDims.TileGap)) {
        RowSample(Glyph.Colours, "Colours", "Accent, background, text", "Bordeaux", false, TilePosition.First)
        RowSample(Glyph.Home, "Home screen", "Chat list, search bar, bottom navigation", null, false, TilePosition.Middle)
        RowSample(Glyph.Wallpaper, "Wallpaper", "dim, blur, chat wallpapers", "On", true, TilePosition.Last)
    }
}

@Composable
private fun RowSample(glyph: Glyph, title: String, summary: String, state: String?, on: Boolean, position: TilePosition) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = TonalDims.RowMin)
            .background(TonalColors.Tile, TonalShapes.of(position))
            .padding(horizontal = TonalDims.RowPadH, vertical = TonalDims.RowPadV),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TonalDims.RowGap),
    ) {
        GlyphChip(glyph, Tone.forKey(glyph.key))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TonalDims.RowTextGap)) {
            Text(title, style = TonalType.RowTitle)
            Text(summary, style = TonalType.RowSub, maxLines = 2)
        }
        if (state != null) {
            Text(state, style = if (on) TonalType.RowStateOn else TonalType.RowState, modifier = Modifier.padding(start = TonalDims.StatePadStart))
        }
    }
}

@Composable
private fun ShapeSamples() {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(TonalDims.TileGap)) {
            ShapeTile(TilePosition.First)
            ShapeTile(TilePosition.Middle)
            ShapeTile(TilePosition.Last)
        }
        ShapeTile(TilePosition.Only)
    }
}

@Composable
private fun ShapeTile(position: TilePosition) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(TonalDims.RowMinCompact)
            .background(TonalColors.Tile, TonalShapes.of(position))
            .padding(horizontal = TonalDims.RowPadH),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(position.name, style = TonalType.RowTitle)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SwatchSamples() {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((name, color) in swatches) {
            Column(Modifier.width(70.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val shape = RoundedCornerShape(10.dp)
                Box(Modifier.fillMaxWidth().height(34.dp).clip(shape).background(TonalColors.Bg).border(1.dp, TonalColors.Line14, shape)) {
                    Box(Modifier.fillMaxSize().background(color))
                }
                Text(name, style = caption.copy(color = TonalColors.Fg), maxLines = 1, softWrap = false, overflow = TextOverflow.Visible)
                Text("#%08X".format(color.toArgb()), style = captionSubtle, maxLines = 1)
            }
        }
    }
}

// Components with no colours passed in, to show what TonalTheme alone gives them.
@Composable
private fun ThemeSamples() {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = true, onCheckedChange = null)
            Switch(checked = false, onCheckedChange = null)
            RadioButton(selected = true, onClick = null)
            RadioButton(selected = false, onClick = null)
        }
        Snackbar { Text("Reset to stock.") }
    }
}

@Composable
private fun TypeSamples() {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        for (sample in typeScale) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val shape = RoundedCornerShape(8.dp)
                val backdrop = if (sample.backdrop != null) Modifier.background(sample.backdrop, shape).padding(horizontal = 6.dp) else Modifier
                Box(Modifier.weight(1f)) {
                    Text(sample.name, style = sample.style, maxLines = 1, softWrap = false, modifier = backdrop)
                }
                Text(spec(sample.style), style = captionSubtle.copy(textAlign = TextAlign.End), maxLines = 1)
            }
        }
    }
}

private fun spec(style: TextStyle): String {
    val out = StringBuilder("${num(style.fontSize.value)} / ${style.fontWeight?.weight ?: 400}")
    if (style.letterSpacing.value != 0f) out.append(" ls ${num(style.letterSpacing.value)}")
    if (style.lineHeight.isSpecified) out.append(" lh ${num(style.lineHeight.value)}")
    if (style.fontFeatureSettings != null) out.append(" tnum")
    return out.toString()
}

private fun num(v: Float) = if (v == v.toInt().toFloat()) v.toInt().toString() else v.toString()
