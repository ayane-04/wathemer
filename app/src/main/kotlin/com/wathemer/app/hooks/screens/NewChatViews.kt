// The views the New chat options put in the contact picker: the big title, the New rows strip and the letter rail.
package com.wathemer.app.hooks.screens

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.TextUtils
import android.util.StateSet
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HeaderViewListAdapter
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListAdapter
import android.widget.ListView
import android.widget.SectionIndexer
import android.widget.TextView
import com.wathemer.app.hooks.glass.CARD_RADIUS_DP
import com.wathemer.app.hooks.glass.CHIP_ALPHA
import com.wathemer.app.hooks.glass.CHIP_ALPHA_SELECTED
import com.wathemer.app.hooks.glass.TITLE_SP
import com.wathemer.app.hooks.glass.chipRim
import com.wathemer.app.hooks.glass.chipRimWidth
import com.wathemer.app.hooks.glass.chipTint
import com.wathemer.app.hooks.glass.dp
import com.wathemer.app.hooks.glass.isNight
import com.wathemer.app.hooks.glass.primaryTextColor
import com.wathemer.app.hooks.waId
import com.wathemer.app.util.PlainLook

// ── Big title ──
/** The picker's big title: WhatsApp's own toolbar words at the top of the list, with the count under them. */
internal class PickerTitleBlock(context: Context) : FrameLayout(context) {
    private val body = LinearLayout(context)
    private val title = TextView(context)
    private val subtitle = TextView(context)

    init {
        val ink = primaryTextColor(context)
        body.orientation = LinearLayout.VERTICAL
        body.setPadding(dp(16f).toInt(), dp(8f).toInt(), dp(16f).toInt(), dp(10f).toInt())
        title.apply {
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ink)
            includeFontPadding = false
            maxLines = 1
            isAccessibilityHeading = true
            // Once autosizing is on setTextSize is ignored, so the size goes first.
            setTextSize(TypedValue.COMPLEX_UNIT_SP, TITLE_SP)
            setAutoSizeTextTypeUniformWithConfiguration(TITLE_MIN_SP, TITLE_SP.toInt(), 1, TypedValue.COMPLEX_UNIT_SP)
        }
        subtitle.apply {
            setTextColor(Color.argb(SUBTITLE_ALPHA, Color.red(ink), Color.green(ink), Color.blue(ink)))
            includeFontPadding = false
            maxLines = 1
            setTextSize(TypedValue.COMPLEX_UNIT_SP, SUBTITLE_SP)
        }
        body.addView(title, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        body.addView(
            subtitle,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(4f).toInt() },
        )
        // Closed until the first sync fills and opens it, so a screen that never syncs shows no blank band.
        body.visibility = View.GONE
        addView(body, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    /** Writes only on a change; a write asks the list for a layout. */
    fun show(titleText: CharSequence?, subtitleText: CharSequence?) {
        put(title, titleText)
        put(subtitle, subtitleText)
    }

    /** GONE inside this wrapper, so the header measures nothing while the search field is up. */
    fun collapse(on: Boolean) {
        val want = if (on) View.GONE else View.VISIBLE
        if (body.visibility != want) body.visibility = want
    }

    /** The big title itself, which the collapse reads and hides while its copy travels to the bar. */
    val titleView: TextView get() = title

    /** Where the title's box starts across this block. */
    fun titleLeft(): Int = body.left + title.left

    /** The middle of the title's line, down this block. */
    fun titleMiddle(): Float = body.top + title.top + title.height / 2f

    private fun put(tv: TextView, text: CharSequence?) {
        val next: CharSequence = text ?: ""
        if (!TextUtils.equals(tv.text, next)) tv.text = next.toString()
    }

    private companion object {
        const val TITLE_MIN_SP = 26
        const val SUBTITLE_SP = 15f
        const val SUBTITLE_ALPHA = 158
    }
}

// ── New rows as tiles or chips ──
/** One strip holding a tile or chip per New row; each click is a click on WhatsApp's own hidden row; [plain] is glass off, where each item fills itself. */
internal class PickerRowsStrip(context: Context, val chips: Boolean, private val plain: Boolean) : HorizontalScrollView(context) {

    /** A tile or chip, its own label, the stock label it mirrors and the stock row it stands for. */
    class Item(val view: View, val text: TextView, val source: TextView, val row: View)

