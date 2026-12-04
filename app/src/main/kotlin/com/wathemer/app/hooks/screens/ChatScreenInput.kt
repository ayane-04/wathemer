// The input bar's round buttons: attach, payment and camera each in a glass circle beside a slimmer message pill.
package com.wathemer.app.hooks.screens

import android.app.Application
import android.graphics.PointF
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.glass.IOS_BUTTON_DP
import com.wathemer.app.hooks.glass.composePane
import com.wathemer.app.hooks.glass.dp
import com.wathemer.app.hooks.glass.glyphCentre
import com.wathemer.app.hooks.glass.goneAbove
import com.wathemer.app.hooks.glass.logOnce
import com.wathemer.app.hooks.glass.offsetDescendantRect
import com.wathemer.app.hooks.waId
import com.wathemer.app.util.ScreenOptions
import kotlin.math.roundToInt

internal object ChatScreenInput {

    /** Air between the message pill and the first circle. */
    private const val GAP_DP = 5f

    /** The pill takes the circles' height: the input box less this at the top and the bottom. */
    private const val TRIM_DP = 2f

    /** Taller than the text row by more than this means something is stacked above it inside the pill. */
    private const val STACK_TOL_DP = 2f

    /** A circle this far into the text field's own span is a row of buttons under it, not beside it. */
    private const val UNDER_TOL_DP = 4f

    /** Attach, payment and camera, by the ids the stock row inflates them under; 0 where a build has none. */
    private val ids = IntArray(3)

    private var voiceId = 0
    private var contentId = 0
    private var entryId = 0
    private var on = false
    private var active = false

    /** Bit i set: the button at ids[i] has its circle in [circles] this pass. */
    private var mask = 0

    /** Bit i set: [circles] holds a rect for ids[i] from a pass that measured it, kept while the button reads zero size. */
    private var known = 0

    /** Left, top, right and bottom per button, in footer pixels. */
    private val circles = IntArray(12)

    private val at = PointF()
    private val entryBox = Rect()

    fun resolve(app: Application) {
        on = ScreenOpts.on(ScreenOptions.CHAT_INPUT)
        if (!on) return
        val res = app.resources
        val pkg = app.packageName
        ids[0] = res.waId("input_attach_button", pkg)
        ids[1] = res.waId("payment_button_holder", pkg)
        ids[2] = res.waId("camera_btn", pkg)
        voiceId = res.waId("voice_note_layout", pkg)
        contentId = res.waId("input_layout_content", pkg)
        entryId = res.waId("entry", pkg)
        if (ids.all { it == 0 }) {
            on = false
            HookLog.skip("screens/chat/input", "none of the row's buttons resolved")
        }
    }

    /** Once per footer pass, before any pane is sized: which circles this row wants; [input] is the pill's own box. */
    fun begin(footer: ViewGroup, input: View?) {
        active = false
        mask = 0
        if (!on) return
        if (input == null) {
            known = 0
            return
        }
        runCatching { measure(footer, input) }.onFailure {
            active = false
            mask = 0
            known = 0
            logOnce("chat round buttons threw: $it")
        }
    }

    private fun measure(footer: ViewGroup, input: View) {
        if (!ChatScreen.inChat(footer) || recording(footer) || stacked(footer, input)) {
            known = 0
            return
        }
        val size = footer.dp(IOS_BUTTON_DP).roundToInt()
        val half = size / 2f
        for (i in 0 until 3) {
            val bit = 1 shl i
            val v = if (ids[i] == 0) null else footer.findViewById<View>(ids[i])
            // A hidden button loses its circle by its own visibility; an invisible parent is only the open animation and no layout follows it.
            if (v == null || v.visibility != View.VISIBLE || goneAbove(v, footer)) {
                known = known and bit.inv()
                continue
            }
            // Zero size for one pass keeps the last circle: collapsing it and sizing it again would cost two layout requests.
            if (v.width > 0 && v.height > 0 && glyphCentre(footer, v, at)) {
                val l = (at.x - half).roundToInt()
                var t = (at.y - half).roundToInt()
                // Moved, never squeezed: a clamped circle would stop being round.
                if (t + size > footer.height) t = footer.height - size
                if (t < 0) t = 0
                circles[i * 4] = l
                circles[i * 4 + 1] = t
                circles[i * 4 + 2] = l + size
                circles[i * 4 + 3] = t + size
                known = known or bit
            }
            if ((known and bit) != 0) mask = mask or bit
        }
        if (mask != 0 && underEntry(footer)) {
            mask = 0
            known = 0
            return
        }
        active = mask != 0
    }

