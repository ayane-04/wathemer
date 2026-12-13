// Toolbars: the action-icon pane, the drilled-in screens' capsule and Back pill, the big titles, the nav count badge, and
// the guard that hides a toolbar bleeding through a selection bar.
package com.wathemer.app.hooks.glass

import android.app.Application
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.text.TextPaint
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewParent
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.wathemer.app.glass.GlassView
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.WaeCompat
import com.wathemer.app.hooks.WaIds
import com.wathemer.app.hooks.waId
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.roundToInt

internal var altToolbarRef: WeakReference<ViewGroup>? = null

private var altToolbarGlassRef: WeakReference<GlassView>? = null

/** The toolbar itself when the holder is not its wrapper; a single ref is safe, these screens never coexist. */
internal var altBarRef: WeakReference<ViewGroup>? = null

internal val altToolbarTag = tagKey("wathemer-alt-toolbar")

private val altRect = Rect()

/** The info headers' end padding, so iOS style's menu circle ends where theirs does. */
private const val ALT_IOS_END_PAD_DP = 8f

/** One pane behind a drilled-in toolbar's actions, unioned from the action container only: Back is an ImageButton too and would stretch it full width. */
internal fun syncAltToolbarGlass() {
    val holder = altToolbarRef?.get() ?: return
    if (holder.width <= 0 || holder.height <= 0) return

    // The folder header's capsule already covers this whole bar, and it is the one that lines up with the card.
    if (folderCapsuleOwns(holder)) {
        altToolbarGlassRef?.get()?.let { if (it.visibility != View.GONE) it.visibility = View.GONE }
        altLeadingGlassRef?.get()?.let { if (it.visibility != View.GONE) it.visibility = View.GONE }
        return
    }

    // Use the named toolbar when given: the two-deep scan only holds when the holder is the toolbar's wrapper.
    var actions: ViewGroup? = null
    val explicitBar = altBarRef?.get()
    if (explicitBar != null) {
        // ActionMenuView by class first: the title container is also a populated ViewGroup and would otherwise take the pane.
        for (j in 0 until explicitBar.childCount) {
            val c = explicitBar.getChildAt(j) as? ViewGroup ?: continue
            if (c.javaClass.name.contains("ActionMenuView")) actions = c
        }
        if (actions == null) {
            for (j in 0 until explicitBar.childCount) {
                val c = explicitBar.getChildAt(j) as? ViewGroup ?: continue
                if (c.childCount > 0 && c.isShown) actions = c
            }
        }
    } else {
        // ActionMenuView by class first, as the named-bar path does: a search bar is a populated shown group too.
        forEachActionCandidate(holder) { c ->
            if (c.javaClass.name.contains("ActionMenuView")) actions = c
        }
        if (actions == null) {
            forEachActionCandidate(holder) { c ->
                if (c.childCount > 0 && !holdsSearchView(c)) actions = c
            }
        }
    }
    val group = actions ?: return

    // Asymmetric on purpose: the trailing pane grows by ALT_PANE_PAD_DP and the Back pill does not, yet both must land on the card's inset.
    val bar = group.parent as? ViewGroup ?: return
    val padStart = holder.dp(CARD_INSET_DP).toInt()
    val padEnd = holder.dp(if (IOS_STYLE) ALT_IOS_END_PAD_DP else CARD_INSET_DP + ALT_PANE_PAD_DP).toInt()
    if (bar.paddingStart != padStart || bar.paddingEnd != padEnd) {
        bar.setPaddingRelative(padStart, bar.paddingTop, padEnd, bar.paddingBottom)
    }

    // Scale the glyphs only, layout bounds keep the touch targets; scoped to bar or the community photo would shrink too.
    for (j in 0 until bar.childCount) {
        val c = bar.getChildAt(j) ?: continue
        if (c is ViewGroup) {
            for (k in 0 until c.childCount) shrinkGlyph(c.getChildAt(k))
        } else {
            shrinkGlyph(c)
        }
    }

    var l = Int.MAX_VALUE; var t = Int.MAX_VALUE
    var r = Int.MIN_VALUE; var b = Int.MIN_VALUE
    var n = 0
    for (i in 0 until group.childCount) {
        val a = group.getChildAt(i) ?: continue
        // isShown, not visibility: the bleed guard hides the Toolbar while its ActionMenuView stays VISIBLE inside it.
        if (a.width <= 0 || a.height <= 0 || !a.isShown) continue
        val rect = altRect
        rect.set(0, 0, a.width, a.height)
        if (!holder.offsetDescendantRect(a, rect)) continue
        l = minOf(l, rect.left); t = minOf(t, rect.top)
        r = maxOf(r, rect.right); b = maxOf(b, rect.bottom)
        n++
    }
    if (n == 0 || r <= l || b <= t) return
    // iOS style sizes its own buttons; the cells' union would give a lozenge round one glyph.
    val iosBox = if (IOS_STYLE) (altIosActionsBox(holder, group) ?: return) else null
    if (iosBox != null) { l = iosBox.left; t = iosBox.top; r = iosBox.right; b = iosBox.bottom }
    val pad = if (iosBox != null) 0 else holder.dp(ALT_PANE_PAD_DP).toInt()
    l = (l - pad).coerceAtLeast(0)
    r = (r + pad).coerceAtMost(holder.width)

    // Force the icons light: only some widget types pick up the toolbar's icon colour.
    for (i in 0 until group.childCount) {
        val a = group.getChildAt(i) ?: continue
        if (a.getTag(altIconTag) != null) continue
        a.setTag(altIconTag, true)
        val white = ColorStateList.valueOf(Color.WHITE)
        when {
            a is ImageView -> a.imageTintList = white
            // ActionMenuItemView draws its icon as a compound drawable; imageTintList never reaches it.
            a is TextView -> a.compoundDrawableTintList = white
            else -> XposedBridge.log(
                "[$TAG] alt toolbar action ${a.javaClass.simpleName} has no known icon slot"
            )
        }
    }

    // t/b, not the padded l/r: the Back pill matches this pane's thickness and vertical position.
    syncAltLeadingGlass(holder, bar, group, t, b)

    var glass = altToolbarGlassRef?.get()
    if (glass == null || glass.parent !== holder) {
        glass = GlassView(holder.context).apply {
            underlay = wallpaperUnderlay(holder)
            params.apply {
                downsample = DOWNSAMPLE
                blurRadius = holder.dp(BLUR_DP)
                refractionEnabled = true
                bevelFraction = BEVEL_FRACTION
                depthRatio = DEPTH_RATIO
                maxDisplacePx = holder.dp(DISPLACE_DP)
                fresnelStrength = 0.5f
                tintColor = glassTintColor
            }
        }
        holder.addView(glass, 0, FrameLayout.LayoutParams(0, 0))
        altToolbarGlassRef = WeakReference(glass)
        XposedBridge.log("[$TAG] alt toolbar pane inserted ($n actions)")
    }
    // The complement of the folder-capsule stand-down above, for a window that loses it again.
    if (glass.visibility != View.VISIBLE) glass.visibility = View.VISIBLE
    glass.params.ios = iosGlassFor(holder)
    // A tripwire, not a repair: a canStack host may hand back non-FrameLayout params, and a bare return would hide the pane silently.
    val lp = glass.layoutParams as? FrameLayout.LayoutParams
        ?: run {
            logOnce("alt toolbar pane: host gave ${glass.layoutParams?.javaClass?.simpleName} " +
                "instead of FrameLayout.LayoutParams; pane cannot be sized")
            return
        }
    if (lp.width != r - l || lp.height != b - t ||
        lp.leftMargin != l - holder.paddingLeft || lp.topMargin != t - holder.paddingTop
    ) {
        lp.width = r - l
        lp.height = b - t
        lp.leftMargin = l - holder.paddingLeft
        lp.topMargin = t - holder.paddingTop
        lp.gravity = Gravity.TOP or Gravity.START
        glass.layoutParams = lp
        glass.params.cornerRadius = (b - t) / 2f
        XposedBridge.log("[$TAG] alt toolbar pane $l,$t-$r,$b")
    }
}

