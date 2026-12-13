// The colour sheet for a fill: Solid or Gradient, ready-made pairs, From and To, four directions and, for a bubble, how the gradient runs.
package com.wathemer.app.settings.picker

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wathemer.app.settings.preview.brush
import com.wathemer.app.settings.preview.onColorFor
import com.wathemer.app.settings.tonal.Glyph
import com.wathemer.app.settings.tonal.GlyphIcon
import com.wathemer.app.settings.tonal.PickCell
import com.wathemer.app.settings.tonal.SideSwitch
import com.wathemer.app.settings.tonal.Swatch
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalPress
import com.wathemer.app.settings.tonal.TonalType
import com.wathemer.app.util.FillGradient
import com.wathemer.app.util.FillPair
import com.wathemer.app.util.FillPairs
import com.wathemer.app.util.HexColor

/** What the sheet starts from and hands back: a null [to] is a solid colour; [dir] and [mode] are FillGradient's own values. */
@Immutable
class FillPick(val from: Int, val to: Int? = null, val dir: Int = FillGradient.DIR_DOWN, val mode: Int = FillGradient.MODE_INSIDE)

/** Which fill the sheet is for: only a bubble has a behaviour to choose, and the strip shows its side. */
enum class FillKind { Plain, Incoming, Outgoing }

/** Fill colour bottom sheet. State is local; [onApply] fires only on Apply, Cancel discards. [notes] always show, [gradientNotes] only on the Gradient side. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FillPickerSheet(
    title: String,
    initial: FillPick,
    recents: List<Int>,
    onDismiss: () -> Unit,
    onApply: (FillPick) -> Unit,
    kind: FillKind = FillKind.Plain,
    notes: List<String> = emptyList(),
    gradientNotes: List<String> = emptyList(),
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val state = rememberFillState(initial)
    val maxHeight = LocalConfiguration.current.screenHeightDp.dp * TonalDims.SheetMaxFraction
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
        FillPickerContent(
            title = title,
            state = state,
            initial = initial,
            recents = recents,
            kind = kind,
            onHex = { editing = true },
            onApply = { onApply(state.result(kind != FillKind.Plain)) },
            onCancel = onDismiss,
            modifier = Modifier.heightIn(max = maxHeight),
            notes = notes,
            gradientNotes = gradientNotes,
        )
        if (editing) {
            HexEntryDialog(
                initial = HexColor.toHex(state.picker.currentArgb).uppercase(),
                onDismiss = { editing = false },
                onConfirm = { argb -> editing = false; state.picker.setExact(argb) },
            )
        }
    }
}

// ── State ──

/** The two stops and the picker that edits one of them; the stop being edited lives in the picker, the other waits in its own field. */
@Stable
internal class FillState(initial: FillPick, val picker: PickerState) {
    var gradient by mutableStateOf(initial.to != null)
        private set
    var editingTo by mutableStateOf(false)
        private set
    var dir by mutableIntStateOf(initial.dir)
    var mode by mutableIntStateOf(initial.mode)
    private var fromStored by mutableIntStateOf(initial.from)
    private var toStored by mutableIntStateOf(initial.to ?: FillPairs.second(initial.from))

    init {
        // Starts exact: HSV does not round-trip every colour, and an Apply with no edit must give back what the fill held.
        picker.setExact(initial.from)
    }

    val from: Int get() = if (editingTo) fromStored else picker.currentArgb
    val to: Int get() = if (editingTo) picker.currentArgb else toStored

    /** Solid goes back to editing From, the one colour a solid fill has; the To stop is kept for the way back. */
    fun useGradient(on: Boolean) {
        if (!on) edit(false)
        gradient = on
    }

    /** Moves the picker to the other stop, leaving the one it held where it was. */
    fun edit(to: Boolean) {
        if (to == editingTo) return
        if (editingTo) toStored = picker.currentArgb else fromStored = picker.currentArgb
        editingTo = to
        picker.setExact(if (to) toStored else fromStored)
    }

    fun swap() {
        val a = from
        val b = to
        fromStored = b
        toStored = a
        picker.setExact(if (editingTo) toStored else fromStored)
    }

    fun pick(pair: FillPair) {
        fromStored = pair.from
        toStored = pair.to
        picker.setExact(if (editingTo) toStored else fromStored)
    }

    fun result(bubble: Boolean): FillPick = FillPick(from, if (gradient) to else null, dir, if (bubble) mode else FillGradient.MODE_INSIDE)
}

