// Restyles WhatsApp's own status tiles and avatars on the Updates tab: pill corners, names under, photo shape, the Add status entry in Circles.
package com.wathemer.app.hooks.screens

import android.app.Application
import android.content.res.Resources
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.dispatch.ViewThemeDispatcher
import com.wathemer.app.hooks.glass.dp
import com.wathemer.app.hooks.glass.insideId
import com.wathemer.app.hooks.glass.isNight
import com.wathemer.app.hooks.glass.tagKey
import com.wathemer.app.hooks.waId
import com.wathemer.app.util.ScreenOptions
import java.lang.reflect.Method
import kotlin.math.abs

internal object UpdatesTiles {

    internal const val WDS_PHOTO = "com.whatsapp.ui.wds.components.profilephoto.WDSProfilePhoto"
    internal const val THUMBNAIL = "com.whatsapp.status.api.ContactStatusThumbnail"
    private const val SHAPEABLE = "com.google.android.material.imageview.ShapeableImageView"

    /** WhatsApp's own primary text, night and day, so the global text token rewrites them as it does everywhere else. */
    private const val INK_NIGHT = 0xFFE9EDEF.toInt()
    private const val INK_DAY = 0xFF0A1014.toInt()

    private const val PILL_AVATAR_TOP_DP = 14f
    private const val ADD_ROW_GAP_DP = 12f

    /** Air between a card and the name under it, given up first when two lines would not fit. */
    private const val NAME_GAP_DP = 6f

    /** The deepest an avatar sits under the page's list: a card's avatar in its container, tile, tray and row. */
    private const val PAGE_HOPS = 8

    /** The name WhatsApp gives the photo loader of the Updates page. */
    private const val PHOTO_LOADER = "updates-fragment"

    /** How far under its row the Add status avatar sits: selector, container, row. */
    private const val ADD_ROW_HOPS = 4

    private const val TILE = "screens/updates/tiles"
    private const val PILL = "screens/updates/pill"
    private const val PHOTO = "screens/updates/photo"
    private const val ADD_PHOTO = "screens/updates/addPhoto"
    private const val ADD_ROW = "screens/updates/addRow"

    /** Every id this file reads, resolved once so no handler looks one up per attach. */
    private class Ids(res: Resources, pkg: String) {
        val updatesList = res.waId("updates_list", pkg)
        val statusList = res.waId("status_list", pkg)
        val tile = res.waId("status_tile_layout", pkg)
        val preview = res.waId("status_preview", pkg)
        val overlay = res.waId("overlay", pkg)
        val name = res.waId("contact_name", pkg)
        val avatar = res.waId("wds_profile_picture", pkg)
        val shimmer = res.waId("shimmer", pkg)
        val thumb = res.waId("contact_thumbnail", pkg)
        val rowPhoto = res.waId("wdsProfilePicture", pkg)
        val contactPhoto = res.waId("contact_photo", pkg)
        val addRow = res.waId("add_status_row_container", pkg)
        val addGroupRow = res.waId("add_group_status_row_container", pkg)
        val addChannelRow = res.waId("add_newsletter_status_row_container", pkg)
        val container = res.waId("container", pkg)
        val textBox = res.waId("contact_text_container", pkg)
    }

    @Volatile private var ids: Ids? = null
    @Volatile private var circles = false

    private val failed = HashSet<String>()

