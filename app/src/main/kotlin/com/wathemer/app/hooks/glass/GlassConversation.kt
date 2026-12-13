// The conversation screen's chrome: the header capsule and band, the compose pill, and the list
// padding that lets rows scroll behind both. Geometry is re-derived per layout, never snapshotted at attach.
package com.wathemer.app.hooks.glass

import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.widget.AbsListView
import android.widget.FrameLayout
import com.wathemer.app.glass.GlassParams
import com.wathemer.app.glass.GlassView
import com.wathemer.app.glass.IosRecipe
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.screens.ChatScreen
import com.wathemer.app.hooks.screens.ChatScreenHeader
import com.wathemer.app.hooks.screens.ChatScreenInput
import com.wathemer.app.hooks.waId
import de.robv.android.xposed.XposedBridge
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import kotlin.math.roundToInt

internal var convHolderRef: WeakReference<ViewGroup>? = null

internal var convCoordRef: WeakReference<ViewGroup>? = null

internal var convFooterRef: WeakReference<ViewGroup>? = null

/** True while the floating menu's action card covers the compose row; the pill collapses under it. */
@Volatile internal var convSelectionCardShown = false

/** The strip above the messages, pinned message included; the floated toolbar sits over its whole height. */
internal var convBannerRef: WeakReference<ViewGroup>? = null

internal val convToolbarTag = tagKey("wathemer-conv-toolbar")

internal val convFooterTag = tagKey("wathemer-conv-footer")

private val convFloatTag = tagKey("wathemer-conv-float")

private val convFooterWatchTag = tagKey("wathemer-conv-footer-watch")

private val convBannerTag = tagKey("wathemer-conv-banner")

private val convDateTag = tagKey("wathemer-conv-date")

/** Where the header capsule ends inside the holder; the strip hangs off this, not off the holder's full height. */
private var convCapsuleBottom = -1

// Weak values: a pane reaches its owner through the view tree, and a strong value would pin every dead chat's tree.
private val convPanes = WeakHashMap<View, WeakReference<GlassView>>()

private val convRect = Rect()

private val convPillRect = Rect()

/** Trimmed off the Back button's band before the capsule is grown past it. */
private const val CONV_PILL_TRIM_DP = 4f

/** Deliberately more than fits: both clamps engage and the capsule fills the header band, no slivers peek around it. */
private const val CONV_CAPSULE_GROW_DP = 8f

/** Resting clearance from the chrome; clipToPadding = false still lets rows scroll into the band. */
private const val CONV_CHROME_GAP_DP = 6f

/** Header capsule to pinned strip: a divider, not a margin. The two read as one stack of pills. */
private const val CONV_BANNER_GAP_DP = 3f

/** Negative bottom margin grows the coordinator to y=0; translationZ is not optional, messages would paint over the toolbar. */
internal fun floatConvToolbar(holder: ViewGroup) {
    if (holder.getTag(convFloatTag) != null) return
    holder.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
        override fun onLayoutChange(
            v: View, l: Int, t: Int, r: Int, b: Int, ol: Int, ot: Int, or_: Int, ob: Int,
        ) {
            val h = b - t
            val lp = v.layoutParams as? ViewGroup.MarginLayoutParams ?: return
            if (h <= 0 || lp.bottomMargin < 0) return          // already floated
            v.removeOnLayoutChangeListener(this)
            v.setTag(convFloatTag, true)
            lp.bottomMargin = -h
            v.layoutParams = lp
            if (v.translationZ < 1f) v.translationZ = 1f
            XposedBridge.log("[$TAG] conversation toolbar floated (h=$h, bottomMargin=-$h)")
            // The banner may have attached before the height existed; its offset derives from it.
            convBannerRef?.get()?.let { b -> runCatching { syncConvBanner(b) } }
            runCatching { syncConvToolbar() }
        }
    })
    holder.requestLayout()
}

/** The banner shares the coordinator's top edge with the floated toolbar, so without this it is never visible. */
internal fun clearConvBanner(banner: ViewGroup) {
    convBannerRef = WeakReference(banner)
    syncConvBanner(banner)
    if (banner.getTag(convBannerTag) != null) return
    banner.setTag(convBannerTag, true)
    // Height is 0 until something is pinned, so the offset has to be re-derived rather than set once.
    banner.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
        // Sized only from here: the holder's layout can run before this subtree is laid out, and a size written then is lost.
        (v as? ViewGroup)?.let {
            runCatching { syncConvBannerPill(it) }
            runCatching { syncConvBanner(it) }
        }
    }
}

/** Offsets the strip below the header capsule, and takes it back when the strip empties. */
private fun syncConvBanner(banner: ViewGroup) {
    val lp = banner.layoutParams as? ViewGroup.MarginLayoutParams ?: return
    val gap = (CONV_BANNER_GAP_DP * banner.resources.displayMetrics.density).toInt()
    // Off the capsule's own bottom edge, not the holder's; where the live band runs a little further, off the band.
    val end = if (convCapsuleBottom > 0) convCapsuleBottom + iosBandBelow(banner) else 0
    val below = if (end > 0) end + gap else (convHolderRef?.get()?.height ?: 0)
    // An empty strip must keep a zero margin or it opens a gap above the first message.
    val want = if (convStripShown(convStrip(banner))) below else 0
    if (lp.topMargin == want) return
    lp.topMargin = want
    banner.layoutParams = lp
    XposedBridge.log("[$TAG] conversation banner cleared of the toolbar (topMargin=$want)")
}

/** Same inset and stadium as the header capsule, so the strip reads as the next pill down, not a slab. */
private fun syncConvBannerPill(banner: ViewGroup) {
    val strip = convStrip(banner) ?: return
    if (!convStripShown(strip)) {
        convPanes[strip]?.get()?.let { zeroBannerPane(it) }
        return
    }
    if (banner.width <= 0) return
    // WhatsApp's own opaque fill has to go, or the pane sits behind a slab and nothing of it shows.
    clearBg(strip, "conversation pinned strip")
    for (i in 0 until strip.childCount) {
        (strip.getChildAt(i) as? ViewGroup)?.let { clearBg(it, "conversation pinned strip inner") }
    }
    // Two levels down the strip ends in a plain hairline View, WhatsApp's divider; it would rule across the pill's bottom edge.
    val hairline = (4f * banner.resources.displayMetrics.density).toInt()
    clearHairlines(strip, strip.width / 2, hairline, depth = 3)
    val inset = (CONV_PILL_INSET_DP * banner.resources.displayMetrics.density).toInt()
    val r = banner.width - inset
    if (r - inset <= 0) return
    // The list host, never the coordinator (the strip is its child), and no fallback: a refused ancestor never re-points.
    pill(banner, strip, inset, 0, r, strip.height, source = convListHostRef?.get(), coordinatorFallback = false, ios = iosGlassFor(banner))
}

/** The strip WhatsApp fills and empties; the container around it is never toggled. */
private fun convStrip(banner: ViewGroup): ViewGroup? = (0 until banner.childCount)
    .mapNotNull { banner.getChildAt(it) as? ViewGroup }
    .firstOrNull { it !is GlassView }

/** A GONE strip keeps its last laid-out size, so only its visibility says it left. */
private fun convStripShown(strip: View?): Boolean =
    strip != null && strip.visibility == View.VISIBLE && strip.height > 0

/** Zero size, never hidden: at its old height the pane would keep the wrap_content container that tall. */
private fun zeroBannerPane(glass: View) {
    val lp = glass.layoutParams ?: return
    if (lp.width == 0 && lp.height == 0) return
    lp.width = 0
    lp.height = 0
    glass.layoutParams = lp
    XposedBridge.log("[$TAG] conversation banner pane collapsed; the strip is gone")
}

/** Plain Views at most [maxH] tall and at least [minW] wide, anywhere under [root] to [depth]; dividers carry no id. */
private fun clearHairlines(root: ViewGroup, minW: Int, maxH: Int, depth: Int) {
    for (i in 0 until root.childCount) {
        val c = root.getChildAt(i)
        if (c is ViewGroup) {
            if (depth > 1) clearHairlines(c, minW, maxH, depth - 1)
        } else if (c.height in 1..maxH && c.width >= minW) {
            clearBg(c, "conversation pinned strip divider")
        }
    }
}

