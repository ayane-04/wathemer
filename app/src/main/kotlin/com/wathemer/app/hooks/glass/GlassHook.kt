// The entry point, and the table of which WhatsApp id gets which treatment; the surfaces themselves
// live in the sibling Glass*.kt files. Only install, the two badge getters and the three wallpaper notes are called from outside.
package com.wathemer.app.hooks.glass

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.ViewOverlay
import android.view.ViewStub
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.wathemer.app.glass.BackdropCapture
import com.wathemer.app.glass.FrostDrawable
import com.wathemer.app.glass.GlassParams
import com.wathemer.app.glass.GlassShader
import com.wathemer.app.glass.GlassView
import com.wathemer.app.glass.WallpaperLook
import com.wathemer.app.hooks.ActivityLifecycle
import com.wathemer.app.hooks.ChatThemes
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.WaeCompat
import com.wathemer.app.hooks.ModulePrefs
import com.wathemer.app.hooks.WaIds
import com.wathemer.app.hooks.screens.InfoPages
import com.wathemer.app.hooks.screens.ScreensHook
import com.wathemer.app.hooks.screens.UpdatesScreen
import com.wathemer.app.hooks.dispatch.ViewThemeDispatcher
import com.wathemer.app.hooks.waId
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.util.PhotoViewers
import com.wathemer.app.util.TabOrder
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.lang.ref.WeakReference
import java.util.WeakHashMap

object GlassHook {


    private val frostHostListenerTag = tagKey("wathemer-frost-host-listener")
    private val tilePillTag = tagKey("wathemer-tile-pill")
    private val pickerFabTag = tagKey("wathemer-picker-fab-listener")

    /** Without glass, Tab order and Customize Screens still act on WhatsApp's own screens. */
    private fun installLayout(app: Application) {
        if (Application.getProcessName() != app.packageName) {
            HookLog.skip("install/layout", "only the main process shows the screens these choices shape")
            return
        }
        try {
            GlassTabOrder.install(app)
        } catch (t: Throwable) {
            HookLog.fail("glass/tabOrder", t)
        }
        ScreensHook.install(app)
        // WaEnhancer's name row follows Chats only once an order of ours moves it; WhatsApp's own order is left to WaEnhancer's rule.
        if (WaeCompat.enabled && TabOrder.effective(TAB_ORDER, IOS_STYLE) != null) {
            try {
                armWaeNameRowPlain(app)
            } catch (t: Throwable) {
                HookLog.fail("compat/toolbarRow", t)
            }
        }
        HookLog.arm("install/layout", "without Liquid Glass")
    }

    fun install(app: Application) {
        if (!loadGlassPrefs()) {
            XposedBridge.log("[$TAG] disabled by preference")
            HookLog.skip("install/GlassHook", "glass_enabled is off")
            installLayout(app)
            return
        }
        // Before any pane exists: every capture draws live views, and a ripple in one crashes the frame.
        ensureSelectorGuard()
        // A refused capture must reach the module log, and the engine has no Xposed to write it.
        BackdropCapture.onRefused = { msg ->
            XposedBridge.log("[$TAG] $msg")
            HookLog.hit("guard/captureCycle", msg)
        }
        HookLog.arm("guard/captureCycle")
        // A program that fails to compile falls back silently; the ledger has to say so.
        GlassShader.onCompileFailure = { what, t -> HookLog.fail("glass/agsl/$what", t) }
        GlassShader.onCompiled = { what -> HookLog.hit("glass/agsl/$what") }
        // The rim pass asks for a window's record through this, so the engine never imports the hook.
        GlassView.wallpaperRecordFor = { v -> wallpaperRecordOf(v) }
        // A page another opens over still lays its list out, and its glass must not take that for a scroll.
        GlassView.pageIsPaused = { v -> activityOf(v)?.let { ActivityLifecycle.isPaused(it) } == true }
        FrostDrawable.iosFor = { v -> iosGlassFor(v) }
        val res = app.resources
        // Density is only available here, so the dp to px conversion cannot live in loadGlassPrefs.
        GlassParams.defaultRimStrokePx =
            if (RIM_ALPHA > 0) RIM_WIDTH_DP * res.displayMetrics.density else 0f
        GlassParams.defaultRimStrokeColor = ((RIM_ALPHA * 255 / 100) shl 24) or 0xFFFFFF
        // The copies follow the slider through HWUI's own radius to sigma mapping, so one number blurs every surface.
        val sliderSigma = 0.57735f * BLUR_DP * res.displayMetrics.density + 0.5f
        configureCopyBlur(if (ONE_BLUR) sliderSigma else 0f)
        // iOS style's glass blurs as Apple's but never past the slider, so big panels stay see-through.
        GlassParams.iosFrostCap = if (IOS_STYLE) sliderSigma else 0f
        XposedBridge.log(
            "[$TAG] blur=${BLUR_DP}dp tint=$TINT_ALPHA displace=${DISPLACE_DP}dp " +
                "bevel=$BEVEL_FRACTION radius=${CARD_RADIUS_DP}dp " +
                "gamma=${GlassParams.defaultTransGamma} sat=${GlassParams.defaultSaturation} glow=${GlassParams.defaultBloom} " +
                "cap=${GlassParams.defaultBrightCap} " +
                "edge=${GlassParams.defaultEdgeShadow} hued=$HUED_TINT linear=$LINEAR_COPY clarity=${GlassParams.defaultDetail} " +
                "liveClarity=${BackdropCapture.liveRim} " +
                "droplet=${GlassNavDroplet.enabled} assemble=${GlassView.assembleOnAppear} " +
                "stillSkips=${GlassView.stillSkipsScroll} mediaViewer=$MEDIA_VIEWER " +
                "oneBlur=$ONE_BLUR frostSigma=$frostSigmaScreen snapRadius=$snapRadius optics=$SMALL_OPTICS " +
                "popupMorph=${GlassPopupMorph.enabled} rowOptics=$ROW_OPTICS listCards=$LIST_CARDS immersiveNav=$IMMERSIVE_NAV " +
                "iosStyle=$IOS_STYLE glassBubbles=$GLASS_BUBBLES mediaFrame=$MEDIA_FRAME " +
                "rim=$RIM_ALPHA/${RIM_WIDTH_DP}dp " +
                "rimAngle=${GlassParams.defaultRimStrokeAngle}",
        )
        if (IOS_STYLE) {
            try {
                GlassNavSize.install(app.classLoader)
            } catch (t: Throwable) {
                HookLog.fail("glass/navSize", t)
            }
            try {
                GlassScrollEdge.install(app.classLoader)
            } catch (t: Throwable) {
                HookLog.fail("glass/scrollEdge", t)
            }
        }
        // Either style: the order is the user's, and New Glass Style only decides what an untouched one means.
        try {
            GlassTabOrder.install(app)
        } catch (t: Throwable) {
            HookLog.fail("glass/tabOrder", t)
        }
        val pkg = app.packageName

        val headerId = res.waId("header", pkg)
        headerIdPin = headerId
        homeHeaderId = headerId
        val toolbarId = res.waId("toolbar", pkg)
        homeToolbarId = toolbarId
        actionBarRootId = res.waId("action_bar_root", pkg)
        val toolbarContainerId = res.waId("toolbar_container", pkg)
        val mediaViewLayoutId = res.waId("media_view_layout", pkg)
        val searchBarId = res.waId("my_search_bar", pkg)
        val pagerHolderId = res.waId("pager_holder", pkg)
        val navContainerId = res.waId("bottom_nav_container", pkg)
        navContainerIdPin = navContainerId

        if (headerId == 0 || pagerHolderId == 0) {
            XposedBridge.log("[$TAG] header/pager_holder id missing; glass not armed")
            HookLog.skip("install/GlassHook", "header or pager_holder id missing")
            return
        }
        // Before every glass handler, so an area handler on a shared id runs first; after the id check, so no option acts on glass that never armed.
        ScreensHook.install(app)

        // @android:id/list is a framework id getIdentifier cannot resolve; ViewThemeDispatcher matches raw ints.
        ViewThemeDispatcher.onId(android.R.id.list) { v -> runCatching { extendList(v) } }

        // ── The chat-list card's host ──────────────────────────────────────────────────
        // conversations_coordinator_layout stacks like a FrameLayout and pages with the content, unlike id/content.
        val coordId = res.waId("conversations_coordinator_layout", pkg)
        coordIdPin = coordId
        if (coordId != 0) ViewThemeDispatcher.onId(coordId) { v ->
            val vg = v as? ViewGroup ?: return@onId
            // Archived inherits this layout but not home's header, so it takes its own card instead of a chats page.
            if (headerIdPin != 0 && vg.rootView?.findViewById<View>(headerIdPin) == null) {
                runCatching { injectFolderCard(vg) }
                    .onFailure { XposedBridge.log("[$TAG] injectFolderCard threw: $it") }
                return@onId
            }
            // One page per coordinator: Separate Groups (WaEnhancer) runs a second chats page beside the first.
            val page = chatsPages.getOrPut(vg) { ChatsPage(vg) }
            runCatching { injectListPanel(page) }
                .onFailure { XposedBridge.log("[$TAG] injectListPanel threw: $it") }
        }

        // ── List pages with no stackable root, hosted by android.R.id.content ──────────
        // Their ActionMenuView measures zero width, nothing for a trailing pane to wrap; the card is the whole treatment.
        for ((name, label) in listOf(
            "linked_device_recycler_view" to "linked devices",
            "broadcast_lists_recycler_view" to "broadcast lists",
        )) {
            val listId = res.waId(name, pkg)
            if (listId != 0) ViewThemeDispatcher.onId(listId) { v ->
                runCatching { injectContentCard(v, label) }
                    .onFailure { XposedBridge.log("[$TAG] $label card threw: $it") }
            }
        }
        // The stub's inflatedId is its own id, so the inflated stats view attaches carrying it.
        val counterId = res.waId("broadcast_counter_view_stub", pkg)
        if (counterId != 0) ViewThemeDispatcher.onId(counterId) { v ->
            if (v is ViewStub) return@onId
            runCatching { injectBlockCard(v, "broadcast stats") }
                .onFailure { XposedBridge.log("[$TAG] broadcast stats panel threw: $it") }
        }
        val broadcastFabId = res.waId("create_new_broadcast_button", pkg)
        if (broadcastFabId != 0) ViewThemeDispatcher.onId(broadcastFabId) { v ->
            // Attach precedes layout, so the treatment runs from the button's own layout passes.
            if (v.getTag(folderFabTag) == null) {
                v.setTag(folderFabTag, true)
                v.addOnLayoutChangeListener { b, _, _, _, _, _, _, _, _ ->
                    runCatching { folderFab(b, "broadcast") }
                        .onFailure { XposedBridge.log("[$TAG] broadcast fab threw: $it") }
                }
            }
        }
        // An A/B flag swaps settings_scroll_view for a me-tab layout's nested scroller; hooking both covers either.
        for (n in listOf("settings_scroll_view", "settings_nested_scroll_view")) {
            val sid2 = res.waId(n, pkg)
            if (sid2 != 0) ViewThemeDispatcher.onId(sid2) { v ->
                runCatching { injectContentCard(v, "settings") }
                    .onFailure { XposedBridge.log("[$TAG] settings card threw: $it") }
            }
        }
        // Message info: its message on our wallpaper, its receipts on glass, Back in a glass circle.
        val rowCenterId = res.waId("conversation_row_center", pkg)
        if (rowCenterId != 0) ViewThemeDispatcher.onId(rowCenterId) { v ->
            runCatching { dressMessageInfo(v) }.onFailure { XposedBridge.log("[$TAG] message info threw: $it") }
        }
        pickerContentId = res.waId("multiple_contact_picker_content", pkg)
        // Manifest names never obfuscate, so sub-pages match by prefix; ride the lifecycle callbacks, never Activity.onPostCreate.
        ActivityLifecycle.onCreated("glassCards") { a ->
            if (!isCardedPage(a)) return@onCreated
            val name = a.javaClass.name
            val label = "${name.split('.').getOrElse(2) { "page" }}/${a.javaClass.simpleName}"
            // The breadcrumb that separates "hook never fired" from a silent guard.
            logOnce("card path armed: $label")
            val content =
                a.findViewById<ViewGroup>(android.R.id.content) ?: return@onCreated
            content.post {
                runCatching {
                    findPageScroller(content)?.let {
                        injectContentCard(it, label)
                    } ?: watchForPageScroller(content, label)
                }.onFailure { XposedBridge.log("[$TAG] $label card threw: $it") }
            }
        }

        // ── Settings pages whose scroller comes and goes ───────────────────────────────
        // A card per scroller, shown only while it is: the page scroller test misses a short list and a swapped-in scroller.
        for ((scrollerName, owner, label) in listOf(
            Triple("list_view", LIVE_LOCATION_PAGE, "live location"),
            Triple("live_location_not_sharing", LIVE_LOCATION_PAGE, "live location"),
            Triple("limit_sharing_legacy_root", "com.whatsapp.limitsharing.LimitSharingSettingActivity", "limit sharing"),
            Triple("acpv2_root", "com.whatsapp.limitsharing.LimitSharingSettingActivity", "limit sharing"),
            // Each step of the delete flow is a fragment with a scroller of its own.
            Triple("scroll_view", "com.whatsapp.accountdelete.account.delete.deletev2", "delete account"),
        )) {
            val scrollerId = res.waId(scrollerName, pkg)
            if (scrollerId != 0) ViewThemeDispatcher.onId(scrollerId) { v ->
                if (v is ViewStub) return@onId
                if (activityOf(v)?.javaClass?.name?.startsWith(owner) != true) return@onId
                runCatching { injectContentCard(v, label) }
                    .onFailure { XposedBridge.log("[$TAG] $label card threw: $it") }
            }
        }
        // Two listed pages swap their scroller for a new one in place; a row every layout of theirs holds leads to it.
        for ((rowName, owner) in listOf(
            "defense_mode_landing_description" to "com.whatsapp.security.traffic.SettingsDefenseModeActivity",
            "settings_optin_fragment" to "com.whatsapp.interopui.setting.InteropSettingsActivity",
            "settings_allowed_apps" to "com.whatsapp.interopui.setting.InteropSettingsActivity",
        )) {
            val rowId = res.waId(rowName, pkg)
            if (rowId != 0) ViewThemeDispatcher.onId(rowId) { v ->
                val a = activityOf(v) ?: return@onId
                if (a.javaClass.name != owner) return@onId
                val list = scrollerAbove(v) ?: return@onId
                val label = "${owner.split('.').getOrElse(2) { "page" }}/${a.javaClass.simpleName}"
                // Posted: content holds the row, and an insert into it from the row's attach would shift its attach loop.
                list.post {
                    runCatching { injectContentCard(list, label) }
                        .onFailure { XposedBridge.log("[$TAG] $label card threw: $it") }
                }
            }
        }
        // WhatsApp's Compose pages have no View rows or toolbar; their page clearer hands each cleared page over.
        try {
            GlassComposePages.install()
        } catch (t: Throwable) {
            HookLog.fail("glass/composePages", t)
        }

        // ── The media gallery's per-tab grids ──────────────────────────────────────────
        // Each tab inflates its grid from a stub that keeps the generic id, so the Activity scopes it.
        val gridId = res.waId("grid", pkg)
        if (gridId != 0) ViewThemeDispatcher.onId(gridId) { v ->
            if (v is ViewStub) return@onId
            // The attach sheet's grid sits on the sheet's own glass, so it is inset, never carded.
            if (isMediaPickerSheet(v)) {
                runCatching { insetPickerGrid(v) }.onFailure { XposedBridge.log("[$TAG] picker grid inset threw: $it") }
                return@onId
            }
            if (activityOf(v)?.javaClass?.name?.startsWith("com.whatsapp.gallery.") != true) return@onId
            runCatching { injectContentCard(v, "gallery", frameCard = true) }
                .onFailure { XposedBridge.log("[$TAG] gallery card threw: $it") }
        }

        // Starred's list is android.R.id.list, or recycler_view in the WDS variant; both ids are shared, so it is reached through its own container.
        val starredId = res.waId("starred_messages_content", pkg)
        val wdsListId = res.waId("recycler_view", pkg)
        if (starredId != 0) ViewThemeDispatcher.onId(starredId) { v ->
            val page = v as? ViewGroup ?: return@onId
            val list = page.findViewById<View>(android.R.id.list)
                ?: (if (wdsListId != 0) page.findViewById<View>(wdsListId) else null) ?: return@onId
            runCatching { injectContentCard(list, "starred") }
                .onFailure { XposedBridge.log("[$TAG] starred card threw: $it") }
        }
        // Their rows are messages outside a chat, placing their own bubble glass; per resume, as Message info can come and go above them.
        ActivityLifecycle.onResumed("glassMessageLists") { a ->
            if (a.javaClass.name != STARRED_ACTIVITY && a.javaClass.name != KEPT_ACTIVITY) return@onResumed
            val content = a.findViewById<ViewGroup>(android.R.id.content) ?: return@onResumed
            content.post {
                runCatching {
                    val list = content.findViewById<ViewGroup>(android.R.id.list)
                        ?: (if (wdsListId != 0) content.findViewById<ViewGroup>(wdsListId) else null)
                    if (GLASS_BUBBLES) list?.let { registerMessageList(it) }
                }.onFailure { XposedBridge.log("[$TAG] message list rows threw: $it") }
            }
        }

        // ── Snackbars ────────────────────────────────────────────────────────────────────
        // Material's slab frosted in place; found from the text view, the layout's one stable id.
        val snackTextId = res.waId("snackbar_text", pkg)
        val snackFrostTag = tagKey("wathemer-snackbar-frost")
        if (snackTextId != 0) ViewThemeDispatcher.onId(snackTextId) { v ->
            var frame: View? = v
            var depth = 0
            while (frame != null && depth < 4 && !frame.javaClass.name.endsWith("SnackbarLayout")) {
                frame = frame.parent as? View
                depth++
            }
            val f = frame ?: return@onId
            if (f.getTag(snackFrostTag) != null) return@onId
            f.setTag(snackFrostTag, true)
            // Posted: the bar measures on the frame after attach, and frost needs a real size.
            f.post {
                runCatching {
                    // No clear first: the forced frost replaces the fill, and a clear that outlives a zero-size bail leaves the bar bare.
                    // Forced: Material's snackbar bridges setBackground to setBackgroundDrawable, and the interceptor sees that path.
                    frost(
                        f, tintOverride = menuFill(MENU_SCRIM), allowSquare = true, ignorePadding = true,
                        radiusOverride = f.dp(10f), forceLabel = "snackbar",
                    )
                    logOnce("snackbar frosted")
                }
            }
        }

        // ── The updates page: its own card and big title ───────────────────────────────
        val updatesListId = res.waId("updates_list", pkg)
        if (updatesListId != 0) ViewThemeDispatcher.onId(updatesListId) { v ->
            val host = v.parent as? ViewGroup
            if (host == null || !canStack(host)) {
                XposedBridge.log(
                    "[$TAG] updates page host is ${host?.javaClass?.simpleName}, which does " +
                        "not stack; no card there"
                )
                return@onId
            }
            updatesListRef = WeakReference(v)
            updatesHostRef = WeakReference(host)
            // Content scrolls up under the title and the header, as it does on Chats.
            (v as? ViewGroup)?.clipToPadding = false
            runCatching { injectUpdatesCard(host) }
                .onFailure { XposedBridge.log("[$TAG] injectUpdatesCard threw: $it") }
            syncUpdatesCard()
        }

        // The wordmark is an image, not the toolbar's text title, so hiding it leaves the other tabs untouched.
        val logoId = res.waId("toolbar_logo", pkg)
        if (logoId != 0) ViewThemeDispatcher.onId(logoId) { v ->
            if (v.visibility != View.GONE) {
                v.visibility = View.GONE
                XposedBridge.log("[$TAG] toolbar_logo hidden for the large title")
            }
        }
        if (searchBarId != 0) ViewThemeDispatcher.onId(searchBarId) { v ->
            // Lift above the rows that scroll underneath; translationZ, since with no background there is no shadow anyway.
            if (v.translationZ < 1f) v.translationZ = 1f
            searchBarRef = WeakReference(v)
            chatsPageOf(v)?.bar = WeakReference(v)
            // The search pill starts where this bar rests; layout coords, since getLocationOnScreen samples it mid-flight.
            if (v.getTag(homeBarLayoutTag) == null) {
                v.setTag(homeBarLayoutTag, true)
                v.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
                    val content = contentRef?.get() ?: return@addOnLayoutChangeListener
                    if (view.height <= 0) return@addOnLayoutChangeListener
                    val r = Rect(0, 0, view.width, view.height)
                    if (content.offsetDescendantRect(view, r)) {
                        homeBarTop = r.top + com.wathemer.app.hooks.screens.ChatsHeaderScreen.searchShift(view)
                        homeBarHeight = r.height()
                    }
                    // No return trigger here: layout fires too early or not at all; the pane's hide callback drives it.
                }
            }
            // Injected here: at the container's attach my_search_bar is not in it yet, so findViewById returns null.
            runCatching { injectBigTitle(v) }
                .onFailure { XposedBridge.log("[$TAG] injectBigTitle threw: $it") }
        }

