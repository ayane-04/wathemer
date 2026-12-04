// The 26 colour keys a generated theme writes, and the thirteen contrast pairs checked on them before anything is saved.
package com.wathemer.app.settings.photo

import com.wathemer.app.settings.prefs.Prefs
import kotlin.math.max
import kotlin.math.min

internal object ThemeKeys {

    /** All 26 keys from a table's roles, always whole: a cascade would leave a bubble or a badge on a colour nobody checked. */
    fun assemble(
        accent: Int,
        onAccent: Int,
        background: Int,
        text: Int,
        link: Int,
        bubbleIn: Int,
        bubbleOut: Int,
        onBubbleOut: Int,
        bubbleOutDate: Int,
        tickUnseen: Int,
        quoteBg: Int,
        muted: Int,
        divider: Int,
        miniFab: Int,
    ): LinkedHashMap<String, Int> {
        val out = LinkedHashMap<String, Int>()
        out[Prefs.KEY_PRIMARY] = accent
        out[Prefs.KEY_BACKGROUND] = background
        out[Prefs.KEY_TEXT] = text
        out[Prefs.KEY_UNREAD_ACCENT] = accent
        out[Prefs.KEY_UNREAD_COUNT_TEXT] = onAccent
        out[Prefs.LINK_COLOR] = link
        out[Prefs.BUBBLE_LEFT_BG] = bubbleIn
        out[Prefs.BUBBLE_LEFT_TEXT] = text
        out[Prefs.BUBBLE_LEFT_DATE] = muted
        out[Prefs.BUBBLE_RIGHT_BG] = bubbleOut
        out[Prefs.BUBBLE_RIGHT_TEXT] = onBubbleOut
        out[Prefs.BUBBLE_RIGHT_DATE] = bubbleOutDate
        out[Prefs.TICK_SEEN_COLOR] = accent
        out[Prefs.TICK_UNSEEN_COLOR] = tickUnseen
        out[Prefs.QUOTE_BAR_COLOR] = accent
        out[Prefs.QUOTE_BG_COLOR] = quoteBg
        out[Prefs.QUOTE_TEXT_COLOR] = muted
        out[Prefs.COMPOSE_BAR_BG] = bubbleIn
        out[Prefs.COMPOSE_ENTRY_TEXT] = text
        out[Prefs.COMPOSE_ICON_TINT] = muted
        out[Prefs.COMPOSE_SEND_BG] = accent
        out[Prefs.COMPOSE_SEND_ICON] = onAccent
        out[Prefs.OVR_SEARCH_INNER_BG] = bubbleIn
        out[Prefs.OVR_NAVBAR_DIVIDER] = divider
        out[Prefs.OVR_MINI_FAB_BG] = miniFab
        out[Prefs.OVR_FAB_ICON] = onAccent
        return out
    }
}

/** One measured pair: the ratio found against the least it may be. */
internal class PairCheck(val name: String, val ratio: Double, val min: Double) {
    val ok: Boolean get() = ratio >= min
}

/** A colour the solver moved, from and to. */
internal class Move(val key: String, val from: Int, val to: Int)

internal object Contrast {

    private class Rule(val name: String, val fg: String, val bg: String, val min: Double)

    // Foreground on background, and the least ratio each protects: 4.5 for text, 3 for times and icons.
    private val PAIRS = listOf(
        Rule("Text on background", Prefs.KEY_TEXT, Prefs.KEY_BACKGROUND, 4.5),
        Rule("Incoming text on bubble", Prefs.BUBBLE_LEFT_TEXT, Prefs.BUBBLE_LEFT_BG, 4.5),
        Rule("Outgoing text on bubble", Prefs.BUBBLE_RIGHT_TEXT, Prefs.BUBBLE_RIGHT_BG, 4.5),
        Rule("Incoming time on bubble", Prefs.BUBBLE_LEFT_DATE, Prefs.BUBBLE_LEFT_BG, 3.0),
        Rule("Outgoing time on bubble", Prefs.BUBBLE_RIGHT_DATE, Prefs.BUBBLE_RIGHT_BG, 3.0),
        Rule("Link on incoming bubble", Prefs.LINK_COLOR, Prefs.BUBBLE_LEFT_BG, 4.5),
        Rule("Link on outgoing bubble", Prefs.LINK_COLOR, Prefs.BUBBLE_RIGHT_BG, 4.5),
        Rule("Accent on background", Prefs.KEY_PRIMARY, Prefs.KEY_BACKGROUND, 4.5),
        Rule("Unread count on badge", Prefs.KEY_UNREAD_COUNT_TEXT, Prefs.KEY_UNREAD_ACCENT, 4.5),
        Rule("Send icon on accent", Prefs.COMPOSE_SEND_ICON, Prefs.COMPOSE_SEND_BG, 3.0),
        Rule("Seen tick on outgoing bubble", Prefs.TICK_SEEN_COLOR, Prefs.BUBBLE_RIGHT_BG, 3.0),
        Rule("Quote text on quote", Prefs.QUOTE_TEXT_COLOR, Prefs.QUOTE_BG_COLOR, 3.0),
        Rule("Entry text on compose bar", Prefs.COMPOSE_ENTRY_TEXT, Prefs.COMPOSE_BAR_BG, 4.5),
    )

    // Whether the surfaces tell apart: softer, and only reported.
    private val SEPARATIONS = listOf(
        Rule("Incoming bubble against background", Prefs.BUBBLE_LEFT_BG, Prefs.KEY_BACKGROUND, 1.1),
        Rule("Outgoing bubble against background", Prefs.BUBBLE_RIGHT_BG, Prefs.KEY_BACKGROUND, 1.25),
        Rule("Outgoing against incoming bubble", Prefs.BUBBLE_RIGHT_BG, Prefs.BUBBLE_LEFT_BG, 1.15),
    )

    fun check(colors: Map<String, Int>): List<PairCheck> = measure(PAIRS, colors)

    fun separation(colors: Map<String, Int>): List<PairCheck> = measure(SEPARATIONS, colors)

    private fun measure(rules: List<Rule>, colors: Map<String, Int>): List<PairCheck> =
        rules.mapNotNull { r ->
            val fg = colors[r.fg] ?: return@mapNotNull null
            val bg = colors[r.bg] ?: return@mapNotNull null
            PairCheck(r.name, ColorMath.contrast(fg, bg), r.min)
        }

    class Solved(val colors: LinkedHashMap<String, Int>, val moved: List<Move>)

    /** A foreground that fails walks along its own HCT tone, away from its background in steps of two, keeping hue and chroma, until the pair passes. */
    fun solve(colors: Map<String, Int>): Solved {
        val out = LinkedHashMap(colors)
        val moved = ArrayList<Move>()
        for (r in PAIRS) {
            val fg = out[r.fg] ?: continue
            val bg = out[r.bg] ?: continue
            if (ColorMath.contrast(fg, bg) >= r.min) continue
            val hct = Hcts.of(fg)
            val lighter = ColorMath.luminance(fg) >= ColorMath.luminance(bg)
            var tone = hct.tone
            var tries = 0
            while (tries++ < 60) {
                tone = min(max(if (lighter) tone + 2.0 else tone - 2.0, 0.0), 100.0)
                val next = Hcts.colour(hct.hue, hct.chroma, tone)
                if (ColorMath.contrast(next, bg) >= r.min || tone == 0.0 || tone == 100.0) {
                    out[r.fg] = next
                    moved.add(Move(r.fg, fg, next))
                    break
                }
            }
        }
        return Solved(out, moved)
    }
}
