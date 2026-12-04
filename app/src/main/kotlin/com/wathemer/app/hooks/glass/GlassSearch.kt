// The search screen: the field's rise, the pill that flies from the home bar and back, the filter
// chips, and the cross-fade that defers WhatsApp's own hide of the home content.
package com.wathemer.app.hooks.glass

import android.app.Application
import android.content.res.ColorStateList
import android.graphics.Rect
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.TextView
import com.wathemer.app.glass.GlassBubblePane
import com.wathemer.app.glass.GlassParams
import com.wathemer.app.glass.GlassView
import com.wathemer.app.glass.RectList
import com.wathemer.app.hooks.WaIds
import com.wathemer.app.hooks.dispatch.ViewThemeDispatcher
import com.wathemer.app.hooks.waId
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import kotlin.math.abs

internal var searchBarRef: WeakReference<View>? = null

internal var searchInputId = 0

internal var searchResultListId = 0

internal var searchDividerId = 0

private var searchToolbarRef: WeakReference<View>? = null

private var searchPanelRef: WeakReference<View>? = null

private var searchLowerOffset = 0

private var searchRaised = false

private val searchWatcherTag = tagKey("wathemer-search-watcher")

private val searchLayoutTag = tagKey("wathemer-search-layout")

internal val homeBarLayoutTag = tagKey("wathemer-home-bar-layout")

/** The home screen's own search bar, in `id/content`'s coordinates. See the writer for why. */
@Volatile internal var homeBarTop = -1

@Volatile internal var homeBarHeight = 0

private var searchEntryPending = false

/** The field's last resting place, recorded continuously: by back-out the fragment is gone with nothing left to measure. */
private var searchFieldRestTop = -1

private var searchFieldRestH = 0

// ── The hand-off ───────────────────────────────────────────────────────────────────────
// The pill starts at the home bar's rect and glides home; animate the transform, never the layout, and no post(), one frame would escape.
private const val SEARCH_ANIM_MS = 380L

private const val SEARCH_MOVE_MS = 260L

/** Resting top as a fraction of the full display, not the keyboard-shrunk window, or the field would move with the keyboard. */
private const val SEARCH_FIELD_TOP_FRACTION = 0.29f

/** Breathing room between the status bar and the raised search field; see [setSearchRaised]. */
private const val SEARCH_RAISED_GAP_DP = 6f

private const val SEARCH_ROW_RADIUS_DP = 14f

/** Runs on every attach of search_fragment; everything is idempotent except the listener registrations, which are tag-guarded. */
internal fun layoutSearchScreen(fragment: View) {
    val root = fragment as? ViewGroup ?: return
    val input = root.findViewById<View>(searchInputId) ?: run {
        logOnce("search: no search_input under search_fragment; layout skipped")
        return
    }
    // The toolbar by structure, not by the generic toolbar id: the direct child holding the input can only be the right row.
    val toolbar = directChildContaining(root, input) ?: run {
        logOnce("search: search_input is not inside a child of search_fragment")
        return
    }
    searchToolbarRef = WeakReference(toolbar)
    alignSearchList(root, toolbar)

    // Re-derived on every attach: it moves with the status-bar inset and rotation.
    val loc = IntArray(2)
    root.getLocationOnScreen(loc)
    val screenH = root.resources.displayMetrics.heightPixels
    searchLowerOffset = ((screenH * SEARCH_FIELD_TOP_FRACTION).toInt() - loc[1]).coerceAtLeast(0)

    // The hairline travels down with the field and cuts across the panel; INVISIBLE, not GONE, so nothing shifts.
    searchDividerId.takeIf { it != 0 }
        ?.let { root.findViewById<View>(it) }
        ?.let { if (it.visibility != View.INVISIBLE) it.visibility = View.INVISIBLE }

    // Read the field rather than assume empty: a relaunch can restore straight into a queried search.
    val hasQuery = searchQueryLength(input) > 0
    searchRaised = !hasQuery          // force the first setSearchRaised past its no-change return
    setSearchRaised(hasQuery, animate = false)
    // Only the empty-query entry gets the hand-off; a restored search had no home bar to travel from.
    searchEntryPending = !hasQuery

    if (input.getTag(searchWatcherTag) == null && input is TextView) {
        input.setTag(searchWatcherTag, true)
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                setSearchRaised(visibleLength(s) > 0)
            }
        })
    }

    injectSearchPanel(toolbar)
    if (toolbar.getTag(searchLayoutTag) == null) {
        toolbar.setTag(searchLayoutTag, true)
        toolbar.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            syncSearchPanel()
            // After syncSearchPanel, never before: until the panel has a size there is nothing to scale from.
            if (searchEntryPending && toolbar.height > 0) {
                searchEntryPending = false
                runCatching { animateSearchEntry(toolbar, root) }
            }
        }
    }
    toolbar.post { syncSearchPanel() }

    // Driven from the list's own layout: it binds long after attach and re-binds on every keystroke.
    root.findViewById<View>(searchResultListId)?.let { list ->
        if (list.getTag(searchLayoutTag) == null) {
            list.setTag(searchLayoutTag, true)
            list.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                runCatching { syncSearchFilters(root) }
            }
            // A scroll driver too: recycling re-binds opaque chips without any layout; pre-draw with an O(1) early-out on child 0's top and identity.
            (list as? ViewGroup)?.let { lv ->
                val observer = lv.viewTreeObserver
                observer.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
                    private var lastTop = Int.MIN_VALUE
                    private var lastFirst = 0
                    override fun onPreDraw(): Boolean {
                        // The observer outlives the fragment: self-remove on detach and clear the tag so the next search re-registers.
                        if (!lv.isAttachedToWindow) {
                            if (observer.isAlive) observer.removeOnPreDrawListener(this)
                            lv.setTag(searchLayoutTag, null)
                            return true
                        }
                        val first = lv.getChildAt(0)
                        val top = first?.top ?: Int.MIN_VALUE
                        val id = System.identityHashCode(first)
                        if (top != lastTop || id != lastFirst) {
                            lastTop = top
                            lastFirst = id
                            runCatching { syncSearchFilters(root) }
                        }
                        return true
                    }
                })
            }
        }
        list.post { runCatching { syncSearchFilters(root) } }
    }
}

