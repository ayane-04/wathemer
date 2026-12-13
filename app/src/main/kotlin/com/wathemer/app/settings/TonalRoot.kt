// The settings root: every page behind a sliding page switch, with the banners, search, messages and restart bar around them.
package com.wathemer.app.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.wathemer.app.settings.components.RestartBar
import com.wathemer.app.settings.nav.NavController
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.pages.ChatBubbleShapesPage
import com.wathemer.app.settings.pages.ChatBubblesPage
import com.wathemer.app.settings.pages.ChatComposePage
import com.wathemer.app.settings.pages.ChatHeaderPage
import com.wathemer.app.settings.pages.ChatIncomingPage
import com.wathemer.app.settings.pages.ChatMiscPage
import com.wathemer.app.settings.pages.ChatOutgoingPage
import com.wathemer.app.settings.pages.ChatPage
import com.wathemer.app.settings.pages.ChatQuotePage
import com.wathemer.app.settings.pages.ChatTickStylesPage
import com.wathemer.app.settings.pages.ChatTicksPage
import com.wathemer.app.settings.pages.ChatThemesRoute
import com.wathemer.app.settings.pages.ChatTrayPage
import com.wathemer.app.settings.pages.ChatWallpapersRoute
import com.wathemer.app.settings.pages.ColoursPage
import com.wathemer.app.settings.pages.DonatePage
import com.wathemer.app.settings.pages.ExtrasEffectsPage
import com.wathemer.app.settings.pages.ExtrasEmojiGuidePage
import com.wathemer.app.settings.pages.ExtrasEmojiListPage
import com.wathemer.app.settings.pages.ExtrasEmojiPage
import com.wathemer.app.settings.pages.ExtrasFontsPage
import com.wathemer.app.settings.pages.ExtrasIconGuidePage
import com.wathemer.app.settings.pages.ExtrasIconListPage
import com.wathemer.app.settings.pages.ExtrasIconsPage
import com.wathemer.app.settings.pages.ExtrasNotificationIconPage
import com.wathemer.app.settings.pages.ExtrasPage
import com.wathemer.app.settings.pages.ExtrasWaePage
import com.wathemer.app.settings.pages.FontPickerRoute
import com.wathemer.app.settings.pages.GlassAdvancedPage
import com.wathemer.app.settings.pages.GlassEdgesPage
import com.wathemer.app.settings.pages.GlassEffectsPage
import com.wathemer.app.settings.pages.GlassSurfacePage
import com.wathemer.app.settings.pages.GlassScreensPage
import com.wathemer.app.settings.pages.GlassTabOrderPage
import com.wathemer.app.settings.pages.HomeBottomNavPage
import com.wathemer.app.settings.pages.HomeChatListPage
import com.wathemer.app.settings.pages.HomeFabPage
import com.wathemer.app.settings.pages.HomeHeaderPage
import com.wathemer.app.settings.pages.HomeIconRoute
import com.wathemer.app.settings.pages.HomeMiniFabPage
import com.wathemer.app.settings.pages.HomeSearchBarPage
import com.wathemer.app.settings.pages.HomescreenPage
import com.wathemer.app.settings.pages.LiquidGlassPage
import com.wathemer.app.settings.pages.PhotoThemeRoute
import com.wathemer.app.settings.pages.RedesignPage
import com.wathemer.app.settings.pages.RootPage
import com.wathemer.app.settings.pages.ScreensAreaPage
import com.wathemer.app.settings.pages.SearchOverlay
import com.wathemer.app.settings.pages.SelectionModePage
import com.wathemer.app.settings.pages.StatusBarPage
import com.wathemer.app.settings.pages.StorePage
import com.wathemer.app.settings.pages.TAB_EMOJI
import com.wathemer.app.settings.pages.TAB_PACKS
import com.wathemer.app.settings.pages.TAB_WALLPAPERS
import com.wathemer.app.settings.pages.ThemesRoute
import com.wathemer.app.settings.pages.UnreadBadgesPage
import com.wathemer.app.settings.pages.UpdatesPage
import com.wathemer.app.settings.pages.WallpaperRoute
import com.wathemer.app.settings.pages.pendingChatRequest
import com.wathemer.app.settings.pages.pendingChatThemeRequest
import com.wathemer.app.settings.pages.pendingThemeFile
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.preview.LocalThemeSnapshot
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.MessageHost
import com.wathemer.app.settings.tonal.PageHost
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalSnackbarHost
import com.wathemer.app.settings.tonal.rememberMessageHost

