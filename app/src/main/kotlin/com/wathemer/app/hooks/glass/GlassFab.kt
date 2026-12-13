// The floating buttons and the nav pill. WDSFab ignores its tint setters, so the A03/A04 fields are
// the way in; the pill is floated by a negative top margin that hands its space to id/content.
package com.wathemer.app.hooks.glass

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewPropertyAnimator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import com.wathemer.app.glass.FrostDrawable
import com.wathemer.app.glass.GlassView
import com.wathemer.app.glass.IosRecipe
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.WaIds
import com.wathemer.app.hooks.WaeCompat
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.WeakHashMap

@Volatile internal var fabIds: IntArray = IntArray(0)

/** The buttons WaEnhancer's Floating Bottom Bar leaves where WhatsApp put them, which take its lift from us. */
@Volatile internal var waeUnmovedFabIds: IntArray = IntArray(0)

/** The gap WaEnhancer keeps between its bar and the buttons it lifts. */
private const val WAE_FAB_GAP_DP = 8f

private val chatFabTag = tagKey("wathemer-chat-fab")

/** The chat's floating discs sit over the bubbles, so the pane captures the list live, inside the disc's own frame; [named] is a disc whose circle arrives after attach. */
internal fun glassChatFab(fab: View, label: String, named: View? = null) {
    val host = fab as? FrameLayout ?: return
    if (host.getTag(chatFabTag) != null) return
    host.setTag(chatFabTag, true)
    // The circle is the image's own background; the glyph is a separate src and survives the clear.
    var disc: View? = named
    if (disc == null) for (i in 0 until host.childCount) {
        val c = host.getChildAt(i)
        if (c is ImageView && c.background != null) {
            disc = c
            break
        }
    }
    val d = disc ?: return
    clearBg(d, label)
    val glass = GlassView(host.context).apply {
        // Through the fab's own window, never a conv ref: stacked Conversations re-point those at the topmost.
        backdrop = host.rootView?.findViewById(android.R.id.list)
        underlay = wallpaperUnderlay(host)
        params.apply {
            downsample = DOWNSAMPLE
            blurRadius = host.dp(BLUR_DP)
            refractionEnabled = true
            bevelFraction = BEVEL_FRACTION
            depthRatio = DEPTH_RATIO
            maxDisplacePx = host.dp(DISPLACE_DP)
            fresnelStrength = 0.5f
            tintColor = glassTintColor
            ios = iosGlassFor(host)
        }
    }
    host.addView(glass, 0, FrameLayout.LayoutParams(0, 0))
    val sync = Runnable {
        if (d.width <= 0 || d.height <= 0) return@Runnable
        // Re-read each pass: a chat keeps its panes when WhatsApp turns light or dark.
        glass.params.ios = iosGlassFor(host)
        host.rootView?.findViewById<View>(android.R.id.list)?.let { l ->
            // Resolve, don't remember: the list can be replaced under the pane; an ancestor is refused per capture.
            if (glass.backdrop !== l) glass.backdrop = l
        }
        val lp = glass.layoutParams as? FrameLayout.LayoutParams ?: return@Runnable
        if (lp.width != d.width || lp.height != d.height ||
            lp.leftMargin != d.left || lp.topMargin != d.top
        ) {
            lp.width = d.width
            lp.height = d.height
            lp.leftMargin = d.left
            lp.topMargin = d.top
            glass.layoutParams = lp
            glass.params.cornerRadius = minOf(d.width, d.height) / 2f
        }
    }
    d.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> sync.run() }
    host.post(sync)
    glass.pressSource = d
    XposedBridge.log("[$TAG] $label disc glassed")
}

