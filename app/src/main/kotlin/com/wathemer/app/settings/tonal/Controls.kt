// The Tonal controls: switch, main switch bar, slider, preset tiles, side switch, picker cell, Global chip and reset button.
package com.wathemer.app.settings.tonal

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.isSpecified
import com.wathemer.app.settings.registry.Setting
import com.wathemer.app.settings.registry.SettingKind
import kotlin.math.roundToInt

// ── Switch ──

/** Every switch in the app is drawn through here, so the look changes in one body. */
@Composable
fun TonalSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        thumbContent = if (checked) CheckThumb else null,
        colors = SwitchDefaults.colors(
            checkedThumbColor = TonalColors.SwitchThumbOn,
            checkedTrackColor = TonalColors.Coral,
            checkedBorderColor = TonalColors.Coral,
            checkedIconColor = TonalColors.Coral,
            uncheckedThumbColor = TonalColors.Muted,
            uncheckedTrackColor = Color.Transparent,
            uncheckedBorderColor = TonalColors.Muted,
        ),
    )
}

private val CheckThumb: @Composable () -> Unit = {
    Icon(painterResource(Glyph.Check.res), contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize))
}

// ── Main switch bar ──

private val MainOn = TonalColors.CoralTonal.compositeOver(TonalColors.Bg)

/** The page's own on and off bar; it sits on the page background, so its tonal fill is composited once. */
@Composable
fun MainSwitchBar(setting: Setting, subtitle: String?, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val fill = animateColorAsState(
        targetValue = if (checked) MainOn else TonalColors.SwitchOff,
        animationSpec = tween(TonalDims.DimMillis, easing = TonalDims.Emphasized),
        label = "mainFill",
    )
    val flash = rememberFlash(LocalHighlight.current == setting)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = TonalDims.MainMin)
            .clip(RoundedCornerShape(TonalDims.MainRadius))
            .drawBehind { drawRect(lerp(FlashStart, fill.value, flash.value)) }
            .toggleable(value = checked, interactionSource = null, indication = TonalPress, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(start = TonalDims.MainPadStart, top = TonalDims.MainPadV, end = TonalDims.MainPadEnd, bottom = TonalDims.MainPadV),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TonalDims.MainGap),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TonalDims.MainTextGap)) {
            Text(setting.title, style = TonalType.MainTitle)
            if (subtitle != null) Text(subtitle, style = TonalType.MainSub)
        }
        TonalSwitch(checked, null)
    }
}

// ── Slider ──

