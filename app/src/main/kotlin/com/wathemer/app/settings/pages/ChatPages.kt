// The Chats pages: Chats, Bubbles, Incoming, Outgoing, Ticks, Input & compose bar, Header & toolbar, Quote & replies, Misc and the Emoji & sticker tray.
package com.wathemer.app.settings.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.ui.graphics.Color
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.prefs.BubbleStyles
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.prefs.TickStyles
import com.wathemer.app.settings.preview.ThemeSnapshot
import com.wathemer.app.settings.preview.WaPreview
import com.wathemer.app.settings.preview.WaPreviewKind
import com.wathemer.app.settings.registry.Setting
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.NoteRow
import com.wathemer.app.settings.tonal.PreviewCard
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalPage
import com.wathemer.app.settings.tonal.designHeightOf
import com.wathemer.app.settings.tonal.pageRow
import com.wathemer.app.settings.tonal.pickerRow
import com.wathemer.app.settings.tonal.rememberPref
import com.wathemer.app.settings.tonal.switchRow

// ── Chats ──

@Composable
fun ChatPage() {
    val host = LocalPageHost.current
    val snapshot = host.snapshot
    TonalPage(Screen.Chat, preview = { PagePreview(WaPreviewKind.ChatBubbles, snapshot) }) {
        group {
            pageRow(Screen.ChatBubbles, state = { shapeHint(snapshot.value) })
            pageRow(Screen.ChatTicks, state = { tickStyleName(snapshot.value) })
            pageRow(Screen.ChatCompose)
            pageRow(Screen.ChatHeader)
            pageRow(Screen.ChatQuote)
            pageRow(Screen.ChatMisc)
            pageRow(Screen.ChatTray)
        }
    }
}

// ── Bubbles, Incoming bubbles, Outgoing bubbles ──

@Composable
fun ChatBubblesPage() {
    val host = LocalPageHost.current
    val snapshot = host.snapshot
    val glassBubbles = rememberPref({ host.prefs.glassBubbles }, { host.prefs.glassBubbles = it })
    TonalPage(Screen.ChatBubbles, preview = { PagePreview(WaPreviewKind.ChatBubbles, snapshot) }) {
        group {
            // Acts only while Liquid Glass is on, so it greys out otherwise and keeps its stored choice.
            switchRow(
                Setting.BUBBLES_GLASS_FOR_BUBBLES,
                checked = { glassBubbles.value },
                onCheckedChange = { glassBubbles.set(it) },
                enabled = { host.prefs.glassEnabled },
            )
        }
        note("glassOff") { if (!host.prefs.glassEnabled) NoteRow("Needs Liquid Glass to be on.") }
        group {
            pageRow(Screen.ChatIncoming, glyph = false)
            pageRow(Screen.ChatOutgoing, glyph = false)
            pickerRow(Setting.BUBBLES_BUBBLE_SHAPE, value = { shapeHint(snapshot.value) }) { host.nav.push(Screen.ChatBubbleShapes) }
        }
    }
}

@Composable
fun ChatIncomingPage() {
    val host = LocalPageHost.current
    val prefs = host.prefs
    TonalPage(Screen.ChatIncoming, preview = { PagePreview(WaPreviewKind.ChatBubbles, host.snapshot) }) {
        group {
            colourRow(Setting.INCOMING_BUBBLE_BACKGROUND, Prefs.BUBBLE_LEFT_BG, prefs.background)
            colourRow(Setting.INCOMING_MESSAGE_TEXT, Prefs.BUBBLE_LEFT_TEXT, prefs.text)
            colourRow(Setting.INCOMING_TIMESTAMP, Prefs.BUBBLE_LEFT_DATE, prefs.text)
        }
        note("glass") { glassBubbleNote(prefs)?.let { NoteRow(it) } }
    }
}

@Composable
fun ChatOutgoingPage() {
    val host = LocalPageHost.current
    val prefs = host.prefs
    TonalPage(Screen.ChatOutgoing, preview = { PagePreview(WaPreviewKind.ChatBubbles, host.snapshot) }) {
        group {
            colourRow(Setting.OUTGOING_BUBBLE_BACKGROUND, Prefs.BUBBLE_RIGHT_BG, prefs.primary)
            colourRow(Setting.OUTGOING_MESSAGE_TEXT, Prefs.BUBBLE_RIGHT_TEXT, prefs.text)
            colourRow(Setting.OUTGOING_TIMESTAMP, Prefs.BUBBLE_RIGHT_DATE, prefs.text)
        }
        note("glass") { glassBubbleNote(prefs)?.let { NoteRow(it) } }
    }
}

// ── Ticks ──

@Composable
fun ChatTicksPage() {
    val host = LocalPageHost.current
    val prefs = host.prefs
    val snapshot = host.snapshot
    TonalPage(Screen.ChatTicks, preview = { TickPreviewCard(TonalDims.PreviewPage, snapshot) }) {
        group {
            pickerRow(Setting.TICKS_TICK_STYLE, value = { tickStyleName(snapshot.value) }) { host.nav.push(Screen.ChatTickStyles) }
            colourRow(Setting.TICKS_READ_TICK, Prefs.TICK_SEEN_COLOR, prefs.primary)
            colourRow(Setting.TICKS_DELIVERED_TICK, Prefs.TICK_UNSEEN_COLOR, prefs.text)
        }
        note("tickNote") { if (snapshot.value.tickStyle != 0) NoteRow("Tick colours only apply to stock ticks.") }
    }
}

// ── Input & compose bar, Header & toolbar, Quote & replies, Misc, Emoji & sticker tray ──

