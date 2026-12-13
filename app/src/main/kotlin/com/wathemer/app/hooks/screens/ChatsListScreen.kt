// The Chats list's options: tiles, profile photo shape, unread indicator and the filter chips.
package com.wathemer.app.hooks.screens

import android.app.Application
import android.view.View
import android.view.ViewGroup
import android.view.ViewParent
import com.wathemer.app.glass.GlassView
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.WaIds
import com.wathemer.app.hooks.dispatch.ViewThemeDispatcher
import com.wathemer.app.hooks.glass.CARD_RADIUS_DP
import com.wathemer.app.hooks.glass.ChatsPage
import com.wathemer.app.hooks.glass.LIST_CARDS
import com.wathemer.app.hooks.glass.tagKey
import com.wathemer.app.hooks.waId
import com.wathemer.app.util.ScreenOptions
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier

internal object ChatsListScreen {

    private const val PHOTO_CLASS = "com.whatsapp.ui.wds.components.profilephoto.WDSProfilePhoto"

    /** The container the chats list and Archived share; no other screen has it. */
    private const val CONTAINER_SUFFIX = ".ConversationsContainer"

    /** The name WhatsApp gives the photo loader of the chats list and Archived. */
    private const val PHOTO_LOADER = "conversations-fragment"

    /** Set on a profile photo once its place is known: true for a photo of the chats list or Archived. */
    private val photoScopeTag = tagKey("wathemer-chats-photo-scope")

    private const val MEASURE = "screens/chatsList/photoShape/measure"

    // Where a photo sits: in the chats list or Archived, anywhere else, or not under a window yet.
    private const val IN_LIST = 1
    private const val ELSEWHERE = 0
    private const val UNPLACED = -1

    private var tiles = false

    /** True once Tiles is armed; the row divider switch reads it, since tiles are their own separation. */
    val tilesOn: Boolean get() = tiles

    private var marks = false

    private var segmented = false

    private var chipHostId = 0

    private var pinnedId = 0

    private var photoHit = false

    private var measureFailed = false

    fun install(app: Application) {
        val wantTiles = ScreenOpts.on(ScreenOptions.LIST_STYLE)
        val shape = ScreenOpts.of(ScreenOptions.CHAT_PHOTO_SHAPE)
        val unread = ScreenOpts.of(ScreenOptions.UNREAD)
        val wantChips = ScreenOpts.on(ScreenOptions.CHIPS)
        if (!wantTiles && shape == "whatsapp" && unread == "count" && !wantChips) return
        val res = app.resources
        val pkg = app.packageName
        val ids = ChatIds(
            row = res.waId("contact_row_container", pkg),
            photo = res.waId("contact_photo", pkg),
            badge = res.waId("conversations_row_message_count", pkg),
            bottomRow = res.waId("bottom_row", pkg),
            headerBadge = res.waId("conversations_row_unread_indicator", pkg),
            header = res.waId("conversations_row_header", pkg),
        )
        if (wantTiles) step("tiles") { tiles = ChatsListTiles.arm(ids.row) }
        if (shape != "whatsapp") step("photoShape") { installPhotoShape(app, ids, shape) }
        if (unread != "count") step("unread") { armUnread(app, ids, unread) }
        // The chips of a Tiles list need their ids too, whatever the chip style is.
        if (tiles || wantChips) {
            chipHostId = res.waId("conversations_swipe_to_reveal_filter_recycler_view", pkg)
            pinnedId = res.waId("conversations_filter_pinned_button_container", pkg)
        }
        if (wantChips) step("chips") { segmented = ChatsListChips.arm(res, pkg, chipHostId, ScreenOpts.glass && (tiles || !LIST_CARDS)) }
        if (!ScreenOpts.glass) step("plain") { ScreensPlainChats.install(marks, if (segmented) chipHostId else 0) }
    }

    /** Without glass the badges are scoped to the home page by its own ids, so the marks wait for those. */
    private fun armUnread(app: Application, ids: ChatIds, unread: String) {
        if (!ScreenOpts.glass && !ScreensPlainChats.arm(app)) {
            HookLog.skip("screens/chatsList/unread", "the chats page's ids are missing")
            return
        }
        if (ChatsListMarks.arm(app, ids, unread)) marks = ChatsListMarks.needsList
    }

    /** From the list card's sync: seats what the options draw behind the rows, and answers the clip corner, square once tiles replace the card. */
    fun syncList(page: ChatsPage, card: GlassView, radius: Float): Float {
        if (tiles || marks) step("behind") { ChatsListBehind.ensure(page, card, tiles, marks) }
        return if (tiles && card.getTag(ChatsListTiles.tag) != null) 0f else radius
    }

    /** A selected row in Tiles takes its tile's own width, so selecting lights the tile up instead of setting a narrower slab inside it. */
    fun selectionInsetX(row: View, normal: Float): Float = if (tiles && ChatsListTiles.isTileRow(row)) 0f else normal

    /** The same row takes the tile's corner too. */
    fun selectionRadius(row: View, normal: Float): Float =
        if (tiles && ChatsListTiles.isTileRow(row)) CARD_RADIUS_DP * row.resources.displayMetrics.density else normal

    /** True for the chips of a Tiles list, which sit over bare wallpaper and so carry their own blurred copy of it. */
    fun chipsSampled(host: View): Boolean = tiles && host.id != View.NO_ID && (host.id == chipHostId || host.id == pinnedId)