/** Float the nav as a pill. The negative top margin is what puts rows behind the pill, an accepted tab-switch cost, not a shader problem. */
internal fun floatNav(container: View) {
    if (container.getTag(doneTag) != null) return
    container.setTag(doneTag, true)
    // Captured outside the listener below: it removes itself after one layout, the anchor is needed for the pane's life.
    navHostRef = WeakReference(container)
    registerFadeOnHide(container)

    container.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
        override fun onLayoutChange(
            v: View, l: Int, t: Int, r: Int, b: Int,
            ol: Int, ot: Int, or_: Int, ob: Int,
        ) {
            val h = b - t
            val lp = v.layoutParams as? ViewGroup.MarginLayoutParams ?: return
            if (h <= 0 || lp.topMargin < 0) return          // already floated
            v.removeOnLayoutChangeListener(this)

            val d = v.resources.displayMetrics.density
            val side = (16 * d).toInt()
            val lift = (16 * d).toInt()

            if (WaeCompat.floatingBar) {
                // WaEnhancer's bar is the tab bar here: the cards leave its room, and nothing floats.
                bottomInset = h + lift
                syncListCard()
                applyLifts()
                XposedBridge.log("[$TAG] nav not floated: WaEnhancer's Floating Bottom Bar holds the tab bar")
                return
            }
            v.setTag(navMarginsTag, intArrayOf(lp.leftMargin, lp.topMargin, lp.rightMargin, lp.bottomMargin))

            lp.leftMargin = side
            lp.rightMargin = side
            lp.bottomMargin = lift
            lp.topMargin = -(h + lift)
            v.layoutParams = lp

            bottomInset = h + lift
            navGeom = intArrayOf(side, h, lift)
            // bottomInset before syncListCard, or the card bails and waits for the next global layout.
            syncListCard()
            applyLifts()
            injectNavGlass()

            XposedBridge.log(
                "[$TAG] nav floated: h=$h side=$side lift=$lift topMargin=${lp.topMargin}"
            )
        }
    })
    container.requestLayout()
}

/** The container's margins as WhatsApp laid them, to give back when WaEnhancer's bar takes the tab bar. */
private val navMarginsTag = tagKey("wathemer-nav-margins")

/** WaEnhancer's Floating Bottom Bar moved the tab bar: give the margins back, drop the pill's glass and stop lifting the buttons. */
internal fun standDownForFloatingBar(bar: View) {
    if (!WaeCompat.enabled || WaeCompat.floatingBar) return
    val container = navHostRef?.get() ?: return
    val content = contentRef?.get() ?: return
    // All three in one window, so a stale reference to another window never reads as a move.
    val root = container.rootView
    if (bar.rootView !== root || content.rootView !== root) return
    // It moved either with its container (Business, older builds) or out of it (the wrapper inside the container moved).
    val kept = container.parent === content.parent
    if (kept && isAncestorOf(container, bar)) return
    WaeCompat.noteFloatingBar()
    // A container that moved carries WaEnhancer's own margins; only one left in place still holds ours.
    if (kept) runCatching { restoreNavMargins(container) }.onFailure { HookLog.fail("compat/floatingBar", it) }
    runCatching {
        for (ref in listOf(navGlassRef, navShadowRef)) {
            val pane = ref?.get() ?: continue
            (pane.parent as? ViewGroup)?.removeView(pane)
        }
    }.onFailure { HookLog.fail("compat/floatingBar", it) }
    navGlassRef = null
    navShadowRef = null
    navGeom = null
    fabLift.clear()
    HookLog.hit("compat/floatingBar", "the tab bar is WaEnhancer's")
}

private fun restoreNavMargins(container: View) {
    val saved = container.getTag(navMarginsTag) as? IntArray ?: return
    val lp = container.layoutParams as? ViewGroup.MarginLayoutParams ?: return
    lp.leftMargin = saved[0]
    lp.topMargin = saved[1]
    lp.rightMargin = saved[2]
    lp.bottomMargin = saved[3]
    container.layoutParams = lp
}

