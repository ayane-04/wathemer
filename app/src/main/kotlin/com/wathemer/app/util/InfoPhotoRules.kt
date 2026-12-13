// The Full photo header's numbers: which pictures count, how tall the photo opens, and how it folds into the small photo.
package com.wathemer.app.util

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.roundToInt

object InfoPhotoRules {

    /** The square every info page's photo loader crops a picture to. */
    const val PHOTO_SIDE = 640

    /** WhatsApp's default picture is drawn this many dp a side, more on a wide screen. */
    const val DEFAULT_DP = 120

    const val DEFAULT_WIDE_DP = 160

    const val WIDE_SCREEN_DP = 480

    /** The open photo's height over its width: square, the shape the loaders crop every photo to. */
    const val HEIGHT_NUM = 1

    const val HEIGHT_DEN = 1

    /** The most of its window's height the open photo may take. */
    const val MAX_SHARE = 0.6f

    /** Where the photo stops cropping and starts shrinking toward the small photo, and where it lands on it. */
    const val MORPH_START = 0.40f

    const val MORPH_END = 0.95f

    /** Only the photo's foot fades into the page, so the whole picture shows. */
    const val FADE_FROM = 0.9375f

    /** WhatsApp's own outline for a squircle photo: a rounded square with this share of its side as the corner. */
    const val SQUIRCLE_CORNER = 0.2f

    /** The dark fade behind the clock, Back and the menu, off every colour seed. */
    const val TOP_FADE_RGB = 0x08060E

    /** Just enough that white icons keep 3 to 1 over a white photo. */
    const val TOP_FADE_ALPHA = 0x73

    /** How far down the top fade holds and then runs out, in heights of the bar below the status bar. */
    const val TOP_FADE_HOLD_BARS = 1f

    const val TOP_FADE_TAIL_BARS = 1f

    /** A sharper picture replacing a softer one fades in over this long. */
    const val CROSSFADE_MS = 180L

    /** Steps between WhatsApp's own icon colour and white, so a step is a cached effect and never a new one. */
    const val ICON_STEPS = 8

    /** How far below its glass edge the first line of the other info cards starts, edge to the tops of its capitals. */
    const val FIRST_LINE_DP = 19.5f

    /** A capital's height over the text size, close for the faces the info cards use. */
    const val CAP_SHARE = 0.7f

    /** A glide's time: Material's snap of a collapsing bar, this long plus as much again over the whole open header. */
    const val GLIDE_BASE_MS = 150

    const val GLIDE_MAX_MS = 600

    /** Glides one lift may start before the page stops trying. */
    const val GLIDE_TRIES = 3

    /** How long after a lift the page keeps looking for the list to rest. */
    const val WATCH_MS = 6000L

    /** How long the list must stay still at an end before the looks stop, longer than the frames between a fling's last pixels. */
    const val REST_MS = 100L

    /** How long the list must stay still before a glide takes it over, longer than any fling takes to show its first pixel. */
    const val START_MS = 20L

    /** Where the header stands: open, part way through the fold, folded into the bar. */
    const val OPEN = -1

    const val PART = 0

    const val FOLDED = 1

    /** Row 0's top when the list has scrolled it out of sight. */
    const val NO_ROW = Int.MIN_VALUE

    /** WhatsApp's default picture side in pixels, rounded as a dimension resource is. */
    fun defaultSide(density: Float, smallestWidthDp: Int): Int {
        val dp = if (smallestWidthDp >= WIDE_SCREEN_DP) DEFAULT_WIDE_DP else DEFAULT_DP
        return (dp * density + 0.5f).toInt()
    }

    /** A real photo: the loaders' square, not recycled, on a screen where the default picture can never be that size. */
    fun isPhoto(width: Int, height: Int, recycled: Boolean, defaultSide: Int): Boolean =
        !recycled && width == PHOTO_SIDE && height == PHOTO_SIDE && defaultSide != PHOTO_SIDE

    /** WhatsApp's own test: a page wider than tall, or exactly square, gets the side panel; before it has a size the configuration says. */
    fun portrait(width: Int, height: Int, configPortrait: Boolean): Boolean =
        if (width > 0 && height > 0) width < height else configPortrait

    /** The photo's height from the screen's top: as tall as wide, capped by the window; 0 when either is unknown. */
    fun photoHeight(width: Int, windowHeight: Int): Int {
        if (width <= 0 || windowHeight <= 0) return 0
        val tall = (width * HEIGHT_NUM * 2 + HEIGHT_DEN) / (HEIGHT_DEN * 2)
        return minOf(tall, (windowHeight * MAX_SHARE).toInt())
    }

