// The colour picker: a bottom sheet over any colour row, and the hex dialog its compare pill opens.
package com.wathemer.app.settings.picker

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.wathemer.app.settings.tonal.DialogButtons
import com.wathemer.app.settings.tonal.DialogTextButton
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDialog
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalType
import com.wathemer.app.util.HexColor
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Colour picker bottom sheet. State is local; [onApply] fires only on Apply, Cancel discards. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ColorPickerSheet(
    title: String,
    initialColor: Int,
    recents: List<Int>,
    onDismiss: () -> Unit,
    onApply: (Int) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val state = rememberPickerState(initialColor)
    // The sheet leaves a strip of scrim above it however tall the body gets.
    val maxHeight = LocalConfiguration.current.screenHeightDp.dp * TonalDims.SheetMaxFraction
    // A dialog, not inline editing: the IME buries or squashes the sheet, and the window manager lifts a dialog clear of it.
    var editing by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = TonalDims.SheetRadius, topEnd = TonalDims.SheetRadius),
        containerColor = TonalColors.Raised,
        contentColor = TonalColors.Fg,
        tonalElevation = 0.dp,
        scrimColor = TonalColors.Scrim,
        dragHandle = null,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        ColorPickerContent(
            title = title,
            state = state,
            recents = recents,
            onHex = { editing = true },
            onApply = { onApply(state.currentArgb) },
            onCancel = onDismiss,
            modifier = Modifier.heightIn(max = maxHeight),
        )
        if (editing) {
            HexEntryDialog(
                initial = HexColor.toHex(state.currentArgb).uppercase(),
                onDismiss = { editing = false },
                // HSV positions the controls; the exact value keeps the applied colour as typed.
                onConfirm = { argb -> editing = false; state.setExact(argb) },
            )
        }
    }
}

// ── State ──

/** The picker's colour: HSV for the controls, and the exact ARGB a user stated, which wins until an HSV control is used. */
@Stable
internal class PickerState(
    val old: Int,
    hueState: MutableFloatState,
    satState: MutableFloatState,
    valueState: MutableFloatState,
    alphaState: MutableFloatState,
    /** Exact ARGB the user stated: HSV does not round-trip every 8-bit triple, so prefer this until an HSV control calls [clearExact]. */
    private val exactState: MutableState<Int?>,
) {
    var hue by hueState
    var sat by satState
    var value by valueState
    var alphaFraction by alphaState

    val currentArgb: Int by derivedStateOf { exactState.value ?: hsvToArgb(hue, sat, value, alphaFraction) }
    val pureHue: Color by derivedStateOf { Color(AndroidColor.HSVToColor(floatArrayOf(hue, 1f, 1f))) }

    fun clearExact() {
        exactState.value = null
    }

    /** A typed code or a recent is an exact value too; skip the HSV round trip that can shift it. */
    fun setExact(argb: Int) {
        val hsv = argbToHsv(argb)
        hue = hsv[0]; sat = hsv[1]; value = hsv[2]
        alphaFraction = AndroidColor.alpha(argb) / 255f
        exactState.value = argb
    }
}

@Composable
internal fun rememberPickerState(initialColor: Int): PickerState {
    val initHsv = remember(initialColor) { argbToHsv(initialColor) }
    val hue = remember { mutableFloatStateOf(initHsv[0]) }
    val sat = remember { mutableFloatStateOf(initHsv[1]) }
    val value = remember { mutableFloatStateOf(initHsv[2]) }
    val alpha = remember { mutableFloatStateOf(AndroidColor.alpha(initialColor) / 255f) }
    val exact = remember(initialColor) { mutableStateOf<Int?>(null) }
    return remember(initialColor, hue, sat, value, alpha, exact) { PickerState(initialColor, hue, sat, value, alpha, exact) }
}

// ── The sheet's content ──

