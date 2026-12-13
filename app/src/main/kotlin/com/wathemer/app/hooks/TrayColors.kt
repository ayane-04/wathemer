// The emoji and sticker tray for non-glass users: its panel, its tab bar and its icons take the chosen colours.
// The tray repaints its own fill when it shows, so the panel colour is kept by a pre-draw check, not set once.
package com.wathemer.app.hooks

import android.app.Application
import android.content.res.ColorStateList
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.ImageView
import com.wathemer.app.hooks.dispatch.ViewThemeDispatcher
import com.wathemer.app.hooks.glass.tagKey
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.util.FillGradient
import com.wathemer.app.util.RedesignFills
import de.robv.android.xposed.XposedBridge
import java.lang.reflect.Field
import java.lang.reflect.Modifier

object TrayColors {

    private const val TAG = "WaThemer.TrayColors"

    private val xprefs: ModulePrefs.WtPrefs by lazy { ModulePrefs.open() }

    /** Unselected tabs sit at this alpha of the icon colour; the selected one is the colour itself. */
    private const val UNSELECTED_ALPHA = 0x99

    private const val BODY_FILL = "fills/expressions_view_root"

    private const val HEADER_FILL = "fills/header_linear_layout"

    private const val STRIP_FILL = "fills/expressions_tray_v4_bottom_bar"

    private const val FADES = "TrayColors/fades"

    /** The tray's own ids, resolved once, for the ancestry test below. */
    private var trayIds = IntArray(0)

    /** The redesigned tray's root, whose box the panel's gradient spans. */
    private var rootId = 0

    /** The packs list in the strip, whose trailing edge is where the strip's fade turns solid. */
    private var packsId = 0

    /** The search field in the header, whose height sets where the header's fade begins. */
    private var searchFieldId = 0

    /** The chips row in the header; while its scroller shows, the header's fade sits on it instead of on the field. */
    private var chipsId = 0

    private var chipsScrollId = 0

    /** On a view whose fade is matched again at each of its layouts. */
    private val fadeTag = tagKey("wathemer-tray-fade")

    /** Per class, the field holding WhatsApp's fade, or null when the class holds no single one. */
    private val fadeFields = HashMap<Class<*>, Field?>()

