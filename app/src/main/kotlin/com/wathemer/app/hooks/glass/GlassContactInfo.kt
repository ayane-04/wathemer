// Contact, group, business and newsletter info: the collapsing header's covering pane and the
// section cards. One pane stamps every card, because a background per card goes stale under scroll.
package com.wathemer.app.hooks.glass

import android.graphics.Outline
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.wathemer.app.glass.FrostDrawable
import com.wathemer.app.glass.GlassBubblePane
import com.wathemer.app.glass.GlassParams
import com.wathemer.app.glass.GlassView
import com.wathemer.app.glass.RectList
import com.wathemer.app.hooks.screens.InfoFullPhoto
import com.wathemer.app.hooks.screens.InfoPages
import de.robv.android.xposed.XposedBridge
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import kotlin.math.ceil
import kotlin.math.roundToInt

/** On a window's root: its info page's list, so a page never reads the one opened over it. */
private val infoListTag = tagKey("wathemer-info-list")

private fun infoListOf(v: View): ViewGroup? = (v.rootView.getTag(infoListTag) as? WeakReference<*>)?.get() as? ViewGroup

private val infoHeaderTag = tagKey("wathemer-info-header")

internal var infoCollapsingPhotoId = 0

internal var infoPictureId = 0

internal var infoPhotoOverlayId = 0

internal var infoTopShadeId = 0

internal var infoBottomShadeId = 0

internal var infoTitleId = 0

internal var infoSubtitleId = 0

internal var infoGroupTitleId = 0

internal var infoGroupSubtitleId = 0

private val infoGhostAt = IntArray(2)

private val infoGhostTag = tagKey("wathemer-info-ghost")

/** Clear the header's black band (picture + photo_overlay); re-asserted every layout, one clear is undone by the first scroll. */
internal fun infoHeaderGlass(header: View) {
    val holder = header as? ViewGroup ?: return
    // The header id is shared with the home screen; the collapsing photo marks this one as an info screen.
    if (infoCollapsingPhotoId == 0 || holder.findViewById<View>(infoCollapsingPhotoId) == null) return
    val hideBand = Runnable {
        for (id in intArrayOf(infoPictureId, infoPhotoOverlayId)) {
            if (id == 0) continue
            val v = holder.findViewById<View>(id) ?: continue
            if (v.visibility != View.INVISIBLE) v.visibility = View.INVISIBLE
        }
        hideShade(holder, infoTopShadeId)
        hideShade(holder, infoBottomShadeId)
    }
    val sync = Runnable {
        hideBand.run()
        runCatching { syncInfoFade(holder) }
        if (IOS_STYLE) runCatching { syncInfoHeaderButtons(holder) }.onFailure { logOnce("info header buttons threw: $it") }
    }
    sync.run()
    if (holder.getTag(infoHeaderTag) == null) {
        holder.setTag(infoHeaderTag, true)
        holder.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> sync.run() }
        logOnce("info header band cleared")
    }
}

/** The cover's shades darken the header but not the strip above it, a step across the glass; hidden by alpha, as WhatsApp sets the bottom one's visibility with each cover. */
private fun hideShade(header: ViewGroup, id: Int) {
    if (id == 0) return
    val v = header.findViewById<View>(id) ?: return
    if (v.alpha != 0f) v.alpha = 0f
}

internal var infoSubjectId = 0

internal var infoShortcutsInflowId = 0

/** Room kept between Back's circle and the collapsed photo's frame; the visible circle sits a little inside it. */
private const val INFO_PHOTO_GAP_DP = 4.5f

/** WhatsApp's own Back slot, where its collapsed header starts the photo. */
private const val INFO_BACK_SLOT_DP = 48f

/** The bar's Back and actions sync only when one of these moved; the header lays out on every scroll step. */
private val infoButtonsSigTag = tagKey("wathemer-info-buttons-sig")

