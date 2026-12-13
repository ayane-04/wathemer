// Debug only: the landing, colours and Home pages held against shots 01 to 12, and the states those shots do not show.
package com.wathemer.app.settings.previews

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wathemer.app.settings.UiFlags
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.pages.ColoursPage
import com.wathemer.app.settings.pages.CoreColours
import com.wathemer.app.settings.pages.HomeBottomNavPage
import com.wathemer.app.settings.pages.HomeChatListPage
import com.wathemer.app.settings.pages.HomeFabPage
import com.wathemer.app.settings.pages.HomeHeaderPage
import com.wathemer.app.settings.pages.HomeMiniFabPage
import com.wathemer.app.settings.pages.HomeSearchBarPage
import com.wathemer.app.settings.pages.HomescreenPage
import com.wathemer.app.settings.pages.PRESETS
import com.wathemer.app.settings.pages.RootContent
import com.wathemer.app.settings.pages.RootPage
import com.wathemer.app.settings.pages.SelectionModePage
import com.wathemer.app.settings.pages.StatusBarPage
import com.wathemer.app.settings.pages.UnreadBadgesPage
import com.wathemer.app.settings.pages.applyPreset
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.preview.HomeFocus
import com.wathemer.app.settings.preview.WaPreview
import com.wathemer.app.settings.preview.WaPreviewKind
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.PreviewCard
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.designHeightOf
import com.wathemer.app.settings.tonal.reseed

private const val TALL = "spec:width=412dp,height=1400dp,dpi=320"

