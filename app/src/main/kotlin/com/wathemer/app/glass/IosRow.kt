package com.wathemer.app.glass

import android.graphics.Bitmap
import android.graphics.RectF

/** iOS style's tab row over a bar pane, in the pane's own pixels: what its provider fills at each draw. */
class IosRow {

    /** The bar's held look: 0 at rest, 1 while a lens is held, 2 while it is dragged. */
    var light = 0f

    /** The selected pill's box and how much of it shows. */
    val pill = RectF()
    var pillAmount = 0f

    /** The light a held lens casts on the bar: its centre and its peak white. */
    var glowX = 0f
    var glowY = 0f
    var glowOpacity = 0f

    /** The held lens's box, where the row draws no glyphs; [holeShown] false leaves the row whole. */
    val hole = RectF()
    var holeShown = false

    /** The selected tab's cell, whose glyphs take the tint's vibrancy and the rest the label's. */
    val selected = RectF()

    /** While a lens is up the selected tab is drawn as the others are, as Apple's untints it; 0 colours leave it tinted. */
    var parked = false

    /** An unselected tab's icon and label colours as WhatsApp draws them, and where the selected tab's labels start. */
    var restIcon = 0
    var restLabel = 0
    var labelTop = 0f

    /** The tabs' icons and labels as WhatsApp colours them, at the pane's size; null leaves WhatsApp's own row to draw them. */
    var glyphs: Bitmap? = null

    /** Bumped whenever [glyphs] is redrawn, so the pass binds it again. */
    var glyphsVersion = 0

    companion object {
        /** The glow's Gaussian, as the library's BarGlow draws it. */
        const val GLOW_SIGMA_DP = 57f
    }
}