/** iOS style's glass over a drilled-in bar's actions: a circle on a lone glyph, else a capsule one button tall, as the info headers have it; null until the menu holds a glyph. */
private fun altIosActionsBox(holder: ViewGroup, menu: ViewGroup): Rect? {
    // Before the menu inflates the only populated group is the title's, and its photo would take a circle.
    if (!menu.javaClass.name.contains("ActionMenuView")) return null
    val size = holder.dp(IOS_BUTTON_DP).roundToInt()
    val half = size / 2f
    val icons = (0 until menu.childCount).mapNotNull { menu.getChildAt(it) }
        .filter { it.isShown && it.width > 0 && it.height > 0 }
    if (icons.isEmpty()) return null
    val box = RectF()
    // One cell width for the single glyphs so they fall on equal spacing; a wider control keeps its own.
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
        minX = minOf(minX, box.centerX() - half, box.left - pad)
        maxX = maxOf(maxX, box.centerX() + half, box.right + pad)
        sumY += box.centerY()
        n++
    }
    if (n == 0) return null
    val top = (sumY / n - half).roundToInt()
    return Rect(minX.roundToInt(), top, maxX.roundToInt(), top + size)
}

/** Every shown grandchild group of the holder: the two passes in [syncAltToolbarGlass] differ only in what they accept. */
private inline fun forEachActionCandidate(holder: ViewGroup, body: (ViewGroup) -> Unit) {
    for (i in 0 until holder.childCount) {
        val tb = holder.getChildAt(i) as? ViewGroup ?: continue
        if (tb is GlassView) continue // our own panes are FrameLayouts, not toolbars
        for (j in 0 until tb.childCount) {
            val c = tb.getChildAt(j) as? ViewGroup ?: continue
            if (c.isShown) body(c)
        }
    }
}

/** A search bar is a surface, not a row of action icons, however populated and shown it is. */
private fun holdsSearchView(g: ViewGroup): Boolean {
    for (i in 0 until g.childCount) {
        if (g.getChildAt(i)?.javaClass?.name?.endsWith("SearchView") == true) return true
    }
    return false
}

/** Icons only: a TextView without a compound drawable is the title, and scaling that would be silent damage. */
private fun shrinkGlyph(v: View?) {
    if (v == null) return
    val isIcon = when (v) {
        is ImageView -> true
        is TextView -> v.compoundDrawables.any { it != null }
        else -> false
    }
    if (!isIcon) return
    if (v.scaleX == ALT_ICON_SCALE && v.scaleY == ALT_ICON_SCALE) return
    v.scaleX = ALT_ICON_SCALE
    v.scaleY = ALT_ICON_SCALE
}

private val altIconTag = tagKey("wathemer-alt-icon")

private var altLeadingGlassRef: WeakReference<GlassView>? = null

/** A round pill behind Back only, sized from the trailing pane's own numbers so the two always match. */
private fun syncAltLeadingGlass(
    holder: ViewGroup,
    bar: ViewGroup,
    actions: ViewGroup,
    refTop: Int,
    refBottom: Int,
) {
    // A few px under the trailing pane: a circle reads larger than a pill of equal height.
    val side = if (IOS_STYLE) holder.dp(IOS_BUTTON_DP).roundToInt() else refBottom - refTop - BACK_PILL_TRIM_PX
    if (side <= 0) return

    // Leftmost ImageView inside bar, not holder: the community photo is an ImageView too, and child order is WhatsApp's.
    var backLeft = Int.MAX_VALUE
    var backRight = Int.MIN_VALUE
    var backView: View? = null
    for (j in 0 until bar.childCount) {
        val a = bar.getChildAt(j) ?: continue
        if (a === actions) continue
        if (a !is ImageView) continue
        if (a.width <= 0 || a.height <= 0 || a.visibility != View.VISIBLE) continue
        val rect = altRect
        rect.set(0, 0, a.width, a.height)
        if (!holder.offsetDescendantRect(a, rect)) continue
        if (rect.left < backLeft) {
            backLeft = rect.left
            backRight = rect.right
            backView = a
        }
    }
    if (backRight <= backLeft) return

    // Centred on Back, so the arrow sits mid-circle however wide its touch target is.
    val cx = (backLeft + backRight) / 2
    var l = (cx - side / 2).coerceAtLeast(0)
    var t = refTop + BACK_PILL_TRIM_PX / 2      // keep it centred on the trailing pane
    // iOS style centres on the arrow itself, not its touch cell, as the other headers do.
    if (IOS_STYLE && backView != null) {
        val at = PointF()
        if (glyphCentre(holder, backView, at)) {
            l = (at.x - side / 2f).roundToInt()
            t = (at.y - side / 2f).roundToInt()
        }
    }
    val r = l + side
    val b = t + side

    var glass = altLeadingGlassRef?.get()
    if (glass == null || glass.parent !== holder) {
        glass = GlassView(holder.context).apply {
            underlay = wallpaperUnderlay(holder)
            params.apply {
                downsample = DOWNSAMPLE
                blurRadius = holder.dp(BLUR_DP)
                refractionEnabled = true
                bevelFraction = BEVEL_FRACTION
                depthRatio = DEPTH_RATIO
                maxDisplacePx = holder.dp(DISPLACE_DP)
                fresnelStrength = 0.5f
                tintColor = glassTintColor
            }
        }
        holder.addView(glass, 0, FrameLayout.LayoutParams(0, 0))
        altLeadingGlassRef = WeakReference(glass)
        XposedBridge.log("[$TAG] alt toolbar back pill inserted (${side}px)")
    }
    if (glass.visibility != View.VISIBLE) glass.visibility = View.VISIBLE
    if (glass.pressSource !== backView) glass.pressSource = backView
    glass.params.ios = iosGlassFor(holder)
    // Same tripwire as [syncAltToolbarGlass]. See the note there.
    val lp = glass.layoutParams as? FrameLayout.LayoutParams
        ?: run {
            logOnce("alt toolbar back pill: host gave ${glass.layoutParams?.javaClass?.simpleName} " +
                "instead of FrameLayout.LayoutParams; pane cannot be sized")
            return
        }
    if (lp.width != r - l || lp.height != b - t ||
        lp.leftMargin != l - holder.paddingLeft || lp.topMargin != t - holder.paddingTop
    ) {
        lp.width = r - l
        lp.height = b - t
        lp.leftMargin = l - holder.paddingLeft
        lp.topMargin = t - holder.paddingTop
        lp.gravity = Gravity.TOP or Gravity.START
        glass.layoutParams = lp
        glass.params.cornerRadius = side / 2f
        XposedBridge.log("[$TAG] alt toolbar back pill $l,$t-$r,$b")
    }
}

