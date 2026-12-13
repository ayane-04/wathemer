// The photo viewers' black as a blurred, darker copy of the photo: a foreground on the media viewer's black, the profile viewer's whole fill.
// Behind its own switch, read as each viewer opens; videos and photos that already fill the media viewer keep the stock look.
package com.wathemer.app.hooks

import android.app.Application
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.animation.AnimationUtils
import android.widget.ImageView
import com.wathemer.app.glass.BitmapBlur
import com.wathemer.app.glass.GlassView
import com.wathemer.app.hooks.dispatch.ViewThemeDispatcher
import com.wathemer.app.hooks.glass.activityOf
import com.wathemer.app.hooks.glass.tagKey
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.util.PhotoBackdrop
import com.wathemer.app.util.PhotoViewers
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

internal object MediaViewerBackdrop {

    private const val LEDGER = "viewer/backdrop"

    /** The first few blurs get a ledger line each; the ledger writes a name's detail once. */
    private const val NAMED_BAKES = 4

    /** A page covering this much of the window is the one at rest, the only one blurred in the frame. */
    private const val AT_REST = 0.999f

    private const val FILLS_NOTE = "$LEDGER/fills"

    // The signature's fixed part, then what each page adds to it.
    private const val SIG_BASE = 9
    private const val SIG_PAGE = 7

    private const val PROFILE = "viewer/profile"

    private var backgroundId = 0
    private var pagerId = 0
    private var videoId = 0

    /** The profile viewer's root and its zoomable photo, by WhatsApp's names. */
    private var stageRootId = 0
    private var stagePhotoId = 0

    private val driverTag = tagKey("wathemer-viewer-backdrop")
    private val entryTag = tagKey("wathemer-viewer-backdrop-photo")
    private val stageTag = tagKey("wathemer-viewer-backdrop-stage")

    private val main = Handler(Looper.getMainLooper())

    /** One thread that ends when idle, for every blur too big to make inside a frame; viewers open seldom. */
    private val worker: ThreadPoolExecutor by lazy {
        ThreadPoolExecutor(1, 1, 5L, TimeUnit.SECONDS, LinkedBlockingQueue()) { r ->
            Thread(r, "WaThemer-viewer-backdrop").apply {
                isDaemon = true
                priority = Thread.MIN_PRIORITY
            }
        }.apply { allowCoreThreadTimeOut(true) }
    }

    /** Ledger names already written, so a repeat on every page stays one line. */
    private val noted: MutableSet<String> = Collections.synchronizedSet(HashSet())

    /** The switch as last seen, so its line is written when it changes and not at every viewer. */
    private var lastSwitch: Boolean? = null

    private var bakes = 0

    /** Always installs; the switch is read as each viewer opens, so turning it on or off owes no restart. */
    fun install(app: Application) {
        val res = app.resources
        val pkg = app.packageName
        installMedia(res, pkg)
        installProfile(res, pkg)
    }

    private fun installMedia(res: Resources, pkg: String) {
        val layoutId = res.waId("media_view_layout", pkg)
        backgroundId = res.waId("background", pkg)
        pagerId = res.waId("pager_container", pkg)
        // Without it a video page with its thumbnail first would pass for a photo.
        videoId = res.waId("video_view", pkg)
        if (layoutId == 0 || backgroundId == 0 || pagerId == 0 || videoId == 0) {
            HookLog.skip(LEDGER, "the viewer's ids did not resolve")
            return
        }
        ViewThemeDispatcher.onId(layoutId) { v ->
            runCatching { arm(v) }.onFailure { failOnce("$LEDGER/arm", it) }
        }
        HookLog.arm(LEDGER, "read as each viewer opens")
    }

    // The picture frame's id is in the profile viewers' layout alone, so its attach is one of theirs and nothing else's.
    private fun installProfile(res: Resources, pkg: String) {
        val frameId = res.waId("picture_animation_container", pkg)
        stageRootId = res.waId("root_view", pkg)
        stagePhotoId = res.waId("picture", pkg)
        if (frameId == 0 || stageRootId == 0 || stagePhotoId == 0) {
            HookLog.skip(PROFILE, "the profile viewer's ids did not resolve")
            return
        }
        ViewThemeDispatcher.onId(frameId) { v ->
            runCatching { armProfile(v) }.onFailure { failOnce("$PROFILE/arm", it) }
        }
        HookLog.arm(PROFILE, "read as each profile viewer opens")
    }

