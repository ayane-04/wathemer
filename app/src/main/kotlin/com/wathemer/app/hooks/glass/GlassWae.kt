// WaEnhancer's own widgets on the glass, found by the tags, classes and shapes it gives them and dressed like the surfaces they sit on; its name row without glass too.
package com.wathemer.app.hooks.glass

import android.app.Application
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.ShapeDrawable
import android.graphics.drawable.shapes.RoundRectShape
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.ScrollView
import android.widget.TextView
import com.wathemer.app.glass.GlassView
import com.wathemer.app.hooks.ActivityLifecycle
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.WaeCompat
import com.wathemer.app.hooks.dexkit.Deobfuscator
import com.wathemer.app.hooks.dispatch.ViewThemeDispatcher
import com.wathemer.app.hooks.screens.StatusOnChats
import com.wathemer.app.hooks.waId
import com.wathemer.app.util.TabOrder
import com.wathemer.app.util.WaeTrayMethods
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.lang.ref.WeakReference

/** The tag WaEnhancer puts on the container wrapping WhatsApp's filter row with its own Chats/Groups pill. */
internal const val WAE_FILTERS_TAG = "wae_filters"

private val waeFilterRowTag = tagKey("wathemer-wae-filter-row")

/** WaEnhancer's Chats/Groups pill loses its green fill and strokes for the chips' frost, the chosen half lifted. */
internal fun dressWaeFilterRow(container: ViewGroup) {
    if (container.getTag(waeFilterRowTag) != null) return
    container.setTag(waeFilterRowTag, true)
    val sampled = onBareTab(container)
    val fix = Runnable { runCatching { dressWaeFilterRowNow(container, sampled) } }
    fix.run()
    // WaEnhancer rebuilds both halves' drawables on every tap; pre-draw catches that before the frame.
    val observer = container.viewTreeObserver
    observer.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
        override fun onPreDraw(): Boolean {
            if (container.isAttachedToWindow) {
                fix.run()
                return true
            }
            // The window outlives the row: leave with it and clear the tag, so a re-attach dresses and registers again.
            if (observer.isAlive) observer.removeOnPreDrawListener(this)
            else container.viewTreeObserver.removeOnPreDrawListener(this)
            container.setTag(waeFilterRowTag, null)
            return true
        }
    })
    HookLog.hit("compat/filterGroups")
}

private fun dressWaeFilterRowNow(container: ViewGroup, sampled: Boolean) {
    val pill = container.getChildAt(0) as? ViewGroup ?: return
    val halves = pill.getChildAt(0) as? ViewGroup ?: return
    if (pill.width <= 0 || pill.height <= 0) return
    // The pill itself: the chips' frost and hairline rim; the card beneath supplies the blur, or with none its own copy.
    frost(pill, ignorePadding = true, sampled = sampled)
    val r = pill.height / 2f
    val inset = pill.dp(1f).toInt()
    for (i in 0 until halves.childCount) {
        val half = halves.getChildAt(i) as? TextView ?: continue
        // WaEnhancer's half is a two-layer drawable, stroke under fill; a coloured fill marks the chosen one.
        val theirs = half.background as? LayerDrawable ?: continue
        if (theirs.numberOfLayers != 2) continue
        val chosen = (theirs.getDrawable(1) as? ShapeDrawable)?.paint?.color
            ?.let { Color.alpha(it) != 0 } ?: false
        // Rounded on the outer side only, as theirs is, so the two halves still read as one pill.
        val radii = if (i == 0) floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r) else floatArrayOf(0f, 0f, r, r, r, r, 0f, 0f)
        val fill = ShapeDrawable(RoundRectShape(radii, null, null)).apply {
            paint.color = if (chosen) chipTint(half, CHIP_ALPHA_SELECTED) else Color.TRANSPARENT
        }
        half.background = InsetDrawable(fill, inset)
    }
}

/** WaEnhancer's IGStatus strip above the chat list; by class, it carries no id. */
internal fun waeStatusStrip(listParent: ViewGroup): View? {
    for (i in 0 until listParent.childCount) {
        val c = listParent.getChildAt(i) ?: continue
        if (c.javaClass.name.startsWith("com.wmods.wppenhacer.views.IGStatusView")) return c
    }
    return null
}

