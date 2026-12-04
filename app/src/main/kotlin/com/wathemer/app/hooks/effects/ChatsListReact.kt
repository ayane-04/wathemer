// The Chats list reacts when a chat gets a message: its row shimmers once as it rises, and the Chats tab pulses while another tab shows.
package com.wathemer.app.hooks.effects

import android.animation.ValueAnimator
import android.app.Application
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.TextView
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.ModulePrefs
import com.wathemer.app.hooks.WaIds
import com.wathemer.app.hooks.dispatch.ViewThemeDispatcher
import com.wathemer.app.hooks.glass.isNight
import com.wathemer.app.hooks.glass.tagKey
import com.wathemer.app.hooks.waId
import com.wathemer.app.settings.prefs.Prefs
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

internal object ChatsListReact {

    private const val MAX_ROWS = 24
    private const val SHIMMER_MS = 700L
    private const val PULSE_MS = 700L

    /** The menu id WhatsApp gives its Chats tab, in the consumer app and in Business. */
    private const val CHATS_TAB = 200

    private var photoId = 0
    private var nameId = 0
    private var navId = 0
    private var indicatorId = 0
    private var iconId = 0
    private var everyMs = 0L
    private var inGroups = true
    private var nextAt = 0L
    private val watchTag = tagKey("wathemer-chats-react")
    private val loc = IntArray(2)
    private val rootLoc = IntArray(2)

    /** Hooks every Chats list as it attaches; stands down when the ids it reads are not there. */
    fun install(app: Application) {
        val res = app.resources
        val pkg = app.packageName
        photoId = res.waId("contact_photo", pkg)
        nameId = res.waId("conversations_row_contact_name", pkg)
        navId = res.waId("bottom_nav", pkg)
        indicatorId = res.waId("navigation_bar_item_active_indicator_view", pkg)
        iconId = res.waId("navigation_bar_item_icon_view", pkg)
        if (photoId == 0 && nameId == 0) {
            HookLog.skip("reactions/chats", "neither the row's photo nor its name id resolved")
            return
        }
        val prefs = ModulePrefs.open()
        prefs.reload()
        everyMs = if (prefs.getString(Prefs.KEY_REACT_RATE, Prefs.REACT_EVERY_MESSAGE) == Prefs.REACT_EVERY_15S) 15_000L else 0L
        inGroups = prefs.getBoolean(Prefs.KEY_REACT_GROUPS, true)
        ViewThemeDispatcher.onId(android.R.id.list) { v -> runCatching { attach(v) }.onFailure { HookLog.fail("reactions/chats/attach", it) } }
        HookLog.arm("reactions/chats")
    }

    private fun attach(list: View) {
        if (list !is ViewGroup || !WaIds.classIs(list.parent, "ConversationsContainer")) return
        if (list.getTag(watchTag) != null) return
        val watch = Watch(list)
        list.setTag(watchTag, watch)
        list.addOnAttachStateChangeListener(watch)
        if (list.isAttachedToWindow) watch.register()
    }

    /** Compares the rows each frame the list draws; a chat that took a slot with the rows below it moved down one has risen. */
    private class Watch(private val list: ViewGroup) : ViewTreeObserver.OnPreDrawListener, ViewTreeObserver.OnWindowFocusChangeListener, View.OnAttachStateChangeListener {
        private val prevKeys = arrayOfNulls<String>(MAX_ROWS)
        private val prevTops = IntArray(MAX_ROWS)
        private var prevN = 0
        private val curKeys = arrayOfNulls<String>(MAX_ROWS)
        private val curTops = IntArray(MAX_ROWS)
        private val curAt = IntArray(MAX_ROWS)

        private var registered = false
        private var failed = false

        /** Once only: the attach callback and the first attach can both ask, and a second registration would outlive the first removal. */
        fun register() {
            if (registered) return
            registered = true
            prevN = 0
            list.viewTreeObserver.addOnPreDrawListener(this)
            list.viewTreeObserver.addOnWindowFocusChangeListener(this)
        }

        override fun onViewAttachedToWindow(v: View) {
            register()
        }

        override fun onViewDetachedFromWindow(v: View) {
            // The observer belongs to the window; a listener left behind would keep this list alive.
            if (!registered) return
            registered = false
            v.viewTreeObserver.removeOnPreDrawListener(this)
            v.viewTreeObserver.removeOnWindowFocusChangeListener(this)
        }

        override fun onWindowFocusChanged(hasFocus: Boolean) {
            // Home loses focus when a chat opens, so what it shows on the way back is a first look, not a change.
            if (!hasFocus) prevN = 0
        }

        override fun onPreDraw(): Boolean {
            if (failed) return true
            runCatching { look() }.onFailure {
                // A look that throws would throw every frame; it stops after the first and is logged once.
                failed = true
                HookLog.fail("reactions/chats/look", it)
            }
            return true
        }

        private fun look() {
            // A list that is hidden or empty forgets what it showed, so what it shows next is never read as a change.
            if (!list.isShown || list.childCount == 0) {
                prevN = 0
                return
            }
            var n = 0
            for (i in 0 until min(list.childCount, MAX_ROWS)) {
                val child = list.getChildAt(i) ?: continue
                val key = keyOf(child) ?: continue
                curKeys[n] = key
                curTops[n] = child.top
                curAt[n] = i
                n++
            }
            val risen = ChatRise.slot(prevKeys, prevTops, prevN, curKeys, curTops, n)
            if (risen >= 0) arrived(list.getChildAt(curAt[risen]), curKeys[risen])
            for (i in 0 until n) {
                prevKeys[i] = curKeys[i]
                prevTops[i] = curTops[i]
            }
            prevN = n
        }

