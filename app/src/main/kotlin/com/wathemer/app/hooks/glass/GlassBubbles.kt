// Chat bubbles. Rows carry no id and host no child, so the bubble drawable is replaced and the conversation list's own
// background draws the glass; nothing recorded inside a row may depend on its screen position.
package com.wathemer.app.hooks.glass

import android.app.Application
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.ListView
import com.wathemer.app.glass.BubbleColour
import com.wathemer.app.glass.BubbleColourOf
import com.wathemer.app.glass.BubbleGlassPainter
import com.wathemer.app.glass.BubbleMaskFields
import com.wathemer.app.glass.GlassBubbleBackground
import com.wathemer.app.glass.GlassBubbleDrawable
import com.wathemer.app.glass.GlassBubblePane
import com.wathemer.app.glass.GlassParams
import com.wathemer.app.glass.GlassShader
import com.wathemer.app.glass.GlintState
import com.wathemer.app.glass.MaskRef
import com.wathemer.app.glass.RectList
import com.wathemer.app.hooks.BubbleShapes
import com.wathemer.app.hooks.ChatBubbles
import com.wathemer.app.hooks.ChatThemes
import com.wathemer.app.hooks.ColorSeeds
import com.wathemer.app.hooks.ModulePrefs
import com.wathemer.app.hooks.dexkit.Deobfuscator
import com.wathemer.app.hooks.screens.ChatScreen
import com.wathemer.app.settings.prefs.GlassDefaults
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.util.FillGradient
import com.wathemer.app.util.GlassInk
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Bubble corner radius. Independent of the card radius slider; bubbles want their own. */
private const val BUBBLE_RADIUS_DP = 16f

/** Merged continuations keep this much corner; the shader's own corner smoothing softens it further. */
private const val BUBBLE_FLAT_RADIUS_DP = 4f

private var bubbleMergeOn = false

/** The corner radius of a glass bubble, px; the media frame clips with the same number. */
internal fun bubbleCornerPx(density: Float): Float = ChatScreen.bubbleRadiusDp(BUBBLE_RADIUS_DP) * density

/** One rasterising copy per side and variant, indexed side times two plus continuation; a shared base must not have its bounds moved. */
private val maskCopies = arrayOfNulls<Drawable>(4)

/** Follows the slider so the user's control still works; 5 heavier because a bubble transmits only wallpaper. */
private const val BUBBLE_TINT_BOOST = 5

private val bubbleTintColor: Int
    get() = glassTint((TINT_ALPHA + BUBBLE_TINT_BOOST).coerceIn(0, 255))

/** The strongest a user's colour tints a bubble, the selected chip's alpha; past it the glass reads as paint. */
private const val BUBBLE_COLOUR_CAP = 105

/** Each side's own colour on its glass, set once the hook is in with the switch on; null keeps the shared tint. */
private var colourIn: BubbleColour? = null
private var colourOut: BubbleColour? = null

/** A chat whose theme carries its own colours keeps the shared tint, as its text keeps its own colours. */
private val mainLookColours: (View) -> Boolean = { v -> ChatThemes.owner(v) == null }

/** Rim alpha for the bubbles and the stamped glass; the painter strokes it only where the light program is missing. */
internal const val BUBBLE_RIM_ALPHA = 46

/** The panes' recipe, field for field but the fringe; fresh per drawable, a shared GlassParams is last-writer-wins on bevelThickness. */
private fun bubbleParams(density: Float) = GlassParams(density).apply {
    refractionEnabled = true
    bevelFraction = BEVEL_FRACTION
    depthRatio = DEPTH_RATIO
    maxDisplacePx = DISPLACE_DP * density
    fresnelStrength = 0.5f
    cornerRadius = ChatScreen.bubbleRadiusDp(BUBBLE_RADIUS_DP) * density
    // No colour fringe on a bubble: its source is a pre-blurred copy, and the fringe costs two reads per pixel.
    dispersion = 0f
    // tintColor deliberately unset: it resolves after WhatsApp asks for this drawable, so a provider supplies it.
}

