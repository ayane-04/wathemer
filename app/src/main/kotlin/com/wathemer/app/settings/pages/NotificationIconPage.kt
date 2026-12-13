// Extras > Icons > Notification icon: WhatsApp's own small icon, or a one-colour shape made from the user's picture, with a live preview.
package com.wathemer.app.settings.pages

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.toBitmap
import com.wathemer.app.hooks.wallpaper.BitmapDecoder
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.registry.Setting
import com.wathemer.app.settings.tonal.ActionRow
import com.wathemer.app.settings.tonal.Glyph
import com.wathemer.app.settings.tonal.GlyphIcon
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.NoteRow
import com.wathemer.app.settings.tonal.PickCell
import com.wathemer.app.settings.tonal.PreviewCard
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalPage
import com.wathemer.app.settings.tonal.actionRow
import com.wathemer.app.settings.tonal.sliderRow
import com.wathemer.app.settings.tonal.switchRow
import com.wathemer.app.util.HostPackages
import com.wathemer.app.util.NotifyIcon
import com.wathemer.app.util.NotifyIconCodec
import com.wathemer.app.util.NotifySilhouette
import com.yalantis.ucrop.UCrop
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val TAG = "WaThemer.NotifIcon"
private const val CROP_PREFIX = "ucrop_notif_"

/** The side of the picture the crop hands back, large enough for the 96 pixel mask to keep its detail. */
private const val CROP_SIDE = 256

/** A built-in one-colour shape: [res] is a vector drawable, baked white into the mask when the shape is picked. */
internal class NotifyShape(val id: String, val label: String, @param:DrawableRes val res: Int)

/** The built-in shapes in the order the page lists them; with none, the page shows no section for them. */
internal val NotifyShapes: List<NotifyShape> = emptyList()

/** What the Icons row says: the choice in force. */
internal fun notifIconLabel(prefs: Prefs): String = when (NotifyIcon.kindOf(prefs.notifIcon)) {
    NotifyIcon.Kind.STOCK -> "WhatsApp's own"
    NotifyIcon.Kind.OWN -> "Your picture"
    NotifyIcon.Kind.SHAPE -> NotifyShapes.firstOrNull { it.id == NotifyIcon.shapeId(prefs.notifIcon) }?.label ?: "A shape"
}

/** The cropped picture's pixels, kept while the user moves Detail and Invert. */
private class Picture(val pixels: IntArray, val width: Int, val height: Int)

private class IconTile(val label: String, val selected: Boolean, val art: @Composable () -> Unit, val onClick: () -> Unit)

