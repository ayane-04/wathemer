// Which view of WhatsApp's skin tone menu paints its panel and what padding that panel keeps, as rules the harness can hold without Android.
package com.wathemer.app.util

object SkinToneRules {

    /** The view a PopupWindow paints its background on; the menu's fill is there, not on the views it holds. */
    const val PANEL = "android.widget.PopupWindow\$PopupBackgroundView"

    /** How far above its id the panel sits: the one-tone row's parent, the two-tone grid's grandparent. */
    const val HOPS = 2

    /** WhatsApp's shape for the menu in a chat's emoji panel, the one fill of the menu the wallpaper's clearer can empty before it pads the panel. */
    const val FILL = "emoji_skin_popup_background"

    /** Which of [ancestors], class names from the id's parent up, paints the panel; -1 when none of the first [HOPS] does. */
    fun panelAt(ancestors: List<String>): Int {
        for (i in 0 until minOf(HOPS, ancestors.size)) {
            if (ancestors[i] == PANEL) return i
        }
        return -1
    }

    /** The panel's padding as left, top, right, bottom: its [own] once WhatsApp's fill padded it, else [fill]'s if that fill was [emptied] first; null leaves it. */
    fun heldPadding(own: IntArray, emptied: Boolean, fill: IntArray?): IntArray? = when {
        own.any { it != 0 } -> own
        emptied && fill != null && fill.any { it != 0 } -> fill
        else -> null
    }
}
