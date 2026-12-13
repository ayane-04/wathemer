// Debug only: the Extras > Emoji page and the store's Emoji tab and entry pages, over sample sets and pictures drawn on the spot.
package com.wathemer.app.settings.previews

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.tooling.preview.Preview
import com.wathemer.app.settings.nav.NavController
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.pages.EmojiCreditsDialog
import com.wathemer.app.settings.pages.EmojiSetSource
import com.wathemer.app.settings.pages.ExtrasEmojiPage
import com.wathemer.app.settings.pages.LocalEmojiSetSource
import com.wathemer.app.settings.pages.LocalStoreSource
import com.wathemer.app.settings.pages.StoreContent
import com.wathemer.app.settings.pages.StoreHave
import com.wathemer.app.settings.pages.TAB_EMOJI
import com.wathemer.app.settings.prefs.EmojiSetLibrary
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.registry.Setting
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.SearchHighlight
import com.wathemer.app.store.StoreEmoji
import com.wathemer.app.store.StoreItem
import com.wathemer.app.store.StoreSession
import com.wathemer.app.util.EmojiSets
import java.io.File

private val EmojiStack = Screen.ExtrasEmoji.chain
private val EmojiStoreStack = Screen.ThemeStoreEmoji.chain

private const val TALL = "spec:width=412dp,height=1400dp,dpi=320"
private const val STORE_TALL = "spec:width=412dp,height=1500dp,dpi=320"
private const val SHORT = "spec:width=360dp,height=640dp,dpi=320"

private val Twemoji = emojiOf("sample-twemoji")
private val OpenMoji = emojiOf("sample-openmoji")
private val Blobmoji = emojiOf("sample-blobmoji")
private val Noto = emojiOf("sample-noto")

/** The four sets kept here, with the stamps a library would have given them. */
private val KeptEmojiSets = listOf(Twemoji, OpenMoji, Blobmoji, Noto).mapIndexed { i, set -> importedEmoji(set, 1, 31 + i) }

private val SampleCredits = EmojiSetLibrary.Credits(
    name = "Twemoji",
    author = "WaThemer",
    licence = "CC-BY-4.0",
    notice = "Twemoji graphics by Twitter, Inc. and other contributors, maintained by jdecked, resized for WaThemer.",
    licenceText = "Creative Commons Attribution 4.0 International\n\nYou are free to share and adapt the material for any purpose, even commercially, " +
        "under these terms: you must give appropriate credit, provide a link to the licence and indicate if changes were made. " +
        "You may do so in any reasonable manner, but not in any way that suggests the licensor endorses you or your use.",
)

/** The sets the page lists, with a strip and credits drawn on the spot, so no render opens a file. */
private class SampleEmojiSource(private val sets: List<EmojiSets.Imported>) : EmojiSetSource {
    override fun list(context: Context, prefs: Prefs): List<EmojiSets.Imported> = sets

    override fun strip(context: Context, entry: EmojiSets.Imported, width: Int, height: Int): Bitmap? = emojiStrip(entry.id)

    override fun credits(context: Context, entry: EmojiSets.Imported): EmojiSetLibrary.Credits? = SampleCredits
}

@Composable
private fun EmojiPageSample(sets: List<EmojiSets.Imported>, chosen: String) {
    val host = LocalPageHost.current
    remember { host.prefs.emojiSet = chosen }
    CompositionLocalProvider(LocalEmojiSetSource provides SampleEmojiSource(sets)) { ExtrasEmojiPage() }
}

// ── Extras > Emoji ──

