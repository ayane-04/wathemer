// One effect playing behind the chat: a transparent stage above the wallpaper that adds each layer at its time and removes itself.
package com.wathemer.app.hooks.effects

import android.content.res.Resources
import android.graphics.drawable.Animatable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowInsets
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import com.wathemer.app.glass.EffectBackdrop
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.waId
import com.wathemer.app.hooks.wallpaper.WallpaperImage

/** Where a stage goes: the [parent] to add it to and the child index [at]; [kind] names the rule that found the place, for the ledger; [coordinator] is the chat's own, which holds WhatsApp's emoji panel. */
internal class StageSeat(val parent: ViewGroup, val at: Int, val kind: String, val coordinator: ViewGroup? = null)

internal class EffectStage(
    private val seat: StageSeat,
    private val effect: Effect,
    private val sprites: List<Array<Sprite>?>,
    private val onDone: () -> Unit,
    private val onStarted: () -> Unit = {},
) : FrameLayout(seat.parent.context) {

    companion object {
        /** The wt_ prefix keeps the wallpaper machinery's hands off the stage, as it does off Snowfall's layer. */
        const val TAG = "wt_effect_message"

        /** Directly above our wallpaper and its dim, else above WhatsApp's own wallpaper view, so the chat draws over the effect; else the top of the content. */
        fun seatFor(anchor: View): StageSeat? {
            val decor = anchor.rootView as? ViewGroup ?: return null
            val coordinator = coordinatorAbove(anchor)
            if (coordinator == null && !coordinatorMissed) {
                coordinatorMissed = true
                HookLog.skip("messagefx/tray", "no chat coordinator above the list, so the emoji panel is not followed")
            }
            val wallpaper = decor.findViewWithTag<View>(WallpaperImage.WALLPAPER_TAG)
            val home = wallpaper?.parent as? ViewGroup
            if (wallpaper != null && home != null) {
                var at = home.indexOfChild(wallpaper) + 1
                for (i in 0 until home.childCount) if (home.getChildAt(i).tag == WallpaperImage.DIM_TAG) at = maxOf(at, i + 1)
                return StageSeat(home, at, "wallpaper", coordinator)
            }
            val id = decor.resources.waId("conversation_background", decor.context.packageName)
            val stock = if (id != 0) decor.findViewById<View>(id) else null
            val stockHome = stock?.parent as? ViewGroup
            if (stock != null && stockHome != null) return StageSeat(stockHome, stockHome.indexOfChild(stock) + 1, "stock", coordinator)
            val content = decor.findViewById<ViewGroup>(android.R.id.content) ?: return null
            return StageSeat(content, content.childCount, "top", coordinator)
        }

        private var coordinatorMissed = false
        private var idsMissed = false

        /** The chat's own coordinator, which WhatsApp's emoji panel is added to, found by climbing from the list. */
        private fun coordinatorAbove(anchor: View): ViewGroup? {
            val id = anchor.resources.waId("coordinator", anchor.context.packageName)
            if (id == 0) return null
            var up = anchor.parent
            var hops = 0
            while (up is View && hops++ < CLIMB) {
                if (up.id == id) return up as? ViewGroup
                up = up.parent
            }
            return null
        }

        /** Parents looked through above the list before the chat's coordinator is given up on. */
        private const val CLIMB = 12

        /** How often, and how many times, a Lottie that is still parsing is looked at before it is given up on. */
        private const val LOAD_POLL_MS = 16L
        private const val LOAD_POLLS = 75

        /** Past the effect's length the stage gives up on a layer that never reports it is over. */
        private const val CAP_MS = 3_500L

        /** The sprites each layer of [effect] draws, in layer order; null where the layer draws none or its art is missing. Slow, so off the main thread. */
        fun prepare(effect: Effect, moduleRes: Resources?, density: Float, emoji: Int): List<Array<Sprite>?> =
            effect.layers.map { l -> (l as? ParticleLayer)?.let { EffectSprites.load(it.kind, moduleRes, density, emoji) } }
    }

    private val handler = Handler(Looper.getMainLooper())
    private val layerEnded = BooleanArray(effect.layers.size)
    private var layersLeft = effect.layers.size
    private var begun = false
    private var started = false
    private var done = false

    /** The bottom margin the keyboard or the emoji panel puts on this stage, px, and a scratch for the positions that find it. */
    private var lifted = 0
    private val settle = Settle()
    private val loc = IntArray(2)

    /** WhatsApp's emoji panel, when this chat has a coordinator to look in and the build has its ids. */
    private val panel: EmojiPanel? = seat.coordinator?.let { c ->
        val tray = idOf("expressions_tray_view_id")
        val dynamic = idOf("dynamic_expressions_tray_view_id")
        if (tray == 0 && dynamic == 0) {
            if (!idsMissed) {
                idsMissed = true
                HookLog.skip("messagefx/tray", "this build has neither emoji panel id, so the panel is not followed")
            }
            null
        } else {
            EmojiPanel(c, tray, dynamic)
        }
    }
    private var panelBroken = false

    /** What set the last margin read, for the ledger: the panel and not the keyboard, and the screen y of its top. */
    private var byPanel = false
    private var coverTop = 0
    private var foundNoted = false

    private val bottomWatch = ViewTreeObserver.OnPreDrawListener {
        runCatching { followBottom() }.onFailure { failOnce("messagefx/keyboard", it) }
        true
    }

    init {
        tag = TAG
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    override fun onTouchEvent(event: MotionEvent): Boolean = false

    private fun idOf(name: String): Int = resources.waId(name, context.packageName)

    /** Px the seat's parent reaches below the top of the keyboard or of the emoji panel, whichever is higher, less its own bottom padding; 0 with neither up. */
    private fun bottomOverlap(): Int {
        val parent = seat.parent
        val p = panel
        var top = if (p == null || panelBroken) {
            EmojiPanel.NONE
        } else {
            try {
                p.top()
            } catch (t: Throwable) {
                panelBroken = true
                failOnce("messagefx/tray", t)
                EmojiPanel.NONE
            }
        }
        if (p != null && !foundNoted) noteFound(p)
        var viaPanel = top != EmojiPanel.NONE
        val insets = parent.rootWindowInsets
        val ime = if (insets == null) 0 else insets.getInsets(WindowInsets.Type.ime()).bottom
        if (ime > 0) {
            val root = parent.rootView
            root.getLocationOnScreen(loc)
            val keyboardTop = loc[1] + root.height - ime
            if (keyboardTop <= top) {
                top = keyboardTop
                viaPanel = false
            }
        }
        byPanel = viaPanel
        coverTop = top
        if (top == EmojiPanel.NONE) return 0
        parent.getLocationOnScreen(loc)
        return (loc[1] + parent.height - top - parent.paddingBottom).coerceIn(0, parent.height)
    }

    /** Names the panel's class and id the first time a look finds it, so a log says which form this phone has. */
    private fun noteFound(p: EmojiPanel) {
        val v = p.found ?: return
        foundNoted = true
        HookLog.hit("messagefx/tray/found", "${v.javaClass.name}, id 0x${Integer.toHexString(v.id)}")
    }

    private fun noteLift() {
        HookLog.hit(if (byPanel) "messagefx/tray" else "messagefx/keyboard", "the stage ends $lifted px above its parent's bottom, where the cover's top is at y $coverTop")
    }

    /** Keeps the stage's bottom at the top of what covers the chat's bottom; read every frame, and only a change that has held for two frames costs a layout. */
    private fun followBottom() {
        if (done) return
        val now = bottomOverlap()
        // A panel that is sliding or being dragged is waited for, so a move costs one layout and one copy and not one per frame.
        if (!settle.ready(now, lifted)) return
        lifted = now
        val lp = layoutParams as? MarginLayoutParams ?: return
        lp.bottomMargin = now
        layoutParams = lp
        if (now > 0) noteLift()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnPreDrawListener(bottomWatch)
    }

    fun play() {
        val lp = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        // Above the keyboard or the emoji panel from the first layout, so an early layer is placed in what shows.
        lifted = bottomOverlap()
        settle.start(lifted)
        lp.bottomMargin = lifted
        if (lifted > 0) noteLift()
        seat.parent.addView(this, seat.at.coerceIn(0, seat.parent.childCount), lp)
        // Armed here and not on the first size, so a stage that is never laid out still leaves.
        val parsing = if (effect.layers.any { it is LottieLayer }) LOAD_POLL_MS * LOAD_POLLS else 0L
        handler.postDelayed({ finish() }, effect.durationMs + CAP_MS + parsing)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (begun || w <= 0 || h <= 0) return
        begun = true
        for (i in effect.layers.indices) {
            val layer = effect.layers[i]
            handler.postDelayed({
                runCatching { start(i, layer, sprites[i]) }.onFailure {
                    failOnce("messagefx/${effect.id}", it)
                    layerOver(i)
                }
            }, layer.startMs)
        }
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnPreDrawListener(bottomWatch)
        super.onDetachedFromWindow()
        // The parent is mid-way through detaching its children, and removing one of them now breaks its loop.
        finish(leave = false)
    }

    private fun finish(leave: Boolean = true) {
        if (done) return
        done = true
        handler.removeCallbacksAndMessages(null)
        runCatching { EffectBackdrop.end(this) }.onFailure { failOnce("messagefx/glass", it) }
        if (leave) seat.parent.removeView(this)
        onDone()
    }

    /** The first layer that really plays tells the owner, once; a stage whose layers all fail never does. */
    private fun layerStarted() {
        if (started || done) return
        started = true
        // From here the glass over the chat shows the effect through itself, until the stage leaves.
        runCatching { EffectBackdrop.begin(this) }.onFailure { failOnce("messagefx/glass", it) }
        runCatching { onStarted() }.onFailure { failOnce("messagefx/${effect.id}", it) }
    }

    /** Layer [i] is finished, played or not; the stage leaves when its last layer is. */
    private fun layerOver(i: Int) {
        if (done || layerEnded[i]) return
        layerEnded[i] = true
        if (--layersLeft == 0) finish()
    }

    private fun start(i: Int, layer: Layer, art: Array<Sprite>?) {
        if (done) return
        val running = when (layer) {
            is LottieLayer -> startLottie(i, layer)
            is ParticleLayer -> art != null && startParticles(i, layer, art)
        }
        if (!running) layerOver(i)
    }

    private fun startParticles(i: Int, layer: ParticleLayer, art: Array<Sprite>): Boolean {
        val v = ParticleView(context, art, EffectEmitters.capacity(layer.kind, layer.count)) { view, w, h ->
            EffectEmitters.fill(layer.kind, view, w, h, layer.count)
        }
        v.onFinished = {
            removeView(v)
            layerOver(i)
        }
        addView(v, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        layerStarted()
        return true
    }

    private fun startLottie(i: Int, layer: LottieLayer): Boolean {
        val v = LottieBridge.create(context, layer.raw, layer.repeats, layer.tweak) ?: return false
        val p = layer.place
        val lp: LayoutParams
        if (p.fill) {
            lp = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
            v.scaleType = ImageView.ScaleType.CENTER_CROP
        } else {
            val bw = (p.width * width).toInt()
            val bh = (bw * p.aspect).toInt()
            lp = LayoutParams(bw, bh)
            lp.gravity = Gravity.TOP or Gravity.LEFT
            lp.leftMargin = (p.cx * width - bw / 2f).toInt()
            lp.topMargin = if (p.cy >= 0f) (p.cy * height - bh / 2f).toInt() else (height - p.bottom * height - bh).toInt()
            v.scaleType = ImageView.ScaleType.FIT_CENTER
        }
        val side = if (layer.mirror) -1f else 1f
        v.scaleX = side
        v.isClickable = false
        v.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        if (layer.pop) {
            v.alpha = 0f
            v.scaleX = 0.6f * side
            v.scaleY = 0.6f
        }
        addView(v, lp)
        playWhenParsed(i, v, layer, side, LOAD_POLLS)
        return true
    }

    /** A Lottie parses off the main thread, so its drawable only exists a little after the view is made; it plays when that appears. */
    private fun playWhenParsed(i: Int, v: ImageView, layer: LottieLayer, side: Float, pollsLeft: Int) {
        if (done) return
        val art = v.drawable as? Animatable
        if (art == null) {
            if (pollsLeft > 0 && !LottieBridge.isBroken(layer.raw, layer.tweak)) {
                handler.postDelayed({
                    runCatching { playWhenParsed(i, v, layer, side, pollsLeft - 1) }.onFailure {
                        failOnce("messagefx/${effect.id}", it)
                        removeView(v)
                        layerOver(i)
                    }
                }, LOAD_POLL_MS)
            } else {
                removeView(v)
                layerOver(i)
            }
            return
        }
        if (layer.pop) {
            v.animate().alpha(1f).scaleX(side).scaleY(1f).setDuration(340).setInterpolator(OvershootInterpolator(1.3f)).start()
        }
        art.start()
        layerStarted()
        val life = layer.endMs - layer.startMs
        if (layer.pop) {
            handler.postDelayed({ if (!done) v.animate().alpha(0f).scaleX(0.9f * side).scaleY(0.9f).setDuration(300).start() }, (life - 300).coerceAtLeast(0))
        }
        handler.postDelayed({
            removeView(v)
            layerOver(i)
        }, life)
    }
}
