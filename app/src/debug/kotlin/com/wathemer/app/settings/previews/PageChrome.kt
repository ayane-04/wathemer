// Debug only: the page shell over placeholder rows, held against shot 35, shot 01 and the logo shots.
package com.wathemer.app.settings.previews

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.pages.MovedCard
import com.wathemer.app.settings.pages.SearchPill
import com.wathemer.app.settings.preview.LocalThemeSnapshot
import com.wathemer.app.settings.preview.WaPreview
import com.wathemer.app.settings.preview.WaPreviewKind
import com.wathemer.app.settings.registry.Setting
import com.wathemer.app.settings.tonal.Glyph
import com.wathemer.app.settings.tonal.GlyphChip
import com.wathemer.app.settings.tonal.GlyphIcon
import com.wathemer.app.settings.tonal.GroupScope
import com.wathemer.app.settings.tonal.MenuAction
import com.wathemer.app.settings.tonal.PageTitle
import com.wathemer.app.settings.tonal.PreviewCard
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalPage
import com.wathemer.app.settings.tonal.TonalType
import com.wathemer.app.settings.tonal.Tone
import com.wathemer.app.settings.tonal.designHeightOf

private const val PHONE = "spec:width=412dp,height=915dp,dpi=320"
private val SavedStack = listOf(Screen.CategoryList, Screen.Themes)

@Preview(name = "00 page chrome", widthDp = 412, heightDp = 915, device = PHONE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_PageChrome() = PreviewHost(SavedStack) { SavedThemesChrome() }

@Preview(name = "00 page chrome collapsed", widthDp = 412, heightDp = 915, device = PHONE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_PageChromeCollapsed() = PreviewHost(SavedStack) {
    SavedThemesChrome(rememberLazyListState(initialFirstVisibleItemIndex = 1), filler = true)
}

@Preview(name = "00 page chrome fading", widthDp = 412, heightDp = 915, device = PHONE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_PageChromeFading() = PreviewHost(SavedStack) {
    // Scrolled partway: the small title is about half in.
    val offset = with(LocalDensity.current) { 24.dp.roundToPx() }
    SavedThemesChrome(rememberLazyListState(initialFirstVisibleItemScrollOffset = offset), filler = true)
}

@Preview(name = "00 page chrome root", widthDp = 412, heightDp = 915, device = PHONE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_PageChromeRoot() = PreviewHost { RootChrome() }

@Preview(name = "00 page chrome root collapsed", widthDp = 412, heightDp = 915, device = PHONE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_PageChromeRootCollapsed() = PreviewHost {
    // Scrolled as the mockup's collapsed shot is: the title item and part of the card are gone.
    val offset = with(LocalDensity.current) { 98.dp.roundToPx() }
    RootChrome(rememberLazyListState(initialFirstVisibleItemIndex = 1, initialFirstVisibleItemScrollOffset = offset))
}

@Preview(name = "00 page dimmed", widthDp = 412, heightDp = 915, device = PHONE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_PageDimmed() = PreviewHost(listOf(Screen.CategoryList, Screen.Wallpaper)) { WallpaperChrome(dimmed = true) }

// ── Pages ──

private class SampleTheme(val name: String, val accent: Color, val background: Color)

private val SampleThemes = listOf(
    SampleTheme("Blood City", Color(0xFFB0303A), Color(0xFF0C0607)),
    SampleTheme("Bordeaux evening", Color(0xFFC8A878), Color(0xFF1A0E0F)),
    SampleTheme("Lavender", Color(0xFFA993CC), Color(0xFF09080C)),
)

private val NeutralTone = Tone(TonalColors.ChipNeutral, TonalColors.ChipNeutralFg)

@Composable
private fun SavedThemesChrome(state: LazyListState = rememberLazyListState(), filler: Boolean = false) {
    TonalPage(screen = Screen.Themes, listState = state) {
        group {
            tile("save", onClick = {}) { SampleRow(title = "Save the current look", lead = { GlyphChip(Glyph.Save, NeutralTone) }) }
            tile("open", onClick = {}) { SampleRow(title = "Open a theme file", lead = { GlyphChip(Glyph.Folder, NeutralTone) }) }
            tile(Screen.ThemeStore, onClick = {}) {
                SampleRow(
                    title = Screen.ThemeStore.title,
                    summary = "12 themes",
                    lead = { GlyphChip(Glyph.Store, Tone.forScreen(Screen.ThemeStore)) },
                )
            }
            tile("undo", onClick = {}) { SampleRow(title = "Undo the last change", lead = { GlyphChip(Glyph.Undo, NeutralTone) }) }
        }
        heading("Saved")
        group {
            for (theme in SampleThemes) {
                tile(theme.name, onClick = {}) { SampleRow(title = theme.name, lead = { SwatchPair(theme.accent, theme.background) }) }
            }
        }
        if (filler) block("filler") { Spacer(Modifier.height(900.dp)) }
    }
}

@Composable
internal fun RootChrome(state: LazyListState = rememberLazyListState()) {
    val snap = LocalThemeSnapshot.current
    TonalPage(
        screen = Screen.CategoryList,
        showBack = false,
        title = PageTitle.Wordmark,
        menu = listOf(MenuAction("Restart WhatsApp") {}, MenuAction("Updates") {}),
        preview = {
            PreviewCard(TonalDims.PreviewRoot, Color(snap.value.background), designHeightOf(WaPreviewKind.HomeFull)) {
                WaPreview(WaPreviewKind.HomeFull, snap.value)
            }
        },
        previewHeight = TonalDims.PreviewRoot,
        listState = state,
    ) {
        block("search") { SearchPill {} }
        block("moved") { MovedCard {} }
        heading("Appearance", root = true)
        group {
            pageRow(Screen.GlobalColors, "Bordeaux")
            pageRow(Screen.Homescreen)
            pageRow(Screen.Chat)
            pageRow(Screen.Wallpaper, "On", on = true)
            pageRow(Screen.LiquidGlass, "On", on = true)
            pageRow(Screen.Extras)
        }
        heading("Themes", root = true)
        group {
            pageRow(Screen.Themes)
            pageRow(Screen.ThemeStore)
        }
    }
}

@Composable
private fun WallpaperChrome(dimmed: Boolean) {
    TonalPage(screen = Screen.Wallpaper, dimmed = dimmed) {
        mainSwitch(Setting.WALLPAPER_USE_WALLPAPER) { MainBarSample(Setting.WALLPAPER_USE_WALLPAPER.title, !dimmed) }
        group {
            tile(Setting.WALLPAPER_CHOOSE_AN_IMAGE, Setting.WALLPAPER_CHOOSE_AN_IMAGE, onClick = {}) {
                SampleRow(title = Setting.WALLPAPER_CHOOSE_AN_IMAGE.title, lead = { GlyphChip(Glyph.Wallpaper, Tone.forScreen(Screen.Wallpaper)) })
            }
            tile(Setting.WALLPAPER_DIM, Setting.WALLPAPER_DIM) { SampleRow(title = Setting.WALLPAPER_DIM.title, lead = {}) }
            tile(Setting.WALLPAPER_BLUR, Setting.WALLPAPER_BLUR) { SampleRow(title = Setting.WALLPAPER_BLUR.title, lead = {}) }
            tile(Screen.ChatWallpapers, onClick = {}) {
                SampleRow(title = Screen.ChatWallpapers.title, state = "None", lead = { GlyphChip(Glyph.ChatWalls, Tone.forScreen(Screen.ChatWallpapers)) })
            }
        }
        note("hint") { NoteSample("A note under the dimmed group.") }
    }
}

private fun GroupScope.pageRow(screen: Screen, state: String? = null, on: Boolean = false) {
    tile(screen, onClick = {}) {
        SampleRow(
            title = screen.title,
            summary = screen.summary,
            state = state,
            on = on,
            lead = { GlyphChip(requireNotNull(Glyph.byKey(screen.glyph)), Tone.forScreen(screen)) },
        )
    }
}

// ── Placeholders: the nearest thing to the real row types ──

@Composable
private fun SampleRow(title: String, lead: @Composable () -> Unit, summary: String = "", state: String? = null, on: Boolean = false) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = TonalDims.RowMin)
            .padding(horizontal = TonalDims.RowPadH, vertical = TonalDims.RowPadV),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TonalDims.RowGap),
    ) {
        lead()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TonalDims.RowTextGap)) {
            Text(title, style = TonalType.RowTitle)
            if (summary.isNotEmpty()) Text(summary, style = TonalType.RowSub, maxLines = 2)
        }
        if (state != null) {
            Text(state, style = if (on) TonalType.RowStateOn else TonalType.RowState, modifier = Modifier.padding(start = TonalDims.StatePadStart))
        }
    }
}

