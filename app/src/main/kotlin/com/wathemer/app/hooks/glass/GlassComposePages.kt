// The glass on WhatsApp's design-system Compose pages: the band and capsule over the top bar and a card behind the content, as on the View pages.
// Placed from the page's accessibility nodes, read again only after it lays out anew; the page is clipped at the card's sides and never padded.
package com.wathemer.app.hooks.glass

import android.graphics.Rect
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowInsets
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import android.widget.FrameLayout
import com.wathemer.app.glass.GlassView
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.wallpaper.ComposeShellClearer
import com.wathemer.app.util.ComposeCardRules
import de.robv.android.xposed.XposedBridge
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.WeakHashMap

internal object GlassComposePages {

    private const val HOOK = "glass/composePages"

    /** How long after a burst of layouts its last read waits. */
    private const val TRAIL_MS = 150L

    /** A burst's first layout reads at once only when the last read is this old. */
    private const val QUIET_MS = 300L

    /** The most nodes one read creates: a scroller's rows are read, never their insides. */
    private const val NODE_BUDGET = 200

    /** How far a node's box may be off the host's top and still be the bar. */
    private const val SLACK_DP = 2f

    private const val MIN_BAR_DP = 40f

    /** WhatsApp's bar with the status bar behind it fits well inside this. */
    private const val MAX_BAR_DP = 160f

    /** WhatsApp's test of whether its Compose content still has a measure or layout to run, kept under its own name. */
    private const val PENDING_METHOD = "getHasPendingMeasureOrLayout"

    /** How far the side clip reaches above and below the page: past any screen, so only its sides cut. */
    private const val CLIP_REACH = 1 shl 16

    /** AccessibilityNodeInfo's list of child ids, a greylisted field: the only way to the children of a node no service asked for. */
    private var childIds: Field? = null

    private var idAt: Method? = null

    private var pendingClass: Class<*>? = null

    private var pending: Method? = null

    private var failed = false

    /** Owner views whose top bar cleared with their page. */
    private val barred = WeakHashMap<View, Boolean>()

    /** Each window's glass, keyed by its content view. */
    private val windows = WeakHashMap<View, Window>()

    private val nodeBox = Rect()

    private val barBox = Rect()

    private val clipBox = Rect()

    private val at = IntArray(2)

    /** One window's card and its cleared pages, the newest last; the newest still shown owns the glass. */
    private class Window(content: ViewGroup) {
        val content = WeakReference(content)
        val pages = ArrayList<WeakReference<View>>()
        var current: WeakReference<View>? = null
        var card: WeakReference<GlassView>? = null
        var clipped: WeakReference<View>? = null
        var header = false
        var fixed = false
        var lastRead = 0L
        var leadPosted = false
        val lead = Runnable {
            leadPosted = false
            read(this)
        }
        val trail = Runnable { read(this) }
    }

    fun install() {
        if (!ComposeShellClearer.active) {
            HookLog.skip(HOOK, "WhatsApp's Compose pages keep their own fill here, so they take no glass")
            return
        }
        childIds = runCatching {
            AccessibilityNodeInfo::class.java.getDeclaredField("mChildNodeIds").apply { isAccessible = true }
        }.getOrNull()
        idAt = childIds?.type?.let { t ->
            runCatching { t.getDeclaredMethod("get", Int::class.javaPrimitiveType).apply { isAccessible = true } }.getOrNull()
        }
        if (childIds == null || idAt == null) {
            HookLog.skip(HOOK, "a node's child ids are unreadable, so Compose pages show the wallpaper with no glass")
            return
        }
        ComposeShellClearer.barListener = { owner -> synchronized(barred) { barred[owner] = true } }
        ComposeShellClearer.pageListener = { owner -> owner.post { runCatching { attach(owner) }.onFailure { HookLog.fail(HOOK, it) } } }
        HookLog.arm(HOOK)
    }