@Composable
fun ExtrasNotificationIconPage() {
    val host = LocalPageHost.current
    val prefs = host.prefs
    val context = LocalContext.current

    var choice by remember { mutableStateOf(prefs.notifIcon) }
    var saved by remember { mutableStateOf(prefs.notifIconMask) }
    // Kept across a rotation: the path of the crop being worked on, and what the user set for it.
    var cropPath by rememberSaveable { mutableStateOf<String?>(null) }
    var detail by rememberSaveable { mutableStateOf(NotifySilhouette.DETAIL_DEFAULT) }
    var invert by rememberSaveable { mutableStateOf(false) }

    val picture by produceState<Picture?>(null, cropPath) {
        val path = cropPath
        value = if (path == null) null else withContext(Dispatchers.IO) { readPicture(path) }
        if (path != null && value == null) host.onMessage("Couldn't read that picture.")
    }
    val made by produceState<NotifySilhouette.Result?>(null, picture, detail, invert) {
        val p = picture
        value = if (p == null) null else withContext(Dispatchers.Default) { NotifySilhouette.make(p.pixels, p.width, p.height, detail, invert) }
    }
    val candidate: ImageBitmap? = remember(made) { (made as? NotifySilhouette.Result.Ok)?.let { maskBitmap(it.mask.pixels) } }

    val whatsApp = rememberWhatsAppGlyph()
    val kind = NotifyIcon.kindOf(choice)
    val savedMask = remember(saved) { NotifyIconCodec.decode(saved) }
    val savedBitmap = remember(savedMask) { savedMask?.asImageBitmap() }
    // A shape's picture is kept in the same place, so only an own picture is offered back as "Your picture".
    val ownText = saved.takeIf { it.isNotEmpty() && kind != NotifyIcon.Kind.SHAPE }
    val ownBitmap = if (ownText != null) savedBitmap else null
    val inUse = if (kind == NotifyIcon.Kind.STOCK) whatsApp else savedBitmap ?: whatsApp
    val accent = host.snapshot.value.primary.let { if (it == Prefs.DEFAULT_PRIMARY) STOCK_ACCENT else Color(it) }

    val cropLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        when {
            result.resultCode == Activity.RESULT_OK && result.data != null -> {
                val cropped = UCrop.getOutput(result.data!!)?.path
                if (cropped == null) {
                    Log.w(TAG, "crop returned OK with no output Uri")
                    host.onLongMessage("Couldn't read the cropped picture.")
                } else {
                    detail = NotifySilhouette.DETAIL_DEFAULT
                    invert = false
                    cropPath = cropped
                }
            }
            result.resultCode == UCrop.RESULT_ERROR -> {
                Log.w(TAG, "crop failed: ${result.data?.let { UCrop.getError(it) }}")
                host.onLongMessage("Couldn't crop that picture. Try another one.")
            }
        }
    }
    val pickLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            // A pick that never came back left its crop behind; the one in use stays.
            context.cacheDir.listFiles()?.forEach { if (it.name.startsWith(CROP_PREFIX) && it.absolutePath != cropPath) it.delete() }
            val temp = File(context.cacheDir, "$CROP_PREFIX${System.currentTimeMillis()}.png")
            val options = UCrop.Options().apply { setCompressionFormat(Bitmap.CompressFormat.PNG) }
            val intent = UCrop.of(uri, Uri.fromFile(temp))
                .withAspectRatio(1f, 1f)
                .withMaxResultSize(CROP_SIDE, CROP_SIDE)
                .withOptions(options)
                .getIntent(context)
            cropLauncher.launch(intent)
        }
    }

    fun choosePicture() {
        runCatching { pickLauncher.launch("image/*") }.onFailure { host.onMessage("No image picker on this phone.") }
    }

    fun use(next: String, text: String) {
        prefs.chooseNotifIcon(next, text)
        choice = next
        saved = text
    }

    // A tile is a choice among what is saved, so it also ends the work on a picture.
    fun pick(next: String, text: String) {
        cropPath = null
        use(next, text)
    }

    val result = made
    val savable = result is NotifySilhouette.Result.Ok
    val isSaved = remember(result, savedMask, kind) {
        result is NotifySilhouette.Result.Ok && kind == NotifyIcon.Kind.OWN && savedMask != null &&
            NotifySilhouette.sameShape(result.mask.pixels, pixelsOf(savedMask))
    }
    val status = when {
        result is NotifySilhouette.Result.Refused -> refusalText(result.why)
        savable && !isSaved -> "Not saved yet."
        else -> null
    }

    val tiles = buildList {
        add(IconTile("WhatsApp's own", kind == NotifyIcon.Kind.STOCK, { GlyphTile(whatsApp) }) { pick("", ownText.orEmpty()) })
        for (shape in NotifyShapes) {
            val on = choice == NotifyIcon.shapeChoice(shape.id)
            add(IconTile(shape.label, on, { ShapeTile(shape.res) }) {
                val text = bakeShape(context, shape)
                if (text == null) host.onMessage("Couldn't use that shape.") else pick(NotifyIcon.shapeChoice(shape.id), text)
            })
        }
        add(IconTile("Your picture", kind == NotifyIcon.Kind.OWN, { GlyphTile(ownBitmap, Glyph.Plus) }) {
            if (ownText != null) pick(NotifyIcon.CHOICE_OWN, ownText) else choosePicture()
        })
    }

    TonalPage(Screen.ExtrasNotificationIcon, preview = { NotifyPreview(candidate ?: inUse, accent) }) {
        note("where") { NoteRow("Your phone decides where it shows.") }
        block("tiles") { IconTiles(tiles) }
        heading("Your picture")
        group {
            actionRow("choose", { Setting.NOTIFICATION_ICON_PICTURE.title }, glyph = Glyph.Wallpaper, setting = Setting.NOTIFICATION_ICON_PICTURE) { choosePicture() }
            sliderRow(
                Setting.NOTIFICATION_ICON_DETAIL,
                value = { detail.toFloat() },
                onValueChange = { detail = it.roundToInt() },
                range = NotifySilhouette.DETAIL_MIN.toFloat()..NotifySilhouette.DETAIL_MAX.toFloat(),
                steps = NotifySilhouette.DETAIL_MAX - NotifySilhouette.DETAIL_MIN - 1,
                enabled = { picture != null },
                valueLabel = { "${it.toInt()}" },
            )
            switchRow(Setting.NOTIFICATION_ICON_INVERT, checked = { invert }, onCheckedChange = { invert = it }, enabled = { picture != null })
            tile("save") {
                Box(Modifier.alpha(if (savable) 1f else TonalDims.DimmedAlpha)) {
                    ActionRow(title = "Save", glyph = Glyph.Check) {
                        when (val now = made) {
                            is NotifySilhouette.Result.Ok -> {
                                val text = NotifyIconCodec.encode(now.mask.pixels)
                                if (text == null) {
                                    host.onMessage("Couldn't save that picture.")
                                } else {
                                    use(NotifyIcon.CHOICE_OWN, text)
                                    host.onMessage("Saved. New notifications use it.")
                                }
                            }
                            is NotifySilhouette.Result.Refused -> host.onMessage(refusalText(now.why))
                            null -> if (cropPath == null) host.onMessage("Choose a picture first.")
                        }
                    }
                }
            }
        }
        note("status") { if (status != null) NoteRow(status) }
    }
}

