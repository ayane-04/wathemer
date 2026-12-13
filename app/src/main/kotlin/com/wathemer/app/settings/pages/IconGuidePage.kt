// The icon guide page: the steps, the rules, the template and import buttons, the main icons on folded cards with their numbered pictures, and the way to the full list.
package com.wathemer.app.settings.pages

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.registry.Setting
import com.wathemer.app.settings.tonal.Glyph
import com.wathemer.app.settings.tonal.GlyphIcon
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.NoteRow
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalPage
import com.wathemer.app.settings.tonal.TonalType
import com.wathemer.app.settings.tonal.actionRow
import com.wathemer.app.settings.tonal.foldToggle
import com.wathemer.app.util.IconGuide
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ── The page ──

/** Extras > Icons > How to make an icon pack. */
@Composable
fun ExtrasIconGuidePage() {
    val host = LocalPageHost.current
    val context = LocalContext.current
    val copy = rememberNameCopier()
    val importer = rememberIconPackImport()
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val artOf = remember(context, dark) { { shot: IconGuide.Shot -> findArt(context, shot.name, dark) } }
    val save = rememberTemplateSaver(IconGuide.TEMPLATE_FILE, IconGuide::writeTemplate)

    IconGuideContent(
        onSaveTemplate = save,
        onImport = { importer.start() },
        onCopy = copy,
        onSeeAll = { host.nav.push(Screen.ExtrasIconList) },
        artOf = artOf,
    )
    importer.ReportDialog()
}

// One bit per picture, so the open cards are a plain number that survives a rotation.
private fun Int.hasBit(index: Int): Boolean = ((this shr index) and 1) == 1

private fun Int.flipBit(index: Int): Int = this xor (1 shl index)

/** The page without its actions; [artOf] finds a picture's art, and [initialOpen] names the cards that start open, so a preview can draw them. */
@Composable
internal fun IconGuideContent(
    onSaveTemplate: () -> Unit,
    onImport: () -> Unit,
    onCopy: (String) -> Unit,
    onSeeAll: () -> Unit,
    artOf: (IconGuide.Shot) -> ShotArt? = { null },
    initialOpen: Set<String> = emptySet(),
) {
    var open by rememberSaveable {
        mutableIntStateOf(IconGuide.SHOTS.indices.fold(0) { bits, i -> if (IconGuide.SHOTS[i].name in initialOpen) bits.flipBit(i) else bits })
    }
    // Kept while the card is open, so a picture that scrolls away and comes back is not read or decoded again; folding lets go of the pixels.
    val arts = remember(artOf) { HashMap<String, ShotArt?>() }
    val pixels = remember(artOf) { mutableStateMapOf<String, ImageBitmap>() }
    // A picture that would not decode stays given up until its card is folded, so scrolling back to it does not try again.
    val failed = remember(artOf) { mutableStateSetOf<String>() }
    fun artFor(shot: IconGuide.Shot): ShotArt? = if (arts.containsKey(shot.name)) arts[shot.name] else artOf(shot).also { arts[shot.name] = it }
    TonalPage(Screen.ExtrasIconGuide) {
        heading("Three steps")
        group { tile("steps") { GuideSteps(IconGuide.STEPS) } }
        heading("Rules")
        group { tile("rules") { GuideRules(IconGuide.RULES) } }
        group {
            actionRow("save", { "Save template" }, glyph = Glyph.Save, setting = Setting.ICONS_SAVE_TEMPLATE) { onSaveTemplate() }
            actionRow("import", { "Import icon pack" }, glyph = Glyph.Plus) { onImport() }
        }
        heading("Main icons")
        note("main") { NoteRow("Open a screen to see its icons by number. Tap a row to copy its file name.") }
        IconGuide.SHOTS.forEachIndexed { index, shot ->
            val shown = open.hasBit(index)
            group {
                tile("card:${shot.name}") {
                    GuideCardHeader(shot.title, shot.marks.size, shown) {
                        if (open.hasBit(index)) {
                            pixels.remove(shot.name)
                            failed.remove(shot.name)
                        }
                        open = open.flipBit(index)
                    }
                }
                if (shown) {
                    // A picture the app does not have is a tile with no height, which takes no room and leaves the shapes of the rows as they are.
                    tile("picture:${shot.name}") { ShotPicture(shot, artFor(shot), pixels, failed) { open.hasBit(index) } }
                    shot.marks.forEachIndexed { i, mark ->
                        val row = IconGuide.row(mark.key) ?: return@forEachIndexed
                        tile("legend:${shot.name}:$i", onClick = { onCopy(row.file) }) { GuideLegendRow(i + 1, row) }
                    }
                }
            }
            if (shown) shot.note?.let { text -> note("note:${shot.name}") { NoteRow(text) } }
        }
        heading("Other icons")
        group {
            actionRow("all", { "See all ${IconGuide.count()} icons" }, summary = { "Every file name, with WhatsApp's own picture" }, glyph = Glyph.Icons) { onSeeAll() }
        }
    }
}

// ── The cards ──

@Composable
private fun GuideCardHeader(title: String, count: Int, open: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier
            .foldToggle(open, onToggle)
            .fillMaxWidth()
            .heightIn(min = TonalDims.RowMin)
            .padding(horizontal = TonalDims.RowPadH, vertical = TonalDims.RowPadV),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TonalDims.RowGap),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TonalDims.RowTextGap)) {
            Text(title, style = TonalType.RowTitle)
            Text(if (count == 1) "1 icon" else "$count icons", style = TonalType.RowSub)
        }
        GlyphIcon(Glyph.ChevronRight, TonalColors.Muted, TonalDims.NoteGlyph, Modifier.rotate(if (open) 90f else 0f))
    }
}