        // One rounded pane for the action group; register every tab's items or it collapses onto the lone overflow.
        for (n in listOf(
            "menuitem_payment_rupee_icon", "menuitem_camera", "menuitem_search",
        )) {
            val cid = res.waId(n, pkg)
            if (cid != 0) ViewThemeDispatcher.onId(cid) { v ->
                val holder = menuHolder(v); tagGroup(holder, GROUP_NORMAL); registerAction(holder)
            }
        }
        // The toolbar profile photo's cell, padded at attach so its first layout is already the padded one.
        res.waId("my_profile_photo_tap_area", pkg).takeIf { it != 0 }?.let { cid ->
            ViewThemeDispatcher.onId(cid) { v -> padMeTabPhoto(v) }
        }
        // ── The toolbar bleeds through the selection bar ───────────────────────────────
        // action_mode_bar's own visibility is the signal; overlap is not occlusion, never reintroduce a geometric test.
        // Needs a repeating watcher (onId is one-shot), one restoring writer, and skipping a toolbar that holds the bar.
        val waToolbarId = res.waId("toolbar", pkg)
        val actionBarId = res.waId("action_mode_bar", pkg)
        if (waToolbarId != 0 && actionBarId != 0) {
            ViewThemeDispatcher.onId(actionBarId) { bar ->
                runCatching { watchActionBar(bar, waToolbarId) }
                    .onFailure { XposedBridge.log("[$TAG] watchActionBar threw: $it") }
            }
            XposedBridge.log("[$TAG] toolbar bleed guard armed (toolbar=0x${waToolbarId.toString(16)})")
        } else {
            XposedBridge.log("[$TAG] toolbar bleed guard NOT armed: toolbar=$waToolbarId bar=$actionBarId")
        }
        // ── Selection mode's own icons ─────────────────────────────────────────────────
        // The normal icons stay attached underneath, so the two sets cannot be pooled; syncActionsGlass picks the owner.
        for (n in listOf(
            "menuitem_conversations_pin", "menuitem_conversations_unpin",
            "menuitem_conversations_delete", "menuitem_conversations_archive",
            "menuitem_conversations_unarchive", "menuitem_conversations_mark_read",
            "menuitem_conversations_mark_unread", "menuitem_conversations_lock",
            "menuitem_conversations_unlock", "menuitem_conversations_select_all",
            "menuitem_mute", "menuitem_unmute", "menuitem_delete",
        )) {
            val cid = res.waId(n, pkg)
            if (cid != 0) ViewThemeDispatcher.onId(cid) { v ->
                val holder = menuHolder(v); tagGroup(holder, GROUP_SELECTION); registerAction(holder)
            }
        }
        // The overflow button is in both bars, so it belongs to neither group and is always counted.
        res.waId("menuitem_overflow", pkg).takeIf { it != 0 }?.let { cid ->
            ViewThemeDispatcher.onId(cid) { v ->
                val holder = menuHolder(v); tagGroup(holder, GROUP_BOTH); registerAction(holder)
                // Reaches the chat header too, whose call buttons have no id and no tint of their own.
                runCatching { whitenActionIcons(holder) }
                    .onFailure { logOnce("action icon whitening threw: $it") }
            }
        }

        // The picker arms on contact_picker_layout; toolbar and list are names WhatsApp reuses across screens.
        val pickerId = res.waId("contact_picker_layout", pkg)
        if (pickerId != 0) ViewThemeDispatcher.onId(pickerId) { v ->
            runCatching { pickerGlass(v as? ViewGroup ?: return@onId) }
                .onFailure { XposedBridge.log("[$TAG] pickerGlass threw: $it") }
        }

        // Do not frost the voice overlay: the trashcan has no fill of its own and the lock container is full-screen; ensureLockPane styles the pill.
        val lockId = res.waId("voice_note_lock_container", pkg)
        if (lockId != 0) ViewThemeDispatcher.onId(lockId) { v ->
            // The recorder has a lock container of its own; the composer's pane stays on the composer's.
            if (!inVideoNote(v)) runCatching { ensureLockPane(v) }
        }

        // ── WaEnhancer's New UI group filter ──────────────────────────────────────────
        // A Chats/Groups pill it builds inside WhatsApp's filter row; its stock green and thick outlines sit on the card.
        if (WaeCompat.enabled) {
            HookLog.arm("compat/filterGroups")
            // Its IGStatus strip is folded into the chats card by syncListCard; armed here so the ledger names it.
            HookLog.arm("compat/igStatus")
            // Its Show Name and Bio: two id-less TextViews it adds to the home toolbar, found by that shape.
            HookLog.arm("compat/toolbarText")
            // Its Copy selection button under the reaction emojis, shelled by flattenWaeTray.
            HookLog.arm("compat/trayButtons")
            HookLog.arm("compat/trayStack")
            // WhatsApp measures the tray before it shows; the column must be what it measures.
            HookLog.arm("compat/trayPlace")
            // Its Floating Bottom Bar: the pill, its glass and the button lifts stand down once the tab bar is seen to have moved.
            HookLog.arm("compat/floatingBar")
            // Its Jump to First Message disc beside the scroll-down disc, glassed as that one is.
            HookLog.arm("compat/jumpButton")
            // Its name row follows the Chats page, wherever Tab order puts that page.
            HookLog.arm("compat/toolbarRow")
            runCatching { hookWaeTrayPlacement(app, app.classLoader) }
                .onFailure { logOnce("tray placement hook threw: $it") }
            val scrollBottomId = res.waId("scroll_bottom", pkg)
            ViewThemeDispatcher.onView { v ->
                if (v.tag == WAE_FILTERS_TAG) {
                    (v as? ViewGroup)?.let { row ->
                        runCatching { dressWaeFilterRow(row) }.onFailure { logOnce("wae filter row threw: $it") }
                    }
                } else if (isWaeToolbarText(v, homeToolbarId)) {
                    runCatching { dressWaeToolbarText(v as TextView) }
                        .onFailure { logOnce("wae toolbar text threw: $it") }
                } else if (isWaeJumpButton(v, scrollBottomId)) {
                    runCatching { glassWaeJumpButton(v as FrameLayout) }
                        .onFailure { HookLog.fail("compat/jumpButton", it) }
                }
                false
            }
        }