// ── The filter chips ───────────────────────────────────────────────────────────────────
// A real Material ChipGroup: wrapping needs singleLine off plus UNSPECIFIED rewritten to AT_MOST, hooked on whichever class declares onMeasure.
private val wrapChipGroups = WeakHashMap<View, Boolean>()

private var chipWrapHooked = false

private fun ensureChipWrapHook(group: View) {
    if (chipWrapHooked) return
    var c: Class<*>? = group.javaClass
    while (c != null) {
        val m = runCatching {
            c.getDeclaredMethod(
                "onMeasure", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
            )
        }.getOrNull()
        if (m != null) {
            chipWrapHooked = true
            m.isAccessible = true
            XposedBridge.hookMethod(m, object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val v = param.thisObject as? View ?: return
                    if (synchronized(wrapChipGroups) { wrapChipGroups[v] } != true) return
                    val spec = param.args[0] as Int
                    if (View.MeasureSpec.getMode(spec) != View.MeasureSpec.UNSPECIFIED) return
                    var size = View.MeasureSpec.getSize(spec)
                    // Fallbacks in trust order: spec size, parent inner width, display; a zero would collapse every chip onto its own line.
                    if (size <= 0) {
                        val p = v.parent as? View
                        if (p != null) size = p.width - p.paddingLeft - p.paddingRight
                    }
                    if (size <= 0) size = v.resources.displayMetrics.widthPixels
                    param.args[0] =
                        View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.AT_MOST)
                }
            })
            XposedBridge.log("[$TAG] chip wrap hook armed on ${c.name}.onMeasure")
            return
        }
        c = c.superclass
    }
    XposedBridge.log("[$TAG] chip wrap FAILED: no onMeasure declared above ${group.javaClass.name}")
}

/** Last ChipGroup [searchChipGroup] found; while it stays attached the scan is skipped. */
private var searchChipGroupRef: WeakReference<ViewGroup>? = null

/** Found by scan, not index (RecyclerView reorders children); re-scanned when the cached ref goes stale, and a miss is normal. */
private fun searchChipGroup(list: ViewGroup): ViewGroup? {
    searchChipGroupRef?.get()?.let { if (it.isAttachedToWindow) return it }
    for (i in 0 until list.childCount) {
        val g = findChipGroup(list.getChildAt(i), 0) ?: continue
        searchChipGroupRef = WeakReference(g)
        logOnce("search filter chips: ChipGroup found (${g.childCount} chips)")
        return g
    }
    return null
}

/** Wrap the filters onto as many rows as they need, query or not: one line hides most of them, and a mode that never toggles cannot get stuck in the wrong one. */
private fun syncSearchFilters(root: ViewGroup) {
    val list = root.findViewById<ViewGroup>(searchResultListId) ?: return
    if (list.childCount == 0) return
    // A miss here is silent and permanent: a renamed ChipGroup or a deeper row stops the chip styling and the wrap.
    val group = searchChipGroup(list) ?: return

    if (synchronized(wrapChipGroups) { wrapChipGroups[group] } != true) {
        ensureChipWrapHook(group)
        synchronized(wrapChipGroups) { wrapChipGroups[group] = true }
        // FlowLayout tests singleLine before wrapping, so the spec rewrite alone changes nothing; reflective, no Material dependency.
        runCatching { XposedHelpers.callMethod(group, "setSingleLine", false) }
            .onFailure { XposedBridge.log("[$TAG] setSingleLine failed: $it") }
        // The scrolling parent must be free to grow, or the extra rows are clipped.
        (group.parent as? View)?.let { p ->
            val lp = p.layoutParams
            if (lp != null && lp.height != ViewGroup.LayoutParams.WRAP_CONTENT) {
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
                p.layoutParams = lp
            }
        }
        group.requestLayout()
        XposedBridge.log("[$TAG] search filters wrapped (${group.childCount} chips)")
    }
    // Re-run every layout, unguarded: recycled chips re-bind and need painting again each time.
    for (i in 0 until group.childCount) {
        runCatching { styleSearchChip(group.getChildAt(i) ?: return@runCatching) }
    }
}

/** The tint the two chip lists were built for; the setters compare by reference, so a fresh equal list would invalidate every chip each layout. */
private var chipCslFor = Int.MIN_VALUE

private var chipFillCsl: ColorStateList? = null

private var chipRimCsl: ColorStateList? = null

