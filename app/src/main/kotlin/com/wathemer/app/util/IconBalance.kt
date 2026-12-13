// The two icon size choices, and how far a pack's glyph may grow before the edge of its box cuts it.
package com.wathemer.app.util

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

object IconBalance {

    /** The size choices are percents of a glyph's own size; 100 leaves every glyph as it is. */
    const val SIZE_DEFAULT = 100
    const val SIZE_MIN = 80
    const val SIZE_MAX = 130
    const val SIZE_STEP = 5

    /** The tab bar fits its glyph into a larger box, so a tab glyph shows this much larger than any other. */
    const val TAB_BOX_SCALE = 32f / 24f

    /** Slots whose host view is exactly the glyph's box, so like a tab glyph they are held to the fit. */
    val TIGHT_SLOTS: Set<String> = setOf("mute")

    /** Slots whose stock box is a whole button with a normal-size icon in it, so the glyph gets an icon-sized square of the box. */
    val ROOMY_SLOTS: Set<String> = setOf("call_dropdown")

    /** A stored size choice as the range allows it. */
    fun clampSize(percent: Int): Int = percent.coerceIn(SIZE_MIN, SIZE_MAX)

    /** The tab slot [key] belongs to, as its idle or selected glyph; null for any other key. */
    fun tabSlotOf(key: String): String? = IconPacks.TAB_SLOTS.firstOrNull { key == it || key == IconPacks.selectedOf(it) }

    /** Whether [key] is a tab glyph, which has its own size choice. */
    fun isTab(key: String): Boolean = tabSlotOf(key) != null

    /** The tight slot [key] belongs to, as its idle or `_on` glyph; null for any other key. */
    private fun tightSlotOf(key: String): String? = IconPacks.idleOf(key).takeIf { it in TIGHT_SLOTS }

    /** Whether [key] is held to a fit: a tab glyph, or one of the [TIGHT_SLOTS] in either look. */
    fun heldToFit(key: String): Boolean = isTab(key) || tightSlotOf(key) != null

    /** The fit both glyphs of a slot are held to: the smaller of the two, so the pair never changes size when it is selected; [selected] is null for a slot with no selected glyph. */
    fun pairFit(idle: Float, selected: Float?): Float = if (selected == null) idle else min(idle, selected)

    /** The zoom a glyph is drawn at: its [balance] times the choice for its family ([tab]: the tab bar's, else the app's), held to [fit] and never below its balance. */
    fun zoom(balance: Float, fit: Float, tab: Boolean, tabPercent: Int, appPercent: Int): Float {
        val z = balance * clampSize(if (tab) tabPercent else appPercent) / 100f
        return if (z <= balance) z else min(z, max(fit, balance))
    }

    /** The part of a stock box [boxPx] on its longer side that [key]'s glyph is fitted into at [density]: an icon-sized square for a [ROOMY_SLOTS] slot, all of it for any other. */
    fun boxShare(key: String, boxPx: Int, density: Float): Float {
        if (key !in ROOMY_SLOTS || boxPx <= 0 || !(density > 0f)) return 1f
        return min(1f, BOX_DP * density / boxPx)
    }

    /** How far ink spanning [x0],[y0] to [x1],[y1] in a [width] by [height] box zooms about the centre before it nears an edge. */
    fun inkFit(x0: Float, y0: Float, x1: Float, y1: Float, width: Float, height: Float): Float {
        if (x1 <= x0 || y1 <= y0 || width <= 0f || height <= 0f) return Float.MAX_VALUE
        val margin = FIT_MARGIN_DP / BOX_DP * max(width, height)
        val cx = width / 2f
        val cy = height / 2f
        return min(
            min(reach(x0, cx, cx, margin), reach(x1, cx, cx, margin)),
            min(reach(y0, cy, cy, margin), reach(y1, cy, cy, margin)),
        )
    }

    private fun reach(edge: Float, centre: Float, half: Float, margin: Float): Float {
        val d = abs(edge - centre)
        return if (d < 1e-4f) Float.MAX_VALUE else (half - margin) / d
    }

    /** Free space kept at each edge of a glyph's box when it is grown. */
    private const val FIT_MARGIN_DP = 0.5f
    private const val BOX_DP = 24f
}
