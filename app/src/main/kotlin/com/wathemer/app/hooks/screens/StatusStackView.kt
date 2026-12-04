// The avatar stack: three small ringed avatars and a count on a soft capsule at the end of the Chats title's line.
package com.wathemer.app.hooks.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.text.TextPaint
import android.util.TypedValue
import android.view.View
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.glass.CHIP_ALPHA
import com.wathemer.app.hooks.glass.liquidFrostOnLayout
import com.wathemer.app.hooks.glass.primaryTextColor
import kotlin.math.ceil

/** How many avatars the stack shows before it counts the rest. */
private const val SHOWN = 3

/** The capsule's content: the newest unseen contacts, overlapping, then "+N" for the others. */
internal class StatusStackView(context: Context) : View(context), StatusListener, PhotoSink {

    private val d = resources.displayMetrics.density
    private val avatar = 36f * d
    private val overlap = 10f * d
    private val padStart = 7f * d
    private val padEnd = 15f * d
    private val textGap = 8f * d
    private val art = AvatarArt.of(this, 2f * d, 1.5f * d)
    private val states = Array(SHOWN) { AvatarState() }
    private val cut = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
    private val count = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 15f, resources.displayMetrics)
        isFakeBoldText = true
        color = primaryTextColor(context)
    }
    private var shown = 0
    private var label = ""
    private var signature = ""
    private var broken = false

    /** Set by the page's layout pass once it has the stack on the title's line; until then it is measured but not shown. */
    var placed = false
        set(value) {
            if (field == value) return
            field = value
            syncVisibility()
        }

    init {
        isClickable = true
        contentDescription = "Status updates"
        visibility = GONE
        liquidFrostOnLayout(this, null, CHIP_ALPHA, optics = true)
        setOnClickListener { StatusOnChats.openUpdatesTab(it) }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        StatusFeed.add(this)
        StatusFeed.current?.let { onStatus(it) }
    }

    override fun onStatus(snapshot: StatusSnapshot) {
        try {
            show(snapshot)
        } catch (t: Throwable) {
            failed(t)
        }
    }

    /** A throw here would be WhatsApp's: the stack stops drawing and the ledger says why. */
    private fun failed(t: Throwable) {
        if (broken) return
        broken = true
        HookLog.fail("screens/statusStack", t)
    }

    override fun onDetachedFromWindow() {
        StatusFeed.remove(this)
        super.onDetachedFromWindow()
    }

    private fun show(snapshot: StatusSnapshot) {
        val fresh = snapshot.contacts.filter { it.unseen > 0 }
        val sig = fresh.take(SHOWN).joinToString(",") { it.key + ":" + it.total + ":" + it.unseen } + "+" + fresh.size
        if (sig == signature) {
            askAgain()
            return
        }
        signature = sig
        shown = minOf(SHOWN, fresh.size)
        for (i in 0 until shown) {
            val e = fresh[i]
            states[i].setContact(e)
            states[i].setBitmap(StatusPhotos.get(context, e.photoKey, this))
        }
        val more = fresh.size - shown
        label = if (more > 0) "+$more" else ""
        syncVisibility()
        requestLayout()
        invalidate()
    }

    /** Asks again for a photo that was missing, since WhatsApp may have fetched it meanwhile. */
    private fun askAgain() {
        var landed = false
        for (i in 0 until shown) {
            val s = states[i]
            val key = s.key ?: continue
            if (s.bitmap != null) continue
            s.setBitmap(StatusPhotos.get(context, key, this))
            if (s.bitmap != null) landed = true
        }
        if (landed) invalidate()
    }

    /** Nothing to show hides it; something to show but no place yet keeps it measured, so the page can place it. */
    private fun syncVisibility() {
        val want = if (shown == 0) GONE else if (placed) VISIBLE else INVISIBLE
        if (visibility != want) visibility = want
    }

    override fun onPhoto(key: String, bitmap: Bitmap) {
        var changed = false
        for (i in 0 until shown) {
            if (states[i].key == key) {
                states[i].setBitmap(bitmap)
                changed = true
            }
        }
        if (changed) invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        var w = padStart + padEnd + avatar + (shown - 1).coerceAtLeast(0) * (avatar - overlap)
        if (label.isNotEmpty()) w += textGap + count.measureText(label)
        setMeasuredDimension(ceil(w).toInt(), (46f * d).toInt())
    }

    override fun onDraw(c: Canvas) {
        if (broken) return
        val base = c.saveCount
        try {
            val cy = height / 2f
            // The avatars share a layer so each can cut a gap out of the one under it without touching the capsule.
            c.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
            for (i in 0 until shown) {
                val cx = padStart + avatar / 2f + i * (avatar - overlap)
                if (i > 0) c.drawCircle(cx, cy, avatar / 2f + 1.5f * d, cut)
                art.draw(c, cx, cy, avatar, states[i])
            }
            c.restoreToCount(base)
            if (label.isNotEmpty()) {
                val x = padStart + avatar + (shown - 1) * (avatar - overlap) + textGap
                c.drawText(label, x, cy - (count.descent() + count.ascent()) / 2f, count)
            }
        } catch (t: Throwable) {
            c.restoreToCount(base)
            broken = true
            HookLog.fail("screens/statusStack", t)
        }
    }
}