@Preview(name = "01 root", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot01_Root() = PreviewHost {
    CardDismissed(false)
    RootPage()
}

@Preview(name = "01b root collapsed", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot01b_RootCollapsed() = PreviewHost {
    CardDismissed(false)
    // Scrolled as the mockup's collapsed shot is: the title item and part of the card are gone.
    val offset = with(LocalDensity.current) { 98.dp.roundToPx() }
    RootPage(rememberLazyListState(initialFirstVisibleItemIndex = 1, initialFirstVisibleItemScrollOffset = offset))
}

// ── States no shot shows ──

@Preview(name = "00 root dismissed", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_RootDismissed() = PreviewHost {
    CardDismissed(true)
    RootPage()
}

// The whole page: the card, a saved theme count, a store hint and the row a newer release adds.
@Preview(name = "00 root full", widthDp = 412, heightDp = 1400, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_RootFull() = PreviewHost {
    CardDismissed(false)
    val host = LocalPageHost.current
    remember { host.prefs.updateVersion = "2.1.0" }
    RootContent(rememberLazyListState(), { 3 }, { "12" })
}

// A fresh install: no colours, no wallpaper, glass off and no card.
@Preview(name = "00 root fresh", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_RootFresh() = PreviewHost {
    CardDismissed(true)
    val host = LocalPageHost.current
    remember {
        host.prefs.resetToStock()
        host.prefs.glassEnabled = false
        host.prefs.wallpaperEnabled = false
        host.prefs.wallpaperPath = null
        host.snapshot.reseed(host.prefs)
    }
    RootPage()
}

// Colours that match no preset, and a wallpaper with glass left off.
@Preview(name = "00 root custom", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_RootCustom() = PreviewHost {
    CardDismissed(true)
    val host = LocalPageHost.current
    remember {
        host.prefs.primary = 0xFF3366AA.toInt()
        host.prefs.glassEnabled = false
        host.snapshot.reseed(host.prefs)
    }
    RootPage()
}

// An image is set and the wallpaper switch is off, which turns glass off with it.
@Preview(name = "00 root wallpaper off", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_RootWallpaperOff() = PreviewHost {
    CardDismissed(true)
    val host = LocalPageHost.current
    remember {
        host.prefs.wallpaperEnabled = false
        host.prefs.glassEnabled = false
        host.snapshot.reseed(host.prefs)
    }
    RootPage()
}

// The largest system font: the pill and the card grow with the text, the bar and the tiles keep their own sizes.
@Preview(name = "00 root large font", widthDp = 412, heightDp = 915, fontScale = 2f, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_RootLargeFont() = PreviewHost {
    CardDismissed(false)
    RootPage()
}

// The card's flag is process-wide, so every root preview sets it before the page composes.
@Composable
private fun CardDismissed(dismissed: Boolean) {
    remember(dismissed) {
        UiFlags.movedDismissed.value = dismissed
        UiFlags.screensMovedDismissed.value = dismissed
    }
}

// ── Colours, Unread badges, Selection mode, Status bar ──

private val ColoursStack = listOf(Screen.CategoryList, Screen.GlobalColors)

@Preview(name = "02 colours", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot02_Colours() = PreviewHost(ColoursStack) { ColoursPage() }

@Preview(name = "03 unread", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot03_Unread() = PreviewHost(ColoursStack + Screen.GlobalColorsUnread) { UnreadBadgesPage() }

@Preview(name = "04 selection", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot04_Selection() = PreviewHost(ColoursStack + Screen.GlobalColorsToolbar) { SelectionModePage() }

@Preview(name = "05 status bar", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot05_StatusBar() = PreviewHost(ColoursStack + Screen.StatusBar) { StatusBarPage() }

// ── States no shot shows ──

// The whole Colours page, so the Status bar row and its summary show.
@Preview(name = "00 colours full", widthDp = 412, heightDp = 1400, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ColoursFull() = PreviewHost(ColoursStack) { ColoursPage() }

// Colours removed with resetToStock: no preset in force and the stock globals on the rows.
@Preview(name = "00 colours stock", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ColoursStock() = PreviewHost(ColoursStack) {
    val host = LocalPageHost.current
    remember {
        host.prefs.resetToStock()
        host.snapshot.reseed(host.prefs)
    }
    ColoursPage()
}

// Coral applied through the page's own function, so the preset, the overrides it clears and the writes it makes are the real ones.
@Preview(name = "00 colours coral", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ColoursCoral() = PreviewHost(ColoursStack) {
    val host = LocalPageHost.current
    remember { applyPreset(PRESETS[0], host, CoreColours(host.prefs)) }
    ColoursPage()
}

// A primary that matches no preset: no tile is selected.
@Preview(name = "00 colours custom", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ColoursCustom() = PreviewHost(ColoursStack) {
    val host = LocalPageHost.current
    remember {
        host.prefs.primary = 0xFF3366AA.toInt()
        host.snapshot.reseed(host.prefs)
    }
    ColoursPage()
}

// The wallpaper off: the Status bar row has no summary, so it is a single line.
@Preview(name = "00 colours wallpaper off", widthDp = 412, heightDp = 1400, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ColoursWallpaperOff() = PreviewHost(ColoursStack) {
    val host = LocalPageHost.current
    remember {
        host.prefs.wallpaperEnabled = false
        host.snapshot.reseed(host.prefs)
    }
    ColoursPage()
}

@Preview(name = "00 colours large font", widthDp = 412, heightDp = 1400, fontScale = 2f, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ColoursLargeFont() = PreviewHost(ColoursStack) { ColoursPage() }

// One colour of its own, one translucent (checkerboard and ring), as a picked colour with alpha looks.
@Preview(name = "00 unread set", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_UnreadSet() = PreviewHost(ColoursStack + Screen.GlobalColorsUnread) {
    val host = LocalPageHost.current
    remember {
        host.prefs.unreadAccent = 0xFF53BDEB.toInt()
        host.prefs.unreadCountText = 0x80FFFFFF.toInt()
        host.snapshot.reseed(host.prefs)
    }
    UnreadBadgesPage()
}

// Three of the four set, the last to the stored form of a fully transparent pick.
@Preview(name = "00 selection set", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_SelectionSet() = PreviewHost(ColoursStack + Screen.GlobalColorsToolbar) {
    val host = LocalPageHost.current
    remember {
        host.prefs.setOverride(Prefs.OVR_ACTION_MODE_BG, 0xFF2A1719.toInt())
        host.prefs.setOverride(Prefs.OVR_ACTION_MODE_ICONS, 0xFFC8A878.toInt())
        host.prefs.setOverride(Prefs.OVR_ACTION_MODE_CLOSE_RIPPLE, Prefs.INVISIBLE_OVERRIDE)
        host.snapshot.reseed(host.prefs)
    }
    SelectionModePage()
}

// The toggle on with no wallpaper (no subtitle), auto contrast off, a bar colour of its own.
@Preview(name = "00 status bar on", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StatusBarOn() = PreviewHost(ColoursStack + Screen.StatusBar) {
    val host = LocalPageHost.current
    remember {
        host.prefs.wallpaperEnabled = false
        host.prefs.systemBarsEnabled = true
        host.prefs.systemBarAutoIcons = false
        host.prefs.setOverride(Prefs.OVR_STATUS_BAR_BG, 0xFF6B2228.toInt())
        host.snapshot.reseed(host.prefs)
    }
    StatusBarPage()
}

// With no status bar colour set the row shows the home toolbar's, then the accent: here the toolbar has one.
@Preview(name = "00 status bar fallback", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StatusBarFallback() = PreviewHost(ColoursStack + Screen.StatusBar) {
    val host = LocalPageHost.current
    remember {
        host.prefs.setOverride(Prefs.OVR_TOOLBAR_BG, 0xFF3A1F22.toInt())
        host.snapshot.reseed(host.prefs)
    }
    StatusBarPage()
}

// ── Home screen and its six pages ──

private val HomeStack = listOf(Screen.CategoryList, Screen.Homescreen)

@Preview(name = "06 home", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot06_Home() = PreviewHost(HomeStack) { HomescreenPage() }

@Preview(name = "07 chat list", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot07_ChatList() = PreviewHost(HomeStack + Screen.HomeChatList) { HomeChatListPage() }

@Preview(name = "08 search bar", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot08_SearchBar() = PreviewHost(HomeStack + Screen.HomeSearchBar) { HomeSearchBarPage() }

@Preview(name = "09 bottom nav", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot09_BottomNav() = PreviewHost(HomeStack + Screen.HomeBottomNav) { HomeBottomNavPage() }

@Preview(name = "10 header", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot10_Header() = PreviewHost(HomeStack + Screen.HomeHeader) { HomeHeaderPage() }

@Preview(name = "11 fab", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot11_Fab() = PreviewHost(HomeStack + Screen.HomeFab) { HomeFabPage() }

@Preview(name = "12 mini fab", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot12_MiniFab() = PreviewHost(HomeStack + Screen.HomeMiniFab) { HomeMiniFabPage() }

// ── States no shot shows ──

// Row dividers on: the switch is checked.
@Preview(name = "00 chat list dividers on", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ChatListDividersOn() = PreviewHost(HomeStack + Screen.HomeChatList) {
    val host = LocalPageHost.current
    remember { host.prefs.chatListDivider = true }
    HomeChatListPage()
}

// Stock colours: every row follows its global, and the globals are WhatsApp's own.
@Preview(name = "00 bottom nav stock", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_BottomNavStock() = PreviewHost(HomeStack + Screen.HomeBottomNav) {
    val host = LocalPageHost.current
    remember {
        host.prefs.resetToStock()
        host.snapshot.reseed(host.prefs)
    }
    HomeBottomNavPage()
}

// The largest system font: summaries wrap to two lines and the rows grow, the card keeps its size.
@Preview(name = "00 home large font", widthDp = 412, heightDp = 1400, fontScale = 2f, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_HomeLargeFont() = PreviewHost(HomeStack) { HomescreenPage() }

@Preview(name = "00 chat list large font", widthDp = 412, heightDp = 1400, fontScale = 2f, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ChatListLargeFont() = PreviewHost(HomeStack + Screen.HomeChatList) { HomeChatListPage() }

// Every focus over a colour of its own on each element's background: the whole element dims, not only its content.
@Preview(name = "00 home focus", widthDp = 824, heightDp = 720, device = "spec:width=824dp,height=720dp,dpi=320", showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_HomeFocus() = PreviewHost {
    val host = LocalPageHost.current
    remember {
        host.prefs.setOverride(Prefs.OVR_TOOLBAR_BG, 0xFF4A2A6A.toInt())
        host.prefs.setOverride(Prefs.OVR_SEARCH_BAR_BG, 0xFF2A5A6A.toInt())
        host.prefs.setOverride(Prefs.OVR_CHATLIST_BG, 0xFF2A4A24.toInt())
        host.prefs.setOverride(Prefs.OVR_NAVBAR_BG, 0xFF6A4A24.toInt())
        host.snapshot.reseed(host.prefs)
    }
    val kinds = listOf(
        "No focus" to WaPreviewKind.HomeFull,
        "Header" to WaPreviewKind.Home(HomeFocus.Header),
        "Search" to WaPreviewKind.Home(HomeFocus.Search),
        "TabBar" to WaPreviewKind.Home(HomeFocus.TabBar),
        "ChatList" to WaPreviewKind.Home(HomeFocus.ChatList),
        "Fab" to WaPreviewKind.Home(HomeFocus.Fab),
    )
    Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (pair in kinds.chunked(2)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((label, kind) in pair) {
                    Column(Modifier.width(396.dp)) {
                        Text(label, color = Color.White, fontSize = 14.sp)
                        PreviewCard(TonalDims.PreviewPage, Color(host.snapshot.value.background), designHeightOf(kind)) {
                            WaPreview(kind, host.snapshot.value)
                        }
                    }
                }
            }
        }
    }
}
