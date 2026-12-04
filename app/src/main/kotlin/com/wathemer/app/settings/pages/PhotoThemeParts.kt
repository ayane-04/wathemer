// The pieces of the Theme from a photo page: a look drawn small over its picture, the seed chips, and the list of thirteen checks.
package com.wathemer.app.settings.pages

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.wathemer.app.hooks.wallpaper.WallpaperImage
import com.wathemer.app.settings.components.DialogDismiss
import com.wathemer.app.settings.components.ThemeDialog
import com.wathemer.app.settings.photo.PairCheck
import com.wathemer.app.settings.photo.PhotoLook
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.preview.onColorFor
import com.wathemer.app.settings.tonal.Glyph
import com.wathemer.app.settings.tonal.GlyphIcon
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalPress
import com.wathemer.app.settings.tonal.TonalType
import java.util.Locale

// ── A look drawn small ──

/** A look as a small chat over its picture; [picture] null draws the page colour instead. */
@Composable
internal fun LookArt(look: PhotoLook, picture: ImageBitmap?, dim: Int, modifier: Modifier = Modifier) {
    val colors = look.colors
    val page = Color(colors.getValue(Prefs.KEY_BACKGROUND))
    Box(modifier.clip(RoundedCornerShape(TonalDims.CellArtRadius)).background(page)) {
        if (picture != null) {
            Image(picture, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (dim > 0) Box(Modifier.fillMaxSize().background(Color(WallpaperImage.DIM_COLOR).copy(alpha = dim / 100f)))
        }
        val incoming = Color(colors.getValue(Prefs.BUBBLE_LEFT_BG))
        val incomingText = Color(colors.getValue(Prefs.BUBBLE_LEFT_TEXT))
        val outgoing = Color(colors.getValue(Prefs.BUBBLE_RIGHT_BG))
        val outgoingText = Color(colors.getValue(Prefs.BUBBLE_RIGHT_TEXT))
        val link = Color(colors.getValue(Prefs.LINK_COLOR))
        val bar = Color(colors.getValue(Prefs.COMPOSE_BAR_BG))
        val accent = Color(colors.getValue(Prefs.KEY_PRIMARY))
        val onAccent = Color(colors.getValue(Prefs.COMPOSE_SEND_ICON))
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val corner = CornerRadius(h * 0.035f)
            fun bubble(x: Float, y: Float, width: Float, fill: Color, ink: Color, first: Float, second: Color?) {
                val height = h * 0.15f
                drawRoundRect(fill, Offset(x, y), Size(width, height), corner)
                val line = CornerRadius(height * 0.08f)
                drawRoundRect(ink.copy(alpha = 0.9f), Offset(x + width * 0.12f, y + height * 0.30f), Size(width * first, height * 0.14f), line)
                drawRoundRect(second ?: ink.copy(alpha = 0.9f), Offset(x + width * 0.12f, y + height * 0.58f), Size(width * 0.4f, height * 0.14f), line)
            }
            bubble(w * 0.07f, h * 0.10f, w * 0.60f, incoming, incomingText, 0.72f, null)
            bubble(w * 0.33f, h * 0.31f, w * 0.60f, outgoing, outgoingText, 0.66f, null)
            bubble(w * 0.07f, h * 0.52f, w * 0.52f, incoming, incomingText, 0.60f, link)
            drawRoundRect(bar, Offset(w * 0.06f, h * 0.83f), Size(w * 0.68f, h * 0.10f), CornerRadius(h * 0.05f))
            drawCircle(accent, h * 0.058f, Offset(w * 0.86f, h * 0.88f))
            drawCircle(onAccent, h * 0.02f, Offset(w * 0.86f, h * 0.88f))
        }
    }
}

/** The art a cell gives [LookArt], inset as the other picker cells inset their pictures. */
@Composable
internal fun LookCellArt(look: PhotoLook, picture: ImageBitmap?, dim: Int) {
    LookArt(
        look,
        picture,
        dim,
        Modifier.fillMaxWidth().padding(start = TonalDims.CellArtInset, top = TonalDims.CellArtInset, end = TonalDims.CellArtInset).aspectRatio(0.78f),
    )
}

// ── Seed chips ──

/** One seed colour as a round chip; the picked one wears the ring and a check, and [onClick] null makes it a plain swatch. */
@Composable
private fun SeedChip(argb: Int, selected: Boolean, description: String, onClick: (() -> Unit)?) {
    Box(
        Modifier
            .size(52.dp)
            .clip(CircleShape)
            .border(
                if (selected) TonalDims.RingSelected else TonalDims.RingWidth,
                if (selected) TonalColors.Coral else TonalColors.Line14,
                CircleShape,
            )
            .then(
                if (onClick != null) {
                    Modifier.selectable(selected = selected, interactionSource = null, indication = TonalPress, role = Role.RadioButton, onClick = onClick)
                } else {
                    Modifier
                },
            )
            .semantics { contentDescription = description }
            .padding(6.dp)
            .clip(CircleShape)
            .background(Color(argb)),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) GlyphIcon(Glyph.Check, onColorFor(argb), 22.dp)
    }
}

/** The seeds a style offers, in order, with the picked one marked; tapping one makes it the accent. */
@Composable
internal fun SeedChips(seeds: List<Int>, picked: Int, onPick: ((Int) -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = TonalDims.RowPadH),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        seeds.forEachIndexed { i, argb ->
            SeedChip(
                argb or (0xFF shl 24),
                selected = i == picked,
                description = "Colour ${i + 1} of ${seeds.size}",
                onClick = onPick?.let { pick -> { pick(i) } },
            )
        }
    }
}

// ── The thirteen checks ──

private fun ratioText(check: PairCheck): String = String.format(Locale.US, "%.2f : 1", check.ratio)

private fun minText(check: PairCheck): String = String.format(Locale.US, "needs %.2f", check.min)

@Composable
private fun CheckLines(checks: List<PairCheck>) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (check in checks) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(check.name, style = TonalType.RowSub, modifier = Modifier.weight(1f))
                Text(ratioText(check), style = TonalType.RowSub, color = if (check.ok) TonalColors.Muted else TonalColors.Error)
                Text(minText(check), style = TonalType.RowSub, color = TonalColors.Subtle)
            }
        }
    }
}

@Composable
internal fun ChecksDialog(look: PhotoLook, onDismiss: () -> Unit) {
    ThemeDialog(onDismiss) {
        Text("Readability", style = TonalType.DialogTitle)
        Text(look.label, style = TonalType.DialogSupport)
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            CheckLines(look.pairs)
            Text("Surfaces against each other", style = TonalType.Heading)
            CheckLines(look.separation)
        }
        DialogDismiss("Close", onDismiss)
    }
}