/** PRIORITY_HIGHEST so this result is the factory's last word; the user's bubble colours tint it only with their switch on. True once the hook is in. */
internal fun installBubbleGlass(app: Application): Boolean {
    val cl = app.classLoader
    // The resolver opens DexKit itself on a cache miss, so this never relies on BubbleColors or BubbleShapes having opened it.
    val dex = Deobfuscator
    val method = dex.loadBubbleDrawableMethod(app, cl) ?: run {
        XposedBridge.log("[$TAG] bubble drawable method unresolved; no bubble glass")
        return false
    }
    // Persist the lookup so the next launch is a cache hit.
    runCatching { dex.saveCache() }
    var left = 0
    var right = 0
    // The switch: a mask pack shapes the glass. Colour art is handed back as itself either way.
    var shapedOn = GlassDefaults.SHAPED_BUBBLES
    var tinted = false
    var inColour: BubbleColour? = null
    var outColour: BubbleColour? = null
    runCatching {
        val p = ModulePrefs.open()
        p.reload()
        left = p.getInt(Prefs.BUBBLE_LEFT_BG, 0)
        right = p.getInt(Prefs.BUBBLE_RIGHT_BG, 0)
        bubbleMergeOn = p.getBoolean(Prefs.KEY_GLASS_BUBBLE_MERGE, GlassDefaults.BUBBLE_MERGE)
        shapedOn = p.getBoolean(Prefs.KEY_GLASS_SHAPED_BUBBLES, GlassDefaults.SHAPED_BUBBLES)
        tinted = ModulePrefs.glassTintsBubbles(p)
        if (tinted) {
            inColour = bubbleColourOf(p, Prefs.BUBBLE_LEFT_BG)
            outColour = bubbleColourOf(p, Prefs.BUBBLE_RIGHT_BG)
        }
    }
    // The packs load under glass too: colour art is drawn as itself and, where the fused program runs, a mask side lends the glass its outline.
    val packs = BubbleShapes.installUnderGlass(app, cl, shapedOn && GlassShader.supported)
    XposedBridge.log(
        "[$TAG] bubble packs under glass: " +
            (if (packs) "in=${BubbleShapes.glassKind(2)} out=${BubbleShapes.glassKind(3)}" else "none") +
            " (shaped switch=$shapedOn)",
    )
    // A chat theme's own bubble shape reaches its glass through this hook; false with Chat themes off.
    val chatPacks = ChatBubbles.installUnderGlass(app, cl, method)
    // This line answers "the bubbles are not my colour": the colours reach the glass only with their switch on.
    XposedBridge.log(
        "[$TAG] bubble glass arming on ${method.name} " +
            "(prefs left=%08x right=%08x; colours tint the glass=%b in=%s out=%s; merge=%b)"
                .format(left, right, tinted, describe(inColour), describe(outColour), bubbleMergeOn),
    )
    XposedBridge.hookMethod(
        method,
        object : XC_MethodHook(PRIORITY_HIGHEST) {
            override fun afterHookedMethod(param: MethodHookParam) {
                // WA convention, as BubbleSide decodes it: 3 is outgoing, 2 incoming, anything else centred.
                val position = param.args.getOrNull(0) as? Int ?: return
                val density = app.resources.displayMetrics.density
                // Arg 1 is WA's own collapse state, named by its error string; 2 and 3 are the tail-less continuations.
                val collapse = param.args.getOrNull(1) as? Int ?: -1
                val continuation = collapse == 2 || collapse == 3
                // A chat whose theme names a shape for this side takes it over the main look's; null leaves the side to the main look.
                val own = if (chatPacks) ChatBubbles.glassSideOf(param.thisObject, position) else null
                val kind = own?.kind ?: BubbleShapes.glassKind(position)
                // Only a side's own bubble in WhatsApp's newer layout (arg 4) places its row's content: centred ones and decorations are drawn inside rows too.
                val places = (position == 2 || position == 3) && param.args.getOrNull(4) == true
                // A colour art side keeps the pack's own drawable with no glass over it; BubbleColors leaves shaped sides untinted.
                if (kind == BubbleShapes.GlassKind.ART) {
                    val art = if (own != null) BubbleShapes.packCopy(own.style, position, continuation) else BubbleShapes.packCopy(position, continuation)
                    if (art != null) {
                        // Rows that show no bubble ask the factory too; the art keeps off them, as the glass does.
                        param.result = GlassArtBubble(art, { currentRow }, ::isBubblelessRow, if (places) ::keepBubbleContent else null)
                        logOnce("bubble art kept under glass (position=$position)")
                        return
                    }
                }
                val shaped = kind == BubbleShapes.GlassKind.MASK
                var flag = if (bubbleMergeOn && (position == 2 || position == 3) && continuation) {
                    GlassBubblePane.FLAG_EXT or (if (position == 3) GlassBubblePane.FLAG_OUTGOING else 0)
                } else {
                    0
                }
                if (position == 3) flag = flag or GlassBubblePane.FLAG_SIDE_OUT
                if (position == 2) flag = flag or GlassBubblePane.FLAG_SIDE_IN
                if (continuation) flag = flag or GlassBubblePane.FLAG_CONT
                // The chat's shape rides in the flag, so the list's mark and the drawable's own path both find it.
                if (shaped) flag = flag or GlassBubblePane.FLAG_SHAPED or (if (own != null) GlassBubblePane.packFlag(own.style) else 0)
                // One shared tint for both sides, unless the switch lets each side's own colour tint its glass.
                val colour = colourOfSide(position)
                // Plain glass over WhatsApp's own inset, once the frame can tell media rows; a mask side pads by its pack, so its content stays.
                val shift = if (places && kind == BubbleShapes.GlassKind.NONE && MEDIA_FRAME_ARMED) contentShiftOf(param.result as? Drawable, density) else 0
                val bp = bubbleParams(density)
                param.result = GlassBubbleDrawable(
                    params = bp,
                    // A lambda, not a baked colour: the channel resolves after WhatsApp asks for this drawable.
                    tint = { bubbleTintColor },
                    density = density,
                    rimColor = glassTint(BUBBLE_RIM_ALPHA),
                    rimWidth = density,
                    // Resolved through the row's own window: a chat with its own wallpaper must not sample another's.
                    source = { host -> wallpaperRecordOf(host) },
                    rowProvider = { currentRow },
                    // A copy is stored: bounds is the drawable's live Rect and WhatsApp mutates it for the next row.
                    report = { row, bounds, f, mirrored ->
                        // Stored at rest: the swipe offset is subtracted here and collectBubbleRects adds the live one back.
                        val dx = rowDisplacement(row).toInt()
                        val cur = bubbleBoundsByRow[row]
                        if (cur == null) {
                            bubbleBoundsByRow[row] =
                                BubbleMark(
                                    Rect(bounds).also { it.offset(-dx, 0) },
                                    row.height,
                                    f,
                                )
                        } else {
                            if (cur.rect.left != bounds.left - dx || cur.rect.right != bounds.right - dx ||
                                cur.rect.top != bounds.top || cur.rect.bottom != bounds.bottom
                            ) {
                                cur.rect.set(bounds)
                                cur.rect.offset(-dx, 0)
                            }
                            cur.rowH = row.height
                            cur.flag = f
                        }
                        if (places) placeBubbleContent(row, shift, mirrored)
                    },
                    listDraws = { row -> bubbleBackgroundActive() && row.parent === convListRef?.get() },
                    flag = flag,
                    flatRadiusPx = ChatScreen.bubbleFlatDp(if (bubbleMergeOn) BUBBLE_FLAT_RADIUS_DP else 0f) * density,
                    maskFor = if (shaped) ::bubbleMaskFor else null,
                    ios = if (IOS_STYLE) ::iosGlassFor else null,
                    fit = if (MEDIA_FRAME_ARMED) ::fitToFrame else null,
                    colour = colour,
                    colourHere = if (colour != null) mainLookColours else null,
                )
                logOnce("bubble glass applied (position=$position${if (shaped) ", shaped" else ""})")
            }
        },
    )
    // Only once the hook is in, so a missing hook never leaves an ink for glass that is not drawn.
    colourIn = inColour
    colourOut = outColour
    armBubbleContent()
    return true
}