/** A pane behind the nav pill, in id/content; an opaque user nav colour still wins and stays pill-shaped. */
internal fun injectNavGlass() {
    val parent = contentRef?.get() ?: return
    if (!parent.isAttachedToWindow) return
    val backdrop = pagerHolderRef?.get() ?: return
    val g = navGeom ?: return
    if (navGlassRef?.get()?.parent === parent) {
        // Re-bind even when present: floatNav re-runs per nav recreation and the pane would stay tied to the old one (see [injectSearchPanel]).
        navGlassRef?.get()?.let { pane -> navHostRef?.get()?.let { bindPane(pane, it, "nav pill") } }
        navShadowRef?.get()?.let { s -> navHostRef?.get()?.let { bindPane(s, it, "nav shadow") } }
        if (IOS_STYLE) runCatching { GlassNavLens.attachBand(parent) }
            .onFailure { XposedBridge.log("[$TAG] nav lens band threw: $it") }
        if (IOS_STYLE) (navGlassRef?.get() as? GlassView)?.let { pane -> runCatching { GlassNavRow.attach(pane) } }
        return
    }

    val side = g[0]
    val h = g[1]
    val lift = g[2]

    val glass = GlassView(parent.context).apply {
        this.backdrop = backdrop
        this.underlay = wallpaperUnderlay(backdrop)
        params.apply {
            downsample = DOWNSAMPLE
            blurRadius = parent.dp(BLUR_DP)
            cornerRadius = h / 2f
            refractionEnabled = true
            bevelFraction = BEVEL_FRACTION
            depthRatio = DEPTH_RATIO
            maxDisplacePx = parent.dp(DISPLACE_DP)
            fresnelStrength = 0.5f
            tintColor = glassTintColor
            // Under Immersive Navbar it sits over the card as a dialog sits over content, so it takes the dialogs' recipe.
            if (IMMERSIVE_NAV) overGlass(parent)
            // iOS style: Apple's tab bar glass, light or dark with WhatsApp.
            if (IOS_STYLE) ios = if (isNight(parent)) IosRecipe.TAB_BAR_DARK else IosRecipe.TAB_BAR_LIGHT
        }
    }
    val lp = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, h).apply {
        leftMargin = side
        rightMargin = side
        bottomMargin = lift
        gravity = Gravity.BOTTOM
    }
    parent.addView(glass, parent.indexOfChild(backdrop) + 1, lp)
    navGlassRef = WeakReference(glass)
    if (IOS_STYLE) runCatching { injectIosBarShadow(parent, glass, side, h, lift) }
        .onFailure { XposedBridge.log("[$TAG] nav shadow threw: $it") }
    // The held lens: a band over the whole Activity, so it draws above the tabs it magnifies.
    if (IOS_STYLE) runCatching { GlassNavLens.attachBand(parent) }
        .onFailure { XposedBridge.log("[$TAG] nav lens band threw: $it") }
    // The tab row on the bar's own glass: the pill, the lens's light and the vibrant tabs.
    if (IOS_STYLE) runCatching { GlassNavRow.attach(glass) }
        .onFailure { XposedBridge.log("[$TAG] nav row threw: $it") }
    // Bound to the nav container, not the parent: id/content stays on screen during search, which stranded this pane.
    navHostRef?.get()?.let { bindPane(glass, it, "nav pill") }
    XposedBridge.log("[$TAG] nav glass restored (h=$h side=$side lift=$lift, pill r=${h / 2})")
}

private var navShadowRef: WeakReference<View>? = null

/** iOS style's swell on the bar's glass, its shadow and WhatsApp's own bar: [growX] and [growY] px a side, leaning [lean] px towards the lens; zeros put them back. */
internal fun swellIosBar(growX: Float, growY: Float, lean: Float) {
    val pane = navGlassRef?.get()
    val w = pane?.width ?: 0
    val h = pane?.height ?: 0
    if (pane == null || w <= 0 || h <= 0) {
        swellWhatsAppBar(1f, 1f, 0f)
        return
    }
    val sx = 1f + 2f * growX / w
    val sy = 1f + 2f * growY / h
    swellView(pane, sx, sy, lean)
    navShadowRef?.get()?.let { swellView(it, sx, sy, lean) }
    swellWhatsAppBar(sx, sy, lean)
}

private var swelledBarRef: WeakReference<View>? = null
private var barRestScaleX = 1f
private var barRestScaleY = 1f
private var barRestTx = 0f

/** WhatsApp's bar takes the same swell, so its badges and photo icons grow with the glass; its own values come back at rest. */
private fun swellWhatsAppBar(sx: Float, sy: Float, lean: Float) {
    val swelled = swelledBarRef?.get()
    if (sx == 1f && sy == 1f && lean == 0f) {
        if (swelled != null) swellView(swelled, barRestScaleX, barRestScaleY, barRestTx)
        swelledBarRef = null
        return
    }
    val bar = navBarRef?.get() ?: return
    if (swelled !== bar) {
        if (swelled != null) swellView(swelled, barRestScaleX, barRestScaleY, barRestTx)
        barRestScaleX = bar.scaleX
        barRestScaleY = bar.scaleY
        barRestTx = bar.translationX
        swelledBarRef = WeakReference(bar)
    }
    swellView(bar, barRestScaleX * sx, barRestScaleY * sy, barRestTx + lean)
}

private fun swellView(v: View, sx: Float, sy: Float, tx: Float) {
    if (v.scaleX != sx) v.scaleX = sx
    if (v.scaleY != sy) v.scaleY = sy
    if (v.translationX != tx) v.translationX = tx
}

/** Apple's tab bar shadow: soft, dropped below the bar and never above it. */
private const val IOS_BAR_SHADOW_DROP_DP = 8f

private const val IOS_BAR_SHADOW_SIGMA_DP = 16.9f

