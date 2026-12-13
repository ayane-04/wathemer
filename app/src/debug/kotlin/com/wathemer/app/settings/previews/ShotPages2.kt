// Debug only: the Chats, Wallpaper and Chat wallpapers pages and the two pickers held against shots 13 to 24, 40 and 41, and the states those shots do not show.
package com.wathemer.app.settings.previews

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.tooling.preview.Preview
import com.wathemer.app.settings.components.ConfirmDialog
import com.wathemer.app.settings.components.ThemeDialog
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
import com.wathemer.app.settings.pages.ChatTrayPage
import com.wathemer.app.settings.pages.ChatWallpaperEditorContent
import com.wathemer.app.settings.pages.ChatWallpapersContent
import com.wathemer.app.settings.pages.ChatWallpapersRoute
import com.wathemer.app.settings.pages.WallpaperContent
import com.wathemer.app.settings.pages.WallpaperRoute
import com.wathemer.app.settings.prefs.ChatWallpaperLibrary
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.preview.LocalPreviewWallpaper
import com.wathemer.app.settings.preview.updateWallpaperBlur
import com.wathemer.app.settings.preview.updateWallpaperDim
import com.wathemer.app.settings.preview.updateWallpaperEnabled
import com.wathemer.app.settings.preview.updateWallpaperHomeOnly
import com.wathemer.app.settings.preview.updateWallpaperPath
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.reseed

private val ChatStack = listOf(Screen.CategoryList, Screen.Chat)
private val BubblesStack = ChatStack + Screen.ChatBubbles

// ── Chats and its pages ──