internal var actionsGlassRef: WeakReference<View>? = null

private val chipAnchors = mutableListOf<WeakReference<View>>()

/** WhatsApp's toolbar profile photo, when a me-tab variant seats one among the actions or after the toolbar. */
private var meTabPhotoId = -1

/** The photo's cell gets an icon's air on both sides, so the pill's insets match. */
private const val ME_TAB_PHOTO_PAD_DP = 12f

private val meTabWatchTag = tagKey("wathemer-me-tab-watch")

/** Which toolbar a registered bar belongs to. See the registration and [syncActionsGlass]. */
private val actionGroupTag = tagKey("wathemer-action-group")

internal const val GROUP_NORMAL = 0

internal const val GROUP_SELECTION = 1

internal const val GROUP_BOTH = 2

/** One pane over the union of the toolbar actions: circles sized from WhatsApp's unequal cells came out uneven, so iOS style evens the cells before it draws its own. */
internal fun registerAction(v: View) {
    if (chipAnchors.none { it.get() === v }) {
        chipAnchors.add(WeakReference(v))
        v.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> syncActionsGlass() }
    }
    val content = contentRef?.get()
    val backdrop = pagerHolderRef?.get()
    val header = headerRef?.get()
    if (content != null && backdrop != null && header != null && content.isAttachedToWindow &&
        actionsGlassRef?.get()?.parent !== content
    ) {
        val glass = GlassView(content.context).apply {
            this.backdrop = backdrop
            this.underlay = wallpaperUnderlay(backdrop)
            params.apply {
                downsample = DOWNSAMPLE
                blurRadius = content.dp(BLUR_DP)
                refractionEnabled = true
                bevelFraction = BEVEL_FRACTION
                depthRatio = DEPTH_RATIO
                maxDisplacePx = content.dp(DISPLACE_DP)
                fresnelStrength = 0.5f
                tintColor = glassTint(TINT_ALPHA)
            }
        }
        content.addView(glass, content.indexOfChild(header), FrameLayout.LayoutParams(0, 0))
        actionsGlassRef = WeakReference(glass)
        XposedBridge.log("[$TAG] actions pane inserted")
    }
    // Bound to the header, which outlives the short-lived items; outside the branch above so a reused pane is re-bound (see [injectSearchPanel]).
    actionsGlassRef?.get()?.let { g -> headerRef?.get()?.let { bindPane(g, it, "toolbar actions") } }
    v.post { syncActionsGlass() }
}

private fun syncActionsGlass() {
    val content = contentRef?.get() ?: return
    val glass = actionsGlassRef?.get() as? GlassView ?: return
    // Re-resolve the live header and re-bind here: attach never re-fires after recreation, and a stale headerRef hid the pill for good.
    val liveHeader = homeHeaderOf(content) ?: headerRef?.get()
    liveHeader?.let { header ->
        if (headerRef?.get() !== header) headerRef = WeakReference(header)
        val bound = paneBindings.firstOrNull { it.pane.get() === glass }?.anchor?.get()
        if (bound !== header) bindPane(glass, header, "toolbar actions")
    }
    runCatching { syncSelectionLead(content, liveHeader) }.onFailure { logOnce("selection lead threw: $it") }
    // A shown search bar owns the header; its buttons stay isShown under it and the unions overlap.
    val searchOverlay = searchOverlayShown(content)
    // Only the header's own box counts: the You tab's settings page keeps its search bar's buttons beside the screen.
    val headerBox = liveHeader?.takeIf { it.width > 0 && it.height > 0 }?.let { h ->
        Rect(0, 0, h.width, h.height).takeIf { content.offsetDescendantRect(h, it) }
    }
    var l = Int.MAX_VALUE
    var t = Int.MAX_VALUE
    var r = Int.MIN_VALUE
    var b = Int.MIN_VALUE
    var n = 0
    // Buttons placed one by one, in the order the union meets them: New Glass Style's, and WaThemer's for separate pills.
    val buttons = if (com.wathemer.app.hooks.screens.HeaderButtons.perButton()) ArrayList<View>() else null
    // Selection mode wins when any of its icons is shown; otherwise the normal set, which WhatsApp leaves attached under the action bar.
    var selectionMode = false
    for (ref in chipAnchors) {
        val a = ref.get() ?: continue
        if (a.getTag(actionGroupTag) != GROUP_SELECTION) continue
        // Same-window check: a chat left in selection mode keeps a shown action bar in its own decor for a beat after returning home.
        if (a.rootView !== content.rootView) continue
        if (a.isShown && a.width > 0) { selectionMode = true; break }
    }
    val anchors = chipAnchors.iterator()
    while (anchors.hasNext()) {
        val a = anchors.next().get()
        if (a == null) { anchors.remove(); continue }
        // isAttachedToWindow is the real filter: removed items keep size and VISIBLE, and the union spanned another tab's button.
        if (!a.isAttachedToWindow) continue
        // Skip anchors from another window root: a left Activity's menu stays attached, and the pill wore the shape of the screen you just left.
        if (a.rootView !== content.rootView) continue
        // isShown, not visibility == VISIBLE: a hidden ancestor leaves the item itself still reporting VISIBLE.
        if (a.width <= 0 || a.height <= 0 || !a.isShown) continue
        if (searchOverlay) continue
        // Only the group that owns the toolbar, plus the overflow button which is in both.
        val group = a.getTag(actionGroupTag)
        if (group != GROUP_BOTH &&
            group != (if (selectionMode) GROUP_SELECTION else GROUP_NORMAL)
        ) continue
        whitenActionIcons(a)
        for (icon in iconTargets(a)) {
            val rect = Rect(0, 0, icon.width, icon.height)
            if (!content.offsetDescendantRect(icon, rect)) {
                // The contextual action bar is not under id/content; screen coordinates work whatever the hierarchy.
                val la = IntArray(2)
                val lc = IntArray(2)
                icon.getLocationOnScreen(la)
                content.getLocationOnScreen(lc)
                rect.set(
                    la[0] - lc[0], la[1] - lc[1],
                    la[0] - lc[0] + icon.width, la[1] - lc[1] + icon.height,
                )
            }
            if (headerBox != null && !Rect.intersects(headerBox, rect)) continue
            l = minOf(l, rect.left)
            t = minOf(t, rect.top)
            r = maxOf(r, rect.right)
            b = maxOf(b, rect.bottom)
            n++
            buttons?.add(icon)
            }
    }
    // The profile photo is a plain action view or the stub after the toolbar, and the icon walk sees neither.
    var photoButton: View? = null
    if (!searchOverlay && !selectionMode) meTabPhoto(liveHeader)?.let { photo ->
        val rect = Rect(0, 0, photo.width, photo.height)
        if (content.offsetDescendantRect(photo, rect) && (headerBox == null || Rect.intersects(headerBox, rect))) {
            l = minOf(l, rect.left)
            t = minOf(t, rect.top)
            r = maxOf(r, rect.right)
            b = maxOf(b, rect.bottom)
            n++
            if (buttons != null && buttons.none { it === photo }) buttons.add(photo)
            photoButton = photo
        }
    }
    // Kept inside the header's ends, so a button laid out past them can never pull the pill off the screen.
    if (headerBox != null && n > 0) {
        l = maxOf(l, headerBox.left)
        r = minOf(r, headerBox.right)
    }
    // No anchor on screen: collapse by SIZE, never visibility, which belongs to [syncPaneVisibility] alone; a second writer would fight it.
    if (n == 0) {
        collapsePane(glass)
        collapseActionCircles(0)
        return
    }
    // ── iOS style: a circle per button, and selection mode's one capsule ─────────────
    if (buttons != null) {
        if (!selectionMode && com.wathemer.app.hooks.screens.HeaderButtons.circles() && syncActionCircles(content, liveHeader, buttons, photoButton)) {
            collapsePane(glass)
            return
        }
        collapseActionCircles(0)
        val box = com.wathemer.app.hooks.screens.HeaderButtons.capsuleBox(content, buttons, photoButton, selectionMode)
            ?: iosButtonsBox(content, buttons) ?: return
        if (headerBox != null) {
            box.left = maxOf(box.left, headerBox.left)
            box.right = minOf(box.right, headerBox.right)
        }
        glass.params.ios = iosGlassFor(content)
        placeActionPane(content, glass, box.left, box.top, box.right, box.bottom)
        return
    }
    // No vertical trim: the full touch-target height matches the horizontal gap; trimming read as uneven.
    if (r <= l || b <= t) return

    // Widen a lone action's union to a square so the half-height radius reads as a circle, not a lozenge.
    if (r - l < b - t) {
        val grow = (b - t) - (r - l)
        l -= grow / 2
        r = l + (b - t)
        if (l < 0) { r -= l; l = 0 }
        if (r > content.width) { l -= r - content.width; r = content.width }
    }

    placeActionPane(content, glass, l, t, r, b)
}