/** A Chip drops setBackground on the floor, so [frost] cannot work; setChipBackgroundColor and the stroke pair are the honoured API. */
private fun styleSearchChip(chip: View) {
    if (IOS_STYLE) {
        styleSearchChipIos(chip)
        return
    }
    // No done-guard on purpose: a re-bind restores opaque colours while a done-tag would survive it.
    val key = glassTint(CHIP_ALPHA)
    if (chipFillCsl == null || chipCslFor != key) {
        chipCslFor = key
        chipFillCsl = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(glassTint(CHIP_ALPHA_SELECTED), glassTint(CHIP_ALPHA)),
        )
        chipRimCsl = ColorStateList.valueOf(glassTint(CHIP_RIM_ALPHA))
    }
    val ok = runCatching {
        XposedHelpers.callMethod(chip, "setChipBackgroundColor", chipFillCsl)
        XposedHelpers.callMethod(chip, "setChipStrokeColor", chipRimCsl)
        XposedHelpers.callMethod(chip, "setChipStrokeWidth", chip.dp(1f))
    }.isSuccess
    if (!ok) logOnce("search chip styling failed; Chip API renamed?")
}

/** The mode iOS style's chip lists were built for; the setters compare by reference, as above. */
private var iosChipNight: Boolean? = null

private var iosChipFill: ColorStateList? = null

private var iosChipLine: ColorStateList? = null

private var iosChipInk: ColorStateList? = null

/** iOS style's search chips as WhatsApp for iPhone draws its filter chips: no glass, the checked one green. */
private fun styleSearchChipIos(chip: View) {
    val night = isNight(chip)
    if (iosChipNight != night) {
        val c = iosChipColours(night)
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        iosChipFill = ColorStateList(states, intArrayOf(c[3], c[0]))
        iosChipLine = ColorStateList(states, intArrayOf(c[4], c[1]))
        iosChipInk = ColorStateList(states, intArrayOf(c[5], c[2]))
        iosChipNight = night
    }
    val ok = runCatching {
        XposedHelpers.callMethod(chip, "setChipBackgroundColor", iosChipFill)
        XposedHelpers.callMethod(chip, "setChipStrokeColor", iosChipLine)
        XposedHelpers.callMethod(chip, "setChipStrokeWidth", chip.dp(1f))
        (chip as? TextView)?.let { if (it.textColors !== iosChipInk) it.setTextColor(iosChipInk) }
    }.isSuccess
    if (!ok) logOnce("search chip styling failed; Chip API renamed?")
}

/** Anchored on the class NAME, which R8 keeps; a rename kills this silently, and the missing one-time "found" log is the signal. */
private fun findChipGroup(v: View?, depth: Int): ViewGroup? {
    if (v == null || depth > 4) return null
    if (v is ViewGroup) {
        if (v.javaClass.name.endsWith("chip.ChipGroup")) return v
        for (i in 0 until v.childCount) findChipGroup(v.getChildAt(i), depth + 1)?.let { return it }
    }
    return null
}

/** Visible characters, not text.length: the tokenising field keeps invisible anchor characters, so isNotEmpty lies. */
private fun visibleLength(s: CharSequence?): Int {
    if (s.isNullOrEmpty()) return 0
    var n = 0
    for (c in s) {
        if (c.isWhitespace()) continue
        val type = Character.getType(c)
        if (type == Character.FORMAT.toInt() || type == Character.CONTROL.toInt()) continue
        n++
    }
    return n
}

private fun searchQueryLength(input: View): Int {
    val t = (input as? TextView)?.text
    return visibleLength(t)
}

private fun directChildContaining(parent: ViewGroup, descendant: View): View? {
    var v: View? = descendant
    while (v != null) {
        val p = v.parent
        if (p === parent) return v
        v = p as? View
    }
    return null
}

/** Raise or lower the field with a toolbar top margin; the LinearLayout reflows everything below for free. */
private fun setSearchRaised(raised: Boolean, animate: Boolean = true) {
    if (raised == searchRaised) return
    val toolbar = searchToolbarRef?.get() ?: return
    val lp = toolbar.layoutParams as? ViewGroup.MarginLayoutParams ?: return
    searchRaised = raised
    // Raised means the status inset, not zero, which clipped the field; read live, cutouts and split-screen change it.
    val statusInset = runCatching {
        toolbar.rootWindowInsets?.getInsets(WindowInsets.Type.statusBars())?.top
    }.getOrNull() ?: 0
    val want = if (raised) statusInset + toolbar.dp(SEARCH_RAISED_GAP_DP).toInt() else searchLowerOffset
    val from = lp.topMargin
    if (lp.topMargin != want) {
        lp.topMargin = want
        toolbar.layoutParams = lp
    }
    // Only when already on screen and the margin changed; the first placement of a session is [animateSearchEntry]'s job.
    if (animate && toolbar.height > 0 && from != want) {
        glideSearchBy((from - want).toFloat(), SEARCH_MOVE_MS)
    }
    XposedBridge.log("[$TAG] search field ${if (raised) "raised" else "lowered to $want"}")
}

/** Move field and pill together and settle to zero; [syncSearchPanel] reads layout positions, blind to translation, so they never fight. */
private fun glideSearchBy(delta: Float, duration: Long) {
    val toolbar = searchToolbarRef?.get() ?: return
    val panel = searchPanelRef?.get()
    toolbar.translationY = delta
    panel?.translationY = delta
    toolbar.animate().translationY(0f).setDuration(duration)
        .setInterpolator(searchInterp).start()
    panel?.animate()?.translationY(0f)?.setDuration(duration)
        ?.setInterpolator(searchInterp)?.start()
}