/** Seated inside the card with the rows' inset and the card's gap, no fill of its own; writes on change only. */
internal fun seatWaeStatusStrip(strip: View, sideMargin: Int, topMargin: Int) {
    clearBg(strip, "wae status strip")
    val lp = strip.layoutParams as? ViewGroup.MarginLayoutParams ?: return
    if (lp.leftMargin != sideMargin || lp.rightMargin != sideMargin || lp.topMargin != topMargin) {
        lp.leftMargin = sideMargin
        lp.rightMargin = sideMargin
        lp.topMargin = topMargin
        strip.layoutParams = lp
    }
    if (!HookLog.isHit("compat/igStatus")) HookLog.hit("compat/igStatus")
}

/** The status strip above the chat list: ours when the page holds one, else WaEnhancer's while its compat switch is on. */
internal fun statusStripOf(listParent: ViewGroup): View? {
    StatusOnChats.stripIn(listParent)?.let { return it }
    return if (WaeCompat.enabled) waeStatusStrip(listParent) else null
}

/** Seats a strip in the card: ours by its own placement, WaEnhancer's with the rows' inset and the card's gap. */
internal fun seatStatusStrip(strip: View, side: Int, pad: Int, gap: Int) {
    if (StatusOnChats.owns(strip)) StatusOnChats.seat(strip, side, pad, gap)
    else seatWaeStatusStrip(strip, side + pad, gap + pad)
}

private val waeToolbarTextTag = tagKey("wathemer-wae-toolbar-text")

/** The bio keeps the name's colour at this alpha, a quieter second line rather than a second title. */
private const val WAE_BIO_ALPHA = 0xB3

/** WaEnhancer's name and bio: id-less TextViews in a bare LinearLayout it adds to the home toolbar. */
internal fun isWaeToolbarText(v: View, toolbarId: Int): Boolean {
    if (toolbarId == 0 || v !is TextView || v.id != View.NO_ID) return false
    val row = v.parent as? LinearLayout ?: return false
    if (row.id != View.NO_ID) return false
    return (row.parent as? View)?.id == toolbarId
}

/** The name like WhatsApp's own tab titles, the bio a quieter line under it; once per view, WaEnhancer never restyles them. */
internal fun dressWaeToolbarText(tv: TextView) {
    if (tv.getTag(waeToolbarTextTag) != null) return
    tv.setTag(waeToolbarTextTag, true)
    val row = tv.parent as? ViewGroup ?: return
    if (waeNameRow?.get() !== row) waeNameRow = WeakReference(row)
    val bar = row.parent as? ViewGroup ?: return
    val base = toolbarTitleColor(bar) ?: primaryTextColor(tv.context)
    if (row.getChildAt(0) === tv) {
        tv.setTextColor(base)
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, TOOLBAR_TITLE_SP)
        tv.setTypeface(tv.typeface, Typeface.BOLD)
    } else {
        tv.setTextColor((base and 0x00FFFFFF) or (WAE_BIO_ALPHA shl 24))
    }
    HookLog.hit("compat/toolbarText")
}

/** WhatsApp's title is the toolbar's own direct TextView, hidden or not; its colour is what the colour engine left it. */
private fun toolbarTitleColor(bar: ViewGroup): Int? {
    for (i in 0 until bar.childCount) {
        val c = bar.getChildAt(i) as? TextView ?: continue
        if (c.id == View.NO_ID) return c.currentTextColor
    }
    return null
}

/** The row holding WaEnhancer's name and bio, found when its text is dressed. */
private var waeNameRow: WeakReference<ViewGroup>? = null

private val waePages = IntArray(2)

/** WaEnhancer shows its name row on pager index 0 only; Tab order can give that place to another tab, so the row follows the Chats page. */
internal fun syncWaeNameRow() {
    val row = waeNameRow?.get() ?: return
    if (!row.isAttachedToWindow || !homeTabPages(TabOrder.Tab.CHATS.ids[0], waePages)) return
    followChats(row, waePages)
}

