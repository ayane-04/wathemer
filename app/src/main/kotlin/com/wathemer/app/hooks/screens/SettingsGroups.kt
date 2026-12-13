// Grouped Settings cards from one stamped pane, and the rounded icon tiles.
package com.wathemer.app.hooks.screens

import android.app.Application
import android.graphics.Outline
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.util.SparseIntArray
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import com.wathemer.app.glass.GlassBubblePane
import com.wathemer.app.glass.GlassParams
import com.wathemer.app.glass.RectList
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.dispatch.ViewThemeDispatcher
import com.wathemer.app.hooks.glass.BEVEL_FRACTION
import com.wathemer.app.hooks.glass.BLUR_DP
import com.wathemer.app.hooks.glass.BUBBLE_RIM_ALPHA
import com.wathemer.app.hooks.glass.CARD_CONTENT_PAD_DP
import com.wathemer.app.hooks.glass.CARD_GAP_DP
import com.wathemer.app.hooks.glass.CARD_RADIUS_DP
import com.wathemer.app.hooks.glass.CardOutline
import com.wathemer.app.hooks.glass.DEPTH_RATIO
import com.wathemer.app.hooks.glass.DISPLACE_DP
import com.wathemer.app.hooks.glass.bubbleBackdrop
import com.wathemer.app.hooks.glass.bubblePlacement
import com.wathemer.app.hooks.glass.dp
import com.wathemer.app.hooks.glass.ensureBgHook
import com.wathemer.app.hooks.glass.forceBg
import com.wathemer.app.hooks.glass.glassTint
import com.wathemer.app.hooks.glass.glassTintColor
import com.wathemer.app.hooks.glass.insideId
import com.wathemer.app.hooks.glass.iosGlassFor
import com.wathemer.app.hooks.glass.logOnce
import com.wathemer.app.hooks.glass.markWallpaperGeometryDirty
import com.wathemer.app.hooks.glass.tagKey
import com.wathemer.app.hooks.waId
import com.wathemer.app.util.ScreenOptions
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
import java.lang.ref.WeakReference

internal object SettingsGroups {

    /** Read by the shared card sync on every pass, so it stays a plain field. */
    @JvmField var grouped = false

    private var tiles = false

    private var scrollId = 0

    private var nestedId = 0

    private var containerId = 0

    private var topDividerId = 0

    private var metaRowId = 0

    private val groupOfId = SparseIntArray()

    // Group numbers; 0 means the id is not in the table.
    private const val G_MONEY = 1
    private const val G_ACCOUNT = 2
    private const val G_PREFS = 3
    private const val G_HELP = 4
    private const val G_META = 5
    private const val G_SHORTCUTS = 6
    private const val G_PROFILE = 7

    /** Rows no table knows join the card above them; with none above they share this one. */
    private const val G_LOOSE_ROW = 8

    /** A banner or any other block beyond the table gets a card of its own, numbered from here. */
    private const val G_BLOCK_BASE = 100

    private val groupTag = tagKey("wathemer-settings-group")

    private val stateTag = tagKey("wathemer-settings-groups")

    private val iconTag = tagKey("wathemer-settings-icon")

    /** On a row whose outline and press fill are ours, holding its [Edge], so a row that collapses gets what it had back. */
    private val trimTag = tagKey("wathemer-settings-trim")

    /** Set once on a column, whose own box and its parents' must not cut a row's press fill, which reaches the card's sides. */
    private val unclipTag = tagKey("wathemer-settings-unclip")

    /** Where a row sits in its card and what the row had before; the provider reads it, so the clip is a pure function of these. */
    private class Edge(val provider: ViewOutlineProvider?, val clips: Boolean) {
        var first = false
        var last = false
        var left = 0
        var right = 0
        var inset = 0
        var radius = 0f

        /** The row's own press fill, and the layer that carries it out to the card's sides. */
        var stock: Drawable? = null
        var wide: LayerDrawable? = null
        var reachL = 0
        var reachR = 0
    }

