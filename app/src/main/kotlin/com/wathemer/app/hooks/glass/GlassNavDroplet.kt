// The active tab's pill, module-owned so it can flow between tabs instead of blinking across.
// Driven by the indicators' layout boxes, never their transforms: Material scales and fades them.
package com.wathemer.app.hooks.glass

import android.animation.ValueAnimator
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import com.wathemer.app.glass.GlassBubblePane
import com.wathemer.app.glass.GlassParams
import com.wathemer.app.glass.RectList
import com.wathemer.app.hooks.WaeCompat
import de.robv.android.xposed.XposedBridge
import java.lang.ref.WeakReference
import kotlin.math.abs
import kotlin.math.sqrt

internal object GlassNavDroplet {

    /** Set at install; off leaves the indicator on its frost stamp. */
    var enabled = false

    // One spring per edge, the leading one stiffer, so the stretch is the tail catching up; damping under one leaves a hint of rebound.
    private const val LEAD_STIFFNESS = 1100f

    private const val TRAIL_STIFFNESS = 360f

    private const val DAMPING = 0.82f

    /** How much of its stretch the drop gives back in height, and the floor; a thinning drop reads as liquid. */
    private const val SQUEEZE = 0.12f

    private const val SQUEEZE_FLOOR = 0.9f

    /** The drop spans at most this many of its own widths; beyond it the tail is towed. */
    private const val MAX_STRETCH = 1.6f

    // Fixed sub-steps keep the explicit springs stable at any frame time; the catch-up cap bounds a stall's work.
    private const val STEP_MS = 8L

    private const val MAX_CATCHUP_MS = 200L

    /** Alpha 1, not 0: a fully transparent drawable is still the ripple's mask, and a null one has no size. */
    private const val MASK_ARGB = 0x01FFFFFF

    // Material's stock indicator shape; WhatsApp's settings-tab variant shrinks its own to a circle, and the pill keeps this shape over it, clamped to its tab.
    private const val STADIUM_W_DP = 64f

    private const val STADIUM_H_DP = 32f

    private const val STADIUM_SIDE_ROOM_DP = 4f

    // iOS style: Apple's resting pill, the whole tab inset from the bar, a flat grey shift that slides as one piece.
    private const val IOS_PILL_INSET_DP = 4f

    private const val IOS_PILL_EXTRA_DP = 8f

    /** A grey shift: lighter over the dark bar, darker over the light one. */
    private const val IOS_PILL_DARK = 0x22FFFFFF

    private const val IOS_PILL_LIGHT = 0x12000000

    private const val IOS_PILL_STIFFNESS = 438f

    private const val IOS_PILL_DAMPING = 0.78f

    private var iosPill = false
    private val barAt = IntArray(2)

    private val indicators = ArrayList<WeakReference<View>>()
    private var paneRef: WeakReference<GlassBubblePane>? = null
    private val at = IntArray(2)

    // The two edges, each with its own velocity; edgeL is NaN until the first frame places them.
    private var edgeL = Float.NaN
    private var edgeR = 0f
    private var velL = 0f
    private var velR = 0f
    private var lastMs = 0L

    /** One indicator, as the dispatcher meets it. Idempotent: the menu view rebuilds these on every refresh. */
    fun arm(indicator: View) {
        if (!enabled) return
        var seen = false
        var i = 0
        while (i < indicators.size) {
            val v = indicators[i].get()
            if (v == null) {
                indicators.removeAt(i)
                continue
            }
            if (v === indicator) seen = true
            i++
        }
        if (!seen) indicators.add(WeakReference(indicator))
        // Forced, because the menu view re-applies its own indicator drawable whenever it refreshes.
        forceBg(indicator, ColorDrawable(MASK_ARGB), "active tab pill")
        ensurePane(indicator)
        runCatching { armPress(indicator) }
            .onFailure { logOnce("tab press highlight threw: $it") }
        if (IOS_STYLE) {
            runCatching { GlassNavLens.armItem(indicator) }
                .onFailure { XposedBridge.log("[$TAG] nav lens touch threw: $it") }
        }
    }

    /** How long the lit pill takes to fade once the finger lifts. */
    private const val PRESS_FADE_MS = 200