/** Shows [row] on the Chats page only, from [pages]: the page shown, then the page of the Chats tab. */
private fun followChats(row: View, pages: IntArray) {
    // Chats first is the layout its own rule was written for.
    if (pages[1] == 0) return
    val want = if (pages[0] == pages[1]) View.VISIBLE else View.GONE
    if (row.visibility == want) return
    row.visibility = want
    HookLog.hit("compat/toolbarRow")
}

/** Without glass no layout driver of ours runs on the home screen, so the row gets one of its own on the home window. */
internal fun armWaeNameRowPlain(app: Application) {
    val res = app.resources
    val pkg = app.packageName
    val holderId = res.waId("pager_holder", pkg)
    val headerId = res.waId("header", pkg)
    val toolbarId = res.waId("toolbar", pkg)
    val navId = res.waId("bottom_nav", pkg)
    if (holderId == 0 || headerId == 0 || toolbarId == 0 || navId == 0) {
        HookLog.skip("compat/toolbarRow", "a home screen id did not resolve")
        return
    }
    val chats = TabOrder.Tab.CHATS.ids[0]
    // WhatsApp can build the bar again, so the one last attached is read, as the glass reads its own.
    ViewThemeDispatcher.onId(navId) { v -> plainNavBar = WeakReference(v) }
    ActivityLifecycle.onCreated("waeNameRow") { a ->
        // Only home has the pager's holder, and WaEnhancer adds its row in home's onCreate, before this first resume.
        val holder = a.findViewById<View>(holderId) ?: return@onCreated
        // The header is the pager's sibling: a page inside the pager can hold views of the same ids.
        val header = (holder.parent as? ViewGroup)?.let { childWithId(it, headerId) } ?: return@onCreated
        val row = header.findViewById<ViewGroup>(toolbarId)?.let { waeRowIn(it, toolbarId) } ?: return@onCreated
        val pages = IntArray(2)
        var failed = false
        // Before the first traversal this is the decor's stand-in observer, which attach merges into the window's.
        a.window.decorView.viewTreeObserver.addOnGlobalLayoutListener {
            if (failed) return@addOnGlobalLayoutListener
            // Guarded: it runs on every layout of the home window, and a throw would come back each time.
            try {
                val bar = plainNavBar?.get()
                if (bar != null && row.isAttachedToWindow && tabPages(holder, bar, chats, pages)) followChats(row, pages)
            } catch (t: Throwable) {
                failed = true
                HookLog.fail("compat/toolbarRow", t)
            }
        }
    }
    HookLog.arm("compat/toolbarRow", "without Liquid Glass")
}

/** The home tab bar last attached, for the name row's driver without glass. */
private var plainNavBar: WeakReference<View>? = null

/** [parent]'s own child with [id], never a deeper one. */
private fun childWithId(parent: ViewGroup, id: Int): ViewGroup? {
    for (i in 0 until parent.childCount) {
        val c = parent.getChildAt(i)
        if (c.id == id) return c as? ViewGroup
    }
    return null
}

/** WaEnhancer's name row among [bar]'s children, by its name's shape. */
private fun waeRowIn(bar: ViewGroup, toolbarId: Int): ViewGroup? {
    for (i in 0 until bar.childCount) {
        val c = bar.getChildAt(i) as? ViewGroup ?: continue
        if (c.childCount > 0 && isWaeToolbarText(c.getChildAt(0), toolbarId)) return c
    }
    return null
}

/** The resource package id WaEnhancer is built with, which no id of WhatsApp's shares. */
private const val WAE_RES_PACKAGE = 0x64

/** WaEnhancer's jump to first message disc: a frame with one image and an id of its own package, right after the scroll-down disc. */
internal fun isWaeJumpButton(v: View, scrollBottomId: Int): Boolean {
    if (v !is FrameLayout || scrollBottomId == 0 || (v.id ushr 24) != WAE_RES_PACKAGE) return false
    if (v.childCount != 1 || v.getChildAt(0) !is ImageView) return false
    val parent = v.parent as? RelativeLayout ?: return false
    val at = parent.indexOfChild(v)
    return at > 0 && parent.getChildAt(at - 1).id == scrollBottomId
}

/** Its circle is assigned after attach, so the image is named here and the forced clear holds against that assignment. */
internal fun glassWaeJumpButton(button: FrameLayout) {
    val icon = button.getChildAt(0) as? ImageView ?: return
    glassChatFab(button, "wae jump first button", icon)
    HookLog.hit("compat/jumpButton")
}

