// The playing effect as the glass reads it: a small copy of its stage, and the guard on frame time.
package com.wathemer.app.glass

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.os.SystemClock
import android.view.View
import java.lang.ref.WeakReference
import java.nio.ByteBuffer
import kotlin.math.ceil

/** Main thread only. Nothing here runs unless an effect stage is up, and below Android 13 [begin] does nothing. */
object EffectBackdrop {

    /** Copies kept in turn, so the one being written is never the one a frame in flight reads. */
    const val SLOTS = 3

    /** Ledger kinds for [ledger]. */
    const val HIT = 0
    const val SKIP = 1
    const val FAIL = 2

    /** Screen px per texel of the stage's own capture; the copy the glass reads is that capture halved. */
    private const val CAPTURE_SCALE = 8

    /** Frames closer than this share one copy, and the gap kept once frames run late. */
    private const val MIN_GAP_MS = 15L
    private const val SLOW_GAP_MS = 33L

    /** A frame this many periods after the last, or more, ran late; a period is never under a 60 Hz frame's. */
    private const val LATE_PERIODS = 1.5f
    private const val FLOOR_PERIOD_MS = 1000f / 60f
    private const val MIN_HZ = 20f

    /** Late frames, net of on-time ones, that step the work down, then switch it off for the effect. */
    private const val LATE_RUN = 4

    /** Frames not held against the glass: after an effect starts, after a copy that allocates, after a step down. */
    private const val GRACE_START = 3
    private const val GRACE_ALLOCATE = 1
    private const val GRACE_STEP = 2

    /** Effects in a row ended with the live look switched off before it stays off for the process. */
    private const val STRIKES = 2

    /** A pane draws a copy no older than this, ms. */
    private const val FRESH_MS = 100L

    /** How long a silent warm-up lasts, ms: a few frames, enough for the glass programs to draw once. */
    private const val WARM_MS = 60L

    /** The most effects whose cost the ledger names. */
    private const val COST_LINES = 6

    /** The latest copy: bitmap, ring slot, texels to screen px, one texel in px, the stage's screen box, when made. */
    class Frame {
        var bitmap: Bitmap? = null
        var slot = 0
        val place = Matrix()
        var tapPx = 0f
        var left = 0
        var top = 0
        var right = 0
        var bottom = 0
        var madeAt = 0L
    }

    @JvmField val frame = Frame()

    /** True only while the copy is being drawn, so a particle view can leave out what a blurred copy cannot show. */
    @JvmField var capturing = false

    /** Set by the hook side to reach the module's ledger: kind, entry name, detail and any throwable. */
    @JvmStatic var ledger: ((Int, String, String, Throwable?) -> Unit)? = null

    private var stageRef: WeakReference<View>? = null
    private var live = false
    private var copyOn = false
    private var ranOff = false

    /** The style the test surface passed for, 0 WaThemer's glass and 1 iOS style, or -1 before any has. */
    private var verified = -1
    private var probing = false
    private var refusal = ""

    // A warm-up reads an empty copy, so every program compiles once with nothing to show; it ends on its own clock.
    private var warming = false
    private var warmedFor = -1
    private var warmUntil = 0L
    private var emptyCopy: Bitmap? = null
    private val warmFrame by lazy(LazyThreadSafetyMode.NONE) { Frame() }

    /** Latched for the process once the program was refused or the live look has failed or run late too often. */
    private var broken = false
    private var failures = 0
    private var strikes = 0

    // Made at the first copy, so a process that never plays an effect holds none of them.
    private val captureCanvas by lazy(LazyThreadSafetyMode.NONE) { Canvas() }
    private val halfCanvas by lazy(LazyThreadSafetyMode.NONE) { Canvas() }
    private val halfPaint by lazy(LazyThreadSafetyMode.NONE) { Paint(Paint.FILTER_BITMAP_FLAG) }
    private val halfTo = Rect()
    private var capture: Bitmap? = null
    private var half: Bitmap? = null
    private val ring = arrayOfNulls<Bitmap>(SLOTS)
    private var buffer: ByteBuffer? = null
    private var capW = 0
    private var capH = 0
    private var next = 0
    private var lastAt = -1L
    private var gapMs = MIN_GAP_MS
    private var logged = false
    private val loc = IntArray(2)

