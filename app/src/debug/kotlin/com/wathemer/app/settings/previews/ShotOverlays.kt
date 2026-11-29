// Debug only: the overlays held against the mockup shots, drawn from their content composables over the page they cover.
package com.wathemer.app.settings.previews

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.wathemer.app.settings.components.ConfirmDialogContent
import com.wathemer.app.settings.components.NoticeDialogContent
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.pages.LiquidGlassPage
import com.wathemer.app.settings.pages.SearchOverlay
import com.wathemer.app.settings.picker.ColorPickerContent
import com.wathemer.app.settings.picker.HexEntryContent
import com.wathemer.app.settings.picker.rememberPickerState
import com.wathemer.app.settings.preview.LocalThemeSnapshot
import com.wathemer.app.settings.preview.TickStylePreview
import com.wathemer.app.settings.registry.Setting
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.MenuAction
import com.wathemer.app.settings.tonal.NoteRow
import com.wathemer.app.settings.tonal.PreviewCard
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDialogSurface
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalMenuContent
import com.wathemer.app.settings.tonal.TonalPage
import com.wathemer.app.settings.tonal.TonalSnackbarHost
import com.wathemer.app.settings.tonal.pickerRow
import com.wathemer.app.settings.tonal.rememberMessageHost
import com.wathemer.app.util.HexColor