/** A frame with the glass behind the button; the pane takes the button's measured size in the same pass, never a wrapping ancestor's. */
private class WaeButtonShell(ctx: Context) : FrameLayout(ctx) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val pane = getChildAt(0)
        val button = getChildAt(1)
        if (pane != null && button != null) {
            measureChildWithMargins(button, widthMeasureSpec, 0, heightMeasureSpec, 0)
            val lp = pane.layoutParams
            lp.width = button.measuredWidth
            lp.height = button.measuredHeight
            (pane as? GlassView)?.params?.cornerRadius = button.measuredHeight / 2f
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}

/** Each button under the emoji row goes into a shell with a live pane of the emoji pill's recipe; shadow and caps go. */
internal fun dressWaeTrayButtons(tray: ViewGroup, container: View, tint: Int) {
    val gap = (WAE_TRAY_GAP_DP * tray.resources.displayMetrics.density).toInt()
    val content = activityOf(tray)?.findViewById<ViewGroup>(android.R.id.content)
    for (i in 0 until tray.childCount) {
        val c = tray.getChildAt(i) as? TextView ?: continue
        if (isAncestorOf(c, container)) continue
        // A Material button keeps its pill inside insets; zeroed, with the gap and the bottom inset kept as the shell's margins.
        val bottom = zeroButtonInsets(c)
        val old = c.layoutParams as? ViewGroup.MarginLayoutParams
        val shellLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
        )
        shellLp.topMargin = maxOf(old?.topMargin ?: 0, gap)
        shellLp.bottomMargin = maxOf(old?.bottomMargin ?: 0, bottom ?: 0)
        shellTrayButton(tray, i, c, shellLp, true, content, tint)
    }
    dressWaeTrayRows(tray, container, tint, gap, content)
}

/** The button's Material insets go to zero; the bottom one comes back so the caller can keep it as a margin, null for a button with none. */
private fun zeroButtonInsets(c: TextView): Int? {
    val bottom = runCatching { XposedHelpers.callMethod(c, "getInsetBottom") as Int }.getOrNull()
    if (bottom != null) {
        runCatching {
            XposedHelpers.callMethod(c, "setInsetTop", 0)
            XposedHelpers.callMethod(c, "setInsetBottom", 0)
        }
    }
    return bottom
}

/** [c] leaves [parent] for a shell at the same place, a live pane behind it; [wide] fills the shell, else the button keeps its own width. */
private fun shellTrayButton(
    parent: ViewGroup, at: Int, c: TextView, shellLp: LinearLayout.LayoutParams,
    wide: Boolean, content: ViewGroup?, tint: Int,
) {
    // No Activity behind the popup, no backdrop: a placeholder keeps the child order and the button its own look.
    val pane: View = if (content != null) newTrayPane(parent.context, content, tint) else View(parent.context)
    parent.removeViewAt(at)
    val shell = WaeButtonShell(parent.context)
    parent.addView(shell, at, shellLp)
    shell.addView(pane, FrameLayout.LayoutParams(0, 0))
    shell.addView(
        c,
        FrameLayout.LayoutParams(
            if (wide) FrameLayout.LayoutParams.MATCH_PARENT else FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
        ),
    )
    if (content != null) {
        // An outlined Material button draws its stroke and fill from a tinted background of its own; both go before the clear.
        runCatching { XposedHelpers.callMethod(c, "setStrokeWidth", 0) }
        c.backgroundTintList = null
        clearBg(c, "wae tray button")
    }
    // The theme's button shouts in caps and floats on a shadow; neither belongs on glass.
    c.setAllCaps(false)
    c.stateListAnimator = null
    c.elevation = 0f
    HookLog.hit("compat/trayButtons")
}

