// Debug only: How to make an emoji set, the All emoji list and its search, the import's progress and report over the Emoji page, and both pages through the real root.
package com.wathemer.app.settings.previews

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.tooling.preview.Preview
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.pages.EmojiGuideContent
import com.wathemer.app.settings.pages.EmojiGuidePrep
import com.wathemer.app.settings.pages.EmojiImportProgressDialog
import com.wathemer.app.settings.pages.EmojiImportSession
import com.wathemer.app.settings.pages.EmojiListContent
import com.wathemer.app.settings.pages.EmojiSetSource
import com.wathemer.app.settings.pages.ExtrasEmojiPage
import com.wathemer.app.settings.pages.IconImportReportDialog
import com.wathemer.app.settings.pages.LocalEmojiSetSource
import com.wathemer.app.settings.pages.listedOf
import com.wathemer.app.settings.prefs.EmojiSetLibrary
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.registry.Setting
import com.wathemer.app.settings.tonal.SearchHighlight
import com.wathemer.app.util.EmojiGuide
import com.wathemer.app.util.EmojiGuideTable
import com.wathemer.app.util.EmojiSets

private val GuideStack = Screen.ExtrasEmojiGuide.chain
private val ListStack = Screen.ExtrasEmojiList.chain
private val EmojiPageStack = Screen.ExtrasEmoji.chain

// The renderer refuses a window past its height limit, so the tall previews stay under it.
private const val GUIDE_TALL = "spec:width=412dp,height=1500dp,dpi=320"
private const val LIST_TALL = "spec:width=412dp,height=2400dp,dpi=320"

/** The guide's figures, read here and not off the main thread, since a preview cannot wait for one. */
private fun counts(): EmojiGuidePrep.Counts = EmojiGuidePrep.prepare()

// ── How to make an emoji set ──

