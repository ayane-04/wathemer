// The theme store's card for a theme, a wallpaper or an icon pack, and the picture every store page draws.
package com.wathemer.app.settings.pages

import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.wathemer.app.settings.tonal.Glyph
import com.wathemer.app.settings.tonal.GlyphIcon
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalPress
import com.wathemer.app.settings.tonal.TonalType
import com.wathemer.app.store.StoreAsset
import com.wathemer.app.store.StoreItem
import com.wathemer.app.store.StoreKind
import com.wathemer.app.store.StoreSession

// ── Pictures ─────────────────────────────────────────────────────────────

/** A store picture decoded at the size it is drawn; a plain surface until it arrives, and if it never does. */
@Composable
internal fun StoreImage(asset: StoreAsset, modifier: Modifier, scale: ContentScale) {
    val context = LocalContext.current
    val source = LocalStoreSource.current
    BoxWithConstraints(modifier.background(TonalColors.PreviewBg)) {
        val w = if (constraints.hasBoundedWidth) constraints.maxWidth else 360
        val h = if (constraints.maxHeight != Constraints.Infinity) constraints.maxHeight else w * 16 / 9
        // Keyed by picture and width, so a slot that is handed another picture never keeps showing the last one.
        val bitmap = remember(asset.sha256, w) { mutableStateOf(source.cachedImage(asset, w)) }
        LaunchedEffect(bitmap) {
            if (bitmap.value == null) bitmap.value = source.image(context, asset, w, h)
        }
        bitmap.value?.let { b ->
            val image = remember(b) { b.asImageBitmap() }
            Image(image, contentDescription = null, contentScale = scale, modifier = Modifier.fillMaxSize())
        }
    }
}

// ── The card ─────────────────────────────────────────────────────────────

private val CardShape = RoundedCornerShape(TonalDims.CellRadius)
private val TextTop = 9.dp
private val TextSide = 11.dp
private val TextBottom = 11.dp
private val LineGap = 1.dp
private const val PORTRAIT_ASPECT = 9f / 16f
private const val PACK_ASPECT = 330f / 233f
private val MarkInset = 8.dp
private val BadgeSize = 22.dp
private val BadgeCheck = 14.dp
private val BadgeRingWidth = 2.dp
private val PillHeight = 22.dp
private val PillPadH = 8.dp
private val BarHeight = 4.dp
private val BadgeRing = Color.Black.copy(alpha = 0.35f)
private val PillFill = Color.Black.copy(alpha = 0.55f)
private val BarTrack = Color.Black.copy(alpha = 0.5f)
private const val UPDATE = "Update"

/** What this phone keeps of an entry; it decides the mark on the picture and the line under the name. */
private enum class Held(val label: String?) {
    None(null),
    TooNew("Needs a newer WaThemer"),
    InUse("In use"),
    Saved("Saved"),
    Older(UPDATE),
}

private fun heldOf(item: StoreItem, have: StoreHave): Held = when {
    !item.usable -> Held.TooNew
    have.inUse(item) -> Held.InUse
    have.holds(item) && have.versionOf(item) >= item.version -> Held.Saved
    have.holds(item) -> Held.Older
    else -> Held.None
}

private fun lineOf(held: Held, running: StoreSession.Download.Running?): String? = when {
    running == null -> held.label
    running.size > 0 -> "${(running.received * 100 / running.size).coerceIn(0L, 100L)}%"
    else -> "Downloading"
}

/** One entry of any kind: the picture at the kind's shape, then the name and one line, [width] wide. */
@Composable
internal fun StoreCard(item: StoreItem, have: StoreHave, download: StoreSession.Download?, width: Dp, onClick: () -> Unit) {
    val context = LocalContext.current
    val running = download as? StoreSession.Download.Running
    val held = heldOf(item, have)
    val state = lineOf(held, running)
    val sizeText = remember(item.fileSize) { Formatter.formatShortFileSize(context, item.fileSize) }
    Column(
        Modifier
            .width(width)
            .clip(CardShape)
            .background(TonalColors.Tile)
            .clickable(interactionSource = null, indication = TonalPress, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = "${item.name} by ${item.author}" + (state?.let { ", $it" } ?: "")
            },
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(if (item.kind == StoreKind.PACK) PACK_ASPECT else PORTRAIT_ASPECT)) {
            StoreImage(item.thumb, Modifier.fillMaxSize(), ContentScale.Crop)
            // Top start holds Update and nothing else: the corner is kept for a dynamic wallpaper's badge.
            when {
                running != null -> ProgressBar(if (running.size > 0) (running.received.toFloat() / running.size).coerceIn(0f, 1f) else 0f)
                held == Held.Saved || held == Held.InUse -> CheckBadge()
                held == Held.Older -> UpdatePill()
                else -> Unit
            }
        }
        Column(Modifier.padding(start = TextSide, top = TextTop, end = TextSide, bottom = TextBottom)) {
            Text(item.name, style = TonalType.CardName, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false)
            Text(
                state ?: sizeText,
                style = if (state != null) TonalType.CardState else TonalType.PickLabel,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                softWrap = false,
                modifier = Modifier.padding(top = LineGap),
            )
        }
    }
}

@Composable
private fun BoxScope.CheckBadge() {
    Box(
        Modifier
            .align(Alignment.TopEnd)
            .padding(top = MarkInset, end = MarkInset)
            .size(BadgeSize)
            .drawBehind {
                drawCircle(BadgeRing, radius = size.minDimension / 2f + BadgeRingWidth.toPx())
                drawCircle(TonalColors.Coral)
            },
        contentAlignment = Alignment.Center,
    ) {
        GlyphIcon(Glyph.Check, Color.White, BadgeCheck)
    }
}

@Composable
private fun BoxScope.UpdatePill() {
    Box(
        Modifier
            .align(Alignment.TopStart)
            .padding(top = MarkInset, start = MarkInset)
            .heightIn(min = PillHeight)
            .background(PillFill, CircleShape)
            .padding(horizontal = PillPadH),
        contentAlignment = Alignment.Center,
    ) {
        Text(UPDATE, style = TonalType.Pill, maxLines = 1, softWrap = false)
    }
}

/** The download's progress along the bottom of the picture, filled from the start edge. */
@Composable
private fun BoxScope.ProgressBar(fraction: Float) {
    Box(
        Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .height(BarHeight)
            .drawBehind {
                drawRect(BarTrack)
                val w = size.width * fraction
                val x = if (layoutDirection == LayoutDirection.Rtl) size.width - w else 0f
                drawRect(TonalColors.Coral, topLeft = Offset(x, 0f), size = Size(w, size.height))
            },
    )
}