private const val IOS_BAR_SHADOW_ARGB = 0x12000000

/** iOS style: a blurred capsule under the nav pane, padded so the blur is not cut at the view's bounds. */
private fun injectIosBarShadow(parent: ViewGroup, glass: View, side: Int, h: Int, lift: Int) {
    val d = parent.resources.displayMetrics.density
    val sigma = IOS_BAR_SHADOW_SIGMA_DP * d
    val pad = (sigma * 3f).toInt()
    val shadow = View(parent.context).apply {
        background = InsetDrawable(
            GradientDrawable().apply {
                cornerRadius = h / 2f
                setColor(IOS_BAR_SHADOW_ARGB)
            },
            pad,
        )
        // HWUI's radius for a Gaussian sigma.
        val r = ((sigma - 0.5f) / 0.57735f).coerceAtLeast(1f)
        setRenderEffect(RenderEffect.createBlurEffect(r, r, Shader.TileMode.DECAL))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    val lp = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, h + 2 * pad).apply {
        leftMargin = side - pad
        rightMargin = side - pad
        bottomMargin = lift - (IOS_BAR_SHADOW_DROP_DP * d).toInt() - pad
        gravity = Gravity.BOTTOM
    }
    parent.addView(shadow, parent.indexOfChild(glass), lp)
    navShadowRef = WeakReference(shadow)
    navHostRef?.get()?.let { bindPane(shadow, it, "nav shadow") }
}

/** WaEnhancer's own lift for a button, up by its bar's container and a gap; NaN until that container is laid out. */
private fun waeLift(content: View): Float {
    val container = navBarRef?.get()?.parent as? View ?: return Float.NaN
    if (container.height <= 0) return Float.NaN
    return -(container.height + (WAE_FAB_GAP_DP * content.resources.displayMetrics.density).toInt()).toFloat()
}

/** Lift the FABs clear of the pill with ONE group shift from the lowest button; per-button clamping collapsed them onto each other. */
internal fun applyLifts() {
    val content = contentRef?.get() ?: return
    val inset = bottomInset
    if (inset <= 0 || content.height <= 0) return
    // WaEnhancer lifts three of the buttons and the others take its lift; every button is held where it stands, through a snackbar too.
    if (WaeCompat.floatingBar) {
        val lift = waeLift(content)
        for (id in fabIds) {
            val v = content.findViewById<View>(id) ?: continue
            if (v.parent !== content || v.height <= 0) continue
            if (!lift.isNaN() && id in waeUnmovedFabIds && v.translationY != lift) v.translationY = lift
            fabLift[v.animate()] = v.translationY
            runCatching { glassFab(v) }
                .onFailure { XposedBridge.log("[$TAG] glassFab threw: $it") }
        }
        return
    }
    val gap = (16 * content.resources.displayMetrics.density).toInt()
    val limit = content.height - inset - gap - com.wathemer.app.hooks.screens.ChatsHeaderScreen.fabExtra()

    var shift = 0
    for (id in fabIds) {
        val v = content.findViewById<View>(id) ?: continue
        // A GONE button keeps the frame it last had, which would hold the group too high once the content shrinks.
        if (v.parent !== content || v.height <= 0 || v.visibility == View.GONE) continue
        shift = maxOf(shift, v.bottom - limit)
    }
    val want = -shift.coerceAtLeast(0).toFloat()
    for (id in fabIds) {
        val v = content.findViewById<View>(id) ?: continue
        if (v.parent !== content || v.height <= 0) continue
        fabLift[v.animate()] = want
        if (v.translationY != want) v.translationY = want
        runCatching { glassFab(v) }
            .onFailure { XposedBridge.log("[$TAG] glassFab threw: $it") }
    }
}

/** Each lifted button's lift, keyed by its own animator; the value never points back at it, so a dead button's entry clears. */
private val fabLift = WeakHashMap<ViewPropertyAnimator, Float>()

private var fabSlideHooked = false

/** WhatsApp's snackbars slide the buttons to an absolute translationY; the lifted ones are held on their lift instead. */
internal fun ensureFabSlideHook() {
    if (fabSlideHooked) return
    fabSlideHooked = true
    runCatching {
        XposedHelpers.findAndHookMethod(
            ViewPropertyAnimator::class.java, "translationY", Float::class.javaPrimitiveType,
            object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    fabLift[param.thisObject as? ViewPropertyAnimator ?: return]?.let { param.args[0] = it }
                }
            },
        )
        XposedBridge.log("[$TAG] fab slide hook armed")
    }.onFailure { XposedBridge.log("[$TAG] fab slide hook FAILED: $it") }
}