/** Everything the sheet draws, without its window, so a preview can show it; [onHex] opens the hex dialog. */
@Composable
internal fun ColorPickerContent(
    title: String,
    state: PickerState,
    recents: List<Int>,
    onHex: () -> Unit,
    onApply: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        // Scrolls: the square alone can be taller than a short screen, so the body can outgrow it.
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(start = TonalDims.SheetPadH, end = TonalDims.SheetPadH, top = TonalDims.SheetPadTop),
        ) {
            SheetHeader(title)
            SvSquare(state)
            HueRail(state, Modifier.padding(top = TonalDims.SvGap))
            SatRail(state, Modifier.padding(top = TonalDims.RailGap))
            AlphaRail(state, Modifier.padding(top = TonalDims.RailGap))
            RecentRow(recents) { state.setExact(it) }
            ComparePill(state, onHex, Modifier.padding(top = if (recents.isNotEmpty()) TonalDims.RecentsBottom else TonalDims.RailGap))
        }
        SheetButtons(onCancel, onApply)
    }
}

/** The handle and the title; the first two things in the scrolling body. */
@Composable
internal fun ColumnScope.SheetHeader(title: String) {
    Box(
        Modifier
            .padding(top = TonalDims.HandleTop)
            .align(Alignment.CenterHorizontally)
            .size(TonalDims.HandleWidth, TonalDims.HandleHeight)
            .background(TonalColors.SheetHandle, RoundedCornerShape(TonalDims.HandleHeight / 2)),
    )
    Text(title, style = TonalType.SheetTitle, modifier = Modifier.padding(top = TonalDims.HandleBottom, bottom = TonalDims.SheetTitleGap))
}

/** The recent colours as circles under their label; nothing at all when there are none. [onPick] gets the exact value. */
@Composable
internal fun RecentRow(recents: List<Int>, onPick: (Int) -> Unit) {
    if (recents.isEmpty()) return
    Text("Recent", style = TonalType.RailLabel, modifier = Modifier.padding(top = TonalDims.RailGap, bottom = TonalDims.RecentLabelGap))
    // One swatch per recent; dedup happens at write time in Prefs.pushRecent.
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(TonalDims.RecentGap),
        verticalArrangement = Arrangement.spacedBy(TonalDims.RecentGap),
    ) {
        recents.forEach { swatchArgb ->
            Box(
                Modifier
                    .size(TonalDims.RecentSize)
                    .clip(CircleShape)
                    .background(Color(swatchArgb))
                    .border(TonalDims.RingWidth, TonalColors.Line14, CircleShape)
                    .clickable(role = Role.Button) { onPick(swatchArgb) },
            )
        }
    }
}

/** Cancel and Apply, outside the scroll so they stay reachable however tall the body gets. */
@Composable
internal fun SheetButtons(onCancel: () -> Unit, onApply: () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(TonalDims.ButtonGap),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = TonalDims.SheetPadH, end = TonalDims.SheetPadH, top = TonalDims.CompareGap, bottom = TonalDims.SheetPadBottom),
    ) {
        OutlinedButton(
            onClick = onCancel,
            modifier = Modifier.weight(1f).height(TonalDims.ButtonHeight),
            shape = CircleShape,
            border = BorderStroke(TonalDims.RingWidth, TonalColors.Line14),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = TonalColors.Fg),
        ) { Text("Cancel", style = TonalType.Button, color = LocalContentColor.current) }
        Button(
            onClick = onApply,
            modifier = Modifier.weight(1f).height(TonalDims.ButtonHeight),
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(containerColor = TonalColors.CoralDeep, contentColor = Color.White),
        ) { Text("Apply", style = TonalType.Button, color = LocalContentColor.current) }
    }
}

// ── Saturation and brightness square ──

private val ValueBrush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black))

