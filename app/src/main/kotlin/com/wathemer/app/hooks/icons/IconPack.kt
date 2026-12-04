// A loaded icon pack: a glyph per slot as a fresh drawable, or nothing so the host's own stays.
package com.wathemer.app.hooks.icons

import android.graphics.drawable.Drawable
import android.graphics.drawable.StateListDrawable
import com.wathemer.app.util.IconPacks

/** A glyph a pack can hand out; every call is a fresh copy, so no two views share bounds, alpha or tint. */
internal abstract class GlyphSource {
    abstract fun newDrawable(): Drawable

    /** A fresh copy at the glyph's own size whatever the user's size choice, for a place that applies [zoom] itself. */
    abstract fun newPlain(): Drawable

    /** How much larger or smaller than its box [newDrawable] draws the glyph, about the middle of its bounds. */
    open val zoom: Float get() = 1f

    /** True when the glyph keeps its own colours whatever tints it. */
    open val colour: Boolean get() = false

    /** True when the glyph points one way and mirrors in right-to-left layouts. */
    open val mirrors: Boolean get() = false
}

/** A glyph the pack draws itself, from shapes or a picture, at [zoom] times its size. */
internal class ArtSource(
    private val art: GlyphArt,
    private val density: Float,
    override val mirrors: Boolean,
    override val colour: Boolean,
    override val zoom: Float,
) : GlyphSource() {
    override fun newDrawable(): Drawable = PackGlyph.create(art, density, mirrors, colour, zoom)

    override fun newPlain(): Drawable = PackGlyph.create(art, density, mirrors, colour, 1f)
}

/** The glyphs of one pack, found by key: a slot id, or a tab's selected twin. */
internal class IconPack(
    val id: String,
    private val find: (String) -> GlyphSource?,
    private val exists: (String) -> Boolean = { find(it) != null },
    /** False when no glyph of the pack is a colour glyph or zoomed, so a plain copy of a bitmap glyph is as good as a remade one. */
    val copiesMatter: Boolean = true,
) {

    private val cache = HashMap<String, GlyphSource?>()
    private val owned = HashMap<String, Boolean>()

    // Finding a glyph can mean decoding it, so it is done outside the lock; two threads that ask at once may both do it and the first answer stays.
    private fun source(key: String): GlyphSource? {
        synchronized(this) { if (cache.containsKey(key)) return cache[key] }
        val found = runCatching { find(key) }.getOrNull()
        return synchronized(this) {
            if (!cache.containsKey(key)) cache[key] = found
            cache[key]
        }
    }

    fun has(key: String): Boolean = source(key) != null

    /** Makes the glyph under [key] ready ahead of its first use: the nanoseconds that took, 0 when a draw had already done it, negative when it would not work. */
    fun warm(key: String): Long {
        val had = synchronized(this) { cache.containsKey(key) }
        val started = System.nanoTime()
        source(key) ?: return -1L
        return if (had) 0L else maxOf(System.nanoTime() - started, 1L)
    }

    /** Whether the pack has a glyph for [key], found without loading it; either answer is kept. */
    fun owns(key: String): Boolean {
        synchronized(this) {
            if (cache.containsKey(key)) return cache[key] != null
            owned[key]?.let { return it }
        }
        val has = runCatching { exists(key) }.getOrDefault(false)
        synchronized(this) { owned[key] = has }
        return has
    }

    /** The source behind [key], or null when the pack has none; either answer is cached. */
    fun sourceOf(key: String): GlyphSource? = source(key)

    /** A fresh copy of the glyph for [key], or null when the pack has none. */
    fun glyph(key: String): Drawable? = source(key)?.newDrawable()

    /** The first of [keys] the pack has, for a place that prefers one picture and settles for another. */
    fun glyphOf(vararg keys: String): Drawable? {
        for (k in keys) glyph(k)?.let { return it }
        return null
    }

    /** What a tab shows: the selected picture while it is checked, the idle one otherwise, and the idle one alone when the pack has no selected one. */
    fun tab(slot: String): StateListDrawable? {
        val idle = glyph(slot) ?: return null
        val checked = glyph(IconPacks.selectedOf(slot)) ?: glyph(slot) ?: return null
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_checked), checked)
            addState(IntArray(0), idle)
        }
    }
}