/** RelativeLayout here, so the negative margin goes on the list host; the footer draws later and needs no translationZ. */
internal fun floatConvFooter(footer: ViewGroup) {
    if (footer.getTag(convFooterWatchTag) != null) return
    val parent = footer.parent as? ViewGroup ?: return
    footer.setTag(convFooterWatchTag, true)
    // Every height, not only the first: a reply quote or a new line grows the footer, and the rows must reach under all of it.
    footer.addOnLayoutChangeListener { v, _, t, _, b, _, _, _, _ ->
        runCatching { donateConvFooter(v, parent, b - t) }.onFailure { logOnce("conversation footer float threw: $it") }
    }
    footer.requestLayout()
}

/** The list host reaches under the footer by the footer's current height, and the list's padding keeps the last row clear of the pill. */
private fun donateConvFooter(footer: View, parent: ViewGroup, h: Int) {
    if (h <= 0) return
    // Looked up here: at attach every child still has height 0 and an early return would skip the float.
    val listHost = convListHost(parent) ?: return
    val lp = listHost.layoutParams as? ViewGroup.MarginLayoutParams ?: return
    val first = footer.getTag(convFloatTag) == null
    if (!first && lp.bottomMargin == -h) return
    // The list itself, before anything moves: its host never scrolls and would always read as at rest.
    val list = (0 until listHost.childCount)
        .mapNotNull { listHost.getChildAt(it) as? AbsListView }
        .firstOrNull()
    val before = if (first) list?.let { restOf(it) } else null
    footer.setTag(convFloatTag, true)
    lp.bottomMargin = -h
    listHost.layoutParams = lp
    val lift = liftConvFooter(footer)
    if (first) XposedBridge.log("[$TAG] conversation footer floated (h=$h, list host bottomMargin=-$h, lift=$lift)")
    // The list keeps its clearance above the pill, which now sits higher.
    runCatching { padConvList(listHost, h + lift) }
    // Our margin and padding moved the content edge; a list resting on its last row is pinned there again, once.
    if (list != null && before != null) keepAtEnd(list, before)
    if (first) runCatching { syncConvFooter() }
}

/** The row dissolve runs from the list's top edge to the pill's bottom plus this; bigger is gentler. */
private const val CONV_ROW_FADE_DP = 56f

private var convRowFadeLen = 0f

private var convBandRef: WeakReference<GlassView>? = null

/** On action_bar_root: this window's header band, so another chat's never stands in for it. */
private val convBandTag = tagKey("wathemer-conv-band")

/** The list's own parent, a plain FrameLayout: the pinned strip's backdrop and the row fade's reference edge. */
private var convListHostRef: WeakReference<ViewGroup>? = null

/** True once this window's band exists; the full bar draws nothing else, so without a band the capsule stays. */
private fun convBandHere(holder: View): Boolean {
    val abrId = holder.resources.waId("action_bar_root", holder.context.packageName)
    return abrId != 0 && holder.rootView?.findViewById<View>(abrId)?.getTag(convBandTag) != null
}

private fun convPillAlpha(): Int =
    if (convBandRef?.get()?.parent != null) {
        (TINT_ALPHA - convBandAlpha()).coerceAtLeast(0)
    } else {
        TINT_ALPHA
    }