        // ── Filter chips + the filter button ───────────────────────────────────────────
        // No ids, no stacking host, and every capturable subtree is an ancestor, so a frost Drawable is the only option.
        val chipHostId = res.waId("conversations_swipe_to_reveal_filter_recycler_view", pkg)
        val pinnedId = res.waId("conversations_filter_pinned_button_container", pkg)
        // The region filters ride along: their chips have no ids, only content-descs, so the host is the handle there too.
        val filterListId = res.waId("filter_list", pkg)
        // The Updates page's channel interests are chips of the same kind.
        val interestsId = res.waId("interests_chip_group", pkg)
        for (hid in listOf(chipHostId, pinnedId, filterListId, interestsId)) {
            if (hid == 0) continue
            ViewThemeDispatcher.onId(hid) { host ->
                val hv = host as? ViewGroup ?: return@onId
                val frostKids = Runnable {
                    // The segmented capsule takes the whole row, or stands down and leaves the pills below.
                    if (com.wathemer.app.hooks.screens.ChatsListScreen.dressChipRow(hv)) return@Runnable
                    val sampled = com.wathemer.app.hooks.screens.ChatsListScreen.chipsSampled(hv) || onBareTab(hv)
                    for (i in 0 until hv.childCount) {
                        // iOS style draws its chips as WhatsApp for iPhone does, without glass.
                        runCatching {
                            val chip = hv.getChildAt(i) ?: return@runCatching
                            if (IOS_STYLE) iosChip(chip) else frost(chip, sampled = sampled)
                        }
                    }
                }
                // Paint: every attach. Listener: once per instance.
                if (hv.getTag(frostHostListenerTag) == null) {
                    hv.setTag(frostHostListenerTag, true)
                    hv.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> frostKids.run() }
                }
                hv.post(frostKids)
            }
        }

        // ── "See all", the region filters, and the appbar seam ─────────────────────────
        // Shared by See all and the Updates chevron, which frost's shape guard skips; a WDSButton's variant fill outranks setBackground.
        val addonId = res.waId("addon_button", pkg)
        if (addonId != 0) ViewThemeDispatcher.onId(addonId) { v -> frostOnLayout(v) }

        // ── The reply quote inside the compose pill ───────────────────────────────────
        // Tint-only: the compose pane supplies the blur; a bitmap would sample behind the pill, not the quote.
        val quoteId = res.waId("quoted_message_preview_container", pkg)
        if (quoteId != 0) ViewThemeDispatcher.onId(quoteId) { v ->
            if (!quoteColored) frostOnLayoutWith(v, chipTint(v, QUOTE_ALPHA), v.dp(QUOTE_RADIUS_DP))
        }

        // ── The same quote, inside a sent/received bubble ─────────────────────────────
        // Target the frame, not the holder (that paints over the accent bar); stands down when QUOTE_BG_COLOR is set.
        // ── And the four green triangles at its corners ───────────────────────────────
        // The frame's foreground nine-patch is a corner mask in stock green, so it is nulled; see installQuoteMaskKill.
        // WhatsApp renames the frame in each quote it builds (row, composer, voice draft), so every name is matched.
        for (frameName in listOf(
            "quoted_message_frame", "bubble_quoted_message_frame",
            "composer_quoted_message_frame", "voice_note_draft_quoted_message_frame",
        )) {
            val quoteFrameId = res.waId(frameName, pkg)
            if (quoteFrameId == 0) continue
            // The compose and draft quotes sit on the compose pill's live glass, which a wallpaper fill would cover.
            val onLiveGlass = frameName.startsWith("composer_") || frameName.startsWith("voice_note_draft_")
            installQuoteMaskKill(quoteFrameId, onLiveGlass)
            ViewThemeDispatcher.onId(quoteFrameId) { v ->
                if (!quoteColored) {
                    // The compose quote attaches as quoted_message_frame and is renamed after, so where it sits decides too.
                    val onCompose = onLiveGlass || convFooterRef?.get()?.let { isAncestorOf(it, v) } == true
                    // A bubble's own quote is WhatsApp's own while the bubbles are not glass.
                    if (!onCompose && !GLASS_BUBBLES) return@onId
                    if (onCompose) {
                        frostOnLayoutWith(v, chipTint(v, QUOTE_ALPHA), v.dp(QUOTE_RADIUS_DP))
                    } else {
                        // Blurred fill, not a film: tint-only vanishes against the dark bubble glass.
                        liquidFrostOnLayout(v, QUOTE_RADIUS_DP, QUOTE_ALPHA)
                    }
                    if (v.foreground != null) v.foreground = null
                    // The killed foreground mask was what rounded the accent bar; the clip takes over.
                    if (!v.clipToOutline) {
                        v.outlineProvider = object : ViewOutlineProvider() {
                            override fun getOutline(view: View, outline: Outline) {
                                outline.setRoundRect(
                                    0, 0, view.width, view.height, view.dp(QUOTE_RADIUS_DP),
                                )
                            }
                        }
                        v.clipToOutline = true
                    }
                }
            }
        }

        // ── The voice-recording composer ─────────────────────────────────────────────
        // Clear over the compose pill's live glass, sized to it; the compose quote it covers is hidden while it shows, or two quotes stack.
        val voiceDraftId = res.waId("voice_note_draft_layout_v2", pkg)
        if (voiceDraftId != 0) ViewThemeDispatcher.onId(voiceDraftId) { v ->
            clearBg(v, "voice_note_draft_layout_v2")
            if (quoteId != 0) runCatching { hideQuoteUnderDraft(v, quoteId) }
        }
        // Tint-only like the compose quote: a second bitmap pill doubles the panel's top edge.
        val quoteV2Id = res.waId("quoted_message_preview_container_v2", pkg)
        if (quoteV2Id != 0) ViewThemeDispatcher.onId(quoteV2Id) { v ->
            if (!quoteColored) frostOnLayoutWith(v, chipTint(v, QUOTE_ALPHA), v.dp(QUOTE_RADIUS_DP))
        }

        // Radio options sit further in than their heading; the ring starts under the heading's first letter instead.
        val privacyOptionsId = res.waId("privacy_options", pkg)
        if (privacyOptionsId != 0) ViewThemeDispatcher.onId(privacyOptionsId) { v ->
            // The stub carries this id too, and some accounts inflate an icon list here instead.
            if (v !is android.widget.RadioGroup) return@onId
            // The heading's inset less the gap the ring keeps inside its box.
            val want = Math.round(v.dp(18f))
            if (v.paddingStart != want) v.setPaddingRelative(want, v.paddingTop, v.paddingEnd, v.paddingBottom)
        }

        // Section headers go bold; weight only, the size is WhatsApp's and reads fine.
        val headerTvId = res.waId("header_textview", pkg)
        if (headerTvId != 0) ViewThemeDispatcher.onId(headerTvId) { v ->
            val tv = v as? TextView ?: return@onId
            if (tv.typeface?.isBold != true) {
                tv.setTypeface(com.wathemer.app.hooks.FontSwap.weightBase(tv.typeface), Typeface.BOLD)
            }
        }

        // Default reactions: solid dark in stock, with only wallpaper behind, so the wallpaper stamp is the glass.
        val reactionsCardId = res.waId("default_reactions_card", pkg)
        if (reactionsCardId != 0) ViewThemeDispatcher.onId(reactionsCardId) { v ->
            // A Material card accepts a custom fill and then stops rewriting its own.
            liquidFrostOnLayout(v, forceLabel = "default reactions row", optics = true)
        }
        // The same id is the home search input and the sticker search, so the window must hold the reactions row.
        val traySearchId = res.waId("search_input_layout", pkg)
        if (traySearchId != 0 && reactionsCardId != 0) ViewThemeDispatcher.onId(traySearchId) { v ->
            if (v.rootView?.findViewById<View>(reactionsCardId) == null) return@onId
            liquidFrostOnLayout(v, tintAlpha = TINT_ALPHA, forceLabel = "default reactions search", optics = true)
        }

        // Over glass the divider rule reads as a seam. INVISIBLE keeps the appbar's height where GONE would collapse it.
        val filterDividerId = res.waId("filter_divider", pkg)
        if (filterDividerId != 0) ViewThemeDispatcher.onId(filterDividerId) { v ->
            if (v.visibility != View.INVISIBLE) {
                v.visibility = View.INVISIBLE
                XposedBridge.log("[$TAG] filter_divider hidden")
            }
        }

        // ── The communities tab ────────────────────────────────────────────────────────
        // The page root does not stack, so the card is a sibling whose margins cancel its height; see injectPageCard.
        val commListId = res.waId("community_recycler_view", pkg)
        if (commListId != 0) ViewThemeDispatcher.onId(commListId) { v ->
            armPageCard(communityCard, v, communityCardTag)
            // Only this tab has the painted ItemDecorations.
            runCatching { killDecorations(v, commListId) }
                .onFailure { XposedBridge.log("[$TAG] killDecorations threw: $it") }
        }

        // ── The calls tab ──────────────────────────────────────────────────────────────
        // Same shape as Communities, measured; its own registration only because both pages are alive at once.
        val callsListId = res.waId("calls_recyclerView", pkg)
        if (callsListId != 0) ViewThemeDispatcher.onId(callsListId) { v ->
            armPageCard(callsCard, v, callsCardTag)
        }

        // The four call-action discs sit in a RecyclerView whose id is the generic list, so the hook is scoped by class.
        val genericListId = res.waId("list", pkg)
        if (genericListId != 0) ViewThemeDispatcher.onId(genericListId) { v ->
            // Routed through WaIds so a class rename logs instead of the discs quietly losing their frost.
            if (!WaIds.classIs(v, "CallInitiationHScroll")) return@onId
            val row = v as? ViewGroup ?: return@onId
            val sweep = Runnable { runCatching { frostCallActions(row) } }
            if (row.getTag(callActionsTag) == null) {
                row.setTag(callActionsTag, true)
                row.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> sweep.run() }
            }
            sweep.run()
        }

        // ── Cards on the drilled-in channel screens ────────────────────────────────────
        // The card's top is list.top, not the host origin: these screens' chrome differs and one list starts well down the window.
        // The call list's WDSDivider reads as a rule on the glass; the list recycles, so the hide re-runs on layout.
        val logsId = res.waId("logs", pkg)
        if (logsId != 0) ViewThemeDispatcher.onId(logsId) { v ->
            val vg = v as? ViewGroup ?: return@onId
            runCatching { hideWdsDividers(vg) }
            if (vg.getTag(callLogDividerTag) == null) {
                vg.setTag(callLogDividerTag, true)
                vg.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                    runCatching { hideWdsDividers(vg) }
                }
            }
        }

        for (n in listOf(
            "directory_category_list",
            "newsletter_list",
            "community_navigation_subgroup_recycler_view",
            "logs",   // the call info screen's entries
        )) {
            val lid = res.waId(n, pkg)
            if (lid == 0) continue
            ViewThemeDispatcher.onId(lid) { v ->
                val host = v.parent as? ViewGroup
                if (host == null || !canStack(host)) {
                    XposedBridge.log(
                        "[$TAG] $n host is ${host?.javaClass?.simpleName}, which does not " +
                            "stack; no card"
                    )
                    return@onId
                }
                (v as? ViewGroup)?.clipToPadding = false
                channelListRef = WeakReference(v)
                channelHostRef = WeakReference(host)
                seatChannelCard(host, v)
                if (host.getTag(channelCardTag) == null) {
                    host.setTag(channelCardTag, true)
                    host.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                        runCatching { syncChannelCard() }
                    }
                }
                // Pre-draw, not layout: the collapsing appbar moves the list by offsetTopAndBottom and no layout listener fires.
                if (v.getTag(channelListTag) == null) {
                    v.setTag(channelListTag, true)
                    v.viewTreeObserver.addOnPreDrawListener {
                        runCatching { syncChannelCard() }
                        true
                    }
                }
            }
        }

        // ── The drilled-in screens' toolbar (Channels, Explore channels) ───────────────
        // A different toolbar, in toolbar_holder rather than id/header, so none of the home action-pane work reaches it.
        val toolbarHolderId = res.waId("toolbar_holder", pkg)
        if (toolbarHolderId != 0) ViewThemeDispatcher.onId(toolbarHolderId) { v ->
            val holder = v as? ViewGroup ?: return@onId
            // The pickers give this id to a WDSSearchBar; that component has its own path and its own fills to clear.
            if (holder.javaClass.name.endsWith("WDSSearchBar")) {
                (holder as? FrameLayout)?.let { armWdsSearchBar(it, "toolbar_holder") }
                return@onId
            }
            altToolbarRef = WeakReference(holder)
            altBarRef = null                       // this screen's toolbar is discoverable
            runCatching { syncAltToolbarGlass() }
                .onFailure { XposedBridge.log("[$TAG] syncAltToolbarGlass threw: $it") }
            if (holder.getTag(altToolbarTag) == null) {
                holder.setTag(altToolbarTag, true)
                holder.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                    runCatching { syncAltToolbarGlass() }
                }
            }
        }

        // ── The communities flow's opaque accent buttons ───────────────────────────────
        // Flat green fills, frosted from a layout listener because WhatsApp applies the fill after attach.
        for (n in listOf(
            "community_navigation_add_group_button",   // "ADD GROUP", community home
            "empty_community_row_button",              // "Start your community", empty state
            "community_nux_next_button",               // "GET STARTED", creation intro
            "add_members_icon",                        // the green circle on the info page
            "community_home_add_group_icon",           // "add group", the admin row under a community
            "owner_view",                              // the "Group Admin", "Community Admin" or "Community Owner" label
            "admin_status",                            // the same label in the contact pickers
        )) {
            val bid = res.waId(n, pkg)
            // Labels, not buttons: the pill covers the whole view, so the style's padding stays as the air around the text.
            val isLabel = n == "owner_view" || n == "admin_status"
            if (bid != 0) ViewThemeDispatcher.onId(bid) { v -> if (v !is ViewStub) frostAccent(v, ignorePadding = isLabel) }
        }

        // ── The community info page's slab dividers ────────────────────────────────────
        // INVISIBLE rather than GONE keeps the separation, and the gap shows wallpaper.
        for (n in listOf(
            "community_home_top_divider",
            "community_home_header_bottom_divider_admin",
            "community_home_header_bottom_divider_non_admin",
            "community_description_bottom_divider",
            // Slips hideSlabsByShape by construction (its side margins), so it is hidden by name like the pair above.
            "community_description_top_divider",
        )) {
            val did = res.waId(n, pkg)
            if (did != 0) ViewThemeDispatcher.onId(did) { v -> hideSlab(v, n) }
        }

        // ── Hairlines on the other glassed screens ────────────────────────────────────
        // status_separator, newsletter_status_divider and list_footer_gray_divider are excluded: their parent has its own fill.
        for (n in listOf(
            "list_section_divider_status",                     // Updates page, on its glass card
            "conversation_row_favorites_footer_divider",       // Chats list, favourites footer
            "conversations_row_lists_manage_footer_divider",   // Chats list, manage-lists footer
            "search_divider",                                  // search disclaimer block
            "reactions_bottom_sheet_divider",                  // reactions sheet
            "dialog_clear_messages_content_divider",           // clear-messages dialog
            "divider_under_nav_bar",                           // call/privacy sheet
            "group_info_shortcuts_top_divider",                // group/contact info, above the Members bar
        )) {
            val did = res.waId(n, pkg)
            if (did != 0) ViewThemeDispatcher.onId(did) { v -> hideSlab(v, n) }
        }

        // Two more bands carry no id at all, so they are matched by shape, scoped to this page's own container.
        val infoListId = res.waId("community_home_fragment_container", pkg)
        if (infoListId != 0) ViewThemeDispatcher.onId(infoListId) { v ->
            val root = v as? ViewGroup ?: return@onId
            val sweep = Runnable { runCatching { hideSlabsByShape(root) } }
            if (root.getTag(slabSweepTag) == null) {
                root.setTag(slabSweepTag, true)
                // The shape walk from layout. It is a subtree walk, so not every frame.
                root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> sweep.run() }
                // The named dividers from pre-draw: one is re-shown with no bounds change, so no layout callback can catch it.
                root.viewTreeObserver.addOnPreDrawListener {
                    runCatching { reassertSlabs() }
                    true
                }
            }
            sweep.run()
        }

        // ── The call info screen ───────────────────────────────────────────────────────
        // Structurally the community home page again, measured; header_view and the appbar share bounds, so both clear.
        val collapsingId = res.waId("call_info_collapsing_toolbar", pkg)
        for (n in listOf("call_info_app_bar", "header_view")) {
            val hid = res.waId(n, pkg)
            if (hid != 0) ViewThemeDispatcher.onId(hid) { v ->
                // header_view is generic; scoped by parent or an unrelated header loses its background too.
                if (n == "header_view" && (v.parent as? View)?.id != collapsingId) return@onId
                clearBg(v, n)
            }
        }

        // The toolbar's parent cannot stack, so the nearest stacking ancestor takes the panes and the bar is passed in.
        val callInfoTitleId = res.waId("call_info_toolbar_content", pkg)
        if (callInfoTitleId != 0) ViewThemeDispatcher.onId(callInfoTitleId) { v ->
            val bar = v.parent as? ViewGroup ?: return@onId
            var holder: ViewGroup? = null
            var p = bar.parent
            while (p is ViewGroup) {
                if (canStack(p)) { holder = p; break }
                p = p.parent
            }
            val h = holder ?: return@onId
            altToolbarRef = WeakReference(h)
            altBarRef = WeakReference(bar)
            runCatching { syncAltToolbarGlass() }
                .onFailure { XposedBridge.log("[$TAG] call info toolbar threw: $it") }
            if (h.getTag(altToolbarTag) == null) {
                h.setTag(altToolbarTag, true)
                h.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                    runCatching { syncAltToolbarGlass() }
                }
            }
        }

        // The header panel goes in the CollapsingToolbarLayout, which stacks; the AppBarLayout would displace the header.
        if (collapsingId != 0) ViewThemeDispatcher.onId(collapsingId) { v ->
            val host = v as? ViewGroup ?: return@onId
            callHeaderHostRef = WeakReference(host)
            runCatching { injectCallHeaderPanel(host) }
                .onFailure { XposedBridge.log("[$TAG] injectCallHeaderPanel threw: $it") }
            syncCallHeaderPanel()
            if (host.getTag(callHeaderTag) == null) {
                host.setTag(callHeaderTag, true)
                host.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                    runCatching { syncCallHeaderPanel() }
                }
                // Insurance only: the height can change without a layout pass; the collapse itself writes no geometry here.
                host.viewTreeObserver.addOnPreDrawListener {
                    runCatching { syncCallHeaderPanel() }
                    true
                }
            }
        }

        // action_tile_icon is shared beyond these groups (the attach sheet has its own); only tiles under a known one frost.
        val tileIconId = res.waId("action_tile_icon", pkg)
        val tileGroupIds = intArrayOf(
            res.waId("call_log_actions", pkg),          // the call log's row of three
            res.waId("business_details_actions", pkg),  // contact info's row under the name
            res.waId("group_details_actions", pkg),      // group info's row under the subject
            res.waId("newsletter_details_actions", pkg), // channel info's row of four
            res.waId("community_home_header_actions", pkg), // community info's row of three
        ).filter { it != 0 }.toIntArray()
        if (tileIconId != 0 && tileGroupIds.isNotEmpty()) ViewThemeDispatcher.onId(tileIconId) { v ->
            var p: Any? = v.parent
            var known = false
            while (p is View) {
                if (p.id in tileGroupIds) { known = true; break }
                p = p.parent
            }
            if (!known) return@onId
            // Info buttons as tiles put the glass on the whole tile instead of the icon.
            if (InfoPages.tileFor(v)) return@onId
            frostCircleOnLayout(v)
        }

        // ── The community home page's appbar ───────────────────────────────────────────
        // No toolbar_holder here; the pane host is the toolbar's own parent, a FrameLayout subclass.
        val commAppBarId = res.waId("community_navigation_app_bar", pkg)
        if (commAppBarId != 0) ViewThemeDispatcher.onId(commAppBarId) { v ->
            // Opaque in stock; cleared rather than replaced, so nothing here fights a colour theme.
            clearBg(v, "community_navigation_app_bar")
        }
        val commToolbarId = res.waId("community_navigation_toolbar", pkg)
        if (commToolbarId != 0) ViewThemeDispatcher.onId(commToolbarId) { v ->
            val holder = v.parent as? ViewGroup ?: return@onId
            if (!canStack(holder)) {
                XposedBridge.log(
                    "[$TAG] community toolbar parent is ${holder.javaClass.simpleName}, which does " +
                        "not stack; no panes"
                )
                return@onId
            }
            altToolbarRef = WeakReference(holder)
            altBarRef = null                       // this screen's toolbar is discoverable
            runCatching { syncAltToolbarGlass() }
                .onFailure { XposedBridge.log("[$TAG] syncAltToolbarGlass threw: $it") }
            if (holder.getTag(altToolbarTag) == null) {
                holder.setTag(altToolbarTag, true)
                holder.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                    runCatching { syncAltToolbarGlass() }
                }
            }
        }

        // ── The conversation screen ────────────────────────────────────────────────────
        // The toolbar draws before the content here, so the holder needs a translationZ lift for rows to pass behind it.
        // Its geometry changes when the menu inflates; every pane rect is re-derived on layout and nothing is snapshotted.
        val convHolderId = res.waId("search_fragment_and_toolbar_holder", pkg)
        val convCoordId = res.waId("coordinator", pkg)
        val convFooterId = res.waId("footer", pkg)
        if (convCoordId != 0) ViewThemeDispatcher.onId(convCoordId) { v ->
            // coordinator is generic: sheets and editors carry it on a plain CoordinatorLayout, only the chat's is the lockable one.
            if (!v.javaClass.name.endsWith("LockableCoordinatorLayout")) {
                logOnce("coordinator skipped, not the chat's: ${v.javaClass.name}")
                return@onId
            }
            // A sibling of the holder, so capturing it cannot recurse; re-armed each attach since recreation replaces it.
            (v as? ViewGroup)?.let { convCoordRef = WeakReference(it) }
            runCatching { syncConvToolbar() }
        }
        // Pinned messages and the rest of the strip share the coordinator's top edge with the floated toolbar.
        val convBannerId = res.waId("banner_container", pkg)
        if (convBannerId != 0) ViewThemeDispatcher.onId(convBannerId) { v ->
            (v as? ViewGroup)?.let { banner ->
                runCatching { clearConvBanner(banner) }
                    .onFailure { XposedBridge.log("[$TAG] clearConvBanner threw: $it") }
            }
        }
        if (convHolderId != 0) ViewThemeDispatcher.onId(convHolderId) { v ->
            val holder = v as? ViewGroup ?: return@onId
            convHolderRef = WeakReference(holder)
            runCatching { floatConvToolbar(holder) }
                .onFailure { XposedBridge.log("[$TAG] floatConvToolbar threw: $it") }
            // Band before pill: convPillAlpha asks whether a band exists, so the pill tints right on its first frame.
            runCatching { syncConvBand(holder) }
                .onFailure { XposedBridge.log("[$TAG] syncConvBand threw: $it") }
            runCatching { syncConvToolbar() }
                .onFailure { XposedBridge.log("[$TAG] syncConvToolbar threw: $it") }
            if (holder.getTag(convToolbarTag) == null) {
                holder.setTag(convToolbarTag, true)
                holder.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                    runCatching { syncConvBand(holder) }
                    runCatching { syncConvToolbar() }
                }
            }
        }
        // A chat reached again after another opened over it re-attaches nothing, so its shared refs are pointed back on resume.
        ActivityLifecycle.onResumed("glassConversation") { a ->
            if (a.javaClass.name != "com.whatsapp.Conversation") return@onResumed
            adoptConversation(a.window?.decorView ?: return@onResumed)
        }
        if (convFooterId != 0) ViewThemeDispatcher.onId(convFooterId) { v ->
            val footer = v as? ViewGroup ?: return@onId
            // footer is generic; scoped by the compose row so no unrelated footer picks this up.
            if (footer.findViewById<View>(res.waId("input_layout", pkg)) == null) {
                return@onId
            }
            convFooterRef = WeakReference(footer)
            runCatching { floatConvFooter(footer) }
                .onFailure { XposedBridge.log("[$TAG] floatConvFooter threw: $it") }
            runCatching { syncConvFooter() }
                .onFailure { XposedBridge.log("[$TAG] syncConvFooter threw: $it") }
            if (footer.getTag(convFooterTag) == null) {
                footer.setTag(convFooterTag, true)
                footer.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                    runCatching { syncConvFooter() }
                }
            }
        }
        // ── The chat scroll and search discs ─────────────────────────────────────────────
        // All inflate from stubs that keep their ids, so the stub itself must be skipped.
        for (n in listOf(
            "scroll_bottom", "search_fab",
            "next_important_message", "ai_voice_entry_fab", "active_cart",
        )) {
            val fid = res.waId(n, pkg)
            if (fid == 0) continue
            ViewThemeDispatcher.onId(fid) { v ->
                if (v is ViewStub) return@onId
                runCatching { glassChatFab(v, n) }
                    .onFailure { XposedBridge.log("[$TAG] $n glass threw: $it") }
            }
        }
        // A bare ImageView, so the pane host has nowhere to go; the frost disc is the fallback.
        val aiRepliesId = res.waId("ai_replies", pkg)
        if (aiRepliesId != 0) ViewThemeDispatcher.onId(aiRepliesId) { v ->
            if (v is ViewStub) return@onId
            frostCircleOnLayout(v)
        }

        // ── The mention autocomplete panel ───────────────────────────────────────────────
        // A live pane, not a film: the chat under the list must blur or the two text layers fight.
        val mentionAttachId = res.waId("mention_attach", pkg)
        if (mentionAttachId != 0) ViewThemeDispatcher.onId(mentionAttachId) { v ->
            val host = v as? FrameLayout ?: return@onId
            val apply = Runnable { runCatching { syncMentionPane(host) } }
            apply.run()
            if (host.getTag(frostListenerTag) == null) {
                host.setTag(frostListenerTag, true)
                host.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> apply.run() }
            }
        }

        // ── Row-side pills: swipe hint, channel replies, quick forward, reaction counts ──
        // Hand-built rather than frost(): a lone-emoji reaction pill is as tall as wide and the aspect gate drops it.
        for (n in listOf(
            "swipe_to_reply_hint",
            "message_hint",
            "replies_pill_container_key",
            "newsletter_quick_forwarding_pill_container_key",
            "reactions_bubble_layout",
        )) {
            val pid2 = res.waId(n, pkg)
            if (pid2 != 0) ViewThemeDispatcher.onId(pid2) { v ->
                // A reaction hangs on its bubble, so a solid bubble keeps WhatsApp's own.
                if (n == "reactions_bubble_layout" && !GLASS_BUBBLES) return@onId
                watchFrostPosition(v)
                val apply = Runnable {
                    runCatching {
                        if (v.height <= 0) return@runCatching
                        if (v.getTag(pillPadTag) == null) {
                            v.setTag(pillPadTag, true)
                            val ex = v.dp(3f).toInt()
                            val ey = v.dp(1.5f).toInt()
                            v.setPadding(
                                v.paddingLeft + ex, v.paddingTop + ey,
                                v.paddingRight + ex, v.paddingBottom + ey,
                            )
                        }
                        val existing = v.getTag(frostTag) as? FrostDrawable
                        if (existing != null && v.background === existing) {
                            existing.setRadius(v.height / 2f)
                            return@runCatching
                        }
                        // Over a photo in the viewers the wallpaper is not behind it: the viewers' see-through frost there.
                        val act = activityOf(v)?.javaClass?.name ?: ""
                        val overMedia = act.contains(".mediaview.") || act.contains(".viewonce.")
                        // Blurred wallpaper, not a film, which lets the bubble edge through; the reactions pill, a lens over its bubble, stays a stamp.
                        val d = FrostDrawable(
                            v, if (overMedia) null else { host -> wallpaperRecordOf(host) }, v.height / 2f,
                            if (overMedia) REPLY_FROST else glassTint(CHIP_ALPHA),
                            strokeWidth = v.dp(1f), strokeColor = glassTint(CHIP_RIM_ALPHA),
                            ignorePadding = true,
                            optics = if (SMALL_OPTICS && n != "reactions_bubble_layout" && !overMedia) pillOptics(v) else null,
                        )
                        v.setTag(frostTag, d)
                        v.background = d
                    }
                }
                apply.run()
                if (v.getTag(frostListenerTag) == null) {
                    v.setTag(frostListenerTag, true)
                    v.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> apply.run() }
                }
            }
        }

        // The round forward button beside media rows; action_button is generic, so only the one that sits with rate_button.
        val fwdActionId = res.waId("action_button", pkg)
        val fwdRateId = res.waId("rate_button", pkg)
        if (fwdActionId != 0 && fwdRateId != 0) {
            ViewThemeDispatcher.onId(fwdActionId) { v ->
                if (activityOf(v)?.javaClass?.name?.endsWith(".Conversation") != true) return@onId
                if ((v.parent as? ViewGroup)?.findViewById<View>(fwdRateId) == null) return@onId
                frostCircleForced(v, "forward disc", keepBare = true)
            }
            ViewThemeDispatcher.onId(fwdRateId) { v ->
                if (activityOf(v)?.javaClass?.name?.endsWith(".Conversation") == true) frostCircleForced(v, "forward disc", keepBare = true)
            }
        }

        // The forward picker's send bar, an opaque strip under the recipients.
        val pickerFooterId = res.waId("footer_container", pkg)
        val pickerShadowId = res.waId("shadow_top", pkg)
        if (pickerFooterId != 0) ViewThemeDispatcher.onId(pickerFooterId) { v ->
            if (activityOf(v)?.javaClass?.name?.contains(".picker.") != true) return@onId
            liquidFrostOnLayout(v, 20f, TINT_ALPHA)
            if (pickerShadowId != 0) {
                (v as? ViewGroup)?.findViewById<View>(pickerShadowId)?.let { s ->
                    if (s.visibility != View.INVISIBLE) s.visibility = View.INVISIBLE
                }
            }
        }

        // ── The pickers' own buttons ─────────────────────────────────────────────────────
        // Next on the multi-select pickers, the check on New group and Next on New community; the ids are shared with plain buttons, so the fab class scopes them.
        for (n in listOf("next_btn", "ok_btn", "new_community_next_button")) {
            val fabId = res.waId(n, pkg)
            if (fabId == 0) continue
            ViewThemeDispatcher.onId(fabId) { v ->
                if (!isWdsFab(v) || (n == "next_btn" && (pickerContentId == 0 || !insideId(v, pickerContentId, 4)))) return@onId
                // Attach precedes layout and WDSFab rebuilds its fill after it, so the treatment runs from the button's own layout passes.
                if (v.getTag(pickerFabTag) == null) {
                    v.setTag(pickerFabTag, true)
                    v.addOnLayoutChangeListener { b, _, _, _, _, _, _, _, _ ->
                        runCatching { glassPickerFab(b) }.onFailure { logOnce("picker fab $n threw: $it") }
                    }
                }
            }
        }

        // ── Calls tab leftovers ──────────────────────────────────────────────────────────
        // The joinable-call row keeps a static ripple, which ensureBgHook's colour swap cannot reach.
        val joinableRootId = res.waId("joinable_call_log_root_view", pkg)
        val callRowId = res.waId("call_row_container", pkg)
        if (joinableRootId != 0 && callRowId != 0) ViewThemeDispatcher.onId(callRowId) { v ->
            if (insideId(v, joinableRootId, 3)) liquidFrostOnLayout(v, 16f)
        }
        // Cleared to a hole by the shell clearer while the call-action discs beside it are frosted.
        val addFavId = res.waId("add_favorite_icon", pkg)
        if (addFavId != 0) ViewThemeDispatcher.onId(addFavId) { v -> frostCircleOnLayout(v) }
        // The call-link sheet's inner box has no id of its own; its sibling names the row.
        val callLinkId = res.waId("call_link", pkg)
        if (callLinkId != 0) ViewThemeDispatcher.onId(callLinkId) { v ->
            val box = (v.parent as? ViewGroup)?.let { p ->
                (0 until p.childCount).map { p.getChildAt(it) }.firstOrNull { c ->
                    c !is GlassView && c.id == View.NO_ID && c.background != null && c !is ViewGroup
                }
            } ?: return@onId
            // The sheet's own glass shows what is behind it, so a control's tint, not the wallpaper.
            frostOnLayoutWith(box, chipTint(box), box.dp(16f))
        }
        val linkIconId = res.waId("link_icon", pkg)
        // link_icon is generic: only the call link rows, not the link tiles of Media, links and docs.
        val linkBtnId = res.waId("link_btn", pkg)
        val callLinkRowId = res.waId("call_link_row", pkg)
        if (linkIconId != 0) ViewThemeDispatcher.onId(linkIconId) { v ->
            if (!insideId(v, linkBtnId, 2) && !insideId(v, callLinkRowId, 2)) return@onId
            frostCircleOnLayout(v)
        }

        // ── Stock discs and pills the screen dumps still found ───────────────────────────
        // Status privacy's audience icons sit on WhatsApp's grey circles over the card.
        for (n in listOf("my_contacts_icon", "excluded_icon", "included_icon", "privacy_settings_custom_list_emoji")) {
            val discId = res.waId(n, pkg)
            if (discId != 0) ViewThemeDispatcher.onId(discId) { v -> frostCircleOnLayout(v) }
        }
        // The Meta app shortcuts closing Settings and the You tab; icon_container is generic, so only theirs.
        val bookmarksId = res.waId("bookmarks_horizontal", pkg)
        val bookmarkIconId = res.waId("icon_container", pkg)
        if (bookmarksId != 0 && bookmarkIconId != 0) ViewThemeDispatcher.onId(bookmarkIconId) { v ->
            if (insideId(v, bookmarksId, 5)) frostCircleOnLayout(v)
        }
        // Meta AI's landing reaches under the floated compose pill, so its scroller takes the list's bottom clearance.
        val convLandingId = res.waId("meta_ai_ftux_root", pkg)
        if (convLandingId != 0) ViewThemeDispatcher.onId(convLandingId) { v ->
            runCatching { padConvLandingAtAttach(v) }
                .onFailure { XposedBridge.log("[$TAG] meta ai landing pad threw: $it") }
        }
        // Meta AI's suggested prompts lie on the chat's wallpaper; WhatsApp sets their fill at bind, so the frost is forced.
        val promptId = res.waId("item_meta_ai_recommendation_layout", pkg)
        if (promptId != 0) ViewThemeDispatcher.onId(promptId) { v ->
            // WhatsApp's own corner, read before its fill goes.
            val radius = readCornerRadius(v)?.let { it / v.resources.displayMetrics.density } ?: META_PROMPT_RADIUS_DP
            runCatching { liquidFrostOnLayout(v, radius, forceLabel = "meta ai prompt") }
                .onFailure { XposedBridge.log("[$TAG] meta ai prompt frost threw: $it") }
        }
        // Group info's Members and Settings tabs float bare: in the list over the wallpaper, pinned under the header over the rows.
        for (n in listOf("group_info_shortcuts_bar_inflow", "group_info_shortcuts_bar_sticky")) {
            val barId = res.waId(n, pkg)
            if (barId != 0) ViewThemeDispatcher.onId(barId) { v ->
                runCatching { shortcutsBarPill(v, live = n.endsWith("sticky")) }
                    .onFailure { XposedBridge.log("[$TAG] $n pill threw: $it") }
            }
        }
        // The quick contact popup's buttons sit bare under the photo; its row's id is generic, so the popup's own divider finds it.
        val quickDividerId = res.waId("quick_contact_divider", pkg)
        val quickButtonsId = res.waId("buttons", pkg)
        if (quickDividerId != 0 && quickButtonsId != 0) ViewThemeDispatcher.onId(quickDividerId) { v ->
            val popup = v.parent as? ViewGroup ?: return@onId
            val row = popup.findViewById<View>(quickButtonsId)?.takeIf { it.parent === popup } as? LinearLayout ?: return@onId
            runCatching { quickContactPill(row) }.onFailure { XposedBridge.log("[$TAG] quick contact pill threw: $it") }
        }
        // iOS style: the attach sheet's close button sits bare on the sheet; iOS gives a sheet's close a glass circle.
        val sheetBarId = res.waId("toolbar", pkg)
        val sheetLayoutId = res.waId("gallery_picker_layout", pkg)
        val sheetNavId = res.waId("wds_toolbar_nav_button", pkg)
        if (sheetBarId != 0 && sheetLayoutId != 0 && sheetNavId != 0) ViewThemeDispatcher.onId(sheetBarId) { v ->
            if (!IOS_STYLE || v !is ViewGroup || !insideId(v, sheetLayoutId, 4) || !isMediaPickerSheet(v)) return@onId
            runCatching { sheetBackFrost(v, sheetNavId) }.onFailure { XposedBridge.log("[$TAG] sheet close threw: $it") }
        }
        // The camera tile heading the attach sheet's grid paints a dark square; its label names it.
        val tileLabelId = res.waId("action_tile_label", pkg)
        if (tileLabelId != 0) ViewThemeDispatcher.onId(tileLabelId) { v ->
            val tile = (v.parent as? View)?.parent as? View ?: return@onId
            if (!tile.javaClass.name.endsWith("SquareFrameLayout") || !isMediaPickerSheet(tile)) return@onId
            runCatching { frostPickerTile(tile) }.onFailure { XposedBridge.log("[$TAG] picker tile frost threw: $it") }
        }

        // The attach sheet's gallery button has no id, so it is found by class under its container.
        val stickyId = res.waId("sticky_views_container", pkg)
        if (stickyId != 0) ViewThemeDispatcher.onView { v ->
            if (v.javaClass.name == "com.whatsapp.ui.wds.components.fab.WDSFab" && (v.parent as? View)?.id == stickyId) {
                // WDSFab rebuilds its fill after attach, so the treatment runs again on every layout.
                val apply = Runnable { runCatching { glassAttachFab(v) }.onFailure { logOnce("attach fab glass threw: $it") } }
                apply.run()
                if (v.getTag(frostListenerTag) == null) {
                    v.setTag(frostListenerTag, true)
                    v.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> apply.run() }
                }
            }
            false
        }
        // The tray's bar and send circle sit over the sheet's glass and its photos; their ids belong to the attach layouts alone.
        for (n in listOf("emoji_edit_text_with_expressions_tray_linear_layout_subview", "gallery_selected_container")) {
            val barId = res.waId(n, pkg)
            if (barId != 0) ViewThemeDispatcher.onId(barId) { v ->
                if (v is ViewStub) return@onId
                runCatching { frostAttachBar(v) }.onFailure { XposedBridge.log("[$TAG] attach bar frost threw: $it") }
            }
        }
        for (n in listOf("send_media_btn", "gallery_done_btn")) {
            val btnId = res.waId(n, pkg)
            if (btnId != 0) ViewThemeDispatcher.onId(btnId) { v ->
                runCatching { frostAttachSend(v) }.onFailure { XposedBridge.log("[$TAG] attach send frost threw: $it") }
            }
        }

        // ── The balloons WhatsApp paints in code ─────────────────────────────────────────
        // All take their fill from the bubble resolver at bind time, so the frost re-applies per layout.
        // The date rows lie on the wallpaper; the scroll date floats over the messages and takes a live pane in pinConvDate.
        val dateRowId = res.waId("conversation_row_date_divider", pkg)
        if (dateRowId != 0) ViewThemeDispatcher.onId(dateRowId) { v ->
            if (v is ViewStub) return@onId
            if (com.wathemer.app.hooks.screens.ChatScreen.plainDate(v)) return@onId
            liquidFrostOnLayout(v, keepPadding = true, optics = true)
        }
        // Otherwise the scroll date shows behind the header capsule.
        val dateHeaderId = res.waId("date_divider_header", pkg)
        if (dateHeaderId != 0) ViewThemeDispatcher.onId(dateHeaderId) { v ->
            if (v !is ViewStub) pinConvDate(v)
        }
        val tiBubbleId = res.waId("ti_bubble", pkg)
        if (tiBubbleId != 0) ViewThemeDispatcher.onId(tiBubbleId) { v ->
            // It is a bubble, so it follows the bubbles.
            if (!GLASS_BUBBLES) return@onId
            // Only the bubble; the dots are a sibling drawable and must keep animating.
            liquidFrostOnLayout(v, keepPadding = true, optics = true)
        }
        val unreadTvId = res.waId("unread_divider_tv", pkg)
        if (unreadTvId != 0) ViewThemeDispatcher.onId(unreadTvId) { v ->
            // The band is the parent's flat colour; the pill shape belongs on the text.
            (v.parent as? View)?.let { p -> if (p.background != null) clearBg(p, "unread band") }
            // Stock leaves this label unpadded and unbacked, so the pill needs the band's own padding back.
            padUnreadPill(v)
            liquidFrostOnLayout(v, keepPadding = true, optics = true)
        }
        // A video's label and a document's page count sit inside their own bubble and are no notice.
        val infoInBubbleIds = intArrayOf(
            res.waId("video_info_view", pkg), res.waId("media_container", pkg),
            res.waId("info_touch_target", pkg), res.waId("metadata_container", pkg),
        ).filter { it != 0 }.toIntArray()
        // info is one of the most reused ids in the app, so the activity scope; a join request renames it at bind and two ad notices at construction.
        for (noticeName in listOf(
            "info", "group_membership_approval_request_system_message_text",
            "ctwa_data_disclosure_system_message_text", "partner_deeplink_context_system_message_text",
        )) {
            val noticeId = res.waId(noticeName, pkg)
            if (noticeId != 0) ViewThemeDispatcher.onId(noticeId) { v ->
                if (infoInBubbleIds.contains((v.parent as? View)?.id ?: View.NO_ID)) return@onId
                if (activityOf(v)?.javaClass?.name?.endsWith(".Conversation") != true) return@onId
                liquidFrostOnLayout(v, 16f, keepPadding = true)
            }
        }
        // The card for an unsaved number floats over the chat like a banner, so it takes the banner's tint-only frost.
        val strangerCardId = res.waId("block_add_footer_floating_content", pkg)
        if (strangerCardId != 0) ViewThemeDispatcher.onId(strangerCardId) { v ->
            if (activityOf(v)?.javaClass?.name?.endsWith(".Conversation") != true) return@onId
            frostOnLayoutWith(v, chipTint(v), v.dp(16f), ignorePadding = true)
        }

        // With no bubble on the row this timestamp chip IS the surface; everywhere else it sits inside a bubble already.
        bubblelessRootIds = intArrayOf(
            res.waId("sticker_root", pkg),
            res.waId("push_to_video_root", pkg),
            res.waId("conversation_row_sticker_album_sticker_container", pkg),
        ).filter { it != 0 }.toIntArray()
        val dateWrapId = res.waId("date_wrapper", pkg)
        // Two stickers sent together each carry a chip, under their own block rather than the row's root.
        val chipParentIds = bubblelessRootIds + listOf(res.waId("sticker_1", pkg), res.waId("sticker_2", pkg)).filter { it != 0 }
        if (dateWrapId != 0 && chipParentIds.isNotEmpty()) ViewThemeDispatcher.onId(dateWrapId) { v ->
            val pid = (v.parent as? View)?.id ?: return@onId
            if (!chipParentIds.contains(pid)) return@onId
            // No clearBg first: the frost replaces the fill anyway, and the stock drawable still holds the inset.
            liquidFrostOnLayout(v, keepPadding = true, optics = true)
        }

        // The group intro card's glass, and its outline buttons as controls on it.
        armGroupIntro(app)

        // ── Search-in-chat ───────────────────────────────────────────────────────────────
        // Scoped to Conversation: the home search screen reuses this id with its own treatment.
        val convSearchRootId = res.waId("search_fragment", pkg)
        val convSearchBarId = res.waId("search_view_toolbar", pkg)
        if (convSearchRootId != 0) ViewThemeDispatcher.onId(convSearchRootId) { v ->
            if (activityOf(v)?.javaClass?.name?.endsWith(".Conversation") != true) return@onId
            clearBg(v, "conversation search root")
            // The bar itself gets the capsule pane from syncConvToolbar; only its fill goes here.
            if (convSearchBarId != 0) {
                (v as? ViewGroup)?.findViewById<View>(convSearchBarId)?.let { bar ->
                    clearBg(bar, "conversation search bar")
                }
            }
        }

        // Elevation zeroed: a translucent button casting a shadow reads as a smudge, not as raised.
        val sendContainerId = res.waId("send_container", pkg)
        if (sendContainerId != 0) ViewThemeDispatcher.onId(sendContainerId) { v ->
            // The recorder's send has no glass pane to replace it, so it keeps WhatsApp's disc and its ripple.
            if (inVideoNote(v)) return@onId
            if (v.elevation != 0f || v.translationZ != 0f) {
                v.stateListAnimator = null
                v.elevation = 0f
                v.translationZ = 0f
                logOnce("send button elevation zeroed")
            }
            // The fill is a RippleDrawable, so clearing it also costs the touch ripple; stands down for a user colour.
            if (!sendColored && !ChatThemes.sendOwned(v)) clearBg(v, "send_container")
        }

        // ── The video message recorder ───────────────────────────────────────────────────
        // Night only: by day its scrim is light and carries dark text, which a dark backdrop would hide.
        val vnRootId = res.waId("push_to_video_root_view", pkg)
        if (vnRootId != 0) ViewThemeDispatcher.onId(vnRootId) { v ->
            if (v !is ViewGroup || !isNight(v)) return@onId
            runCatching { armVideoNoteBackdrop(v) }.onFailure { logOnce("video message backdrop threw: $it") }
        }
        // Its controls sit on that backdrop, so they take tint-only frost; a second pane would draw the same glass twice.
        for ((vnName, vnLabel) in listOf(
            "switch_camera_btn" to "video message camera switch",
            "ptv_pause_resume_btn" to "video message pause",
        )) {
            val vnId = res.waId(vnName, pkg)
            // Dark only: the light disc is already translucent dark, and its white glyph would vanish on a light frost.
            if (vnId != 0) ViewThemeDispatcher.onId(vnId) { v ->
                if (v !is ViewStub && isNight(v) && inVideoNote(v)) frostVideoNote(v, vnLabel, circle = true)
            }
        }
        val vnBarId = res.waId("bottom_actions", pkg)
        if (vnBarId != 0) ViewThemeDispatcher.onId(vnBarId) { v ->
            if (inVideoNote(v)) frostVideoNote(v, "video message bar", circle = false)
        }
        // Its own pill for the hold row sits lower than the bar and would show as a second one.
        val vnInputId = res.waId("input_layout", pkg)
        if (vnInputId != 0) ViewThemeDispatcher.onId(vnInputId) { v ->
            if (inVideoNote(v)) clearBg(v, "video message input")
        }
        val vnDiscardId = res.waId("discard_btn", pkg)
        if (vnDiscardId != 0) ViewThemeDispatcher.onId(vnDiscardId) { v ->
            if (isNight(v) && inVideoNote(v)) {
                (v as? ImageView)?.imageTintList = ColorStateList.valueOf(Color.WHITE)
            }
        }

        // On clear glass the stock glyph reads near-black, so it goes white; dictation_btn stays for the UNRESOLVED log.
        for (n in listOf("send", "voice_note_btn", "dictation_btn")) {
            val gid = res.waId(n, pkg)
            if (gid == 0) continue
            ViewThemeDispatcher.onId(gid) { v ->
                // Edit message keeps its own glyph, which WhatsApp tints by state; a white set once here would fight it.
                if (n == "send" && GlassEditMessage.ownsGlyph(v)) return@onId
                if (!sendIconColored && !ChatThemes.sendIconOwned(v)) {
                    (v as? ImageView)?.imageTintList =
                        ColorStateList.valueOf(Color.WHITE)
                }
            }
        }
        // The forward and share picker's send disc is WhatsApp-green; send is shared with the chat and the editors, so the picker's own root scopes it, after the glyph above.
        val pickerSendId = res.waId("send", pkg)
        if (pickerSendId != 0 && pickerId != 0) ViewThemeDispatcher.onId(pickerSendId) { v ->
            if (sendColored || (v.parent as? View)?.id != pickerId) return@onId
            runCatching { frostAttachSend(v, glyph = !sendIconColored) }.onFailure { logOnce("picker send frost threw: $it") }
        }

        // ── The follow button on the updates card ──────────────────────────────────────
        // No pane fits (every capturable subtree is an ancestor), so the chips' frost, scoped since button_view is generic.
        val followContainerId = res.waId("quick_follow_button_container", pkg)
        val followBtnId = res.waId("button_view", pkg)
        if (followBtnId != 0 && followContainerId != 0) {
            ViewThemeDispatcher.onId(followBtnId) { v ->
                if ((v.parent as? View)?.id == followContainerId) frostOnLayout(v)
            }
        }

        // ── The add-status tile on the updates card ─────────────────────────────────────
        // Stock is an opaque slab and a pane cannot go in, so the chips' frost with a card-like corner; the tile is too tall for a pill.
        val statusTileId = res.waId("status_tile_layout", pkg)
        if (statusTileId != 0) ViewThemeDispatcher.onId(statusTileId) { v ->
            frostOnLayoutWith(v, chipTint(v), v.dp(16f))
        }

        // ── The rest of the updates card's stock leftovers ──────────────────────────────
        // The share strip under the tiles; one id per Facebook/Instagram link state.
        for (n in listOf(
            "updates_contextual_migration_share_view",
            "updates_contextual_status_and_channel_share_view",
            "updates_contextual_status_and_channel_upsell",
        )) {
            val sid = res.waId(n, pkg)
            if (sid != 0) ViewThemeDispatcher.onId(sid) { v ->
                frostShareStrip(v, res.waId("anchor", pkg))
            }
        }
        // The radius matches the slab it replaces.
        val adBannerId = res.waId("advertise_banner_container", pkg)
        if (adBannerId != 0) ViewThemeDispatcher.onId(adBannerId) { v ->
            frostOnLayoutWith(v, chipTint(v), v.dp(12f))
        }
        // Muted tile and hidden disc: both ids are generic, so only the status tray's instances count.
        val statusTrayId = res.waId("status_list", pkg)
        val mutedTileId = res.waId("buttons_layout", pkg)
        val mutedSlabId = res.waId("status_preview", pkg)
        if (statusTrayId != 0 && mutedTileId != 0 && mutedSlabId != 0) {
            ViewThemeDispatcher.onId(mutedTileId) { v ->
                if (!insideId(v, statusTrayId, 4)) return@onId
                (v as? ViewGroup)?.findViewById<View>(mutedSlabId)
                    ?.let { frostOnLayoutWith(it, chipTint(it), it.dp(16f)) }
            }
        }
        val hiddenDiscId = res.waId("contact_selector", pkg)
        if (statusTrayId != 0 && hiddenDiscId != 0) ViewThemeDispatcher.onId(hiddenDiscId) { v ->
            if (insideId(v, statusTrayId, 5) && UpdatesScreen.isHiddenDisc(v)) frostCircleOnLayout(v)
        }
        // The megaphone card root carries the fill but no id; its action button names it.
        val megaBtnId = res.waId("megaphone_action_button", pkg)
        if (megaBtnId != 0) ViewThemeDispatcher.onId(megaBtnId) { v ->
            var anc: View? = v.parent as? View
            var hops = 0
            while (anc != null && hops < 4 && anc.background == null) { anc = anc.parent as? View; hops++ }
            anc?.takeIf { it.background != null }
                ?.let { frostOnLayoutWith(it, chipTint(it), it.dp(16f)) }
        }
        // A transient full-width slab while a follow request runs; whatever is behind it, card or wallpaper, is enough for that moment.
        val qfProgressId = res.waId("quick_follow_progressBar", pkg)
        if (qfProgressId != 0) ViewThemeDispatcher.onId(qfProgressId) { v ->
            (v.parent as? View)?.let { p -> if (p.background != null) clearBg(p, "quick follow strip") }
        }
        // WDSBanner paints its fill in code after attach, so the frost re-applies per layout.
        ViewThemeDispatcher.onView { v ->
            if (v.javaClass.name == "com.whatsapp.ui.wds.components.banners.WDSBanner") {
                // Full bounds: the banner's own padding is the gap, and drawing inside it leaves none.
                frostOnLayoutWith(v, chipTint(v), v.dp(16f), ignorePadding = true)
            }
            false
        }
        // My Statuses ships the home FABs in a foreign window, out of the fab-pane machinery's reach; glassPageFab stands in.
        for (n in listOf("fab", "fab_second")) {
            val fid = res.waId(n, pkg)
            if (fid == 0) continue
            ViewThemeDispatcher.onId(fid) { v ->
                if (activityOf(v)?.javaClass?.name
                        ?.startsWith("com.whatsapp.status.playback.MyStatuses") != true
                ) return@onId
                val apply = Runnable { runCatching { glassPageFab(v) } }
                apply.run()
                if (v.getTag(frostListenerTag) == null) {
                    v.setTag(frostListenerTag, true)
                    v.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> apply.run() }
                }
            }
        }

        // Status privacy parks viewport slack inside its stretched column; wrapped, the card hugs real content.
        val spHeaderId = res.waId("see_my_status_header", pkg)
        if (spHeaderId != 0) ViewThemeDispatcher.onId(spHeaderId) { v ->
            val col = v.parent as? View ?: return@onId
            val lp = col.layoutParams ?: return@onId
            if (lp.height != ViewGroup.LayoutParams.WRAP_CONTENT) {
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
                col.layoutParams = lp
            }
        }

        // ── Bottom sheets ──────────────────────────────────────────────────────────────
        // Material's own container, so this covers every sheet; sheets live in their own window, so screen coordinates.
        val sheetId = res.waId("design_bottom_sheet", pkg)
        if (sheetId != 0) ViewThemeDispatcher.onId(sheetId) { v ->
            // The pane is MATCH_PARENT, so the 0x0 a sheet attaches at is no obstacle.
            runCatching { injectSheetGlass(v) }
                .onFailure { XposedBridge.log("[$TAG] injectSheetGlass threw: $it") }
        }

        // ── Self-declared sheets ─────────────────────────────────────────────────────────
        // These carry BottomSheetBehavior, so design_bottom_sheet misses them; call popups and webview sheets stay stock by decision.
        for (n in listOf(
            "bottom_sheet",
            "audio_chat_bottom_sheet",
            "pre_call_sheet_content",
            "psa_bottom_sheet_root",
            "virality_bottom_sheet",
            "list_holder",
            "selected_list_holder",
        )) {
            val selfSheetId = res.waId(n, pkg)
            if (selfSheetId == 0) continue
            ViewThemeDispatcher.onId(selfSheetId) { v ->
                runCatching { glassSelfSheet(v, n) }
                    .onFailure { XposedBridge.log("[$TAG] self sheet $n threw: $it") }
            }
        }

        // ── Sheet contents that paint OVER the wrapper's glass ──────────────────────────
        // No shell clearing reaches a dialog window, so these roots keep painting; this id also roots a full page, and only the sheet is a card.
        val galleryPickerId = res.waId("gallery_picker_layout", pkg)
        if (galleryPickerId != 0) ViewThemeDispatcher.onId(galleryPickerId) { v ->
            if (!isMediaPickerSheet(v)) return@onId
            liquidFrostOnLayout(v, CARD_RADIUS_DP, TINT_ALPHA)
            // The grid reaches the edges, so uncontained it draws across the sheet's top corners.
            if (!v.clipToOutline) {
                v.outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        val r = view.dp(CARD_RADIUS_DP)
                        // Bottom carried past the edge: a sheet rounds its top corners only.
                        outline.setRoundRect(0, 0, view.width, view.height + r.toInt(), r)
                    }
                }
                v.clipToOutline = true
            }
        }
        for (n in listOf(
            "sticker_pack_preview_bottom_sheet_layout",
            "view_replies_bottom_sheet",
            "answering_keyboard_popup",
            "history_drawer_content",
        )) {
            val sid3 = res.waId(n, pkg)
            if (sid3 != 0) ViewThemeDispatcher.onId(sid3) { v ->
                behindOrLiquidFrost(v, CARD_RADIUS_DP, TINT_ALPHA)
            }
        }

        // ── The small overlay windows ────────────────────────────────────────────────────
        // Toasts and tooltips live in their own windows, so only their own view can carry glass: the screen behind, from a snapshot.
        for (n in listOf("toast_layout", "card_container")) {
            val tid = res.waId(n, pkg)
            if (tid != 0) ViewThemeDispatcher.onId(tid) { v ->
                behindOrLiquidFrost(v, 16f)
            }
        }
        // The skin tone menu's fill is on its popup's panel above these ids, so that panel takes the same frost.
        for (n in listOf("single_skin_tone_selector", "skin_tone_selector")) {
            val toneId = res.waId(n, pkg)
            if (toneId != 0) ViewThemeDispatcher.onId(toneId) { v -> frostSkinToneMenu(v, 16f) }
        }
        for (n in listOf("tooltip_text", "ai_voice_tooltip_container")) {
            val tid2 = res.waId(n, pkg)
            if (tid2 != 0) ViewThemeDispatcher.onId(tid2) { v -> behindOrLiquidFrost(v) }
        }
        // Plain dialogs paint their card on a view of their layout; the id names a view in it and the number is how far up the card sits.
        for ((n, up) in listOf(
            "report_spam_dialog_root" to 0,
            "block_confirmation_dialog_root" to 0,
            "paa_request_dialog_root" to 0,
            "report_spam_dialog_success_button_layout" to 1,
            "report_to_whatsapp" to 2,
            "integrity_trust_checkbox_container" to 2,
            "remove_transaction_title" to 2,
            "loading_title" to 1,
            "progress_title" to 1,
            "lottie_container" to 1,
        )) {
            val cardKeyId = res.waId(n, pkg)
            if (cardKeyId == 0) continue
            ViewThemeDispatcher.onId(cardKeyId) { v ->
                var card: View = v
                var climb = up
                while (climb-- > 0) card = card.parent as? View ?: return@onId
                // A card without its stock fill means the layout moved on, so glass nothing.
                if (card.background == null) {
                    logOnce("dialog card of $n has no fill, left alone")
                    return@onId
                }
                behindOrLiquidFrost(card, CARD_RADIUS_DP, TINT_ALPHA)
            }
        }
        // Raw Dialogs: no parentPanel, so panelGlass never sees them; the forward picker's strip is in its Activity's window and keeps the wallpaper.
        for (n in listOf("permission_request_dialog", "nag_text", "recipients_container")) {
            val did2 = res.waId(n, pkg)
            // The media editor's strip shares this id and sits over the photo, where a wallpaper fill is wrong.
            val pickerStripOnly = n == "recipients_container"
            if (did2 != 0) ViewThemeDispatcher.onId(did2) { v ->
                if (pickerStripOnly && !inOverlayWindow(v) && activityOf(v)?.javaClass?.name?.contains(".picker.") != true) return@onId
                // In the picker's own window the footer holding the strip is already frosted, and a second frost doubles the tint.
                if (pickerStripOnly && !inOverlayWindow(v) && pickerFooterId != 0 && insideId(v, pickerFooterId, 3)) return@onId
                behindOrLiquidFrost(v, CARD_RADIUS_DP, TINT_ALPHA)
            }
        }

        // ── Inline opaque panels ───────────────────────────────────────────────────────
        // parentPanel reaches every AlertDialog; the editors' body joins.
        for (n in listOf("media_picker_popup_content", "parentPanel", "emoji_edit_text_layout")) {
            val pid = res.waId(n, pkg)
            if (pid == 0) continue
            ViewThemeDispatcher.onId(pid) { v ->
                runCatching { panelGlass(v, n) }
                    .onFailure { XposedBridge.log("[$TAG] panelGlass($n) threw: $it") }
            }
        }
        // Registered after the loop above: the sheet's card arms once its pane exists.
        GlassAttachSheet.install(res, pkg)
        // Its own opaque bar would sit as a slab on that glass; the panel behind is the surface.
        val emojiBarId = res.waId("emoji_edit_text_toolbar", pkg)
        if (emojiBarId != 0) ViewThemeDispatcher.onId(emojiBarId) { v ->
            clearBg(v, "emoji_edit_text_toolbar")
            // A drawable, never a pane: this coordinator orders touch by child index; the appbar has no id.
            val holder = (v.parent as? View)
                ?.takeIf { it.javaClass.name.contains("AppBarLayout") } ?: v
            // Forced on the bar itself: it is kept cleared above, and a plain frost there is swapped straight back.
            runCatching {
                behindOrLiquidFrost(
                    holder, CARD_RADIUS_DP, TINT_ALPHA,
                    forceLabel = if (holder === v) "emoji_edit_text_toolbar" else null,
                )
            }.onFailure { logOnce("emoji edit toolbar frost threw: $it") }
        }
        // The tray draws no fill of its own, so in a dialog it shows the window behind straight through.
        val emojiCoordId = res.waId("emoji_edit_text_coordinator", pkg)
        // The host picks the id in the tray's constructor, so a chat's can be either.
        for (n in listOf("expressions_tray_view_id", "dynamic_expressions_tray_view_id")) {
            val trayViewId = res.waId(n, pkg)
            if (trayViewId == 0) continue
            val staticId = n == "expressions_tray_view_id"
            ViewThemeDispatcher.onId(trayViewId) { v ->
                val editor = staticId && emojiCoordId != 0 && v.rootView?.findViewById<View>(emojiCoordId) != null
                // In a chat only wallpaper lies behind the tray, the list ending above it, and Edit message shows its chat's; any other host keeps its own panel.
                val chat = !editor && !inOverlayWindow(v) &&
                    (activityOf(v)?.javaClass?.name?.endsWith(".Conversation") == true || inEditMessage(v))
                if (!editor && !chat) return@onId
                runCatching {
                    behindOrLiquidFrost(v, CARD_RADIUS_DP, TINT_ALPHA, forceLabel = if (chat) "chat tray" else null)
                }.onFailure { logOnce("expressions tray frost threw: $it") }
            }
        }

        // ── The reactions tray ─────────────────────────────────────────────────────────
        // It rides three transform AnimatorSets, so the glass is a pane inside the tray, where it rides them too.
        val trayId = res.waId("reactions_tray_layout", pkg)
        if (trayId != 0) ViewThemeDispatcher.onId(trayId) { v ->
            runCatching { frostReactionsTray(v) }
                .onFailure { XposedBridge.log("[$TAG] reactions tray frost threw: $it") }
        }

        // ── The settings cover ─────────────────────────────────────────────────────────
        // me_tab_cover_photo is the flat band behind the profile header; clearing it lets the wallpaper run full height.
        val coverId = res.waId("me_tab_cover_photo", pkg)
        if (coverId != 0) ViewThemeDispatcher.onId(coverId) { v -> clearBg(v, "me_tab_cover_photo") }

        // ── The call screen ────────────────────────────────────────────────────────────
        // Audio calls only: video renders into a Surface no capture can see, so the glass stands down live.
        val callRootId = res.waId("call_screen_root", pkg)
        if (callRootId != 0) ViewThemeDispatcher.onId(callRootId) { v ->
            runCatching { callScreenGlass(v as? ViewGroup ?: return@onId) }
                .onFailure { XposedBridge.log("[$TAG] call screen glass threw: $it") }
        }
        // WA re-inflates and re-shows its own call backdrop after connect; the wallpaper wins only if this loses every time.
        val callBgId = res.waId("call_background", pkg)
        if (callBgId != 0) ViewThemeDispatcher.onId(callBgId) { v ->
            if (v.rootView?.findViewWithTag<View>("wt_wallpaper") != null) v.visibility = View.INVISIBLE
        }
        // The card can rebuild without the root re-attaching; its own registration keeps the refs live.
        val callCardId = res.waId("call_controls_card", pkg)
        if (callCardId != 0) ViewThemeDispatcher.onId(callCardId) { v ->
            runCatching { callCardGlass(v as? ViewGroup ?: return@onId) }
                .onFailure { XposedBridge.log("[$TAG] call card glass threw: $it") }
        }
        // The More rows carry their own opaque fills over the card's stamp; any row label's attach is the inflate signal.
        for (n in listOf("noise_cancellation_label", "more_toggle_label", "more_item_label")) {
            val moreLabelId = res.waId(n, pkg)
            if (moreLabelId != 0) ViewThemeDispatcher.onId(moreLabelId) { v ->
                runCatching { callMoreMenuGlass(v) }
                    .onFailure { XposedBridge.log("[$TAG] call more menu threw: $it") }
            }
        }
        // Each fills from its own background, which is what is retinted; send_message_btn is a bare frame and declines.
        for (n in listOf("minimize_btn", "participant_btn", "network_health_btn", "security_btn", "send_message_btn")) {
            val bid = res.waId(n, pkg)
            if (bid == 0) continue
            ViewThemeDispatcher.onId(bid) { v ->
                if (v.rootView?.findViewWithTag<View>("wt_wallpaper") == null) return@onId
                runCatching { tintWdsShape(v.background, chipTint(v)) }
            }
        }

        // ── Overflow / dropdown menus ──────────────────────────────────────────────────
        // A popup exposes no container id and its fill lives in another window, so its rows are found by these three ids.
        menuRowId = res.waId("content", pkg)
        menuTitleId = res.waId("menu_title", pkg)
        menuSelRowId = res.waId("message_selection_drop_down_row_text", pkg)
        ensurePopupGlass()
        // The floating message menu's list carries its own fill; the popup path clears it while the switch is on.
        if (WaeCompat.enabled) HookLog.arm("compat/floatingMenu")
        else HookLog.skip("compat/floatingMenu", "waenhancer_compat is off")

        // ── The floating message menu's action card ──────────────────────────────────────
        // WhatsApp's iOS-style long-press menu (a server flag, or WaEnhancer's toggle) parks its actions in this card over the chat.
        val selBottomId = res.waId("message_selection_bottom_menu", pkg)
        if (selBottomId != 0) {
            if (!WaeCompat.enabled) HookLog.skip("compat/floatingMenuBar", "waenhancer_compat is off")
            else {
                HookLog.arm("compat/floatingMenuBar")
                ViewThemeDispatcher.onId(selBottomId) { v ->
                    runCatching { glassSelectionBottomMenu(v) }
                        .onFailure { XposedBridge.log("[$TAG] selection bottom menu glass threw: $it") }
                }
            }
        }

        // ── Attachment tile pills ──────────────────────────────────────────────────────
        // The pill is the icon's own background; scoped through the holders because icon is one of the most reused ids.
        val attachIconId = res.waId("icon", pkg)
        if (attachIconId != 0) for (n in listOf(
            "pickfiletype_gallery_holder", "pickfiletype_location_holder",
            "pickfiletype_contact_holder", "pickfiletype_document_holder",
            "pickfiletype_poll_holder", "pickfiletype_payment_holder",
            "pickfiletype_event_holder", "pickfiletype_imagine_sheet_holder",
            "pickfiletype_camera_holder", "pickfiletype_audio_holder",
            "pickfiletype_music_holder", "pickfiletype_quiz_holder",
            "pickfiletype_question_holder", "pickfiletype_group_status_holder",
            "pickfiletype_pix_holder", "pickfiletype_remittance_holder",
            "pickfiletype_call_link",
        )) {
            val hid = res.waId(n, pkg)
            if (hid == 0) continue
            ViewThemeDispatcher.onId(hid) { holder ->
                val icon = holder.findViewById<View>(attachIconId) ?: return@onId
                // Before the first layout, so the row is already its grown height.
                runCatching { GlassAttachSheet.squareTile(icon) }.onFailure { logOnce("attach tile square threw: $it") }
                // On layout: at attach the icon is 0x0 and frost refuses it. Registration guarded, the frost is not.
                if (icon.getTag(tilePillTag) == null) {
                    icon.setTag(tilePillTag, true)
                    icon.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                        runCatching { GlassAttachSheet.frostTile(v) }
                    }
                }
                icon.post { runCatching { GlassAttachSheet.frostTile(icon) } }
            }
        }

        // One component, three ids; a stub's inflatedId is its own, so the usual id misses those pages.
        for (n in listOf("wds_search_bar", "search_bar", "persistent_search_bar")) {
            val barId = res.waId(n, pkg)
            if (barId == 0) continue
            ViewThemeDispatcher.onId(barId) { v ->
                // The stub fires this id too, and it is not the bar.
                val bar = v as? FrameLayout ?: return@onId
                armWdsSearchBar(bar, n)
            }
        }

        // Portrait layout only: its root paints the accent colour, which shows once the bar's fill is cleared.
        val locationFrameId = res.waId("map_center_frame", pkg)
        if (locationFrameId != 0) ViewThemeDispatcher.onId(locationFrameId) { v ->
            runCatching { armLocationHeader(v) }
                .onFailure { logOnce("send location header threw: $it") }
        }

        // The SearchView path declines hosts that cannot carry a pane; search_bar_layout joins for where search_view sits in a LinearLayout.
        for (sn in listOf("search_view", "search_bar_layout")) {
            val searchViewId = res.waId(sn, pkg)
            if (searchViewId != 0) ViewThemeDispatcher.onId(searchViewId) { v ->
                armSearchLayoutDriver(v) { syncSearchViewGlass(v) }
                runCatching { syncSearchViewGlass(v) }
                    .onFailure { logOnce("search view glass threw on $sn: $it") }
            }
        }

        // The band under the photo: its fill is a FOREGROUND, it has no id, so its parent reaches it.
        val photoSectionId = res.waId("me_tab_profile_info_photo_section", pkg)
        if (photoSectionId != 0) ViewThemeDispatcher.onId(photoSectionId) { v ->
            val section = v as? ViewGroup ?: return@onId
            val strip = Runnable {
                for (i in 0 until section.childCount) {
                    val c = section.getChildAt(i) ?: continue
                    if (c is ViewGroup || c is ViewStub) continue
                    if (c.foreground != null) {
                        c.foreground = null
                        logOnce("me tab photo band foreground cleared")
                    }
                }
            }
            strip.run()
            if (section.getTag(frostHostListenerTag) == null) {
                section.setTag(frostHostListenerTag, true)
                section.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> strip.run() }
            }
        }
        val meTabId = res.waId("me_tab_container", pkg)
        if (meTabId != 0) ViewThemeDispatcher.onId(meTabId) { v ->
            runCatching { ensureMeTabCard(v) }
                .onFailure { logOnce("me tab card threw: $it") }
        }

        val searchInnerId = res.waId("search_bar_inner_layout", pkg)
        if (searchInnerId != 0) ViewThemeDispatcher.onId(searchInnerId) { v ->
            clearBg(v, "search_bar_inner_layout")
            // clearBg always runs, so a failed pane means an invisible search bar; log it or there is nothing to go on.
            runCatching { injectSearchFieldGlass(v) }
                .onFailure { logOnce("search field glass FAILED, bar is now transparent with no pane: $it") }
            // Line its sides up with the two strips rather than WhatsApp's own inset.
            (v.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                val side = (16 * v.resources.displayMetrics.density).toInt()
                if (lp.leftMargin != side || lp.rightMargin != side) {
                    lp.leftMargin = side
                    lp.rightMargin = side
                    lp.marginStart = side
                    lp.marginEnd = side
                    v.layoutParams = lp
                }
            }
        }

        if (toolbarId != 0) ViewThemeDispatcher.onId(toolbarId) { v ->
            toolbarRef = WeakReference(v)
            // Also driven from here: the channel screens are a different Activity, so id/content's listener never fires there.
            syncToolbarTitle()
            if (v.getTag(toolbarTitleTag) == null) {
                v.setTag(toolbarTitleTag, true)
                v.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> syncToolbarTitle() }
            }
            // Edit message clears its own bar once its chat's wallpaper stands behind it; bare on WhatsApp's dim its title can be dark.
            if (GlassEditMessage.ownsBar(v)) return@onId
            // No pane behind the toolbar; cleared so the blurred wallpaper itself is the frost.
            clearBg(v, "toolbar")
            // Pad the toolbar's end or the pane clips at the screen edge; tighter than the free-floating surfaces.
            val side = (8 * v.resources.displayMetrics.density).toInt()
            if (v.paddingEnd != side) {
                v.setPaddingRelative(v.paddingStart, v.paddingTop, side, v.paddingBottom)
            }
        }
        // The toolbar id is shared by every page, so the map screen is picked out by its Activity.
        if (toolbarId != 0) ViewThemeDispatcher.onId(toolbarId) { v ->
            runCatching { armLiveLocationHeader(v) }
                .onFailure { logOnce("live location header arm threw: $it") }
        }
        if (toolbarContainerId != 0) ViewThemeDispatcher.onId(toolbarContainerId) { v ->
            // The media viewer reuses this id; its strip is left to the media viewer's own glass switch.
            if (mediaViewLayoutId != 0 && insideId(v, mediaViewLayoutId, 2)) return@onId
            clearBg(v, "toolbar_container")
        }
        // Keeps the toolbar and nav see-through when WhatsApp re-applies fills; forcedBg decides which views, not id.
        ensureBgHook()

        // ── Bottom nav: float it as a pill with content passing behind ─────────────────
        // Floated by a negative top margin: the weighted id/content absorbs the space and grows underneath the pill.
        if (navContainerId != 0) ViewThemeDispatcher.onId(navContainerId) { v ->
            runCatching { floatNav(v) }.onFailure { XposedBridge.log("[$TAG] floatNav threw: $it") }
        }
        // The nav keeps its own themeable fill; round both views, they share bounds and the square one shows through.
        for (n in listOf("bottom_nav", "bottom_nav_container")) {
            val nid = res.waId(n, pkg)
            if (nid == 0) continue
            ViewThemeDispatcher.onId(nid) { v ->
                if (n == "bottom_nav") {
                    navBarRef = WeakReference(v)
                    // Its Floating Bottom Bar moves the tab bar after the pill has floated, and the bar attaches again from where it lands.
                    runCatching { standDownForFloatingBar(v) }.onFailure { HookLog.fail("compat/floatingBar", it) }
                }
                roundView(v, n)
                // The outline provider reads view.height, so invalidate on resize; registration guarded, roundView is not.
                if (v.getTag(navRoundListenerTag) == null) {
                    v.setTag(navRoundListenerTag, true)
                    v.addOnLayoutChangeListener { view, _, t, _, b, _, _, _, _ ->
                        if (b - t > 0) view.invalidateOutline()
                    }
                }
            }
        }
        // ── The active tab pill ──────────────────────────────────────────────────────────
        // A pane only for the droplet, which reads the indicators' layout boxes; Material animates them by transform, which no pane follows.
        val pillId = res.waId("navigation_bar_item_active_indicator_view", pkg)
        if (pillId != 0 && !tokenTabPillSet) {
            // Forced in either path: the menu view re-applies its own indicator drawable on every refresh, and that fires no layout.
            if (GlassNavDroplet.enabled) {
                ViewThemeDispatcher.onId(pillId) { v -> GlassNavDroplet.arm(v) }
            } else {
                ViewThemeDispatcher.onId(pillId) { v ->
                    frostOnLayout(v, forceLabel = "active tab pill")
                    // The lens hooks the tab under the indicator whatever draws the pill.
                    if (IOS_STYLE) runCatching { GlassNavLens.armItem(v) }
                    runCatching { GlassNavDroplet.armPress(v) }
                        .onFailure { logOnce("tab press highlight threw: $it") }
                }
            }
        } else if (pillId != 0 && IOS_STYLE) {
            ViewThemeDispatcher.onId(pillId) { v -> runCatching { GlassNavLens.armItem(v) } }
        }

        // A seam across the pill; hide it INVISIBLE so the nav's height does not change under us.
        val dividerId = res.waId("bottom_nav_divider", pkg)
        if (dividerId != 0) ViewThemeDispatcher.onId(dividerId) { v ->
            if (v.visibility != View.INVISIBLE) v.visibility = View.INVISIBLE
        }
        // Not per-view attach callbacks: fab's onId never fires again after a recreation, so id/content's layout drives it.
        fabIds = listOf("fab", "extended_mini_fab", "fab_second", "fab_third", "fabText")
            .map { res.waId(it, pkg) }
            .filter { it != 0 }
            .toIntArray()
        // WaEnhancer's Floating Bottom Bar moves the other three and not these.
        waeUnmovedFabIds = listOf("fab_third", "fabText").map { res.waId(it, pkg) }.filter { it != 0 }.toIntArray()
        ensureFabSlideHook()
        runCatching {
            val p = ModulePrefs.open()
            p.reload()
            fabColored = p.getInt(Prefs.OVR_FAB_BG, 0) != 0
            miniFabColored = p.getInt(Prefs.OVR_MINI_FAB_BG, 0) != 0
            sendColored = p.getInt(Prefs.COMPOSE_SEND_BG, 0) != 0
            sendIconColored = p.getInt(Prefs.COMPOSE_SEND_ICON, 0) != 0
            quoteColored = p.getInt(Prefs.QUOTE_BG_COLOR, 0) != 0
            // Either toolbar token stands us down: the icon sweep cannot tell which toolbar it is looking at.
            toolbarIconsColored =
                p.getInt(Prefs.OVR_TOOLBAR_ICONS, 0) != 0 ||
                p.getInt(Prefs.CHAT_TOOLBAR_ICONS, 0) != 0
        }.onFailure { XposedBridge.log("[$TAG] fab colour prefs unreadable: $it") }

        ViewThemeDispatcher.onId(headerId) { header ->
            headerRef = WeakReference(header)
            // Re-bind the pane to each new header or it stays tied to a dead one and the pill vanishes at random.
            actionsGlassRef?.get()?.let { g -> bindPane(g, header, "toolbar actions") }
            registerFadeOnHide(header)
            runCatching { injectToolbarGlass(header, pagerHolderId) }
                .onFailure { XposedBridge.log("[$TAG] injectToolbarGlass threw: $it") }
            // Contact info reuses this id; infoHeaderGlass tells the two apart by the collapsing photo.
            runCatching { infoHeaderGlass(header) }
                .onFailure { XposedBridge.log("[$TAG] infoHeaderGlass threw: $it") }
        }

        // ── Home -> conversation: the open transition and the row ids ───────────────────
        rowContainerId = res.waId("contact_row_container", pkg)
        callRowContainerId = res.waId("call_row_container", pkg)
        ensureChatOpenTransition()
        // Row selection rides ensureBgHook (see rowSelectionPane); it must exist before the first row binds.
        if (rowContainerId != 0 || callRowContainerId != 0) ensureBgHook()

        // ── The search screen ──────────────────────────────────────────────────────────
        searchInputId = res.waId("search_input", pkg)
        searchResultListId = res.waId("result_list", pkg)
        armSearchResults(app)
        // ── A pane per search result ──────────────────────────────────────────────────
        // One pane stamping a rect per row, so cost does not grow with results; an empty query yields no rects at all.
        if (searchResultListId != 0) ViewThemeDispatcher.onId(searchResultListId) { v ->
            runCatching { searchRowGlass(v) }
                .onFailure { XposedBridge.log("[$TAG] searchRowGlass threw: $it") }
        }
        // divider is generic: only ever resolved inside the search fragment's subtree, never against the window.
        searchDividerId = res.waId("divider", pkg)
        val searchFragmentId = res.waId("search_fragment", pkg)
        if (searchFragmentId != 0) ViewThemeDispatcher.onId(searchFragmentId) { v ->
            runCatching { layoutSearchScreen(v) }
                .onFailure { XposedBridge.log("[$TAG] layoutSearchScreen threw: $it") }
        }

        // ── Contact info: five groups that look like one wall of text ──────────────────
        // Gives back the grouping the transparency pass erased; keyed on the *_details_card ids, one per info screen.
        for (n in listOf(
            "contact_details_card",
            "group_details_card",
            "newsletter_details_card",
            "business_details_card",
        )) {
            val id = res.waId(n, pkg)
            if (id == 0) continue
            ViewThemeDispatcher.onId(id) { v ->
                runCatching { infoCardGlass(v) }
                    .onFailure { XposedBridge.log("[$TAG] infoCardGlass threw: $it") }
            }
        }
        infoHeaderPlaceholderId = res.waId("header_placeholder", pkg)
        infoParticipantsId = res.waId("participants_card", pkg)
        infoMemberSheetId = res.waId("group_participants_search", pkg)
        if (infoMemberSheetId != 0) ViewThemeDispatcher.onId(infoMemberSheetId) { v ->
            runCatching { memberSheetPane(v) }
                .onFailure { XposedBridge.log("[$TAG] memberSheetPane threw: $it") }
        }

        infoCollapsingPhotoId = res.waId("collapsing_profile_photo_view", pkg)
        infoSubjectId = res.waId("subject_layout", pkg)
        infoShortcutsInflowId = res.waId("group_info_shortcuts_bar_inflow", pkg)
        infoPictureId = res.waId("picture", pkg)
        infoPhotoOverlayId = res.waId("photo_overlay", pkg)
        infoTopShadeId = res.waId("top_shade", pkg)
        infoBottomShadeId = res.waId("bottom_shade", pkg)
        infoTitleId = res.waId("contact_title", pkg)
        infoSubtitleId = res.waId("contact_subtitle", pkg)
        infoGroupTitleId = res.waId("group_title", pkg)
        infoGroupSubtitleId = res.waId("group_details_card_subtitle", pkg)

        // Rounded, not inset: the strip is deliberately edge-to-edge. Re-run on layout as the thumbs arrive.
        val thumbsId = res.waId("media_card_thumbs", pkg)
        if (thumbsId != 0) ViewThemeDispatcher.onId(thumbsId) { host ->
            val hv = host as? ViewGroup ?: return@onId
            val round = Runnable {
                for (i in 0 until hv.childCount) {
                    val thumb = hv.getChildAt(i) ?: continue
                    runCatching { roundInnerSurface(thumb, "media card thumb") }
                }
            }
            if (hv.getTag(frostHostListenerTag) == null) {
                hv.setTag(frostHostListenerTag, true)
                hv.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> round.run() }
            }
            hv.post(round)
        }

        // ── Square corners inside a rounded bubble ─────────────────────────────────────
        // Clipped, not re-backgrounded: an outline clip touches no drawable, so it survives every recolour.
        for (n in listOf(
            "quoted_message_holder",       // the reply block inside a bubble
            "media_container_wrapper",     // single image / video
            "media_container",
            "picture_frame",
        )) {
            // Only glass bubbles have the arcs to match.
            if (!GLASS_BUBBLES) continue
            val qid = res.waId(n, pkg)
            if (qid == 0) continue
            ViewThemeDispatcher.onId(qid) { v ->
                // A framed row's media boxes take their clip from the media frame.
                if (n.startsWith("media_container") && inFramedRow(v)) return@onId
                roundInnerSurface(v, n)
            }
        }

        runCatching { ensureToolbarDividerHook(app) }
            .onFailure { XposedBridge.log("[$TAG] ensureToolbarDividerHook threw: $it") }
        if (GLASS_BUBBLES) {
            val bubbleHook = runCatching { installBubbleGlass(app) }
                .onFailure { XposedBridge.log("[$TAG] installBubbleGlass threw: $it") }
                .getOrDefault(false)
            if (!bubbleHook) HookLog.skip("glass/bubbles", "the bubble drawable hook is not in place")
            // The frame cuts the glass to the media, so it goes in only where the glass hook did.
            if (MEDIA_FRAME && bubbleHook) {
                runCatching { installMediaFrame(app) }
                    .onFailure { XposedBridge.log("[$TAG] installMediaFrame threw: $it") }
            } else if (MEDIA_FRAME) {
                HookLog.skip("glass/mediaFrame", "no bubble glass hook to cut")
            }
        } else {
            HookLog.skip("glass/bubbles", "Glass for bubbles is off")
        }

        // WDSButtons rebuild their fill from the variant per style pass and swallow external backgrounds; retint inside their own path.
        runCatching {
            // The live layout is the _v2 family; the older variant's ids ride along in case a build flips back.
            draftBtnIds = listOf(
                "voice_note_draft_stop_btn_v2",
                "voice_note_cancel_btn_v2",
                "voice_note_draft_pause_resume_btn",
                "voice_note_draft_delete_btn",
                "draft_send_v2",
                "voice_note_draft_send_btn",
            ).map { app.resources.waId(it, app.packageName) }.filter { it != 0 }.toIntArray()
            // The send glyph goes white; stock's black arrow disappears into the glass fill.
            draftSendBtnIds = listOf("draft_send_v2", "voice_note_draft_send_btn")
                .map { app.resources.waId(it, app.packageName) }.filter { it != 0 }.toIntArray()
            // The call screen's circular WDSButtons take the same chip frost; End stays red on purpose.
            callBtnIds = listOf(
                "audio_route_button", "camera_button", "mute_button", "more_button",
                "screen_sharing_button", "minimize_btn", "participant_btn",
                "calling_camera_switch_wds_button", "calling_effects_wds_button",
                "network_health_btn", "security_btn",
            ).map { app.resources.waId(it, app.packageName) }.filter { it != 0 }.toIntArray()
            // The Updates page's two outline buttons take the same tint; an accent variant stays WhatsApp's.
            updatesBtnIds = listOf("explore_more", "create_newsletter")
                .map { app.resources.waId(it, app.packageName) }.filter { it != 0 }.toIntArray()
            for (id in updatesBtnIds) ViewThemeDispatcher.onId(id) { v ->
                if (isOutlineWdsButton(v)) runCatching { tintWdsShape(v.background, chipTint(v)) }
            }
            val cls = WaIds.clazz(
                app.classLoader, "com.whatsapp.ui.wds.components.button.WDSButton", "draft button frost",
            )
            if (cls != null && (draftBtnIds.isNotEmpty() || callBtnIds.isNotEmpty() || updatesBtnIds.isNotEmpty())) {
                XposedHelpers.findAndHookMethod(
                    cls, "setupBackgroundStyle",
                    ColorStateList::class.java,
                    ColorStateList::class.java,
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            if (!armed) return
                            val v = param.thisObject as? View ?: return
                            if (v.id == 0 || (v.id !in draftBtnIds && v.id !in callBtnIds && v.id !in updatesBtnIds)) return
                            if (v.id in updatesBtnIds && !isOutlineWdsButton(v)) return
                            if (runCatching { tintWdsShape(v.background, chipTint(v)) }.getOrDefault(false)) {
                                logOnce("WDS buttons frosted through the style path")
                            }
                        }
                    },
                )
                XposedHelpers.findAndHookMethod(
                    cls, "setupContentStyle",
                    ColorStateList::class.java,
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            if (!armed) return
                            val v = param.thisObject as? View ?: return
                            if (v.id == 0 || v.id !in draftSendBtnIds) return
                            param.args[0] = draftWhiteContent
                        }
                    },
                )
            }
        }

        // The nav count badge is Material's BadgeDrawable in the tab's OVERLAY, invisible to every dump; caught at attach.
        runCatching {
            XposedHelpers.findAndHookMethod(
                ViewOverlay::class.java, "add",
                Drawable::class.java,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val d = param.args[0] as? Drawable ?: return
                        runCatching { themeNavBadge(d) }
                        // The held lens redraws each tab's badge in its own colours over the tinted copy.
                        if (IOS_STYLE) runCatching { GlassNavLens.noteBadge(d) }
                    }
                },
            )
        }

        // Group permissions' choice screens are fragments laid over the page; sections_container is theirs alone.
        val permissionsSectionsId = res.waId("sections_container", pkg)
        if (permissionsSectionsId != 0) ViewThemeDispatcher.onId(permissionsSectionsId) { v ->
            runCatching { dressPermissionsScreen(v) }
                .onFailure { XposedBridge.log("[$TAG] permissions screen threw: $it") }
        }

        // ── Pages that had only the baseline ─────────────────────────────────────────────
        // Manage groups paints its page and one row with an opaque ripple the wallpaper clearer does not know, which would also bury the card.
        val manageRootId = res.waId("add_groups_to_parent_group_root", pkg)
        if (manageRootId != 0) ViewThemeDispatcher.onId(manageRootId) { v -> clearBg(v, "manage groups root") }
        val manageRowId = res.waId("add_groups_link_existing_groups", pkg)
        if (manageRowId != 0) ViewThemeDispatcher.onId(manageRowId) { v -> rippleOnly(v, "manage groups row") }
        // The name and About editors have no list the card path can take, so the field's own block gets the glass; the Activity scopes it, never a dialog's window.
        for ((n, label) in listOf("set_push_name_scroll" to "name editor", "status_layout" to "about editor")) {
            val blockId = res.waId(n, pkg)
            if (blockId == 0) continue
            ViewThemeDispatcher.onId(blockId) { v ->
                val a = activityOf(v) ?: return@onId
                if (!a.javaClass.name.startsWith("com.whatsapp.profile.ui.") || v.rootView !== a.window?.decorView) return@onId
                // Posted: a pane put into the content frame from a child's attach shifts that frame's own attach loop.
                v.post { runCatching { injectBlockCard(v, label) }.onFailure { logOnce("$label panel threw: $it") } }
            }
        }

        if (MEDIA_VIEWER) installMediaViewerGlass(res, pkg)
        runCatching { installComposerGlass(res, pkg) }.onFailure { HookLog.fail("glass/composer", it) }
        runCatching { GlassEditMessage.install(res, pkg) }.onFailure { HookLog.fail("glass/editMessage", it) }
        runCatching { GlassVoiceNote.install(app) }.onFailure { HookLog.fail("glass/voiceNote", it) }
        runCatching { GlassBars.install(app) }.onFailure { HookLog.fail("glass/bars", it) }
        runCatching { GlassInsetList.install(app.classLoader) }.onFailure { HookLog.fail("glass/insetList", it) }

        armed = true
        XposedBridge.log("[$TAG] armed (header=$headerId pagerHolder=$pagerHolderId)")
        HookLog.arm("glass/engine", "blur=${BLUR_DP}dp tint=$TINT_ALPHA radius=${CARD_RADIUS_DP}dp")
    }

    /** The global wallpaper's bitmap as soon as the cache has it; any thread. Resolves the tint before any pane bakes it. */
    fun noteGlobalWallpaper(bitmap: Bitmap, dim: Float) {
        Handler(Looper.getMainLooper()).post {
            if (armed) resolveGlassTintFrom(bitmap, dim)
        }
    }

    /** Invalidates every frosted view under [decor]; a swapped wallpaper reaches pills that already recorded. */
    private fun invalidateFrosts(decor: View) {
        fun walk(v: View) {
            if (v.getTag(frostTag) != null) v.invalidate()
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i) ?: continue)
        }
        runCatching { walk(decor) }
    }


    /** The unread badges' glass fill for HomeActivityHook; 0 stands the glass down. */
    fun badgeGlassFill(): Int = if (armed && !IOS_STYLE) glassTint(CHIP_ALPHA) else 0

    /** The digit over the frost; white for legibility on the translucent fill. iOS style keeps WhatsApp's own solid badge, as iOS does. */
    fun badgeGlassText(): Int = if (armed && !IOS_STYLE) 0xFFFFFFFF.toInt() else 0


    /** WallpaperImage calls this at inject: the tags the draw path reads, and the tint resolve for the global wallpaper only. */
    fun noteWallpaperInjected(decor: View, image: ImageView, dim: View?, look: WallpaperLook) {
        image.setTag(wallpaperLookTag, look)
        noteWallpaperViews(decor, image, dim)
        if (!armed) return
        if (look.global) resolveGlassTint(listOfNotNull(image, dim))
    }

    /** WallpaperImage calls this after swapping a window's image in place; the record rebuilds on its next read. */
    fun noteWallpaperSwapped(decor: View, image: ImageView, dim: View?, look: WallpaperLook) {
        image.setTag(wallpaperLookTag, look)
        noteWallpaperViews(decor, image, dim)
        if (!armed) return
        markWallpaperGeometryDirty()
        invalidateFrosts(decor)
        // A swap can add or remove the dim view, and each pane took its wallpaper views when it was built.
        reresolveUnderlays(decor)
    }

    /** Every pane under [decor] takes the window's wallpaper views again: the list a freshly opened chat would give it. */
    internal fun reresolveUnderlays(decor: View) {
        fun walk(v: View) {
            if (v is GlassView) v.underlay = wallpaperUnderlayOf(v)
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i) ?: continue)
        }
        runCatching { walk(decor) }
    }


    /** WhatsApp's own prompt corner, for when the stock drawable cannot be read. */
    private const val META_PROMPT_RADIUS_DP = 12f

    /** The group intro card's corner, as WhatsApp rounds it. */
    private const val INTRO_CARD_RADIUS_DP = 24f

    private const val WDS_BUTTON = "com.whatsapp.ui.wds.components.button.WDSButton"

    /** The group intro card on glass and its buttons as controls on it; the buttons have no id, so their parent names them. */
    private fun armGroupIntro(app: Application) {
        val cardId = app.resources.waId("contextCardLayout", app.packageName)
        if (cardId == 0) return
        ViewThemeDispatcher.onId(cardId) { v ->
            if (activityOf(v)?.javaClass?.name?.endsWith(".Conversation") != true) return@onId
            // The stock fill is cleared or opaque, so the card takes the same glass as the notices.
            liquidFrostOnLayout(v, INTRO_CARD_RADIUS_DP)
        }
        // The row rebuilds these buttons at every bind, so each one is tinted as it attaches.
        ViewThemeDispatcher.onView { v ->
            if ((v.parent as? View)?.id == cardId) introPill(v)
            false
        }
        // WDSButton rebuilds its fill from the variant per style pass, so the tint goes back on inside that path.
        runCatching {
            val cls = WaIds.clazz(app.classLoader, WDS_BUTTON, "group intro buttons")
            if (cls != null) {
                XposedHelpers.findAndHookMethod(
                    cls, "setupBackgroundStyle",
                    ColorStateList::class.java,
                    ColorStateList::class.java,
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val v = param.thisObject as? View ?: return
                            if ((v.parent as? View)?.id == cardId) introPill(v)
                        }
                    },
                )
            }
        }.onFailure { XposedBridge.log("[$TAG] group intro buttons hook threw: $it") }
    }

    /** An outline button takes the control tint inside its own shape and keeps its stroke; a filled one is an accent and stays WhatsApp's. */
    private fun introPill(v: View) {
        if (activityOf(v)?.javaClass?.name?.endsWith(".Conversation") != true || !isOutlineWdsButton(v)) return
        if (runCatching { tintWdsShape(v.background, chipTint(v)) }.getOrDefault(false)) {
            logOnce("group intro buttons frosted")
        }
    }

    /** WDSButton's variant getter, looked up once; null when the build has none. */
    private var wdsVariantGetter: java.lang.reflect.Method? = null

    private var wdsVariantLooked = false

    /** True for a WDSButton in its outline variant; WhatsApp's own buttons here are obfuscated subclasses, so the class is matched up the chain. */
    private fun isOutlineWdsButton(v: View): Boolean {
        var c: Class<*>? = v.javaClass
        while (c != null && c.name != WDS_BUTTON) c = c.superclass
        val wds = c ?: return false
        if (!wdsVariantLooked) {
            wdsVariantLooked = true
            wdsVariantGetter = runCatching { wds.getMethod("getVariant") }
                .onFailure { logOnce("group intro button variant unreadable: $it") }
                .getOrNull()
        }
        val getter = wdsVariantGetter ?: return false
        return runCatching { (getter.invoke(v) as? Enum<*>)?.name == "OUTLINE" }
            .onFailure { logOnce("group intro button variant unreadable: $it") }
            .getOrDefault(false)
    }

    private val draftQuoteTag = tagKey("wathemer-draft-quote")

    /** While the voice draft shows, the compose quote under it is transparent; its own alpha comes back when the draft goes. */
    private fun hideQuoteUnderDraft(draft: View, quoteId: Int) {
        if (draft.getTag(draftQuoteTag) != null) return
        draft.setTag(draftQuoteTag, true)
        var hidden: java.lang.ref.WeakReference<View>? = null
        var keptAlpha = 1f
        draft.viewTreeObserver.addOnGlobalLayoutListener {
            runCatching {
                val quote = draft.rootView?.findViewById<View>(quoteId)
                if (draft.isShown && quote != null && quote.isShown) {
                    if (hidden?.get() !== quote) {
                        keptAlpha = quote.alpha
                        hidden = java.lang.ref.WeakReference(quote)
                    }
                    if (quote.alpha != 0f) quote.alpha = 0f
                } else if (!draft.isShown) {
                    hidden?.get()?.let { if (it.alpha == 0f) it.alpha = keptAlpha }
                    hidden = null
                }
            }
        }
    }

    private const val STARRED_ACTIVITY = "com.whatsapp.conversation.conversationrow.message.StarredMessagesActivity"

    private const val KEPT_ACTIVITY = "com.whatsapp.conversation.conversationrow.message.KeptMessagesActivity"

    /** Carded by prefix; status.playback, group.product, community.product and the single pages at the end are named, the rest of those packages must stay bare; the dialer has no scroller. */
    private val CARDED_ACTIVITY_PREFIXES = listOf(
        "com.whatsapp.settings.",
        "com.whatsapp.payments.",
        "com.whatsapp.catalog.",
        "com.whatsapp.status.audienceselector.",
        "com.whatsapp.status.updates.",
        "com.whatsapp.status.playback.MyStatuses",
        "com.whatsapp.status.playback.MyStatusAudience",
        "com.whatsapp.status.playback.ArchivedStatuses",
        "com.whatsapp.status.playback.audience.",
        "com.whatsapp.status.playback.newsletterstatus.",
        "com.whatsapp.conversation.conversationrow.message.KeptMessages",
        "com.whatsapp.dmsetting.",
        "com.whatsapp.ephemeral.",
        "com.whatsapp.group.product.GroupPermissions",
        "com.whatsapp.group.product.GroupMembersSelector",
        "com.whatsapp.group.product.newgroup.",
        "com.whatsapp.contact.ui.picker.AddGroupParticipantsSelector",
        "com.whatsapp.contact.ui.picker.BroadcastListMembersSelector",
        // The running class, never an alias: a manifest alias name never reaches javaClass.name.
        "com.whatsapp.contact.ui.picker.group.AddGroupParticipantsSelector",
        "com.whatsapp.contact.ui.picker.broadcast.BroadcastListMembersSelector",
        "com.whatsapp.chatinfo.addtogroups.",
        "com.whatsapp.xfamily.groups.ui.GroupMembersSelector",
        "com.whatsapp.calling.ui.callhistory.group.GroupCallParticipantPicker",
        "com.whatsapp.calling.ui.calllink.",
        "com.whatsapp.contactshub.",
        // Settings-reachable pages living outside com.whatsapp.settings.
        // Named per page where the package also holds translucent hosts, registration screens or contact pickers.
        "com.whatsapp.group.product.GroupAdd",
        "com.whatsapp.pnsharing.settings.",
        "com.whatsapp.limitsharing.LimitSharingSettingActivity",
        "com.whatsapp.registration.app.ChangeNumberOverview",
        "com.whatsapp.registration.app.phonenumberentry.ChangeNumber",
        "com.whatsapp.email.product.",
        "com.whatsapp.accountdelete.account.delete.",
        "com.whatsapp.logout.ui.PrimaryLogoutActivity",
        "com.whatsapp.security.traffic.SettingsDefenseModeActivity",
        "com.whatsapp.security.traffic.SettingsDefenseModeSettingListActivity",
        "com.whatsapp.report.ui.ReportActivity",
        "com.whatsapp.interopui.setting.InteropSettingsActivity",
        "com.whatsapp.managedaccount.product.settings.ManagedAccountUnlinkAccountSettingsActivity",
        "com.whatsapp.wamo.ui.settings.",
        "com.whatsapp.companiondevice.LinkedDevicesEnterCode",
        "com.whatsapp.companiondevice.LinkedDeviceEdit",
        "com.whatsapp.companiondevice.ChatHistorySyncDetailActivity",
        "com.whatsapp.companiondevice.ui.linkedservices.",
        "com.whatsapp.aura.",
        "com.whatsapp.lists.",
        "com.whatsapp.chatlock.",
        "com.whatsapp.twofactor.",
        "com.whatsapp.backup.",
        "com.whatsapp.storage.",
        "com.whatsapp.blocklist.",
        "com.whatsapp.profile.ui.",
        "com.whatsapp.authentication.",
        "com.whatsapp.lastseen.",
        "com.whatsapp.privacy.",
        "com.whatsapp.integrityai.",
        "com.whatsapp.privateai.",
        "com.whatsapp.migration.transfer.",
        "com.whatsapp.favorites.",
        // Named per page: these packages also hold hosts, pickers, sheets and photo viewers that must stay bare.
        "com.whatsapp.community.product.CommunityHomeActivity",
        "com.whatsapp.community.product.CommunityMembersActivity",
        "com.whatsapp.community.product.CommunitySettingsActivity",
        "com.whatsapp.community.product.ManageGroupsInCommunityActivity",
        "com.whatsapp.community.product.NewCommunityActivity",
        "com.whatsapp.community.product.CommunityNUXActivity",
        "com.whatsapp.newsletter.settings.",
        "com.whatsapp.newsletter.notification.ui.",
        "com.whatsapp.newsletter.editcreate.",
        "com.whatsapp.newsletter.delete.",
        "com.whatsapp.newsletter.transferownership.",
        "com.whatsapp.newsletter.updateinsights.",
        "com.whatsapp.eventsv2.ui.list.EventListActivity",
        "com.whatsapp.polls.ui.results.PollResultsActivity",
        "com.whatsapp.polls.ui.edit.PollEditActivity",
        "com.whatsapp.conversation.scheduledmessages.ScheduledMessagesActivity",
        "com.whatsapp.stickers.ui.store.StickerStoreActivity",
        "com.whatsapp.identity.ui.IdentityVerificationActivity",
        "com.whatsapp.qrcode.ui.contactqr.ContactQrActivity",
        "com.whatsapp.qrcode.ui.GroupLinkQrActivity",
    )

    /** The live location page is carded by its scroller ids, so naming it in the list above would put a second card behind it. */
    private const val LIVE_LOCATION_PAGE = "com.whatsapp.location.ui.LiveLocationPrivacy"

    /** The multi-select pickers' page root, resolved at install; every picker of that family inflates it whatever its class is called. */
    private var pickerContentId = 0

    /** One answer per Activity: its layout is fixed once it has content, and the value never reaches the key. */
    private val pickerPages = WeakHashMap<Activity, Boolean>()

    /** Never inflates the decor: with none yet there is no answer, and none is kept. */
    private fun isMultiPicker(a: Activity): Boolean {
        if (pickerContentId == 0) return false
        pickerPages[a]?.let { return it }
        val decor = a.window?.peekDecorView() ?: return false
        return (decor.findViewById<View>(pickerContentId) != null).also { pickerPages[a] = it }
    }

    /** Whether this Activity's page takes a card: named in the list or built on the picker layout, never a sheet, a photo viewer or one of the two doodle pages. */
    internal fun isCardedPage(a: Activity): Boolean {
        val name = a.javaClass.name
        // The profile photo viewer shares the settings pages' package, but its window keeps no wallpaper for a card to bend.
        if (PhotoViewers.isViewer(name)) return false
        if (CARDED_ACTIVITY_PREFIXES.none { name.startsWith(it) } && !isMultiPicker(a)) return false
        val simple = a.javaClass.simpleName
        // Sheet activities already carry the sheet pane; a card under a sheet is buried work.
        if (simple.endsWith("BottomSheetActivity") || simple.endsWith("Sheet")) return false
        // Both draw a full-screen doodle SIBLING under the content; a sibling is invisible to the ancestor walk, so they are named.
        return simple != "About" && simple != "Licenses"
    }

    /** Whether glass cards sit behind this Activity's rows by any path: the list above, the picker layout, or the scroller ids registered by owner. */
    internal fun carriesCard(a: Activity): Boolean = isCardedPage(a) || a.javaClass.name.startsWith(LIVE_LOCATION_PAGE)

    /** Draft button ids, resolved at install; the WDSButton hook compares against them per style pass. */
    private var draftBtnIds = IntArray(0)
    private var draftSendBtnIds = IntArray(0)
    private var updatesBtnIds = IntArray(0)

    /** White content for the draft send button; the widget's own path turns it into paint colour and icon filter. */
    private val draftWhiteContent: ColorStateList by lazy {
        ColorStateList.valueOf(0xFFFFFFFF.toInt())
    }

    private var chatOpenHooked = false

    private fun ensureChatOpenTransition() {
        if (chatOpenHooked) return
        chatOpenHooked = true
        runCatching {
            // Framework fade ids; our own anim resources cannot resolve in WhatsApp's process.
            // No shared elements, by design: they need requestFeature, which changes the whole process's window animations.
            if (Build.VERSION.SDK_INT >= 34) {
                XposedHelpers.findAndHookMethod(
                    Activity::class.java, "onCreate", Bundle::class.java,
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val a = param.thisObject as? Activity ?: return
                            if (a.javaClass.name != "com.whatsapp.Conversation") return
                            // Kept here as well: lint reads the version test in this body, not at the registration.
                            if (Build.VERSION.SDK_INT < 34) return
                            runCatching {
                                a.overrideActivityTransition(
                                    Activity.OVERRIDE_TRANSITION_OPEN,
                                    android.R.anim.fade_in, android.R.anim.fade_out,
                                )
                                a.overrideActivityTransition(
                                    Activity.OVERRIDE_TRANSITION_CLOSE,
                                    android.R.anim.fade_in, android.R.anim.fade_out,
                                )
                            }.onFailure { XposedBridge.log("[$TAG] chat fade refused: $it") }
                        }
                    },
                )
            }
            // API 31-33 have no overrideActivityTransition, so ask the old way around each edge.
            if (Build.VERSION.SDK_INT < 34) {
                XposedHelpers.findAndHookMethod(
                    Activity::class.java, "startActivityForResult",
                    Intent::class.java, Int::class.javaPrimitiveType,
                    Bundle::class.java,
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val i = param.args[0] as? Intent ?: return
                            if (i.component?.className != "com.whatsapp.Conversation") return
                            val a = param.thisObject as? Activity ?: return
                            @Suppress("DEPRECATION")
                            runCatching {
                                a.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
                            }
                        }
                    },
                )
                XposedHelpers.findAndHookMethod(
                    Activity::class.java, "finish",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val a = param.thisObject as? Activity ?: return
                            if (a.javaClass.name != "com.whatsapp.Conversation") return
                            @Suppress("DEPRECATION")
                            runCatching {
                                a.overridePendingTransition(
                                    android.R.anim.fade_in, android.R.anim.fade_out,
                                )
                            }
                        }
                    },
                )
            }
            XposedBridge.log("[$TAG] chat transitions armed (fade both ways)")
        }.onFailure { XposedBridge.log("[$TAG] chat-open transition FAILED: $it") }
    }


}