    /** The row's own end button (New contact's QR scan), as a second tap target on its tile or chip. */
    class Extra(val glyph: Drawable?, val button: View)

    val items = ArrayList<Item>(6)
    private val track = LinearLayout(context)
    private val gapPx = dp(if (chips) CHIP_GAP_DP else TILE_GAP_DP).toInt()

    private val night = isNight(this)

    /** White on the glass; with glass off the text colour, which reads on either page. */
    private val glyphInk = if (plain) primaryTextColor(context) else Color.WHITE

    /** Pixels the glyph's longest side takes in this strip. */
    val glyphPx: Int get() = dp(if (chips) CHIP_GLYPH_DP else TILE_GLYPH_DP).toInt()

    init {
        isHorizontalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        clipToPadding = false
        // The padding is the card inset and the gap above and below, so the glass sits where the cards do.
        setPadding(dp(CARD_SIDE_DP).toInt(), dp(EDGE_DP).toInt(), dp(CARD_SIDE_DP).toInt(), dp(EDGE_DP).toInt())
        track.orientation = LinearLayout.HORIZONTAL
        addView(track, LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    fun addItem(source: TextView, glyph: Drawable?, row: View, extra: Extra?) {
        val label = source.text?.toString().orEmpty()
        val built = if (chips) chip(label, glyph, extra) else tile(label, glyph, extra)
        built.view.setOnClickListener { row.performClick() }
        val lp = if (chips) {
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(CHIP_HEIGHT_DP).toInt())
        } else {
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        if (items.isNotEmpty()) lp.marginStart = gapPx
        track.addView(built.view, lp)
        items.add(Item(built.view, built.text, source, row))
    }

    /** Keeps the stock rows hidden and the labels as WhatsApp binds them; runs from the picker's layout pass. */
    fun upkeep() {
        for (i in 0 until items.size) {
            val item = items[i]
            if (item.row.visibility != View.GONE) item.row.visibility = View.GONE
            val lp = item.row.layoutParams
            if (lp == null || lp.height != 0) item.row.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0)
            val label = item.source.text
            if (!TextUtils.equals(item.text.text, label)) {
                item.text.text = label?.toString().orEmpty()
                item.view.contentDescription = item.text.text
            }
        }
    }

    /** Item [i]'s box on screen into [out] from [o], as left, top, right, bottom; false while it shows nothing. */
    fun box(i: Int, out: FloatArray, o: Int, at: IntArray): Boolean {
        val v = items[i].view
        if (v.width <= 0 || v.height <= 0 || !v.isShown) return false
        v.getLocationOnScreen(at)
        out[o] = at[0].toFloat()
        out[o + 1] = at[1].toFloat()
        out[o + 2] = (at[0] + v.width).toFloat()
        out[o + 3] = (at[1] + v.height).toFloat()
        return true
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        if (!chips && items.isNotEmpty()) {
            val avail = MeasureSpec.getSize(widthSpec) - paddingLeft - paddingRight
            val per = minOf(items.size, TILES_PER_ROW)
            val w = if (avail > 0) (avail - gapPx * (per - 1)) / per else 0
            // Written before the children measure, so the same pass lays them out at this width.
            if (w > 0) for (i in 0 until items.size) {
                val lp = items[i].view.layoutParams
                if (lp != null && lp.width != w) lp.width = w
            }
        }
        super.onMeasure(widthSpec, heightSpec)
    }

    private class Built(val view: View, val text: TextView)

    private fun tile(label: String, glyph: Drawable?, extra: Extra?): Built {
        val view = FrameLayout(context)
        // A floor, not a size: a larger font grows the row, and every tile in it grows with it.
        view.minimumHeight = dp(TILE_HEIGHT_DP).toInt()
        view.background = pressFill(dp(CARD_RADIUS_DP))
        val body = LinearLayout(context)
        body.orientation = LinearLayout.VERTICAL
        body.gravity = Gravity.CENTER_HORIZONTAL
        body.setPadding(dp(6f).toInt(), dp(14f).toInt(), dp(6f).toInt(), dp(6f).toInt())
        val glyphBox = dp(TILE_GLYPH_DP).toInt()
        body.addView(icon(glyph), LinearLayout.LayoutParams(glyphBox, glyphBox))
        val text = makeLabel(label, TILE_TEXT_SP)
        text.gravity = Gravity.CENTER
        text.maxLines = 2
        body.addView(
            text,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(8f).toInt() },
        )
        view.addView(body, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        if (extra != null) {
            val side = dp(BADGE_DP).toInt()
            view.addView(
                badge(extra),
                FrameLayout.LayoutParams(side, side, Gravity.TOP or Gravity.END)
                    .apply { topMargin = dp(6f).toInt(); marginEnd = dp(6f).toInt() },
            )
        }
        return arm(view, text)
    }

    private fun chip(label: String, glyph: Drawable?, extra: Extra?): Built {
        val view = LinearLayout(context)
        view.orientation = LinearLayout.HORIZONTAL
        view.gravity = Gravity.CENTER_VERTICAL
        view.setPaddingRelative(dp(10f).toInt(), 0, dp(12f).toInt(), 0)
        view.background = pressFill(dp(CHIP_HEIGHT_DP) / 2f)
        val glyphBox = dp(CHIP_GLYPH_DP).toInt()
        view.addView(icon(glyph), LinearLayout.LayoutParams(glyphBox, glyphBox))
        val text = makeLabel(label, CHIP_TEXT_SP)
        text.maxLines = 1
        view.addView(
            text,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { marginStart = dp(6f).toInt() },
        )
        if (extra != null) {
            val side = dp(BADGE_DP).toInt()
            view.addView(badge(extra), LinearLayout.LayoutParams(side, side).apply { marginStart = dp(8f).toInt() })
        }
        return arm(view, text)
    }

    private fun badge(extra: Extra): ImageView {
        val b = ImageView(context)
        b.scaleType = ImageView.ScaleType.FIT_CENTER
        b.imageTintList = ColorStateList.valueOf(glyphInk)
        b.setImageDrawable(extra.glyph)
        val pad = dp((BADGE_DP - BADGE_GLYPH_DP) / 2f).toInt()
        b.setPadding(pad, pad, pad, pad)
        val disc = GradientDrawable()
        disc.shape = GradientDrawable.OVAL
        // A step above the tile it sits on, so the disc still reads without glass.
        disc.setColor(if (plain) PlainLook.pressed(night) else chipTint(this, CHIP_ALPHA))
        b.background = disc
        b.isClickable = true
        b.isSoundEffectsEnabled = false
        b.contentDescription = extra.button.contentDescription
        b.setOnClickListener { extra.button.performClick() }
        return b
    }

    private fun icon(glyph: Drawable?): ImageView {
        val iv = ImageView(context)
        iv.scaleType = ImageView.ScaleType.FIT_CENTER
        iv.imageTintList = ColorStateList.valueOf(glyphInk)
        iv.setImageDrawable(glyph)
        iv.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        return iv
    }

    private fun makeLabel(text: String, sp: Float): TextView {
        val tv = TextView(context)
        tv.text = text
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        tv.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        tv.setTextColor(primaryTextColor(context))
        tv.includeFontPadding = false
        tv.ellipsize = TextUtils.TruncateAt.END
        return tv
    }

    /** A control that answers a tap with the row's own click and no sound of its own. */
    private fun arm(view: View, text: TextView): Built {
        view.isClickable = true
        view.isSoundEffectsEnabled = false
        view.contentDescription = text.text
        view.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        return Built(view, text)
    }

    /** The lift under a finger: a plain state fill, no ripple; with glass off the item also rests on a fill of its own. */
    private fun pressFill(radius: Float): Drawable {
        val pressed = GradientDrawable()
        pressed.setColor(if (plain) PlainLook.pressed(night) else chipTint(this, CHIP_ALPHA_SELECTED))
        pressed.cornerRadius = radius
        val list = StateListDrawable()
        list.addState(intArrayOf(android.R.attr.state_pressed), pressed)
        list.addState(StateSet.WILD_CARD, if (plain) restFill(radius) else ColorDrawable(Color.TRANSPARENT))
        return list
    }

    private fun restFill(radius: Float): Drawable {
        val rest = GradientDrawable()
        rest.setColor(PlainLook.lift(night))
        rest.cornerRadius = radius
        return rest
    }

    private companion object {
        const val TILES_PER_ROW = 4
        const val TILE_HEIGHT_DP = 84f
        const val TILE_GAP_DP = 8f
        const val TILE_GLYPH_DP = 24f
        const val TILE_TEXT_SP = 12.5f
        const val CHIP_HEIGHT_DP = 40f
        const val CHIP_GAP_DP = 8f
        const val CHIP_GLYPH_DP = 18f
        const val CHIP_TEXT_SP = 13.5f
        const val BADGE_DP = 28f
        const val BADGE_GLYPH_DP = 16f
        const val CARD_SIDE_DP = 6f
        const val EDGE_DP = 6f
    }
}

// ── Letter rail ──
/** An A to Z rail on the list's end edge, read from the adapter's SectionIndexer, with a large letter while it is dragged; [plain] is glass off. */
internal class PickerLetterRail(context: Context, private val list: ListView, private val plain: Boolean) : View(context) {
    private val d = resources.displayMetrics.density
    private val letterPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bubbleText = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()