/** Everything under the theme and the snapshot host; [messages] is a parameter only so a preview can show one. */
@Composable
internal fun TonalRoot(nav: NavController, prefs: Prefs, importWarn: Boolean, messages: MessageHost = rememberMessageHost()) {
    val snapshot = LocalThemeSnapshot.current
    val host = remember(prefs, snapshot, nav, messages) {
        PageHost(prefs, snapshot, nav, onMessage = { messages.show(it) }, onLongMessage = { messages.show(it, long = true) })
    }
    val banner = !prefs.moduleStoreActive || importWarn
    // A hand-off from WhatsApp replaces the stack; landing on top of wherever the user last was leaves back walking through it.
    val pending by pendingChatRequest
    val restartPending by PendingRestart.pending
    LaunchedEffect(pending) {
        if (pending != null && nav.current != Screen.ChatWallpapers) {
            host.searching = false
            nav.replaceAll(listOf(Screen.CategoryList, Screen.Wallpaper, Screen.ChatWallpapers))
        }
    }
    // The same for the chat menu's theme item: it lands on Chat themes, beside Chat wallpapers.
    val pendingChatTheme by pendingChatThemeRequest
    LaunchedEffect(pendingChatTheme) {
        if (pendingChatTheme != null && nav.current != Screen.ChatThemes) {
            host.searching = false
            nav.replaceAll(listOf(Screen.CategoryList, Screen.Wallpaper, Screen.ChatThemes))
        }
    }
    val pendingTheme by pendingThemeFile
    LaunchedEffect(pendingTheme) {
        if (pendingTheme != null && nav.current != Screen.Themes) {
            host.searching = false
            nav.replaceAll(listOf(Screen.CategoryList, Screen.Themes))
        }
    }
    // Padded here, not on the banner: the screens' Scaffolds subtract an inset an ancestor took, so the banner clears the clock and the title follows it.
    Column(modifier = Modifier.fillMaxSize().then(if (banner) Modifier.statusBarsPadding() else Modifier)) {
        // Standing banner, never a toast: with the module inactive every control silently changes nothing.
        if (!prefs.moduleStoreActive) {
            Text(
                text = "WaThemer isn't active. Enable it in LSPosed with WhatsApp or WhatsApp Business in its scope, then reopen the app.",
                color = Color(0xFF1A1207),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFFFFC46B))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
        // The one case the store starts over: an update skipped the export build, or the snapshot could not be read or written.
        if (importWarn && prefs.moduleStoreActive) {
            Text(
                text = "Settings couldn't be carried over. If you came from 0.9.4 or later, reinstall that version, open it once, then update again.",
                color = Color(0xFF1A1207),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFFFFC46B))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
        // While the bar shows it owns the bottom inset, so the screens' Scaffolds must not pad for it too.
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .then(
                    if (restartPending) Modifier.consumeWindowInsets(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                    else Modifier,
                ),
        ) {
            CompositionLocalProvider(LocalPageHost provides host) {
                PageSwitch(nav)
                if (host.searching) SearchOverlay(onClose = { host.searching = false })
            }
            TonalSnackbarHost(messages, Modifier.align(Alignment.BottomCenter).padding(bottom = host.messageLift))
        }
        RestartBar(onMessage = { messages.show(it) })
    }
}

/** The page on top of the stack, sliding from the side the stack moved to. */
@Composable
private fun PageSwitch(nav: NavController) {
    val slide = with(LocalDensity.current) { TonalDims.SlideDistance.roundToPx() }
    // A page keeps its scroll while it stays in the stack, so back lands where the user left it.
    val pages = rememberSaveableStateHolder()
    val transition = updateTransition(nav.current to nav.depth, label = "page")
    val stack = nav.snapshot()
    val settled = transition.currentState == transition.targetState
    // Only once the slide ends, so a page reopened mid-slide still saves; one that left the stack opens at the top.
    LaunchedEffect(stack, settled) {
        if (settled) for (s in Screen.entries) if (s !in stack) pages.removeState(s.name)
    }
    transition.AnimatedContent(
        modifier = Modifier.fillMaxSize(),
        transitionSpec = {
            // An equal depth is a replacement, a hand-off or a search result, and slides in like a push.
            val side = if (targetState.second >= initialState.second) 1 else -1
            val move = tween<IntOffset>(TonalDims.SlideMillis, easing = TonalDims.Emphasized)
            val fade = tween<Float>(TonalDims.SlideMillis, easing = TonalDims.Emphasized)
            (slideInHorizontally(move) { side * slide } + fadeIn(fade)) togetherWith
                (slideOutHorizontally(move) { -side * slide } + fadeOut(fade))
        },
        contentKey = { it.first },
    ) { (screen, _) -> pages.SaveableStateProvider(screen.name) { Page(screen) } }
}

