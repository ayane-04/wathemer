// The contact picker, the me tab's profile card, the two search-bar components and the location screens' headers. One pane per
// corner radius: a GlassBubblePane stamps every rect it draws with the same one.
package com.wathemer.app.hooks.glass

import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ListView
import android.widget.TextView
import com.wathemer.app.glass.GlassBubblePane
import com.wathemer.app.glass.GlassParams
import com.wathemer.app.glass.GlassView
import com.wathemer.app.glass.RectList
import com.wathemer.app.hooks.icons.keepsOwnColours
import com.wathemer.app.hooks.screens.NewChatScreen
import com.wathemer.app.hooks.screens.NewChatState
import com.wathemer.app.hooks.waId
import de.robv.android.xposed.XposedBridge
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Half the gap between picker cards; without it adjacent groups share an edge and read as one shape. */
private const val PICKER_CARD_GAP_DP = 6f

private val pickerCardTag = tagKey("wathemer-picker-card")

private val pickerDiscTag = tagKey("wathemer-picker-disc")

private var pickerListRef: WeakReference<ListView>? = null

private val pickerAt = IntArray(2)

/** Up to three cards from one pane over one ListView, and the band behind the header; the pill is the search bar's own capsule. */
internal fun pickerGlass(root: ViewGroup) {
    // A MATCH_PARENT pane may only go in a parent whose own size does not depend on its children; content is that parent.
    val host = root.rootView?.findViewById<View>(android.R.id.content) as? FrameLayout
    if (host == null) {
        logOnce("contact picker: no full-size content host")
        return
    }
    val listHost = root.findViewById<View>(
        root.resources.waId("contact_list", root.context.packageName),
    ) as? ViewGroup
    val list = listHost?.let { h ->
        (0 until h.childCount).map { h.getChildAt(it) }
            .firstOrNull { it is ListView } as? ListView
    }
    if (list != null) {
        pickerListRef = WeakReference(list)
        list.clipToPadding = false
        // Stands down unless a New chat option is on and this is the new chat picker.
        runCatching { NewChatScreen.arm(root, host, list, listHost) }
            .onFailure { logOnce("new chat options threw: $it") }
    }
    if (host.getTag(pickerCardTag) != null) return
    host.setTag(pickerCardTag, true)
    val d = host.resources.displayMetrics.density
    val toolbar = root.findViewById<View>(
        root.resources.waId("toolbar", root.context.packageName),
    )

    // A GlassBubblePane carries one corner radius for everything it stamps, so the radius is the parameter.
    fun pane(radiusDp: Float, collect: (GlassBubblePane, RectList) -> Unit, what: String) {
        val g = GlassBubblePane(host.context)
        g.params = GlassParams(d).apply {
            blurRadius = d * BLUR_DP
            cornerRadius = d * radiusDp
            refractionEnabled = true
            bevelFraction = BEVEL_FRACTION
            depthRatio = DEPTH_RATIO
            maxDisplacePx = d * DISPLACE_DP
            fresnelStrength = 0.5f
            tintColor = glassTintColor
            ios = iosGlassFor(host)
        }
        g.tint = { glassTintColor }
        g.backdrop = { bubbleBackdrop(g) }
        g.placement = { bubblePlacement(g) }
        g.dim = { 0f }
        g.rimColor = glassTint(BUBBLE_RIM_ALPHA)
        g.rimWidth = d
        g.collect = { out -> collect(g, out) }
        g.onGeometryChanged = { markWallpaperGeometryDirty() }
        host.addView(
            g, 0,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        XposedBridge.log("[$TAG] contact picker: $what inserted")
    }

    pane(CARD_RADIUS_DP, { _, out -> collectPickerCards(out) }, "cards pane")
    // The bar, not the toolbar in it: the two swap during search and the bar's own box does not move.
    val header = root.findViewById<View>(
        root.resources.waId("wds_search_bar", root.context.packageName),
    ) ?: toolbar
    if (header != null) {
        root.viewTreeObserver.addOnGlobalLayoutListener {
            runCatching { syncPickerBand(root, header) }
        }
        syncPickerBand(root, header)
    }
}

// Resolved once: this collect runs per pre-draw frame, so it reads ints rather than asking by name.
private var pickerIdsResolved = false

private var pickerActionIds = IntArray(0)

internal var pickerFooterId = 0

private var pickerSelectorId = 0

private var pickerPhotoId = 0

private var pickerNameId = 0

/** Keyed by height and label, as two row types share a height; the label is a String, since a Spannable would hold its row. */
private class PickerRowKind(val kind: Int, val height: Int, val name: String?)

private val pickerRowKinds = WeakHashMap<View, PickerRowKind>()

/** The name view per row. Cached because the subtree walk is the cost; its text is a field read. */
private val pickerNameViews = WeakHashMap<View, WeakReference<TextView>>()

private var loggedGlyph = false

private fun pickerNameOf(row: View): CharSequence? {
    if (pickerNameId == 0) return null
    val tv = pickerNameViews[row]?.get() ?: (row.findViewById<View>(pickerNameId) as? TextView)
        ?.also { pickerNameViews[row] = WeakReference(it) } ?: return null
    return tv.text
}

/** Rows sort by contained id; the section header carries none, which is what makes the gap between the cards. */
private fun collectPickerCards(out: RectList) {
    val list = pickerListRef?.get() ?: return
    if (!list.isShown) return
    val pkg = list.context.packageName
    if (!pickerIdsResolved) {
        pickerIdsResolved = true
        // Their own ids: header_footer_row is the invite rows' layout and carries a contact_selector too.
        pickerActionIds = intArrayOf(
            list.resources.waId("menuitem_new_group_row", pkg),
            list.resources.waId("menuitem_new_contact_row", pkg),
            list.resources.waId("menuitem_new_communities_row", pkg),
            list.resources.waId("menuitem_new_event_row", pkg),
            list.resources.waId("menuitem_new_status_row", pkg),
        ).filter { it != 0 }.toIntArray()
        pickerFooterId = list.resources.waId("header_footer_row", pkg)
        pickerSelectorId = list.resources.waId("contact_selector", pkg)
        pickerPhotoId = list.resources.waId("contactpicker_row_photo", pkg)
        pickerNameId = list.resources.waId("contactpicker_row_name", pkg)
    }
    val ix = list.dp(CARD_INSET_DP)
    // Null unless a New chat option applies to this list; with it null the options add nothing below.
    val screens: NewChatState? = NewChatScreen.frame(list)
    var aT = Float.MAX_VALUE
    var aB = -Float.MAX_VALUE
    var cT = Float.MAX_VALUE
    var cB = -Float.MAX_VALUE
    var fT = Float.MAX_VALUE
    var fB = -Float.MAX_VALUE
    for (i in 0 until list.childCount) {
        val row = list.getChildAt(i) ?: continue
        if (row.height <= 0 || row.visibility != View.VISIBLE) continue
        // Cached per row: the findViewById subtree walks are what this avoids.
        val cached = pickerRowKinds[row]
        val shown = pickerNameOf(row)
        val kind: Int
        if (cached != null && cached.height == row.height && TextUtils.equals(cached.name, shown)) {
            kind = cached.kind
        } else {
            val isS = screens != null && screens.holdsStrip(row)
            val isA = !isS && pickerActionIds.any { row.findViewById<View>(it) != null }
            val isF = !isS && !isA && pickerFooterId != 0 && row.findViewById<View>(pickerFooterId) != null
            val isC = !isS && !isA && !isF && pickerSelectorId != 0 &&
                row.findViewById<View>(pickerSelectorId) != null
            val isT = !isS && !isA && !isF && !isC && screens != null && screens.isTitle(row)
            kind = if (isS) NewChatState.KIND_STRIP else if (isA) 1 else if (isC) 2 else if (isF) 3 else if (isT) NewChatState.KIND_TITLE else 0
            pickerRowKinds[row] = PickerRowKind(kind, row.height, shown?.toString())
        }
        if (kind == 0) continue
        if (kind == 1) runCatching { glassActionDisc(row) }
        if (kind == 3) runCatching { frostPickerDiscs(row) }
        // A section title or the New rows strip: the New chat options place their glass.
        if (kind >= NewChatState.KIND_TITLE) {
            screens?.take(row, kind)
            continue
        }
        row.getLocationOnScreen(pickerAt)
        val t = pickerAt[1].toFloat()
        val b = (pickerAt[1] + row.height).toFloat()
        when (kind) {
            1 -> {
                if (t < aT) aT = t
                if (b > aB) aB = b
            }
            2 -> {
                if (t < cT) cT = t
                if (b > cB) cB = b
                screens?.contact(t, b)
            }
            else -> {
                if (t < fT) fT = t
                if (b > fB) fB = b
            }
        }
    }
    val l = ix
    val r = list.width - ix
    if (r <= l) return
    val gap = list.dp(PICKER_CARD_GAP_DP)
    val radius = list.dp(CARD_RADIUS_DP)

    // One clip, the box the topmost card is clamped to; a partly scrolled row reaches the list's edge.
    val clipTop = gap.toInt() + (if (screens != null) screens.extra else 0)
    val provider = list.outlineProvider as? CardOutline
    if (provider == null) {
        list.outlineProvider = CardOutline(l.toInt(), clipTop, r.toInt(), list.height, radius)
        list.clipToOutline = true
        list.invalidateOutline()
    } else if (provider.set(l.toInt(), clipTop, r.toInt(), list.height, radius)) {
        // Gated on a real move: unconditional from this per-frame path it schedules frames forever.
        list.invalidateOutline()
    }

    // Clamped to the clip, not the list's edge: that is what puts air between the header and the card.
    list.getLocationOnScreen(pickerAt)
    val top = (pickerAt[1] + clipTop).toFloat()
    val bottom = (pickerAt[1] + list.height).toFloat()
    // Unrolled: a listOf of pairs would box every bound per pre-draw frame on this path.
    fun emit(t0: Float, b0: Float) {
        if (b0 <= t0) return
        // Inset first, clamp second: the gap belongs between the groups.
        val t = (t0 + gap).coerceAtLeast(top)
        val b = (b0 - gap).coerceAtMost(bottom)
        if (b <= t) return
        out.add(pickerAt[0] + l, t, pickerAt[0] + r, b)
    }
    // Three groups, so the invite rows keep a card of their own instead of extending the contacts'.
    emit(aT, aB)
    // With sections on, the contacts' cards come out of flush below instead.
    if (screens?.sections != true) emit(cT, cB)
    emit(fT, fB)
    screens?.flush(out, pickerAt[0] + l, pickerAt[0] + r, top, bottom, gap)
}

/** The New rows' discs: the accent circle is the icon's background, baked into its bitmap, or absent, so the glyph is lifted out white and the icon's box becomes a glass disc. */
private fun glassActionDisc(row: View) {
    if (row.getTag(pickerDiscTag) != null) return
    val icon = firstImageIn(row, 0) ?: return
    if (icon.width <= 0 || icon.height <= 0) return
    row.setTag(pickerDiscTag, true)
    runCatching {
        // A colour pack's glyph stays in its colours: lifting a white mask from it flattens it.
        if (!keepsOwnColours(icon.drawable)) {
            val glyph = glyphOf(icon.resources, icon.drawable)
            if (glyph !== icon.drawable) icon.setImageDrawable(glyph)
            // For an icon that was never a bitmap: a vector keeps its theme fill, and community's is dark.
            icon.imageTintList = ColorStateList.valueOf(Color.WHITE)
        }
        frost(icon, allowSquare = true, ignorePadding = true)
    }
}

/** The row's icon has no id of its own, so it is found by shape: the first ImageView in it. */
private fun firstImageIn(v: View, depth: Int): ImageView? {
    if (v is ImageView) return v
    if (depth >= 4 || v !is ViewGroup) return null
    for (i in 0 until v.childCount) {
        firstImageIn(v.getChildAt(i) ?: continue, depth + 1)?.let { return it }
    }
    return null
}

/** A bitmap icon's glyph as a white mask, chosen from the bitmap's own opacity, never assumed; any other drawable comes back unchanged. */
internal fun glyphOf(res: android.content.res.Resources, d: Drawable?): Drawable? {
    val src = (d as? BitmapDrawable)?.bitmap ?: return d
    return runCatching {
        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)

        // Quantised to 5 bits a channel, so antialiasing does not split the fill into a thousand keys.
        val counts = HashMap<Int, Int>()
        var opaque = 0
        for (p in px) {
            if (p ushr 24 < 128) continue
            opaque++
            val q = p and 0xF8F8F8
            counts[q] = (counts[q] ?: 0) + 1
        }
        val discInBitmap = opaque * 2 > px.size
        val fill = counts.maxByOrNull { it.value }?.key ?: 0
        if (!loggedGlyph) {
            loggedGlyph = true
            XposedBridge.log(
                "[$TAG] action glyph " + w + "x" + h + " opaque=" + opaque + "/" + px.size +
                    " discInBitmap=" + discInBitmap + " fill=" + Integer.toHexString(fill),
            )
        }
        val fr = (fill shr 16) and 0xFF
        val fg = (fill shr 8) and 0xFF
        val fb = fill and 0xFF

        for (i in px.indices) {
            val p = px[i]
            val a = p ushr 24
            if (a == 0) {
                px[i] = 0
                continue
            }
            val m = if (discInBitmap) {
                val dr = (p shr 16) and 0xFF
                val dg = (p shr 8) and 0xFF
                val db = p and 0xFF
                // Saturating at 255 of summed channel distance: a white glyph and a dark one both clear it.
                val dist = kotlin.math.abs(dr - fr) + kotlin.math.abs(dg - fg) +
                    kotlin.math.abs(db - fb)
                if (dist >= 255) 255 else dist
            } else {
                a
            }
            px[i] = ((m * a / 255) shl 24) or 0xFFFFFF
        }
        BitmapDrawable(res, Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888))
    }.getOrDefault(d)
}