    /** A lit pill on the tab's icon container while it is pressed; the stock tab draws no ripple, and a ripple would arm animators inside live captures. */
    fun armPress(indicator: View) {
        // iOS style's lens is the press feedback there.
        if (IOS_STYLE) return
        val container = indicator.parent as? FrameLayout ?: return
        // A foreground already set is ours from a past attach or another owner's; either way it stays.
        if (container.foreground != null) return
        val lit = GradientDrawable().apply {
            setColor(glassTint(CHIP_ALPHA_SELECTED / 2))
            // Half the smaller side is all a corner can take, so this is a stadium at any size.
            cornerRadius = 999f
        }
        container.foreground = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), lit)
            setExitFadeDuration(PRESS_FADE_MS)
        }
        logOnce("tab press highlight armed")
    }

    /** The bar the indicators live in; its own reference first, then a walk for the layouts that differ. */
    private fun navOf(indicator: View): ViewGroup? {
        navBarRef?.get()?.let { nav -> if (isAncestorOf(nav, indicator)) return nav as? ViewGroup }
        var p = indicator.parent as? ViewGroup
        var hops = 0
        while (p != null && hops < 6) {
            val n = p.javaClass.name
            if (p is FrameLayout && (n.contains("NavigationBar") || n.contains("BottomBar"))) return p
            p = p.parent as? ViewGroup
            hops++
        }
        return null
    }

    private fun ensurePane(indicator: View) {
        val existing = paneRef?.get()
        val nav = navOf(indicator) ?: return
        if (existing != null && existing.parent === nav) return
        if (nav !is FrameLayout) {
            logOnce("nav droplet skipped: ${nav.javaClass.simpleName} does not stack children")
            return
        }
        val d = nav.resources.displayMetrics.density
        val pane = GlassBubblePane(nav.context)
        pane.params = GlassParams(d).apply {
            // Nothing to transmit: the nav's own pane behind supplies the blur, this is the lit pill over it.
            refractionEnabled = false
            bevelFraction = BEVEL_FRACTION
            depthRatio = DEPTH_RATIO
            fresnelStrength = 0.5f
            // A stadium whatever the size; the painter clamps this to half the smaller side.
            cornerRadius = 999f
            detail = 0f
            tintColor = glassTint(CHIP_ALPHA_SELECTED)
        }
        pane.tint = { glassTint(CHIP_ALPHA_SELECTED) }
        pane.backdrop = { null }
        pane.placement = { null }
        pane.dim = { 0f }
        pane.rimColor = glassTint(CHIP_RIM_ALPHA)
        pane.rimWidth = d
        // The hard line is the pill's edge: this pane transmits nothing, so the light pass leaves only the ring.
        pane.forceRim = true
        if (IOS_STYLE) {
            iosPill = true
            val tint = if (isNight(nav)) IOS_PILL_DARK else IOS_PILL_LIGHT
            pane.params.apply {
                fresnelStrength = 0f
                specStrength = 0f
                sheenStrength = 0f
                edgeShadow = 0f
                tintColor = tint
            }
            // Faded by the held lens while it is up, as Apple's pill is.
            pane.tint = { GlassNavLens.pillTint(tint) }
            pane.rimColor = 0
            pane.rimWidth = 0f
            pane.forceRim = false
        }
        pane.collect = { out -> collectDroplet(out) }
        // Index 0, so it draws under the icons and labels; sized from the bar's own box, never MATCH_PARENT.
        nav.addView(pane, 0, FrameLayout.LayoutParams(0, 0))
        paneRef = WeakReference(pane)
        sizePane(nav, pane)
        nav.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> sizePane(nav, pane) }
        XposedBridge.log("[$TAG] nav droplet inserted (${nav.javaClass.simpleName})")
    }

    private fun sizePane(nav: ViewGroup, pane: GlassBubblePane) {
        if (nav.width <= 0 || nav.height <= 0) return
        val lp = pane.layoutParams as? FrameLayout.LayoutParams ?: return
        if (lp.width == nav.width && lp.height == nav.height) return
        lp.width = nav.width
        lp.height = nav.height
        pane.layoutParams = lp
    }

    /** The selected tab's indicator; alpha decides while Material is mid-swap and neither reads as selected. */
    private fun selectedIndicator(): View? {
        var best: View? = null
        var bestAlpha = -1f
        var i = 0
        while (i < indicators.size) {
            val v = indicators[i].get()
            if (v == null) {
                indicators.removeAt(i)
                continue
            }
            if (v.isShown && v.width > 0 && v.height > 0) {
                if (v.isSelected) return v
                if (v.alpha > bestAlpha) {
                    bestAlpha = v.alpha
                    best = v
                }
            }
            i++
        }
        return best
    }

    /** iOS style: the item's whole cell, a little wider, inset from the bar; one spring, no stretch. */
    private fun collectIosPill(container: View, out: RectList) {
        val item = container.parent as? View ?: return
        val bar = paneRef?.get()?.parent as? View ?: return
        if (item.width <= 0 || bar.width <= 0 || bar.height <= 0) return
        val d = item.resources.displayMetrics.density
        val inset = IOS_PILL_INSET_DP * d
        val w = item.width + IOS_PILL_EXTRA_DP * d
        item.getLocationOnScreen(at)
        bar.getLocationOnScreen(barAt)
        val lo = barAt[0] + inset
        val hi = maxOf(lo, barAt[0] + bar.width - inset - w)
        val tl = (at[0] + item.width / 2f - w / 2f).coerceIn(lo, hi)
        val now = SystemClock.uptimeMillis()
        // With the phone's animations off the pill lands at once, as the lens does.
        if (edgeL.isNaN() || !ValueAnimator.areAnimatorsEnabled()) {
            edgeL = tl
            velL = 0f
            lastMs = now
        }
        var leftMs = (now - lastMs).coerceIn(1L, MAX_CATCHUP_MS)
        lastMs = now
        while (leftMs > 0) {
            val stepMs = minOf(leftMs, STEP_MS)
            leftMs -= stepMs
            val dt = stepMs / 1000f
            velL += (-IOS_PILL_STIFFNESS * (edgeL - tl) - 2f * IOS_PILL_DAMPING * sqrt(IOS_PILL_STIFFNESS) * velL) * dt
            edgeL += velL * dt
        }
        if (abs(tl - edgeL) < 0.5f && abs(velL) < 1f) {
            edgeL = tl
            velL = 0f
        }
        edgeR = edgeL + w
        out.add(edgeL, barAt[1] + inset, edgeR, barAt[1] + bar.height - inset)
    }

    /** One rect, its edges sprung; the pane redraws only while they move, so a settled drop is free. */
    private fun collectDroplet(out: RectList) {
        val target = selectedIndicator() ?: return
        // The container's screen position plus the indicator's layout box: its own position carries Material's scale.
        val container = target.parent as? View ?: return
        if (iosPill) {
            // The held lens owns the pill while it runs; the pill's own spring then starts from where it left it.
            if (GlassNavLens.drivePill(out)) {
                edgeL = GlassNavLens.pillLeft
                velL = 0f
                lastMs = SystemClock.uptimeMillis()
            } else {
                collectIosPill(container, out)
            }
            // The bar's own glass re-tones the glass under the pill when it can, and this flat one is left out then.
            if (out.size > 0) {
                val r = out[out.size - 1]
                GlassNavRow.pill(r.left, r.top, r.right, r.bottom)
                if (GlassNavRow.drawsPill) out.clear()
            }
            return
        }
        container.getLocationOnScreen(at)
        var w = target.width
        var h = target.height
        if (w <= 0 || h <= 0) return
        val cx = at[0] + target.left + target.width / 2f
        val cy0 = at[1] + target.top + target.height / 2f
        // The indicator's centre stays WhatsApp's; only a shrunken box is grown back to the stadium.
        if (WaeCompat.enabled) {
            val d = target.resources.displayMetrics.density
            val item = container.parent as? View
            val room = (STADIUM_SIDE_ROOM_DP * 2 * d).toInt()
            val maxW = if (item != null && item.width > room) item.width - room else Int.MAX_VALUE
            w = maxOf(w, minOf((STADIUM_W_DP * d).toInt(), maxW))
            h = maxOf(h, (STADIUM_H_DP * d).toInt())
        }
        val top = cy0 - h / 2f
        val tl = cx - w / 2f
        val tr = cx + w / 2f

        val now = SystemClock.uptimeMillis()
        if (edgeL.isNaN()) {
            edgeL = tl
            edgeR = tr
            velL = 0f
            velR = 0f
            lastMs = now
        }
        // Stepped to the wall clock, so a stalled frame does not slow the drop; a long stall is capped, not flung.
        var leftMs = (now - lastMs).coerceIn(1L, MAX_CATCHUP_MS)
        lastMs = now
        // One direction for the whole pill: per-edge tests swap the springs over during the settle.
        val rightLeads = tl + tr > edgeL + edgeR
        val kL = if (rightLeads) TRAIL_STIFFNESS else LEAD_STIFFNESS
        val kR = if (rightLeads) LEAD_STIFFNESS else TRAIL_STIFFNESS
        val maxSpan = w * MAX_STRETCH
        while (leftMs > 0) {
            val stepMs = minOf(leftMs, STEP_MS)
            leftMs -= stepMs
            val dt = stepMs / 1000f
            velL += (-kL * (edgeL - tl) - 2f * DAMPING * sqrt(kL) * velL) * dt
            velR += (-kR * (edgeR - tr) - 2f * DAMPING * sqrt(kR) * velR) * dt
            edgeL += velL * dt
            edgeR += velR * dt
            // Towed at the cap so a jump across several tabs stays a drop rather than a bar.
            if (edgeR - edgeL > maxSpan) {
                if (rightLeads) {
                    edgeL = edgeR - maxSpan
                    velL = maxOf(velL, velR)
                } else {
                    edgeR = edgeL + maxSpan
                    velR = minOf(velR, velL)
                }
            }
        }
        // Landed: snap, so the rect stops changing and the pane stops asking for frames.
        if (abs(tl - edgeL) < 0.5f && abs(velL) < 1f) {
            edgeL = tl
            velL = 0f
        }
        if (abs(tr - edgeR) < 0.5f && abs(velR) < 1f) {
            edgeR = tr
            velR = 0f
        }
        // Never under half its own width: the two edges crossing would invert the rect.
        if (edgeR - edgeL < w * 0.5f) {
            val mid = (edgeL + edgeR) * 0.5f
            edgeL = mid - w * 0.25f
            edgeR = mid + w * 0.25f
        }
        // Thinner while it is stretched, about its own centre line; at rest the factor is exactly 1.
        val squeeze = (1f - SQUEEZE * ((edgeR - edgeL) / w - 1f)).coerceIn(SQUEEZE_FLOOR, 1f)
        val half = h * squeeze * 0.5f
        val cy = top + h * 0.5f
        out.add(edgeL, cy - half, edgeR, cy + half)
    }
}