/** The entry hand-off: centres matched, not tops (the bars differ in height), and it bails when the home bar was never seen. */
private fun animateSearchEntry(toolbar: View, root: ViewGroup) {
    if (homeBarTop < 0 || homeBarHeight <= 0 || toolbar.height <= 0) return
    val content = contentRef?.get() ?: return
    // Both sides layout-relative and blind to translation, so the delta is between resting positions, not animation frames.
    val tb = Rect(0, 0, toolbar.width, toolbar.height)
    if (!content.offsetDescendantRect(toolbar, tb)) return
    val delta = (homeBarTop + homeBarHeight / 2f) - (tb.top + tb.height() / 2f)
    if (abs(delta) < 1f) return
    // More than half the screen (more with a bar at the bottom) means a wrong reading; refuse with a log rather than slide in from off-screen.
    if (abs(delta) > com.wathemer.app.hooks.screens.ChatsHeaderScreen.handOffLimit(root.resources.displayMetrics.heightPixels)) {
        XposedBridge.log("[$TAG] search hand-off REFUSED: implausible delta=${delta.toInt()}px")
        return
    }

    val panel = searchPanelRef?.get()
    toolbar.translationY = delta
    panel?.let {
        it.translationY = delta
        if (it.height > 0) {
            it.scaleY = (homeBarHeight.toFloat() / it.height).coerceIn(0.4f, 1f)
        }
    }
    toolbar.animate().translationY(0f).setDuration(SEARCH_ANIM_MS)
        .setInterpolator(searchInterp).start()
    panel?.animate()?.translationY(0f)?.scaleY(1f)?.setDuration(SEARCH_ANIM_MS)
        ?.setInterpolator(searchInterp)?.start()

    // The filters rise in slightly late so the eye follows the pill first.
    root.findViewById<View>(searchResultListId)?.let { list ->
        list.alpha = 0f
        list.translationY = root.dp(20f)
        list.animate().alpha(1f).translationY(0f)
            .setStartDelay(70).setDuration(SEARCH_ANIM_MS)
            .setInterpolator(searchInterp).start()
    }
    XposedBridge.log("[$TAG] search hand-off from home bar (delta=${delta.toInt()}px)")
}

/** The return leg animates the INCOMING bar: the fragment dies in one frame, and an outgoing pill would glide away empty. */
private fun animateHomeBarReturn() {
    // The page on screen owns the return; a second chats page's bar would glide back off-screen.
    val bar = currentChatsPage()?.bar?.get() ?: searchBarRef?.get() ?: return
    if (bar.height <= 0 || searchFieldRestH <= 0 || homeBarTop < 0 || homeBarHeight <= 0) return
    val delta = (searchFieldRestTop + searchFieldRestH / 2f) -
        (homeBarTop + homeBarHeight / 2f)
    if (abs(delta) < 1f) return
    if (abs(delta) > com.wathemer.app.hooks.screens.ChatsHeaderScreen.handOffLimit(bar.resources.displayMetrics.heightPixels)) {
        XposedBridge.log("[$TAG] return hand-off REFUSED: implausible delta=${delta.toInt()}px")
        return
    }
    // A bar at the bottom glides to where it rests by the end, which the window may still be moving as the keyboard goes.
    if (com.wathemer.app.hooks.screens.ChatsHeaderScreen.glideHome(bar, searchFieldRestTop + searchFieldRestH / 2f, SEARCH_ANIM_MS)) {
        XposedBridge.log("[$TAG] return hand-off to the bottom bar")
        return
    }
    bar.animate().cancel()
    bar.translationY = delta
    bar.animate().translationY(0f).setDuration(SEARCH_ANIM_MS)
        .setInterpolator(searchInterp).start()
    XposedBridge.log("[$TAG] return hand-off to home bar (delta=${delta.toInt()}px)")
}

/** The search field's panel, in id/content because the fragment cannot stack children; bound to the toolbar so it leaves with search. */
private fun injectSearchPanel(toolbar: View) {
    val content = contentRef?.get() ?: return
    if (!content.isAttachedToWindow) return
    var glass = searchPanelRef?.get()
    if (glass == null || glass.parent !== content) {
        glass = GlassView(content.context).apply {
            underlay = wallpaperUnderlay(content)
            params.apply {
                downsample = DOWNSAMPLE
                blurRadius = content.dp(BLUR_DP)
                refractionEnabled = true
                bevelFraction = BEVEL_FRACTION
                depthRatio = DEPTH_RATIO
                maxDisplacePx = content.dp(DISPLACE_DP)
                fresnelStrength = 0.5f
                tintColor = glassTintColor
            }
        }
        // Index 0, behind the fragment, so WhatsApp's field and icons keep painting on top.
        content.addView(glass, 0, FrameLayout.LayoutParams(0, 0))
        searchPanelRef = WeakReference(glass)
        XposedBridge.log("[$TAG] search panel inserted")
    }
    // bindPane on every attach, outside the creation branch: each search open brings a new toolbar, and a pane that outlives its anchor must re-bind.
    bindPane(glass, toolbar, "search panel") { animateHomeBarReturn() }
    (glass as? GlassView)?.params?.ios = iosGlassFor(content)

    // Reused across searches, so shed the last session's transform or a cancelled hand-off strands it part-scaled.
    glass.animate().cancel()
    glass.translationY = 0f
    glass.scaleY = 1f
}