/** Fully transparent: the pane behind it is the button, not a tint on top of it. */
private val fabTint = ColorStateList.valueOf(Color.TRANSPARENT)

// Weak values here and below: the pane sits in the key's own window, and a strong value would pin a dead window's tree.
private val fabGlass = WeakHashMap<View, WeakReference<GlassView>>()

/** The glyph ships dark; whitened through the A04 field because WDSFab's setImageTintList ignores its argument. */
private val fabIconTint = ColorStateList.valueOf(Color.WHITE)

private var wdsFabTintField: Field? = null

private var wdsFabIconField: Field? = null

private var wdsFabElevField: Field? = null

private var wdsFabFieldResolved = false

/** Stands down entirely when the user set a colour on that button. */
private fun glassFab(v: View) {
    if (v.width <= 0 || v.height <= 0) return

    // ExtendedMiniFab is the ViewGroup, the Start a call pill a button, and every FAB proper an ImageView.
    if (v is ViewGroup) {
        if (miniFabColored) return
        flattenFab(v)
        clearBg(v, "extended_mini_fab")
    } else if (v is TextView) {
        if (fabColored) return
        glassExtendedFab(v)
    } else {
        if (fabColored) return
        flattenFab(v)
        ensureWdsFabFields(v)
        val f = wdsFabTintField ?: return
        if (runCatching { f.get(v) }.getOrNull() !== fabTint) {
            // setWdsFabStyle rebuilds A03 from the style; the identity check keeps this every-layout re-apply cheap.
            runCatching { f.set(v, fabTint) }
            v.backgroundTintList = fabTint
            wdsFabIconField?.let { icon ->
                runCatching { icon.set(v, fabIconTint) }
                (v as? ImageView)?.imageTintList = fabIconTint
            }
            XposedBridge.log("[$TAG] fab cleared (${v.width}x${v.height})")
        }
    }
    syncFabPane(v)
}

private var extendedIconTint: Method? = null

private var extendedIconTintResolved = false

private val extendedTintTag = tagKey("wathemer-extended-fab-tint")

/** The Start a call pill is a MaterialButton without WDSFab's fields: the tint clears its fill, label and icon go white, a pane is the button. */
private fun glassExtendedFab(v: TextView) {
    flattenFab(v)
    val tint = v.backgroundTintList
    if (tint == null || tint.defaultColor != Color.TRANSPARENT) {
        v.backgroundTintList = fabTint
        logOnce("start call pill cleared (${v.width}x${v.height})")
    }
    if (v.currentTextColor != Color.WHITE) v.setTextColor(Color.WHITE)
    if (!extendedIconTintResolved) {
        extendedIconTintResolved = true
        // MaterialButton is not linked here, so its public setIconTint is reached by name.
        extendedIconTint = runCatching { v.javaClass.getMethod("setIconTint", ColorStateList::class.java) }.getOrNull()
        if (extendedIconTint == null) logOnce("start call pill: setIconTint not found, the icon keeps its ink")
    }
    // Once per button: MaterialButton keeps the tint through its own setIcon calls.
    if (v.getTag(extendedTintTag) == null) {
        v.setTag(extendedTintTag, true)
        extendedIconTint?.let { m -> runCatching { m.invoke(v, fabIconTint) } }
    }
}

private val pageFabPanes = WeakHashMap<View, WeakReference<GlassView>>()

/** [glassFab] outside the home window: same transparent fill and white glyph, pane from [syncPageFabPane]. */
internal fun glassPageFab(v: View) {
    if (v.width <= 0 || v.height <= 0) return
    flattenFab(v)
    ensureWdsFabFields(v)
    val f = wdsFabTintField ?: return
    if (runCatching { f.get(v) }.getOrNull() !== fabTint) {
        // The field too, or setWdsFabStyle rebuilds the fill from A03 on the next style pass.
        runCatching { f.set(v, fabTint) }
        v.backgroundTintList = fabTint
        wdsFabIconField?.let { icon ->
            runCatching { icon.set(v, fabIconTint) }
            (v as? ImageView)?.imageTintList = fabIconTint
        }
        XposedBridge.log("[$TAG] page fab cleared (${v.width}x${v.height})")
    }
    syncPageFabPane(v)
}

private val attachFabFillTag = tagKey("wathemer-attach-fab-fill")

