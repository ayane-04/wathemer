// The Calls and Communities lists' own background: tile glass and flat panels, drawn inside the list's node so the overscroll stretch carries them.
package com.wathemer.app.hooks.screens

import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import com.wathemer.app.glass.BubbleGlassPainter
import com.wathemer.app.glass.GlassParams
import com.wathemer.app.glass.GlassView
import com.wathemer.app.glass.RectList
import com.wathemer.app.glass.WallpaperRecord
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.glass.BEVEL_FRACTION
import com.wathemer.app.hooks.glass.BLUR_DP
import com.wathemer.app.hooks.glass.BUBBLE_RIM_ALPHA
import com.wathemer.app.hooks.glass.CARD_CONTENT_PAD_DP
import com.wathemer.app.hooks.glass.CARD_RADIUS_DP
import com.wathemer.app.hooks.glass.DEPTH_RATIO
import com.wathemer.app.hooks.glass.DISPLACE_DP
import com.wathemer.app.hooks.glass.LIST_CARDS
import com.wathemer.app.hooks.glass.PageCard
import com.wathemer.app.hooks.glass.bubbleBackdrop
import com.wathemer.app.hooks.glass.bubbleDimOf
import com.wathemer.app.hooks.glass.bubblePlacement
import com.wathemer.app.hooks.glass.callsCard
import com.wathemer.app.hooks.glass.chipRimWidth
import com.wathemer.app.hooks.glass.communityCard
import com.wathemer.app.hooks.glass.dp
import com.wathemer.app.hooks.glass.glassTint
import com.wathemer.app.hooks.glass.glassTintColor
import com.wathemer.app.hooks.glass.iosGlassFor
import com.wathemer.app.hooks.glass.markWallpaperGeometryDirty
import com.wathemer.app.hooks.glass.tagKey
import com.wathemer.app.util.ScreenOptions
import java.lang.ref.WeakReference

