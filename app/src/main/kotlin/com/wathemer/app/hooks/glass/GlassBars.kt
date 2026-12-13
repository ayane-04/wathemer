// The voice note bar and both call banners as capsules, a wallpaper stamp or a plain plate, each staying where WhatsApp lays it out.
package com.wathemer.app.hooks.glass

import android.app.Application
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableWrapper
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.ViewStub
import android.view.ViewTreeObserver
import android.widget.LinearLayout
import com.wathemer.app.glass.FrostDrawable
import com.wathemer.app.hooks.ColorMap
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.PlateDrawable
import com.wathemer.app.hooks.dispatch.ViewThemeDispatcher
import com.wathemer.app.hooks.waId
import com.wathemer.app.hooks.wallpaper.ChatWallpapers
import com.wathemer.app.util.PlateRules
import kotlin.math.roundToInt

internal object GlassBars {

    /** Set once at install: the plate for glass off, the stamp for glass on. */
    private var plain = false

    /** Whether a global colour token was set at install, which alone puts the plate on in a window with no wallpaper. */
    private var plateTokens = false

    /** A plate logs under its own name, so a ledger with glass off never reads as glass. */
    private val ledgerRoot get() = if (plain) "plate" else "glass/bars"

    private val LEDGER_VOICE get() = "$ledgerRoot/voice"
    private val LEDGER_CALL get() = "$ledgerRoot/call"
    private val LEDGER_STOCK get() = "$ledgerRoot/stock"
    private val LEDGER_STRIP get() = "$ledgerRoot/strip"

    /** Air above and below a capsule; its sides sit in as far as the chat's header capsule. */
    private const val AIR_DP = 4f

    /** The frosted discs' press ripple: the old banner's pressed colour is part of the fill the capsule clears. */
    private const val PRESS_RIPPLE = 0x2EFFFFFF

    /** Further than any bar sits below its content frame. */
    private const val MAX_HOPS = 24

    private val barTag = tagKey("wathemer-glass-bar")

    private val clearTint: ColorStateList = ColorStateList.valueOf(Color.TRANSPARENT)

    private var voiceHolderId = 0
    private var callHolderId = 0
    private var chatBannerId = 0
    private var playId = 0
    private var closeId = 0
    private var statusStripId = 0
    private var chatRootId = 0

    /** Keyed on ids alone, so either banner class and Business are covered; [plain] is glass off, which wears a plate in place of the stamp. */
    fun install(app: Application, plain: Boolean = false, tokens: Boolean = false) {
        this.plain = plain
        plateTokens = tokens
        val res = app.resources
        val pkg = app.packageName
        voiceHolderId = res.waId("out_of_chat_playback_holder", pkg)
        callHolderId = res.waId("call_notification_holder", pkg)
        chatBannerId = res.waId("incall_baner", pkg)
        playId = res.waId("out_of_chat_playback_btn", pkg)
        closeId = res.waId("out_of_chat_close_btn", pkg)
        statusStripId = res.waId("status_bar", pkg)
        chatRootId = res.waId("root", pkg)
        val voiceId = res.waId("out_of_chat_layout", pkg)
        if (voiceId == 0 || voiceHolderId == 0) {
            HookLog.skip(LEDGER_VOICE, "the voice bar's ids are unresolved")
        } else {
            ViewThemeDispatcher.onId(voiceId) { v -> armVoice(v) }
            HookLog.arm(LEDGER_VOICE)
        }
        val muteId = res.waId("mute_btn", pkg)
        val stripId = res.waId("return_to_call_banner", pkg)
        if ((callHolderId == 0 && chatBannerId == 0) || (muteId == 0 && stripId == 0)) {
            HookLog.skip(LEDGER_CALL, "the call banners' ids are unresolved")
        } else {
            if (muteId != 0) ViewThemeDispatcher.onId(muteId) { v -> armBanner(v, Kind.NEW_CALL) }
            if (stripId != 0) ViewThemeDispatcher.onId(stripId) { v -> armBanner(v, Kind.OLD_CALL) }
            HookLog.arm(LEDGER_CALL)
        }
    }

    /** The voice note bar, WhatsApp's newer call banner and its older green strip, each with its ledger name. */
    private enum class Kind(private val leaf: String, val what: String) {
        VOICE("voice", "voice bar"),
        NEW_CALL("call", "call banner"),
        OLD_CALL("call", "call strip");

