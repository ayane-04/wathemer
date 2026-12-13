// Debug only: the icon guide with its folded picture cards and import report, the folded icon list and its search, and both through the real root; the renderer has no WhatsApp, so every row shows its placeholder.
package com.wathemer.app.settings.previews

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.tooling.preview.Preview
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.pages.ExtrasIconGuidePage
import com.wathemer.app.settings.pages.ExtrasIconListPage
import com.wathemer.app.settings.pages.IconGuideContent
import com.wathemer.app.settings.pages.IconImportReportDialog
import com.wathemer.app.settings.pages.IconListContent
import com.wathemer.app.settings.pages.ShotArt
import com.wathemer.app.util.IconGuide
import com.wathemer.app.util.IconPackConvert

private val GuideStack = listOf(Screen.CategoryList, Screen.Extras, Screen.ExtrasIcons, Screen.ExtrasIconGuide)

private val ListStack = GuideStack + Screen.ExtrasIconList

// The renderer refuses a window over 3000 dp, so no preview here is taller.
private const val GUIDE_FULL = "spec:width=412dp,height=2700dp,dpi=320"

private const val GUIDE_OPEN = "spec:width=412dp,height=3000dp,dpi=320"

private const val GUIDE_OPEN_SHORT = "spec:width=412dp,height=2700dp,dpi=320"

private const val LIST_TALL = "spec:width=412dp,height=2400dp,dpi=320"

