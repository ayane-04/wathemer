// A fill colour's gradient: three sibling int keys beside the colour's own key, read the same way by the settings app and the hooks.
package com.wathemer.app.util

/** [from] and [to] are stored ARGB values, [dir] one of the DIR_ values, [mode] MODE_INSIDE or MODE_SCREEN (bubbles only). */
class FillGradient(val from: Int, val to: Int, val dir: Int, val mode: Int) {

    override fun equals(other: Any?): Boolean =
        other is FillGradient && other.from == from && other.to == to && other.dir == dir && other.mode == mode

    override fun hashCode(): Int = ((from * 31 + to) * 31 + dir) * 31 + mode

    override fun toString(): String = "FillGradient(%08x -> %08x, dir %d, mode %d)".format(from, to, dir, mode)

    companion object {
        const val DIR_DOWN = 0
        const val DIR_RIGHT = 1
        const val DIR_DOWN_RIGHT = 2
        const val DIR_DOWN_LEFT = 3

        const val MODE_INSIDE = 0
        const val MODE_SCREEN = 1

        const val SUFFIX_TO = "_g2"
        const val SUFFIX_DIR = "_gdir"
        const val SUFFIX_MODE = "_gmode"

        /** The fills that can take a gradient; the divider, the quote stripe and Background stay out by decision. */
        val FILL_KEYS: List<String> = listOf(
            "unread_accent",
            "override_action_mode_bg",
            "override_status_bar_bg",
            "override_chatlist_bg",
            "override_search_bar_bg",
            "override_search_bar_inner_bg",
            "override_navbar_bg",
            "override_tab_active_pill",
            "override_toolbar_bg",
            "override_fab_bg",
            "override_mini_fab_bg",
            "bubble_left",
            "bubble_right",
            "compose_bar_bg",
            "compose_send_bg",
            "chat_toolbar_bg",
            "quote_bg_color",
            "tray_bg",
            "tray_header_bg",
        )

        /** The only fills a gradient reaches under Liquid Glass, and the only ones with a mode. */
        val BUBBLE_KEYS: Set<String> = setOf("bubble_left", "bubble_right")

        /** Every store key a gradient adds; never colour keys, so no colour list carries them. */
        val KEYS: List<String> = FILL_KEYS.flatMap { listOf(it + SUFFIX_TO, it + SUFFIX_DIR, it + SUFFIX_MODE) }

        fun toKey(key: String): String = key + SUFFIX_TO

        fun dirKey(key: String): String = key + SUFFIX_DIR

        fun modeKey(key: String): String = key + SUFFIX_MODE

        /** The gradient stored for [key], or null when it is solid; under glass every fill but a bubble reads solid. */
        fun read(key: String, glass: Boolean, get: (String) -> Int): FillGradient? {
            if (key !in FILL_KEYS) return null
            if (glass && key !in BUBBLE_KEYS) return null
            val from = get(key)
            val to = get(toKey(key))
            if (from == 0 || to == 0) return null
            val dir = get(dirKey(key)).takeIf { it in DIR_DOWN..DIR_DOWN_LEFT } ?: DIR_DOWN
            val mode = if (key in BUBBLE_KEYS) get(modeKey(key)).takeIf { it == MODE_SCREEN } ?: MODE_INSIDE else MODE_INSIDE
            return FillGradient(from, to, dir, mode)
        }

        /** The axis start and end, x0 y0 x1 y1, for [dir] across a box [w] by [h] whose corner is at the origin. */
        fun axis(dir: Int, w: Float, h: Float): FloatArray = when (dir) {
            DIR_RIGHT -> floatArrayOf(0f, 0f, w, 0f)
            DIR_DOWN_RIGHT -> floatArrayOf(0f, 0f, w, h)
            DIR_DOWN_LEFT -> floatArrayOf(w, 0f, 0f, h)
            else -> floatArrayOf(0f, 0f, 0f, h)
        }
    }
}
