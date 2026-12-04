// Debug only: the Theme from a photo page in both modes, over the fixture picture, and the states a first look would not reach.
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
import com.wathemer.app.settings.components.NoticeDialog
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.pages.CHOICE_COLOURS
import com.wathemer.app.settings.pages.CHOICE_DIM
import com.wathemer.app.settings.pages.CHOICE_GLASS
import com.wathemer.app.settings.pages.ChecksDialog
import com.wathemer.app.settings.pages.PhotoActions
import com.wathemer.app.settings.pages.PhotoRead
import com.wathemer.app.settings.pages.PhotoThemeContent
import com.wathemer.app.settings.pages.PhotoThemeRoute
import com.wathemer.app.settings.pages.PhotoView
import com.wathemer.app.settings.pages.SOURCE_PHOTO
import com.wathemer.app.settings.pages.SOURCE_SYSTEM
import com.wathemer.app.settings.pages.applyText
import com.wathemer.app.settings.photo.Dim
import com.wathemer.app.settings.photo.MaterialYouTable
import com.wathemer.app.settings.photo.PhotoAnalysis
import com.wathemer.app.settings.photo.PhotoInput
import com.wathemer.app.settings.photo.PhotoLook
import com.wathemer.app.settings.photo.PhotoStyle
import com.wathemer.app.settings.photo.PhotoThemeDoc
import com.wathemer.app.settings.photo.PhotoThemeDoc.Backdrop
import com.wathemer.app.settings.photo.Pixels
import com.wathemer.app.settings.prefs.ThemeLibrary
import com.wathemer.app.settings.preview.LocalPreviewWallpaper
import com.wathemer.app.settings.preview.ThemeSnapshot
import com.wathemer.app.settings.preview.snapshotFromPrefs
import com.wathemer.app.settings.tonal.LocalPageHost

private val PhotoStack = listOf(Screen.CategoryList, Screen.GlobalColors, Screen.ColoursPhoto)

private const val TALL = "spec:width=412dp,height=1500dp,dpi=320"
private const val SHORT = "spec:width=360dp,height=640dp,dpi=320"

// A dim that hides most of the picture, which is what brings the Wallpaper block in; the fixture's own dim decides nothing here.
private val Hiding = Dim(60, true)

// ── The real route ──