@Composable
internal fun SvSquare(state: PickerState) {
    var areaSize by remember { mutableStateOf(IntSize.Zero) }
    val latest = rememberUpdatedState(state)
    val pureHue = state.pureHue
    val saturationBrush = remember(pureHue) { Brush.horizontalGradient(listOf(Color.White, pureHue)) }
    val pick = { offset: Offset ->
        val w = areaSize.width.coerceAtLeast(1)
        val h = areaSize.height.coerceAtLeast(1)
        val s = (offset.x / w).coerceIn(0f, 1f)
        val v = 1f - (offset.y / h).coerceIn(0f, 1f)
        val target = latest.value
        target.clearExact(); target.sat = s; target.value = v
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(TonalDims.SvAspect)
            .clip(RoundedCornerShape(TonalDims.SvRadius))
            .drawBehind {
                drawRect(saturationBrush)
                drawRect(ValueBrush)
                val centre = Offset(state.sat * size.width, (1f - state.value) * size.height)
                val radius = TonalDims.SvDot.toPx() / 2f
                val border = TonalDims.SvDotBorder.toPx()
                drawCircle(Color(state.currentArgb), radius = radius - border / 2f, center = centre)
                drawCircle(Color.White, radius = radius - border / 2f, center = centre, style = Stroke(border))
                drawCircle(TonalColors.DotRing, radius = radius + TonalDims.RingWidth.toPx() / 2f, center = centre, style = Stroke(TonalDims.RingWidth.toPx()))
            }
            .onSizeChanged { areaSize = it }
            .pointerInput(Unit) { detectTapGestures(onPress = { offset -> pick(offset) }) }
            .pointerInput(Unit) {
                detectDragGestures(onDragStart = { offset -> pick(offset) }) { change, _ ->
                    change.consume()
                    pick(change.position)
                }
            },
    )
}

// ── Rails ──

private val HueBrush = Brush.horizontalGradient(
    listOf(Color(0xFFFF0000), Color(0xFFFFFF00), Color(0xFF00FF00), Color(0xFF00FFFF), Color(0xFF0000FF), Color(0xFFFF00FF), Color(0xFFFF0000)),
)

@Composable
internal fun HueRail(state: PickerState, modifier: Modifier) {
    val hue = state.hue
    RailBlock("Hue", "${hue.toInt()}°", modifier) {
        RailTrack(
            fraction = { (state.hue / 360f).coerceIn(0f, 1f) },
            brush = HueBrush,
            checker = false,
            onChangeFraction = { state.clearExact(); state.hue = (it * 360f).coerceIn(0f, 359.99f) },
        )
    }
}

@Composable
internal fun SatRail(state: PickerState, modifier: Modifier) {
    val pureHue = state.pureHue
    val brush = remember(pureHue) { Brush.horizontalGradient(listOf(TonalColors.SatRailStart, pureHue)) }
    val sat = state.sat
    RailBlock("Saturation", "${(sat * 100).toInt()}%", modifier) {
        RailTrack(
            fraction = { state.sat.coerceIn(0f, 1f) },
            brush = brush,
            checker = false,
            onChangeFraction = { state.clearExact(); state.sat = it.coerceIn(0f, 1f) },
        )
    }
}

@Composable
internal fun AlphaRail(state: PickerState, modifier: Modifier) {
    val opaque = Color(state.currentArgb or 0xFF000000.toInt())
    val brush = remember(opaque) { Brush.horizontalGradient(listOf(Color.Transparent, opaque)) }
    val alphaFraction = state.alphaFraction
    RailBlock("Opacity", "${(alphaFraction * 100).toInt()}%", modifier) {
        RailTrack(
            fraction = { state.alphaFraction.coerceIn(0f, 1f) },
            brush = brush,
            checker = true,
            onChangeFraction = { state.clearExact(); state.alphaFraction = it.coerceIn(0f, 1f) },
        )
    }
}

@Composable
private fun RailBlock(label: String, value: String, modifier: Modifier, track: @Composable () -> Unit) {
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = TonalType.RailLabel)
            Text(value, style = TonalType.RailValue)
        }
        Box(Modifier.padding(top = TonalDims.RailLabelGap)) { track() }
    }
}