/** One side's colour on its glass from the store, capped and a step off the seeds; null when the side has none. */
private fun bubbleColourOf(p: SharedPreferences, key: String): BubbleColour? {
    val from = p.getInt(key, 0)
    if (from == 0) return null
    val g = FillGradient.read(key, glass = true) { p.getInt(it, 0) }
    return BubbleColour(
        from = capColour(from),
        to = if (g != null) capColour(g.to) else 0,
        gradient = g != null,
        screen = g?.mode == FillGradient.MODE_SCREEN,
        dir = g?.dir ?: FillGradient.DIR_DOWN,
    )
}

/** Alpha held to [BUBBLE_COLOUR_CAP]; the seed step keeps the colour where a fallback draws it through Paint.setColor. */
private fun capColour(argb: Int): Int {
    val capped = (minOf(argb ushr 24, BUBBLE_COLOUR_CAP) shl 24) or (argb and 0xFFFFFF)
    return ColorSeeds.dodgeDayCollision(ColorSeeds.dodgeCollision(capped, emptyList()), emptyList())
}

/** The user's colour for a bubble of WhatsApp's [position]: 3 outgoing, 2 incoming; a centred row has none. */
private fun colourOfSide(position: Int): BubbleColour? = when (position) {
    3 -> colourOut
    2 -> colourIn
    else -> null
}

