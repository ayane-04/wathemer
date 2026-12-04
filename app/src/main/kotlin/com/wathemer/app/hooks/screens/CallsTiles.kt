// Which children of the Calls and Communities lists share a tile, and the rects the list's backdrop stamps for them, plus the actions shelf's rect.
package com.wathemer.app.hooks.screens

import android.view.View
import android.view.ViewGroup
import com.wathemer.app.glass.RectList
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.glass.CARD_CONTENT_PAD_DP
import com.wathemer.app.hooks.glass.CARD_GAP_DP
import com.wathemer.app.hooks.glass.CARD_RADIUS_DP
import com.wathemer.app.hooks.glass.chipRim
import com.wathemer.app.hooks.glass.chipTint
import com.wathemer.app.hooks.glass.tagKey

internal object CallsTiles {

    private const val MAX = 48

    private val kindTag = tagKey("wathemer-tile-kind")

    private val ruleTag = tagKey("wathemer-tile-rule")

    private val tops = IntArray(MAX)

    private val bottoms = IntArray(MAX)

    private val kinds = IntArray(MAX)

    private val order = IntArray(MAX)

    private val tileTop = IntArray(MAX)

    private val tileBottom = IntArray(MAX)

    private val tileFlags = IntArray(MAX)

    private val stripAt = IntArray(2)

    private var callsHit = false

    private var communitiesHit = false

    /** One rect per tile in the list's own px, as wide as the card; every frame from the backdrop's pre-draw, with no allocation. */
    fun collect(list: ViewGroup, calls: Boolean, out: RectList) {
        val d = list.resources.displayMetrics.density
        val n = gather(list, calls)
        if (n == 0) return
        val pad = (CARD_CONTENT_PAD_DP * d).toInt()
        val left = (list.paddingLeft - pad).toFloat()
        val right = (list.width - list.paddingRight + pad).toFloat()
        val t = tiles(n, calls, d, list)
        for (i in 0 until t) {
            if (tileBottom[i] - tileTop[i] < 8f * d) continue
            out.add(left, tileTop[i].toFloat(), right, tileBottom[i].toFloat())
        }
    }

    /** One ledger line per tab, the first time it stamps a tile. */
    fun noteHit(calls: Boolean, tiles: Int) {
        if (if (calls) callsHit else communitiesHit) return
        if (calls) callsHit = true else communitiesHit = true
        HookLog.hit(if (calls) "screens/calls/sections" else "screens/communities/cards", "$tiles tiles")
    }

    /** The strip's panel on the one card: the chips' tint and rim, since a second stamp of the same glass would vanish into the card. */
    fun collectShelf(list: ViewGroup, layer: FlatLayer) {
        if (!stripBox(list, stripAt)) return
        val inset = SHELF_IN_CARD_DP * list.resources.displayMetrics.density
        // Read each frame: the tint's channel is picked from the wallpaper after the first panes are built.
        layer.add(
            list.paddingLeft.toFloat(), stripAt[0] + inset,
            (list.width - list.paddingRight).toFloat(), stripAt[1] - inset,
            chipTint(list), chipRim(list),
        )
    }

    /** The strip's box in the list's own px with WhatsApp's own margins; false when the list shows none. */
    private fun stripBox(list: ViewGroup, out: IntArray): Boolean {
        for (i in 0 until list.childCount) {
            val c = list.getChildAt(i) ?: continue
            if (c.visibility != View.VISIBLE || c.height <= 0 || callsKind(c) != TileMath.K_SHELF) continue
            val lp = c.layoutParams as? ViewGroup.MarginLayoutParams
            val shift = c.translationY.toInt()
            out[0] = shift + c.top - (lp?.topMargin ?: 0)
            out[1] = shift + c.bottom + (lp?.bottomMargin ?: 0)
            return true
        }
        return false
    }

