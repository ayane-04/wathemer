// Debug only: the Tonal rows and controls inside real pages, held against the mockup shots they stand for.
package com.wathemer.app.settings.previews

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.sp
import com.wathemer.app.R
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.pages.GLASS_COLOURS_NOTE
import com.wathemer.app.settings.prefs.BubbleStyles
import com.wathemer.app.settings.preview.BubbleThumb
import com.wathemer.app.settings.preview.LocalPreviewWallpaper
import com.wathemer.app.settings.preview.LocalThemeSnapshot
import com.wathemer.app.settings.preview.SingleBubblePreview
import com.wathemer.app.settings.preview.WaPreview
import com.wathemer.app.settings.preview.WaPreviewKind
import com.wathemer.app.settings.registry.Setting
import com.wathemer.app.settings.tonal.ChatWallRow
import com.wathemer.app.settings.tonal.ColourRow
import com.wathemer.app.settings.tonal.Glyph
import com.wathemer.app.settings.tonal.GroupScope
import com.wathemer.app.settings.tonal.LeadFrame
import com.wathemer.app.settings.tonal.MainSwitchBar
import com.wathemer.app.settings.tonal.MenuAction
import com.wathemer.app.settings.tonal.NoteRow
import com.wathemer.app.settings.tonal.PickCell
import com.wathemer.app.settings.tonal.PresetTile
import com.wathemer.app.settings.tonal.PresetTiles
import com.wathemer.app.settings.tonal.PreviewCard
import com.wathemer.app.settings.tonal.SideSwitch
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalPage
import com.wathemer.app.settings.tonal.actionRow
import com.wathemer.app.settings.tonal.designHeightOf
import com.wathemer.app.settings.tonal.pageRow
import com.wathemer.app.settings.tonal.pickerRow
import com.wathemer.app.settings.tonal.radioRow
import com.wathemer.app.settings.tonal.sliderRow
import com.wathemer.app.settings.tonal.switchRow
import com.wathemer.app.settings.tonal.themeRow
import com.wathemer.app.util.FillGradient
import kotlin.math.roundToInt

internal const val SHEET_DEVICE = "spec:width=412dp,height=915dp,dpi=320"