/** Track the field's rect. Called on every layout of the toolbar, so it follows the rise. */
private fun syncSearchPanel() {
    val content = contentRef?.get() ?: return
    val glass = searchPanelRef?.get() as? GlassView ?: return
    val toolbar = searchToolbarRef?.get() ?: return
    if (toolbar.width <= 0 || toolbar.height <= 0) return
    val rect = Rect(0, 0, toolbar.width, toolbar.height)
    if (!content.offsetDescendantRect(toolbar, rect)) return
    // The resting place for the return trip; layout coordinates stay truthful mid-glide.
    searchFieldRestTop = rect.top
    searchFieldRestH = rect.height()

    val padV = content.dp(6f).toInt()
    val l = rect.left
    val t = rect.top - padV
    val r = rect.right
    val b = rect.bottom + padV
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

/** Pane in my_search_bar sized to the field (the field cannot stack); backdrop is id/list, refused per frame once WhatsApp seats the bar inside it. */
internal fun injectSearchFieldGlass(inner: View) {
    val bar = inner.parent as? FrameLayout ?: return
    if (bar.getTag(innerGlassTag) != null) return
    if (!bar.isAttachedToWindow) return
    bar.setTag(innerGlassTag, true)

    val glass = GlassView(bar.context).apply {
        backdrop = chatsPageOf(bar)?.list?.get()
        underlay = wallpaperUnderlay(bar)
        params.apply {
            downsample = DOWNSAMPLE
            blurRadius = bar.dp(BLUR_DP)
            refractionEnabled = true
            bevelFraction = BEVEL_FRACTION
            depthRatio = DEPTH_RATIO
            maxDisplacePx = bar.dp(DISPLACE_DP)
            fresnelStrength = 0.4f
            tintColor = glassTint(TINT_ALPHA)
            ios = iosGlassFor(bar)
        }
    }
    bar.addView(glass, 0, FrameLayout.LayoutParams(0, 0))
    val sync = Runnable {
        if (inner.width <= 0 || inner.height <= 0) return@Runnable
        // Resolve, don't remember: a backdrop bound once at construction can end up a detached list, frozen or blank.
        chatsPageOf(bar)?.list?.get()?.let { l -> if (glass.backdrop !== l) glass.backdrop = l }
        val lp = glass.layoutParams as? FrameLayout.LayoutParams ?: return@Runnable
        if (lp.width != inner.width || lp.height != inner.height ||
            lp.leftMargin != inner.left || lp.topMargin != inner.top
        ) {
            lp.width = inner.width
            lp.height = inner.height
            lp.leftMargin = inner.left
            lp.topMargin = inner.top
            glass.layoutParams = lp
            glass.params.cornerRadius = inner.height / 2f
        }
    }
    inner.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> sync.run() }
    inner.post(sync)
    XposedBridge.log("[$TAG] search field pane added (backdrop=id/list)")
}

/** One pane behind the search results, stamping a rounded rect per result row. */
internal fun searchRowGlass(list: View) {
    if (list.getTag(searchRowGlassTag) != null) return
    // isAttachedToWindow is still false inside our own attach hook; tag first so a second attach cannot queue a pane.
    list.setTag(searchRowGlassTag, true)
    list.post { runCatching { insertSearchRowPane(list) }
        .onFailure { XposedBridge.log("[$TAG] insertSearchRowPane threw: $it") } }
}

private fun insertSearchRowPane(list: View) {
    // The fragment and its holder are LinearLayouts, so neither hosts the pane; the same walk as panelGlass.
    var host = list.parent as? ViewGroup
    while (host != null && !canStack(host)) host = host.parent as? ViewGroup
    if (host == null) {
        logOnce("search rows: no stacking ancestor above result_list")
        return
    }
    // The host outlives the list, rebuilt per search open; re-point the surviving pane or panes accumulate, each pinning its dead list.
    (host.getTag(searchRowPaneTag) as? GlassBubblePane)?.let { pane ->
        if (pane.parent === host) {
            pane.collect = { out -> collectSearchRowRects(list, out) }
            XposedBridge.log("[$TAG] search row glass re-bound to new list")
            return
        }
    }
    val d = list.resources.displayMetrics.density
    val pane = GlassBubblePane(host.context).apply {
        params = GlassParams(d).apply {
            blurRadius = list.dp(BLUR_DP)
            cornerRadius = list.dp(SEARCH_ROW_RADIUS_DP)
            refractionEnabled = true
            bevelFraction = BEVEL_FRACTION
            depthRatio = DEPTH_RATIO
            maxDisplacePx = list.dp(DISPLACE_DP)
            fresnelStrength = 0.5f
            tintColor = glassTintColor
            ios = iosGlassFor(list)
        }
        tint = { glassTintColor }
        // Through the list's Activity: the search fragment's own root holds no wallpaper, the same trap as the popup path.
        backdrop = { bubbleBackdrop(list) }
        placement = { bubblePlacement(list) }
        dim = { 0f }
        rimColor = glassTint(BUBBLE_RIM_ALPHA)
        rimWidth = d
        collect = { out -> collectSearchRowRects(list, out) }
        onGeometryChanged = { markWallpaperGeometryDirty() }
    }
    host.addView(
        pane, 0,
        FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
        ),
    )
    host.setTag(searchRowPaneTag, pane)
    XposedBridge.log("[$TAG] search row glass inserted into ${host.javaClass.simpleName}")
}