// Through the real root, as the routed shots open every screen.
@Preview(name = "00 photo routed root", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_PhotoRoutedRoot() = RootHost(Screen.ColoursPhoto)

// The route with its launchers and reads, nothing picked yet.
@Preview(name = "00 photo route", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_PhotoRoute() = PreviewHost(PhotoStack) { PhotoThemeRoute() }

// The Material You segment tapped through the semantics tree, as a finger would: the route reads the renderer's own palette.
@Preview(name = "00 photo route material you", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_PhotoRouteMaterialYou() = PreviewHost(PhotoStack) {
    TapRadio("Material You")
    PhotoThemeRoute()
}

// ── From a photo ──

@Preview(name = "00 photo idle", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_PhotoIdle() = PreviewHost(PhotoStack) { PhotoSample(PhotoRead.Idle, photoChosen = false) }

@Preview(name = "00 photo working", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_PhotoWorking() = PreviewHost(PhotoStack) { PhotoSample(PhotoRead.Working) }

@Preview(name = "00 photo failed", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_PhotoFailed() = PreviewHost(PhotoStack) { PhotoSample(PhotoRead.Failed) }

// The three looks of the fixture picture, as the page's own engine makes them.
@Preview(name = "00 photo looks", widthDp = 412, heightDp = 1500, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_PhotoLooks() = PreviewHost(PhotoStack) { PhotoSample(fixtureRead()) }

@Preview(name = "00 photo looks bold", widthDp = 412, heightDp = 1500, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_PhotoLooksBold() = PreviewHost(PhotoStack) { PhotoSample(fixtureRead(), style = PhotoStyle.Bold) }

@Preview(name = "00 photo looks material you", widthDp = 412, heightDp = 1500, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_PhotoLooksMaterialYou() = PreviewHost(PhotoStack) { PhotoSample(fixtureRead(), style = PhotoStyle.MaterialYou) }

// The preview card on the chat list, not the chat.
@Preview(name = "00 photo looks chat list", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_PhotoLooksChatList() = PreviewHost(PhotoStack) { PhotoSample(fixtureRead(), chatPreview = false) }

// A picture so bright that the text needs a dim that hides it: the Wallpaper block offers the three ways out.
@Preview(name = "00 photo wallpaper dim", widthDp = 412, heightDp = 1500, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_PhotoWallpaperDim() = PreviewHost(PhotoStack) { PhotoSample(fixtureRead(Hiding)) }

@Preview(name = "00 photo wallpaper glass", widthDp = 412, heightDp = 1500, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_PhotoWallpaperGlass() = PreviewHost(PhotoStack) { PhotoSample(fixtureRead(Hiding), backdropChoice = CHOICE_GLASS) }

@Preview(name = "00 photo wallpaper colours only", widthDp = 412, heightDp = 1500, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_PhotoWallpaperColoursOnly() = PreviewHost(PhotoStack) { PhotoSample(fixtureRead(Hiding), backdropChoice = CHOICE_COLOURS) }

// Even the most dim the page allows does not make the text readable.
@Preview(name = "00 photo wallpaper short of enough", widthDp = 412, heightDp = 1500, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_PhotoWallpaperShort() = PreviewHost(PhotoStack) { PhotoSample(fixtureRead(Dim(70, false))) }

// A picture with no colour: the note says why the theme is grey.
@Preview(name = "00 photo colourless", widthDp = 412, heightDp = 1500, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_PhotoColourless() = PreviewHost(PhotoStack) { PhotoSample(greyRead()) }

@Preview(name = "00 photo large font", widthDp = 412, heightDp = 1800, fontScale = 2f, device = "spec:width=412dp,height=1800dp,dpi=320", showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_PhotoLargeFont() = PreviewHost(PhotoStack) { PhotoSample(fixtureRead(Hiding)) }

// A short phone: the page scrolls and the preview keeps its place under the bar.
@Preview(name = "00 photo short", widthDp = 360, heightDp = 640, device = SHORT, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_PhotoShortPhone() = PreviewHost(PhotoStack) { PhotoSample(fixtureRead(Hiding)) }

// ── Material You ──

@Preview(name = "00 photo system", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_PhotoSystem() = PreviewHost(PhotoStack) { PhotoSample(PhotoRead.System(systemLook()), source = SOURCE_SYSTEM, photoChosen = false) }

// The phone's wallpaper stays and is too bright for these colours: the page says what to raise.
@Preview(name = "00 photo system bright", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_PhotoSystemBright() = PreviewHost(PhotoStack) {
    PhotoSample(PhotoRead.System(systemLook()), source = SOURCE_SYSTEM, photoChosen = false, raiseDimTo = 55)
}

@Preview(name = "00 photo system none", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_PhotoSystemNone() = PreviewHost(PhotoStack) { PhotoSample(PhotoRead.Failed, source = SOURCE_SYSTEM, photoChosen = false) }

@Preview(name = "00 photo system working", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_PhotoSystemWorking() = PreviewHost(PhotoStack) { PhotoSample(PhotoRead.Working, source = SOURCE_SYSTEM, photoChosen = false) }

@Preview(name = "00 photo system large font", widthDp = 412, heightDp = 915, fontScale = 2f, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_PhotoSystemLargeFont() = PreviewHost(PhotoStack) {
    PhotoSample(PhotoRead.System(systemLook()), source = SOURCE_SYSTEM, photoChosen = false, raiseDimTo = 55)
}

// ── The dialogs ──

// The thirteen pairs and the three surface gaps of the shown look, in the window the page opens.
@Preview(name = "00 photo checks", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_PhotoChecks() = PreviewHost(PhotoStack) {
    val read = fixtureRead()
    PhotoSample(read)
    (read as? PhotoRead.Photo)?.looks?.get(PhotoStyle.Accurate)?.let { ChecksDialog(it) {} }
}

@Preview(name = "00 photo checks short", widthDp = 360, heightDp = 640, device = SHORT, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_PhotoChecksShort() = PreviewHost(PhotoStack) {
    val read = fixtureRead()
    PhotoSample(read)
    (read as? PhotoRead.Photo)?.looks?.get(PhotoStyle.Accurate)?.let { ChecksDialog(it) {} }
}

// The confirm for a picture under Liquid Glass.
@Preview(name = "00 photo confirm", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_PhotoConfirm() = PreviewHost(PhotoStack) {
    val host = LocalPageHost.current
    val read = fixtureRead(Hiding)
    PhotoSample(read, backdropChoice = CHOICE_GLASS)
    val look = (read as? PhotoRead.Photo)?.looks?.get(PhotoStyle.Accurate)
    if (look != null) ConfirmDialog("Apply this theme?", applyText(host.prefs, look, Backdrop.Glass, look.dim?.underGlass ?: 0), "Apply", {}, {})
}

// The confirm for Material You, which leaves the wallpaper alone.
@Preview(name = "00 photo confirm system", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_PhotoConfirmSystem() = PreviewHost(PhotoStack) {
    val host = LocalPageHost.current
    val look = remember { systemLook() }
    PhotoSample(PhotoRead.System(look), source = SOURCE_SYSTEM, photoChosen = false)
    ConfirmDialog("Apply this theme?", applyText(host.prefs, look, Backdrop.Keep, 0), "Apply", {}, {})
}

@Preview(name = "00 photo notice", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_PhotoNotice() = PreviewHost(PhotoStack) {
    PhotoSample(fixtureRead())
    NoticeDialog(listOf("Liquid Glass turned off: this theme doesn't use it.")) {}
}

// ── Helpers ──

/** The page over finished values; nothing is read and no touch does anything. */
@Composable
private fun PhotoSample(
    read: PhotoRead,
    source: Int = SOURCE_PHOTO,
    style: PhotoStyle = PhotoStyle.Accurate,
    accent: Int = 0,
    backdropChoice: Int = CHOICE_DIM,
    photoChosen: Boolean = read is PhotoRead.Photo,
    raiseDimTo: Int? = null,
    chatPreview: Boolean = true,
) {
    val host = LocalPageHost.current
    val picture = LocalPreviewWallpaper.current?.asImageBitmap()
    val view = PhotoView(
        source = source,
        read = read,
        looks = (read as? PhotoRead.Photo)?.looks.orEmpty(),
        style = style,
        accent = accent,
        backdropChoice = backdropChoice,
        picture = if (photoChosen) picture else null,
        photoChosen = photoChosen,
        hasOwnWallpaper = true,
        raiseDimTo = raiseDimTo,
        chatPreview = chatPreview,
    )
    // The theme over the mock settings the way the route builds it, so the card shows the chosen look.
    val shown: ThemeSnapshot = remember(view.look, view.backdrop, view.dim) {
        val l = view.look
        if (l == null) {
            host.snapshot.value
        } else {
            val doc = PhotoThemeDoc.build(ThemeLibrary.capture(host.prefs, "Theme from a photo", false), l, "Theme from a photo", view.backdrop, view.dim, 0, 0L)
            ThemeLibrary.previewPrefs(host.prefs, doc, if (view.withPicture) MockState.WALLPAPER_PATH else null)?.let { snapshotFromPrefs(it) } ?: host.snapshot.value
        }
    }
    PhotoThemeContent(view, shown, PhotoActions())
}

private fun PhotoLook.withDim(dim: Dim?) = PhotoLook(label, seeds, colors, moved, pairs, separation, dim)

/** The page's own engine over the fixture picture, with [dim] standing in for the picture's own when given; Failed when the renderer cannot read the file. */
@Composable
private fun fixtureRead(dim: Dim? = null): PhotoRead {
    val bitmap = LocalPreviewWallpaper.current
    return remember(bitmap, dim) {
        val analysis = bitmap?.let { PhotoAnalysis.of(PhotoInput.of(it)) }
        if (analysis == null) {
            PhotoRead.Failed
        } else {
            PhotoRead.Photo(analysis, PhotoStyle.entries.associateWith { s -> analysis.look(s).let { l -> if (dim == null) l else l.withDim(dim) } })
        }
    }
}

/** A grey ramp, which has no colour for a seed. */
private fun greyRead(): PhotoRead {
    val w = 108
    val h = 240
    val grey = IntArray(w * h) { i ->
        val v = 40 + (i / w) * 160 / h
        (0xFF shl 24) or (v shl 16) or (v shl 8) or v
    }
    val analysis = PhotoAnalysis.of(Pixels(w, h, grey)) ?: return PhotoRead.Failed
    return PhotoRead.Photo(analysis, PhotoStyle.entries.associateWith { analysis.look(it) })
}

/** What a phone on Android's default blue would give: the dark roles of its scheme, and three of them as the chips. */
private fun systemLook(): PhotoLook {
    val roles = MaterialYouTable.tonalSpot(0xFF4285F4.toInt())
    return PhotoLook.of("Material You", listOf(roles.primary, roles.secondaryContainer, roles.tertiary), MaterialYouTable.fromRoles(roles))
}

/** Taps the radio button labelled [label] once the page has composed, through the semantics tree. */
@OptIn(InternalComposeUiApi::class)
@Composable
private fun TapRadio(label: String) {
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