        private fun keyOf(child: View): String? {
            val photo = if (photoId != 0) child.findViewById<View>(photoId) else null
            val tn = photo?.transitionName
            if (!tn.isNullOrEmpty()) return tn
            val name = if (nameId != 0) child.findViewById<View>(nameId) as? TextView else null
            return name?.text?.toString()?.takeIf { it.isNotEmpty() }
        }

        private fun arrived(row: View?, key: String?) {
            if (row == null) return
            // The key carries the chat's id, which ends in @g.us for a group.
            if (!inGroups && key != null && key.endsWith("@g.us")) return
            val now = SystemClock.elapsedRealtime()
            if (now < nextAt || !ValueAnimator.areAnimatorsEnabled()) return
            nextAt = if (everyMs > 0L) now + everyMs else 0L
            HookLog.hit("reactions/chats/play")
            list.getLocationOnScreen(loc)
            list.rootView.getLocationOnScreen(rootLoc)
            val current = list.isShown && abs(loc[0] - rootLoc[0]) < list.width / 2
            if (current) shimmer(row) else pulse(list)
        }
    }

    // ── The row ──

    /** One soft band crossing the row, as a drawable in the row's overlay; dropped early if the row moves or leaves. */
    private fun shimmer(row: View) {
        if (row.width <= 0 || row.height <= 0) return
        val sheen = Sheen(if (isNight(row)) 0x33FFFFFF else 0x22000000, row.width.toFloat())
        sheen.setBounds(0, 0, row.width, row.height)
        row.overlay.add(sheen)
        val top = row.top
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = SHIMMER_MS
            addUpdateListener {
                if (!row.isAttachedToWindow || row.top != top) {
                    cancel()
                    return@addUpdateListener
                }
                sheen.progress = it.animatedValue as Float
                sheen.invalidateSelf()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    row.overlay.remove(sheen)
                }
            })
            start()
        }
    }

    private class Sheen(private val color: Int, width: Float) : Drawable() {
        var progress = 0f
        private val band = width * 0.45f
        private val matrix = Matrix()
        private val paint = Paint()
        private val clear = color and 0x00FFFFFF
        private val gradient = LinearGradient(0f, 0f, band, 0f, intArrayOf(clear, color, clear), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)

        override fun draw(canvas: Canvas) {
            val b = bounds
            // Eased across, and faded in and out at its ends so it neither pops in nor stops on the edge.
            val e = progress * progress * (3f - 2f * progress)
            val edge = 1f - abs(progress * 2f - 1f).let { it * it * it }
            matrix.setTranslate(-band + (b.width() + band) * e, 0f)
            gradient.setLocalMatrix(matrix)
            paint.shader = gradient
            paint.alpha = (255f * edge).toInt().coerceIn(0, 255)
            canvas.drawRect(b, paint)
        }

        override fun setAlpha(alpha: Int) = Unit

        override fun setColorFilter(colorFilter: ColorFilter?) = Unit

        @Deprecated("Deprecated in Drawable", ReplaceWith("PixelFormat.TRANSLUCENT"))
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    // ── The tab ──

    /** A swell and one ring around the Chats tab's pill, in the bar's overlay. */
    private fun pulse(list: View) {
        val bar = if (navId != 0) list.rootView.findViewById<ViewGroup>(navId) else null
        val tab = bar?.findViewById<View>(CHATS_TAB)
        if (bar == null || tab == null || !tab.isShown || bar.width <= 0) return
        val box = Rect()
        val mark = (if (indicatorId != 0) tab.findViewById<View>(indicatorId) else null)?.takeIf { it.width > 0 }
            ?: (if (iconId != 0) tab.findViewById<View>(iconId) else null)
            ?: tab
        mark.getDrawingRect(box)
        bar.offsetDescendantRectToMyCoords(mark, box)
        val density = bar.resources.displayMetrics.density
        val ring = Pulse(box.exactCenterX(), box.exactCenterY(), maxOf(box.width(), box.height()) / 2f + 4f * density, if (isNight(bar)) 0xFFFFFFFF.toInt() else 0xFF000000.toInt(), density)
        ring.setBounds(0, 0, bar.width, bar.height)
        bar.overlay.add(ring)
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = PULSE_MS
            addUpdateListener {
                ring.progress = it.animatedValue as Float
                ring.invalidateSelf()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    bar.overlay.remove(ring)
                }
            })
            start()
        }
    }

    private class Pulse(
        private val cx: Float,
        private val cy: Float,
        private val r0: Float,
        private val color: Int,
        private val density: Float,
    ) : Drawable() {
        var progress = 0f
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val disc = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun draw(canvas: Canvas) {
            val p = progress
            val swell = sin(PI * p).toFloat()
            val out = 1f - (1f - p) * (1f - p)
            disc.color = color
            disc.alpha = (70f * swell).toInt()
            canvas.drawCircle(cx, cy, r0 * (1f + 0.22f * swell), disc)
            ring.color = color
            ring.strokeWidth = 2f * density * (1f - 0.5f * p)
            ring.alpha = (170f * (1f - p) * (1f - p)).toInt().coerceIn(0, 255)
            canvas.drawCircle(cx, cy, r0 * (1f + 0.9f * out), ring)
        }

        override fun setAlpha(alpha: Int) = Unit

        override fun setColorFilter(colorFilter: ColorFilter?) = Unit

        @Deprecated("Deprecated in Drawable", ReplaceWith("PixelFormat.TRANSLUCENT"))
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
}
