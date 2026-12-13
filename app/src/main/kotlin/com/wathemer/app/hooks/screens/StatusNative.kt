// WhatsApp's own Chats status strip: switched on by forcing its server gate, then, with glass, seated against our card.
package com.wathemer.app.hooks.screens

import android.app.Application
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import com.wathemer.app.glass.FrostDrawable
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.dexkit.Deobfuscator
import com.wathemer.app.hooks.dispatch.ViewThemeDispatcher
import com.wathemer.app.hooks.glass.CARD_INSET_DP
import com.wathemer.app.hooks.glass.CARD_RADIUS_DP
import com.wathemer.app.hooks.glass.CHIP_ALPHA
import com.wathemer.app.hooks.glass.CHIP_RIM_ALPHA
import com.wathemer.app.hooks.glass.ChatsPage
import com.wathemer.app.hooks.glass.SMALL_OPTICS
import com.wathemer.app.hooks.glass.chatsPageOf
import com.wathemer.app.hooks.glass.dp
import com.wathemer.app.hooks.glass.glassTint
import com.wathemer.app.hooks.glass.pillOptics
import com.wathemer.app.hooks.glass.tagKey
import com.wathemer.app.hooks.glass.wallpaperRecordOf
import com.wathemer.app.hooks.glass.watchFrostPosition
import com.wathemer.app.hooks.waId
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.matchers.MethodMatcher
import java.lang.reflect.Method

internal object StatusNative {

    /** WhatsApp's server setting for the Chats status strip. */
    private const val STRIP_SETTING = 25327

    private const val GATE_KEY = "screens_status_gate_v1"
    private const val ADS_KEY = "screens_status_ads_v1"

    /** WhatsApp's status-ads manager, which keeps its real name. */
    private const val ADS_CLASS = "com.whatsapp.wamo.core.WamoGatingManager"

    private val seatTag = tagKey("wathemer-status-native")

    private var forcedOnce = false
    private var undoneOnce = false
    private var failed = false

    /** What the gate answered before we touched it; null until it is first asked. */
    @Volatile private var realAnswer: Boolean? = null

