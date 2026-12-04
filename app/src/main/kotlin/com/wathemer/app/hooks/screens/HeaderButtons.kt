// The home toolbar's buttons as one pill or a pill each, in either glass style; GlassToolbars asks and this answers.
package com.wathemer.app.hooks.screens

import android.graphics.Rect
import android.graphics.RectF
import android.view.View
import android.view.ViewGroup
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.glass.IOS_BUTTON_DP
import com.wathemer.app.hooks.glass.IOS_GLYPH_DP
import com.wathemer.app.hooks.glass.IOS_STYLE
import com.wathemer.app.hooks.glass.evenIconCells
import com.wathemer.app.hooks.glass.glyphBox
import com.wathemer.app.util.ScreenOptions
import kotlin.math.roundToInt

internal object HeaderButtons {

    private const val ARM = "screens/headerButtons"

    private const val OFF = 0
    private const val SINGLE = 1
    private const val SEPARATE = 2

    private var mode = OFF
    private var noted = false
    private var failed = false

    private val box = RectF()
    private val out = Rect()
    private val singles = ArrayList<View>(6)

    fun install() {
        mode = when (ScreenOpts.of(ScreenOptions.HEADER_BUTTONS)) {
            "single" -> SINGLE
            "separate" -> SEPARATE
            else -> OFF
        }
        if (mode == OFF) return
        // Each style already draws one of the two, so choosing that one asks for nothing.
        val already = if (IOS_STYLE) mode == SEPARATE else mode == SINGLE
        if (already) {
            HookLog.skip(ARM, "the glass style already draws it")
            return
        }
        HookLog.arm(ARM, if (mode == SEPARATE) "separate pills" else "single pill")
    }

    /** Whether the toolbar's buttons are placed one by one: New Glass Style always, WaThemer's own glass for separate pills. */
    fun perButton(): Boolean = IOS_STYLE || mode == SEPARATE

    /** Outside selection mode, a circle per button; false puts every button on one capsule. */
    fun circles(): Boolean {
        if (mode == SEPARATE && !IOS_STYLE) note("circles")
        return mode != SINGLE
    }

    /** One capsule glyph to glyph for single pill in New Glass Style; null leaves the caller's own box, which selection mode keeps. */
    fun capsuleBox(content: ViewGroup, buttons: List<View>, photo: View?, selection: Boolean): Rect? {
        if (mode != SINGLE || selection || failed) return null
        return try {
            capsule(content, buttons, photo)?.also { note("capsule") }
        } catch (t: Throwable) {
            // The caller's own capsule is still one pill, so a throw costs the even spacing and nothing else.
            failed = true
            HookLog.fail(ARM, t)
            null
        }
    }

    private fun capsule(content: ViewGroup, buttons: List<View>, photo: View?): Rect? {
        val d = content.resources.displayMetrics.density
        val size = (IOS_BUTTON_DP * d).roundToInt()
        val half = size / 2f
        // Each end reaches as far past its glyph as a lone glyph's circle does.
        val pad = half - IOS_GLYPH_DP * d / 2f
        val glyphMax = (IOS_GLYPH_DP + 2f) * d
        // Single glyphs share one cell width, or the narrower overflow cell throws their spacing off; a wider control keeps its own.
        try {
            var cell = 0
            for (i in buttons.indices) {
                val v = buttons[i]
                if (v === photo || !glyphBox(content, v, box) || box.width() > glyphMax) continue
                singles.add(v)
                if (v.width > cell) cell = v.width
            }
            if (cell > 0) evenIconCells(singles, cell)
        } finally {
            singles.clear()
        }
        var minX = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var sumY = 0f
        var n = 0
        for (i in buttons.indices) {
            if (!glyphBox(content, buttons[i], box)) continue
            // A control wider than a glyph gets the same room past its ends as a glyph gets past its own.
            minX = minOf(minX, box.centerX() - half, box.left - pad)
            maxX = maxOf(maxX, box.centerX() + half, box.right + pad)
            sumY += box.centerY()
            n++
        }
        if (n == 0) return null
        val top = (sumY / n - half).roundToInt()
        out.set(minX.roundToInt(), top, maxX.roundToInt(), top + size)
        return out
    }

    private fun note(what: String) {
        if (noted) return
        noted = true
        HookLog.hit(ARM, what)
    }
}
