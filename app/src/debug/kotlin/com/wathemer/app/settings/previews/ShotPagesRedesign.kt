// Debug only: WhatsApp's redesign page, Customize Screens and its pages with Liquid Glass off, and the What moved card's lines, over the real root.
package com.wathemer.app.settings.previews

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import com.wathemer.app.settings.UiFlags
import com.wathemer.app.settings.nav.NavController
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.pages.RootPage
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.registry.Setting
import com.wathemer.app.settings.tonal.SearchHighlight
import com.wathemer.app.util.Redesign
import com.wathemer.app.util.ScreenOptions

private const val TALL = "spec:width=412dp,height=1400dp,dpi=320"
private const val FULL = "spec:width=412dp,height=2900dp,dpi=320"
private const val SHORT = "spec:width=360dp,height=640dp,dpi=320"

private fun glassOff(extra: Map<String, Any> = emptyMap()): Map<String, Any> = mapOf<String, Any>(Prefs.KEY_GLASS_ENABLED to false) + extra

/** The last choice of every option, which for most of them is one that needs Liquid Glass. */
private fun lastChoices(): Map<String, Any> = ScreenOptions.ALL.associate { it.key to it.choices.last().id }

/** Rows by their stored choice, in the order of [Redesign.ROWS]; null leaves a row at Default. */
private fun rows(vararg choices: Redesign.Choice?): Map<String, Any> =
    Redesign.ROWS.zip(choices.toList()).mapNotNull { (row, c) -> c?.let { row.key to it.id } }.toMap()

private val PlainSet = rows(
    Redesign.Choice.NEW, Redesign.Choice.NEW, Redesign.Choice.CLASSIC, Redesign.Choice.NEW, null, Redesign.Choice.CLASSIC,
)

@Composable
private fun Routed(screen: Screen, extra: Map<String, Any> = emptyMap()) = RootHost(remember { NavController(screen.chain) }, extra = extra)

// ── WhatsApp's redesign ──

