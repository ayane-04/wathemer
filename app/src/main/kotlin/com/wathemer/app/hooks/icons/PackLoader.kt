// Reads an imported icon pack into glyphs, on whatever thread calls it: the zip, then each picture the manifest names.
package com.wathemer.app.hooks.icons

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.wathemer.app.util.IconBalance
import com.wathemer.app.util.IconPackFile
import com.wathemer.app.util.IconPacks
import com.wathemer.app.util.IconSvg
import java.io.Closeable
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

internal object PackLoader {

    /** The longest side a picture may have; a bigger one is no icon. */
    private const val MAX_SIDE_PX = 1024
    private const val MIN_SIDE_PX = 8

    /** Pictures are kept this much larger than the size they draw at, so a smaller draw stays sharp and a big file costs no more. */
    private const val KEEP_FACTOR = 1.5f

    sealed interface Result {
        /** [problems] are slots that were left out and why; the pack is still whole enough to use. */
        class Ok(val manifest: IconPackFile.Manifest, val sources: Map<String, GlyphSource>, val problems: List<String>) : Result
        class Refused(val reason: String) : Result
    }

    sealed interface Opened {
        class Ok(val pack: OpenPack) : Opened
        class Refused(val reason: String) : Opened
    }

    /** A pack opened to be used: the manifest is read at once, and a slot's pictures are decoded the first time that slot is asked for. */
    class OpenPack internal constructor(
        private val archive: IconPackFile.Archive,
        private val density: Float,
        private val tabPercent: Int,
        private val appPercent: Int,
        private val onProblem: (String) -> Unit,
    ) : Closeable {

        val manifest: IconPackFile.Manifest get() = archive.manifest

        private val made = HashMap<String, GlyphSource>()
        private val tried = HashSet<String>()
        private val problems = ArrayList<String>(archive.manifest.problems)

        /** Whether the manifest names a picture for [key], an idle one or an `_on` one. */
        fun owns(key: String): Boolean {
            val slot = manifest.slots[IconPacks.idleOf(key)] ?: return false
            return key == IconPacks.idleOf(key) || slot.selected != null
        }

        /** The glyph for [key], decoding its slot when nobody has; null when the pack has none or it would not decode. */
        @Synchronized
        fun source(key: String): GlyphSource? {
            val slot = IconPacks.idleOf(key)
            if (tried.add(slot)) decodeSlot(slot)
            return made[key]
        }

        /** What was left out so far and why. */
        @Synchronized
        fun problems(): List<String> = ArrayList(problems)

        override fun close() = archive.close()

        private fun decodeSlot(slot: String) {
            val files = manifest.slots[slot] ?: return
            val before = problems.size
            val twin = IconPacks.selectedOf(slot)
            val lost = if (IconPacks.isTab(slot)) "the idle picture is used" else "WhatsApp's own shows in that state"
            val idle = decode(archive, files.idle, files.colour, density, slot, tabPercent, appPercent, problems, "it stays WhatsApp's own")
            val selected = if (idle == null) null else files.selected?.let { path -> decode(archive, path, files.colour, density, twin, tabPercent, appPercent, problems, lost) }
            if (idle != null) {
                // Both glyphs of a slot share one zoom, held by the smaller of their fits, so a held glyph never changes size when it is selected.
                val zoom = IconBalance.zoom(1f, fitOf(slot, idle, selected), IconBalance.isTab(slot), tabPercent, appPercent)
                val mirrors = IconPacks.isDirectional(slot)
                made[slot] = ArtSource(idle, density, mirrors, files.colour, zoom)
                if (selected != null) made[twin] = ArtSource(selected, density, mirrors, files.colour, zoom)
            }
            for (i in before until problems.size) onProblem(problems[i])
        }
    }

    /** Opens [file] without decoding a picture; [onProblem] hears of each one that will not decode when its slot is first asked for. */
    fun open(file: File, density: Float, tabPercent: Int, appPercent: Int, onProblem: (String) -> Unit = {}): Opened =
        when (val opened = IconPackFile.open(file)) {
            is IconPackFile.Open.Refused -> Opened.Refused(opened.reason)
            is IconPackFile.Open.Ok -> Opened.Ok(OpenPack(opened.archive, density, tabPercent, appPercent, onProblem))
        }

    /** Opens [file] and decodes every slot it names at the sizes the user chose; a slot that will not load is left out, and a pack with none left is refused. */
    fun load(file: File, density: Float, tabPercent: Int, appPercent: Int): Result {
        val pack = when (val opened = open(file, density, tabPercent, appPercent)) {
            is Opened.Refused -> return Result.Refused(opened.reason)
            is Opened.Ok -> opened.pack
        }
        pack.use {
            val sources = LinkedHashMap<String, GlyphSource>()
            for (slot in it.manifest.slots.keys) {
                it.source(slot)?.let { glyph -> sources[slot] = glyph }
                it.source(IconPacks.selectedOf(slot))?.let { glyph -> sources[IconPacks.selectedOf(slot)] = glyph }
            }
            if (sources.isEmpty()) return Result.Refused("None of the pack's icons could be read.")
            return Result.Ok(it.manifest, sources, it.problems())
        }
    }