/** Draws behind the rows from inside the list's display list: a sibling pane would not follow the stretch an edge pull puts on the list's node. */
internal class CallsBackdrop(
    private val list: ViewGroup,
    private val calls: Boolean,
    val tilesOn: Boolean,
    shelfOn: Boolean,
    missedOn: Boolean,
    /** Without glass the list's own fill stays, drawn first, since no card stands in for it. */
    private val keepsBase: Boolean = false,
) : Drawable() {

    /** The page card these tiles stand in for; it stops drawing once a tile has painted. */
    var card: WeakReference<GlassView>? = null

    /** The page's state; a stand down clears its sections flag, so the card hugs its content again. */
    var page: PageCard? = null

    /** The background this one replaced, kept only with [keepsBase]. */
    private var base: Drawable? = null

    private val density = list.resources.displayMetrics.density
    private val params: GlassParams? = if (tilesOn) tileParams() else null
    private val painter: BubbleGlassPainter? = if (tilesOn) BubbleGlassPainter(density) else null
    private val shown = RectList()
    private val pending = RectList()
    private val shelf: FlatLayer? = if (shelfOn) {
        FlatLayer((CARD_RADIUS_DP - CARD_CONTENT_PAD_DP).coerceAtLeast(8f) * density, chipRimWidth(list))
    } else {
        null
    }
    private val missed: FlatLayer? = if (missedOn) CallsMissed.layer(density) else null
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val box = RectF()
    private val local = RectF()
    private val at = IntArray(2)
    private val win = IntArray(2)
    private var listX = 0
    private var listY = 0
    private var lastX = 0
    private var lastY = 0
    private var lastBitmap: Bitmap? = null
    private var lastTint = 0
    private var armed = false
    private var reseats = 0
    private var seated = 0
    private var emptyFrames = 0
    private var painted = false
    private var tilesNoted = false
    private var shelfNoted = false
    private var missedNoted = false
    private var threw = false
    private var drawThrew = false

    /** Pre-draw: the list re-records on every scroll frame by itself, so this only asks for one more when a rect or a colour moved without it. */
    private val preDraw = ViewTreeObserver.OnPreDrawListener {
        // Guarded: this walks live WhatsApp views, and an escape here takes the traversal down.
        try {
            refresh()
        } catch (t: Throwable) {
            if (!threw) {
                threw = true
                Log.w("WaThemer.CallsBackdrop", "pre-draw threw, frame skipped", t)
            }
        }
        true
    }

    private val attach = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) = arm()

        override fun onViewDetachedFromWindow(v: View) = disarm()
    }

    fun install() {
        if (keepsBase) takeBase()
        list.background = this
        list.addOnAttachStateChangeListener(attach)
        if (list.isAttachedToWindow) arm()
    }

    /** Idempotent: the list gets its attach twice, and a second registration would leave a copy on the observer for good. */
    private fun arm() {
        if (armed) return
        armed = true
        list.viewTreeObserver.addOnPreDrawListener(preDraw)
    }

    private fun disarm() {
        if (!armed) return
        armed = false
        // The observer belongs to the window; a listener left behind would keep this list alive.
        list.viewTreeObserver.removeOnPreDrawListener(preDraw)
    }

    /** The list's current fill becomes the one drawn first; mutated, since a tint passed on to it must not reach other holders of its state. */
    private fun takeBase() {
        val b = list.background
        if (b === this) return
        val m = b?.mutate()
        base = m
        if (m != null && !bounds.isEmpty) m.bounds = bounds
    }

    private fun tileParams(): GlassParams = GlassParams(density).apply {
        blurRadius = list.dp(BLUR_DP)
        cornerRadius = list.dp(CARD_RADIUS_DP)
        refractionEnabled = true
        bevelFraction = BEVEL_FRACTION
        depthRatio = DEPTH_RATIO
        maxDisplacePx = list.dp(DISPLACE_DP)
        fresnelStrength = 0.5f
        // No colour fringe: the source is a pre-blurred copy, and the fringe costs two reads per pixel over a tile as wide as the card.
        dispersion = 0f
        tintColor = glassTintColor
        ios = iosGlassFor(list)
    }

    /** True when the list is within a page of its window (a neighbour counts: the pager scrolls after this reads). Fills [listX] and [listY]. */
    private fun locate(): Boolean {
        if (!list.isAttachedToWindow || !list.isShown || list.width <= 0 || list.height <= 0) return false
        list.getLocationInWindow(win)
        val w = list.rootView.width
        if (win[0] >= 2 * w || win[0] + list.width <= -w) return false
        list.getLocationOnScreen(at)
        listX = at[0]
        listY = at[1]
        return true
    }

    private fun refresh() {
        // A restyle that swapped the list's background took the tiles with it; a few attempts, never a fight.
        if (list.background !== this) {
            if (reseats >= MAX_RESEATS) {
                standDown()
                return
            }
            reseats++
            seated = 0
            // The newcomer is the fill WhatsApp or a colour pass wants now, so it goes under the tiles.
            if (keepsBase) takeBase()
            list.background = this
        } else if (reseats > 0 && ++seated >= HELD_FRAMES) {
            reseats = 0
        }
        // A page further away keeps what it showed: the rects are the list's own, so they stay true.
        if (!guarded { locate() }) return
        var changed = false
        if (tilesOn && guarded { refreshTiles() }) changed = true
        val s = shelf
        if (s != null && guarded { refreshShelf(s) }) changed = true
        val m = missed
        if (m != null && guarded { refreshMissed(m) }) changed = true
        if (changed) invalidateSelf()
    }

    /** Every part is guarded on its own: a throw in one must not stop the others, and this runs inside WhatsApp's traversal. */
    private inline fun guarded(block: () -> Boolean): Boolean = try {
        block()
    } catch (t: Throwable) {
        if (!threw) {
            threw = true
            Log.w("WaThemer.CallsBackdrop", "pre-draw part threw, skipped", t)
        }
        false
    }

    private fun refreshTiles(): Boolean {
        pending.clear()
        CallsTiles.collect(list, calls, pending)
        val bmp = bubbleBackdrop(list)
        val t = glassTintColor
        var changed = false
        // The glass samples the wallpaper by screen position, so a page that moved is drawn again.
        if (!pending.contentEquals(shown) || bmp !== lastBitmap || t != lastTint || listX != lastX || listY != lastY) {
            shown.copyFrom(pending)
            lastBitmap = bmp
            lastTint = t
            lastX = listX
            lastY = listY
            changed = true
        }
        if (shown.size > 0) {
            emptyFrames = 0
            if (!tilesNoted) {
                tilesNoted = true
                CallsTiles.noteHit(calls, shown.size)
            }
            if (painted) holdCard()
        } else if (emptyFrames < EMPTY_FRAMES) {
            emptyFrames++
            if (emptyFrames == EMPTY_FRAMES) releaseCard()
        }
        return changed
    }

    private fun refreshShelf(layer: FlatLayer): Boolean {
        layer.begin()
        CallsTiles.collectShelf(list, layer)
        val changed = layer.commit()
        if (layer.count > 0 && !shelfNoted) {
            shelfNoted = true
            HookLog.hit("screens/calls/shelf", "${layer.count} rects")
        }
        return changed
    }

    private fun refreshMissed(layer: FlatLayer): Boolean {
        layer.begin()
        CallsMissed.collect(list, layer)
        val changed = layer.commit()
        if (layer.count > 0 && !missedNoted) {
            missedNoted = true
            HookLog.hit("screens/calls/missed", "${layer.count} rects")
        }
        return changed
    }

    /** Something keeps replacing the list's background: the card draws again and this stops for good. */
    private fun standDown() {
        releaseCard()
        page?.sections = false
        list.removeOnAttachStateChangeListener(attach)
        disarm()
        val why = IllegalStateException("the list's background was replaced more than $MAX_RESEATS times")
        HookLog.fail(if (calls) "screens/calls/backdrop" else "screens/communities/cards", why)
    }

    /** The card stops drawing once a tile has painted, so a stamp that fails leaves the card drawing. */
    private fun holdCard() {
        val g = card?.get() ?: return
        if (!g.params.enabled) return
        g.params.enabled = false
        g.invalidate()
    }

    /** A list on screen with no tile for a few frames shows the card again, as with an empty call log. */
    private fun releaseCard() {
        val g = card?.get() ?: return
        // Cards behind lists off holds the card for good.
        if (g.params.enabled || !LIST_CARDS) return
        g.params.enabled = true
        g.invalidate()
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        base?.bounds = bounds
        if (tilesOn) markWallpaperGeometryDirty()
    }

    override fun draw(canvas: Canvas) {
        val b = base
        if (b != null) drawPart { b.draw(canvas) }
        drawPart { drawTiles(canvas) }
        val s = shelf
        if (s != null) drawPart { drawFlat(canvas, s) }
        val m = missed
        if (m != null) drawPart { drawFlat(canvas, m) }
    }

    private inline fun drawPart(block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            if (!drawThrew) {
                drawThrew = true
                Log.w("WaThemer.CallsBackdrop", "draw part threw, skipped", t)
            }
        }
    }

    private fun drawTiles(canvas: Canvas) {
        val p = params ?: return
        val pt = painter ?: return
        if (shown.size == 0) return
        val bmp = bubbleBackdrop(list)
        val place: Matrix? = if (bmp != null) bubblePlacement(list) else null
        val t = glassTintColor
        val dim = bubbleDimOf(list)
        val rec: WallpaperRecord? = if (p.detail > 0f || p.ios != null) GlassView.wallpaperRecordFor?.invoke(list) else null
        val rim = glassTint(BUBBLE_RIM_ALPHA)
        // The list's place at this draw, after the pager has scrolled for the frame: the glass samples the wallpaper by it.
        list.getLocationOnScreen(at)
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        for (i in 0 until shown.size) {
            val s = shown[i]
            // A fling reports tiles still outside the list; shading them is pure cost.
            if (s.bottom <= 0f || s.top >= h || s.right <= 0f || s.left >= w) continue
            local.set(s.left, s.top, s.right, s.bottom)
            // Per tile: one that cannot paint must not take the others with it.
            try {
                pt.paint(
                    canvas, local, p, t, bmp, place,
                    screenX = at[0] + s.left, screenY = at[1] + s.top,
                    dim = dim, rimColor = rim, rimWidth = density,
                    sharp = rec?.src, sharpPlace = rec?.srcPlacement,
                    // The copy folded its dim, so the sharp tap takes the same.
                    sharpDim = if (rec != null && rec.bubbleDimFolded) rec.dimAlpha / 255f else 0f,
                    rec = rec,
                )
                painted = true
            } catch (e: Throwable) {
                if (!drawThrew) {
                    drawThrew = true
                    Log.w("WaThemer.CallsBackdrop", "a tile could not paint", e)
                }
            }
        }
    }

    private fun drawFlat(canvas: Canvas, layer: FlatLayer) {
        if (layer.count == 0) return
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        val half = layer.strokePx / 2f
        for (i in 0 until layer.count) {
            val k = i * 4
            box.set(layer.rects[k], layer.rects[k + 1], layer.rects[k + 2], layer.rects[k + 3])
            if (box.bottom <= 0f || box.top >= h || box.right <= 0f || box.left >= w) continue
            val r = minOf(layer.radiusPx, box.height() / 2f)
            fill.color = layer.fills[i]
            canvas.drawRoundRect(box, r, r, fill)
            val e = layer.edges[i]
            if (layer.strokePx > 0f && (e ushr 24) != 0) {
                edge.strokeWidth = layer.strokePx
                edge.color = e
                box.inset(half, half)
                val rr = maxOf(r - half, 0f)
                canvas.drawRoundRect(box, rr, rr, edge)
            }
        }
    }

    // A restyle may tint or filter the background; this one draws its own colours, and only a fill kept under it takes the restyle.
    override fun setAlpha(alpha: Int) {
        val b = base ?: return
        b.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        val b = base ?: return
        b.colorFilter = colorFilter
        invalidateSelf()
    }

    override fun setTintList(tint: ColorStateList?) {
        val b = base ?: return
        b.setTintList(tint)
        invalidateSelf()
    }

    override fun setTintBlendMode(blendMode: BlendMode?) {
        val b = base ?: return
        b.setTintBlendMode(blendMode)
        invalidateSelf()
    }

    @Deprecated("Deprecated in Drawable", ReplaceWith("PixelFormat.TRANSLUCENT"))
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    private companion object {
        const val MAX_RESEATS = 8

        /** Frames the background must stay ours before the re-seat count starts over. */
        const val HELD_FRAMES = 60

        /** Frames with no tile before the card shows again, so a list that is only laying out does not flash it. */
        const val EMPTY_FRAMES = 12
    }
}