/** What to tell the user when a picture cannot become a one-colour shape, and what to try. */
private fun refusalText(why: NotifySilhouette.Refusal): String = when (why) {
    NotifySilhouette.Refusal.UNREADABLE -> "Couldn't read that picture."
    NotifySilhouette.Refusal.NOTHING -> "Nothing stands out from the background. Raise Detail, or try a bolder picture."
    NotifySilhouette.Refusal.WIDE -> "That shape is too wide. Crop it closer, or try a squarer picture."
    NotifySilhouette.Refusal.FILLED -> "That picture fills the whole square. Crop closer to the logo, or use one with a clear background."
    NotifySilhouette.Refusal.BUSY -> "Too busy for one colour. Try a simple logo or drawing, or raise Detail."
}

@Composable
private fun IconTiles(tiles: List<IconTile>) {
    Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(TonalDims.GridGap)) {
        for (row in tiles.chunked(TonalDims.GridColumns)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(TonalDims.GridGap)) {
                for (c in 0 until TonalDims.GridColumns) {
                    val tile = row.getOrNull(c)
                    if (tile == null) Spacer(Modifier.weight(1f)) else PickCell(tile.label, tile.selected, tile.onClick, Modifier.weight(1f)) { tile.art() }
                }
            }
        }
    }
}

/** A tile's picture: the icon white on a dark square, or [placeholder] while there is none. */
@Composable
private fun GlyphTile(bitmap: ImageBitmap?, placeholder: Glyph? = null) {
    Box(Modifier.size(TILE_SIDE).clip(RoundedCornerShape(14.dp)).background(TonalColors.PreviewBg), contentAlignment = Alignment.Center) {
        if (bitmap != null) {
            SmallGlyph(bitmap, Color.White, 30.dp)
        } else if (placeholder != null) {
            GlyphIcon(placeholder, TonalColors.Muted, 24.dp)
        } else {
            SmallGlyph(null, TonalColors.Muted, 30.dp)
        }
    }
}

@Composable
private fun ShapeTile(@DrawableRes res: Int) {
    Box(Modifier.size(TILE_SIDE).clip(RoundedCornerShape(14.dp)).background(TonalColors.PreviewBg), contentAlignment = Alignment.Center) {
        Image(painterResource(res), contentDescription = null, modifier = Modifier.size(30.dp), colorFilter = ColorFilter.tint(Color.White))
    }
}

private val TILE_SIDE = 56.dp

/** The icon in a status bar by night and by day, and as the badge on a notification card in the Accent. */
@Composable
private fun NotifyPreview(glyph: ImageBitmap?, accent: Color) {
    PreviewCard(TonalDims.PreviewPage, TonalColors.PreviewBg, TonalDims.PreviewPage) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatusChip(glyph, night = true, Modifier.weight(1f))
                StatusChip(glyph, night = false, Modifier.weight(1f))
            }
            CardMock(glyph, accent)
        }
    }
}

