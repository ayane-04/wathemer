// Frost: a background drawable rather than a pane, for surfaces that cannot host a child.
// The paint always re-runs and only the listener registration is tag-guarded; recycled rows re-bind.
package com.wathemer.app.hooks.glass

import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.ShapeDrawable
import android.util.SparseArray
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.ImageView
import android.widget.TextView
import com.wathemer.app.glass.FrostDrawable
import com.wathemer.app.glass.GlassParams
import com.wathemer.app.glass.IosFrost
import kotlin.math.roundToInt

/** Frost one view as tint and rim over the glass behind it; idempotent, recycled chips come back bound to a different chip. */
internal fun frost(
    v: View,
    tintOverride: Int? = null,
    allowSquare: Boolean = false,
    ignorePadding: Boolean = false,
    /** Force the radius: half the height suits a pill, but an inner corner rounder than its outer one reads as a mistake. */
    radiusOverride: Float? = null,
    /** Named, the frost is re-asserted by the setBackgroundDrawable interceptor; for views the app repaints without a layout. */
    forceLabel: String? = null,
    /** Over bare wallpaper instead of a card: the chip carries its own blurred copy and follows its screen position. */
    sampled: Boolean = false,
) {
    if (v.width <= 0 || v.height <= 0) return
    // Taller than wide is a divider, not a chip, and the test must use the padded box or real chips like "All" get skipped.
    val padW = if (ignorePadding) v.width else v.width - v.paddingLeft - v.paddingRight
    val padH = if (ignorePadding) v.height else v.height - v.paddingTop - v.paddingBottom
    if (padW <= padH && !allowSquare) return

    // Half the padded height; a square accent takes the smaller side or the corners fight.
    val radius = radiusOverride ?: (minOf(padW, padH) / 2f).coerceAtLeast(1f)
    // Selection is isSelected on home chips but only in the content-desc on channel filters; check both.
    val descSelected = v.contentDescription?.toString()
        ?.contains("Not selected", ignoreCase = true) == false &&
        v.contentDescription?.toString()?.contains("selected", ignoreCase = true) == true
    val alpha = if (v.isSelected || v.isActivated || descSelected) {
        CHIP_ALPHA_SELECTED
    } else {
        CHIP_ALPHA
    }
    val tint = tintOverride ?: chipTint(v, alpha)

    val existing = v.getTag(frostTag) as? FrostDrawable
    if (existing != null && v.background === existing) {
        existing.setRadius(radius)
        existing.setTintColor(tint)
        return
    }
    // On a card, no bitmap: the card behind supplies the blur; passing one samples behind the card, not the chip.
    val d = FrostDrawable(
        v, if (sampled) ({ host: View -> wallpaperRecordOf(host) }) else null, radius, tint,
        strokeWidth = chipRimWidth(v), strokeColor = chipRim(v),
        ignorePadding = ignorePadding,
    )
    v.setTag(frostTag, d)
    if (forceLabel != null) forceBg(v, d, forceLabel) else v.background = d
    if (sampled) watchFrostPosition(v)
}

// ── iOS style's controls on glass ────────────────────────────────────────────────────────
/** A control's fill on glass: WaThemer's tint, or under iOS style Apple's grey shift, lighter on dark glass and darker on light. */
internal fun chipTint(v: View, alpha: Int = CHIP_ALPHA): Int {
    if (!IOS_STYLE) return glassTint(alpha)
    val on = alpha >= CHIP_ALPHA_SELECTED
    return if (isNight(v)) {
        if (on) IOS_SHIFT_DARK_ON else IOS_SHIFT_DARK
    } else {
        if (on) IOS_SHIFT_LIGHT_ON else IOS_SHIFT_LIGHT
    }
}

/** Its ring: WaThemer's, or iOS style's hairline as a flat stroke draws it. */
internal fun chipRim(v: View): Int {
    val ios = iosGlassFor(v) ?: return glassTint(CHIP_RIM_ALPHA)
    val a = IosFrost.rimAverage(ios.rimMix, ios.rimMixWidth, ios.rimMixCut)
    return Color.argb((a * 255f).roundToInt().coerceIn(0, 255), 255, 255, 255)
}

