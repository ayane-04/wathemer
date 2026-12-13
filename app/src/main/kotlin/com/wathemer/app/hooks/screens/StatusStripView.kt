// The status strip's views: ringed circles or small cards in a sideways row, one drawn view per contact.
package com.wathemer.app.hooks.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import com.wathemer.app.glass.GlassView
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.glass.CARD_RADIUS_DP
import com.wathemer.app.hooks.glass.CHIP_ALPHA
import com.wathemer.app.hooks.glass.chipTint
import com.wathemer.app.hooks.glass.frost
import com.wathemer.app.hooks.glass.isNight
import com.wathemer.app.hooks.glass.newCardGlass
import com.wathemer.app.hooks.glass.primaryTextColor
import com.wathemer.app.util.ChatsPlain
import kotlin.math.ceil
import kotlin.math.min

private var drawBroken = false

/** One circle or card of the strip: ring, photo, name and the add badge are drawn here, so a row costs one view per contact. */
internal class StatusCellView(context: Context, private val card: Boolean) : View(context), PhotoSink {

    private val d = resources.displayMetrics.density
    private val circle = (if (card) 52f else 58f) * d
    private val top = if (card) 13f * d else 0f
    private val nameGap = (if (card) 8f else 6f) * d
    private val art = AvatarArt.of(this, 2.5f * d, 2.5f * d)
    private val state = AvatarState()
    private val night = isNight(this)
    private val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (night) 0xCC141417.toInt() else 0xCCFEFEFE.toInt() }
    private val disc = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = UNSEEN_RING }
    private val plus = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * d
        strokeCap = Paint.Cap.ROUND
        color = INK_WHITE
    }
    private val namePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, if (card) 12.5f else 12f, resources.displayMetrics)
    }
    private val inkText = primaryTextColor(context)
    private val metrics = namePaint.fontMetrics
    private var label: CharSequence = ""

    val cellW = ((if (card) 78f else 70f) * d).toInt()
    val cellH = if (card) (100f * d).toInt() else ceil(circle + nameGap + (metrics.descent - metrics.ascent)).toInt()

    init {
        isClickable = true
        // Without glass the card is a plain lift of whatever it sits on, in the frost's shape.
        if (card && !ScreenOpts.glass) {
            background = GradientDrawable().apply {
                cornerRadius = 20f * d
                setColor(ChatsPlain.card(night))
            }
        }
    }

    /** A contact's circle; the name is cut to the cell once here, never per frame. */
    fun bind(entry: StatusEntry) {
        state.setContact(entry)
        state.setBitmap(StatusPhotos.get(context, entry.photoKey, this))
        setName(entry.name)
        contentDescription = entry.name
    }

    /** This account's own circle: its photo, a ring when a status is up, and the add badge. */
    fun bindMine(name: String, total: Int, unseen: Int) {
        state.setMine(total, unseen)
        state.setBitmap(StatusPhotos.get(context, StatusPhotos.MINE, this))
        setName(name)
        contentDescription = name
    }

    /** Asks again for a photo that was missing, since WhatsApp may have fetched it meanwhile. */
    fun refreshPhoto() {
        val key = state.key ?: return
        if (state.bitmap != null) return
        state.setBitmap(StatusPhotos.get(context, key, this))
        if (state.bitmap != null) invalidate()
    }

    override fun onPhoto(key: String, bitmap: Bitmap) {
        if (key != state.key) return
        state.setBitmap(bitmap)
        invalidate()
    }

    private fun setName(name: String) {
        label = TextUtils.ellipsize(name, namePaint, (cellW - 2f * d).coerceAtLeast(1f), TextUtils.TruncateAt.END)
        val quiet = state.unseen == 0 && !state.mine
        namePaint.color = (inkText and 0x00FFFFFF) or ((if (quiet) 0x8C else 0xE0) shl 24)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(cellW, cellH)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        // Tint over the glass behind, as the chips are; the tint is fixed so no contact name reads as a selected chip.
        if (card && ScreenOpts.glass && w > 0 && h > 0) {
            runCatching { frost(this, tintOverride = chipTint(this, CHIP_ALPHA), allowSquare = true, ignorePadding = true, radiusOverride = 20f * d) }
        }
    }

    override fun setPressed(pressed: Boolean) {
        super.setPressed(pressed)
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        if (drawBroken) return
        val base = c.saveCount
        try {
            val cx = width / 2f
            val cy = top + circle / 2f
            c.save()
            if (isPressed) c.scale(0.94f, 0.94f, cx, cy)
            art.draw(c, cx, cy, circle, state)
            if (state.mine) drawBadge(c, cx + circle / 2f - 8f * d, cy + circle / 2f - 8f * d)
            c.restoreToCount(base)
            c.drawText(label, 0, label.length, cx, top + circle + nameGap - metrics.ascent, namePaint)
        } catch (t: Throwable) {
            // Latched for every cell: a draw that throws takes WhatsApp's UI thread down with it.
            c.restoreToCount(base)
            drawBroken = true
            HookLog.fail("screens/statusStrip", t)
        }
    }

    /** The add badge: the accent disc with a plus, ringed in a dark or light halo so it reads against the photo and the ring. */
    private fun drawBadge(c: Canvas, bx: Float, by: Float) {
        c.drawCircle(bx, by, 11f * d, halo)
        c.drawCircle(bx, by, 8.5f * d, disc)
        val a = 4.5f * d
        c.drawLine(bx - a, by, bx + a, by, plus)
        c.drawLine(bx, by - a, bx, by + a, plus)
    }
}