/** One picker for the whole sheet: it is retargeted at the other stop, never rebuilt, because rememberPickerState keys on the start colour. */
@Composable
internal fun rememberFillState(initial: FillPick): FillState {
    val picker = rememberPickerState(initial.from)
    return remember(picker) { FillState(initial, picker) }
}

// ── The sheet's content ──

/** Everything the sheet draws, without its window, so a preview can show it in any mode. */
@Composable
internal fun FillPickerContent(
    title: String,
    state: FillState,
    initial: FillPick,
    recents: List<Int>,
    kind: FillKind,
    onHex: () -> Unit,
    onApply: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    notes: List<String> = emptyList(),
    gradientNotes: List<String> = emptyList(),
) {
    val gradient = state.gradient
    Column(modifier.fillMaxWidth()) {
        // Scrolls, as the solid sheet's does: the body is taller than most screens in the Gradient mode.
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(start = TonalDims.SheetPadH, end = TonalDims.SheetPadH, top = TonalDims.SheetPadTop),
        ) {
            SheetHeader(title)
            SideSwitch(listOf("Solid", "Gradient"), if (gradient) 1 else 0) { state.useGradient(it == 1) }
            for (note in notes) SheetNote(note, Modifier.padding(top = TonalDims.SheetNoteGap))
            if (gradient) for (note in gradientNotes) SheetNote(note, Modifier.padding(top = TonalDims.SheetNoteGap))
            if (gradient) {
                FillStrip(state, kind, Modifier.padding(top = TonalDims.ModeGap))
                Text("Ready-made", style = TonalType.RailLabel, modifier = Modifier.padding(top = TonalDims.ModeGap, bottom = TonalDims.PairLabelGap))
                PairRow(state)
                StopsRow(state, Modifier.padding(top = TonalDims.PairsBottom))
            }
            Box(Modifier.padding(top = TonalDims.ModeGap)) { SvSquare(state.picker) }
            HueRail(state.picker, Modifier.padding(top = TonalDims.SvGap))
            SatRail(state.picker, Modifier.padding(top = TonalDims.RailGap))
            AlphaRail(state.picker, Modifier.padding(top = TonalDims.RailGap))
            RecentRow(recents) { state.picker.setExact(it) }
            FillCompare(state, initial, onHex, Modifier.padding(top = if (recents.isNotEmpty()) TonalDims.RecentsBottom else TonalDims.RailGap))
            if (gradient) {
                Text("Direction", style = TonalType.RailLabel, modifier = Modifier.padding(top = TonalDims.ModeGap, bottom = TonalDims.PairLabelGap))
                DirectionRow(state)
                if (kind != FillKind.Plain) ModeCells(state, kind, Modifier.padding(top = TonalDims.ModeGap))
            }
        }
        SheetButtons(onCancel, onApply)
    }
}

/** The compare pill over the new fill and the old one; the stops are read in here, so a drag recomposes this and not the whole sheet. */
@Composable
private fun FillCompare(state: FillState, initial: FillPick, onHex: () -> Unit, modifier: Modifier) {
    val new = if (state.gradient) FillGradient(state.from, state.to, state.dir, FillGradient.MODE_INSIDE).brush() else SolidColor(Color(state.picker.currentArgb))
    val old = initial.to?.let { FillGradient(initial.from, it, initial.dir, FillGradient.MODE_INSIDE).brush() } ?: SolidColor(Color(initial.from))
    ComparePill(new, old, onHex, modifier)
}

/** One muted line with an info glyph, inside the sheet's own side padding. */
@Composable
private fun SheetNote(text: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(TonalDims.NoteGap)) {
        GlyphIcon(Glyph.Info, TonalColors.Subtle, TonalDims.NoteGlyph, Modifier.padding(top = TonalDims.NoteGlyphTop))
        Text(text, style = TonalType.NoteInline, modifier = Modifier.weight(1f))
    }
}

// ── Ready-made pairs ──

@Composable
private fun PairRow(state: FillState) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(TonalDims.RecentGap),
        verticalArrangement = Arrangement.spacedBy(TonalDims.RecentGap),
    ) {
        for (pair in FillPairs.ALL) PairDot(pair, state.from == pair.from && state.to == pair.to) { state.pick(pair) }
    }
}