    // Without glass: set when the mode is known, never from a draw, since every colour set is a hooked call.
    private val stripFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stripEdge = Paint(Paint.ANTI_ALIAS_FLAG)
    private val spot = Paint(Paint.ANTI_ALIAS_FLAG)

    private var labels = arrayOfNulls<String>(0)
    private var sectionAt = IntArray(0)
    private var displayOf = IntArray(0)
    private var count = 0
    private var seenAdapter: Any? = null
    private var seenCount = -1
    private var active = -1
    private var dragging = false
    private var lastFirst = -1
    private var stripTop = 0f
    private var stripBottom = 0f
    private var pitch = 0f
    private var buttonsId = 0
    private val onScreen = IntArray(2)
    private var ink = primaryTextColor(context)

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        letterPaint.typeface = Typeface.DEFAULT_BOLD
        letterPaint.textAlign = Paint.Align.CENTER
        bubbleText.typeface = Typeface.DEFAULT_BOLD
        bubbleText.textAlign = Paint.Align.CENTER
        bubbleText.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, BUBBLE_TEXT_SP, resources.displayMetrics)
        line.style = Paint.Style.STROKE
        stripEdge.style = Paint.Style.STROKE
        stripEdge.strokeWidth = d
        if (plain) plainColours()
    }

    private fun plainColours() {
        val night = isNight(this)
        stripFill.color = PlainLook.lift(night)
        stripEdge.color = PlainLook.rim(night)
        spot.color = PlainLook.pressed(night)
    }