/** The strip as the Chats page holds it: a sideways row of cells, on its own glass pill when it stands above the card. */
internal class StatusStripView(context: Context, private val cards: Boolean, val above: Boolean) :
    FrameLayout(context), StatusListener {

    private val d = resources.displayMetrics.density
    private val scroll = HorizontalScrollView(context)
    private val row = LinearLayout(context)
    private var pane: GlassView? = null
    private val clip = PillClip()
    private var signature: String? = null

    /** The strip's own height: the cells plus the air above and below them. */
    val heightPx: Int

    init {
        val padTop = (if (above) 12f else 8f) * d
        val padBottom = (if (above) 10f else 6f) * d
        val cellH = StatusCellView(context, cards).cellH
        heightPx = (padTop + cellH + padBottom).toInt()
        scroll.apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = OVER_SCROLL_NEVER
            clipToPadding = false
            setPadding((10f * d).toInt(), padTop.toInt(), (10f * d).toInt(), padBottom.toInt())
        }
        row.orientation = LinearLayout.HORIZONTAL
        scroll.addView(row, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT))
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        try {
            bindSnapshot(StatusFeed.current)
        } catch (t: Throwable) {
            failed(t)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        try {
            if (above && pane == null) addPane()
            StatusFeed.add(this)
            bindSnapshot(StatusFeed.current)
        } catch (t: Throwable) {
            failed(t)
        }
    }

    override fun onDetachedFromWindow() {
        StatusFeed.remove(this)
        super.onDetachedFromWindow()
    }

    override fun onStatus(snapshot: StatusSnapshot) {
        try {
            bindSnapshot(snapshot)
        } catch (t: Throwable) {
            failed(t)
        }
    }

    /** A throw here would be WhatsApp's: the strip stops drawing and the ledger says why. */
    private fun failed(t: Throwable) {
        if (drawBroken) return
        drawBroken = true
        HookLog.fail("screens/statusStrip", t)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (above) shape(h)
    }

    /** The pill's corners, for the glass and for the row's clip, so a circle scrolling out is cut by the pill and not by a straight edge. */
    private fun shape(h: Int) {
        val r = min(CARD_RADIUS_DP * d, h / 2f)
        pane?.params?.cornerRadius = r
        if (clip.radius != r) {
            clip.radius = r
            scroll.invalidateOutline()
        }
    }

    /** The pill is the card's own recipe on a slimmer shape; it needs the window's wallpaper, so it waits for attach. */
    private fun addPane() {
        val glass = newCardGlass(this)
        // A pager neighbour sits a screen away, so its pill captures nothing.
        glass.skipOffscreen = true
        addView(glass, 0, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        pane = glass
        scroll.outlineProvider = clip
        scroll.clipToOutline = true
        shape(height)
    }

    /** A rounded rectangle the row is clipped to; its radius is written only when it changes. */
    private class PillClip : android.view.ViewOutlineProvider() {
        var radius = -1f

        override fun getOutline(view: View, outline: android.graphics.Outline) {
            outline.setRoundRect(0, 0, view.width, view.height, radius.coerceAtLeast(0f))
        }
    }

    /** Rebuilds the cells only when what they show changed, as the view model resends unchanged states. */
    private fun bindSnapshot(s: StatusSnapshot?) {
        val word = StatusOnChats.mineLabel()
        val sig = (s?.signature ?: "") + "|" + word
        if (sig == signature) {
            for (i in 0 until row.childCount) (row.getChildAt(i) as? StatusCellView)?.refreshPhoto()
            return
        }
        signature = sig
        row.removeAllViews()
        val gap = (2f * d).toInt()
        val mine = StatusCellView(context, cards)
        mine.bindMine(word, s?.mineTotal ?: 0, s?.mineUnseen ?: 0)
        mine.setOnClickListener { StatusOnChats.openMine(it) }
        row.addView(mine, LinearLayout.LayoutParams(mine.cellW, mine.cellH).apply { rightMargin = gap })
        for (e in s?.contacts.orEmpty()) {
            val cell = StatusCellView(context, cards)
            cell.bind(e)
            cell.setOnClickListener { StatusOnChats.openStatus(it, e.key) }
            row.addView(cell, LinearLayout.LayoutParams(cell.cellW, cell.cellH).apply { rightMargin = gap })
        }
    }
}
