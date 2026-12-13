// The cards: a rounded pane behind each list page, sized to the list or its rows' ink, plus the folder header.
// Every edge is re-derived each pass from the live views; only WhatsApp's own paddings are captured, once each.
package com.wathemer.app.hooks.glass

import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.AbsListView
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.Space
import android.widget.TextView
import com.wathemer.app.glass.GlassView
import com.wathemer.app.hooks.WaIds
import com.wathemer.app.hooks.WaeCompat
import com.wathemer.app.hooks.screens.CallsScreen
import com.wathemer.app.hooks.screens.PageTitles
import com.wathemer.app.hooks.screens.ScreenOpts
import com.wathemer.app.hooks.screens.SettingsGroups
import com.wathemer.app.hooks.screens.StatusNative
import com.wathemer.app.hooks.screens.StatusOnChats
import com.wathemer.app.hooks.waId
import com.wathemer.app.util.ScreenOptions
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.abs

/** One per chats-style page: the pager keeps neighbours realised, and a module can add a second such page, so shared refs would track whichever attached last. */
internal class ChatsPage(host: ViewGroup) {
    /** The card's host: the page's own conversations_coordinator_layout, inside the pager so the card pages. */
    val host = WeakReference(host)
    var panel: WeakReference<GlassView>? = null
    var list: WeakReference<View>? = null
    var bar: WeakReference<View>? = null
}

// Read it through toMutableList: toList takes a lone entry without asking, and the collector can clear it in between.
/** Keyed by the page's coordinator; weak, so a destroyed page takes its state with it. */
internal val chatsPages = WeakHashMap<ViewGroup, ChatsPage>()

/** conversations_coordinator_layout's id, for the walk from a list or a search bar up to its page. */
internal var coordIdPin = 0

/** The chats page [v] belongs to, by its coordinator ancestor; null anywhere else. */
internal fun chatsPageOf(v: View): ChatsPage? {
    if (coordIdPin == 0) return null
    var p: View? = v
    var hops = 0
    while (p != null && hops < 12) {
        if (p.id == coordIdPin && p is ViewGroup) return chatsPages[p]
        p = p.parent as? View
        hops++
    }
    return null
}

/** The chats page on screen: a pager page shares the pager's left edge only while it is the current one. */
internal fun currentChatsPage(): ChatsPage? {
    for (page in chatsPages.values.toMutableList()) {
        val host = page.host.get() ?: continue
        if (host.width <= 0 || !host.isShown) continue
        host.getLocationOnScreen(hostAt)
        if (abs(hostAt[0]) < host.width / 2) return page
    }
    return null
}

// ── The updates page ──────────────────────────────────────────────────────────────
// Its own refs: the page's shape differs from Chats, and the host measures as a FrameLayout in both tab states.
internal var updatesHostRef: WeakReference<ViewGroup>? = null

internal var updatesListRef: WeakReference<View>? = null

private var updatesPanelRef: WeakReference<View>? = null

private var updatesTitleRef: WeakReference<View>? = null

private val updatesTitleTag = tagKey("wathemer-updates-title")

/** The chat-list card, at index 0 of the page's own coordinator so it travels with the page; one per chats page, geometry in [syncListCard]. */
internal fun injectListPanel(page: ChatsPage) {
    val parent = page.host.get() ?: return
    if (page.panel?.get()?.parent === parent) return
    if (!parent.isAttachedToWindow) return

    val glass = GlassView(parent.context).apply {
        underlay = wallpaperUnderlay(parent)
        params.apply {
            downsample = DOWNSAMPLE
            blurRadius = parent.dp(BLUR_DP)
            cornerRadius = parent.dp(CARD_RADIUS_DP)
            refractionEnabled = true
            bevelFraction = BEVEL_FRACTION
            depthRatio = DEPTH_RATIO
            maxDisplacePx = parent.dp(DISPLACE_DP)
            fresnelStrength = 0.5f
            tintColor = glassTintColor
            ios = iosGlassFor(parent)
        }
    }.asTabCard()
    // Zero-sized until syncListCard measures; plain MarginLayoutParams keeps out a compile-time coordinatorlayout dependency.
    parent.addView(glass, 0, ViewGroup.MarginLayoutParams(0, 0))
    page.panel = WeakReference(glass)
    syncListCard(page)
    XposedBridge.log("[$TAG] list card inserted at index 0 of ${parent.javaClass.simpleName} (${chatsPages.size} chats pages)")
}

private val cardRect = Rect()

private var loggedHostMismatch = false

/** Shared card recipe; the chat-list card keeps a twin in [injectListPanel], which an edit here leaves behind. */
internal fun newCardGlass(parent: ViewGroup): GlassView = GlassView(parent.context).apply {
    underlay = wallpaperUnderlay(parent)
    params.apply {
        downsample = DOWNSAMPLE
        blurRadius = parent.dp(BLUR_DP)
        cornerRadius = parent.dp(CARD_RADIUS_DP)
        refractionEnabled = true
        bevelFraction = BEVEL_FRACTION
        depthRatio = DEPTH_RATIO
        maxDisplacePx = parent.dp(DISPLACE_DP)
        fresnelStrength = 0.5f
        tintColor = glassTintColor
        ios = iosGlassFor(parent)
    }
}

/** Held while Cards behind lists is off: it draws nothing, and the syncs that pad and clip the list still size it. */
private fun GlassView.asTabCard(): GlassView = apply { params.enabled = LIST_CARDS }

/** True for a view on one of the four tab pages while their cards are off; a tint-only frost there takes its own copy of the wallpaper. */
internal fun onBareTab(v: View): Boolean {
    if (LIST_CARDS) return false
    for (page in chatsPages.values.toMutableList()) {
        val host = page.host.get() ?: continue
        // WhatsApp's own strip wears a pill with its own copy, so the tiles on it keep the tint.
        if (isAncestorOf(host, v)) return !StatusNative.onOwnPill(v, host)
    }
    updatesHostRef?.get()?.let { if (isAncestorOf(it, v)) return true }
    callsCard.host?.get()?.let { if (isAncestorOf(it, v)) return true }
    communityCard.host?.get()?.let { if (isAncestorOf(it, v)) return true }
    return false
}

/** The list's clip corner: the card's, or a straight edge while the cards are off. */
private fun listClipRadius(d: Float): Float = if (LIST_CARDS) CARD_RADIUS_DP * d else 0f

/** With the cards off the clip runs to the list's own foot, so rows pass under the nav; never up to the top, as an empty outline hides the list. */
private fun bareClipBottom(list: View, top: Int): Int = maxOf(list.height, top + 1)

/** Updates card and big title in the page's FrameLayout; it stacks, so the list is moved down by paddingTop in [syncUpdatesCard]. */
internal fun injectUpdatesCard(host: ViewGroup) {
    if (host.getTag(updatesTitleTag) != null) return
    if (!host.isAttachedToWindow) return
    host.setTag(updatesTitleTag, true)

    val glass = newCardGlass(host).asTabCard()
    host.addView(glass, 0, FrameLayout.LayoutParams(0, 0))
    updatesPanelRef = WeakReference(glass)

    val ctx = host.context
    val tv = TextView(ctx).apply {
        text = navLabelForPage(host) ?: navLabel(1) ?: "Updates"
        setTextSize(TypedValue.COMPLEX_UNIT_SP, TITLE_SP)
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(primaryTextColor(ctx))
        includeFontPadding = false
        maxLines = 1
        setPadding(
            host.dp(16f).toInt(), host.dp(2f).toInt(),
            host.dp(16f).toInt(), host.dp(10f).toInt(),
        )
    }
    host.addView(
        tv,
        FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ),
    )
    updatesTitleRef = WeakReference(tv)
    registerBigTitle(tv)
    XposedBridge.log("[$TAG] updates card + title '${tv.text}' inserted")
}

/** A tab page's card ends where its rows rest, or with Immersive Navbar runs on under the nav, inset like its sides. */
private fun cardBottomFor(host: View, inset: Int, rest: Int, side: Int): Int =
    if (IMMERSIVE_NAV && inset > 0) host.height - side else rest

/** Lowest ink under [v] in its own pixels, read from layout so a row sliding into place cannot skew it; MIN_VALUE when nothing inks. */
private fun inkBottomIn(v: View, depth: Int): Int {
    if (v.visibility == View.GONE || v.width <= 0 || v.height <= 0) return Int.MIN_VALUE
    val group = v as? ViewGroup
    var low = Int.MIN_VALUE
    if (group != null && depth < 6 && group.childCount > 0) {
        for (i in 0 until group.childCount) {
            val c = group.getChildAt(i)
            val b = inkBottomIn(c, depth + 1)
            if (b != Int.MIN_VALUE) low = maxOf(low, c.top + b)
        }
        if (!paintsSomething(v)) return low
    }
    if (group == null && (v.javaClass === View::class.java || v is Space) && !paintsSomething(v) && v.foreground == null) return low
    return maxOf(low, v.height)
}

/** Where a short list's card should end, in the list's own pixels: its lowest ink plus the pad; -1 while the list scrolls or holds nothing, so the card keeps its box. */
private fun fitBottomIn(list: View, pad: Int): Int {
    val g = list as? ViewGroup ?: return -1
    var reach = Int.MIN_VALUE
    for (i in 0 until g.childCount) reach = maxOf(reach, g.getChildAt(i).bottom)
    // Rows running into the bottom padding mean the list scrolls, which spares every long list the scroll queries.
    if (reach == Int.MIN_VALUE || reach > g.height - g.paddingBottom) return -1
    if (g.canScrollVertically(-1) || g.canScrollVertically(1)) return -1
    var low = Int.MIN_VALUE
    for (i in 0 until g.childCount) {
        val c = g.getChildAt(i)
        val b = inkBottomIn(c, 1)
        if (b != Int.MIN_VALUE) low = maxOf(low, c.top + b)
    }
    return if (low == Int.MIN_VALUE) -1 else low + pad
}

/** A short list's card bottom: under its rows, or [full] when they reach the resting edge [rest] (a floating nav then keeps the card under it) or would leave a sliver. */
private fun fitCardBottom(fit: Int, listTop: Int, top: Int, rest: Int, full: Int, gap: Int, radius: Float): Int {
    if (fit < 0) return full
    val hug = listTop + fit
    if (hug - top < 2 * radius) return full
    if (full > rest && hug > rest - gap) return full
    return minOf(hug, full)
}