@Composable
fun ChatComposePage() {
    val host = LocalPageHost.current
    val prefs = host.prefs
    TonalPage(Screen.ChatCompose, preview = { PagePreview(WaPreviewKind.ChatInputBar, host.snapshot) }) {
        group {
            colourRow(Setting.COMPOSE_BAR_BACKGROUND, Prefs.COMPOSE_BAR_BG, prefs.background)
            colourRow(Setting.COMPOSE_ENTRY_TEXT, Prefs.COMPOSE_ENTRY_TEXT, prefs.text)
            colourRow(Setting.COMPOSE_SEND_BUTTON_BACKGROUND, Prefs.COMPOSE_SEND_BG, prefs.primary)
            colourRow(Setting.COMPOSE_MIC_SEND_ICON, Prefs.COMPOSE_SEND_ICON, prefs.text)
            colourRow(Setting.COMPOSE_ICON_COLOUR, Prefs.COMPOSE_ICON_TINT, prefs.text)
        }
    }
}

@Composable
fun ChatHeaderPage() {
    val host = LocalPageHost.current
    val prefs = host.prefs
    TonalPage(Screen.ChatHeader, preview = { PagePreview(WaPreviewKind.ChatHeader, host.snapshot) }) {
        group {
            colourRow(Setting.CHATHEADER_BAR_FILL, Prefs.CHAT_TOOLBAR_BG, prefs.background)
            colourRow(Setting.CHATHEADER_TITLE_TEXT, Prefs.CHAT_HEADER_TITLE, prefs.text)
            colourRow(Setting.CHATHEADER_SUBTITLE_TEXT, Prefs.CHAT_HEADER_SUBTITLE, prefs.text)
            colourRow(Setting.CHATHEADER_ACTION_ICONS, Prefs.CHAT_TOOLBAR_ICONS, prefs.text)
        }
    }
}

@Composable
fun ChatQuotePage() {
    val host = LocalPageHost.current
    val prefs = host.prefs
    TonalPage(Screen.ChatQuote, preview = { PagePreview(WaPreviewKind.ChatQuote, host.snapshot) }) {
        group {
            colourRow(Setting.QUOTES_QUOTE_BAR, Prefs.QUOTE_BAR_COLOR, prefs.primary)
            colourRow(Setting.QUOTES_QUOTE_BACKGROUND, Prefs.QUOTE_BG_COLOR, prefs.background)
            colourRow(Setting.QUOTES_QUOTE_TEXT, Prefs.QUOTE_TEXT_COLOR, prefs.text)
        }
    }
}

@Composable
fun ChatMiscPage() {
    val host = LocalPageHost.current
    val prefs = host.prefs
    val backdrop = rememberPref({ prefs.photoViewerBackdrop }, { prefs.photoViewerBackdrop = it })
    val plates = rememberPref({ prefs.barPlates }, { prefs.barPlates = it })
    TonalPage(Screen.ChatMisc, preview = { PagePreview(WaPreviewKind.ChatMisc, host.snapshot) }) {
        group {
            colourRow(Setting.MISC_FORWARDED_LABEL, Prefs.FORWARDED_LABEL_COLOR, prefs.text)
            colourRow(Setting.MISC_MEDIA_CAPTION, Prefs.MEDIA_CAPTION_COLOR, prefs.text)
            colourRow(Setting.MISC_LINK_COLOUR, Prefs.LINK_COLOR, prefs.primary)
        }
        // Its own card: it is about the photo viewer, not the chat's colours, and needs neither glass nor a wallpaper.
        group {
            switchRow(Setting.MISC_PHOTO_VIEWER_BACKDROP, checked = { backdrop.value }, onCheckedChange = { backdrop.set(it) })
        }
        // With glass the bars always take the glass capsule, so this one only speaks without it.
        group {
            switchRow(
                Setting.MISC_BAR_PLATES, checked = { plates.value }, onCheckedChange = { plates.set(it) },
                note = { if (prefs.glassEnabled) "Liquid Glass gives these bars its own capsule" else null },
                enabled = { !prefs.glassEnabled },
            )
        }
    }
}

@Composable
fun ChatTrayPage() {
    val host = LocalPageHost.current
    val prefs = host.prefs
    TonalPage(Screen.ChatTray, preview = { PagePreview(WaPreviewKind.ChatTray, host.snapshot) }) {
        note("glassNote") { if (prefs.glassEnabled) NoteRow("Not used while Liquid Glass is on.") }
        group {
            colourRow(Setting.TRAY_PANEL_BACKGROUND, Prefs.TRAY_BG, prefs.background)
            colourRow(Setting.TRAY_TAB_BAR, Prefs.TRAY_HEADER_BG, prefs.background)
            colourRow(Setting.TRAY_ICONS, Prefs.TRAY_ICON_TINT, prefs.text)
        }
    }
}

// ── What the rows on Chats and Bubbles say ──

internal fun shapeHint(snap: ThemeSnapshot): String =
    listOf(snap.bubbleStyleIncoming, snap.bubbleStyleOutgoing)
        .map { BubbleStyles.NAMES.getOrNull(it) ?: "Stock" }
        .let { (i, o) -> if (i == o) i else "$i · $o" }

internal fun tickStyleName(snap: ThemeSnapshot): String = TickStyles.NAMES.getOrNull(snap.tickStyle) ?: "Stock"

/** The live chat mock a page shows; the snapshot is read in here, so a pick repaints the card and not the page. */
@Composable
private fun PagePreview(kind: WaPreviewKind, snapshot: MutableState<ThemeSnapshot>) {
    PreviewCard(TonalDims.PreviewPage, Color(snapshot.value.background), designHeightOf(kind)) {
        WaPreview(kind, snapshot.value)
    }
}