/** A pair as a circle from corner to corner; the one in use wears a ring, with a gap of the sheet's own colour between. */
@Composable
private fun PairDot(pair: FillPair, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(TonalDims.RecentSize)
            .drawWithContent {
                drawContent()
                if (selected) {
                    val ring = TonalDims.RingSelected.toPx()
                    val radius = size.minDimension / 2f
                    drawCircle(TonalColors.Raised, radius = radius + ring / 2f, style = Stroke(ring))
                    drawCircle(TonalColors.CoralBright, radius = radius + ring * 1.5f, style = Stroke(ring))
                }
            }
            .clip(CircleShape)
            .selectable(selected = selected, interactionSource = null, indication = TonalPress, role = Role.RadioButton, onClick = onClick)
            .background(Brush.linearGradient(listOf(Color(pair.from), Color(pair.to))), CircleShape)
            .border(TonalDims.RingWidth, TonalColors.Line14, CircleShape),
    )
}

// ── From and To ──

@Composable
private fun StopsRow(state: FillState, modifier: Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(TonalDims.StopsGap)) {
        StopPill("From", state.from, !state.editingTo, { state.edit(false) }, Modifier.weight(1f))
        Box(
            Modifier
                .size(TonalDims.SwapSize)
                .clip(CircleShape)
                .background(TonalColors.ChipNeutral)
                .clickable(interactionSource = null, indication = TonalPress, role = Role.Button, onClick = { state.swap() })
                .semantics { contentDescription = "Swap From and To" },
            contentAlignment = Alignment.Center,
        ) { GlyphIcon(Glyph.Swap, TonalColors.ChipNeutralFg, TonalDims.SwapGlyph) }
        StopPill("To", state.to, state.editingTo, { state.edit(true) }, Modifier.weight(1f))
    }
}

/** A stop: its colour and code. The one being edited wears the ring. */
@Composable
private fun StopPill(label: String, argb: Int, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val shape = RoundedCornerShape(TonalDims.CompareHeight / 2)
    Row(
        modifier
            .heightIn(min = TonalDims.CompareHeight)
            .clip(shape)
            .selectable(selected = selected, interactionSource = null, indication = TonalPress, role = Role.RadioButton, onClick = onClick)
            .border(if (selected) TonalDims.RingSelected else TonalDims.RingWidth, if (selected) TonalColors.CoralBright else TonalColors.Line9, shape)
            .padding(TonalDims.StopPad),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TonalDims.StopGap),
    ) {
        Swatch(argb)
        Column(Modifier.weight(1f)) {
            Text(label, style = TonalType.StopName, maxLines = 1)
            Text(hexOf(argb), style = TonalType.StopHex, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** #RRGGBB for an opaque colour, #AARRGGBB otherwise, in capitals. */
internal fun hexOf(argb: Int): String = if (argb ushr 24 == 0xFF) "#%06X".format(argb and 0xFFFFFF) else "#%08X".format(argb)

// ── Direction and behaviour ──

private class Dir(val value: Int, val turn: Float, val label: String)

// The arrow points down; the turn is clockwise degrees.
private val Directions = listOf(
    Dir(FillGradient.DIR_DOWN, 0f, "Top to bottom"),
    Dir(FillGradient.DIR_RIGHT, -90f, "Left to right"),
    Dir(FillGradient.DIR_DOWN_RIGHT, -45f, "Top left to bottom right"),
    Dir(FillGradient.DIR_DOWN_LEFT, 45f, "Top right to bottom left"),
)

@Composable
private fun DirectionRow(state: FillState) {
    val shape = RoundedCornerShape(TonalDims.DirRadius)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(TonalDims.DirGap)) {
        for (d in Directions) {
            val on = state.dir == d.value
            Box(
                Modifier
                    .weight(1f)
                    .height(TonalDims.DirSize)
                    .clip(shape)
                    .background(if (on) TonalColors.CoralTonal else TonalColors.ChipNeutral)
                    .selectable(selected = on, interactionSource = null, indication = TonalPress, role = Role.RadioButton, onClick = { state.dir = d.value })
                    .then(if (on) Modifier.border(TonalDims.DirRing, TonalColors.Coral, shape) else Modifier)
                    .semantics { contentDescription = d.label },
                contentAlignment = Alignment.Center,
            ) {
                GlyphIcon(Glyph.Arrow, if (on) TonalColors.Fg else TonalColors.ChipNeutralFg, TonalDims.DirGlyph, Modifier.rotate(d.turn))
            }
        }
    }
}

/** Inside each bubble or fixed to the screen, each drawn with the gradient as it stands. */
@Composable
private fun ModeCells(state: FillState, kind: FillKind, modifier: Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(TonalDims.GridGap)) {
        for ((mode, label) in listOf(FillGradient.MODE_INSIDE to "Inside each bubble", FillGradient.MODE_SCREEN to "Fixed to the screen")) {
            Column(Modifier.weight(1f)) {
                PickCell(label, state.mode == mode, { state.mode = mode }, artHeight = TonalDims.ModeArt, labelLines = 2) {
                    ModeArt(FillGradient(state.from, state.to, state.dir, mode), kind, Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 6.dp))
                }
            }
        }
    }
}