internal fun chipRimWidth(v: View): Float {
    val ios = iosGlassFor(v) ?: return v.dp(1f)
    return v.dp(IosFrost.rimBand(ios.rimMixWidth, ios.rimMixCut))
}

// Apple's grey shift, the tab pill's own, and twice it for a selected control.
private const val IOS_SHIFT_DARK = 0x22FFFFFF

private const val IOS_SHIFT_DARK_ON = 0x44FFFFFF

private const val IOS_SHIFT_LIGHT = 0x12000000

private const val IOS_SHIFT_LIGHT_ON = 0x24000000

// ── iOS style's filter chips ───────────────────────────────────────────────────────────
private val iosChipTag = tagKey("wathemer-ios-chip")

/** A filter chip as WhatsApp for iPhone draws it, no glass: a hairline capsule at rest and a green one when selected. */
internal fun iosChip(v: View) {
    if (v.width <= 0 || v.height <= 0) return
    val padW = v.width - v.paddingLeft - v.paddingRight
    val padH = v.height - v.paddingTop - v.paddingBottom
    // The same divider guard as frost: taller than wide is no chip.
    if (padW <= padH) return
    val c = iosChipColours(isNight(v))
    // Rest at 0..2, selected at 3..5.
    val at = if (chipSelected(v)) 3 else 0
    val fill = c[at]
    val line = c[at + 1]
    val ink = c[at + 2]
    // Inset by the padding as frost's chip is, so the capsule hugs the label and not the touch target.
    val inset = intArrayOf(v.paddingLeft, v.paddingTop, v.paddingRight, v.paddingBottom)
    var held = v.getTag(iosChipTag) as? IosChipBackground
    if (held == null || !held.inset.contentEquals(inset)) {
        held = IosChipBackground(GradientDrawable(), inset)
        v.setTag(iosChipTag, held)
    }
    val d = held.shape
    d.cornerRadius = padH / 2f
    d.setColor(fill)
    d.setStroke(maxOf(1, Math.round(v.dp(1f))), line)
    if (v.background !== held.drawable) v.background = held.drawable
    chipLabel(v, 0)?.let { if (it.currentTextColor != ink) it.setTextColor(ink) }
}

/** One chip's background, kept with the padding it was inset by. */
private class IosChipBackground(val shape: GradientDrawable, val inset: IntArray) {
    val drawable = InsetDrawable(shape, inset[0], inset[1], inset[2], inset[3])
}

/** Selected as frost reads it: isSelected on home chips, only the content description on channel filters. */
private fun chipSelected(v: View): Boolean {
    val desc = v.contentDescription?.toString()
    val descSelected = desc != null && !desc.contains("Not selected", ignoreCase = true) &&
        desc.contains("selected", ignoreCase = true)
    return v.isSelected || v.isActivated || descSelected
}

/** The chip's own label: the chip when it is text, else its first text a level or two in. */
private fun chipLabel(v: View, depth: Int): TextView? {
    if (v is TextView) return v
    if (v !is android.view.ViewGroup || depth >= 2) return null
    for (i in 0 until v.childCount) chipLabel(v.getChildAt(i) ?: continue, depth + 1)?.let { return it }
    return null
}

/** WhatsApp for iPhone's chip colours in dark or light: fill, line and label at rest, then the same three selected. */
internal fun iosChipColours(night: Boolean): IntArray = if (night) {
    intArrayOf(IOS_CHIP_FILL_DARK, IOS_CHIP_LINE_DARK, IOS_CHIP_INK_DARK, IOS_CHIP_ON_FILL_DARK, IOS_CHIP_ON_LINE_DARK, IOS_CHIP_ON_INK_DARK)
} else {
    intArrayOf(0, IOS_CHIP_LINE_LIGHT, IOS_CHIP_INK_LIGHT, IOS_CHIP_ON_FILL_LIGHT, IOS_CHIP_ON_LINE_LIGHT, IOS_CHIP_ON_INK_LIGHT)
}

// WhatsApp for iPhone's own chip colours, read off its screenshots: dark at rest a faint fill and a hairline, light a hairline alone.
private const val IOS_CHIP_FILL_DARK = 0x0EFFFFFF

private const val IOS_CHIP_LINE_DARK = 0x1EFFFFFF