@Composable
private fun StatusChip(glyph: ImageBitmap?, night: Boolean, modifier: Modifier) {
    val fill = if (night) Color.Black else Color(0xFFF2F2F2)
    val ink = if (night) Color(0xFFE6E6E6) else Color(0xFF2B2B2B)
    Row(
        modifier.height(44.dp).clip(RoundedCornerShape(22.dp)).background(fill).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("12:15", style = TextStyle(fontSize = 14.sp, color = ink, fontWeight = FontWeight.Medium))
        SmallGlyph(glyph, ink, 20.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            repeat(3) { Box(Modifier.size(4.dp).background(ink, CircleShape)) }
        }
    }
}

@Composable
private fun CardMock(glyph: ImageBitmap?, accent: Color) {
    Row(
        Modifier.fillMaxWidth().height(84.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFF1E1E1E)).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(54.dp)) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF55555B)))
            Box(
                Modifier.size(24.dp).align(Alignment.BottomEnd).background(Color(0xFF2A2A2E), CircleShape),
                contentAlignment = Alignment.Center,
            ) { SmallGlyph(glyph, lerp(accent, Color.White, 0.3f), 14.dp) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("Alex", style = TextStyle(fontSize = 15.sp, color = Color.White, fontWeight = FontWeight.SemiBold))
            Text("Are you coming tonight?", style = TextStyle(fontSize = 13.sp, color = Color(0xFFB0B0B0)))
        }
    }
}

/** The icon's shape in [tint]; a dot stands in while there is nothing to show. */
@Composable
private fun SmallGlyph(bitmap: ImageBitmap?, tint: Color, size: Dp) {
    if (bitmap == null) {
        Box(Modifier.size(size * 0.5f).background(tint, CircleShape))
    } else {
        Image(bitmap, contentDescription = null, modifier = Modifier.size(size), colorFilter = ColorFilter.tint(tint), filterQuality = FilterQuality.Medium)
    }
}

/** WhatsApp's own small icon, read from the installed app so no copy of it ships here; null when neither app is installed. */
@Composable
private fun rememberWhatsAppGlyph(): ImageBitmap? {
    val context = LocalContext.current
    val glyph by produceState<ImageBitmap?>(null) { value = withContext(Dispatchers.IO) { loadWhatsAppGlyph(context) } }
    return glyph
}

private fun loadWhatsAppGlyph(context: Context): ImageBitmap? {
    for (pkg in HostPackages.ALL) {
        val bitmap = runCatching {
            val res = context.packageManager.getResourcesForApplication(pkg)
            val id = res.getIdentifier(NotifyIcon.LOGO_ENTRY, "drawable", pkg)
            if (id == 0) null else res.getDrawable(id, null)?.toBitmap(NotifySilhouette.SIZE, NotifySilhouette.SIZE)
        }.getOrNull()
        if (bitmap != null) return bitmap.asImageBitmap()
    }
    return null
}

private fun maskBitmap(pixels: IntArray): ImageBitmap =
    Bitmap.createBitmap(pixels, NotifySilhouette.SIZE, NotifySilhouette.SIZE, Bitmap.Config.ARGB_8888).asImageBitmap()

private fun pixelsOf(bitmap: Bitmap): IntArray = IntArray(bitmap.width * bitmap.height).also { bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height) }

private fun readPicture(path: String): Picture? = runCatching {
    val bitmap = BitmapDecoder.decodeScaled(File(path), CROP_SIDE, CROP_SIDE) ?: return@runCatching null
    val w = bitmap.width
    val h = bitmap.height
    val pixels = IntArray(w * h)
    bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
    Picture(pixels, w, h)
}.getOrNull()

/** The shape's vector drawn white into a mask the size the hook expects, as the saved text. */
private fun bakeShape(context: Context, shape: NotifyShape): String? = runCatching {
    val side = NotifySilhouette.SIZE
    val drawable = ResourcesCompat.getDrawable(context.resources, shape.res, context.theme)?.mutate() ?: return@runCatching null
    val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    drawable.setBounds(0, 0, side, side)
    drawable.setTint(AndroidColor.WHITE)
    drawable.draw(Canvas(bitmap))
    val pixels = IntArray(side * side)
    bitmap.getPixels(pixels, 0, side, 0, 0, side, side)
    for (i in pixels.indices) pixels[i] = (pixels[i] and 0xFF000000.toInt()) or 0x00FFFFFF
    NotifyIconCodec.encode(pixels)
}.getOrNull()

/** The Accent a card shows when none is set: the green WhatsApp sends. */
private val STOCK_ACCENT = Color(0xFF21C063)
