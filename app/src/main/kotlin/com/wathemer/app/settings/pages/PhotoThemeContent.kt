// The Theme from a photo page without its launchers and effects, so a preview can hand it finished values.
package com.wathemer.app.settings.pages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.Dp
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.photo.PhotoAnalysis
import com.wathemer.app.settings.photo.PhotoLook
import com.wathemer.app.settings.photo.PhotoStyle
import com.wathemer.app.settings.photo.PhotoThemeDoc
import com.wathemer.app.settings.photo.PhotoThemeDoc.Backdrop
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.preview.ThemeSnapshot
import com.wathemer.app.settings.preview.WaPreview
import com.wathemer.app.settings.preview.WaPreviewKind
import com.wathemer.app.settings.registry.Setting
import com.wathemer.app.settings.tonal.Glyph
import com.wathemer.app.settings.tonal.NoteRow
import com.wathemer.app.settings.tonal.PageScope
import com.wathemer.app.settings.tonal.PickCell
import com.wathemer.app.settings.tonal.PreviewCard
import com.wathemer.app.settings.tonal.SideSwitch
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalPage
import com.wathemer.app.settings.tonal.actionRow
import com.wathemer.app.settings.tonal.designHeightOf

internal const val SOURCE_PHOTO = 0
internal const val SOURCE_SYSTEM = 1

internal const val CHOICE_DIM = 0
internal const val CHOICE_GLASS = 1
internal const val CHOICE_COLOURS = 2

internal sealed interface PhotoRead {
    data object Idle : PhotoRead
    data object Working : PhotoRead
    data object Failed : PhotoRead
    class Photo(val analysis: PhotoAnalysis, val looks: Map<PhotoStyle, PhotoLook>) : PhotoRead
    class System(val look: PhotoLook) : PhotoRead
}

/** The page's state as plain values: what was read, which look is chosen, and what that makes of the wallpaper. */
internal class PhotoView(
    val source: Int,
    val read: PhotoRead,
    val looks: Map<PhotoStyle, PhotoLook>,
    val style: PhotoStyle,
    /** Which of the style's seeds is the accent. */
    val accent: Int,
    val backdropChoice: Int,
    val picture: ImageBitmap?,
    val photoChosen: Boolean,
    val hasOwnWallpaper: Boolean,
    /** The dim the phone's own wallpaper needs for the Material You colours when that is more than it has; null when none is owed. */
    val raiseDimTo: Int?,
    val chatPreview: Boolean,
) {
    /** What Apply would write; null until a look is read. */
    val look: PhotoLook? = when (read) {
        is PhotoRead.Photo -> looks[style]
        is PhotoRead.System -> read.look
        else -> null
    }

    /** Only a picture has a dim; when it would hide the picture the page offers glass or colours alone beside it. */
    fun backdropOf(l: PhotoLook?): Backdrop = when {
        source == SOURCE_SYSTEM -> Backdrop.Keep
        l?.dim?.hidesPicture != true -> Backdrop.Dim
        backdropChoice == CHOICE_GLASS -> Backdrop.Glass
        backdropChoice == CHOICE_COLOURS -> Backdrop.ColoursOnly
        else -> Backdrop.Dim
    }

    fun dimOf(l: PhotoLook?, backdrop: Backdrop): Int = when (backdrop) {
        Backdrop.Dim -> l?.dim?.percent ?: 0
        Backdrop.Glass -> l?.dim?.underGlass ?: 0
        else -> 0
    }

    val backdrop: Backdrop = backdropOf(look)
    val dim: Int = dimOf(look, backdrop)
    val withPicture: Boolean = backdrop == Backdrop.Dim || backdrop == Backdrop.Glass
}

/** What a touch on the page does; a preview leaves them all at doing nothing. */
internal class PhotoActions(
    val onSource: (Int) -> Unit = {},
    val onChoose: () -> Unit = {},
    val onUseMine: () -> Unit = {},
    val onStyle: (PhotoStyle) -> Unit = {},
    val onAccent: (Int) -> Unit = {},
    val onBackdrop: (Int) -> Unit = {},
    val onChatPreview: (Boolean) -> Unit = {},
    val onChecks: () -> Unit = {},
    val onApply: () -> Unit = {},
)

/** The page over [view]; [preview] is the phone's settings with the chosen look laid over them. */
@Composable
internal fun PhotoThemeContent(view: PhotoView, preview: ThemeSnapshot, act: PhotoActions) {
    val look = view.look
    TonalPage(Screen.ColoursPhoto) {
        pinned("top") {
            Column(verticalArrangement = Arrangement.spacedBy(TonalDims.BlockGap)) {
                val kind = if (view.chatPreview) WaPreviewKind.ChatBubbles else WaPreviewKind.HomeFull
                PreviewCard(TonalDims.PreviewPicker, Color(preview.background), designHeightOf(kind)) { WaPreview(kind, preview) }
                SideSwitch(listOf("Chat list", "Chat"), if (view.chatPreview) 1 else 0) { act.onChatPreview(it == 1) }
            }
        }
        block("source", listOf(Setting.PHOTO_MATERIAL_YOU)) {
            SideSwitch(listOf("From a photo", "Material You"), view.source, act.onSource)
        }
        if (view.source == SOURCE_PHOTO) photoSection(view, act) else systemSection(view)
        if (look != null) {
            group {
                actionRow(
                    "checks",
                    title = { "Readability" },
                    summary = { checksSummary(look) },
                    glyph = Glyph.Check,
                    onClick = act.onChecks,
                )
                actionRow("apply", title = { "Apply" }, glyph = Glyph.Colours, onClick = act.onApply)
            }
        }
    }
}

