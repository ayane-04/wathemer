// One ringed status avatar as the strip's cells and the stack both draw it: the ring cut per status, then the photo or a coloured initial.
package com.wathemer.app.hooks.screens

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.text.TextPaint
import android.view.View
import com.wathemer.app.hooks.glass.isNight
import kotlin.math.min

/** WhatsApp's own unseen green: the colour pass turns it into the theme's accent, so the rings follow the theme with no code of ours. */
internal const val UNSEEN_RING = 0xFF25D366.toInt()

/** White one step off, so the colour pass does not take it for a text or surface colour and turn it into one. */
internal const val INK_WHITE = 0xFFFEFEFE.toInt()

/** The most arcs one ring is cut into; past this a ring is a dotted line nobody can count. */
private const val MAX_SEGMENTS = 24

private const val GAP_DEG = 14f

/** Muted fills for a contact with no photo, picked by the contact so a name keeps its colour. */
private val PALETTE = intArrayOf(
    0xFF5B6AD1.toInt(), 0xFFB4579A.toInt(), 0xFF3F9E8B.toInt(), 0xFFC9803F.toInt(),
    0xFF7A62C4.toInt(), 0xFFC0564B.toInt(), 0xFF3E8FC2.toInt(), 0xFF6E9A45.toInt(),
)

/** What one avatar shows; the paint objects live in [AvatarArt], so a state is cheap to keep per contact. */
internal class AvatarState {
    var key: String? = null
    var initial = ""
    var fillIndex = 0
    var total = 0
    var unseen = 0
    var mine = false
    var bitmap: Bitmap? = null
        private set
    var shader: BitmapShader? = null
        private set

    /** Where the shader was last fitted, so a draw at the same place leaves its matrix alone: setLocalMatrix makes the shader a new native object. */
    var fitCx = Float.NaN
    var fitCy = Float.NaN
    var fitPhoto = Float.NaN

    fun setBitmap(b: Bitmap?) {
        if (b === bitmap) return
        bitmap = b
        shader = if (b == null) null else BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        fitCx = Float.NaN
    }

    /** A contact: its initial and a fill picked from its key. */
    fun setContact(entry: StatusEntry) {
        key = entry.photoKey
        mine = false
        total = entry.total
        unseen = entry.unseen
        val name = entry.name.trim()
        // A number or a symbol is no initial: the person figure stands in.
        val letter = name.isNotEmpty() && Character.isLetter(name.codePointAt(0))
        initial = if (letter) name.substring(0, name.offsetByCodePoints(0, 1)).uppercase() else ""
        fillIndex = (entry.photoKey.hashCode() and 0x7FFFFFFF) % PALETTE.size
    }

    /** This account: no initial, a person for a missing photo, and a ring only when a status is up. */
    fun setMine(totalStatuses: Int, unseenStatuses: Int) {
        key = StatusPhotos.MINE
        mine = true
        total = totalStatuses
        unseen = unseenStatuses
        initial = ""
    }
}

/** Paints and the drawing of one avatar; every colour is set once here, never in a draw, because Paint.setColor runs the colour pass. */
internal class AvatarArt private constructor(night: Boolean, private val ringStroke: Float, private val gap: Float) {

    private val unseenRing = stroked(UNSEEN_RING)
    private val seenRing = stroked(if (night) 0x4DFFFFFF else 0x4D000000)
    // A bitmap shader only filters when its paint says so.
    private val face = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val fills = Array(PALETTE.size) { filled(PALETTE[it]) }
    private val personFill = filled(if (night) 0xFF3A3A40.toInt() else 0xFFB8B8BE.toInt())
    private val figure = filled(if (night) 0xFF8A8A92.toInt() else INK_WHITE)
    private val letter = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; isFakeBoldText = true; color = INK_WHITE }
    private val oval = RectF()
    private val matrix = Matrix()
    private val clip = Path()

    private fun stroked(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = ringStroke; this.color = color }

    private fun filled(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    fun photoOf(diameter: Float): Float = diameter - 2f * (ringStroke + gap)

    fun draw(c: Canvas, cx: Float, cy: Float, diameter: Float, s: AvatarState) {
        drawRing(c, cx, cy, diameter, s)
        val photo = photoOf(diameter)
        val shader = s.shader
        val b = s.bitmap
        if (shader != null && b != null) {
            if (s.fitCx != cx || s.fitCy != cy || s.fitPhoto != photo) {
                val scale = photo / min(b.width, b.height)
                matrix.setScale(scale, scale)
                matrix.postTranslate(cx - b.width * scale / 2f, cy - b.height * scale / 2f)
                shader.setLocalMatrix(matrix)
                s.fitCx = cx
                s.fitCy = cy
                s.fitPhoto = photo
            }
            face.shader = shader
            c.drawCircle(cx, cy, photo / 2f, face)
            return
        }
        c.drawCircle(cx, cy, photo / 2f, if (s.initial.isEmpty()) personFill else fills[s.fillIndex])
        if (s.initial.isNotEmpty()) {
            letter.textSize = photo * 0.42f
            c.drawText(s.initial, cx, cy - (letter.descent() + letter.ascent()) / 2f, letter)
        } else {
            drawPerson(c, cx, cy, photo)
        }
    }

    /** One arc per status with a small gap, the unseen ones first, as WhatsApp's own ring is cut; a lone status is a whole circle. */
    private fun drawRing(c: Canvas, cx: Float, cy: Float, diameter: Float, s: AvatarState) {
        val n = s.total.coerceAtMost(MAX_SEGMENTS)
        if (n <= 0) return
        val half = (diameter - ringStroke) / 2f
        oval.set(cx - half, cy - half, cx + half, cy + half)
        val lit = s.unseen.coerceIn(0, n)
        if (n == 1) {
            c.drawOval(oval, if (lit > 0) unseenRing else seenRing)
            return
        }
        val each = 360f / n
        // A dense ring keeps its arcs: the gap never takes more than a third of one.
        val gapDeg = minOf(GAP_DEG, each / 3f)
        for (i in 0 until n) {
            c.drawArc(oval, -90f + i * each + gapDeg / 2f, each - gapDeg, false, if (i < lit) unseenRing else seenRing)
        }
    }

    /** A plain head and shoulders for an account with no photo, the shoulders clipped to the photo circle. */
    private fun drawPerson(c: Canvas, cx: Float, cy: Float, photo: Float) {
        c.drawCircle(cx, cy - photo * 0.12f, photo * 0.17f, figure)
        clip.rewind()
        clip.addCircle(cx, cy, photo / 2f, Path.Direction.CW)
        oval.set(cx - photo * 0.3f, cy + photo * 0.08f, cx + photo * 0.3f, cy + photo * 0.62f)
        val saved = c.save()
        c.clipPath(clip)
        c.drawOval(oval, figure)
        c.restoreToCount(saved)
    }

    companion object {
        private val made = HashMap<String, AvatarArt>()

        /** The one shared object for this ring size in this light or dark; the views draw on the main thread, one after another. */
        fun of(host: View, ringStroke: Float, gap: Float): AvatarArt {
            val night = isNight(host)
            return made.getOrPut("$night/$ringStroke/$gap") { AvatarArt(night, ringStroke, gap) }
        }
    }
}
