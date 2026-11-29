// The Home screen page and its six pages, one group of rows each; the six dim all of the card's mock but the part they edit.
package com.wathemer.app.settings.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.ui.graphics.Color
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.preview.HomeFocus
import com.wathemer.app.settings.preview.ThemeSnapshot
import com.wathemer.app.settings.preview.WaPreview
import com.wathemer.app.settings.preview.WaPreviewKind
import com.wathemer.app.settings.registry.Setting
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.PreviewCard
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalPage
import com.wathemer.app.settings.tonal.designHeightOf
import com.wathemer.app.settings.tonal.pageRow
import com.wathemer.app.settings.tonal.rememberPref
import com.wathemer.app.settings.tonal.switchRow

// ── Home screen ──

@Composable
fun HomescreenPage() {
    val host = LocalPageHost.current
    TonalPage(Screen.Homescreen, preview = { PagePreview(WaPreviewKind.HomeFull, host.snapshot) }) {
        group {
            pageRow(Screen.HomeChatList)
            pageRow(Screen.HomeSearchBar)
            pageRow(Screen.HomeBottomNav)
            pageRow(Screen.HomeHeader)
            pageRow(Screen.HomeFab)
            pageRow(Screen.HomeMiniFab)
        }
    }
}

// ── Chat list, Search bar, Bottom navigation, Header, FAB, Meta AI mini-fab ──

@Composable
fun HomeChatListPage() {
    val host = LocalPageHost.current
    val prefs = host.prefs
    val divider = rememberPref({ prefs.chatListDivider }, { prefs.chatListDivider = it })
    TonalPage(Screen.HomeChatList, preview = { PagePreview(WaPreviewKind.Home(HomeFocus.ChatList), host.snapshot) }) {
        group {
            colourRow(Setting.CHATLIST_CHAT_ROW_BACKGROUND, Prefs.OVR_CHATLIST_BG, prefs.background)
            colourRow(Setting.CHATLIST_CONTACT_NAME, Prefs.OVR_ROW_NAME, prefs.text)
            colourRow(Setting.CHATLIST_PREVIEW_MESSAGE, Prefs.OVR_ROW_PREVIEW, prefs.text)
            colourRow(Setting.CHATLIST_TIMESTAMP, Prefs.OVR_ROW_TIMESTAMP, prefs.text)
            switchRow(Setting.CHATLIST_ROW_DIVIDERS, checked = { divider.value }, onCheckedChange = { divider.set(it) })
        }
    }
}

@Composable
fun HomeSearchBarPage() {
    val host = LocalPageHost.current
    val prefs = host.prefs
    TonalPage(Screen.HomeSearchBar, preview = { PagePreview(WaPreviewKind.Home(HomeFocus.Search), host.snapshot) }) {
        group {
            colourRow(Setting.SEARCHBAR_OUTER_BACKGROUND, Prefs.OVR_SEARCH_BAR_BG, prefs.background)
            colourRow(Setting.SEARCHBAR_INNER_PILL, Prefs.OVR_SEARCH_INNER_BG, prefs.background)
            colourRow(Setting.SEARCHBAR_MAGNIFIER_ICON, Prefs.OVR_SEARCH_ICON, prefs.text)
            colourRow(Setting.SEARCHBAR_TEXT_HINT, Prefs.OVR_SEARCH_TEXT, prefs.text)
        }
    }
}

@Composable
fun HomeBottomNavPage() {
    val host = LocalPageHost.current
    val prefs = host.prefs
    TonalPage(Screen.HomeBottomNav, preview = { PagePreview(WaPreviewKind.Home(HomeFocus.TabBar), host.snapshot) }) {
        group {
            colourRow(Setting.BOTTOMNAV_BAR_BACKGROUND, Prefs.OVR_NAVBAR_BG, prefs.background)
            colourRow(Setting.BOTTOMNAV_DIVIDER, Prefs.OVR_NAVBAR_DIVIDER, prefs.background)
            colourRow(Setting.BOTTOMNAV_ACTIVE_PILL, Prefs.OVR_TAB_ACTIVE_PILL, prefs.primary)
            colourRow(Setting.BOTTOMNAV_TAB_ICONS, Prefs.OVR_TAB_ICON, prefs.text)
            colourRow(Setting.BOTTOMNAV_ACTIVE_LABEL, Prefs.OVR_TAB_ACTIVE_LABEL, prefs.text)
            colourRow(Setting.BOTTOMNAV_INACTIVE_LABEL, Prefs.OVR_TAB_INACTIVE_LABEL, prefs.text)
        }
    }
}

@Composable
fun HomeHeaderPage() {
    val host = LocalPageHost.current
    val prefs = host.prefs
    TonalPage(Screen.HomeHeader, preview = { PagePreview(WaPreviewKind.Home(HomeFocus.Header), host.snapshot) }) {
        group {
            // Not Home-only: home-named pages and ContactInfo take these, drilled-in pages the icons; the Conversation toolbar is under Chats.
            colourRow(Setting.HEADER_TOOLBAR_BACKGROUND, Prefs.OVR_TOOLBAR_BG, prefs.background)
            colourRow(Setting.HEADER_TOOLBAR_ICONS, Prefs.OVR_TOOLBAR_ICONS, prefs.text)
            colourRow(Setting.HEADER_WHATSAPP_LOGO, Prefs.OVR_WHATSAPP_LOGO, prefs.text)
        }
    }
}

@Composable
fun HomeFabPage() {
    val host = LocalPageHost.current
    val prefs = host.prefs
    TonalPage(Screen.HomeFab, preview = { PagePreview(WaPreviewKind.Home(HomeFocus.Fab), host.snapshot) }) {
        group {
            colourRow(Setting.FAB_BACKGROUND, Prefs.OVR_FAB_BG, prefs.primary)
            colourRow(Setting.FAB_ICON, Prefs.OVR_FAB_ICON, prefs.text)
        }
    }
}

@Composable
fun HomeMiniFabPage() {
    val host = LocalPageHost.current
    val prefs = host.prefs
    TonalPage(Screen.HomeMiniFab, preview = { PagePreview(WaPreviewKind.Home(HomeFocus.Fab), host.snapshot) }) {
        group {
            colourRow(Setting.MINIFAB_BACKGROUND, Prefs.OVR_MINI_FAB_BG, prefs.background)
            colourRow(Setting.MINIFAB_LABEL, Prefs.OVR_MINI_FAB_LABEL, prefs.text)
        }
    }
}

/** The live Home mock a page shows; the snapshot is read in here, so a pick repaints the card and not the page. */
@Composable
private fun PagePreview(kind: WaPreviewKind, snapshot: MutableState<ThemeSnapshot>) {
    PreviewCard(TonalDims.PreviewPage, Color(snapshot.value.background), designHeightOf(kind)) {
        WaPreview(kind, snapshot.value)
    }
}