/** iOS style's Back circle and actions capsule on the info header. */
private fun syncInfoHeaderButtons(header: ViewGroup) {
    val host = header as? FrameLayout ?: return
    val toolbar = (0 until host.childCount).map { host.getChildAt(it) }
        .firstOrNull { it is ViewGroup && it !is GlassView && it.javaClass.name.contains("Toolbar") } as? ViewGroup ?: return
    var sig = toolbar.width * 31L + toolbar.height + toolbar.top * 961L + host.width * 29791L + if (toolbar.isShown) 1 else 0
    for (i in 0 until toolbar.childCount) {
        val c = toolbar.getChildAt(i) ?: continue
        sig = sig * 31 + c.left + c.width * 7L + c.visibility
        if (c is ViewGroup) sig = sig * 31 + c.childCount
    }
    val list = infoListOf(host)
    sig = sig * 31 + System.identityHashCode(list)
    if (toolbar.getTag(infoButtonsSigTag) == sig) return
    toolbar.setTag(infoButtonsSigTag, sig)
    val subject = if (infoSubjectId != 0) host.findViewById<View>(infoSubjectId)?.takeIf { it.parent === host } else null
    // Under both the bar's icons and the photo and name; contact info stacks its bar first, group info its photo.
    val below = if (subject != null && host.indexOfChild(subject) < host.indexOfChild(toolbar)) subject else toolbar
    syncHeaderButtons(host, toolbar, list, below = below)
}

private val shortcutsArmedTag = tagKey("wathemer-shortcuts-armed")

private val shortcutsPillTag = tagKey("wathemer-shortcuts-pill")

/** How far the pill runs past the tabs, so the selected tab's underline keeps to its flat bottom. */
private const val SHORTCUTS_PILL_PAD_DP = 12f

/** The hairline between the tabs stops this far short of the pill's top and bottom. */
private const val SHORTCUTS_SEPARATOR_INSET_DP = 12f

private const val SEPARATOR_DARK = 0x33FFFFFF

private const val SEPARATOR_LIGHT = 0x24000000

private class ShortcutsPill(val frost: FrostDrawable, var insets: IntArray)

/** Group info's Members and Settings tabs: a glass pill behind the pair and a hairline between them; [live] for the bar pinned over the scrolling rows. */
internal fun shortcutsBarPill(bar: View, live: Boolean) {
    val tabs = bar as? ViewGroup ?: return
    if (tabs.getTag(shortcutsArmedTag) == null) {
        tabs.setTag(shortcutsArmedTag, true)
        val sync = Runnable { runCatching { syncShortcutsPill(tabs, live) }.onFailure { logOnce("shortcuts pill threw: $it") } }
        if (live) {
            // On the parent too: the bar goes GONE as the header opens, which lays out the parent but not the bar.
            (tabs.parent as? View)?.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> sync.run() }
        } else {
            watchFrostPosition(tabs)
        }
        tabs.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> sync.run() }
    }
    runCatching { syncShortcutsPill(tabs, live) }
}