    private fun arm(v: View) {
        val layout = v as? ViewGroup ?: return
        val old = layout.getTag(driverTag) as? Driver
        if (!switchOn()) {
            if (old != null) {
                old.retire()
                layout.setTag(driverTag, null)
            }
            noteSwitch(false)
            return
        }
        noteSwitch(true)
        // A generic id, so only the viewer's own child counts, never a page's.
        val black = childWithId(layout, backgroundId)
        val pagers = childWithId(layout, pagerId) as? ViewGroup
        if (black == null || pagers == null) {
            skipOnce("$LEDGER/layout", "the viewer has no black view or pager beside it")
            return
        }
        val driver = old?.takeIf { it.black === black && it.pagers === pagers } ?: Driver(layout, black, pagers).also {
            old?.retire()
            layout.setTag(driverTag, it)
            layout.addOnAttachStateChangeListener(it)
        }
        driver.start()
    }

    /** At the attach of the profile viewer's picture frame, after WhatsApp has put its black on the root. */
    private fun armProfile(v: View) {
        val root = rootOf(v)
        if (root == null) {
            skipOnce("$PROFILE/layout", "the profile viewer has no root_view above its picture frame")
            return
        }
        if (root.getTag(stageTag) != null) return
        if (!switchOn()) {
            noteSwitch(false)
            return
        }
        noteSwitch(true)
        if (!PhotoViewers.isViewer(activityOf(root)?.javaClass?.name)) return
        val photo = root.findViewById<View>(stagePhotoId) as? ImageView
        val black = root.background as? ColorDrawable
        if (photo == null || black == null) {
            skipOnce("$PROFILE/fill", "the profile viewer's root holds no plain fill or no photo view, so it keeps its own look")
            return
        }
        val driver = ProfileDriver(root, photo, (v as? ViewGroup)?.getChildAt(0) as? ImageView, black)
        root.setTag(stageTag, driver)
        root.addOnAttachStateChangeListener(driver)
        driver.start()
    }

    private fun rootOf(v: View): View? {
        var p: View? = v
        var hops = 0
        while (p != null && hops < 4) {
            if (p.id == stageRootId) return p
            p = p.parent as? View
            hops++
        }
        return null
    }

    private fun switchOn(): Boolean {
        val p = ModulePrefs.open()
        p.reload()
        return p.getBoolean(Prefs.KEY_PHOTO_VIEWER_BACKDROP, false)
    }

    private fun noteSwitch(on: Boolean) {
        if (lastSwitch == on) return
        lastSwitch = on
        if (!on) HookLog.skip("$LEDGER/off", "the switch is off, so the viewer keeps its black")
    }

    private fun childWithId(parent: ViewGroup, id: Int): View? {
        for (i in 0 until parent.childCount) {
            val c = parent.getChildAt(i) ?: continue
            if (c.id == id) return c
        }
        return null
    }

    /** The page's photo: its first view that is not glass, when that is an ImageView on a page with no video; else null. */
    private fun photoOf(page: ViewGroup): ImageView? {
        if (page.findViewById<View>(videoId) != null) {
            skipOnce("$LEDGER/video", "a video page keeps the stock look")
            return null
        }
        val first = firstOf(page)
        if (first !is ImageView) {
            skipOnce("$LEDGER/page", "a page with no photo view first keeps the stock look")
            return null
        }
        return first
    }

    private fun firstOf(page: ViewGroup): View? {
        for (i in 0 until page.childCount) {
            val c = page.getChildAt(i) ?: continue
            if (c !is GlassView) return c
        }
        return null
    }