    fun install(app: Application) {
        xprefs.reload()
        if (xprefs.getBoolean(Prefs.KEY_GLASS_ENABLED, false)) {
            XposedBridge.log("$TAG: Liquid Glass is on; tray colours stand down")
            HookLog.skip("install/TrayColors", "Liquid Glass owns the tray")
            return
        }
        val body = xprefs.getInt(Prefs.TRAY_BG, 0)
        val header = xprefs.getInt(Prefs.TRAY_HEADER_BG, 0)
        val icons = xprefs.getInt(Prefs.TRAY_ICON_TINT, 0)
        if ((body or header or icons) == 0) {
            HookLog.skip("install/TrayColors", "no tray tokens set")
            return
        }
        val res = app.resources
        val pkg = app.packageName
        trayIds = listOf(
            "expressions_view_root", "expressions_tray_view_id",
            "dynamic_expressions_tray_view_id", "expression_tray_container",
        ).map { res.waId(it, pkg) }.filter { it != 0 }.toIntArray()
        rootId = res.waId("expressions_view_root", pkg)

        val bodyGrad = GradientFills.read(xprefs, Prefs.TRAY_BG)
        val headerGrad = GradientFills.read(xprefs, Prefs.TRAY_HEADER_BG)
        if (body != 0) {
            // expressions_view_root is the one that shows: it fills the tray and carries the opaque themed fill.
            for (name in listOf("expressions_view_root", "expressions_tray_view_id", "dynamic_expressions_tray_view_id", "expression_tray_container", "browser_content")) {
                val id = res.waId(name, pkg)
                if (id == 0) continue
                // A gradient goes on the one that shows; the layers around it go clear, so no two gradients stack.
                when {
                    bodyGrad == null -> ViewThemeDispatcher.onId(id) { v -> keepColour(v, body, "TrayColors/body") }
                    name == "expressions_view_root" ->
                        ViewThemeDispatcher.onId(id) { v -> GradientFills.hold(v, bodyGrad, BODY_FILL) { GradientFill.rect(bodyGrad) } }
                    else -> ViewThemeDispatcher.onId(id) { v -> GradientFills.clear(v, BODY_FILL) }
                }
            }
            if (bodyGrad != null) HookLog.arm(BODY_FILL, bodyGrad.toString())
            // The redesigned tray fades its panel's colour in under the search header, so that fade follows the panel.
            val searchHeaderId = res.waId("expressions_tray_v4_header", pkg)
            if (searchHeaderId != 0) {
                searchFieldId = res.waId("expressions_tray_v4_search_field", pkg)
                chipsId = res.waId("expressions_tray_v4_chips", pkg)
                chipsScrollId = res.waId("expressions_tray_v4_chips_scroll", pkg)
                ViewThemeDispatcher.onId(searchHeaderId) { v -> if (inTray(v)) watchFade(v) { matchHeaderFade(v, body, bodyGrad) } }
            }
        }
        if (header != 0) {
            val id = res.waId("header_linear_layout", pkg)
            if (id != 0) ViewThemeDispatcher.onId(id) { v ->
                if (headerGrad != null) GradientFills.hold(v, headerGrad, HEADER_FILL) { GradientFill.rect(headerGrad) }
                else keepColour(v, header, "TrayColors/header")
            }
            if (headerGrad != null) HookLog.arm(HEADER_FILL, headerGrad.toString())
            // The redesigned tray keeps its tabs on a floating strip, which takes the tab bar's fill in the shape WhatsApp gives it.
            val stripId = res.waId("expressions_tray_v4_bottom_bar", pkg)
            if (stripId != 0) {
                packsId = res.waId("expressions_tray_v4_packs", pkg)
                val strip = headerGrad ?: RedesignFills.solid(header)
                ViewThemeDispatcher.onId(stripId) { v -> if (inTray(v)) holdStrip(v, strip) }
                HookLog.arm(STRIP_FILL, strip.toString())
            }
        }
        if (icons != 0) {
            val csl = ColorStateList.valueOf(icons)
            for (name in listOf(
                "search_entry_icon", "close_button", "delete_symbol_tb",
                "expressions_tray_v4_emoji_pill_icon", "expressions_tray_v4_gif_pill_icon", "expressions_tray_v4_search_icon", "expressions_tray_v4_search_back",
            )) {
                val id = res.waId(name, pkg)
                if (id != 0) ViewThemeDispatcher.onId(id) { v ->
                    if (!inTray(v)) return@onId
                    (v as? ImageView)?.imageTintList = csl
                    HookLog.hit("TrayColors/icons")
                }
            }
            // The search button and the redesigned tray's clear, backspace and manage buttons are frames around an unnamed icon.
            for (name in listOf("search_button", "expressions_tray_v4_clear_query", "expressions_tray_v4_backspace", "expressions_tray_v4_manage")) {
                val frameId = res.waId(name, pkg)
                if (frameId != 0) ViewThemeDispatcher.onId(frameId) { v ->
                    if (!inTray(v)) return@onId
                    val g = v as? ViewGroup ?: return@onId
                    for (i in 0 until g.childCount) (g.getChildAt(i) as? ImageView)?.imageTintList = csl
                    HookLog.hit("TrayColors/icons")
                }
            }
            val tabTint = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(icons, (icons and 0x00FFFFFF) or (UNSELECTED_ALPHA shl 24)),
            )
            for (name in listOf("emojis", "rewrite", "gifs", "stickers")) {
                val id = res.waId(name, pkg)
                if (id != 0) ViewThemeDispatcher.onId(id) { v -> if (inTray(v)) tintTab(v, tabTint) }
            }
        }
        XposedBridge.log("$TAG: armed body=%08x header=%08x icons=%08x".format(body, header, icons))
    }

    /** WhatsApp shares these icon ids with screens all over the app, so the id says nothing and the ancestry does. */
    private fun inTray(v: View): Boolean {
        var p: View? = v
        var hops = 0
        while (p != null && hops++ < 12) {
            if (p.id != View.NO_ID && p.id in trayIds) return true
            p = p.parent as? View
        }
        return false
    }

    /** Compares the colour, not the drawable: setBackgroundColor recolours an existing ColorDrawable in place. */
    private fun keepColour(v: View, color: Int, ledger: String) {
        val apply = {
            val bg = v.background
            if (!(bg is ColorDrawable && bg.color == color)) {
                v.setBackgroundColor(color)
                HookLog.hit(ledger)
            }
        }
        apply()
        val vto = v.viewTreeObserver
        val pre = ViewTreeObserver.OnPreDrawListener { apply(); true }
        vto.addOnPreDrawListener(pre)
        // Off on detach, since the window's observer can outlive this view; the next attach registers afresh.
        v.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) = Unit
            override fun onViewDetachedFromWindow(view: View) {
                runCatching { vto.removeOnPreDrawListener(pre) }
                view.removeOnAttachStateChangeListener(this)
            }
        })
    }

    /** The tabs are Material buttons from WhatsApp's own copy of the library, reached by name. */
    private fun tintTab(v: View, tint: ColorStateList) {
        runCatching {
            v.javaClass.getMethod("setIconTint", ColorStateList::class.java).invoke(v, tint)
            HookLog.hit("TrayColors/tabs")
        }.onFailure { XposedBridge.log("$TAG: tab tint failed on ${v.javaClass.name}: $it") }
    }

    // ── The redesigned tray ──

    /** Floating or docked, the strip keeps WhatsApp's shape, and the fade over the end of its packs takes the strip's colour there. */
    private fun holdStrip(strip: View, g: FillGradient) {
        GradientFills.hold(strip, g, STRIP_FILL, follow = true) { GradientFill.like(g, strip.background) ?: GradientFill.round(g, Float.MAX_VALUE) }
        watchFade(strip) { matchStripFade(strip, g) }
    }

    /** The strip's fade turns solid down the packs' trailing edge, so it takes the strip's colour there, or goes clear where that edge has no one colour. */
    private fun matchStripFade(strip: View, g: FillGradient) {
        val rtl = strip.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val packs = if (packsId != 0) strip.findViewById<View>(packsId) else null
        val at = IntArray(2)
        // The strip's own trailing edge when the packs are not there.
        var x = if (rtl) 0 else strip.width
        var top = 0
        var bottom = strip.height
        if (packs != null && placeIn(packs, strip, at)) {
            x = at[0] + if (rtl) 0 else packs.width
            top = at[1]
            bottom = top + packs.height
        }
        val c = RedesignFills.colourAlong(g, x.toFloat(), top.toFloat(), x.toFloat(), bottom.toFloat(), strip.width.toFloat(), strip.height.toFloat())
        recolourFade(strip, if (c == null) intArrayOf(0, 0) else intArrayOf(c and 0x00FFFFFF, c))
    }

    /** The header's fade is solid along its top edge, so it takes the panel's colour there, or goes clear where that edge has no one colour. */
    private fun matchHeaderFade(header: View, body: Int, grad: FillGradient?) {
        if (grad == null) {
            recolourFade(header, intArrayOf(body, body and 0x00FFFFFF))
            return
        }
        val panel = panelOf(header)
        val edge = fadeEdge(header)
        val at = IntArray(2)
        val c = if (panel != null && edge >= 0 && placeIn(header, panel, at)) {
            val y = (at[1] + edge).toFloat()
            RedesignFills.colourAlong(grad, at[0].toFloat(), y, (at[0] + header.width).toFloat(), y, panel.width.toFloat(), panel.height.toFloat())
        } else {
            null
        }
        recolourFade(header, if (c == null) intArrayOf(0, 0) else intArrayOf(c, c and 0x00FFFFFF))
    }

    /** Where WhatsApp starts the header's fade: a third of the field's height above the bottom of the field, or of the chips while they show; -1 when unknown. */
    private fun fadeEdge(header: View): Int {
        val field = (if (searchFieldId != 0) header.findViewById<View>(searchFieldId) else null) ?: return -1
        val chipsShown = chipsScrollId != 0 && header.findViewById<View>(chipsScrollId)?.visibility == View.VISIBLE
        val row = if (!chipsShown) field else (if (chipsId != 0) header.findViewById<View>(chipsId) else null) ?: return -1
        val at = IntArray(2)
        // WhatsApp draws no fade while either has no height.
        if (field.height == 0 || row.height == 0 || !placeIn(row, header, at)) return -1
        return at[1] + row.height - field.height / 3
    }

    /** [v]'s place in [ancestor] as layout puts it, the walk offsetDescendantRectToMyCoords makes without its throw; false when [v] is not inside it. */
    private fun placeIn(v: View, ancestor: View, out: IntArray): Boolean {
        var x = 0
        var y = 0
        var d = v
        var hops = 0
        while (d !== ancestor) {
            x += d.left - d.scrollX
            y += d.top - d.scrollY
            d = d.parent as? View ?: return false
            if (++hops > 8) return false
        }
        out[0] = x
        out[1] = y
        return true
    }

    /** Matches now and again at each layout of [v], since its box sets where a gradient's colour is read. */
    private fun watchFade(v: View, match: () -> Unit) {
        runCatching(match).onFailure { HookLog.fail(FADES, it) }
        if (v.getTag(fadeTag) != null) return
        v.setTag(fadeTag, true)
        v.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> runCatching(match).onFailure { HookLog.fail(FADES, it) } }
    }

    /** The tray's root above [v], whose box the panel's fill spans. */
    private fun panelOf(v: View): View? {
        if (rootId == 0) return null
        var p = v.parent as? View
        var hops = 0
        while (p != null && hops++ < 6) {
            if (p.id == rootId) return p
            p = p.parent as? View
        }
        return null
    }

    /** Puts [colours] on WhatsApp's fade in [v] when they differ; a view with no single fade keeps WhatsApp's. */
    private fun recolourFade(v: View, colours: IntArray) {
        val fade = fadeOf(v) ?: return
        if (fade.colors?.contentEquals(colours) == true) return
        fade.colors = colours
        // The view draws the fade itself, so nothing else would redraw it.
        v.invalidate()
        HookLog.hit(FADES, v.javaClass.simpleName)
    }

    /** WhatsApp's fade in [v]: the one gradient field of its class holding a pair of colours, or null when the class holds no single one. */
    private fun fadeOf(v: View): GradientDrawable? {
        val cls = v.javaClass
        if (!fadeFields.containsKey(cls)) {
            val found = cls.declaredFields.filter { f ->
                !Modifier.isStatic(f.modifiers) && f.type == GradientDrawable::class.java && runCatching {
                    f.isAccessible = true
                    (f.get(v) as? GradientDrawable)?.colors?.size == 2
                }.getOrDefault(false)
            }
            fadeFields[cls] = found.singleOrNull()
            if (found.size != 1) HookLog.skip(FADES, "${cls.simpleName} holds ${found.size} fades")
        }
        return fadeFields[cls]?.get(v) as? GradientDrawable
    }
}