/** One rect per result row and one capsule per title or empty state, in screen px; skip the chip row by type, never by index, it recycles away. */
private fun collectSearchRowRects(list: View, out: RectList) {
    val group = list as? ViewGroup ?: return
    // One field read that ends the walk once the search closes and its list detaches.
    if (!group.isAttachedToWindow) return
    val inset = 1.5f * list.resources.displayMetrics.density
    for (i in 0 until group.childCount) {
        val row = group.getChildAt(i) as? ViewGroup ?: continue
        if (row is HorizontalScrollView) continue
        if (!row.isShown || row.height <= 0 || row.width <= 0) continue
        // A title or the empty state gets a capsule round its words, not a slab the width of the list.
        val words = searchWordsOf(row)
        if (words != null) {
            if (hugSearchWords(row, words)) {
                out.add(searchHug[0], searchHug[1], searchHug[2], searchHug[3], GlassBubblePane.FLAG_PILL)
            }
            continue
        }
        row.getLocationOnScreen(searchRowAt)
        out.add(
            searchRowAt[0].toFloat(),
            searchRowAt[1] + inset,
            (searchRowAt[0] + row.width).toFloat(),
            searchRowAt[1] + row.height - inset,
        )
    }
}

// ── The titles, the empty state and the Ask pill ───────────────────────────────────────
/** A capsule is this much wider and taller than the words in it. */
private const val SEARCH_CAPSULE_PAD_X_DP = 14f

private const val SEARCH_CAPSULE_PAD_Y_DP = 6f

/** Room kept above and below a section title, so each section reads as its own group. */
private const val SEARCH_TITLE_ABOVE_DP = 8f

private const val SEARCH_TITLE_BELOW_DP = 4f

private var searchNoMatchesId = 0

private var searchTapId = 0

private var searchAskId = 0

private var searchPlainTitleId = 0

private var searchTitleIds = IntArray(0)

private val searchWordsTag = tagKey("wathemer-search-words")

private val searchHug = FloatArray(4)

private val searchBox = FloatArray(4)

private val searchSpan = FloatArray(2)

private val searchLine = Rect()

/** A row that is no result: a section title, or the empty state with the line it may carry under its words. */
private class SearchWords(val main: TextView, val sub: TextView?, val title: Boolean)

/** Held on a row with no words of its own; a view holder keeps its type for life, so a row is classed once. */
private val searchResultRow = Any()

/** The ids the titles and the empty state are found by, and the Ask pill's glass. */
internal fun armSearchResults(app: Application) {
    val res = app.resources
    val pkg = app.packageName
    searchNoMatchesId = res.waId("search_no_matches", pkg)
    searchTapId = res.waId("tap_to_search", pkg)
    searchAskId = res.waId("search_meta_ai_input_send_button", pkg)
    // A server flag picks among several section title builds; the two oldest share a lone text named title.
    searchTitleIds = intArrayOf(res.waId("header_textview", pkg), res.waId("header_title", pkg))
    searchPlainTitleId = res.waId("title", pkg)
    armSearchTitleRoom()
    armSearchAsk(app)
}

/** The list takes the toolbar's side margins, so every row, and the glass it gets, ends where the search pill does. */
private fun alignSearchList(root: ViewGroup, toolbar: View) {
    if (searchResultListId == 0) return
    val list = root.findViewById<View>(searchResultListId) ?: return
    val toolbarLp = toolbar.layoutParams as? ViewGroup.MarginLayoutParams ?: return
    val listLp = list.layoutParams as? ViewGroup.MarginLayoutParams ?: return
    // Relative margins: the list declares marginStart, and resolving it overwrites the left and right ones.
    if (listLp.marginStart == toolbarLp.leftMargin && listLp.marginEnd == toolbarLp.rightMargin) return
    listLp.marginStart = toolbarLp.leftMargin
    listLp.marginEnd = toolbarLp.rightMargin
    list.layoutParams = listLp
    XposedBridge.log("[$TAG] search list inset to the pill (${toolbarLp.leftMargin}, ${toolbarLp.rightMargin} px)")
}

/** A row's words, found once: a section title in any of its builds, or the empty state's search_no_matches. */
private fun searchWordsOf(row: ViewGroup): SearchWords? {
    val held = row.getTag(searchWordsTag)
    if (held === searchResultRow) return null
    if (held is SearchWords) return held
    var title: TextView? = null
    for (id in searchTitleIds) if (title == null) title = textUnder(row, id)
    // The oldest heading is one title text alone in its row; with anything beside it the row is something else.
    if (title == null && row.childCount == 1) {
        val only = row.getChildAt(0) as? TextView
        if (only != null && searchPlainTitleId != 0 && only.id == searchPlainTitleId) title = only
    }
    var found: SearchWords? = null
    if (title != null) {
        found = SearchWords(title, null, true)
    } else {
        val none = textUnder(row, searchNoMatchesId)
        if (none != null) found = SearchWords(none, textUnder(row, searchTapId), false)
    }
    row.setTag(searchWordsTag, found ?: searchResultRow)
    if (found != null) {
        logOnce(if (found.title) "search title capsules: ${WaIds.nameOf(found.main.id)} in ${row.javaClass.simpleName}" else "search empty state capsule")
    }
    return found
}

