// The app reacts when a message arrives in the open chat: the wallpaper moves or changes, the new bubble and the compose bar glint.
package com.wathemer.app.hooks.effects

import android.animation.ValueAnimator
import android.app.Activity
import android.app.Application
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import android.view.Choreographer
import android.view.View
import android.view.ViewTreeObserver
import android.widget.ListView
import com.wathemer.app.glass.GlassBubbleBackground
import com.wathemer.app.glass.GlassGlint
import com.wathemer.app.glass.GlassShader
import com.wathemer.app.glass.GlassView
import com.wathemer.app.glass.ReactionFx
import com.wathemer.app.glass.WaterShader
import com.wathemer.app.hooks.ActivityLifecycle
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.ModulePrefs
import com.wathemer.app.hooks.glass.composePanes
import com.wathemer.app.hooks.glass.convBubbleBgRef
import com.wathemer.app.hooks.glass.glintBubbleOf
import com.wathemer.app.hooks.glass.tagKey
import com.wathemer.app.hooks.glass.wallpaperImageOf
import com.wathemer.app.hooks.wallpaper.ChatWallpapers
import com.wathemer.app.hooks.wallpaper.ReactiveWallpaperView
import com.wathemer.app.hooks.waId
import com.wathemer.app.settings.prefs.Prefs
import java.lang.ref.WeakReference
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal object Reactions {

    private const val BUBBLE_GLINT_MS = 600
    private const val COMPOSER_GLINT_MS = 600

    /** A warm-up lasts a few frames, enough for every program to draw once. */
    private const val WARM_MS = 50

    /** A warm-up waits this long after a chat resumes, and then for the main thread to be idle, so it never meets the opening transition. */
    private const val SETTLE_MS = 800L

    /** A run that has not ended by this long is forgotten, so a lost frame cannot hold the next one off. */
    private const val STUCK_MS = 6_000L

    /** The farthest, in dp, a water reaction still moves a pane's picture by half a dp or more. */
    private const val REACH_DP = 720f

    /** Where a warm-up parks the glint band, px: far outside any surface, so the program runs and draws nothing. */
    private const val PARKED_PX = -100_000f

    /** How far past the shape's far edge the band travels, in half widths, so it has left the shape before the glint ends. */
    private const val GLINT_TRAVEL = 2.25f

    /** Programs kept ready for a chat: the wallpaper's, the bubble glass's and the panes' own. */
    private const val WATER_POOL = 8
    private const val GLINT_POOL = 3

    /** The message types a reaction answers: text, picture, voice, video, contact, location, document, gif and sticker. */
    private val CONTENT_TYPES = setOf(0, 1, 2, 3, 4, 5, 9, 13, 20)

    private var kind = ReactionFx.NONE
    private var bubbleGlint = false
    private var composerGlint = false
    private var inGroups = true
    private var everyMs = 0L
    private var broken = false

    private var running = false
    private var silent = false
    private var startedAt = 0L
    private var nextAt = 0L
    private var t0 = -1L
    private var lifeMs = 0
    private var frames = 0
    private var stride = 1
    private var density = 1f
    private var originX = 0f
    private var originY = 0f

    private var listRef: WeakReference<ListView>? = null
    private var wallRef: WeakReference<View>? = null
    private var rowRef: WeakReference<View>? = null
    private var bgRef: WeakReference<GlassBubbleBackground>? = null
    private val composeBuf = arrayOfNulls<GlassView>(2)
    private var composeCount = 0
    private var listGlass = false
    private val loc = IntArray(2)
    private val warmTag = tagKey("wathemer-reactions-warm")
    private val frameCallback = Choreographer.FrameCallback { onFrame(it) }

    /** Reads the switches once, and hooks nothing unless one asks for a reaction this Android can run. */
    fun install(app: Application) {
        val prefs = ModulePrefs.open()
        prefs.reload()
        val wallpaper = if (prefs.getBoolean(Prefs.KEY_WALLPAPER_ENABLED, false)) kindOf(prefs.getString(Prefs.KEY_REACT_WALLPAPER, Prefs.REACT_OFF)) else ReactionFx.NONE
        val bubble = prefs.getBoolean(Prefs.KEY_REACT_BUBBLE_GLINT, false) && ModulePrefs.glassDrawsBubbles(prefs)
        val composer = prefs.getBoolean(Prefs.KEY_REACT_COMPOSER_GLINT, false) && prefs.getBoolean(Prefs.KEY_GLASS_ENABLED, false)
        val chats = prefs.getBoolean(Prefs.KEY_REACT_CHATS_LIST, false)
        // Every program here is AGSL, so Android 12 runs none of the three that read the chat.
        val agsl = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        kind = if (agsl) wallpaper else ReactionFx.NONE
        bubbleGlint = agsl && bubble
        composerGlint = agsl && composer
        inGroups = prefs.getBoolean(Prefs.KEY_REACT_GROUPS, true)
        everyMs = if (prefs.getString(Prefs.KEY_REACT_RATE, Prefs.REACT_EVERY_MESSAGE) == Prefs.REACT_EVERY_15S) 15_000L else 0L
        if (kind == ReactionFx.NONE && !bubbleGlint && !composerGlint && !chats) {
            HookLog.skip("reactions", "every option is off, or this Android cannot run it")
            return
        }
        if (kind != ReactionFx.NONE) ReactionFx.armed = true
        if (kind != ReactionFx.NONE || bubbleGlint || composerGlint) {
            ChatArrivals.listen("reactions", ::onMessage)
        }
        if (hasPrograms()) {
            // With Liquid Glass off nobody else listens for a program that fails to compile.
            if (GlassShader.onCompileFailure == null) GlassShader.onCompileFailure = { what, t -> HookLog.fail("reactions/agsl/$what", t) }
            ActivityLifecycle.onResumed("reactionsWarm") { a ->
                if (a.javaClass.name == ChatWallpapers.CONVERSATION) onChatResumed(a)
            }
        }
        if (chats) runCatching { ChatsListReact.install(app) }.onFailure { HookLog.fail("reactions/chats", it) }
        HookLog.arm("reactions", "wallpaper=$kind bubbleGlint=$bubbleGlint composerGlint=$composerGlint chats=$chats groups=$inGroups every=${everyMs}ms")
    }

    private fun kindOf(id: String?): Int = when (id) {
        "ripple" -> ReactionFx.RIPPLE
        "heat" -> ReactionFx.HEAT
        "wobble" -> ReactionFx.WOBBLE
        "breath" -> ReactionFx.BREATH
        "nudge" -> ReactionFx.NUDGE
        else -> ReactionFx.NONE
    }

    /** A Nudge is only a slide, so it has no program to build or warm. */
    private fun hasPrograms(): Boolean = (kind >= ReactionFx.RIPPLE && kind <= ReactionFx.BREATH) || bubbleGlint || composerGlint

    // ── Warming ──

    /** Every chat that opens: the program pools are topped up off the main thread, and once it has settled a silent run draws each program once. */
    private fun onChatResumed(a: Activity) {
        if (broken || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        WaterShader.topUp(kind, WATER_POOL)
        if (bubbleGlint || composerGlint) GlassGlint.topUp(GLINT_POOL)
        val decor = a.window?.decorView ?: return
        // The run is once per chat screen; a resume after a dialog or a viewer needs none.
        if (decor.getTag(warmTag) != null) return
        decor.setTag(warmTag, true)
        val ref = WeakReference(a)
        decor.postDelayed({
            Looper.myQueue().addIdleHandler {
                runCatching { warmUp(ref.get()) }.onFailure { failOnce("reactions/warm", it) }
                false
            }
        }, SETTLE_MS)
    }

    /** A run at zero strength: the GPU compiles each program now, while the chat is still, and nothing on screen moves. */
    private fun warmUp(a: Activity?) {
        if (a == null || a.isFinishing || a.isDestroyed || broken) return
        val decor = a.window?.decorView
        val lv = ChatArrivals.list()
        if (running || decor == null || lv == null || !a.hasWindowFocus() || !ValueAnimator.areAnimatorsEnabled() ||
            lv.rootView !== decor || !lv.isAttachedToWindow || !lv.isShown || lv.childCount == 0
        ) {
            // Not still yet: the next resume of this chat tries again.
            decor?.setTag(warmTag, null)
            return
        }
        start(lv, SystemClock.elapsedRealtime(), true)
    }

    // ── Deciding ──

    /** Each message the shared watch offers; one from someone else that is worth a look and passes the limits starts a reaction. */
    private fun onMessage(lv: ListView, msg: Any, label: String, near: Boolean) {
        if (broken || !near) return
        val now = SystemClock.elapsedRealtime()
        if (running) {
            // A warm-up gives way to the message; a reaction plays alone, unless it is stuck.
            if (!silent && now - startedAt < STUCK_MS) return
            finish()
        }
        // Message Effects hears the message first; an effect on the screen is the moment, so nothing else plays.
        if (now < nextAt || MessageEffects.busy()) return
        if (!label.contains(", isFromMe=false,")) return
        if (typeOf(label) !in CONTENT_TYPES) return
        if (!inGroups && isGroup(ChatArrivals.chatOf(label))) return
        if (!ValueAnimator.areAnimatorsEnabled() || !lv.hasWindowFocus() || selecting(lv)) return
        start(lv, now, false)
    }

    /** The number the message's own toString ends with, or -1. */
    private fun typeOf(label: String): Int {
        val at = label.lastIndexOf(" media_wa_type=")
        return if (at < 0) -1 else label.substring(at + 15).toIntOrNull() ?: -1
    }

    private fun isGroup(chat: String): Boolean = chat.endsWith("@g.us") || chat.endsWith("@newsletter")

    /** Selection mode shows WhatsApp's action bar; a message arriving then is not the thing to look at. */
    private fun selecting(list: ListView): Boolean {
        val id = list.resources.waId("action_mode_bar", list.context.packageName)
        return id != 0 && list.rootView.findViewById<View>(id)?.isShown == true
    }

    // ── Starting ──

    private fun start(lv: ListView, now: Long, quiet: Boolean) {
        running = true
        silent = quiet
        startedAt = now
        listRef = WeakReference(lv)
        if (quiet) {
            runCatching { begin(lv) }.onFailure { fail(it) }
            return
        }
        // The new row is only laid out once this frame's layout has run.
        val observer = lv.viewTreeObserver
        observer.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                val vto = lv.viewTreeObserver
                if (vto.isAlive) vto.removeOnPreDrawListener(this)
                runCatching { begin(lv) }.onFailure { fail(it) }
                return true
            }
        })
    }

    private fun begin(lv: ListView) {
        if (!running) return
        if (!lv.isAttachedToWindow) {
            finish()
            return
        }
        // The new message's own row; a message the list has not scrolled to starts nothing, and holds nothing off.
        var row = ChatArrivals.newestRow(lv)
        if (row == null && silent && lv.childCount > 0) row = lv.getChildAt(lv.childCount - 1)
        if (row == null && !silent) {
            finish()
            return
        }
        density = lv.resources.displayMetrics.density
        originOf(lv, row)
        listGlass = convBubbleBgRef?.get()?.active == true
        var life = 0
        val wall = if (kind != ReactionFx.NONE && !(silent && kind == ReactionFx.NUDGE)) wallpaperImageOf(lv) as? ReactiveWallpaperView else null
        // Only a bitmap in this chat's own window moves: WhatsApp's wallpaper drawn in this app's layer is none, and home's is another window.
        val ownPicture = wall != null && wall.rootView === lv.rootView && wall.drawable is BitmapDrawable
        // A blurred wallpaper is a RenderEffect: moving its picture would re-render the blur every frame, and a blur hides the water, so it stays still.
        if (wall != null && ownPicture && !wall.blurred && wall.isAttachedToWindow && wall.isShown && wall.width > 0 && wall.height > 0) {
            ReactionFx.begin(kind, wall, originX, originY, density, silent)
            wallRef = WeakReference(wall)
            life = ReactionFx.lengthMs(kind)
        }
        if (bubbleGlint && row != null) {
            val bg = convBubbleBgRef?.get()
            if (bg != null && bg.active) {
                bgRef = WeakReference(bg)
                rowRef = WeakReference(row)
                life = max(life, BUBBLE_GLINT_MS)
            }
        }
        if (composerGlint) {
            composeCount = composePanes(composeBuf)
            if (composeCount > 0) life = max(life, COMPOSER_GLINT_MS)
        }
        if (life == 0) {
            finish()
            return
        }
        if (silent) {
            life = WARM_MS
            HookLog.hit("reactions/warm")
        } else {
            // Only a reaction that plays holds the next one off.
            nextAt = if (everyMs > 0L) startedAt + everyMs else 0L
            HookLog.hit("reactions/play")
        }
        lifeMs = life
        t0 = -1L
        frames = 0
        val hz = lv.display?.refreshRate ?: 60f
        // At 100 Hz and up every second vsync, so the cadence stays even instead of mixing one and two.
        stride = if (hz < 100f) 1 else max(2, (hz / 60f).roundToInt())
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    /** The middle of the new message on screen: its text where it has one, else the row's left part, else the list's middle. */
    private fun originOf(lv: ListView, row: View?) {
        if (row == null) {
            lv.getLocationOnScreen(loc)
            originX = loc[0] + lv.width / 2f
            originY = loc[1] + lv.height / 2f
            return
        }
        val textId = lv.resources.waId("message_text", lv.context.packageName)
        val text = if (textId != 0) row.findViewById<View>(textId) else null
        if (text != null && text.isShown && text.width > 0) {
            text.getLocationOnScreen(loc)
            originX = loc[0] + text.width / 2f
            originY = loc[1] + text.height / 2f
        } else {
            row.getLocationOnScreen(loc)
            originX = loc[0] + row.width * 0.3f
            originY = loc[1] + row.height / 2f
        }
    }

    // ── Running ──

    private fun onFrame(nanos: Long) {
        if (!running) return
        try {
            if (t0 < 0L) t0 = nanos
            val ms = (nanos - t0) / 1_000_000L
            val lv = listRef?.get()
            if (lv == null || !lv.isAttachedToWindow || ms >= lifeMs) {
                finish()
                return
            }
            if (frames++ % stride == 0) update(lv, ms.toInt())
            Choreographer.getInstance().postFrameCallback(frameCallback)
        } catch (t: Throwable) {
            fail(t)
        }
    }

    private fun update(lv: ListView, ms: Int) {
        val bubbleBg = bgRef?.get()
        val wall = wallRef?.get()
        if (wall != null) {
            ReactionFx.place(wall)
            ReactionFx.moment(if (silent) 0f else ms / 1000f)
            wall.invalidate()
            wakePanes(lv)
        }
        // The bubble glass records while the list does, so it takes the moment the same frame.
        if ((wall != null && listGlass) || bubbleBg != null) lv.invalidate()
        if (bubbleBg != null) moveBubbleGlint(bubbleBg, ms)
        if (composeCount > 0) moveComposerGlint(ms)
    }

    /** Wakes the live panes the water reaches, so each captures the wallpaper as it looks now. */
    private fun wakePanes(lv: ListView) {
        val root = lv.rootView
        val reach = REACH_DP * density
        val everywhere = silent || ReactionFx.kind == ReactionFx.BREATH || ReactionFx.kind == ReactionFx.NUDGE
        for (i in 0 until GlassView.attachedCount()) {
            val p = GlassView.attachedAt(i)
            if (p.rootView !== root || !p.isShown || p.width <= 0 || p.underlay.isEmpty()) continue
            if (everywhere || near(p, reach)) p.noteReaction()
        }
    }

    /** True when [p] lies within [reach] px of where the message landed. */
    private fun near(p: View, reach: Float): Boolean {
        p.getLocationOnScreen(loc)
        val dx = max(max(loc[0] - originX, originX - (loc[0] + p.width)), 0f)
        val dy = max(max(loc[1] - originY, originY - (loc[1] + p.height)), 0f)
        return hypot(dx, dy) < reach
    }

    private fun ease(u: Float): Float = u * u * (3f - 2f * u)

    /** The band runs along the new bubble's rim from its left edge until it has left the shape on the right, once. */
    private fun moveBubbleGlint(bg: GlassBubbleBackground, ms: Int) {
        val g = bg.glint()
        val row = rowRef?.get()
        val u = ms / BUBBLE_GLINT_MS.toFloat()
        if (row == null || u >= 1f || !glintBubbleOf(row, g)) {
            g.clear()
            return
        }
        if (silent) {
            g.u = 0f
            g.bandX = PARKED_PX
            g.half = 1f
            return
        }
        val w = g.rect.width()
        val half = (0.26f * w).coerceIn(24f * density, 70f * density)
        g.u = u
        g.half = half
        g.bandX = -half + (w + GLINT_TRAVEL * half) * ease(u)
    }

    /** One band along the message pill and on along the send button, as a single sweep across the screen. */
    private fun moveComposerGlint(ms: Int) {
        if (silent) {
            for (p in composeBuf) p?.setGlint(0f, PARKED_PX, 1f)
            return
        }
        val pill = composeBuf[0]
        val send = composeBuf[1]
        val first = pill ?: send ?: return
        val last = send ?: pill ?: return
        val u = ms / COMPOSER_GLINT_MS.toFloat()
        first.getLocationOnScreen(loc)
        val left = loc[0].toFloat()
        last.getLocationOnScreen(loc)
        val right = loc[0] + last.width.toFloat()
        val span = right - left
        val half = (0.19f * span).coerceIn(30f * density, 80f * density)
        val band = left - half + (span + GLINT_TRAVEL * half) * ease(min(u, 1f))
        for (p in composeBuf) {
            if (p == null) continue
            if (u >= 1f) {
                p.setGlint(-1f, 0f, 0f)
                continue
            }
            p.getLocationOnScreen(loc)
            p.setGlint(u, band - loc[0], half)
        }
    }

    // ── Ending ──

    private fun fail(t: Throwable) {
        broken = true
        HookLog.fail("reactions/frame", t)
        runCatching { finish() }
    }

    /** Back to rest: the wallpaper plain, the glints gone, and every pane captures once more so none keeps a moved picture. */
    private fun finish() {
        val lv = listRef?.get()
        val wall = wallRef?.get()
        running = false
        silent = false
        ReactionFx.end()
        bgRef?.get()?.clearGlint()
        for (i in composeBuf.indices) {
            composeBuf[i]?.setGlint(-1f, 0f, 0f)
            composeBuf[i] = null
        }
        composeCount = 0
        if (wall != null) {
            wall.invalidate()
            if (lv != null) wakeAll(lv)
        }
        lv?.invalidate()
        wallRef = null
        rowRef = null
        bgRef = null
        listRef = null
    }

    private fun wakeAll(lv: ListView) {
        val root = lv.rootView
        for (i in 0 until GlassView.attachedCount()) {
            val p = GlassView.attachedAt(i)
            if (p.rootView === root && p.isShown && p.width > 0 && p.underlay.isNotEmpty()) p.noteReaction()
        }
    }
}