/** [dragging] draws the value bubble as if a finger were on the handle, for previews. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TonalSlider(
    setting: Setting,
    value: Float,
    onValueChange: (Float) -> Unit,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    valueLabel: (Float) -> String,
    dragging: Boolean = false,
    enabled: Boolean = true,
) {
    val label = valueLabel(value)
    val interaction = remember { MutableInteractionSource() }
    val dragged by interaction.collectIsDraggedAsState()
    val pressed by interaction.collectIsPressedAsState()
    // Off draws in the on colours, so the dim alone says it, as a page whose switch is off does.
    val colors = SliderDefaults.colors(
        thumbColor = TonalColors.Coral,
        activeTrackColor = TonalColors.Coral,
        inactiveTrackColor = TonalColors.Track,
        disabledThumbColor = TonalColors.Coral,
        disabledActiveTrackColor = TonalColors.Coral,
        disabledInactiveTrackColor = TonalColors.Track,
    )
    // The handle is taller than the track and the tile pads for the track, so the handle's overhang comes off the paddings.
    val overhang = (TonalDims.SliderHandleHeight - TonalDims.SliderTrack) / 2
    Column(
        Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else TonalDims.DimmedAlpha)
            .padding(
                start = TonalDims.SliderPadH,
                top = TonalDims.SliderPadTop,
                end = TonalDims.SliderPadH,
                bottom = TonalDims.SliderPadBottom - overhang,
            ),
    ) {
        // The slider carries the name and the value for accessibility, so the visual pair is hidden from it.
        Row(Modifier.fillMaxWidth().padding(bottom = TonalDims.SliderTitleGap - overhang).clearAndSetSemantics {}) {
            Text(setting.title, style = TonalType.SliderTitle, modifier = Modifier.weight(1f).alignByBaseline())
            Text(label, style = TonalType.SliderValue, modifier = Modifier.padding(start = TonalDims.SliderTitleGap).alignByBaseline())
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier
                .fillMaxWidth()
                .requiredHeight(TonalDims.SliderHandleHeight)
                .semantics {
                    contentDescription = setting.title
                    stateDescription = label
                },
            enabled = enabled,
            colors = colors,
            interactionSource = interaction,
            steps = steps,
            thumb = { state -> Handle(state, interaction, colors, label, dragging || dragged || pressed) },
            track = { state ->
                SliderDefaults.Track(
                    sliderState = state,
                    modifier = Modifier.height(TonalDims.SliderTrack),
                    colors = colors,
                    drawStopIndicator = null,
                    drawTick = { _, _ -> },
                    thumbTrackGapSize = TonalDims.SliderGap,
                    trackInsideCornerSize = TonalDims.SliderTrackRadius,
                )
            },
            valueRange = range,
        )
    }
}

/** The handle with the value bubble above it; the bubble belongs to the handle's layout so the tile's clip never cuts it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Handle(state: SliderState, interaction: MutableInteractionSource, colors: SliderColors, label: String, show: Boolean) {
    val shown = animateFloatAsState(
        targetValue = if (show) 1f else 0f,
        animationSpec = tween(TonalDims.BubbleMillis, easing = TonalDims.Decelerate),
        label = "bubble",
    )
    val present by remember(shown) { derivedStateOf { shown.value > 0f } }
    val density = LocalDensity.current
    val rise = with(density) { TonalDims.BubbleRise.roundToPx() }
    val edge = with(density) { TonalDims.BubbleEdge.roundToPx() }
    Layout(
        content = {
            SliderDefaults.Thumb(interaction, colors = colors)
            if (present) SliderBubble(label, shown)
        },
    ) { measurables, constraints ->
        val thumb = measurables[0].measure(constraints)
        val bubble = measurables.getOrNull(1)?.measure(Constraints())
        layout(thumb.width, thumb.height) {
            thumb.place(0, 0)
            if (bubble != null) {
                // The slider places the handle; its plain-track position only decides how far the bubble steps in from an end.
                val track = constraints.maxWidth
                val fromStart = state.coercedValueAsFraction * (track - thumb.width) + thumb.width / 2f
                val centre = if (layoutDirection == LayoutDirection.Rtl) track - fromStart else fromStart
                val inside = centre.coerceAtLeast(edge.toFloat()).coerceAtMost((track - edge).toFloat())
                bubble.place((thumb.width / 2f + inside - centre - bubble.width / 2f).roundToInt(), -(rise + bubble.height))
            }
        }
    }
}

@Composable
private fun SliderBubble(label: String, shown: State<Float>) {
    Text(
        label,
        style = TonalType.Bubble,
        modifier = Modifier
            .graphicsLayer {
                val t = shown.value
                alpha = t
                val s = TonalDims.BubbleScaleFrom + (1f - TonalDims.BubbleScaleFrom) * t
                scaleX = s
                scaleY = s
                transformOrigin = TransformOrigin(0.5f, 1f)
            }
            .background(TonalColors.CoralDeep, RoundedCornerShape(TonalDims.BubbleRadius))
            .padding(horizontal = TonalDims.BubblePadH, vertical = TonalDims.BubblePadV)
            .clearAndSetSemantics {},
    )
}

/** One slider tile; the page keeps the value and the rounding, and [enabled] false dims it and takes no touch. */
fun GroupScope.sliderRow(
    setting: Setting,
    value: () -> Float,
    onValueChange: (Float) -> Unit,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    enabled: () -> Boolean = { true },
    valueLabel: (Float) -> String,
) {
    tile(setting, setting) { TonalSlider(setting, value(), onValueChange, range, steps, valueLabel, enabled = enabled()) }
}