/** One rail and its knob in a single draw; the knob is read at draw time, so a drag recomposes nothing here. */
@Composable
private fun RailTrack(fraction: () -> Float, brush: Brush, checker: Boolean, onChangeFraction: (Float) -> Unit) {
    var w by remember { mutableIntStateOf(1) }
    val update = rememberUpdatedState(onChangeFraction)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(TonalDims.RailHeight)
            .drawWithCache {
                val shape = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(size.height / 2f))) }
                val cell = TonalDims.RailChecker.toPx()
                val knob = TonalDims.RailKnob.toPx() / 2f
                val ring = TonalDims.RingWidth.toPx()
                onDrawBehind {
                    clipPath(shape) {
                        if (checker) {
                            for (x in 0 until ceil(size.width / cell).toInt()) {
                                for (y in 0 until ceil(size.height / cell).toInt()) {
                                    val color = if ((x + y) % 2 == 0) TonalColors.CheckerDark else TonalColors.CheckerLight
                                    drawRect(color, Offset(x * cell, y * cell), Size(cell, cell))
                                }
                            }
                        }
                        drawRect(brush)
                    }
                    val centre = Offset(fraction() * size.width, size.height / 2f)
                    drawCircle(TonalColors.KnobRing, radius = knob + ring, center = centre)
                    drawCircle(Color.White, radius = knob, center = centre)
                }
            }
            .onSizeChanged { w = it.width.coerceAtLeast(1) }
            .pointerInput(Unit) {
                detectTapGestures(onPress = { offset -> update.value((offset.x / w).coerceIn(0f, 1f)) })
            }
            .pointerInput(Unit) {
                detectDragGestures(onDragStart = { update.value((it.x / w).coerceIn(0f, 1f)) }) { change, _ ->
                    change.consume()
                    update.value((change.position.x / w).coerceIn(0f, 1f))
                }
            },
    )
}

// ── New and old ──

/** The new colour beside the old; a tap on either half opens the hex dialog. */
@Composable
private fun ComparePill(state: PickerState, onHex: () -> Unit, modifier: Modifier) =
    ComparePill(SolidColor(Color(state.currentArgb)), SolidColor(Color(state.old)), onHex, modifier)

/** The same pill over any two fills, so a gradient can sit beside the one it replaces. */
@Composable
internal fun ComparePill(new: Brush, old: Brush, onHex: () -> Unit, modifier: Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .height(TonalDims.CompareHeight)
            .clip(RoundedCornerShape(TonalDims.CompareHeight / 2))
            .drawBehind {
                val ring = TonalDims.RingWidth.toPx()
                drawRoundRect(
                    color = TonalColors.Line9,
                    topLeft = Offset(ring / 2f, ring / 2f),
                    size = Size(size.width - ring, size.height - ring),
                    cornerRadius = CornerRadius(size.height / 2f - ring / 2f),
                    style = Stroke(ring),
                )
            },
    ) {
        CompareHalf(new, "New", onHex, Modifier.weight(1f))
        CompareHalf(old, "Old", onHex, Modifier.weight(1f))
    }
}

@Composable
private fun CompareHalf(fill: Brush, caption: String, onClick: () -> Unit, modifier: Modifier) {
    Box(
        modifier.fillMaxHeight().background(fill).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            caption,
            style = TonalType.CompareCaption,
            modifier = Modifier
                .background(TonalColors.CaptionBg, RoundedCornerShape(TonalDims.CaptionRadius))
                .padding(horizontal = TonalDims.CaptionPadH, vertical = TonalDims.CaptionPadV),
        )
    }
}

// ── Hex dialog ──