private const val IOS_CHIP_LINE_LIGHT = 0x30000000

private const val IOS_CHIP_INK_DARK = 0xFF999999.toInt()

private const val IOS_CHIP_INK_LIGHT = 0xFF676A69.toInt()

private const val IOS_CHIP_ON_FILL_DARK = 0xFF1A3429.toInt()

private const val IOS_CHIP_ON_LINE_DARK = 0xFF294439.toInt()

private const val IOS_CHIP_ON_INK_DARK = 0xFFD2F0D2.toInt()

private const val IOS_CHIP_ON_FILL_LIGHT = 0xFFDAFCD3.toInt()

private const val IOS_CHIP_ON_LINE_LIGHT = 0xFFBAD9B8.toInt()

private const val IOS_CHIP_ON_INK_LIGHT = 0xFF286B49.toInt()

internal val frostListenerTag = tagKey("wathemer-frost-listener")

/** [frostOnLayout] with an explicit tint and radius; see the reply-quote call site. */
internal fun frostOnLayoutWith(v: View, tint: Int, radius: Float?, ignorePadding: Boolean = false) {
    val sampled = onBareTab(v)
    val apply = Runnable {
        runCatching {
            frost(v, tintOverride = tint, radiusOverride = radius, ignorePadding = ignorePadding, sampled = sampled)
        }
    }
    apply.run()
    if (v.getTag(frostListenerTag) == null) {
        v.setTag(frostListenerTag, true)
        v.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> apply.run() }
    }
}

private val shareStripTag = tagKey("wathemer-share-strip")

/** The Updates share strip with its stock pointer hidden: the glass keeps the stock card's inset below the pointer's gap and grows with the strip. */
internal fun frostShareStrip(strip: View, anchorId: Int) {
    val group = strip as? ViewGroup
    val anchor = if (anchorId != 0) group?.findViewById<View>(anchorId) else null
    val gap = (anchor as? ImageView)?.drawable?.intrinsicHeight ?: 0
    // Only the stock shape counts, a pointer image directly in the strip; any other keeps the whole-strip frost.
    if (anchor == null || anchor.parent !== group || gap <= 0) {
        liquidFrostOnLayout(strip, 16f, forceLabel = "share strip", optics = true)
        return
    }
    // INVISIBLE, not GONE: the row hangs from the pointer, so the gap above the glass stays.
    if (anchor.visibility != View.INVISIBLE) {
        anchor.visibility = View.INVISIBLE
        logOnce("share strip pointer hidden")
    }
    // Pill glass over the wallpaper the card shows through: a flat tint reads as a band, and a live pane would only copy the card.
    val glass = strip.getTag(shareStripTag) as? Drawable ?: NoPadInset(
        FrostDrawable(
            strip, { host -> wallpaperRecordOf(host) }, strip.dp(16f), glassTint(CHIP_ALPHA),
            strokeWidth = strip.dp(1f), strokeColor = glassTint(CHIP_RIM_ALPHA),
            ignorePadding = true,
            optics = if (SMALL_OPTICS) pillOptics(strip) else null,
        ),
        0, gap, 0, 0,
    ).also { strip.setTag(shareStripTag, it) }
    watchFrostPosition(strip)
    forceBg(strip, glass, "share strip")
}

private val frostMoveTag = tagKey("wathemer-frost-move")

/** A pill's band as a fraction of its smaller side; fixed, as the Bevel width slider does not reach the pills. */
private const val PILL_BEVEL_FRACTION = 0.15f

/** The pane recipe for a small pill, fresh per drawable: the painter writes the band and the tint into it. */
internal fun pillOptics(v: View): GlassParams = GlassParams(v.resources.displayMetrics.density).apply {
    refractionEnabled = true
    bevelFraction = PILL_BEVEL_FRACTION
    depthRatio = DEPTH_RATIO
    maxDisplacePx = DISPLACE_DP * density
    fresnelStrength = 0.5f
    // No fringe on a pre-blurred copy, as the bubbles have it.
    dispersion = 0f
}

/** offsetTopAndBottom moves rows without a redraw and a draw-time wallpaper patch freezes; invalidate on any screen move. */
internal fun watchFrostPosition(v: View) {
    if (v.getTag(frostMoveTag) != null) return
    v.setTag(frostMoveTag, true)
    FrostMoveWatch(v).arm()
}