/** Full-width band behind the toolbar pill, cut at its bottom; wallpaper only, as a live one flickers, except where [ChatScreen.liveBand] says so. */
internal fun syncConvBand(holder: ViewGroup) {
    // The video message recorder fills the chat under the status bar; a band over it only blurs its timer.
    if (convRecording(holder)) {
        hideConvBand(holder)
        return
    }
    if (holder.height <= 0) return
    val under = wallpaperUnderlay(holder)
    // No wallpaper means nothing to transmit, and a tint-only band would just be a grey wash.
    if (under.isEmpty()) return
    val res = holder.resources
    val abrId = res.waId("action_bar_root", holder.context.packageName)
    if (abrId == 0) return
    val abr = holder.rootView?.findViewById<View>(abrId) as? FrameLayout ?: return

    // Solid to the pill's bottom, not the holder's.
    val at = IntArray(2)
    val abrAt = IntArray(2)
    holder.getLocationOnScreen(at)
    abr.getLocationOnScreen(abrAt)
    // The capsule's own number, set beside the rect it was given: read separately the two can disagree.
    val paneBottom = convPanes.values
        .mapNotNull { it.get() }
        .filter { it.parent === holder }
        .mapNotNull { it.layoutParams as? FrameLayout.LayoutParams }
        .maxOfOrNull { it.topMargin + it.height }
        ?: holder.height
    val pillBottom = if (convCapsuleBottom > 0) convCapsuleBottom else paneBottom
    if (paneBottom != pillBottom) {
        logOnce("conversation band: capsule says $pillBottom, the panes measure $paneBottom; the capsule wins")
    }
    val solid = (at[1] - abrAt[1]) + pillBottom + iosBandBelow(holder)
    if (solid <= 0) return
    // One pane, cut hard at the pill's bottom: abutting panes show their join, and the expanded SDF gives the cut no rim.
    var band = abr.getTag(convBandTag) as? GlassView
    if (band == null || band.parent !== abr) {
        band = GlassView(abr.context).apply {
            underlay = under
            params.apply {
                downsample = DOWNSAMPLE
                blurRadius = holder.dp(BLUR_DP)
                refractionEnabled = true
                // With the SDF expanded there is no bevel to size; a nominal hairline keeps depth and displacement at zero.
                bevelFraction = 0f
                bevelThickness = 1f
                depthRatio = DEPTH_RATIO
                maxDisplacePx = holder.dp(DISPLACE_DP)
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
        // Above the wallpaper and its dim; if they are not abr's children the band hides behind them, which is what the log is for.
        var insertAt = 0
        for (i in 0 until abr.childCount) {
            val c = abr.getChildAt(i)
            if (c === under.firstOrNull() || (under.size > 1 && c === under[1])) insertAt = i + 1
        }
        if (insertAt == 0) {
            XposedBridge.log(
                "[$TAG] WARN: wallpaper views are not children of action_bar_root; the band " +
                    "will be behind them and invisible",
            )
        }
        abr.addView(
            band, insertAt,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, solid).apply {
                gravity = Gravity.TOP
            },
        )
        abr.setTag(convBandTag, band)
        convBandRef = WeakReference(band)
        XposedBridge.log(
            "[$TAG] conversation band inserted at index $insertAt " +
                "(solid=${solid}px tint=${convBandAlpha()})",
        )
    }
    band.params.tintColor = glassTint(convBandAlpha())
    // iOS style, Separate buttons and Full bar: one live band from the screen's top, so the status bar and the header are one frost with no seam.
    val coord = convCoordRef?.get()
    if (ChatScreen.liveBand() && coord != null && band.backdrop !== coord) band.backdrop = coord
    val lp = band.layoutParams as? FrameLayout.LayoutParams ?: return
    if (lp.height != solid) {
        lp.height = solid
        band.layoutParams = lp
        XposedBridge.log("[$TAG] conversation band resized to ${solid}px (capsule bottom $pillBottom in the holder)")
    }
    if (ChatScreen.liveBand() && coord != null) clipConvCoordinator(coord, abrAt[1] + solid)
    if (ChatScreen.barHeader()) runCatching { ChatScreenHeader.placeEdge(abr, band, solid) }.onFailure { logOnce("full bar edge threw: $it") }
    convRowFadeLen = (solid - (convListHostRef?.get()?.let { h ->
        val a = IntArray(2); h.getLocationOnScreen(a); a[1]
    } ?: 0)) + holder.dp(CONV_ROW_FADE_DP)
    syncRowFade()
}

/** The framework's own fading edge; the ramp is also handed to the bubble background so bubble glass fades with the text. */
private fun syncRowFade() {
    val list = convListRef?.get() ?: return
    val len = convRowFadeLen
    if (len <= 0f) return
    if (!list.isVerticalFadingEdgeEnabled) {
        list.isVerticalFadingEdgeEnabled = true
        XposedBridge.log("[$TAG] row fade armed (${len.toInt()}px from the list's top edge)")
    }
    if (list.verticalFadingEdgeLength != len.toInt()) list.setFadingEdgeLength(len.toInt())
    val at = IntArray(2)
    list.getLocationOnScreen(at)
    convBubbleBgRef?.get()?.let { bg ->
        bg.fadeLineScreenY = at[1].toFloat()
        bg.fadeLen = len
    }
}

internal val pillPadTag = tagKey("wathemer-pill-pad")

private val mentionPaneTag = tagKey("wathemer-mention-pane")

private val mentionPreDrawTag = tagKey("wathemer-mention-predraw")

/** Live glass under the mention list over the chat's messages, and its painted fill goes; the list host is the source, never the coordinator that holds this pane. */
internal fun syncMentionPane(host: FrameLayout) {
    var pane = host.getTag(mentionPaneTag) as? GlassView
    if (pane == null || pane.parent !== host) {
        pane = GlassView(host.context).apply {
            underlay = wallpaperUnderlay(host)
            params.apply {
                downsample = DOWNSAMPLE
                blurRadius = host.dp(BLUR_DP)
                cornerRadius = host.dp(16f)
                refractionEnabled = true
                bevelFraction = BEVEL_FRACTION
                depthRatio = DEPTH_RATIO
                maxDisplacePx = host.dp(DISPLACE_DP)
                fresnelStrength = 0.5f
                tintColor = glassTint(convPillAlpha())
            }
        }
        host.addView(
            pane, 0,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        host.setTag(mentionPaneTag, pane)
        HookLog.hit("pane/mention")
    }
    // The messages behind, under the menus' scrim: the names on it are text over whatever the chat shows.
    (host.parent as? ViewGroup)?.let { convListHost(it) }?.let { if (pane.backdrop !== it) pane.backdrop = it }
    pane.params.overContent()
    // WhatsApp repaints the picker's fill per data pass with no layout to catch, so pre-draw it away.
    if (host.getTag(mentionPreDrawTag) == null) {
        host.setTag(mentionPreDrawTag, true)
        host.viewTreeObserver.addOnPreDrawListener {
            for (i in 0 until host.childCount) {
                val c = host.getChildAt(i)
                if (c !is GlassView && c.background != null) c.background = null
            }
            true
        }
    }
}

/** Zero every header pane but the ones taking the header now, or two pills stack. */
private fun collapseHeaderPanes(holder: ViewGroup, vararg keep: View?) {
    val keepPanes = keep.mapNotNull { k -> k?.let { convPanes[it]?.get() } }
    // The holder's own children, never the weak map: an owner WhatsApp removes takes its pane's only handle with it.
    for (i in 0 until holder.childCount) {
        val g = holder.getChildAt(i) as? GlassView ?: continue
        if (keepPanes.any { it === g }) continue
        val glp = g.layoutParams ?: continue
        if (glp.width != 0 || glp.height != 0) {
            glp.width = 0
            glp.height = 0
            g.layoutParams = glp
        }
    }
}

/** One capsule spanning the toolbar, re-derived on every layout; a split header has Back's circle and the actions' capsule instead, Full bar none. */
internal fun syncConvToolbar() {
    val holder = convHolderRef?.get() ?: return
    if (holder.width <= 0 || holder.height <= 0) return
    val bar = ChatScreen.barHeader() && convBandHere(holder)
    // WhatsApp takes the toolbar out of this holder in search, so the search bar is looked up first.
    val barId = holder.resources.waId("search_view_toolbar", holder.context.packageName)
    val searchBar = (if (barId != 0) holder.findViewById<View>(barId) else null)
        ?.takeIf { it.isShown && it.width > 0 && it.height > 0 }
    if (searchBar != null) {
        collapseHeaderPanes(holder, if (bar) null else searchBar)
        clearBg(searchBar, "conversation search bar")
        // The holder's own box, as the toolbar branch takes it, so search reads as the same header.
        val searchInset = (CONV_PILL_INSET_DP * holder.resources.displayMetrics.density).toInt()
        convCapsuleBottom = holder.height
        // The full bar is the header itself, so search sits on it with no capsule.
        if (!bar) pill(holder, searchBar, searchInset, 0, holder.width - searchInset, holder.height, ios = iosGlassFor(holder))
        // Same pass, or the band keeps the bottom edge of whichever capsule it last saw.
        runCatching { syncConvBand(holder) }
        return
    }
    val toolbar = (0 until holder.childCount)
        .mapNotNull { holder.getChildAt(it) as? ViewGroup }
        .firstOrNull { it !is GlassView && it.javaClass.name.contains("Toolbar") } ?: return

    // In selection the bar lives in action_bar_root over this band; leave the capsule or that bar loses its pill.
    if (!toolbar.isShown) {
        // The video message recorder hides the toolbar and covers the chat; capsules over it only blur its timer.
        if (convRecording(holder)) {
            logOnce("conversation header stands down for the video message recorder")
            hushHeaderPanes(holder)
            runCatching { syncConvBand(holder) }
            return
        }
        // The split header's pieces fit no selection bar, so it gets the one capsule back; the full bar keeps its band.
        if (ChatScreen.liveBand() && convHeaderBottom > convHeaderTop) {
            val selInset = (CONV_PILL_INSET_DP * holder.resources.displayMetrics.density).toInt()
            collapseHeaderPanes(holder, if (bar) null else toolbar)
            convCapsuleBottom = convHeaderBottom
            if (!bar) pill(holder, toolbar, selInset, convHeaderTop, holder.width - selInset, convHeaderBottom, ios = iosGlassFor(holder))
            runCatching { syncConvBand(holder) }
        }
        return
    }

    // WhatsApp's own bar fill has to go, or it covers the capsule and the wallpaper behind it.
    clearBg(toolbar, "conversation toolbar")
    // The foreground goes too, never a blanket kill; the divider is WDSToolbar.onDraw's, taken by ensureToolbarDividerHook via forcedBg.
    if (toolbar.foreground != null) {
        logOnce("conversation toolbar foreground cleared: ${toolbar.foreground?.javaClass?.name}")
        toolbar.foreground = null
    }

    val d = holder.resources.displayMetrics.density
    val inset = (CONV_PILL_INSET_DP * d).toInt()

    // Found structurally: the ActionMenuView has no id at all.
    var custom: ViewGroup? = null
    var actions: ViewGroup? = null
    for (i in 0 until toolbar.childCount) {
        val c = toolbar.getChildAt(i) as? ViewGroup ?: continue
        if (c.javaClass.name.contains("ActionMenuView")) actions = c
        else if (c.childCount > 0) custom = c
    }

    val backId = holder.resources.waId("whatsapp_toolbar_home", holder.context.packageName)
    val back = if (backId != 0) custom?.findViewById<View>(backId) else null
    ChatScreenHeader.centreName(holder, toolbar)

    // The band comes from the Back button, not the bar: the elements do not share a height.
    var refTop = -1
    var refBottom = -1
    if (back != null && back.width > 0) {
        rectInHolder(holder, back)
        refTop = convRect.top
        refBottom = convRect.bottom
    } else if (actions != null && actions.childCount > 0) {
        val a = actions.getChildAt(0)
        if (a != null && a.height > 0) {
            rectInHolder(holder, a)
            refTop = convRect.top
            refBottom = convRect.bottom
        }
    }
    if (refBottom <= refTop) return
    val trim = (CONV_PILL_TRIM_DP * d).toInt()
    // The holder clamp matters: clipChildren=true silently cuts an oversize capsule's rounded ends.
    val grow = (CONV_CAPSULE_GROW_DP * d).toInt()
    val pt = (refTop + trim / 2 - grow).coerceAtLeast(0)
    val pb = (refBottom - trim / 2 + grow).coerceAtMost(holder.height)
    val band = (pb - pt).coerceAtLeast(1)
    convHeaderTop = pt
    convHeaderBottom = pb

    // ── Split header: a Back circle and one action capsule ────────────────────────
    if (ChatScreen.splitHeader() && syncIosHeader(holder, toolbar, back, actions)) {
        runCatching { syncConvBand(holder) }
        convBannerRef?.get()?.let { b -> runCatching { syncConvBanner(b) } }
        return
    }
    collapseHeaderPanes(holder, if (bar) null else toolbar)

    // ── Full bar: the live band is the header, so no pane is left ─────────────────
    if (bar) {
        convCapsuleBottom = pb
        runCatching { syncConvBand(holder) }
        convBannerRef?.get()?.let { b -> runCatching { syncConvBanner(b) } }
        return
    }

    // ── One capsule ───────────────────────────────────────────────────────────────
    // WhatsApp's own layout spaces the controls inside it, so none of the per-pill centring defects can recur.
    val l = inset
    val r = holder.width - inset
    if (r - l > band) {
        convCapsuleBottom = pb
        pill(holder, toolbar, l, pt, r, pb, ios = iosGlassFor(holder))
        ChatScreen.noteCapsule()
        runCatching { syncConvBand(holder) }
    }
    convBannerRef?.get()?.let { b -> runCatching { syncConvBanner(b) } }
}

/** The one capsule's band from the last toolbar pass, which a selection bar takes over while the toolbar is hidden. */
private var convHeaderTop = 0

private var convHeaderBottom = 0

/** WhatsApp's own start padding on the chat toolbar, before the split header moved Back in from the edge. */
private val convToolbarStartTag = tagKey("wathemer-conv-toolbar-start")

/** The split chat header: a circle behind Back and a capsule behind the actions, nothing behind the photo and name; false leaves the one capsule. */
private fun syncIosHeader(holder: ViewGroup, toolbar: ViewGroup, back: View?, actions: ViewGroup?): Boolean {
    // Null under WaThemer's own glass, where the pieces wear our material.
    val ios = iosGlassFor(holder)
    if (back == null || back.width <= 0 || back.height <= 0) return false
    val d = holder.resources.displayMetrics.density
    val size = (IOS_BUTTON_DP * d).roundToInt()
    val half = size / 2f
    val at = PointF()
    // The capsule first: Back keeps the same distance from its edge as the capsule keeps from its own.
    val icons = actions?.let { a ->
        (0 until a.childCount).mapNotNull { a.getChildAt(it) }.filter { it.isShown && it.width > 0 && it.height > 0 }
    }.orEmpty()
    var capL = 0
    var capT = 0
    var capR = 0
    if (icons.isNotEmpty()) {
        val box = RectF()
        // One cell width for the single glyphs, or the overflow's narrower cell sets its glyph off their spacing; a wider control keeps its own.
        val single = holder.dp(IOS_GLYPH_DP + 2f)
        val singles = icons.filter { glyphBox(holder, it, box) && box.width() <= single }
        if (singles.isNotEmpty()) evenIconCells(singles, singles.maxOf { it.width })
        val pad = half - holder.dp(IOS_GLYPH_DP / 2f)
        var minX = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var sumY = 0f
        var n = 0
        for (v in icons) {
            if (!glyphBox(holder, v, box)) continue
            // A wide control, a group's camera and arrow, gets the same room past its ends as one glyph gets past its own.
            minX = minOf(minX, box.centerX() - half, box.left - pad)
            maxX = maxOf(maxX, box.centerX() + half, box.right + pad)
            sumY += box.centerY()
            n++
        }
        if (n > 0) {
            capL = minX.roundToInt()
            capR = maxX.roundToInt()
            capT = (sumY / n - half).roundToInt()
        }
    }
    val hasCap = capR - capL >= size
    if (!glyphCentre(holder, back, at)) return false
    val rtl = holder.layoutDirection == View.LAYOUT_DIRECTION_RTL
    val endInset = when {
        !hasCap -> (IOS_BACK_EDGE_DP * d).roundToInt()
        rtl -> capL
        else -> holder.width - capR
    }
    // WhatsApp seats Back against the edge; the bar's start padding moves it in, from its own value, never ours.
    val base = toolbar.getTag(convToolbarStartTag) as? Int
        ?: toolbar.paddingStart.also { toolbar.setTag(convToolbarStartTag, it) }
    val fromStart = (if (rtl) holder.width - at.x else at.x) - (toolbar.paddingStart - base)
    val shift = (endInset + half - fromStart).roundToInt().coerceIn(0, (IOS_BACK_SHIFT_MAX_DP * d).roundToInt())
    if (toolbar.paddingStart != base + shift) {
        toolbar.setPaddingRelative(base + shift, toolbar.paddingTop, toolbar.paddingEnd, toolbar.paddingBottom)
    }
    val cx = if (rtl) holder.width - (fromStart + shift) else fromStart + shift
    val backL = (cx - half).roundToInt()
    val backT = (at.y - half).roundToInt()
    collapseHeaderPanes(holder, back, if (hasCap) actions else null)
    pill(holder, back, backL, backT, backL + size, backT + size, ios = ios)
    var bottom = backT + size
    if (hasCap && actions != null) {
        pill(holder, actions, capL, capT, capR, capT + size, ios = ios)
        bottom = maxOf(bottom, capT + size)
    }
    convCapsuleBottom = bottom
    ChatScreen.noteHeader()
    return true
}

/** How far a live band runs on below the header's glass, so the glass sits inside the frost; 0 for Full bar and WaThemer's own capsule. */
private fun iosBandBelow(v: View): Int = if (ChatScreen.liveBand() && !ChatScreen.barHeader()) v.dp(IOS_BAND_BELOW_DP).toInt() else 0

private const val IOS_BAND_BELOW_DP = 6f

/** The toolbar's glyph box, Material's standard icon. */
internal const val IOS_GLYPH_DP = 24f

/** The coordinator's clip top, in its own pixels, kept on it for its outline provider. */
private val convClipTag = tagKey("wathemer-conv-clip")

/** A live band hides the messages above its bottom on screen; the band, which captures them, still frosts them. */
private fun clipConvCoordinator(coord: View, bandBottomOnScreen: Int) {
    if (coord.height <= 0) return
    val at = IntArray(2)
    coord.getLocationOnScreen(at)
    val top = (bandBottomOnScreen - at[1]).coerceIn(0, coord.height)
    val known = coord.getTag(convClipTag) as? Int
    if (known == top && coord.clipToOutline) return
    coord.setTag(convClipTag, top)
    if (known == null) {
        coord.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRect(0, (view.getTag(convClipTag) as? Int) ?: 0, view.width, view.height)
                // The coordinator carries an elevation; a visible outline would drop a shadow along the cut.
                outline.alpha = 0f
            }
        }
    }
    coord.clipToOutline = true
    coord.invalidateOutline()
}