// ── Preset tiles ──

/** What a preset tile draws: its name and the three colours; the colours page maps its presets to these. */
@Immutable
class PresetTile(val label: String, val primary: Int, val background: Int, val text: Int)

/** [selected] is the label of the preset in force; a search result for a preset flashes that tile's name bar. */
@Composable
fun PresetTiles(presets: List<PresetTile>, selected: String, onPick: (Int) -> Unit) {
    val hit = LocalHighlight.current?.takeIf { it.kind == SettingKind.Preset }?.title
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(TonalDims.PresetGap)) {
        presets.forEachIndexed { i, preset ->
            PresetTileView(preset, preset.label == selected, preset.label == hit, { onPick(i) }, Modifier.weight(1f))
        }
    }
}

@Composable
private fun PresetTileView(preset: PresetTile, selected: Boolean, hit: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val flash = rememberFlash(hit)
    Box(
        modifier
            .height(TonalDims.PresetHeight)
            .clip(RoundedCornerShape(TonalDims.PresetRadius))
            .background(TonalColors.Tile)
            .selectable(selected = selected, interactionSource = null, indication = TonalPress, role = Role.RadioButton, onClick = onClick)
            .then(if (selected) Modifier.ring(TonalColors.Coral, TonalDims.RingSelected, TonalDims.PresetRadius, over = true) else Modifier),
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.weight(1f).fillMaxWidth()) {
                Box(Modifier.weight(1f).fillMaxHeight().background(Color(preset.primary)))
                Box(Modifier.weight(1f).fillMaxHeight().background(Color(preset.background)))
                Box(Modifier.weight(1f).fillMaxHeight().background(Color(preset.text)))
            }
            Text(
                preset.label,
                style = TonalType.PresetName,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .drawBehind { drawRect(lerp(FlashStart, TonalColors.Tile, flash.value)) }
                    .padding(horizontal = TonalDims.PresetNamePadH, vertical = TonalDims.PresetNamePadV),
            )
        }
        if (selected) CheckBadge(Modifier.align(Alignment.TopEnd).padding(top = TonalDims.PresetBadgeInset, end = TonalDims.PresetBadgeInset))
    }
}

// ── Side switch and picker cell ──

/** Two or more exclusive choices in one pill; the check's room is kept when it is hidden, so a label never shifts. */
@Composable
fun SideSwitch(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) = SideSwitch(labels, selected, { true }, onSelect)

/** The same pill with [enabled] saying which cells take a touch; a cell that cannot is dimmed and keeps its selection. */
@Composable
fun SideSwitch(labels: List<String>, selected: Int, enabled: (Int) -> Boolean, onSelect: (Int) -> Unit) {
    // A disabled cell draws as it would enabled, so the dim alone says it.
    val colors = SegmentedButtonDefaults.colors(
        activeContainerColor = TonalColors.CoralTonal,
        activeContentColor = TonalColors.CoralBright,
        activeBorderColor = TonalColors.Line14,
        inactiveContainerColor = Color.Transparent,
        inactiveContentColor = TonalColors.Fg,
        inactiveBorderColor = TonalColors.Line14,
        disabledActiveContainerColor = TonalColors.CoralTonal,
        disabledActiveContentColor = TonalColors.CoralBright,
        disabledActiveBorderColor = TonalColors.Line14,
        disabledInactiveContainerColor = Color.Transparent,
        disabledInactiveContentColor = TonalColors.Fg,
        disabledInactiveBorderColor = TonalColors.Line14,
    )
    val border = BorderStroke(TonalDims.RingWidth, TonalColors.Line14)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        labels.forEachIndexed { i, label ->
            val on = i == selected
            val live = enabled(i)
            val dim = animateFloatAsState(
                targetValue = if (live) 1f else TonalDims.DimmedAlpha,
                animationSpec = tween(TonalDims.DimMillis, easing = TonalDims.Emphasized),
                label = "sideDim",
            )
            SegmentedButton(
                selected = on,
                onClick = { onSelect(i) },
                shape = SegmentedButtonDefaults.itemShape(i, labels.size),
                modifier = Modifier.height(TonalDims.SideSwitchHeight).graphicsLayer { alpha = dim.value },
                enabled = live,
                colors = colors,
                border = border,
                icon = { GlyphIcon(Glyph.Check, if (on) TonalColors.CoralBright else Color.Transparent, TonalDims.SideSwitchCheck) },
                label = { Text(label, style = if (on) TonalType.SegmentSelected else TonalType.Segment) },
            )
        }
    }
}