private val attachFabRimTag = tagKey("wathemer-attach-fab-rim")

/** The sheet's gallery button keeps its own shape, glyph, ripple and show and hide; only its fill goes see-through, and its rim rides the foreground. */
internal fun glassAttachFab(v: View) {
    ensureWdsFabFields(v)
    flattenFab(v)
    val f = wdsFabTintField ?: return
    val fill = v.getTag(attachFabFillTag) as? ColorStateList
        ?: ColorStateList.valueOf(overPhotosFill(v)).also { v.setTag(attachFabFillTag, it) }
    // setWdsFabStyle rebuilds the field after attach; the identity check keeps this every-layout re-apply cheap.
    if (runCatching { f.get(v) }.getOrNull() !== fill) {
        runCatching { f.set(v, fill) }
        v.backgroundTintList = fill
        logOnce("attach fab glassed (${v.width}x${v.height})")
    }
    if (v.getTag(attachFabRimTag) == null) {
        v.setTag(attachFabRimTag, true)
        v.foreground = FrostDrawable(
            v, null, v.dp(FAB_RADIUS_DP), 0,
            strokeWidth = chipRimWidth(v), strokeColor = chipRim(v),
            ignorePadding = true,
        )
    }
}

private val pickerFabFillTag = tagKey("wathemer-picker-fab-fill")

private val pickerFabRimTag = tagKey("wathemer-picker-fab-rim")

/** 1 for a WDSFab, 2 for a WDSExtendedFab, found by class name up the chain; 0 for any other view, which is no fab of ours. */
private fun wdsFabKind(v: View): Int {
    var c: Class<*>? = v.javaClass
    while (c != null) {
        when (c.name) {
            "com.whatsapp.ui.wds.components.fab.WDSFab" -> return 1
            "com.whatsapp.ui.wds.components.fab.WDSExtendedFab" -> return 2
        }
        c = c.superclass
    }
    return 0
}

/** ok_btn and next_btn are shared with plain buttons, so a handler asks this before it touches one. */
internal fun isWdsFab(v: View): Boolean = wdsFabKind(v) != 0

/** A picker's own Next or check shows and hides itself, so only its fill goes see-through and its rim rides the foreground; a pane would not follow that animation. */
internal fun glassPickerFab(fab: View) {
    if (fabColored || fab.width <= 0 || fab.height <= 0) return
    val kind = wdsFabKind(fab)
    if (kind == 0) return
    val fill = fab.getTag(pickerFabFillTag) as? ColorStateList
        ?: ColorStateList.valueOf(chipTint(fab)).also { fab.setTag(pickerFabFillTag, it) }
    // The fields first: flattening zeroes WDSFab's own elevation field, which is only known once resolved.
    if (kind == 1) ensureWdsFabFields(fab)
    flattenFab(fab)
    if (kind == 1) {
        val f = wdsFabTintField ?: return
        // setWdsFabStyle rebuilds the field after attach; the identity check keeps this every-layout re-apply cheap.
        if (runCatching { f.get(fab) }.getOrNull() !== fill) {
            runCatching { f.set(fab, fill) }
            fab.backgroundTintList = fill
            wdsFabIconField?.let { icon ->
                runCatching { icon.set(fab, fabIconTint) }
                (fab as? ImageView)?.imageTintList = fabIconTint
            }
            logOnce("picker fab glassed (${fab.width}x${fab.height})")
        }
    } else {
        // A MaterialButton, so its public setters work.
        val label = fab as? TextView ?: return
        if (label.backgroundTintList !== fill) {
            label.backgroundTintList = fill
            logOnce("picker extended fab glassed (${fab.width}x${fab.height})")
        }
        if (label.currentTextColor != Color.WHITE) label.setTextColor(Color.WHITE)
    }
    if (fab.getTag(pickerFabRimTag) == null) {
        fab.setTag(pickerFabRimTag, true)
        // Clamped to half the height at draw, so the label pill comes out a stadium and the square fab keeps its own corner.
        fab.foreground = FrostDrawable(
            fab, null, if (kind == 2) Float.MAX_VALUE else fab.dp(FAB_RADIUS_DP), 0,
            strokeWidth = chipRimWidth(fab), strokeColor = chipRim(fab),
            ignorePadding = true,
        )
    }
}