private fun syncShortcutsPill(tabs: ViewGroup, live: Boolean) {
    val strip = tabs.getChildAt(0) as? LinearLayout ?: return
    val d = tabs.resources.displayMetrics.density
    if (strip.showDividers != LinearLayout.SHOW_DIVIDER_MIDDLE) {
        strip.dividerDrawable = GradientDrawable().apply {
            setColor(if (isNight(tabs)) SEPARATOR_DARK else SEPARATOR_LIGHT)
            setSize(maxOf(1, d.roundToInt()), 1)
        }
        strip.showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
        strip.dividerPadding = (SHORTCUTS_SEPARATOR_INSET_DP * d).toInt()
    }
    if (live) clearBg(tabs, "group info shortcuts")
    if (tabs.width <= 0 || tabs.height <= 0) {
        if (live) syncShortcutsPane(tabs, 0, 0)
        return
    }
    var l = Int.MAX_VALUE
    var r = Int.MIN_VALUE
    for (i in 0 until strip.childCount) {
        val t = strip.getChildAt(i) ?: continue
        if (t.visibility != View.VISIBLE || t.width <= 0) continue
        // The bar scrolls its strip; its background does not.
        l = minOf(l, strip.left + t.left - tabs.scrollX)
        r = maxOf(r, strip.left + t.right - tabs.scrollX)
    }
    if (r <= l) return
    val pad = (SHORTCUTS_PILL_PAD_DP * d).toInt()
    val pl = (l - pad).coerceAtLeast(0)
    val pr = (r + pad).coerceAtMost(tabs.width)
    if (live) {
        syncShortcutsPane(tabs, pl, pr)
        return
    }
    val insets = intArrayOf(pl, 0, tabs.width - pr, 0)
    var pill = tabs.getTag(shortcutsPillTag) as? ShortcutsPill
    if (pill == null) {
        pill = ShortcutsPill(
            FrostDrawable(
                tabs, { host -> wallpaperRecordOf(host) }, tabs.height / 2f, glassTint(CHIP_ALPHA),
                strokeWidth = tabs.dp(1f), strokeColor = glassTint(CHIP_RIM_ALPHA),
                ignorePadding = true,
            ),
            IntArray(4),
        )
        tabs.setTag(shortcutsPillTag, pill)
    }
    pill.frost.setRadius(tabs.height / 2f)
    val cur = tabs.background
    if (!pill.insets.contentEquals(insets) || cur !is InsetDrawable || cur.drawable !== pill.frost) {
        pill.insets = insets
        forceBg(tabs, NoPadInset(pill.frost, insets[0], insets[1], insets[2], insets[3]), "group info shortcuts")
    }
}

private val shortcutsPaneTag = tagKey("wathemer-shortcuts-pane")

/** The pinned bar's pill as live glass beside it, blurring the rows that slide under it; [l] to [r] in the bar's pixels, empty when hidden. */
private fun syncShortcutsPane(tabs: ViewGroup, l: Int, r: Int) {
    val host = tabs.parent as? FrameLayout ?: return
    var pane = (tabs.getTag(shortcutsPaneTag) as? WeakReference<*>)?.get() as? GlassView
    val shown = tabs.isShown && r > l && tabs.height > 0
    if (pane == null || pane.parent !== host) {
        if (!shown) return
        pane = GlassView(host.context).apply {
            underlay = wallpaperUnderlayOf(host)
            params.apply {
                downsample = DOWNSAMPLE
                blurRadius = host.dp(BLUR_DP)
                refractionEnabled = true
                bevelFraction = BEVEL_FRACTION
                depthRatio = DEPTH_RATIO
                maxDisplacePx = host.dp(DISPLACE_DP)
                fresnelStrength = 0.5f
                tintColor = glassTintColor
            }
        }
        // Just under the bar, over the list: the rows pass beneath it.
        host.addView(pane, host.indexOfChild(tabs).coerceAtLeast(0), FrameLayout.LayoutParams(0, 0))
        tabs.setTag(shortcutsPaneTag, WeakReference(pane))
        XposedBridge.log("[$TAG] group info pinned tabs pill inserted")
    }
    val vis = if (shown) View.VISIBLE else View.GONE
    if (pane.visibility != vis) pane.visibility = vis
    if (!shown) return
    infoListOf(host)?.let { if (pane.backdrop !== it) pane.backdrop = it }
    pane.params.ios = iosGlassFor(host)
    val lp = pane.layoutParams as? FrameLayout.LayoutParams ?: return
    val ml = tabs.left + l - host.paddingLeft
    val mt = tabs.top - host.paddingTop
    if (lp.width != r - l || lp.height != tabs.height || lp.leftMargin != ml || lp.topMargin != mt) {
        lp.width = r - l
        lp.height = tabs.height
        lp.leftMargin = ml
        lp.topMargin = mt
        lp.gravity = Gravity.TOP or Gravity.LEFT
        pane.layoutParams = lp
        pane.params.cornerRadius = tabs.height / 2f
    }
}

private val quickButtonsTag = tagKey("wathemer-quick-contact-buttons")