    /** True for a circle's owner this pass sizes again, so the sweep leaves its pane alone. */
    fun keepsPane(owner: View): Boolean {
        if (!active) return false
        for (i in 0 until 3) if (owner.id == ids[i] && ids[i] != 0 && (mask and (1 shl i)) != 0) return true
        return false
    }

    /** Cuts the stock pill [pill] down to the text field: circle height, ending a gap before the first circle. [box] is the input row's own box. */
    fun narrow(footer: ViewGroup, box: Rect, pill: Rect) {
        if (!active) return
        runCatching {
            val gap = footer.dp(GAP_DP).roundToInt()
            val trim = footer.dp(TRIM_DP).roundToInt()
            var top = pill.top
            var bottom = pill.bottom
            var left = pill.left
            var right = pill.right
            if (box.height() > 2 * trim + footer.dp(IOS_BUTTON_DP / 2f)) {
                top = box.top + trim
                bottom = box.bottom - trim
            }
            if (footer.layoutDirection == View.LAYOUT_DIRECTION_RTL) {
                var edge = Int.MIN_VALUE
                for (i in 0 until 3) if ((mask and (1 shl i)) != 0) edge = maxOf(edge, circles[i * 4 + 2])
                left = maxOf(left, edge + gap)
            } else {
                var edge = Int.MAX_VALUE
                for (i in 0 until 3) if ((mask and (1 shl i)) != 0) edge = minOf(edge, circles[i * 4])
                right = minOf(right, edge - gap)
            }
            // Written whole at the end, so a throw above leaves the stock rect.
            pill.set(left, top, right, bottom)
        }.onFailure {
            active = false
            logOnce("chat round pill threw: $it")
        }
    }

    /** Sizes one pane per shown button; the same live glass the pill and the send disc wear. */
    fun sizePanes(footer: ViewGroup, listHost: ViewGroup?) {
        if (!active) return
        for (i in 0 until 3) {
            if ((mask and (1 shl i)) == 0) continue
            runCatching {
                val v = footer.findViewById<View>(ids[i]) ?: return@runCatching
                composePane(footer, v, circles[i * 4], circles[i * 4 + 1], circles[i * 4 + 2], circles[i * 4 + 3], listHost)
                ChatScreen.noteInput()
            }.onFailure { logOnce("chat round button pane threw: $it") }
        }
    }

    /** A quote, preview or prompt stacked above the text row spans the whole pill, so a cut pill would leave it hanging; the row keeps one pill. */
    private fun stacked(footer: ViewGroup, input: View): Boolean {
        if (contentId == 0) return true
        val row = footer.findViewById<View>(contentId) ?: return true
        return input.height - input.paddingTop - input.paddingBottom - row.height > footer.dp(STACK_TOL_DP)
    }

    /** WhatsApp's two-row composer puts these buttons under the text field, where the pill cannot be cut, so that layout keeps the one pill. */
    private fun underEntry(footer: ViewGroup): Boolean {
        if (entryId == 0) return true
        val entry = footer.findViewById<View>(entryId) ?: return true
        if (entry.width <= 0) return false
        entryBox.set(0, 0, entry.width, entry.height)
        if (!footer.offsetDescendantRect(entry, entryBox)) return true
        val tol = footer.dp(UNDER_TOL_DP).roundToInt()
        val rtl = footer.layoutDirection == View.LAYOUT_DIRECTION_RTL
        for (i in 0 until 3) {
            if ((mask and (1 shl i)) == 0) continue
            if (if (rtl) circles[i * 4 + 2] > entryBox.left + tol else circles[i * 4] < entryBox.right - tol) return true
        }
        return false
    }

    /** The mic-hold recording row covers the whole input row, so the stock pill stands behind it and the circles step aside. */
    private fun recording(footer: ViewGroup): Boolean = voiceId != 0 && footer.findViewById<View>(voiceId)?.isShown == true
}