/** Title clearance matches the Chats title's, the header's height plus its small gap, and every clip edge comes from the list's own padding box or foot. */
internal fun syncUpdatesCard() {
    val host = updatesHostRef?.get() ?: return
    val glass = updatesPanelRef?.get() as? GlassView ?: return
    val list = updatesListRef?.get() ?: return
    val title = updatesTitleRef?.get() as? TextView ?: return
    val header = headerRef?.get() ?: return
    if (host.width <= 0 || host.height <= 0 || header.height <= 0) return
    val inset = bottomInset
    if (inset <= 0) return

    val d = host.resources.displayMetrics.density
    val side = (CARD_INSET_DP * d).toInt()
    val gap = (CARD_GAP_DP * d).toInt()

    // Captured before anything below mutates, and used by both mutation sites.
    val wasAtTop = !list.canScrollVertically(-1)

    val clearance = header.height + (4f * d).toInt()
    val tlp = title.layoutParams as? ViewGroup.MarginLayoutParams ?: return
    if (com.wathemer.app.hooks.screens.ChatsHeaderScreen.placeTabTitle(title, tlp, clearance, clearance)) {
        title.layoutParams = tlp
        // The title is re-created on every visit, so the repin has to ride this branch each time.
        if (wasAtTop) repinToTop(list)
        return              // re-enter once the title has been laid out at its new place
    }
    if (title.height <= 0) return

    val top = tlp.topMargin + title.height + gap
    val bottom = host.height - inset - gap
    val right = host.width - side
    if (bottom - top < gap || right - side < gap) return
    val pad = (CARD_CONTENT_PAD_DP * d).toInt()
    val cardBottom = fitCardBottom(
        fitBottomIn(list, pad), list.top, top, bottom, cardBottomFor(host, inset, bottom, side), gap, CARD_RADIUS_DP * d,
    )

    // Padding first, because the clip below reads it.
    val padBottom = host.height - bottom + pad
    val rowSide = if (LIST_CARDS) side + pad else 0
    if (list.paddingLeft != rowSide || list.paddingTop != top + pad ||
        list.paddingRight != rowSide || list.paddingBottom != padBottom
    ) {
        list.setPadding(rowSide, top + pad, rowSide, padBottom)
        if (wasAtTop) repinToTop(list)
    }

    val lp = glass.layoutParams as? FrameLayout.LayoutParams ?: return
    if (lp.width != right - side || lp.height != cardBottom - top ||
        lp.leftMargin != side || lp.topMargin != top
    ) {
        lp.width = right - side
        lp.height = cardBottom - top
        lp.leftMargin = side
        lp.topMargin = top
        glass.layoutParams = lp
        XposedBridge.log("[$TAG] updates card $side,$top-$right,$cardBottom")
    }

    // The pad comes back off so the clip lands on the border while the content sits inside it.
    val cl = list.paddingLeft - pad
    val ct = list.paddingTop - pad
    val cr = list.width - list.paddingRight + pad
    val cb = if (LIST_CARDS) list.height - list.paddingBottom + pad + (cardBottom - bottom) else bareClipBottom(list, ct)
    val radius = listClipRadius(d)
    val provider = list.outlineProvider as? CardOutline
    if (provider == null) {
        list.outlineProvider = CardOutline(cl, ct, cr, cb, radius)
        list.clipToOutline = true
        list.invalidateOutline()
    } else if (provider.set(cl, ct, cr, cb, radius)) {
        // Gated on a real move: an unconditional invalidateOutline from a pre-draw path schedules the next frame forever.
        list.invalidateOutline()
    }
}

/** Every chats page from its own refs; the driver calls this per global layout. */
internal fun syncListCard() {
    for (page in chatsPages.values.toMutableList()) syncListCard(page)
}

/** Size the card and clip the list to the same rect; runs on every global layout, so every write is guarded to stay idempotent. */
internal fun syncListCard(page: ChatsPage) {
    StatusOnChats.syncPage(page)
    val host = page.host.get() ?: return
    val glass = page.panel?.get() ?: return
    val list = page.list?.get() ?: return
    if (host.width <= 0 || host.height <= 0) return
    if (list.width <= 0 || list.height <= 0) return
    // Only a window holding the floating nav reserves its strip, asked structurally, never by Activity name or install order.
    val navInWindow = navContainerIdPin != 0 &&
        host.rootView?.findViewById<View>(navContainerIdPin) != null
    val inset = (if (navInWindow) bottomInset else 0) + com.wathemer.app.hooks.screens.ChatsHeaderScreen.bottomExtra(page)
    if (navInWindow && inset <= 0) return          // nav is here but not floated yet

    val d = host.resources.displayMetrics.density
    val side = (CARD_INSET_DP * d).toInt()
    val gap = (CARD_GAP_DP * d).toInt()

    // The list's origin in its own page, so this never crosses the pager boundary that cut the avatars off.
    val r = cardRect
    r.set(0, 0, list.width, list.height)
    if (!host.offsetDescendantRect(list, r)) return
    val listTop = r.top

    // bottomInset is measured in id/content; the page shares its bounds, and this logs once if that ever stops holding.
    val content = contentRef?.get()
    if (content != null && content.height != host.height && !loggedHostMismatch) {
        loggedHostMismatch = true
        XposedBridge.log(
            "[$TAG] card host height ${host.height} != id/content ${content.height}; " +
                "the card's bottom edge assumes they match"
        )
    }

    // paddingTop already carries the content pad (syncListExtension owns it), so take it back off to land on the border.
    val pad = (CARD_CONTENT_PAD_DP * d).toInt()
    var top = listTop + list.paddingTop - pad
    // A status strip (ours or WaEnhancer's IGStatus) stands above the list in the same container; the card grows up to take in one that sits in it.
    val strip = (list.parent as? ViewGroup)?.let { statusStripOf(it) }
    if (strip != null && strip.isShown && strip.height > 0) {
        seatStatusStrip(strip, side, pad, gap)
        r.set(0, 0, strip.width, strip.height)
        if (host.offsetDescendantRect(strip, r) && !StatusOnChats.sitsAboveCard(strip)) top = minOf(top, r.top - pad)
    }
    val bottom = host.height - inset - gap
    val right = host.width - side
    if (bottom - top < gap || right - side < gap) return
    // The home screen's card keeps its whole box however few the chats; the other pages' cards end with their content.
    val cardBottom = cardBottomFor(host, inset, bottom, side)

    val lp = glass.layoutParams as? ViewGroup.MarginLayoutParams ?: return
    if (lp.width != right - side || lp.height != cardBottom - top ||
        lp.leftMargin != side || lp.topMargin != top
    ) {
        lp.width = right - side
        lp.height = cardBottom - top
        lp.leftMargin = side
        lp.topMargin = top
        glass.layoutParams = lp
        XposedBridge.log("[$TAG] list card $side,$top-$right,$cardBottom (r=${(CARD_RADIUS_DP * d).toInt()})")
    }

    // Inset the rows to the card; without the horizontal padding the clip slices the avatars.
    val padBottom = host.height - bottom + pad
    // With the cards off the rows run full width.
    val rowSide = if (LIST_CARDS) side + pad else 0
    if (list.paddingLeft != rowSide || list.paddingRight != rowSide || list.paddingBottom != padBottom) {
        list.setPadding(rowSide, list.paddingTop, rowSide, padBottom)
    }

    // ── The clip is the list's own padding box, and nothing else ──────────────────
    // Derived any other way it crosses the pager boundary, sticks (child offsets skip layout), and cut the avatars off.
    // The pad comes back off so the clip lands on the card's border while the content sits inside it.
    val cl = list.paddingLeft - pad
    val ct = list.paddingTop - pad
    val cr = list.width - list.paddingRight + pad
    // Under Immersive Navbar the bottom edge runs on with the card by a constant, so it never moves with the page.
    val cb = if (LIST_CARDS) list.height - list.paddingBottom + pad + (cardBottom - bottom) else bareClipBottom(list, ct)
    val clipRadius = com.wathemer.app.hooks.screens.ChatsListScreen.syncList(page, glass, listClipRadius(d))
    val provider = list.outlineProvider as? CardOutline
    if (provider == null) {
        list.outlineProvider = CardOutline(cl, ct, cr, cb, clipRadius)
        list.clipToOutline = true
        list.invalidateOutline()
    } else if (provider.set(cl, ct, cr, cb, clipRadius)) {
        // Gated on a real move: an unconditional invalidateOutline from a pre-draw path schedules the next frame forever.
        list.invalidateOutline()
    }
}

// ── Folder pages that reuse the chat-list layout ───────────────────────────────────
// Archived carries conversations_coordinator_layout but no header, nav or big title, so it takes its own card.
// Its own refs too, kept out of chatsPages, so no home lookup follows the user off the home screen.
private var folderHostRef: WeakReference<ViewGroup>? = null

private var folderPanelRef: WeakReference<GlassView>? = null

private val folderCardTag = tagKey("wathemer-folder-card")

internal fun injectFolderCard(host: ViewGroup) {
    if (host.getTag(folderCardTag) != null) return
    host.setTag(folderCardTag, true)
    val glass = newCardGlass(host)
    host.addView(glass, 0, ViewGroup.MarginLayoutParams(0, 0))
    folderHostRef = WeakReference(host)
    folderPanelRef = WeakReference(glass)
    // The home hub never fires here, so this card drives itself or it is sized once at attach and never again.
    host.viewTreeObserver.addOnGlobalLayoutListener { runCatching { syncFolderCard() } }
    XposedBridge.log("[$TAG] folder card inserted into ${host.javaClass.simpleName}")
}