    /** The children in the list's own px with their own vertical margins, ordered by top, and their kinds. */
    private fun gather(list: ViewGroup, calls: Boolean): Int {
        var n = 0
        for (i in 0 until list.childCount) {
            if (n == MAX) break
            val c = list.getChildAt(i) ?: continue
            if (c.visibility != View.VISIBLE || c.height <= 0 || c.width <= 0) continue
            val lp = c.layoutParams as? ViewGroup.MarginLayoutParams
            val shift = c.translationY.toInt()
            tops[n] = shift + c.top - (lp?.topMargin ?: 0)
            bottoms[n] = shift + c.bottom + (lp?.bottomMargin ?: 0)
            val k = if (calls) callsKind(c) else communityKind(c)
            kinds[n] = k
            if (calls && c.getTag(ruleTag) == null) {
                c.setTag(ruleTag, true)
                if (k == TileMath.K_BARE) hideFooterRule(c)
            }
            n++
        }
        TileMath.sort(n, tops, order)
        return n
    }

    /** The tiles of the gathered children, with the top or bottom of a run that the list continues past carried beyond the list so no corner shows. */
    private fun tiles(n: Int, calls: Boolean, d: Float, list: ViewGroup): Int {
        val t = TileMath.build(
            n, calls, order, kinds, tops, bottoms, tileTop, tileBottom, tileFlags,
            (CARD_GAP_DP * d).toInt(), (SHELF_UP_DP * d).toInt(),
        )
        if (t > 0) {
            val over = (4f * CARD_RADIUS_DP * d).toInt()
            if ((tileFlags[0] and TileMath.F_START) == 0 && list.canScrollVertically(-1)) tileTop[0] = -over
            if ((tileFlags[t - 1] and TileMath.F_CLOSED) == 0 && list.canScrollVertically(1)) tileBottom[t - 1] = list.height + over
        }
        return t
    }

    /** Cached per view: a recycled view keeps its type for life. */
    private fun callsKind(c: View): Int {
        (c.getTag(kindTag) as? Int)?.let { return it }
        val name = c.javaClass.name
        val k = when {
            name.endsWith("WDSSectionHeader") -> TileMath.K_HEADER
            isStrip(c) -> TileMath.K_SHELF
            isBareCall(c, name) -> TileMath.K_BARE
            else -> TileMath.K_ROW
        }
        c.setTag(kindTag, k)
        return k
    }

    private fun isStrip(c: View): Boolean =
        c is ViewGroup && c.childCount == 1 && c.getChildAt(0).javaClass.name.contains("CallInitiationHScroll")

    /** Banners, the carousel, the empty state, the loading row and the encryption footer keep no tile. */
    private fun isBareCall(c: View, name: String): Boolean {
        val id = c.id
        if (id != View.NO_ID && (id == CallsIds.clientBanner || id == CallsIds.qpBanner || id == CallsIds.loading)) return true
        if (name.contains("Carousel") || name.contains("NullState")) return true
        val g = c as? ViewGroup ?: return false
        return CallsIds.e2eeText != 0 && g.findViewById<View>(CallsIds.e2eeText) != null
    }

    private fun communityKind(c: View): Int {
        (c.getTag(kindTag) as? Int)?.let { return it }
        val g = c as? ViewGroup
        val k = when {
            g == null -> TileMath.K_ROW
            CallsIds.creationBanner != 0 && g.findViewById<View>(CallsIds.creationBanner) != null -> TileMath.K_BARE
            CallsIds.subject != 0 && g.findViewById<View>(CallsIds.subject) != null -> TileMath.K_HEADER
            CallsIds.viewMore != 0 && g.findViewById<View>(CallsIds.viewMore) != null -> TileMath.K_VIEWALL
            else -> TileMath.K_ROW
        }
        c.setTag(kindTag, k)
        return k
    }

    /** Once per view: the footer's hairline would sit on bare wallpaper below the last tile; INVISIBLE keeps the row's height. */
    private fun hideFooterRule(c: View) {
        if (CallsIds.footerRule == 0) return
        val rule = (c as? ViewGroup)?.findViewById<View>(CallsIds.footerRule) ?: return
        if (rule.visibility == View.VISIBLE) rule.visibility = View.INVISIBLE
    }

    /** The strip's tile starts this far above WhatsApp's own margin, so it clears the title as the card does. */
    private const val SHELF_UP_DP = 4f

    /** The shelf on the one card sits this far in from the strip's margins. */
    private const val SHELF_IN_CARD_DP = 2f
}