/** Scoped to the row: the same photo id is every contact's avatar, and frosting those would erase the photos. */
private fun frostPickerDiscs(row: View) {
    // The caller hands us classified rows only; the row tag makes repeat frames a single getTag.
    if (row.getTag(pickerDiscTag) != null) return
    if (pickerPhotoId == 0) return
    val photo = row.findViewById<View>(pickerPhotoId) ?: return
    if (photo.getTag(pickerDiscTag) != null) return
    if (photo.width <= 0 || photo.height <= 0) return
    photo.setTag(pickerDiscTag, true)
    row.setTag(pickerDiscTag, true)
    runCatching { frost(photo, allowSquare = true, ignorePadding = true) }
}

/** Band and pill stack, so they split TINT_ALPHA: the sum over the overlap must equal one surface. */
private fun pickerPillAlpha(): Int = (TINT_ALPHA - convBandAlpha()).coerceAtLeast(0)

private var pickerBandRef: WeakReference<GlassView>? = null

/** Full-width band from the top edge to the pill's bottom; it lives in action_bar_root because id/content carries the status inset as padding and clips it. */
private fun syncPickerBand(root: ViewGroup, header: View) {
    if (header.height <= 0) return
    val under = wallpaperUnderlay(root)
    // No wallpaper means nothing to transmit, and a tint-only band is just a grey wash.
    if (under.isEmpty()) return
    val abrId = root.resources.waId("action_bar_root", root.context.packageName)
    if (abrId == 0) return
    val abr = root.rootView?.findViewById<View>(abrId) as? FrameLayout ?: return

    val at = IntArray(2)
    val abrAt = IntArray(2)
    header.getLocationOnScreen(at)
    abr.getLocationOnScreen(abrAt)
    val total = (at[1] - abrAt[1]) + header.height
    if (total <= 0) return

    var band = pickerBandRef?.get()
    if (band == null || band.parent !== abr) {
        band = GlassView(abr.context).apply {
            // Wallpaper only: a full-bleed surface tracking live content reads as a flicker.
            underlay = under
            params.apply {
                downsample = DOWNSAMPLE
                blurRadius = root.dp(BLUR_DP)
                refractionEnabled = true
                // With the SDF expanded there is no bevel to size; a nominal hairline keeps displacement at zero.
                bevelFraction = 0f
                bevelThickness = 1f
                depthRatio = DEPTH_RATIO
                maxDisplacePx = root.dp(DISPLACE_DP)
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
        // Directly after the wallpaper and its dim, or the band hides behind them.
        var insertAt = 0
        for (i in 0 until abr.childCount) {
            val c = abr.getChildAt(i)
            if (c === under.firstOrNull() || (under.size > 1 && c === under[1])) insertAt = i + 1
        }
        if (insertAt == 0) {
            XposedBridge.log(
                "[$TAG] WARN: wallpaper views are not children of action_bar_root; the picker " +
                    "band will be behind them and invisible",
            )
        }
        // The big title's collapse takes this band before it is first drawn; any other picker keeps it as it is.
        NewChatScreen.noteBand(header, band)
        abr.addView(
            band, insertAt,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, total).apply {
                gravity = Gravity.TOP
            },
        )
        pickerBandRef = WeakReference(band)
        XposedBridge.log("[$TAG] contact picker band inserted at " + insertAt + " (" + total + "px)")
    }
    band.params.tintColor = glassTint(convBandAlpha())
    val lp = band.layoutParams as? FrameLayout.LayoutParams ?: return
    if (lp.height != total) {
        lp.height = total
        band.layoutParams = lp
    }
}

private var meTabContainerRef: WeakReference<View>? = null

private val meTabAt = IntArray(2)

private val meTabHeaderAt = IntArray(2)

private var meTabHeaderRef: WeakReference<View>? = null

private val meTabPaneTag = tagKey("wathemer-me-tab-pane")

/** A stamped card on me_tab_container's box behind the profile block; the page scrolls, so a fixed panel or a full-bounds frost would not fit. */
internal fun ensureMeTabCard(container: View) {
    meTabContainerRef = WeakReference(container)
    val host = container.rootView?.findViewById<View>(android.R.id.content) as? FrameLayout ?: return
    if (host.getTag(meTabPaneTag) != null) return
    if (!host.isAttachedToWindow) return
    host.setTag(meTabPaneTag, true)
    val d = host.resources.displayMetrics.density
    val g = GlassBubblePane(host.context)
    g.params = GlassParams(d).apply {
        blurRadius = d * BLUR_DP
        cornerRadius = d * CARD_RADIUS_DP
        refractionEnabled = true
        bevelFraction = BEVEL_FRACTION
        depthRatio = DEPTH_RATIO
        maxDisplacePx = d * DISPLACE_DP
        fresnelStrength = 0.5f
        tintColor = glassTintColor
        ios = iosGlassFor(host)
    }
    g.tint = { glassTintColor }
    g.backdrop = { bubbleBackdrop(g) }
    g.placement = { bubblePlacement(g) }
    g.dim = { 0f }
    g.rimColor = glassTint(BUBBLE_RIM_ALPHA)
    g.rimWidth = d
    g.collect = { out -> collectMeTabCard(out) }
    g.onGeometryChanged = { markWallpaperGeometryDirty() }
    host.addView(
        g, 0,
        FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
        ),
    )
    XposedBridge.log("[$TAG] me tab profile card inserted")
}