/** How far Back's circle sits from the screen edge; the chat header matches its action capsule's edge distance instead when one shows. */
internal const val IOS_BACK_EDGE_DP = 8f

/** The most a bar's content moves in to give Back's circle its room. */
internal const val IOS_BACK_SHIFT_MAX_DP = 16f

/** [convRect] = [child]'s bounds mapped into [holder]'s coordinates. */
private fun rectInHolder(holder: ViewGroup, child: View) {
    convRect.set(0, 0, child.width, child.height)
    holder.offsetDescendantRect(child, convRect)
}

/** Padding parks the messages clear of the chrome; clipToPadding = false lets them scroll behind it. */
private fun padConvList(listHost: ViewGroup, footerHeight: Int) {
    val list = (0 until listHost.childCount)
        .map { listHost.getChildAt(it) }
        .firstOrNull { it is AbsListView } as? AbsListView ?: return
    convListRef = WeakReference(list)
    convListHostRef = WeakReference(listHost)
    ensureRowHook()
    if (GLASS_BUBBLES) ensureBubbleBackground(list)
    // Beneath the list, whose own background carries the bubbles.
    ensureMsgSelectPane(listHost, list)
    // Before the unchanged-padding exit, so each call restores it: WhatsApp sets its divider when the chat is created, and this runs after.
    ChatScreen.spaceList(list)
    val d = list.resources.displayMetrics.density
    val gap = (CONV_CHROME_GAP_DP * d).toInt()
    val holder = convHolderRef?.get()
    // Unchanged by the banner: the list host already starts below its height, and its margin stays under this padding.
    val top = (holder?.height ?: 0) + gap
    val bottom = footerHeight + gap
    padConvLanding(listHost, bottom)
    if (list.paddingTop == top && list.paddingBottom == bottom) return
    list.clipToPadding = false
    list.setPadding(list.paddingLeft, top, list.paddingRight, bottom)
    XposedBridge.log("[$TAG] conversation list padded (top=$top bottom=$bottom)")
}