/** The list is resolved by id each pass, never remembered. */
private fun syncFolderCard() {
    val host = folderHostRef?.get() ?: return
    val glass = folderPanelRef?.get() ?: return
    if (host.width <= 0 || host.height <= 0) return
    runCatching { ensureFolderHeader(host, "archived") }
    val list = host.findViewById<View>(android.R.id.list) ?: return
    if (list.width <= 0 || list.height <= 0) return

    val d = host.resources.displayMetrics.density
    val side = (CARD_INSET_DP * d).toInt()
    val gap = (CARD_GAP_DP * d).toInt()
    val pad = (CARD_CONTENT_PAD_DP * d).toInt()

    // The list fills the host whatever it holds, so the card hugs the rows' ink, clamped to the host's band.
    inkUnion.setEmpty()
    (list as? ViewGroup)?.let { g ->
        for (i in 0 until g.childCount) collectInk(g.getChildAt(i), 1)
    }
    if (inkUnion.isEmpty) {
        if (glass.visibility != View.GONE) glass.visibility = View.GONE
        return
    }
    if (glass.visibility != View.VISIBLE) glass.visibility = View.VISIBLE
    host.getLocationOnScreen(hostAt)

    // Scrollable takes the viewport box so the clip can be the card; short content keeps the hug.
    val scrollable = list.canScrollVertically(1) || list.canScrollVertically(-1)
    val top =
        if (scrollable) gap else maxOf(gap, inkUnion.top - hostAt[1] - pad)
    var bottom =
        if (scrollable) host.height - gap
        else minOf(host.height - gap, inkUnion.bottom - hostAt[1] + pad)
    // The same three-quarters snap as the content cards: almost-full reads as cut off mid air.
    if (!scrollable && (bottom - top) * 4 >= (host.height - gap - top) * 3) {
        bottom = host.height - gap
    }
    val right = host.width - side
    if (bottom - top < gap || right - side < gap) return

    // Card edges in the list's own coordinates, then the content pad on top of each.
    val padL = (side - list.left).coerceAtLeast(0) + pad
    // The top from the gap, never the hugged top: ink chased through padding is a runaway recurrence.
    val padT = (gap - list.top).coerceAtLeast(0) + pad
    val padR = (list.left + list.width - right).coerceAtLeast(0) + pad
    if (list.paddingLeft != padL || list.paddingTop != padT || list.paddingRight != padR) {
        // Before the mutation: growing paddingTop leaves the list scrolled by what was added.
        val wasAtTop = !list.canScrollVertically(-1)
        (list as? ViewGroup)?.clipToPadding = false
        list.setPadding(padL, padT, padR, list.paddingBottom)
        if (wasAtTop) repinToTop(list)
    }

    val lp = glass.layoutParams as? ViewGroup.MarginLayoutParams ?: return
    if (lp.width != right - side || lp.height != bottom - top ||
        lp.leftMargin != side || lp.topMargin != top
    ) {
        lp.width = right - side
        lp.height = bottom - top
        lp.leftMargin = side
        lp.topMargin = top
        glass.layoutParams = lp
        XposedBridge.log("[$TAG] folder card $side,$top-$right,$bottom")
    }

    // The clip IS the card rect in the list's coordinates, all four edges.
    val cl = side - list.left
    val ct = top - list.top
    val cr = right - list.left
    val cb = bottom - list.top
    val provider = list.outlineProvider as? CardOutline
    if (provider == null) {
        list.outlineProvider = CardOutline(cl, ct, cr, cb, CARD_RADIUS_DP * d)
        list.clipToOutline = true
        list.invalidateOutline()
    } else if (provider.set(cl, ct, cr, cb, CARD_RADIUS_DP * d)) {
        list.invalidateOutline()
    }
}

// ── List pages whose own root cannot host a pane ───────────────────────────────────
// None of their roots stack, so android.R.id.content hosts, looked up directly as a framework id and never through waId.
// Weak values here and below: the pane sits in the key's own window, and a strong value would pin a dead window's tree.
private val contentCards = WeakHashMap<View, WeakReference<GlassView>>()

private val contentCardTag = tagKey("wathemer-content-card")

private val contentCardRect = Rect()

private val inkUnion = Rect()

private val inkAt = IntArray(2)

internal val hostAt = IntArray(2)

/** Screen-px union of what under [v] paints: a group that only holds children is not ink, nor is the wallpaper protocol's ColorDrawable(0). */
private fun collectInk(v: View, depth: Int) {
    // GONE, not "other than VISIBLE": an INVISIBLE view reserves its box and turning it on is no layout.
    if (v.visibility == View.GONE || v.width <= 0 || v.height <= 0) return
    val group = v as? ViewGroup
    if (group != null && depth < 6 && group.childCount > 0) {
        for (i in 0 until group.childCount) collectInk(group.getChildAt(i), depth + 1)
        if (!paintsSomething(v)) return
    }
    // A spacer paints nothing; counted, it holds the card open over empty space and hides a page's centring.
    if (group == null && (v.javaClass === View::class.java || v is Space) && !paintsSomething(v) && v.foreground == null) return
    v.getLocationOnScreen(inkAt)
    inkUnion.union(inkAt[0], inkAt[1], inkAt[0] + v.width, inkAt[1] + v.height)
}

private fun paintsSomething(v: View): Boolean {
    val bg = v.background ?: return false
    if (bg is ColorDrawable && (bg.color ushr 24) == 0) return false
    return bg.alpha != 0
}

/** The view from [v] up to [host] that paints a background of its own, not a plain colour, over half the window; a card at index 0 would sit buried under it. */
private fun buriedUnder(v: View, host: ViewGroup): View? {
    var anc: View? = v
    while (anc != null && anc !== host) {
        if (paintsSomething(anc) && anc.height >= host.height / 2 && anc.background !is ColorDrawable) return anc
        anc = anc.parent as? View
    }
    return null
}

/** frameCard is for grids that own their geometry: the VIEW is inset by margins and the card wraps its frame, so nothing inside is ever mutated. */
internal fun injectContentCard(list: View, label: String, frameCard: Boolean = false) {
    // A view that already carries its block's card needs no page card over the same box.
    if (list.getTag(contentCardTag) != null || list.getTag(blockCardTag) != null) return
    val host = list.rootView?.findViewById<ViewGroup>(android.R.id.content) ?: run {
        logOnce("$label: no android.R.id.content in this window, no card")
        return
    }
    if (!canStack(host)) {
        logOnce("$label: content is ${host.javaClass.simpleName}, which does not stack, no card")
        return
    }
    // A page painting its own full-size background buries a card at index 0; glass under an opaque page is work with no pixels.
    buriedUnder(list, host)?.let {
        logOnce("$label paints its own background (${it.javaClass.simpleName}), no card")
        return
    }
    list.setTag(contentCardTag, true)
    val glass = newCardGlass(host)
    host.addView(glass, 0, FrameLayout.LayoutParams(0, 0))
    contentCards[list] = WeakReference(glass)
    if (!frameCard) {
        (list as? ViewGroup)?.clipToPadding = false
        // A ListView's own divider reads as a seam over glass; transparent rather than null keeps the spacing.
        (list as? ListView)?.let { lv ->
            val h = lv.dividerHeight
            lv.divider = ColorDrawable(0)
            lv.dividerHeight = h
        }
    }
    val ref = WeakReference(list)
    host.viewTreeObserver.addOnGlobalLayoutListener {
        runCatching { ref.get()?.let { syncContentCard(it, label, frameCard) } }
    }
    if (frameCard) {
        // The appbar collapses because the grid REPORTS its scroll to it; cut the link and it cannot.
        list.isNestedScrollingEnabled = false
        runCatching { pinGalleryAppbar(host, label) }
        // Nothing in a pager page stacks, so the card follows the grid's live screen X from pre-draw: two reads at rest, a write on swipe.
        val glassRef = WeakReference(glass)
        val obs = host.viewTreeObserver
        val gAt = IntArray(2)
        val hAt = IntArray(2)
        obs.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                val grid = ref.get()
                val gl = glassRef.get()
                if (grid == null || gl == null || gl.parent == null) {
                    (if (obs.isAlive) obs else host.viewTreeObserver)
                        .removeOnPreDrawListener(this)
                    return true
                }
                if (!grid.isAttachedToWindow || gl.visibility != View.VISIBLE) return true
                val fg = (gl.getTag(frameGapTag) as? Int) ?: 0
                grid.getLocationOnScreen(gAt)
                host.getLocationOnScreen(hAt)
                val tx = (gAt[0] - fg - (hAt[0] + gl.left)).toFloat()
                if (abs(tx - gl.translationX) > 0.5f) gl.translationX = tx
                return true
            }
        })
    } else {
        // A collapsing appbar and the pager both move the list by offset, never by layout; the card follows its live box from pre-draw.
        val glassRef = WeakReference(glass)
        val obs = host.viewTreeObserver
        val lAt = IntArray(2)
        val hAt = IntArray(2)
        obs.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                val lv = ref.get()
                val gl = glassRef.get()
                if (lv == null || gl == null || gl.parent == null) {
                    (if (obs.isAlive) obs else host.viewTreeObserver)
                        .removeOnPreDrawListener(this)
                    return true
                }
                if (!lv.isAttachedToWindow || gl.visibility != View.VISIBLE) return true
                val off = gl.getTag(cardOffsetTag) as? IntArray ?: return true
                lv.getLocationOnScreen(lAt)
                host.getLocationOnScreen(hAt)
                val tx = (lAt[0] - hAt[0] + off[0] - gl.left).toFloat()
                val ty = (lAt[1] - hAt[1] + off[1] - gl.top).toFloat()
                if (abs(tx - gl.translationX) > 0.5f) gl.translationX = tx
                if (abs(ty - gl.translationY) > 0.5f) gl.translationY = ty
                return true
            }
        })
    }
    XposedBridge.log("[$TAG] $label card inserted into ${host.javaClass.simpleName}")
}

private val frameGapTag = tagKey("wathemer-frame-gap")

/** The card's left and top relative to its list's box, so a pre-draw can re-derive them from the list's live position. */
private val cardOffsetTag = tagKey("wathemer-card-offset")

private val appbarPinTag = tagKey("wathemer-appbar-pin")

/** The grid's own spacing, so the card's breathing room matches what sits between two thumbnails. */
private fun gridItemGap(grid: View, d: Float): Int {
    val g = grid as? ViewGroup ?: return (3f * d).toInt()
    var best = -1
    val cap = (24f * d).toInt()
    for (i in 0 until g.childCount) {
        val a = g.getChildAt(i) ?: continue
        for (j in i + 1 until g.childCount) {
            val b = g.getChildAt(j) ?: continue
            if (a.top == b.top && b.left >= a.right) {
                val gp = b.left - a.right
                if (gp in 1..cap && (best < 0 || gp < best)) best = gp
            }
        }
    }
    return if (best > 0) best else (3f * d).toInt()
}

private val pickerInsetTag = tagKey("wathemer-picker-inset")

