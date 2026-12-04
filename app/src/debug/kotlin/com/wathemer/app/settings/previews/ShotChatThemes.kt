// Debug only: the Chat themes page and its dialogs over sample data, and the page through the real root and the real hand-off.
package com.wathemer.app.settings.previews

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.pages.ChatRequest
import com.wathemer.app.settings.pages.ChatThemeChooser
import com.wathemer.app.settings.pages.ChatThemeEditor
import com.wathemer.app.settings.pages.ChatThemesContent
import com.wathemer.app.settings.pages.pendingChatThemeRequest
import com.wathemer.app.settings.prefs.BubbleStyles
import com.wathemer.app.settings.prefs.ChatThemeLibrary
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.prefs.ThemeBubbles
import com.wathemer.app.settings.prefs.ThemeLibrary
import com.wathemer.app.settings.prefs.ThemeTicks
import com.wathemer.app.settings.tonal.LocalPageHost

private val ChatThemesStack = listOf(Screen.CategoryList, Screen.Wallpaper, Screen.ChatThemes)

private val SampleChat = ChatRequest("120363025000000001@g.us", "Family")

// One of everything a row can say: all four parts, one part, and a theme whose colours the chat does not take.
private val SampleEntries = listOf(
    ChatThemeLibrary.Entry(
        jid = "120363025000000001@g.us",
        name = "Family",
        theme = "Blood City",
        stamp = 3,
        colors = mapOf(
            Prefs.KEY_PRIMARY to 0xFFB0303A.toInt(),
            Prefs.BUBBLE_RIGHT_BG to 0xFF701018.toInt(),
            Prefs.BUBBLE_RIGHT_TEXT to 0xFFF4E6E6.toInt(),
            Prefs.COMPOSE_SEND_BG to 0xFF901020.toInt(),
        ),
        bubbles = ThemeBubbles(BubbleStyles.ALL[0].asset, BubbleStyles.ALL[0].asset),
        ticks = ThemeTicks("tick_12"),
        wallpaper = 5,
    ),
    ChatThemeLibrary.Entry("919800000000@s.whatsapp.net", "Work", "Lavender", 2, mapOf(Prefs.KEY_PRIMARY to 0xFFA993CC.toInt()), null, null, 0),
    ChatThemeLibrary.Entry("919811111111@s.whatsapp.net", "Priya", "Stock look", 1, emptyMap(), null, null, 0),
)

@Composable
private fun ChatThemesSample(
    entries: List<ChatThemeLibrary.Entry> = SampleEntries,
    enabled: Boolean = true,
    solidBubbles: Boolean = true,
    wallpaperOn: Boolean = true,
    shapedGlass: Boolean = false,
    saving: Boolean = false,
) {
    ChatThemesContent(enabled, onToggle = {}, entries = entries, solidBubbles = solidBubbles, wallpaperOn = wallpaperOn, shapedGlass = shapedGlass, saving = saving, onOpen = {})
}

@Preview(name = "00 chat themes", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ChatThemes() = PreviewHost(ChatThemesStack) { ChatThemesSample() }

// The switch off: everything under the bar dims.
@Preview(name = "00 chat themes off", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ChatThemesOff() = PreviewHost(ChatThemesStack) { ChatThemesSample(enabled = false) }

@Preview(name = "00 chat themes none", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ChatThemesNone() = PreviewHost(ChatThemesStack) { ChatThemesSample(entries = emptyList()) }

// Glass bubbles and no wallpaper: the rows drop Bubbles' fills and shapes and the Wallpaper word.
@Preview(name = "00 chat themes glass", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ChatThemesGlass() = PreviewHost(ChatThemesStack) { ChatThemesSample(solidBubbles = false, wallpaperOn = false) }

// A theme with a mask shape, ticks and an accent only: on glass the row says Bubbles where glass shapes masks, and leaves it out where it does not.
private val MoltenEntry = ChatThemeLibrary.Entry(
    "919822222222@s.whatsapp.net", "Asha", "Molten", 4,
    mapOf(Prefs.KEY_PRIMARY to 0xFFF2A65A.toInt()), ThemeBubbles("rcburbuja5", "rcburbuja5"), ThemeTicks("tick_15"), 0,
)

@Preview(name = "00 chat themes glass mask", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ChatThemesGlassMask() = PreviewHost(ChatThemesStack) { ChatThemesSample(listOf(MoltenEntry), solidBubbles = false) }

@Preview(name = "00 chat themes glass shaped", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ChatThemesGlassShaped() = PreviewHost(ChatThemesStack) { ChatThemesSample(listOf(MoltenEntry), solidBubbles = false, shapedGlass = true) }

@Preview(name = "00 chat themes saving", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ChatThemesSaving() = PreviewHost(ChatThemesStack) { ChatThemesSample(saving = true) }

// ── The dialogs, as real windows over the page ──

@Composable
private fun ChooserWindow(themes: List<ThemeLibrary.Slot>?, solidBubbles: Boolean = true) {
    ChatThemeChooser(SampleChat, themes, solidBubbles, wallpaperOn = true, onPick = {}, onOpenSaved = {}, onDismiss = {})
}

@Preview(name = "00 chat theme chooser", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ChatThemeChooser() = PreviewHost(ChatThemesStack) { ChatThemesSample(); ChooserWindow(SampleSlots) }

// Glass bubbles: the rows leave out what the chat will not show.
@Preview(name = "00 chat theme chooser glass", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ChatThemeChooserGlass() = PreviewHost(ChatThemesStack) { ChatThemesSample(); ChooserWindow(SampleSlots, solidBubbles = false) }

// Nothing saved yet: the one way on.
@Preview(name = "00 chat theme chooser empty", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ChatThemeChooserEmpty() = PreviewHost(ChatThemesStack) { ChatThemesSample(); ChooserWindow(emptyList()) }

// The saved themes still being read: the title and Cancel, with no empty state flashing.
@Preview(name = "00 chat theme chooser loading", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ChatThemeChooserLoading() = PreviewHost(ChatThemesStack) { ChatThemesSample(); ChooserWindow(null) }

@Preview(name = "00 chat theme editor", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ChatThemeEditor() = PreviewHost(ChatThemesStack) {
    ChatThemesSample()
    ChatThemeEditor(SampleEntries[0], LocalPageHost.current.snapshot.value, solidBubbles = true, wallpaperOn = true, onChoose = {}, onRemove = {}, onDismiss = {})
}

// ── Through the real root ──

@Preview(name = "00 routed ChatThemes", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_ChatThemes() {
    remember { pendingChatThemeRequest.value = null }
    RootHost(Screen.ChatThemes)
}

// The chat menu's hand-off: the route takes the request and opens the chooser at once, over an empty library.
@Preview(name = "00 routed ChatThemes chooser", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_ChatThemesChooser() {
    remember { pendingChatThemeRequest.value = SampleChat }
    RootHost(Screen.ChatThemes)
}
