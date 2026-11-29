// The rounded card that shows a WhatsApp mock: the mock is laid out at a fixed design height and scaled to the card.
package com.wathemer.app.settings.tonal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.wathemer.app.settings.preview.WaPreviewKind

/** [background] is the user's background colour, so the bands beside a narrow mock blend into it. */
@Composable
fun PreviewCard(
    height: Dp = TonalDims.PreviewPage,
    background: Color,
    designHeight: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(TonalDims.PreviewRadius))
            .background(TonalColors.PreviewBg)
            .background(background)
            .drawWithContent {
                drawContent()
                val ring = TonalDims.RingWidth.toPx()
                drawRoundRect(
                    color = TonalColors.Line9,
                    topLeft = Offset(ring / 2f, ring / 2f),
                    size = Size(size.width - ring, size.height - ring),
                    cornerRadius = CornerRadius(TonalDims.PreviewRadius.toPx() - ring / 2f),
                    style = Stroke(ring),
                )
            }
            .clearAndSetSemantics {},
    ) {
        val scale = height / designHeight
        val designWidth = min(maxWidth / scale, TonalDims.PreviewMaxWidth)
        val density = LocalDensity.current
        // A fixed design size means the mock must not grow with the user's font size.
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 1f)) {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .requiredSize(designWidth, designHeight)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    },
            ) { content() }
        }
    }
}

/** The design height each mock needs so nothing is cut off: the smallest height with a little to spare. */
fun designHeightOf(kind: WaPreviewKind): Dp = when (kind) {
    WaPreviewKind.HomeFull, is WaPreviewKind.Home -> 330.dp
    WaPreviewKind.ChatBubbles -> 250.dp
    WaPreviewKind.ChatHeader -> 200.dp
    WaPreviewKind.ChatInputBar -> 210.dp
    WaPreviewKind.ChatQuote -> 310.dp
    WaPreviewKind.ChatMisc -> 370.dp
    WaPreviewKind.ChatTray -> 245.dp
    WaPreviewKind.Selection -> 240.dp
}
