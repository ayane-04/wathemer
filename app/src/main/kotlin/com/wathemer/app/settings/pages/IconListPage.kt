// The full icon list on its own page: the groups folded, each icon beside WhatsApp's own picture of it, and a search.
package com.wathemer.app.settings.pages

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.tonal.LeadFrame
import com.wathemer.app.settings.tonal.NoteRow
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalPage
import com.wathemer.app.settings.tonal.TonalType
import com.wathemer.app.util.HostPackages
import com.wathemer.app.util.IconGuide
import com.wathemer.app.util.IconGuideTable
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

// ── The page ──

/** Extras > Icons > How to make an icon pack > All icons. */
@Composable
fun ExtrasIconListPage() {
    val copy = rememberNameCopier()
    // The pictures are only worth keeping while the page is open, and each visit looks at the WhatsApp installed then.
    DisposableEffect(Unit) {
        GuidePictures.release()
        onDispose { GuidePictures.release() }
    }
    IconListContent(onCopy = copy)
}

private const val SEARCH_KEY = "search"
private const val ICON_SEARCH_LABEL = "Search icons"

// One bit per group, so the open ones are a plain number that survives a rotation.
private fun Int.isOpen(group: Int): Boolean = ((this shr group) and 1) == 1

private fun Int.toggled(group: Int): Int = this xor (1 shl group)

/** The page without its actions, so a preview can open it with a search typed or groups open ([initialOpen] has a bit per group). */
@Composable
internal fun IconListContent(onCopy: (String) -> Unit, initialQuery: String = "", initialOpen: Int = 0) {
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    var open by rememberSaveable { mutableIntStateOf(initialOpen) }
    val searching = IconGuide.searching(query)
    val sections = remember(query) { IconGuide.sections(query) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    // Keeps the list above the keyboard, as the font picker's does.
    Box(Modifier.fillMaxSize().imePadding()) {
        TonalPage(Screen.ExtrasIconList, listState = listState) {
            block(SEARCH_KEY) { GuideSearchField(query, { query = it }, ICON_SEARCH_LABEL) { scope.launch { listState.scrollToSearch() } } }
            if (sections.isEmpty()) note("none") { NoteRow("No icons match.") }
            for (section in sections) {
                // A search opens every group it found something in; the header then has nothing to fold, so it takes no tap and has no state.
                val shown = searching || open.isOpen(section.index)
                val toggle = if (searching) null else ({ open = open.toggled(section.index) })
                val count = section.rows.size
                group {
                    tile("group:${section.index}") { GuideGroupHeader(section.title, count, if (count == 1) "1 icon" else "$count icons", shown, toggle) }
                    if (shown) {
                        for (row in section.rows) {
                            tile("icon:${row.entry.key}", onClick = { onCopy(row.file) }) { GuideIconRow(row) }
                        }
                    }
                }
            }
        }
    }
}

/** Puts the field at the top, where the results it makes stay above the keyboard. */
private suspend fun LazyListState.scrollToSearch() {
    val item = layoutInfo.visibleItemsInfo.firstOrNull { it.key == SEARCH_KEY } ?: return
    scrollToItem(item.index)
}

// ── A row of the list ──

@Composable
private fun GuideIconRow(row: IconGuide.Row) {
    val context = LocalContext.current
    val px = with(LocalDensity.current) { GuideGlyph.roundToPx() }
    // Keyed by icon and size, so a row that is handed another icon never keeps the last picture.
    val drawn = remember(row.entry.key, px) { mutableStateOf(GuidePictures.cached(row.entry.key, px)) }
    LaunchedEffect(drawn) {
        if (drawn.value == null) drawn.value = GuidePictures.load(context, row.entry, px)
    }
    val picture = drawn.value
    Row(
        Modifier.fillMaxWidth().heightIn(min = TonalDims.RowMin).padding(horizontal = TonalDims.RowPadH, vertical = TonalDims.RowPadV),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TonalDims.RowGap),
    ) {
        GuidePicture(picture)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TonalDims.RowTextGap)) {
            Text(row.entry.label, style = TonalType.RowTitle)
            Text(row.file, style = GuideFileName)
            row.onFile?.let { Text(it, style = GuideFileName) }
            Text(row.entry.description, style = TonalType.RowSub)
            // The dash alone reads as a fault, so a row without a picture says why.
            if (picture != null && picture.image == null) Text(picture.why, style = TonalType.RowSub)
        }
    }
}

private val GuideGlyph = 28.dp
private val GuideMissingWidth = 12.dp
private val GuideMissingHeight = 2.dp
private val GuideTint = ColorFilter.tint(TonalColors.Fg)