/** The attach sheet's photo grid runs to the screen's edges; inset by the card margin and its own spacing, it sits inside the sheet's glass. */
internal fun insetPickerGrid(grid: View) {
    if (grid.getTag(pickerInsetTag) != null) return
    grid.setTag(pickerInsetTag, true)
    val apply = Runnable {
        runCatching {
            val mlp = grid.layoutParams as? ViewGroup.MarginLayoutParams ?: return@runCatching
            val d = grid.resources.displayMetrics.density
            val want = (CARD_INSET_DP * d).toInt() + gridItemGap(grid, d)
            if (mlp.leftMargin != want || mlp.rightMargin != want) {
                mlp.leftMargin = want
                mlp.rightMargin = want
                grid.layoutParams = mlp
                logOnce("attach sheet grid inset by $want px")
            }
        }
    }
    // Posted: a margin written from the grid's own layout callback is dropped with that pass.
    grid.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ -> v.post(apply) }
    grid.post(apply)
}

/** Stock scrolls the gallery header under the status bar; pinned so it stays readable. */
private fun pinGalleryAppbar(host: ViewGroup, label: String) {
    val appbarId = host.resources.waId("appbar", host.context.packageName)
    val appbar =
        (if (appbarId != 0) host.rootView?.findViewById<ViewGroup>(appbarId) else null) ?: return
    if (appbar.getTag(appbarPinTag) != null) return
    appbar.setTag(appbarPinTag, true)
    var flagged = 0
    for (i in 0 until appbar.childCount) {
        val c = appbar.getChildAt(i) ?: continue
        // Reflective: AppBarLayout.LayoutParams is Material, which this module does not link.
        if (runCatching { XposedHelpers.callMethod(c.layoutParams, "setScrollFlags", 0) }.isSuccess) {
            flagged++
        }
    }
    appbar.requestLayout()
    // The count tells R8's verdict apart from a working pin; nested-scroll-off is the real stop.
    logOnce("$label appbar pin: $flagged/${appbar.childCount} flags cleared")
}

private val pageCardWatchTag = tagKey("wathemer-page-card-watch")

/** Pages that load their list async miss the one post; watch layouts until it shows, bounded. */
internal fun watchForPageScroller(content: ViewGroup, label: String) {
    if (content.getTag(pageCardWatchTag) != null) return
    content.setTag(pageCardWatchTag, true)
    val obs = content.viewTreeObserver
    obs.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
        private var tries = 0
        override fun onGlobalLayout() {
            val done = runCatching {
                findPageScroller(content)?.let { injectContentCard(it, label); true } ?: false
            }.getOrDefault(false)
            tries++
            if (done || tries >= 40) {
                // Remove through the observer captured at registration; a dead one throws, so the live one stands in.
                (if (obs.isAlive) obs else content.viewTreeObserver)
                    .removeOnGlobalLayoutListener(this)
                if (!done) logOnce("$label: no scroller found after $tries layouts, no card")
            }
        }
    })
}

/** By name up the chain: WhatsApp's androidx copies live in another classloader, so `is` cannot see them. */
private fun isAppScroller(v: View): Boolean {
    var c: Class<*>? = v.javaClass
    while (c != null) {
        when (c.name) {
            "androidx.recyclerview.widget.RecyclerView",
            "androidx.core.widget.NestedScrollView" -> return true
        }
        c = c.superclass
    }
    return false
}

/** A ViewPager2 holds its pages in a RecyclerView of its own; that track is never a page's list, and insetting it would inset every page. */
private fun isPagerTrack(v: View): Boolean {
    var c: Class<*>? = v.parent?.javaClass
    while (c != null) {
        if (c.name == "androidx.viewpager2.widget.ViewPager2") return true
        c = c.superclass
    }
    return false
}

/** A picker keeps its list beside an empty-state scroller; the card follows the list, which stays hidden until contacts load. */
private fun listBesideEmptyState(content: ViewGroup): View? {
    val empty = content.findViewById<View>(android.R.id.empty) as? ScrollView ?: return null
    val list = content.findViewById<View>(android.R.id.list) ?: return null
    return list.takeIf { it.parent === empty.parent && (it is AbsListView || isAppScroller(it)) }
}

/** The page's main scroller: the first shown scrolling container of real height, or a picker's list. */
internal fun findPageScroller(content: ViewGroup): View? {
    listBesideEmptyState(content)?.let { return it }
    val queue = ArrayDeque<View>()
    queue.add(content)
    var depth = 0
    while (queue.isNotEmpty() && depth < 400) {
        depth++
        val v = queue.removeFirst()
        if (v !== content && v.isShown && v.height > content.height / 2 && (
                v is ScrollView ||
                    v is AbsListView ||
                    isAppScroller(v)
                ) && !isPagerTrack(v)
        ) {
            return v
        }
        (v as? ViewGroup)?.let { g -> for (i in 0 until g.childCount) queue.add(g.getChildAt(i)) }
    }
    return null
}

/** The scroller holding [row], a few parents up and never past content; a page that swaps its list is found from a row it keeps. */
internal fun scrollerAbove(row: View): View? {
    var p = row.parent as? View
    var hops = 0
    while (p != null && hops < 6 && p.id != android.R.id.content) {
        if (p is ScrollView || p is AbsListView || isAppScroller(p)) return p
        p = p.parent as? View
        hops++
    }
    return null
}

/** True when this row shows an icon, so its indent is earning the space it takes. */
private fun rowHasIcon(v: View, depth: Int): Boolean {
    if (v is ImageView && v.visibility == View.VISIBLE) return true
    if (depth >= 2 || v !is ViewGroup) return false
    for (i in 0 until v.childCount) {
        if (rowHasIcon(v.getChildAt(i) ?: continue, depth + 1)) return true
    }
    return false
}

/** Iconless settings rows still indent to the icon column, far right of their own heading. */
private fun alignIconlessRows(v: View, gutter: Int, want: Int, depth: Int) {
    val g = v as? ViewGroup ?: return
    for (i in 0 until g.childCount) {
        val row = g.getChildAt(i) ?: continue
        if (row is ViewGroup && row.paddingLeft >= gutter && !rowHasIcon(row, 0)) {
            row.setPadding(want, row.paddingTop, row.paddingRight, row.paddingBottom)
        } else if (depth < 3) {
            // Rows sit three deep here, and a two level walk found none of them.
            alignIconlessRows(row, gutter, want, depth + 1)
        }
    }
}

/** The list's own bottom padding, read before the floating nav's clearance is added to it. */
private val navPadBaseTag = tagKey("wathemer-nav-pad-base")

/** Per scroller: the unstretch state and the ink top it started from. */
private val unstretchTag = tagKey("wathemer-unstretch")

/** How far below its top short content must sit before the stretch counts as a gap rather than a margin. */
private const val UNSTRETCH_MIN_DP = 32f

private const val UNSTRETCH_TRIED = 1

private const val UNSTRETCH_KEPT = 2

private const val UNSTRETCH_DONE = 3

/** Short content WhatsApp centres in a scroller stretched to the screen; true while the unstretched pass is pending. */
private fun unstretchPage(list: View, r: Rect, inkTop: Int, inkBottom: Int): Boolean {
    val g = list as? ViewGroup ?: return false
    val d = g.resources.displayMetrics.density
    val state = g.getTag(unstretchTag) as? IntArray
    if (state != null) {
        if (state[0] != UNSTRETCH_TRIED) return false
        if (g.isLayoutRequested) return true
        // Kept only when the content rose: a page that starts low by design gets its own layout back.
        if (inkTop <= state[1] - (UNSTRETCH_MIN_DP * d / 2f).toInt()) {
            state[0] = UNSTRETCH_KEPT
            return false
        }
        state[0] = UNSTRETCH_DONE
        setFillViewport(g, true)
        return g.isLayoutRequested
    }
    if (g.childCount != 1 || !(g is ScrollView || isNestedScrollView(g))) return false
    val child = g.getChildAt(0) ?: return false
    val mb = (child.layoutParams as? ViewGroup.MarginLayoutParams)?.bottomMargin ?: 0
    // Stretched: the child ends where the viewport does, which is what fillViewport does to short content.
    if (child.bottom + mb < g.height - g.paddingBottom - 1) return false
    val topGap = inkTop - (r.top + child.top + child.paddingTop)
    val bottomGap = (r.top + child.bottom - child.paddingBottom) - inkBottom
    // A filling column holds the viewport's slack and can park it in one child; short content kept up top needs none.
    if (topGap + 8f * d < bottomGap && bottomGap >= UNSTRETCH_MIN_DP * d) {
        val column = fillingColumn(child)
        // Wrapped but still filling, the column would centre, so the stretch goes first; a setter that fails leaves the page alone.
        if (column != null && setFillViewport(g, false)) {
            val lp = column.layoutParams
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
            column.layoutParams = lp
            // The content is already up top, so the next pass keeps this whatever it measures.
            g.setTag(unstretchTag, intArrayOf(UNSTRETCH_TRIED, Int.MAX_VALUE))
            logOnce("column page stopped filling (slack ${(bottomGap / d).toInt()} dp)")
            return true
        }
    }
    // Pushed down rather than spaced: a wide gap above, at least the one below give or take.
    if (topGap < UNSTRETCH_MIN_DP * d || topGap + 8f * d < bottomGap) return false
    if (g.isLayoutRequested) return false
    // No layout asked means the scroller was not filling at all; nothing to undo.
    if (!setFillViewport(g, false) || !g.isLayoutRequested) {
        g.setTag(unstretchTag, intArrayOf(UNSTRETCH_DONE, 0))
        return false
    }
    g.setTag(unstretchTag, intArrayOf(UNSTRETCH_TRIED, inkTop))
    logOnce("unstretched ${g.javaClass.simpleName} (content sat ${(topGap / d).toInt()} dp low)")
    return true
}

/** By name: WhatsApp's constraint layout lives in its own classloader. */
private fun isConstraintLayout(v: View): Boolean {
    var c: Class<*>? = v.javaClass
    while (c != null) {
        if (c.name == "androidx.constraintlayout.widget.ConstraintLayout") return true
        c = c.superclass
    }
    return false
}

/** The settings column: the lone vertical LinearLayout of a constraint frame, asked to fill it, whose children all wrap and carry no weight. */
private fun fillingColumn(frame: View): LinearLayout? {
    if (frame !is ViewGroup || frame.childCount != 1 || !isConstraintLayout(frame)) return null
    val column = frame.getChildAt(0) as? LinearLayout ?: return null
    if (column.orientation != LinearLayout.VERTICAL) return null
    if (column.layoutParams?.height != ViewGroup.LayoutParams.MATCH_PARENT) return null
    // A vertical gravity, a weight or a child that fills mean the page uses the slack on purpose.
    val vertical = column.gravity and Gravity.VERTICAL_GRAVITY_MASK
    if (vertical != 0 && vertical != Gravity.TOP) return null
    for (i in 0 until column.childCount) {
        val lp = column.getChildAt(i)?.layoutParams as? LinearLayout.LayoutParams ?: continue
        if (lp.weight > 0f || lp.height == ViewGroup.LayoutParams.MATCH_PARENT) return null
    }
    return column
}

