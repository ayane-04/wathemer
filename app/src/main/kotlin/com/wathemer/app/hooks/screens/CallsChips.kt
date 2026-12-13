// The Calls tab's call buttons in small glass circles: the call log's voice or video button and the contact rows' pair.
package com.wathemer.app.hooks.screens

import android.graphics.drawable.Drawable
import android.view.View
import com.wathemer.app.glass.FrostDrawable
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.dispatch.ViewThemeDispatcher
import com.wathemer.app.hooks.glass.IOS_BUTTON_DP
import com.wathemer.app.hooks.glass.IOS_STYLE
import com.wathemer.app.hooks.glass.chipRim
import com.wathemer.app.hooks.glass.chipRimWidth
import com.wathemer.app.hooks.glass.chipTint
import com.wathemer.app.hooks.glass.dp
import com.wathemer.app.hooks.glass.forceBg
import com.wathemer.app.hooks.glass.glyphDisc
import com.wathemer.app.hooks.glass.insideId
import com.wathemer.app.hooks.glass.onBareTab
import com.wathemer.app.hooks.glass.tagKey
import com.wathemer.app.hooks.glass.wallpaperRecordOf
import com.wathemer.app.hooks.glass.watchFrostPosition
import kotlin.math.roundToInt

internal object CallsChips {

    private val listenerTag = tagKey("wathemer-chip-listener")

    private val chipTag = tagKey("wathemer-chip-bg")

    private var hit = false

    private var failed = false

    fun install() {
        if (CallsIds.callsList == 0 || (CallsIds.voiceCall == 0 && CallsIds.videoCall == 0)) {
            HookLog.skip("screens/calls/chips", "the Calls list or button ids are unresolved")
            return
        }
        ViewThemeDispatcher.onId(CallsIds.voiceCall) { v -> arm(v) }
        ViewThemeDispatcher.onId(CallsIds.videoCall) { v -> arm(v) }
        HookLog.arm("screens/calls/chips")
    }

    /** Only a button inside the Calls list: the same ids are the call info page's and the group's own buttons. */
    private fun arm(v: View) {
        if (!insideId(v, CallsIds.callsList, 8)) return
        if (v.getTag(listenerTag) == null) {
            v.setTag(listenerTag, true)
            v.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ -> apply(view) }
        }
        apply(v)
    }

    /** The circle takes its place from the glyph and brings its own press ripple; rebuilt only when the button's size or background changes. */
    private fun apply(v: View) {
        try {
            val size = v.dp(if (IOS_STYLE) IOS_BUTTON_DP else CHIP_DP).roundToInt()
            if (v.width < size || v.height < size) return
            val held = v.getTag(chipTag) as? ChipState
            if (held != null && v.background === held.drawable && held.width == v.width && held.height == v.height) {
                // The tint channel is picked from the wallpaper after the first views exist, so it is read again.
                held.frost.setTintColor(chipTint(v))
                return
            }
            // With no card under the row the circle carries its own blurred copy of the wallpaper.
            val bare = onBareTab(v)
            val frost = FrostDrawable(
                v, if (bare) { h -> wallpaperRecordOf(h) } else null, size / 2f, chipTint(v),
                strokeWidth = chipRimWidth(v), strokeColor = chipRim(v),
                ignorePadding = true,
            )
            val bg = glyphDisc(v, size, frost) ?: return
            if (bare) watchFrostPosition(v)
            v.setTag(chipTag, ChipState(bg, frost, v.width, v.height))
            forceBg(v, bg, "call chip")
            if (!hit) {
                hit = true
                HookLog.hit("screens/calls/chips", "${size}px circle")
            }
        } catch (t: Throwable) {
            if (!failed) {
                failed = true
                HookLog.fail("screens/calls/chips", t)
            }
        }
    }

    private const val CHIP_DP = 40f

    /** The circle a button wears and the box it was built for, so an unchanged button costs no allocation. */
    private class ChipState(val drawable: Drawable, val frost: FrostDrawable, val width: Int, val height: Int)
}
