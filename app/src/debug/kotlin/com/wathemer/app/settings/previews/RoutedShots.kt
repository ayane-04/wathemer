// Debug only: every screen but the Theme store opened through the real root, one picture each, held against the page's own shot.
package com.wathemer.app.settings.previews

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import com.wathemer.app.settings.nav.NavController
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.registry.Setting
import com.wathemer.app.settings.tonal.SearchHighlight
import com.wathemer.app.util.ScreenOptions

@Preview(name = "00 routed CategoryList", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_CategoryList() = RootHost(Screen.CategoryList)

@Preview(name = "00 routed GlobalColors", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_GlobalColors() = RootHost(Screen.GlobalColors)

@Preview(name = "00 routed GlobalColorsUnread", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_GlobalColorsUnread() = RootHost(Screen.GlobalColorsUnread)

@Preview(name = "00 routed GlobalColorsToolbar", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_GlobalColorsToolbar() = RootHost(Screen.GlobalColorsToolbar)

@Preview(name = "00 routed StatusBar", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_StatusBar() = RootHost(Screen.StatusBar)

@Preview(name = "00 routed Homescreen", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_Homescreen() = RootHost(Screen.Homescreen)

@Preview(name = "00 routed HomeChatList", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_HomeChatList() = RootHost(Screen.HomeChatList)

@Preview(name = "00 routed HomeSearchBar", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_HomeSearchBar() = RootHost(Screen.HomeSearchBar)

@Preview(name = "00 routed HomeBottomNav", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_HomeBottomNav() = RootHost(Screen.HomeBottomNav)

@Preview(name = "00 routed HomeHeader", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_HomeHeader() = RootHost(Screen.HomeHeader)

@Preview(name = "00 routed HomeFab", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_HomeFab() = RootHost(Screen.HomeFab)

@Preview(name = "00 routed HomeMiniFab", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_HomeMiniFab() = RootHost(Screen.HomeMiniFab)

@Preview(name = "00 routed Chat", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_Chat() = RootHost(Screen.Chat)

@Preview(name = "00 routed ChatBubbles", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_ChatBubbles() = RootHost(Screen.ChatBubbles)

@Preview(name = "00 routed ChatIncoming", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_ChatIncoming() = RootHost(Screen.ChatIncoming)

@Preview(name = "00 routed ChatOutgoing", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_ChatOutgoing() = RootHost(Screen.ChatOutgoing)

@Preview(name = "00 routed ChatBubbleShapes", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_ChatBubbleShapes() = RootHost(Screen.ChatBubbleShapes)

@Preview(name = "00 routed ChatTicks", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_ChatTicks() = RootHost(Screen.ChatTicks)

@Preview(name = "00 routed ChatTickStyles", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_ChatTickStyles() = RootHost(Screen.ChatTickStyles)

@Preview(name = "00 routed ChatCompose", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_ChatCompose() = RootHost(Screen.ChatCompose)

@Preview(name = "00 routed ChatHeader", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_ChatHeader() = RootHost(Screen.ChatHeader)

@Preview(name = "00 routed ChatQuote", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_ChatQuote() = RootHost(Screen.ChatQuote)

@Preview(name = "00 routed ChatMisc", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_ChatMisc() = RootHost(Screen.ChatMisc)

@Preview(name = "00 routed ChatTray", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_ChatTray() = RootHost(Screen.ChatTray)

@Preview(name = "00 routed Wallpaper", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_Wallpaper() = RootHost(Screen.Wallpaper)

@Preview(name = "00 routed ChatWallpapers", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_ChatWallpapers() = RootHost(Screen.ChatWallpapers)

@Preview(name = "00 routed LiquidGlass", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_LiquidGlass() = RootHost(Screen.LiquidGlass)

@Preview(name = "00 routed GlassSurface", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_GlassSurface() = RootHost(Screen.GlassSurface)

@Preview(name = "00 routed GlassEdges", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_GlassEdges() = RootHost(Screen.GlassEdges)

@Preview(name = "00 routed GlassEffects", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_GlassEffects() = RootHost(Screen.GlassEffects)

@Preview(name = "00 routed GlassAdvanced", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_GlassAdvanced() = RootHost(Screen.GlassAdvanced)

@Preview(name = "00 routed GlassTabOrder", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_GlassTabOrder() = RootHost(Screen.GlassTabOrder)

@Preview(name = "00 routed GlassScreens", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_GlassScreens() = RootHost(Screen.GlassScreens)

@Preview(name = "00 routed ScreensRedesign", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_ScreensRedesign() = RootHost(Screen.ScreensRedesign)

@Preview(name = "00 routed ScreensChats", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_ScreensChats() = RootHost(Screen.ScreensChats)

@Preview(name = "00 routed ScreensUpdates", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_ScreensUpdates() = RootHost(Screen.ScreensUpdates)

@Preview(name = "00 routed ScreensNewChat", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_ScreensNewChat() = RootHost(Screen.ScreensNewChat)

@Preview(name = "00 routed ScreensCalls", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_ScreensCalls() = RootHost(Screen.ScreensCalls)

@Preview(name = "00 routed ScreensCommunities", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_ScreensCommunities() = RootHost(Screen.ScreensCommunities)

@Preview(name = "00 routed ScreensSettingsInfo", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_ScreensSettingsInfo() = RootHost(Screen.ScreensSettingsInfo)

@Preview(name = "00 routed ScreensChatScreen", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_ScreensChatScreen() = RootHost(Screen.ScreensChatScreen)

@Preview(name = "00 routed Extras", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_Extras() = RootHost(Screen.Extras)

@Preview(name = "00 routed ExtrasFonts", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_ExtrasFonts() = RootHost(Screen.ExtrasFonts)

@Preview(name = "00 routed FontPicker", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_FontPicker() = RootHost(Screen.FontPicker)

@Preview(name = "00 routed ExtrasIcons", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_ExtrasIcons() = RootHost(Screen.ExtrasIcons)

@Preview(name = "00 routed ExtrasEffects", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_ExtrasEffects() = RootHost(Screen.ExtrasEffects)

@Preview(name = "00 routed ExtrasWae", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_ExtrasWae() = RootHost(Screen.ExtrasWae)

@Preview(name = "00 routed Themes", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_Themes() = RootHost(Screen.Themes)

@Preview(name = "00 routed Updates", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_Updates() = RootHost(Screen.Updates)

// ── Customize Screens, full length ──

// The pages are taller than a phone; the Last previews pick the final choice of every option.
private const val TALL_DEVICE = "spec:width=412dp,height=2900dp,dpi=320"
private const val NARROW_DEVICE = "spec:width=360dp,height=3000dp,dpi=320"

private fun lastChoices(): Map<String, Any> = ScreenOptions.ALL.associate { it.key to it.choices.last().id }

@Composable
private fun ScreensHost(screen: Screen, extra: Map<String, Any> = emptyMap()) = RootHost(remember { NavController(screen.chain) }, extra = extra)

@Preview(name = "00 changed GlassScreens", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Changed_GlassScreens() = ScreensHost(Screen.GlassScreens, lastChoices())

@Preview(name = "00 changed Root", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Changed_Root() = ScreensHost(Screen.CategoryList, lastChoices())

@Preview(name = "00 tall ScreensChats", widthDp = 412, heightDp = 2900, device = TALL_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Tall_ScreensChats() = ScreensHost(Screen.ScreensChats)

@Preview(name = "00 tall ScreensChatsLast", widthDp = 412, heightDp = 2900, device = TALL_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Tall_ScreensChatsLast() = ScreensHost(Screen.ScreensChats, lastChoices())

@Preview(name = "00 tall ScreensUpdates", widthDp = 412, heightDp = 2900, device = TALL_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Tall_ScreensUpdates() = ScreensHost(Screen.ScreensUpdates)

@Preview(name = "00 tall ScreensUpdatesLast", widthDp = 412, heightDp = 2900, device = TALL_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Tall_ScreensUpdatesLast() = ScreensHost(Screen.ScreensUpdates, lastChoices())

@Preview(name = "00 tall ScreensNewChat", widthDp = 412, heightDp = 2900, device = TALL_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Tall_ScreensNewChat() = ScreensHost(Screen.ScreensNewChat)

@Preview(name = "00 tall ScreensNewChatLast", widthDp = 412, heightDp = 2900, device = TALL_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Tall_ScreensNewChatLast() = ScreensHost(Screen.ScreensNewChat, lastChoices())

@Preview(name = "00 tall ScreensCalls", widthDp = 412, heightDp = 2900, device = TALL_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Tall_ScreensCalls() = ScreensHost(Screen.ScreensCalls)

@Preview(name = "00 tall ScreensCallsLast", widthDp = 412, heightDp = 2900, device = TALL_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Tall_ScreensCallsLast() = ScreensHost(Screen.ScreensCalls, lastChoices())

// Cards behind lists off: Tiles and In the card grey out under their own note; Circles row keeps Strip placement live.
@Preview(name = "00 tall ScreensChatsCardsOff", widthDp = 412, heightDp = 2900, device = TALL_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Tall_ScreensChatsCardsOff() =
    ScreensHost(Screen.ScreensChats, mapOf(Prefs.KEY_GLASS_TAB_CARDS to false, ScreenOptions.CHATS_STATUS.key to "circles"))

@Preview(name = "00 tall ScreensCallsCardsOff", widthDp = 412, heightDp = 2900, device = TALL_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Tall_ScreensCallsCardsOff() = ScreensHost(Screen.ScreensCalls, mapOf(Prefs.KEY_GLASS_TAB_CARDS to false))

@Preview(name = "00 tall ScreensCommunitiesLast", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Tall_ScreensCommunitiesLast() = ScreensHost(Screen.ScreensCommunities, lastChoices())

@Preview(name = "00 tall ScreensSettingsInfo", widthDp = 412, heightDp = 2900, device = TALL_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Tall_ScreensSettingsInfo() = ScreensHost(Screen.ScreensSettingsInfo)

@Preview(name = "00 tall ScreensSettingsInfoLast", widthDp = 412, heightDp = 2900, device = TALL_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Tall_ScreensSettingsInfoLast() = ScreensHost(Screen.ScreensSettingsInfo, lastChoices())

@Preview(name = "00 tall ScreensChatScreen", widthDp = 412, heightDp = 2900, device = TALL_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Tall_ScreensChatScreen() = ScreensHost(Screen.ScreensChatScreen)

@Preview(name = "00 tall ScreensChatScreenLast", widthDp = 412, heightDp = 2900, device = TALL_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Tall_ScreensChatScreenLast() = ScreensHost(Screen.ScreensChatScreen, lastChoices())

// A tapped search result for Unread indicator: the page takes the hit after the root has cleared it.
@Preview(name = "00 hit ScreensChats", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Hit_ScreensChats() {
    ScreensHost(Screen.ScreensChats)
    remember { SearchHighlight.target.value = Setting.SCREENS_UNREAD }
}

@Preview(name = "00 narrow ScreensUpdates", widthDp = 360, heightDp = 3000, device = NARROW_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Narrow_ScreensUpdates() = ScreensHost(Screen.ScreensUpdates)

@Preview(name = "00 narrow ScreensChatScreen", widthDp = 360, heightDp = 3000, device = NARROW_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Narrow_ScreensChatScreen() = ScreensHost(Screen.ScreensChatScreen)

@Preview(name = "00 narrow ScreensChats", widthDp = 360, heightDp = 3000, device = NARROW_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Narrow_ScreensChats() = ScreensHost(Screen.ScreensChats)
