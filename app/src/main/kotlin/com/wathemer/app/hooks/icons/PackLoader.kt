// Reads an imported icon pack into glyphs, on whatever thread calls it: the zip, then each picture the manifest names.
package com.wathemer.app.hooks.icons

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.RectF
import com.wathemer.app.util.IconBalance
import com.wathemer.app.util.IconFrame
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

    /** Drawn ink under this part of its viewport's longer side is a speck, and nothing is framed round it. */
    private const val MIN_VECTOR_INK = 0.01f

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

        /** How much of its box the ink of [key] should fill when the pack sizes its own pictures; null when it does not. */
        private fun shareFor(key: String): Float? = if (manifest.autoSize) IconFrame.shareOf(key) else null

        private fun decodeSlot(slot: String) {
            val files = manifest.slots[slot] ?: return
            val before = problems.size
            val twin = IconPacks.selectedOf(slot)
            val lost = if (IconPacks.isTab(slot)) "the idle picture is used" else "WhatsApp's own shows in that state"
            val idle = decode(archive, files.idle, files.colour, density, slot, tabPercent, appPercent, problems, "it stays WhatsApp's own", shareFor(slot))
            val selected = if (idle == null) null else files.selected?.let { path -> decode(archive, path, files.colour, density, twin, tabPercent, appPercent, problems, lost, shareFor(twin)) }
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

    /** [outcome] finishes the sentence the user reads when the picture is left out: what shows instead; [share] is how much of its box the ink should fill, null to draw the picture as it was made. */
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
        share: Float?,
    ): GlyphArt? {
        val tab = IconBalance.isTab(key)
        val wanted = IconBalance.zoom(1f, Float.MAX_VALUE, tab, tabPercent, appPercent)
        val art = when (IconPackFile.typeOf(path)) {
            IconPackFile.FileType.SVG -> svg(archive, path, colour, problems, outcome, share)
            IconPackFile.FileType.PNG, IconPackFile.FileType.WEBP -> pixels(archive, path, colour, density, tab, wanted, share)
            null -> null
        }
        if (art == null && problems.none { it.startsWith("$path:") }) problems += "$path can't be read, so $outcome."
        return art
    }

    private fun svg(archive: IconPackFile.Archive, path: String, colour: Boolean, problems: MutableList<String>, outcome: String, share: Float?): GlyphArt? {
        val bytes = archive.read(path, IconPackFile.MAX_SVG_BYTES) ?: return null
        val doc = IconSvg.parse(bytes.toString(Charsets.UTF_8), colour) ?: return null
        if (doc.incomplete) {
            problems += "$path: ${doc.problems.firstOrNull() ?: "uses something this version can't draw"}, so $outcome."
            return null
        }
        if (doc.shapes.isEmpty()) return null
        val art = doc.toArt()
        return if (share == null || art == null) art else framedPaths(art, share)
    }

    private fun pixels(archive: IconPackFile.Archive, path: String, colour: Boolean, density: Float, tab: Boolean, zoom: Float, share: Float?): GlyphArt? {
        val bytes = archive.read(path, IconPackFile.MAX_IMAGE_BYTES) ?: return null
        val box = if (tab) IconBalance.TAB_BOX_SCALE else 1f
        val target = (PackGlyph.LONG_SIDE_DP * density * KEEP_FACTOR * box * max(zoom, 1f)).roundToInt().coerceAtLeast(MIN_SIDE_PX)
        val decoded = decodeScaled(bytes, target) ?: return null
        val bitmap = if (share == null) decoded else framedPixels(bytes, decoded, share, target)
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

    // ── A pack that sizes its own pictures ──

    /** [art] moved so its ink fills [share] of a square viewport and sits in its middle; [art] itself when its ink cannot be told. */
    private fun framedPaths(art: GlyphArt.Paths, share: Float): GlyphArt.Paths = try {
        val ink = inkOfPaths(art)
        val frame = ink?.let { IconFrame.frameOf(it[0], it[1], it[2], it[3], share, max(art.width, art.height) * MIN_VECTOR_INK) }
        if (frame == null) {
            art
        } else {
            val moved = Array(art.shapes.size) { k ->
                val s = art.shapes[k]
                val m = s.matrix?.let { Matrix(it) } ?: Matrix()
                m.postTranslate(-frame.left, -frame.top)
                GlyphShape(s.path, s.fill, s.stroke, s.strokeWidth, s.cap, s.join, m)
            }
            GlyphArt.Paths(frame.side, frame.side, moved)
        }
    } catch (e: Throwable) {
        art
    }

    /** The box the shapes of [art] fill on its viewport as x0, y0, x1, y1; null when none of them draws. */
    private fun inkOfPaths(art: GlyphArt.Paths): FloatArray? {
        val bounds = RectF()
        val values = FloatArray(9)
        var box: FloatArray? = null
        for (s in art.shapes) {
            if (s.fill == 0 && s.stroke == 0) continue
            s.path.computeBounds(bounds, true)
            // A point, which is all a path of one point or none can have, adds no ink.
            if (bounds.right <= bounds.left && bounds.bottom <= bounds.top) continue
            val m = s.matrix?.let {
                it.getValues(values)
                floatArrayOf(values[0], values[3], values[1], values[4], values[2], values[5])
            }
            val half = if (s.stroke != 0) s.strokeWidth / 2f else 0f
            box = IconFrame.union(box, IconFrame.shapeBox(bounds.left, bounds.top, bounds.right, bounds.bottom, m, half))
        }
        return box
    }

    /** [first] cropped or padded to a square whose ink fills [share] of it, at most [cap] pixels across; [first] itself when its ink cannot be told, and recycled when another comes back. */
    private fun framedPixels(bytes: ByteArray, first: Bitmap, share: Float, cap: Int): Bitmap {
        try {
            var seen = first
            var frame = frameOfPixels(seen, share) ?: return first
            val finerSide = IconFrame.redecodeSide(frame.side, max(seen.width, seen.height), sourceSide(bytes), cap)
            if (finerSide > 0) {
                val finer = decodeScaled(bytes, finerSide)
                val finerFrame = finer?.let { frameOfPixels(it, share) }
                if (finer != null && finerFrame != null) {
                    seen = finer
                    frame = finerFrame
                } else {
                    finer?.recycle()
                }
            }
            val made = render(seen, frame, IconFrame.outSide(frame.side, cap))
            if (seen !== first) seen.recycle()
            first.recycle()
            return made
        } catch (e: Throwable) {
            return first
        }
    }

    /** The square that puts the ink of [bitmap] at [share] of its side, in the bitmap's pixels; null when it has none worth framing. */
    private fun frameOfPixels(bitmap: Bitmap, share: Float): IconFrame.Frame? {
        val w = bitmap.width
        val h = bitmap.height
        val row = IntArray(w)
        val ink = IconFrame.emptyInk(w, h)
        for (y in 0 until h) {
            bitmap.getPixels(row, 0, w, 0, y, w, 1)
            IconFrame.widen(ink, row, 0, w, y)
        }
        return IconFrame.frameOfInk(ink, share)
    }

    /** The part of [from] that [frame] covers, laid on a new [out] by [out] picture. */
    private fun render(from: Bitmap, frame: IconFrame.Frame, out: Int): Bitmap {
        val window = IconFrame.windowOf(frame, from.width, from.height) ?: throw IllegalStateException("the frame covers none of the picture")
        val w = window[2] - window[0]
        val h = window[3] - window[1]
        val covered = IntArray(w * h)
        from.getPixels(covered, 0, w, window[0], window[1], w, h)
        val made = Bitmap.createBitmap(out, out, Bitmap.Config.ARGB_8888)
        made.setPixels(IconFrame.resample(covered, w, h, window[0], window[1], frame, out), 0, out, 0, 0, out, out)
        return made
    }

    /** The longer side of the picture [bytes] hold, as the file says; no decode of the pixels. */
    private fun sourceSide(bytes: ByteArray): Int {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        return max(bounds.outWidth, bounds.outHeight)
    }
}