        val ledger: String get() = "$ledgerRoot/$leaf"
    }

    /** Decided at the voice bar's first laid-out frame, when its band and its host's own glass are settled. */
    private fun armVoice(v: View) {
        val bar = v as? ViewGroup ?: return
        if ((bar.parent as? View)?.id != voiceHolderId) return
        val held = bar.getTag(barTag) as? Bar
        if (held != null) {
            held.reattached()
            return
        }
        val b = Bar(bar, Kind.VOICE, null)
        bar.setTag(barTag, b)
        bar.addOnLayoutChangeListener(b)
    }

    /** A banner attaches hidden, so it is decided at once and its first grow already carries the air. */
    private fun armBanner(child: View, kind: Kind) {
        val bar = child.parent as? ViewGroup ?: return
        val inChat = chatBannerId != 0 && bar.id == chatBannerId
        if (!inChat && (callHolderId == 0 || (bar.parent as? View)?.id != callHolderId)) return
        val held = bar.getTag(barTag) as? Bar
        if (held != null) {
            held.reattached()
            return
        }
        val b = Bar(bar, kind, if (kind == Kind.OLD_CALL) child else null)
        bar.setTag(barTag, b)
        try {
            b.decide()
        } catch (t: Throwable) {
            HookLog.fail(LEDGER_CALL, t)
        }
    }

    /** One bar: the capsule is decided once per view, and a capsule is painted again at every attach. */
    private class Bar(val view: ViewGroup, val kind: Kind, val inner: View?) :
        View.OnLayoutChangeListener, ViewTreeObserver.OnPreDrawListener {

        /** Null until decided; then true for the capsule and false for the stock bar. */
        var dressed: Boolean? = null

        /** The old banner's stamp under its press ripple, built once. */
        var pressable: Drawable? = null

        /** The plate with glass off, kept here so a repaint sets it again and never builds a second. */
        var plate: PlateDrawable? = null

        /** The observer the pending decision went to; a detached view hands back another. */
        private var pending: ViewTreeObserver? = null

        override fun onLayoutChange(v: View, l: Int, t: Int, r: Int, b: Int, ol: Int, ot: Int, or_: Int, ob: Int) {
            try {
                if (dressed == null && view.width > 0) schedule()
            } catch (e: Throwable) {
                HookLog.fail(kind.ledger, e)
            }
        }

        /** The decision runs in a pre-draw, after layout and before anything is drawn. */
        private fun schedule() {
            if (pending?.isAlive == true) return
            val obs = view.viewTreeObserver
            obs.addOnPreDrawListener(this)
            pending = obs
        }

        private fun release() {
            val obs = pending
            pending = null
            if (obs != null && obs.isAlive) obs.removeOnPreDrawListener(this) else view.viewTreeObserver.removeOnPreDrawListener(this)
        }

        override fun onPreDraw(): Boolean {
            return try {
                when {
                    dressed != null -> {
                        release()
                        true
                    }
                    // Laid out while hidden: an INVISIBLE holder shown later lays nothing out again, so wait for the frame that shows it.
                    !view.isShown || view.width <= 0 -> true
                    else -> {
                        release()
                        !decide()
                    }
                }
            } catch (e: Throwable) {
                runCatching { release() }
                HookLog.fail(kind.ledger, e)
                true
            }
        }

        /** Capsule or stock bar, once; true when the capsule changed the bar's box, so a frame laid out without it is stale. */
        fun decide(): Boolean {
            view.removeOnLayoutChangeListener(this)
            val what = "${kind.what} (${view.javaClass.simpleName}) on ${activityOf(view)?.javaClass?.simpleName ?: "?"}"
            val why = standDown(view, kind)
            dressed = why == null
            if (why != null) {
                HookLog.hit(LEDGER_STOCK, "$what: $why")
                logOnce("bar left stock: $what: $why")
                return false
            }
            val moved = paint(this)
            HookLog.hit(kind.ledger, what)
            logOnce("bar capsule: $what")
            return moved
        }

        fun reattached() {
            if (dressed == true) paint(this)
        }
    }