// The page as it opens: every picture folded to a card with its title and how many icons it numbers.
@Preview(name = "00 icon guide", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_IconGuide() = PreviewHost(GuideStack) { ExtrasIconGuidePage() }

// A window tall enough for the whole folded page: the steps, the rules, the buttons, every card and the row to the full list.
@Preview(name = "00 icon guide full", widthDp = 412, heightDp = 2700, device = GUIDE_FULL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_IconGuideFull() = PreviewHost(GuideStack) { ExtrasIconGuidePage() }

// A near-square picture open with its numbers: the discs the page draws sit on the grey dots that stand for the icons, and the legend rows wear the same discs.
@Preview(name = "00 icon guide open", widthDp = 412, heightDp = 3000, device = GUIDE_OPEN, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_IconGuideOpen() = PreviewHost(GuideStack) {
    IconGuideContent(onSaveTemplate = {}, onImport = {}, onCopy = {}, onSeeAll = {}, artOf = ::sampleArt, initialOpen = setOf("chats"))
}

// A wide short picture open: five discs along a strip, and the note about the selected look under its rows.
@Preview(name = "00 icon guide open wide", widthDp = 412, heightDp = 2700, device = GUIDE_OPEN_SHORT, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_IconGuideOpenWide() = PreviewHost(GuideStack) {
    IconGuideContent(onSaveTemplate = {}, onImport = {}, onCopy = {}, onSeeAll = {}, artOf = ::sampleArt, initialOpen = setOf("navbar"))
}

// A card open and the app without its picture: the legend alone, with the rows' shapes as they are with a picture.
@Preview(name = "00 icon guide open no picture", widthDp = 412, heightDp = 3000, device = GUIDE_OPEN, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_IconGuideOpenNoPicture() = PreviewHost(GuideStack) {
    IconGuideContent(onSaveTemplate = {}, onImport = {}, onCopy = {}, onSeeAll = {}, initialOpen = setOf("chat"))
}

// Two cards open at once, one with its picture and one without: opening a card leaves the others as they are.
@Preview(name = "00 icon guide two open", widthDp = 412, heightDp = 3000, device = GUIDE_OPEN, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_IconGuideTwoOpen() = PreviewHost(GuideStack) {
    IconGuideContent(
        onSaveTemplate = {},
        onImport = {},
        onCopy = {},
        onSeeAll = {},
        artOf = { shot -> if (shot.name == "navbar") sampleArt(shot) else null },
        initialOpen = setOf("navbar", "communities"),
    )
}

// The text at twice its size: the steps, the rules and the cards keep their shape, and the discs keep theirs.
@Preview(name = "00 icon guide large font", widthDp = 412, heightDp = 3000, fontScale = 2f, device = GUIDE_OPEN, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_IconGuideLargeFont() = PreviewHost(GuideStack) {
    IconGuideContent(onSaveTemplate = {}, onImport = {}, onCopy = {}, onSeeAll = {}, artOf = ::sampleArt, initialOpen = setOf("navbar"))
}

// A dark picture of the shot's own shape with a grey dot under each mark, so the discs can be seen to sit on their marks.
private fun sampleArt(shot: IconGuide.Shot): ShotArt {
    val width = 1080
    val ratio = when (shot.name) {
        "navbar" -> 1080f / 220f
        "chats" -> 1080f / 1000f
        "chat" -> 1080f / 1500f
        else -> 1080f / 900f
    }
    val height = (width / ratio).toInt()
    return ShotArt(ratio) {
        val bitmap = ImageBitmap(width, height)
        val canvas = Canvas(bitmap)
        val paint = Paint()
        paint.color = Color(0xFF111B21)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.color = Color(0xFF3B4A54)
        for (mark in shot.marks) canvas.drawCircle(Offset(mark.x * width, mark.y * height), 30f, paint)
        bitmap
    }
}

private val SampleReport = IconPackConvert.Report(
    used = 42,
    oneColour = 30,
    colour = 12,
    skipped = listOf(
        IconPackConvert.Skip("arrowback.png", IconPackConvert.Reason.NOT_AN_ICON_NAME, "back"),
        IconPackConvert.Skip("my icons/sunset.png", IconPackConvert.Reason.NOT_AN_ICON_NAME),
        IconPackConvert.Skip("camera.jpg", IconPackConvert.Reason.JPG),
        IconPackConvert.Skip("huge.png", IconPackConvert.Reason.TOO_BIG),
        IconPackConvert.Skip("broken.webp", IconPackConvert.Reason.UNREADABLE),
        IconPackConvert.Skip("search.svg", IconPackConvert.Reason.DUPLICATE, "search", folder = "dark"),
        IconPackConvert.Skip("notes.pdf", IconPackConvert.Reason.NOT_A_PICTURE),
        IconPackConvert.Skip("nav_chats_on.png", IconPackConvert.Reason.NEEDS_IDLE, "nav_chats"),
        IconPackConvert.Skip("menu.svg", IconPackConvert.Reason.SVG_UNSUPPORTED, detail = "paints with a gradient or pattern"),
        IconPackConvert.Skip("share.svg", IconPackConvert.Reason.SVG_UNSUPPORTED),
    ),
    empty = 0,
    warnings = listOf(
        IconPackConvert.Skip("home.png", IconPackConvert.Reason.OPAQUE),
        IconPackConvert.Skip("star.png", IconPackConvert.Reason.OPAQUE),
    ),
)

// A plain zip imported: how much was used, each file left out and why, each picture to look at, and the way to use the pack, in a window over the page.
@Preview(name = "00 icon guide report", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_IconGuideReport() = PreviewHost(GuideStack) {
    ExtrasIconGuidePage()
    IconImportReportDialog(IconGuide.reportLines("My icons", SampleReport), offerUse = true, onUse = {}, onDismiss = {})
}

// The same zip imported over a pack of the same name: the first line says Updated.
@Preview(name = "00 icon guide report updated", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_IconGuideReportUpdated() = PreviewHost(GuideStack) {
    ExtrasIconGuidePage()
    IconImportReportDialog(IconGuide.reportLines("My icons", SampleReport, replaced = true), offerUse = true, onUse = {}, onDismiss = {})
}

// Every picture used and none left out: the summary alone.
@Preview(name = "00 icon guide report clean", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_IconGuideReportClean() = PreviewHost(GuideStack) {
    ExtrasIconGuidePage()
    val clean = IconPackConvert.Report(used = 1, oneColour = 1, colour = 0, skipped = emptyList(), empty = 0)
    IconImportReportDialog(IconGuide.reportLines("My icons", clean), offerUse = true, onUse = {}, onDismiss = {})
}

// The pack is the one in use already: OK alone, and no line about choosing it.
@Preview(name = "00 icon guide report in use", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_IconGuideReportInUse() = PreviewHost(GuideStack) {
    ExtrasIconGuidePage()
    IconImportReportDialog(IconGuide.reportLines("My icons", SampleReport), offerUse = false, onUse = {}, onDismiss = {})
}

// A pack that brings its own pack.json: its one sentence in the same dialog.
@Preview(name = "00 icon guide imported", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_IconGuideImported() = PreviewHost(GuideStack) {
    ExtrasIconGuidePage()
    IconImportReportDialog(IconGuide.importLines("Candy", replaced = false, report = null, problems = emptyList()), offerUse = true, onUse = {}, onDismiss = {})
}

// The same over a pack of the same name, with a picture that would not read: Updated, then the first problem and how many more.
@Preview(name = "00 icon guide imported updated", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_IconGuideImportedUpdated() = PreviewHost(GuideStack) {
    ExtrasIconGuidePage()
    val problems = listOf("icons/star.png can't be read, so it stays WhatsApp's own.", "icons/heart.png can't be read, so it stays WhatsApp's own.")
    IconImportReportDialog(IconGuide.importLines("Candy", replaced = true, report = null, problems = problems), offerUse = true, onUse = {}, onDismiss = {})
}

// All twelve groups folded, as the page opens: each one's name and how many icons it holds.
@Preview(name = "00 icon list", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_IconList() = PreviewHost(ListStack) { ExtrasIconListPage() }

// The first and last groups open: their rows under a header whose chevron points down, the others still folded.
@Preview(name = "00 icon list open", widthDp = 412, heightDp = 2400, device = LIST_TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_IconListOpen() = PreviewHost(ListStack) { IconListContent(onCopy = {}, initialOpen = 0b1000_0000_0001) }

// A search opens every group it found something in and counts only the matches; the words are matched in the label, the file name and the description.
@Preview(name = "00 icon list search", widthDp = 412, heightDp = 1400, device = "spec:width=412dp,height=1400dp,dpi=320", showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_IconListSearch() = PreviewHost(ListStack) { IconListContent(onCopy = {}, initialQuery = "nav") }

// Nothing matches: the note alone under the field, and no group.
@Preview(name = "00 icon list none", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_IconListNone() = PreviewHost(ListStack) { IconListContent(onCopy = {}, initialQuery = "zzz") }

// The text at twice its size with the first group open: the header and the rows keep their shape.
@Preview(name = "00 icon list large font", widthDp = 412, heightDp = 1900, fontScale = 2f, device = "spec:width=412dp,height=1900dp,dpi=320", showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_IconListLargeFont() = PreviewHost(ListStack) { IconListContent(onCopy = {}, initialOpen = 0b1) }

@Preview(name = "00 routed ExtrasIconGuide", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_ExtrasIconGuide() = RootHost(Screen.ExtrasIconGuide)

@Preview(name = "00 routed ExtrasIconList", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_Routed_ExtrasIconList() = RootHost(Screen.ExtrasIconList)