/** By name: WhatsApp's androidx copy lives in its own classloader. */
private fun isNestedScrollView(v: View): Boolean {
    var c: Class<*>? = v.javaClass
    while (c != null) {
        if (c.name == "androidx.core.widget.NestedScrollView") return true
        c = c.superclass
    }
    return false
}

/** The framework setter, or the androidx copy's by name; false when the copy has lost it. */
private fun setFillViewport(g: ViewGroup, fill: Boolean): Boolean {
    if (g is ScrollView) {
        g.isFillViewport = fill
        return true
    }
    return runCatching { XposedHelpers.callMethod(g, "setFillViewport", fill) }.isSuccess
}

/** Wraps the list itself, so an empty Starred or Broadcast page, whose list is GONE, gets no slab. */
private fun syncContentCard(list: View, label: String, frameCard: Boolean) {
    val glass = contentCards[list]?.get() ?: return
    val host = glass.parent as? ViewGroup ?: return
    if (host.width <= 0 || host.height <= 0) return
    // Before the empty early-out: the header band belongs to the window, not to the list's content.
    runCatching { ensureFolderHeader(host, label) }
    if (!list.isShown || list.width <= 0 || list.height <= 0) {
        if (glass.visibility != View.GONE) glass.visibility = View.GONE
        return
    }
    // Grouped settings draw their cards from one stamped pane, so the viewport card stays hidden.
    val grouped = SettingsGroups.active(list)
    val shown = if (grouped) View.GONE else View.VISIBLE
    if (glass.visibility != shown) glass.visibility = shown

    // The frame card insets the VIEW, never its insides: headers and rows move together, so the sticky copy cannot drift.
    var frameGap = 0
    if (frameCard) {
        val dd = host.resources.displayMetrics.density
        frameGap = gridItemGap(list, dd)
        glass.setTag(frameGapTag, frameGap)
        val want = (CARD_INSET_DP * dd).toInt() + frameGap
        val mlp = list.layoutParams as? ViewGroup.MarginLayoutParams
        if (mlp != null && (mlp.leftMargin != want || mlp.rightMargin != want)) {
            mlp.leftMargin = want
            mlp.rightMargin = want
            list.layoutParams = mlp
            return    // re-syncs on the layout this causes, with the frame settled
        }
    }

    val r = contentCardRect
    r.set(0, 0, list.width, list.height)
    if (!host.offsetDescendantRect(list, r)) return
    // The mapping subtracts the view's OWN scroll, so a scrolled ScrollView lands the card off screen; child-scrolling lists keep scrollY 0.
    r.offset(list.scrollX, list.scrollY)

    val d = host.resources.displayMetrics.density
    val side = (CARD_INSET_DP * d).toInt()
    val gap = (CARD_GAP_DP * d).toInt()
    val pad = (CARD_CONTENT_PAD_DP * d).toInt()

    // Union what the rows ink, not a box: a row is often a full-height container, and the list fills its viewport.
    inkUnion.setEmpty()
    (list as? ViewGroup)?.let { g ->
        for (i in 0 until g.childCount) collectInk(g.getChildAt(i), 1)
    }
    if (inkUnion.isEmpty) {                        // nothing laid out yet, or nothing to card
        if (glass.visibility != View.GONE) glass.visibility = View.GONE
        return
    }
    host.getLocationOnScreen(hostAt)
    val inkTop = inkUnion.top - hostAt[1]
    val inkBottom = inkUnion.bottom - hostAt[1]

    // A scrollable page takes the viewport box: an ink-tied edge cannot be the clip, and ink chased through padding is a runaway recurrence.
    // Short content hugs its ink at the bottom only; nothing scrolls, so nothing can leak.
    val scrollable = list.canScrollVertically(1) || list.canScrollVertically(-1)
    if (!frameCard && !scrollable && unstretchPage(list, r, inkTop, inkBottom)) return
    // The You tab's settings share the home window with the floating nav, so they end above it as the tab cards do.
    val navInset = if (!frameCard && navContainerIdPin != 0 &&
        host.rootView?.findViewById<View>(navContainerIdPin) != null
    ) bottomInset else 0
    // The frame card wraps AROUND the inset frame; the list card sits INSIDE the full-width box.
    val l = if (frameCard) r.left - frameGap else r.left + side
    val right = if (frameCard) r.right + frameGap else r.right - side
    // Every list card starts under the header: hugging the first ink leaves bare wallpaper above a section header.
    val t = if (frameCard) maxOf(gap, r.top - frameGap) else r.top + gap
    val full = when {
        frameCard -> r.bottom + frameGap
        navInset > 0 && IMMERSIVE_NAV -> r.bottom - side
        else -> r.bottom - gap - navInset
    }
    var bottom = when {
        frameCard && scrollable -> full
        frameCard -> inkBottom + frameGap
        scrollable -> full
        else -> minOf(full, inkBottom + pad)
    }
    // A bottom edge just short of the viewport reads as cut off mid air, so a hug filling three quarters of the box snaps to the full box.
    if (!scrollable && (bottom - t) * 4 >= (full - t) * 3) bottom = full
    // The gallery grid runs taller than the window, and a card ending off screen has no bottom edge.
    if (frameCard) bottom = minOf(bottom, host.height - gap)
    if (right - l < gap || bottom - t < gap) return

    // Rows inset on three sides; never a frame-carded grid, where it doubled the sticky headers.
    // The bottom only ever clears the floating nav, a constant on WhatsApp's own value; tied to the card it would chase it.
    val padBottom = if (navInset > 0) {
        val base = list.getTag(navPadBaseTag) as? Int
            ?: list.paddingBottom.also { list.setTag(navPadBaseTag, it) }
        base + navInset + gap + pad
    } else {
        list.paddingBottom
    }
    val padTop = if (grouped) SettingsGroups.listTop(d) else gap + pad
    if (!frameCard &&
        (list.paddingLeft != side + pad || list.paddingTop != padTop ||
            list.paddingRight != side + pad || list.paddingBottom != padBottom)
    ) {
        // Before the mutation: growing paddingTop leaves the list scrolled by what was added.
        val wasAtTop = !list.canScrollVertically(-1)
        list.setPadding(side + pad, padTop, side + pad, padBottom)
        if (wasAtTop) repinToTop(list)
    }
    if (!frameCard) runCatching {
        val den = list.resources.displayMetrics.density
        alignIconlessRows(list, (64f * den).toInt(), (24f * den).toInt(), 0)
    }

    // Recorded before the margins: the follower needs them the frame the layout params change, not the frame after.
    if (!frameCard) {
        val off = (glass.getTag(cardOffsetTag) as? IntArray)
            ?: IntArray(2).also { glass.setTag(cardOffsetTag, it) }
        off[0] = l - r.left
        off[1] = t - r.top
    }
    // Margins measure from the host's padding box, which carries the status bar inset, so a margin of t alone lands a status bar too low.
    val ml = l - host.paddingLeft
    val mt = t - host.paddingTop
    val lp = glass.layoutParams as? FrameLayout.LayoutParams ?: return
    if (lp.width != right - l || lp.height != bottom - t ||
        lp.leftMargin != ml || lp.topMargin != mt
    ) {
        lp.width = right - l
        lp.height = bottom - t
        lp.leftMargin = ml
        lp.topMargin = mt
        glass.layoutParams = lp
        XposedBridge.log("[$TAG] $label card $l,$t-$right,$bottom (margin $ml,$mt)")
    }

    // The frame card CONTAINS the frame, so the view's own bounds cannot out-draw it; no clip.
    if (frameCard) return

    // The clip IS the card rect in the list's coordinates, all four edges; derived any other way it drifts off the card.
    val cl = l - r.left
    val ct = t - r.top
    val cr = right - r.left
    val cb = bottom - r.top
    // Grouped settings cut straight: their cards are separate, so only the viewport edge is a clip.
    val clipRadius = if (grouped) 0f else CARD_RADIUS_DP * d
    val provider = list.outlineProvider as? CardOutline
    if (provider == null) {
        list.outlineProvider = CardOutline(cl, ct, cr, cb, clipRadius)
        list.clipToOutline = true
        list.invalidateOutline()
    } else if (provider.set(cl, ct, cr, cb, clipRadius)) {
        list.invalidateOutline()
    }
    if (grouped) SettingsGroups.viewport(list, host, cl, ct, cr, cb)
}

// Its own pad: these blocks are dense ink to every edge, and the shared card pad read cramped on sight.
private const val BLOCK_CONTENT_PAD_DP = 10f

private val blockCards = WeakHashMap<View, WeakReference<GlassView>>()

private val blockCardTag = tagKey("wathemer-block-card")

/** A sibling block above a carded list, like the broadcast quota stats; same material, own pane. */
internal fun injectBlockCard(block: View, label: String) {
    // A scroller that already has its page card needs no second one over the same box.
    if (block.getTag(blockCardTag) != null || block.getTag(contentCardTag) != null) return
    val host = block.rootView?.findViewById<ViewGroup>(android.R.id.content) ?: return
    if (!canStack(host)) {
        logOnce("$label: content is ${host.javaClass.simpleName}, which does not stack, no panel")
        return
    }
    buriedUnder(block, host)?.let {
        logOnce("$label paints its own background (${it.javaClass.simpleName}), no panel")
        return
    }
    block.setTag(blockCardTag, true)
    val glass = newCardGlass(host)
    host.addView(glass, 0, FrameLayout.LayoutParams(0, 0))
    blockCards[block] = WeakReference(glass)
    val ref = WeakReference(block)
    host.viewTreeObserver.addOnGlobalLayoutListener {
        runCatching { ref.get()?.let { syncBlockCard(it, label) } }
    }
    XposedBridge.log("[$TAG] $label panel inserted into ${host.javaClass.simpleName}")
}

