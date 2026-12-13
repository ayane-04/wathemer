package com.wathemer.app.settings.preview

import android.graphics.BitmapFactory
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wathemer.app.R
import com.wathemer.app.settings.components.BitmapIcon
import com.wathemer.app.settings.components.Palette
import com.wathemer.app.settings.prefs.BubbleStyles
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.prefs.TickStyles
import com.wathemer.app.util.FillGradient

// ── Bubble primitives with real text ────────────────────────

/** Nine-patch or stock rounded-rect bubble bg; never tint colour artwork, mirrors BubbleShapes.tintUnlessColourArt. */
private fun Modifier.bubbleBg(
    shape: Drawable?,
    bg: Color,
    rounded: RoundedCornerShape,
    tintable: Boolean = true,
    gradient: FillGradient? = null,
): Modifier =
    if (shape != null) {
        drawBehind {
            shape.setBounds(0, 0, size.width.toInt(), size.height.toInt())
            drawIntoCanvas { c ->
                val canvas = c.nativeCanvas
                if (gradient != null && tintable) {
                    // A shader on the nine-patch's own paint is dropped, so the gradient goes over its alpha in a layer.
                    val layer = canvas.saveLayer(0f, 0f, size.width, size.height, null)
                    shape.colorFilter = null
                    shape.draw(canvas)
                    val axis = FillGradient.axis(gradient.dir, size.width, size.height)
                    val paint = Paint().apply {
                        shader = LinearGradient(axis[0], axis[1], axis[2], axis[3], gradient.from, gradient.to, Shader.TileMode.CLAMP)
                        xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
                    }
                    canvas.drawRect(0f, 0f, size.width, size.height, paint)
                    canvas.restoreToCount(layer)
                } else {
                    shape.colorFilter = if (tintable) PorterDuffColorFilter(bg.toArgb(), PorterDuff.Mode.SRC_IN) else null
                    shape.draw(canvas)
                }
            }
        }
    } else {
        fillBackground(gradient, bg, rounded)
    }

/** Must mirror BubbleShapes.isColourArtwork exactly; if the thresholds drift the grid stops predicting WhatsApp. */
@Composable
private fun rememberIsColourArt(style: Int, dir: String): Boolean {
    val ctx = LocalContext.current
    return remember(style, dir) {
        if (style <= 0) return@remember false
        val name = (BubbleStyles.assetPrefix(style) ?: return@remember false) + "_balloon_${dir}_normal"
        val id = ctx.resources.getIdentifier(name, "drawable", ctx.packageName)
        if (id == 0) return@remember false
        val bmp = runCatching {
            BitmapFactory.decodeResource(
                ctx.resources, id,
                BitmapFactory.Options().apply { inSampleSize = 4 },
            )
        }.getOrNull() ?: return@remember false
        var opaque = 0; var sat = 0; var sr = 0L; var sg = 0L; var sb = 0L
        for (y in 0 until bmp.height) for (x in 0 until bmp.width) {
            val p = bmp.getPixel(x, y)
            if ((p ushr 24) < 128) continue
            opaque++
            val r = (p shr 16) and 0xFF; val g = (p shr 8) and 0xFF; val b = p and 0xFF
            sr += r; sg += g; sb += b
            if (maxOf(r, g, b) - minOf(r, g, b) > 40) sat++
        }
        bmp.recycle()
        if (opaque == 0) return@remember false
        val mr = (sr / opaque).toInt(); val mg = (sg / opaque).toInt(); val mb = (sb / opaque).toInt()
        (sat * 100 / opaque > 5) || (maxOf(mr, mg, mb) - minOf(mr, mg, mb) > 12)
    }
}

