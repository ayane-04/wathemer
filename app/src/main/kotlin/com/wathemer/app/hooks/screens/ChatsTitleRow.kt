// The Chats title and what stands beside it: the compact title on the toolbar's line and the Archived pill.
package com.wathemer.app.hooks.screens

import android.app.Application
import android.content.res.ColorStateList
import android.graphics.Rect
import android.graphics.Typeface
import android.os.SystemClock
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.TouchDelegate
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.wathemer.app.glass.GlassView
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.WaeCompat
import com.wathemer.app.hooks.dispatch.ViewThemeDispatcher
import com.wathemer.app.hooks.glass.TITLE_SP
import com.wathemer.app.hooks.glass.chatsPageOf
import com.wathemer.app.hooks.glass.chatsPages
import com.wathemer.app.hooks.glass.contentRef
import com.wathemer.app.hooks.glass.frostRowCapsule
import com.wathemer.app.hooks.glass.homeHeaderOf
import com.wathemer.app.hooks.glass.homeToolbarId
import com.wathemer.app.hooks.glass.isWaeToolbarText
import com.wathemer.app.hooks.glass.newCardGlass
import com.wathemer.app.hooks.glass.primaryTextColor
import com.wathemer.app.hooks.glass.releaseRowCapsule
import com.wathemer.app.hooks.glass.tagKey
import com.wathemer.app.hooks.glass.toolbarRef
import com.wathemer.app.hooks.waId
import com.wathemer.app.util.ScreenOptions
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/** The pill's own views; the pill is the last child of the title's container, so these live and die with the page. */
internal class PillViews(
    val glass: GlassView,
    val icon: ImageView,
    val label: TextView,
    val count: TextView,
)

internal object ChatsTitleRow {

    private const val COMPACT_SP = 28f
    private const val BAND_MIN_DP = 40f
    private const val PILL_H_DP = 32f
    private const val PILL_GAP_DP = 12f
    private const val PILL_EDGE_DP = 8f
    private const val PILL_SIDE_DP = 16f
    private const val PILL_START_DP = 11f
    private const val PILL_END_DP = 13f
    private const val PILL_ICON_DP = 17f
    private const val PILL_ICON_GAP_DP = 7f
    private const val PILL_COUNT_GAP_DP = 8f
    private const val LOCKED_SIDE_DP = 8f
    private const val LOCKED_INSET_DP = 6f
    private const val PILL_TEXT_SP = 13.5f
    private const val PILL_SLACK_PX = 2
    private const val CAP_CENTRE = 0.36f
    private const val MENU_SHARE = 0.55f
    private const val FIT_RUNS = 2
    private const val AT_REST_PX = 2
    private const val UNDECIDED_MS = 3000L

    var active = false
        private set

    private var compactOn = false
    private var pillOn = false
    private var rowId = 0
    private var labelId = 0
    private var imageId = 0
    private var boxId = 0
    private var counterId = 0
    private var importantId = 0

    /** The Locked chats rows wearing the capsule, so a stop can take it off again. */
    private val lockedRows = ArrayList<WeakReference<View>>()

    /** The selection bar of each window, found at its attach, so no layout pass walks the tree for it. */
    private val actionBars = WeakHashMap<View, WeakReference<View>>()
    private val heightTag = tagKey("wathemer-archived-row-height")
    private val hostAt = IntArray(2)
    private val menuAt = IntArray(2)
    private val hitAt = IntArray(2)
    private val childAt = IntArray(2)

    /** Set on a tab's title while it is in the compact form, so a pass writes only on a change. */
    private val tabFormTag = tagKey("wathemer-tab-title-compact")

    /** Chats' own verdict, which every tab follows so a swipe keeps the size; false until a Chats title has decided. */
    private var chatsCompact = false
    private var tabsFailed = false