/** Hugs the block's ink by its own pad; the sides never sit inside the list card's inset. */
private fun syncBlockCard(block: View, label: String) {
    val glass = blockCards[block]?.get() ?: return
    val host = glass.parent as? ViewGroup ?: return
    if (host.width <= 0 || host.height <= 0) return
    if (!block.isShown || block.width <= 0 || block.height <= 0) {
        if (glass.visibility != View.GONE) glass.visibility = View.GONE
        return
    }
    if (glass.visibility != View.VISIBLE) glass.visibility = View.VISIBLE
    // Hidden here, not at inject where its height still reads 0: a rule is a seam over glass, and INVISIBLE keeps the row's height.
    block.findViewById<View>(block.resources.waId("divider", block.context.packageName))?.let {
        if (it.height in 1..8 && it.visibility == View.VISIBLE) it.visibility = View.INVISIBLE
    }

    inkUnion.setEmpty()
    collectInk(block, 1)
    if (inkUnion.isEmpty) return
    host.getLocationOnScreen(hostAt)

    val d = host.resources.displayMetrics.density
    val side = (CARD_INSET_DP * d).toInt()
    val gap = (CARD_GAP_DP * d).toInt()
    val pad = (BLOCK_CONTENT_PAD_DP * d).toInt()

    // The pad wins over edge alignment: sides start at the card inset and move outward when the block's ink sits closer than the pad.
    val l = minOf(side, inkUnion.left - hostAt[0] - pad)
    val right = maxOf(host.width - side, inkUnion.right - hostAt[0] + pad)
    val t = maxOf(gap, inkUnion.top - hostAt[1] - pad)
    val bottom = inkUnion.bottom - hostAt[1] + pad
    if (right - l < gap || bottom - t < gap) return

    val ml = l - host.paddingLeft
    val mt = t - host.paddingTop
    val lp = glass.layoutParams as? FrameLayout.LayoutParams ?: return
    if (lp.width != right - l || lp.height != bottom - t ||
        lp.leftMargin != ml || lp.topMargin != mt
    ) {
        lp.width = right - l
        lp.height = bottom - t
        lp.leftMargin = ml
        lp.topMargin = mt
        glass.layoutParams = lp
        XposedBridge.log("[$TAG] $label panel $l,$t-$right,$bottom")
    }
}

// ── Group permissions' choice screens ──────────────────────────────────────────────
// Fragments added to id/content after the page; the wallpaper clears their fill, so the page would show through.
private val permissionsScreenTag = tagKey("wathemer-permissions-screen")

/** A choice screen's arrival: the page under it is hidden while it is up, and a carded page's card is raised for the screen's own list. */
internal fun dressPermissionsScreen(sections: View) {
    var root: View = sections
    var hops = 0
    while ((root.parent as? View)?.id != android.R.id.content) {
        root = root.parent as? View ?: return
        if (++hops > 8) return
    }
    val host = root.parent as? ViewGroup ?: return
    if (root.getTag(permissionsScreenTag) != null) return
    root.setTag(permissionsScreenTag, true)
    var up: View? = sections.parent as? View
    var steps = 0
    while (up != null && up !is ScrollView && steps < 4) {
        up = up.parent as? View
        steps++
    }
    val list = up as? ScrollView
    val hidden = ArrayList<View>()
    val raise = Runnable {
        runCatching {
            val at = host.indexOfChild(root)
            if (at < 0 || !root.isAttachedToWindow) return@runCatching
            var carded = false
            for (i in 0 until at) if (host.getChildAt(i) is GlassView) carded = true
            // The band and capsule come from the first toolbar in the window, which has to be a shown one.
            if (carded) runCatching { ensureFolderHeader(host, "permissions screen") }
            for (i in 0 until at) {
                val c = host.getChildAt(i) ?: continue
                if (c is GlassView || c.visibility != View.VISIBLE) continue
                c.visibility = View.INVISIBLE
                hidden.add(c)
            }
            if (carded && list != null) injectContentCard(list, "permissions screen")
            host.requestLayout()
            XposedBridge.log("[$TAG] permissions screen over ${hidden.size} page view(s), card=${carded && list != null}")
        }.onFailure { XposedBridge.log("[$TAG] permissions screen threw: $it") }
    }
    root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) {
            v.post(raise)
        }

        override fun onViewDetachedFromWindow(v: View) {
            runCatching {
                for (c in hidden) if (c.visibility == View.INVISIBLE) c.visibility = View.VISIBLE
                hidden.clear()
                // INVISIBLE to VISIBLE asks for no layout, and the page's card waits for one.
                host.requestLayout()
                // Never in this callback: it runs inside the root's removal, which holds an index into the child list.
                host.post {
                    runCatching {
                        list?.let { l ->
                            l.setTag(contentCardTag, null)
                            contentCards.remove(l)?.get()?.let { card -> if (card.parent === host) host.removeView(card) }
                        }
                    }
                }
            }
        }
    })
    sections.post(raise)
}

private val repinTag = tagKey("wathemer-repin")

/** How many frames repinToTop watches for a mis-anchor before giving up. */
private const val REPIN_FRAMES = 40

/** Repin after our own mutations, only if the list was at top just before; onPreDraw so the wrong position is never drawn, post() shows it. */
private fun repinToTop(list: View) {
    if (list.getTag(repinTag) != null) return          // already watching this list
    // Removed through the observer captured here: a detached view's getViewTreeObserver returns a floating one.
    val observer = list.viewTreeObserver
    val listener = object : ViewTreeObserver.OnPreDrawListener {
        private var frames = 0
        private var pinned = false

        override fun onPreDraw(): Boolean {
            frames++
            var skipDraw = false
            // Re-checked every frame: if nothing mis-anchored, scrolling would be the bug.
            if (list.canScrollVertically(-1)) {
                runCatching { list.scrollBy(0, -1_000_000) }   // RecyclerView clamps at its start
                    .onSuccess { pinned = true; skipDraw = true }
            }
            if (pinned || frames >= REPIN_FRAMES || !list.isAttachedToWindow) {
                // `isAlive` because a dead observer throws on removal rather than ignoring it.
                if (observer.isAlive) observer.removeOnPreDrawListener(this)
                else list.viewTreeObserver.removeOnPreDrawListener(this)
                list.setTag(repinTag, null)
            }
            // Cancelling the draw costs one frame and buys never showing the wrong position.
            return !skipDraw
        }
    }
    list.setTag(repinTag, listener)
    observer.addOnPreDrawListener(listener)
}

/** Pull the list up and hand the distance back as padding, so rows scroll under the chrome; the work is in [syncListExtension]. */
internal fun extendList(list: View) {
    if (list.getTag(doneTag) != null) return
    val parent = list.parent as? ViewGroup ?: return
    // android.R.id.list is generic; this guard fails closed, and classIs reports a suspected rename after enough rejections.
    if (!WaIds.classIs(parent, "ConversationsContainer")) return
    // Archived inflates this container too; only the window that has header is home.
    if (headerIdPin != 0 && list.rootView?.findViewById<View>(headerIdPin) == null) return
    // The coordinator attaches before its list, so its page exists; a list with none above it is a layout this file does not know.
    val page = chatsPageOf(list) ?: run {
        logOnce("chat list with no coordinator page above it; card skipped")
        return
    }
    list.setTag(doneTag, true)
    page.list = WeakReference(list)
    (list as? ViewGroup)?.clipToPadding = false
    // WaEnhancer's chat filter can drop the search bar the title rides in on; the list's first layout says so.
    if (WaeCompat.enabled) watchForBarlessPage(list, page)
    syncListCard(page)              // the nav may already have floated
    list.requestLayout()
}

/** Every chats page's list; the driver calls this per global layout, before the cards read the lists' tops. */
internal fun syncListExtension() {
    com.wathemer.app.hooks.screens.ChatsHeaderScreen.sync()
    for (page in chatsPages.values.toMutableList()) syncListExtension(page)
}

/** Re-derives from the invariant top + paddingTop on every layout; never snapshot the measurement. */
internal fun syncListExtension(page: ChatsPage) {
    val v = page.list?.get() ?: return
    if (!v.isLaidOut) return
    val lp = v.layoutParams as? ViewGroup.MarginLayoutParams ?: return
    // The content pad is excluded here and added back below, so the recurrence is the same one that already converges.
    val pad = (CARD_CONTENT_PAD_DP * v.resources.displayMetrics.density).toInt()
    val natural = v.top + v.paddingTop - pad
    if (natural <= 0) return
    if (lp.topMargin == -natural && v.paddingTop == natural + pad) return
    // Before the mutation, or the answer is already spoilt by it.
    val wasAtTop = !v.canScrollVertically(-1)
    lp.topMargin = -natural
    v.layoutParams = lp
    v.setPadding(v.paddingLeft, natural + pad, v.paddingRight, v.paddingBottom)
    XposedBridge.log("[$TAG] list extended: topMargin=-$natural paddingTop=${natural + pad}")
    if (wasAtTop) repinToTop(v)
}

/** One per sequencing tab: the pager keeps neighbour pages realised, so shared refs would track the wrong list. */
internal class PageCard(val titleFallback: String, val navIndex: Int) {
    var host: WeakReference<ViewGroup>? = null
    var list: WeakReference<View>? = null
    var panel: WeakReference<GlassView>? = null
    var title: WeakReference<TextView>? = null
    /** Tiles in the list's own background stand in for the one card, so its bottom edge is the full box. */
    var sections = false
    /** WhatsApp's chrome clearance, captured once; -1 as the sentinel so a real paddingTop of 0 never reads as unknown. */
    var clearance = -1
}

internal val communityCard = PageCard("Communities", 2)

internal val callsCard = PageCard("Calls", 3)

internal val communityCardTag = tagKey("wathemer-community-card")

internal val callsCardTag = tagKey("wathemer-calls-card")

private val decorHookedClasses = Collections.synchronizedSet(HashSet<String>())