/** The same by the side bits of a bubble's flag, for the list's layer. */
private fun colourOfFlag(flag: Int): BubbleColour? = when {
    (flag and GlassBubblePane.FLAG_SIDE_OUT) != 0 -> colourOut
    (flag and GlassBubblePane.FLAG_SIDE_IN) != 0 -> colourIn
    else -> null
}

/** For the install log: a colour, and for a gradient its second stop and behaviour. */
private fun describe(c: BubbleColour?): String = when {
    c == null -> "none"
    !c.gradient -> "%08x".format(c.from)
    else -> "%08x>%08x %s".format(c.from, c.to, if (c.screen) "screen" else "inside")
}

/** A middle grey assumed behind the glass until the wallpaper's own is known. */
private const val UNKNOWN_BACKDROP = 0.5f

/** Bubble half sizes, dp, that New Glass Style's estimate covers: a one-line bubble and a large one, whose fills differ. */
private val IOS_INK_HALF_DP = floatArrayOf(18f, 60f)

/** Each side's ink in light and in dark mode, for the luma it was worked out at; 0 is not yet. */
private val inkCache = IntArray(4)
private var inkCacheLuma = Float.NaN

/** The ink message text takes on [outgoing]'s coloured glass in [v]'s window; 0 when that side keeps the shared tint or shows colour art. */
internal fun glassBubbleInk(v: View, outgoing: Boolean): Int {
    val c = (if (outgoing) colourOut else colourIn) ?: return 0
    // Colour art is drawn as itself with no glass under it, so its text keeps WhatsApp's colour.
    if (sideKind(v, outgoing) == BubbleShapes.GlassKind.ART) return 0
    val luma = glassBackdropLuma
    if (luma != inkCacheLuma) {
        inkCache.fill(0)
        inkCacheLuma = luma
    }
    val slot = (if (outgoing) 2 else 0) + (if (isNight(v)) 1 else 0)
    val cached = inkCache[slot]
    if (cached != 0) return cached
    val g = if (luma >= 0f) luma / 255f else UNKNOWN_BACKDROP
    return GlassInk.pick(c.from, c.to, c.gradient, backdropsFor(v, g)).also { inkCache[slot] = it }
}

/** The kind the hook gives [outgoing]'s side in [v]'s chat: the chat's own shape before the main look's, by the hook's rule. */
private fun sideKind(v: View, outgoing: Boolean): BubbleShapes.GlassKind {
    val own = if (ChatBubbles.reachesOwner()) ChatThemes.of(v)?.glassSide(outgoing) else null
    return own?.kind ?: BubbleShapes.glassKind(if (outgoing) 3 else 2)
}