    fun install(app: Application) {
        // The one boolean method that reads the setting; it also holds the device and age check, which a phone and an adult account pass.
        val gate = Deobfuscator.loadUniqueMethod(app, app.classLoader, GATE_KEY) { bridge ->
            bridge.findMethod(
                FindMethod.create().matcher(
                    MethodMatcher.create().addUsingNumber(STRIP_SETTING).returnType(Boolean::class.javaPrimitiveType!!),
                ),
            )
        }
        // Saved even on a miss, so an unresolved build does not search again on every start.
        Deobfuscator.saveCache()
        if (gate == null) {
            HookLog.skip("screens/statusNative", "the strip's gate is unresolved")
            return
        }
        XposedBridge.hookMethod(
            gate,
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val answer = param.result as? Boolean ?: return
                    realAnswer = answer
                    // WaEnhancer's strip holds the slot; the gate then answers as WhatsApp would.
                    if (answer || StatusOnChats.igStatusSeen) return
                    param.result = true
                    if (!forcedOnce) {
                        forcedOnce = true
                        HookLog.hit("screens/statusNative", "gate forced")
                    }
                }
            },
        )
        hookAds(app, gate)
        // Only glass seats the strip; its list's id is shared by the Updates tab's cards row, which has no chats page above it.
        val statusListId = if (ScreenOpts.glass) app.resources.waId("status_list", app.packageName) else 0
        if (statusListId != 0) {
            ViewThemeDispatcher.onId(statusListId) { v ->
                try {
                    onStatusList(v)
                } catch (t: Throwable) {
                    failOnce(t)
                }
            }
        }
        HookLog.arm("screens/statusNative", "${gate.declaringClass.name}#${gate.name}")
        if (ScreenOpts.glass) HookLog.arm("screens/statusNative/seat")
    }

    /** The ads gate has the strip's gate as one term, so where that was forced on, the ads gate is put back to false. */
    private fun hookAds(app: Application, gate: Method) {
        val ads = Deobfuscator.loadUniqueMethod(app, app.classLoader, ADS_KEY) { bridge ->
            bridge.findMethod(
                FindMethod.create().matcher(
                    MethodMatcher.create()
                        .declaredClass(ADS_CLASS)
                        .returnType(Boolean::class.javaPrimitiveType!!)
                        .paramCount(0)
                        .addInvoke(MethodMatcher.create().declaredClass(gate.declaringClass).name(gate.name).paramCount(0)),
                ),
            )
        }
        Deobfuscator.saveCache()
        if (ads == null) {
            HookLog.skip("screens/statusNative/ads", "the ads gate is unresolved")
            return
        }
        XposedBridge.hookMethod(
            ads,
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    if (realAnswer != false || param.result != true) return
                    param.result = false
                    if (!undoneOnce) {
                        undoneOnce = true
                        HookLog.hit("screens/statusNative/ads", "answered false as WhatsApp would")
                    }
                }
            },
        )
        HookLog.arm("screens/statusNative/ads", "${ads.declaringClass.name}#${ads.name}")
    }

    /** The strip's root is the status list's ancestor that WhatsApp added to the page's coordinator. */
    private fun onStatusList(list: View) {
        val page = chatsPageOf(list) ?: return
        val host = page.host.get() ?: return
        var root: View = list
        while (root.parent !== host) root = root.parent as? View ?: return
        if (root.getTag(seatTag) != null) return
        root.setTag(seatTag, true)
        Seat(page, host, root).arm()
    }

    /** True for a view inside WhatsApp's own strip on [host]'s page, whose pill carries its own copy of the wallpaper. */
    fun onOwnPill(v: View, host: View): Boolean {
        var p: View? = v
        while (p != null && p !== host) {
            if (p.getTag(seatTag) != null) return true
            p = p.parent as? View
        }
        return false
    }

    private fun failOnce(t: Throwable) {
        if (failed) return
        failed = true
        HookLog.fail("screens/statusNative", t)
    }

    /** WhatsApp slides the whole container down to reveal the strip; the card follows, and the revealed strip gets a glass pill. */
    private class Seat(
        private val page: ChatsPage,
        private val host: ViewGroup,
        private val root: View,
    ) : ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {

        private val d = root.resources.displayMetrics.density
        private val pill = FrostDrawable(
            root, { h -> wallpaperRecordOf(h) }, CARD_RADIUS_DP * d, glassTint(CHIP_ALPHA),
            strokeWidth = root.dp(1f), strokeColor = glassTint(CHIP_RIM_ALPHA), ignorePadding = true,
            optics = if (SMALL_OPTICS) pillOptics(root) else null,
        )
        private var observing = false
        private var slide = Float.NaN
        private var revealed = false

        fun arm() {
            val inset = (CARD_INSET_DP * d).toInt()
            val lp = root.layoutParams as? ViewGroup.MarginLayoutParams
            if (lp != null && (lp.leftMargin != inset || lp.rightMargin != inset)) {
                lp.leftMargin = inset
                lp.rightMargin = inset
                root.layoutParams = lp
            }
            watchFrostPosition(root)
            host.addOnAttachStateChangeListener(this)
            if (host.isAttachedToWindow) attach()
            HookLog.hit("screens/statusNative/seat", "strip seated")
        }

        private fun attach() {
            if (observing) return
            host.viewTreeObserver.addOnPreDrawListener(this)
            observing = true
        }

        override fun onViewAttachedToWindow(v: View) = attach()

        override fun onViewDetachedFromWindow(v: View) {
            if (!observing) return
            host.viewTreeObserver.removeOnPreDrawListener(this)
            observing = false
        }

        override fun onPreDraw(): Boolean {
            try {
                sync()
            } catch (t: Throwable) {
                failOnce(t)
            }
            return true
        }

        private fun sync() {
            val container = page.list?.get()?.parent as? View ?: return
            val slideNow = container.translationY
            if (slideNow == slide) return
            slide = slideNow
            val card = page.panel?.get()
            if (card != null && card.translationY != slideNow) card.translationY = slideNow
            // Two thresholds, so a slow drag near the edge does not flip the background back and forth.
            val now = if (revealed) slideNow > 0.1f else slideNow > 0.5f
            if (now == revealed) return
            revealed = now
            // Collapsed, WhatsApp shows its own mini stack of circles in the toolbar's band and the strip wears nothing.
            root.background = if (now) pill else null
            // Raised while revealed, as the search bar is: the container's extended list would take the lower half of its taps.
            root.translationZ = if (now) 2f * d else 0f
        }
    }
}