/** Later builds keep the buttons in one row inside a scroll view under the emoji row; each wraps its own text in a shell, with the gap above the row. */
private fun dressWaeTrayRows(tray: ViewGroup, container: View, tint: Int, gap: Int, content: ViewGroup?) {
    for (i in 0 until tray.childCount) {
        val scroll = tray.getChildAt(i) as? FrameLayout ?: continue
        if (scroll !is ScrollView && scroll !is HorizontalScrollView) continue
        if (isAncestorOf(scroll, container)) continue
        val row = scroll.getChildAt(0) as? LinearLayout ?: continue
        var dressed = false
        for (j in 0 until row.childCount) {
            val c = row.getChildAt(j) as? TextView ?: continue
            val bottom = zeroButtonInsets(c)
            val old = c.layoutParams as? ViewGroup.MarginLayoutParams
            val shellLp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            shellLp.topMargin = old?.topMargin ?: 0
            shellLp.bottomMargin = maxOf(old?.bottomMargin ?: 0, bottom ?: 0)
            // The gap the stacked pills keep between them, across the row.
            if (j > 0) shellLp.marginStart = gap
            shellTrayButton(row, j, c, shellLp, false, content, tint)
            dressed = true
        }
        // Written once the row holds a button, so an empty row adds no space under the emoji pill.
        val lp = scroll.layoutParams as? ViewGroup.MarginLayoutParams
        if (dressed && lp != null && lp.topMargin < gap) {
            lp.topMargin = gap
            scroll.layoutParams = lp
        }
    }
}

/** The gap a stacked button keeps from the pill above it, the Material inset the copy button gives up. */
private const val WAE_TRAY_GAP_DP = 6f

/** Each WaEnhancer feature wraps the tray's children in a row and appends a button, so two of them leave a button beside the emojis; every button goes back under the row. */
internal fun flattenWaeTray(tray: ViewGroup, container: View) {
    val row = container.parent as? ViewGroup ?: return
    if (row === tray) return
    var holder: View = row
    while (holder.parent !== tray) holder = holder.parent as? View ?: return
    var group = holder as? ViewGroup
    var insertAt = tray.indexOfChild(holder) + 1
    val gap = (WAE_TRAY_GAP_DP * tray.resources.displayMetrics.density).toInt()
    while (group != null && group !== row) {
        var pathChild: View? = null
        val strays = ArrayList<View>()
        for (i in 0 until group.childCount) {
            val c = group.getChildAt(i) ?: continue
            if (c === row || (c is ViewGroup && isAncestorOf(c, container))) pathChild = c else strays.add(c)
        }
        for (c in strays) {
            group.removeView(c)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            lp.topMargin = gap
            tray.addView(c, insertAt++, lp)
            HookLog.hit("compat/trayStack")
        }
        group = pathChild as? ViewGroup
    }
    // Shelled here too, so the size WhatsApp measures already holds the panes.
    dressWaeTrayButtons(tray, container, TRAY_SCRIM)
}

/** WhatsApp sizes and seats the tray from a measure taken before attach; the seat and gap readers get a measure of the column instead. */
internal fun hookWaeTrayPlacement(app: Application, classLoader: ClassLoader) {
    val res = app.resources
    val pkg = app.packageName
    val trayId = res.waId("reactions_tray_layout", pkg)
    val containerId = res.waId("reactions_tray_container", pkg)
    if (trayId == 0 || containerId == 0) return
    val cls = Deobfuscator.loadReactionsTrayClass(app, classLoader, trayId) ?: run {
        logOnce("tray placement: tray class unresolved")
        return
    }
    Deobfuscator.saveCache()
    val hook = object : XC_MethodHook() {
        override fun beforeHookedMethod(param: MethodHookParam) {
            val tray = param.thisObject as? ViewGroup ?: return
            val container = tray.findViewById<View>(containerId) ?: return
            if (container.parent === tray) return
            flattenWaeTray(tray, container)
            val spec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            tray.measure(spec, spec)
            if (!HookLog.isHit("compat/trayPlace")) HookLog.hit("compat/trayPlace")
        }
    }
    var hooked = 0
    for (m in cls.declaredMethods) {
        // The seat-and-animate call and the gap computation, found by signature; the show method's own reads before them still see the old measure.
        if (WaeTrayMethods.seats(m) || WaeTrayMethods.gaps(m)) {
            XposedBridge.hookMethod(m, hook)
            hooked++
        }
    }
    XposedBridge.log("[WaThemer.Glass] tray placement hooked on $hooked methods of ${cls.name}")
}
