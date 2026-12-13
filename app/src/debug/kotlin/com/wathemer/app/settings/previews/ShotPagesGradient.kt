// Debug only: the fill sheet on both sides and in the states the mockup does not draw, and the pages that show a gradient.
package com.wathemer.app.settings.previews

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.pages.BackgroundGradientNotes
import com.wathemer.app.settings.pages.ChatComposePage
import com.wathemer.app.settings.pages.ChatHeaderPage
import com.wathemer.app.settings.pages.HomeBottomNavPage
import com.wathemer.app.settings.pages.ChatIncomingPage
import com.wathemer.app.settings.pages.ChatOutgoingPage
import com.wathemer.app.settings.pages.ChatQuotePage
import com.wathemer.app.settings.pages.ChatBubbleShapesPage
import com.wathemer.app.settings.pages.ChatTicksPage
import com.wathemer.app.settings.pages.ChatTrayPage
import com.wathemer.app.settings.pages.ColoursPage
import com.wathemer.app.settings.pages.SelectionModePage
import com.wathemer.app.settings.pages.gradientSheetNotes
import com.wathemer.app.settings.pages.sheetNotes
import com.wathemer.app.settings.picker.FillKind
import com.wathemer.app.settings.picker.FillPick
import com.wathemer.app.settings.picker.FillPickerContent
import com.wathemer.app.settings.picker.rememberFillState
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.registry.Setting
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.PageHost
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.reseed
import com.wathemer.app.util.FillGradient

private const val TALL = "spec:width=412dp,height=1400dp,dpi=320"
private const val SHORT = "spec:width=360dp,height=640dp,dpi=320"
private const val LARGE_FONT = "spec:width=412dp,height=1000dp,dpi=320"

private val ChatStack = listOf(Screen.CategoryList, Screen.Chat)
private val BubblesStack = ChatStack + Screen.ChatBubbles
private val OutgoingStack = BubblesStack + Screen.ChatOutgoing
private val IncomingStack = BubblesStack + Screen.ChatIncoming

private const val PURPLE = 0xFF7B5CFF.toInt()
private const val PINK = 0xFFFF4F9A.toInt()
private const val TEAL = 0xFF00B09B.toInt()
private const val LIME = 0xFF96C93D.toInt()

// ── The sheet, over the page it opens from ──

