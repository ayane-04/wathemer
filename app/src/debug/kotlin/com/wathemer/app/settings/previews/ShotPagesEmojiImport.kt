// Debug only: the Extras > Emoji page with its Import emoji set and guide rows, and what an import says over the real root.
package com.wathemer.app.settings.previews

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import com.wathemer.app.settings.nav.NavController
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.pages.EmojiSetSource
import com.wathemer.app.settings.pages.ExtrasEmojiPage
import com.wathemer.app.settings.pages.LocalEmojiSetSource
import com.wathemer.app.settings.prefs.EmojiSetLibrary
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.registry.Setting
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.SearchHighlight
import com.wathemer.app.settings.tonal.rememberMessageHost
import com.wathemer.app.util.EmojiGuide
import com.wathemer.app.util.EmojiSets

private val ImportStack = Screen.ExtrasEmoji.chain

// A set the store gave and two picked from files; the list does not tell them apart, as on a phone.
private val FromStore = importedEmoji(emojiOf("sample-twemoji"), 1, 41)
private val Pirates = EmojiSets.Imported("my-pirates", "Pirates", 42)
private val Harbour = EmojiSets.Imported("personal-harbour", "Harbour", 43)

private val KeptWithPicks = listOf(FromStore, Pirates, Harbour)

/** The sets the page lists, with a strip drawn on the spot, so no render opens a file. */
private class PickedEmojiSource(private val sets: List<EmojiSets.Imported>) : EmojiSetSource {
    override fun list(context: Context, prefs: Prefs): List<EmojiSets.Imported> = sets

    override fun strip(context: Context, entry: EmojiSets.Imported, width: Int, height: Int): Bitmap? = emojiStrip(entry.id)

    override fun credits(context: Context, entry: EmojiSets.Imported): EmojiSetLibrary.Credits? = null
}

@Composable
private fun ImportPageSample(sets: List<EmojiSets.Imported>, chosen: String) {
    val host = LocalPageHost.current
    remember { host.prefs.emojiSet = chosen }
    CompositionLocalProvider(LocalEmojiSetSource provides PickedEmojiSource(sets)) { ExtrasEmojiPage() }
}

/** The real root over the Emoji page, saying [message] as the page does once an import is over. */
@Composable
private fun ImportSaid(message: String, chosen: String = "", restartPending: Boolean = false) {
    val messages = rememberMessageHost()
    LaunchedEffect(Unit) { messages.show(message, long = true) }
    CompositionLocalProvider(LocalEmojiSetSource provides PickedEmojiSource(KeptWithPicks)) {
        RootHost(
            remember { NavController(ImportStack) },
            restartPending = restartPending,
            messages = messages,
            extra = mapOf(Prefs.KEY_EMOJI_SET to chosen, Prefs.KEY_EMOJI_SETS to EmojiSets.serializeImported(KeptWithPicks)),
        )
    }
}

@Composable
private fun ImportSaid(result: EmojiSetLibrary.ImportResult, chosen: String = "", restartPending: Boolean = false) =
    ImportSaid(EmojiSetLibrary.importMessage(result), chosen, restartPending)

// ── The rows and the list they add to ──

// A store set and two picked sets kept, WhatsApp chosen: Import emoji set and the guide's row sit between Explore and the list.
@Preview(name = "00 emoji import row", widthDp = 412, heightDp = 1400, device = "spec:width=412dp,height=1400dp,dpi=320", showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiImport_Row() = PreviewHost(ImportStack) { ImportPageSample(KeptWithPicks, "") }

// A picked set chosen: its ring, the WaEnhancer note, and Credits under the guide's row.
@Preview(name = "00 emoji import chosen", widthDp = 412, heightDp = 1400, device = "spec:width=412dp,height=1400dp,dpi=320", showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiImport_Chosen() = PreviewHost(ImportStack) { ImportPageSample(KeptWithPicks, Pirates.id) }

// A tapped search result for Import emoji set: the page scrolls to the row and it flashes.
@Preview(name = "00 emoji import hit", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiImport_Hit() {
    PreviewHost(ImportStack) { ImportPageSample(KeptWithPicks, "") }
    remember { SearchHighlight.target.value = Setting.EMOJI_IMPORT_SET }
}

// A short phone at a large font, where the rows are below the picker and the page scrolls.
@Preview(name = "00 emoji import short", widthDp = 360, heightDp = 640, fontScale = 1.5f, device = "spec:width=360dp,height=640dp,dpi=320", showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiImport_Short() = PreviewHost(ImportStack) { ImportPageSample(KeptWithPicks, "") }

// ── What an import says, over the real root ──

@Preview(name = "00 emoji import added", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiImport_Added() = ImportSaid(EmojiSetLibrary.ImportResult.Done(Pirates, replaced = false))

// A picked set that was in use is replaced: the message and the restart bar under it.
@Preview(name = "00 emoji import updated", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiImport_Updated() = ImportSaid(EmojiSetLibrary.ImportResult.Done(Pirates, replaced = true), chosen = Pirates.id, restartPending = true)

// The file carries the id of a set the store gave, so it is refused and the store's set stays.
@Preview(name = "00 emoji import store set", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiImport_StoreSet() = ImportSaid(EmojiSetLibrary.ImportResult.Refused(EmojiSetLibrary.storeSetReason(FromStore.name)))

// A finished set the reader refuses: the reader's own words.
@Preview(name = "00 emoji import refused", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiImport_Refused() = ImportSaid(EmojiSetLibrary.ImportResult.Refused("That isn't an emoji set, or the file is damaged."))

@Preview(name = "00 emoji import full", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiImport_Full() = ImportSaid(EmojiSetLibrary.ImportResult.Full)

@Preview(name = "00 emoji import unreadable", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiImport_Unreadable() = ImportSaid(EmojiSetLibrary.ImportResult.Unreadable)

@Preview(name = "00 emoji import stopped", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiImport_Stopped() = ImportSaid(EmojiGuide.STOPPED)

// A file that is neither a set nor a zip, such as a photo.
@Preview(name = "00 emoji import not a set", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiImport_NotASet() = ImportSaid(EmojiGuide.NOT_A_SET)

@Preview(name = "00 emoji import no space", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiImport_NoSpace() = ImportSaid(EmojiGuide.noSpace(78L * 1024 * 1024))

// The longest refusal a zip of pictures can bring, to see how the message wraps.
@Preview(name = "00 emoji import nothing usable", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiImport_NothingUsable() = ImportSaid(
    EmojiGuide.refusal(
        EmojiGuide.Reason.entries.map { EmojiGuide.Skip("picture.png", it) },
        12,
    ),
)