    fun arm(app: Application) {
        compactOn = ScreenOpts.on(ScreenOptions.TITLE)
        pillOn = ScreenOpts.on(ScreenOptions.ARCHIVED)
        if (!compactOn && !pillOn) return
        val res = app.resources
        val pkg = app.packageName
        if (compactOn) {
            val barId = res.waId("action_mode_bar", pkg)
            if (barId != 0) ViewThemeDispatcher.onId(barId) { bar -> bar.rootView?.let { actionBars[it] = WeakReference(bar) } }
            HookLog.arm("screens/compactTitle")
            HookLog.arm("screens/compactTabs")
        }
        if (pillOn) {
            rowId = res.waId("conversations_archive_header", pkg)
            labelId = res.waId("archived_row", pkg)
            imageId = res.waId("archived_row_image", pkg)
            boxId = res.waId("content_indicator_container", pkg)
            counterId = res.waId("archive_row_counter", pkg)
            importantId = res.waId("archive_row_important_chat_indicator", pkg)
            if (rowId == 0 || labelId == 0 || imageId == 0 || boxId == 0 || counterId == 0 || importantId == 0) {
                pillOn = false
                HookLog.skip("screens/archivedPill", "an id of the Archived row did not resolve")
            } else {
                ViewThemeDispatcher.onId(rowId) { row -> runCatching { onRow(row) } }
                HookLog.arm("screens/archivedPill")
                armLockedRow(res, pkg)
            }
        }
        active = compactOn || pillOn
    }

    /** The Locked chats row of the pulled-open header takes the pill's glass in place; moving it beside the title would show a private entry. */
    private fun armLockedRow(res: android.content.res.Resources, pkg: String) {
        val id = res.waId("conversations_locked_header", pkg)
        if (id == 0) {
            HookLog.skip("screens/lockedRow", "conversations_locked_header did not resolve")
            return
        }
        ViewThemeDispatcher.onId(id) { row ->
            // After a stop the feature is off for the process, so a row that attaches later stays as WhatsApp draws it.
            if (!active) return@onId
            runCatching {
                frostRowCapsule(row, LOCKED_SIDE_DP, LOCKED_INSET_DP, "locked row")
                lockedRows.removeAll { it.get() == null }
                if (lockedRows.none { it.get() === row }) lockedRows.add(WeakReference(row))
                HookLog.hit("screens/lockedRow")
            }.onFailure { HookLog.fail("screens/lockedRow", it) }
        }
        HookLog.arm("screens/lockedRow")
    }

    /** After a throw: this half goes off for the process, and every page gets its row, big title and visibility back. */
    fun stop() {
        active = false
        for (page in chatsPages.values.toMutableList()) {
            val st = ChatsHeaderScreen.peek(page.host.get() ?: continue) ?: continue
            runCatching {
                for (i in st.rows.indices) st.rows[i].get()?.let { setRowHidden(it, false) }
                st.pill?.let { show(it, false) }
                val tv = st.title?.get() ?: return@runCatching
                val lp = tv.layoutParams as? LinearLayout.LayoutParams
                if (st.compactNow && lp != null) {
                    style(tv, lp, st.clearance, false)
                    tv.layoutParams = lp
                }
                st.compactNow = false
                tv.visibility = View.VISIBLE
            }
        }
        runCatching { toolbarOf()?.let { if (it.touchDelegate is PillTouch) it.touchDelegate = null } }
        runCatching {
            for (w in lockedRows) w.get()?.let { releaseRowCapsule(it) }
            lockedRows.clear()
        }
    }

    // ── The title ──
    /** Called as the page's title is built: restyles it to sit on the toolbar's line, and remembers it for the pill. */
    fun dress(container: ViewGroup, tv: TextView, lp: LinearLayout.LayoutParams, clearance: Int) {
        val host = chatsPageOf(container)?.host?.get() ?: return
        val st = ChatsHeaderScreen.stateOf(host)
        st.title = WeakReference(tv)
        st.clearance = clearance
        st.compactNow = false
        resetFit(st)
        if (compactOn && roomForCompact(tv, clearance) && !waeNameInToolbar()) {
            style(tv, lp, clearance, true)
            st.compactNow = true
            HookLog.hit("screens/compactTitle")
        }
        chatsCompact = st.compactNow
    }

    /** Only where the passed clearance is the toolbar's own band: a title that rides inside the container's padding has no line to join. */
    private fun roomForCompact(tv: View, clearance: Int): Boolean = clearance >= BAND_MIN_DP * tv.resources.displayMetrics.density

