// The new chat picker's options: big title, New rows as tiles or chips, section capsules and a letter rail.
package com.wathemer.app.hooks.screens

import android.app.Activity
import android.app.Application
import android.content.res.ColorStateList
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HeaderViewListAdapter
import android.widget.ImageView
import android.widget.ListView
import android.widget.SectionIndexer
import android.widget.TextView
import com.wathemer.app.glass.GlassBubblePane
import com.wathemer.app.glass.GlassView
import com.wathemer.app.glass.RectList
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.glass.BLUR_DP
import com.wathemer.app.hooks.glass.activityOf
import com.wathemer.app.hooks.glass.armSearchLayoutDriver
import com.wathemer.app.hooks.glass.dp
import com.wathemer.app.hooks.glass.fadeHeaderButtons
import com.wathemer.app.hooks.glass.glyphOf
import com.wathemer.app.hooks.glass.headerActionsPaneTag
import com.wathemer.app.hooks.glass.headerBackPaneTag
import com.wathemer.app.hooks.glass.logOnce
import com.wathemer.app.hooks.glass.syncHeaderButtons
import com.wathemer.app.hooks.glass.tagKey
import com.wathemer.app.hooks.icons.keepsOwnColours
import com.wathemer.app.hooks.waId
import com.wathemer.app.util.ScreenOptions
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
import java.lang.ref.WeakReference
import java.util.WeakHashMap

internal object NewChatScreen {
    private const val NAME = "screens/newChat"
    private const val PICKER_ACTIVITY = "com.whatsapp.contact.ui.picker.ContactPicker"
    private const val EXTRA_NEW_CHAT = "show_new_chat_and_community"
    private const val CONTAINER_CLASS = "com.whatsapp.contact.ui.picker.view.ContactPickerHeaderBaseContainer"
    private const val LIST_CLASS = "com.whatsapp.contact.ui.picker.view.PickerListView"
    private const val LIST_CLASS_BUSINESS = "com.whatsapp.contact.ui.picker.ContactPickerListView"
    private const val RAIL_WIDTH_DP = 112f
    private const val INK_ALPHA = 24
    private const val RASTER_SCALE = 4
    private const val BADGE_RASTER_PX = 96

    private var active = false
    private var listClass: Class<*>? = null
    private var containerClass: Class<*>? = null
    private var idsResolved = false
    private var actionIds = IntArray(0)
    private var titleIds = IntArray(0)
    private var endButtonId = 0

    private val decidedKey = tagKey("wathemer-picker-decided")
    private val newChatKey = tagKey("wathemer-picker-new-chat")
    private val titleKey = tagKey("wathemer-picker-title-block")
    private val stripKey = tagKey("wathemer-picker-rows-strip")
    private val stateKey = tagKey("wathemer-picker-screens-state")
    private val pillBarKey = tagKey("wathemer-picker-pill-bar")

    /** On the container that holds the strip, so the card pass knows it is no action row. */
    val stripHostKey = tagKey("wathemer-picker-strip-host")

    private val boxAt = IntArray(2)
    private val lineBox = Rect()

    fun install(app: Application) {
        val title = ScreenOpts.on(ScreenOptions.PICKER_TITLE)
        val rows = ScreenOpts.on(ScreenOptions.PICKER_NEW_ROWS)
        val sections = ScreenOpts.on(ScreenOptions.PICKER_SECTIONS)
        val letters = ScreenOpts.on(ScreenOptions.PICKER_LETTERS)
        if (!title && !rows && !sections && !letters) return
        active = true
        HookLog.arm(NAME, "title=$title rows=${ScreenOpts.of(ScreenOptions.PICKER_NEW_ROWS)} sections=$sections letters=$letters")
        listClass = load(app, LIST_CLASS) ?: load(app, LIST_CLASS_BUSINESS)
        containerClass = load(app, CONTAINER_CLASS)
        if (listClass == null) HookLog.skip("$NAME/headers", "the picker's list class is not in this build")
        if (rows && containerClass == null) HookLog.skip("$NAME/rows", "no header container class in this build")
        if ((title || rows) && listClass != null) hookHeaders()
        // Without glass no picker pane arms the window, so a driver of its own does.
        if (!ScreenOpts.glass) runCatching { ScreensPlainNewChat.install(app) }.onFailure { HookLog.fail("$NAME/plain", it) }
    }

