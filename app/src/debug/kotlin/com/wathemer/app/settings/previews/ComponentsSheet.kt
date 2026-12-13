// Debug only: one of every Tonal row and control in a group, on two tall sheets.
package com.wathemer.app.settings.previews

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wathemer.app.R
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.prefs.BubbleStyles
import com.wathemer.app.settings.prefs.TickStyles
import com.wathemer.app.settings.preview.BubbleThumb
import com.wathemer.app.settings.preview.LocalPreviewWallpaper
import com.wathemer.app.settings.preview.TickThumb
import com.wathemer.app.settings.registry.Setting
import com.wathemer.app.settings.tonal.ChatWallRow
import com.wathemer.app.settings.tonal.GlobalChip
import com.wathemer.app.settings.tonal.Glyph
import com.wathemer.app.settings.tonal.GlyphIcon
import com.wathemer.app.settings.tonal.LeadFrame
import com.wathemer.app.settings.tonal.MainSwitchBar
import com.wathemer.app.settings.tonal.NoteRow
import com.wathemer.app.settings.tonal.PageTitle
import com.wathemer.app.settings.tonal.PickCell
import com.wathemer.app.settings.tonal.PresetTiles
import com.wathemer.app.settings.tonal.ResetButton
import com.wathemer.app.settings.tonal.SideSwitch
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalPage
import com.wathemer.app.settings.tonal.TonalSlider
import com.wathemer.app.settings.tonal.actionRow
import com.wathemer.app.settings.tonal.pageRow
import com.wathemer.app.settings.tonal.pickerRow
import com.wathemer.app.settings.tonal.radioRow
import com.wathemer.app.settings.tonal.sliderRow
import com.wathemer.app.settings.tonal.switchRow
import com.wathemer.app.settings.tonal.themeRow
import com.wathemer.app.util.FillGradient

private const val ROWS_HEIGHT = 2780
private const val CONTROLS_HEIGHT = 1300

@Preview(
    name = "00 components rows",
    widthDp = 412,
    heightDp = ROWS_HEIGHT,
    device = "spec:width=412dp,height=${ROWS_HEIGHT}dp,dpi=320",
    showBackground = true,
    backgroundColor = 0xFF0A0A0A,
)
@Composable
fun Shot00_Components() = PreviewHost(listOf(Screen.CategoryList, Screen.GlassSurface)) { RowsSheet() }

@Preview(
    name = "00 components controls",
    widthDp = 412,
    heightDp = CONTROLS_HEIGHT,
    device = "spec:width=412dp,height=${CONTROLS_HEIGHT}dp,dpi=320",
    showBackground = true,
    backgroundColor = 0xFF0A0A0A,
)
@Composable
fun Shot00_ComponentsControls() = PreviewHost(listOf(Screen.CategoryList, Screen.GlassSurface)) { ControlsSheet() }