private fun collectMeTabCard(out: RectList) {
    val c = meTabContainerRef?.get() ?: return
    if (!c.isShown || c.width <= 0 || c.height <= 0) return
    val side = c.dp(CARD_INSET_DP)
    val gap = c.dp(CARD_GAP_DP)
    c.getLocationOnScreen(meTabAt)
    // Clamped under the header: its motion scene pins it while the block collapses, so an unclamped rect rides over the capsule.
    var top = meTabAt[1] + gap
    // Re-resolved when the cache is dead or from another window: a detached header reads isShown false and the clamp stops silently.
    var header = meTabHeaderRef?.get()
    if (header == null || !header.isAttachedToWindow || header.rootView !== c.rootView) {
        header = c.rootView?.findViewById(
            c.resources.waId("wds_search_bar", c.context.packageName),
        )
        meTabHeaderRef = header?.let { WeakReference(it) }
    }
    if (header != null && header.isShown && header.height > 0) {
        header.getLocationOnScreen(meTabHeaderAt)
        top = maxOf(top, meTabHeaderAt[1] + header.height + gap)
    }
    val bottom = (meTabAt[1] + c.height).toFloat()

    // The clip FIRST, never behind an early return: a skipped frame leaves the last value standing.
    // A later sibling than the header, so it paints over it once that fill is gone.
    val cl = side.toInt()
    val ct = (top - meTabAt[1]).toInt().coerceIn(0, c.height)
    val cr = c.width - side.toInt()
    val cb = c.height
    // Capped at half the height: a bigger radius yields an outline that cannot clip.
    val radius = minOf(c.dp(CARD_RADIUS_DP), (cb - ct) / 2f).coerceAtLeast(0f)
    val provider = c.outlineProvider as? CardOutline
    if (provider == null) {
        c.outlineProvider = CardOutline(cl, ct, cr, cb, radius)
        c.invalidateOutline()
    } else if (provider.set(cl, ct, cr, cb, radius)) {
        // Gated on a real move: unconditional from this per-frame path it schedules frames forever.
        c.invalidateOutline()
    }
    // Asserted every sync, never once: a retained page clears it on return and the block bleeds.
    if (!c.clipToOutline) c.clipToOutline = true
    // Collapsed far enough that nothing of the block is left below the header.
    if (bottom <= top) return
    out.add(meTabAt[0] + side, top, meTabAt[0] + c.width - side, bottom)
}