/** Meta AI's landing fills the list host, so its scroller takes the list's clearance and the last suggestion can rise above the pill. */
private fun padConvLanding(listHost: ViewGroup, bottom: Int) {
    val rootId = listHost.resources.waId("meta_ai_ftux_root", listHost.context.packageName)
    if (rootId == 0) return
    val root = (0 until listHost.childCount).map { listHost.getChildAt(it) }.firstOrNull { it.id == rootId } as? ViewGroup ?: return
    // By class: the scroller's own id is shared with another layout.
    val scroller = (0 until root.childCount).mapNotNull { root.getChildAt(it) as? ViewGroup }
        .firstOrNull { it.javaClass.name.endsWith("ScrollView") } ?: return
    if (scroller.paddingBottom == bottom && !scroller.clipToPadding) return
    scroller.clipToPadding = false
    scroller.setPadding(scroller.paddingLeft, scroller.paddingTop, scroller.paddingRight, bottom)
    XposedBridge.log("[$TAG] meta ai landing padded (bottom=$bottom)")
}

/** The landing can attach after the footer floated, and nothing else would run the list's clearance for it. */
internal fun padConvLandingAtAttach(root: View) {
    val host = root.parent as? ViewGroup ?: return
    val footer = convFooterRef?.get() ?: return
    // Only a footer that already floated this host; before that the host stops above the pill and needs nothing.
    if (footer.parent !== host.parent || footer.getTag(convFloatTag) == null || footer.height <= 0) return
    padConvList(host, footer.height + liftConvFooter(footer))
}

/** A view of the chat window by WhatsApp's id name; null where the window lacks it. */
private fun convViewIn(decor: View, name: String): View? {
    val id = decor.resources.waId(name, decor.context.packageName)
    return if (id != 0) decor.findViewById<View>(id) else null
}

/** The compose footer: the generic footer id above input_layout, as the attach handler scopes it. */
private fun convFooterOf(decor: View): ViewGroup? {
    val footerId = decor.resources.waId("footer", decor.context.packageName)
    var p: View? = convViewIn(decor, "input_layout")
    var hops = 0
    while (p != null && p.id != footerId && hops < 16) {
        p = p.parent as? View
        hops++
    }
    return if (footerId != 0 && p != null && p.id == footerId) p as? ViewGroup else null
}

/** Points the shared chat refs, the list's bubble glass and its selection pane at this window's own views; a footer not found leaves its ref alone. */
private fun wireConv(decor: View, holder: ViewGroup, footer: ViewGroup?) {
    convHolderRef = WeakReference(holder)
    convCoordRef = (convViewIn(decor, "coordinator") as? ViewGroup)?.let { WeakReference(it) }
    convBannerRef = (convViewIn(decor, "banner_container") as? ViewGroup)?.let { WeakReference(it) }
    convBandRef = (convViewIn(decor, "action_bar_root")?.getTag(convBandTag) as? GlassView)?.let { WeakReference(it) }
    if (footer == null) return
    convFooterRef = WeakReference(footer)
    val body = footer.parent as? ViewGroup ?: return
    // The composer's lock container sits beside the footer; the video recorder carries a second one deeper that must not stand in.
    val lockId = decor.resources.waId("voice_note_lock_container", decor.context.packageName)
    if (lockId != 0) {
        for (i in 0 until body.childCount) {
            val c = body.getChildAt(i) ?: continue
            if (c.id == lockId) {
                if (!inVideoNote(c)) runCatching { ensureLockPane(c) }
                break
            }
        }
    }
    val listHost = convListHost(body) ?: return
    if (footer.height <= 0) return
    runCatching { padConvList(listHost, footer.height + liftConvFooter(footer)) }
}

/** A chat resumed after another opened over it: its views never re-attach, so nothing but this moves the shared refs back. */
internal fun adoptConversation(decor: View) {
    val holder = convViewIn(decor, "search_fragment_and_toolbar_holder") as? ViewGroup ?: return
    // A first resume has nothing attached yet; the attach handlers wire a new chat themselves.
    if (!holder.isAttachedToWindow) return
    val footer = convFooterOf(decor)
    if (convHolderRef?.get() !== holder || convFooterRef?.get() !== footer) {
        HookLog.hit("glass/conv/adopt")
        XposedBridge.log("[$TAG] conversation refs pointed back at the resumed chat")
    }
    runCatching { wireConv(decor, holder, footer) }.onFailure { logOnce("conversation adopt threw: $it") }
    // Posted: the window turns visible after onResume, and these syncs read isShown and laid-out sizes.
    decor.post {
        if (!holder.isAttachedToWindow) return@post
        runCatching { wireConv(decor, holder, footer) }.onFailure { logOnce("conversation adopt threw: $it") }
        runCatching { syncConvBand(holder) }
        runCatching { syncConvToolbar() }
        runCatching { syncConvFooter() }
        convBannerRef?.get()?.let { b -> runCatching { syncConvBanner(b) } }
    }
}

/** WhatsApp parks the scroll date on the list's padded top only when the list clips its padding, and this one does not. */
internal fun pinConvDate(date: View) {
    syncConvDate(date)
    clearConvDate(date)
    if (date.getTag(convDateTag) != null) return
    date.setTag(convDateTag, true)
    // Each show and each new date lays the pill out, so this runs before it draws.
    date.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
        runCatching {
            syncConvDate(v)
            clearConvDate(v)
        }
    }
    // Text only wears no glass, so it gets no pane.
    if (ChatScreen.plainDate(date)) return
    // Posted: this runs inside the stub's own insertion, too early to add a sibling.
    date.post { runCatching { ensureConvDatePane(date) }.onFailure { logOnce("conversation date pane threw: $it") } }
}

/** WhatsApp's fill is swapped out once it has landed, never refused: a refused drawable never pads the label, and the glass hugs the text. */
private fun clearConvDate(date: View) {
    keepStockPadding(date)
    val bg = date.background
    if (bg is ColorDrawable && bg.color == Color.TRANSPARENT) return
    date.background = ColorDrawable(Color.TRANSPARENT)
}

private val convDateAt = IntArray(2)

/** Live glass under the date as it floats over the messages; it waits out WhatsApp's slides, legacy animations no pane can follow. */
private fun ensureConvDatePane(date: View) {
    val host = date.parent as? ViewGroup ?: return
    TrackingPane(
        host, date, "conversation date",
        configure = {
            downsample = DOWNSAMPLE
            blurRadius = host.dp(BLUR_DP)
            refractionEnabled = true
            bevelFraction = BEVEL_FRACTION
            depthRatio = DEPTH_RATIO
            maxDisplacePx = host.dp(DISPLACE_DP)
            fresnelStrength = 0.5f
            tintColor = glassTintColor
            ios = iosGlassFor(host)
        },
        rect = { out ->
            val a = date.animation
            if (!date.isShown || date.width <= 0 || date.height <= 0 || (a != null && !a.hasEnded())) {
                false
            } else {
                // Before every frame, so a fill WhatsApp sets again without a layout never draws.
                clearConvDate(date)
                date.getLocationOnScreen(convDateAt)
                out.set(
                    convDateAt[0].toFloat(), convDateAt[1].toFloat(),
                    (convDateAt[0] + date.width).toFloat(), (convDateAt[1] + date.height).toFloat(),
                )
                true
            }
        },
        backdrop = { convListHost(host) },
    )
}

