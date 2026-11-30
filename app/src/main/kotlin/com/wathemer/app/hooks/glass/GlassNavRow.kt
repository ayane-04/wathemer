// iOS style's tab row on the bar's own glass: the pill re-toning it, the lens's light and hole, and WhatsApp's tabs drawn vibrant.
// WhatsApp's own icons and labels are hidden only while the bar's pass drew them last frame; badges, photos and logos stay WhatsApp's.
package com.wathemer.app.hooks.glass

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.drawable.Animatable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.ImageView
import android.widget.TextView
import com.wathemer.app.glass.GlassView
import com.wathemer.app.glass.IosRow
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.waId
import java.lang.ref.WeakReference
import java.util.WeakHashMap

internal object GlassNavRow {

    private var paneRef: WeakReference<GlassView>? = null
    private var observer: ViewTreeObserver? = null
    private var iconId = 0
    private var labelsId = 0

    /** The droplet's pill as it last placed it, in screen pixels. */
    private val pillScreen = RectF()
    private var pillValid = false

    private var glyphs: Bitmap? = null
    private var glyphsVersion = 0
    private var signature = 0L

    /** The selected tab's cell in the pane's pixels, at rest; far away when none is selected. */
    private val selCell = RectF(FAR, FAR, FAR, FAR)

    // An unselected tab's colours and the selected tab's label line, for the selected tab while a lens is up.
    private var restIcon = 0
    private var restLabel = 0
    private var labelTop = FAR
    private val cellBox = Rect()

    private val items = ArrayList<View>()
    private val at = IntArray(2)
    private val originAt = IntArray(2)
    private val mapped = RectF()

    // WhatsApp's own icon views hidden here, with their own image alpha, and the label groups.
    private val hiddenIcons = WeakHashMap<ImageView, Int>()
    private val hiddenLabels = WeakHashMap<View, Boolean>()