    /** True when the adapter has enough letters to be worth a rail; reads them again only when the row count moved. */
    fun refresh(): Boolean {
        val adapter = list.adapter
        val inner = innerOf(adapter)
        val indexer = inner as? SectionIndexer
        if (inner == null || indexer == null) return clear()
        val rows = inner.count
        if (inner === seenAdapter && rows == seenCount) return count >= MIN_LETTERS
        seenAdapter = inner
        seenCount = rows
        val raw = runCatching { indexer.sections }.getOrNull() ?: return clear()
        val shown = ArrayList<String>(raw.size)
        val at = ArrayList<Int>(raw.size)
        val back = IntArray(raw.size) { -1 }
        for (i in raw.indices) {
            val s = raw[i]?.toString()?.trim().orEmpty()
            // A blank section is the rows past the letters; it has no key to show.
            if (s.isEmpty()) continue
            back[i] = shown.size
            shown.add(if (s.length > 2) s.substring(0, 2) else s)
            at.add(i)
        }
        labels = arrayOfNulls(shown.size)
        for (i in 0 until shown.size) labels[i] = shown[i]
        sectionAt = IntArray(at.size) { at[it] }
        displayOf = back
        count = shown.size
        active = -1
        lastFirst = -1
        layoutStrip()
        invalidate()
        return count >= MIN_LETTERS
    }