    /** Why the stock bar stays, or null for the capsule. */
    private fun standDown(bar: ViewGroup, kind: Kind): String? {
        // A plate carries its own fill, so it needs no glass, no wallpaper behind it and no clear page.
        if (!plain && !armed) return "glass is not armed"
        if (!plain && wallpaperImageOf(bar)?.rootView !== bar.rootView) return "no wallpaper in its window"
        if (!plain) opaqueAncestor(bar)?.let { return "${nameOf(it)} paints an opaque fill behind it" }
        // A chat that keeps WhatsApp's look is a window with no wallpaper, the gate's own case.
        if (plain && ChatWallpapers.keepsStock(bar)) PlateRules.skipReason(glassOn = false, wallpaperOn = false, tokenSet = plateTokens)?.let { return it }
        // A theme can turn the bars' light ink dark, which a plate of fixed colour would hide; the stock bar keeps its own pair.
        if (plain) {
            val ink = ColorMap.substitute(PlateRules.INK)
            if (!PlateRules.inkReads(ink, isNight(bar))) return "its ink #%06x would not read on the plate".format(ink and 0xFFFFFF)
        }
        // A holder that carries only the bar is the bar's place in its column.
        val parent = bar.parent as? View
        val slot = if (parent != null && isHolder(parent.id)) parent else bar
        val column = slot.parent as? ViewGroup ?: return "it has no column"
        if (kind != Kind.VOICE) {
            // Decided before layout, so read from the column's kind: only a vertical LinearLayout keeps the banner in the flow.
            if (column !is LinearLayout || column.orientation != LinearLayout.VERTICAL) return "${nameOf(column)} does not stack it"
            return null
        }
        sharedBand(slot, column)?.let { return "${nameOf(it)} shares its band" }
        return null
    }

    private fun isHolder(id: Int): Boolean = id != View.NO_ID && id != 0 && (id == voiceHolderId || id == callHolderId)

    /** The first ancestor up to the content frame with an opaque fill of its own, where a capsule would be a pill on a slab. */
    private fun opaqueAncestor(bar: View): View? {
        var p = bar.parent as? View
        var hops = 0
        while (p != null && hops < MAX_HOPS) {
            if (solid(p.background)) return p
            if (p.id == android.R.id.content) return null
            p = p.parent as? View
            hops++
        }
        return null
    }

    /** A fill that hides what is behind it, by the drawable's own word, which a shape with round corners understates. */
    @Suppress("DEPRECATION")
    private fun solid(d: Drawable?): Boolean = when (d) {
        null, is FrostDrawable -> false
        is GradientDrawable -> d.alpha == 0xFF && gradientSolid(d)
        is DrawableWrapper -> solid(d.drawable)
        is LayerDrawable -> (0 until d.numberOfLayers).any { d.getId(it) != android.R.id.mask && solid(d.getDrawable(it)) }
        // A colour that paints only part of its view, as the chat's status band does, says so here.
        else -> d.opacity == PixelFormat.OPAQUE
    }

    private fun gradientSolid(d: GradientDrawable): Boolean {
        d.color?.let { return it.defaultColor ushr 24 == 0xFF }
        val colors = d.colors ?: return false
        return colors.isNotEmpty() && colors.all { it ushr 24 == 0xFF }
    }

    /** A shown sibling across the bar's band, so the bar floats over content instead of taking its own place in the column. */
    private fun sharedBand(slot: View, column: ViewGroup): View? {
        for (i in 0 until column.childCount) {
            val c = column.getChildAt(i) ?: continue
            if (c === slot || c.visibility != View.VISIBLE || c.width <= 0 || c.height <= 0) continue
            if (c.top < slot.bottom && slot.top < c.bottom) return c
        }
        return null
    }

    private fun nameOf(v: View): String {
        val name = if (v.id != View.NO_ID) runCatching { v.resources.getResourceEntryName(v.id) }.getOrNull() else null
        return name ?: v.javaClass.simpleName
    }

