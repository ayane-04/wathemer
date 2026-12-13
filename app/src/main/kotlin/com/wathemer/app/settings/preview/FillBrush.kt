// Paints a fill the way the hooks do: the gradient across its box, or the solid colour when it has none.
package com.wathemer.app.settings.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import com.wathemer.app.util.FillGradient

/** From to To along the direction's axis, worked out for the size it is drawn at; the hooks use the same axis. */
internal fun FillGradient.brush(): Brush = object : ShaderBrush() {
    override fun createShader(size: Size): Shader {
        val axis = FillGradient.axis(dir, size.width, size.height)
        return LinearGradientShader(Offset(axis[0], axis[1]), Offset(axis[2], axis[3]), listOf(Color(from), Color(to)))
    }
}

/** [solid] as a background, or [gradient] across the same shape; it clips nothing, so content may overflow as it does under background. */
internal fun Modifier.fillBackground(gradient: FillGradient?, solid: Color, shape: Shape = RectangleShape): Modifier =
    if (gradient == null) background(solid, shape) else background(gradient.brush(), shape)

/** The box a fixed gradient spans in a mock: the chat area's content, as laid out. */
@Stable
internal class FixedFrame {
    var coordinates by mutableStateOf<LayoutCoordinates?>(null)
}

internal val LocalFixedFrame = compositionLocalOf<FixedFrame?> { null }

/** Hands [content] the modifier that makes its box the frame; the bubbles inside it read their place in it. */
@Composable
internal fun FixedFrameArea(content: @Composable (Modifier) -> Unit) {
    val frame = remember { FixedFrame() }
    CompositionLocalProvider(LocalFixedFrame provides frame) {
        content(Modifier.onGloballyPositioned { frame.coordinates = it })
    }
}

/** A Box that is the frame for the bubbles inside it. */
@Composable
internal fun FixedFrameBox(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    FixedFrameArea { frame -> Box(modifier.then(frame), content = content) }
}

/** A bubble's fill: its own gradient, or the frame's when it is fixed to the screen; until both are placed it draws its own. */
@Composable
internal fun Modifier.bubbleFill(gradient: FillGradient?, solid: Color, shape: Shape): Modifier {
    val frame = LocalFixedFrame.current
    if (gradient == null || gradient.mode != FillGradient.MODE_SCREEN || frame == null) return fillBackground(gradient, solid, shape)
    var own by remember { mutableStateOf<LayoutCoordinates?>(null) }
    return onGloballyPositioned { own = it }.drawBehind {
        val area = frame.coordinates
        val me = own
        val outline = shape.createOutline(size, layoutDirection, this)
        if (area == null || me == null || !area.isAttached || !me.isAttached) {
            drawOutline(outline, gradient.brush())
        } else {
            val origin = area.localPositionOf(me, Offset.Zero)
            val axis = FillGradient.axis(gradient.dir, area.size.width.toFloat(), area.size.height.toFloat())
            val start = Offset(axis[0], axis[1]) - origin
            val end = Offset(axis[2], axis[3]) - origin
            drawOutline(outline, Brush.linearGradient(listOf(Color(gradient.from), Color(gradient.to)), start, end))
        }
    }
}
