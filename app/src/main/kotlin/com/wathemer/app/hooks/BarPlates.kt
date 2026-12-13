// The voice note bar and the call banners in a plain capsule with glass off: the gate that decides, and the plate they wear.
package com.wathemer.app.hooks

import android.app.Application
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import com.wathemer.app.hooks.glass.GlassBars
import com.wathemer.app.hooks.glass.ensureBgHook
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.util.PlateRules

object BarPlates {

    private const val LEDGER = "install/BarPlates"

    /** Bar capsules on, glass off, a colour theme or a wallpaper on: the bars take the plate, through the glass bars' handlers, where the ink reads on it. */
    fun install(app: Application) {
        val p = ModulePrefs.open()
        p.reload()
        if (!p.getBoolean(Prefs.KEY_BAR_PLATES, false)) {
            HookLog.skip(LEDGER, "Bar capsules is off, so the bars keep WhatsApp's look")
            return
        }
        val wallpaperOn = p.getBoolean(Prefs.KEY_WALLPAPER_ENABLED, false)
        val tokenSet = p.getInt(Prefs.KEY_PRIMARY, 0) != 0 || p.getInt(Prefs.KEY_BACKGROUND, 0) != 0 || p.getInt(Prefs.KEY_TEXT, 0) != 0
        val why = PlateRules.skipReason(p.getBoolean(Prefs.KEY_GLASS_ENABLED, false), wallpaperOn, tokenSet)
        if (why != null) {
            HookLog.skip(LEDGER, why)
            return
        }
        // WhatsApp sets the voice bar's fills again at every bind, so the plate is held at the setters.
        ensureBgHook()
        GlassBars.install(app, plain = true, tokens = tokenSet)
        HookLog.arm(LEDGER, "wallpaper=$wallpaperOn colourTokens=$tokenSet")
    }
}

/** One colour, inset by the bar's padding and as round as its box allows; it holds no view, because a map keyed by the bar holds the plate. */
internal class PlateDrawable : Drawable() {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val box = FloatArray(5)

    private var colour = 0

    private var level = 255

    private var left = 0

    private var top = 0

    private var right = 0

    private var bottom = 0

    /** Written when it changes and never from draw, since a colour set is a hooked call. */
    fun set(colour: Int, left: Int, top: Int, right: Int, bottom: Int) {
        if (colour == this.colour && left == this.left && top == this.top && right == this.right && bottom == this.bottom) return
        this.colour = colour
        this.left = left
        this.top = top
        this.right = right
        this.bottom = bottom
        paint.color = colour
        paint.alpha = Color.alpha(colour) * level / 255
        invalidateSelf()
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (!PlateRules.capsule(b.left, b.top, b.right, b.bottom, left, top, right, bottom, box)) return
        canvas.drawRoundRect(box[0], box[1], box[2], box[3], box[4], box[4], paint)
    }

    override fun setAlpha(alpha: Int) {
        if (alpha == level) return
        level = alpha
        paint.alpha = Color.alpha(colour) * alpha / 255
        invalidateSelf()
    }

    override fun getAlpha(): Int = level

    /** A no-op, as a stamp's is: no tint on the bar may recolour the plate. */
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    override fun getConstantState(): ConstantState = State(colour, left, top, right, bottom)

    /** A container that copies its children copies this one too, so a ripple around the plate keeps it. */
    private class State(
        val colour: Int,
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
    ) : ConstantState() {
        override fun newDrawable(): Drawable = PlateDrawable().also { it.set(colour, left, top, right, bottom) }

        override fun getChangingConfigurations(): Int = 0
    }
}