    /** The segmented capsule takes the whole row, or says no and leaves the pills. */
    fun dressChipRow(host: ViewGroup): Boolean {
        if (!segmented) return false
        return runCatching { ChatsListChips.dressRow(host) }.getOrDefault(false)
    }

    /** Swaps the shape the filler hands a chat photo on every bind and puts it back at every measure; a squircle also has the loader bake it. */
    private fun installPhotoShape(app: Application, ids: ChatIds, shape: String) {
        val loader = app.classLoader
        val photoCls = WaIds.clazz(loader, PHOTO_CLASS, "chat photo shape") ?: return
        val setter = photoCls.declaredMethods.firstOrNull {
            it.name == "setProfilePhotoShape" && it.parameterTypes.size == 1 && it.parameterTypes[0].isEnum
        }
        if (setter == null) {
            HookLog.skip("screens/chatsList/photoShape", "no setProfilePhotoShape on ${photoCls.name}")
            return
        }
        val wanted = if (shape == "squircle") "SQUIRCLE" else "CIRCLE"
        // The enum is obfuscated and its constants are not, so they are found by name.
        val constant = setter.parameterTypes[0].enumConstants?.firstOrNull { (it as Enum<*>).name == wanted }
        if (constant == null) {
            HookLog.skip("screens/chatsList/photoShape", "no $wanted on ${setter.parameterTypes[0].name}")
            return
        }
        if (ids.photo == 0) {
            HookLog.skip("screens/chatsList/photoShape", "contact_photo id missing")
            return
        }
        // The loader bakes the shape into the bitmap, so a squircle the view alone asked for would sit round inside it.
        if (shape == "squircle" && !PhotoBake.arm(app, PHOTO_LOADER)) {
            HookLog.skip("screens/chatsList/photoShape", "the photo loader cannot be asked for a squircle")
            return
        }
        setter.isAccessible = true
        // A photo is bound before its row is attached, so its place is read at attach and kept in a tag.
        ViewThemeDispatcher.onId(ids.photo) { v -> runCatching { seatPhoto(v, photoCls, setter, constant) } }
        XposedBridge.hookMethod(setter, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val v = param.thisObject as? View ?: return
                if (v.getTag(photoScopeTag) != true) return
                param.args[0] = constant
                if (!photoHit) {
                    photoHit = true
                    HookLog.hit("screens/chatsList/photoShape", wanted)
                }
            }
        })
        HookLog.arm("screens/chatsList/photoShape", wanted)
        step("photoShape/measure") { hookMeasure(photoCls, setter, constant, wanted) }
    }

    /** Backstop: puts a chat photo's shape back at every measure, whatever order the tag and the setter came in. */
    private fun hookMeasure(photoCls: Class<*>, setter: Method, constant: Any, wanted: String) {
        val measure = photoCls.declaredMethods.singleOrNull {
            it.name == "onMeasure" && it.parameterTypes.size == 2 && it.parameterTypes.all { t -> t == Int::class.javaPrimitiveType }
        }
        val shape = photoCls.declaredFields.singleOrNull { !Modifier.isStatic(it.modifiers) && it.type == setter.parameterTypes[0] }
        if (measure == null || shape == null) {
            HookLog.skip(MEASURE, "no single onMeasure or shape field on ${photoCls.name}")
            return
        }
        shape.isAccessible = true
        XposedBridge.hookMethod(measure, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val v = param.thisObject as? View ?: return
                try {
                    keepShape(v, setter, shape, constant, wanted)
                } catch (t: Throwable) {
                    // A throw is logged once here instead of on every measure.
                    if (!measureFailed) {
                        measureFailed = true
                        HookLog.fail(MEASURE, t)
                    }
                }
            }
        })
        HookLog.arm(MEASURE, wanted)
    }

    /** Places a photo the attach could not, then sets the shape only when it differs. */
    private fun keepShape(v: View, setter: Method, shape: Field, constant: Any, wanted: String) {
        var scope = v.getTag(photoScopeTag)
        if (scope == null) {
            val place = placeOf(v)
            if (place == UNPLACED) return
            scope = place == IN_LIST
            v.setTag(photoScopeTag, scope)
        }
        if (scope != true || shape.get(v) === constant) return
        setter.invoke(v, constant)
        HookLog.hit(MEASURE, wanted)
    }

    /** Tags a photo with its place the first time it attaches, and gives a chat photo the shape its first bind could not. */
    private fun seatPhoto(v: View, photoCls: Class<*>, setter: Method, constant: Any) {
        if (v.getTag(photoScopeTag) != null || !photoCls.isInstance(v)) return
        val place = placeOf(v)
        // An unplaced photo stays untagged, so the next attach or measure places it.
        if (place == UNPLACED) return
        v.setTag(photoScopeTag, place == IN_LIST)
        if (place == IN_LIST) setter.invoke(v, constant)
    }

    /** The classic rows of search and Updates share the photo's id, and the Communities rows share the row layout. */
    private fun placeOf(photo: View): Int {
        var p: ViewParent? = photo.parent
        var hops = 0
        while (p is View && hops < 10) {
            if (p.javaClass.name.endsWith(CONTAINER_SUFFIX)) return IN_LIST
            p = p.parent
            hops++
        }
        // A chain that ends in null never reached a window, so it says nothing about the place yet.
        return if (p == null) UNPLACED else ELSEWHERE
    }

    private inline fun step(name: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            HookLog.fail("screens/chatsList/$name", t)
        }
    }
}