private fun textUnder(row: ViewGroup, id: Int): TextView? =
    if (id == 0) null else row.findViewById<View>(id) as? TextView

/** [tv]'s words as left and right from the view's own left edge, lines taken together; false when it shows none. */
private fun wordsSpan(tv: TextView, out: FloatArray): Boolean {
    val lay = tv.layout ?: return false
    val lines = lay.lineCount
    if (lines == 0 || !tv.isShown || tv.text.isNullOrEmpty()) return false
    var left = lay.getLineLeft(0)
    var right = lay.getLineRight(0)
    for (i in 1 until lines) {
        left = minOf(left, lay.getLineLeft(i))
        right = maxOf(right, lay.getLineRight(i))
    }
    out[0] = tv.compoundPaddingLeft + left
    out[1] = tv.compoundPaddingLeft + right
    return true
}

/** Fills [out] with the screen rect of [tv]'s words; false when it shows none. */
private fun wordsBox(tv: TextView, out: FloatArray): Boolean {
    if (!wordsSpan(tv, searchSpan)) return false
    tv.getLocationOnScreen(searchRowAt)
    tv.getLineBounds(0, searchLine)
    out[1] = (searchRowAt[1] + searchLine.top).toFloat()
    tv.getLineBounds(tv.layout.lineCount - 1, searchLine)
    out[3] = (searchRowAt[1] + searchLine.bottom).toFloat()
    out[0] = searchRowAt[0] + searchSpan[0]
    out[2] = searchRowAt[0] + searchSpan[1]
    return true
}

/** Centres a title by translation, read in the row's own coordinates: its width depends on a WhatsApp flag. */
private fun centreTitle(row: ViewGroup, tv: TextView) {
    if (tv.parent !== row || !wordsSpan(tv, searchSpan)) return
    val shift = row.width / 2f - (tv.left + tv.translationX + (searchSpan[0] + searchSpan[1]) / 2f)
    // Only on a mismatch: a re-bound title keeps its translation, and a sub-pixel write would invalidate every frame.
    if (abs(shift) >= 1f) tv.translationX += shift
}

/** Fills [searchHug] with the capsule round a row's words, in screen px; false when nothing is showing. */
private fun hugSearchWords(row: ViewGroup, w: SearchWords): Boolean {
    if (w.title) {
        centreTitle(row, w.main)
        giveTitleRoom(row)
    }
    if (!wordsBox(w.main, searchHug)) return false
    val sub = w.sub
    if (sub != null && wordsBox(sub, searchBox)) {
        searchHug[0] = minOf(searchHug[0], searchBox[0])
        searchHug[1] = minOf(searchHug[1], searchBox[1])
        searchHug[2] = maxOf(searchHug[2], searchBox[2])
        searchHug[3] = maxOf(searchHug[3], searchBox[3])
    }
    val density = row.resources.displayMetrics.density
    searchHug[0] -= SEARCH_CAPSULE_PAD_X_DP * density
    searchHug[1] -= SEARCH_CAPSULE_PAD_Y_DP * density
    searchHug[2] += SEARCH_CAPSULE_PAD_X_DP * density
    searchHug[3] += SEARCH_CAPSULE_PAD_Y_DP * density
    return true
}

/** A title takes its room as it attaches, before the list measures it, so no frame shows it unspaced. */
private fun armSearchTitleRoom() {
    if (searchResultListId == 0) return
    ViewThemeDispatcher.onView { v ->
        spaceSearchTitle(v)
        false
    }
}

private fun spaceSearchTitle(row: View) {
    if ((row.parent as? View)?.id != searchResultListId) return
    val group = row as? ViewGroup ?: return
    if (searchWordsOf(group)?.title == true) giveTitleRoom(group)
}

/** The room is the title's own margins, which the list's layout manager counts like an item offset. */
private fun giveTitleRoom(row: ViewGroup) {
    val lp = row.layoutParams as? ViewGroup.MarginLayoutParams ?: return
    val above = row.dp(SEARCH_TITLE_ABOVE_DP).toInt()
    val below = row.dp(SEARCH_TITLE_BELOW_DP).toInt()
    // Only on a mismatch: one build re-sets its margins on every bind, and a row from the pool already has them.
    if (lp.topMargin == above && lp.bottomMargin == below) return
    lp.topMargin = above
    lp.bottomMargin = below
    row.layoutParams = lp
    logOnce("search title room: $above px above, $below px below")
}

/** The Ask pill is added in code to a stub's frame and has no id, so its parent names it. */
private fun isSearchAsk(v: View): Boolean = armed && searchAskId != 0 && (v.parent as? View)?.id == searchAskId

/** The pill takes a control's tint inside WDSButton's own shape, which the button's style pass rebuilds. */
private fun tintSearchAsk(v: View) {
    if (runCatching { tintWdsShape(v.background, chipTint(v)) }.getOrDefault(false)) logOnce("search ask pill on glass")
}