@Composable
private fun ModeArt(fill: FillGradient, kind: FillKind, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val gap = 3.dp.toPx()
        val bubbleH = (h - gap) / 2f
        val widths = listOf(w * 0.78f, w * 0.52f)
        val rects = widths.mapIndexed { i, bw ->
            val top = i * (bubbleH + gap)
            val left = if (kind == FillKind.Incoming) 0f else w - bw
            Rect(left, top, left + bw, top + bubbleH)
        }
        drawBubbles(fill, rects, Rect(0f, 0f, w, h), 5.dp.toPx(), kind)
    }
}

// ── The strip ──

private const val StripFirst = "Yes! Booked a table at 7"
private const val StripSecond = "See you soon"

/** A small screen with two bubbles, or a bar for a fill that is not a bubble; "fixed" cuts both bubbles from one gradient. */
@Composable
private fun FillStrip(state: FillState, kind: FillKind, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    val textSize = with(LocalDensity.current) { 14.dp.toSp() }
    val fill = FillGradient(state.from, state.to, state.dir, if (kind == FillKind.Plain) FillGradient.MODE_INSIDE else state.mode)
    val ink = onColorFor(lerp(Color(fill.from), Color(fill.to), 0.5f).compositeOver(TonalColors.PreviewBg).toArgb())
    Canvas(
        modifier
            .fillMaxWidth()
            .height(TonalDims.StripHeight)
            .clip(RoundedCornerShape(TonalDims.StripRadius))
            .background(TonalColors.PreviewBg),
    ) {
        val edge = 16.dp.toPx()
        val padX = 12.dp.toPx()
        val padY = 7.dp.toPx()
        val gap = 7.dp.toPx()
        if (kind == FillKind.Plain) {
            val bar = Rect(14.dp.toPx(), 14.dp.toPx(), size.width - 14.dp.toPx(), size.height - 14.dp.toPx())
            drawBubbles(fill, listOf(bar), bar, 12.dp.toPx(), kind)
            return@Canvas
        }
        val style = TextStyle(fontSize = textSize, color = ink)
        val texts = listOf(StripFirst, StripSecond).map { measurer.measure(it, style) }
        var top = 14.dp.toPx()
        val rects = texts.map { t ->
            val bw = t.size.width + 2 * padX
            val bh = t.size.height + 2 * padY
            val left = if (kind == FillKind.Incoming) edge else size.width - edge - bw
            Rect(left, top, left + bw, top + bh).also { top += bh + gap }
        }
        val inset = 8.dp.toPx()
        drawBubbles(fill, rects, Rect(inset, inset, size.width - inset, size.height - inset), 10.dp.toPx(), kind)
        texts.forEachIndexed { i, t -> drawText(t, topLeft = Offset(rects[i].left + padX, rects[i].top + padY)) }
    }
}

/** Fills each of [boxes] with [fill]: across the box itself, or across [screen] when the gradient is fixed to it; the corner by the sender is small. */
private fun DrawScope.drawBubbles(fill: FillGradient, boxes: List<Rect>, screen: Rect, radius: Float, kind: FillKind) {
    val small = radius * 0.3f
    for (box in boxes) {
        val span = if (fill.mode == FillGradient.MODE_SCREEN) screen else box
        val axis = FillGradient.axis(fill.dir, span.width, span.height)
        val brush = Brush.linearGradient(
            listOf(Color(fill.from), Color(fill.to)),
            Offset(span.left + axis[0], span.top + axis[1]),
            Offset(span.left + axis[2], span.top + axis[3]),
        )
        val r = CornerRadius(radius)
        val s = CornerRadius(small)
        val shape = when (kind) {
            FillKind.Incoming -> RoundRect(box, topLeft = s, topRight = r, bottomRight = r, bottomLeft = r)
            FillKind.Outgoing -> RoundRect(box, topLeft = r, topRight = s, bottomRight = r, bottomLeft = r)
            FillKind.Plain -> RoundRect(box, r)
        }
        drawPath(Path().apply { addRoundRect(shape) }, brush)
    }
}