    /** Follows the list while it scrolls: highlights the letter of the first row on screen. */
    fun follow() {
        if (dragging || count == 0 || visibility != VISIBLE) return
        var first = list.firstVisiblePosition
        // Rows run behind the header, so the first on screen is the first whose bottom clears the padding.
        for (i in 0 until list.childCount) {
            val row = list.getChildAt(i) ?: continue
            if (row.bottom > list.paddingTop) {
                first += i
                break
            }
        }
        if (first == lastFirst) return
        lastFirst = first
        val adapter = list.adapter ?: return
        val indexer = innerOf(adapter) as? SectionIndexer ?: return
        val headers = (adapter as? HeaderViewListAdapter)?.headersCount ?: 0
        val section = runCatching { indexer.getSectionForPosition((first - headers).coerceAtLeast(0)) }.getOrDefault(-1)
        val k = if (section >= 0 && section < displayOf.size) displayOf[section] else -1
        if (k != active) {
            active = k
            invalidate()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutStrip()
    }

    override fun onConfigurationChanged(newConfig: Configuration?) {
        super.onConfigurationChanged(newConfig)
        ink = primaryTextColor(context)
        if (plain) plainColours()
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (count == 0 || stripBottom <= stripTop || !hit(event.x, event.y)) return false
                if (overRowButtons(event.rawX.toInt(), event.rawY.toInt()) || overHeaderRow(event)) return false
                dragging = true
                // The list never sees this touch's own DOWN, which is what ends a fling, so end it here.
                list.smoothScrollBy(0, 0)
                parent?.requestDisallowInterceptTouchEvent(true)
                select(event.y)
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> if (dragging) {
                select(event.y)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (dragging) {
                dragging = false
                lastFirst = -1
                invalidate()
                return true
            }
        }
        return dragging
    }

    override fun onDraw(canvas: Canvas) {
        if (count == 0 || stripBottom <= stripTop) return
        val left = stripLeft()
        val right = left + dp(STRIP_W_DP)
        val r = dp(STRIP_W_DP) / 2f
        // A flat lift on the card behind it: the card is the glass, so this is tint and rim only.
        if (!plain) {
            fill.color = chipTint(this, CHIP_ALPHA)
            line.color = chipRim(this)
            line.strokeWidth = chipRimWidth(this)
        }
        box.set(left, stripTop, right, stripBottom)
        canvas.drawRoundRect(box, r, r, if (plain) stripFill else fill)
        canvas.drawRoundRect(box, r, r, if (plain) stripEdge else line)
        val fm = letterPaint.fontMetrics
        val cx = (left + right) / 2f
        for (i in 0 until count) {
            val cy = stripTop + dp(INNER_PAD_DP) + pitch * (i + 0.5f)
            if (i == active) {
                if (!plain) fill.color = chipTint(this, CHIP_ALPHA_SELECTED)
                canvas.drawCircle(cx, cy, dp(STRIP_W_DP) / 2f - d, if (plain) spot else fill)
            }
            letterPaint.color = if (i == active) ink else Color.argb(INACTIVE_ALPHA, Color.red(ink), Color.green(ink), Color.blue(ink))
            canvas.drawText(labels[i] ?: "", cx, cy - (fm.ascent + fm.descent) / 2f, letterPaint)
        }
        if (dragging && active in 0 until count) drawBubble(canvas, left)
    }

    private fun drawBubble(canvas: Canvas, stripLeft: Float) {
        val size = dp(BUBBLE_DP)
        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        val cy = stripTop + dp(INNER_PAD_DP) + pitch * (active + 0.5f)
        val edge = if (rtl) stripLeft + dp(STRIP_W_DP) + dp(BUBBLE_GAP_DP) else stripLeft - dp(BUBBLE_GAP_DP) - size
        val top = (cy - size / 2f).coerceIn(dp(8f), (height - size - dp(8f)).coerceAtLeast(dp(8f)))
        box.set(edge, top, edge + size, top + size)
        // Over the rows, so it is its own surface: a stamp of the wallpaper would sit under their text.
        fill.color = if (isNight(this)) BUBBLE_NIGHT else BUBBLE_DAY
        if (!plain) line.color = chipRim(this)
        canvas.drawRoundRect(box, dp(BUBBLE_RADIUS_DP), dp(BUBBLE_RADIUS_DP), fill)
        canvas.drawRoundRect(box, dp(BUBBLE_RADIUS_DP), dp(BUBBLE_RADIUS_DP), if (plain) stripEdge else line)
        bubbleText.color = ink
        val fm = bubbleText.fontMetrics
        canvas.drawText(labels[active] ?: "", box.centerX(), box.centerY() - (fm.ascent + fm.descent) / 2f, bubbleText)
    }

    private fun layoutStrip() {
        if (count == 0 || height <= 0) {
            stripTop = 0f
            stripBottom = 0f
            return
        }
        val avail = height - 2f * dp(INNER_PAD_DP) - 2f * dp(EDGE_DP)
        pitch = (avail / count).coerceIn(dp(MIN_PITCH_DP), dp(MAX_PITCH_DP))
        val h = pitch * count + 2f * dp(INNER_PAD_DP)
        stripTop = (height - h) / 2f
        stripBottom = stripTop + h
        letterPaint.textSize = minOf(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, LETTER_SP, resources.displayMetrics), pitch * 0.62f)
    }