    /** Every channel to nothing: the label group still lays out and records, and draws nothing. */
    private val hideEffect: RenderEffect by lazy { RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(FloatArray(20))) }

    private var armed = false

    /** Puts the row on the bar's pane and starts watching WhatsApp's tabs; idempotent per pane. */
    fun attach(pane: GlassView) {
        if (!IOS_STYLE) return
        if (paneRef?.get() === pane) return
        detachFrom(paneRef?.get())
        paneRef = WeakReference(pane)
        val pkg = pane.context.packageName
        iconId = pane.resources.waId("navigation_bar_item_icon_view", pkg)
        labelsId = pane.resources.waId("navigation_bar_item_labels_group", pkg)
        signature = 0L
        glyphs = null
        pillValid = false
        pane.iosRow = { row -> fill(pane, row) }
        val vto = pane.viewTreeObserver
        vto.addOnPreDrawListener(preDraw)
        observer = vto
        pane.addOnAttachStateChangeListener(detachWatch)
        if (!armed) {
            armed = true
            HookLog.arm("glass/navRow")
        }
    }

    private val detachWatch = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) {}

        override fun onViewDetachedFromWindow(v: View) {
            val pane = paneRef?.get()
            if (pane === v) detachFrom(pane)
        }
    }

    private fun detachFrom(pane: GlassView?) {
        showAll()
        // The old tabs and their picture would keep the closed screen alive.
        items.clear()
        glyphs = null
        observer?.let { if (it.isAlive) it.removeOnPreDrawListener(preDraw) }
        observer = null
        pane?.iosRow = null
        pane?.removeOnAttachStateChangeListener(detachWatch)
        if (paneRef?.get() === pane) paneRef = null
    }

    /** The droplet's pill, in screen pixels; the pane redraws when it moves. */
    fun pill(l: Float, t: Float, r: Float, b: Float) {
        if (pillValid && pillScreen.left == l && pillScreen.top == t && pillScreen.right == r && pillScreen.bottom == b) return
        pillScreen.set(l, t, r, b)
        pillValid = true
        paneRef?.get()?.noteActivity()
    }

    /** True while the bar's glass draws the pill, so the droplet leaves its flat one out. */
    val drawsPill: Boolean get() = paneRef?.get()?.iosRowDrawn == true

    /** Draws [dr] as WhatsApp would even while its own icon is hidden here: the alpha is lifted for the draw, with no invalidate. */
    fun drawIcon(icon: ImageView, dr: Drawable, c: Canvas) {
        val own = hiddenIcons[icon]
        if (own == null) {
            dr.draw(c)
            return
        }
        // A vector's alpha reaches the render thread only when the frame syncs, after the lift is undone, so a recorded draw takes a picture.
        if (c.isHardwareAccelerated && dr.current !is BitmapDrawable) {
            liftedPicture(dr, own)?.let { c.drawBitmap(it, null, dr.bounds, picturePaint) }
            return
        }
        lifted(dr, own) { dr.draw(c) }
    }

    private inline fun lifted(dr: Drawable, own: Int, draw: () -> Unit) {
        val cb = dr.callback
        dr.callback = null
        val a = dr.alpha
        dr.alpha = own
        try {
            draw()
        } finally {
            dr.alpha = a
            dr.callback = cb
        }
    }

    /** One software picture per icon state, at twice its size so the lens's magnifying stays sharp; a running animation redraws each time. */
    private val pictures = WeakHashMap<Drawable, Bitmap>()

    private val picturePaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    private fun liftedPicture(dr: Drawable, own: Int): Bitmap? {
        val b = dr.bounds
        if (b.width() <= 0 || b.height() <= 0) return null
        val key = dr.current
        val w = b.width() * PICTURE_SCALE
        val h = b.height() * PICTURE_SCALE
        val cached = pictures[key]?.takeIf { it.width == w && it.height == h && !it.isRecycled }
        if (cached != null && (key as? Animatable)?.isRunning != true) return cached
        val bmp = cached ?: runCatching { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }.getOrNull() ?: return null
        bmp.eraseColor(0)
        val pc = Canvas(bmp)
        pc.scale(PICTURE_SCALE.toFloat(), PICTURE_SCALE.toFloat())
        pc.translate(-b.left.toFloat(), -b.top.toFloat())
        lifted(dr, own) { dr.draw(pc) }
        pictures[key] = bmp
        return bmp
    }

    // ── Each frame ─────────────────────────────────────────────────────────────────────
    private val preDraw = ViewTreeObserver.OnPreDrawListener {
        // Guarded whole: it walks and draws WhatsApp's own views, and an escape here takes the frame down.
        if (!broken) {
            try {
                refresh()
            } catch (t: Throwable) {
                // Latched: the row stops for this process and WhatsApp's own row comes back.
                broken = true
                glyphs = null
                showAll()
                Log.w(LOG_TAG, "tab row refresh threw, WhatsApp's own row kept", t)
                HookLog.fail("glass/navRow", t)
            }
        }
        true
    }

    private var broken = false

    private fun refresh() {
        val pane = paneRef?.get() ?: return
        val bar = navBarRef?.get() as? ViewGroup
        if (!IOS_STYLE || bar == null || !pane.isAttachedToWindow || !bar.isAttachedToWindow || pane.width <= 0) {
            showAll()
            return
        }
        collectItems(bar)
        if (items.isEmpty()) {
            showAll()
            return
        }
        val parent = pane.parent as? View ?: return
        parent.getLocationOnScreen(originAt)
        val ox = originAt[0] + pane.left - parent.scrollX
        val oy = originAt[1] + pane.top - parent.scrollY
        val sig = signatureOf(pane, bar, ox, oy)
        if (sig != signature || glyphs == null) {
            signature = sig
            render(pane, bar, ox, oy)
            pane.noteActivity()
        }
        // Hidden only once the bar's pass has drawn the glyphs: a pass that fails leaves WhatsApp's own row in place.
        if (pane.iosGlyphsDrawn) hideAll() else showAll()
    }

    /** The bar's tabs, from its menu view, in their laid-out order. */
    private fun collectItems(bar: ViewGroup) {
        items.clear()
        for (i in 0 until bar.childCount) {
            val menu = bar.getChildAt(i) as? ViewGroup ?: continue
            for (j in 0 until menu.childCount) {
                val item = menu.getChildAt(j) as? ViewGroup ?: continue
                if (item.visibility != View.VISIBLE || item.width <= 0) continue
                if (item.findViewById<View>(iconId) == null) continue
                items.add(item)
            }
            if (items.isNotEmpty()) break
        }
        items.sortBy { it.left }
    }

    /** Everything that changes what the glyphs look like or where they sit; any change redraws them. */
    private fun signatureOf(pane: View, bar: View, ox: Int, oy: Int): Long {
        var s = 17L
        s = s * 31 + pane.width
        s = s * 31 + pane.height
        for (item in items) {
            locate(bar, item)
            s = s * 31 + (at[0] - ox)
            s = s * 31 + (at[1] - oy)
            s = s * 31 + item.width
            s = s * 31 + item.height
            s = s * 31 + (if (item.isSelected) 1 else 0)
            val icon = item.findViewById<View>(iconId) as? ImageView
            if (icon != null) {
                val dr = icon.drawable
                s = s * 31 + System.identityHashCode(dr)
                s = s * 31 + System.identityHashCode(dr?.current)
                s = s * 31 + (dr?.state?.contentHashCode() ?: 0)
                s = s * 31 + icon.visibility
                s = s * 31 + icon.left
                s = s * 31 + icon.top
                s = s * 31 + icon.width
                s = s * 31 + icon.height
            }
            val labels = item.findViewById<View>(labelsId) as? ViewGroup ?: continue
            s = s * 31 + labels.visibility
            s = s * 31 + labels.left
            s = s * 31 + labels.top
            for (k in 0 until labels.childCount) {
                val tv = labels.getChildAt(k) as? TextView ?: continue
                s = s * 31 + System.identityHashCode(tv.text)
                s = s * 31 + tv.text.hashCode()
                s = s * 31 + tv.currentTextColor
                s = s * 31 + java.lang.Float.floatToRawIntBits(tv.textSize)
                s = s * 31 + System.identityHashCode(tv.typeface)
                s = s * 31 + tv.visibility
                s = s * 31 + java.lang.Float.floatToRawIntBits(tv.alpha)
                s = s * 31 + java.lang.Float.floatToRawIntBits(tv.scaleX)
                s = s * 31 + java.lang.Float.floatToRawIntBits(tv.translationY)
                s = s * 31 + tv.left
                s = s * 31 + tv.top
            }
        }
        return s
    }

    /** [item]'s top left on screen as laid out, into [at]: the bar's swell moves WhatsApp's tabs, and the glyphs swell with the pane instead. */
    private fun locate(bar: View, item: View) {
        if (!GlassNavLens.restLocation(bar, item, at)) item.getLocationOnScreen(at)
    }

    /** The tabs' one-colour icons and labels in WhatsApp's own colours, at the pane's size; a fresh bitmap, so a frame in flight keeps the last. */
    private fun render(pane: GlassView, bar: View, ox: Int, oy: Int) {
        val bmp = runCatching { Bitmap.createBitmap(pane.width, pane.height, Bitmap.Config.ARGB_8888) }.getOrNull() ?: run {
            glyphs = null
            return
        }
        val c = Canvas(bmp)
        selCell.set(FAR, FAR, FAR, FAR)
        restIcon = 0
        restLabel = 0
        labelTop = FAR
        for (item in items) {
            locate(bar, item)
            val x = (at[0] - ox).toFloat()
            val y = (at[1] - oy).toFloat()
            val s = c.save()
            c.translate(x, y)
            GlassNavLens.drawItemInk(c, item as ViewGroup, tinted = true)
            c.restoreToCount(s)
            if (item.isSelected) {
                selCell.set(x, y, x + item.width, y + item.height)
                labelTop = y + labelsTopIn(item)
            } else {
                sampleRest(item)
            }
        }
        glyphs = bmp
        glyphsVersion++
    }

    /** Where [item]'s labels start below its top; its whole height when it has none. */
    private fun labelsTopIn(item: ViewGroup): Float {
        val labels = item.findViewById<View>(labelsId) ?: return item.height.toFloat()
        cellBox.set(0, 0, labels.width, labels.height)
        return if (item.offsetDescendantRect(labels, cellBox)) cellBox.top.toFloat() else item.height.toFloat()
    }

    /** An unselected tab's icon and label colours, the first readable of each. */
    private fun sampleRest(item: View) {
        if (restIcon == 0) {
            val icon = item.findViewById<View>(iconId) as? ImageView
            val dr = icon?.drawable
            if (icon != null && dr != null) restIcon = GlassNavLens.oneColourOf(icon, dr) ?: 0
        }
        if (restLabel == 0) {
            val labels = item.findViewById<View>(labelsId) as? ViewGroup ?: return
            for (k in 0 until labels.childCount) {
                val tv = labels.getChildAt(k) as? TextView ?: continue
                if (tv.visibility == View.VISIBLE) {
                    restLabel = tv.currentTextColor
                    return
                }
            }
        }
    }

    /** The row for this draw, in the pane's own pixels; screen positions go through its swell, the glyphs' cells do not. */
    private fun fill(pane: GlassView, row: IosRow): Boolean {
        if (!IOS_STYLE || pane.width <= 0) return false
        val parent = pane.parent as? View ?: return false
        parent.getLocationOnScreen(originAt)
        val ox = (originAt[0] + pane.left - parent.scrollX).toFloat()
        val oy = (originAt[1] + pane.top - parent.scrollY).toFloat()
        row.light = GlassNavLens.barLight
        row.glowX = paneX(pane, ox, GlassNavLens.glowX)
        row.glowY = paneY(pane, oy, GlassNavLens.glowY)
        row.glowOpacity = GlassNavLens.glowOpacity
        row.holeShown = GlassNavLens.holeShown
        if (row.holeShown) mapRect(pane, ox, oy, GlassNavLens.hole, row.hole)
        if (pillValid) {
            mapRect(pane, ox, oy, pillScreen, row.pill)
            row.pillAmount = GlassNavLens.pillAmount
        } else {
            row.pillAmount = 0f
        }
        row.selected.set(selCell)
        // Gated as the hole is, never on the press alone, whose settling spring crosses zero and would flicker the tint.
        row.parked = GlassNavLens.holeShown
        row.restIcon = restIcon
        row.restLabel = restLabel
        row.labelTop = labelTop
        row.glyphs = glyphs
        row.glyphsVersion = glyphsVersion
        return true
    }

    /** A screen x into the pane's own pixels, through its swell: scaled about its pivot and shifted sideways. */
    private fun paneX(pane: View, ox: Float, sx: Float): Float =
        pane.pivotX + (sx - ox - pane.pivotX - pane.translationX) / pane.scaleX

    private fun paneY(pane: View, oy: Float, sy: Float): Float =
        pane.pivotY + (sy - oy - pane.pivotY - pane.translationY) / pane.scaleY

    private fun mapRect(pane: View, ox: Float, oy: Float, src: RectF, out: RectF) {
        mapped.set(paneX(pane, ox, src.left), paneY(pane, oy, src.top), paneX(pane, ox, src.right), paneY(pane, oy, src.bottom))
        out.set(mapped)
    }

    // ── WhatsApp's own row ─────────────────────────────────────────────────────────────
    /** Hides what the pass draws instead: one-colour icons by their image alpha, label groups by an empty effect; photos stay. */
    private fun hideAll() {
        for (item in items) {
            val icon = item.findViewById<View>(iconId) as? ImageView
            val dr = icon?.drawable
            if (icon != null) {
                if (dr != null && GlassNavLens.isOneColour(icon, dr)) {
                    if (!hiddenIcons.containsKey(icon)) {
                        hiddenIcons[icon] = icon.imageAlpha
                        icon.imageAlpha = 0
                    }
                } else {
                    hiddenIcons.remove(icon)?.let { icon.imageAlpha = it }
                }
            }
            val labels = item.findViewById<View>(labelsId) ?: continue
            if (hiddenLabels.put(labels, true) == null) labels.setRenderEffect(hideEffect)
        }
    }

    private fun showAll() {
        if (hiddenIcons.isNotEmpty()) {
            val icons = ArrayList(hiddenIcons.entries)
            hiddenIcons.clear()
            for ((icon, a) in icons) icon.imageAlpha = a
        }
        if (hiddenLabels.isNotEmpty()) {
            val labels = ArrayList(hiddenLabels.keys)
            hiddenLabels.clear()
            for (v in labels) v.setRenderEffect(null)
        }
    }

    private const val LOG_TAG = "WaThemer.NavRow"

    private const val PICTURE_SCALE = 2

    /** Far off the pane: no cell there. */
    private const val FAR = -100_000f
}