/** Sets a header pane to the rect [l],[t]-[r],[b] in [content]'s own coordinates, as a stadium. */
private fun placeActionPane(content: ViewGroup, glass: GlassView, l: Int, t: Int, r: Int, b: Int) {
    if (r <= l || b <= t) return
    val lp = glass.layoutParams as? FrameLayout.LayoutParams ?: return
    if (lp.width != r - l || lp.height != b - t ||
        lp.leftMargin != l - content.paddingLeft || lp.topMargin != t - content.paddingTop
    ) {
        lp.width = r - l
        lp.height = b - t
        lp.leftMargin = l - content.paddingLeft
        lp.topMargin = t - content.paddingTop
        lp.gravity = Gravity.TOP or Gravity.START
        glass.layoutParams = lp
        glass.params.cornerRadius = (b - t) / 2f
    }
}

/** Zero size, never hidden: visibility belongs to [syncPaneVisibility] alone. */
private fun collapsePane(glass: View) {
    val lp = glass.layoutParams ?: return
    if (lp.width != 0 || lp.height != 0) {
        lp.width = 0
        lp.height = 0
        glass.layoutParams = lp
    }
}

// ── iOS style's header buttons ─────────────────────────────────────────────────────────
/** One pane per button, made as needed and kept; the ones a pass does not use sit at zero size. */
private val actionCircles = ArrayList<WeakReference<GlassView>>()

/** A button's cell under iOS style: Apple's 44 point circle and 12 points of air to the next. */
private const val IOS_HEADER_CELL_DP = 56f

/** A glass circle per header button, one size on equal spacing, as WhatsApp for iPhone draws them; false when none could be placed. */
private fun syncActionCircles(content: ViewGroup, header: View?, buttons: List<View>, photo: View?): Boolean {
    if (header == null) return false
    val d = content.resources.displayMetrics.density
    // Equal cells first: WhatsApp's own cells differ, so the circles on their glyphs would be spaced unevenly.
    evenIconCells(buttons.filter { it !== photo }, (IOS_HEADER_CELL_DP * d).roundToInt())
    val size = (IOS_BUTTON_DP * d).roundToInt()
    val at = PointF()
    var used = 0
    for (button in buttons) {
        if (!glyphCentre(content, button, at)) continue
        val pane = actionCircle(content, header, used) ?: break
        val l = (at.x - size / 2f).roundToInt()
        val t = (at.y - size / 2f).roundToInt()
        placeActionPane(content, pane, l, t, l + size, t + size)
        used++
    }
    collapseActionCircles(used)
    return used > 0
}

/** The [i]th circle, made under the header the first time, re-bound to the live header every time. */
private fun actionCircle(content: ViewGroup, header: View, i: Int): GlassView? {
    var glass = actionCircles.getOrNull(i)?.get()?.takeIf { it.parent === content }
    if (glass == null) {
        val backdrop = pagerHolderRef?.get() ?: return null
        glass = GlassView(content.context).apply {
            this.backdrop = backdrop
            this.underlay = wallpaperUnderlay(backdrop)
            params.apply {
                downsample = DOWNSAMPLE
                blurRadius = content.dp(BLUR_DP)
                refractionEnabled = true
                bevelFraction = BEVEL_FRACTION
                depthRatio = DEPTH_RATIO
                maxDisplacePx = content.dp(DISPLACE_DP)
                fresnelStrength = 0.5f
                tintColor = glassTint(TINT_ALPHA)
                ios = iosGlassFor(content)
            }
        }
        // Under the header, as the union pane sits, so WhatsApp's icons paint on top.
        content.addView(glass, content.indexOfChild(header).coerceAtLeast(0), FrameLayout.LayoutParams(0, 0))
        if (i < actionCircles.size) actionCircles[i] = WeakReference(glass) else actionCircles.add(WeakReference(glass))
        XposedBridge.log("[$TAG] action circle $i inserted")
    }
    val bound = paneBindings.firstOrNull { it.pane.get() === glass }?.anchor?.get()
    if (bound !== header) bindPane(glass, header, "toolbar action circle")
    return glass
}

private fun collapseActionCircles(from: Int) {
    for (i in from until actionCircles.size) actionCircles[i].get()?.let { collapsePane(it) }
}