/** Hex entry dialog, AARRGGBB. Eight digits required: a shorter code is a valid prefix that parses as a different colour. */
@Composable
internal fun HexEntryDialog(initial: String, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    var text by remember { mutableStateOf(initial.removePrefix("#")) }
    var refused by remember { mutableStateOf(false) }
    val digits = text.trim().removePrefix("#")
    val valid = digits.length == 8 && digits.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' }
    val parsed = if (valid) HexColor.fromHex(digits) else 0
    val focus = remember { FocusRequester() }
    // Nothing else opens the keyboard here, so the field asks for focus as the dialog appears.
    LaunchedEffect(Unit) { focus.requestFocus() }
    // Eight valid digits are enough: 00000000 is a real colour, the same one the opacity slider can apply.
    val confirm = { if (valid) onConfirm(parsed) else refused = true }

    TonalDialog(onDismiss) {
        HexEntryContent(
            text = text,
            // Filter as you type: hex only, max eight, so a short code is the only thing Set can refuse.
            onTextChange = { raw ->
                text = raw.filter { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' }
                    .take(8)
                    .uppercase()
                refused = false
            },
            valid = valid,
            parsed = parsed,
            refused = refused,
            focus = focus,
            onDismiss = onDismiss,
            onConfirm = confirm,
        )
    }
}

/** The hex dialog's body without its window; [refused] marks the field after a code Done could not take, [looksFocused] is for previews. */
@Composable
internal fun ColumnScope.HexEntryContent(
    text: String,
    onTextChange: (String) -> Unit,
    valid: Boolean,
    parsed: Int,
    refused: Boolean,
    focus: FocusRequester,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    looksFocused: Boolean = false,
) {
    var focused by remember { mutableStateOf(false) }
    val ringed = focused || looksFocused
    val marked = ringed || refused
    Text("Hex colour", style = TonalType.DialogTitle)
    Text("AARRGGBB", style = TonalType.DialogSupport, modifier = Modifier.padding(top = TonalDims.DialogTitleGap))
    Row(
        modifier = Modifier
            .padding(top = TonalDims.DialogSupportGap)
            .fillMaxWidth()
            .height(TonalDims.HexFieldHeight)
            .border(
                width = if (marked) TonalDims.RingSelected else TonalDims.RingWidth,
                color = if (refused) TonalColors.Error else if (ringed) TonalColors.Coral else TonalColors.Line14,
                shape = RoundedCornerShape(TonalDims.HexFieldRadius),
            )
            .padding(horizontal = TonalDims.HexFieldPadH),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TonalDims.HexFieldGap),
    ) {
        Text("#", style = TonalType.HexPrefix)
        BasicTextField(
            value = text,
            onValueChange = onTextChange,
            modifier = Modifier.weight(1f).focusRequester(focus).onFocusChanged { focused = it.isFocused },
            textStyle = TonalType.HexInput,
            cursorBrush = SolidColor(TonalColors.Fg),
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { onConfirm() }),
        )
        // Live swatch: check the full code before setting it.
        Box(
            Modifier
                .padding(start = TonalDims.HexSwatchGap)
                .size(TonalDims.HexSwatch)
                .background(if (valid) Color(parsed) else Color.Transparent, RoundedCornerShape(TonalDims.HexSwatchRadius))
                .border(TonalDims.RingWidth, TonalColors.Line14, RoundedCornerShape(TonalDims.HexSwatchRadius)),
        )
    }
    DialogButtons(Modifier.padding(top = TonalDims.DialogSupportGap)) {
        DialogTextButton("Cancel", onDismiss, strong = true)
        DialogTextButton("Set", onConfirm, enabled = valid, strong = true)
    }
}

// ── HSV math helpers ───────────────────────────────────────

private fun argbToHsv(argb: Int): FloatArray {
    val hsv = FloatArray(3)
    AndroidColor.RGBToHSV(
        AndroidColor.red(argb),
        AndroidColor.green(argb),
        AndroidColor.blue(argb),
        hsv,
    )
    return hsv
}

private fun hsvToArgb(h: Float, s: Float, v: Float, alpha: Float): Int =
    // roundToInt, not toInt: the product lands just under the integer and truncation drops the alpha by one.
    AndroidColor.HSVToColor(
        (alpha * 255).roundToInt().coerceIn(0, 255),
        floatArrayOf(h, s, v),
    )