/** A grid cell: [art] fills the picture area, the label sits under it, and the selected cell wears the ring and the check. */
@Composable
fun PickCell(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    artHeight: Dp = TonalDims.CellArt,
    flash: () -> Float = { 1f },
    labelLines: Int = 1,
    enabled: Boolean = true,
    art: @Composable () -> Unit,
) {
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(TonalDims.CellRadius))
            .drawBehind { drawRect(lerp(FlashStart, TonalColors.Tile, flash())) }
            .ring(
                if (selected) TonalColors.Coral else TonalColors.Line9,
                if (selected) TonalDims.RingSelected else TonalDims.RingWidth,
                TonalDims.CellRadius,
            )
            .selectable(selected = selected, interactionSource = null, indication = TonalPress, enabled = enabled, role = Role.RadioButton, onClick = onClick),
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.fillMaxWidth().then(if (artHeight.isSpecified) Modifier.height(artHeight) else Modifier),
                contentAlignment = Alignment.Center,
            ) { art() }
            Text(
                label,
                style = if (selected) TonalType.PickLabelSelected else TonalType.PickLabel,
                textAlign = TextAlign.Center,
                minLines = labelLines,
                maxLines = labelLines,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = TonalDims.CellLabelH, top = TonalDims.CellLabelTop, end = TonalDims.CellLabelH, bottom = TonalDims.CellLabelBottom),
            )
        }
        if (selected) CheckBadge(Modifier.align(Alignment.TopEnd).padding(TonalDims.CellBadgeInset))
    }
}

@Composable
private fun CheckBadge(modifier: Modifier) {
    Box(modifier.size(TonalDims.BadgeSize).background(TonalColors.Coral, CircleShape), contentAlignment = Alignment.Center) {
        GlyphIcon(Glyph.Check, Color.White, TonalDims.BadgeCheck)
    }
}

/** An inset ring: under the content by default, as the mockup's inset shadow is, or over it. */
private fun Modifier.ring(color: Color, width: Dp, radius: Dp, over: Boolean = false): Modifier {
    val draw: DrawScope.() -> Unit = {
        val w = width.toPx()
        drawRoundRect(
            color = color,
            topLeft = Offset(w / 2f, w / 2f),
            size = Size(size.width - w, size.height - w),
            cornerRadius = CornerRadius(radius.toPx() - w / 2f),
            style = Stroke(w),
        )
    }
    return if (over) drawWithContent { drawContent(); draw() } else drawBehind(draw)
}

// ── Chip and button ──

/** Says a colour row follows the global colour. */
@Composable
fun GlobalChip() {
    Text(
        "Global",
        style = TonalType.Chip,
        modifier = Modifier
            .background(TonalColors.ChipGlobal, RoundedCornerShape(TonalDims.GlobalChipRadius))
            .padding(horizontal = TonalDims.GlobalChipPadH, vertical = TonalDims.GlobalChipPadV),
    )
}

/** Puts a colour row back on the global colour. */
@Composable
fun ResetButton(onClick: () -> Unit) {
    Box(
        Modifier
            .size(TonalDims.ResetSize)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Reset to Global" },
        contentAlignment = Alignment.Center,
    ) {
        GlyphIcon(Glyph.Reset, TonalColors.Muted, TonalDims.ResetGlyph)
    }
}