/** One capsule for buttons placed one by one: a button's height, from the first glyph to the last, so its ends sit as circles would. */
private fun iosButtonsBox(content: ViewGroup, buttons: List<View>): Rect? {
    val half = content.dp(IOS_BUTTON_DP) / 2f
    val at = PointF()
    var minX = Float.MAX_VALUE
    var maxX = -Float.MAX_VALUE
    var sumY = 0f
    var n = 0
    for (button in buttons) {
        if (!glyphCentre(content, button, at)) continue
        minX = minOf(minX, at.x)
        maxX = maxOf(maxX, at.x)
        sumY += at.y
        n++
    }
    if (n == 0) return null
    val cy = sumY / n
    return Rect((minX - half).roundToInt(), (cy - half).roundToInt(), (maxX + half).roundToInt(), (cy + half).roundToInt())
}

// ── iOS style's selection bar: Back and the count ──────────────────────────────────────
private var selectionLeadRef: WeakReference<GlassView>? = null

private var actionModeBarId = -1

private var actionModeCloseId = -1

private var actionModeTitleId = -1

private val selectionBarWatchTag = tagKey("wathemer-selection-bar-watch")

/** The selection bar over the home screen, or null; its own isShown is the mode, as for the bleed guard. */
private fun shownSelectionBar(content: ViewGroup): ViewGroup? {
    if (actionModeBarId == -1) actionModeBarId = content.resources.waId("action_mode_bar", content.context.packageName)
    if (actionModeBarId == 0) return null
    val bar = content.rootView?.findViewById<View>(actionModeBarId) as? ViewGroup ?: return null
    return bar.takeIf { it.isShown && it.width > 0 && it.height > 0 }
}

/** Under iOS style, one capsule behind the selection bar's Back and count, as its actions have theirs; zero size whenever no bar shows. */
private fun syncSelectionLead(content: ViewGroup, header: View?) {
    val held = selectionLeadRef?.get()?.takeIf { it.parent === content }
    val bar = if (IOS_STYLE && header != null) shownSelectionBar(content) else null
    val res = content.resources
    val pkg = content.context.packageName
    if (actionModeCloseId == -1) actionModeCloseId = res.waId("action_mode_close_button", pkg)
    if (actionModeTitleId == -1) actionModeTitleId = res.waId("action_bar_title", pkg)
    val close = if (bar != null && actionModeCloseId != 0) bar.findViewById<View>(actionModeCloseId) as? ImageView else null
    val at = PointF()
    // WhatsApp's theme leaves Back without a glyph unless a module gives it one, and a circle round nothing reads as a fault.
    if (header == null || bar == null || close == null || !close.isShown || close.drawable == null || !glyphCentre(content, close, at)) {
        held?.let { collapsePane(it) }
        return
    }
    // The count changes without the menu laying out, so the bar re-syncs on its own layouts.
    if (bar.getTag(selectionBarWatchTag) == null) {
        bar.setTag(selectionBarWatchTag, true)
        bar.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> runCatching { syncSelectionLeadNow() } }
    }
    val title = if (actionModeTitleId != 0) bar.findViewById<View>(actionModeTitleId) as? TextView else null
    val titleHolder = (title?.parent as? View)?.takeIf { it.parent === bar }
    // From their laid-out places, never the nudged ones, or the capsule would chase its own contents.
    val cx = at.x - close.translationX
    val half = content.dp(IOS_BUTTON_DP) / 2f
    var l = cx - half
    var r = cx + half
    val text = RectF()
    if (title != null && title.isShown && !title.text.isNullOrEmpty() && glyphBox(content, title, text)) {
        val dx = titleHolder?.translationX ?: 0f
        // Back's circle run on past the count, ending as far beyond the text as a glyph sits inside its circle.
        val pad = half - content.dp(IOS_GLYPH_DP / 2f)
        l = minOf(l, text.left - dx - pad)
        r = maxOf(r, text.right - dx + pad)
    }
    val glass = held ?: selectionLead(content, header) ?: return
    val bound = paneBindings.firstOrNull { it.pane.get() === glass }?.anchor?.get()
    if (bound !== header) bindPane(glass, header, "selection lead")
    if (glass.pressSource !== close) glass.pressSource = close
    glass.params.ios = iosGlassFor(content)
    placeActionPane(content, glass, l.roundToInt(), (at.y - half).roundToInt(), r.roundToInt(), (at.y + half).roundToInt())
    // Centred by their boxes, Back and the count read as sitting toward the end, so both move toward the start inside the capsule.
    val nudge = content.dp(SELECTION_LEAD_NUDGE_DP) * if (bar.layoutDirection == View.LAYOUT_DIRECTION_RTL) 1f else -1f
    if (close.translationX != nudge) close.translationX = nudge
    if (titleHolder != null && titleHolder.translationX != nudge) titleHolder.translationX = nudge
}

/** How far Back and the count sit toward the start of their capsule; the arrow's own inset within its glyph. */
private const val SELECTION_LEAD_NUDGE_DP = 4f

/** Made once under the header, as the actions' pane is, so the bar's Back and count paint on top. */
private fun selectionLead(content: ViewGroup, header: View): GlassView? {
    val backdrop = pagerHolderRef?.get() ?: return null
    val glass = GlassView(content.context).apply {
        this.backdrop = backdrop
        this.underlay = wallpaperUnderlay(backdrop)
        params.apply {
            downsample = DOWNSAMPLE
            blurRadius = content.dp(BLUR_DP)
            refractionEnabled = true
            bevelFraction = BEVEL_FRACTION
            depthRatio = DEPTH_RATIO
            maxDisplacePx = content.dp(DISPLACE_DP)
            fresnelStrength = 0.5f
            tintColor = glassTint(TINT_ALPHA)
        }
    }
    content.addView(glass, content.indexOfChild(header).coerceAtLeast(0), FrameLayout.LayoutParams(0, 0))
    selectionLeadRef = WeakReference(glass)
    XposedBridge.log("[$TAG] selection bar lead capsule inserted")
    return glass
}

/** From the bar's own layouts and the mode's flips, which reach no action holder. */
private fun syncSelectionLeadNow() {
    val content = contentRef?.get() ?: return
    syncSelectionLead(content, homeHeaderOf(content) ?: headerRef?.get())
}

/** A search bar covering this header, whose own capsule is the one that should show. */
private fun searchOverlayShown(content: ViewGroup): Boolean {
    val res = content.resources
    val pkg = content.context.packageName
    for (n in listOf("search_view", "search_fragment")) {
        val id = res.waId(n, pkg)
        if (id == 0) continue
        val v = content.rootView?.findViewById<View>(id) ?: continue
        if (v.isShown && v.height > 0) return true
    }
    return false
}