// The mockup's own state: an outgoing bubble from purple to pink, corner to corner, on the first ready-made pair.
@Preview(name = "00 gradient sheet", widthDp = 412, heightDp = 1400, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_GradientSheet() = PreviewHost(OutgoingStack) {
    OverPage({ ChatOutgoingPage() }) { Sheet(FillPick(PURPLE, PINK, FillGradient.DIR_DOWN_RIGHT), FillKind.Outgoing, Setting.OUTGOING_BUBBLE_BACKGROUND, 1400.dp) }
}

// The To stop picked: its pill wears the ring and the square, rails and recents edit it.
@Preview(name = "00 gradient sheet to", widthDp = 412, heightDp = 1400, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_GradientSheetTo() = PreviewHost(OutgoingStack) {
    OverPage({ ChatOutgoingPage() }) {
        Sheet(FillPick(PURPLE, PINK, FillGradient.DIR_DOWN_RIGHT), FillKind.Outgoing, Setting.OUTGOING_BUBBLE_BACKGROUND, 1400.dp, editTo = true)
    }
}

// Fixed to the screen: the two bubbles are cut from one gradient, and its cell wears the ring.
@Preview(name = "00 gradient sheet fixed", widthDp = 412, heightDp = 1400, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_GradientSheetFixed() = PreviewHost(OutgoingStack) {
    OverPage({ ChatOutgoingPage() }) {
        Sheet(FillPick(PURPLE, PINK, FillGradient.DIR_DOWN, FillGradient.MODE_SCREEN), FillKind.Outgoing, Setting.OUTGOING_BUBBLE_BACKGROUND, 1400.dp)
    }
}

// An incoming bubble: the strip and the cells put the small corner on the other side.
@Preview(name = "00 gradient sheet incoming", widthDp = 412, heightDp = 1400, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_GradientSheetIncoming() = PreviewHost(IncomingStack) {
    OverPage({ ChatIncomingPage() }) {
        Sheet(FillPick(TEAL, LIME, FillGradient.DIR_RIGHT), FillKind.Incoming, Setting.INCOMING_BUBBLE_BACKGROUND, 1400.dp)
    }
}

// A fill that is not a bubble, with glass on: a bar in the strip, no behaviour cells, and the line that says what glass shows.
@Preview(name = "00 gradient sheet plain", widthDp = 412, heightDp = 1400, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_GradientSheetPlain() = PreviewHost(listOf(Screen.CategoryList, Screen.Homescreen, Screen.HomeBottomNav)) {
    OverPage({ HomeBottomNavPage() }) {
        Sheet(FillPick(0xFF1D2B64.toInt(), 0xFFF8CDDA.toInt(), FillGradient.DIR_DOWN_LEFT), FillKind.Plain, Setting.BOTTOMNAV_BAR_BACKGROUND, 1400.dp, Prefs.OVR_NAVBAR_BG)
    }
}

// The Solid side of a bubble sheet under glass with the glass tint switch off: the line says the colour needs it.
@Preview(name = "00 gradient sheet solid", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_GradientSheetSolid() = PreviewHost(OutgoingStack) {
    OverPage({ ChatOutgoingPage() }) { Sheet(FillPick(0xFF6B2228.toInt()), FillKind.Outgoing, Setting.OUTGOING_BUBBLE_BACKGROUND, 915.dp, Prefs.BUBBLE_RIGHT_BG) }
}

// The Background colour: its Gradient side says it replaces the wallpaper picture.
@Preview(name = "00 gradient sheet background", widthDp = 412, heightDp = 1400, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_GradientSheetBackground() = PreviewHost(listOf(Screen.CategoryList, Screen.GlobalColors)) {
    OverPage({ ColoursPage() }) {
        Sheet(
            FillPick(0xFF11998E.toInt(), 0xFF38EF7D.toInt(), FillGradient.DIR_DOWN),
            FillKind.Plain,
            Setting.COLOURS_BACKGROUND,
            1400.dp,
            Prefs.KEY_BACKGROUND,
            gradientNotes = BackgroundGradientNotes,
        )
    }
}

// Both stops see-through: the dots, the pill and the compare halves draw the checkerboard.
@Preview(name = "00 gradient sheet translucent", widthDp = 412, heightDp = 1400, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_GradientSheetTranslucent() = PreviewHost(OutgoingStack) {
    OverPage({ ChatOutgoingPage() }) {
        Sheet(FillPick(0x807B5CFF.toInt(), 0x00FF4F9A, FillGradient.DIR_RIGHT), FillKind.Outgoing, Setting.OUTGOING_BUBBLE_BACKGROUND, 1400.dp)
    }
}

// A short screen: the sheet's cap applies, the body scrolls and Cancel and Apply stay in view below it.
@Preview(name = "00 gradient sheet short", widthDp = 360, heightDp = 640, device = SHORT, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_GradientSheetShort() = PreviewHost(OutgoingStack) {
    OverPage({ ChatOutgoingPage() }) { Sheet(FillPick(PURPLE, PINK, FillGradient.DIR_DOWN_RIGHT), FillKind.Outgoing, Setting.OUTGOING_BUBBLE_BACKGROUND, 640.dp) }
}

// A large font: the text grows with the font, the strip keeps its size, the body scrolls and the buttons stay.
@Preview(name = "00 gradient sheet large font", widthDp = 412, heightDp = 1000, fontScale = 1.8f, device = LARGE_FONT, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_GradientSheetLargeFont() = PreviewHost(OutgoingStack) {
    OverPage({ ChatOutgoingPage() }) { Sheet(FillPick(PURPLE, PINK, FillGradient.DIR_DOWN_RIGHT), FillKind.Outgoing, Setting.OUTGOING_BUBBLE_BACKGROUND, 1000.dp) }
}

// ── The pages, with a gradient set ──

// The Outgoing page: the swatch is the gradient, the card shows it inside each bubble, and the glass line says the tint switch is off.
@Preview(name = "00 gradient outgoing", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_GradientOutgoing() = PreviewHost(OutgoingStack) {
    val host = LocalPageHost.current
    remember { host.setFill(Prefs.BUBBLE_RIGHT_BG, PURPLE, PINK, FillGradient.DIR_DOWN_RIGHT) }
    ChatOutgoingPage()
}

// The same gradient fixed to the screen: the card cuts the four bubbles from one gradient over the chat area.
@Preview(name = "00 gradient outgoing fixed", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_GradientOutgoingFixed() = PreviewHost(OutgoingStack) {
    val host = LocalPageHost.current
    remember {
        host.setFill(Prefs.BUBBLE_RIGHT_BG, PURPLE, PINK, FillGradient.DIR_DOWN, FillGradient.MODE_SCREEN)
        host.setFill(Prefs.BUBBLE_LEFT_BG, TEAL, LIME, FillGradient.DIR_DOWN, FillGradient.MODE_SCREEN)
    }
    ChatOutgoingPage()
}

// The glass tint switch on: the other wording, and a gradient on the incoming side.
@Preview(name = "00 gradient incoming tint", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_GradientIncomingTint() = PreviewHost(IncomingStack) {
    val host = LocalPageHost.current
    remember {
        host.prefs.glassBubbleTint = true
        host.setFill(Prefs.BUBBLE_LEFT_BG, TEAL, LIME, FillGradient.DIR_RIGHT)
    }
    ChatIncomingPage()
}

// No glass: the pages carry no line about it.
@Preview(name = "00 gradient outgoing no glass", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_GradientOutgoingNoGlass() = PreviewHost(OutgoingStack) {
    val host = LocalPageHost.current
    remember {
        host.prefs.glassEnabled = false
        host.setFill(Prefs.BUBBLE_RIGHT_BG, PURPLE, PINK, FillGradient.DIR_DOWN_RIGHT)
    }
    ChatOutgoingPage()
}

// Every Home fill on the Colours page's card, with the wallpaper off so the status bar shows: header, search, chat rows, buttons, tab bar, its pill and the unread badges.
@Preview(name = "00 gradient home", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_GradientHome() = PreviewHost(listOf(Screen.CategoryList, Screen.GlobalColors)) {
    val host = LocalPageHost.current
    remember {
        host.prefs.systemBarsEnabled = true
        host.prefs.wallpaperEnabled = false
        host.setFill(Prefs.OVR_STATUS_BAR_BG, 0xFF232526.toInt(), 0xFF5A5F63.toInt(), FillGradient.DIR_RIGHT)
        host.setFill(Prefs.OVR_TOOLBAR_BG, 0xFF1D2B64.toInt(), 0xFFF8CDDA.toInt(), FillGradient.DIR_RIGHT)
        host.setFill(Prefs.OVR_SEARCH_BAR_BG, 0xFF2193B0.toInt(), 0xFF6DD5ED.toInt(), FillGradient.DIR_DOWN)
        host.setFill(Prefs.OVR_SEARCH_INNER_BG, 0xFF232526.toInt(), 0xFF5A5F63.toInt(), FillGradient.DIR_RIGHT)
        host.setFill(Prefs.OVR_CHATLIST_BG, 0xFF0B141A.toInt(), 0xFF1D2B64.toInt(), FillGradient.DIR_DOWN_RIGHT)
        host.setFill(Prefs.OVR_FAB_BG, PURPLE, PINK, FillGradient.DIR_DOWN_RIGHT)
        host.setFill(Prefs.OVR_MINI_FAB_BG, TEAL, LIME, FillGradient.DIR_DOWN)
        host.setFill(Prefs.OVR_NAVBAR_BG, 0xFF232526.toInt(), 0xFF5A5F63.toInt(), FillGradient.DIR_DOWN)
        host.setFill(Prefs.OVR_TAB_ACTIVE_PILL, 0xFFEE0979.toInt(), 0xFFFF6A00.toInt(), FillGradient.DIR_RIGHT)
        host.setFill(Prefs.KEY_UNREAD_ACCENT, 0xFFFF7E5F.toInt(), 0xFFFEB47B.toInt(), FillGradient.DIR_DOWN_RIGHT)
    }
    ColoursPage()
}

// The compose bar and the send button.
@Preview(name = "00 gradient compose", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_GradientCompose() = PreviewHost(ChatStack + Screen.ChatCompose) {
    val host = LocalPageHost.current
    remember {
        host.setFill(Prefs.COMPOSE_BAR_BG, 0xFF232526.toInt(), 0xFF5A5F63.toInt(), FillGradient.DIR_RIGHT)
        host.setFill(Prefs.COMPOSE_SEND_BG, PURPLE, PINK, FillGradient.DIR_DOWN_RIGHT)
        host.setFill(Prefs.CHAT_TOOLBAR_BG, 0xFF1D2B64.toInt(), 0xFFF8CDDA.toInt(), FillGradient.DIR_RIGHT)
    }
    ChatComposePage()
}

// The chat header: its own fill, and with none it takes the home toolbar's.
@Preview(name = "00 gradient chat header", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_GradientChatHeader() = PreviewHost(ChatStack + Screen.ChatHeader) {
    val host = LocalPageHost.current
    remember { host.setFill(Prefs.OVR_TOOLBAR_BG, 0xFF1D2B64.toInt(), 0xFFF8CDDA.toInt(), FillGradient.DIR_RIGHT) }
    ChatHeaderPage()
}

// The quote background inside two bubbles that carry gradients of their own.
@Preview(name = "00 gradient quote", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_GradientQuote() = PreviewHost(ChatStack + Screen.ChatQuote) {
    val host = LocalPageHost.current
    remember {
        host.setFill(Prefs.QUOTE_BG_COLOR, 0xFF232526.toInt(), 0xFF5A5F63.toInt(), FillGradient.DIR_RIGHT)
        host.setFill(Prefs.BUBBLE_RIGHT_BG, PURPLE, PINK, FillGradient.DIR_DOWN_RIGHT)
    }
    ChatQuotePage()
}

// The tray's panel and its tab bar.
@Preview(name = "00 gradient tray", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_GradientTray() = PreviewHost(ChatStack + Screen.ChatTray) {
    val host = LocalPageHost.current
    remember {
        host.prefs.glassEnabled = false
        host.setFill(Prefs.TRAY_BG, 0xFF232526.toInt(), 0xFF5A5F63.toInt(), FillGradient.DIR_DOWN)
        host.setFill(Prefs.TRAY_HEADER_BG, 0xFF2193B0.toInt(), 0xFF6DD5ED.toInt(), FillGradient.DIR_RIGHT)
    }
    ChatTrayPage()
}

// The selection bar.
@Preview(name = "00 gradient selection", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_GradientSelection() = PreviewHost(listOf(Screen.CategoryList, Screen.GlobalColors, Screen.GlobalColorsToolbar)) {
    val host = LocalPageHost.current
    remember { host.setFill(Prefs.OVR_ACTION_MODE_BG, 0xFF11998E.toInt(), 0xFF38EF7D.toInt(), FillGradient.DIR_RIGHT) }
    SelectionModePage()
}

// The Bubble shape page: a mask style tinted by the gradient, in the card and in the cells; colour artwork stays untinted.
@Preview(name = "00 gradient bubble shape", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_GradientBubbleShape() = PreviewHost(BubblesStack + Screen.ChatBubbleShapes) {
    val host = LocalPageHost.current
    remember {
        host.prefs.setOverride(Prefs.BUBBLE_STYLE_INCOMING, 3)
        host.setFill(Prefs.BUBBLE_LEFT_BG, TEAL, LIME, FillGradient.DIR_RIGHT)
    }
    ChatBubbleShapesPage(openAtSelection = false)
}

// The tick preview's three outgoing bubbles share the gradient.
@Preview(name = "00 gradient ticks", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_GradientTicks() = PreviewHost(ChatStack + Screen.ChatTicks) {
    val host = LocalPageHost.current
    remember { host.setFill(Prefs.BUBBLE_RIGHT_BG, PURPLE, PINK, FillGradient.DIR_DOWN_RIGHT) }
    ChatTicksPage()
}

// ── Helpers ──

/** Writes a fill the way a sheet's Apply does, then rebuilds the snapshot every preview reads. */
private fun PageHost.setFill(key: String, from: Int, to: Int, dir: Int, mode: Int = FillGradient.MODE_INSIDE) {
    prefs.applyFill(key, from, to, dir, mode)
    snapshot.reseed(prefs)
}

/** The sheet over the page it opens from, dimmed as its window dims it. */
@Composable
private fun OverPage(page: @Composable () -> Unit, sheet: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxSize()) {
        page()
        Box(Modifier.fillMaxSize().background(TonalColors.Scrim))
        sheet()
    }
}

/** The sheet's content on the surface the bottom sheet window draws, capped as the window caps it on a screen [screenHeight] tall. */
@Composable
private fun BoxScope.Sheet(
    pick: FillPick,
    kind: FillKind,
    setting: Setting,
    screenHeight: Dp,
    key: String = if (kind == FillKind.Incoming) Prefs.BUBBLE_LEFT_BG else Prefs.BUBBLE_RIGHT_BG,
    editTo: Boolean = false,
    gradientNotes: List<String>? = null,
) {
    val host = LocalPageHost.current
    val state = rememberFillState(pick)
    remember(state) { if (editTo) state.edit(true) }
    Column(
        Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = TonalDims.SheetRadius, topEnd = TonalDims.SheetRadius))
            .background(TonalColors.Raised),
    ) {
        FillPickerContent(
            title = setting.title,
            state = state,
            initial = pick,
            recents = host.prefs.recents,
            kind = kind,
            onHex = {},
            onApply = {},
            onCancel = {},
            modifier = Modifier.heightIn(max = screenHeight * TonalDims.SheetMaxFraction),
            notes = sheetNotes(host.prefs, key),
            gradientNotes = gradientNotes ?: gradientSheetNotes(host.prefs, key),
        )
    }
}
