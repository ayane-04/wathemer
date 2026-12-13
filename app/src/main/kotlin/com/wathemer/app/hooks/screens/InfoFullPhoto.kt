// Full photo: on an info page that holds a photo, WhatsApp is told a taller open header and the photo fills it, folding into the small photo.
package com.wathemer.app.hooks.screens

import android.app.Application
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.drawable.BitmapDrawable
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowInsets
import android.view.animation.AnimationUtils
import android.widget.AbsListView
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import com.wathemer.app.glass.GlassView
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.dispatch.ViewThemeDispatcher
import com.wathemer.app.hooks.glass.INFO_CARD_GAP_DP
import com.wathemer.app.hooks.glass.activityOf
import com.wathemer.app.hooks.glass.dp
import com.wathemer.app.hooks.glass.isAncestorOf
import com.wathemer.app.hooks.glass.logOnce
import com.wathemer.app.hooks.glass.tagKey
import com.wathemer.app.hooks.glass.toolbarIconsColored
import com.wathemer.app.hooks.waId
import com.wathemer.app.util.InfoPhotoRules
import com.wathemer.app.util.PlainLook
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import kotlin.math.roundToInt

internal object InfoFullPhoto {

    private const val NAME = "screens/infoFullPhoto"

    private const val RESYNC = "screens/infoFullPhoto/resync"

    private const val GLIDE = "screens/infoFullPhoto/glide"

    private const val GLIDE_STUCK = "screens/infoFullPhoto/glideStuck"

    private const val LAYOUT_CLASS = "com.whatsapp.chatinfo.view.custom.ChatInfoLayoutV2"

    /** WhatsApp's own RecyclerView, whose name and scroll state methods keep their names in every build read. */
    private const val RECYCLER_CLASS = "androidx.recyclerview.widget.RecyclerView"

    /** RecyclerView's scroll states: at rest, and moving on its own. */
    private const val RECYCLER_IDLE = 0

    private const val RECYCLER_SETTLING = 2

    /** How deep under the first card its first line of text is looked for. */
    private const val ROOM_DEPTH = 5

    /** The tag of WaThemer's own status bar strip, which covers the photo's top when it is up. */
    private const val STRIP_TAG = "wt_statusbar"

    /** The collapsed header's height when its bar cannot be read: the bar's size on a phone held upright. */
    private const val BAR_DP = 56f

    /** On the info layout: its page. */
    private val pageKey = tagKey("wathemer-info-full-photo")

    /** On the empty view a photo viewer's flight starts from in the drawn photo's place. */
    private val flightKey = tagKey("wathemer-info-full-photo-flight")

    private var layoutClass: Class<*>? = null

    private var openMethod: Method? = null

    private var scrollPos: Method? = null

    private var smallId = 0

    private var photoId = 0

    private var placeholderId = 0

    private var toolbarId = 0

    /** The round photo's frame, the view WhatsApp's own photo transition flies; 0 where it is not found. */
    private var containerId = 0

    /** Where WhatsApp's cover layout puts its cover; 0 where it is not found. */
    private var pictureId = 0

    /** WhatsApp Business's row of chat labels, which comes between the photo and the name's card; 0 where it is not found. */
    private var labelRowId = 0

    private var defaultLogged = false

    private var sheetLogged = false

    private var mainThread: Thread? = null

    private var recyclerState: Method? = null

    private var recyclerSetState: Method? = null

    /** One colour effect per step toward white, each made once. */
    private val iconEffects = arrayOfNulls<RenderEffect>(InfoPhotoRules.ICON_STEPS + 1)

    /** A clip with no area: the view it is set on draws nothing, wherever it is drawn. */
    private val noArea = Rect()