/** Blurred-wallpaper fill kept on layout; the film variant lets whatever is underneath bleed through. */
internal fun liquidFrostOnLayout(
    v: View,
    radiusDp: Float? = null,
    tintAlpha: Int = CHIP_ALPHA,
    /** For a wrap_content pill whose width comes from the stock drawable's own padding. */
    keepPadding: Boolean = false,
    /** Named, the frost goes through forceBg; needed on a view the interceptor already keeps cleared. */
    forceLabel: String? = null,
    /** A small pill: run the bubble program over the copy when the switch is on. */
    optics: Boolean = false,
) {
    watchFrostPosition(v)
    val apply = Runnable {
        runCatching {
            if (keepPadding) keepStockPadding(v)
            if (v.height <= 0) return@runCatching
            val radius = radiusDp?.let { v.dp(it) } ?: (v.height / 2f)
            val existing = v.getTag(frostTag) as? FrostDrawable
            if (existing != null && v.background === existing) {
                existing.setRadius(radius)
                return@runCatching
            }
            val d = FrostDrawable(
                v, { host -> wallpaperRecordOf(host) }, radius, glassTint(tintAlpha),
                strokeWidth = v.dp(1f), strokeColor = glassTint(CHIP_RIM_ALPHA),
                ignorePadding = true,
                optics = if (optics && SMALL_OPTICS) pillOptics(v) else null,
            )
            v.setTag(frostTag, d)
            if (forceLabel != null) forceBg(v, d, forceLabel) else v.background = d
        }
    }
    apply.run()
    if (v.getTag(frostListenerTag) == null) {
        v.setTag(frostListenerTag, true)
        v.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> apply.run() }
    }
}

/** A surface in a window over the Activity, such as a dialog, a tooltip or a popup: the menus' glass over a snapshot of what is behind it; in the Activity's own window, the wallpaper stamp. */
internal fun behindOrLiquidFrost(v: View, radiusDp: Float? = null, tintAlpha: Int = CHIP_ALPHA, forceLabel: String? = null) {
    if (!inOverlayWindow(v)) {
        liquidFrostOnLayout(v, radiusDp, tintAlpha, forceLabel = forceLabel)
        return
    }
    watchScreenSnap(v)
    watchFrostPosition(v)
    val apply = Runnable {
        runCatching {
            if (v.height <= 0) return@runCatching
            val radius = radiusDp?.let { v.dp(it) } ?: (v.height / 2f)
            val existing = v.getTag(frostTag) as? FrostDrawable
            if (existing != null && v.background === existing) {
                existing.setRadius(radius)
                return@runCatching
            }
            // Content can be bright, so the menus' scrim, never the wallpaper's tint.
            val d = FrostDrawable(
                v, { host -> behindRecordOf(host) }, radius, menuFill(MENU_SCRIM),
                strokeWidth = v.dp(1f), strokeColor = if (IOS_STYLE) IOS_MENU_RIM else glassTint(CHIP_RIM_ALPHA),
                ignorePadding = true, overContent = true,
            )
            v.setTag(frostTag, d)
            if (forceLabel != null) forceBg(v, d, forceLabel) else v.background = d
        }
    }
    apply.run()
    if (v.getTag(frostListenerTag) == null) {
        v.setTag(frostListenerTag, true)
        v.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> apply.run() }
    }
}

/** [frostOnLayout] for square views (the Calls disc, the tile pills); the aspect gate would drop them, a disc is the point here. */
internal fun frostCircleOnLayout(v: View) {
    val sampled = onBareTab(v)
    val apply = Runnable { runCatching { frost(v, allowSquare = true, ignorePadding = true, sampled = sampled) } }
    apply.run()
    if (v.getTag(frostListenerTag) == null) {
        v.setTag(frostListenerTag, true)
        v.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> apply.run() }
    }
}