/** The me-tab photo's tap area in the header; its stub seat is outside the menu, so it drives the re-sync itself. */
private fun meTabPhoto(header: View?): View? {
    if (header == null) return null
    if (meTabPhotoId == -1) {
        meTabPhotoId = header.resources.waId("my_profile_photo_tap_area", header.context.packageName)
    }
    if (meTabPhotoId == 0) return null
    val photo = header.findViewById<View>(meTabPhotoId) ?: return null
    padMeTabPhoto(photo)
    if (photo.getTag(meTabWatchTag) == null) {
        photo.setTag(meTabWatchTag, true)
        photo.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> syncActionsGlass() }
    }
    if (!photo.isShown || photo.width <= 0 || photo.height <= 0) return null
    return photo
}

/** Re-asserted from the sync as well as at attach, because WhatsApp's stub seat pads only the end. */
internal fun padMeTabPhoto(v: View) {
    val pad = (ME_TAB_PHOTO_PAD_DP * v.resources.displayMetrics.density).toInt()
    if (v.paddingStart != pad || v.paddingEnd != pad) {
        v.setPaddingRelative(pad, v.paddingTop, pad, v.paddingBottom)
    }
}

private val actionIconsTag = tagKey("wathemer-action-icons")

/** Tints whatever is in the row: some icons carry generated ids that name-keyed tinting misses; yields to a user icon colour. */
internal fun whitenActionIcons(container: View) {
    if (toolbarIconsColored) return
    val group = container as? ViewGroup ?: return
    // Menu items arrive after the container attaches, so one pass would miss every icon but the last.
    if (group.getTag(actionIconsTag) == null) {
        group.setTag(actionIconsTag, true)
        group.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            if (!toolbarIconsColored) (v as? ViewGroup)?.let { whitenIconsIn(it, 0) }
        }
    }
    whitenIconsIn(group, 0)
}

/** Walks into action views: a chat header's call button is an id-less ImageButton inside one. */
private fun whitenIconsIn(group: ViewGroup, depth: Int) {
    val white = ColorStateList.valueOf(Color.WHITE)
    for (i in 0 until group.childCount) {
        val a = group.getChildAt(i) ?: continue
        when {
            // Tag the icon, never its container: one tagged before its items arrive is never revisited.
            a is ImageView -> if (a.getTag(altIconTag) == null) {
                a.setTag(altIconTag, true)
                a.imageTintList = white
            }
            // ActionMenuItemView draws its icon as a compound drawable, out of imageTintList's reach.
            a is TextView -> if (a.getTag(altIconTag) == null) {
                a.setTag(altIconTag, true)
                a.compoundDrawableTintList = white
            }
            a is ViewGroup && depth < 3 -> whitenIconsIn(a, depth + 1)
        }
    }
}

/** Icons found by what a child is, not by a size heuristic; falls back to the bar itself. */
private fun iconTargets(a: View): List<View> {
    if (a !is ViewGroup) return listOf(a)
    val out = ArrayList<View>(a.childCount)
    for (i in 0 until a.childCount) {
        val c = a.getChildAt(i)
        if (!c.isShown || c.width <= 0 || c.height <= 0) continue
        if (c.isClickable || c is ImageView ||
            c.javaClass.simpleName.endsWith("ActionMenuItemView")
        ) out.add(c)
    }
    return if (out.isEmpty()) listOf(a) else out
}

/** The bar that owns a menu item; the container knows its children, a hard-coded id list cannot, and other modules add their own. */
internal fun menuHolder(v: View): View = (v.parent as? ViewGroup) ?: v

/** Specific group beats [GROUP_BOTH]: the overflow seed must not relabel a bar it shares. */
internal fun tagGroup(v: View, group: Int) {
    val cur = v.getTag(actionGroupTag) as? Int
    if (cur == null || (cur == GROUP_BOTH && group != GROUP_BOTH)) v.setTag(actionGroupTag, group)
}

// ── Toolbar bleed-through guard ────────────────────────────────────────────────────────
/** Toolbars we hid for a contextual action bar, each with the visibility to give back. */
private val hiddenUnderActionBar = WeakHashMap<View, Int>()

/** Last action-bar state we acted on, per window root, so the walk runs on change only. */
private val actionBarState = WeakHashMap<View, Boolean>()

private val actionBarWatchTag = tagKey("wathemer-action-bar-watch")

/** One layout watcher per window, driving [syncActionBarCover] whenever the mode flips; without [glass] it only hides and restores. */
internal fun watchActionBar(bar: View, toolbarId: Int, glass: Boolean = true) {
    val root = bar.rootView as? ViewGroup ?: return
    if (root.getTag(actionBarWatchTag) != null) return
    root.setTag(actionBarWatchTag, true)
    root.viewTreeObserver.addOnGlobalLayoutListener {
        runCatching { syncActionBarCover(root, bar, toolbarId, glass) }
    }
    syncActionBarCover(root, bar, toolbarId, glass)
}

/** The bar's own isShown IS the mode. Hide others INVISIBLE (GONE jumps the layout); steady state is one isShown call. */
private fun syncActionBarCover(root: ViewGroup, bar: View, toolbarId: Int, glass: Boolean) {
    val active = bar.isShown && bar.height > 0
    if (actionBarState[root] == active) return
    actionBarState[root] = active
    if (active && glass) {
        // Same family as the toolbar: glass owns the fill, and the band or the wallpaper behind is the material.
        if (bar.background != null) clearBg(bar, "action_mode_bar")
        if (WaeCompat.enabled) runCatching { dressActionModeClose(bar) }
        // AppCompat creates the guard lazily, which is why there is a second, delayed pass.
        val inset = runCatching {
            root.rootWindowInsets?.getInsets(WindowInsets.Type.statusBars())?.top
        }.getOrNull() ?: 0
        runCatching { clearStatusGuard(root, inset) }
        root.postDelayed({ runCatching { clearStatusGuard(root, inset) } }, 250L)
    }
    if (active) {
        forEachWithId(root, toolbarId) { t ->
            if (t !== bar && t.visibility == View.VISIBLE && !isAncestorOf(t, bar)) {
                hiddenUnderActionBar[t] = t.visibility
                t.visibility = View.INVISIBLE
            }
        }
    } else {
        val each = hiddenUnderActionBar.entries.iterator()
        while (each.hasNext()) {
            val e = each.next()
            // Scoped to this window root: a blanket restore would un-hide another Activity's toolbar mid-selection.
            if (e.key.rootView !== root) continue
            e.key.visibility = e.value
            each.remove()
        }
    }
    // Hiding the toolbar lays nothing out, so a split chat header is told here to trade its pieces for one capsule and back.
    if (com.wathemer.app.hooks.screens.ChatScreen.liveBand()) runCatching { syncConvToolbar() }
    if (contentRef?.get()?.rootView === root) runCatching { syncSelectionLeadNow() }
}

private fun forEachWithId(v: View, id: Int, action: (View) -> Unit) {
    if (v.id == id) action(v)
    if (v is ViewGroup) for (i in 0 until v.childCount) forEachWithId(v.getChildAt(i), id, action)
}