// Weak values: the pane is a child of its key, and a strong value would pin a dead window's tree.
private val wdsBarPanes = WeakHashMap<ViewGroup, WeakReference<GlassView>>()

private val wdsBackAt = IntArray(2)

private val wdsRect = Rect()

private val wdsOwnerAt = IntArray(2)

internal val wdsBarTag = tagKey("wathemer-wds-search-bar")

private val locationBarTag = tagKey("wathemer-location-search-bar")

private val locationBandAt = IntArray(2)

private val locationBandAbrAt = IntArray(2)

/** The send-location root paints the accent colour, which shows once the bar's fill is cleared. */
internal fun armLocationHeader(anchor: View) {
    val res = anchor.resources
    val pkg = anchor.context.packageName
    val mainId = res.waId("main", pkg)
    val barId = res.waId("wds_search_bar", pkg)
    if (mainId == 0 || barId == 0) return
    anchor.rootView?.findViewById<View>(mainId)?.let { clearBg(it, "send location root") }
    // A band is the wallpaper's blur; with no wallpaper it would be a grey wash.
    if (wallpaperUnderlay(anchor).isEmpty()) return
    anchor.rootView?.findViewById<View>(barId)?.setTag(locationBarTag, true)
}

/** One band per window from the top edge to the bar's bottom, kept in folderBands so the capsule's tint splits with it. */
internal fun syncLocationBand(bar: View, label: String = "send location") {
    if (bar.width <= 0 || bar.height <= 0 || actionBarRootId == 0) return
    val abr = bar.rootView?.findViewById<View>(actionBarRootId) as? FrameLayout ?: return
    bar.getLocationOnScreen(locationBandAt)
    abr.getLocationOnScreen(locationBandAbrAt)
    val total = locationBandAt[1] - locationBandAbrAt[1] + bar.height
    if (total <= 0) return
    var band = folderBands[abr]?.get()
    if (band == null || band.parent !== abr) {
        val under = wallpaperUnderlay(abr)
        if (under.isEmpty()) return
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
        // Directly after the wallpaper and its dim, or the band hides behind them.
        var insertAt = 0
        for (i in 0 until abr.childCount) {
            val c = abr.getChildAt(i)
            if (c === under.firstOrNull() || (under.size > 1 && c === under[1])) insertAt = i + 1
        }
        // A wallpaper lent from another window is no child here, and index 0 is its place.
        if (insertAt == 0 && under[0].rootView === abr.rootView) logOnce("$label band: wallpaper views are not children of action_bar_root")
        abr.addView(
            band, insertAt,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, total).apply {
                gravity = Gravity.TOP
            },
        )
        folderBands[abr] = WeakReference(band)
        XposedBridge.log("[$TAG] $label band inserted at $insertAt (${total}px)")
    }
    val tint = glassTint(convBandAlpha())
    if (band.params.tintColor != tint) band.params.tintColor = tint
    val lp = band.layoutParams as? FrameLayout.LayoutParams ?: return
    if (lp.height != total) {
        lp.height = total
        band.layoutParams = lp
    }
}