    private fun load(app: Application, name: String): Class<*>? = runCatching { app.classLoader.loadClass(name) }.getOrNull()

    internal fun isNewChat(act: Activity): Boolean =
        act.javaClass.name == PICKER_ACTIVITY && act.intent?.getBooleanExtra(EXTRA_NEW_CHAT, false) == true

    // ── Headers ──
    private fun hookHeaders() {
        runCatching {
            XposedHelpers.findAndHookMethod(
                ListView::class.java, "addHeaderView",
                View::class.java, Any::class.java, Boolean::class.javaPrimitiveType,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        runCatching { beforeHeader(param) }.onFailure { logOnce("picker title header threw: $it") }
                    }

                    override fun afterHookedMethod(param: MethodHookParam) {
                        runCatching { afterHeader(param) }.onFailure { logOnce("picker New rows adoption threw: $it") }
                    }
                },
            )
            HookLog.arm("$NAME/headers")
        }.onFailure { HookLog.fail("$NAME/headers", it) }
    }

    /** The first header of a picker list is ours, so WhatsApp's own land below it. */
    private fun beforeHeader(param: XC_MethodHook.MethodHookParam) {
        val list = param.thisObject as? ListView ?: return
        if (list.getTag(decidedKey) != null) return
        if (listClass?.isInstance(list) != true) return
        // Set first: the add below comes back through this hook.
        list.setTag(decidedKey, true)
        val act = activityOf(list)
        if (act == null) {
            logOnce("picker list has no Activity; the New chat options stand down")
            return
        }
        if (!isNewChat(act)) {
            logOnce("picker list in ${act.javaClass.name} is not the new chat picker; the New chat options stand down")
            return
        }
        list.setTag(newChatKey, true)
        if (!ScreenOpts.on(ScreenOptions.PICKER_TITLE)) return
        val block = PickerTitleBlock(list.context)
        list.addHeaderView(block, null, false)
        list.setTag(titleKey, block)
    }

    /** A header container that holds a New row becomes one tile or chip; WhatsApp's row stays, hidden, as the click target. */
    private fun afterHeader(param: XC_MethodHook.MethodHookParam) {
        if (param.throwable != null) return
        val list = param.thisObject as? ListView ?: return
        if (list.getTag(newChatKey) == null) return
        val mode = ScreenOpts.of(ScreenOptions.PICKER_NEW_ROWS)
        if (mode == ScreenOptions.PICKER_NEW_ROWS.default) return
        val container = param.args[0] as? ViewGroup ?: return
        if (containerClass?.isInstance(container) != true) return
        adopt(list, container, mode == "chips")
    }

    private fun adopt(list: ListView, container: ViewGroup, chips: Boolean) {
        val row = container.getChildAt(0) ?: return
        if (!isActionRow(row)) return
        val source = firstText(row, 0) ?: return
        if (source.text.isNullOrBlank()) return
        // The first row's container hosts the strip: WhatsApp hides and shows these containers as one set.
        val strip = list.getTag(stripKey) as? PickerRowsStrip ?: PickerRowsStrip(container.context, chips, !ScreenOpts.glass).also { s ->
            container.addView(s, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
            container.setTag(stripHostKey, s)
            list.setTag(stripKey, s)
        }
        val glyph = firstImage(row, 0)?.let { glyphFor(it, strip.glyphPx) }
        // No badge without its glyph: an empty disc would read as broken.
        val extra = endButtonOf(row)?.let { b -> badgeGlyph(b)?.let { g -> PickerRowsStrip.Extra(g, b) } }
        strip.addItem(source, glyph, row, extra)
        row.visibility = View.GONE
        // WhatsApp sets every child of a container to the container's visibility when it shows it, so GONE alone does not hold.
        row.layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, 0)
    }

    /** The row's end button when it shows one: New contact's QR scan; the other rows keep theirs GONE. */
    private fun endButtonOf(row: View): ImageView? {
        resolveIds(row)
        if (endButtonId == 0) return null
        val b = row.findViewById<View>(endButtonId) as? ImageView ?: return null
        return if (b.visibility == View.VISIBLE && b.drawable != null) b else null
    }

    private fun resolveIds(v: View) {
        if (idsResolved) return
        idsResolved = true
        val res = v.resources
        val pkg = v.context.packageName
        actionIds = intArrayOf(
            res.waId("menuitem_new_group_row", pkg),
            res.waId("menuitem_new_contact_row", pkg),
            res.waId("menuitem_new_communities_row", pkg),
            res.waId("menuitem_new_event_row", pkg),
            res.waId("menuitem_new_status_row", pkg),
        ).filter { it != 0 }.toIntArray()
        titleIds = intArrayOf(res.waId("header_textview", pkg), res.waId("header_title", pkg)).filter { it != 0 }.toIntArray()
        endButtonId = res.waId("contactpicker_button_two", pkg)
    }

    private fun isActionRow(row: View): Boolean {
        resolveIds(row)
        val id = row.id
        if (id == View.NO_ID) return false
        for (a in actionIds) if (a == id) return true
        return false
    }

    /** The words of a section title row, or null when the row is no title. */
    internal fun titleWordsIn(row: View): TextView? {
        resolveIds(row)
        for (id in titleIds) (row.findViewById<View>(id) as? TextView)?.let { return it }
        return null
    }

    private fun firstText(v: View, depth: Int): TextView? {
        if (v is TextView && !v.text.isNullOrBlank()) return v
        if (depth >= 5 || v !is ViewGroup) return null
        for (i in 0 until v.childCount) firstText(v.getChildAt(i) ?: continue, depth + 1)?.let { return it }
        return null
    }

    private fun firstImage(v: View, depth: Int): ImageView? {
        if (v is ImageView) return v
        if (depth >= 5 || v !is ViewGroup) return null
        for (i in 0 until v.childCount) firstImage(v.getChildAt(i) ?: continue, depth + 1)?.let { return it }
        return null
    }

    // ── The glyph, as a white mask cut to its ink ──
    private fun glyphFor(icon: ImageView, px: Int): Drawable? = runCatching {
        val res = icon.resources
        val src = icon.drawable ?: return@runCatching null
        if (keepsOwnColours(src)) return@runCatching ownColours(res, src, px * RASTER_SCALE)
        // glyphOf hands the same drawable back when it cannot read it, so that one is drawn instead.
        val lifted = glyphOf(res, src)
        val mask = (if (lifted !== src) (lifted as? BitmapDrawable)?.bitmap else null)
            ?: raster(res, src, px * RASTER_SCALE) ?: return@runCatching null
        BitmapDrawable(res, trimToInk(mask))
    }.getOrNull()

    /** A drawable that is no bitmap, drawn white at [size] so it joins the same path. */
    private fun raster(res: Resources, d: Drawable, size: Int): Bitmap? = runCatching {
        val copy = (d.constantState?.newDrawable(res) ?: d).mutate()
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        copy.setBounds(0, 0, size, size)
        copy.setTint(Color.WHITE)
        copy.draw(Canvas(bmp))
        bmp
    }.getOrNull()

    private fun trimToInk(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        var l = w
        var t = h
        var r = -1
        var b = -1
        for (y in 0 until h) {
            for (x in 0 until w) {
                if ((px[y * w + x] ushr 24) <= INK_ALPHA) continue
                if (x < l) l = x
                if (x > r) r = x
                if (y < t) t = y
                if (y > b) b = y
            }
        }
        if (r < l || b < t) return src
        if (l == 0 && t == 0 && r == w - 1 && b == h - 1) return src
        return Bitmap.createBitmap(src, l, t, r - l + 1, b - t + 1)
    }

    /** A small icon as a white mask cut to its ink: drawn white rather than read from its pixels, so a sparse glyph needs no guess. */
    private fun badgeGlyph(button: ImageView): Drawable? = runCatching {
        val res = button.resources
        val src = button.drawable ?: return@runCatching null
        if (keepsOwnColours(src)) return@runCatching ownColours(res, src, BADGE_RASTER_PX)
        val mask = raster(res, src, BADGE_RASTER_PX) ?: return@runCatching null
        BitmapDrawable(res, trimToInk(mask))
    }.getOrNull()

    // A white mask of a colour glyph keeps every painted pixel, so a glyph drawn on a tile becomes a plain square.
    private fun ownColours(res: Resources, d: Drawable, size: Int): Drawable {
        val copy = (d.constantState?.newDrawable(res) ?: d).mutate()
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        copy.setBounds(0, 0, size, size)
        copy.draw(Canvas(bmp))
        return OwnColours(res, trimToInk(bmp))
    }

    /** A colour glyph's picture that ignores the strip's white tint, as the glyph itself does. */
    private class OwnColours(res: Resources, bitmap: Bitmap) : BitmapDrawable(res, bitmap) {
        override fun setTintList(tint: ColorStateList?) = Unit

        override fun setTintBlendMode(blendMode: BlendMode?) = Unit

        override fun setColorFilter(colorFilter: ColorFilter?) = Unit
    }

    // ── The picker window ──
    /** Called on every attach of the picker, from its glass setup or the driver without glass: builds the window's state once, keeps its layout driver armed. */
    internal fun arm(root: ViewGroup, host: FrameLayout, list: ListView, listHost: ViewGroup?) {
        if (!active) return
        var st = list.getTag(stateKey) as? NewChatState
        if (st == null) {
            val act = activityOf(list) ?: return
            if (!isNewChat(act)) return
            val res = root.resources
            val pkg = root.context.packageName
            val barId = res.waId("wds_search_bar", pkg)
            val toolbarId = res.waId("toolbar", pkg)
            val fieldId = res.waId("wds_search_view", pkg)
            val bar = (if (barId != 0) root.findViewById<View>(barId) else null) as? ViewGroup
            val toolbar = (if (toolbarId != 0) bar?.findViewById<View>(toolbarId) else null) as? ViewGroup
            val field = if (fieldId != 0) bar?.findViewById<View>(fieldId) else null
            st = NewChatState(
                list, host, listHost as? FrameLayout, toolbar, field,
                title = ScreenOpts.on(ScreenOptions.PICKER_TITLE),
                rows = ScreenOpts.on(ScreenOptions.PICKER_NEW_ROWS),
                sections = ScreenOpts.on(ScreenOptions.PICKER_SECTIONS),
                letters = ScreenOpts.on(ScreenOptions.PICKER_LETTERS),
            )
            list.setTag(stateKey, st)
            bar?.setTag(pillBarKey, st)
            HookLog.hit("$NAME/window", "new chat picker armed")
        }
        val live: NewChatState = st
        armSearchLayoutDriver(root) { sync(live) }
    }

    /** The state for [list] with this frame's boxes cleared, or null when no option applies to it; runs per pre-draw frame. */
    internal fun frame(list: ListView): NewChatState? {
        val st = list.getTag(stateKey) as? NewChatState ?: return null
        st.begin()
        return st
    }

    /** True while the bar's two buttons carry the glass in place of the full capsule, once one of them exists. */
    internal fun pillsInstead(bar: View): Boolean {
        val st = bar.getTag(pillBarKey) as? NewChatState ?: return false
        val tb = st.toolbar ?: return false
        return st.titleLive && (hasPane(tb, headerBackPaneTag) || hasPane(tb, headerActionsPaneTag))
    }

    /** True while this bar's picker has pulled its list up behind the header. */
    internal fun listReaches(bar: View): Boolean = (bar.getTag(pillBarKey) as? NewChatState)?.let { it.extra > 0 } == true

    private fun hasPane(tb: View, key: Int): Boolean = (tb.getTag(key) as? WeakReference<*>)?.get() != null

    private fun sync(st: NewChatState) {
        val list = st.list
        if (!list.isAttachedToWindow) return
        val searching = st.searching()
        // Apart, so one part that throws does not stop the others on every pass.
        if (st.title) runCatching { syncTitle(st, searching) }.onFailure { logOnce("picker title sync threw: $it") }
        if (st.rows) runCatching { adoptLate(st) }.onFailure { logOnce("picker New rows late adoption threw: $it") }
        val strip = list.getTag(stripKey) as? PickerRowsStrip
        runCatching { strip?.upkeep() }.onFailure { logOnce("picker New rows upkeep threw: $it") }
        if (st.rows) checkRows(st, strip)
        if (st.letters) runCatching { syncRail(st, searching) }.onFailure { logOnce("picker letter rail sync threw: $it") }
    }

    /** The same adoption through the adapter's header views, once, for a list whose header hook never saw the rows. */
    private fun adoptLate(st: NewChatState) {
        if (st.rowsScanned || st.list.getTag(stripKey) != null) return
        val adapter = st.list.adapter as? HeaderViewListAdapter ?: return
        st.rowsScanned = true
        val chips = ScreenOpts.of(ScreenOptions.PICKER_NEW_ROWS) == "chips"
        for (i in 0 until adapter.headersCount) {
            val v = adapter.getView(i, null, st.list) as? ViewGroup ?: continue
            if (containerClass?.isInstance(v) == true) adopt(st.list, v, chips)
        }
    }

    private fun checkRows(st: NewChatState, strip: PickerRowsStrip?) {
        if (st.rowsChecked || st.list.adapter == null || st.list.childCount == 0) return
        st.rowsChecked = true
        if (strip == null) HookLog.skip("$NAME/rows", "no header container held a New row") else HookLog.hit("$NAME/rows", "${strip.items.size} items")
    }

    // ── Big title and the bar's two buttons ──
    private fun syncTitle(st: NewChatState, searching: Boolean) {
        val block = st.list.getTag(titleKey) as? PickerTitleBlock
        if (block == null) {
            if (!st.titleSkipLogged && st.list.adapter != null) {
                st.titleSkipLogged = true
                HookLog.skip("$NAME/title", "the header hook never added the title")
                st.releaseBand()
            }
            return
        }
        val tb = st.toolbar
        if (tb == null) {
            // Nothing to read the words from or to hide: the stock bar stays, so the block steps aside.
            block.collapse(true)
            st.releaseBand()
            return
        }
        if (!st.titleLive) {
            // Live from the moment the list holds the header, so the first frame already shows one title, not two.
            st.titleLive = true
            HookLog.hit("$NAME/title", "big title in the list")
        }
        st.scanToolbar(tb)
        block.show(st.titleText?.text, st.subtitleText?.text)
        block.collapse(searching)
        // The bar carries no words while the title is in the list; the search field has its own.
        st.titleText?.let { if (it.visibility != View.GONE) it.visibility = View.GONE }
        st.subtitleText?.let { if (it.visibility != View.GONE) it.visibility = View.GONE }
        if (searching) {
            fadeHeaderButtons(tb, 0f)
        } else {
            fadeHeaderButtons(tb, 1f)
            syncPills(st, tb)
        }
        val host = st.listHost
        if (host != null) {
            val collapse = st.collapse ?: PickerCollapse(st, st.list, host, block).also { st.collapse = it }
            collapse.layout(tb, searching)
        } else {
            st.releaseBand()
        }
    }

    /** Back's circle and the actions' capsule, in place of the full-width capsule. */
    private fun syncPills(st: NewChatState, tb: ViewGroup) {
        val host = st.host
        var column: View = tb
        while (column.parent !== host) column = column.parent as? View ?: return
        // Skipped while nothing about the bar moved; this runs on every layout pass of the window.
        var sig = tb.width * 31L + tb.height + tb.top * 961L + host.width * 29791L + if (tb.isShown) 1 else 0
        for (i in 0 until tb.childCount) {
            val c = tb.getChildAt(i) ?: continue
            sig = sig * 31 + c.left + c.width * 7L + c.visibility
            if (c is ViewGroup) sig = sig * 31 + c.childCount
        }
        if (st.pillSig == sig) return
        syncHeaderButtons(host, tb, null, column)
        // After the call, so one that threw is tried again on the next pass.
        st.pillSig = sig
    }

    /** From the picker's band: with the big title on, the collapse owns it from its first frame. */
    internal fun noteBand(bar: View, band: GlassView) {
        val st = bar.getTag(pillBarKey) as? NewChatState ?: return
        st.takeBand(band)
    }

    // ── Letter rail ──
    private fun syncRail(st: NewChatState, searching: Boolean) {
        val host = st.listHost ?: return
        var rail = st.rail
        if (rail == null) {
            val adapter = st.list.adapter ?: return
            val inner = (adapter as? HeaderViewListAdapter)?.wrappedAdapter ?: adapter
            if (inner !is SectionIndexer) {
                if (!st.railSkipLogged) {
                    st.railSkipLogged = true
                    HookLog.skip("$NAME/letters", "the adapter has no section indexer")
                }
                return
            }
            rail = PickerLetterRail(host.context, st.list, !ScreenOpts.glass)
            rail.visibility = View.GONE
            host.addView(
                rail,
                FrameLayout.LayoutParams(host.dp(RAIL_WIDTH_DP).toInt(), FrameLayout.LayoutParams.MATCH_PARENT, Gravity.END),
            )
            st.rail = rail
        }
        val show = !searching && rail.refresh()
        val want = if (show) View.VISIBLE else View.GONE
        if (rail.visibility != want) rail.visibility = want
        if (!show) {
            // Back as WhatsApp had it while the rail is away, for the search results.
            if (st.thumbWasOn) {
                st.thumbWasOn = false
                st.list.isFastScrollEnabled = true
            }
            return
        }
        // The stock thumb and this rail share the end edge, so the thumb stays off.
        if (st.list.isFastScrollEnabled) {
            st.thumbWasOn = true
            st.list.isFastScrollEnabled = false
        }
        val lp = rail.layoutParams as? FrameLayout.LayoutParams
        val clear = st.list.paddingBottom
        if (lp != null && lp.bottomMargin != clear) {
            lp.bottomMargin = clear
            rail.layoutParams = lp
        }
        if (!st.railLogged) {
            st.railLogged = true
            HookLog.hit("$NAME/letters", "letter rail shown")
        }
    }

    /** Fills [out] with the screen box of [tv]'s words as left, top, right, bottom; false when it shows none. */
    internal fun wordsBox(tv: TextView, out: FloatArray): Boolean {
        val lay = tv.layout ?: return false
        val lines = lay.lineCount
        if (lines == 0 || !tv.isShown || tv.text.isNullOrEmpty()) return false
        var left = lay.getLineLeft(0)
        var right = lay.getLineRight(0)
        for (i in 1 until lines) {
            left = minOf(left, lay.getLineLeft(i))
            right = maxOf(right, lay.getLineRight(i))
        }
        tv.getLocationOnScreen(boxAt)
        tv.getLineBounds(0, lineBox)
        out[1] = (boxAt[1] + lineBox.top).toFloat()
        tv.getLineBounds(lines - 1, lineBox)
        out[3] = (boxAt[1] + lineBox.bottom).toFloat()
        out[0] = boxAt[0] + tv.compoundPaddingLeft + left
        out[2] = boxAt[0] + tv.compoundPaddingLeft + right
        return true
    }
}