/** Drop the id-less status guard's background (assigned once, so it holds); the match is deliberately narrow, looser blanks real views. */
private fun clearStatusGuard(root: ViewGroup, inset: Int) {
    if (inset <= 0) return
    fun walk(v: View): Boolean {
        if (v.javaClass == View::class.java && v.id == View.NO_ID && v.tag == null) {
            val bg = v.background as? ColorDrawable
            val loc = IntArray(2)
            v.getLocationOnScreen(loc)
            if (bg != null && Color.alpha(bg.color) == 255 &&
                loc[1] <= 0 && v.height in 1..inset
            ) {
                v.background = null
                XposedBridge.log(
                    "[$TAG] status guard cleared (h=${v.height} was #%08x)".format(bg.color)
                )
                return true
            }
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) if (walk(v.getChildAt(i))) return true
        return false
    }
    walk(root.rootView)
}

internal val toolbarTitleTag = tagKey("wathemer-toolbar-title")

private val hidTitleTag = tagKey("wathemer-hid-title")

/** Our big titles, alive: the toolbar's small title is hidden wherever one of these exists, matched by text because the bar's title is id-less. */
private val bigTitleViews = WeakHashMap<TextView, Boolean>()

internal fun registerBigTitle(tv: TextView) {
    bigTitleViews[tv] = true
}

/** A title inserted at attach read its tab off a page not laid out yet, whose left is 0; every pass re-reads the label at the real position, writing on change only. */
private fun syncBigTitleTexts(): List<String> {
    val labels = navLabels()
    val texts = ArrayList<String>()
    for (tv in bigTitleViews.keys.toList()) {
        if (labels.isNotEmpty()) {
            val idx = pageIndexOf(tv)
            val label = labels.getOrNull(idx)?.toString()
            if (idx >= 0 && !label.isNullOrBlank() && tv.text?.toString() != label) {
                tv.text = label
                XposedBridge.log("[$TAG] big title -> '$label' (page $idx)")
            }
        }
        tv.text?.toString()?.takeIf { it.isNotBlank() }?.let { texts.add(it) }
    }
    return texts
}

internal fun syncToolbarTitle() {
    // Through the home header, never the first "toolbar" in content: a page's own search bar carries that id too.
    val toolbar = (
        contentRef?.get()?.let { c ->
            if (homeToolbarId != 0) homeHeaderOf(c)?.findViewById<View>(homeToolbarId) else null
        } ?: toolbarRef?.get()
        ) as? ViewGroup ?: return
    if (toolbarRef?.get() !== toolbar) toolbarRef = WeakReference(toolbar)
    // From the titles themselves, so a tab a module adds or hides never shifts which labels are hidden; any tab's name until one registers.
    val live = syncBigTitleTexts()
    val wanted = if (live.isNotEmpty()) live else navLabels().map { it.toString() }
    for (i in 0 until toolbar.childCount) {
        val tv = toolbar.getChildAt(i) as? TextView ?: continue
        // Only restore titles we hid: WhatsApp keeps a "WhatsApp" TextView deliberately hidden and it must stay that way.
        val hide = tv.text?.toString() in wanted
        if (hide) {
            if (tv.visibility != View.GONE) {
                tv.visibility = View.GONE
                tv.setTag(hidTitleTag, true)
                XposedBridge.log("[$TAG] toolbar title (len=${tv.text?.length ?: 0}) -> GONE")
            }
        } else if (tv.getTag(hidTitleTag) != null && tv.visibility != View.VISIBLE) {
            tv.visibility = View.VISIBLE
            tv.setTag(hidTitleTag, null)
            XposedBridge.log("[$TAG] toolbar title (len=${tv.text?.length ?: 0}) -> restored")
        }
        // Absolute sp, not a multiplier, which would compound every layout; the typeface family survives a font swap.
        if (!hide) {
            val px = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, TOOLBAR_TITLE_SP, tv.resources.displayMetrics)
            if (abs(tv.textSize - px) > 0.5f) {
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, TOOLBAR_TITLE_SP)
                tv.setTypeface(com.wathemer.app.hooks.FontSwap.weightBase(tv.typeface), Typeface.BOLD)
                XposedBridge.log("[$TAG] toolbar title (len=${tv.text?.length ?: 0}) -> ${TOOLBAR_TITLE_SP}sp bold")
            }
        }
    }
}

/** The title's way in from the search bar: finds the container and the header clearance, then hands both to [insertBigTitle]. */
internal fun injectBigTitle(bar: View) {
    val direct = bar.parent as? ViewGroup ?: return
    // Two layouts: the bar beside the list in the container, or seated inside the list as its header row.
    val seated = !WaIds.classIs(direct, "ConversationsContainer")
    var list: View? = null
    if (seated) {
        var p: ViewParent? = bar.parent
        while (p != null) {
            if (p is View && p.id == android.R.id.list) { list = p; break }
            p = p.parent
        }
    }
    val container = if (seated) list?.parent as? ViewGroup else direct
    // my_search_bar is not home-only; same fails-closed guard as [extendList], but a third layout must not vanish in silence.
    if (container == null || !WaIds.classIs(container, "ConversationsContainer")) {
        logOnce(
            "big title declined: container=${container?.javaClass?.simpleName ?: "none"}" +
                " parent=${direct.javaClass.simpleName} seated=$seated"
        )
        return
    }
    if (container.getTag(titleTag) != null) return
    val barLp = bar.layoutParams as? ViewGroup.MarginLayoutParams ?: return

    // The chrome clearance moves onto the title: the bar's own margin, or the list's padding once the bar is a row.
    val headerClearance =
        if (seated) (list?.paddingTop ?: 0) + container.dp(4f).toInt() else barLp.topMargin
    insertBigTitle(container, headerClearance, if (seated) "bar seated in the list" else "bar beside the list")
    // A seated bar keeps its margin: it is the list's row inset, and the extension recurrence lands the rows under the title.
    if (!seated) {
        barLp.topMargin = container.dp(2f).toInt()
        bar.layoutParams = barLp
    }
}

/** A page whose list lays out with no search bar, as WaEnhancer's "No search" and "Search icon" leave it, takes its title from the list. */
internal fun watchForBarlessPage(list: View, page: ChatsPage) {
    list.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
        override fun onLayoutChange(
            v: View, left: Int, top: Int, right: Int, bottom: Int,
            oldLeft: Int, oldTop: Int, oldRight: Int, oldBottom: Int,
        ) {
            if (v.height <= 0) return
            // One look, after the first real layout: a seated bar is bound in that same pass, so by now it has attached.
            v.removeOnLayoutChangeListener(this)
            if (page.bar?.get() != null) return
            val container = v.parent as? ViewGroup ?: return
            // WhatsApp puts the header's clearance on the list or on the container, and IGStatus moves the list's onto its strip.
            val stripMargin = (waeStatusStrip(container)?.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin ?: 0
            val clearance = when {
                v.paddingTop > 0 -> v.paddingTop
                stripMargin > 0 -> stripMargin
                container.paddingTop > 0 -> 0
                else -> {
                    logOnce("big title declined: no search bar and no header clearance on the list, strip or container")
                    return
                }
            }
            // Inside WhatsApp's layout pass: nothing may escape from here.
            runCatching { insertBigTitle(container, clearance + container.dp(4f).toInt(), "no search bar") }
                .onFailure { logOnce("big title for a page with no search bar threw: $it") }
        }
    })
}

