// Statuses on the Chats page: WhatsApp's own strip, our circles row, the avatar stack and the cards row.
package com.wathemer.app.hooks.screens

import android.app.Application
import android.graphics.Rect
import android.view.Menu
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.WaIds
import com.wathemer.app.hooks.WaeCompat
import com.wathemer.app.hooks.dispatch.ViewThemeDispatcher
import com.wathemer.app.hooks.glass.CARD_CONTENT_PAD_DP
import com.wathemer.app.hooks.glass.CARD_GAP_DP
import com.wathemer.app.hooks.glass.CARD_INSET_DP
import com.wathemer.app.hooks.glass.ChatsPage
import com.wathemer.app.hooks.glass.IOS_STYLE
import com.wathemer.app.hooks.glass.TAB_ORDER
import com.wathemer.app.hooks.glass.activityOf
import com.wathemer.app.hooks.glass.chatsPageOf
import com.wathemer.app.hooks.glass.contentRef
import com.wathemer.app.hooks.glass.headerIdPin
import com.wathemer.app.hooks.glass.homeHeaderOf
import com.wathemer.app.hooks.glass.navBarRef
import com.wathemer.app.hooks.glass.offsetDescendantRect
import com.wathemer.app.hooks.glass.pageIndexOf
import com.wathemer.app.hooks.glass.pagerHolderRef
import com.wathemer.app.hooks.glass.tagKey
import com.wathemer.app.hooks.glass.updatesHostRef
import com.wathemer.app.hooks.glass.waeStatusStrip
import com.wathemer.app.hooks.waId
import com.wathemer.app.util.ScreenOptions
import com.wathemer.app.util.TabOrder
import de.robv.android.xposed.XposedHelpers
import kotlin.math.abs

internal object StatusOnChats {

    private const val MODE_WHATSAPP = "whatsapp"
    private const val MODE_CIRCLES = "circles"
    private const val MODE_STACK = "stack"
    private const val MODE_CARDS = "cards"
    private const val PLACE_ABOVE = "above"
    private const val STYLE_TILES = "tiles"

    private var mode = ScreenOptions.CHATS_STATUS.default
    private var above = false
    private var failed = false
    private var barUnread = false

    /** The Updates tab's own-status row and its name label, which hold WhatsApp's word for "My status". */
    private var myRowId = 0
    private var nameId = 0
    private var mineWord = StatusFeed.MINE_LABEL

    /** Marks a container that already has its strip or its decision, so the attach hook does the work once. */
    private val stripTag = tagKey("wathemer-status-strip")

    /** The same mark on a page's host, holding the stack. */
    private val stackTag = tagKey("wathemer-status-stack")

    /** WaEnhancer's IGStatus was seen on a page: WhatsApp's own strip stays off and ours adds nothing. */
    @Volatile var igStatusSeen = false
        private set

    /** WhatsApp's own strip was seen on a page, forced on by a module: ours adds nothing from then on. */
    @Volatile private var nativeSeen = false

    /** The status list's id, which WhatsApp's own strip carries; only held where ours would stand down for it. */
    private var statusListId = 0