/** What the glass shows over a grey [g] before the colour lies on it, in this window's glass style. */
private fun backdropsFor(v: View, g: Float): FloatArray {
    val ios = iosGlassFor(v)
    if (ios == null) {
        val ceil = GlassShader.capCeil(GlassParams.defaultBrightCap)
        return floatArrayOf(
            GlassInk.waGrade(
                g, GlassParams.defaultTransGamma, GlassParams.defaultBloom, GlassParams.defaultBloomThreshold, ceil, GlassShader.capKnee(ceil),
            ),
        )
    }
    val f = ios.fillColor
    val fillGrey = (0.2126f * ((f shr 16) and 0xFF) + 0.7152f * ((f shr 8) and 0xFF) + 0.0722f * (f and 0xFF)) / 255f
    val ambient = BubbleGlassPainter.ambientFor(ios, g)
    return FloatArray(IOS_INK_HALF_DP.size) { i ->
        GlassInk.iosGrade(g, ios.tone, fillGrey, ios.fillOpacityAt(IOS_INK_HALF_DP[i]), ios.dim, ambient)
    }
}

private val innerRoundTag = tagKey("wathemer-inner-round")

/** Inner corner slightly tighter than the bubble's so the arcs look parallel; rows recycle, so the paint is idempotent. */
internal fun roundInnerSurface(v: View, what: String) {
    // clipChildren=false is WhatsApp saying content overflows this box; an outline clip cuts it off instead.
    if ((v as? ViewGroup)?.clipChildren == false) return
    val r = (ChatScreen.bubbleRadiusDp(BUBBLE_RADIUS_DP) - 4f).coerceAtLeast(2f) * v.resources.displayMetrics.density
    if (v.outlineProvider !is InnerRound) {
        v.outlineProvider = InnerRound(r)
        v.clipToOutline = true
        logOnce("inner surface rounded: $what")
    }
    v.invalidateOutline()
    if (v.getTag(innerRoundTag) == null) {
        v.setTag(innerRoundTag, true)
        v.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ -> view.invalidateOutline() }
    }
}

/** Weak keys, rows recycle; only the row-relative rect is cached, the screen position is re-read every frame. */
internal val bubbleBoundsByRow = WeakHashMap<View, BubbleMark>()

/** rowH is a staleness check: a re-bound row re-reports, so a height mismatch means do not trust the rect. */
internal class BubbleMark(val rect: Rect, var rowH: Int, var flag: Int) {
    /** The pack silhouette for the current size and variant, and the stamp it was built for; a match returns it, null included. */
    var mask: MaskRef? = null
    var maskStamp = -1L
}

/** Roots whose rows carry no bubble: a sticker draws bare, a video note draws a circle. */
internal var bubblelessRootIds = IntArray(0)

private val bubblelessRowCache = WeakHashMap<View, Boolean>()

/** Painting a bubble for these puts a slab where WhatsApp shows none. */
internal fun isBubblelessRow(row: View): Boolean {
    if (bubblelessRootIds.isEmpty()) return false
    bubblelessRowCache[row]?.let { return it }
    val found = bubblelessRootIds.any { row.findViewById<View>(it) != null }
    bubblelessRowCache[row] = found
    return found
}

internal var convBubbleBgRef: WeakReference<GlassBubbleBackground>? = null

private val bubbleRowAt = IntArray(2)

private val bubbleRectScratch = RectF()

private fun bubbleBackgroundActive(): Boolean = convBubbleBgRef?.get()?.active == true

/** The list's own background draws every bubble's glass: in-row glass freezes on scroll, and a pane beside the list misses the overscroll stretch. */
internal fun ensureBubbleBackground(list: AbsListView) {
    val existing = convBubbleBgRef?.get()
    if (existing != null && existing.serves(list) && existing.active) return
    // Whatever came before is superseded: released, or its pre-draw would keep collecting this list's rows into the old chat.
    existing?.release()
    val density = list.resources.displayMetrics.density
    val bg = GlassBubbleBackground(list)
    bg.params = bubbleParams(density)
    bg.params.ios = iosGlassFor(list)
    bg.tint = { bubbleTintColor }
    // The list is its own backdrop host; convFooterRef can be null and depends on discovery order.
    bg.backdrop = { bubbleBackdrop(list) }
    bg.placement = { bubblePlacement(list) }
    bg.dim = { bubbleDimOf(list) }
    bg.rimColor = glassTint(BUBBLE_RIM_ALPHA)
    bg.rimWidth = density
    bg.collect = { out -> collectBubbleRects(out) }
    if ((colourIn != null || colourOut != null) && mainLookColours(list)) bg.colourOf = BubbleColourOf(::colourOfFlag)
    bg.flatRadiusPx = ChatScreen.bubbleFlatDp(if (bubbleMergeOn) BUBBLE_FLAT_RADIUS_DP else 0f) * density
    // Rotation, split screen and folds resize the list; the bitmap survives, the mapping does not.
    bg.onGeometryChanged = { markWallpaperGeometryDirty() }
    bg.install()
    convBubbleBgRef = WeakReference(bg)
    // One forced re-record: pre-hook rows never reported, and rows before this painted their own glass.
    for (i in 0 until list.childCount) list.getChildAt(i)?.invalidate()
    XposedBridge.log("[$TAG] bubble glass installed as the conversation list's background")
}

