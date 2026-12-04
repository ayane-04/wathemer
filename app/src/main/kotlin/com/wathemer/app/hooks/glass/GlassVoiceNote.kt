// The voice note player on glass: thin waveform bars.
package com.wathemer.app.hooks.glass

import android.app.Application
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.WaIds
import com.wathemer.app.hooks.dispatch.ViewThemeDispatcher
import com.wathemer.app.hooks.waId
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge

internal object GlassVoiceNote {

    /** The waveform view; its package is not obfuscated and other screens reuse the class. */
    private const val WAVEFORM = "com.whatsapp.media.conversation.waveforms.VoiceVisualizer"

    private const val BARS = "glass/voiceNote/bars"

    /** A bar's thickness as a share of WhatsApp's; its height is kept. */
    private const val BAR_SHARE = 0.65f

    private val barsKey = tagKey("wathemer-voice-bars")

    private var playerId = 0
    private var barsLogged = false

    /** Thin bars on the chat rows' waveform; it stands down alone when an anchor is missing. */
    fun install(app: Application) {
        val res = app.resources
        val pkg = app.packageName
        playerId = res.waId("conversation_row_audio_player_view", pkg)
        val waveId = res.waId("audio_visualizer", pkg)
        if (playerId == 0) {
            HookLog.skip(BARS, "the player id is unresolved")
            return
        }
        when {
            waveId == 0 -> HookLog.skip(BARS, "the waveform id is unresolved")
            hookWaveform(app) -> ViewThemeDispatcher.onId(waveId) { v -> markWaveform(v) }
        }
    }

    private fun hookWaveform(app: Application): Boolean {
        val cls = WaIds.clazz(app.classLoader, WAVEFORM, "voice note bars")
        val draw = if (cls == null) null else runCatching { cls.getDeclaredMethod("onDraw", Canvas::class.java) }.getOrNull()
        if (cls == null || draw == null) {
            HookLog.skip(BARS, "the waveform's onDraw is unresolved")
            return false
        }
        return try {
            XposedBridge.hookMethod(draw, drawHook)
            HookLog.arm(BARS, "${cls.simpleName}#onDraw")
            true
        } catch (t: Throwable) {
            HookLog.fail(BARS, t)
            false
        }
    }

    /** The waveform paints through its tagged stand-in canvas, which lets go of the real one after the draw. */
    private val drawHook = object : XC_MethodHook() {
        override fun beforeHookedMethod(param: MethodHookParam) {
            val bars = (param.thisObject as? View)?.getTag(barsKey) as? BarsCanvas ?: return
            val real = param.args[0] as? Canvas ?: return
            bars.target = real
            param.args[0] = bars
        }

        override fun afterHookedMethod(param: MethodHookParam) {
            ((param.thisObject as? View)?.getTag(barsKey) as? BarsCanvas)?.target = null
        }
    }

    /** Only a chat row's waveform takes the thin bars; the composer, status and search waveforms keep WhatsApp's. */
    private fun markWaveform(v: View) {
        if (v.getTag(barsKey) != null) return
        val player = (v.parent as? View)?.parent as? View ?: return
        if (player.id != playerId) return
        v.setTag(barsKey, BarsCanvas())
    }

    private fun noteBars() {
        if (barsLogged) return
        barsLogged = true
        HookLog.hit(BARS, "thin bars")
    }

    /** Stands in for the canvas while the waveform paints: it calls only getWidth, getHeight, save, clipRect, restore, drawLine and drawCircle. */
    private class BarsCanvas : Canvas() {
        @JvmField var target: Canvas? = null

        override fun getWidth(): Int = target?.width ?: 0

        override fun getHeight(): Int = target?.height ?: 0

        override fun save(): Int = target?.save() ?: 0

        override fun restore() {
            target?.restore()
        }

        override fun clipRect(left: Float, top: Float, right: Float, bottom: Float): Boolean =
            target?.clipRect(left, top, right, bottom) ?: false

        override fun drawCircle(cx: Float, cy: Float, radius: Float, paint: Paint) {
            target?.drawCircle(cx, cy, radius, paint)
        }

        override fun drawLine(startX: Float, startY: Float, stopX: Float, stopY: Float, paint: Paint) {
            val out = target ?: return
            val was = paint.strokeWidth
            // A bar is a vertical line; anything else is not WhatsApp's waveform and draws as it came.
            if (startX != stopX || !(was > 0f)) {
                out.drawLine(startX, startY, stopX, stopY, paint)
                return
            }
            // The round caps shrink with the stroke, so the line grows by the difference to keep the bar's height.
            val grow = was * (1f - BAR_SHARE) / 2f
            val down = if (stopY >= startY) 1f else -1f
            paint.strokeWidth = was * BAR_SHARE
            try {
                out.drawLine(startX, startY - down * grow, stopX, stopY + down * grow, paint)
            } finally {
                paint.strokeWidth = was
            }
            noteBars()
        }
    }
}