    fun install(app: Application) {
        val i = Ids(app.resources, app.packageName)
        ids = i
        val layout = ScreenOpts.of(ScreenOptions.STATUS_LAYOUT)
        circles = layout == "circles"
        val cardsShown = layout == "auto" || layout == "cards"
        val pill = ScreenOpts.on(ScreenOptions.CARD_CORNERS)
        val under = ScreenOpts.on(ScreenOptions.CARD_NAMES)
        // The loader bakes the shape into the bitmap, so the view alone would give a squircle ring round a round photo.
        val squircle = ScreenOpts.on(ScreenOptions.STATUS_PHOTO_SHAPE) && i.updatesList != 0 && PhotoBake.arm(app, PHOTO_LOADER)
        // A thumbnail's mask and ring go squircle together, so both wait for the ring painter.
        val rows = squircle && UpdatesSquircle.install(app)
        // Without the row painter only Add status, which draws no ring, takes the mask, and not under List or Thumbnail list.
        val addPhoto = squircle && !rows && i.addRow != 0 && layout != "list" && layout != "thumb_list"
        val ring = ScreenOpts.on(ScreenOptions.STATUS_RING)
        if ((pill || under) && cardsShown && i.tile != 0 && i.statusList != 0) {
            ViewThemeDispatcher.onId(i.tile) { v -> guarded(TILE) { tile(v, i, pill, under) } }
            HookLog.arm(TILE, "pill=$pill under=$under")
        }
        if ((squircle || ring) && i.updatesList != 0) {
            for (id in intArrayOf(i.avatar, i.thumb, i.rowPhoto, i.contactPhoto)) {
                if (id != 0) ViewThemeDispatcher.onId(id) { v -> guarded(PHOTO) { photo(v, i, squircle, ring, rows, addPhoto) } }
            }
            HookLog.arm(PHOTO, "squircle=$squircle ring=$ring rows=$rows")
            if (addPhoto) HookLog.arm(ADD_PHOTO, "squircle mask")
        }
        if (circles && i.statusList != 0) {
            // Add status, Add group status and Add channel status are one row layout under three ids.
            for (id in intArrayOf(i.addRow, i.addGroupRow, i.addChannelRow)) {
                if (id != 0) ViewThemeDispatcher.onId(id) { v -> guarded(ADD_ROW) { compactAddRow(v, i) } }
            }
            HookLog.arm(ADD_ROW)
        }
    }

    /** In the Circles layout only the stock hidden-entry disc counts: it holds a plain thumbnail, where a circle's frame holds a WDS photo. */
    fun isHiddenDisc(v: View): Boolean {
        val i = ids ?: return true
        if (!circles) return true
        val thumb = (v as? ViewGroup)?.findViewById<View>(i.thumb) ?: return false
        return thumb.javaClass.name != WDS_PHOTO
    }