    private fun stripLeft(): Float =
        if (layoutDirection == LAYOUT_DIRECTION_RTL) dp(END_GAP_DP) else width - dp(END_GAP_DP) - dp(STRIP_W_DP)

    private fun hit(x: Float, y: Float): Boolean {
        val left = stripLeft() - dp(SLOP_DP)
        val right = stripLeft() + dp(STRIP_W_DP) + dp(SLOP_DP)
        return x in left..right && y >= stripTop - dp(SLOP_DP) && y <= stripBottom + dp(SLOP_DP)
    }

    /** A row's end buttons (Invite) keep their tap: the rail sits over the end edge of the rows. */
    private fun overRowButtons(rawX: Int, rawY: Int): Boolean {
        if (buttonsId == 0) buttonsId = resources.waId("buttons", context.packageName)
        if (buttonsId == 0) return false
        for (i in 0 until list.childCount) {
            val b = list.getChildAt(i)?.findViewById<View>(buttonsId) ?: continue
            if (!b.isShown || b.width <= 0) continue
            b.getLocationOnScreen(onScreen)
            if (rawX >= onScreen[0] && rawX < onScreen[0] + b.width && rawY >= onScreen[1] && rawY < onScreen[1] + b.height) return true
        }
        return false
    }

    /** A finger over a header row (the title, the New rows) keeps its tap: the strip of letters can reach into them. */
    private fun overHeaderRow(event: MotionEvent): Boolean {
        val headers = (list.adapter as? HeaderViewListAdapter)?.headersCount ?: return false
        if (headers == 0) return false
        val at = list.pointToPosition((event.x + left - list.left).toInt(), (event.y + top - list.top).toInt())
        return at in 0 until headers
    }

    private fun select(y: Float) {
        if (count == 0) return
        val k = ((y - stripTop - dp(INNER_PAD_DP)) / pitch).toInt().coerceIn(0, count - 1)
        if (k == active) return
        active = k
        jump(k)
        invalidate()
    }

    private fun jump(k: Int) {
        val adapter = list.adapter ?: return
        val indexer = innerOf(adapter) as? SectionIndexer ?: return
        val headers = (adapter as? HeaderViewListAdapter)?.headersCount ?: 0
        val at = runCatching { indexer.getPositionForSection(sectionAt[k]) }.getOrDefault(-1)
        if (at >= 0) list.setSelectionFromTop(at + headers, 0)
    }

    private fun clear(): Boolean {
        if (count != 0) {
            count = 0
            labels = arrayOfNulls(0)
            invalidate()
        }
        dragging = false
        seenAdapter = null
        seenCount = -1
        return false
    }

    private fun innerOf(adapter: ListAdapter?): ListAdapter? =
        if (adapter is HeaderViewListAdapter) adapter.wrappedAdapter else adapter

    private fun dp(v: Float): Float = v * d

    private companion object {
        const val MIN_LETTERS = 4
        const val STRIP_W_DP = 20f
        const val END_GAP_DP = 10f
        const val INNER_PAD_DP = 6f
        const val EDGE_DP = 8f
        const val SLOP_DP = 8f
        const val MIN_PITCH_DP = 8f
        const val MAX_PITCH_DP = 20f
        const val LETTER_SP = 11f
        const val INACTIVE_ALPHA = 178
        const val BUBBLE_DP = 64f
        const val BUBBLE_GAP_DP = 10f
        const val BUBBLE_RADIUS_DP = 22f
        const val BUBBLE_TEXT_SP = 34f
        const val BUBBLE_NIGHT = 0xEE24262B.toInt()
        const val BUBBLE_DAY = 0xEEF4F5F7.toInt()
    }
}