@Preview(name = "00 components glass", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ComponentsGlass() = PreviewHost(listOf(Screen.CategoryList, Screen.LiquidGlass)) { GlassSample() }

@Preview(name = "00 components surface", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ComponentsSurface() = PreviewHost(listOf(Screen.CategoryList, Screen.LiquidGlass, Screen.GlassSurface)) { SurfaceSample() }

@Preview(name = "00 components colours", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ComponentsColours() = PreviewHost(listOf(Screen.CategoryList, Screen.GlobalColors)) { ColoursSample() }

@Preview(name = "00 components ticks", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ComponentsTicks() = PreviewHost(listOf(Screen.CategoryList, Screen.Chat, Screen.ChatTicks)) { TicksSample() }

@Preview(name = "00 components bubble picker", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ComponentsBubblePicker() = PreviewHost(listOf(Screen.CategoryList, Screen.Chat, Screen.ChatBubbles, Screen.ChatBubbleShapes)) { BubblePickerSample() }

@Preview(name = "00 components themes", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ComponentsThemes() = PreviewHost(listOf(Screen.CategoryList, Screen.Themes)) { ThemesSample() }

@Preview(name = "00 components fonts", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ComponentsFonts() = PreviewHost(listOf(Screen.CategoryList, Screen.Extras, Screen.ExtrasFonts, Screen.FontPicker)) { FontsSample() }

@Preview(name = "00 components wallpaper", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ComponentsWallpaper() = PreviewHost(listOf(Screen.CategoryList, Screen.Wallpaper)) { WallpaperSample() }

@Preview(name = "00 components chat wallpapers", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ComponentsChatWalls() = PreviewHost(listOf(Screen.CategoryList, Screen.Wallpaper, Screen.ChatWallpapers)) { ChatWallsSample() }

// ── Shared sample data ──

internal fun offOr(v: Float, unit: String) = if (v.toInt() == 0) "Off" else "${v.toInt()}$unit"

internal val SamplePresets = listOf(
    PresetTile(Setting.COLOURS_CORAL.title, 0xFFC95548.toInt(), 0xFF0A0A0A.toInt(), 0xFFFFFFFF.toInt()),
    PresetTile(Setting.COLOURS_BORDEAUX.title, 0xFFC8A878.toInt(), 0xFF1A0E0F.toInt(), 0xFFF0E5D6.toInt()),
    PresetTile(Setting.COLOURS_LAVENDER.title, 0xFFA993CC.toInt(), 0xFF09080C.toInt(), 0xFFFFFFFF.toInt()),
)

internal const val IOS_NOTE =
    "In this mode Backdrop blur sets the most blur the glass gets and Corner radius sets the corners. " +
        "The other sliders only change the blur behind the headers, the menus and the photo viewer."

internal fun GroupScope.colourSample(setting: Setting, argb: Int, global: Boolean?, gradient: FillGradient? = null) {
    tile(setting, setting) { ColourRow(setting, argb, global, {}, {}, gradient) }
}

/** An empty card of a page's size, so the rows below it sit where the mockup's do. */
@Composable
private fun BlankCard() = PreviewCard(TonalDims.PreviewPage, TonalColors.PreviewBg, TonalDims.PreviewPage) {}

// ── Pages ──

@Composable
private fun GlassSample() {
    TonalPage(Screen.LiquidGlass, menu = listOf(MenuAction("Restore recommended values") {}), preview = { BlankCard() }) {
        mainSwitch(Setting.GLASS_ENABLE) { MainSwitchBar(Setting.GLASS_ENABLE, null, true) {} }
        group {
            switchRow(Setting.GLASS_IOS_STYLE, { true }, {}, note = { IOS_NOTE })
            switchRow(Setting.GLASS_IMMERSIVE_NAVBAR, { false }, {})
        }
        group {
            pageRow(Screen.GlassSurface)
            pageRow(Screen.GlassEdges)
        }
        group {
            pageRow(Screen.GlassEffects, compact = true, glyph = false)
            pageRow(Screen.GlassAdvanced, state = { "3" }, compact = true, glyph = false)
        }
        note("last") { NoteRow(GLASS_COLOURS_NOTE) }
    }
}

@Composable
private fun SurfaceSample() {
    TonalPage(Screen.GlassSurface, preview = { BlankCard() }) {
        group {
            sliderRow(Setting.SURFACE_BACKDROP_BLUR, { 9f }, {}, 4f..40f, 35) { "${it.toInt()}" }
            sliderRow(Setting.SURFACE_TINT_STRENGTH, { 8f }, {}, 0f..80f, 79) { "${(it / 80f * 100f).roundToInt()}%" }
            switchRow(Setting.SURFACE_TINT_FOLLOWS, { true }, {})
            sliderRow(Setting.SURFACE_DIM_BRIGHT_AREAS, { 60f }, {}, 0f..100f, 99) { offOr(it, "%") }
            sliderRow(Setting.SURFACE_CORNER_RADIUS, { 20f }, {}, 0f..40f, 39) { "${it.toInt()}" }
            sliderRow(Setting.SURFACE_COLOUR, { 110f }, {}, 100f..200f, 99) { if (it.toInt() == 100) "Off" else "${it.toInt()}%" }
            sliderRow(Setting.SURFACE_BACKDROP_CONTRAST, { 75f }, {}, 30f..100f, 69) { if (it.toInt() == 100) "Off" else "${it.toInt()}%" }
            sliderRow(Setting.SURFACE_GLOW, { 50f }, {}, 0f..100f, 99) { offOr(it, "%") }
        }
    }
}

@Composable
private fun ColoursSample() {
    val snap = LocalThemeSnapshot.current
    TonalPage(
        Screen.GlobalColors,
        menu = listOf(MenuAction("Reset to stock WhatsApp") {}),
        preview = {
            PreviewCard(TonalDims.PreviewPage, Color(snap.value.background), designHeightOf(WaPreviewKind.HomeFull)) {
                WaPreview(WaPreviewKind.HomeFull, snap.value)
            }
        },
    ) {
        block("presets", listOf(Setting.COLOURS_CORAL, Setting.COLOURS_BORDEAUX, Setting.COLOURS_LAVENDER)) {
            PresetTiles(SamplePresets, Setting.COLOURS_BORDEAUX.title) {}
        }
        heading("Colours")
        group {
            colourSample(Setting.COLOURS_ACCENT, 0xFFC8A878.toInt(), null)
            colourSample(Setting.COLOURS_BACKGROUND, 0xFF1A0E0F.toInt(), null)
            colourSample(Setting.COLOURS_TEXT, 0xFFF0E5D6.toInt(), null)
        }
        heading("More")
        group {
            pageRow(Screen.GlobalColorsUnread)
            pageRow(Screen.GlobalColorsToolbar)
            pageRow(Screen.StatusBar)
        }
    }
}

@Composable
private fun TicksSample() {
    TonalPage(Screen.ChatTicks, preview = { BlankCard() }) {
        group {
            pickerRow(Setting.TICKS_TICK_STYLE, { "Style 12" }) {}
            colourSample(Setting.TICKS_READ_TICK, 0xFF53BDEB.toInt(), false)
            colourSample(Setting.TICKS_DELIVERED_TICK, 0xFFF0E5D6.toInt(), true)
        }
        note("tickNote") { NoteRow("Tick colours only apply to stock ticks.") }
    }
}

@Composable
private fun BubblePickerSample() {
    val tint = Color(BubbleStyles.STOCK_DARK_INCOMING)
    TonalPage(Screen.ChatBubbleShapes) {
        pinned("top") {
            Column(verticalArrangement = Arrangement.spacedBy(TonalDims.BlockGap)) {
                PreviewCard(TonalDims.PreviewPicker, TonalColors.PreviewBg, TonalDims.PreviewPicker) {
                    SingleBubblePreview(isOutgoing = false, style = 0, tint = tint)
                }
                SideSwitch(listOf("Incoming", "Outgoing"), 0) {}
            }
        }
        note("glassNote") { NoteRow("With Liquid Glass, mask styles shape the glass; colour styles keep their look.") }
        // One block, so the rows keep the grid's own gap; as separate blocks they would sit a block gap apart.
        block("cells") {
            Column(verticalArrangement = Arrangement.spacedBy(TonalDims.GridGap)) {
                for (first in 0..9 step 3) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(TonalDims.GridGap)) {
                        for (i in first until first + 3) {
                            Column(Modifier.weight(1f)) {
                                PickCell(BubbleStyles.NAMES[i], i == 0, {}) {
                                    if (i == 0) Text("Stock", style = TextStyle(fontSize = 13.sp, color = TonalColors.Muted)) else BubbleThumb(i, false, tint)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemesSample() {
    TonalPage(Screen.Themes) {
        group {
            actionRow("save", { Setting.THEMES_SAVE_THE_CURRENT_LOOK.title }, glyph = Glyph.Save, setting = Setting.THEMES_SAVE_THE_CURRENT_LOOK) {}
            actionRow("open", { Setting.THEMES_OPEN_A_THEME_FILE.title }, glyph = Glyph.Folder, setting = Setting.THEMES_OPEN_A_THEME_FILE) {}
            pageRow(Screen.ThemeStore, summary = { "12 themes" })
            actionRow("undo", { Setting.THEMES_UNDO_THE_LAST_CHANGE.title }, glyph = Glyph.Undo, setting = Setting.THEMES_UNDO_THE_LAST_CHANGE) {}
        }
        heading("Saved")
        group {
            themeRow("blood", "Blood City", "", Pair(0xFFB0303A.toInt(), 0xFF0C0607.toInt())) {}
            themeRow("bordeaux", "Bordeaux evening", "", Pair(0xFFC8A878.toInt(), 0xFF1A0E0F.toInt())) {}
            themeRow("lavender", "Lavender", "", Pair(0xFFA993CC.toInt(), 0xFF09080C.toInt())) {}
        }
    }
}

@Composable
private fun FontsSample() {
    TonalPage(Screen.FontPicker) {
        group {
            radioRow("stock", "System default", "Stock font", null, { false }, {})
            radioRow("inter", "Inter", FONT_SAMPLE, FontFamily(Font(R.font.inter_regular)), { true }, {})
            radioRow("poppins", "Poppins", FONT_SAMPLE, FontFamily(Font(R.font.poppins_regular)), { false }, {})
            radioRow("lora", "Lora (serif)", FONT_SAMPLE, FontFamily(Font(R.font.lora_regular)), { false }, {})
            radioRow("arvo", "Arvo (serif)", FONT_SAMPLE, FontFamily(Font(R.font.arvo_regular)), { false }, {})
        }
        heading("Your fonts")
        group { actionRow("add", { "Add a font file" }, glyph = Glyph.Plus) {} }
    }
}

internal const val FONT_SAMPLE = "The quick brown fox 1234"

@Composable
private fun WallpaperSample() {
    val thumb = LocalPreviewWallpaper.current?.asImageBitmap()
    TonalPage(Screen.Wallpaper, preview = { BlankCard() }) {
        mainSwitch(Setting.WALLPAPER_USE_WALLPAPER) { MainSwitchBar(Setting.WALLPAPER_USE_WALLPAPER, null, true) {} }
        group {
            actionRow(
                Setting.WALLPAPER_CHOOSE_AN_IMAGE,
                { "Replace the image" },
                setting = Setting.WALLPAPER_CHOOSE_AN_IMAGE,
                lead = { LeadFrame { if (thumb != null) Image(thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } },
            ) {}
            sliderRow(Setting.WALLPAPER_DIM, { 35f }, {}, 0f..100f, 99) { "${it.toInt()}%" }
            sliderRow(Setting.WALLPAPER_BLUR, { 0f }, {}, 0f..150f, 149) { "${it.toInt()}" }
            pageRow(Screen.ChatWallpapers, state = { "None" })
        }
    }
}

@Composable
private fun ChatWallsSample() {
    val thumb = LocalPreviewWallpaper.current?.asImageBitmap()
    TonalPage(Screen.ChatWallpapers) {
        group {
            tile("mom") { ChatWallRow("Mom", "Dim 35% · Blur 0", thumb, 35) {} }
            tile("work") { ChatWallRow("Work", "Dim 60% · Blur 20", null, 60) {} }
        }
        note("hint") { NoteRow("None yet. In a chat, open the menu, then Chat wallpaper.") }
    }
}