@Preview(name = "38 colour picker", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot38_ColourPicker() = PreviewHost(listOf(Screen.CategoryList, Screen.Chat, Screen.ChatTicks)) {
    Box(Modifier.fillMaxSize()) {
        TicksBackdrop()
        Scrim()
        SheetSurface { SheetSample(Setting.TICKS_READ_TICK.title, 0xFF53BDEB.toInt()) }
    }
}

@Preview(name = "39 hex", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot39_Hex() = PreviewHost {
    Box(Modifier.fillMaxSize()) {
        RootChrome()
        Scrim()
        SheetSurface { SheetSample(Setting.COLOURS_ACCENT.title, 0xFFC8A878.toInt()) }
        Scrim()
        CentreDialog { HexSample("80C8A878") }
    }
}

@Preview(name = "43 search", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot43_Search() = PreviewHost { SearchOverlay(onClose = {}, initialQuery = "blur", autoFocus = false) }

@Preview(name = "44 menu", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot44_Menu() = PreviewHost {
    Box(Modifier.fillMaxSize()) {
        RootChrome()
        Scrim()
        MenuAt(listOf("Restart WhatsApp", "Updates", "Reset to stock WhatsApp"))
    }
}

@Preview(name = "45 menu glass", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot45_MenuGlass() = PreviewHost(listOf(Screen.CategoryList, Screen.LiquidGlass)) {
    Box(Modifier.fillMaxSize()) {
        LiquidGlassPage()
        Scrim()
        MenuAt(listOf("Restore recommended values"))
    }
}

@Preview(name = "46 toast", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot46_Toast() = PreviewHost {
    val messages = rememberMessageHost()
    LaunchedEffect(Unit) { messages.show("Bordeaux applied.", long = true) }
    Box(Modifier.fillMaxSize()) {
        RootChrome()
        TonalSnackbarHost(messages, Modifier.align(Alignment.BottomCenter))
    }
}

// ── Search states no shot shows ──

@Preview(name = "00 search empty", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_SearchEmpty() = PreviewHost { SearchOverlay(onClose = {}, autoFocus = false) }

@Preview(name = "00 search no results", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_SearchNoResults() = PreviewHost { SearchOverlay(onClose = {}, initialQuery = "zzz", autoFocus = false) }

// Settings found by title, by alias and by the page they sit on, with the tick glyphs in two titles.
@Preview(name = "00 search tick", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_SearchTick() = PreviewHost { SearchOverlay(onClose = {}, initialQuery = "tick", autoFocus = false) }

@Preview(name = "00 search large font", widthDp = 412, heightDp = 915, fontScale = 2f, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_SearchLargeFont() = PreviewHost { SearchOverlay(onClose = {}, initialQuery = "blur", autoFocus = false) }

// ── States no shot shows ──

@Preview(name = "00 colour picker no recents", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ColourPickerNoRecents() = PreviewHost(listOf(Screen.CategoryList, Screen.Chat, Screen.ChatTicks)) {
    Box(Modifier.fillMaxSize()) {
        TicksBackdrop()
        Scrim()
        SheetSurface { SheetSample(Setting.TICKS_DELIVERED_TICK.title, 0x80C95548.toInt(), recents = emptyList()) }
    }
}

// A short screen: the sheet's cap applies, the body scrolls and Cancel and Apply stay in view below it.
@Preview(name = "00 colour picker short", widthDp = 412, heightDp = 560, device = "spec:width=412dp,height=560dp,dpi=320", showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ColourPickerShort() = PreviewHost {
    Box(Modifier.fillMaxSize()) {
        Scrim()
        SheetSurface {
            SheetSample(Setting.COLOURS_ACCENT.title, 0xFFC8A878.toInt(), modifier = Modifier.heightIn(max = 560.dp * TonalDims.SheetMaxFraction))
        }
    }
}

// A large font on a short screen: the text grows with the font, the body scrolls and the buttons stay.
@Preview(name = "00 colour picker large font", widthDp = 412, heightDp = 700, fontScale = 1.8f, device = "spec:width=412dp,height=700dp,dpi=320", showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ColourPickerLargeFont() = PreviewHost {
    Box(Modifier.fillMaxSize()) {
        Scrim()
        SheetSurface {
            SheetSample(Setting.COLOURS_ACCENT.title, 0xFFC8A878.toInt(), modifier = Modifier.heightIn(max = 700.dp * TonalDims.SheetMaxFraction))
        }
    }
}

@Preview(name = "00 hex large font", widthDp = 412, heightDp = 915, fontScale = 2f, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_HexLargeFont() = PreviewHost {
    Box(Modifier.fillMaxSize()) {
        RootChrome()
        Scrim()
        CentreDialog { HexSample("80C8A878") }
    }
}

@Preview(name = "00 hex invalid", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_HexInvalid() = PreviewHost {
    Box(Modifier.fillMaxSize()) {
        RootChrome()
        Scrim()
        CentreDialog { HexSample("80C8", valid = false, refused = true) }
    }
}

@Preview(name = "00 dialog confirm", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_DialogConfirm() = PreviewHost {
    Box(Modifier.fillMaxSize()) {
        RootChrome()
        Scrim()
        CentreDialog {
            ConfirmDialogContent(
                title = "Apply Bordeaux evening?",
                body = "Replaces your colours, bubble shapes, icons and font. Glass settings too. Wallpaper too. You can undo it.",
                confirmLabel = "Apply",
                onConfirm = {},
                onDismiss = {},
            )
        }
    }
}

@Preview(name = "00 dialog confirm no body", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_DialogConfirmNoBody() = PreviewHost {
    Box(Modifier.fillMaxSize()) {
        RootChrome()
        Scrim()
        CentreDialog { ConfirmDialogContent("Delete Lavender?", "", "Delete", {}, {}) }
    }
}

@Preview(name = "00 dialog notes", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_DialogNotes() = PreviewHost {
    Box(Modifier.fillMaxSize()) {
        RootChrome()
        Scrim()
        CentreDialog {
            NoticeDialogContent(
                listOf(
                    "Skipped 2 colour setting(s) this version doesn't have.",
                    "Liquid Glass turned off: no wallpaper.",
                    "The theme's tick style isn't in this version; using stock.",
                ),
                onDismiss = {},
            )
        }
    }
}

// ── Helpers ──

@Composable
private fun Scrim() {
    Box(Modifier.fillMaxSize().background(TonalColors.Scrim))
}

/** What the bottom sheet window draws around the content. */
@Composable
private fun BoxScope.SheetSurface(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = TonalDims.SheetRadius, topEnd = TonalDims.SheetRadius))
            .background(TonalColors.Raised),
        content = content,
    )
}

@Composable
private fun CentreDialog(content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { TonalDialogSurface(content = content) }
}

/** Where the bar's overflow button puts the menu: under the button, at the mockup's distance from the edge. */
@Composable
private fun BoxScope.MenuAt(labels: List<String>) {
    Box(Modifier.align(Alignment.TopEnd).padding(top = TonalDims.BarHeight - (TonalDims.BarHeight - TonalDims.BarButton) / 2, end = TonalDims.MenuEdge)) {
        TonalMenuContent(labels.map { MenuAction(it) {} }) {}
    }
}

@Composable
private fun SheetSample(title: String, argb: Int, recents: List<Int>? = null, modifier: Modifier = Modifier) {
    val state = rememberPickerState(argb)
    ColorPickerContent(title, state, recents ?: LocalPageHost.current.prefs.recents, {}, {}, {}, modifier)
}

// A focus request, or the text field being the first focusable of the picture, raises the renderer's keyboard over the dialog.
@Composable
private fun ColumnScope.HexSample(text: String, valid: Boolean = true, refused: Boolean = false) {
    val focus = remember { FocusRequester() }
    HexEntryContent(text, {}, valid, if (valid) HexColor.fromHex(text) else 0, refused, focus, {}, {}, looksFocused = true)
}

/** The Ticks page as the mockup draws it under the sheet: the real card over the stand-in rows. */
@Composable
private fun TicksBackdrop() {
    val snap = LocalThemeSnapshot.current
    TonalPage(Screen.ChatTicks, preview = {
        PreviewCard(TonalDims.PreviewPage, TonalColors.PreviewBg, TonalDims.PreviewPage) { TickStylePreview(style = snap.value.tickStyle) }
    }) {
        group {
            pickerRow(Setting.TICKS_TICK_STYLE, { "Style 12" }) {}
            colourSample(Setting.TICKS_READ_TICK, 0xFF53BDEB.toInt(), false)
            colourSample(Setting.TICKS_DELIVERED_TICK, 0xFFF0E5D6.toInt(), true)
        }
        note("tickNote") { NoteRow("Tick colours only apply to stock ticks.") }
    }
}