/** The quick contact popup's buttons on one glass pill under the photo, a hairline between each, as Group info's tabs have it. */
internal fun quickContactPill(row: LinearLayout) {
    if (row.getTag(quickButtonsTag) != null) return
    row.setTag(quickButtonsTag, true)
    val d = row.resources.displayMetrics.density
    // Room under the photo, which the pill would otherwise touch.
    (row.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
        val gap = (CARD_GAP_DP * d).toInt()
        if (lp.topMargin < gap) {
            lp.topMargin = gap
            row.layoutParams = lp
        }
    }
    row.dividerDrawable = GradientDrawable().apply {
        setColor(if (isNight(row)) SEPARATOR_DARK else SEPARATOR_LIGHT)
        setSize(maxOf(1, d.roundToInt()), 1)
    }
    row.showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
    row.dividerPadding = (SHORTCUTS_SEPARATOR_INSET_DP * d).toInt()
    // The popup sits on the wallpaper, so the pill is the wallpaper's own glass.
    val frost = FrostDrawable(
        row, { host -> wallpaperRecordOf(host) }, row.height / 2f, glassTint(CHIP_ALPHA),
        strokeWidth = row.dp(1f), strokeColor = glassTint(CHIP_RIM_ALPHA),
        ignorePadding = true,
    )
    row.addOnLayoutChangeListener { _, _, t, _, b, _, _, _, _ -> if (b > t) frost.setRadius((b - t) / 2f) }
    watchFrostPosition(row)
    forceBg(row, frost, "quick contact buttons")
    XposedBridge.log("[$TAG] quick contact buttons on one pill")
}

/** On the header: its covering pane, so a page returned to finds its own instead of building another. */
private val infoTopPaneTag = tagKey("wathemer-info-top-pane")

private val infoTopAt = IntArray(2)

/** Expanded height per header, weakly keyed: the info screens share the id at different heights, and one shared max skews the shorter ones' collapse. */
private val infoHeaderMaxH = WeakHashMap<View, Int>()

/** Stronger than a reading surface: this panel exists to bury what slides under it. */
private const val INFO_FADE_BLUR_BOOST = 1.8f

/** Collapse-driven blur band; its expanded height is learned from layout. */
private fun syncInfoFade(header: ViewGroup) {
    val h = header.height
    if (h <= 0) return
    val maxH = maxOf(infoHeaderMaxH[header] ?: 0, h)
    infoHeaderMaxH[header] = maxH
    val at = IntArray(2)
    header.getLocationOnScreen(at)

    // Full photo's exact open height, which a learned maximum outlives once the photo leaves or the phone turns.
    val open = InfoFullPhoto.openHeight(header).takeIf { it > 0 } ?: maxH
    // How far through the collapse we are: 0 at rest, 1 once the bar has finished shrinking.
    val progress = ((open - h).toFloat() /
        (open - header.dp(56f)).coerceAtLeast(1f)).coerceIn(0f, 1f)
    syncInfoTopPane(header, progress)
    if (InfoPages.backdrop) runCatching { InfoPages.syncBackdrop(header, progress) }.onFailure { logOnce("info photo backdrop threw: $it") }
    // Back and the menu take their glass with the collapsed bar's, never over the open header.
    if (IOS_STYLE) {
        for (i in 0 until header.childCount) {
            val c = header.getChildAt(i)
            if (c is ViewGroup && c !is GlassView && c.javaClass.name.contains("Toolbar")) {
                fadeHeaderButtons(c, progress)
                runCatching { slideInfoSubject(header, c, progress) }.onFailure { logOnce("info subject slide threw: $it") }
            }
        }
    }

    // Fade the names out across the panel's bottom edge; alpha is only written while they cross it, so WhatsApp's crossfade survives.
    run {
        val lineY = (at[1] + h).toFloat()
        for (id in intArrayOf(infoTitleId, infoSubtitleId, infoGroupTitleId, infoGroupSubtitleId)) {
            if (id == 0) continue
            val v = header.rootView?.findViewById<View>(id) ?: continue
            if (v.height <= 0) continue
            v.getLocationOnScreen(infoGhostAt)
            val w = ((infoGhostAt[1] + v.height - lineY) / v.height).coerceIn(0f, 1f)
            if (w < 1f) {
                v.setTag(infoGhostTag, true)
                if (v.alpha != w) v.alpha = w
            } else if (v.getTag(infoGhostTag) != null) {
                v.setTag(infoGhostTag, null)
                v.alpha = 1f
            }
        }
    }
}