    private inline fun guarded(name: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            if (failed.add(name)) HookLog.fail(name, t)
        }
    }

    // ── Cards ──
    private fun tile(root: View, i: Ids, pill: Boolean, under: Boolean) {
        // The single Add status tile of an empty list shares the id and lives in the page's own list; Chats' strip shares the tray's id.
        if ((root.parent as? View)?.id != i.statusList || !insideId(root, i.updatesList, 6)) return
        val group = root as? ViewGroup ?: return
        if (group.findViewById<View>(i.shimmer) != null) return
        // A tile without a picture is a list row sharing the id, and keeps WhatsApp's own layout.
        val preview = group.findViewById<View>(i.preview) ?: return
        val overlay = group.findViewById<View>(i.overlay)
        val name = group.findViewById<View>(i.name) as? TextView
        if (under) {
            val area = root.dp(UpdatesScreen.UNDER_NAME_DP).toInt()
            keepTop(preview, area)
            keepTop(overlay, area)
            // The shade only exists to keep a name legible on the picture.
            if (overlay != null && overlay.alpha != 0f) overlay.alpha = 0f
            if (name != null) {
                name.gravity = Gravity.CENTER_HORIZONTAL or Gravity.TOP
                name.setTextColor(if (isNight(root)) INK_NIGHT else INK_DAY)
                fillBand(name, area)
            }
        } else if (pill && name != null) {
            name.gravity = Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM
        }
        if (pill) {
            Pill.apply(preview)
            Pill.apply(overlay)
            centreAvatar(group, i)
        }
        HookLog.hit(TILE)
    }

    /** Gives up [px] at the bottom and keeps the tile's top; WhatsApp centres the picture, which uneven margins lift past the top. */
    private fun keepTop(v: View?, px: Int) {
        val lp = v?.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        val frame = lp as? FrameLayout.LayoutParams
        val gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        if (lp.bottomMargin == px && (frame == null || frame.gravity == gravity)) return
        lp.bottomMargin = px
        frame?.gravity = gravity
        v.layoutParams = lp
    }

    /** The name fills the band under the picture from its top, so one-line and two-line names start at the same height. */
    private fun fillBand(name: TextView, area: Int) {
        val gap = (area - 2 * name.lineHeight).coerceIn(0, name.dp(NAME_GAP_DP).toInt())
        if (name.paddingTop != gap || name.paddingBottom != 0) name.setPadding(name.paddingLeft, gap, name.paddingRight, 0)
        val lp = name.layoutParams ?: return
        if (lp.height == area) return
        lp.height = area
        name.layoutParams = lp
    }

    /** A pill has no corner for a top-left avatar, so a card whose avatar is a direct child puts it top centre. */
    private fun centreAvatar(group: ViewGroup, i: Ids) {
        val avatar = group.findViewById<View>(i.avatar) ?: return
        val lp = avatar.layoutParams as? FrameLayout.LayoutParams ?: return
        if (avatar.parent !== group) return
        val top = avatar.dp(PILL_AVATAR_TOP_DP).toInt()
        val gravity = Gravity.CENTER_HORIZONTAL or Gravity.TOP
        if (lp.gravity == gravity && lp.leftMargin == 0 && lp.rightMargin == 0 && lp.topMargin == top) return
        lp.gravity = gravity
        lp.leftMargin = 0
        lp.rightMargin = 0
        lp.topMargin = top
        avatar.layoutParams = lp
    }

    private fun isShapeable(v: View): Boolean {
        var c: Class<*>? = v.javaClass
        while (c != null) {
            if (c.name == SHAPEABLE) return true
            c = c.superclass
        }
        return false
    }

    /** Material's shape model is replaced with the same model at a corner size of half the shorter side, whenever the view is sized. */
    private object Pill {
        private val radiusKey = tagKey("wathemer-screens-pill-radius")
        private val listenKey = tagKey("wathemer-screens-pill-listener")
        private var getModel: Method? = null
        private var setModel: Method? = null
        private var withCorner: Method? = null
        private var tried = false

        fun apply(v: View?) {
            if (v == null || !isShapeable(v)) return
            fit(v)
            if (v.getTag(listenKey) == null) {
                v.setTag(listenKey, true)
                v.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ -> guarded(PILL) { fit(view) } }
            }
        }

        private fun fit(v: View) {
            val w = v.width - v.paddingLeft - v.paddingRight
            val h = v.height - v.paddingTop - v.paddingBottom
            if (w <= 0 || h <= 0 || !resolve(v)) return
            val r = minOf(w, h) / 2f
            val last = v.getTag(radiusKey) as? Float
            if (last != null && abs(last - r) < 0.5f) return
            val model = getModel?.invoke(v) ?: return
            setModel?.invoke(v, withCorner?.invoke(model, r) ?: return)
            v.setTag(radiusKey, r)
            HookLog.hit(PILL, "radius ${r.toInt()}")
        }

        private fun resolve(v: View): Boolean {
            if (getModel != null) return true
            if (tried) return false
            tried = true
            val c = v.javaClass
            val get = c.methods.singleOrNull { it.name == "getShapeAppearanceModel" && it.parameterTypes.isEmpty() }
            val model = get?.returnType
            val set = c.methods.singleOrNull { it.name == "setShapeAppearanceModel" && it.parameterTypes.size == 1 && it.parameterTypes[0] == model }
            // The one public instance method of the model that takes a float and answers another model, Material's withCornerSize.
            val corner = model?.declaredMethods?.singleOrNull {
                java.lang.reflect.Modifier.isPublic(it.modifiers) && !java.lang.reflect.Modifier.isStatic(it.modifiers) &&
                    it.returnType == model && it.parameterTypes.size == 1 && it.parameterTypes[0] == java.lang.Float.TYPE
            }
            if (get == null || set == null || corner == null) {
                HookLog.skip(PILL, "the shape model accessors are unresolved")
                return false
            }
            corner.isAccessible = true
            getModel = get
            setModel = set
            withCorner = corner
            return true
        }
    }

    // ── Photos ──
    private fun photo(v: View, i: Ids, squircle: Boolean, ring: Boolean, rows: Boolean, addPhoto: Boolean) {
        // Every chat row's avatar shares these ids, so the page's list is asked before anything else.
        if (!insideId(v, i.updatesList, PAGE_HOPS)) return
        if (v.javaClass.name == WDS_PHOTO) {
            if (squircle) PhotoShape.apply(v)
            if (ring) UpdatesRing.armWds(v)
        } else if (isThumbnail(v)) {
            if (ring) UpdatesRing.armThumb(v)
            if (rows) UpdatesSquircle.apply(v) else if (addPhoto && isAddAvatar(v, i)) UpdatesSquircle.mask(v, ADD_PHOTO)
        }
    }

    /** The Add status avatar sits as container, selector, avatar under its row; the row's other layout, which draws a ring, has no container. */
    private fun isAddAvatar(v: View, i: Ids): Boolean {
        if (i.container == 0 || !insideId(v, i.addRow, ADD_ROW_HOPS)) return false
        return ((v.parent as? View)?.parent as? View)?.id == i.container
    }

    internal fun isThumbnail(v: View): Boolean {
        var c: Class<*>? = v.javaClass
        while (c != null) {
            if (c.name == THUMBNAIL) return true
            c = c.superclass
        }
        return false
    }

    /** WhatsApp's WDS photo already ships the squircle and carries it into the ring, so choosing it is one call. */
    private object PhotoShape {
        private var setter: Method? = null
        private var getter: Method? = null
        private var squircle: Any? = null
        private var tried = false

        fun apply(v: View) {
            if (!resolve(v)) return
            if (getter?.invoke(v) === squircle) return
            setter?.invoke(v, squircle)
            HookLog.hit(PHOTO, "squircle")
        }

        private fun resolve(v: View): Boolean {
            if (setter != null) return true
            if (tried) return false
            tried = true
            val c = v.javaClass
            val set = c.methods.singleOrNull { it.name == "setProfilePhotoShape" && it.parameterTypes.size == 1 && it.parameterTypes[0].isEnum }
            val get = c.methods.singleOrNull { it.name == "getProfilePhotoShape" && it.parameterTypes.isEmpty() }
            val shape = set?.parameterTypes?.get(0)?.enumConstants?.firstOrNull { (it as Enum<*>).name == "SQUIRCLE" }
            if (set == null || get == null || shape == null) {
                HookLog.skip(PHOTO, "the photo shape setter or its SQUIRCLE constant is unresolved")
                return false
            }
            getter = get
            squircle = shape
            setter = set
            return true
        }
    }

    // ── Circles ──
    /** The stock Add entries are full-width rows; wrapping them keeps the circles after them in view. */
    private fun compactAddRow(root: View, i: Ids) {
        if ((root.parent as? View)?.id != i.statusList || !insideId(root, i.updatesList, 6)) return
        val group = root as? ViewGroup ?: return
        wrap(root)
        group.findViewById<View>(i.container)?.let { wrap(it) }
        group.findViewById<View>(i.textBox)?.let { wrap(it) }
        val gap = root.dp(ADD_ROW_GAP_DP).toInt()
        val lp = root.layoutParams as? ViewGroup.MarginLayoutParams
        if (lp != null && lp.marginEnd < gap) {
            lp.marginEnd = gap
            root.layoutParams = lp
        }
        HookLog.hit(ADD_ROW)
    }

    private fun wrap(v: View) {
        val lp = v.layoutParams ?: return
        if (lp.width == ViewGroup.LayoutParams.WRAP_CONTENT) return
        lp.width = ViewGroup.LayoutParams.WRAP_CONTENT
        v.layoutParams = lp
    }
}