/** Content region of the nine-patch plus a margin, so text clears tail and border; tail-aware if it has none, uniform with no nine-patch. */
@Composable
private fun bubbleContentPadding(shape: Drawable?, tailStart: Boolean): PaddingValues {
    if (shape == null) return PaddingValues(horizontal = 9.dp, vertical = 5.dp)
    val density = LocalDensity.current
    val r = remember(shape) {
        val rect = Rect()
        val ok = shape.getPadding(rect)
        if (ok && (rect.left or rect.top or rect.right or rect.bottom) != 0) rect else null
    }
    return if (r != null) {
        with(density) {
            PaddingValues(
                start = r.left.toDp() + 4.dp,
                top = r.top.toDp() + 4.dp,
                end = r.right.toDp() + 4.dp,
                bottom = r.bottom.toDp() + 4.dp,
            )
        }
    } else if (tailStart) {
        PaddingValues(start = 18.dp, top = 9.dp, end = 12.dp, bottom = 9.dp)
    } else {
        PaddingValues(start = 12.dp, top = 9.dp, end = 18.dp, bottom = 9.dp)
    }
}

@Composable
private fun rememberBubbleShape(style: Int, dir: String): Drawable? {
    val ctx = LocalContext.current
    return remember(style, dir) {
        val prefix = BubbleStyles.assetPrefix(style)
        if (prefix == null) {
            null
        } else {
            val id = ctx.resources.getIdentifier(
                "${prefix}_balloon_${dir}_normal", "drawable", ctx.packageName,
            )
            if (id == 0) null else ctx.getDrawable(id)
        }
    }
}

/** Single-bubble preview for the Bubble shape screen: just the edited side, tinted shape, auto-contrast text. */
@Composable
fun SingleBubblePreview(isOutgoing: Boolean, style: Int, tint: Color, modifier: Modifier = Modifier, gradient: FillGradient? = null) {
    val dir = if (isOutgoing) "outgoing" else "incoming"
    val shape = rememberBubbleShape(style, dir)
    // Colour artwork is drawn untinted, so the preview matches what WhatsApp will render.
    val tintable = !rememberIsColourArt(style, dir)
    // onColorFor ignores alpha, so composite over the real backdrop here; do not fix onColorFor, chatPalette's accent sits elsewhere.
    // A gradient's text colour is picked from its middle.
    val ground = if (gradient == null) tint else lerp(Color(gradient.from), Color(gradient.to), 0.5f)
    val onTint = onColorFor(ground.compositeOver(Palette.Bg).toArgb())
    val dateColor = onTint.copy(alpha = 0.6f)
    Box(modifier = modifier.fillMaxSize().padding(14.dp), contentAlignment = Alignment.Center) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = if (isOutgoing) Arrangement.End else Arrangement.Start,
        ) {
            if (isOutgoing) {
                OutgoingBubble(tint, onTint, dateColor, "Sounds good!", "10:14", shape = shape, tintable = tintable, gradient = gradient)
            } else {
                IncomingBubble(tint, onTint, dateColor, "Hey, are you home?", "10:14", shape = shape, tintable = tintable, gradient = gradient)
            }
        }
    }
}

@Composable
private fun IncomingBubble(
    bg: Color,
    textColor: Color,
    dateColor: Color,
    text: String,
    time: String,
    shape: Drawable? = null,
    tintable: Boolean = true,
    gradient: FillGradient? = null,
) {
    Box(
        modifier = Modifier
            .widthIn(min = 60.dp, max = 240.dp)
            .bubbleBg(shape, bg, RoundedCornerShape(topStart = 3.dp, topEnd = 10.dp, bottomEnd = 10.dp, bottomStart = 10.dp), tintable, gradient)
            .padding(bubbleContentPadding(shape, tailStart = true)),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(text, color = textColor, fontSize = 11.sp, lineHeight = 14.sp)
            Text(time, color = dateColor, fontSize = 8.sp, modifier = Modifier.align(Alignment.End).padding(top = 1.dp))
        }
    }
}

@Composable
private fun OutgoingBubble(
    bg: Color,
    textColor: Color,
    dateColor: Color,
    text: String,
    time: String,
    shape: Drawable? = null,
    tintable: Boolean = true,
    gradient: FillGradient? = null,
) {
    Box(
        modifier = Modifier
            .widthIn(min = 60.dp, max = 240.dp)
            .bubbleBg(shape, bg, RoundedCornerShape(topStart = 10.dp, topEnd = 3.dp, bottomEnd = 10.dp, bottomStart = 10.dp), tintable, gradient)
            .padding(bubbleContentPadding(shape, tailStart = false)),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(text, color = textColor, fontSize = 11.sp, lineHeight = 14.sp)
            Row(modifier = Modifier.align(Alignment.End).padding(top = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(time, color = dateColor, fontSize = 8.sp)
                Spacer(Modifier.size(4.dp))
                DoubleTick(dateColor)
            }
        }
    }
}

