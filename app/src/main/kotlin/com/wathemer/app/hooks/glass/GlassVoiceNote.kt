// The voice note player on glass: thin waveform bars.
package com.wathemer.app.hooks.glass

import android.app.Application
import android.graphics.Canvas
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
            val bars = (param.thisObject as? View)?.getTag(barsKey) as? VoiceBarsCanvas ?: return
            val real = param.args[0] as? Canvas ?: return
            bars.target = real
            param.args[0] = bars
        }

        override fun afterHookedMethod(param: MethodHookParam) {
            ((param.thisObject as? View)?.getTag(barsKey) as? VoiceBarsCanvas)?.target = null
        }
    }

    /** Only a chat row's waveform takes the thin bars; the composer, status and search waveforms keep WhatsApp's. */
    private fun markWaveform(v: View) {
        if (v.getTag(barsKey) != null) return
        val player = (v.parent as? View)?.parent as? View ?: return
        if (player.id != playerId) return
        v.setTag(barsKey, VoiceBarsCanvas(::noteBars))
    }

    private fun noteBars() {
        if (barsLogged) return
        barsLogged = true
        HookLog.hit(BARS, "thin bars")
    }
}
