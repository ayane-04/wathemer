// New chat's options with glass off: the picker window's own driver, and the capsule a section title wears.
package com.wathemer.app.hooks.screens

import android.app.Application
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.ListView
import android.widget.TextView
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.dispatch.ViewThemeDispatcher
import com.wathemer.app.hooks.glass.activityOf
import com.wathemer.app.hooks.glass.isNight
import com.wathemer.app.hooks.glass.logOnce
import com.wathemer.app.hooks.glass.tagKey
import com.wathemer.app.hooks.waId
import com.wathemer.app.util.PlainLook

internal object ScreensPlainNewChat {

    private const val NAME = "screens/newChat/plain"

    /** On the list: its per-frame listener is in place. */
    private val framesKey = tagKey("wathemer-plain-picker-frames")

    /** On a row: its capsule, or [NO_TITLE] once it is known to hold no section title. */
    private val rowKey = tagKey("wathemer-plain-picker-row")

    private val NO_TITLE = Any()

    private var listHostId = 0

    private var newerLogged = false

    private var fillLogged = false

    fun install(app: Application) {
        val res = app.resources
        val pkg = app.packageName
        val pickerId = res.waId("contact_picker_layout", pkg)
        listHostId = res.waId("contact_list", pkg)
        if (pickerId == 0 || listHostId == 0) {
            HookLog.skip(NAME, "the picker's ids did not resolve")
            return
        }
        // The id the glass picker arms on; without glass nothing else registers it.
        ViewThemeDispatcher.onId(pickerId) { v -> runCatching { arm(v as? ViewGroup ?: return@onId) }.onFailure { HookLog.fail(NAME, it) } }
        HookLog.arm(NAME)
    }

    private fun arm(root: ViewGroup) {
        val host = root.rootView?.findViewById<View>(android.R.id.content) as? FrameLayout ?: return
        val listHost = root.findViewById<View>(listHostId) as? ViewGroup ?: return
        var list: ListView? = null
        for (i in 0 until listHost.childCount) {
            val c = listHost.getChildAt(i)
            if (c is ListView) {
                list = c
                break
            }
        }
        if (list == null) {
            // WhatsApp's newer picker is a RecyclerView, with none of the rows these options are built on.
            val act = activityOf(root)
            if (!newerLogged && act != null && NewChatScreen.isNewChat(act)) {
                newerLogged = true
                HookLog.skip(NAME, "the new chat picker has no list view")
            }
            return
        }
        NewChatScreen.arm(root, host, list, listHost)
        val st = NewChatScreen.frame(list) ?: return
        if (!HookLog.isHit(NAME)) HookLog.hit(NAME, "sections=${st.sections} letters=${st.letters} rows=${st.rows}")
        if ((st.sections || st.letters) && list.getTag(framesKey) == null) follow(list)
    }

    /** Once per list: while it is attached, each frame the rail follows the first row and the section titles keep their capsules. */
    private fun follow(list: ListView) {
        list.setTag(framesKey, true)
        // Added and removed at the list's own attach and detach: read from the picker's attach, before the list's, its observer is a stand-in.
        val frames = object : ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
            var observing = false

            fun attach() {
                if (observing) return
                list.viewTreeObserver.addOnPreDrawListener(this)
                observing = true
            }

            override fun onViewAttachedToWindow(v: View) = attach()

            override fun onViewDetachedFromWindow(v: View) {
                if (!observing) return
                list.viewTreeObserver.removeOnPreDrawListener(this)
                observing = false
            }

            override fun onPreDraw(): Boolean {
                try {
                    frame(list)
                } catch (t: Throwable) {
                    logOnce("new chat options without glass threw on a frame: $t")
                }
                return true
            }
        }
        list.addOnAttachStateChangeListener(frames)
        if (list.isAttachedToWindow) frames.attach()
    }

    private fun frame(list: ListView) {
        // Clears the window's per-frame state and moves the rail's letter with the first row.
        val st = NewChatScreen.frame(list) ?: return
        if (!st.sections) return
        for (i in 0 until list.childCount) {
            val row = list.getChildAt(i) ?: continue
            val seen = row.getTag(rowKey)
            if (seen === NO_TITLE) continue
            val capsule = seen as? TitleCapsule ?: dress(row) ?: continue
            capsule.follow()
        }
    }

    /** A title row's capsule goes on the title's own parent, which has room round the words; any other row is marked and passed after. */
    private fun dress(row: View): TitleCapsule? {
        val words = NewChatScreen.titleWordsIn(row)
        val host = words?.parent as? View
        if (words == null || host == null) {
            row.setTag(rowKey, NO_TITLE)
            return null
        }
        if (host.background != null) {
            row.setTag(rowKey, NO_TITLE)
            if (!fillLogged) {
                fillLogged = true
                HookLog.skip("$NAME/sections", "a section title's parent paints a fill of its own")
            }
            return null
        }
        val capsule = TitleCapsule(words, host)
        host.background = capsule
        row.setTag(rowKey, capsule)
        HookLog.hit("$NAME/sections")
        return capsule
    }
}

/** A pill round a section title's words in the neutral lift, measured each frame and redrawn only when it moves. */
private class TitleCapsule(private val words: TextView, private val host: View) : Drawable() {

    private val dayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PlainLook.LIFT_DAY }

    private val nightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PlainLook.LIFT_NIGHT }

    private val padX = host.resources.displayMetrics.density * NewChatState.TITLE_PAD_X_DP

    private val padY = host.resources.displayMetrics.density * NewChatState.TITLE_PAD_Y_DP

    private val line = Rect()

    private val next = FloatArray(5)

    private val shown = FloatArray(5)

    private var has = false

    private var night = false

    fun follow() {
        val n = isNight(host)
        val ok = measure()
        var changed = n != night || ok != has
        if (ok && !changed) {
            for (i in 0 until 5) {
                if (next[i] != shown[i]) {
                    changed = true
                    break
                }
            }
        }
        if (!changed) return
        night = n
        has = ok
        if (ok) System.arraycopy(next, 0, shown, 0, 5)
        invalidateSelf()
    }

    /** The words' box in the parent's pixels, as the glass capsule takes it, grown into the pill; false while they show nothing. */
    private fun measure(): Boolean {
        val lay = words.layout ?: return false
        val lines = lay.lineCount
        if (lines == 0 || words.visibility != View.VISIBLE || words.text.isNullOrEmpty()) return false
        var left = lay.getLineLeft(0)
        var right = lay.getLineRight(0)
        for (i in 1 until lines) {
            left = minOf(left, lay.getLineLeft(i))
            right = maxOf(right, lay.getLineRight(i))
        }
        words.getLineBounds(0, line)
        val top = words.top + line.top
        words.getLineBounds(lines - 1, line)
        val bottom = words.top + line.bottom
        val x = words.left + words.compoundPaddingLeft
        return PlainLook.capsule(x + left, top.toFloat(), x + right, bottom.toFloat(), padX, padY, host.width.toFloat(), host.height.toFloat(), next)
    }

    override fun draw(canvas: Canvas) {
        if (!has) return
        val r = shown[4]
        canvas.drawRoundRect(shown[0], shown[1], shown[2], shown[3], r, r, if (night) nightPaint else dayPaint)
    }

    // Its own colours: a tint or filter on the parent must not recolour the pill.
    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Drawable", ReplaceWith("PixelFormat.TRANSLUCENT"))
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