@Composable
private fun SwatchPair(accent: Color, background: Color) {
    val shape = RoundedCornerShape(TonalDims.LeadRadius)
    Box(Modifier.size(TonalDims.LeadSize).clip(shape).border(TonalDims.RingWidth, TonalColors.Line9, shape)) {
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxSize().background(accent))
            Box(Modifier.weight(1f).fillMaxSize().background(background))
        }
    }
}

@Composable
private fun MainBarSample(title: String, on: Boolean) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = TonalDims.MainMin)
            .clip(RoundedCornerShape(TonalDims.MainRadius))
            .background(if (on) TonalColors.CoralTonal else TonalColors.SwitchOff)
            .padding(start = TonalDims.MainPadStart, top = TonalDims.MainPadV, end = TonalDims.MainPadEnd, bottom = TonalDims.MainPadV),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TonalDims.MainGap),
    ) {
        Text(title, style = TonalType.MainTitle, modifier = Modifier.weight(1f))
        Switch(checked = on, onCheckedChange = null)
    }
}

@Composable
private fun NoteSample(text: String) {
    Row(Modifier.padding(horizontal = TonalDims.NoteSide), horizontalArrangement = Arrangement.spacedBy(TonalDims.NoteGap)) {
        GlyphIcon(Glyph.Info, TonalColors.Subtle, TonalDims.NoteGlyph, Modifier.padding(top = TonalDims.NoteGlyphTop))
        Text(text, style = TonalType.Note)
    }
}