/** Silence the decorations' paint but never remove them, the same objects supply the item offsets; the hook skips only this list since decoration classes are shared. */
internal fun killDecorations(list: View, listId: Int) {
    val count = runCatching {
        XposedHelpers.callMethod(list, "getItemDecorationCount") as Int
    }.getOrElse {
        XposedBridge.log("[$TAG] decoration count unreadable: $it")
        return
    }
    if (count <= 0) return

    val decorations = findDecorationList(list, count)
    if (decorations == null) {
        XposedBridge.log("[$TAG] $count decorations present but the backing list was not found")
        return
    }
    logOnce("$count decorations: ${decorations.joinToString { it?.javaClass?.name ?: "null" }}")
    for (d in decorations) {
        val cls = d?.javaClass ?: continue
        if (!decorHookedClasses.add(cls.name)) continue
        var hooked = 0
        // Walk the whole hierarchy: the paint methods live on superclasses, not the leaf class.
        var c: Class<*>? = cls
        while (c != null && c != Any::class.java) {
            for (m in c.declaredMethods) {
                val p = m.parameterTypes
                // Match by shape, not by name, so an obfuscated override is still caught.
                if (p.isEmpty() || p[0] != Canvas::class.java) continue
                XposedBridge.log("[$TAG]   paint candidate ${c.name}.${m.name}(${p.joinToString { it.simpleName }})")
                runCatching {
                    XposedBridge.hookMethod(
                        m,
                        object : XC_MethodHook() {
                            override fun beforeHookedMethod(param: MethodHookParam) {
                                // Check every argument: the obfuscated signatures put the RecyclerView at different positions.
                                val hit = param.args.any { it is View && it.id == listId }
                                if (!hit) return
                                param.result = null   // skip the paint, keep the offsets
                            }
                        },
                    )
                    hooked++
                }
            }
            c = c.superclass
        }
        XposedBridge.log("[$TAG] decoration ${cls.name} (super ${cls.superclass?.name}): $hooked paint methods silenced")
    }
}

/** The decorations list found by size and non-View elements; R8 may have renamed mItemDecorations. */
private fun findDecorationList(list: View, count: Int): List<*>? {
    var c: Class<*>? = list.javaClass
    while (c != null) {
        for (f in c.declaredFields) {
            if (!List::class.java.isAssignableFrom(f.type)) continue
            val value = runCatching {
                f.isAccessible = true
                f.get(list) as? List<*>
            }.getOrNull() ?: continue
            if (value.size != count) continue
            if (value.any { it is View }) continue
            return value
        }
        c = c.superclass
    }
    return null
}

/** A child follows [list] in its host, so an insert made from the list's own attach would shift the attach loop still running. */
private fun childrenFollow(host: ViewGroup, list: View): Boolean = host.indexOfChild(list) < host.childCount - 1

/** Pre-draw, not layout: syncPageCard settles over several passes, and moving the title never fires the list's layout listener. */
internal fun armPageCard(card: PageCard, v: View, tag: Int) {
    val host = v.parent as? ViewGroup ?: return
    (v as? ViewGroup)?.clipToPadding = false
    card.list = WeakReference(v)
    card.host = WeakReference(host)
    if (card.panel?.get()?.parent === host) {
        syncPageCard(card)
    } else if (childrenFollow(host, v)) {
        // Posted, so the children still to attach are not shifted; no older page's card is synced meanwhile.
        card.panel = null
        card.title = null
        host.post { seatPageCard(card, host) }
    } else {
        seatPageCard(card, host)
    }
    if (v.getTag(tag) == null) {
        v.setTag(tag, true)
        v.viewTreeObserver.addOnPreDrawListener {
            runCatching { syncPageCard(card) }
            true
        }
    }
}

/** Card and title in, then the first sync; skipped when a newer host of the page has taken over. */
private fun seatPageCard(card: PageCard, host: ViewGroup) {
    if (card.host?.get() !== host) return
    runCatching { injectPageCard(card, host) }
        .onFailure { XposedBridge.log("[$TAG] injectPageCard(${card.titleFallback}) threw: $it") }
    runCatching { syncPageCard(card) }
}

private fun injectPageCard(card: PageCard, host: ViewGroup) {
    if (card.panel?.get()?.parent === host) return
    if (!host.isAttachedToWindow) return
    val glass = newCardGlass(host).asTabCard()
    // Index 0 draws behind the list; syncPageCard sets the margins once the heights are known.
    host.addView(glass, 0, ViewGroup.MarginLayoutParams(0, 0))
    card.panel = WeakReference(glass)

    // The title's margins cancel its height in this sequencing host, and it must go before the match_parent list or it measures to nothing forever.
    val ctx = host.context
    val tv = TextView(ctx).apply {
        text = navLabelForPage(host) ?: navLabel(card.navIndex) ?: card.titleFallback
        setTextSize(TypedValue.COMPLEX_UNIT_SP, TITLE_SP)
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(primaryTextColor(ctx))
        includeFontPadding = false
        maxLines = 1
        setPadding(
            host.dp(16f).toInt(), host.dp(2f).toInt(),
            host.dp(16f).toInt(), host.dp(10f).toInt(),
        )
    }
    host.addView(
        tv, 1,
        ViewGroup.MarginLayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ),
    )
    card.title = WeakReference(tv)
    registerBigTitle(tv)
    CallsScreen.seat(card, glass)
    XposedBridge.log("[$TAG] ${card.titleFallback} card + title '${tv.text}' inserted")
}

/** The host sequences, so the card's margins sum to zero height; clearance comes from the list's own paddingTop. */
private fun syncPageCard(card: PageCard) {
    val host = card.host?.get() ?: return
    val glass = card.panel?.get() ?: return
    val list = card.list?.get() ?: return
    if (host.width <= 0 || host.height <= 0) return
    if (list.width <= 0 || list.height <= 0) return
    val inset = bottomInset
    if (inset <= 0) return                         // nav not floated yet

    val d = host.resources.displayMetrics.density
    val side = (CARD_INSET_DP * d).toInt()
    val gap = (CARD_GAP_DP * d).toInt()
    // WhatsApp's chrome clearance, captured from the list's paddingTop on the first pass, before we overwrite it.
    if (card.clearance < 0) {
        card.clearance = list.paddingTop
        XposedBridge.log("[$TAG] ${card.titleFallback} clearance = ${card.clearance}")
    }
    // Same arithmetic as syncUpdatesCard, so the two tabs' cards line up.
    val title = card.title?.get()
    val tlp = title?.layoutParams as? ViewGroup.MarginLayoutParams
    if (title != null && tlp != null) {
        if (com.wathemer.app.hooks.screens.ChatsHeaderScreen.placeTabTitle(title, tlp, card.clearance, card.clearance + (4f * d).toInt())) {
            title.layoutParams = tlp
            return          // re-enter once it has been laid out at its new place
        }
        if (title.height <= 0) return
        // Cancel its own height so the host's sequencing is untouched.
        val want = -(tlp.topMargin + title.height)
        if (tlp.bottomMargin != want) {
            tlp.bottomMargin = want
            title.layoutParams = tlp
            return
        }
    }

    val top = (tlp?.topMargin ?: card.clearance) + (title?.height ?: 0) + gap
    val bottom = host.height - inset - gap
    val right = host.width - side
    if (bottom - top < gap || right - side < gap) return
    val pad = (CARD_CONTENT_PAD_DP * d).toInt()
    val cardBottom = if (card.sections) {
        cardBottomFor(host, inset, bottom, side)
    } else {
        fitCardBottom(
            fitBottomIn(list, pad), list.top, top, bottom, cardBottomFor(host, inset, bottom, side), gap, CARD_RADIUS_DP * d,
        )
    }

    val wasAtTop = !list.canScrollVertically(-1)
    // The shelf is built from the list's padding, so with it the rows keep the card's inset.
    val rowSide = if (LIST_CARDS || (card === callsCard && ScreenOpts.on(ScreenOptions.CALLS_ACTIONS))) side + pad else 0
    if (list.paddingLeft != rowSide || list.paddingTop != top + pad ||
        list.paddingRight != rowSide || list.paddingBottom != host.height - bottom + pad
    ) {
        list.setPadding(rowSide, top + pad, rowSide, host.height - bottom + pad)
        if (wasAtTop) repinToTop(list)
    }

    val lp = glass.layoutParams as? ViewGroup.MarginLayoutParams ?: return
    val h = cardBottom - top
    if (lp.width != right - side || lp.height != h ||
        lp.leftMargin != side || lp.rightMargin != side || lp.topMargin != top || lp.bottomMargin != -(top + h)
    ) {
        lp.width = right - side
        lp.height = h
        lp.leftMargin = side
        // Right to left, a LinearLayout seats the card by this margin.
        lp.rightMargin = side
        lp.topMargin = top
        lp.bottomMargin = -(top + h)               // net zero height in the LinearLayout
        glass.layoutParams = lp
        XposedBridge.log("[$TAG] ${card.titleFallback} card $side,$top-$right,$cardBottom")
    }

    // The pad comes back off so the clip lands on the border while the content sits inside it.
    val cl = list.paddingLeft - pad
    val ct = list.paddingTop - pad
    val cr = list.width - list.paddingRight + pad
    val cb = if (LIST_CARDS) list.height - list.paddingBottom + pad + (cardBottom - bottom) else bareClipBottom(list, ct)
    val radius = listClipRadius(d)
    val provider = list.outlineProvider as? CardOutline
    if (provider == null) {
        list.outlineProvider = CardOutline(cl, ct, cr, cb, radius)
        list.clipToOutline = true
        list.invalidateOutline()
    } else if (provider.set(cl, ct, cr, cb, radius)) {
        // Must stay gated on a real move: unconditional, these per-frame syncs keep an off-screen page invalidating every frame.
        list.invalidateOutline()
    }
}

internal var channelHostRef: WeakReference<ViewGroup>? = null

internal var channelListRef: WeakReference<View>? = null

private var channelPanelRef: WeakReference<GlassView>? = null

internal val channelCardTag = tagKey("wathemer-channel-card")

internal val channelListTag = tagKey("wathemer-channel-list")

internal fun injectChannelCard(host: ViewGroup) {
    if (channelPanelRef?.get()?.parent === host) return
    if (!host.isAttachedToWindow) return
    val glass = newCardGlass(host)
    // MarginLayoutParams, not FrameLayout's: the CoordinatorLayout host converts via generateLayoutParams.
    host.addView(glass, 0, ViewGroup.MarginLayoutParams(0, 0))
    channelPanelRef = WeakReference(glass)
    XposedBridge.log("[$TAG] channel card inserted into ${host.javaClass.simpleName}")
}

/** Seats the channel card of [list]; posted when a child follows the list, so the insert cannot shift the attach loop it runs inside. */
internal fun seatChannelCard(host: ViewGroup, list: View) {
    if (channelPanelRef?.get()?.parent !== host && childrenFollow(host, list)) {
        // No older screen's card is synced against this one while its own is on the way.
        channelPanelRef = null
        host.post { placeChannelCard(host) }
    } else {
        placeChannelCard(host)
    }
}

/** Card in, then the first sync; skipped when a newer host has taken over. */
private fun placeChannelCard(host: ViewGroup) {
    if (channelHostRef?.get() !== host) return
    runCatching { injectChannelCard(host) }
        .onFailure { XposedBridge.log("[$TAG] injectChannelCard threw: $it") }
    runCatching { syncChannelCard() }
}

