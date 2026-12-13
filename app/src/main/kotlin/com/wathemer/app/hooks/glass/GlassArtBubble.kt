// A colour art bubble that draws nothing on a row that shows no bubble, so a sticker or a video note stays bare.
package com.wathemer.app.hooks.glass

import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableWrapper
import android.view.View
import com.wathemer.app.hooks.HookLog
import java.lang.ref.WeakReference

/** The pack's own art for one bubble; it asks the row it draws on once and keeps the answer, so a draw costs a compare. */
internal class GlassArtBubble(
    art: Drawable,
    /** The row being drawn, or null where none is known, and the art then draws. */
    private val rowProvider: () -> View?,
    /** True for a row that shows no bubble. */
    private val bubbleless: (View) -> Boolean,
    /** Told of each row it draws on, where it is the row's own bubble. */
    private val drawnOn: ((View) -> Unit)? = null,
) : DrawableWrapper(art) {

    private var host: WeakReference<View>? = null
    private var bare = false

    override fun draw(canvas: Canvas) {
        val row = rowProvider()
        if (row != null) {
            drawnOn?.invoke(row)
            if (host?.get() !== row) {
                host = WeakReference(row)
                // Inside WhatsApp's draw pass, where a throw takes the traversal down; a failed test draws the art.
                bare = try {
                    bubbleless(row)
                } catch (t: Throwable) {
                    false
                }
                if (bare) HookLog.hit("glass/artBubble", "a row with no bubble keeps no art")
            }
            if (bare) return
        }
        super.draw(canvas)
    }
}
