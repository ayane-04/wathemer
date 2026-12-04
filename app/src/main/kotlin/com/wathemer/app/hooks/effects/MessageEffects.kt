// Message effects: an effect plays behind the open chat's messages when one that earns it is added, or when its emoji is tapped.
package com.wathemer.app.hooks.effects

import android.animation.ValueAnimator
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.res.Resources
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.AbsListView
import android.widget.ListView
import android.widget.TextView
import com.wathemer.app.BuildConfig
import com.wathemer.app.glass.EffectBackdrop
import com.wathemer.app.hooks.ActivityLifecycle
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.ModulePrefs
import com.wathemer.app.hooks.dexkit.Deobfuscator
import com.wathemer.app.hooks.glass.convBubbleBgRef
import com.wathemer.app.hooks.glass.tagKey
import com.wathemer.app.hooks.waId
import com.wathemer.app.hooks.wallpaper.ChatWallpapers
import com.wathemer.app.settings.prefs.Prefs
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.enums.StringMatchType
import org.luckypray.dexkit.query.matchers.MethodMatcher
import org.luckypray.dexkit.result.MethodData

object MessageEffects {

    private const val TEXT_KEY = "messagefx_text_v1"
    private const val FMESSAGE_ANCHOR = "FMessage/getSenderUserJid/key.id"

    /** What a plain text message's own toString ends with; only these are read for words. */
    private const val TEXT_TYPE = " media_wa_type=0"

    /** What stands before the type number at the end of a message's toString. */
    private const val TYPE_KEY = " media_wa_type="

    /** What the Key in a message's toString says of a message the user sent. */
    private const val FROM_ME = "isFromMe=true"

    /** Added to four times an effect's length before a play that never reported back is forgotten. */
    private const val STUCK_MS = 6_000L

    /** The longest message the user sent, in chars, and the most different ones, whose code points the ledger names when no effect fits them. */
    private const val SHAPE_CHARS = 12
    private const val SHAPES_LOGGED = 40

    /** The most message types the ledger names. */
    private const val TYPES_LOGGED = 64

    /** Warm-up timing after a chat resumes: the first try, the gap between tries, and how many. */
    private const val WARM_SETTLE_MS = 800L
    private const val WARM_RETRY_MS = 700L
    private const val WARM_TRIES = 8

    private val warmTag = tagKey("wathemer-messagefx-warm")

    private val shapes = HashSet<String>()
    private val types = HashSet<Int>()
    private var animationsLogged = false

    /** The effect and kind of reason of the last held-back line written, so a run of the same writes one line. */
    private var lastHeld = ""

    private var app: Application? = null
    private var moduleRes: Resources? = null
    private var textGetter: Method? = null
    private var everyTime = false
    private var playingUntil = 0L
    private var tapsBroken = false