    fun install(app: Application) {
        val res = app.resources
        val pkg = app.packageName
        val headerId = res.waId("header", pkg)
        smallId = res.waId("collapsing_profile_photo_view", pkg)
        photoId = res.waId("wds_profile_picture", pkg)
        placeholderId = res.waId("header_placeholder", pkg)
        toolbarId = res.waId("toolbar", pkg)
        containerId = res.waId("profile_photo_container", pkg)
        pictureId = res.waId("picture", pkg)
        labelRowId = res.waId("label_row_scroller", pkg)
        if (headerId == 0 || smallId == 0 || photoId == 0 || placeholderId == 0 || toolbarId == 0) {
            HookLog.skip(NAME, "the info header's ids did not resolve")
            return
        }
        val cls = XposedHelpers.findClassIfExists(LAYOUT_CLASS, app.classLoader)
        if (cls == null) {
            HookLog.skip(NAME, "no ChatInfoLayoutV2 in this WhatsApp")
            return
        }
        // Every reader of the open height asks this one method, so the header, the placeholder and the footer stay in step.
        val shaped = cls.declaredMethods.filter { m ->
            !Modifier.isStatic(m.modifiers) && m.returnType == Int::class.javaPrimitiveType &&
                m.parameterTypes.size == 1 && m.parameterTypes[0] == Int::class.javaPrimitiveType
        }
        if (shaped.size != 1) {
            HookLog.skip(NAME, "${shaped.size} (int)int methods on ChatInfoLayoutV2, so shape cannot pick the open height; refusing to guess")
            return
        }
        val open = shaped[0]
        val scroll = runCatching { cls.getMethod("setScrollPos", Int::class.javaPrimitiveType) }.getOrNull()
        if (scroll == null) {
            HookLog.skip(NAME, "no public setScrollPos(int) on ChatInfoLayoutV2 or above it")
            return
        }
        open.isAccessible = true
        layoutClass = cls
        openMethod = open
        mainThread = Looper.getMainLooper().thread
        scrollPos = scroll
        XposedBridge.hookMethod(open, object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                // Every reader is view code on the main thread; anything else gets WhatsApp's own answer untouched.
                if (Thread.currentThread() !== mainThread) return
                val layout = param.thisObject as? View ?: return
                val page = layout.getTag(pageKey) as? Page ?: return
                val stock = param.result as? Int ?: return
                val width = param.args[0] as? Int ?: return
                val answer = try {
                    page.answer(stock, width)
                } catch (t: Throwable) {
                    page.fail(t)
                    stock
                }
                if (answer != stock) param.result = page.boxed(answer)
            }
        })
        // The header writes the status icon flag inside setScrollPos, and a frame reads it before any pre-draw, so the clear follows here.
        XposedBridge.hookMethod(scroll, object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (Thread.currentThread() !== mainThread) return
                val page = (param.thisObject as? View)?.getTag(pageKey) as? Page ?: return
                try {
                    page.keepIcons()
                } catch (t: Throwable) {
                    page.fail(t)
                }
            }
        })
        ViewThemeDispatcher.onId(headerId) { v -> runCatching { arm(v) }.onFailure { HookLog.fail(NAME, it) } }
        HookLog.arm(NAME, "${cls.simpleName}.${open.name}, ${scroll.declaringClass.simpleName}.setScrollPos")
        InfoPhotoHandOff.install()
        installGlide(app)
    }

    /** A lift on the page's list starts the looks that glide a header left part way on to an end; both list kinds tell a lift in their own touch handling. */
    private fun installGlide(app: Application) {
        val touch = object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                val list = param.thisObject as? ViewGroup ?: return
                val page = (list.parent as? View)?.getTag(pageKey) as? Page ?: return
                val e = param.args[0] as? MotionEvent ?: return
                try {
                    page.touch(list, e.actionMasked)
                } catch (t: Throwable) {
                    page.fail(t)
                }
            }
        }
        val armed = ArrayList<String>(2)
        runCatching {
            XposedHelpers.findAndHookMethod(AbsListView::class.java, "onTouchEvent", MotionEvent::class.java, touch)
            armed.add("AbsListView.onTouchEvent")
        }.onFailure { HookLog.skip(GLIDE, "no hook on AbsListView.onTouchEvent, so list pages stop part way: $it") }
        val rv = XposedHelpers.findClassIfExists(RECYCLER_CLASS, app.classLoader)
        if (rv == null) {
            HookLog.skip(GLIDE, "no RecyclerView in this WhatsApp, so its pages stop part way")
        } else {
            runCatching {
                val state = rv.getMethod("getScrollState")
                val setState = rv.getMethod("setScrollState", Int::class.javaPrimitiveType)
                XposedHelpers.findAndHookMethod(rv, "onTouchEvent", MotionEvent::class.java, touch)
                recyclerState = state
                recyclerSetState = setState
                armed.add("RecyclerView.onTouchEvent")
            }.onFailure { HookLog.skip(GLIDE, "RecyclerView pages stop part way: $it") }
        }
        if (armed.isNotEmpty()) HookLog.arm(GLIDE, armed.joinToString(", "))
    }

    private fun arm(v: View) {
        val header = v as? FrameLayout ?: return
        // The id is the home screen's too; the collapsing photo marks an info page.
        if (header.findViewById<View>(smallId) == null) return
        val layout = header.parent as? ViewGroup ?: return
        if (layoutClass?.isInstance(layout) != true) return
        var page = layout.getTag(pageKey) as? Page
        if (page == null || page.header !== header) {
            page?.detach()
            page = Page(layout, header)
            layout.setTag(pageKey, page)
            header.addOnAttachStateChangeListener(page)
        }
        page.attach()
    }

    /** The open height this header's page last answered at its own width, 0 where this hook has no page. */
    fun openHeight(header: View): Int {
        val page = (header.parent as? View)?.getTag(pageKey) as? Page ?: return 0
        return page.lastAnswer.coerceAtLeast(0)
    }

    /** How far down its placeholder the photo of the page [v] sits in reaches, or -1 where the photo does not fill the page. */
    fun photoFoot(v: View): Int {
        var p: View? = v
        var hops = 0
        while (p != null && hops < 8) {
            (p.getTag(pageKey) as? Page)?.let { return if (it.engaged && it.foot > 0) it.foot else -1 }
            p = p.parent as? View
            hops++
        }
        return -1
    }

    /** The empty view over the drawn photo that stands in for [shared], a view of WhatsApp's small photo, as the viewer's flight starts; null where it does not. */
    fun handOffFor(shared: View): View? {
        var p: View? = shared
        var hops = 0
        while (p != null && hops < 12) {
            (p.getTag(pageKey) as? Page)?.let { return it.handOffFor(shared) }
            p = p.parent as? View
            hops++
        }
        return null
    }

    /** True for the view [handOffFor] hands out, which draws nothing, so the flight needs no picture of it. */
    fun isFlightView(v: View): Boolean = v.getTag(flightKey) != null

    private fun effect(step: Int): RenderEffect {
        iconEffects[step]?.let { return it }
        val f = step.toFloat() / InfoPhotoRules.ICON_STEPS
        val keep = 1f - f
        val add = 255f * f
        val e = RenderEffect.createColorFilterEffect(
            ColorMatrixColorFilter(
                floatArrayOf(
                    keep, 0f, 0f, 0f, add,
                    0f, keep, 0f, 0f, add,
                    0f, 0f, keep, 0f, add,
                    0f, 0f, 0f, 1f, 0f,
                ),
            ),
        )
        iconEffects[step] = e
        return e
    }

    /** One info page: what it last told WhatsApp, the views it reads, and everything it has to give back. */
    private class Page(val layout: ViewGroup, val header: FrameLayout) : ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {

        var engaged = false

        var lastAnswer = -1

        /** How far down the placeholder the photo reaches, the answer the placeholder was last held at; the room runs on below it. */
        var foot = -1

        private var roomCard: View? = null

        private var roomW = -1

        private var roomH = -1

        private var roomOf = 0

        private val glide = InfoPhotoRules.Glide()

        /** Row 0's top at the last frame, for the way the list is heading. */
        private var seenTop = InfoPhotoRules.NO_ROW

        private var seenAny = false

        private var slop = -1

        /** The list's place at the last look, so a RecyclerView's state is read only when nothing moved. */
        private var lookAt = 0L

        private var driving: ViewGroup? = null

        private var driveStart = 0L

        private var driveMs = 1

        private var driveTotal = 0

        private var driveDone = 0

        private var stock = -1

        private var stockWidth = -1

        private var box: Any? = null

        private var photo: ImageView? = null

        private var small: View? = null

        private var placeholder: View? = null

        private var toolbar: View? = null

        private var picture: View? = null

        private var view: InfoPhotoView? = null

        private var ownWindow = false

        private var window: Window? = null

        private var portrait = false

        private var seen: Bitmap? = null

        private var seenRecycled = false

        private var real = false

        private var squircle = false

        private var lift = -1

        private var screenTop = Int.MIN_VALUE

        private var observer: ViewTreeObserver? = null

        private var listening = false

        private var failed = false

        private var hit = false

        /** Set once this page has shown the photo; a page that never has is left to WhatsApp entirely. */
        private var touched = false

        private var resyncedFor = -1

        private var heldLogged = false

        private var smallHeld = false

        private var smallVisibility = View.VISIBLE

        private var smallAlphaWas = 1f

        private var container: View? = null

        private var ghostHeld = false

        private var ghostHad = false

        private val ghostWas = Rect()

        private val clipNow = Rect()

        private var iconsHeld = false

        private var theirLight = false

        private var iconStep = 0

        private var tapOn = false

        private var savedDesc: CharSequence? = null

        private var ourDesc: CharSequence? = null

        private var savedImportance = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO

        private var pressOnPhoto = true

        /** True while the photo was last placed as a plain full rectangle, the shape the photo viewer can fly from. */
        private var handOff = false

        /** Empty, over the drawn photo: the viewer flies from it and back onto it, and the framework hides it, not the photo, while the viewer shows. */
        private var flight: ImageView? = null

        /** Set as the photo is handed to the viewer; WhatsApp's one-pixel blank on the small photo then leaves the drawn photo up. */
        private var holding = false

        private val at = IntArray(2)

        private val toLocal = Matrix()

        private val target = RectF()

        // The tap goes on the list's placeholder, so a drag on the photo still scrolls the page.
        private val tap = View.OnClickListener {
            val onPhoto = pressOnPhoto
            pressOnPhoto = true
            // Set at each tap: WhatsApp sets its own listener before every media launch from this page.
            if (onPhoto) activityOf(layout)?.let { InfoPhotoHandOff.listen(it) }
            if (onPhoto) photoView()?.performClick()
        }

        // A press beside the shrinking photo opens nothing; a click with no press, as a screen reader sends, still does.
        private val press = View.OnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> pressOnPhoto = view?.hits(e.rawX, e.rawY) == true
                MotionEvent.ACTION_CANCEL -> pressOnPhoto = true
            }
            false
        }

        private val look = Runnable {
            try {
                lookNow()
            } catch (t: Throwable) {
                fail(t)
            }
        }

        private val drive = Runnable {
            try {
                step()
            } catch (t: Throwable) {
                fail(t)
            }
        }

        /** The answer as the object Xposed hands back, made once per value rather than once per call. */
        fun boxed(answer: Int): Any {
            val b = box
            // Unboxed first: comparing the box with an Int would box the Int on every call.
            if (b is Int) {
                val v: Int = b
                if (v == answer) return b
            }
            val made: Any = answer
            box = made
            return made
        }

        /** WhatsApp's open height for [width], or the photo's when this page shows one. */
        fun answer(stock: Int, width: Int): Int {
            this.stock = stock
            stockWidth = width
            if (failed) return stock
            refresh()
            val a = if (engaged) InfoPhotoRules.openHeight(stock, width, layout.rootView.height, lift) else stock
            if (width == layout.width) lastAnswer = a
            if (a != stock && !hit) {
                hit = true
                HookLog.hit(NAME, "$stock to $a")
            }
            return a
        }

        /** The cheap part, run on every answer and every frame: what the round photo holds and whether the page qualifies. */
        private fun refresh() {
            val p = photoView()
            val b = (p?.drawable as? BitmapDrawable)?.bitmap
            val recycled = b?.isRecycled ?: true
            // WhatsApp blanks the small photo while a profile video plays in the viewer, and puts it back as the page resumes.
            holding = b != null && InfoPhotoRules.keepsPhoto(holding, b.width, b.height, recycled)
            if (!holding && (b !== seen || recycled != seenRecycled)) {
                seen = b
                seenRecycled = recycled
                real = b != null && isPhoto(b, recycled)
                squircle = p != null && isSquircle(p)
            }
            if (lift < 0) measureLift()
            val res = layout.resources
            portrait = InfoPhotoRules.portrait(layout.width, layout.height, res.configuration.orientation == Configuration.ORIENTATION_PORTRAIT)
            engaged = !failed && ownWindow && real && portrait && lift >= 0 && layout.isAttachedToWindow
        }

        // The info loaders crop every photo to one square size, and WhatsApp's default picture is that size only on a rare screen.
        private fun isPhoto(b: Bitmap, recycled: Boolean): Boolean {
            val res = layout.resources
            val side = InfoPhotoRules.defaultSide(res.displayMetrics.density, res.configuration.smallestScreenWidthDp)
            if (side == InfoPhotoRules.PHOTO_SIDE && !defaultLogged) {
                defaultLogged = true
                HookLog.skip("$NAME/default", "WhatsApp's default picture is ${InfoPhotoRules.PHOTO_SIDE} px on this screen, so a photo cannot be told from it")
            }
            return InfoPhotoRules.isPhoto(b.width, b.height, recycled, side)
        }

        private fun isSquircle(p: View): Boolean = runCatching {
            val shape = p.javaClass.getMethod("getProfilePhotoShape").invoke(p) as? Enum<*>
            shape?.name == "SQUIRCLE"
        }.getOrDefault(false)

        /** The strip above the header the photo may run up into: the status bar alone, else nothing; unknown until the insets arrive. */
        private fun measureLift() {
            layout.getLocationOnScreen(at)
            if (at[1] == screenTop && lift >= 0) return
            val insets = layout.rootWindowInsets ?: return
            screenTop = at[1]
            lift = PlainLook.reachUp(at[1], insets.getInsets(WindowInsets.Type.statusBars()).top)
        }

        fun attach() {
            if (listening) return
            val act = activityOf(layout)
            // The member sheet inflates this layout into a dialog of its own, where the page keeps Photo circle.
            ownWindow = act != null && layout.rootView === act.window?.peekDecorView()
            if (!ownWindow) {
                if (!sheetLogged) {
                    sheetLogged = true
                    HookLog.skip("$NAME/sheet", "an info layout outside its page's window keeps Photo circle")
                }
                return
            }
            window = act?.window
            val obs = header.viewTreeObserver
            if (!obs.isAlive) return
            obs.addOnPreDrawListener(this)
            observer = obs
            listening = true
        }

        fun detach() {
            if (listening) {
                val obs = observer
                if (obs != null && obs.isAlive) obs.removeOnPreDrawListener(this) else header.viewTreeObserver.removeOnPreDrawListener(this)
                listening = false
                observer = null
            }
            release()
            glide.stop()
            seenAny = false
        }

        override fun onViewAttachedToWindow(v: View) = attach()

        override fun onViewDetachedFromWindow(v: View) = detach()

        fun fail(t: Throwable) {
            if (failed) return
            failed = true
            engaged = false
            HookLog.fail(NAME, t)
            runCatching { release() }
            glide.stop()
            // WhatsApp's own height back, or the page would keep an empty band where the photo was.
            runCatching {
                val ph = placeholderView()
                val lp = ph?.layoutParams
                if (ph != null && lp != null && stock > 0 && lp.height != stock) {
                    lp.height = stock
                    ph.layoutParams = lp
                }
            }
            // Posted, so the header drops to WhatsApp's height at once without a call back into the frame that failed.
            if (touched || hit) runCatching { layout.post { runCatching { placeholderView()?.let { settle(it) } } } }
        }

        override fun onPreDraw(): Boolean {
            if (failed) return true
            return try {
                frame()
            } catch (t: Throwable) {
                fail(t)
                true
            }
        }

        /** One frame: keep WhatsApp's placeholder on the answer, then place the photo; false only on the frame a change is laid out. */
        private fun frame(): Boolean {
            if (!layout.isAttachedToWindow) return true
            measureLift()
            refresh()
            if (engaged) touched = true
            // A new view and a new height share one layout, so a late photo costs one skipped frame.
            var relayout = engaged && view?.parent !== header && insertView()
            val w = layout.width
            var want = -1
            if (touched && portrait && w > 0) {
                want = wantAt(w)
                foot = want
                // The placeholder runs on below the photo by the room the first card's first line needs.
                val room = if (engaged) measureRoom() else 0
                val tall = want + room
                val ph = placeholderView()
                val lp = ph?.layoutParams
                if (want > 0 && ph != null && lp != null && ph.visibility != View.GONE) {
                    if (lp.height == tall) {
                        resyncedFor = -1
                    } else if (resyncedFor != tall) {
                        resync(ph, lp, tall)
                        relayout = true
                    } else if (!heldLogged) {
                        heldLogged = true
                        logOnce("info full photo: the placeholder did not take $tall after a resync; the page draws as it is")
                    }
                }
            }
            if (relayout) return false
            if (!engaged) {
                release()
                return true
            }
            val v = view ?: return true
            val lp = v.layoutParams as? FrameLayout.LayoutParams ?: return true
            if (lp.topMargin != -lift) {
                lp.topMargin = -lift
                v.layoutParams = lp
                val f = flight
                val flp = f?.layoutParams as? FrameLayout.LayoutParams
                if (f != null && flp != null) {
                    flp.topMargin = -lift
                    f.layoutParams = flp
                }
                return false
            }
            place(v, want)
            heading()
            return true
        }

        /** The answer at [w], from WhatsApp's last own answer, or asked of it once when the width moved since. */
        private fun wantAt(w: Int): Int {
            if (stock >= 0 && stockWidth == w) {
                return if (engaged) InfoPhotoRules.openHeight(stock, w, layout.rootView.height, lift) else stock
            }
            return (openMethod?.invoke(layout, w) as? Int) ?: -1
        }

        // Mirrors WhatsApp's sizer and resync, whose names swap between builds.
        private fun resync(ph: View, lp: ViewGroup.LayoutParams, want: Int) {
            resyncedFor = want
            lp.height = want
            ph.layoutParams = lp
            settle(ph)
            // Hidden until the next frame places it, so a late photo never draws in a header still at the old height.
            view?.let { if (it.visibility != View.INVISIBLE && it.visibility != View.GONE) it.visibility = View.INVISIBLE }
            HookLog.hit(RESYNC, "to $want")
        }

        /** Hands WhatsApp's header the scroll position its own resync would compute, so it sizes itself again. */
        private fun settle(ph: View) {
            val first = listView()?.getChildAt(0)
            val pos = InfoPhotoRules.resyncPos(first != null, first != null && isAncestorOf(first, ph), first?.top ?: 0, layout.height)
            if (pos != null) scrollPos?.invoke(layout, pos)
        }

        /** The room under the photo for the first card below the placeholder, measured again only when that card changes size. */
        private fun measureRoom(): Int {
            val ph = placeholderView() ?: return 0
            val stack = ph.parent as? ViewGroup ?: return 0
            var card: View? = null
            var past = false
            for (i in 0 until stack.childCount) {
                val c = stack.getChildAt(i) ?: continue
                if (c === ph) {
                    past = true
                } else if (past && c.visibility == View.VISIBLE && c.height > 0) {
                    card = c
                    break
                }
            }
            if (card == null) return 0
            // Business's label row comes before the name's card; the room is the name's, so the row keeps the edge it had.
            if (labelRowId != 0 && card.id == labelRowId) return 0
            if (card === roomCard && card.width == roomW && card.height == roomH) return roomOf
            roomCard = card
            roomW = card.width
            roomH = card.height
            val cap = firstCap(card, 0, 0)
            roomOf = if (cap == Float.MAX_VALUE) 0 else InfoPhotoRules.room(cap, card.dp(INFO_CARD_GAP_DP), card.dp(InfoPhotoRules.FIRST_LINE_DP))
            return roomOf
        }

        /** The highest capitals of any shown line in [v], whose top lies [dy] below the card's, counted before its text arrives; MAX_VALUE where there is none. */
        private fun firstCap(v: View, dy: Int, depth: Int): Float {
            if (v is TextView) {
                val base = v.baseline
                return if (base < 0) Float.MAX_VALUE else InfoPhotoRules.capTop((dy + base).toFloat(), v.textSize)
            }
            val g = v as? ViewGroup ?: return Float.MAX_VALUE
            if (depth >= ROOM_DEPTH) return Float.MAX_VALUE
            var best = Float.MAX_VALUE
            for (i in 0 until g.childCount) {
                val c = g.getChildAt(i) ?: continue
                if (c.visibility != View.VISIBLE || c.height <= 0) continue
                val cap = firstCap(c, dy + c.top, depth + 1)
                if (cap < best) best = cap
            }
            return best
        }

        /** The list's own touch handling saw [action]: a finger holds the header where it is, a lift starts the looks. */
        fun touch(list: ViewGroup, action: Int) {
            when (action) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> if (!glide.finger) glide.down()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val sig = signature(list)
                    glide.up(SystemClock.uptimeMillis(), sig)
                    lookAt = sig
                    list.removeCallbacks(look)
                    if (engaged && !failed && canGlide(list)) list.postOnAnimation(look) else glide.stop()
                }
            }
        }

        /** One look, a frame after the lift or the last look: once the list rests, a header left part way glides on to an end. */
        private fun lookNow() {
            if (!glide.watching) return
            val list = listView()
            val open = lastAnswer
            if (list == null || failed || !engaged || open <= 0 || !layout.isAttachedToWindow) {
                glide.stop()
                return
            }
            val ph = placeholderView()
            val first = list.getChildAt(0)
            val row0 = first != null && ph != null && isAncestorOf(first, ph)
            val top = if (row0) first.top else 0
            val fold = foldedAt()
            val sig = signature(list)
            // A RecyclerView says when it still runs on by itself; it is asked only once nothing moved.
            val settling = list !is AbsListView && sig == lookAt && recyclerBusy(list)
            lookAt = sig
            // The frame's own clock, the one a fling in this frame moved by.
            val d = glide.look(
                AnimationUtils.currentAnimationTimeMillis(), sig, settling, InfoPhotoRules.phase(row0, top, header.height, open, fold),
                InfoPhotoRules.toOpen(top), InfoPhotoRules.toFold(open, top, fold), InfoPhotoRules.foldShare(open, top, fold), open,
            )
            if (d != 0) glideBy(list, d, InfoPhotoRules.glideMs(d, open))
            if (glide.stuck) HookLog.hit(GLIDE_STUCK, "a header stayed part way after every glide one lift allows")
            if (glide.watching) list.postOnAnimation(look)
        }

        /** A list view glides by its own smooth scroll; a RecyclerView only where its scroll state could be set. */
        private fun canGlide(list: ViewGroup): Boolean = list is AbsListView || recyclerSetState != null

        /** The header's folded height: the bar, plus the status bar strip WhatsApp pads it down by on a page drawn behind the status bar. */
        private fun foldedAt(): Float = InfoPhotoRules.foldedHeight(barHeight(), toolbarView()?.paddingTop ?: 0)

        private fun recyclerBusy(list: ViewGroup): Boolean = ((recyclerState?.invoke(list) as? Int) ?: RECYCLER_IDLE) != RECYCLER_IDLE

        /** Where the list stands: its first child and that child's top, which any scroll changes. */
        private fun signature(list: ViewGroup): Long {
            val first = list.getChildAt(0) ?: return 0L
            return (System.identityHashCode(first).toLong() shl 32) or (first.top.toLong() and 0xFFFFFFFFL)
        }

        /** Glides the list by [d] over [ms]: a list view by its own smooth scroll, a RecyclerView by its own scroll under its settling state. */
        private fun glideBy(list: ViewGroup, d: Int, ms: Int) {
            HookLog.hit(GLIDE, "a header left part way glides on to an end")
            if (list is AbsListView) {
                // Ends a fling still in its last pixels first, so one scroller moves the list.
                list.smoothScrollBy(0, 0)
                list.smoothScrollBy(d, ms)
                return
            }
            val set = recyclerSetState ?: return
            // Settling, as in its own smooth scroll, so a finger stops it as it stops that.
            set.invoke(list, RECYCLER_SETTLING)
            driving = list
            driveStart = AnimationUtils.currentAnimationTimeMillis()
            driveMs = ms.coerceAtLeast(1)
            driveTotal = d
            driveDone = 0
            list.removeCallbacks(drive)
            list.postOnAnimation(drive)
        }

        /** One frame of a RecyclerView glide: the list's own scroll by what the curve adds; a finger on the list ends it. */
        private fun step() {
            val list = driving ?: return
            if (glide.finger || failed || !list.isAttachedToWindow) {
                driving = null
                return
            }
            val t = ((AnimationUtils.currentAnimationTimeMillis() - driveStart).toFloat() / driveMs).coerceIn(0f, 1f)
            val reach = (driveTotal * InfoPhotoRules.glideAt(t)).roundToInt()
            if (reach != driveDone) {
                list.scrollBy(0, reach - driveDone)
                driveDone = reach
            }
            if (t < 1f) {
                list.postOnAnimation(drive)
                return
            }
            driving = null
            recyclerSetState?.invoke(list, RECYCLER_IDLE)
        }

        private fun stopDrive() {
            val list = driving ?: return
            driving = null
            list.removeCallbacks(drive)
            if (!glide.finger) runCatching { recyclerSetState?.invoke(list, RECYCLER_IDLE) }
        }

        /** Tells the glide how far the list moved since the last frame, from row 0's top, and starts the looks for a header found part way without a lift. */
        private fun heading() {
            val list = listView() ?: return
            val ph = placeholderView() ?: return
            val first = list.getChildAt(0)
            val row0 = first != null && isAncestorOf(first, ph)
            val top = if (row0) first.top else InfoPhotoRules.NO_ROW
            if (seenAny) glide.moved(InfoPhotoRules.travel(seenTop, top), slop())
            seenTop = top
            seenAny = true
            // A scroll no finger made, a photo landing late or a turn of the phone can leave the header part way too.
            val open = lastAnswer
            if (open <= 0 || glide.watching || glide.finger || !canGlide(list)) return
            if (InfoPhotoRules.phase(row0, top, header.height, open, foldedAt()) != InfoPhotoRules.PART) return
            val sig = signature(list)
            if (!glide.rest(AnimationUtils.currentAnimationTimeMillis(), sig)) return
            lookAt = sig
            list.removeCallbacks(look)
            list.postOnAnimation(look)
        }

        private fun slop(): Int {
            if (slop < 0) slop = ViewConfiguration.get(layout.context).scaledTouchSlop
            return slop
        }

        /** Puts the photo's view and its flight view in the header; true, as the frame that inserts them must be laid out before it draws. */
        private fun insertView(): Boolean {
            val v = InfoPhotoView(header.context)
            // Over the covering pane at index 0, under every view WhatsApp draws in the header.
            val index = if (header.childCount > 0 && header.getChildAt(0) is GlassView) 1 else 0
            val lp = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            lp.topMargin = -lift
            header.addView(v, index, lp)
            view = v
            flight?.let { (it.parent as? ViewGroup)?.removeView(it) }
            val f = flightView()
            val flp = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            flp.topMargin = -lift
            header.addView(f, index + 1, flp)
            flight = f
            logOnce("info full photo inserted")
            return true
        }

        /** Laid out as the photo is and drawing nothing, read as the centre crop the photo is drawn with. */
        private fun flightView(): ImageView = ImageView(header.context).apply {
            setTag(flightKey, true)
            scaleType = ImageView.ScaleType.CENTER_CROP
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            isClickable = false
            isFocusable = false
        }

        private fun place(v: InfoPhotoView, open: Int) {
            val bitmap = seen ?: return
            if (open <= 0) return
            if (v.bitmap !== bitmap) v.show(bitmap, crossFade = v.bitmap != null)
            val bar = barHeight()
            val p = InfoPhotoRules.progress(open, header.height, bar)
            val t = InfoPhotoRules.morph(p)
            val drawn = InfoPhotoRules.drawnAlpha(p)
            val vw = v.width.toFloat()
            val vh = v.height.toFloat()
            var l = 0f
            var top = 0f
            var r = vw
            var b = vh
            var corner = 0f
            // The target is read live, so it follows WhatsApp's own transforms and New Glass Style's slide.
            if (t > 0f && smallBox(v)) {
                l = InfoPhotoRules.lerp(0f, target.left, t)
                top = InfoPhotoRules.lerp(0f, target.top, t)
                r = InfoPhotoRules.lerp(vw, target.right, t)
                b = InfoPhotoRules.lerp(vh, target.bottom, t)
                corner = InfoPhotoRules.corner(t, r - l, b - top, squircle)
            }
            val fade = InfoPhotoRules.topFade(t, drawn)
            v.topFadeShape(InfoPhotoRules.topFadeHold(lift, bar), InfoPhotoRules.topFadeEnd(lift, bar))
            v.place(l, top, r, b, corner, InfoPhotoRules.fadeShift(t), drawn, fade)
            val vis = if (drawn > 0f) View.VISIBLE else View.GONE
            if (v.visibility != vis) v.visibility = vis
            handOff = InfoPhotoRules.handsOff(engaged, vis == View.VISIBLE, t, drawn)
            small(p)
            icons(InfoPhotoRules.whiteStatusIcons(top, b, lift, drawn) && barClear())
            glyphs(InfoPhotoRules.iconStep(fade))
            tap(true)
        }

        /** The small photo's own box in [v]'s pixels, through every transform WhatsApp has on it now. */
        private fun smallBox(v: View): Boolean {
            val p = photoView() ?: return false
            if (p.width <= 0 || p.height <= 0) return false
            toLocal.reset()
            p.transformMatrixToGlobal(toLocal)
            v.transformMatrixToLocal(toLocal)
            target.set(p.paddingLeft.toFloat(), p.paddingTop.toFloat(), (p.width - p.paddingRight).toFloat(), (p.height - p.paddingBottom).toFloat())
            toLocal.mapRect(target)
            return target.width() > 0f && target.height() > 0f
        }

        // Hidden, not faded: an invisible circle cannot take the drag meant for the list.
        private fun small(progress: Float) {
            val s = smallView() ?: return
            if (!smallHeld) {
                smallHeld = true
                smallVisibility = s.visibility
                smallAlphaWas = s.alpha
            }
            val handing = progress > InfoPhotoRules.MORPH_END
            val vis = if (handing) smallVisibility else View.INVISIBLE
            val a = if (handing) smallAlphaWas * InfoPhotoRules.smallAlpha(progress) else smallAlphaWas
            if (s.visibility != vis) s.visibility = vis
            if (s.alpha != a) s.alpha = a
            ghost(!handing)
        }

        // WhatsApp's photo transition draws the round photo's frame in the window's overlay, past its hidden parent; an empty clip hides it there too.
        private fun ghost(hide: Boolean) {
            if (hide == ghostHeld) {
                // A bounds transition sets its own clip when it ends, so the empty one goes back on.
                if (hide) container?.let { if (!it.getClipBounds(clipNow) || !clipNow.isEmpty) it.clipBounds = noArea }
                return
            }
            if (hide) {
                val c = (if (containerId != 0) smallView()?.findViewById<View>(containerId) else null) ?: return
                ghostHad = c.getClipBounds(ghostWas)
                c.clipBounds = noArea
                container = c
                ghostHeld = true
            } else {
                container?.clipBounds = if (ghostHad) ghostWas else null
                container = null
                ghostHeld = false
            }
        }

        /** White status icons while the photo is under them, WhatsApp's last value back after; WaThemer's own strip keeps its icons. */
        @Suppress("DEPRECATION")
        private fun icons(white: Boolean) {
            val decor = layout.rootView
            val vis = decor.systemUiVisibility
            val light = (vis and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR) != 0
            if (white) {
                if (!iconsHeld) {
                    if (stripCovers()) return
                    iconsHeld = true
                    theirLight = light
                } else if (light) {
                    theirLight = true
                }
                if (light) decor.systemUiVisibility = vis and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
            } else if (iconsHeld) {
                iconsHeld = false
                if (theirLight && !light) decor.systemUiVisibility = vis or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
            }
        }

        /** While this page holds the icons, takes back the flag WhatsApp's header has just written. */
        @Suppress("DEPRECATION")
        fun keepIcons() {
            if (!iconsHeld || !barClear()) return
            val decor = layout.rootView
            val vis = decor.systemUiVisibility
            if ((vis and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR) == 0) return
            theirLight = true
            decor.systemUiVisibility = vis and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
        }

        // Where WhatsApp still paints its own status bar, the photo is hidden under it and the icons stay WhatsApp's.
        @Suppress("DEPRECATION")
        private fun barClear(): Boolean {
            val w = window ?: return false
            return InfoPhotoRules.barClear(w.statusBarColor)
        }

        private fun stripCovers(): Boolean {
            val content = layout.rootView.findViewById<View>(android.R.id.content) ?: return false
            val parent = content.parent as? ViewGroup ?: return false
            for (i in 0 until parent.childCount) {
                val c = parent.getChildAt(i) ?: continue
                if (c.tag == STRIP_TAG && c.visibility == View.VISIBLE) return true
            }
            return false
        }

        private fun glyphs(step: Int) {
            val want = if (step > 0 && InfoPhotoRules.whitens(toolbarIconsColored, coverShown())) step else 0
            if (want == iconStep) return
            val bar = toolbarView() ?: return
            iconStep = want
            bar.setRenderEffect(if (want <= 0) null else effect(want))
        }

        /** True while WhatsApp's cover layout has a cover, or its placeholder, in the header: it draws its own scrim behind Back and the menu. */
        private fun coverShown(): Boolean {
            val p = pictureView() ?: return false
            return p.background != null || (p as? ImageView)?.drawable != null
        }

        private fun tap(on: Boolean) {
            if (on == tapOn) return
            val ph = placeholderView() ?: return
            tapOn = on
            if (on) {
                savedDesc = ph.contentDescription
                savedImportance = ph.importantForAccessibility
                pressOnPhoto = true
                ph.setOnClickListener(tap)
                ph.setOnTouchListener(press)
                ourDesc = photoView()?.contentDescription
                ph.contentDescription = ourDesc
                ph.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            } else {
                ph.setOnClickListener(null)
                ph.setOnTouchListener(null)
                ph.isClickable = false
                // WhatsApp writes its own description here as the page scrolls, and only ours is taken back.
                if (ph.contentDescription === ourDesc) ph.contentDescription = savedDesc
                ph.importantForAccessibility = savedImportance
                ourDesc = null
            }
        }

        /** The flight view when [shared] lies in WhatsApp's small photo and the photo shows as a plain full rectangle; else null. */
        fun handOffFor(shared: View): View? {
            if (!handOff || failed || !engaged) return null
            val s = smallView() ?: return null
            if (!isAncestorOf(s, shared)) return null
            val v = view?.takeIf { it.visibility == View.VISIBLE && it.isAttachedToWindow && it.width > 0 && it.height > 0 } ?: return null
            // The flight starts from this box, so it must be the photo's.
            val f = flight?.takeIf {
                it.visibility == View.VISIBLE && it.isAttachedToWindow && it.left == v.left && it.top == v.top && it.right == v.right && it.bottom == v.bottom
            } ?: return null
            holding = true
            return f
        }

        /** Gives back everything this page took; each part writes only while it holds something. */
        fun release() {
            handOff = false
            holding = false
            view?.let {
                if (it.visibility != View.GONE) it.visibility = View.GONE
                it.clear()
            }
            if (smallHeld) {
                smallHeld = false
                small?.let {
                    it.visibility = smallVisibility
                    it.alpha = smallAlphaWas
                }
            }
            ghost(false)
            icons(false)
            glyphs(0)
            tap(false)
            stopDrive()
        }

        private fun barHeight(): Float {
            val min = toolbarView()?.minimumHeight ?: 0
            return if (min > 0) min.toFloat() else header.dp(BAR_DP)
        }

        private fun photoView(): ImageView? {
            photo?.takeIf { it.isAttachedToWindow }?.let { return it }
            return (header.findViewById<View>(photoId) as? ImageView).also { photo = it }
        }

        private fun smallView(): View? {
            small?.takeIf { it.isAttachedToWindow }?.let { return it }
            return header.findViewById<View>(smallId).also { small = it }
        }

        private fun placeholderView(): View? {
            placeholder?.takeIf { it.isAttachedToWindow }?.let { return it }
            return layout.findViewById<View>(placeholderId).also { placeholder = it }
        }

        private fun toolbarView(): View? {
            toolbar?.takeIf { it.parent === header }?.let { return it }
            for (i in 0 until header.childCount) {
                val c = header.getChildAt(i) ?: continue
                if (c.id == toolbarId) {
                    toolbar = c
                    return c
                }
            }
            return null
        }

        private fun pictureView(): View? {
            picture?.takeIf { it.parent === header }?.let { return it }
            if (pictureId == 0) return null
            for (i in 0 until header.childCount) {
                val c = header.getChildAt(i) ?: continue
                if (c.id == pictureId) {
                    picture = c
                    return c
                }
            }
            return null
        }

        private fun listView(): ViewGroup? {
            var other: ViewGroup? = null
            for (i in 0 until layout.childCount) {
                val c = layout.getChildAt(i)
                if (c === header || c !is ViewGroup) continue
                // The list by its id: on a RecyclerView page the header's own view can be the layout's child for a while.
                if (c.id == android.R.id.list) return c
                if (other == null) other = c
            }
            return other
        }
    }
}
