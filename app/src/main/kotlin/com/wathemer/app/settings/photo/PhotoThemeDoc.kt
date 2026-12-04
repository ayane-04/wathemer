// A generated look as a theme document, shaped so applying it replaces the colours and leaves the rest of what the user chose.
package com.wathemer.app.settings.photo

import com.wathemer.app.settings.prefs.BubbleStyles
import com.wathemer.app.settings.prefs.ThemeBubbles
import com.wathemer.app.settings.prefs.ThemeDoc
import com.wathemer.app.settings.prefs.ThemeWallpaper

internal object PhotoThemeDoc {

    /** What happens to the wallpaper: dimmed under the colours, the same behind Liquid Glass, dropped, or left as the user has it. */
    enum class Backdrop { Dim, Glass, ColoursOnly, Keep }

    /** Bubble styles up to this are masks that take the bubble colours; the rest are finished artwork that ignores them. */
    const val MASK_STYLES = 36

    /** [current] is the look as the phone has it, which supplies the bubble shapes and the glass tuning to keep; [blur] is the wallpaper's own. */
    fun build(current: ThemeDoc, look: PhotoLook, name: String, backdrop: Backdrop, dim: Int, blur: Int, now: Long): ThemeDoc = ThemeDoc(
        name = name,
        createdAt = now,
        appVersion = current.appVersion,
        colors = look.colors,
        wallpaper = when (backdrop) {
            Backdrop.Dim, Backdrop.Glass -> ThemeWallpaper(hasImage = true, enabled = true, dim = dim, blur = blur)
            Backdrop.ColoursOnly -> ThemeWallpaper(hasImage = false, enabled = false, dim = 0, blur = 0)
            Backdrop.Keep -> null
        },
        bubbles = ThemeBubbles(maskOnly(current.bubbles?.incoming), maskOnly(current.bubbles?.outgoing)),
        flags = emptyMap(),
        font = null,
        glass = if (backdrop == Backdrop.Glass) current.glass?.copy(enabled = true) else null,
    )

    /** True when either side's stored style (1-based, 0 is stock) is finished artwork, which the colours cannot reach and the document sets back to stock. */
    fun dropsArtwork(incoming: Int, outgoing: Int): Boolean = incoming > MASK_STYLES || outgoing > MASK_STYLES

    private fun maskOnly(asset: String?): String? {
        val index = BubbleStyles.ALL.indexOfFirst { it.asset == asset }
        return if (asset != null && index in 0 until MASK_STYLES) asset else null
    }
}