/** A disc whose stock fill WhatsApp sets again on state changes or binds: frosted through forceBg and kept on layout; [keepBare] leaves a cleared fill bare. */
internal fun frostCircleForced(v: View, label: String, keepBare: Boolean = false) {
    val apply = Runnable {
        runCatching {
            // A cleared fill is that button's own look, a bare glyph.
            if (keepBare && v.background == null) return@runCatching
            frost(v, allowSquare = true, ignorePadding = true, forceLabel = label)
        }
    }
    apply.run()
    if (v.getTag(frostListenerTag) == null) {
        v.setTag(frostListenerTag, true)
        v.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> apply.run() }
    }
}

/** A recorder control's fill on the blurred chat: a faint smoke over the dark backdrop, never the chips' grey. */
private const val VIDEO_NOTE_FILL = 0x12FFFFFF

/** Its rim, clearer than a chip's, so the shape reads on that backdrop. */
private const val VIDEO_NOTE_RIM = 0x3CFFFFFF

/** A recorder control as smoke glass on the blurred chat, forced because WhatsApp sets its own fill again, and kept on layout; by day it keeps the chips' look. */
internal fun frostVideoNote(v: View, label: String, circle: Boolean) {
    if (!isNight(v)) {
        if (circle) frostCircleForced(v, label) else frostOnLayout(v, forceLabel = label)
        return
    }
    val apply = Runnable {
        runCatching {
            if (v.width <= 0 || v.height <= 0) return@runCatching
            // A disc fills its whole box; the bar's pill sits inside its padding, as a chip's does.
            val side = if (circle) {
                minOf(v.width, v.height)
            } else {
                minOf(v.width - v.paddingLeft - v.paddingRight, v.height - v.paddingTop - v.paddingBottom)
            }
            if (side <= 0) return@runCatching
            val existing = v.getTag(frostTag) as? FrostDrawable
            if (existing != null && v.background === existing) {
                existing.setRadius(side / 2f)
                return@runCatching
            }
            val d = FrostDrawable(
                v, null, side / 2f, VIDEO_NOTE_FILL,
                strokeWidth = v.dp(1f), strokeColor = VIDEO_NOTE_RIM,
                ignorePadding = circle,
            )
            v.setTag(frostTag, d)
            forceBg(v, d, label)
        }
    }
    apply.run()
    if (v.getTag(frostListenerTag) == null) {
        v.setTag(frostListenerTag, true)
        v.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> apply.run() }
    }
}

private val pickerTileTag = tagKey("wathemer-picker-tile")

/** The attach sheet's camera tile on the sheet's glass: a square of control tint, with WhatsApp's press ripple kept over it. */
internal fun frostPickerTile(tile: View) {
    val bg = tile.getTag(pickerTileTag) as? Drawable ?: RippleDrawable(
        ColorStateList.valueOf(0x2EFFFFFF),
        FrostDrawable(
            tile, null, 0f, chipTint(tile),
            strokeWidth = chipRimWidth(tile), strokeColor = chipRim(tile),
            ignorePadding = true,
        ),
        ColorDrawable(Color.WHITE),
    ).also { tile.setTag(pickerTileTag, it) }
    forceBg(tile, bg, "picker camera tile")
}

private val rowCapsuleTag = tagKey("wathemer-row-capsule")

/** A full-width row as a glass capsule: the stamp sits inset from the row's edges, so no layout is written and the row's own icon and words draw over it. */
internal fun frostRowCapsule(row: View, sideDp: Float, vertDp: Float, what: String) {
    watchFrostPosition(row)
    val side = row.dp(sideDp).toInt()
    val vert = row.dp(vertDp).toInt()
    val bg = row.getTag(rowCapsuleTag) as? Drawable ?: NoPadInset(
        FrostDrawable(
            row, { host -> wallpaperRecordOf(host) }, Float.MAX_VALUE, glassTint(CHIP_ALPHA),
            strokeWidth = row.dp(1f), strokeColor = glassTint(CHIP_RIM_ALPHA),
            ignorePadding = true,
            optics = if (SMALL_OPTICS) pillOptics(row) else null,
        ),
        side, vert, side, vert,
    ).also { row.setTag(rowCapsuleTag, it) }
    forceBg(row, bg, what)
}

private val rippleOnlyTag = tagKey("wathemer-ripple-only")