/** WhatsApp's own picture of the icon in the text colour; an empty frame while it comes, a dash when there is none. */
@Composable
private fun GuidePicture(picture: GuideDrawn?) {
    LeadFrame(ring = false) {
        Box(Modifier.fillMaxSize().background(TonalColors.PreviewBg), contentAlignment = Alignment.Center) {
            when {
                picture == null -> Unit
                picture.image != null -> Image(picture.image, contentDescription = null, modifier = Modifier.size(GuideGlyph), colorFilter = GuideTint)
                else -> Box(Modifier.size(GuideMissingWidth, GuideMissingHeight).background(TonalColors.Subtle, RoundedCornerShape(GuideMissingHeight / 2)))
            }
        }
    }
}

// ── WhatsApp's pictures ──

/** [image] is null for an icon WhatsApp has no picture of here, and [why] says so; that is kept too, so its row is not asked again. */
private class GuideDrawn(val image: ImageBitmap?, val bytes: Int, val why: String = "")

/** Each picture is drawn once at the size it shows, off the main thread and two at a time, from the first of the icon's names WhatsApp has. */
private object GuidePictures {

    private const val MAX_CACHE_BYTES = 4 * 1024 * 1024

    private val NONE = GuideDrawn(null, 0, "This WhatsApp has no picture of it")

    private val NOT_INSTALLED = GuideDrawn(null, 0, "WhatsApp is not installed on this phone")

    // Counted in bytes, as the store's pictures are.
    private val cache = object : LruCache<String, GuideDrawn>(MAX_CACHE_BYTES) {
        override fun sizeOf(key: String, value: GuideDrawn): Int = maxOf(1, value.bytes)
    }

    // Two draws at a time, as the store's pictures are.
    private val drawing = Semaphore(2)

    private class Host(val context: Context, val pkg: String)

    /** What the look at WhatsApp found; [host] is null when neither WhatsApp is there to see. */
    private class Looked(val host: Host?)

    private val looked = AtomicReference<Looked?>(null)

    private fun key(icon: String, px: Int) = "$icon@$px"

    fun cached(icon: String, px: Int): GuideDrawn? = cache.get(key(icon, px))

    /** Forgets the pictures and WhatsApp's resources, so the next visit looks at the WhatsApp that is installed then. */
    fun release() {
        cache.evictAll()
        looked.set(null)
    }

    suspend fun load(context: Context, entry: IconGuideTable.Entry, px: Int): GuideDrawn {
        cached(entry.key, px)?.let { return it }
        val app = context.applicationContext ?: context
        return drawing.withPermit {
            withContext(Dispatchers.IO) {
                cached(entry.key, px) ?: draw(app, entry, px).also { cache.put(key(entry.key, px), it) }
            }
        }
    }

    // Built outside any lock, so leaving the page never waits for it; two looks at once are harmless and the first to finish stays.
    private fun hostOf(app: Context): Host? {
        looked.get()?.let { return it.host }
        val found = Looked(open(app))
        return if (looked.compareAndSet(null, found)) found.host else looked.get()?.host ?: found.host
    }

    // WhatsApp, or Business when that is all there is; its application theme, so what its drawables take from the theme resolves.
    private fun open(app: Context): Host? {
        for (pkg in HostPackages.ALL) {
            val made = try {
                app.createPackageContext(pkg, 0)
            } catch (e: Exception) {
                continue
            }
            runCatching { made.applicationInfo.theme.takeIf { it != 0 }?.let { made.setTheme(it) } }
            return Host(made, pkg)
        }
        return null
    }

    private fun draw(app: Context, entry: IconGuideTable.Entry, px: Int): GuideDrawn {
        val from = hostOf(app) ?: return NOT_INSTALLED
        for (name in entry.names) {
            val bitmap = runCatching { render(from, name, px) }.getOrNull() ?: continue
            return GuideDrawn(bitmap.asImageBitmap(), bitmap.allocationByteCount)
        }
        return NONE
    }

    private fun render(from: Host, name: String, px: Int): Bitmap? {
        val id = from.context.resources.getIdentifier(name, "drawable", from.pkg)
        if (id == 0) return null
        val drawable: Drawable = from.context.getDrawable(id) ?: return null
        val w = drawable.intrinsicWidth
        val h = drawable.intrinsicHeight
        // Kept in proportion and centred; a drawable with no size of its own fills the square.
        val scale = if (w > 0 && h > 0) minOf(px / w.toFloat(), px / h.toFloat()) else 0f
        val dw = if (scale > 0f) (w * scale).roundToInt().coerceIn(1, px) else px
        val dh = if (scale > 0f) (h * scale).roundToInt().coerceIn(1, px) else px
        val left = (px - dw) / 2
        val top = (px - dh) / 2
        val bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        drawable.setBounds(left, top, left + dw, top + dh)
        drawable.draw(Canvas(bitmap))
        if (blank(bitmap, px)) {
            bitmap.recycle()
            return null
        }
        return bitmap
    }

    // A state list with no state for this look draws nothing; the next name gets its turn.
    private fun blank(bitmap: Bitmap, px: Int): Boolean {
        val row = IntArray(px)
        for (y in 0 until px) {
            bitmap.getPixels(row, 0, px, 0, y, px, 1)
            for (p in row) if (p ushr 24 > 8) return false
        }
        return true
    }
}