/** Layout positions only: a measure that included the pill's own translation would chase itself. */
private fun syncConvDate(date: View) {
    val parent = date.parent as? ViewGroup ?: return
    val host = convListHost(parent) ?: return
    val list = (0 until host.childCount)
        .mapNotNull { host.getChildAt(it) as? AbsListView }
        .firstOrNull() ?: return
    // A clipping list gets WhatsApp's own setY, which this must not fight.
    if (list.clipToPadding) return
    val want = (host.top + list.top + list.paddingTop - date.top).toFloat()
    if (date.translationY != want) date.translationY = want
}

/** Where the list stood before a chrome change; the correction tells its own shift from a scroll made meanwhile. */
private class ListRest(val atEnd: Boolean, val first: Int, val count: Int)

/** Resting on the end means the last row is on screen and ends inside the content edge; an empty list never rests. */
private fun restOf(list: AbsListView): ListRest {
    val count = list.count
    val last = if (list.childCount > 0) list.getChildAt(list.childCount - 1) else null
    val atEnd = count > 0 && last != null && list.lastVisiblePosition == count - 1 &&
        last.bottom <= list.height - list.paddingBottom + 1
    return ListRest(atEnd, list.firstVisiblePosition, count)
}

/** One pre-draw after the change: pin the end again only if the list rested there and nothing else has moved it since. */
private fun keepAtEnd(list: AbsListView, before: ListRest) {
    if (!before.atEnd) return
    // Removed through the observer captured here; a detached view hands back a floating one.
    val observer = list.viewTreeObserver
    observer.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
        override fun onPreDraw(): Boolean {
            runCatching {
                if (observer.isAlive) observer.removeOnPreDrawListener(this)
                else list.viewTreeObserver.removeOnPreDrawListener(this)
            }
            // A different first row or count means WhatsApp placed the list itself; that placement stands.
            val untouched = list.isAttachedToWindow && list.count == before.count &&
                list.firstVisiblePosition == before.first
            if (!untouched || !list.canScrollVertically(1)) return true
            list.setSelection(list.count - 1)
            HookLog.hit("glass/conv/endPin")
            // The frame with the last row under the pill is never shown.
            return false
        }
    })
}

/** True when [v] sits in the conversation header, whose capsule already covers it; other paths stand down. */
internal fun convHeaderOwns(v: View): Boolean =
    convHolderRef?.get()?.let { isAncestorOf(it, v) } == true

/** True while the video message recorder covers the chat: the toolbar is away and the recorder's root is on screen. */
private fun convRecording(holder: ViewGroup): Boolean {
    val toolbar = (0 until holder.childCount)
        .mapNotNull { holder.getChildAt(it) as? ViewGroup }
        .firstOrNull { it !is GlassView && it.javaClass.name.contains("Toolbar") } ?: return false
    if (toolbar.isShown) return false
    val rootId = holder.resources.waId("push_to_video_root_view", holder.context.packageName)
    return rootId != 0 && holder.rootView?.findViewById<View>(rootId)?.isShown == true
}

/** Zero height, never removed, so the next ordinary pass sizes it again; the clip on the messages lifts with it. */
private fun hideConvBand(holder: ViewGroup) {
    val window = holder.rootView
    convBandRef?.get()?.takeIf { it.rootView === window }?.let { band ->
        val lp = band.layoutParams as? FrameLayout.LayoutParams
        if (lp != null && lp.height != 0) {
            lp.height = 0
            band.layoutParams = lp
        }
        ChatScreenHeader.hideEdge(band.parent as? View)
    }
    val coord = convCoordRef?.get()?.takeIf { it.rootView === window } ?: return
    if (coord.getTag(convClipTag) != null) clipConvCoordinator(coord, 0)
}

/** Panes zero-wide and one as tall as the float margin, so a gone toolbar does not shrink the holder and slide the chat up. */
private fun hushHeaderPanes(holder: ViewGroup) {
    var keep = -((holder.layoutParams as? ViewGroup.MarginLayoutParams)?.bottomMargin ?: 0)
    for (i in 0 until holder.childCount) {
        val g = holder.getChildAt(i) as? GlassView ?: continue
        val lp = g.layoutParams as? FrameLayout.LayoutParams ?: continue
        val h = keep.coerceAtLeast(0)
        val top = if (h > 0) 0 else lp.topMargin
        keep = 0
        if (lp.width != 0 || lp.height != h || lp.topMargin != top) {
            lp.width = 0
            lp.height = h
            lp.topMargin = top
            g.layoutParams = lp
        }
    }
}

private val videoNoteBackdropTag = tagKey("wathemer-video-note-backdrop")

/** The recorder's backdrop pane; on only while the recorder is on screen, so a closed one captures nothing. */
private class VideoNoteBackdrop(context: Context) : FrameLayout(context) {
    val pane = GlassView(context)