/** Both variants of the live location map; they share one layout. */
private const val LIVE_LOCATION_ACTIVITY = "com.whatsapp.group.product.location.GroupChatLiveLocations"

/** The live location map reaches no card, folder or bar-holder path, so its bar would sit bare on the wallpaper. */
internal fun armLiveLocationHeader(toolbar: View) {
    val bar = toolbar as? ViewGroup ?: return
    if (activityOf(bar)?.javaClass?.name?.startsWith(LIVE_LOCATION_ACTIVITY) != true) return
    logOnce("live location header armed")
    val sync = Runnable { runCatching { syncLiveLocationHeader(bar) }.onFailure { logOnce("live location header threw: $it") } }
    armSearchLayoutDriver(bar) { sync.run() }
    sync.run()
}

/** WaThemer's own style takes the pages' folder header; iOS style takes circles, as the other iOS headers have. */
private fun syncLiveLocationHeader(bar: ViewGroup) {
    if (!IOS_STYLE) {
        ensureFolderHeader(bar, "live location map")
        return
    }
    syncLocationBand(bar, "live location map")
    val content = bar.rootView?.findViewById<View>(android.R.id.content) as? FrameLayout ?: return
    // Under the column holding the bar, so the bar's own icons draw over the circles.
    var column: View = bar
    while (column.parent !== content) column = column.parent as? View ?: return
    syncHeaderButtons(content, bar, null, column)
}

