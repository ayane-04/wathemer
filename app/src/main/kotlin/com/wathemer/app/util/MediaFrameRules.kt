// Which boxes and rows the glass media frame takes, the strip it leaves out, where its edges, the time chip and a link picture's overlays sit, when a link card frames its row, and where a plain bubble's content sits.
package com.wathemer.app.util

object MediaFrameRules {

    /** WhatsApp's borderless media box: it pads its tail strip, one side only, and lets its picture overflow unless [taken] before. */
    fun isBorderless(clipsChildren: Boolean, left: Int, top: Int, right: Int, bottom: Int, cap: Int, taken: Boolean): Boolean =
        (taken || !clipsChildren) && tailStrip(left, top, right, bottom, cap) != 0

    /** The tail strip from a box's padding: negative on the left, positive on the right, 0 unless exactly one side is padded. */
    fun tailStrip(left: Int, top: Int, right: Int, bottom: Int, cap: Int): Int = when {
        top != 0 || bottom != 0 -> 0
        left > 0 && right == 0 && left <= cap -> -left
        right > 0 && left == 0 && right <= cap -> right
        else -> 0
    }

    /** Whether WhatsApp's own frame stays: media that overflows and is not itself the strip box, or a host that overflows without the strip's shape. */
    fun keepsOwnFrame(mediaOverflows: Boolean, mediaIsStripBox: Boolean, hostOverflows: Boolean, stripBox: Boolean): Boolean =
        (mediaOverflows && !mediaIsStripBox) || (hostOverflows && !stripBox)

    /** Whether the frame takes a row: its own, one with a media row's id, or one with no id whose box is the borderless one and that is known not to be a bot's; [bot] is null while that cannot be told. */
    fun takesRow(ownRow: Boolean, mediaRowId: Boolean, noRowId: Boolean, borderless: Boolean, bot: Boolean?): Boolean =
        ownRow || mediaRowId || (noRowId && borderless && bot == false)

    /** A borderless album's strip: WhatsApp's [width] on the tail side of a box it left unpadded, signed as [tailStrip] is; 0 when anything is unknown. */
    fun albumStrip(padded: Boolean, width: Int, cap: Int, outgoing: Boolean?, rtl: Boolean): Int = when {
        padded || width <= 0 || width > cap || outgoing == null -> 0
        outgoing != rtl -> width
        else -> -width
    }

    /** Whether a borderless text row is framed for its link card: the card sits in the row and shows, shows a large picture, and its text is padded by the strip. */
    fun linkFramed(cardInRow: Boolean, cardShown: Boolean, largeShown: Boolean, strip: Int): Boolean =
        cardInRow && cardShown && largeShown && strip != 0

    /** What a layout of a watched text row does: frame it (1), give WhatsApp its own frame back (-1) or leave it (0); a row another frame holds is left alone. */
    fun linkStep(framed: Boolean, wanted: Boolean, heldElsewhere: Boolean): Int = when {
        heldElsewhere -> 0
        wanted && !framed -> 1
        framed && !wanted -> -1
        else -> 0
    }

    /** Whether a marked WDS view's clip, just set again by WhatsApp, is opened: always for a framed photo's, and for a link card's only while its row is framed for it. */
    fun reopensClip(linkMark: Boolean, framedForLink: Boolean): Boolean = !linkMark || framedForLink

    /** The frame's left edge in a box from [left] to [right]: past a strip on that side, unless it would leave nothing. */
    fun frameLeft(left: Int, right: Int, strip: Int): Int = if (strip < 0 && right - left + strip > 0) left - strip else left

    /** The frame's right edge: short of a strip on that side, unless it would leave nothing. */
    fun frameRight(left: Int, right: Int, strip: Int): Int = if (strip > 0 && right - left - strip > 0) right - strip else right

    /** A time chip's left edge, a reach past what it holds; kept inside its wrapper unless it lies on the picture. */
    fun chipLeft(contentLeft: Float, reach: Float, inWrapper: Boolean): Float =
        if (inWrapper) maxOf(0f, contentLeft - reach) else contentLeft - reach

    /** A time chip's right edge, the same way against its wrapper's [width]. */
    fun chipRight(contentRight: Float, reach: Float, width: Float, inWrapper: Boolean): Float =
        if (inWrapper) minOf(width, contentRight + reach) else contentRight + reach

    /** How far a plain glass bubble's content moves right, px: half the difference of WhatsApp's paddings round its body, which puts that body's centre on the glass's; 0 for a padding out of range. */
    fun contentShift(padLeft: Int, padRight: Int, cap: Int): Int {
        if (padLeft < 0 || padRight < 0 || padLeft > cap || padRight > cap) return 0
        val d = padRight - padLeft
        val half = (Math.abs(d) + 1) / 2
        return if (d < 0) -half else half
    }

    /** The same shift as WhatsApp draws the bubble, px: reversed for one it draws mirrored, whose padding then lies the other way round. */
    fun drawnShift(shift: Int, mirrored: Boolean): Int = if (mirrored) -shift else shift

    /** Where a row's content sits, px right of where WhatsApp lays it: the shift as drawn, or none while the content stays. */
    fun contentOffset(drawn: Int, moves: Boolean): Int = if (moves) drawn else 0

    /** How far an overlay on a link card's large picture moves right, px: in by the strip when it hangs from the strip's side (-1 left, 1 right), else not at all. */
    fun overlayShift(strip: Int, side: Int): Int = if (strip != 0 && side != 0 && (strip < 0) == (side < 0)) -strip else 0
}