@Preview(name = "13 chats", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot13_Chats() = PreviewHost(ChatStack) { ChatPage() }

@Preview(name = "14 bubbles", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot14_Bubbles() = PreviewHost(BubblesStack) { ChatBubblesPage() }

@Preview(name = "15 incoming", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot15_Incoming() = PreviewHost(BubblesStack + Screen.ChatIncoming) { ChatIncomingPage() }

@Preview(name = "16 outgoing", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot16_Outgoing() = PreviewHost(BubblesStack + Screen.ChatOutgoing) { ChatOutgoingPage() }

@Preview(name = "17 ticks", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot17_Ticks() = PreviewHost(ChatStack + Screen.ChatTicks) { ChatTicksPage() }

@Preview(name = "18 compose", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot18_Compose() = PreviewHost(ChatStack + Screen.ChatCompose) { ChatComposePage() }

@Preview(name = "19 chat header", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot19_ChatHeader() = PreviewHost(ChatStack + Screen.ChatHeader) { ChatHeaderPage() }

@Preview(name = "20 quotes", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot20_Quotes() = PreviewHost(ChatStack + Screen.ChatQuote) { ChatQuotePage() }

@Preview(name = "21 misc", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot21_Misc() = PreviewHost(ChatStack + Screen.ChatMisc) { ChatMiscPage() }

@Preview(name = "22 tray", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot22_Tray() = PreviewHost(ChatStack + Screen.ChatTray) { ChatTrayPage() }

// ── Wallpaper and Chat wallpapers ──

private val WallpaperStack = listOf(Screen.CategoryList, Screen.Wallpaper)
private val ChatWallsStack = WallpaperStack + Screen.ChatWallpapers

@Preview(name = "23 wallpaper", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot23_Wallpaper() = PreviewHost(WallpaperStack) { WallpaperSample() }

@Preview(name = "24 chat walls", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot24_ChatWalls() = PreviewHost(ChatWallsStack) { ChatWallsSample() }

// ── The pickers, at the top of the list as the mockup draws them ──

@Preview(name = "40 tick picker", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot40_TickPicker() = PreviewHost(ChatStack + Screen.ChatTicks + Screen.ChatTickStyles) { ChatTickStylesPage(openAtSelection = false) }

@Preview(name = "41 bubble picker", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot41_BubblePicker() = PreviewHost(BubblesStack + Screen.ChatBubbleShapes) { ChatBubbleShapesPage(openAtSelection = false) }

// ── States no shot shows ──

private const val TALL = "spec:width=412dp,height=1400dp,dpi=320"
private const val SHORT = "spec:width=360dp,height=640dp,dpi=320"

// Two different shapes, so the Bubbles row joins them with a middle dot, and the Ticks row follows the style.
@Preview(name = "00 chats shapes", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ChatsShapes() = PreviewHost(ChatStack) {
    val host = LocalPageHost.current
    remember {
        host.prefs.setOverride(Prefs.BUBBLE_STYLE_INCOMING, 3)
        host.prefs.setOverride(Prefs.BUBBLE_STYLE_OUTGOING, 0)
        host.prefs.setOverride(Prefs.TICK_STYLE, 0)
        host.snapshot.reseed(host.prefs)
    }
    ChatPage()
}

// Stored values past the end of the lists, as a newer build's file could leave: the rows fall back to Stock.
@Preview(name = "00 chats out of range", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ChatsOutOfRange() = PreviewHost(ChatStack) {
    val host = LocalPageHost.current
    remember {
        host.prefs.setOverride(Prefs.BUBBLE_STYLE_INCOMING, 99)
        host.prefs.setOverride(Prefs.BUBBLE_STYLE_OUTGOING, 0)
        host.prefs.setOverride(Prefs.TICK_STYLE, 200)
        host.snapshot.reseed(host.prefs)
    }
    ChatPage()
}

@Preview(name = "00 chats large font", widthDp = 412, heightDp = 1400, fontScale = 2f, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ChatsLargeFont() = PreviewHost(ChatStack) { ChatPage() }

// Stock ticks: the page has no note and the row says Off (stock).
@Preview(name = "00 ticks stock", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_TicksStock() = PreviewHost(ChatStack + Screen.ChatTicks) {
    val host = LocalPageHost.current
    remember {
        host.prefs.setOverride(Prefs.TICK_STYLE, 0)
        host.snapshot.reseed(host.prefs)
    }
    ChatTicksPage()
}

// Glass off: the tray's note is gone and its rows follow the card at the usual gap.
@Preview(name = "00 tray glass off", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_TrayGlassOff() = PreviewHost(ChatStack + Screen.ChatTray) {
    val host = LocalPageHost.current
    remember { host.prefs.glassEnabled = false }
    ChatTrayPage()
}

// Three of the five rows hold a colour of their own.
@Preview(name = "00 compose set", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ComposeSet() = PreviewHost(ChatStack + Screen.ChatCompose) {
    val host = LocalPageHost.current
    remember {
        host.prefs.setOverride(Prefs.COMPOSE_BAR_BG, 0xFF2A1719.toInt())
        host.prefs.setOverride(Prefs.COMPOSE_ENTRY_TEXT, 0xFFC8A878.toInt())
        host.prefs.setOverride(Prefs.COMPOSE_SEND_BG, 0xFF6B2228.toInt())
        host.snapshot.reseed(host.prefs)
    }
    ChatComposePage()
}

// The pickers as a user meets them: the list opens with the selected row's neighbour above it, under the pinned block.
@Preview(name = "00 tick picker opened", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_TickPickerOpened() = PreviewHost(ChatStack + Screen.ChatTicks + Screen.ChatTickStyles) { ChatTickStylesPage() }

// The last style: the list cannot scroll as far as the opening scroll asks, so the last rows end at the bottom.
@Preview(name = "00 tick picker last", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_TickPickerLast() = PreviewHost(ChatStack + Screen.ChatTicks + Screen.ChatTickStyles) {
    val host = LocalPageHost.current
    remember {
        host.prefs.setOverride(Prefs.TICK_STYLE, 89)
        host.snapshot.reseed(host.prefs)
    }
    ChatTickStylesPage()
}

@Preview(name = "00 bubble picker opened", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_BubblePickerOpened() = PreviewHost(BubblesStack + Screen.ChatBubbleShapes) {
    val host = LocalPageHost.current
    remember {
        host.prefs.setOverride(Prefs.BUBBLE_STYLE_INCOMING, 30)
        host.snapshot.reseed(host.prefs)
    }
    ChatBubbleShapesPage()
}

// Glass off: no note, so the first row follows the side switch at the usual gap.
@Preview(name = "00 bubble picker glass off", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_BubblePickerGlassOff() = PreviewHost(BubblesStack + Screen.ChatBubbleShapes) {
    val host = LocalPageHost.current
    remember { host.prefs.glassEnabled = false }
    ChatBubbleShapesPage(openAtSelection = false)
}

// Glass on with the shaped-bubbles switch off: the third wording.
@Preview(name = "00 bubble picker shaped off", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_BubblePickerShapedOff() = PreviewHost(BubblesStack + Screen.ChatBubbleShapes) {
    val host = LocalPageHost.current
    remember { host.prefs.glassShapedBubbles = false }
    ChatBubbleShapesPage(openAtSelection = false)
}

// A short phone with a style picked well down: the pinned block takes the top and the cells get what is left.
@Preview(name = "00 bubble picker short", widthDp = 360, heightDp = 640, device = SHORT, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_BubblePickerShort() = PreviewHost(BubblesStack + Screen.ChatBubbleShapes) {
    val host = LocalPageHost.current
    remember {
        host.prefs.setOverride(Prefs.BUBBLE_STYLE_INCOMING, 30)
        host.snapshot.reseed(host.prefs)
    }
    ChatBubbleShapesPage()
}

@Preview(name = "00 tick picker short", widthDp = 360, heightDp = 640, device = SHORT, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_TickPickerShort() = PreviewHost(ChatStack + Screen.ChatTicks + Screen.ChatTickStyles) { ChatTickStylesPage() }

@Preview(name = "00 bubble picker large font", widthDp = 412, heightDp = 915, fontScale = 2f, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_BubblePickerLargeFont() = PreviewHost(BubblesStack + Screen.ChatBubbleShapes) { ChatBubbleShapesPage(openAtSelection = false) }

@Preview(name = "00 tick picker large font", widthDp = 412, heightDp = 915, fontScale = 2f, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_TickPickerLargeFont() = PreviewHost(ChatStack + Screen.ChatTicks + Screen.ChatTickStyles) { ChatTickStylesPage(openAtSelection = false) }

// A stored style past the end of the list, as a newer build's file could leave: the list opens at its last rows and no cell is selected.
@Preview(name = "00 tick picker out of range", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_TickPickerOutOfRange() = PreviewHost(ChatStack + Screen.ChatTicks + Screen.ChatTickStyles) {
    val host = LocalPageHost.current
    remember {
        host.prefs.setOverride(Prefs.TICK_STYLE, 200)
        host.snapshot.reseed(host.prefs)
    }
    ChatTickStylesPage()
}

@Preview(name = "00 bubble picker out of range", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_BubblePickerOutOfRange() = PreviewHost(BubblesStack + Screen.ChatBubbleShapes) {
    val host = LocalPageHost.current
    remember {
        host.prefs.setOverride(Prefs.BUBBLE_STYLE_INCOMING, 99)
        host.snapshot.reseed(host.prefs)
    }
    ChatBubbleShapesPage()
}

// Outgoing chosen on the switch, as a tap would: the preview, the thumbnails and the selection are the outgoing side's, and the list opens at its style.
@Preview(name = "00 bubble picker outgoing", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_BubblePickerOutgoing() = PreviewHost(BubblesStack + Screen.ChatBubbleShapes) {
    val host = LocalPageHost.current
    remember {
        host.prefs.setOverride(Prefs.BUBBLE_STYLE_OUTGOING, 17)
        host.snapshot.reseed(host.prefs)
    }
    TapSegment("Outgoing")
    ChatBubbleShapesPage()
}

/** Taps the switch with [label] once the page has composed, the same way as [TapSegment]. */
@OptIn(InternalComposeUiApi::class)
@Composable
private fun TapSwitch(label: String) {
    val view = LocalView.current
    LaunchedEffect(Unit) {
        withFrameNanos { }
        val root = (view as? RootForTest)?.semanticsOwner?.rootSemanticsNode ?: return@LaunchedEffect
        fun SemanticsNode.find(): SemanticsNode? {
            val texts = config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
            if (config.getOrNull(SemanticsProperties.Role) == Role.Switch && label in texts) return this
            return children.firstNotNullOfOrNull { it.find() }
        }
        root.find()?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
    }
}

/** Taps the radio button with [label] once the page has composed, through the semantics tree, so a preview can show a state a tap leads to. */
@OptIn(InternalComposeUiApi::class)
@Composable
private fun TapSegment(label: String) {
    val view = LocalView.current
    LaunchedEffect(Unit) {
        withFrameNanos { }
        val root = (view as? RootForTest)?.semanticsOwner?.rootSemanticsNode ?: return@LaunchedEffect
        fun SemanticsNode.find(): SemanticsNode? {
            val texts = config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
            if (config.getOrNull(SemanticsProperties.Role) == Role.RadioButton && label in texts) return this
            return children.firstNotNullOfOrNull { it.find() }
        }
        root.find()?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
    }
}

// ── Wallpaper states no shot shows ──

// The switch off: everything under the bar dims and stays live.
@Preview(name = "00 wallpaper off", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_WallpaperOff() = PreviewHost(WallpaperStack) {
    val host = LocalPageHost.current
    remember { host.snapshot.updateWallpaperEnabled(host.prefs, false) }
    WallpaperSample()
}

// No picture yet: the card says so, the row offers Choose an image with the wallpaper glyph, and Chat wallpapers says None.
@Preview(name = "00 wallpaper none", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_WallpaperNone() = PreviewHost(WallpaperStack) {
    val host = LocalPageHost.current
    remember {
        host.snapshot.updateWallpaperPath(host.prefs, null)
        host.snapshot.updateWallpaperEnabled(host.prefs, false)
    }
    WallpaperSample(chatCount = 0)
}

// Dim and Blur above zero: the card darkens and softens as the sliders say.
@Preview(name = "00 wallpaper blur", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_WallpaperBlur() = PreviewHost(WallpaperStack) {
    val host = LocalPageHost.current
    remember {
        host.snapshot.updateWallpaperDim(host.prefs, 60)
        host.snapshot.updateWallpaperBlur(host.prefs, 100)
    }
    WallpaperSample()
}

@Preview(name = "00 wallpaper large font", widthDp = 412, heightDp = 915, fontScale = 2f, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_WallpaperLargeFont() = PreviewHost(WallpaperStack) { WallpaperSample() }

// A short phone: the page scrolls and the bar keeps its place.
@Preview(name = "00 wallpaper short", widthDp = 360, heightDp = 640, device = SHORT, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_WallpaperShort() = PreviewHost(WallpaperStack) { WallpaperSample() }

// The route itself, with its launchers and its repair effect, over the fixture's state.
@Preview(name = "00 wallpaper route", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_WallpaperRoute() = PreviewHost(WallpaperStack) { WallpaperRoute() }

// The Use wallpaper bar tapped off through the semantics tree, as a finger would: the page dims where it stands and glass goes off with it.
@Preview(name = "00 wallpaper toggled off", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_WallpaperToggledOff() = PreviewHost(WallpaperStack) {
    TapSwitch("Use wallpaper")
    WallpaperRoute()
}

// Only enable for homescreen on: the switch under Blur reads on, and the wallpaper card is unchanged.
@Preview(name = "00 wallpaper home only", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_WallpaperHomeOnly() = PreviewHost(WallpaperStack) {
    val host = LocalPageHost.current
    remember { host.snapshot.updateWallpaperHomeOnly(host.prefs, true) }
    WallpaperSample()
}

// The switch tapped on through the semantics tree, as a finger would, on the route itself.
@Preview(name = "00 wallpaper home only tapped", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_WallpaperHomeOnlyTapped() = PreviewHost(WallpaperStack) {
    TapSwitch("Only enable for homescreen")
    WallpaperRoute()
}

// A chat preview with Only enable for homescreen on: the doodle stands for WhatsApp's own chat wallpaper.
@Preview(name = "00 bubbles home only", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_BubblesHomeOnly() = PreviewHost(BubblesStack) {
    val host = LocalPageHost.current
    remember { host.snapshot.updateWallpaperHomeOnly(host.prefs, true) }
    ChatBubblesPage()
}

// ── Select Chat Screen Wallpaper ──

// The switch on with a chat screen wallpaper set: the row under it shows the picture under its dim, and the note under the row.
@Preview(name = "00 wallpaper chat screen", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_WallpaperChatScreen() = PreviewHost(WallpaperStack) {
    val host = LocalPageHost.current
    remember { host.snapshot.updateWallpaperHomeOnly(host.prefs, true) }
    WallpaperSample(chatScreen = SampleScreen)
}

// A save in flight: the row says so under its title.
@Preview(name = "00 wallpaper chat screen saving", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_WallpaperChatScreenSaving() = PreviewHost(WallpaperStack) {
    val host = LocalPageHost.current
    remember { host.snapshot.updateWallpaperHomeOnly(host.prefs, true) }
    WallpaperSample(chatScreen = SampleScreen, savingChatScreen = true)
}

@Preview(name = "00 wallpaper chat screen large font", widthDp = 412, heightDp = 1400, fontScale = 2f, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_WallpaperChatScreenLargeFont() = PreviewHost(WallpaperStack) {
    val host = LocalPageHost.current
    remember { host.snapshot.updateWallpaperHomeOnly(host.prefs, true) }
    WallpaperSample(chatScreen = SampleScreen)
}

// A short phone: the note wraps and the page scrolls under the bar.
@Preview(name = "00 wallpaper chat screen short", widthDp = 360, heightDp = 640, device = SHORT, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_WallpaperChatScreenShort() = PreviewHost(WallpaperStack) {
    val host = LocalPageHost.current
    remember { host.snapshot.updateWallpaperHomeOnly(host.prefs, true) }
    WallpaperSample(chatScreen = SampleScreen)
}

// Its editor is the chat wallpaper editor with no readable id under the name, and taking it away goes back to WhatsApp's wallpaper.
@Preview(name = "00 wallpaper chat screen editor", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_WallpaperChatScreenEditor() = PreviewHost(WallpaperStack) {
    val host = LocalPageHost.current
    remember { host.snapshot.updateWallpaperHomeOnly(host.prefs, true) }
    WallpaperSample(chatScreen = SampleScreen)
    val bitmap = LocalPreviewWallpaper.current?.asImageBitmap()
    ThemeDialog(onDismiss = {}) {
        ChatWallpaperEditorContent(
            SampleScreen, bitmap, host.prefs, onReplace = {}, onRemove = {}, onChanged = {}, onDone = {}, support = null,
            write = { dim, blur -> ChatWallpaperLibrary.setChatScreenDimBlur(host.prefs, SampleScreen, dim, blur) },
        )
    }
}

@Preview(name = "00 wallpaper chat screen remove", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_WallpaperChatScreenRemove() = PreviewHost(WallpaperStack) {
    val host = LocalPageHost.current
    remember { host.snapshot.updateWallpaperHomeOnly(host.prefs, true) }
    WallpaperSample(chatScreen = SampleScreen)
    ConfirmDialog("Remove the ${SampleScreen.name}?", "", "Remove", {}, {})
}

// A chat's own picture taken away with a chat screen wallpaper set: the chat goes to that picture, and the action says so.
@Preview(name = "00 chat wall editor chat screen", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ChatWallEditorChatScreen() = PreviewHost(ChatWallsStack) {
    val host = LocalPageHost.current
    remember {
        host.snapshot.updateWallpaperHomeOnly(host.prefs, true)
        host.prefs.chatScreenWallpaper = ChatWallpaperLibrary.serialize(listOf(SampleScreen))
    }
    ChatWallsSample()
    EditorWindow(SampleChats[0])
}

// ── Chat wallpapers states no shot shows ──

// The wallpaper off: the note above the list.
@Preview(name = "00 chat walls off", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ChatWallsOff() = PreviewHost(ChatWallsStack) { ChatWallsSample(wallpaperOn = false) }

// No chat has its own picture yet: where entries come from.
@Preview(name = "00 chat walls none", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ChatWallsNone() = PreviewHost(ChatWallsStack) { ChatWallsSample(entries = emptyList()) }

// Both notes: the wallpaper is off and the list is empty.
@Preview(name = "00 chat walls off none", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ChatWallsOffNone() = PreviewHost(ChatWallsStack) { ChatWallsSample(entries = emptyList(), wallpaperOn = false) }

// A save in flight replaces the list with one word.
@Preview(name = "00 chat walls saving", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ChatWallsSaving() = PreviewHost(ChatWallsStack) { ChatWallsSample(saving = true) }

// Twelve chats, one with a 48 character name: the list scrolls and a long name wraps inside its row.
@Preview(name = "00 chat walls many", widthDp = 412, heightDp = 1400, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ChatWallsMany() = PreviewHost(ChatWallsStack) { ChatWallsSample(entries = ManyChats) }

@Preview(name = "00 chat walls large font", widthDp = 412, heightDp = 1400, fontScale = 2f, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ChatWallsLargeFont() = PreviewHost(ChatWallsStack) { ChatWallsSample() }

// The same chat twice in a stored list: every row shows, and the page does not refuse the repeated key.
@Preview(name = "00 chat walls repeated", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ChatWallsRepeated() = PreviewHost(ChatWallsStack) { ChatWallsSample(entries = SampleChats + SampleChats[0]) }

// The route itself, over an empty library.
@Preview(name = "00 chat walls route", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ChatWallsRoute() = PreviewHost(ChatWallsStack) { ChatWallpapersRoute() }

// ── The editor and the remove confirm ──

// Both are real dialog windows: the renderer draws a Dialog over the page with the window's own dim.

@Preview(name = "00 chat wall editor", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ChatWallEditor() = PreviewHost(ChatWallsStack) { ChatWallsSample(); EditorWindow(SampleChats[0]) }

// No picture decoded: the plain surface stands where the picture would be.
@Preview(name = "00 chat wall editor plain", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ChatWallEditorPlain() = PreviewHost(ChatWallsStack) { ChatWallsSample(); EditorWindow(SampleChats[1], picture = false) }

// A short phone: the body scrolls inside the dialog and Done stays in view.
@Preview(name = "00 chat wall editor short", widthDp = 360, heightDp = 640, device = SHORT, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ChatWallEditorShort() = PreviewHost(ChatWallsStack) { ChatWallsSample(); EditorWindow(SampleChats[0]) }

@Preview(name = "00 chat wall editor large font", widthDp = 412, heightDp = 915, fontScale = 2f, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ChatWallEditorLargeFont() = PreviewHost(ChatWallsStack) { ChatWallsSample(); EditorWindow(SampleChats[0]) }

// The longest name a chat can have, with a group's readable id under it.
@Preview(name = "00 chat wall editor long name", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ChatWallEditorLongName() = PreviewHost(ChatWallsStack) { ChatWallsSample(); EditorWindow(ManyChats[5]) }

// With Only enable for homescreen on, taking a chat's picture away sends it to WhatsApp's wallpaper, and the action says so.
@Preview(name = "00 chat wall editor home only", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ChatWallEditorHomeOnly() = PreviewHost(ChatWallsStack) {
    val host = LocalPageHost.current
    remember { host.snapshot.updateWallpaperHomeOnly(host.prefs, true) }
    ChatWallsSample()
    EditorWindow(SampleChats[0])
}

@Preview(name = "00 chat wall remove", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ChatWallRemove() = PreviewHost(ChatWallsStack) {
    ChatWallsSample()
    ConfirmDialog("Remove ${SampleChats[0].name}'s wallpaper?", "", "Remove", {}, {})
}

// ── Wallpaper helpers ──

@Composable
private fun WallpaperSample(chatCount: Int = 2, chatScreen: ChatWallpaperLibrary.Entry? = null, savingChatScreen: Boolean = false) {
    val host = LocalPageHost.current
    // The route's toggle also turns glass off; the content alone only has to flip the state the page dims from.
    WallpaperContent(
        chatCount,
        onToggle = { host.snapshot.updateWallpaperEnabled(host.prefs, it) },
        onChoose = {},
        chatScreen = chatScreen,
        savingChatScreen = savingChatScreen,
    )
}

// Its picture comes from the fixture through the preview seam, as the chats' rows do.
private val SampleScreen = ChatWallpaperLibrary.Entry(ChatWallpaperLibrary.CHAT_SCREEN_JID, ChatWallpaperLibrary.CHAT_SCREEN_NAME, "3-c.jpg", 3, 35, 0)

private val SampleChats = listOf(
    ChatWallpaperLibrary.Entry("120363025000000001@g.us", "Family", "1-a.jpg", 1, 35, 0),
    ChatWallpaperLibrary.Entry("919800000000@s.whatsapp.net", "Work", "2-b.jpg", 2, 60, 20),
)

private val ManyChats = listOf(
    "Family", "Work", "Priya", "Dad", "Weekend plans", "A name that goes on right up to the limit of 48 chars",
    "Book club", "Neighbours", "Gym", "Landlord", "Mom", "College friends",
).mapIndexed { i, name ->
    ChatWallpaperLibrary.Entry("1203630250000000$i@g.us", name, "${i + 1}-x.jpg", i + 1, (i * 9) % 101, (i * 17) % 151)
}

// Odd stamps get the fixture's picture and even ones the plain surface, so a list shows both.
@Composable
private fun ChatWallsSample(
    entries: List<ChatWallpaperLibrary.Entry> = SampleChats,
    wallpaperOn: Boolean = true,
    saving: Boolean = false,
) {
    val picture = LocalPreviewWallpaper.current?.asImageBitmap()
    ChatWallpapersContent(entries, wallpaperOn, saving, bitmapOf = { if (it.stamp % 2 == 1) picture else null }, onOpen = {})
}

/** The editor in the window the route opens, minus the file read: the picture comes from the fixture. */
@Composable
private fun EditorWindow(entry: ChatWallpaperLibrary.Entry, picture: Boolean = true) {
    val host = LocalPageHost.current
    val bitmap = if (picture) LocalPreviewWallpaper.current?.asImageBitmap() else null
    ThemeDialog(onDismiss = {}) { ChatWallpaperEditorContent(entry, bitmap, host.prefs, onReplace = {}, onRemove = {}, onChanged = {}, onDone = {}) }
}
