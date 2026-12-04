// Tiles: one glass tile per chat row, stamped from the list's own background so the overscroll stretch carries them with the rows.
package com.wathemer.app.hooks.screens

import android.view.View
import android.view.ViewGroup
import com.wathemer.app.glass.GlassBubbleBackground
import com.wathemer.app.glass.GlassParams
import com.wathemer.app.glass.GlassView
import com.wathemer.app.glass.RectList
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.ModulePrefs
import com.wathemer.app.hooks.dispatch.ViewThemeDispatcher
import com.wathemer.app.hooks.glass.BEVEL_FRACTION
import com.wathemer.app.hooks.glass.BLUR_DP
import com.wathemer.app.hooks.glass.BUBBLE_RIM_ALPHA
import com.wathemer.app.hooks.glass.CARD_RADIUS_DP
import com.wathemer.app.hooks.glass.DEPTH_RATIO
import com.wathemer.app.hooks.glass.DISPLACE_DP
import com.wathemer.app.hooks.glass.PaneRound
import com.wathemer.app.hooks.glass.bubbleBackdrop
import com.wathemer.app.hooks.glass.bubblePlacement
import com.wathemer.app.hooks.glass.chatsPageOf
import com.wathemer.app.hooks.glass.dp
import com.wathemer.app.hooks.glass.glassTint
import com.wathemer.app.hooks.glass.glassTintColor
import com.wathemer.app.hooks.glass.iosGlassFor
import com.wathemer.app.hooks.glass.markWallpaperGeometryDirty
import com.wathemer.app.hooks.glass.tagKey
import com.wathemer.app.settings.prefs.Prefs

internal object ChatsListTiles {

    /** Set on the card once tiles stand in for it, so the card's clip and its sync know the card is only a viewport. */
    val tag = tagKey("wathemer-chats-tiles")

    private val rowClipTag = tagKey("wathemer-chats-tile-row")

    /** A tile is as wide as its row; the gap between two tiles is twice the vertical inset. */
    private const val INSET_X_DP = 0f

    private const val INSET_Y_DP = 5f

    private var rowId = 0

    private val at = IntArray(2)

    /** False stands tiles down: without the row id there is nothing to stamp, and a row colour of the user's would cover every tile. */
    fun arm(rowContainerId: Int): Boolean {
        if (rowContainerId == 0) {
            HookLog.skip("screens/chatsList/tiles", "contact_row_container id missing")
            return false
        }
        if (ModulePrefs.open().getInt(Prefs.OVR_CHATLIST_BG, 0) != 0) {
            HookLog.skip("screens/chatsList/tiles", "the chat list background token is set")
            return false
        }
        rowId = rowContainerId
        ViewThemeDispatcher.onId(rowContainerId) { v -> runCatching { clipRow(v) } }
        HookLog.arm("screens/chatsList/tiles")
        return true
    }

    /** The tiles' glass as a background for [list]; the caller sets what it collects and installs it. */
    fun glassFor(list: ViewGroup): GlassBubbleBackground {
        val d = list.resources.displayMetrics.density
        val bg = GlassBubbleBackground(list)
        bg.params = GlassParams(d).apply {
            blurRadius = list.dp(BLUR_DP)
            cornerRadius = list.dp(CARD_RADIUS_DP)
            refractionEnabled = true
            bevelFraction = BEVEL_FRACTION
            depthRatio = DEPTH_RATIO
            maxDisplacePx = list.dp(DISPLACE_DP)
            fresnelStrength = 0.5f
            // No colour fringe on a tile: its source is a pre-blurred copy, and the fringe costs two reads per pixel.
            dispersion = 0f
            tintColor = glassTintColor
            ios = iosGlassFor(list)
        }
        bg.tint = { glassTintColor }
        bg.backdrop = { bubbleBackdrop(list) }
        bg.placement = { bubblePlacement(list) }
        bg.dim = { 0f }
        bg.rimColor = glassTint(BUBBLE_RIM_ALPHA)
        bg.rimWidth = d
        bg.onGeometryChanged = { markWallpaperGeometryDirty() }
        // The tab pager settles inside the record, after the pre-draw, so the rects need the origin they were read with.
        bg.originFromPreDraw = true
        return bg
    }

    /** The card stops drawing and clips square once the tiles stand in for it. */
    fun hold(card: GlassView) {
        card.params.enabled = false
        card.params.cornerRadius = 0f
        card.setTag(tag, true)
    }

    /** One rect per chat row of the list, in screen px, read from the live views each pre-draw. */
    fun collectRows(list: ViewGroup, out: RectList) {
        if (!list.isAttachedToWindow || list.visibility != View.VISIBLE || list.width <= 0) return
        val density = list.resources.displayMetrics.density
        list.getLocationOnScreen(at)
        // A list more than a page beside its window would only have its tiles skipped at draw.
        if (ChatsListBehind.beside(list, at)) return
        val insetX = INSET_X_DP * density
        val insetY = INSET_Y_DP * density
        for (i in 0 until list.childCount) {
            val row = list.getChildAt(i) ?: continue
            // By id, never by index: the chips, the Archived row and the footer are list items too.
            if (row.id != rowId || row.visibility != View.VISIBLE) continue
            val w = row.width
            val h = row.height
            if (w <= 0 || h <= 0) continue
            // A row's own animation is not in these positions, so its tile stays at rest while the content moves.
            row.getLocationOnScreen(at)
            out.add(at[0] + insetX, at[1] + insetY, at[0] + w * row.scaleX - insetX, at[1] + h * row.scaleY - insetY)
        }
    }

    fun isTileRow(row: View): Boolean = row.getTag(rowClipTag) != null

    /** Clips a chat row to its tile, so a press ripple stays inside the rounded shape. */
    private fun clipRow(row: View) {
        if (row.getTag(rowClipTag) != null) return
        if (chatsPageOf(row) == null) return
        row.setTag(rowClipTag, true)
        val d = row.resources.displayMetrics.density
        // The view rebuilds its outline on every size change, so a recycled row at another height needs no sync.
        row.outlineProvider = PaneRound(INSET_X_DP * d, INSET_Y_DP * d, CARD_RADIUS_DP * d)
        row.clipToOutline = true
    }
}