// Glass on: every row at Default, New greyed on the five guarded rows, and the note about the glass.
@Preview(name = "00 redesign glass", widthDp = 412, heightDp = 1400, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Redesign_Glass() = Routed(Screen.ScreensRedesign)

// Glass on with New stored: the guarded rows keep it selected and greyed, and Buttons, which the guard leaves alone, stays live.
@Preview(name = "00 redesign glass kept", widthDp = 412, heightDp = 1400, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Redesign_GlassKept() = Routed(Screen.ScreensRedesign, rows(Redesign.Choice.NEW, Redesign.Choice.NEW, Redesign.Choice.CLASSIC, Redesign.Choice.NEW, null, Redesign.Choice.NEW))

// Glass off: nothing greys, and the Tab bar row carries its WaEnhancer note.
@Preview(name = "00 redesign plain", widthDp = 412, heightDp = 1400, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Redesign_Plain() = Routed(Screen.ScreensRedesign, glassOff())

@Preview(name = "00 redesign plain set", widthDp = 412, heightDp = 1400, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Redesign_PlainSet() = Routed(Screen.ScreensRedesign, glassOff(PlainSet))

@Preview(name = "00 redesign large font", widthDp = 412, heightDp = 2400, fontScale = 2f, device = "spec:width=412dp,height=2400dp,dpi=320", showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Redesign_LargeFont() = Routed(Screen.ScreensRedesign, glassOff(PlainSet))

@Preview(name = "00 redesign short", widthDp = 360, heightDp = 640, device = SHORT, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Redesign_Short() = Routed(Screen.ScreensRedesign, glassOff(PlainSet))

// A tapped search result for the Buttons row: the page scrolls to it and the row flashes.
@Preview(name = "00 redesign hit", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Redesign_Hit() {
    Routed(Screen.ScreensRedesign, glassOff(PlainSet))
    remember { SearchHighlight.target.value = Setting.REDESIGN_BUTTONS }
}

// ── Customize Screens ──

private val SomeChoices: Map<String, Any> = mapOf(
    Prefs.KEY_GLASS_TAB_ORDER to "calls,chats,updates,communities,you",
    ScreenOptions.CHAT_PHOTO_SHAPE.key to "squircle",
    ScreenOptions.STATUS_LAYOUT.key to "cards",
    ScreenOptions.CALLS_GROUPS.key to "today",
    ScreenOptions.LIST_STYLE.key to "tiles",
    ScreenOptions.HEADER_BUTTONS.key to "single",
    ScreenOptions.COMMUNITIES_STYLE.key to "per",
) + rows(Redesign.Choice.NEW, null, null, null, null, Redesign.Choice.CLASSIC)

// Glass on: the glass-only choices count, and no row greys.
@Preview(name = "00 screens glass", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Screens_Glass() = Routed(Screen.GlassScreens, SomeChoices)

// Glass off, the same choices: only what acts counts, the rows that need the glass say so, and the redesign row counts its rows.
@Preview(name = "00 screens plain", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Screens_Plain() = Routed(Screen.GlassScreens, glassOff(SomeChoices))

@Preview(name = "00 screens plain untouched", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Screens_PlainUntouched() = Routed(Screen.GlassScreens, glassOff())

@Preview(name = "00 screens plain last", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Screens_PlainLast() = Routed(Screen.GlassScreens, glassOff(lastChoices()))

@Preview(name = "00 screens plain large font", widthDp = 412, heightDp = 1500, fontScale = 2f, device = "spec:width=412dp,height=1500dp,dpi=320", showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Screens_PlainLargeFont() = Routed(Screen.GlassScreens, glassOff(SomeChoices))

// The root's new row after Chats, and its count.
@Preview(name = "00 root screens row", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Root_ScreensRow() = Routed(Screen.CategoryList, SomeChoices)

// ── The pages of the screens, glass off ──

@Preview(name = "00 plain ScreensChats", widthDp = 412, heightDp = 2900, device = FULL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Plain_ScreensChats() = Routed(Screen.ScreensChats, glassOff())

@Preview(name = "00 plain ScreensChatsLast", widthDp = 412, heightDp = 2900, device = FULL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Plain_ScreensChatsLast() = Routed(Screen.ScreensChats, glassOff(lastChoices()))

@Preview(name = "00 plain ScreensUpdatesLast", widthDp = 412, heightDp = 2900, device = FULL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Plain_ScreensUpdatesLast() = Routed(Screen.ScreensUpdates, glassOff(lastChoices()))

@Preview(name = "00 plain ScreensNewChat", widthDp = 412, heightDp = 2900, device = FULL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Plain_ScreensNewChat() = Routed(Screen.ScreensNewChat, glassOff(lastChoices()))

// Settings at New without glass replaces the older contact picker: the three options built on it grey, with their own note.
@Preview(name = "00 plain ScreensNewChat settings new", widthDp = 412, heightDp = 2900, device = FULL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Plain_ScreensNewChatSettingsNew() = Routed(Screen.ScreensNewChat, glassOff(lastChoices() + rows(null, Redesign.Choice.NEW)))

// The same page under glass: the guard keeps the older picker, so nothing greys.
@Preview(name = "00 glass ScreensNewChat settings new", widthDp = 412, heightDp = 2900, device = FULL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Glass_ScreensNewChatSettingsNew() = Routed(Screen.ScreensNewChat, lastChoices() + rows(null, Redesign.Choice.NEW))

@Preview(name = "00 plain ScreensCalls", widthDp = 412, heightDp = 2900, device = FULL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Plain_ScreensCalls() = Routed(Screen.ScreensCalls, glassOff(lastChoices()))

@Preview(name = "00 plain ScreensCommunities", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Plain_ScreensCommunities() = Routed(Screen.ScreensCommunities, glassOff(lastChoices()))

@Preview(name = "00 plain ScreensSettingsInfo", widthDp = 412, heightDp = 2900, device = FULL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Plain_ScreensSettingsInfo() = Routed(Screen.ScreensSettingsInfo, glassOff(lastChoices()))

@Preview(name = "00 plain ScreensChatScreen", widthDp = 412, heightDp = 2900, device = FULL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Plain_ScreensChatScreen() = Routed(Screen.ScreensChatScreen, glassOff(lastChoices()))

// ── What moved ──

// A card dismissed long ago comes back with the Customize Screens line alone.
@Preview(name = "00 root moved screens only", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Root_MovedScreensOnly() = PreviewHost {
    remember {
        UiFlags.movedDismissed.value = true
        UiFlags.screensMovedDismissed.value = false
    }
    RootPage()
}

// Both flags set: nothing to show, so the card leaves no gap.
@Preview(name = "00 root moved none", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Root_MovedNone() = PreviewHost {
    remember {
        UiFlags.movedDismissed.value = true
        UiFlags.screensMovedDismissed.value = true
    }
    RootPage()
}
