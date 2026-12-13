// What one window's wallpaper looks like to the glass and to the wallpaper hook; plain data, no view references.
package com.wathemer.app.glass

import android.graphics.Bitmap
import android.graphics.Matrix

/** One window's wallpaper choice: the chat entry's stamp, 0 for the global wallpaper, or below 0 for WhatsApp's own. */
class WallpaperLook(val stamp: Int, val dim: Int, val blur: Int) {
    val global: Boolean get() = stamp == 0

    override fun equals(other: Any?): Boolean =
        other is WallpaperLook && other.stamp == stamp && other.dim == dim && other.blur == blur

    override fun hashCode(): Int = (stamp * 31 + dim) * 31 + blur

    override fun toString(): String = "stamp=$stamp dim=$dim blur=$blur"
}

/** A wallpaper drawable that holds no bitmap of its own hands the glass a still copy of what it draws. */
interface WallpaperStill {
    /** A smaller copy of what it draws over a [width] by [height] view, kept until that changes; null when none can be made. */
    fun still(width: Int, height: Int): Bitmap?
}

/** The pre-blurred copies one wallpaper ImageView hands the glass, plus that view's placement; holds the bitmap, never the view. */
class WallpaperRecord(
    val src: Bitmap,
    /** The dim the copies were built against, in alpha units 0..255. */
    val dimAlpha: Int,
    /** Deeply blurred copy for bubbles and pills; the dim is folded in when [bubbleDimFolded]. */
    val bubble: Bitmap?,
    val bubbleDimFolded: Boolean,
    /** Lightly blurred copy for the selected row; the dim is always folded in. */
    val selection: Bitmap?,
    /** Each copy's blur as a screen-px sigma, so an iOS stamp can mix the two to its size's frost; 0 is unknown. */
    val bubbleSigma: Float = 0f,
    val selectionSigma: Float = 0f,
) {
    var bubblePlacement: Matrix? = null
    var selectionPlacement: Matrix? = null
    /** The source bitmap itself to the screen, for the rim pass that bends sharp wallpaper. */
    var srcPlacement: Matrix? = null
    /** The geometry epoch every placement was derived at; a stale epoch means re-derive them all. */
    var placementEpoch: Int = -1

    /** The dim a bubble must still paint itself: nothing once it is inside the bitmap. */
    val bubbleDim: Float get() = if (bubbleDimFolded) 0f else dimAlpha / 255f
}