    /** A page that cleared joins its window as the newest, once the frame that composed it is done. */
    private fun attach(owner: View) {
        if (!owner.isAttachedToWindow) return
        val content = owner.rootView?.findViewById<ViewGroup>(android.R.id.content) ?: return
        if (!canStack(content)) {
            logOnce("compose page: content is ${content.javaClass.simpleName}, which does not stack, no card")
            return
        }
        val w = windows[content] ?: Window(content).also {
            windows[content] = it
            watch(it, content)
        }
        if (w.pages.none { it.get() === owner }) {
            w.pages.add(WeakReference(owner))
            owner.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    runCatching {
                        if (v.rootView?.findViewById<View>(android.R.id.content) !== w.content.get()) return@runCatching
                        w.pages.removeAll { it.get() === v }
                        w.pages.add(WeakReference(v))
                        w.current = WeakReference(v)
                        schedule(w, now = true)
                    }.onFailure { HookLog.fail(HOOK, it) }
                }

                override fun onViewDetachedFromWindow(v: View) {
                    // Posted: this runs inside the window's own detach, which a hide must not reach into.
                    w.content.get()?.post { runCatching { handOver(w, v) }.onFailure { HookLog.fail(HOOK, it) } }
                }
            })
        }
        w.current = WeakReference(owner)
        schedule(w, now = true)
    }

    /** A page that left gives the glass to the newest page still shown, or the glass goes. */
    private fun handOver(w: Window, gone: View) {
        w.pages.removeAll { it.get() == null || it.get() === gone }
        if (w.current?.get() !== gone) return
        val next = w.pages.lastOrNull { it.get()?.isAttachedToWindow == true }?.get()
        w.current = next?.let { WeakReference(it) }
        if (next == null) hide(w) else schedule(w, now = true)
    }

    /** Layouts of the window, and frames in which the page's Compose content lays itself out, ask for a read. */
    private fun watch(w: Window, content: ViewGroup) {
        val obs = content.viewTreeObserver
        obs.addOnGlobalLayoutListener { runCatching { if (w.current?.get() != null) schedule(w, window = true) } }
        obs.addOnPreDrawListener(ViewTreeObserver.OnPreDrawListener {
            runCatching {
                val owner = w.current?.get()
                // isDirty first: a frame that leaves the page untouched never reaches the reflective call.
                if (owner != null && owner.isDirty && laysOut(owner)) schedule(w)
            }
            true
        })
    }

    /** Whether the page's Compose content will measure or lay out in this frame; without WhatsApp's method, any change it draws counts. */
    private fun laysOut(owner: View): Boolean {
        val cls = owner.javaClass
        if (pendingClass !== cls) {
            pendingClass = cls
            pending = runCatching { cls.getMethod(PENDING_METHOD) }.getOrNull()
            if (pending == null) logOnce("compose page: no $PENDING_METHOD on ${cls.name}, so every change it draws reads the page")
        }
        val m = pending ?: return true
        return m.invoke(owner) as? Boolean ?: true
    }

    /** A read at once for a page that just came, one at the start of a burst when the rules say so, and one after the burst settles. */
    private fun schedule(w: Window, now: Boolean = false, window: Boolean = false) {
        val content = w.content.get() ?: return
        if (!w.leadPosted && (now || ComposeCardRules.leadDue(SystemClock.uptimeMillis(), w.lastRead, QUIET_MS, w.fixed, window))) {
            w.leadPosted = true
            content.post(w.lead)
        }
        content.removeCallbacks(w.trail)
        content.postDelayed(w.trail, TRAIL_MS)
    }

    private fun read(w: Window) {
        w.lastRead = SystemClock.uptimeMillis()
        runCatching { sync(w) }.onFailure {
            // Once: a read that throws would throw again on every layout after it.
            if (!failed) HookLog.fail(HOOK, it)
            failed = true
        }
    }

    /** Places the band, the capsule and the card from the current page's nodes, or takes them away when it has none to show. */
    private fun sync(w: Window) {
        val content = w.content.get() ?: return
        val owner = w.current?.get()
        if (owner == null || !owner.isAttachedToWindow || !content.isAttachedToWindow) {
            hide(w)
            return
        }
        // Not laid out yet: its first layout asks again.
        if (!owner.isLaidOut) return
        // A page with no top bar, or one whose bar kept its fill, has no band to match and keeps the plain wallpaper.
        if (synchronized(barred) { barred[owner] } != true) {
            w.fixed = ComposeCardRules.fixedGlass(null)
            hide(w)
            return
        }
        val d = owner.resources.displayMetrics.density
        val nodes = nodesOf(owner)
        val page = nodes?.let { ComposeCardRules.read(it, (SLACK_DP * d).toInt(), (MIN_BAR_DP * d).toInt(), (MAX_BAR_DP * d).toInt()) }
        w.fixed = ComposeCardRules.fixedGlass(page)
        if (page == null) {
            logOnce("compose page: no top bar among its nodes, no glass")
            hide(w)
            return
        }
        val label = "compose/${activityOf(owner)?.javaClass?.simpleName ?: "page"}"
        placeHeader(w, content, owner, page, label)
        placeCard(w, content, owner, page, d, label)
    }

    /** The page's nodes breadth first from its host; a scroller's rows are read but not what is inside them. */
    private fun nodesOf(owner: View): List<ComposeCardRules.Node>? {
        val provider = owner.accessibilityNodeProvider ?: return null
        val out = ArrayList<ComposeCardRules.Node>()
        val ids = ArrayDeque<Int>()
        val parents = ArrayDeque<Int>()
        val inside = ArrayDeque<Boolean>()
        ids.add(AccessibilityNodeProvider.HOST_VIEW_ID)
        parents.add(-1)
        inside.add(false)
        while (ids.isNotEmpty() && out.size < NODE_BUDGET) {
            val id = ids.removeFirst()
            val parent = parents.removeFirst()
            val leaf = inside.removeFirst()
            val info = provider.createAccessibilityNodeInfo(id) ?: continue
            info.getBoundsInScreen(nodeBox)
            val c = info.collectionInfo
            val scroller = ComposeCardRules.isScroller(
                info.className?.toString(), info.isScrollable, c != null, c?.rowCount ?: 0, c?.columnCount ?: 0,
            )
            val index = out.size
            out.add(ComposeCardRules.Node(nodeBox.left, nodeBox.top, nodeBox.right, nodeBox.bottom, parent, scroller, info.isScrollable))
            if (leaf) continue
            for (i in 0 until info.childCount) {
                val child = childId(info, i)
                // A child that is a View of its own carries the host's id; only virtual nodes are read.
                if (child == AccessibilityNodeProvider.HOST_VIEW_ID) continue
                ids.add(child)
                parents.add(index)
                inside.add(scroller)
            }
        }
        return out
    }

    /** The virtual id of [info]'s child [i]; the host's own id when it cannot be read, which the walk skips. */
    private fun childId(info: AccessibilityNodeInfo, i: Int): Int {
        val list = childIds?.get(info) ?: return AccessibilityNodeProvider.HOST_VIEW_ID
        val id = idAt?.invoke(list, i) as? Long ?: return AccessibilityNodeProvider.HOST_VIEW_ID
        return ComposeCardRules.virtualId(id)
    }

    /** The band to the bar's foot and the capsule on its row, through the View pages' own header. */
    private fun placeHeader(w: Window, content: ViewGroup, owner: View, page: ComposeCardRules.Page, label: String) {
        // As on the View pages: the home hooks dress the home window's header, and a band there would sit over every tab.
        if (inHomeWindow(owner)) return
        val abr = (if (actionBarRootId != 0) owner.rootView?.findViewById<View>(actionBarRootId) else null) as? FrameLayout ?: return
        val under = wallpaperUnderlay(content)
        if (under.isEmpty()) return
        val row = ComposeCardRules.barRowTop(page.barTop, page.barBottom, statusBottom(owner))
        abr.getLocationOnScreen(at)
        val solid = page.barBottom - at[1]
        if (solid <= 0) return
        barBox.set(page.barLeft - at[0], row - at[1], page.barRight - at[0], page.barBottom - at[1])
        if (!w.header) {
            showFolderHeader(abr, true)
            w.header = true
        }
        placeFolderHeader(abr, under, solid, barBox, label)
    }

    /** The status bar's foot on screen, 0 when the window reports none. */
    private fun statusBottom(owner: View): Int {
        val root = owner.rootView ?: return 0
        val top = root.rootWindowInsets?.getInsets(WindowInsets.Type.statusBars())?.top ?: return 0
        root.getLocationOnScreen(at)
        return at[1] + top
    }

    /** The card at the bottom of content, sized and placed by margins only when the rules move it, and the page clipped at its sides. */
    private fun placeCard(w: Window, content: ViewGroup, owner: View, page: ComposeCardRules.Page, d: Float, label: String) {
        val side = (CARD_INSET_DP * d).toInt()
        val rect = ComposeCardRules.card(page, side, (CARD_GAP_DP * d).toInt(), (CARD_CONTENT_PAD_DP * d).toInt())
        var card = w.card?.get()
        if (rect == null) {
            card?.let { if (it.visibility != View.GONE) it.visibility = View.GONE }
            unclip(w)
            return
        }
        if (card == null || card.parent !== content) {
            card = newCardGlass(content)
            content.addView(card, 0, FrameLayout.LayoutParams(0, 0))
            w.card = WeakReference(card)
            XposedBridge.log("[$TAG] $label card inserted into ${content.javaClass.simpleName}")
        }
        if (card.visibility != View.VISIBLE) card.visibility = View.VISIBLE
        content.getLocationOnScreen(at)
        val ml = rect[0] - at[0] - content.paddingLeft
        val mt = rect[1] - at[1] - content.paddingTop
        val lp = card.layoutParams as? FrameLayout.LayoutParams ?: return
        val width = rect[2] - rect[0]
        val height = rect[3] - rect[1]
        if (lp.width != width || lp.height != height || lp.leftMargin != ml || lp.topMargin != mt) {
            lp.width = width
            lp.height = height
            lp.leftMargin = ml
            lp.topMargin = mt
            // Left, not start: the box is in screen pixels, so right to left must not mirror it.
            lp.gravity = Gravity.TOP or Gravity.LEFT
            card.layoutParams = lp
            XposedBridge.log("[$TAG] $label card ${rect[0]},${rect[1]}-${rect[2]},${rect[3]} (margin $ml,$mt)")
            HookLog.hit(HOOK, label)
        }
        if (ComposeCardRules.clipsAtCard(page, rect, side)) clipSides(w, owner, rect[0], rect[2]) else unclip(w)
    }

    /** What the page draws stays within the card's sides, as a View page's rows stay in its card; the bar is see-through there. */
    private fun clipSides(w: Window, owner: View, left: Int, right: Int) {
        // One clipped page per window, the one holding the glass, so taking the clip away always finds it.
        if (w.clipped?.get() !== owner) {
            unclip(w)
            w.clipped = WeakReference(owner)
        }
        owner.getLocationOnScreen(at)
        clipBox.set(left - at[0], -CLIP_REACH, right - at[0], CLIP_REACH)
        // The view keeps its own copy and takes a box only when it differs, so an unchanged read draws nothing anew.
        owner.clipBounds = clipBox
    }

    private fun unclip(w: Window) {
        w.clipped?.get()?.clipBounds = null
        w.clipped = null
    }

    /** No glass in the window: the card goes, and the band and capsule go if this put them there. */
    private fun hide(w: Window) {
        w.card?.get()?.let { if (it.visibility != View.GONE) it.visibility = View.GONE }
        unclip(w)
        if (!w.header) return
        w.header = false
        val content = w.content.get() ?: return
        val abr = if (actionBarRootId != 0) content.rootView?.findViewById<View>(actionBarRootId) else null
        abr?.let { showFolderHeader(it, false) }
    }
}