/** Pre-draw driven: the appbar collapse runs no layout pass, so every write below must be cheap and no-op when nothing has moved. */
internal fun syncChannelCard() {
    val host = channelHostRef?.get() ?: return
    val glass = channelPanelRef?.get() ?: return
    val list = channelListRef?.get() ?: return
    if (host.width <= 0 || host.height <= 0) return
    if (list.width <= 0 || list.height <= 0) return

    val d = host.resources.displayMetrics.density
    val side = (CARD_INSET_DP * d).toInt()
    val gap = (CARD_GAP_DP * d).toInt()

    // Top follows the list, not the host: on Explore the appbar is the list's sibling, and list.top cannot be moved by scrolling.
    val top = list.top + gap
    val rest = host.height - gap
    val right = host.width - side
    if (rest - top < gap || right - side < gap) return

    // Every padding edge must stay invariant under the collapse, or setPadding fires a requestLayout per frame from pre-draw.
    val pad = (CARD_CONTENT_PAD_DP * d).toInt()
    // A short list ends its card under its last row, and the collapse moves list and card together.
    val bottom = fitCardBottom(fitBottomIn(list, pad), list.top, top, rest, rest, gap, CARD_RADIUS_DP * d)
    val padL = (side - list.left).coerceAtLeast(0) + pad
    val padR = (list.left + list.width - right).coerceAtLeast(0) + pad
    if (list.paddingLeft != padL || list.paddingTop != gap + pad ||
        list.paddingRight != padR || list.paddingBottom != gap + pad
    ) {
        list.setPadding(padL, gap + pad, padR, gap + pad)
    }

    val lp = glass.layoutParams as? ViewGroup.MarginLayoutParams ?: return
    if (lp.width != right - side || lp.height != bottom - top ||
        lp.leftMargin != side || lp.topMargin != top
    ) {
        lp.width = right - side
        lp.height = bottom - top
        lp.leftMargin = side
        lp.topMargin = top
        glass.layoutParams = lp
        // No log here: height tracks the collapse per frame, so any line in this branch prints per frame.
    }

    // Clip to the padding box intersected with the card's rect: the list can outgrow the card and leak under its bottom edge.
    // The pad comes back off first so the clip lands on the border while the content sits inside it.
    val cl = maxOf(list.paddingLeft - pad, side - list.left)
    val ct = list.paddingTop - pad
    val cr = minOf(list.width - list.paddingRight + pad, right - list.left)
    val cb = minOf(list.height - list.paddingBottom + pad, bottom - list.top)
    val provider = list.outlineProvider as? CardOutline
    if (provider == null) {
        list.outlineProvider = CardOutline(cl, ct, cr, cb, CARD_RADIUS_DP * d)
        list.clipToOutline = true
        list.invalidateOutline()
    } else if (provider.set(cl, ct, cr, cb, CARD_RADIUS_DP * d)) {
        // Must stay gated on a real move: unconditional, these per-frame syncs keep an off-screen page invalidating every frame.
        list.invalidateOutline()
    }
}

// ── Folder header: the chat screen's band and capsule, one pair per window ─────────
// One band only: two abutting panes always show their join, each blur kernel being clipped to its own capture.
internal val folderBands = WeakHashMap<View, WeakReference<GlassView>>()

private val folderCapsules = WeakHashMap<View, WeakReference<GlassView>>()

/** Whether this window's whole toolbar already carries [ensureFolderHeader]'s capsule. */
internal fun folderCapsuleOwns(v: View): Boolean {
    if (actionBarRootId == 0) return false
    val abr = v.rootView?.findViewById<View>(actionBarRootId) ?: return false
    return folderCapsules[abr]?.get()?.parent != null
}

private val folderHeaderAt = IntArray(2)

private val folderHeaderAbrAt = IntArray(2)

/** Whether [v] is in the home screen's window, whose header the home hooks dress themselves. */
internal fun inHomeWindow(v: View): Boolean {
    val home = contentRef?.get() ?: return false
    return home.isAttachedToWindow && home.rootView === v.rootView
}

/** Solid over the status bar and toolbar, as on the chat screen, with a capsule under the toolbar's content. */
internal fun ensureFolderHeader(anchor: View, label: String) {
    // The You tab hosts Settings inside the home screen, where a band would sit over every tab until a restart.
    if (inHomeWindow(anchor)) return
    // A page with a large title carries its glass on the bar's buttons, so no band or capsule is drawn.
    if (PageTitles.ownsHeader(anchor)) return
    val root = anchor.rootView ?: return
    val content = root.findViewById<ViewGroup>(android.R.id.content) ?: return
    val under = wallpaperUnderlay(content)
    if (under.isEmpty()) return
    // Settings hides its toolbar behind a persistent search bar, so the shown bar decides the band's reach.
    val toolbar = (if (homeToolbarId != 0) root.findViewById<View>(homeToolbarId) else null)
        ?.takeIf { it.isShown && it.height > 0 }
    val searchBarId = content.resources.waId("wds_search_bar", content.context.packageName)
    val headerBar = toolbar
        ?: (if (searchBarId != 0) root.findViewById<View>(searchBarId) else null)
            ?.takeIf { it.isShown && it.height > 0 }
        ?: return
    val abrId = content.resources.waId("action_bar_root", content.context.packageName)
    val abr = (if (abrId != 0) root.findViewById<View>(abrId) else null) as? FrameLayout ?: return

    headerBar.getLocationOnScreen(folderHeaderAt)
    abr.getLocationOnScreen(folderHeaderAbrAt)
    val solid = folderHeaderAt[1] - folderHeaderAbrAt[1] + headerBar.height
    if (solid <= 0) return
    // No capsule without a shown toolbar; the settings search pill is its own surface.
    val bar = toolbar?.let {
        val l = folderHeaderAt[0] - folderHeaderAbrAt[0]
        val t = folderHeaderAt[1] - folderHeaderAbrAt[1]
        folderBarBox.apply { set(l, t, l + it.width, t + it.height) }
    }
    placeFolderHeader(abr, under, solid, bar, label)
}

private val folderBarBox = Rect()

/** The band over the top [solid] pixels of [abr], and the capsule inside [bar], a box in [abr]'s pixels; a null [bar] has no capsule. */
internal fun placeFolderHeader(abr: FrameLayout, under: List<View>, solid: Int, bar: Rect?, label: String) {
    var band = folderBands[abr]?.get()
    if (band == null || band.parent !== abr) {
        band = GlassView(abr.context).apply {
            underlay = under
            params.apply {
                downsample = DOWNSAMPLE
                blurRadius = abr.dp(BLUR_DP)
                refractionEnabled = true
                // With the SDF expanded there is no bevel to size; a nominal hairline keeps depth and displacement at zero.
                bevelFraction = 0f
                bevelThickness = 1f
                depthRatio = DEPTH_RATIO
                maxDisplacePx = abr.dp(DISPLACE_DP)
                fresnelStrength = 0.5f
                cornerRadius = 0f
                // Full-bleed panel; a rim here would outline the screen.
                rimEnabled = false
                edgeExpandLeft = 8f
                edgeExpandTop = 8f
                edgeExpandRight = 8f
                edgeExpandBottom = 8f
            }
        }
        var insertAt = 0
        for (i in 0 until abr.childCount) {
            val c = abr.getChildAt(i)
            if (c === under.firstOrNull() || (under.size > 1 && c === under[1])) insertAt = i + 1
        }
        // A wallpaper lent from another window is no child here, and index 0 is its place.
        if (insertAt == 0 && under[0].rootView === abr.rootView) {
            XposedBridge.log("[$TAG] WARN: $label wallpaper views are not children of action_bar_root")
        }
        abr.addView(
            band, insertAt,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, solid).apply {
                gravity = Gravity.TOP
            },
        )
        folderBands[abr] = WeakReference(band)
        XposedBridge.log("[$TAG] $label band inserted (solid=${solid}px)")
    }
    band.params.tintColor = glassTint(convBandAlpha())
    (band.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
        if (lp.height != solid) { lp.height = solid; band.layoutParams = lp }
    }

    if (bar == null) return
    var cap = folderCapsules[abr]?.get()
    if (cap == null || cap.parent !== abr) {
        cap = GlassView(abr.context).apply {
            underlay = under
            params.apply {
                downsample = DOWNSAMPLE
                blurRadius = abr.dp(BLUR_DP)
                refractionEnabled = true
                bevelFraction = BEVEL_FRACTION
                depthRatio = DEPTH_RATIO
                maxDisplacePx = abr.dp(DISPLACE_DP)
                fresnelStrength = 0.5f
            }
        }
        // Directly above the band, still under every app view.
        abr.addView(cap, abr.indexOfChild(band) + 1, FrameLayout.LayoutParams(0, 0))
        folderCapsules[abr] = WeakReference(cap)
        XposedBridge.log("[$TAG] $label capsule inserted")
    }
    // The remainder of the tint budget; band plus capsule sum to TINT_ALPHA exactly, including 0.
    cap.params.tintColor = glassTint((TINT_ALPHA - convBandAlpha()).coerceAtLeast(0))
    cap.params.ios = iosGlassFor(abr)
    val inset = (CONV_PILL_INSET_DP * abr.resources.displayMetrics.density).toInt()
    val trim = abr.dp(BAR_PANE_TRIM_DP).toInt()
    val l = bar.left + inset
    val t = bar.top + trim
    val w = bar.width() - 2 * inset
    val h = bar.height() - 2 * trim
    if (w < inset || h < trim) return
    if (cap.params.cornerRadius != h / 2f) cap.params.cornerRadius = h / 2f
    (cap.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
        if (lp.width != w || lp.height != h || lp.leftMargin != l || lp.topMargin != t) {
            lp.width = w
            lp.height = h
            lp.leftMargin = l
            lp.topMargin = t
            // Left, not start: the box is in screen pixels, so right to left must not mirror it.
            lp.gravity = Gravity.TOP or Gravity.LEFT
            cap.layoutParams = lp
            XposedBridge.log("[$TAG] $label capsule $l,$t ${w}x$h")
        }
    }
}

/** Shows or hides the band and capsule in [abr]; the View pages never hide theirs. */
internal fun showFolderHeader(abr: View, shown: Boolean) {
    val want = if (shown) View.VISIBLE else View.GONE
    folderBands[abr]?.get()?.let { if (it.visibility != want) it.visibility = want }
    folderCapsules[abr]?.get()?.let { if (it.visibility != want) it.visibility = want }
}