    fun install(app: Application) {
        val chosen = ScreenOpts.of(ScreenOptions.CHATS_STATUS)
        if (chosen == ScreenOptions.CHATS_STATUS.default) return
        val coordId = app.resources.waId("conversations_coordinator_layout", app.packageName)
        if (coordId == 0) {
            HookLog.skip("screens/statusOnChats", "the chats page's coordinator id is missing")
            return
        }
        when (chosen) {
            MODE_WHATSAPP -> StatusNative.install(app)
            MODE_CIRCLES, MODE_CARDS, MODE_STACK -> {
                // Without glass the home page is found by the plain callers' own ids, so the rows wait for those.
                if (!ScreenOpts.glass && !ScreensPlainChats.arm(app)) {
                    HookLog.skip("screens/statusOnChats", "the chats page's ids are missing")
                    return
                }
                if (!StatusFeed.install(app)) {
                    HookLog.skip("screens/statusOnChats", "the status model is unresolved")
                    return
                }
                // Tiles draw no card, so a strip in the card would sit on bare wallpaper: it stands above whatever the placement says.
                above = ScreenOpts.of(ScreenOptions.CHATS_STATUS_PLACE) == PLACE_ABOVE || ScreenOpts.of(ScreenOptions.LIST_STYLE) == STYLE_TILES
                myRowId = app.resources.waId("my_status_row_container", app.packageName)
                nameId = app.resources.waId("contact_name", app.packageName)
                if (!ScreenOpts.glass) ScreensPlainChats.watchUpdates(app)
            }
            else -> return
        }
        if (chosen == MODE_STACK && ScreenOpts.on(ScreenOptions.TITLE)) {
            HookLog.skip("screens/statusOnChats/stack", "the Compact title sits on the toolbar's line, where the stack has no room")
        }
        // WhatsApp's own strip comes in after the page is up, so ours also watches for its list.
        if (WaeCompat.enabled && chosen != MODE_WHATSAPP) {
            statusListId = app.resources.waId("status_list", app.packageName)
            if (statusListId != 0) {
                ViewThemeDispatcher.onId(statusListId) { v -> guarded { onNativeList(v) } }
                HookLog.arm("compat/nativeStrip")
            }
        }
        mode = chosen
        // The coordinator's own attach: the container below it is not attached yet, so a view added to it joins its attach pass.
        ViewThemeDispatcher.onId(coordId) { host -> guarded { (host as? ViewGroup)?.let { onCoordinator(it) } } }
        HookLog.arm("screens/statusOnChats", chosen + if (chosen != MODE_STACK && above) " above" else "")
    }

    // ── What the glass files ask ──────────────────────────────────────────────────────

    /** The strip of ours among [listParent]'s children, if there is one. */
    fun stripIn(listParent: ViewGroup): View? {
        if (mode != MODE_CIRCLES && mode != MODE_CARDS) return null
        for (i in 0 until listParent.childCount) {
            val c = listParent.getChildAt(i)
            if (c is StatusStripView) return c
        }
        return null
    }

    fun owns(v: View): Boolean = v is StatusStripView

    /** A strip on its own pill stands outside the card, so the card does not grow up to take it in. */
    fun sitsAboveCard(v: View): Boolean = (v as? StatusStripView)?.above == true

    /** In the card: the rows' inset and one pad under the bar. Above it: the card's inset and the card's gap beneath. */
    fun seat(strip: View, side: Int, pad: Int, gap: Int) {
        val s = strip as? StatusStripView ?: return
        val lp = s.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        val inset = if (s.above) side else side + pad
        val top = if (s.above) 0 else pad
        val bottom = if (s.above) gap else 0
        if (lp.leftMargin == inset && lp.rightMargin == inset && lp.topMargin == top && lp.bottomMargin == bottom && lp.height == s.heightPx) return
        lp.leftMargin = inset
        lp.rightMargin = inset
        lp.topMargin = top
        lp.bottomMargin = bottom
        lp.height = s.heightPx
        s.layoutParams = lp
        if (!HookLog.isHit("screens/statusOnChats")) HookLog.hit("screens/statusOnChats", "strip seated")
    }

    /** From the card's layout pass: keeps the stack on the title's line. */
    fun syncPage(page: ChatsPage) {
        if (mode != MODE_STACK) return
        guarded { placeStack(page) }
    }

    // ── Adding the views ─────────────────────────────────────────────────────────────