// As it opens from the Emoji page: the steps, the rules, the two buttons, the whole set's note and the row to the list.
@Preview(name = "00 emoji guide", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiGuide() = PreviewHost(GuideStack) { EmojiGuideContent(remember { counts() }, {}, {}, {}) }

@Preview(name = "00 emoji guide full", widthDp = 412, heightDp = 1500, device = GUIDE_TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiGuideFull() = PreviewHost(GuideStack) { EmojiGuideContent(remember { counts() }, {}, {}, {}) }

// Opened from search before the table was read: no note yet, and the row without its count.
@Preview(name = "00 emoji guide cold", widthDp = 412, heightDp = 1500, device = GUIDE_TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiGuideCold() = PreviewHost(GuideStack) { EmojiGuideContent(null, {}, {}, {}) }

// A tapped search result for its Save template: the page scrolls to the row and it flashes.
@Preview(name = "00 emoji guide hit", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiGuideHit() {
    PreviewHost(GuideStack) { EmojiGuideContent(remember { counts() }, {}, {}, {}) }
    remember { SearchHighlight.target.value = Setting.EMOJI_SAVE_TEMPLATE }
}

@Preview(name = "00 emoji guide large font", widthDp = 412, heightDp = 2400, fontScale = 2f, device = LIST_TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiGuideLargeFont() = PreviewHost(GuideStack) { EmojiGuideContent(remember { counts() }, {}, {}, {}) }

@Preview(name = "00 emoji guide short", widthDp = 360, heightDp = 640, device = "spec:width=360dp,height=640dp,dpi=320", showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiGuideShort() = PreviewHost(GuideStack) { EmojiGuideContent(remember { counts() }, {}, {}, {}) }

// ── All emoji ──

// Every section folded, as the page opens: the note, then Most used, WhatsApp's eight tabs and Other with their counts.
@Preview(name = "00 emoji list", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiList() = PreviewHost(ListStack) { EmojiListContent(onCopy = {}, initialListed = remember { listedOf("") }) }

// Smileys and People open, with the skin tones of the first emoji that has them open under its chip.
@Preview(name = "00 emoji list open", widthDp = 412, heightDp = 2400, device = LIST_TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiListOpen() = PreviewHost(ListStack) {
    val listed = remember { listedOf("") }
    val toned = remember { listed.sections.first { it.index == 1 }.rows.first { it.tones.isNotEmpty() }.entry.sequence }
    EmojiListContent(onCopy = {}, initialOpen = 0b10, initialTones = toned, initialListed = listed)
}

// Most used open: the hundred emoji people send most, first.
@Preview(name = "00 emoji list most used", widthDp = 412, heightDp = 2400, device = LIST_TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiListMostUsed() = PreviewHost(ListStack) { EmojiListContent(onCopy = {}, initialOpen = 0b1, initialListed = remember { listedOf("") }) }

// A word: every section that has a match opens, skin tones as rows of their own.
@Preview(name = "00 emoji list search", widthDp = 412, heightDp = 2400, device = LIST_TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiListSearch() = PreviewHost(ListStack) { EmojiListContent(onCopy = {}, initialQuery = "thumbs", initialListed = remember { listedOf("thumbs") }) }

// A pasted emoji finds itself and its skin tones.
@Preview(name = "00 emoji list pasted", widthDp = 412, heightDp = 1400, device = "spec:width=412dp,height=1400dp,dpi=320", showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiListPasted() {
    val thumbs = remember { EmojiGuideTable.entry("1f44d")!!.text }
    PreviewHost(ListStack) { EmojiListContent(onCopy = {}, initialQuery = thumbs, initialListed = remember { listedOf(thumbs) }) }
}

// A code point typed as a file name finds its emoji.
@Preview(name = "00 emoji list code point", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiListCodePoint() = PreviewHost(ListStack) { EmojiListContent(onCopy = {}, initialQuery = "1f602", initialListed = remember { listedOf("1f602") }) }

@Preview(name = "00 emoji list none", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiListNone() = PreviewHost(ListStack) { EmojiListContent(onCopy = {}, initialQuery = "zzz", initialListed = remember { listedOf("zzz") }) }

// Before the list has been read: the field and the note alone.
@Preview(name = "00 emoji list cold", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiListCold() = PreviewHost(ListStack) { EmojiListContent(onCopy = {}, initialQuery = "cold start") }

@Preview(name = "00 emoji list large font", widthDp = 412, heightDp = 2400, fontScale = 2f, device = LIST_TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiListLargeFont() = PreviewHost(ListStack) {
    val listed = remember { listedOf("") }
    val toned = remember { listed.sections.first { it.index == 1 }.rows.first { it.tones.isNotEmpty() }.entry.sequence }
    EmojiListContent(onCopy = {}, initialOpen = 0b10, initialTones = toned, initialListed = listed)
}

// ── The import's progress, over the Emoji page ──

/** The Emoji page with nothing kept, so the dialog is what the picture is about. */
private class NoSetsSource : EmojiSetSource {
    override fun list(context: Context, prefs: Prefs): List<EmojiSets.Imported> = emptyList()

    override fun strip(context: Context, entry: EmojiSets.Imported, width: Int, height: Int): Bitmap? = null

    override fun credits(context: Context, entry: EmojiSets.Imported): EmojiSetLibrary.Credits? = null
}

@Composable
private fun ProgressOverPage(running: EmojiImportSession.State.Running) = PreviewHost(EmojiPageStack) {
    CompositionLocalProvider(LocalEmojiSetSource provides NoSetsSource()) { ExtrasEmojiPage() }
    EmojiImportProgressDialog(running) {}
}

private const val WHOLE = 3836L

@Preview(name = "00 emoji import copying", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiImport_Copying() = ProgressOverPage(
    EmojiImportSession.State.Running(EmojiSetLibrary.Step.COPYING, EmojiGuide.PROGRESS_COPYING, 620L * 1024 * 1024, 1560L * 1024 * 1024),
)

// A provider that does not say how long the file is: the bar runs on its own.
@Preview(name = "00 emoji import copying unknown", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiImport_CopyingUnknown() = ProgressOverPage(
    EmojiImportSession.State.Running(EmojiSetLibrary.Step.COPYING, EmojiGuide.PROGRESS_COPYING, 620L * 1024 * 1024, 0),
)

@Preview(name = "00 emoji import making", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiImport_Making() = ProgressOverPage(
    EmojiImportSession.State.Running(EmojiSetLibrary.Step.MAKING, EmojiGuide.progressMaking(1234, WHOLE.toInt()), 1234, WHOLE),
)

// The set came out too big at first and is made again at the lower quality, counting from the start.
@Preview(name = "00 emoji import remaking", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiImport_Remaking() = ProgressOverPage(
    EmojiImportSession.State.Running(EmojiSetLibrary.Step.REMAKING, EmojiGuide.progressRemaking(87, WHOLE.toInt()), 87, WHOLE),
)

// Stop was tapped: it waits for the picture in hand, its button greyed.
@Preview(name = "00 emoji import stopping", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiImport_Stopping() = ProgressOverPage(
    EmojiImportSession.State.Running(EmojiSetLibrary.Step.MAKING, EmojiGuide.progressMaking(2210, WHOLE.toInt()), 2210, WHOLE, stopping = true),
)

// The set is being kept: Stop can change nothing now, so it is greyed.
@Preview(name = "00 emoji import checking", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiImport_Checking() = ProgressOverPage(
    EmojiImportSession.State.Running(EmojiSetLibrary.Step.CHECKING, EmojiGuide.PROGRESS_CHECKING, 0, 0, keeping = true),
)

// The count at twice the text size, on a short phone.
@Preview(name = "00 emoji import making large font", widthDp = 360, heightDp = 640, fontScale = 2f, device = "spec:width=360dp,height=640dp,dpi=320", showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiImport_MakingLargeFont() = ProgressOverPage(
    EmojiImportSession.State.Running(EmojiSetLibrary.Step.MAKING, EmojiGuide.progressMaking(1234, WHOLE.toInt()), 1234, WHOLE),
)

// ── The import report ──

private fun sampleReport(): EmojiGuide.Report {
    fun entry(seq: String) = EmojiGuideTable.entry(seq)
    return EmojiGuide.Report(
        used = 30,
        tonesLeftOut = 12,
        notShownYet = 1,
        soft = listOf("1f602.png", "2764.png", "1f44d.png"),
        glow = listOf("1f525.png"),
        opaque = listOf("white background.png"),
        skipped = listOf(
            EmojiGuide.Skip("happy face.png", EmojiGuide.Reason.NOT_AN_EMOJI_NAME),
            EmojiGuide.Skip("1f600-1f3fd.png", EmojiGuide.Reason.NO_TONES, entry = entry("1f600")),
            EmojiGuide.Skip("photo.jpg", EmojiGuide.Reason.JPG),
            EmojiGuide.Skip("heart.svg", EmojiGuide.Reason.SVG),
            EmojiGuide.Skip("1f602.png", EmojiGuide.Reason.DUPLICATE, folder = "old", entry = entry("1f602")),
        ),
    )
}

@Composable
private fun ReportOverPage(lines: List<String>, offerUse: Boolean) = PreviewHost(EmojiPageStack) {
    CompositionLocalProvider(LocalEmojiSetSource provides NoSetsSource()) { ExtrasEmojiPage() }
    val strip = remember { emojiStrip("my-pirates").asImageBitmap() }
    IconImportReportDialog(lines, offerUse, onUse = {}, onDismiss = {}, hint = EmojiGuide.REPORT_HINT, picture = strip)
}

// A zip of thirty pictures made into a set: the strip, what was made, what to look at, each file left out, and Use it.
@Preview(name = "00 emoji import report", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiImport_Report() = ReportOverPage(remember { EmojiGuide.reportLines("Pirates", sampleReport()) }, offerUse = true)

// The same zip again under the same name: Updated.
@Preview(name = "00 emoji import report updated", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiImport_ReportUpdated() = ReportOverPage(remember { EmojiGuide.reportLines("Pirates", sampleReport(), replaced = true) }, offerUse = true)

// The set replaced was the one in use: OK alone, and no line about choosing it.
@Preview(name = "00 emoji import report in use", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiImport_ReportInUse() = ReportOverPage(remember { EmojiGuide.reportLines("Pirates", sampleReport(), replaced = true) }, offerUse = false)

// Every picture used and none left out: the one line.
@Preview(name = "00 emoji import report clean", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiImport_ReportClean() = ReportOverPage(remember { EmojiGuide.reportLines("Pirates", EmojiGuide.Report(used = 158)) }, offerUse = true)

// A whole set that had to be saved at the lower quality, with thousands of SVG files said in one line.
@Preview(name = "00 emoji import report whole", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EmojiImport_ReportWhole() = ReportOverPage(
    remember {
        EmojiGuide.reportLines(
            "Plush",
            EmojiGuide.Report(used = 3834, lowerQuality = true, skipped = List(3812) { EmojiGuide.Skip("emoji $it.svg", EmojiGuide.Reason.SVG) }),
        )
    },
    offerUse = true,
)

// ── Through the real root ──

@Preview(name = "00 routed ExtrasEmojiGuide", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_ExtrasEmojiGuide() = RootHost(Screen.ExtrasEmojiGuide)

@Preview(name = "00 routed ExtrasEmojiList", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_ExtrasEmojiList() = RootHost(Screen.ExtrasEmojiList)