/** The photo and name slide in as the header collapses so they clear Back's circle; the open header stays centred. */
private fun slideInfoSubject(header: ViewGroup, toolbar: ViewGroup, progress: Float) {
    var subject: ViewGroup? = null
    for (i in 0 until header.childCount) {
        val c = header.getChildAt(i) ?: continue
        if (infoSubjectId != 0 && c.id == infoSubjectId && c is ViewGroup) {
            subject = c
            break
        }
    }
    if (subject == null) return
    val reach = headerBackReach(toolbar)
    // Capped like Back's own shift, so a bad reading cannot fling the photo across the bar.
    val clear = if (reach > 0) (reach + header.dp(INFO_PHOTO_GAP_DP) - header.dp(INFO_BACK_SLOT_DP)).coerceIn(0f, header.dp(IOS_BACK_SHIFT_MAX_DP)) else 0f
    // Squared like WhatsApp's own start padding, so the name lands with the collapse.
    val move = (clear * progress * progress).roundToInt()
    val slide = (if (subject.layoutDirection == View.LAYOUT_DIRECTION_RTL) -move else move).toFloat()
    for (i in 0 until subject.childCount) {
        val c = subject.getChildAt(i) ?: continue
        if (infoCollapsingPhotoId != 0 && c.id == infoCollapsingPhotoId) {
            if (c.translationX != slide) {
                c.translationX = slide
                logOnce("info photo and name slide in with the collapse")
            }
        } else if (c is LinearLayout) {
            // A start margin on the name's row keeps its far end put, so a long name never runs under the actions.
            val lp = c.layoutParams as? ViewGroup.MarginLayoutParams ?: continue
            if (lp.marginStart != move) {
                lp.marginStart = move
                c.layoutParams = lp
            }
        }
    }
}

/** The covering pane at index 0 of header: over the list's content, under the bar's children, and header is the only host that stacks. */
private fun syncInfoTopPane(header: ViewGroup, progress: Float) {
    if (header.width <= 0 || header.height <= 0) return
    // Runs up over the status bar so it is the only pane in the region; two panes cannot seam at a join.
    header.getLocationOnScreen(infoTopAt)
    val lift = infoTopAt[1]
    // Unclip all the way up: the clip that matters sits several ancestors above header, and stopping short reads as an ignored margin.
    var anc: ViewGroup? = header
    var hops = 0
    while (anc != null && hops < 12) {
        if (anc.clipChildren) {
            anc.clipChildren = false
            logOnce("info pane: unclipped ${anc.javaClass.simpleName}")
        }
        if (anc.clipToPadding) anc.clipToPadding = false
        anc = anc.parent as? ViewGroup
        hops++
    }
    var pane = (header.getTag(infoTopPaneTag) as? WeakReference<*>)?.get() as? GlassView
    if (pane == null || pane.parent !== header) {
        pane = GlassView(header.context).apply {
            backdrop = infoListOf(header)
            underlay = wallpaperUnderlay(header)
            params.apply {
                downsample = DOWNSAMPLE
                blurRadius = header.dp(BLUR_DP * INFO_FADE_BLUR_BOOST)
                refractionEnabled = true
                bevelFraction = 0f
                bevelThickness = 1f
                depthRatio = DEPTH_RATIO
                maxDisplacePx = header.dp(DISPLACE_DP)
                fresnelStrength = 0.5f
                cornerRadius = 0f
                // Full-bleed header panel, same rule as the bands.
                rimEnabled = false
                tintColor = glassTintColor
            }
            setMaterialize(0f)
        }
        header.addView(
            pane, 0,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, 0),
        )
        header.setTag(infoTopPaneTag, WeakReference(pane))
        XposedBridge.log("[$TAG] info top pane inserted (lift=$lift)")
    }
    // Re-point the backdrop every sync, not only when null: after a revisit it is stale, not null, and a stale backdrop blurs nothing.
    infoListOf(header)?.let { list -> if (pane.backdrop !== list) pane.backdrop = list }
    val want = header.height + lift
    val lp = pane.layoutParams as? FrameLayout.LayoutParams
    if (lp != null && (lp.height != want || lp.topMargin != -lift)) {
        lp.height = want
        lp.topMargin = -lift
        pane.layoutParams = lp
    }
    // The scroll scrubs the material itself, not an alpha over it: the glass thickens as the bar collapses.
    pane.setMaterialize(progress)
}

