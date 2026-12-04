// A faint red tile behind each call WhatsApp draws in red, found by the name's hue so a themed red still counts.
package com.wathemer.app.hooks.screens

import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.wathemer.app.hooks.glass.CARD_INSET_DP
import com.wathemer.app.hooks.glass.CARD_RADIUS_DP
import com.wathemer.app.hooks.glass.tagKey

internal object CallsMissed {

    private val nameTag = tagKey("wathemer-missed-name")

    private val hsv = FloatArray(3)

    /** The tiles' shape: a little rounder than the card, with a hairline rim. */
    fun layer(density: Float): FlatLayer = FlatLayer((CARD_RADIUS_DP + 2f) * density, density)

    /** The call rows in red, in the list's own px, reaching a little past the row's content and in from its top and bottom. */
    fun collect(list: ViewGroup, layer: FlatLayer) {
        if (CallsIds.callRow == 0 || CallsIds.contactName == 0) return
        val d = list.resources.displayMetrics.density
        val sideX = (CARD_INSET_DP + SIDE_DP) * d
        val inY = INSET_Y_DP * d
        for (i in 0 until list.childCount) {
            val row = list.getChildAt(i) ?: continue
            if (row.id != CallsIds.callRow || row.visibility != View.VISIBLE || row.height <= 0) continue
            val colour = nameOf(row)?.currentTextColor ?: continue
            if (!isRed(colour)) continue
            val top = row.top + row.translationY
            val rgb = colour and 0x00FFFFFF
            layer.add(
                sideX, top + inY, list.width - sideX, top + row.height - inY,
                rgb or (FILL_ALPHA shl 24), rgb or (EDGE_ALPHA shl 24),
            )
        }
    }

    private fun nameOf(row: View): TextView? {
        (row.getTag(nameTag) as? TextView)?.let { if (it.isAttachedToWindow) return it }
        val found = row.findViewById<View>(CallsIds.contactName) as? TextView ?: return null
        row.setTag(nameTag, found)
        return found
    }

    /** Red: saturated, bright and within a step of pure red on the hue wheel, in WhatsApp's dark red and its light one alike. */
    private fun isRed(colour: Int): Boolean {
        Color.colorToHSV(colour, hsv)
        return hsv[1] >= 0.35f && hsv[2] >= 0.45f && (hsv[0] <= 14f || hsv[0] >= 342f)
    }

    /** How far in from the card's edge the tile's sides sit. */
    private const val SIDE_DP = 6f

    /** In from the row's top and bottom, by more than a section tile gives up at its bottom, so a missed last row stays inside it. */
    private const val INSET_Y_DP = 4.5f

    private const val FILL_ALPHA = 29

    private const val EDGE_ALPHA = 56
}