    private fun style(tv: TextView, lp: ViewGroup.MarginLayoutParams, clearance: Int, compact: Boolean) {
        val d = tv.resources.displayMetrics.density
        val side = (16f * d).toInt()
        if (compact) {
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, COMPACT_SP)
            tv.gravity = Gravity.START or Gravity.CENTER_VERTICAL
            tv.setPadding(side, 0, side, (4f * d).toInt())
            lp.height = clearance
            lp.topMargin = 0
        } else {
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, TITLE_SP)
            tv.gravity = Gravity.START or Gravity.TOP
            tv.setPadding(side, (2f * d).toInt(), side, (10f * d).toInt())
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
            lp.topMargin = clearance
        }
    }

    private fun resetFit(st: HeaderState) {
        st.fit = 0
        st.pending = 0
        st.pendingRuns = 0
    }

    /** One pass for one page, title first: the pill reads where it ended up. */
    fun syncPage(host: ViewGroup, st: HeaderState) {
        if (!active) return
        val tv = st.title?.get()
        if (compactOn && tv != null) syncCompact(host, st, tv)
        if (pillOn) syncPill(host, st, tv)
    }

    private fun syncCompact(host: ViewGroup, st: HeaderState, tv: TextView) {
        val want = roomForCompact(tv, st.clearance) && !waeNameInToolbar()
        if (want != st.compactNow) {
            val lp = tv.layoutParams as? LinearLayout.LayoutParams
            if (lp != null) {
                style(tv, lp, st.clearance, want)
                tv.layoutParams = lp
                st.compactNow = want
                resetFit(st)
                if (want) HookLog.hit("screens/compactTitle") else HookLog.skip("screens/compactTitle", "no free line on the toolbar")
            }
        }
        chatsCompact = st.compactNow
        // The selection bar is clear glass over this line, so the title would show through it.
        val vis = if (st.compactNow && selectionShown(host)) View.INVISIBLE else View.VISIBLE
        if (tv.visibility != vis) tv.visibility = vis
    }

    /** WaEnhancer's name and bio sit where the compact title would; with the compat switch off they are left alone. */
    private fun waeNameInToolbar(): Boolean {
        if (!WaeCompat.enabled) return false
        val toolbar = toolbarOf() ?: return false
        for (i in 0 until toolbar.childCount) {
            val c = toolbar.getChildAt(i) as? ViewGroup ?: continue
            for (j in 0 until c.childCount) if (isWaeToolbarText(c.getChildAt(j), homeToolbarId)) return true
        }
        return false
    }

    private fun toolbarOf(): ViewGroup? {
        val content = contentRef?.get() ?: return null
        val live = if (homeToolbarId != 0) homeHeaderOf(content)?.findViewById<View>(homeToolbarId) else null
        return (live ?: toolbarRef?.get()) as? ViewGroup
    }

    private fun selectionShown(host: View): Boolean {
        val bar = actionBars[host.rootView]?.get() ?: return false
        return bar.isShown && bar.height > 0
    }

    // ── The other tabs ──
    /** Places one of the other tabs' titles, compact when Chats' is; true when it wrote layout parameters, so the caller waits a pass. */
    fun placeTab(tv: TextView, lp: ViewGroup.MarginLayoutParams, large: Int, compactH: Int): Boolean = try {
        placeTabNow(tv, lp, large, compactH)
    } catch (t: Throwable) {
        // A title that cannot be placed goes back to its large form, and the tabs stay large.
        tabsFailed = true
        HookLog.fail("screens/compactTitle", t)
        false
    }

    private fun placeTabNow(tv: TextView, lp: ViewGroup.MarginLayoutParams, large: Int, compactH: Int): Boolean {
        val want = active && compactOn && chatsCompact && !tabsFailed && roomForCompact(tv, compactH)
        val now = tv.getTag(tabFormTag) != null
        var wrote = false
        if (want != now) {
            style(tv, lp, if (want) compactH else large, want)
            tv.setTag(tabFormTag, if (want) true else null)
            if (want) {
                HookLog.hit("screens/compactTabs")
            } else {
                tv.visibility = View.VISIBLE
            }
            wrote = true
        } else {
            val top = if (want) 0 else large
            val height = if (want) compactH else ViewGroup.LayoutParams.WRAP_CONTENT
            if (lp.topMargin != top) {
                lp.topMargin = top
                wrote = true
            }
            if (lp.height != height) {
                lp.height = height
                wrote = true
            }
        }
        // Compact stops short of the toolbar's buttons; a TextView ignores maxWidth under a fixed parent width, so its own width is the limit.
        val width = if (want) tabLimit(tv) else ViewGroup.LayoutParams.MATCH_PARENT
        if (lp.width != width) {
            lp.width = width
            wrote = true
        }
        val ellipsis = if (want) TextUtils.TruncateAt.END else null
        if (tv.ellipsize != ellipsis) tv.ellipsize = ellipsis
        // The selection bar is clear glass over this line, so the title would show through it.
        if (want) {
            val vis = if (selectionShown(tv)) View.INVISIBLE else View.VISIBLE
            if (tv.visibility != vis) tv.visibility = vis
        }
        return wrote
    }

    /** A compact tab title's width, the share of its page that the pill's fallback uses; the page's own width until the page is laid out. */
    private fun tabLimit(tv: View): Int {
        val page = (tv.parent as? View)?.width ?: 0
        return if (page > 0) (page * MENU_SHARE).toInt() else ViewGroup.LayoutParams.MATCH_PARENT
    }

    // ── The Archived pill ──
    private fun onRow(row: View) {
        val host = chatsPageOf(row)?.host?.get() ?: return
        val st = ChatsHeaderScreen.stateOf(host)
        if (st.rows.none { it.get() === row }) st.rows.add(WeakReference(row))
        // Hidden at attach, before its first draw, once there is a title to stand beside.
        if (hiding(host, st)) setRowHidden(row, true)
    }

    private fun hiding(host: View, st: HeaderState): Boolean =
        active && st.title?.get() != null && st.fit != -1 && host.layoutDirection != View.LAYOUT_DIRECTION_RTL

    /** The row stays in the list at no height, so WhatsApp keeps feeding it the count and the click. */
    private fun setRowHidden(row: View, hidden: Boolean) {
        val lp = row.layoutParams ?: return
        if (hidden) {
            if (lp.height == 0) return
            if (row.getTag(heightTag) == null) row.setTag(heightTag, lp.height)
            lp.height = 0
        } else {
            val own = row.getTag(heightTag) as? Int ?: return
            if (lp.height != 0) return
            lp.height = own
        }
        row.layoutParams = lp
    }

    /** The row WhatsApp shows, by its own visibility: a row scrolled out of the list is detached but still the one that counts. */
    private fun liveRow(st: HeaderState): View? {
        for (i in st.rows.indices) {
            val v = st.rows[i].get() ?: continue
            if (v.visibility == View.VISIBLE) return v
        }
        return null
    }

    private fun syncPill(host: ViewGroup, st: HeaderState, tv: TextView?) {
        st.rows.removeAll { it.get() == null }
        val hide = hiding(host, st)
        for (i in st.rows.indices) st.rows[i].get()?.let { setRowHidden(it, hide) }
        val live = if (tv != null && host.layoutDirection != View.LAYOUT_DIRECTION_RTL) liveRow(st) else null
        if (tv == null || live == null) {
            st.pill?.let { show(it, false) }
            return
        }
        // A pill that cannot be placed must not leave the row hidden with nothing in its stead.
        if (st.fit == 0 && pageOnScreen(host)) {
            val now = SystemClock.uptimeMillis()
            if (st.undecidedSince == 0L) {
                st.undecidedSince = now
            } else if (now - st.undecidedSince > UNDECIDED_MS) {
                st.fit = -1
                HookLog.skip("screens/archivedPill", "the pill could not be placed, the row stays")
            }
        } else {
            st.undecidedSince = 0L
        }
        val container = tv.parent as? ViewGroup ?: return
        val views = st.pill ?: buildPill(container, st) ?: return
        if (views.glass.parent !== container) return
        mirror(views, live)
        if (!place(host, container, st, tv, views)) return
        // The row WhatsApp turns off during selection takes the pill with it.
        show(views, st.fit == 1 && live.isClickable && !(st.compactNow && selectionShown(host)))
    }

    private fun buildPill(container: ViewGroup, st: HeaderState): PillViews? {
        if (!container.isAttachedToWindow) return null
        val ctx = container.context
        val d = container.resources.displayMetrics.density
        val ink = primaryTextColor(ctx)
        val glass = newCardGlass(container)
        glass.params.cornerRadius = PILL_H_DP * d / 2f
        glass.params.enabled = false
        glass.skipOffscreen = true
        glass.visibility = View.GONE
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPaddingRelative((PILL_START_DP * d).roundToInt(), 0, (PILL_END_DP * d).roundToInt(), 0)
        }
        val iconPx = (PILL_ICON_DP * d).roundToInt()
        val icon = ImageView(ctx).apply {
            imageTintList = ColorStateList.valueOf(ink)
            scaleType = ImageView.ScaleType.FIT_CENTER
            visibility = View.GONE
        }
        row.addView(icon, LinearLayout.LayoutParams(iconPx, iconPx).apply { marginEnd = (PILL_ICON_GAP_DP * d).roundToInt() })
        val label = TextView(ctx).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, PILL_TEXT_SP)
            setTextColor(ink)
            typeface = Typeface.create(Typeface.DEFAULT, 500, false)
            includeFontPadding = false
            maxLines = 1
        }
        row.addView(label, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val count = TextView(ctx).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, PILL_TEXT_SP)
            setTextColor(ink)
            typeface = Typeface.create(Typeface.DEFAULT, 600, false)
            includeFontPadding = false
            maxLines = 1
            visibility = View.GONE
        }
        row.addView(
            count,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { marginStart = (PILL_COUNT_GAP_DP * d).roundToInt() },
        )
        glass.addView(row, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        glass.setOnClickListener { openArchive(st) }
        glass.pressSource = glass
        // Last child of the title's own container, so it draws and takes touches over the list; the page's CoordinatorLayout gets no second child.
        container.addView(glass, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, (PILL_H_DP * d).roundToInt()))
        val views = PillViews(glass, icon, label, count)
        st.pill = views
        return views
    }

    /** Words, count and glyph taken from WhatsApp's own row, so what the pill says is what the row would. */
    private fun mirror(v: PillViews, row: View) {
        val name = (row.findViewById<View>(labelId) as? TextView)?.text
        val count = countOf(row)
        var said = false
        if (name != null && !TextUtils.equals(v.label.text, name)) {
            v.label.text = name
            said = true
        }
        if (count == null) {
            if (v.count.visibility != View.GONE) {
                v.count.visibility = View.GONE
                said = true
            }
        } else {
            if (v.count.visibility != View.VISIBLE) v.count.visibility = View.VISIBLE
            if (!TextUtils.equals(v.count.text, count)) {
                v.count.text = count
                said = true
            }
        }
        if (v.icon.drawable == null) {
            val glyph = (row.findViewById<View>(imageId) as? ImageView)?.drawable?.constantState?.newDrawable()?.mutate()
            if (glyph != null) {
                v.icon.setImageDrawable(glyph)
                v.icon.visibility = View.VISIBLE
            }
        }
        if (said) v.glass.contentDescription = if (count == null) v.label.text else "${v.label.text} $count"
    }

    /** The unread count, "@" for an important chat as WhatsApp's row shows it, or nothing. */
    private fun countOf(row: View): CharSequence? {
        val shell = row.findViewById<View>(boxId)
        if (shell == null || shell.visibility != View.VISIBLE) return null
        val counter = row.findViewById<View>(counterId) as? TextView
        if (counter != null && counter.visibility == View.VISIBLE && counter.text.isNotEmpty()) return counter.text
        val flag = row.findViewById<View>(importantId)
        return if (flag != null && flag.visibility == View.VISIBLE) "@" else null
    }

    private fun pillWidth(v: PillViews, d: Float): Int {
        var w = (PILL_START_DP + PILL_END_DP) * d
        if (v.icon.visibility == View.VISIBLE) w += (PILL_ICON_DP + PILL_ICON_GAP_DP) * d
        val name = v.label.text
        w += v.label.paint.measureText(name, 0, name.length)
        if (v.count.visibility == View.VISIBLE) {
            val n = v.count.text
            w += PILL_COUNT_GAP_DP * d + v.count.paint.measureText(n, 0, n.length)
        }
        return ceil(w).toInt() + PILL_SLACK_PX
    }

    /** Seats the pill after the title's words and rules on whether it fits; false until the title is laid out. */
    private fun place(host: ViewGroup, container: ViewGroup, st: HeaderState, tv: TextView, v: PillViews): Boolean {
        val layout = tv.layout ?: return false
        if (tv.width <= 0 || tv.height <= 0 || layout.lineCount == 0) return false
        val lp = v.glass.layoutParams as? LinearLayout.LayoutParams ?: return false
        val d = host.resources.displayMetrics.density
        val w = pillWidth(v, d)
        val h = (PILL_H_DP * d).roundToInt()
        val x = (tv.left + tv.paddingLeft + layout.getLineWidth(0) + PILL_GAP_DP * d).roundToInt()
        val y = (tv.top + tv.baseline - CAP_CENTRE * tv.textSize - h / 2f).roundToInt()
        var right = container.width - PILL_SIDE_DP * d
        // The statuses avatar stack ends this line, so the pill stops short of it or leaves the row in the list.
        StatusOnChats.stackLeftIn(container)?.let { right = minOf(right, it - PILL_EDGE_DP * d) }
        var seated = true
        var judged = true
        if (st.compactNow) {
            // Only the page at rest is held against the toolbar, which belongs to its tab and stands still while a page swipes.
            judged = pageOnScreen(host) && abs(hostAt[0]) <= AT_REST_PX
            if (judged) {
                val toolbar = toolbarOf()
                // With no toolbar, or a toolbar view over the pill that would take its touch, there is no way in, so the row stays.
                val l = hostAt[0] + container.left + x
                val t = hostAt[1] + container.top + y
                seated = toolbar != null && seatDelegate(toolbar) && !toolbarViewUnder(toolbar, l, t, l + w, t + h)
                val menu = if (toolbar != null) menuLeft(toolbar) else null
                right = if (menu != null) menu - (hostAt[0] + container.left) - PILL_EDGE_DP * d else container.width * MENU_SHARE
            }
        }
        if (judged) judge(st, seated && x + w <= right)
        // The pill comes after the list in the container's stack, so its margins lift it back over the title and cancel its own footprint.
        val top = y - stackEnd(container, v.glass)
        val left = x - container.paddingLeft
        val bottom = -(top + h)
        if (lp.width != w || lp.height != h || lp.leftMargin != left || lp.topMargin != top || lp.bottomMargin != bottom) {
            lp.width = w
            lp.height = h
            lp.leftMargin = left
            lp.topMargin = top
            lp.bottomMargin = bottom
            v.glass.layoutParams = lp
        }
        // A margin lands a traversal late, so the residual rides on translation, which the draw after this pass already takes.
        val g = v.glass
        if (g.isLaidOut && g.visibility == View.VISIBLE) {
            val residual = (y - g.top).toFloat()
            if (g.translationY != residual) g.translationY = residual
        }
        return true
    }

    /** Where the stack stands when the pill's turn comes: the end of the nearest preceding child that takes room. */
    private fun stackEnd(container: ViewGroup, pill: View): Int {
        var i = container.indexOfChild(pill) - 1
        while (i >= 0) {
            val c = container.getChildAt(i)
            if (c.visibility != View.GONE) return c.bottom + ((c.layoutParams as? ViewGroup.MarginLayoutParams)?.bottomMargin ?: 0)
            i--
        }
        return container.paddingTop
    }

    /** Two passes in a row must agree before the verdict moves, so a toolbar changing tabs cannot flip the row back and forth. */
    private fun judge(st: HeaderState, fits: Boolean) {
        val verdict = if (fits) 1 else -1
        if (verdict == st.fit) {
            st.pendingRuns = 0
            return
        }
        st.pendingRuns = if (verdict == st.pending) st.pendingRuns + 1 else 1
        st.pending = verdict
        if (st.pendingRuns < FIT_RUNS) return
        st.fit = verdict
        st.pendingRuns = 0
        if (verdict == 1) HookLog.hit("screens/archivedPill") else HookLog.skip("screens/archivedPill", "no room beside the title, the row stays")
    }

    /** Whether this page is the one in view, by its place in the window rather than on the screen; leaves that place in [hostAt]. */
    private fun pageOnScreen(host: View): Boolean {
        if (host.width <= 0) return false
        host.getLocationInWindow(hostAt)
        return abs(hostAt[0]) < host.width / 2
    }

    /** A shown toolbar child, other than the buttons row the fit test already keeps clear, that overlaps the window rect [l],[t],[r],[b]. */
    private fun toolbarViewUnder(toolbar: ViewGroup, l: Int, t: Int, r: Int, b: Int): Boolean {
        for (i in 0 until toolbar.childCount) {
            val c = toolbar.getChildAt(i)
            if (c.visibility != View.VISIBLE || c.width <= 0 || c.height <= 0 || c.javaClass.name.contains("ActionMenuView")) continue
            c.getLocationInWindow(childAt)
            if (childAt[0] < r && childAt[0] + c.width > l && childAt[1] < b && childAt[1] + c.height > t) return true
        }
        return false
    }

    /** Where the toolbar's buttons begin, in the window; null until they are laid out. */
    private fun menuLeft(toolbar: ViewGroup): Float? {
        for (i in 0 until toolbar.childCount) {
            val c = toolbar.getChildAt(i)
            if (c.width > 0 && c.javaClass.name.contains("ActionMenuView")) {
                c.getLocationInWindow(menuAt)
                return menuAt[0].toFloat()
            }
        }
        return null
    }

    private fun show(v: PillViews, shown: Boolean) {
        val g = v.glass
        val want = if (shown) View.VISIBLE else View.GONE
        if (g.visibility == want) return
        g.visibility = want
        // The engine has no visibility test of its own, so a hidden pill would go on capturing.
        g.params.enabled = shown
        if (shown) g.noteActivity()
    }

    private fun openArchive(st: HeaderState) {
        val glass = st.pill?.glass ?: return
        if (!glass.isShown) return
        val row = liveRow(st) ?: return
        // WhatsApp turns the row off during selection; the pill follows it.
        if (!row.isClickable) return
        try {
            row.performClick()
        } catch (t: Throwable) {
            HookLog.fail("screens/archivedPill", t)
        }
    }

    // ── The toolbar's touches ──
    /** The toolbar eats every touch on its line, so a pill under it is reached through the toolbar's own delegate. */
    private fun seatDelegate(toolbar: View): Boolean {
        val have = toolbar.touchDelegate
        if (have is PillTouch) return true
        // Another module's own delegate is left alone.
        if (have != null) return false
        toolbar.touchDelegate = PillTouch(toolbar)
        return true
    }

    /** The shown pill in [toolbar]'s window under a point in window coordinates, which stay right in a scaled or offset window. */
    private fun pillAt(toolbar: View, x: Float, y: Float): GlassView? {
        for (page in chatsPages.values.toMutableList()) {
            val host = page.host.get() ?: continue
            val g = ChatsHeaderScreen.peek(host)?.pill?.glass ?: continue
            if (!g.isShown || g.width <= 0 || g.rootView !== toolbar.rootView) continue
            g.getLocationInWindow(hitAt)
            if (x >= hitAt[0] && x < hitAt[0] + g.width && y >= hitAt[1] && y < hitAt[1] + g.height) return g
        }
        return null
    }

    /** A touch that lands on the pill goes to it, in the pill's own coordinates; every other touch stays the toolbar's. */
    private class PillTouch(private val toolbar: View) : TouchDelegate(Rect(), toolbar) {
        private var target: GlassView? = null
        private val at = IntArray(2)
        private val own = IntArray(2)

        override fun onTouchEvent(event: MotionEvent): Boolean = try {
            route(event)
        } catch (t: Throwable) {
            target = null
            false
        }

        private fun route(event: MotionEvent): Boolean {
            toolbar.getLocationInWindow(own)
            if (event.actionMasked == MotionEvent.ACTION_DOWN) target = pillAt(toolbar, own[0] + event.x, own[1] + event.y)
            val pill = target ?: return false
            pill.getLocationInWindow(at)
            val ox = (own[0] - at[0]).toFloat()
            val oy = (own[1] - at[1]).toFloat()
            event.offsetLocation(ox, oy)
            val handled = try {
                pill.dispatchTouchEvent(event)
            } finally {
                event.offsetLocation(-ox, -oy)
            }
            val a = event.actionMasked
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) target = null
            return handled
        }
    }
}