private fun PageScope.photoSection(view: PhotoView, act: PhotoActions) {
    group {
        actionRow(
            "choose",
            title = { if (view.photoChosen) "Choose another photo" else Setting.PHOTO_CHOOSE_A_PHOTO.title },
            glyph = Glyph.Wallpaper,
            setting = Setting.PHOTO_CHOOSE_A_PHOTO,
            onClick = act.onChoose,
        )
        if (view.hasOwnWallpaper) {
            actionRow(
                "mine",
                title = { Setting.PHOTO_USE_MY_WALLPAPER.title },
                glyph = Glyph.Wallpaper,
                setting = Setting.PHOTO_USE_MY_WALLPAPER,
                onClick = act.onUseMine,
            )
        }
    }
    when (val read = view.read) {
        PhotoRead.Idle -> Unit
        PhotoRead.Working -> note("working") { NoteRow("Reading the photo") }
        PhotoRead.Failed -> note("failed") { NoteRow("Couldn't read colours from that picture. Try another.") }
        is PhotoRead.System -> Unit
        is PhotoRead.Photo -> looksSection(view, act, read)
    }
}

private fun PageScope.looksSection(view: PhotoView, act: PhotoActions, read: PhotoRead.Photo) {
    heading("Style")
    cells("styles") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(TonalDims.GridGap)) {
            for (s in PhotoStyle.entries) {
                val l = view.looks[s]
                PickCell(
                    label = s.label,
                    selected = s == view.style,
                    onClick = { act.onStyle(s) },
                    modifier = Modifier.weight(1f),
                    artHeight = Dp.Unspecified,
                    labelLines = 2,
                ) {
                    if (l != null) {
                        val b = view.backdropOf(l)
                        LookCellArt(l, if (b == Backdrop.ColoursOnly) null else view.picture, view.dimOf(l, b))
                    }
                }
            }
        }
    }

    val seeds = read.analysis.seeds(view.style)
    if (seeds.isNotEmpty()) {
        heading("Accent")
        block("seeds") { SeedChips(seeds, view.accent, act.onAccent) }
    }
    if (read.analysis.colourless) {
        note("colourless") {
            NoteRow(
                if (view.style == PhotoStyle.MaterialYou) "This photo has almost no colour, so Material You uses Android's blue."
                else "This photo has almost no colour, so the theme is grey.",
            )
        }
    }

    val d = view.look?.dim
    if (d != null && d.hidesPicture) {
        heading("Wallpaper")
        block("backdrop") {
            Column(verticalArrangement = Arrangement.spacedBy(TonalDims.BlockGap)) {
                SideSwitch(listOf("Dim ${d.percent}%", "Liquid Glass", "Colours only"), view.backdropChoice, act.onBackdrop)
                if (!d.enough && view.backdropChoice == CHOICE_DIM) NoteRow("Even ${d.percent}% does not make the text readable over this picture.")
            }
        }
    }
}

private fun PageScope.systemSection(view: PhotoView) {
    when (val read = view.read) {
        is PhotoRead.System -> {
            block("seeds") { SeedChips(read.look.seeds, -1, null) }
            val need = view.raiseDimTo
            if (need != null) note("behind") { NoteRow("Your wallpaper is bright for these colours. Raise its dim to $need% on the Wallpaper page.") }
        }
        PhotoRead.Failed -> note("failed") { NoteRow("This phone has no Material You colours.") }
        else -> note("working") { NoteRow("Reading the colours") }
    }
}

/** How the thirteen pairs came out, and how many colours the solver had to move to get there. */
private fun checksSummary(look: PhotoLook): String {
    val pairs = look.pairs.size
    val moved = if (look.moved.isEmpty()) "" else ", ${look.moved.size} colours adjusted"
    return if (look.fails == 0) "All $pairs checks pass$moved" else "${look.fails} of $pairs checks fail$moved"
}

/** The confirm dialog's words: what is replaced, what stays, and the way back. */
internal fun applyText(prefs: Prefs, look: PhotoLook, backdrop: Backdrop, dim: Int): String = buildString {
    append(
        when (backdrop) {
            Backdrop.Dim -> "Replaces your colours and your wallpaper with this photo, dimmed $dim%."
            Backdrop.Glass -> "Replaces your colours and your wallpaper with this photo, dimmed $dim%, and turns Liquid Glass on."
            Backdrop.ColoursOnly -> "Replaces your colours and removes your wallpaper." + if (prefs.glassEnabled) " Liquid Glass turns off with it." else ""
            Backdrop.Keep -> "Replaces your colours. Your wallpaper and glass stay as they are."
        },
    )
    if (PhotoThemeDoc.dropsArtwork(prefs.getOverride(Prefs.BUBBLE_STYLE_INCOMING), prefs.getOverride(Prefs.BUBBLE_STYLE_OUTGOING))) {
        append(" Bubble artwork goes back to stock, because it ignores colours.")
    }
    if (look.fails > 0) append(" ${look.fails} readability checks still fail.")
    append(" You can undo it in Saved themes.")
}
