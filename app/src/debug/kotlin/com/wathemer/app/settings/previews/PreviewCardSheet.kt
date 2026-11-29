// Debug only: every mock the settings pages preview, drawn in its preview card at the size a page gives it.
package com.wathemer.app.settings.previews

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wathemer.app.settings.preview.LocalThemeSnapshot
import com.wathemer.app.settings.preview.WaPreview
import com.wathemer.app.settings.preview.WaPreviewKind
import com.wathemer.app.settings.tonal.PreviewCard
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.designHeightOf

private const val SHEET_HEIGHT = 2000

@Preview(
    name = "00 preview cards",
    widthDp = 412,
    heightDp = SHEET_HEIGHT,
    device = "spec:width=412dp,height=${SHEET_HEIGHT}dp,dpi=320",
    showBackground = true,
    backgroundColor = 0xFF0A0A0A,
)
@Composable
fun Shot00_PreviewCard() = PreviewHost { CardSheet() }

private val caption = TextStyle(fontSize = 9.sp, color = TonalColors.Muted)

private val scopes = listOf(
    "chat bubbles" to WaPreviewKind.ChatBubbles,
    "chat header" to WaPreviewKind.ChatHeader,
    "chat input bar" to WaPreviewKind.ChatInputBar,
    "chat quote" to WaPreviewKind.ChatQuote,
    "chat misc" to WaPreviewKind.ChatMisc,
    "chat tray" to WaPreviewKind.ChatTray,
    "selection" to WaPreviewKind.Selection,
)

@Composable
private fun CardSheet() {
    Column(
        Modifier
            .fillMaxSize()
            .background(TonalColors.Bg)
            .padding(horizontal = TonalDims.PageSide, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Cell("home, the root's card", TonalDims.PreviewRoot, WaPreviewKind.HomeFull)
        Cell("home, a page's card", TonalDims.PreviewPage, WaPreviewKind.HomeFull)
        for ((name, kind) in scopes) Cell(name, TonalDims.PreviewPage, kind)
    }
}

@Composable
private fun Cell(label: String, height: Dp, kind: WaPreviewKind) {
    val snap = LocalThemeSnapshot.current
    Text("$label, design ${designHeightOf(kind).value.toInt()}", style = caption)
    PreviewCard(height, Color(snap.value.background), designHeightOf(kind)) { WaPreview(kind, snap.value) }
}