private val infoCardGlassTag = tagKey("wathemer-info-card-glass")

private val infoCardStackTag = tagKey("wathemer-info-card-stack")

private val infoCardClipTag = tagKey("wathemer-info-card-clip")

private val infoCardAt = IntArray(2)

internal var infoHeaderPlaceholderId = 0

internal var infoParticipantsId = 0

internal var infoMemberSheetId = 0

private var infoTailSeed = Float.NaN

private var infoTailSeedBottom = 0f

private var infoTailSeedL = 0f

private var infoTailSeedR = 0f

/** Half the gap between two stacked cards, applied at the top and bottom of each. */
internal const val INFO_CARD_GAP_DP = 5f

private const val INFO_CARD_RADIUS_DP = 22f

/** Hosted by a canStack walk above the list; the trailing list items get their own card in [collectInfoCardRects]. */
internal fun infoCardGlass(card: View) {
    val stack = card.parent as? ViewGroup ?: return
    // The list, not the stack: the trailing action rows are separate list items that only attach on scroll.
    val list = stack.parent as? ViewGroup ?: return
    // Held for the header's covering pane, which blurs this list: the cards pass under that bar, not the wallpaper.
    card.rootView.setTag(infoListTag, WeakReference(list))
    // Tag the stack before any early return, on every attach: an untagged rebuilt stack unions into one page-wide slab.
    stack.setTag(infoCardStackTag, true)
    if (list.getTag(infoCardGlassTag) != null) return
    // Tag before the post: isAttachedToWindow is still false in our attach callback, and an untagged second attach queues a second pane.
    list.setTag(infoCardGlassTag, true)
    list.post {
        runCatching { insertInfoCardPane(list) }
            .onFailure { XposedBridge.log("[$TAG] insertInfoCardPane threw: $it") }
    }
}

private fun insertInfoCardPane(stack: ViewGroup) {
    var host = stack.parent as? ViewGroup
    while (host != null && !canStack(host)) host = host.parent as? ViewGroup
    if (host == null) {
        logOnce("info cards: no stacking ancestor above the card stack")
        return
    }
    val d = stack.resources.displayMetrics.density
    val pane = GlassBubblePane(host.context).apply {
        params = GlassParams(d).apply {
            blurRadius = stack.dp(BLUR_DP)
            cornerRadius = stack.dp(INFO_CARD_RADIUS_DP)
            refractionEnabled = true
            bevelFraction = BEVEL_FRACTION
            depthRatio = DEPTH_RATIO
            maxDisplacePx = stack.dp(DISPLACE_DP)
            fresnelStrength = 0.5f
            tintColor = glassTintColor
            ios = iosGlassFor(stack)
        }
        tint = { glassTintColor }
        // Through this window's Activity; home's decor is the wrong screen here.
        backdrop = { bubbleBackdrop(stack) }
        placement = { bubblePlacement(stack) }
        dim = { 0f }
        rimColor = glassTint(BUBBLE_RIM_ALPHA)
        rimWidth = d
        collect = { out -> collectInfoCardRects(stack, out) }
        onGeometryChanged = { markWallpaperGeometryDirty() }
    }
    host.addView(
        pane, 0,
        FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
        ),
    )
    XposedBridge.log("[$TAG] info card glass inserted into ${host.javaClass.simpleName}")
}

private val memberPaneTag = tagKey("wathemer-member-pane")