    // The guard: the frame before this one, the display's period, and the late frames counted so far.
    private var lastFrameAt = -1L
    private var periodMs = FLOOR_PERIOD_MS
    private var grace = 0
    private var slow = 0

    // What one effect cost, for the ledger line written when it ends.
    private var copies = 0
    private var timed = 0
    private var totalNs = 0L
    private var worstNs = 0L
    private var frames = 0
    private var lateFrames = 0
    private var costLines = 0

    /** [stage]'s first layer has started; glass in its window may show the effect. Nothing below Android 13. */
    fun begin(stage: View) {
        if (!GlassShader.supported) return
        stageRef = WeakReference(stage)
        live = true
        // A test that answers during the effect waits for the next one.
        copyOn = !broken && verified >= 0
        ranOff = false
        warming = false
        gapMs = MIN_GAP_MS
        lastAt = -1L
        lastFrameAt = -1L
        periodMs = periodOf(stage)
        grace = GRACE_START
        slow = 0
        logged = false
        copies = 0
        timed = 0
        totalNs = 0L
        worstNs = 0L
        frames = 0
        lateFrames = 0
    }

    /** Tests the programs on a small surface, then draws them once with nothing in them; true when nothing more is needed. */
    fun warm(root: View, ios: IosRecipe?): Boolean {
        if (!GlassShader.supported || broken) return true
        if (live) return false
        val style = styleOf(ios != null)
        if (verified != style) {
            if (!probing) startProbe(root, ios)
            return false
        }
        if (warmedFor == style) return true
        if (warmOn()) return false
        if (!EffectShader.buildAll()) return true
        val empty = emptyCopy ?: Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).also { emptyCopy = it }
        warmFrame.bitmap = empty
        warmFrame.slot = 0
        warmFrame.place.setScale(1f, 1f)
        warmFrame.tapPx = 16f
        warmUntil = SystemClock.uptimeMillis() + WARM_MS
        warming = true
        // A chat at rest draws no frame of its own, and the warm-up needs one.
        root.invalidate()
        return false
    }

    /** [stage] is leaving; the glass goes back to the wallpaper alone, and the copies are let go. */
    fun end(stage: View) {
        if (stageRef?.get() !== stage) return
        stageRef = null
        live = false
        copyOn = false
        frame.bitmap = null
        release()
        runCatching { EffectShader.park() }
        if (copies > 0 && costLines < COST_LINES) {
            costLines++
            val avg = totalNs / maxOf(timed, 1) / 1000
            val notes = (if (gapMs != MIN_GAP_MS) ", stepped down" else "") + (if (ranOff) ", switched off" else "")
            note(HIT, "messagefx/glass/cost/$costLines", "$copies copies, $avg us each on average, ${worstNs / 1000} us at the worst, $lateFrames of $frames frames late$notes")
        }
        if (ranOff) {
            if (++strikes >= STRIKES) {
                broken = true
                note(SKIP, "messagefx/glass/rate", "two effects in a row ran late, so the live look stays off")
            }
        } else if (copies > 0) {
            strikes = 0
        }
    }

    /** The stage when the effect is on and showing in [host]'s window; null otherwise. */
    fun stageFor(host: View): View? {
        if (!live) return null
        val s = stageRef?.get() ?: return null
        if (!s.isAttachedToWindow || !s.isShown || s.width <= 0 || s.height <= 0) return null
        return if (s.rootView === host.rootView) s else null
    }

    /** The playing stage itself, for a caller that asks whether a view holds it. */
    fun stageView(): View? = if (live) stageRef?.get() else null

    /** True while a warm-up is running; the flag clears itself when the clock is out. */
    private fun warmOn(): Boolean {
        if (!warming) return false
        if (SystemClock.uptimeMillis() < warmUntil) return true
        warming = false
        return false
    }

    /** True while a bubble background of this style should show the effect from the copy, or draw a warm-up. */
    fun copyWanted(host: View, ios: Boolean): Boolean =
        warmOn() || (copyOn && verified == styleOf(ios) && stageFor(host) != null)

    /** The copy for this frame, made at most once per frame; null when there is nothing to show. */
    fun frameFor(host: View, ios: Boolean): Frame? {
        if (warmOn()) {
            if (warmedFor != styleOf(ios)) {
                warmedFor = styleOf(ios)
                note(HIT, "messagefx/glass/warm", "the effect programs drew once with nothing in them")
            }
            return warmFrame
        }
        if (!copyOn || verified != styleOf(ios)) return null
        val stage = stageFor(host) ?: return null
        val at = host.drawingTime
        watch(at, stage)
        if (!copyOn) return null
        if (frame.bitmap != null && at - lastAt < gapMs) return frame
        return copy(stage, at)
    }

    /** The latest copy for a shown pane over the stage at ([x], [y]), if it is fresh; null otherwise. */
    fun paneFrame(host: View, x: Int, y: Int): Frame? {
        if (!copyOn) return null
        val f = frame
        if (f.bitmap == null || SystemClock.uptimeMillis() - f.madeAt > FRESH_MS) return null
        if (x >= f.right || x + host.width <= f.left || y >= f.bottom || y + host.height <= f.top) return null
        if (!host.isShown || stageFor(host) == null) return null
        return f
    }

    /** Counts this frame against the last; [LATE_RUN] net late frames step the work down, then switch it off. */
    private fun watch(at: Long, stage: View) {
        if (at == lastFrameAt) return
        val gap = at - lastFrameAt
        val first = lastFrameAt < 0L
        lastFrameAt = at
        if (first) return
        frames++
        if (grace > 0) {
            grace--
            return
        }
        var late = gap >= periodMs * LATE_PERIODS
        if (late) {
            // The display may have changed its rate since the effect began.
            periodMs = periodOf(stage)
            late = gap >= periodMs * LATE_PERIODS
        }
        if (!late) {
            if (slow > 0) slow--
            return
        }
        lateFrames++
        if (++slow < LATE_RUN) return
        slow = 0
        val seen = "$lateFrames of $frames frames ran late (a $gap ms gap, late from ${(periodMs * LATE_PERIODS).toInt()} ms)"
        if (gapMs < SLOW_GAP_MS) {
            gapMs = SLOW_GAP_MS
            grace = GRACE_STEP
            note(SKIP, "messagefx/glass/rate", "$seen, so the glass takes every other frame")
        } else {
            copyOn = false
            ranOff = true
            frame.bitmap = null
            note(SKIP, "messagefx/glass/rate", "$seen, so the bubbles stay on the wallpaper for this effect")
        }
    }

    private fun periodOf(v: View): Float {
        val hz = v.display?.refreshRate ?: 0f
        return if (hz >= MIN_HZ) maxOf(1000f / hz, FLOOR_PERIOD_MS) else FLOOR_PERIOD_MS
    }

    private fun styleOf(ios: Boolean): Int = if (ios) 1 else 0

    private fun copy(stage: View, at: Long): Frame? {
        val sw = stage.width
        val sh = stage.height
        val cw = ceil(sw / CAPTURE_SCALE.toFloat()).toInt().coerceAtLeast(2)
        val ch = ceil(sh / CAPTURE_SCALE.toFloat()).toInt().coerceAtLeast(2)
        val bw = (cw + 1) / 2
        val bh = (ch + 1) / 2
        val allocating = cw != capW || ch != capH
        val started = System.nanoTime()
        var made = false
        capturing = true
        try {
            if (allocating) allocate(cw, ch, bw, bh)
            val big = capture
            val small = half
            val into = ring[next]
            val bytes = buffer
            if (big != null && small != null && into != null && bytes != null) {
                big.eraseColor(Color.TRANSPARENT)
                val save = captureCanvas.save()
                captureCanvas.scale(cw / sw.toFloat(), ch / sh.toFloat())
                stage.draw(captureCanvas)
                captureCanvas.restoreToCount(save)
                small.eraseColor(Color.TRANSPARENT)
                halfCanvas.drawBitmap(big, null, halfTo, halfPaint)
                // Through the buffer, which tells the GPU's texture cache that the pixels changed.
                bytes.rewind()
                small.copyPixelsToBuffer(bytes)
                bytes.rewind()
                into.copyPixelsFromBuffer(bytes)
                stage.getLocationOnScreen(loc)
                frame.bitmap = into
                frame.slot = next
                frame.place.setScale(sw / bw.toFloat(), sh / bh.toFloat())
                frame.place.postTranslate(loc[0].toFloat(), loc[1].toFloat())
                frame.tapPx = sw / bw.toFloat()
                frame.left = loc[0]
                frame.top = loc[1]
                frame.right = loc[0] + sw
                frame.bottom = loc[1] + sh
                frame.madeAt = SystemClock.uptimeMillis()
                next = (next + 1) % SLOTS
                made = true
            }
        } catch (t: Throwable) {
            giveUp("the copy of the stage threw", t)
        } finally {
            capturing = false
        }
        lastAt = at
        if (!made) return null
        if (allocating) {
            // A copy that makes its bitmaps is slow once, and so is the frame after it.
            grace = maxOf(grace, GRACE_ALLOCATE)
        } else {
            val took = System.nanoTime() - started
            timed++
            totalNs += took
            if (took > worstNs) worstNs = took
        }
        copies++
        if (!logged) {
            logged = true
            note(HIT, "messagefx/glass", "${bw}x$bh copy of a ${sw}x$sh stage, captured at ${cw}x$ch")
        }
        return if (copyOn) frame else null
    }

    private fun allocate(cw: Int, ch: Int, bw: Int, bh: Int) {
        release()
        capW = cw
        capH = ch
        val big = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
        val small = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        capture = big
        half = small
        captureCanvas.setBitmap(big)
        halfCanvas.setBitmap(small)
        halfTo.set(0, 0, bw, bh)
        for (i in 0 until SLOTS) ring[i] = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        buffer = ByteBuffer.allocateDirect(small.byteCount)
        next = 0
    }

    /** Dropped, never recycled: a frame still in flight may be reading one. */
    private fun release() {
        if (capture != null) captureCanvas.setBitmap(null)
        if (half != null) halfCanvas.setBitmap(null)
        capture = null
        half = null
        for (i in 0 until SLOTS) ring[i] = null
        buffer = null
        capW = 0
        capH = 0
    }

    private fun startProbe(root: View, ios: IosRecipe?) {
        probing = true
        val style = styleOf(ios != null)
        val began = SystemClock.uptimeMillis()
        try {
            EffectProbe.run(root, ios) { why -> probed(style, why, SystemClock.uptimeMillis() - began) }
        } catch (t: Throwable) {
            probed(style, "the test surface could not start: $t", 0L)
        }
    }

    /** The test surface answered; a wrong answer ends the live look for the process. */
    private fun probed(style: Int, why: String?, ms: Long) {
        probing = false
        runCatching { EffectShader.park() }
        if (why == null && !broken) {
            verified = style
            note(HIT, "messagefx/glass/canary", "${if (style == 1) "iOS style" else "WaThemer glass"} programs drew right on a test surface in $ms ms")
            return
        }
        broken = true
        copyOn = false
        frame.bitmap = null
        note(FAIL, "messagefx/glass/canary", why ?: "the overlay program was refused: $refusal")
    }

    /** The overlay program was refused: bubbles go back to the wallpaper, and later effects do not try again. */
    fun programFailed(t: Throwable) {
        refusal = t.toString()
        giveUp("the overlay program was refused", t, forever = true)
    }

    /** Ends the live look for this effect; for good after a second failed effect or a refused program. */
    private fun giveUp(why: String, t: Throwable, forever: Boolean = false) {
        val wasOn = copyOn || warming
        copyOn = false
        warming = false
        frame.bitmap = null
        if (forever) broken = true
        // Once per effect, however many bubbles met the same fault in one frame.
        if (!wasOn) return
        if (++failures >= 2) broken = true
        note(FAIL, "messagefx/glass", why, t)
    }

    private fun note(kind: Int, name: String, detail: String, t: Throwable? = null) {
        runCatching { ledger?.invoke(kind, name, detail, t) }
    }
}