    private fun onCoordinator(host: ViewGroup) {
        val container = containerIn(host) ?: return
        // Archived reuses this layout without the home header.
        val home = if (ScreenOpts.glass) headerIdPin != 0 && host.rootView?.findViewById<View>(headerIdPin) != null else ScreensPlainChats.isHome(host)
        val list = container.findViewById<View>(android.R.id.list)
        // The forced gate pads the container by the toolbar's height; the glass title already clears it, so the page would sit too low.
        if (ScreenOpts.glass && home && list != null && mode == MODE_WHATSAPP && container.paddingTop > 0) {
            container.setPadding(container.paddingLeft, 0, container.paddingRight, container.paddingBottom)
        }
        // WaEnhancer's strip is the slot's owner when it is there; a second one would stack under it.
        if (waeStatusStrip(container) != null) {
            if (!igStatusSeen) HookLog.skip("screens/statusOnChats", "WaEnhancer's IGStatus holds the slot")
            igStatusSeen = true
            return
        }
        if (!home || list == null) return
        // WhatsApp's own strip, forced on by a module, holds it the same way.
        if (statusListId != 0 && (nativeSeen || nativeStripIn(host, container))) {
            markNative()
            return
        }
        when (mode) {
            MODE_STACK -> addStack(host)
            MODE_CIRCLES, MODE_CARDS -> addStrip(container, list)
        }
    }

    /** Whether the page holds WhatsApp's own strip: a child of the coordinator other than the container, with the status list inside. */
    private fun nativeStripIn(host: ViewGroup, container: ViewGroup): Boolean {
        for (i in 0 until host.childCount) {
            val c = host.getChildAt(i)
            if (c === container || c !is ViewGroup) continue
            if (c.findViewById<View>(statusListId) != null) return true
        }
        return false
    }

    private fun markNative() {
        if (nativeSeen) return
        nativeSeen = true
        HookLog.hit("compat/nativeStrip", "WhatsApp's own strip holds the slot")
    }

    /** WhatsApp adds its strip once the main looper idles, after ours; ours comes out then, outside the attach pass that reports it. */
    private fun onNativeList(list: View) {
        // The Updates tab's cards row carries the same id, with no chats page above it.
        val host = (if (ScreenOpts.glass) chatsPageOf(list)?.host?.get() else ScreensPlainChats.homePageOf(list)) ?: return
        var root: View = list
        while (root.parent !== host) root = root.parent as? View ?: return
        // A list inside the conversations container is not a strip of WhatsApp's.
        if (root === containerIn(host)) return
        markNative()
        host.post { guarded { removeOurs(host) } }
    }

    /** The strip and the stack come out; their tags stay set so the coordinator's next attach adds neither again. */
    private fun removeOurs(host: ViewGroup) {
        containerIn(host)?.let { c ->
            for (i in c.childCount - 1 downTo 0) if (c.getChildAt(i) is StatusStripView) c.removeViewAt(i)
        }
        (host.getTag(stackTag) as? StatusStackView)?.let { stack ->
            host.removeView(stack)
            host.setTag(stackTag, true)
        }
    }

    private fun containerIn(host: ViewGroup): ViewGroup? {
        for (i in 0 until host.childCount) {
            val c = host.getChildAt(i)
            if (c is ViewGroup && WaIds.classIs(c, "ConversationsContainer")) return c
        }
        return null
    }