/** The row never moves during a swipe; a descendant carries the translation, first non-zero wins. */
private fun rowDisplacement(v: View, depth: Int = 0): Float {
    if (v.translationX != 0f) return v.translationX
    if (v is ViewGroup && depth < 3) {
        for (c in 0 until v.childCount) {
            val r = rowDisplacement(v.getChildAt(c) ?: continue, depth + 1)
            if (r != 0f) return r
        }
    }
    return 0f
}

/** What [readRowBubble] last found: the bubble's screen rect, its corner flag and its pack silhouette. */
private val bubbleOnScreen = RectF()
private var readFlag = 0
private var readRef: MaskRef? = null

/** One row's bubble as the collector reads it, into [bubbleOnScreen], [readFlag] and [readRef]; false when the row shows none. */
private fun readRowBubble(row: View, density: Float): Boolean {
    if (row.height <= 0 || row.visibility != View.VISIBLE) return false
    val mark = bubbleBoundsByRow[row] ?: return false
    // See BubbleMark: a height mismatch means re-bound and not yet re-reported, so the rect is not trusted.
    if (mark.rowH != row.height) return false
    if (isBubblelessRow(row)) return false
    // A shaped bubble keeps its whole box: WhatsApp draws a pack's overhang past the row, so this must too.
    val shaped = (mark.flag and GlassBubblePane.FLAG_SHAPED) != 0
    var flag = mark.flag
    if (shaped) {
        bubbleRectScratch.set(mark.rect)
    } else {
        GlassBubbleDrawable.clamp(mark.rect, row.height, density, 2f * density, bubbleRectScratch)
        // A framed row takes its edge from the media, and a joined one keeps all four corners round, which the clip can do in one analytic rrect.
        if (MEDIA_FRAME_ARMED && fitToFrame(row, mark.rect, bubbleRectScratch)) flag = flag and GlassBubblePane.FLAG_EXT.inv()
    }
    if (bubbleRectScratch.width() <= 0f || bubbleRectScratch.height() <= 0f) return false
    readRef = if (shaped) maskOf(mark) else null
    readFlag = flag
    row.getLocationOnScreen(bubbleRowAt)
    val swipeDx = rowDisplacement(row)
    bubbleOnScreen.set(
        bubbleRowAt[0] + bubbleRectScratch.left + swipeDx,
        bubbleRowAt[1] + bubbleRectScratch.top,
        bubbleRowAt[0] + bubbleRectScratch.right + swipeDx,
        bubbleRowAt[1] + bubbleRectScratch.bottom,
    )
    return true
}

/** Rebuilt per frame, no allocation; a row with no mark has not drawn since the hook armed and is skipped. */
private fun collectBubbleRects(out: RectList) {
    val list = convListRef?.get() ?: return
    val density = list.resources.displayMetrics.density
    for (i in 0 until list.childCount) {
        val row = list.getChildAt(i) ?: continue
        if (!readRowBubble(row, density)) continue
        out.add(bubbleOnScreen.left, bubbleOnScreen.top, bubbleOnScreen.right, bubbleOnScreen.bottom, readFlag, readRef)
    }
    // Deliberately no frame driver: report stores rest, swipeDx re-adds the offset; do not re-add a per-frame invalidate.
}