/** Child 0 of the page's container, [clearance] below its top; whichever way in arrives first places the page's one title. */
private fun insertBigTitle(container: ViewGroup, clearance: Int, where: String) {
    if (container.getTag(titleTag) != null) return
    container.setTag(titleTag, true)
    val ctx = container.context
    val tv = TextView(ctx).apply {
        text = navLabelForPage(container) ?: navLabel() ?: "Chats"
        setTextSize(TypedValue.COMPLEX_UNIT_SP, TITLE_SP)
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(primaryTextColor(ctx))
        includeFontPadding = false
        maxLines = 1
        // Lines up with the search field; the shift comes off the padding so the margin stays the header's clearance.
        setPadding(
            container.dp(16f).toInt(), container.dp(2f).toInt(),
            container.dp(16f).toInt(), container.dp(10f).toInt(),
        )
    }
    val lp = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
    ).apply { topMargin = clearance }
    com.wathemer.app.hooks.screens.ChatsHeaderScreen.dressTitle(container, tv, lp, clearance)
    container.addView(tv, 0, lp)
    registerBigTitle(tv)
    XposedBridge.log("[$TAG] big title '${tv.text}' inserted (clearance=$clearance, $where)")
}

private var loggedHomeSyncThrow = false

/** Home's layout driver: records content and pager_holder, arms the fade, adds the nav pane, and re-syncs home's panes and titles on each layout. */
internal fun injectToolbarGlass(header: View, pagerHolderId: Int) {
    val parent = header.parent as? ViewGroup ?: return
    if (parent.getTag(doneTag) != null) return

    val backdrop = parent.findViewById<View>(pagerHolderId) ?: run {
        XposedBridge.log("[$TAG] pager_holder not a sibling of header; glass skipped")
        HookLog.skip("glass/toolbarPane", "pager_holder is not a sibling of header")
        return
    }
    parent.setTag(doneTag, true)
    contentRef = WeakReference(parent)
    pagerHolderRef = WeakReference(backdrop)
    // Armed as soon as the backdrop is known, never in the search path: that is a race with the event being intercepted.
    ensurePagerFadeHook()
    registerFadeOnHide(backdrop)
    parent.viewTreeObserver.addOnGlobalLayoutListener {
        // Guarded: this is the home window's permanent layout driver, and an escape would crash WA on every layout.
        try {
            // The sweep runs first: the search swap is the one event the anchors cannot report, being the thing removed.
            syncPaneVisibility()
            // Anchors alone cannot drive this: leaving selection mode lays none of them out, and the pane kept the old bar's width.
            syncActionsGlass()
            applyLifts()
            syncListExtension()     // before the card: the card's top is read off the list
            syncListCard()
            syncUpdatesCard()
            syncToolbarTitle()
            if (WaeCompat.enabled) syncWaeNameRow()
        } catch (t: Throwable) {
            if (!loggedHomeSyncThrow) {
                loggedHomeSyncThrow = true
                XposedBridge.log("[$TAG] home layout sync threw (logged once): $t")
            }
        }
    }
    syncActionsGlass()
    injectNavGlass()
}

private var dividerHookInstalled = false

/** Suppress WDSToolbar's onDraw divider, scoped to toolbars in [forcedBg]; the rest of its onDraw draws nothing visible. */
internal fun ensureToolbarDividerHook(app: Application) {
    if (dividerHookInstalled) return
    dividerHookInstalled = true
    runCatching {
        val cls = XposedHelpers.findClass(
            "com.whatsapp.ui.wds.components.topbar.WDSToolbar", app.classLoader,
        )
        XposedHelpers.findAndHookMethod(
            cls, "onDraw", Canvas::class.java,
            object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val v = param.thisObject as? View ?: return
                    // Only ours; a map probe keeps this hot path cheap.
                    if (synchronized(forcedBg) { forcedBg.containsKey(v) }) {
                        param.result = null
                        logOnce("WDSToolbar divider suppressed")
                    }
                }
            },
        )
        XposedBridge.log("[$TAG] toolbar divider hook armed on WDSToolbar.onDraw")
    }.onFailure { XposedBridge.log("[$TAG] toolbar divider hook failed: $it") }
}

/** Material's BadgeDrawable by TRAIT, never by its R8 name: one Drawable field and one helper holding a TextPaint. */
internal fun themeNavBadge(d: Drawable) {
    val cls = d.javaClass
    if (cls.superclass != Drawable::class.java) return
    // iOS style's tab bar keeps WhatsApp's own solid badge, as iOS never makes badges glass; a theme's unread colours still win.
    val solid = IOS_STYLE && GlassNavLens.navBadgeAnchor(d) != null
    if (solid && navUnreadBg == 0 && navUnreadText == 0) return
    val shapeField = cls.declaredFields.firstOrNull {
        Drawable::class.java.isAssignableFrom(it.type)
    } ?: return
    val helperField = cls.declaredFields.firstOrNull { f ->
        runCatching {
            f.type.declaredFields.any { it.type == TextPaint::class.java }
        }.getOrDefault(false)
    } ?: return
    shapeField.isAccessible = true
    helperField.isAccessible = true
    val shape = shapeField.get(d) as? Drawable ?: return
    // Tint, not a paint write: the shape re-derives its paints from state, and tint survives that.
    val fill = if (navUnreadBg != 0) navUnreadBg else if (solid) 0 else glassTint(CHIP_ALPHA)
    if (fill != 0) shape.setTintList(ColorStateList.valueOf(fill))
    val helper = helperField.get(d) ?: return
    val tp = helper.javaClass.declaredFields
        .first { it.type == TextPaint::class.java }
        .apply { isAccessible = true }
        .get(helper) as? TextPaint ?: return
    val text = if (navUnreadText != 0) navUnreadText else if (solid) 0 else 0xFFFFFFFF.toInt()
    if (text != 0) tp.color = text
    logOnce("nav count badge themed (${cls.name})")
}

/** WhatsApp's theme nulls the selection bar's close drawable and the floating-menu mode sets none, so the button is a bare tap target; give it the back arrow. */
private fun dressActionModeClose(bar: View) {
    val res = bar.resources
    val pkg = bar.context.packageName
    val closeId = res.waId("action_mode_close_button", pkg)
    if (closeId == 0) return
    val close = bar.findViewById<View>(closeId) as? ImageView ?: return
    if (close.drawable == null) {
        // AppCompat's own glyphs keep their names in WhatsApp's table; the back arrow is what the classic bar shows.
        val glyph = res.getIdentifier("abc_ic_ab_back_material", "drawable", pkg)
        if (glyph == 0) return
        close.setImageResource(glyph)
    }
    val colour = if (actionModeIconsColor != 0) actionModeIconsColor else Color.WHITE
    close.imageTintList = ColorStateList.valueOf(colour)
    HookLog.hit("compat/actionModeClose")
}
