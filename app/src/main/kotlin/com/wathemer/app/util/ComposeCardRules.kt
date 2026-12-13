// Where the glass sits on a WhatsApp Compose page, read from its accessibility nodes, as rules the harness can hold without Android.
package com.wathemer.app.util

object ComposeCardRules {

    /** The class name Compose gives a node that scrolls vertically and is no collection. */
    const val SCROLL_CLASS = "android.widget.ScrollView"

    /** One node in breadth-first order, the host first: its box on screen, its parent's index (-1 for the host), and whether it scrolls. */
    class Node(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
        val parent: Int,
        val scroller: Boolean,
        val scrollable: Boolean,
    ) {
        val width: Int get() = right - left
        val height: Int get() = bottom - top
    }

    /** A page's parts on screen: its top bar, the box its content is carded in, how far that content inks, and whether it scrolls. */
    class Page(
        val barLeft: Int,
        val barTop: Int,
        val barRight: Int,
        val barBottom: Int,
        val viewLeft: Int,
        val viewTop: Int,
        val viewRight: Int,
        val viewBottom: Int,
        val inkTop: Int,
        val inkBottom: Int,
        val scrolls: Boolean,
    ) {
        /** Nothing in the box inks yet. */
        val empty: Boolean get() = inkBottom <= inkTop
    }

    /** The page as [nodes] show it, or null when it has no top bar: [slack] is the rounding a box may be off by, a bar is [minBar] to [maxBar] tall. */
    fun read(nodes: List<Node>, slack: Int, minBar: Int, maxBar: Int): Page? {
        val host = nodes.firstOrNull() ?: return null
        if (host.width <= 0 || host.height <= 0) return null
        val s = mainScroller(nodes)
        val b = topBar(nodes, s, slack, minBar, maxBar)
        if (b < 0) return null
        val bar = nodes[b]
        val parents = BooleanArray(nodes.size)
        for (n in nodes) if (n.parent >= 0 && n.parent < nodes.size) parents[n.parent] = true
        var inkTop = Int.MAX_VALUE
        var inkBottom = Int.MIN_VALUE
        for (i in 1 until nodes.size) {
            if (!inks(nodes, i, s, bar.bottom, parents[i])) continue
            inkTop = minOf(inkTop, nodes[i].top)
            inkBottom = maxOf(inkBottom, nodes[i].bottom)
        }
        // A page with a scroller is carded in its scroller, as a View page is in its list; one without, under its bar.
        val scroller = if (s >= 0) nodes[s] else null
        val viewTop = scroller?.top ?: bar.bottom
        if (inkBottom == Int.MIN_VALUE) {
            inkTop = viewTop
            inkBottom = viewTop
        }
        return Page(
            bar.left, bar.top, bar.right, bar.bottom,
            scroller?.left ?: host.left, viewTop, scroller?.right ?: host.right, scroller?.bottom ?: host.bottom,
            inkTop, inkBottom, scroller?.scrollable == true,
        )
    }

    /** True for a node that scrolls up and down: Compose's scroll class, or a collection that scrolls and is not a single row across. */
    fun isScroller(className: String?, scrollable: Boolean, collection: Boolean, rows: Int, columns: Int): Boolean =
        className == SCROLL_CLASS || (collection && scrollable && !(rows == 1 && columns != 1))

    /** The node that scrolls the page: the largest scroller at least a third of the host tall and half its width, or -1. */
    fun mainScroller(nodes: List<Node>): Int {
        val host = nodes.firstOrNull() ?: return -1
        var best = -1
        var bestArea = 0L
        for (i in 1 until nodes.size) {
            val n = nodes[i]
            if (!n.scroller || n.height * 3 < host.height || n.width * 2 < host.width) continue
            val area = n.width.toLong() * n.height
            if (area > bestArea) {
                best = i
                bestArea = area
            }
        }
        return best
    }

    /** The top bar: a node at the host's top, nearly its width and bar-tall, ending by the scroller's top; the one ending highest, or -1. */
    fun topBar(nodes: List<Node>, scroller: Int, slack: Int, minBar: Int, maxBar: Int): Int {
        val host = nodes.firstOrNull() ?: return -1
        // The bar ends where the scroller starts, which also keeps out the scroller and every row in it.
        val floor = if (scroller >= 0) nodes[scroller].top + slack else Int.MAX_VALUE
        var best = -1
        for (i in 1 until nodes.size) {
            val n = nodes[i]
            if (n.top < host.top - slack || n.top > host.top + slack) continue
            if (n.width * 10 < host.width * 9 || n.height < minBar || n.height > maxBar || n.bottom > floor) continue
            // A slot that also holds what sits under the bar ends lower than the bar's own row.
            if (best < 0 || n.bottom < nodes[best].bottom) best = i
        }
        return best
    }

    /** True when node [i] is content that inks: a child of the scroller, or with no scroller a node with no child here that sits under the bar. */
    fun inks(nodes: List<Node>, i: Int, scroller: Int, barBottom: Int, hasChild: Boolean): Boolean {
        val n = nodes[i]
        if (n.height <= 0 || n.width <= 0) return false
        if (scroller >= 0) return n.parent == scroller
        return !hasChild && n.top >= barBottom
    }

    /** The card's left, top, right and bottom on screen, or null when there is nothing to card: a page that scrolls takes its scroller's box, a short one hugs its ink. */
    fun card(page: Page, side: Int, gap: Int, pad: Int): IntArray? {
        if (page.empty) return null
        val left = page.viewLeft + side
        val right = page.viewRight - side
        if (right - left < gap) return null
        // The View pages' gap under the bar, so band and card never touch; down to the scroller's foot, where it clips its rows.
        if (page.scrolls) {
            val top = page.viewTop + gap
            if (page.viewBottom - top < gap) return null
            return intArrayOf(left, top, right, page.viewBottom)
        }
        val full = page.viewBottom - gap
        // Content laid out close under the bar pulls the card's top up with it, never above the box.
        val top = maxOf(page.viewTop, minOf(page.viewTop + gap, page.inkTop - pad))
        var bottom = minOf(full, page.inkBottom + pad)
        // A bottom edge just short of the box reads as cut off mid air, as on the View pages.
        if ((bottom - top) * 4 >= (full - top) * 3) bottom = full
        if (bottom - top < gap) return null
        return intArrayOf(left, top, right, bottom)
    }

    /** True when the page may be clipped at the [card]'s sides: the card reaches to within [side] of the bar's ends; a narrower card's clip would cut the bar's buttons. */
    fun clipsAtCard(page: Page, card: IntArray, side: Int): Boolean =
        card[0] - page.barLeft <= side && page.barRight - card[2] <= side

    /** Where the capsule's row starts: under the status bar when the bar reaches up behind it, else at the bar's own top. */
    fun barRowTop(barTop: Int, barBottom: Int, statusBottom: Int): Int =
        if (statusBottom > barTop && statusBottom < barBottom) statusBottom else barTop

    /** True when the page's own layouts cannot move its glass: it scrolls, so its card is its scroller's box, or it has no glass at all. */
    fun fixedGlass(page: Page?): Boolean = page?.scrolls ?: true

    /** A read at the start of a burst is due once [quiet] has passed since the last read; for a page whose glass is [fixed], only when the [window] laid out. */
    fun leadDue(now: Long, lastRead: Long, quiet: Long, fixed: Boolean, window: Boolean): Boolean =
        (window || !fixed) && now - lastRead >= quiet

    /** The virtual id in a packed accessibility node id: its high half. */
    fun virtualId(nodeId: Long): Int = (nodeId ushr 32).toInt()
}