/** [row]'s bubble for a glint: its screen rect, corner flag and pack silhouette into [into]; false when the row shows no bubble. */
internal fun glintBubbleOf(row: View, into: GlintState): Boolean {
    if (!readRowBubble(row, row.resources.displayMetrics.density)) return false
    into.rect.set(bubbleOnScreen)
    into.flag = readFlag
    into.mask = readRef
    return true
}

/** The mark's field for its size and variant; a recycled row changes variant at the same size, so the stamp carries both. */
private fun maskOf(mark: BubbleMark): MaskRef? {
    val w = mark.rect.width()
    val h = mark.rect.height()
    val variant = mark.flag and (GlassBubblePane.FLAG_SIDE_OUT or GlassBubblePane.FLAG_CONT or GlassBubblePane.PACK_MASK)
    val stamp = (w.toLong() shl 40) or (h.toLong() shl 20) or variant.toLong()
    if (mark.maskStamp == stamp) return mark.mask
    mark.maskStamp = stamp
    mark.mask = bubbleMaskFor(mark.flag, w, h)
    return mark.mask
}

/** One rasterising copy per chat pack, side and variant, keyed past the main look's four so two chats never share a field. */
private val chatMaskCopies = HashMap<Int, Drawable>()

/** The pack silhouette for one bubble: side, variant and the flag's pack pick the nine-patch, the size picks the texture. */
private fun bubbleMaskFor(flag: Int, w: Int, h: Int): MaskRef? {
    val dir = if ((flag and GlassBubblePane.FLAG_SIDE_OUT) != 0) 3 else 2
    val cont = (flag and GlassBubblePane.FLAG_CONT) != 0
    val idx = (if (dir == 3) 2 else 0) + (if (cont) 1 else 0)
    val pack = GlassBubblePane.packOf(flag)
    val key = if (pack == 0) idx else pack * 4 + idx
    val nine = maskCopyOf(pack, dir, cont, idx, key) ?: return null
    val field = BubbleMaskFields.fieldFor(key, nine, w, h) ?: return null
    return MaskRef(field, w, h)
}

/** The main look's copy for the side and variant, or the chat's own when the flag names a pack. */
private fun maskCopyOf(pack: Int, dir: Int, cont: Boolean, idx: Int, key: Int): Drawable? =
    if (pack == 0) {
        maskCopies[idx] ?: BubbleShapes.packCopy(dir, cont)?.also { maskCopies[idx] = it }
    } else {
        chatMaskCopies[key] ?: BubbleShapes.packCopy(pack, dir, cont)?.also { chatMaskCopies[key] = it }
    }

/** The row being drawn; plain field, written and read on the UI thread inside one draw pass. */
internal var currentRow: View? = null

/** A bubble cannot learn its own position (null callback, identity matrix); the row hooks record it instead. */
private var rowHookInstalled = false

