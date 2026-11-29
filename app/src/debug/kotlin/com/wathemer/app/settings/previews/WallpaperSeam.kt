// Debug only: the wallpaper layers over the fixture picture, with and without the preview seam.
package com.wathemer.app.settings.previews

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wathemer.app.settings.preview.LocalPreviewWallpaper
import com.wathemer.app.settings.preview.LocalThemeSnapshot
import com.wathemer.app.settings.preview.WaPreview
import com.wathemer.app.settings.preview.WaPreviewKind
import com.wathemer.app.settings.preview.WallpaperThumbnail
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDims

private const val SHEET_HEIGHT = 1040

@Preview(
    name = "00 wallpaper seam",
    widthDp = 412,
    heightDp = SHEET_HEIGHT,
    device = "spec:width=412dp,height=${SHEET_HEIGHT}dp,dpi=320",
    showBackground = true,
    backgroundColor = 0xFF0A0A0A,
)
@Composable
fun Shot00_WallpaperSeam() = PreviewHost { SeamSheet() }

private val caption = TextStyle(fontSize = 10.sp, color = TonalColors.Muted)

@Composable
private fun SeamSheet() {
    val snap = LocalThemeSnapshot.current.value
    Column(
        Modifier
            .fillMaxSize()
            .background(TonalColors.Bg)
            .padding(horizontal = TonalDims.PageSide, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Panel("Chat bubbles, seam provided: the fixture picture", 300.dp) {
            WaPreview(WaPreviewKind.ChatBubbles, snap)
        }
        Panel("Chat bubbles, no seam: the renderer cannot decode the file, so the doodle", 300.dp) {
            WithoutSeam { WaPreview(WaPreviewKind.ChatBubbles, snap) }
        }
        Panel("Wallpaper thumbnail, seam provided", 180.dp) {
            WallpaperThumbnail(snap.wallpaperPath, snap.wallpaperStamp, snap.wallpaperDim, snap.wallpaperBlur)
        }
        Panel("Wallpaper thumbnail, no seam", 88.dp) {
            WithoutSeam { WallpaperThumbnail(snap.wallpaperPath, snap.wallpaperStamp, snap.wallpaperDim, snap.wallpaperBlur) }
        }
    }
}

@Composable
private fun Panel(label: String, height: Dp, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = caption, modifier = Modifier.padding(start = TonalDims.HeadingStart))
        Box(
            Modifier
                .fillMaxWidth()
                .height(height)
                .clip(RoundedCornerShape(TonalDims.PreviewRadius))
                .background(TonalColors.PreviewBg),
        ) { content() }
    }
}

@Composable
private fun WithoutSeam(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalPreviewWallpaper provides null) { content() }
}