@Composable
private fun RowsSheet() {
    val wallpaper = LocalPreviewWallpaper.current?.asImageBitmap()
    TonalPage(Screen.GlassSurface, title = PageTitle.Text("Rows")) {
        heading("Main switch bar")
        block("bar-on") { MainSwitchBar(Setting.GLASS_ENABLE, null, true) {} }
        block("bar-off") { MainSwitchBar(Setting.WALLPAPER_USE_WALLPAPER, null, false) {} }
        block("bar-sub") { MainSwitchBar(Setting.GLASS_ENABLE, "Needs a wallpaper", false) {} }

        heading("Page rows")
        group {
            pageRow(Screen.GlobalColors, state = { "Bordeaux" })
            pageRow(Screen.Wallpaper, state = { "On" })
            pageRow(Screen.Homescreen)
            pageRow(Screen.GlassEffects, compact = true, glyph = false)
            pageRow(Screen.Updates, state = { "2.0.2" })
        }

        heading("Switch rows")
        group {
            switchRow(Setting.SURFACE_TINT_FOLLOWS, { true }, {})
            switchRow(Setting.GLASS_IMMERSIVE_NAVBAR, { false }, {})
            switchRow(Setting.STATUSBAR_THEME_STATUS_BAR, { false }, {})
            switchRow(Setting.GLASS_IOS_STYLE, { true }, {}, note = { IOS_NOTE })
        }

        heading("Picker and colour rows")
        group {
            pickerRow(Setting.TICKS_TICK_STYLE, { "Style 12" }) {}
            colourSample(Setting.COLOURS_ACCENT, 0xFFC8A878.toInt(), null)
            colourSample(Setting.TICKS_DELIVERED_TICK, 0xFFF0E5D6.toInt(), true)
            colourSample(Setting.TICKS_READ_TICK, 0xFF53BDEB.toInt(), false)
            colourSample(Setting.OUTGOING_BUBBLE_BACKGROUND, 0x6628C878, false)
            colourSample(Setting.OUTGOING_BUBBLE_BACKGROUND, 0xFF7B5CFF.toInt(), false, FillGradient(0xFF7B5CFF.toInt(), 0xFFFF4F9A.toInt(), FillGradient.DIR_DOWN_RIGHT, FillGradient.MODE_INSIDE))
            colourSample(Setting.INCOMING_BUBBLE_BACKGROUND, 0xFF00B09B.toInt(), false, FillGradient(0xFF00B09B.toInt(), 0xFF96C93D.toInt(), FillGradient.DIR_RIGHT, FillGradient.MODE_SCREEN))
            colourSample(Setting.FAB_BACKGROUND, 0x807B5CFF.toInt(), false, FillGradient(0x807B5CFF.toInt(), 0x00FF4F9A, FillGradient.DIR_DOWN, FillGradient.MODE_INSIDE))
        }

        heading("Action and list rows")
        group {
            actionRow("save", { Setting.THEMES_SAVE_THE_CURRENT_LOOK.title }, glyph = Glyph.Save) {}
            actionRow("link", { Setting.UPDATES_UPDATES_CHANNEL.title }, summary = { Setting.UPDATES_UPDATES_CHANNEL.subtitle }, glyph = Glyph.Link) {}
            actionRow(
                "image",
                { Setting.WALLPAPER_CHOOSE_AN_IMAGE.title },
                lead = { LeadFrame { if (wallpaper != null) Image(wallpaper, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } },
            ) {}
            actionRow("note", { Setting.WALLPAPER_CHAT_SCREEN.title }, glyph = Glyph.ChatWalls, note = { Setting.WALLPAPER_CHAT_SCREEN.subtitle }) {}
            themeRow("theme", "Bordeaux evening", "Wallpaper", Pair(0xFFC8A878.toInt(), 0xFF1A0E0F.toInt())) {}
            tile("wall") { ChatWallRow("Mom", "Dim 35% · Blur 0", wallpaper, 35) {} }
            tile("wall-none") { ChatWallRow("Work", "Dim 60% · Blur 20", null, 60) {} }
        }

        heading("Radio rows")
        group {
            radioRow("stock", "System default", "Stock font", null, { true }, {})
            radioRow("lora", "Lora (serif)", FONT_SAMPLE, FontFamily(Font(R.font.lora_regular)), { false }, {})
            radioRow(
                "own",
                "Imported font",
                FONT_SAMPLE,
                null,
                { false },
                {},
                trailing = { Box(Modifier.size(32.dp), Alignment.Center) { GlyphIcon(Glyph.Close, TonalColors.Subtle, 16.dp) } },
            )
        }
        note("end") { NoteRow("Tick colours only apply to stock ticks.") }
    }
}

@Composable
private fun ControlsSheet() {
    val tint = Color(BubbleStyles.STOCK_DARK_OUTGOING)
    TonalPage(Screen.GlassSurface, title = PageTitle.Text("Controls")) {
        heading("Sliders at 0, 35 and 100 percent, and with the handle held")
        group {
            sliderRow(Setting.SURFACE_GLOW, { 0f }, {}, 0f..100f, 99) { offOr(it, "%") }
            sliderRow(Setting.EDGES_EDGE_CLARITY, { 35f }, {}, 0f..100f, 99) { offOr(it, "%") }
            sliderRow(Setting.SURFACE_DIM_BRIGHT_AREAS, { 100f }, {}, 0f..100f, 99) { offOr(it, "%") }
            tile(Setting.EDGES_HIGHLIGHT_STRENGTH, Setting.EDGES_HIGHLIGHT_STRENGTH) {
                TonalSlider(Setting.EDGES_HIGHLIGHT_STRENGTH, 35f, {}, 0f..100f, 99, { offOr(it, "%") }, dragging = true)
            }
            tile(Setting.EDGES_EDGE_SHADOW, Setting.EDGES_EDGE_SHADOW) {
                TonalSlider(Setting.EDGES_EDGE_SHADOW, 30f, {}, 0f..30f, 29, { offOr(it, "%") }, dragging = true)
            }
        }

        heading("Preset tiles")
        block("presets") { PresetTiles(SamplePresets, Setting.COLOURS_LAVENDER.title) {} }

        heading("Side switch")
        block("side") { SideSwitch(listOf("Incoming", "Outgoing"), 1) {} }

        heading("Picker cells")
        block("cells") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(TonalDims.GridGap)) {
                Column(Modifier.weight(1f)) {
                    PickCell(BubbleStyles.NAMES[0], false, {}) { Text("Stock", style = TextStyle(fontSize = 13.sp, color = TonalColors.Muted)) }
                }
                Column(Modifier.weight(1f)) { PickCell(BubbleStyles.NAMES[3], false, {}) { BubbleThumb(3, true, tint) } }
                Column(Modifier.weight(1f)) { PickCell(BubbleStyles.NAMES[4], true, {}) { BubbleThumb(4, true, tint) } }
            }
        }
        block("tick-cells") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(TonalDims.GridGap)) {
                Column(Modifier.weight(1f)) { PickCell(TickStyles.NAMES[12], true, {}) { TickThumb(12) } }
                Column(Modifier.weight(1f)) { PickCell(TickStyles.NAMES[13], false, {}) { TickThumb(13) } }
                Column(Modifier.weight(1f)) { PickCell(TickStyles.NAMES[14], false, {}) { TickThumb(14) } }
            }
        }

        heading("Global chip and reset button")
        block("chip") {
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                GlobalChip()
                ResetButton {}
            }
        }
        note("end") { NoteRow("A note with an info glyph, outside any tile.") }
    }
}