// ── Glyphs ───────────────────────────────────────────────

@Composable
internal fun BackArrow(tint: Color) = BitmapIcon(R.drawable.ic_ui_back, tint, 15.dp)

@Composable
internal fun VideoIcon(tint: Color) = BitmapIcon(R.drawable.ic_wa_video, tint, 16.dp)

@Composable
internal fun PhoneIcon(tint: Color) = BitmapIcon(R.drawable.ic_wa_phone, tint, 13.dp)

@Composable
internal fun MenuDotsIcon(tint: Color) {
    Canvas(modifier = Modifier.size(width = 4.dp, height = 14.dp)) {
        val w = size.width; val h = size.height
        val r = 1.4.dp.toPx()
        drawCircle(tint, r, center = Offset(w / 2, h * 0.2f))
        drawCircle(tint, r, center = Offset(w / 2, h * 0.5f))
        drawCircle(tint, r, center = Offset(w / 2, h * 0.8f))
    }
}

@Composable
internal fun EmojiIcon(tint: Color) = BitmapIcon(R.drawable.ic_wa_emoji, tint, 14.dp)

@Composable
internal fun AttachIcon(tint: Color) = BitmapIcon(R.drawable.ic_wa_attach, tint, 13.dp)

@Composable
internal fun CameraIcon(tint: Color) = BitmapIcon(R.drawable.ic_wa_camera, tint, 13.dp)

@Composable
internal fun DoubleTick(tint: Color) {
    Canvas(modifier = Modifier.size(width = 11.dp, height = 7.dp)) {
        val w = size.width; val h = size.height
        val s = 1.1.dp.toPx()
        drawLine(tint, Offset(0f, h * 0.5f), Offset(w * 0.3f, h * 0.95f), s)
        drawLine(tint, Offset(w * 0.3f, h * 0.95f), Offset(w * 0.7f, h * 0.05f), s)
        drawLine(tint, Offset(w * 0.32f, h * 0.5f), Offset(w * 0.62f, h * 0.95f), s)
        drawLine(tint, Offset(w * 0.62f, h * 0.95f), Offset(w, h * 0.05f), s)
    }
}

@Composable
internal fun ThinRule(color: Color) {
    Box(modifier = Modifier.fillMaxWidth().height(0.5.dp).background(color))
}

/** Picker-grid thumb: real nine-patch under the hook's tint rule; cheap, the grid shows NAMES.size cells one side at a time. */
@Composable
fun BubbleThumb(style: Int, isOutgoing: Boolean, tint: Color, modifier: Modifier = Modifier, gradient: FillGradient? = null) {
    val dir = if (isOutgoing) "outgoing" else "incoming"
    val shape = rememberBubbleShape(style, dir) ?: return
    val tintable = !rememberIsColourArt(style, dir)
    Box(
        modifier = modifier
            .widthIn(min = 52.dp, max = 96.dp)
            .fillMaxWidth()
            .height(46.dp)
            .bubbleBg(shape, tint, RoundedCornerShape(8.dp), tintable, gradient),
    )
}

// ── Receipt tick artwork ─────────────────────────────────────

/** The mock's text runs at about seven tenths of WhatsApp's, so its ticks do too. */
internal const val PREVIEW_TICK_SCALE = 0.7f

/** A style's glyph for one state from the module's own resources, or null for stock or a state the pack lacks. */
@Composable
internal fun rememberTickArt(style: Int, state: TickStyles.State): Drawable? {
    val ctx = LocalContext.current
    return remember(style, state) {
        val name = TickStyles.assetName(style, state, media = false) ?: return@remember null
        val id = ctx.resources.getIdentifier(name, "drawable", ctx.packageName)
        if (id == 0) null else ctx.getDrawable(id)
    }
}