    /** The strip goes in the container straight above the list, so the list's own extension and the card both see its height. */
    private fun addStrip(container: ViewGroup, list: View) {
        if (container.getTag(stripTag) != null) return
        container.setTag(stripTag, true)
        val index = container.indexOfChild(list)
        if (index < 0) return
        val strip = StatusStripView(container.context, mode == MODE_CARDS, above)
        // Above the list in drawing and touch order, as the search bar is: the extended list covers the strip's place otherwise.
        strip.translationZ = 1f
        val d = container.resources.displayMetrics.density
        container.addView(strip, index, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, strip.heightPx))
        if (ScreenOpts.glass) {
            seat(strip, (CARD_INSET_DP * d).toInt(), (CARD_CONTENT_PAD_DP * d).toInt(), (CARD_GAP_DP * d).toInt())
        } else {
            // Without glass the strip runs full width with no pane.
            ScreensPlainChats.seatStrip(container, list)
            HookLog.hit("screens/statusOnChats", "strip seated")
        }
    }

    private fun addStack(host: ViewGroup) {
        if (host.getTag(stackTag) != null) return
        val stack = StatusStackView(host.context)
        host.addView(stack, host.childCount, ViewGroup.MarginLayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        host.setTag(stackTag, stack)
    }

    private val titleAt = Rect()
    private val hostAt = IntArray(2)
    private val barAt = IntArray(2)

    /** The stack rides the title's line at the page's end; its place is a translation, so moving it never asks for a layout. */
    private fun placeStack(page: ChatsPage) {
        val host = page.host.get() ?: return
        val stack = host.getTag(stackTag) as? StatusStackView ?: return
        val container = page.list?.get()?.parent as? ViewGroup ?: return
        val title = titleOf(container)
        if (title == null || title.height <= 0 || stack.width <= 0 || host.width <= 0) {
            stack.placed = false
            return
        }
        titleAt.set(0, 0, title.width, title.height)
        if (!host.offsetDescendantRect(title, titleAt)) {
            stack.placed = false
            return
        }
        val d = host.resources.displayMetrics.density
        // Layout position plus the two translations a title can wear (its own, and the container's while WhatsApp slides it).
        val shift = title.translationY + container.translationY
        val mid = titleAt.top + shift + title.paddingTop + (title.height - title.paddingTop - title.paddingBottom) / 2f
        // A title on the toolbar's own line shares its end with the menu, so the stack has no room there.
        if (onToolbarLine(host, mid)) {
            stack.placed = false
            return
        }
        // Relative to its laid-out spot: the coordinator puts it at start-top, which is the right edge in RTL, below any inset.
        val left = if (host.layoutDirection == View.LAYOUT_DIRECTION_RTL) 14f * d else host.width - stack.width - 14f * d
        val x = left - stack.left
        val y = mid - stack.height / 2f - stack.top
        if (abs(stack.translationX - x) > 0.5f) stack.translationX = x
        if (abs(stack.translationY - y) > 0.5f) stack.translationY = y
        stack.placed = true
        if (!HookLog.isHit("screens/statusOnChats")) HookLog.hit("screens/statusOnChats", "stack placed")
    }

    /** Whether the y [mid], inside [host], falls in the home header's band. */
    private fun onToolbarLine(host: View, mid: Float): Boolean {
        val bar = contentRef?.get()?.let { homeHeaderOf(it) } ?: return false
        bar.getLocationOnScreen(barAt)
        host.getLocationOnScreen(hostAt)
        return hostAt[1] + mid < barAt[1] + bar.height
    }

    /** The shown avatar stack's left edge in [container]'s pixels; null when none shows beside its title or the page is right to left. */
    fun stackLeftIn(container: ViewGroup): Float? {
        var p = container.parent
        var hops = 0
        while (p is ViewGroup && hops < 6) {
            val stack = p.getTag(stackTag) as? StatusStackView
            if (stack != null) {
                if (!stack.placed || stack.visibility != View.VISIBLE || stack.width <= 0) return null
                if (p.layoutDirection == View.LAYOUT_DIRECTION_RTL) return null
                stackRect.set(0, 0, 0, 0)
                p.offsetDescendantRectToMyCoords(container, stackRect)
                return stack.left + stack.translationX - stackRect.left
            }
            p = p.parent
            hops++
        }
        return null
    }

    private val stackRect = Rect()

    /** The big title is the container's first TextView; the toolbar's own title is not in it. */
    private fun titleOf(container: ViewGroup): TextView? {
        for (i in 0 until container.childCount) {
            val c = container.getChildAt(i)
            if (c is TextView) return c
        }
        return null
    }

    /** WhatsApp's own word for the own status, read off the Updates tab's row once that is up; English until then. */
    fun mineLabel(): String {
        if (myRowId != 0 && nameId != 0) {
            val updates = if (ScreenOpts.glass) updatesHostRef?.get() else ScreensPlainChats.updatesList()
            val row = updates?.findViewById<View>(myRowId)
            val text = (row?.findViewById<View>(nameId) as? TextView)?.text?.toString()?.trim()
            if (!text.isNullOrEmpty() && text.length <= 32) mineWord = text
        }
        return mineWord
    }

    // ── What a tap does ──────────────────────────────────────────────────────────────

    /** A contact's circle opens that contact's statuses in WhatsApp's own viewer. */
    fun openStatus(from: View, key: String) {
        guarded {
            val a = activityOf(from) ?: return@guarded
            a.startActivity(StatusIntents.viewer(a, key))
        }
    }

    /** This account's own circle: its statuses when it has some up, else the composer. */
    fun openMine(from: View) {
        guarded {
            val a = activityOf(from) ?: return@guarded
            a.startActivity(StatusIntents.mine(a, (StatusFeed.current?.mineTotal ?: 0) > 0))
        }
    }

    /** The stack opens the Updates tab: the page index when that page is up, else its place among the tabs the bar holds, else its place in the chosen order. */
    fun openUpdatesTab(from: View) {
        guarded {
            val up = updatesHostRef?.get()?.let { pageIndexOf(it) } ?: -1
            // The bar holds only the tabs WhatsApp shows, in page order, so its answer needs no count and no right-to-left turn.
            val held = if (up >= 0) -1 else TabOrder.pageOf(barTabIds(), TabOrder.Tab.UPDATES)
            val order = TabOrder.shown(TAB_ORDER, IOS_STYLE)
            val place = order.indexOf(TabOrder.Tab.UPDATES)
            // WhatsApp reverses its tabs for right-to-left, and the order here is left to right.
            val index = if (up >= 0) up else if (held >= 0) held else if (place >= 0 && from.layoutDirection == View.LAYOUT_DIRECTION_RTL) order.size - 1 - place else place
            if (index >= 0) selectTab(index)
        }
    }

    /** The tab ids of the bottom bar's items in page order, which are the menu's item ids; empty when the bar cannot say. */
    private fun barTabIds(): List<Int> = runCatching {
        val bar = navBarRef?.get() ?: return@runCatching emptyList<Int>()
        val menu = XposedHelpers.callMethod(bar, "getMenu") as Menu
        List(menu.size()) { menu.getItem(it).itemId }
    }.getOrElse {
        // Once: every tap would say the same.
        if (!barUnread) {
            barUnread = true
            HookLog.skip("screens/statusOnChats/bar", "the bar's menu cannot be read ($it), so the chosen order stands in")
        }
        emptyList<Int>()
    }

    /** Clicks the bottom bar's item at [index] so WhatsApp's own tab change runs; the pager is the fallback when no item answers. */
    private fun selectTab(index: Int) {
        val bar = navBarRef?.get() as? ViewGroup ?: return
        val labelId = bar.resources.waId("navigation_bar_item_small_label_view", bar.context.packageName)
        if (labelId != 0) {
            val labels = ArrayList<View>(5)
            collectLabels(bar, labelId, labels)
            var p: View? = labels.getOrNull(index)
            var hops = 0
            while (p != null && hops < 4) {
                if (p.isClickable) {
                    p.performClick()
                    return
                }
                p = p.parent as? View
                hops++
            }
        }
        val pager = pagerIn(pagerHolderRef?.get() ?: return) ?: return
        // The one-argument setter keeps its name in WhatsApp's ViewPager; the two-argument overload is renamed per build.
        pager.javaClass.getMethod("setCurrentItem", Int::class.javaPrimitiveType).invoke(pager, index)
    }

    /** The home pager inside its holder, by class name up the chain: WhatsApp's androidx classes are not ours to name. */
    private fun pagerIn(v: View): View? {
        var c: Class<*>? = v.javaClass
        while (c != null && c != Any::class.java) {
            if (c.name.contains("ViewPager")) return v
            c = c.superclass
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) pagerIn(v.getChildAt(i) ?: continue)?.let { return it }
        return null
    }

    private fun collectLabels(v: View, id: Int, out: MutableList<View>) {
        if (v.id == id && v is TextView && v.text.isNotBlank()) out.add(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) collectLabels(v.getChildAt(i) ?: continue, id, out)
    }

    private inline fun guarded(block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            if (!failed) {
                failed = true
                HookLog.fail("screens/statusOnChats", t)
            }
        }
    }
}