/** [syncFabPane] outside the home window: the pane joins the fab's own parent and rides its bounds; false when nothing there can be its backdrop. */
private fun syncPageFabPane(fab: View): Boolean {
    val parent = fab.parent as? ViewGroup ?: return false
    val content = fab.rootView?.findViewById<ViewGroup>(android.R.id.content) ?: return false
    var glass = pageFabPanes[fab]?.get()
    if (glass == null || glass.parent !== parent) {
        val backdrop = backdropFor(fab, parent, wallpaperUnderlay(content)) ?: return false
        glass = GlassView(parent.context).apply {
            this.backdrop = backdrop
            this.underlay = wallpaperUnderlay(content)
            params.apply {
                downsample = DOWNSAMPLE
                blurRadius = parent.dp(BLUR_DP)
                cornerRadius = parent.dp(FAB_RADIUS_DP)
                refractionEnabled = true
                bevelFraction = BEVEL_FRACTION
                depthRatio = DEPTH_RATIO
                maxDisplacePx = parent.dp(DISPLACE_DP)
                fresnelStrength = 0.5f
                tintColor = glassTint(FAB_ALPHA)
                ios = iosGlassFor(parent)
            }
        }
        // Unconstrained in a ConstraintLayout parent: measured at the fab's size, placed by translation.
        parent.addView(
            glass, parent.indexOfChild(fab).coerceAtLeast(0),
            ViewGroup.LayoutParams(fab.width, fab.height),
        )
        pageFabPanes[fab] = WeakReference(glass)
        bindPane(glass, fab, "page fab")
        XposedBridge.log("[$TAG] page fab pane inserted (${fab.width}x${fab.height})")
    }
    if (glass.pressSource !== fab) glass.pressSource = fab
    val lp = glass.layoutParams
    if (lp.width != fab.width || lp.height != fab.height) {
        lp.width = fab.width
        lp.height = fab.height
        glass.layoutParams = lp
    }
    if (glass.translationX != fab.left.toFloat()) glass.translationX = fab.left.toFloat()
    if (glass.translationY != fab.top.toFloat()) glass.translationY = fab.top.toFloat()
    return true
}

private fun ensureWdsFabFields(v: View) {
    if (wdsFabFieldResolved) return
    wdsFabFieldResolved = true
    // A03/A04 get no shape fallback, both are ColorStateList and the wrong one would silently win; A00 is the lone Float and self-heals.
    wdsFabTintField = WaIds.field(
        v.javaClass, "A03", null, "glass FAB background tint",
        expect = ColorStateList::class.java,
    )
    wdsFabIconField = WaIds.field(
        v.javaClass, "A04", null, "glass FAB icon tint",
        expect = ColorStateList::class.java,
    )
    wdsFabElevField =
        WaIds.field(v.javaClass, "A00", java.lang.Float.TYPE, "glass FAB elevation")
}

/** Kill the drop shadow, a smudge under a translucent button; WDSFab re-applies its A00 field, so the field is what changes. */
private fun flattenFab(v: View) {
    if (v.elevation == 0f && v.translationZ == 0f) return
    v.stateListAnimator = null
    wdsFabElevField?.let { runCatching { it.setFloat(v, 0f) } }
    v.elevation = 0f
    v.translationZ = 0f
}

/** A real pane, not a tint: rows pass under a floating button and a flat tint leaves their text sharp; chips scroll with the content, so they may tint. */
private fun syncFabPane(fab: View) {
    val content = contentRef?.get() ?: return
    val backdrop = pagerHolderRef?.get() ?: return
    var glass = fabGlass[fab]?.get()
    if (glass == null || glass.parent !== content) {
        glass = GlassView(content.context).apply {
            this.backdrop = backdrop
            this.underlay = wallpaperUnderlay(backdrop)
            params.apply {
                downsample = DOWNSAMPLE
                blurRadius = content.dp(BLUR_DP)
                refractionEnabled = true
                bevelFraction = BEVEL_FRACTION
                depthRatio = DEPTH_RATIO
                maxDisplacePx = content.dp(DISPLACE_DP)
                fresnelStrength = 0.5f
                tintColor = glassTint(FAB_ALPHA)
                ios = iosGlassFor(content)
            }
        }
        // Immediately before the button, so the button's glyph keeps painting on top.
        content.addView(
            glass, content.indexOfChild(fab).coerceAtLeast(0),
            FrameLayout.LayoutParams(0, 0),
        )
        fabGlass[fab] = WeakReference(glass)
        // Registered even though the visibility line below overlaps: a detached button never lays out again.
        bindPane(glass, fab, "fab pane")
        XposedBridge.log("[$TAG] fab pane inserted (${fab.width}x${fab.height})")
    }
    if (glass.pressSource !== fab) glass.pressSource = fab
    // A stadium for the Meta AI pill; the measured squircle for the compose button.
    val radius = if (fab is ViewGroup) fab.height / 2f else content.dp(FAB_RADIUS_DP)
    val lp = glass.layoutParams as? FrameLayout.LayoutParams ?: return
    if (lp.width != fab.width || lp.height != fab.height ||
        lp.leftMargin != fab.left || lp.topMargin != fab.top
    ) {
        lp.width = fab.width
        lp.height = fab.height
        lp.leftMargin = fab.left
        lp.topMargin = fab.top
        lp.gravity = Gravity.TOP or Gravity.START
        glass.layoutParams = lp
    }
    if (glass.params.cornerRadius != radius) glass.params.cornerRadius = radius
    // The buttons move by translationY, so the pane must too or it stays at the un-lifted position.
    if (glass.translationY != fab.translationY) glass.translationY = fab.translationY
    // Visibility flips alone request no layout, so the sweep misses them; [paneShouldShow] keeps both writers agreeing.
    val want = if (paneShouldShow(fab)) View.VISIBLE else View.GONE
    if (glass.visibility != want) glass.visibility = want
}