/** ListView overrides drawChild, hook that exact method; onDraw runs before child dispatch, so the recorded row is right. */
@Synchronized
internal fun ensureRowHook() {
    if (rowHookInstalled) return
    rowHookInstalled = true
    // One runCatching per hook: a single guard would take three features down with one failed resolve.
    runCatching {
        XposedHelpers.findAndHookMethod(
            ListView::class.java, "drawChild",
            Canvas::class.java, View::class.java, Long::class.javaPrimitiveType,
            object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (param.thisObject !== convListRef?.get()) return
                    currentRow = param.args[1] as? View
                }

                override fun afterHookedMethod(param: MethodHookParam) {
                    if (param.thisObject !== convListRef?.get()) return
                    currentRow = null
                }
            },
        )
        XposedBridge.log("[$TAG] row hook installed on ListView.drawChild")
    }.onFailure { XposedBridge.log("[$TAG] row hook (drawChild) failed: $it") }

    runCatching {
        // The path that skips drawChild; View.draw, not updateDisplayListIfDirty, whose fast path never re-runs onDraw.
        XposedHelpers.findAndHookMethod(
            View::class.java, "draw", Canvas::class.java,
            object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val v = param.thisObject as? View ?: return
                    if (v.parent === lockHostRef?.get()) {
                        lockPillDrawing = true
                        lockPillW = v.width
                        lockPillH = v.height
                    }
                    if (v.parent === convListRef?.get() || isLoneMessageRow(v)) currentRow = v
                    if (currentRow == null) return
                    // Each nested draw gets its own flag, so a fill is attributed to the view that drew it, not an ancestor.
                    if (msgSelDepth < msgSelDrewStack.size) {
                        msgSelDrewStack[msgSelDepth] = msgSelDrewThisRecord
                    }
                    msgSelDepth++
                    msgSelDrewThisRecord = false
                }

                override fun afterHookedMethod(param: MethodHookParam) {
                    val v = param.thisObject as? View ?: return
                    val row = currentRow
                    if (row != null) {
                        val drew = msgSelDrewThisRecord
                        msgSelDepth--
                        msgSelDrewThisRecord =
                            if (msgSelDepth in msgSelDrewStack.indices) {
                                msgSelDrewStack[msgSelDepth]
                            } else {
                                false
                            }
                        latchMsgSelection(v, row, drew)
                    }
                    if (v.parent === convListRef?.get() || isLoneMessageRow(v)) currentRow = null
                    if (v.parent === lockHostRef?.get()) lockPillDrawing = false
                }
            },
        )
        XposedBridge.log("[$TAG] row hook installed on View.draw(Canvas)")
    }.onFailure { XposedBridge.log("[$TAG] row hook (View.draw) failed: $it") }

    runCatching {
        // A separate job from View.draw, and neither hook covers the other; without this one a second selected message stays a flat slab.
        XposedHelpers.findAndHookMethod(
            View::class.java, "updateDisplayListIfDirty",
            object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val v = param.thisObject as? View ?: return
                    if (v.parent !== convListRef?.get() && !isLoneMessageRow(v)) return
                    currentRow = v
                }

                override fun afterHookedMethod(param: MethodHookParam) {
                    val v = param.thisObject as? View ?: return
                    if (v.parent !== convListRef?.get() && !isLoneMessageRow(v)) return
                    currentRow = null
                }
            },
        )
        XposedBridge.log("[$TAG] row hook installed on View.updateDisplayListIfDirty")
    }.onFailure { XposedBridge.log("[$TAG] row hook (updateDisplayListIfDirty) failed: $it") }

    installMessageSelectionShape()
}

/** A message row outside a chat, Message info's or a Starred or Kept one; a row to these hooks so its bubble glass can find its place. */
private fun isLoneMessageRow(v: View): Boolean =
    v.parent != null && (v.parent === messageInfoCenterRef?.get() || isMessageListRow(v))

/** A row of a conversation's list or of Message info, Starred or Kept; a list is any ListView, since the chat's own is known only after its first layout. */
internal fun isMessageRow(v: View): Boolean {
    val p = v.parent ?: return false
    return p is AbsListView || p === convListRef?.get() || isLoneMessageRow(v)
}

/** Starred's and Kept's lists, whose rows are messages outside a chat; a few weak slots, compared on every draw. */
private val messageListRefs = arrayOfNulls<WeakReference<View>>(3)

private var messageListNext = 0

private val messageListWatchTag = tagKey("wathemer-message-list-watch")

private fun isMessageListRow(v: View): Boolean {
    val p = v.parent ?: return false
    for (r in messageListRefs) if (r != null && r.get() === p) return true
    return false
}

/** Starred's or Kept's list: its rows place their own bubble glass as a chat's would, and every scroll re-records them. */
internal fun registerMessageList(list: ViewGroup) {
    ensureRowHook()
    if (messageListRefs.none { it?.get() === list }) {
        messageListRefs[messageListNext] = WeakReference(list)
        messageListNext = (messageListNext + 1) % messageListRefs.size
        XposedBridge.log("[$TAG] message list rows take their own bubble glass (${list.javaClass.simpleName})")
    }
    if (list.getTag(messageListWatchTag) == null) {
        list.setTag(messageListWatchTag, true)
        ListRowsMoveWatch(list).arm()
    }
    // Rows recorded before this have no place, so each records once more.
    for (i in 0 until list.childCount) list.getChildAt(i)?.invalidate()
}

/** Reset per record and latched at its end, so it describes this record only. */
internal var msgSelDrewThisRecord = false

/** One flag per nested draw, so a fill lands on the view that drew it. */
private val msgSelDrewStack = BooleanArray(64)

private var msgSelDepth = 0