/** Takes the capsule off a row again; the row had no fill of its own, so nothing is put back. */
internal fun releaseRowCapsule(row: View) {
    val mine = row.getTag(rowCapsuleTag) as? Drawable ?: return
    synchronized(forcedBg) { forcedBg.remove(row) }
    synchronized(forcedBgLabels) { forcedBgLabels.remove(row) }
    if (row.background === mine) row.background = null
    row.setTag(rowCapsuleTag, null)
}

/** A row on glass loses its opaque fill and keeps its press feedback: a ripple with nothing under it, one per view. */
internal fun rippleOnly(v: View, what: String) {
    val d = v.getTag(rippleOnlyTag) as? Drawable
        ?: RippleDrawable(ColorStateList.valueOf(DISC_RIPPLE), null, ColorDrawable(Color.WHITE)).also { v.setTag(rippleOnlyTag, it) }
    forceBg(v, d, what)
}

/** Photos pass under the picker's button and bar, so each theme takes WhatsApp's own surface as a see-through scrim, dark at night and light by day. */
internal fun overPhotosFill(v: View): Int = if (isNight(v)) REPLY_FROST else OVER_PHOTOS_LIGHT

/** WhatsApp's light surface at the weight of REPLY_FROST. */
private const val OVER_PHOTOS_LIGHT = 0x99F7F8FA.toInt()

private val attachBarTag = tagKey("wathemer-attach-bar")

/** The attach tray's bar as a drawable, since its host refuses a pane; forced so a fill WhatsApp sets later is swapped back. */
internal fun frostAttachBar(bar: View) {
    val bg = bar.getTag(attachBarTag) as? Drawable ?: run {
        // Reaches past the sides and the bottom, where the parent clips it, so only the top edge draws.
        val pad = bar.dp(CARD_RADIUS_DP).toInt()
        NoPadInset(
            FrostDrawable(
                bar, null, pad.toFloat(), overPhotosFill(bar),
                strokeWidth = chipRimWidth(bar), strokeColor = chipRim(bar),
                ignorePadding = true,
            ),
            -pad, 0, -pad, -pad,
        ).also { bar.setTag(attachBarTag, it) }
    }
    forceBg(bar, bg, "attach bar")
}

private val attachSendTag = tagKey("wathemer-attach-send")

/** The send glyph's ink on the day circle: WhatsApp's own dark. */
private const val ATTACH_SEND_INK_DAY = 0xFF0A1014.toInt()

/** The tray's round button as clear glass like the chat's send circle; the ripple stays and the glyph is set for glass unless [glyph] is off. */
internal fun frostAttachSend(btn: View, glyph: Boolean = true) {
    val bg = btn.getTag(attachSendTag) as? Drawable ?: RippleDrawable(
        ColorStateList.valueOf(DISC_RIPPLE),
        // Clamped to half the height at draw, so the square button comes out a circle.
        FrostDrawable(
            btn, null, Float.MAX_VALUE, chipTint(btn),
            strokeWidth = chipRimWidth(btn), strokeColor = chipRim(btn),
            ignorePadding = true,
        ),
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.WHITE)
        },
    ).also { btn.setTag(attachSendTag, it) }
    forceBg(btn, bg, "attach send")
    // Stock ink is made for the green disc, dark at night and white by day; on glass it flips.
    if (glyph) {
        (btn as? android.widget.ImageView)?.imageTintList =
            ColorStateList.valueOf(if (isNight(btn)) Color.WHITE else ATTACH_SEND_INK_DAY)
    }
}

/** A frost in a [size] square centred on [v]'s glyph, a press ripple bounded to it; reports no padding, so the glyph stays put. */
internal fun glyphDisc(v: View, size: Int, frost: FrostDrawable): Drawable? {
    if (v.width < size || v.height < size) return null
    val parent = v.parent as? ViewGroup ?: return null
    val at = PointF()
    if (!glyphCentre(parent, v, at)) return null
    // The glyph's place inside the view, from its place in the parent.
    val l = (at.x - v.left - size / 2f).roundToInt().coerceIn(0, v.width - size)
    val t = (at.y - v.top - size / 2f).roundToInt().coerceIn(0, v.height - size)
    val r = v.width - l - size
    val b = v.height - t - size
    frost.setRadius(size / 2f)
    val mask = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(Color.WHITE)
    }
    return RippleDrawable(ColorStateList.valueOf(DISC_RIPPLE), NoPadInset(frost, l, t, r, b), NoPadInset(mask, l, t, r, b))
}