@Composable
private fun AnimatedContentScope.Page(screen: Screen) {
    Box(Modifier.fillMaxSize()) {
        Route(screen)
        // A page on its way out takes no touch, so a second tap cannot reach it.
        if (transition.targetState == EnterExitState.PostExit) Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { } })
    }
}

@Composable
private fun Route(screen: Screen) {
    // No else: a Screen with no destination must fail to compile.
    when (screen) {
        Screen.CategoryList        -> RootPage()

        Screen.GlobalColors        -> ColoursPage()
        Screen.GlobalColorsUnread  -> UnreadBadgesPage()
        Screen.GlobalColorsToolbar -> SelectionModePage()
        Screen.StatusBar           -> StatusBarPage()
        Screen.ColoursPhoto        -> PhotoThemeRoute()

        Screen.Homescreen          -> HomescreenPage()
        Screen.HomeChatList        -> HomeChatListPage()
        Screen.HomeSearchBar       -> HomeSearchBarPage()
        Screen.HomeBottomNav       -> HomeBottomNavPage()
        Screen.HomeHeader          -> HomeHeaderPage()
        Screen.HomeFab             -> HomeFabPage()
        Screen.HomeMiniFab         -> HomeMiniFabPage()

        Screen.Chat                -> ChatPage()
        Screen.ChatBubbles         -> ChatBubblesPage()
        Screen.ChatIncoming        -> ChatIncomingPage()
        Screen.ChatOutgoing        -> ChatOutgoingPage()
        Screen.ChatBubbleShapes    -> ChatBubbleShapesPage()
        Screen.ChatTicks           -> ChatTicksPage()
        Screen.ChatTickStyles      -> ChatTickStylesPage()
        Screen.ChatCompose         -> ChatComposePage()
        Screen.ChatHeader          -> ChatHeaderPage()
        Screen.ChatQuote           -> ChatQuotePage()
        Screen.ChatMisc            -> ChatMiscPage()
        Screen.ChatTray            -> ChatTrayPage()

        Screen.Wallpaper           -> WallpaperRoute()
        Screen.ChatWallpapers      -> ChatWallpapersRoute()
        Screen.ChatThemes          -> ChatThemesRoute()

        Screen.LiquidGlass         -> LiquidGlassPage()
        Screen.GlassSurface        -> GlassSurfacePage()
        Screen.GlassEdges          -> GlassEdgesPage()
        Screen.GlassEffects        -> GlassEffectsPage()
        Screen.GlassAdvanced       -> GlassAdvancedPage()
        Screen.GlassTabOrder       -> GlassTabOrderPage()
        Screen.GlassScreens        -> GlassScreensPage()
        Screen.ScreensRedesign     -> RedesignPage()
        Screen.ScreensChats, Screen.ScreensUpdates, Screen.ScreensNewChat, Screen.ScreensCalls, Screen.ScreensCommunities,
        Screen.ScreensSettingsInfo, Screen.ScreensChatScreen -> ScreensAreaPage(screen)

        Screen.Extras              -> ExtrasPage()
        Screen.ExtrasFonts         -> ExtrasFontsPage()
        Screen.FontPicker          -> FontPickerRoute()
        Screen.ExtrasIcons         -> ExtrasIconsPage()
        Screen.ExtrasHomeIcon      -> HomeIconRoute()
        Screen.ExtrasIconGuide     -> ExtrasIconGuidePage()
        Screen.ExtrasIconList      -> ExtrasIconListPage()
        Screen.ExtrasNotificationIcon -> ExtrasNotificationIconPage()
        Screen.ExtrasEmoji         -> ExtrasEmojiPage()
        Screen.ExtrasEmojiGuide    -> ExtrasEmojiGuidePage()
        Screen.ExtrasEmojiList     -> ExtrasEmojiListPage()
        Screen.ExtrasEffects       -> ExtrasEffectsPage()
        Screen.ExtrasWae           -> ExtrasWaePage()

        Screen.Themes              -> ThemesRoute()
        Screen.ThemeStore          -> StorePage()
        Screen.ThemeStoreIcons     -> StorePage(TAB_PACKS)
        Screen.ThemeStoreWallpapers -> StorePage(TAB_WALLPAPERS)
        Screen.ThemeStoreEmoji     -> StorePage(TAB_EMOJI)
        Screen.Donate              -> DonatePage()
        Screen.Updates             -> UpdatesPage()
    }
}