/** One picker window's New chat options: what is on, the views found for it, and the boxes this frame collects. */
internal class NewChatState(
    val list: ListView,
    val host: FrameLayout,
    val listHost: FrameLayout?,
    val toolbar: ViewGroup?,
    val field: View?,
    val title: Boolean,
    val rows: Boolean,
    val sections: Boolean,
    val letters: Boolean,
) {
    var rail: PickerLetterRail? = null
    var collapse: PickerCollapse? = null
    var band: WeakReference<GlassView>? = null
    var bandHeld = false
    var searchingNow = false
    var titleText: TextView? = null
    var subtitleText: TextView? = null
    var titleLive = false
    var pillSig = 0L
    var rowsChecked = false
    var rowsScanned = false
    var titleSkipLogged = false
    var railSkipLogged = false
    var railLogged = false
    var thumbWasOn = false
    private var scanned = -1
    private var bandOut = false

    private val d = list.resources.displayMetrics.density
    private val padX = d * TITLE_PAD_X_DP
    private val padY = d * TITLE_PAD_Y_DP
    private val titles = WeakHashMap<View, WeakReference<TextView>>()
    private val tmp = FloatArray(4)
    private val at = IntArray(2)

    private val secTop = FloatArray(MAX_SECTIONS)
    private val secBottom = FloatArray(MAX_SECTIONS)
    private var secCount = 0
    private var secOpen = false
    private val boxes = FloatArray(MAX_BOXES * 4)
    private val boxPill = BooleanArray(MAX_BOXES)
    private var boxCount = 0

    /** Whether the search field owns the bar. */
    fun searching(): Boolean {
        val f = field ?: return false
        return f.isShown && f.height > 0
    }

    /** How far the list reaches above its host, so the card clip and the card tops stay where they were before it was pulled up. */
    val extra: Int get() = (-list.top).coerceAtLeast(0)

    /** The picker's band, taken by the collapse for the big title from its first frame: dark until the list scrolls. */
    fun takeBand(b: GlassView) {
        band = WeakReference(b)
        bandHeld = false
        if (title && !bandOut) holdBand()
    }

    fun holdBand() {
        bandOut = false
        val b = band?.get() ?: return
        if (bandHeld) return
        bandHeld = true
        b.setMaterialize(0f)
        b.params.enabled = false
    }

    /** The band back as the picker draws it without the collapse: always on, over the wallpaper only. */
    fun releaseBand() {
        bandOut = true
        if (!bandHeld) return
        bandHeld = false
        val b = band?.get() ?: return
        b.backdrop = null
        b.params.blurRadius = b.dp(BLUR_DP)
        b.params.enabled = true
        b.setMaterialize(1f)
    }

    /** The bar's own title and subtitle, told apart by size; found again when the bar's children change. */
    fun scanToolbar(tb: ViewGroup) {
        if (tb.childCount == scanned && titleText?.parent === tb) return
        scanned = tb.childCount
        var a: TextView? = null
        var b: TextView? = null
        for (i in 0 until tb.childCount) {
            val c = tb.getChildAt(i) as? TextView ?: continue
            if (a == null) a = c else if (b == null) b = c
        }
        if (a != null && b != null && (b.textSize > a.textSize || (b.textSize == a.textSize && b.top < a.top))) {
            val t = a
            a = b
            b = t
        }
        titleText = a
        subtitleText = b
    }

    // ── Per frame ──
    fun begin() {
        secCount = 0
        secOpen = false
        boxCount = 0
        collapse?.follow()
        rail?.follow()
    }

    fun holdsStrip(row: View): Boolean = row.getTag(NewChatScreen.stripHostKey) != null

    /** Classifies a title row for the card pass; remembers its words, held weakly because they live in the row. */
    fun isTitle(row: View): Boolean {
        if (!sections) return false
        val tv = NewChatScreen.titleWordsIn(row) ?: return false
        titles[row] = WeakReference(tv)
        return true
    }

    /** A contact row's extent; consecutive rows form one section until a title row ends it. */
    fun contact(t: Float, b: Float) {
        if (!sections) return
        if (!secOpen) {
            if (secCount >= MAX_SECTIONS) return
            secOpen = true
            secTop[secCount] = t
            secBottom[secCount] = b
            return
        }
        if (t < secTop[secCount]) secTop[secCount] = t
        if (b > secBottom[secCount]) secBottom[secCount] = b
    }

    /** A row the card pass leaves to this object: a title, or the container of the New rows strip. */
    fun take(row: View, kind: Int) {
        if (kind == KIND_TITLE) noteTitle(row) else noteStrip(row)
    }

    private fun noteTitle(row: View) {
        closeSection()
        val tv = titles[row]?.get() ?: return
        if (boxCount >= MAX_BOXES || !NewChatScreen.wordsBox(tv, tmp)) return
        val o = boxCount * 4
        boxes[o] = tmp[0] - padX
        boxes[o + 1] = tmp[1] - padY
        boxes[o + 2] = tmp[2] + padX
        boxes[o + 3] = tmp[3] + padY
        boxPill[boxCount] = true
        boxCount++
    }

    private fun noteStrip(row: View) {
        val s = row.getTag(NewChatScreen.stripHostKey) as? PickerRowsStrip ?: return
        for (i in 0 until s.items.size) {
            if (boxCount >= MAX_BOXES) return
            if (!s.box(i, boxes, boxCount * 4, at)) continue
            boxPill[boxCount] = s.chips
            boxCount++
        }
    }

    private fun closeSection() {
        if (!secOpen) return
        secOpen = false
        if (secCount < MAX_SECTIONS) secCount++
    }

    /** Adds this frame's section cards, tiles, chips and capsules, clamped to the card box the stock groups use. */
    fun flush(out: RectList, left: Float, right: Float, top: Float, bottom: Float, gap: Float) {
        closeSection()
        for (i in 0 until secCount) {
            val t = (secTop[i] + gap).coerceAtLeast(top)
            val b = (secBottom[i] - gap).coerceAtMost(bottom)
            if (b > t) out.add(left, t, right, b)
        }
        for (i in 0 until boxCount) {
            val o = i * 4
            val l = maxOf(boxes[o], left)
            val r = minOf(boxes[o + 2], right)
            val t = maxOf(boxes[o + 1], top)
            val b = minOf(boxes[o + 3], bottom)
            if (r - l < MIN_BOX_PX || b - t < MIN_BOX_PX) continue
            out.add(l, t, r, b, if (boxPill[i]) GlassBubblePane.FLAG_PILL else 0)
        }
    }

    companion object {
        /** Kinds the card pass hands over: a section title row, and the container holding the New rows strip. */
        const val KIND_TITLE = 4
        const val KIND_STRIP = 5

        private const val MAX_SECTIONS = 16
        private const val MAX_BOXES = 24
        private const val MIN_BOX_PX = 4f

        /** How far a section title's capsule reaches past its words, with glass and without. */
        const val TITLE_PAD_X_DP = 10f
        const val TITLE_PAD_Y_DP = 5f
    }
}