/** The press ripple on a frosted disc. */
private const val DISC_RIPPLE = 0x2EFFFFFF

/** An inset that pads nothing: as a background it would otherwise pad the view's content in by its insets. */
internal class NoPadInset(d: Drawable, l: Int, t: Int, r: Int, b: Int) : InsetDrawable(d, l, t, r, b) {
    override fun getPadding(padding: Rect): Boolean {
        padding.set(0, 0, 0, 0)
        return false
    }
}

private val sheetBackTag = tagKey("wathemer-sheet-back")

/** iOS style: the attach sheet's close button in a glass circle on the sheet, as an iOS sheet has it. */
internal fun sheetBackFrost(toolbar: ViewGroup, navId: Int) {
    if (toolbar.getTag(sheetBackTag) != null) return
    toolbar.setTag(sheetBackTag, true)
    var mine: Drawable? = null
    var placedFor = -1L
    toolbar.addOnLayoutChangeListener { bar, _, _, _, _, _, _, _, _ ->
        runCatching {
            val nav = (bar as ViewGroup).findViewById<View>(navId) ?: return@runCatching
            if (nav.parent !== bar || nav.width <= 0 || nav.height <= 0) return@runCatching
            val key = (nav.width.toLong() shl 32) or nav.height.toLong()
            if (nav.background === mine && key == placedFor) return@runCatching
            val size = minOf((IOS_BUTTON_DP * nav.resources.displayMetrics.density).roundToInt(), nav.width, nav.height)
            val frost = FrostDrawable(
                nav, null, size / 2f, chipTint(nav),
                strokeWidth = chipRimWidth(nav), strokeColor = chipRim(nav),
                ignorePadding = true,
            )
            val bg = glyphDisc(nav, size, frost) ?: return@runCatching
            mine = bg
            placedFor = key
            nav.background = bg
        }.onFailure { logOnce("sheet close glass threw: $it") }
    }
}

/** The chip treatment, kept on layout. */
internal fun frostOnLayout(v: View, forceLabel: String? = null) {
    val sampled = onBareTab(v)
    runCatching { frost(v, forceLabel = forceLabel, sampled = sampled) }
    if (v.getTag(frostListenerTag) == null) {
        v.setTag(frostListenerTag, true)
        v.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
            runCatching { frost(view, forceLabel = forceLabel, sampled = sampled) }
        }
    }
}

/** Frost an accent button with its own colour at partial alpha: the dark label needs the contrast, and WDSButton ignores setTextColor. */
internal fun frostAccent(
    v: View,
    /** A label's padding is the air around its text and its stock fill covers the whole view, so the pill must too. */
    ignorePadding: Boolean = false,
) {
    applyAccentFrost(v, ignorePadding)
    if (v.getTag(accentFgTag) == null) {
        v.setTag(accentFgTag, true)
        v.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
            runCatching { applyAccentFrost(view, ignorePadding) }
        }
    }
}

private val accentFgTag = tagKey("wathemer-accent-fg")

private val accentColorTag = tagKey("wathemer-accent-color")

/** How much of the button's own colour survives in the glass. */
private const val ACCENT_ALPHA = 130

private fun applyAccentFrost(v: View, ignorePadding: Boolean) {
    var accent = v.getTag(accentColorTag) as? Int
    if (accent == null) {
        accent = sampleFill(v) ?: return       // not laid out yet; try again next layout
        v.setTag(accentColorTag, accent)
    }
    frost(
        v,
        tintOverride = Color.argb(
            ACCENT_ALPHA, Color.red(accent), Color.green(accent), Color.blue(accent),
        ),
        allowSquare = true,                    // add_members_icon is a circle
        ignorePadding = ignorePadding,
    )

    // frost()'s plain background set is not enough here: the button re-applies its own opaque fill, so route it through forceBg.
    (v.getTag(frostTag) as? Drawable)?.let { d ->
        val name = runCatching { v.resources.getResourceEntryName(v.id) }.getOrNull() ?: "accent"
        forceBg(v, d, name)
    }
}