    private fun bitmapOf(photo: ImageView): Bitmap? =
        (photo.drawable as? BitmapDrawable)?.bitmap?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }

    private fun entryOf(photo: ImageView): Entry =
        photo.getTag(entryTag) as? Entry ?: Entry().also { photo.setTag(entryTag, it) }

    private fun failOnce(name: String, t: Throwable) {
        if (noted.add(name)) HookLog.fail(name, t)
    }

    private fun skipOnce(name: String, why: String) {
        if (noted.add(name)) HookLog.skip(name, why)
    }

    /** One photo view's blurred picture, kept on the view, so it goes with its page. */
    private class Entry {
        var baked: Bitmap? = null

        /** The size of the picture the blur came from, for the shape test. */
        var fromW = 0
        var fromH = 0

        /** The last picture looked at, blurred or kept; weak, since WhatsApp owns it. */
        var seen: WeakReference<Bitmap>? = null

        var building = false

        /** The page has shown with no backdrop, so the first one to land fades in. */
        var bare = false

        /** When a late backdrop began to fade in; 0 when it showed at once. */
        var shownAt = 0L
    }

    /** What asks for a frame once a blur has landed. */
    private interface Waker {
        fun wake()
    }

    /** One viewer's backdrop: the pre-draw that follows the pager, and the drawable the black view wears. */
    private class Driver(val layout: ViewGroup, val black: View, val pagers: ViewGroup) :
        ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener, Waker {

        private val drawable = BackdropDrawable()

        /** The window's observer the listener went on; a detached view hands out another. */
        private var observer: ViewTreeObserver? = null

        private var worn = false

        /** Set when a blur lands or a fade runs, so the next pre-draw works with nothing moved. */
        var dirty = true

        private var sig = IntArray(SIG_BASE + 4 * SIG_PAGE)
        private var last = IntArray(SIG_BASE + 4 * SIG_PAGE)
        private var lastLen = -1

        // The two pages that cover the window most, as cover, left edge, picture and fade.
        private var c0 = 0f
        private var l0 = 0
        private var p0: Bitmap? = null
        private var a0 = 1f
        private var c1 = 0f
        private var l1 = 0
        private var p1: Bitmap? = null
        private var a1 = 1f

        private val out = FloatArray(2)

        fun start() {
            if (!wear()) return
            val o = layout.viewTreeObserver
            if (observer === o && o.isAlive) return
            stop()
            o.addOnPreDrawListener(this)
            observer = o
            dirty = true
        }

        fun stop() {
            observer?.let { if (it.isAlive) it.removeOnPreDrawListener(this) }
            observer = null
        }

        /** The switch went off: the listeners leave and the black view is WhatsApp's alone again. */
        fun retire() {
            stop()
            layout.removeOnAttachStateChangeListener(this)
            if (black.foreground === drawable) black.foreground = null
            drawable.clear()
        }

        override fun onViewAttachedToWindow(v: View) {
            try {
                start()
            } catch (t: Throwable) {
                failOnce("$LEDGER/start", t)
                stop()
                drawable.clear()
            }
        }

        override fun onViewDetachedFromWindow(v: View) = stop()

        /** Worn at once, so the frame that first draws the viewer has it; a foreground another writer set wins. */
        private fun wear(): Boolean {
            val fg = black.foreground
            if (fg === drawable) return true
            if (fg == null && !worn) {
                worn = true
                black.foreground = drawable
                return true
            }
            standAside()
            return false
        }

        private fun standAside() {
            skipOnce("$LEDGER/worn", "another foreground is on the black view, so the backdrop stands aside")
            stop()
            drawable.clear()
        }

        /** A blur landed with nothing moving, so a frame is asked for to show it. */
        override fun wake() {
            dirty = true
            if (black.isAttachedToWindow) black.invalidate()
        }

        override fun onPreDraw(): Boolean {
            try {
                sync()
            } catch (t: Throwable) {
                failOnce("$LEDGER/sync", t)
                stop()
                drawable.clear()
            }
            return true
        }

        /** Cheap when nothing moved: the pager's scroll, the pages and their pictures, compared as numbers. */
        private fun sync() {
            // Another writer replaced ours after it went on; theirs is left as it is.
            if (black.foreground !== drawable) {
                standAside()
                return
            }
            val pager = pagers.getChildAt(0) as? ViewGroup
            if (pager == null) {
                drawable.clear()
                return
            }
            val n = pager.childCount
            val need = SIG_BASE + n * SIG_PAGE
            if (sig.size < need) sig = IntArray(need)
            if (last.size < need) last = IntArray(need)
            var k = 0
            sig[k++] = System.identityHashCode(pager)
            sig[k++] = pager.scrollX
            sig[k++] = pager.width
            sig[k++] = pager.height
            sig[k++] = pager.paddingLeft
            sig[k++] = pager.paddingRight
            sig[k++] = black.width
            sig[k++] = black.height
            sig[k++] = n
            for (i in 0 until n) {
                val page = pager.getChildAt(i)
                val first = (page as? ViewGroup)?.let { firstOf(it) }
                sig[k++] = System.identityHashCode(page)
                sig[k++] = page?.left ?: 0
                sig[k++] = page?.width ?: 0
                sig[k++] = System.identityHashCode(first)
                sig[k++] = System.identityHashCode((first as? ImageView)?.drawable)
                sig[k++] = first?.width ?: 0
                sig[k++] = first?.height ?: 0
            }
            if (!dirty && k == lastLen && same(k)) return
            System.arraycopy(sig, 0, last, 0, k)
            lastLen = k
            dirty = false
            compose(pager)
        }

        private fun same(k: Int): Boolean {
            for (i in 0 until k) if (sig[i] != last[i]) return false
            return true
        }

        private fun compose(pager: ViewGroup) {
            val winLeft = pager.scrollX + pager.paddingLeft
            val winRight = pager.scrollX + pager.width - pager.paddingRight
            val now = AnimationUtils.currentAnimationTimeMillis()
            c0 = 0f
            c1 = 0f
            p0 = null
            p1 = null
            var fading = false
            for (i in 0 until pager.childCount) {
                val page = pager.getChildAt(i) as? ViewGroup ?: continue
                // A pager's pages fill it; anything smaller is not a page.
                if (page.width < pager.width / 2 || page.height < pager.height / 2) continue
                val cover = PhotoBackdrop.cover(page.left, page.width, winLeft, winRight)
                if (cover <= 0f && !PhotoBackdrop.nearby(page.left, page.width, winLeft, winRight)) continue
                var picture: Bitmap? = null
                var appear = 1f
                val photo = photoOf(page)
                if (photo != null) {
                    val entry = entryOf(photo)
                    val bmp = bitmapOf(photo)
                    if (bmp == null) {
                        if (cover > 0f) entry.bare = true
                    } else if (PhotoBackdrop.fills(photo.width, photo.height, bmp.width, bmp.height)) {
                        // Checked first, so the line is built once and not on every frame of a swipe.
                        if (FILLS_NOTE !in noted) {
                            skipOnce(FILLS_NOTE, "a photo that fills its view keeps the stock look (${bmp.width}x${bmp.height} in ${photo.width}x${photo.height})")
                        }
                    } else {
                        ensure(entry, bmp, cover >= AT_REST, this)
                        picture = entry.baked
                        if (picture == null && cover > 0f) entry.bare = true
                        appear = PhotoBackdrop.appear(entry.shownAt, now)
                        if (appear < 1f && cover > 0f) fading = true
                    }
                }
                if (cover > 0f) offer(cover, page.left, picture, appear)
            }
            // The left page first: the order is stable through a swipe, and the arithmetic is the same either way.
            val leftFirst = c1 <= 0f || l0 <= l1
            val fp = if (leftFirst) p0 else p1
            val sp = if (leftFirst) p1 else p0
            val fw = if (leftFirst) weightOf(p0, c0, c1, a0) else weightOf(p1, c1, c0, a1)
            val sw = if (leftFirst) weightOf(p1, c1, c0, a1) else weightOf(p0, c0, c1, a0)
            PhotoBackdrop.alphas(fw, sw, out)
            drawable.set(fp, out[0], sp, out[1])
            if (fading) {
                // A fade has no motion to drive it, so it asks for its own frames until it ends.
                dirty = true
                black.postInvalidateOnAnimation()
            }
        }

        private fun weightOf(picture: Bitmap?, cover: Float, other: Float, appear: Float): Float =
            if (picture == null) 0f else PhotoBackdrop.weight(cover, other, appear)

        private fun offer(cover: Float, left: Int, picture: Bitmap?, appear: Float) {
            if (cover > c0) {
                c1 = c0
                l1 = l0
                p1 = p0
                a1 = a0
                c0 = cover
                l0 = left
                p0 = picture
                a0 = appear
            } else if (cover > c1) {
                c1 = cover
                l1 = left
                p1 = picture
                a1 = appear
            }
        }
    }

    /** One profile viewer's backdrop: WhatsApp's black wrapped with the photo's blur, kept in step from the window's pre-draw. */
    private class ProfileDriver(val root: View, val photo: ImageView, val animation: ImageView?, black: ColorDrawable) :
        ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener, Waker {

        private val stage = StageDrawable(black)

        private val entry = Entry()

        /** The photo view's own black, given back if the backdrop stands aside. */
        private var photoFill: Drawable? = null

        private var worn = false

        /** The window's observer the listener went on; a detached view hands out another. */
        private var observer: ViewTreeObserver? = null

        fun start() {
            if (!wear()) return
            val o = root.viewTreeObserver
            if (observer === o && o.isAlive) return
            stop()
            o.addOnPreDrawListener(this)
            observer = o
        }

        fun stop() {
            observer?.let { if (it.isAlive) it.removeOnPreDrawListener(this) }
            observer = null
        }

        /** Worn at once, in the attach, so the frame that first draws the viewer has it; the photo's own black goes, so the blur shows below the bar too. */
        private fun wear(): Boolean {
            if (worn) return root.background === stage
            worn = true
            photoFill = photo.background
            root.background = stage
            // After the swap: a view clears its old fill's listener as it takes a new one.
            stage.adopt()
            photo.background = null
            return true
        }

        private fun standAside() {
            skipOnce("$PROFILE/worn", "another fill went onto the profile viewer's root, so the backdrop stands aside")
            stop()
            stage.clear()
            if (photo.background == null) photo.background = photoFill
        }

        override fun wake() {
            if (root.isAttachedToWindow) root.invalidate()
        }

        override fun onViewAttachedToWindow(v: View) {
            try {
                start()
            } catch (t: Throwable) {
                failOnce("$PROFILE/start", t)
                stop()
            }
        }

        override fun onViewDetachedFromWindow(v: View) = stop()

        override fun onPreDraw(): Boolean {
            try {
                sync()
            } catch (t: Throwable) {
                failOnce("$PROFILE/sync", t)
                stop()
                stage.clear()
            }
            return true
        }

        /** Cheap when nothing changed: the root's fill and the picture on show, read as fields. */
        private fun sync() {
            if (root.background !== stage) {
                standAside()
                return
            }
            val bmp = bitmapOf(photo) ?: animation?.let { bitmapOf(it) }
            if (bmp == null) {
                if (entry.baked == null) entry.bare = true
                return
            }
            // Never in the frame: the first frames carry the photo's flight, which a blur on this thread would stall.
            ensure(entry, bmp, false, this)
            val picture = entry.baked
            if (picture == null) {
                entry.bare = true
                return
            }
            val appear = PhotoBackdrop.appear(entry.shownAt, AnimationUtils.currentAnimationTimeMillis())
            stage.set(picture, appear)
            // A fade has no motion to drive it, so it asks for its own frames until it ends.
            if (appear < 1f) root.postInvalidateOnAnimation()
        }
    }

    /** Starts a blur when the page has a picture with none from it yet; a picture of the same shape keeps the blur it has. */
    private fun ensure(entry: Entry, bmp: Bitmap, atRest: Boolean, waker: Waker) {
        if (entry.building) return
        if (entry.seen?.get() === bmp) return
        entry.seen = WeakReference(bmp)
        if (entry.baked != null && PhotoBackdrop.sameShape(entry.fromW, entry.fromH, bmp.width, bmp.height)) {
            HookLog.hit("$LEDGER/kept", "${bmp.width}x${bmp.height} kept the blur made from ${entry.fromW}x${entry.fromH}")
            return
        }
        val w = bmp.width
        val h = bmp.height
        val config = bmp.config
        // Readable only through a full copy on the render thread, so it keeps the stock look.
        if (config == Bitmap.Config.HARDWARE) {
            skipOnce("$LEDGER/hardware", "a hardware picture keeps the stock look (${w}x$h)")
            return
        }
        val t0 = SystemClock.uptimeMillis()
        if (atRest && w.toLong() * h <= PhotoBackdrop.INLINE_PIXELS) {
            land(entry, w, h, config, bakeOrNull(bmp), "in ${SystemClock.uptimeMillis() - t0} ms in the frame")
            return
        }
        // WhatsApp can recycle its picture on this thread, so the worker only ever reads a copy of its own.
        val copy = copyOrNull(bmp) ?: return
        val copied = SystemClock.uptimeMillis() - t0
        entry.building = true
        val self = WeakReference(waker)
        try {
            worker.execute {
                val t1 = SystemClock.uptimeMillis()
                val made = bakeOrNull(copy)
                copy.recycle()
                val ms = SystemClock.uptimeMillis() - t1
                main.post {
                    entry.building = false
                    land(entry, w, h, config, made, "in $ms ms on the worker, after a $copied ms copy in the frame")
                    self.get()?.wake()
                }
            }
        } catch (t: Throwable) {
            entry.building = false
            copy.recycle()
            failOnce("$LEDGER/worker", t)
        }
    }

    /** A first blur fades in when its page already showed bare; a later one for a new shape swaps in at once. */
    private fun land(entry: Entry, w: Int, h: Int, config: Bitmap.Config?, made: Bitmap?, how: String) {
        if (made == null) return
        val first = entry.baked == null
        entry.baked = made
        entry.fromW = w
        entry.fromH = h
        if (first) entry.shownAt = if (entry.bare) AnimationUtils.currentAnimationTimeMillis() else 0L
        val detail = "${w}x$h $config to ${made.width}x${made.height} $how"
        bakes++
        if (bakes <= NAMED_BAKES) HookLog.hit("$LEDGER/bake/$bakes", detail)
        HookLog.hit(LEDGER, detail)
    }

    private fun bakeOrNull(source: Bitmap): Bitmap? =
        try {
            bake(source)
        } catch (t: Throwable) {
            // Out of memory included: the page keeps the stock look.
            failOnce("$LEDGER/bake", t)
            null
        }

    /** WhatsApp's picture shrunk into one the worker owns, its longer side at most [PhotoBackdrop.COPY_TEXELS]; null when that fails. */
    private fun copyOrNull(source: Bitmap): Bitmap? =
        try {
            val size = IntArray(2)
            PhotoBackdrop.copySize(source.width, source.height, size)
            // At its own size createScaledBitmap hands an immutable picture back as itself, so that case copies.
            if (size[0] == source.width && size[1] == source.height) {
                source.copy(Bitmap.Config.ARGB_8888, false) ?: throw IllegalStateException("the picture could not be copied")
            } else {
                Bitmap.createScaledBitmap(source, size[0], size[1], true)
            }
        } catch (t: Throwable) {
            failOnce("$LEDGER/copy", t)
            null
        }

    /** A blurred, darker copy of [source] on black, its longer side at most [PhotoBackdrop.TEXELS]; [source] itself is never recycled. */
    private fun bake(source: Bitmap): Bitmap {
        val small = BitmapBlur.halveTo(source, 1 shl PhotoBackdrop.halvings(source.width, source.height))
        val size = IntArray(2)
        PhotoBackdrop.bakeSize(small.width, small.height, size)
        val w = size[0]
        val h = size[1]
        val fitted = Bitmap.createScaledBitmap(small, w, h, true)
        val px = IntArray(w * h)
        fitted.getPixels(px, 0, w, 0, 0, w, h)
        if (fitted !== small && fitted !== source) fitted.recycle()
        if (small !== source) small.recycle()
        PhotoBackdrop.onBlack(px)
        val flat = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        flat.setPixels(px, 0, w, 0, 0, w, h)
        val soft = BitmapBlur.boxBlur(flat, PhotoBackdrop.BLUR_RADIUS, PhotoBackdrop.BLUR_PASSES)
        flat.recycle()
        soft.getPixels(px, 0, w, 0, 0, w, h)
        PhotoBackdrop.grade(px)
        soft.setPixels(px, 0, w, 0, 0, w, h)
        // Uploads it now, off the frame that first draws it.
        soft.prepareToDraw()
        return soft
    }

    /** Up to two blurred pictures, each cropped to fill the view and drawn at its alpha, the first under the second. */
    private class BackdropDrawable : Drawable() {

        // Filtered for the stretch and dithered against bands; no colour is ever set, so the colour hook never sees them.
        private val paints = arrayOf(
            Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG),
            Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG),
        )
        private val pictures = arrayOfNulls<Bitmap>(2)
        private val alphas = IntArray(2)
        private val matrix = Matrix()
        private val fit = FloatArray(3)

        /** Invalidates only when a picture or an alpha changed. */
        fun set(first: Bitmap?, firstAlpha: Float, second: Bitmap?, secondAlpha: Float) {
            val a = put(0, first, firstAlpha)
            val b = put(1, second, secondAlpha)
            if (a || b) invalidateSelf()
        }

        fun clear() = set(null, 0f, null, 0f)

        private fun put(i: Int, picture: Bitmap?, alpha: Float): Boolean {
            val a = if (picture == null) 0 else (alpha * 255f).roundToInt().coerceIn(0, 255)
            if (pictures[i] === picture && alphas[i] == a) return false
            if (pictures[i] !== picture) {
                pictures[i] = picture
                paints[i].shader = picture?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
                place(i)
            }
            alphas[i] = a
            paints[i].alpha = a
            return true
        }

        /** The shader's matrix crops the picture to the bounds, centred; it changes only with the bounds or the picture. */
        private fun place(i: Int) {
            val p = pictures[i] ?: return
            val shader = paints[i].shader ?: return
            val b = bounds
            if (b.isEmpty) return
            PhotoBackdrop.crop(b.width(), b.height(), p.width, p.height, fit)
            matrix.setScale(fit[0], fit[0])
            matrix.postTranslate(b.left + fit[1], b.top + fit[2])
            shader.setLocalMatrix(matrix)
        }

        override fun onBoundsChange(bounds: Rect) {
            place(0)
            place(1)
        }

        override fun draw(canvas: Canvas) {
            val b = bounds
            if (b.isEmpty) return
            for (i in 0..1) if (pictures[i] != null && alphas[i] > 0) canvas.drawRect(b, paints[i])
        }

        // The view's own alpha fades this with WhatsApp's black, so neither is taken here.
        override fun setAlpha(alpha: Int) {}

        override fun setColorFilter(colorFilter: ColorFilter?) {}

        @Deprecated("Deprecated in Drawable", ReplaceWith("PixelFormat.TRANSLUCENT"))
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    /** The profile viewer's root fill: the photo's blur at the alpha WhatsApp gives its black, the black itself only under a blur still fading in. */
    private class StageDrawable(private val black: ColorDrawable) : Drawable(), Drawable.Callback {

        // Filtered for the stretch and dithered against bands; no colour is ever set, so the colour hook never sees it.
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        private var picture: Bitmap? = null
        private var appear = 1f
        private val matrix = Matrix()
        private val fit = FloatArray(3)

        /** Listens to WhatsApp's black, so its own fade as the photo is dragged away redraws this fill. */
        fun adopt() {
            black.callback = this
        }

        /** Invalidates only when the picture or its fade changed. */
        fun set(p: Bitmap?, a: Float) {
            if (picture === p && appear == a) return
            if (picture !== p) {
                picture = p
                paint.shader = p?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
                place()
            }
            appear = a
            invalidateSelf()
        }

        fun clear() = set(null, 1f)

        /** The shader's matrix crops the picture to the bounds, centred; it changes only with the bounds or the picture. */
        private fun place() {
            val p = picture ?: return
            val shader = paint.shader ?: return
            val b = bounds
            if (b.isEmpty) return
            PhotoBackdrop.crop(b.width(), b.height(), p.width, p.height, fit)
            matrix.setScale(fit[0], fit[0])
            matrix.postTranslate(b.left + fit[1], b.top + fit[2])
            shader.setLocalMatrix(matrix)
        }

        override fun onBoundsChange(bounds: Rect) {
            black.bounds = bounds
            place()
        }

        // The blur is opaque, so once it is all there the black under it is skipped and a drag fades the blur alone, as it faded the black.
        override fun draw(canvas: Canvas) {
            val b = bounds
            if (b.isEmpty) return
            if (picture == null || appear < 1f) black.draw(canvas)
            if (picture == null) return
            val a = PhotoBackdrop.stageAlpha(black.alpha, appear)
            if (a <= 0) return
            paint.alpha = a
            canvas.drawRect(b, paint)
        }

        // Writes to the root's fill go to WhatsApp's black, which the blur follows.
        override fun setAlpha(alpha: Int) {
            black.alpha = alpha
        }

        override fun getAlpha(): Int = black.alpha

        override fun setColorFilter(colorFilter: ColorFilter?) {
            black.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Drawable", ReplaceWith("PixelFormat.TRANSLUCENT"))
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

        override fun invalidateDrawable(who: Drawable) = invalidateSelf()

        override fun scheduleDrawable(who: Drawable, what: Runnable, `when`: Long) = scheduleSelf(what, `when`)

        override fun unscheduleDrawable(who: Drawable, what: Runnable) = unscheduleSelf(what)
    }
}
