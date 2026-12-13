// The media gallery: rounded tiles with a roomier gap, glass chips and date pills.
package com.wathemer.app.hooks.screens

import android.app.Application
import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewStub
import android.view.ViewTreeObserver
import android.widget.LinearLayout
import android.widget.TextView
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.dispatch.ViewThemeDispatcher
import com.wathemer.app.hooks.glass.IOS_STYLE
import com.wathemer.app.hooks.glass.InnerRound
import com.wathemer.app.hooks.glass.activityOf
import com.wathemer.app.hooks.glass.clearBg
import com.wathemer.app.hooks.glass.dp
import com.wathemer.app.hooks.glass.frost
import com.wathemer.app.hooks.glass.iosChip
import com.wathemer.app.hooks.glass.logOnce
import com.wathemer.app.hooks.glass.tagKey
import com.wathemer.app.hooks.waId
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier

internal object MediaTiles {

    private const val TILE_RADIUS_DP = 14f

    /** Added to each side of a tile on top of WhatsApp's own spacing. */
    private const val TILE_MARGIN_DP = 2f

    private const val GALLERY_PREFIX = "com.whatsapp.gallery."

    private const val RECYCLER = "androidx.recyclerview.widget.RecyclerView"

    private const val PINNED_TRIES = 12

    private const val MAX_CHIPS = 30

    private var sectionId = 0

    private var selectAllId = 0

    private val tileTag = tagKey("wathemer-media-tile")

    private val chipsTag = tagKey("wathemer-media-chips")

    private val chipsWatchTag = tagKey("wathemer-media-chips-watch")

    private val pillTag = tagKey("wathemer-media-date-pill")

    private val gridTag = tagKey("wathemer-media-grid")

    private val stickyTag = tagKey("wathemer-media-sticky")

    fun install(app: Application) {
        val res = app.resources
        val pkg = app.packageName
        sectionId = res.waId("media_section", pkg)
        selectAllId = res.waId("media_select_all_checkbox", pkg)
        HookLog.arm("screens/mediaTiles")
        val itemId = res.waId("media_item_view", pkg)
        if (itemId != 0) ViewThemeDispatcher.onId(itemId) { v -> runCatching { tile(v) }.onFailure { logOnce("media tile threw: $it") } }
        // Documents, links and stickers are square frames with no id of their own, so their children name them.
        for (n in listOf("sticker_view", "document_thumbnail")) {
            val id = res.waId(n, pkg)
            if (id == 0) continue
            ViewThemeDispatcher.onId(id) { v ->
                val frame = v.parent as? ViewGroup ?: return@onId
                if (frame.javaClass.name.endsWith("SquareFrameLayout")) runCatching { tile(frame) }.onFailure { logOnce("media tile threw: $it") }
            }
        }
        // Without glass the chips and dates keep WhatsApp's own fills, which the frost would cover with a white film.
        if (!ScreenOpts.glass) return
        val chipsId = res.waId("chip_layout", pkg)
        if (chipsId != 0) ViewThemeDispatcher.onId(chipsId) { v -> runCatching { chips(v) }.onFailure { logOnce("media chips threw: $it") } }
        val gridId = res.waId("grid", pkg)
        if (gridId != 0 && sectionId != 0) {
            ViewThemeDispatcher.onId(gridId) { v -> runCatching { armGrid(v) }.onFailure { logOnce("media grid threw: $it") } }
            ViewThemeDispatcher.onId(sectionId) { v -> runCatching { section(v) }.onFailure { logOnce("media date pill threw: $it") } }
        }
    }

    /** Last window asked about: these ids repeat in the attach sheet and the chat, so one answer serves a window. */
    private var askedContext: WeakReference<Context>? = null

    private var askedGallery = false

    private fun inGallery(v: View): Boolean {
        val c = v.context
        if (askedContext?.get() !== c) {
            askedGallery = activityOf(v)?.javaClass?.name?.startsWith(GALLERY_PREFIX) == true
            askedContext = WeakReference(c)
        }
        return askedGallery
    }

    // ── Tiles ──────────────────────────────────────────────────────────────────────

    /** Rounded by outline and held off its neighbours by margins, both set once: a recycled tile keeps them. */
    private fun tile(t: View) {
        if (t.getTag(tileTag) != null || !inGallery(t)) return
        t.setTag(tileTag, true)
        t.outlineProvider = InnerRound(t.dp(TILE_RADIUS_DP))
        t.clipToOutline = true
        // Written at attach, before the grid's own measure of this tile, so the first pass already has them.
        val lp = t.layoutParams as? ViewGroup.MarginLayoutParams
        val m = t.dp(TILE_MARGIN_DP).toInt()
        if (lp != null && (lp.leftMargin != m || lp.topMargin != m || lp.rightMargin != m || lp.bottomMargin != m)) {
            lp.setMargins(m, m, m, m)
            t.layoutParams = lp
        }
        HookLog.hit("screens/mediaTiles")
    }

    // ── Chips ──────────────────────────────────────────────────────────────────────