    fun install(application: Application, classLoader: ClassLoader) {
        val prefs = ModulePrefs.open()
        prefs.reload()
        if (!prefs.getBoolean(Prefs.KEY_MESSAGE_EFFECTS, false)) {
            HookLog.skip("messagefx", "switch off")
            return
        }
        everyTime = prefs.getBoolean(Prefs.KEY_MESSAGE_EFFECTS_EVERY_TIME, false)
        val getter = Deobfuscator.loadUniqueMethod(application, classLoader, TEXT_KEY, ::findTextGetter)
        Deobfuscator.saveCache()
        if (getter == null) {
            HookLog.skip("messagefx/text", "the message text getter did not resolve")
            return
        }
        textGetter = getter
        app = application
        moduleRes = runCatching { application.createPackageContext(BuildConfig.APPLICATION_ID, Context.CONTEXT_IGNORE_SECURITY).resources }.getOrNull()
        ChatArrivals.listen("messagefx", ::onMessage, first = true)
        hookTaps()
        EffectBackdrop.ledger = { kind, name, detail, t ->
            when (kind) {
                EffectBackdrop.HIT -> HookLog.hit(name, detail)
                EffectBackdrop.SKIP -> HookLog.skip(name, detail)
                else -> HookLog.fail(name, RuntimeException(if (t == null) detail else "$detail: $t"))
            }
        }
        HookLog.arm("messagefx", "text getter ${getter.declaringClass.name}#${getter.name}, every time=$everyTime")
        HookLog.arm("messagefx/keyboard", "the stage ends where the keyboard begins")
        HookLog.arm("messagefx/tray", "the stage ends where WhatsApp's emoji panel begins")
        HookLog.arm("messagefx/tray/found", "WhatsApp's emoji panel was seen in the chat's coordinator")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ActivityLifecycle.onResumed("messagefxWarm") { a ->
                if (a.javaClass.name == ChatWallpapers.CONVERSATION) warmGlass(a)
            }
            HookLog.arm("messagefx/glass", "glass over the chat shows an effect through itself while it plays")
            HookLog.arm("messagefx/glass/canary", "the effect programs are tested on a small surface before a chat draws them")
            HookLog.arm("messagefx/glass/warm", "the effect programs draw once with nothing in them, so the first effect does not compile them")
        }
    }

    /** Once per chat after a resume: tests and warms the glass programs, retrying until the chat is ready. */
    private fun warmGlass(a: Activity) {
        val decor = a.window?.decorView ?: return
        if (decor.getTag(warmTag) != null) return
        decor.setTag(warmTag, true)
        warmLater(WeakReference(a), WARM_TRIES, WARM_SETTLE_MS)
    }

    /** Runs a warm step after [delay] ms, once the main thread is idle, clear of the opening transition. */
    private fun warmLater(ref: WeakReference<Activity>, left: Int, delay: Long) {
        val decor = ref.get()?.window?.decorView ?: return
        decor.postDelayed({
            Looper.myQueue().addIdleHandler {
                runCatching { warmStep(ref, left) }.onFailure { failOnce("messagefx/warm", it) }
                false
            }
        }, delay)
    }

    private fun warmStep(ref: WeakReference<Activity>, left: Int) {
        val a = ref.get() ?: return
        if (warmNow(a)) return
        // Out of tries: the next resume of this chat starts over.
        if (left > 1) warmLater(ref, left - 1, WARM_RETRY_MS) else a.window?.decorView?.setTag(warmTag, null)
    }

    /** True when there is nothing more to do for this chat; false to try again. */
    private fun warmNow(a: Activity): Boolean {
        if (a.isFinishing || a.isDestroyed) return true
        if (!a.hasWindowFocus() || busy() || !playable()) return false
        val bg = convBubbleBgRef?.get()
        if (bg == null || !bg.active) return false
        return EffectBackdrop.warm(a.window.decorView, bg.params.ios)
    }

    /** The one method of the message class that returns its text: no arguments, a String, and it reads the message's own fields. */
    private fun findTextGetter(bridge: DexKitBridge): List<MethodData> {
        val owner = bridge.findMethod(
            FindMethod.create().matcher(MethodMatcher.create().addUsingString(FMESSAGE_ANCHOR, StringMatchType.Contains)),
        ).map { it.declaredClassName }.distinct().singleOrNull() ?: return emptyList()
        return bridge.findMethod(
            FindMethod.create().matcher(MethodMatcher.create().declaredClass(owner).returnType(String::class.java).paramCount(0)),
        ).filter { it.name != "toString" && !Modifier.isStatic(it.modifiers) && it.usingFields.isNotEmpty() }
    }

    // ── New messages ──

    /** The system animation scale is not 0; with it off an effect is dropped before it can spend a limit. */
    private fun playable(): Boolean = app != null && ValueAnimator.areAnimatorsEnabled()

    /** Each message the shared watch offers; only plain text is read, and a message the user sent counts as near the end. */
    private fun onMessage(lv: ListView, msg: Any, label: String, near: Boolean) {
        if (!label.endsWith(TEXT_TYPE)) {
            noteType(label)
            return
        }
        if (!near && !label.contains(FROM_ME)) return
        if (!playable()) {
            if (!animationsLogged) HookLog.skip("messagefx/animations", "animations are off (animation scale 0 or a battery saver), so no effect plays")
            animationsLogged = true
            return
        }
        val text = runCatching { textGetter?.invoke(msg) as? String }.getOrNull() ?: return
        val match = EffectRules.match(text)
        if (match == null) {
            if (label.contains(FROM_ME)) noteShape(text)
            return
        }
        val chat = ChatArrivals.chatOf(label)
        val held = EffectRules.heldBack(chat, match, SystemClock.elapsedRealtime(), everyTime) ?: if (busy()) "busy: an effect is still on screen" else null
        if (held != null) {
            noteHeld(match, held)
            return
        }
        lastHeld = ""
        play(lv, match, chat)
    }

    /** One ledger line for each kind of message the first gate drops, so a heart sent as a sticker or a picture is seen to be one. */
    private fun noteType(label: String) {
        val at = label.lastIndexOf(TYPE_KEY)
        val type = if (at < 0) -1 else label.substring(at + TYPE_KEY.length).toIntOrNull() ?: -1
        if (types.size >= TYPES_LOGGED || !types.add(type)) return
        HookLog.skip("messagefx/type", "media_wa_type=$type is not plain text, so no effect reads it")
    }

    /** A run of the same effect held back for the same kind of reason writes one ledger line, and a play ends the run. */
    private fun noteHeld(match: EffectRules.Match, held: String) {
        val run = match.effect.id + '/' + held.substringBefore(':')
        if (run == lastHeld) return
        lastHeld = run
        val what = if (match.byEmoji) "emoji U+%04X".format(match.emoji) else "phrase"
        HookLog.skip("messagefx/limit/${match.effect.id}", "$what held back, $held")
    }

    /** A short message the user sent, with no letter or digit, that earned nothing has its code points named in the ledger, once each, so an emoji no rule knows shows up. */
    private fun noteShape(text: String) {
        if (text.isBlank() || text.length > SHAPE_CHARS || shapes.size >= SHAPES_LOGGED) return
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (Character.isLetterOrDigit(cp)) return
            i += Character.charCount(cp)
        }
        if (!shapes.add(text)) return
        HookLog.skip("messagefx/shape", "no effect for " + text.codePoints().toArray().joinToString(" ") { "U+%04X".format(it) })
    }

    /** True from the moment an effect is dispatched until its stage ends. */
    internal fun busy(): Boolean = SystemClock.uptimeMillis() < playingUntil

    // ── Playing ──

    /** Starts [match] over [anchor]; a [chat] is charged against its limits only once a layer has really started, a replay has none. */
    private fun play(anchor: View, match: EffectRules.Match, chat: String?) {
        val effect = match.effect
        val density = anchor.resources.displayMetrics.density
        playingUntil = SystemClock.uptimeMillis() + effect.durationMs * 4 + STUCK_MS
        val res = moduleRes
        Thread {
            val art = runCatching { EffectStage.prepare(effect, res, density, match.emoji) }.getOrNull()
            Handler(Looper.getMainLooper()).post {
                val seat = if (anchor.isAttachedToWindow) runCatching { EffectStage.seatFor(anchor) }.getOrNull() else null
                if (art == null || seat == null) {
                    over()
                } else {
                    runCatching {
                        EffectStage(seat, effect, art, ::over, onStarted = {
                            if (chat != null) EffectRules.played(chat, match, SystemClock.elapsedRealtime(), effect.durationMs)
                            HookLog.hit("messagefx/play", effect.id)
                            HookLog.hit("messagefx/seat/${seat.kind}")
                        }).play()
                    }.onFailure {
                        over()
                        failOnce("messagefx/${effect.id}", it)
                    }
                }
            }
        }.apply { name = "wt-msgfx"; isDaemon = true }.start()
    }

    /** Nothing is playing any more: the next effect may start once the gap has passed. */
    private fun over() {
        playingUntil = 0L
        EffectRules.ended(SystemClock.elapsedRealtime())
    }

    // ── Taps ──

    /** Touches on the chat list are only watched, never answered: a tap that WhatsApp acts on is left to it. */
    private fun hookTaps() {
        val observer = object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (tapsBroken) return
                val list = param.thisObject as? ListView ?: return
                if (!ChatArrivals.isChatList(list)) return
                val ev = param.args[0] as? MotionEvent ?: return
                runCatching { Tap.onEvent(list, ev) }.onFailure {
                    tapsBroken = true
                    HookLog.fail("messagefx/tap", it)
                }
            }
        }
        // A tap on a row nobody claims reaches only onTouchEvent; one a row claims is seen by the intercept first.
        XposedHelpers.findAndHookMethod(AbsListView::class.java, "onInterceptTouchEvent", MotionEvent::class.java, observer)
        XposedHelpers.findAndHookMethod(AbsListView::class.java, "onTouchEvent", MotionEvent::class.java, observer)
        HookLog.arm("messagefx/tap", "AbsListView onInterceptTouchEvent and onTouchEvent")
    }

    private object Tap {
        private var armed: EffectRules.Match? = null
        private var downX = 0f
        private var downY = 0f
        private var downTime = 0L

        fun onEvent(list: ListView, ev: MotionEvent) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    armed = null
                    arm(list, ev)
                }
                MotionEvent.ACTION_MOVE -> if (armed != null && !still(list, ev)) armed = null
                MotionEvent.ACTION_UP -> {
                    val match = armed
                    armed = null
                    val quick = ev.eventTime - ev.downTime < ViewConfiguration.getLongPressTimeout()
                    if (match != null && quick && ev.downTime == downTime && still(list, ev)) replay(list, match)
                }
                else -> armed = null
            }
        }

        /** The finger is still where it went down, within the touch slop; checked at the lift because the moves in between may not all be seen. */
        private fun still(list: ListView, ev: MotionEvent): Boolean {
            val slop = ViewConfiguration.get(list.context).scaledTouchSlop
            return abs(ev.x - downX) <= slop && abs(ev.y - downY) <= slop
        }

        /** Arms a replay only for a finger that lands on the text of an emoji-only message, with no selection under way. */
        private fun arm(list: ListView, ev: MotionEvent) {
            if (ev.pointerCount != 1 || !list.hasWindowFocus()) return
            val tv = messageTextAt(list, ev.x, ev.y) ?: return
            val match = EffectRules.matchEmojiOnly(tv.text) ?: return
            if (selecting(list)) return
            armed = match
            downX = ev.x
            downY = ev.y
            downTime = ev.downTime
            HookLog.hit("messagefx/tap", "armed")
        }

        private fun messageTextAt(list: ListView, x: Float, y: Float): TextView? {
            val id = list.resources.waId("message_text", list.context.packageName)
            if (id == 0) return null
            for (i in 0 until list.childCount) {
                val row = list.getChildAt(i)
                if (y < row.top || y >= row.bottom) continue
                val tv = row.findViewById<View>(id) as? TextView ?: return null
                if (!tv.isShown || tv.width <= 0) return null
                val r = Rect(0, 0, tv.width, tv.height)
                list.offsetDescendantRectToMyCoords(tv, r)
                return if (r.contains(x.toInt(), y.toInt())) tv else null
            }
            return null
        }

        /** Selection mode shows WhatsApp's action bar; a tap then toggles a message, which is WhatsApp's to answer. */
        private fun selecting(list: ListView): Boolean {
            val id = list.resources.waId("action_mode_bar", list.context.packageName)
            return id != 0 && list.rootView.findViewById<View>(id)?.isShown == true
        }

        private fun replay(list: ListView, match: EffectRules.Match) {
            if (busy() || !playable()) return
            HookLog.hit("messagefx/tap/replay", match.effect.id)
            play(list, match, null)
        }
    }
}

private val logged = ConcurrentHashMap.newKeySet<String>()

/** Logs a failure once per [name], from any thread, so a fault that repeats on every message cannot flood the ledger. */
internal fun failOnce(name: String, t: Throwable) {
    if (logged.add(name)) HookLog.fail(name, t)
}