/** The card's rect on the sides and bottom; the top runs off the view so the search capsule is never cut. */
private class MemberCardClip(
    private val insetX: Int,
    private val insetY: Int,
    private val radius: Float,
) : ViewOutlineProvider() {
    override fun getOutline(view: View, outline: Outline) {
        outline.setRoundRect(insetX, -view.height, view.width - insetX, view.height - insetY, radius)
    }
}

/** Clips everything the sheet draws to its card, or rows show in the gap the card keeps above the keyboard and the screen edge. */
private fun clipMemberCard(container: View) {
    // On the container, which never moves: WhatsApp slides the list in and out, and a clip on the list would slide with it.
    container.outlineProvider = MemberCardClip(
        container.dp(CARD_INSET_DP).toInt(),
        ceil(container.dp(INFO_CARD_GAP_DP)).toInt(),
        container.dp(INFO_CARD_RADIUS_DP),
    )
    container.clipToOutline = true
}

/** Inserted between the page and the sheet, the only layer that works; live over the page, the sheet resolved by id every frame. */
internal fun memberSheetPane(sheet: View) {
    val container = sheet.parent as? ViewGroup ?: return
    val host = container.parent as? ViewGroup ?: return
    if (!canStack(host)) {
        logOnce("member pane: ${host.javaClass.simpleName} does not stack")
        return
    }
    if (host.getTag(memberPaneTag) != null) return
    host.setTag(memberPaneTag, true)
    clipMemberCard(container)
    host.post {
        runCatching {
            val d = host.resources.displayMetrics.density
            TrackingPane(
                host, container, "member search",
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
                rect = { out -> memberSheetRect(host, out) },
                // The page it slides over, which the header's band captures as well.
                backdrop = { infoListOf(host) },
                radius = { d * INFO_CARD_RADIUS_DP },
            )
        }.onFailure { XposedBridge.log("[$TAG] member pane insert threw: $it") }
    }
}

private fun memberSheetRect(host: ViewGroup, out: RectF): Boolean {
    if (!host.hasWindowFocus()) return false
    if (infoMemberSheetId == 0) return false
    val sheet = host.rootView?.findViewById<View>(infoMemberSheetId) ?: return false
    if (!sheet.isShown || sheet.height <= 0 || sheet.width <= 0) return false
    val insetX = host.dp(CARD_INSET_DP)
    val insetY = host.dp(INFO_CARD_GAP_DP)
    sheet.getLocationOnScreen(infoCardAt)
    out.set(
        infoCardAt[0] + insetX,
        infoCardAt[1] + insetY,
        infoCardAt[0] + sheet.width - insetX,
        infoCardAt[1] + sheet.height - insetY,
    )
    return true
}

/** One rect per section card: header_placeholder merges into the card below, trailing action rows union into one; nothing is keyed on which cards exist. */
private fun collectInfoCardRects(list: ViewGroup, out: RectList) {
    // Draw nothing without window focus: the contact popup is a second window, and lit glass burns straight through its scrim.
    if (!list.hasWindowFocus()) return
    val insetX = list.dp(CARD_INSET_DP)
    val insetY = list.dp(INFO_CARD_GAP_DP)
    var tailL = 0f
    var tailR = 0f
    var tailTop = Float.NaN
    var tailBottom = Float.NaN
    for (i in 0 until list.childCount) {
        val child = list.getChildAt(i) ?: continue
        if (!child.isShown || child.height <= 0 || child.width <= 0) continue
        if (child.getTag(infoCardStackTag) != null) {
            collectStackCards(child as? ViewGroup ?: continue, out, insetX, insetY)
            // Take the participants seed this frame, not the next: a frame late trails the fling.
            if (!infoTailSeed.isNaN()) {
                tailTop = infoTailSeed
                tailBottom = infoTailSeedBottom
                tailL = infoTailSeedL
                tailR = infoTailSeedR
                infoTailSeed = Float.NaN
            }
            continue
        }
        child.getLocationOnScreen(infoCardAt)
        if (tailTop.isNaN()) {
            tailTop = infoCardAt[1] + insetY
            tailL = infoCardAt[0] + insetX
            tailR = infoCardAt[0] + child.width - insetX
        }
        tailBottom = (infoCardAt[1] + child.height - insetY)
    }
    if (!tailTop.isNaN() && tailBottom > tailTop) out.add(tailL, tailTop, tailR, tailBottom)
}