/** A band behind this header means the capsule takes the remainder of the tint, not all of it. */
private fun headerBandBehind(bar: View): Boolean {
    val abrId = bar.resources.waId("action_bar_root", bar.context.packageName)
    val abr = if (abrId != 0) bar.rootView?.findViewById<View>(abrId) else null
    if (abr != null && folderBands[abr]?.get()?.parent != null) return true
    return pickerBandRef?.get()?.parent != null
}

/** The search_view id covers two unlike bar families; acted on only where the field's parent can hold a pane, else the fill is left alone on purpose, because clearing it with no pane makes the bar invisible. */
internal fun syncSearchViewGlass(field: View) {
    val host = field.parent as? FrameLayout ?: return
    if (field.width <= 0 || field.height <= 0) return

    // The conversation header already carries a pill on this bar; a capsule here is larger and nests behind it.
    if (convHeaderOwns(field)) {
        wdsBarPanes[host]?.get()?.layoutParams?.let { lp ->
            if (lp.width != 0 || lp.height != 0) {
                lp.width = 0
                lp.height = 0
                wdsBarPanes[host]?.get()?.layoutParams = lp
            }
        }
        // The fills still go: the header's pill is the pane that makes taking them safe.
        clearSearchViewFills(field)
        return
    }

    var glass = wdsBarPanes[host]?.get()
    if (glass == null || glass.parent !== host) {
        val under = wallpaperUnderlay(host)
        if (under.isEmpty()) return
        glass = GlassView(host.context).apply {
            underlay = under
            params.apply {
                downsample = DOWNSAMPLE
                blurRadius = host.dp(BLUR_DP)
                refractionEnabled = true
                bevelFraction = BEVEL_FRACTION
                depthRatio = DEPTH_RATIO
                maxDisplacePx = host.dp(DISPLACE_DP)
                fresnelStrength = 0.5f
            }
        }
        host.addView(glass, 0, FrameLayout.LayoutParams(0, 0))
        wdsBarPanes[host] = WeakReference(glass)
        XposedBridge.log("[$TAG] search view capsule inserted")
    }
    // Only now, with a pane behind it, is the fill safe to take.
    clearSearchViewFills(field)
    glass.params.tintColor =
        glassTint(if (headerBandBehind(host)) pickerPillAlpha() else TINT_ALPHA)
    glass.params.ios = iosGlassFor(host)

    // The host's box sideways, not the field's: WhatsApp leaves the field flush left with a wide end margin.
    val side = host.dp(CARD_INSET_DP).toInt()
    val w = host.width - 2 * side
    if (w <= 0) return
    // Down to the bar's trim, or the action pane's lower edge shows under a pane cut to the field.
    val h = maxOf(field.height, host.height - host.dp(BAR_PANE_TRIM_DP).toInt() - field.top)
    val lp = glass.layoutParams as? FrameLayout.LayoutParams ?: return
    if (lp.width != w || lp.height != h ||
        lp.leftMargin != side || lp.topMargin != field.top
    ) {
        lp.width = w
        lp.height = h
        lp.leftMargin = side
        lp.topMargin = field.top
        lp.gravity = Gravity.TOP or Gravity.START
        glass.layoutParams = lp
        glass.params.cornerRadius = h / 2f
    }
}

