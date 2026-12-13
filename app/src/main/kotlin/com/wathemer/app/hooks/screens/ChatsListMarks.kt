// Unread Dot, Glow and Edge bar: the dot replaces the count's pill, the other two hide the count and draw behind the rows.
package com.wathemer.app.hooks.screens

import android.app.Application
import android.content.res.ColorStateList
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import android.view.ViewStub
import android.view.ViewTreeObserver
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.ModulePrefs
import com.wathemer.app.hooks.glass.IOS_STYLE
import com.wathemer.app.hooks.glass.chatsPageOf
import com.wathemer.app.hooks.glass.glassTint
import com.wathemer.app.hooks.glass.isNight
import com.wathemer.app.hooks.glass.tagKey
import com.wathemer.app.settings.prefs.Prefs
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.lang.ref.WeakReference
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt

/** The ids of the chat row's views, resolved once at install; 0 for one that is missing. */
internal class ChatIds(
    val row: Int,
    val photo: Int,
    val badge: Int,
    val bottomRow: Int,
    val headerBadge: Int,
    val header: Int,
)

internal object ChatsListMarks {

    private const val DOT = 1

    private const val GLOW = 2

    private const val BAR = 3

    private const val DOT_DP = 12f

    private const val DOT_RIM_DP = 1f

    /** Where the falloff starts, as a fraction of the photo view's half width; inside the photo so no flat band shows. */
    private const val GLOW_START = 0.9f

    /** How far the glow reaches past its start, as a fraction of it. */
    private const val GLOW_REACH = 0.55f

    /** The glow's strongest alpha over a dark surface. */
    private const val GLOW_PEAK_DARK = 0.5f

    /** The glow's strongest alpha over a light surface. */
    private const val GLOW_PEAK_LIGHT = 0.3f

    /** Segments in the glow's falloff curve. */
    private const val GLOW_STOPS = 8

    /** Darkness steps, so a luma that drifts by a hair does not rebuild the gradient. */
    private const val GLOW_LEVELS = 8

    private const val BAR_WIDTH_DP = 3.5f

    private const val BAR_HEIGHT_DP = 30f

    private const val BAR_GAP_DP = 4f

    /** More rows than a screen shows, so the arrays never grow. */
    private const val MAX_MARKS = 24

    private val BADGE_CLASSES = listOf(
        "com.whatsapp.ui.wds.components.badge.WDSBadge",
        "com.whatsapp.wds.components.badge.WDSBadge",
        "com.whatsapp.wds.components.WDSBadge",
    )

    private val scopeTag = tagKey("wathemer-chats-unread-scope")