// Nothing got yet: WhatsApp is the only cell and Explore the only row.
@Preview(name = "00 emoji default", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Emoji_Default() = PreviewHost(EmojiStack) { EmojiPageSample(emptyList(), "") }

// Four sets kept and WhatsApp chosen: a strip each, no note and no Credits, and the list to take them out.
@Preview(name = "00 emoji sets", widthDp = 412, heightDp = 1400, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Emoji_Sets() = PreviewHost(EmojiStack) { EmojiPageSample(KeptEmojiSets, "") }

// Twemoji chosen: its ring and check, the WaEnhancer note and the Credits row.
@Preview(name = "00 emoji chosen", widthDp = 412, heightDp = 1400, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Emoji_Chosen() = PreviewHost(EmojiStack) { EmojiPageSample(KeptEmojiSets, Twemoji.id) }

// The stored choice names a set this phone does not keep, so WhatsApp wears the ring and no note shows.
@Preview(name = "00 emoji pending", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Emoji_Pending() = PreviewHost(EmojiStack) { EmojiPageSample(KeptEmojiSets.drop(1), Twemoji.id) }

@Preview(name = "00 emoji large font", widthDp = 412, heightDp = 1800, fontScale = 2f, device = "spec:width=412dp,height=1800dp,dpi=320", showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Emoji_LargeFont() = PreviewHost(EmojiStack) { EmojiPageSample(KeptEmojiSets, Twemoji.id) }

@Preview(name = "00 emoji short", widthDp = 360, heightDp = 640, device = SHORT, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Emoji_Short() = PreviewHost(EmojiStack) { EmojiPageSample(KeptEmojiSets, Twemoji.id) }

// A tapped search result for Emoji style: the page scrolls to the picker and it flashes.
@Preview(name = "00 emoji hit", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Emoji_Hit() {
    PreviewHost(EmojiStack) { EmojiPageSample(KeptEmojiSets, "") }
    remember { SearchHighlight.target.value = Setting.EMOJI_STYLE }
}

// The set's own notice and licence in the dialog Credits opens.
@Preview(name = "00 emoji credits", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Emoji_Credits() = PreviewHost(EmojiStack) { EmojiCreditsDialog(SampleCredits) {} }

// The page and the Extras row through the real root, over an empty library.
@Preview(name = "00 routed ExtrasEmoji", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_ExtrasEmoji() = RootHost(Screen.ExtrasEmoji)

// A stand-in file for each kept set, since the row names the chosen set only while its file can be read.
private fun keptEmojiRoot(): File {
    val root = File(System.getProperty("java.io.tmpdir"), "wt15/emoji-${System.nanoTime()}")
    for (set in KeptEmojiSets) {
        File(root, "files/${EmojiSets.DIR}/${set.file}").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(1))
        }
    }
    return root
}

// Twemoji chosen: the Extras row names it.
@Preview(name = "00 emoji extras row", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Emoji_ExtrasRow() = RootHost(
    remember { NavController(Screen.Extras.chain) },
    extra = mapOf(Prefs.KEY_EMOJI_SET to Twemoji.id, Prefs.KEY_EMOJI_SETS to EmojiSets.serializeImported(KeptEmojiSets)),
    dir = remember { keptEmojiRoot() },
)

// ── The store's Emoji tab ──

private fun emojiIndex(emojis: List<StoreEmoji> = SampleEmojiSets) = sampleIndex(emojis = emojis)

// The tab, the see-all page and the open entry are held here as the route holds them, so a tap in a preview moves as it would on a phone.
@Composable
private fun EmojiStoreSample(
    emojis: List<StoreEmoji> = SampleEmojiSets,
    tab: String? = TAB_EMOJI,
    seeAll: String? = null,
    open: StoreItem? = null,
    have: StoreHave = StoreHave(),
    downloads: Map<String, StoreSession.Download> = emptyMap(),
) {
    val view = remember(emojis) { sampleView(emojiIndex(emojis)) }
    val source = remember { SampleStoreSource() }
    var shownTab by remember { mutableStateOf(tab) }
    var shownSeeAll by remember { mutableStateOf(seeAll) }
    var shownOpen by remember { mutableStateOf(open) }
    CompositionLocalProvider(LocalStoreSource provides source) {
        StoreContent(
            view = view,
            index = view.loaded?.index,
            tab = shownTab,
            onTab = { shownTab = it; shownSeeAll = null },
            seeAll = shownSeeAll,
            onSeeAll = { shownSeeAll = it },
            open = shownOpen,
            onOpen = { shownOpen = it },
            have = have,
            downloads = downloads,
            onBack = { if (shownOpen != null) shownOpen = null else shownSeeAll = null },
            onRefresh = {},
            onGet = {},
            onApply = {},
            onCancel = {},
        )
    }
}

// Twemoji in use, Blobmoji a version behind the store, OpenMoji at 42% and Noto for a later app.
private val EmojiStates = SampleEmojiSets.map {
    when (it.id) {
        Blobmoji.id -> it.copy(version = 2)
        Noto.id -> it.copy(usable = false)
        else -> it
    }
}

private val EmojiStatesHave = StoreHave(
    emoji = listOf(importedEmoji(Twemoji, 1, 31), importedEmoji(Blobmoji, 1, 33)).associateBy { it.id },
    emojiInUse = Twemoji.id,
    emojiInUseName = Twemoji.name,
)

// As Explore opens it: In use says WhatsApp, and the four sets lie on one shelf.
@Preview(name = "00 emoji store tab", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiStore_Tab() = PreviewHost(EmojiStoreStack) { EmojiStoreSample() }

@Preview(name = "00 emoji store states", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiStore_States() = PreviewHost(EmojiStoreStack) {
    EmojiStoreSample(EmojiStates, have = EmojiStatesHave, downloads = mapOf(OpenMoji.key to runningAt(OpenMoji, 42)))
}

@Preview(name = "00 emoji store see all", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiStore_SeeAll() = PreviewHost(EmojiStoreStack) { EmojiStoreSample(seeAll = "sets") }

// The strip with a tab of its own: the themes' tabs, Wallpapers, Icon packs and then Emoji.
@Preview(name = "00 emoji store tab last", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiStore_TabStrip() = PreviewHost(EmojiStoreStack) { EmojiStoreSample(tab = null) }

// ── The store's Emoji entry page ──

// Not kept: the screenshots, the chips, the facts and Get pinned at the foot.
@Preview(name = "00 emoji store page get", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiStore_PageGet() = PreviewHost(EmojiStoreStack) { EmojiStoreSample(open = Twemoji) }

@Preview(name = "00 emoji store page tall", widthDp = 412, heightDp = 1500, device = STORE_TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiStore_PageTall() = PreviewHost(EmojiStoreStack) { EmojiStoreSample(open = Twemoji) }

// Kept and not chosen: Apply.
@Preview(name = "00 emoji store page apply", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiStore_PageApply() = PreviewHost(EmojiStoreStack) {
    EmojiStoreSample(open = OpenMoji, have = StoreHave(emoji = mapOf(OpenMoji.id to importedEmoji(OpenMoji, 1, 32))))
}

// The chosen set: In use, with nothing to tap.
@Preview(name = "00 emoji store page in use", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiStore_PageInUse() = PreviewHost(EmojiStoreStack) { EmojiStoreSample(open = Twemoji, have = EmojiStatesHave) }

// An older copy is kept: Update, and the version held under it.
@Preview(name = "00 emoji store page update", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiStore_PageUpdate() = PreviewHost(EmojiStoreStack) {
    EmojiStoreSample(EmojiStates, open = EmojiStates.first { it.id == Blobmoji.id }, have = EmojiStatesHave)
}

@Preview(name = "00 emoji store page downloading", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiStore_PageDownloading() = PreviewHost(EmojiStoreStack) {
    EmojiStoreSample(open = OpenMoji, downloads = mapOf(OpenMoji.key to runningAt(OpenMoji, 42)))
}

@Preview(name = "00 emoji store page too new", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiStore_PageTooNew() = PreviewHost(EmojiStoreStack) { EmojiStoreSample(EmojiStates, open = EmojiStates.first { it.id == Noto.id }) }

@Preview(name = "00 emoji store page large font", widthDp = 412, heightDp = 1500, fontScale = 2f, device = STORE_TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiStore_PageLargeFont() = PreviewHost(EmojiStoreStack) { EmojiStoreSample(open = Twemoji) }