/** The field's own fill and the inner fills of either family; taking them needs a pane behind the bar. */
private fun clearSearchViewFills(field: View) {
    val res = field.resources
    val pkg = field.context.packageName
    if (field.background != null) clearBg(field, "search_view")
    for (n in listOf("search_edit_frame", "search_plate", "submit_area", "search_view_toolbar")) {
        val id = res.waId(n, pkg)
        if (id == 0) continue
        field.findViewById<View>(id)?.let { if (it.background != null) clearBg(it, n) }
    }
}

/** Runs [sync] on every layout of [view]'s window while it stays attached; the window outlives each search fragment, so the listener leaves with its view. */
internal fun armSearchLayoutDriver(view: View, sync: () -> Unit) {
    if (view.getTag(wdsBarTag) != null) return
    view.setTag(wdsBarTag, true)
    val observer = view.viewTreeObserver
    observer.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
        override fun onGlobalLayout() {
            if (view.isAttachedToWindow) {
                runCatching { sync() }
                return
            }
            // `isAlive` because a dead observer throws on removal; the tag goes too, so a re-attach registers again.
            if (observer.isAlive) observer.removeOnGlobalLayoutListener(this)
            else view.viewTreeObserver.removeOnGlobalLayoutListener(this)
            view.setTag(wdsBarTag, null)
        }
    })
}

/** Several ids reach this one component, so the capsule and its listener arm from here rather than at each id. */
internal fun armWdsSearchBar(bar: FrameLayout, why: String) {
    armSearchLayoutDriver(bar) { syncWdsSearchBar(bar) }
    runCatching { syncWdsSearchBar(bar) }
        .onFailure { logOnce("wds search bar glass threw on " + why + ": " + it) }
}