    private val refsTag = tagKey("wathemer-chats-unread-refs")

    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val dotRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0x38FFFFFF
    }

    private var kind = 0

    private var accent = 0

    private var ids = ChatIds(0, 0, 0, 0, 0, 0)

    private var loggedHit = false

    /** True when the choice needs marks drawn behind the rows, not only the badge hook. */
    val needsList: Boolean get() = kind == GLOW || kind == BAR

    /** Hooks the count badge's draw; false stands the option down. */
    fun arm(app: Application, chatIds: ChatIds, choice: String): Boolean {
        kind = when (choice) {
            "dot" -> DOT
            "glow" -> GLOW
            "bar" -> BAR
            else -> 0
        }
        if (kind == 0) return false
        // Glow and bar read the photo for their place and the bottom row for the badge, so they need both.
        val missing = chatIds.row == 0 || chatIds.badge == 0 || (kind != DOT && (chatIds.photo == 0 || chatIds.bottomRow == 0))
        if (missing) {
            HookLog.skip("screens/chatsList/unread", "a row id is missing")
            kind = 0
            return false
        }
        // Glow and bar sit behind the rows, so a row colour of the user's would hide them along with the count.
        if (kind != DOT && ModulePrefs.open().getInt(Prefs.OVR_CHATLIST_BG, 0) != 0) {
            HookLog.skip("screens/chatsList/unread", "the chat list background token is set")
            kind = 0
            return false
        }
        ids = chatIds
        accent = accentColour()
        dotPaint.color = accent
        val cls = BADGE_CLASSES.firstNotNullOfOrNull { runCatching { app.classLoader.loadClass(it) }.getOrNull() }
        val onDraw = cls?.let { c -> runCatching { c.getDeclaredMethod("onDraw", Canvas::class.java) }.getOrNull() }
        if (onDraw == null) {
            HookLog.skip("screens/chatsList/unread", "WDSBadge.onDraw not found")
            kind = 0
            return false
        }
        XposedBridge.hookMethod(onDraw, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                if (kind == 0) return
                val v = param.thisObject as? View ?: return
                if (!isCountBadge(v.id) || !inChatsList(v)) return
                if (kind != DOT && !markable(v)) return
                // Skipping the original takes the count away; Dot draws its own circle in its place.
                param.result = null
                if (kind == DOT) (param.args[0] as? Canvas)?.let { drawDot(v, it) }
                if (!loggedHit) {
                    loggedHit = true
                    HookLog.hit("screens/chatsList/unread", "badge draw")
                }
            }
        })
        HookLog.arm("screens/chatsList/unread", choice)
        return true
    }

    /** Gives the count back to every row: nothing is left to draw the glow or the bar in its place. */
    fun abandon(why: String = "the list background could not be installed") {
        kind = 0
        HookLog.skip("screens/chatsList/unread", why)
    }

    /** Marks for [list], drawn by whatever hosts the list's background. */
    fun marksFor(list: View): Marks = Marks(list)

    /** Marks as the list's whole background, for a list whose card still draws the glass behind it. */
    fun seatAlone(list: View) {
        MarksBackground(list, Marks(list)).install()
    }

    /** Marks over the fill the list paints itself, for a list with no glass behind it. */
    fun seatOver(list: View) {
        MarksOverFill(list, Marks(list)).install()
    }

    /** The unread accent token, else the theme's primary, else WhatsApp's own green. */
    private fun accentColour(): Int {
        val p = ModulePrefs.open()
        val token = p.getInt(Prefs.KEY_UNREAD_ACCENT, 0)
        if (token != 0) return token
        val primary = if (p.contains(Prefs.KEY_PRIMARY)) p.getInt(Prefs.KEY_PRIMARY, 0) else 0
        return if (primary != 0) primary else Prefs.DEFAULT_PRIMARY
    }

    /** 1 over a dark surface, 0 over a light one: night mode without glass or in New Glass Style, else the tint's luma, which is the wallpaper's darkness. */
    private fun surfaceDark(v: View): Float {
        if (!ScreenOpts.glass || IOS_STYLE) return if (isNight(v)) 1f else 0f
        val c = glassTint(255)
        return ((0.2126f * Color.red(c) + 0.7152f * Color.green(c) + 0.0722f * Color.blue(c)) / 255f).coerceIn(0f, 1f)
    }

    /** A unit-radius gradient, so one shader serves every photo size once the canvas is scaled to it. */
    private fun glowGradient(peak: Float): RadialGradient {
        val rgb = accent and 0x00FFFFFF
        val top = (accent ushr 24) / 255f * peak
        // Flat out to the falloff's start, then a raised cosine down to nothing.
        val edge = 1f / (1f + GLOW_REACH)
        val colors = IntArray(GLOW_STOPS + 2)
        val stops = FloatArray(GLOW_STOPS + 2)
        colors[0] = ((top * 255f).roundToInt().coerceIn(0, 255) shl 24) or rgb
        stops[0] = 0f
        for (k in 0..GLOW_STOPS) {
            val s = k / GLOW_STOPS.toFloat()
            val a = if (k == GLOW_STOPS) 0f else top * 0.5f * (1f + cos(PI.toFloat() * s))
            colors[k + 1] = ((a * 255f).roundToInt().coerceIn(0, 255) shl 24) or rgb
            stops[k + 1] = if (k == GLOW_STOPS) 1f else edge + (1f - edge) * s
        }
        return RadialGradient(0f, 0f, 1f, colors, stops, Shader.TileMode.CLAMP)
    }

    /** The bottom count, or the header's, which WhatsApp shows instead for a few chats. */
    private fun isCountBadge(id: Int): Boolean = id == ids.badge || (ids.headerBadge != 0 && id == ids.headerBadge)

    /** Only the chats page's badges change: search and Archived rows share the id and keep their count. */
    private fun inChatsList(v: View): Boolean {
        (v.getTag(scopeTag) as? Boolean)?.let { return it }
        if (v.parent == null) return false
        val ok = if (ScreenOpts.glass) chatsPageOf(v) != null else ScreensPlainChats.homePageOf(v) != null
        v.setTag(scopeTag, ok)
        return ok
    }

    private fun drawDot(v: View, canvas: Canvas) {
        val d = v.resources.displayMetrics.density
        val r = DOT_DP * d / 2f
        // End-aligned in the count's own box, which stays as WhatsApp sized it, so nothing in the row moves.
        val cx = if (v.layoutDirection == View.LAYOUT_DIRECTION_RTL) r else v.width - r
        val cy = v.height / 2f
        canvas.drawCircle(cx, cy, r, dotPaint)
        dotRimPaint.strokeWidth = DOT_RIM_DP * d
        canvas.drawCircle(cx, cy, r - dotRimPaint.strokeWidth / 2f, dotRimPaint)
    }

    /** Found once per row view and kept in its tag, so no pass walks a row's tree. */
    private fun refsOf(row: View): RowRefs? {
        (row.getTag(refsTag) as? RowRefs)?.let { return it }
        val photo = row.findViewById<View>(ids.photo) ?: return null
        val bottom = row.findViewById<ViewGroup>(ids.bottomRow) ?: return null
        val header = if (ids.header != 0) row.findViewById<ViewGroup>(ids.header) else null
        val refs = RowRefs(WeakReference(photo), WeakReference(bottom), header?.let { WeakReference(it) })
        row.setTag(refsTag, refs)
        return refs
    }

    /** Glow and bar mark an avatar, so a row whose photo is not shown keeps its count. */
    private fun markable(badge: View): Boolean {
        var p = badge.parent as? View
        var hops = 0
        while (p != null && hops < 6) {
            if (p.id == ids.row) return refsOf(p)?.photo?.get()?.visibility == View.VISIBLE
            p = p.parent as? View
            hops++
        }
        return false
    }

    /** Unread is a count badge that is shown: the bottom one, or the header's for the chats WhatsApp counts there. */
    private fun unreadShown(refs: RowRefs): Boolean {
        val bottom = refs.bottomBadge?.get()?.takeIf { it.parent != null }
            ?: badgeIn(refs.bottom.get(), ids.badge)?.also { refs.bottomBadge = WeakReference(it) }
        if (bottom != null && bottom.visibility == View.VISIBLE) return true
        if (ids.headerBadge == 0) return false
        val top = refs.headerBadge?.get()?.takeIf { it.parent != null }
            ?: badgeIn(refs.header?.get(), ids.headerBadge)?.also { refs.headerBadge = WeakReference(it) }
        return top != null && top.visibility == View.VISIBLE
    }

    /** The inflated count badge, a direct child of its row part; the stub carrying the same id is not it. */
    private fun badgeIn(group: ViewGroup?, id: Int): View? {
        if (group == null) return null
        for (i in 0 until group.childCount) {
            val c = group.getChildAt(i) ?: continue
            if (c.id == id && c !is ViewStub) return c
        }
        return null
    }

    /** What one row view keeps once found: its photo, its two badge holders and, after their first unread, the badges. */
    private class RowRefs(
        val photo: WeakReference<View>,
        val bottom: WeakReference<ViewGroup>,
        val header: WeakReference<ViewGroup>?,
    ) {
        var bottomBadge: WeakReference<View>? = null
        var headerBadge: WeakReference<View>? = null
    }

    /** Glows or bars for the unread rows of one list, read from the live rows and drawn in the list's own coordinates. */
    internal class Marks(private val list: View) {

        private val density = list.resources.displayMetrics.density

        private val glow = kind == GLOW

        private val pending = FloatArray(MAX_MARKS * 4)

        private val shown = FloatArray(MAX_MARKS * 4)

        private var pendingN = 0

        private var shownN = 0

        private val listAt = IntArray(2)

        private val photoAt = IntArray(2)

        private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        private var glowLevel = -1

        private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }

        private var loggedMark = false

        private var loggedThrow = false

        /** Reads the rows; true when the marks differ from what [draw] shows, so the list has to record again. */
        fun collect(): Boolean {
            val restyled = glow && refreshGlow()
            gather()
            var same = pendingN == shownN
            if (same) {
                for (i in 0 until pendingN * 4) {
                    if (pending[i] != shown[i]) {
                        same = false
                        break
                    }
                }
            }
            if (same) return restyled
            pending.copyInto(shown, 0, 0, pendingN * 4)
            shownN = pendingN
            if (shownN > 0 && !loggedMark) {
                loggedMark = true
                HookLog.hit("screens/chatsList/unread", if (glow) "first glow" else "first bar")
            }
            return true
        }

        /** The marks as the list drew them last; call from the list's background. */
        fun draw(canvas: Canvas) {
            try {
                // A circle with no shader would paint solid black.
                if (glow && glowPaint.shader == null) return
                val barRadius = BAR_WIDTH_DP * density / 2f
                for (i in 0 until shownN) {
                    val b = i * 4
                    if (glow) {
                        // A unit circle scaled to the glow's size: no shader per radius and nothing allocated per frame.
                        val saved = canvas.save()
                        canvas.translate(shown[b], shown[b + 1])
                        canvas.scale(shown[b + 2], shown[b + 2])
                        canvas.drawCircle(0f, 0f, 1f, glowPaint)
                        canvas.restoreToCount(saved)
                    } else {
                        canvas.drawRoundRect(shown[b], shown[b + 1], shown[b + 2], shown[b + 3], barRadius, barRadius, barPaint)
                    }
                }
            } catch (t: Throwable) {
                if (!loggedThrow) {
                    loggedThrow = true
                    HookLog.fail("screens/chatsList/unread", t)
                }
            }
        }

        /** Rebuilds the gradient when the surface's darkness changed; true when the glows on show need a new record. */
        private fun refreshGlow(): Boolean {
            val level = (surfaceDark(list) * GLOW_LEVELS).roundToInt()
            if (level == glowLevel) return false
            glowLevel = level
            try {
                glowPaint.shader = glowGradient(GLOW_PEAK_LIGHT + (GLOW_PEAK_DARK - GLOW_PEAK_LIGHT) * level / GLOW_LEVELS)
            } catch (t: Throwable) {
                // A glow without its gradient draws nothing, so the counts come back.
                HookLog.fail("screens/chatsList/unread", t)
                abandon("the glow's gradient could not be built")
            }
            return shownN > 0
        }

        /** One mark per visible chat row whose count badge is shown, in the list's own pixels. */
        private fun gather() {
            pendingN = 0
            val g = list as? ViewGroup ?: return
            if (!g.isAttachedToWindow || g.visibility != View.VISIBLE || g.width <= 0) return
            g.getLocationOnScreen(listAt)
            // A list more than a page beside its window has no row on screen to mark.
            if (ChatsListBehind.beside(g, listAt)) return
            val rtl = g.layoutDirection == View.LAYOUT_DIRECTION_RTL
            for (i in 0 until g.childCount) {
                if (pendingN >= MAX_MARKS) break
                val row = g.getChildAt(i) ?: continue
                if (row.id != ids.row || row.visibility != View.VISIBLE || row.height <= 0) continue
                val refs = refsOf(row) ?: continue
                if (!unreadShown(refs)) continue
                val photo = refs.photo.get() ?: continue
                // Only a shown photo has an avatar to mark.
                if (photo.visibility != View.VISIBLE || photo.width <= 0 || photo.height <= 0) continue
                photo.getLocationOnScreen(photoAt)
                val px = (photoAt[0] - listAt[0]).toFloat()
                val py = (photoAt[1] - listAt[1]).toFloat()
                val cx = px + photo.width / 2f
                val cy = py + photo.height / 2f
                val b = pendingN * 4
                if (glow) {
                    // The whole photo view, status ring band included, so a contact with a status gets the same glow.
                    val half = minOf(photo.width, photo.height) / 2f
                    pending[b] = cx
                    pending[b + 1] = cy
                    pending[b + 2] = half * GLOW_START * (1f + GLOW_REACH)
                    pending[b + 3] = 0f
                } else {
                    val w = BAR_WIDTH_DP * density
                    val gap = BAR_GAP_DP * density
                    val left = if (rtl) px + photo.width - photo.paddingRight + gap else px + photo.paddingLeft - gap - w
                    pending[b] = left
                    pending[b + 1] = cy - BAR_HEIGHT_DP * density / 2f
                    pending[b + 2] = left + w
                    pending[b + 3] = cy + BAR_HEIGHT_DP * density / 2f
                }
                pendingN++
            }
        }
    }

    private class MarksBackground(private val host: View, private val marks: Marks) : Drawable() {

        private var loggedThrow = false

        private val preDraw = ViewTreeObserver.OnPreDrawListener {
            try {
                // Whatever replaced the list's background took the marks with it.
                if (host.background !== this) host.background = this
                if (marks.collect()) invalidateSelf()
            } catch (t: Throwable) {
                if (!loggedThrow) {
                    loggedThrow = true
                    HookLog.fail("screens/chatsList/unread", t)
                }
            }
            true
        }

        private val attach = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                v.viewTreeObserver.addOnPreDrawListener(preDraw)
            }

            override fun onViewDetachedFromWindow(v: View) {
                runCatching { v.viewTreeObserver.removeOnPreDrawListener(preDraw) }
            }
        }

        fun install() {
            host.background = this
            host.addOnAttachStateChangeListener(attach)
            if (host.isAttachedToWindow) host.viewTreeObserver.addOnPreDrawListener(preDraw)
        }

        override fun draw(canvas: Canvas) = marks.draw(canvas)

        override fun setAlpha(alpha: Int) = Unit

        override fun setColorFilter(colorFilter: ColorFilter?) = Unit

        @Deprecated("Deprecated in Drawable", ReplaceWith("PixelFormat.TRANSLUCENT"))
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    /** The list's own fill with the marks over it: a tint, filter or alpha meant for the list reaches the fill and never the marks. */
    private class MarksOverFill(private val host: View, private val marks: Marks) : Drawable(), Drawable.Callback {

        private var fill: Drawable? = null

        private var loggedThrow = false

        private val preDraw = ViewTreeObserver.OnPreDrawListener {
            try {
                // Whatever replaced the list's background becomes the fill, and the marks go back over it.
                val now = host.background
                if (now !== this) adopt(now)
                if (marks.collect()) invalidateSelf()
            } catch (t: Throwable) {
                if (!loggedThrow) {
                    loggedThrow = true
                    HookLog.fail("screens/chatsList/unread", t)
                }
            }
            true
        }

        private val attach = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                v.viewTreeObserver.addOnPreDrawListener(preDraw)
            }

            override fun onViewDetachedFromWindow(v: View) {
                runCatching { v.viewTreeObserver.removeOnPreDrawListener(preDraw) }
            }
        }

        fun install() {
            adopt(host.background)
            host.addOnAttachStateChangeListener(attach)
            if (host.isAttachedToWindow) host.viewTreeObserver.addOnPreDrawListener(preDraw)
        }

        /** The fill is taken first, so the view's tint reaches it in the swap; the view then drops the fill's callback, and ours replaces it. */
        private fun adopt(d: Drawable?) {
            if (fill !== d) {
                fill?.callback = null
                fill = d
                // The wrapper's bounds change only when the list's size does, so a fill adopted later takes them here.
                d?.bounds = bounds
            }
            host.background = this
            d?.callback = this
        }

        override fun draw(canvas: Canvas) {
            fill?.draw(canvas)
            marks.draw(canvas)
        }

        override fun onBoundsChange(bounds: Rect) {
            fill?.bounds = bounds
        }

        override fun onStateChange(state: IntArray): Boolean = fill?.setState(state) == true

        override fun isStateful(): Boolean = fill?.isStateful == true

        override fun onLayoutDirectionChanged(layoutDirection: Int): Boolean = fill?.setLayoutDirection(layoutDirection) == true

        override fun setVisible(visible: Boolean, restart: Boolean): Boolean {
            fill?.setVisible(visible, restart)
            return super.setVisible(visible, restart)
        }

        override fun mutate(): Drawable {
            fill?.mutate()
            return this
        }

        override fun setTintList(tint: ColorStateList?) {
            fill?.setTintList(tint)
        }

        override fun setTintBlendMode(blendMode: BlendMode?) {
            fill?.setTintBlendMode(blendMode)
        }

        override fun setAlpha(alpha: Int) {
            fill?.alpha = alpha
        }

        override fun getAlpha(): Int = fill?.alpha ?: 255

        override fun setColorFilter(colorFilter: ColorFilter?) {
            fill?.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Drawable", ReplaceWith("PixelFormat.TRANSLUCENT"))
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

        override fun invalidateDrawable(who: Drawable) = invalidateSelf()

        override fun scheduleDrawable(who: Drawable, what: Runnable, `when`: Long) = scheduleSelf(what, `when`)

        override fun unscheduleDrawable(who: Drawable, what: Runnable) = unscheduleSelf(what)
    }
}