// The folder pages' WDSFab, treated like home's: field-poked clear, flattened, a pane behind it.
private val folderFabAt = IntArray(2)

internal fun folderFab(fab: View, label: String) {
    if (fab.width <= 0 || fab.height <= 0) return
    val content = fab.rootView?.findViewById<ViewGroup>(android.R.id.content) ?: return
    if (!canStack(content)) return
    flattenFab(fab)
    ensureWdsFabFields(fab)
    val f = wdsFabTintField ?: return
    if (runCatching { f.get(fab) }.getOrNull() !== fabTint) {
        runCatching { f.set(fab, fabTint) }
        fab.backgroundTintList = fabTint
        wdsFabIconField?.let { icon ->
            runCatching { icon.set(fab, fabIconTint) }
            (fab as? ImageView)?.imageTintList = fabIconTint
        }
        XposedBridge.log("[$TAG] $label fab cleared (${fab.width}x${fab.height})")
    }
    // In the button's own parent, over the list, so the rows passing under it are what its glass shows.
    if (syncPageFabPane(fab)) return
    var glass = fabGlass[fab]?.get()
    if (glass == null || glass.parent !== content) {
        glass = GlassView(content.context).apply {
            underlay = wallpaperUnderlay(content)
            params.apply {
                downsample = DOWNSAMPLE
                blurRadius = content.dp(BLUR_DP)
                refractionEnabled = true
                bevelFraction = BEVEL_FRACTION
                depthRatio = DEPTH_RATIO
                maxDisplacePx = content.dp(DISPLACE_DP)
                fresnelStrength = 0.5f
                tintColor = glassTint(FAB_ALPHA)
                cornerRadius = content.dp(FAB_RADIUS_DP)
                ios = iosGlassFor(content)
            }
        }
        content.addView(glass, 0, FrameLayout.LayoutParams(0, 0))
        fabGlass[fab] = WeakReference(glass)
        bindPane(glass, fab, "$label fab pane")
        XposedBridge.log("[$TAG] $label fab pane inserted (${fab.width}x${fab.height})")
    }
    if (glass.pressSource !== fab) glass.pressSource = fab
    // Screen coords, then into the host's margin space; margins measure from the padding box.
    fab.getLocationOnScreen(folderFabAt)
    content.getLocationOnScreen(hostAt)
    val ml = folderFabAt[0] - hostAt[0] - content.paddingLeft
    val mt = folderFabAt[1] - hostAt[1] - content.paddingTop
    val lp = glass.layoutParams as? FrameLayout.LayoutParams ?: return
    if (lp.width != fab.width || lp.height != fab.height ||
        lp.leftMargin != ml || lp.topMargin != mt
    ) {
        lp.width = fab.width
        lp.height = fab.height
        lp.leftMargin = ml
        lp.topMargin = mt
        lp.gravity = Gravity.TOP or Gravity.START
        glass.layoutParams = lp
    }
    // Visibility flips alone request no layout, so the sweep misses them; [paneShouldShow] keeps both writers agreeing.
    val want = if (paneShouldShow(fab)) View.VISIBLE else View.GONE
    if (glass.visibility != want) glass.visibility = want
}

internal val folderFabTag = tagKey("wathemer-folder-fab")

internal val navRoundListenerTag = tagKey("wathemer-nav-round-listener")
