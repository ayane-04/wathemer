// The chat screen's options with glass off, on WhatsApp's own views: the centred name, roomy spacing, plain dates and the rounded send button.
package com.wathemer.app.hooks.screens

import android.app.Application
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.View
import android.view.ViewGroup
import android.view.ViewStub
import android.view.ViewTreeObserver
import android.widget.LinearLayout
import android.widget.ListView
import com.wathemer.app.hooks.GradientFill
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.dispatch.ViewThemeDispatcher
import com.wathemer.app.hooks.effects.ChatArrivals
import com.wathemer.app.hooks.glass.inEditMessage
import com.wathemer.app.hooks.glass.inVideoNote
import com.wathemer.app.hooks.glass.tagKey
import com.wathemer.app.hooks.waId
import com.wathemer.app.util.ScreenOptions

internal object ScreensPlainChat {

    private val nameTag = tagKey("wathemer-plain-chat-name")

    private val spaceTag = tagKey("wathemer-plain-chat-space")

    private val sendTag = tagKey("wathemer-plain-chat-send")

    private var contactId = 0

    @Volatile private var sendFailed = false

    fun install(app: Application) {
        val res = app.resources
        val pkg = app.packageName
        if (ScreenOpts.on(ScreenOptions.CHAT_NAME)) {
            contactId = res.waId("conversation_contact", pkg)
            val holderId = res.waId("search_fragment_and_toolbar_holder", pkg)
            if (holderId != 0) ViewThemeDispatcher.onId(holderId) { v -> (v as? ViewGroup)?.let { watchName(it) } }
            else HookLog.skip("screens/chat/name", "the toolbar's holder did not resolve")
        }
        if (ScreenOpts.on(ScreenOptions.CHAT_SPACING)) {
            ViewThemeDispatcher.onId(android.R.id.list) { v -> if (ChatArrivals.isChatList(v)) (v as? ListView)?.let { watchSpacing(it) } }
        }
        if (ScreenOpts.on(ScreenOptions.CHAT_DATE)) {
            for (n in listOf("conversation_row_date_divider", "date_divider_header")) {
                val id = res.waId(n, pkg)
                if (id != 0) ViewThemeDispatcher.onId(id) { v -> if (v !is ViewStub) ChatScreen.plainDate(v) }
            }
        }
        if (ScreenOpts.on(ScreenOptions.CHAT_SEND)) {
            val sendId = res.waId("send_container", pkg)
            if (sendId != 0) ViewThemeDispatcher.onId(sendId) { v -> holdSend(v) }
            else HookLog.skip("screens/chat/send", "send_container did not resolve")
        }
    }

    // ── Name ──

    /** The holder lays out again whenever the name or the status line changes, so that is when the line is centred again. */
    private fun watchName(holder: ViewGroup) {
        centre(holder)
        if (holder.getTag(nameTag) != null) return
        holder.setTag(nameTag, true)
        holder.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ -> (view as? ViewGroup)?.let { centre(it) } }
    }

    private fun centre(holder: ViewGroup) {
        for (i in 0 until holder.childCount) {
            val c = holder.getChildAt(i) as? ViewGroup ?: continue
            if (!c.javaClass.name.contains("Toolbar")) continue
            // Meta AI's headers put Back, the photo and a menu in this block too, so only the classic column of name and status is centred.
            val block = if (contactId != 0) c.findViewById<View>(contactId) as? LinearLayout else null
            if (block?.orientation != LinearLayout.VERTICAL) return
            ChatScreenHeader.centreName(holder, c)
            return
        }
    }

    // ── Spacing ──

    /** WhatsApp sets the divider as the chat is made, before the list attaches; a later change is put right after the layout that shows it. */
    private fun watchSpacing(list: ListView) {
        ChatScreen.spaceList(list)
        if (list.getTag(spaceTag) != null) return
        list.setTag(spaceTag, true)
        // Posted: a write from the list's own layout is dropped.
        list.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
            val lv = view as? ListView ?: return@addOnLayoutChangeListener
            if (!ChatScreen.spaced(lv)) lv.post { ChatScreen.spaceList(lv) }
        }
    }

    // ── Send ──

    /** The chat's and its edit screen's send disc; the video message recorder's keeps WhatsApp's circle, as it does under glass. */
    private fun holdSend(v: View) {
        if (!(ChatScreen.inChat(v) || inEditMessage(v)) || inVideoNote(v)) return
        val shape = v.getTag(sendTag) as? SendShape ?: SendShape(v).also {
            v.setTag(sendTag, it)
            v.addOnAttachStateChangeListener(it)
            if (v.isAttachedToWindow) it.onViewAttachedToWindow(v)
        }
        shape.apply()
    }

    /** Keeps the disc a rounded square by reshaping its fill in place, WhatsApp's oval or a gradient set there, so the ripple and any colour stay. */
    private class SendShape(private val v: View) : ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {

        private var vto: ViewTreeObserver? = null

        /** The background last reshaped, and the height it was reshaped for. */
        private var shaped: Drawable? = null

        private var side = 0

        /** The gradient this put in a fill's place, so it is not built again for the same disc. */
        private var ours: GradientFill? = null

        /** Two compares a frame; a background set again or a new height reshapes. */
        override fun onPreDraw(): Boolean {
            try {
                apply()
            } catch (t: Throwable) {
                if (!sendFailed) {
                    sendFailed = true
                    HookLog.fail("screens/chat/send", t)
                }
            }
            return true
        }

        fun apply() {
            val bg = v.background
            val h = v.height
            if (bg === shaped && h == side) return
            val ripple = bg as? RippleDrawable ?: return
            if (h <= 0) return
            val r = ChatScreen.sendCornerPx(h)
            // The disc shares its state with every other send button, so it is made its own before it is reshaped.
            ripple.mutate()
            var reshaped = false
            for (i in 0 until ripple.numberOfLayers) {
                if (ripple.getId(i) == android.R.id.mask) continue
                when (val fill = ripple.getDrawable(i)) {
                    is GradientFill -> if (fill !== ours || h != side) ours = GradientFill.round(fill.gradient, r).also { ripple.setDrawable(i, it) }
                    is GradientDrawable -> {
                        fill.shape = GradientDrawable.RECTANGLE
                        fill.cornerRadius = r
                    }
                    else -> continue
                }
                reshaped = true
                break
            }
            // Kept even when no layer could be rounded, so such a disc is not looked at again until its background or height changes.
            shaped = bg
            side = h
            if (!reshaped) return
            // The disc casts its shadow from this outline.
            v.invalidateOutline()
            ChatScreen.noteSend()
        }

        override fun onViewAttachedToWindow(view: View) {
            if (vto != null) return
            vto = view.viewTreeObserver.also { it.addOnPreDrawListener(this) }
        }

        override fun onViewDetachedFromWindow(view: View) {
            val o = vto ?: return
            vto = null
            // The observer taken at attach: a detached view hands back a different one.
            if (o.isAlive) o.removeOnPreDrawListener(this)
        }
    }
}