    /** The capsule, safe to paint again: the air, the stamp or plate, the stock fills cleared and the clip; true when the bar's box changed. */
    private fun paint(b: Bar): Boolean {
        val bar = b.view
        val side = bar.dp(CONV_PILL_INSET_DP).roundToInt()
        val air = bar.dp(AIR_DP).roundToInt()
        // A banner animates its own height, so its air is padding the grow carries; the voice bar's height never moves.
        val moved = if (b.kind == Kind.VOICE) airAsMargins(bar, side, air) else airAsPadding(bar, side, air)
        // Stamp and plate both inset by the view's padding, so a banner's capsule sits inside its air.
        val fill: Drawable = if (plain) plateOf(b) else bar.getTag(frostTag) as? FrostDrawable ?: FrostDrawable(
            bar, { host -> wallpaperRecordOf(host) }, Float.MAX_VALUE, glassTint(CHIP_ALPHA),
            strokeWidth = bar.dp(1f), strokeColor = glassTint(CHIP_RIM_ALPHA),
            optics = if (SMALL_OPTICS) pillOptics(bar) else null,
        ).also { bar.setTag(frostTag, it) }
        val bg = if (b.kind != Kind.OLD_CALL) {
            fill
        } else {
            b.pressable ?: RippleDrawable(ColorStateList.valueOf(PRESS_RIPPLE), fill, ColorDrawable(Color.WHITE)).also { b.pressable = it }
        }
        forceBg(bar, bg, b.kind.what)
        when (b.kind) {
            Kind.VOICE -> for (id in intArrayOf(playId, closeId)) {
                if (id != 0) bar.findViewById<View>(id)?.let { clearBg(it, "voice bar button") }
            }
            Kind.OLD_CALL -> b.inner?.let { clearBg(it, "call strip fill") }
            Kind.NEW_CALL -> Unit
        }
        // The seek line and the ripple end at the capsule's curve.
        if (bar.outlineProvider !== CapsuleOutline) bar.outlineProvider = CapsuleOutline
        if (!bar.clipToOutline) bar.clipToOutline = true
        if (!plain) watchFrostPosition(bar)
        if (b.kind == Kind.OLD_CALL && chatBannerId != 0 && bar.id == chatBannerId) clearChatStrip(bar)
        return moved
    }

    /** The bar's plate, made once and set again at each paint: its colour by the bar's own light or dark, its insets by the bar's padding. */
    private fun plateOf(b: Bar): PlateDrawable {
        val bar = b.view
        val plate = b.plate ?: PlateDrawable().also { b.plate = it }
        plate.set(PlateRules.colour(isNight(bar)), bar.paddingLeft, bar.paddingTop, bar.paddingRight, bar.paddingBottom)
        return plate
    }

    private fun airAsMargins(bar: View, side: Int, air: Int): Boolean {
        val lp = bar.layoutParams as? ViewGroup.MarginLayoutParams ?: return false
        if (lp.leftMargin == side && lp.rightMargin == side && lp.topMargin == air && lp.bottomMargin == air) return false
        lp.setMargins(side, air, side, air)
        lp.marginStart = side
        lp.marginEnd = side
        bar.layoutParams = lp
        return true
    }

    private fun airAsPadding(bar: View, side: Int, air: Int): Boolean {
        if (bar.paddingLeft == side && bar.paddingTop == air && bar.paddingRight == side && bar.paddingBottom == air) return false
        bar.setPadding(side, air, side, air)
        return true
    }

    /** A stadium inside the bar's padding; an empty box draws nothing, which is right while a banner is shorter than its air. */
    private object CapsuleOutline : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            val top = view.paddingTop
            val bottom = view.height - view.paddingBottom
            outline.setRoundRect(view.paddingLeft, top, view.width - view.paddingRight, bottom, (bottom - top) / 2f)
        }
    }

    /** The old banner paints its green into the chat's status strip and the root's top band too; under the capsule both go clear. */
    private fun clearChatStrip(banner: View) {
        val column = banner.parent as? ViewGroup ?: return
        val strip = if (statusStripId != 0) column.findViewById<View>(statusStripId) else null
        if (strip != null && strip !is ViewStub && strip.parent === column) clearBg(strip, "chat status strip")
        val root = column.parent as? View
        // Tinted, not replaced: WhatsApp finds its band by type, and a replaced band makes it register a new listener on every repaint.
        if (root != null && chatRootId != 0 && root.id == chatRootId && root.backgroundTintList !== clearTint) {
            root.backgroundTintList = clearTint
        }
        HookLog.hit(LEDGER_STRIP, activityOf(banner)?.javaClass?.simpleName ?: "")
    }
}