/** A block whose visible content is nothing taller than a hairline is a divider; a card there is a floating sliver. */
private fun isHairlineOnly(v: View): Boolean {
    val g = v as? ViewGroup ?: return false
    val lim = g.dp(2f)
    for (i in 0 until g.childCount) {
        val c = g.getChildAt(i) ?: continue
        if (!c.isShown || c.width <= 0 || c.height <= 0) continue
        if (c.height > lim) return false
    }
    return true
}

private fun collectStackCards(stack: ViewGroup, out: RectList, insetX: Float, insetY: Float) {
    var mergedTop = Float.NaN
    for (i in 0 until stack.childCount) {
        val card = stack.getChildAt(i) ?: continue
        if (!card.isShown || card.height <= 0 || card.width <= 0) continue
        // An id-less container is a wrapper, not a card: group info nests cards a level deeper, so descend through it.
        if (card.id == View.NO_ID && card is ViewGroup && card.childCount > 0) {
            collectStackCards(card, out, insetX, insetY)
            continue
        }
        // The shortcuts gap is one of these.
        if (isHairlineOnly(card)) continue
        // The Members and Settings bar wears its own pill; a card round it would be a second panel.
        if (infoShortcutsInflowId != 0 && card.id == infoShortcutsInflowId) continue
        card.getLocationOnScreen(infoCardAt)
        // The participants block reads as one panel: from this card down, everything joins the tail union.
        if (infoParticipantsId != 0 && card.id == infoParticipantsId) {
            infoTailSeed = infoCardAt[1] + insetY
            infoTailSeedL = infoCardAt[0] + insetX
            infoTailSeedR = infoCardAt[0] + card.width - insetX
            // Bound the tail by its visible children, not the stack, which is the whole page; an oversize tail shows through the contact popup.
            var bottom = infoCardAt[1] + card.height
            for (j in i + 1 until stack.childCount) {
                val rest = stack.getChildAt(j) ?: continue
                if (!rest.isShown || rest.height <= 0 || rest.width <= 0) continue
                rest.getLocationOnScreen(infoCardAt)
                val b = infoCardAt[1] + rest.height
                if (b > bottom) bottom = b
            }
            infoTailSeedBottom = bottom - insetY
            return
        }
        if (infoHeaderPlaceholderId != 0 && card.id == infoHeaderPlaceholderId) {
            // The avatar and its name share the next card; under Full photo that card starts at the photo's foot, in the room below it.
            val foot = InfoFullPhoto.photoFoot(card)
            mergedTop = if (foot < 0) infoCardAt[1] + insetY else infoCardAt[1] + foot + insetY
            continue
        }
        val top = if (mergedTop.isNaN()) infoCardAt[1] + insetY else mergedTop
        mergedTop = Float.NaN
        roundToPane(card, insetX, insetY, top - infoCardAt[1])
        out.add(
            infoCardAt[0] + insetX,
            top,
            infoCardAt[0] + card.width - insetX,
            infoCardAt[1] + card.height - insetY,
        )
    }
}

/** Clip the card to the pane's rect so edge-to-edge content like the media strip cannot overhang it; [top] is the rect's top in the card's pixels. */
private fun roundToPane(card: View, insetX: Float, insetY: Float, top: Float) {
    val t = top.toInt()
    val want = card.getTag(infoCardClipTag) as? PaneRound
    if (want == null) {
        val p = PaneRound(insetX, insetY, card.dp(INFO_CARD_RADIUS_DP))
        p.needsRebuild(card.width, card.height, t)
        card.setTag(infoCardClipTag, p)
        card.outlineProvider = p
        card.clipToOutline = true
        card.invalidateOutline()
        return
    }
    // Runs every frame; the invalidate must stay gated on a change or it self-sustains a redraw loop.
    if (want.needsRebuild(card.width, card.height, t)) card.invalidateOutline()
}