    init {
        addView(pane, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        pane.params.enabled = false
    }

    /** Pointed at what is behind the recorder now, never at what was behind it last time. */
    private fun refresh() {
        val root = parent as? ViewGroup ?: return
        // The pane starts at the root's top edge, over the root's own top padding.
        val lp = layoutParams as? FrameLayout.LayoutParams
        if (lp != null && lp.topMargin != -root.paddingTop) {
            lp.topMargin = -root.paddingTop
            layoutParams = lp
        }
        val source = ((root.parent as? View)?.parent as? ViewGroup)?.let { convListHost(it) }
        if (source != null && pane.backdrop !== source) pane.backdrop = source
        val under = wallpaperUnderlay(root)
        if (under.isNotEmpty() && pane.underlay != under) pane.underlay = under
    }

    fun turn(on: Boolean) {
        if (pane.params.enabled == on) return
        pane.params.enabled = on
        if (!on) return
        refresh()
        logOnce("video message backdrop on, over ${pane.backdrop?.javaClass?.simpleName ?: "the wallpaper alone"}")
        // A reopened recorder shows a fresh capture on its first frame, not the heartbeat's.
        pane.noteActivity()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        // Inside the framework's visibility dispatch: a throw here would take the screen down.
        runCatching { turn(isVisible) }.onFailure { logOnce("video message backdrop switch threw: $it") }
    }
}

/** WhatsApp's flat scrim over the recorder gives way to the chat behind it, blurred and darkened. */
internal fun armVideoNoteBackdrop(root: ViewGroup) {
    if (root !is FrameLayout) return
    var back = root.getTag(videoNoteBackdropTag) as? VideoNoteBackdrop
    if (back == null || back.parent !== root) {
        back = VideoNoteBackdrop(root.context)
        back.pane.params.apply {
            downsample = DOWNSAMPLE
            blurRadius = root.dp(BLUR_DP)
            // No bend, rim or highlight: every pixel is plateau, so the pane draws one flat colour over the blur.
            refractionEnabled = false
            bevelFraction = 0f
            bevelThickness = 1f
            cornerRadius = 0f
            rimEnabled = false
            edgeExpandLeft = 8f
            edgeExpandTop = 8f
            edgeExpandRight = 8f
            edgeExpandBottom = 8f
            // The chat is still while a message is recorded, so a slow heartbeat will do.
            idleIntervalMs = 1000L
            // Apple's dark menu fill in both styles: the one scrim with no colour cast.
            tintColor = IOS_MENU_FILL
            iosMenu()
        }
        val lp = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        // Over the root's own top padding too, or a strip of sharp chat shows under the status bar.
        lp.topMargin = -root.paddingTop
        root.addView(back, 0, lp)
        root.clipToPadding = false
        root.setTag(videoNoteBackdropTag, back)
        HookLog.hit("pane/videoNote")
    }
    // WhatsApp sets its scrim on every open; the forced clear fill turns each one transparent.
    clearBg(root, "video message scrim")
    back.turn(root.isShown)
}

/** True inside the video message recorder; the ids the composer shares with it are scoped by this. */
internal fun inVideoNote(v: View): Boolean {
    val rootId = v.resources.waId("push_to_video_root_view", v.context.packageName)
    return rootId != 0 && insideId(v, rootId, 6)
}

/** The conversation's own AbsListView: the row hooks' identity test and the collectors' row source. */
internal var convListRef: WeakReference<ViewGroup>? = null

/** Found structurally, child 0 is a zero-height clipper; never derive from an index you did not set. */
internal fun convListHost(parent: ViewGroup): ViewGroup? {
    for (i in 0 until parent.childCount) {
        val c = parent.getChildAt(i) as? ViewGroup ?: continue
        if (c.height <= 0) continue
        if (containsList(c, 0)) return c
    }
    return null
}

private fun containsList(v: View, depth: Int): Boolean {
    if (v is AbsListView ||
        v is ViewGroup && v.javaClass.name.contains("ConversationListView")
    ) {
        return true
    }
    if (depth >= 3 || v !is ViewGroup) return false
    for (i in 0 until v.childCount) {
        if (containsList(v.getChildAt(i) ?: continue, depth + 1)) return true
    }
    return false
}

/** Keyed by the owner view: each header piece, the search bar and the pinned strip keep their own pane; [ios] is iOS style's material, null for ours. */
internal fun pill(
    holder: ViewGroup, owner: View, l: Int, t: Int, r: Int, b: Int,
    source: View? = null, coordinatorFallback: Boolean = true, ios: IosRecipe? = null,
) {
    if (r <= l || b <= t) return
    // A holder inside the coordinator has to name its own source, or the capture would contain the pane.
    val src = source ?: if (coordinatorFallback) convCoordRef?.get() else null
    var glass = convPanes[owner]?.get()
    if (glass == null || glass.parent !== holder) {
        glass = GlassView(holder.context).apply {
            backdrop = src
            underlay = wallpaperUnderlay(holder)
            params.apply {
                downsample = DOWNSAMPLE
                blurRadius = holder.dp(BLUR_DP)
                refractionEnabled = true
                bevelFraction = BEVEL_FRACTION
                depthRatio = DEPTH_RATIO
                maxDisplacePx = holder.dp(DISPLACE_DP)
                fresnelStrength = 0.5f
                tintColor = glassTint(convPillAlpha())
            }
        }
        holder.addView(glass, 0, FrameLayout.LayoutParams(0, 0))
        convPanes[owner] = WeakReference(glass)
        HookLog.hit("pane/convCapsule")
    } else if (glass.backdrop == null && src != null) {
        // The coordinator, or the banner's list host, may have attached after the pill did.
        glass.backdrop = src
    }
    // Re-asserted: the band may arrive after the pill, and the split depends on whether it exists.
    glass.params.tintColor = glassTint(convPillAlpha())
    // Every pass too: a chat keeps its panes when WhatsApp turns light or dark.
    glass.params.ios = ios
    val lp = glass.layoutParams as? FrameLayout.LayoutParams ?: return
    if (lp.width != r - l || lp.height != b - t || lp.leftMargin != l || lp.topMargin != t) {
        lp.width = r - l
        lp.height = b - t
        lp.leftMargin = l
        lp.topMargin = t
        lp.gravity = Gravity.TOP or Gravity.START
        glass.layoutParams = lp
        glass.params.cornerRadius = (b - t) / 2f
        // One log line per distinct rect, so an off-centre pill can be checked against numbers.
        val name = runCatching { owner.resources.getResourceEntryName(owner.id) }
            .getOrNull() ?: owner.javaClass.simpleName
        XposedBridge.log(
            "[$TAG] pill $name owner=${owner.left},${owner.top}-${owner.right},${owner.bottom} " +
                "pad(${owner.paddingLeft},${owner.paddingRight}) -> pane $l,$t-$r,$b",
        )
    }
}

/** Sized to input_layout so the send button keeps its own circle; backdrop is a sibling, so the capture cannot recurse. */
internal fun syncConvFooter() {
    val footer = convFooterRef?.get() ?: return
    if (footer.width <= 0 || footer.height <= 0) return
    if (footer.getTag(convFloatTag) != null) liftConvFooter(footer)
    // The selection card stands where the compose row was, and WhatsApp only hides the row, never removes it.
    if (convSelectionCardShown) {
        collapseConvPanes(footer)
        return
    }
    val res = footer.resources
    val pkg = footer.context.packageName
    val inputId = res.waId("input_layout", pkg)
    val sendId = res.waId("conversation_entry_action_button", pkg)
    // ── No compose row where you cannot compose ────────────────────────────────────
    // These replace the compose row while input_layout stays VISIBLE; collapse by size, which the next sizing pass undoes.
    for (n in listOf(
        "read_only_chat_info_container",
        "composer_blocker",
        "voice_note_draft_layout_v2",
    )) {
        val id = res.waId(n, pkg)
        if (id == 0) continue
        val v = footer.rootView?.findViewById<View>(id) ?: continue
        if (v.isShown) {
            val draft = n == "voice_note_draft_layout_v2"
            // Each replacement keeps its own pane: zeroing it here for composePane to re-size below is two writers a pass.
            collapseConvPanes(footer, keep = v)
            if (!draft) syncNoticePane(footer, v)
            // The recorder's stock card was neutralised with the shell; give it back, sized to the layout, the footer is taller.
            if (draft && v.width > 0 && v.height > 0) {
                convRect.set(0, 0, v.width, v.height)
                footer.offsetDescendantRect(v, convRect)
                composePane(
                    footer, v,
                    convRect.left, convRect.top, convRect.right, convRect.bottom,
                    (footer.parent as? ViewGroup)?.let { p -> convListHost(p) },
                )
            }
            return
        }
    }

    val input = if (inputId != 0) footer.findViewById<View>(inputId) else null
    val send = if (sendId != 0) footer.findViewById<View>(sendId) else null
    // Same lookup as floatConvFooter, and for the same reason: index 0 is a zero-height clipper.
    val listHost = (footer.parent as? ViewGroup)?.let { convListHost(it) }

    // An ancestor going gone leaves both owners VISIBLE at their last size, so neither is presence.
    if (goneAbove(input, footer) && goneAbove(send, footer)) {
        collapseConvPanes(footer)
        return
    }
    ChatScreenInput.begin(footer, input)

    // Only owners this pass will not re-size: collapsing the live pair costs two layout passes per frame.
    if (convPanes.isNotEmpty()) {
        // parent === footer only: the header capsule shares this map and belongs to syncConvToolbar.
        val gone = ArrayList<View>()
        for ((owner, ref) in convPanes) {
            val glass = ref.get() ?: continue
            if (glass.parent !== footer) continue
            if (owner === input || owner === send || ChatScreenInput.keepsPane(owner)) continue
            // Departed, not merely unmeasured: a live owner reads zero-size on animation frames.
            if (!owner.isAttachedToWindow || owner.parent == null) {
                gone.add(owner)
                continue
            }
            // Still attached, so a layout is coming and a zeroed size will actually apply.
            val lp = glass.layoutParams
            if (lp != null && (lp.width != 0 || lp.height != 0)) {
                lp.width = 0
                lp.height = 0
                glass.layoutParams = lp
            }
        }
        for (o in gone) {
            convPanes.remove(o)?.get()?.let { g -> (g.parent as? ViewGroup)?.removeView(g) }
        }
    }

    if (input != null && input.width > 0) {
        clearBg(input, "input_layout")
        // The mic disc's own screen margin; the pill's left edge mirrors it or the corner clips.
        var sideFloor = 0
        if (send != null && send.width > 0) {
            val sr = Rect(0, 0, send.width, send.height)
            if (footer.offsetDescendantRect(send, sr)) {
                sideFloor = (footer.width - sr.right).coerceAtLeast(0)
            }
        }
        convRect.set(0, 0, input.width, input.height)
        footer.offsetDescendantRect(input, convRect)
        // Grown so the icons can breathe, clamped because the footer is a ClippingLayout and shaves the overflow.
        val pad = footer.dp(COMPOSE_PILL_PAD_DP).toInt()
        convPillRect.set(
            (convRect.left - pad).coerceAtLeast(sideFloor),
            (convRect.top - pad).coerceAtLeast(0),
            (convRect.right + pad).coerceAtMost(footer.width),
            (convRect.bottom + pad).coerceAtMost(footer.height),
        )
        // The round-buttons option cuts the pill down to the text field; the stock rect otherwise.
        ChatScreenInput.narrow(footer, convRect, convPillRect)
        composePane(footer, input, convPillRect.left, convPillRect.top, convPillRect.right, convPillRect.bottom, listHost)
    }
    if (send != null && send.width > 0) {
        convRect.set(0, 0, send.width, send.height)
        footer.offsetDescendantRect(send, convRect)
        val corner = ChatScreen.sendCorner(footer, convRect.height())
        composePane(footer, send, convRect.left, convRect.top, convRect.right, convRect.bottom, listHost, corner)
    }
    ChatScreenInput.sizePanes(footer, listHost)
}

/** The notice standing where the compose row was gets the compose pill's glass over the messages that pass behind it. */
private fun syncNoticePane(footer: ViewGroup, owner: View) {
    if (owner.width <= 0 || owner.height <= 0) return
    // The day theme's fill is white and no shell clearer reaches it, so the pane would sit behind a slab.
    clearBg(owner, "conversation read-only footer")
    convRect.set(0, 0, owner.width, owner.height)
    if (!footer.offsetDescendantRect(owner, convRect)) return
    val side = (CONV_PILL_INSET_DP * footer.resources.displayMetrics.density).toInt()
    val l = convRect.left + side
    val r = convRect.right - side
    var t = convRect.top
    var b = convRect.bottom
    val content = owner as? ViewGroup
    if (content != null) {
        // Only what is shown: the box also holds a divider and a minimum height, which would leave the text high in the pill.
        val rule = footer.dp(2f).toInt()
        var top = Int.MAX_VALUE
        var bottom = Int.MIN_VALUE
        for (i in 0 until content.childCount) {
            val c = content.getChildAt(i) ?: continue
            if (!c.isShown) continue
            if (c.height <= rule) {
                // A hairline would run past the pill's rounded ends.
                if (c !is ViewGroup && c.height > 0 && c.width >= owner.width / 2) clearBg(c, "conversation read-only footer divider")
                continue
            }
            convRect.set(0, 0, c.width, c.height)
            if (!footer.offsetDescendantRect(c, convRect)) continue
            top = minOf(top, convRect.top)
            bottom = maxOf(bottom, convRect.bottom)
        }
        if (bottom > top) {
            t = top
            b = bottom
        }
    }
    if (convPanes[owner]?.get() == null) logOnce("read-only footer pane $l,$t-$r,$b in ${footer.width}x${footer.height}")
    composePane(footer, owner, l, t, r, b, (footer.parent as? ViewGroup)?.let { p -> convListHost(p) })
}

/** The whole compose row rides one translation, so the pill, the send disc and their panes cannot separate. */
private fun liftConvFooter(footer: View): Int {
    val lift = footer.dp(COMPOSE_PILL_LIFT_DP)
    // Written only on a mismatch: this runs from a layout pass, and a transform write asks for a frame.
    if (footer.translationY != -lift) footer.translationY = -lift
    return lift.toInt()
}

/** GONE between an owner and the footer is the composer removed; INVISIBLE there is the open animation. */
internal fun goneAbove(v: View?, stop: View): Boolean {
    var p: View? = v ?: return true
    var hops = 0
    while (p != null && hops < 8) {
        if (p.visibility == View.GONE) return true
        if (p === stop) return false
        p = p.parent as? View
        hops++
    }
    return false
}

/** Zero-size, never hide: composePane re-sizes a zeroed pane and nothing restores a hidden one; the map also holds the header capsule. */
private fun collapseConvPanes(footer: ViewGroup, keep: View? = null) {
    val keepPane = keep?.let { convPanes[it]?.get() }
    for (ref in convPanes.values) {
        val glass = ref.get() ?: continue
        if (glass.parent !== footer || glass === keepPane) continue
        val lp = glass.layoutParams ?: continue
        if (lp.width != 0 || lp.height != 0) {
            lp.width = 0
            lp.height = 0
            glass.layoutParams = lp
        }
    }
}

/** [corner] is a radius in px for a shape other than the pill; negative keeps the pill's own. */
internal fun composePane(
    footer: ViewGroup,
    owner: View,
    l: Int,
    t: Int,
    r: Int,
    b: Int,
    backdropView: ViewGroup?,
    corner: Float = -1f,
) {
    if (r <= l || b <= t) return
    var glass = convPanes[owner]?.get()
    if (glass == null || glass.parent !== footer) {
        glass = GlassView(footer.context).apply {
            backdrop = backdropView
            underlay = wallpaperUnderlay(footer)
            params.composeRecipe(footer)
        }
        // Index 0, so WhatsApp's own icons and the text field keep painting on top of it.
        footer.addView(glass, 0, FrameLayout.LayoutParams(0, 0))
        convPanes[owner] = WeakReference(glass)
        HookLog.hit("pane/convCompose")
    } else if (glass.backdrop == null && backdropView != null) {
        glass.backdrop = backdropView
    }
    // Every pass, as the header's are: the chat outlives a switch between light and dark.
    glass.params.ios = iosGlassFor(footer)
    val lp = glass.layoutParams as? FrameLayout.LayoutParams ?: return
    if (lp.width != r - l || lp.height != b - t || lp.leftMargin != l || lp.topMargin != t) {
        lp.width = r - l
        lp.height = b - t
        lp.leftMargin = l
        lp.topMargin = t
        lp.gravity = Gravity.TOP or Gravity.START
        glass.layoutParams = lp
        glass.params.cornerRadius = composeRadius(footer, (b - t).toFloat(), corner)
    }
}

/** The compose panes' glass, the chat's and the edit screen's, from one recipe so the two read as one material. */
internal fun GlassParams.composeRecipe(host: View) {
    downsample = DOWNSAMPLE
    blurRadius = host.dp(BLUR_DP)
    refractionEnabled = true
    bevelFraction = BEVEL_FRACTION
    depthRatio = DEPTH_RATIO
    maxDisplacePx = host.dp(DISPLACE_DP)
    fresnelStrength = 0.5f
    tintColor = glassTint(TINT_ALPHA)
}

/** A compose pane's corner at height [h]: [corner] when given, else half the height capped, as half a two-row box sweeps across the quote's thumbnail. */
internal fun composeRadius(host: View, h: Float, corner: Float = -1f): Float =
    if (corner >= 0f) minOf(corner, h / 2f) else minOf(h / 2f, host.dp(COMPOSE_MAX_RADIUS_DP))

/** The compose row's glass for a glint: the pill's pane in slot 0, the send button's in slot 1; returns how many exist. */
internal fun composePanes(out: Array<GlassView?>): Int {
    out[0] = null
    out[1] = null
    val footer = convFooterRef?.get() ?: return 0
    val res = footer.resources
    val pkg = footer.context.packageName
    var found = 0
    for ((slot, name) in listOf("input_layout", "conversation_entry_action_button").withIndex()) {
        val id = res.waId(name, pkg)
        val owner = if (id != 0) footer.findViewById<View>(id) else null
        val pane = if (owner != null) convPanes[owner]?.get() else null
        if (pane != null) {
            out[slot] = pane
            found++
        }
    }
    return found
}

/** How far the compose pill is grown past `input_layout` so its icons are not flush. */
internal const val COMPOSE_PILL_PAD_DP = 5f

/** How far the compose row sits off the bottom edge, so the pill reads as floating rather than docked. */
private const val COMPOSE_PILL_LIFT_DP = 6f

/** Ceiling on the compose pill's corner radius: half the single-row height. */
private const val COMPOSE_MAX_RADIUS_DP = 24f