@Composable
private fun GuideLegendRow(number: Int, row: IconGuide.Row) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = TonalDims.RowMinCompact).padding(horizontal = TonalDims.RowPadH, vertical = TonalDims.RowPadVCompact),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TonalDims.RowGap),
    ) {
        NumberDisc(number)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TonalDims.RowTextGap)) {
            Text(row.entry.label, style = TonalType.RowTitle)
            Text(row.file, style = GuideFileName)
            row.onFile?.let { Text(it, style = GuideFileName) }
        }
    }
}

private val DiscSize = 20.dp
private val DiscFigure = 11.dp

// The figure keeps its size whatever the font scale, so it always fits the disc.
@Composable
private fun NumberDisc(number: Int, modifier: Modifier = Modifier) {
    val figure = with(LocalDensity.current) { DiscFigure.toSp() }
    Box(modifier.size(DiscSize).background(TonalColors.Coral, CircleShape), contentAlignment = Alignment.Center) {
        Text("$number", style = TonalType.Bubble.copy(fontSize = figure, fontWeight = FontWeight.Bold))
    }
}

// ── The pictures ──

/** What a picture gives the page: its shape (width over height) from the first frame, so its tile has its height before the pixels come, and [load] for them at the width it is drawn. */
internal class ShotArt(val ratio: Float, val load: suspend (width: Int) -> ImageBitmap?)

// Looked up by name, so a build without the file has no picture; the shape is read from the file's header here, the pixels later off the main thread.
private fun findArt(context: Context, name: String, dark: Boolean): ShotArt? = runCatching {
    val res = context.resources
    for (drawable in IconGuide.pictureDrawables(name, dark)) {
        val id = res.getIdentifier(drawable, "drawable", context.packageName)
        if (id == 0) continue
        val bounds = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
            inScaled = false
        }
        BitmapFactory.decodeResource(res, id, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) continue
        val fileWidth = bounds.outWidth
        return@runCatching ShotArt(bounds.outWidth.toFloat() / bounds.outHeight) { width ->
            withContext(Dispatchers.IO) {
                // Graphics memory only, uploaded here and not in the frame that first draws it; a software canvas cannot draw it.
                val options = BitmapFactory.Options().apply {
                    inScaled = false
                    inSampleSize = sampleFor(fileWidth, width)
                    inPreferredConfig = Bitmap.Config.HARDWARE
                }
                runCatching { BitmapFactory.decodeResource(res, id, options)?.asImageBitmap() }.getOrNull()
            }
        }
    }
    null
}.getOrNull()

// A power of two, which no decoder rounds, and the largest that leaves the picture at least as wide as it is drawn.
private fun sampleFor(fileWidth: Int, width: Int): Int {
    var sample = 1
    while (width > 0 && fileWidth / (sample * 2) >= width) sample *= 2
    return sample
}

/** The picture of [shot] with a disc on each of its marks, placed from the size the picture is drawn at; nothing, and no height, when the app has none or it will not read. */
@Composable
private fun ShotPicture(shot: IconGuide.Shot, art: ShotArt?, pixels: MutableMap<String, ImageBitmap>, failed: MutableSet<String>, wanted: () -> Boolean) {
    if (art == null || shot.name in failed) return
    // Known after the first layout; the decode waits for it to pick how far to scale the picture down.
    var drawnWidth by remember { mutableIntStateOf(0) }
    LaunchedEffect(art, drawnWidth) {
        if (drawnWidth > 0 && pixels[shot.name] == null) {
            val loaded = art.load(drawnWidth)
            // A card folded while this decoded keeps nothing, or the fold would not let go of the pixels.
            if (wanted()) {
                if (loaded == null) failed.add(shot.name) else pixels[shot.name] = loaded
            }
        }
    }
    val picture = pixels[shot.name]
    val shape = RoundedCornerShape(TonalDims.CellArtRadius)
    val disc = with(LocalDensity.current) { DiscSize.roundToPx() }
    Layout(
        content = {
            Box(Modifier.clip(shape).border(TonalDims.RingWidth, TonalColors.Line9, shape).background(TonalColors.PreviewBg)) {
                if (picture != null) Image(picture, contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
            }
            if (picture != null) {
                for (i in shot.marks.indices) NumberDisc(i + 1, Modifier.clearAndSetSemantics {})
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .padding(TonalDims.CellArtInset)
            .onSizeChanged { drawnWidth = it.width }
            .semantics(mergeDescendants = true) { contentDescription = "${shot.title}, icons numbered 1 to ${shot.marks.size}" },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val height = (width / art.ratio).roundToInt()
        val frame = measurables[0].measure(Constraints.fixed(width, height))
        val discs = measurables.drop(1).map { it.measure(Constraints.fixed(disc, disc)) }
        layout(width, height) {
            frame.place(0, 0)
            discs.forEachIndexed { i, placeable ->
                val mark = shot.marks[i]
                placeable.place((mark.x * width).roundToInt() - disc / 2, (mark.y * height).roundToInt() - disc / 2)
            }
        }
    }
}