private fun armSearchAsk(app: Application) {
    if (searchAskId == 0) return
    // At attach too: the first style pass runs before the pill has a parent.
    ViewThemeDispatcher.onView { v ->
        if (isSearchAsk(v)) tintSearchAsk(v)
        false
    }
    runCatching {
        val cls = WaIds.clazz(app.classLoader, "com.whatsapp.ui.wds.components.button.WDSButton", "search ask pill")
        if (cls != null) {
            XposedHelpers.findAndHookMethod(
                cls, "setupBackgroundStyle",
                ColorStateList::class.java,
                ColorStateList::class.java,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val v = param.thisObject as? View ?: return
                        if (isSearchAsk(v)) tintSearchAsk(v)
                    }
                },
            )
        }
    }.onFailure { XposedBridge.log("[$TAG] search ask hook threw: $it") }
}

private val searchRowAt = IntArray(2)

private val searchRowGlassTag = tagKey("wathemer-search-row-glass")

private val searchRowPaneTag = tagKey("wathemer-search-row-pane")

private var pagerFadeHooked = false

private val fadeOnHide = WeakHashMap<View, Boolean>()

private val hideInProgress = WeakHashMap<View, Boolean>()

private val applyingHide = WeakHashMap<View, Boolean>()

/** The fade must be hook-driven: WhatsApp shows pager_holder without laying anything of ours out. */
internal fun ensurePagerFadeHook() {
    if (pagerFadeHooked) return
    pagerFadeHooked = true
    runCatching {
        XposedHelpers.findAndHookMethod(
            View::class.java, "setVisibility", Int::class.javaPrimitiveType,
            object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val v = param.thisObject as? View ?: return
                    // First and cheapest: one map probe on a very hot path.
                    if (synchronized(fadeOnHide) { fadeOnHide[v] } != true) return
                    val now = v.visibility
                    param.extra.putInt("wtPrev", now)
                    val want = param.args[0] as Int
                    // A VISIBLE mid-fade must be caught here, before the edge test, which cannot see it while the deferred view still reads VISIBLE.
                    if (want == View.VISIBLE) {
                        cancelHideFade(v)
                        return
                    }
                    if (now != View.VISIBLE) return
                    // Our own re-entrant call from the end of the fade. Let it through.
                    if (synchronized(fadeOnHide) { applyingHide[v] } == true) return
                    param.result = null                    // defer the hide
                    startHideFade(v, want)
                }

                override fun afterHookedMethod(param: MethodHookParam) {
                    val v = param.thisObject as? View ?: return
                    if (synchronized(fadeOnHide) { fadeOnHide[v] } != true) return
                    if ((param.args[0] as Int) != View.VISIBLE) return
                    // Only a real INVISIBLE to VISIBLE edge (previous captured in the before-hook): search opens with a redundant VISIBLE that zeroed the alpha.
                    if (param.extra.getInt("wtPrev") == View.VISIBLE) return
                    v.animate().cancel()
                    v.alpha = 0f
                    v.animate().alpha(1f).setDuration(SEARCH_FADE_MS)
                        .setInterpolator(searchInterp).start()
                }
            },
        )
        XposedBridge.log("[$TAG] home cross-fade hook armed")
    }.onFailure { XposedBridge.log("[$TAG] cross-fade hook FAILED: $it") }
}

/** Defer the hide and dissolve: WhatsApp's own hide lands right after attach, no room to race; panes bound to [v] fade too, they inherit nothing. */
private fun startHideFade(v: View, want: Int) {
    if (synchronized(fadeOnHide) { hideInProgress[v] } == true) return
    synchronized(fadeOnHide) { hideInProgress[v] = true }
    val panes = paneBindings.filter { it.anchor.get() === v }.mapNotNull { it.pane.get() }
    for (p in panes) {
        p.animate().cancel()
        // Glass dissolves its material; only a non-glass pane falls back to an alpha fade.
        (p as? GlassView)?.materializeTo(0f, SEARCH_FADE_MS)
            ?: p.animate().alpha(0f).setDuration(SEARCH_FADE_MS)
                .setInterpolator(searchInterp).start()
    }
    v.animate().cancel()
    v.animate().alpha(0f).setDuration(SEARCH_FADE_MS).setInterpolator(searchInterp)
        .withEndAction {
            synchronized(fadeOnHide) {
                hideInProgress.remove(v)
                applyingHide[v] = true
            }
            runCatching { v.visibility = want }
            synchronized(fadeOnHide) { applyingHide.remove(v) }
            // The panes are deliberately not reset here, they would flash one frame at full alpha; [syncPaneVisibility] resets them.
            v.alpha = 1f
        }.start()
}

/** All four: cancel (drops the pending write), clear hideInProgress, restore anchor and pane alpha; visibility keeps its one writer. */
private fun cancelHideFade(v: View) {
    if (synchronized(fadeOnHide) { hideInProgress[v] } != true) return
    v.animate().cancel()
    v.alpha = 1f
    for (p in paneBindings.filter { it.anchor.get() === v }.mapNotNull { it.pane.get() }) {
        p.animate().cancel()
        p.alpha = 1f
        (p as? GlassView)?.materializeTo(1f, 0L)
    }
    synchronized(fadeOnHide) { hideInProgress.remove(v) }
    logOnce("hide fade retracted; a VISIBLE arrived while the hide was deferred")
}

// The FABs are deliberately never registered here: deferring their everyday hides for the fade feels sticky.
/** Fade this view out with the home screen whenever WhatsApp hides it. */
internal fun registerFadeOnHide(v: View?) {
    if (v == null) return
    synchronized(fadeOnHide) { fadeOnHide[v] = true }
    // No forceHasOverlappingRendering(false): the cost is drawing two screens, not the buffer.
}