/** One GlassView capsule per WDSSearchBar, keyed on the component; it swaps a toolbar and a search view, and a stamped rect's light pass would not match a real pill. */
internal fun syncWdsSearchBar(bar: FrameLayout) {
    // First, so the capsule's tint below already sees the band.
    if (bar.getTag(locationBarTag) != null) {
        runCatching { syncLocationBand(bar) }.onFailure { logOnce("send location band threw: $it") }
    }
    if (bar.width <= 0 || bar.height <= 0) return
    val res = bar.resources
    val pkg = bar.context.packageName
    val fieldId = res.waId("wds_search_view", pkg)
    val toolbarId = res.waId("toolbar", pkg)
    val field = (if (fieldId != 0) bar.findViewById<View>(fieldId) else null)
        ?.takeIf { it.isShown && it.height > 0 }
    val toolbar = (if (toolbarId != 0) bar.findViewById<View>(toolbarId) else null)
        ?.takeIf { it.isShown && it.height > 0 }
    // The field wins: while it is up the toolbar is still a child and still measures.
    val owner = field ?: toolbar ?: return
    if (owner.parent !== bar) return
    // Clear both: the field's fill is on backgroundHolder, a child, so clearing the field alone leaves its rounded rect.
    clearBg(owner, "wds search bar")
    val holderId = res.waId("backgroundHolder", pkg)
    (if (holderId != 0) owner.findViewById<View>(holderId) else null)
        ?.let { clearBg(it, "wds search field fill") }

    // One capsule per header: where the folder header already carries the pill, clearing the fills is the whole job.
    if (folderCapsuleOwns(bar)) {
        // Gated on a real change, or this per-layout path writes every frame.
        wdsBarPanes[bar]?.get()?.let { if (it.visibility != View.GONE) it.visibility = View.GONE }
        return
    }

    // The picker's big title gives the bar's two buttons their own glass, so the capsule waits for the search field.
    if (field == null && NewChatScreen.pillsInstead(bar)) {
        wdsBarPanes[bar]?.get()?.let { if (it.visibility != View.GONE) it.visibility = View.GONE }
        return
    }

    var glass = wdsBarPanes[bar]?.get()
    if (glass == null || glass.parent !== bar) {
        val under = wallpaperUnderlay(bar)
        // The fills are already cleared, so a missing pane leaves an invisible bar; never let that be silent.
        if (under.isEmpty()) {
            logOnce("wds search bar: no underlay, so the fill is cleared with no pane behind it")
            return
        }
        glass = GlassView(bar.context).apply {
            underlay = under
            params.apply {
                downsample = DOWNSAMPLE
                blurRadius = bar.dp(BLUR_DP)
                refractionEnabled = true
                bevelFraction = BEVEL_FRACTION
                depthRatio = DEPTH_RATIO
                maxDisplacePx = bar.dp(DISPLACE_DP)
                fresnelStrength = 0.5f
            }
        }
        // Index 0 draws behind the bar's own controls.
        bar.addView(glass, 0, FrameLayout.LayoutParams(0, 0))
        wdsBarPanes[bar] = WeakReference(glass)
        val name = runCatching { res.getResourceEntryName(bar.id) }.getOrNull() ?: "?"
        XposedBridge.log("[$TAG] wds search capsule inserted on " + name)
    }
    if (glass.visibility != View.VISIBLE) glass.visibility = View.VISIBLE
    glass.params.ios = iosGlassFor(bar)
    // A backdrop only if it reaches up here: sampled at our own position, a lower list reads black.
    val list = bar.rootView?.findViewById<View>(android.R.id.list)
    if (list != null) {
        list.getLocationOnScreen(wdsBackAt)
        owner.getLocationOnScreen(wdsOwnerAt)
        // The new chat picker's list runs behind its header, but the band is its one live pane.
        val covers = wdsBackAt[1] <= wdsOwnerAt[1] && !NewChatScreen.listReaches(bar)
        if (covers && glass.backdrop !== list) {
            glass.backdrop = list
        } else if (!covers && glass.backdrop != null) {
            glass.backdrop = null
        }
    }
    glass.params.tintColor =
        glassTint(if (headerBandBehind(bar)) pickerPillAlpha() else TINT_ALPHA)

    // The bar's own box in both states: one box cannot disagree with itself, so the swap shows no join.
    val side = bar.dp(CARD_INSET_DP).toInt()
    val box = wdsRect
    box.set(side, 0, bar.width - side, bar.height)
    if (box.width() <= 0 || box.height() <= 0) return
    val lp = glass.layoutParams as? FrameLayout.LayoutParams ?: return
    if (lp.width != box.width() || lp.height != box.height() ||
        lp.leftMargin != box.left || lp.topMargin != box.top
    ) {
        lp.width = box.width()
        lp.height = box.height()
        lp.leftMargin = box.left
        lp.topMargin = box.top
        lp.gravity = Gravity.TOP or Gravity.START
        glass.layoutParams = lp
        glass.params.cornerRadius = box.height() / 2f
    }
}