    /** Same look as the home chips, in either style. */
    private fun chips(host: View) {
        val group = host as? ViewGroup ?: return
        if (!inGallery(group)) return
        val dress = Runnable {
            for (i in 0 until group.childCount) {
                runCatching {
                    val chip = group.getChildAt(i) ?: return@runCatching
                    if (IOS_STYLE) iosChip(chip) else frost(chip, forceLabel = "media chip")
                }
            }
        }
        if (group.getTag(chipsTag) == null) {
            group.setTag(chipsTag, true)
            group.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> dress.run() }
        }
        if (group.getTag(chipsWatchTag) == null) {
            group.setTag(chipsWatchTag, true)
            watchSelection(group, dress)
        }
        group.post(dress)
    }

    /** A chip's selected state changes with no layout, so a pre-draw compares the chips' states and dresses on a change. */
    private fun watchSelection(group: ViewGroup, dress: Runnable) {
        val observer = group.viewTreeObserver
        observer.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            private var seen = -1

            override fun onPreDraw(): Boolean {
                runCatching {
                    if (!group.isAttachedToWindow) {
                        // The observer belongs to the window: leave with the view and let a re-attach arm again.
                        (if (observer.isAlive) observer else group.viewTreeObserver).removeOnPreDrawListener(this)
                        group.setTag(chipsWatchTag, null)
                    } else {
                        var mask = 0
                        for (i in 0 until minOf(group.childCount, MAX_CHIPS)) {
                            val chip = group.getChildAt(i) ?: continue
                            if (chip.isSelected || chip.isActivated) mask = mask or (1 shl i)
                        }
                        if (mask != seen) {
                            seen = mask
                            dress.run()
                        }
                    }
                }
                return true
            }
        })
    }

    // ── Date pills ─────────────────────────────────────────────────────────────────

    /** The pinned date is drawn from a detached copy of the header row, so pills wait until that copy is found. */
    private fun armGrid(grid: View) {
        // Each tab inflates its grid from a stub that keeps the id, so only the real sticky-headers grid is armed.
        if (grid is ViewStub || grid.getTag(gridTag) != null || !inGallery(grid)) return
        if (!grid.javaClass.name.endsWith("StickyHeadersRecyclerView")) return
        grid.setTag(gridTag, true)
        val dress = Runnable { runCatching { dressPinned(grid) }.onFailure { logOnce("media pinned date threw: $it") } }
        // The adapter may arrive after the grid attaches, so the look-out runs on its first layouts and then gives up.
        var tries = 0
        grid.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (grid.getTag(stickyTag) == null && tries++ < PINNED_TRIES) dress.run()
        }
        dress.run()
    }

    private fun dressPinned(grid: View) {
        if (grid.getTag(stickyTag) != null) return
        val copy = pinnedCopy(grid) ?: return
        val text = copy.findViewById<View>(sectionId) as? TextView ?: return
        grid.setTag(stickyTag, true)
        // Its row fill would sit over the glass as a band while it pins.
        clearBg(copy, "media pinned date")
        pill(text)
        val rows = grid as? ViewGroup
        if (rows != null) for (i in 0 until rows.childCount) (rows.getChildAt(i)?.findViewById<View>(sectionId) as? TextView)?.let { pill(it) }
        logOnce("media date pills armed")
    }

    /** The detached header row the grid pins, found by shape because its field names are obfuscated. */
    private fun pinnedCopy(grid: View): View? {
        var c: Class<*>? = grid.javaClass
        while (c != null && c.name != RECYCLER) {
            for (f in c.declaredFields) {
                if (f.type.isPrimitive || Modifier.isStatic(f.modifiers)) continue
                f.isAccessible = true
                val held = f.get(grid) ?: continue
                if (held is View) {
                    if (!held.isAttachedToWindow && held.findViewById<View>(sectionId) != null) return held
                    continue
                }
                var hc: Class<*>? = held.javaClass
                while (hc != null && hc != Any::class.java) {
                    for (hf in hc.declaredFields) {
                        if (hf.type.isPrimitive || Modifier.isStatic(hf.modifiers) || !View::class.java.isAssignableFrom(hf.type)) continue
                        hf.isAccessible = true
                        val v = hf.get(held) as? View ?: continue
                        if (!v.isAttachedToWindow && v.findViewById<View>(sectionId) != null) return v
                    }
                    hc = hc.superclass
                }
            }
            c = c.superclass
        }
        return null
    }

    private fun section(v: View) {
        val text = v as? TextView ?: return
        val grid = (text.parent as? View)?.parent as? View ?: return
        // Only once the pinned copy is dressed too, or the date would lose its pill the moment it pins.
        if (grid.getTag(stickyTag) == null || !inGallery(grid)) return
        pill(text)
    }

    private fun pill(text: TextView) {
        if (text.getTag(pillTag) != null) return
        text.setTag(pillTag, true)
        val d = text.resources.displayMetrics.density
        (text.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
            lp.width = ViewGroup.LayoutParams.WRAP_CONTENT
            lp.weight = 0f
            text.layoutParams = lp
        }
        text.setPadding((13f * d).toInt(), (5f * d).toInt(), (13f * d).toInt(), (5f * d).toInt())
        // The text hugs its content, so the select-all box takes the slack and keeps the row's end.
        if (selectAllId != 0) (text.parent as? ViewGroup)?.findViewById<View>(selectAllId)?.let { box ->
            (box.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                lp.width = 0
                lp.weight = 1f
                box.layoutParams = lp
            }
            (box as? TextView)?.gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        val apply = Runnable { runCatching { frost(text, ignorePadding = true, forceLabel = "media date pill") } }
        apply.run()
        text.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> apply.run() }
        HookLog.hit("screens/mediaTiles", "date pill")
    }
}