    /** The preview picture a pack carries, scaled down to at most [side] pixels; null when it has none or it will not decode. */
    fun preview(file: File, side: Int): Bitmap? {
        val archive = (IconPackFile.open(file) as? IconPackFile.Open.Ok)?.archive ?: return null
        archive.use {
            val bytes = it.read(IconPackFile.ENTRY_PREVIEW, IconPackFile.MAX_IMAGE_BYTES) ?: return null
            return decodeScaled(bytes, side)
        }
    }

    /** The fit a slot's glyphs are held to: the smaller of its idle and selected art's for a held slot, none for any other. */
    private fun fitOf(slot: String, idle: GlyphArt, selected: GlyphArt?): Float =
        if (IconBalance.heldToFit(slot)) IconBalance.pairFit(idle.inkFit(), selected?.inkFit()) else Float.MAX_VALUE

    /** [outcome] finishes the sentence the user reads when the picture is left out: what shows instead. */
    private fun decode(
        archive: IconPackFile.Archive,
        path: String,
        colour: Boolean,
        density: Float,
        key: String,
        tabPercent: Int,
        appPercent: Int,
        problems: MutableList<String>,
        outcome: String,
    ): GlyphArt? {
        val tab = IconBalance.isTab(key)
        val wanted = IconBalance.zoom(1f, Float.MAX_VALUE, tab, tabPercent, appPercent)
        val art = when (IconPackFile.typeOf(path)) {
            IconPackFile.FileType.SVG -> svg(archive, path, colour, problems, outcome)
            IconPackFile.FileType.PNG, IconPackFile.FileType.WEBP -> pixels(archive, path, colour, density, tab, wanted)
            null -> null
        }
        if (art == null && problems.none { it.startsWith("$path:") }) problems += "$path can't be read, so $outcome."
        return art
    }

    private fun svg(archive: IconPackFile.Archive, path: String, colour: Boolean, problems: MutableList<String>, outcome: String): GlyphArt? {
        val bytes = archive.read(path, IconPackFile.MAX_SVG_BYTES) ?: return null
        val doc = IconSvg.parse(bytes.toString(Charsets.UTF_8), colour) ?: return null
        if (doc.incomplete) {
            problems += "$path: ${doc.problems.firstOrNull() ?: "uses something this version can't draw"}, so $outcome."
            return null
        }
        if (doc.shapes.isEmpty()) return null
        return doc.toArt()
    }

    private fun pixels(archive: IconPackFile.Archive, path: String, colour: Boolean, density: Float, tab: Boolean, zoom: Float): GlyphArt? {
        val bytes = archive.read(path, IconPackFile.MAX_IMAGE_BYTES) ?: return null
        val box = if (tab) IconBalance.TAB_BOX_SCALE else 1f
        val target = (PackGlyph.LONG_SIDE_DP * density * KEEP_FACTOR * box * max(zoom, 1f)).roundToInt().coerceAtLeast(MIN_SIDE_PX)
        val bitmap = decodeScaled(bytes, target) ?: return null
        if (!colour) {
            // Only the alpha counts: a template's own colours are never shown, the tint fills its shape.
            val mask = bitmap.extractAlpha()
            if (mask !== bitmap) bitmap.recycle()
            return GlyphArt.Pixels(mask, mask = true)
        }
        return GlyphArt.Pixels(bitmap, mask = false)
    }

    /** [bytes] as a bitmap whose longer side is no more than [side]; null for anything that is not a sane picture. */
    private fun decodeScaled(bytes: ByteArray, side: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val longest = max(bounds.outWidth, bounds.outHeight)
        if (bounds.outWidth < MIN_SIDE_PX || bounds.outHeight < MIN_SIDE_PX || longest > MAX_SIDE_PX) return@runCatching null
        var sample = 1
        while (longest / (sample * 2) >= side) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return@runCatching null
        val big = max(decoded.width, decoded.height)
        if (big <= side) return@runCatching decoded
        val k = side.toFloat() / big
        val scaled = Bitmap.createScaledBitmap(
            decoded, (decoded.width * k).roundToInt().coerceAtLeast(1), (decoded.height * k).roundToInt().coerceAtLeast(1), true,
        )
        if (scaled !== decoded) decoded.recycle()
        scaled
    }.getOrNull()
}
