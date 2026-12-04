// The wallpaper's own view: it draws the picture through the running reaction, and plain at every other time.
package com.wathemer.app.hooks.wallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.widget.ImageView
import androidx.annotation.RequiresApi
import com.wathemer.app.glass.ReactionFx
import com.wathemer.app.glass.ReactionShader

class ReactiveWallpaperView(context: Context) : ImageView(context) {

    private val react = ReactionShader()
    private val paint = Paint()
    private val local = Matrix()
    private val active = RectF()
    private var shader: BitmapShader? = null
    private var shaderOf: Bitmap? = null

    /** A blur is set: it is a RenderEffect, so a picture that changes every frame would re-render it every frame. */
    var blurred = false
        private set

    override fun setRenderEffect(renderEffect: RenderEffect?) {
        super.setRenderEffect(renderEffect)
        blurred = renderEffect != null
    }

    override fun setImageDrawable(drawable: Drawable?) {
        super.setImageDrawable(drawable)
        // The picture it replaces must not stay alive behind a shader nobody asks for.
        shader = null
        shaderOf = null
    }

    override fun onDraw(canvas: Canvas) {
        val kind = ReactionFx.kind
        if (kind == ReactionFx.NONE || !ReactionFx.isTarget(this)) {
            super.onDraw(canvas)
            return
        }
        if (kind == ReactionFx.NUDGE) {
            canvas.save()
            canvas.translate(ReactionFx.nudgeDx, ReactionFx.nudgeDy)
            canvas.scale(ReactionFx.nudgeScale, ReactionFx.nudgeScale, width / 2f, height / 2f)
            super.onDraw(canvas)
            canvas.restore()
            return
        }
        // A program needs a hardware canvas; a snapshot drawn in software gets the plain picture.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && canvas.isHardwareAccelerated && !ReactionFx.wrapFailed) {
            try {
                if (drawThrough(canvas)) return
            } catch (t: Throwable) {
                ReactionFx.logWrapFailure(t)
            }
        }
        super.onDraw(canvas)
    }

    /** The picture read through the reaction; false leaves the plain draw to the caller. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun drawThrough(canvas: Canvas): Boolean {
        val d = drawable as? BitmapDrawable ?: return false
        val bmp = d.bitmap ?: return false
        if (bmp.isRecycled || bmp.width <= 0 || width <= 0 || height <= 0) return false
        var bs = shader
        if (bs == null || shaderOf !== bmp) {
            bs = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            bs.filterMode = BitmapShader.FILTER_MODE_LINEAR
            shader = bs
            shaderOf = bmp
        }
        // Bitmap to view: the drawable's own scale, then the matrix the ImageView centre-crops with.
        local.setScale(d.intrinsicWidth.toFloat() / bmp.width, d.intrinsicHeight.toFloat() / bmp.height)
        local.postConcat(imageMatrix)
        bs.setLocalMatrix(local)
        val read = react.wrap(bs, 0f, 0f)
        if (read === bs) return false
        paint.shader = read
        ReactionFx.activeRect(active)
        if (active.width() * active.height() >= width.toFloat() * height * FULL_SHARE) {
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
            return true
        }
        // Where nothing moves the plain picture is already right, so the program only runs where the picture moves.
        super.onDraw(canvas)
        if (active.isEmpty) return true
        canvas.save()
        try {
            canvas.clipRect(active)
            canvas.drawRect(active, paint)
        } finally {
            canvas.restore()
        }
        return true
    }

    private companion object {
        /** Past this share of the view the program just runs over all of it. */
        const val FULL_SHARE = 0.85f
    }
}