    /** One provider for every row: the card's rounded rect in the row's own pixels, with the corners that are not the card's pushed out of the row. */
    private val edgeOutline = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            val e = view.getTag(trimTag) as? Edge ?: return
            val r = Math.round(e.radius)
            val top = if (e.first) e.inset else -r
            val bottom = if (e.last) view.height - e.inset else view.height + r
            // The pane rounds no more than half the card's height, so a row that is the whole card does the same.
            outline.setRoundRect(e.left, top, e.right, bottom, minOf(e.radius, (bottom - top) / 2f))
        }
    }

    /** Tallest hairline that is hidden, so no rule floats between cards. */
    private const val HAIRLINE_MAX_DP = 2f

    /** More parents than the column has below the list, so a page that nests it deeper is still reached. */
    private const val UNCLIP_HOPS = 6

    private val rowIds = arrayOf(
        G_PROFILE to arrayOf("profile_info"),
        G_MONEY to arrayOf(
            "settings_connect_with_friends_row", "settings_connection_requests_row", "setting_payments",
            "subscriptions_row_item", "settings_linked_devices_row", "contacts_hub_list_item",
            "business_tools", "meta_verified", "premium_tools",
        ),
        G_ACCOUNT to arrayOf(
            "settings_account_info", "companion_settings_account_info", "privacy_preference", "settings_lists_inflated",
            "settings_favorites_inflated", "settings_live_location", "settings_chat", "setting_payments_wallet",
            "settings_appearance", "settings_broadcasts", "settings_events",
        ),
        G_PREFS to arrayOf(
            "settings_notifications", "settings_ai_agents", "settings_data_usage", "settings_linked_account",
            "settings_sponsor_controls", "settings_aura", "settings_accessibility", "settings_language",
        ),
        G_HELP to arrayOf(
            "settings_help", "settings_report_bug", "settings_debug_new_inflated", "setting_tell_a_friend",
            "settings_early_access_program_inflated", "settings_dogfooding_nudge_inflated",
        ),
        G_SHORTCUTS to arrayOf("bookmarks_horizontal", "bookmarks_vertical"),
    )

    fun install(app: Application) {
        val res = app.resources
        val pkg = app.packageName
        scrollId = res.waId("settings_scroll_view", pkg)
        nestedId = res.waId("settings_nested_scroll_view", pkg)
        containerId = res.waId("container", pkg)
        topDividerId = res.waId("settings_top_divider", pkg)
        metaRowId = res.waId("wfal_settings_row", pkg)
        for ((group, names) in rowIds) {
            for (n in names) {
                val id = res.waId(n, pkg)
                if (id != 0) groupOfId.put(id, group)
            }
        }
        if ((scrollId == 0 && nestedId == 0) || containerId == 0 || groupOfId.size() == 0) {
            HookLog.skip("screens/settingsRows", "settings ids did not resolve")
            return
        }
        grouped = ScreenOpts.on(ScreenOptions.SETTINGS_LIST)
        tiles = ScreenOpts.on(ScreenOptions.SETTINGS_ICONS)
        if (grouped) {
            HookLog.arm("screens/settingsList")
            HookLog.arm("screens/settingsPress")
        }
        if (tiles) {
            HookLog.arm("screens/settingsIcons")
            val iconId = res.waId("row_addon_start", pkg)
            if (iconId != 0) {
                // Glass arms the interceptor that puts the tile back after WDSIcon sets its own shape; without glass this does.
                if (!ScreenOpts.glass) ensureBgHook()
                ViewThemeDispatcher.onId(iconId) { v -> dressIcon(v) }
                keepGlyphWhite(app)
            } else {
                HookLog.skip("screens/settingsIcons", "row_addon_start did not resolve")
            }
        }
    }

    // ── Grouped cards ──────────────────────────────────────────────────────────────

    /** Asked on every card pass, so it is a field read while the option is off. */
    fun active(list: View): Boolean = grouped && (list.id == scrollId || list.id == nestedId) && list.id != 0

    /** Half a gap: cards sit that far inside their rows, so the first still starts a gap below the header. */
    fun listTop(d: Float): Int = (CARD_GAP_DP / 2f * d).toInt()

    private class State(val list: WeakReference<View>) {
        var pane: GlassBubblePane? = null
        var container: WeakReference<ViewGroup>? = null
        var cl = 0
        var ct = 0
        var cr = 0
        var cb = 0
        var seen = false
        val clip = CardOutline(0, 0, 0, 0, 0f)
        val listAt = IntArray(2)
        val paneAt = IntArray(2)
        val boxAt = IntArray(2)
    }

    /** The list's clip box in its own pixels; the pane re-derives its screen clip from it every frame. */
    fun viewport(list: View, host: ViewGroup, cl: Int, ct: Int, cr: Int, cb: Int) {
        val st = (list.getTag(stateTag) as? State) ?: State(WeakReference(list)).also { list.setTag(stateTag, it) }
        st.cl = cl
        st.ct = ct
        st.cr = cr
        st.cb = cb
        st.seen = true
        var column = st.container?.get()
        if (column == null || !column.isAttachedToWindow) {
            column = list.findViewById<View>(containerId) as? LinearLayout
            st.container = column?.let { WeakReference(it) }
        }
        if (column == null) return
        tidy(column)
        if (st.pane?.parent !== host) {
            val frame = host as? FrameLayout ?: run {
                logOnce("grouped settings: ${host.javaClass.simpleName} cannot hold the pane")
                return
            }
            st.pane = makePane(frame, st)
            HookLog.hit("screens/settingsList", "pane in ${host.javaClass.simpleName}")
            logOnce("grouped settings pane inserted")
        }
        // Only with a pane, whose pass widens the rows; a host that cannot hold one keeps its clipping.
        unclip(column, list)
    }

    private fun makePane(host: FrameLayout, st: State): GlassBubblePane {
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
        g.collect = { out -> collect(st, g, out) }
        g.onGeometryChanged = { markWallpaperGeometryDirty() }
        // Cut straight at the viewport, so a card scrolled under the header is sliced rather than rounded off.
        g.outlineProvider = st.clip
        g.clipToOutline = true
        host.addView(g, 0, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        return g
    }

    /** Reads laid-out boxes in pre-draw, so a fling or an appbar collapse needs no layout pass. */
    private fun collect(st: State, pane: GlassBubblePane, out: RectList) {
        val list = st.list.get() ?: return
        val column = st.container?.get() ?: return
        if (!st.seen || !list.isShown) return
        list.getLocationOnScreen(st.listAt)
        pane.getLocationOnScreen(st.paneAt)
        val vl = st.listAt[0] + st.cl
        val vt = st.listAt[1] + st.ct
        val vr = st.listAt[0] + st.cr
        val vb = st.listAt[1] + st.cb
        // Gated on a real move: an unconditional invalidateOutline here schedules the next frame for ever.
        if (st.clip.set(vl - st.paneAt[0], vt - st.paneAt[1], vr - st.paneAt[0], vb - st.paneAt[1], 0f)) pane.invalidateOutline()
        // Search results replace the rows; one card behind them keeps them readable, as the single card does.
        if (!column.isShown || column.width <= 0) {
            out.add(vl.toFloat(), vt.toFloat(), vr.toFloat(), vb.toFloat())
            return
        }
        column.getLocationOnScreen(st.boxAt)
        val d = column.resources.displayMetrics.density
        val pad = CARD_CONTENT_PAD_DP * d
        val half = CARD_GAP_DP / 2f * d
        val radius = CARD_RADIUS_DP * d
        val left = st.boxAt[0] - pad
        val right = st.boxAt[0] + column.width + pad
        var runGroup = 0
        var runTop = 0
        var runBottom = 0
        var open = false
        var blocks = 0
        var prev: View? = null
        var prevFirst = false
        for (i in 0 until column.childCount) {
            val ch = column.getChildAt(i) ?: continue
            if (ch.visibility != View.VISIBLE || ch.height <= 0) continue
            var g = groupOf(ch)
            if (g == 0) g = if (open && isRow(ch)) runGroup else if (isRow(ch)) G_LOOSE_ROW else G_BLOCK_BASE + blocks++
            val joins = open && g == runGroup
            // The previous row is last in its card exactly when this one starts the next.
            prev?.let { trim(it, prevFirst, !joins, column.width, pad, half, radius) }
            prev = ch
            prevFirst = !joins
            if (joins) {
                runBottom = ch.bottom
                continue
            }
            if (open) emit(out, left, right, st.boxAt[1], runTop, runBottom, half)
            runGroup = g
            runTop = ch.top
            runBottom = ch.bottom
            open = true
        }
        prev?.let { trim(it, prevFirst, true, column.width, pad, half, radius) }
        if (open) emit(out, left, right, st.boxAt[1], runTop, runBottom, half)
    }

    /** Every row's press fill reaches the card's sides, and the first and last row's clip rounds it to the card's corners. */
    private fun trim(row: View, first: Boolean, last: Boolean, columnWidth: Int, pad: Float, half: Float, radius: Float) {
        var edge = row.getTag(trimTag) as? Edge
        val inset = Math.round(half)
        // A row shorter than the inset it would lose while it collapses keeps what it had.
        if (row.height <= 2 * inset) {
            if (edge != null) {
                narrow(row, edge)
                row.outlineProvider = edge.provider
                row.clipToOutline = edge.clips
                row.setTag(trimTag, null)
            }
            return
        }
        if (!isRow(row)) return
        var dirty = false
        if (edge == null) {
            edge = Edge(row.outlineProvider, row.clipToOutline)
            row.setTag(trimTag, edge)
            dirty = true
        }
        // The card reaches the content pad past the column's sides, so the row's own pixels start that far inside it.
        val l = -(row.left + Math.round(pad))
        val r = columnWidth - row.left + Math.round(pad)
        // Nothing is allocated at rest: the state is compared, and the outline is only rebuilt when a number moved.
        if (dirty || edge.first != first || edge.last != last || edge.left != l || edge.right != r || edge.inset != inset || edge.radius != radius) {
            edge.first = first
            edge.last = last
            edge.left = l
            edge.right = r
            edge.inset = inset
            edge.radius = radius
            dirty = true
        }
        if (row.outlineProvider !== edgeOutline) row.outlineProvider = edgeOutline else if (dirty) row.invalidateOutline()
        if (!row.clipToOutline) row.clipToOutline = true
        widen(row, edge, l, r)
    }

    /** The press fill stops at the row, short of the card's sides; a layer with negative insets carries it out and the outline shapes it. */
    private fun widen(row: View, e: Edge, left: Int, right: Int) {
        val bg = row.background ?: return
        if (row.width <= 0) return
        var wide = e.wide
        if (wide == null || bg !== wide) {
            // WhatsApp setting its fill again is wrapped afresh, and a layer of ours is never wrapped twice.
            wide = LayerDrawable(arrayOf(bg))
            e.stock = bg
            e.wide = wide
            e.reachL = Int.MIN_VALUE
            row.background = wide
            // Swapping the background cleared the fill's callback; the layer holds the fill, so point it back at the layer.
            bg.callback = wide
            HookLog.hit("screens/settingsPress", "row")
        }
        // The right inset is how far the card reaches past the row's own width, negative because it grows the layer.
        val reachR = row.width - right
        if (e.reachL != left || e.reachR != reachR) {
            val placed = e.reachL != Int.MIN_VALUE
            wide.setLayerInset(0, left, 0, reachR, 0)
            e.reachL = left
            e.reachR = reachR
            // setLayerInset lays no layer out, so a layer already placed is placed again by moving the layer's own bounds off and back.
            if (placed && !wide.bounds.isEmpty) {
                val b = wide.bounds
                val l = b.left
                val t = b.top
                val rt = b.right
                val bt = b.bottom
                wide.setBounds(l, t, rt + 1, bt)
                wide.setBounds(l, t, rt, bt)
            }
        }
    }

    /** Gives the row back the press fill it had before [widen]. */
    private fun narrow(row: View, e: Edge) {
        val wide = e.wide ?: return
        if (row.background === wide) row.background = e.stock
        e.wide = null
        e.stock = null
    }

    private fun emit(out: RectList, left: Float, right: Float, originY: Int, top: Int, bottom: Int, half: Float) {
        val t = originY + top + half
        val b = originY + bottom - half
        if (b - t > half * 2f) out.add(left, t, right, b)
    }

    /** Only a known group is remembered: an id can be set late. */
    private fun groupOf(ch: View): Int {
        val seen = ch.getTag(groupTag)
        if (seen is Int) return seen
        var g = groupOfId.get(ch.id, 0)
        if (g == 0 && ch.id == View.NO_ID && metaRowId != 0 && ch is ViewGroup && ch.findViewById<View>(metaRowId) != null) g = G_META
        if (g != 0) ch.setTag(groupTag, g)
        return g
    }

    private fun isRow(ch: View): Boolean = ch.javaClass.name.endsWith(".WDSListItem")

    /** clipChildren and clipToPadding would cut the press fill that reaches past a row, so the column and each parent up to the list clear both, once. */
    private fun unclip(column: ViewGroup, list: View) {
        if (column.getTag(unclipTag) != null) return
        column.setTag(unclipTag, true)
        var v: View? = column
        var hops = 0
        while (v is ViewGroup && hops < UNCLIP_HOPS) {
            if (v.clipChildren) v.clipChildren = false
            if (v.clipToPadding) v.clipToPadding = false
            if (v === list) break
            v = v.parent as? View
            hops++
        }
    }

    /** Hidden, never removed: a rule that sat inside one big card would float between two cards. */
    private fun tidy(column: ViewGroup) {
        for (i in 0 until column.childCount) {
            val ch = column.getChildAt(i) ?: continue
            if (topDividerId != 0 && ch.id == topDividerId) {
                if (ch.visibility == View.VISIBLE) ch.visibility = View.INVISIBLE
                continue
            }
            if (ch !is ViewGroup || groupOf(ch) != G_META) continue
            val limit = ch.dp(HAIRLINE_MAX_DP)
            for (j in 0 until ch.childCount) {
                val k = ch.getChildAt(j) ?: continue
                if (k.javaClass == View::class.java && k.visibility == View.VISIBLE && k.height in 1..limit.toInt()) k.visibility = View.INVISIBLE
            }
        }
    }

    // ── Icon tiles ─────────────────────────────────────────────────────────────────

    /** Light and dark end of each group's tile: coral, amber, teal, indigo. */
    private val tileColours = arrayOf(
        intArrayOf(0xFFFF8F7D.toInt(), 0xFFEE5444.toInt()),
        intArrayOf(0xFFFFC866.toInt(), 0xFFEE9A22.toInt()),
        intArrayOf(0xFF55D9C3.toInt(), 0xFF1F9F8D.toInt()),
        intArrayOf(0xFF8493FF.toInt(), 0xFF4B5DDF.toInt()),
    )

    private const val TILE_RADIUS_DP = 12f

    private fun dressIcon(v: View) {
        // Chat rows share this id as their avatar slot, so only WDSIcon images inside the Settings scroller.
        if (v !is ImageView || !v.javaClass.name.endsWith(".WDSIcon")) return
        if (!insideId(v, scrollId, 4) && !insideId(v, nestedId, 4)) return
        val row = v.parent as? View ?: return
        val colours = tileColours[(groupOfId.get(row.id, G_ACCOUNT).coerceIn(G_MONEY, G_HELP)) - 1]
        var tile = v.getTag(iconTag) as? GradientDrawable
        if (tile == null) {
            tile = GradientDrawable(GradientDrawable.Orientation.TL_BR, colours).apply {
                cornerRadius = v.dp(TILE_RADIUS_DP)
                setStroke(1, 0x33FFFFFF)
            }
            v.setTag(iconTag, tile)
            // WDSIcon rebuilds its shape on a style pass, so layout asserts the tile again.
            v.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ -> whiten(view, tile) }
        }
        whiten(v, tile)
        HookLog.hit("screens/settingsIcons", "tile")
    }

    /** WDSIcon sets its glyph colour again on an enabled, variant, shape, size or action change, so a tagged icon always gets white. */
    private fun keepGlyphWhite(app: Application) {
        runCatching {
            XposedHelpers.findAndHookMethod(
                "com.whatsapp.ui.wds.components.icon.WDSIcon", app.classLoader, "setupContentStyle", Int::class.javaPrimitiveType,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if ((param.thisObject as? View)?.getTag(iconTag) != null) param.args[0] = android.R.color.white
                    }
                },
            )
            HookLog.arm("screens/settingsIcons/glyph")
        }.onFailure { HookLog.fail("screens/settingsIcons/glyph", it) }
    }

    private fun whiten(v: View, tile: GradientDrawable) {
        runCatching {
            forceBg(v, tile, "settings icon")
            // The glyph's colour is WDSIcon's own filter, built from a colour resource, so a tint never reaches it.
            XposedHelpers.callMethod(v, "setupContentStyle", android.R.color.white)
        }.onFailure { logOnce("settings icon tile threw: $it") }
    }
}