/** Draws [art] the way the hook sizes it: capped in height, smaller art at its own size, then [scale] for the mock. */
@Composable
internal fun TickArt(art: Drawable, scale: Float = 1f, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val (w, h) = with(density) {
        val cap = TickStyles.MAX_HEIGHT_DP.dp.toPx()
        val ih = art.intrinsicHeight.toFloat().coerceAtLeast(1f)
        val iw = art.intrinsicWidth.toFloat().coerceAtLeast(1f)
        val s = (if (ih > cap) cap / ih else 1f) * scale
        (iw * s).toDp() to (ih * s).toDp()
    }
    Canvas(modifier = modifier.size(w, h)) {
        art.setBounds(0, 0, size.width.toInt(), size.height.toInt())
        drawIntoCanvas { c -> art.draw(c.nativeCanvas) }
    }
}

/** Picker-grid thumb: delivered beside read, at row size. */
@Composable
fun TickThumb(style: Int, modifier: Modifier = Modifier) {
    val delivered = rememberTickArt(style, TickStyles.State.DELIVERED)
    val read = rememberTickArt(style, TickStyles.State.READ)
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        delivered?.let { TickArt(it) }
        read?.let { TickArt(it) }
    }
}

/** Three outgoing bubbles, sent, delivered and read, in the chosen style; stock draws the mock's own glyphs. */
@Composable
fun TickStylePreview(style: Int, modifier: Modifier = Modifier) {
    val snap = LocalThemeSnapshot.current.value
    val tint = Color(snap.bubbleRightBg.let { if (it != 0) it else snap.primary })
    val gradient = snap.fillOf(Prefs.BUBBLE_RIGHT_BG, snap.bubbleRightBg)
    val onTint = onColorFor((if (gradient == null) tint else lerp(Color(gradient.from), Color(gradient.to), 0.5f)).compositeOver(Palette.Bg).toArgb())
    val dateColor = onTint.copy(alpha = 0.6f)
    val seen = if (snap.tickSeenColor != 0) Color(snap.tickSeenColor) else Color(0xFF53BDEB)
    val unseen = if (snap.tickUnseenColor != 0) Color(snap.tickUnseenColor) else dateColor
    Column(
        modifier = modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = Alignment.End,
    ) {
        TickBubble(tint, onTint, dateColor, "Sent", style, TickStyles.State.SENT, unseen, gradient)
        TickBubble(tint, onTint, dateColor, "Delivered", style, TickStyles.State.DELIVERED, unseen, gradient)
        TickBubble(tint, onTint, dateColor, "Read", style, TickStyles.State.READ, seen, gradient)
    }
}

@Composable
private fun TickBubble(bg: Color, textColor: Color, dateColor: Color, text: String, style: Int, state: TickStyles.State, stockTint: Color, gradient: FillGradient?) {
    val art = rememberTickArt(style, state)
    Row(
        modifier = Modifier
            .widthIn(min = 60.dp)
            .fillBackground(gradient, bg, RoundedCornerShape(topStart = 10.dp, topEnd = 3.dp, bottomEnd = 10.dp, bottomStart = 10.dp))
            .padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(text, color = textColor, fontSize = 11.sp, lineHeight = 14.sp)
        Spacer(Modifier.size(8.dp))
        Text("10:14", color = dateColor, fontSize = 8.sp)
        Spacer(Modifier.size(4.dp))
        when {
            art != null -> TickArt(art, scale = PREVIEW_TICK_SCALE)
            state == TickStyles.State.SENT -> SingleTick(stockTint)
            else -> DoubleTick(stockTint)
        }
    }
}

@Composable
private fun SingleTick(tint: Color) {
    Canvas(modifier = Modifier.size(width = 8.dp, height = 7.dp)) {
        val w = size.width; val h = size.height
        val s = 1.1.dp.toPx()
        drawLine(tint, Offset(0f, h * 0.5f), Offset(w * 0.4f, h * 0.95f), s)
        drawLine(tint, Offset(w * 0.4f, h * 0.95f), Offset(w, h * 0.05f), s)
    }
}