    /** The open header WhatsApp is told: the photo less the strip above the header, never shorter than its own answer. */
    fun openHeight(stock: Int, width: Int, windowHeight: Int, lift: Int): Int {
        val photo = photoHeight(width, windowHeight)
        if (photo <= 0) return stock
        return maxOf(stock, photo - lift.coerceAtLeast(0))
    }

    /** How far the header has collapsed, measured from the exact open height and never from the tallest it has been. */
    fun progress(open: Int, now: Int, barPx: Float): Float = PlainLook.collapse(open, now, barPx)

    /** 0 while the photo only crops, 1 once it sits on the small photo, eased between. */
    fun morph(progress: Float): Float {
        val t = ((progress - MORPH_START) / (MORPH_END - MORPH_START)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** How much of the drawn photo shows: all of it until the small photo takes over, nothing at the end. */
    fun drawnAlpha(progress: Float): Float =
        if (progress <= MORPH_END) 1f else ((1f - progress) / (1f - MORPH_END)).coerceIn(0f, 1f)

    /** WhatsApp's small photo: hidden while the drawn one stands in, then fading in as it fades out. */
    fun smallAlpha(progress: Float): Float = if (progress <= MORPH_END) 0f else 1f - drawnAlpha(progress)

    /** One edge of the frame, from the whole header at [t] 0 to the small photo at 1. */
    fun lerp(from: Float, to: Float, t: Float): Float = from + (to - from) * t

    /** The scale and offsets that centre-crop a [side] square into a [w] by [h] frame; false for an empty frame. */
    fun centreCrop(w: Float, h: Float, side: Int, out: FloatArray): Boolean {
        if (w <= 0f || h <= 0f || side <= 0) return false
        val s = maxOf(w / side, h / side)
        out[0] = s
        out[1] = (w - side * s) / 2f
        out[2] = (h - side * s) / 2f
        return true
    }

    /** The corner at [t]: square while cropping, WhatsApp's own shape for a [w] by [h] frame once it lands. */
    fun corner(t: Float, w: Float, h: Float, squircle: Boolean): Float {
        val side = minOf(w, h).coerceAtLeast(0f)
        val shape = if (squircle) side * SQUIRCLE_CORNER else side / 2f
        return shape * t.coerceIn(0f, 1f)
    }

    /** How far the bottom fade has slid below the frame, as a share of its height; it is gone when the photo lands. */
    fun fadeShift(t: Float): Float = (1f - FADE_FROM) * t.coerceIn(0f, 1f)

    /** The bottom fade's alpha at [s] of its run, eased at both ends so neither its start nor the foot shows as a line. */
    fun fadeOut(s: Float): Float {
        val x = s.coerceIn(0f, 1f)
        return 1f - x * x * (3f - 2f * x)
    }

    /** The top fade's strength, 0 to 1: full over the open photo, gone as the photo leaves the bar. */
    fun topFade(t: Float, drawn: Float): Float = (1f - t.coerceIn(0f, 1f)) * drawn.coerceIn(0f, 1f)

    /** Where the top fade stops holding and where it ends, from the view's top, given the strip above the header and the bar. */
    fun topFadeHold(lift: Int, barPx: Float): Float = lift.coerceAtLeast(0) + barPx * TOP_FADE_HOLD_BARS

    fun topFadeEnd(lift: Int, barPx: Float): Float = topFadeHold(lift, barPx) + barPx * TOP_FADE_TAIL_BARS

    /** White status icons while the photo still covers the middle of the status bar; never without a status bar above. */
    fun whiteStatusIcons(frameTop: Float, frameBottom: Float, statusBottom: Int, drawn: Float): Boolean =
        statusBottom > 0 && drawn >= 0.5f && frameTop <= statusBottom / 2f && frameBottom >= statusBottom

    /** True when the window paints no status bar colour of its own, so the photo is what the icons sit on. */
    fun barClear(statusBarColor: Int): Boolean = statusBarColor ushr 24 == 0

    /** How far Back and the menu are turned white, in [ICON_STEPS]; 0 leaves WhatsApp's own colour. */
    fun iconStep(topFade: Float): Int = (topFade.coerceIn(0f, 1f) * ICON_STEPS).roundToInt()

    /** Back and the menu are whitened only where nobody else colours them: no icon colour of the user's, no cover of WhatsApp's. */
    fun whitens(userIconColour: Boolean, coverInHeader: Boolean): Boolean = !userIconColour && !coverInHeader

    /** True when WhatsApp's photo viewer may open from the drawn photo: a plain rectangle, all of it showing, on a page that draws it. */
    fun handsOff(engaged: Boolean, shown: Boolean, morph: Float, drawn: Float): Boolean = engaged && shown && morph <= 0f && drawn >= 1f

    /** True while a photo handed to the viewer sits under WhatsApp's one-pixel blank for a profile video: the page keeps drawing its photo. */
    fun keepsPhoto(holding: Boolean, width: Int, height: Int, recycled: Boolean): Boolean = holding && !recycled && width == 1 && height == 1

    /** True when a point lies on the drawn photo: inside its frame, with the corners rounded by [radius]. */
    fun onPhoto(x: Float, y: Float, l: Float, t: Float, r: Float, b: Float, radius: Float): Boolean {
        if (x < l || x >= r || y < t || y >= b) return false
        if (radius <= 0f) return true
        val cx = if (x < l + radius) l + radius else if (x > r - radius) r - radius else x
        val cy = if (y < t + radius) t + radius else if (y > b - radius) b - radius else y
        val dx = x - cx
        val dy = y - cy
        return dx * dx + dy * dy <= radius * radius
    }

    /** The scroll position WhatsApp's resync hands on: the first row's top while row 0 shows, else the whole page above; null with no row. */
    fun resyncPos(hasChild: Boolean, firstIsRowZero: Boolean, firstTop: Int, layoutHeight: Int): Int? = when {
        !hasChild -> null
        firstIsRowZero -> firstTop
        else -> -layoutHeight
    }

    /** Where a line's capitals start: its baseline less a capital's height. */
    fun capTop(baseline: Float, textSize: Float): Float = baseline - CAP_SHARE * textSize

    /** The room left under the photo, so the first card's first line starts as far below its glass edge as on the cards below; 0 when it already does. */
    fun room(capTop: Float, gapPx: Float, linePx: Float): Int = (gapPx + linePx - capTop).roundToInt().coerceAtLeast(0)

    /** The header's height folded: the bar, plus the status bar strip WhatsApp pads the bar down by on a page drawn behind the status bar. */
    fun foldedHeight(barPx: Float, barPadTop: Int): Float = barPx + barPadTop.coerceAtLeast(0)

    /** Where the header stands: open while row 0 is at the top, folded once WhatsApp holds the header at its least, else part way. */
    fun phase(hasRow0: Boolean, row0Top: Int, headerHeight: Int, open: Int, barPx: Float): Int = when {
        !hasRow0 -> FOLDED
        row0Top >= 0 -> OPEN
        headerHeight > open + row0Top + 1 || open + row0Top <= barPx -> FOLDED
        else -> PART
    }

    /** How far the list scrolls to open the header: row 0 back to the top. */
    fun toOpen(row0Top: Int): Int = minOf(row0Top, 0)

    /** How far it scrolls to fold the header into the bar, rounded up so it never stops a pixel short. */
    fun toFold(open: Int, row0Top: Int, barPx: Float): Int = ceil(open + row0Top - barPx).toInt().coerceAtLeast(0)

    /** How far through the fold the list stands, 0 open and 1 folded. */
    fun foldShare(open: Int, row0Top: Int, barPx: Float): Float =
        (-row0Top / (open - barPx).coerceAtLeast(1f)).coerceIn(0f, 1f)

    /** How far the list moved toward the fold between two frames, from row 0's top in each; row 0 leaving or coming back counts as a full move. */
    fun travel(before: Int, now: Int): Int = when {
        before == now -> 0
        now == NO_ROW -> FULL_MOVE
        before == NO_ROW -> -FULL_MOVE
        else -> before - now
    }

    private const val FULL_MOVE = 1 shl 20

    /** A glide's time for [distance], timed as Material snaps a collapsing bar: longer for more of the header. */
    fun glideMs(distance: Int, open: Int): Int =
        ((abs(distance).toFloat() / open.coerceAtLeast(1) + 1f) * GLIDE_BASE_MS).toInt().coerceAtMost(GLIDE_MAX_MS)

    /** How far through a glide the list is at [t] of its time: the curve the platform's scroller gives a smooth scroll. */
    fun glideAt(t: Float): Float {
        val v = VISCOUS_NORMALIZE * viscous(t.coerceIn(0f, 1f))
        return if (v > 0f) v + VISCOUS_OFFSET else v
    }

    private const val VISCOUS_SCALE = 8f

    private const val INV_E = 0.36787944117f

    /** The platform scroller's viscous fluid easing, before it is scaled to end at one. */
    private fun viscous(input: Float): Float {
        var x = input * VISCOUS_SCALE
        if (x < 1f) {
            x -= 1f - exp(-x)
        } else {
            x = INV_E + (1f - exp(1f - x)) * (1f - INV_E)
        }
        return x
    }

    private val VISCOUS_NORMALIZE = 1f / viscous(1f)

    private val VISCOUS_OFFSET = 1f - VISCOUS_NORMALIZE * viscous(1f)

    /** Whether a header left part way through the fold glides on, and how far: the page says what it sees and does what it is told. */
    class Glide {

        /** True from a finger on the list until it lifts: while it is there, the finger decides. */
        var finger = false
            private set

        /** True while a look is due: from a lift, or a frame that finds the header part way, until it rests at an end or the page stops trying. */
        var watching = false
            private set

        /** True once every glide one watch allows has ended with the header still part way, until looks start again. */
        var stuck = false
            private set

        private var heading = 0

        private var turning = 0

        private var turned = 0

        private var last = 0L

        private var lifted = 0L

        private var quiet = 0L

        private var until = 0L

        private var gliding = false

        private var tries = 0

        /** True once the looks gave up part way or ran out of time: no frame starts them again until a lift, or until the page lets go. */
        private var spent = false

        /** A finger is on the list: nothing glides while it is there. */
        fun down() {
            finger = true
            watching = false
            gliding = false
        }

        /** The finger lifted at [now] with the list at [at]; looks follow, a frame apart, until the list rests. */
        fun up(now: Long, at: Long) {
            finger = false
            watching = true
            stuck = false
            spent = false
            gliding = false
            tries = 0
            last = at
            lifted = now
            quiet = now
        }

        /** A frame found the header part way with no finger on the list and no looks running, as a scroll no finger made leaves it; true when looks start. */
        fun rest(now: Long, at: Long): Boolean {
            if (finger || watching || spent) return false
            watching = true
            stuck = false
            gliding = false
            tries = 0
            last = at
            lifted = now
            quiet = now
            return true
        }

        /** The list moved [delta] toward the fold (above 0) or toward open; the heading turns only after a run past [slop] one way, so a nudge or a lift's jitter cannot turn it. */
        fun moved(delta: Int, slop: Int) {
            if (delta == 0) return
            val dir = if (delta > 0) 1 else -1
            if (dir == heading) {
                turning = 0
                turned = 0
                return
            }
            if (dir != turning) {
                turning = dir
                turned = 0
            }
            turned += abs(delta)
            if (turned > slop) {
                heading = dir
                turning = 0
                turned = 0
            }
        }

        fun stop() {
            finger = false
            watching = false
            gliding = false
            spent = false
            heading = 0
            turning = 0
            turned = 0
        }

        /** One look at the list at [now], the frame's own time: the distance to glide, above 0 to fold and below 0 to open, or 0 for none. */
        fun look(now: Long, at: Long, settling: Boolean, phase: Int, toOpen: Int, toFold: Int, share: Float, open: Int): Int {
            if (!watching || finger) return 0
            val still = !settling && at == last
            last = at
            if (!still) quiet = now
            if (now - lifted > WATCH_MS) {
                watching = false
                spent = true
                return 0
            }
            if (gliding && now < until) return 0
            // A fling's first frame can show no move, so the list is at rest only once it has stood still a while.
            if (now - quiet < START_MS) return 0
            gliding = false
            if (phase != PART) {
                // An end holds only once the list has stayed still a while: a fling's last pixels come frames apart.
                if (now - quiet >= REST_MS) watching = false
                return 0
            }
            if (tries >= GLIDE_TRIES) {
                stuck = true
                spent = true
                watching = false
                return 0
            }
            val fold = if (heading != 0) heading > 0 else share >= 0.5f
            val d = if (fold) toFold else toOpen
            if (d == 0) {
                spent = true
                watching = false
                return 0
            }
            tries++
            gliding = true
            until = now + glideMs(d, open)
            return d
        }
    }
}