/** A drawable's effective fill colour; drawn [FILL_SAMPLE_PX] square because a rounded rect drawn into 1x1 rounds away to nothing. */
private fun sampleFill(v: View): Int? {
    val d = v.background ?: return null
    if (v.width <= 0 || v.height <= 0) return null
    return runCatching {
        val saved = Rect(d.bounds)
        val n = FILL_SAMPLE_PX
        val bmp = Bitmap.createBitmap(
            n, n, Bitmap.Config.ARGB_8888,
        )
        // Scale the canvas, keep the view's real bounds: an icon-sized box makes the rounded rect degenerate and it renders nothing.
        val c = Canvas(bmp)
        c.scale(n.toFloat() / v.width, n.toFloat() / v.height)
        d.setBounds(0, 0, v.width, v.height)
        d.draw(c)
        d.bounds = saved
        val px = bmp.getPixel(n / 2, n / 2)
        bmp.recycle()
        if (Color.alpha(px) < 32) null else px  // a ripple with no fill tells us nothing
    }.getOrNull()
}

private const val FILL_SAMPLE_PX = 24

/** Recolours the shape inside WDSButton's own ripple; the mask layer keeps its colour or the ripple area shrinks. */
internal fun tintWdsShape(d: Drawable?, color: Int): Boolean {
    when (d) {
        null -> return false
        is RippleDrawable -> {
            for (i in 0 until d.numberOfLayers) {
                if (d.getId(i) == android.R.id.mask) continue
                if (tintWdsShape(runCatching { d.getDrawable(i) }.getOrNull(), color)) return true
            }
            return false
        }
        is InsetDrawable -> return tintWdsShape(d.drawable, color)
        is LayerDrawable -> {
            for (i in 0 until d.numberOfLayers) {
                if (tintWdsShape(runCatching { d.getDrawable(i) }.getOrNull(), color)) return true
            }
            return false
        }
        is GradientDrawable -> { d.setColor(color); return true }
        is ShapeDrawable -> { d.paint.color = color; d.invalidateSelf(); return true }
        else -> return false
    }
}

private val stockPadById = SparseArray<Rect>()

/** WhatsApp's own band padding, restated on the label because the band it came from is cleared. */
private const val UNREAD_PILL_PAD_DP = 6f

/** The label takes the cleared band's padding and drops its font padding, or the text sits low in its own pill. */
internal fun padUnreadPill(v: View) {
    val tv = v as? TextView ?: return
    if (tv.includeFontPadding) tv.includeFontPadding = false
    val want = v.dp(UNREAD_PILL_PAD_DP).toInt()
    // Only on a mismatch: setPadding asks for layout, and this runs from a layout callback.
    if (v.paddingTop == want && v.paddingBottom == want) return
    v.setPadding(v.paddingLeft, want, v.paddingRight, want)
}

private val stockPadScratch = Rect()

/** A view re-reads its padding from its fill unless it is explicit, and ours report none, so the stock inset is learned per id and set explicitly while the stock fill is on. */
internal fun keepStockPadding(v: View) {
    val id = v.id
    if (id == View.NO_ID) return
    val bg = v.background
    val stock = bg != null && bg !is FrostDrawable && bg.getPadding(stockPadScratch) && stockPadScratch.left + stockPadScratch.right > 0
    if (stock) (stockPadById[id] ?: Rect().also { stockPadById.put(id, it) }).set(stockPadScratch)
    val want = stockPadById[id] ?: return
    val differs = v.paddingLeft != want.left || v.paddingTop != want.top ||
        v.paddingRight != want.right || v.paddingBottom != want.bottom
    // Equal values request no layout, and a write from a layout callback only loops when they differ.
    if (!differs && !stock) return
    v.setPadding(want.left, want.top, want.right, want.bottom)
    if (differs) dropFrame(v)
}

/** The label was measured against the old inset, so this frame would show it clipped; returning false from pre-draw cancels the traversal instead of presenting it. */
private fun dropFrame(v: View) {
    val observer = v.viewTreeObserver ?: return
    if (!observer.isAlive) return
    observer.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
        override fun onPreDraw(): Boolean {
            runCatching {
                if (observer.isAlive) observer.removeOnPreDrawListener(this)
                else v.viewTreeObserver.removeOnPreDrawListener(this)
            }
            return false
        }
    })
}