/** Puts the backdrop on a page's list when an option of this area asks for it. */
internal object CallsSeat {

    private val seatTag = tagKey("wathemer-calls-backdrop")

    /** Called with the card just made for a page; leaves the card alone when no option of this area is on for the page. */
    fun seat(card: PageCard, glass: GlassView) {
        val calls = card === callsCard
        if (!calls && card !== communityCard) return
        val tilesOn = if (calls) {
            ScreenOpts.on(ScreenOptions.CALLS_STYLE)
        } else {
            // Without the community row ids all children would join one tile, so the card stays.
            ScreenOpts.on(ScreenOptions.COMMUNITIES_STYLE) && CallsIds.subject != 0 && CallsIds.viewMore != 0
        }
        val shelfOn = calls && !tilesOn && ScreenOpts.on(ScreenOptions.CALLS_ACTIONS)
        val missedOn = calls && ScreenOpts.on(ScreenOptions.CALLS_MISSED) && CallsIds.callRow != 0 && CallsIds.contactName != 0
        if (!tilesOn && !shelfOn && !missedOn) return
        val list = card.list?.get() as? ViewGroup ?: return
        val held = list.getTag(seatTag) as? CallsBackdrop
        if (held != null) {
            held.card = WeakReference(glass)
            held.page = card
            card.sections = held.tilesOn
            return
        }
        try {
            val backdrop = CallsBackdrop(list, calls, tilesOn, shelfOn, missedOn)
            backdrop.card = WeakReference(glass)
            backdrop.page = card
            backdrop.install()
            list.setTag(seatTag, backdrop)
            card.sections = tilesOn
        } catch (t: Throwable) {
            HookLog.fail(if (calls) "screens/calls/backdrop" else "screens/communities/cards", t)
        }
    }

    /** Glass off: the missed-call tiles go on the Calls list itself as it attaches, over the list's own fill, with no card to stand in for. */
    fun seatPlain(v: View) {
        val list = v as? ViewGroup ?: return
        if (list.getTag(seatTag) != null) return
        try {
            val backdrop = CallsBackdrop(list, calls = true, tilesOn = false, shelfOn = false, missedOn = true, keepsBase = true)
            backdrop.install()
            list.setTag(seatTag, backdrop)
        } catch (t: Throwable) {
            HookLog.fail("screens/calls/backdrop", t)
        }
    }
}
