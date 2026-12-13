// A static image behind WhatsApp's Activities, injected at index 0 of content's parent at the first resume; a chat with its own
// entry gets that image, any other chat under Only enable for homescreen the chat screen wallpaper or WhatsApp's own, the rest the global one.
package com.wathemer.app.hooks.wallpaper

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import com.wathemer.app.glass.ReactionFx
import com.wathemer.app.glass.WallpaperLook
import com.wathemer.app.hooks.ActivityLifecycle
import com.wathemer.app.hooks.ChatThemes
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.ModulePrefs
import com.wathemer.app.hooks.WaIds
import com.wathemer.app.hooks.glass.EDIT_MESSAGE_ACTIVITY
import com.wathemer.app.hooks.glass.GlassHook
import com.wathemer.app.hooks.glass.wallpaperImageTag
import com.wathemer.app.hooks.glass.wallpaperLookTag
import com.wathemer.app.hooks.waId
import com.wathemer.app.settings.prefs.ChatWallpaperLibrary
import com.wathemer.app.settings.prefs.ChatWallpaperLibrary.ChatBackdrop
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.util.HostPackages
import com.wathemer.app.util.PhotoViewers
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers

class WallpaperImage private constructor(
    private val xprefs: ModulePrefs.WtPrefs,
) {

    /** Sticky true only after a fully successful inject; a failed inject must leave it false or siblings go transparent over nothing. */
    @Volatile
    private var wallpaperActive = false

    /** Log keys: every Activity create lands in the inject path, so per-screen printing is pure spam. */
    private var lastInjectLogKey = ""
    private var lastLoggedBlur = Int.MIN_VALUE

    fun isWallpaperActive(): Boolean = wallpaperActive

    private fun installInternal() {
        // Before the viewer inflates, so the first black it sets is already its own.
        ActivityLifecycle.onCreatedEarly("photoViewer") { a, _ -> if (PhotoViewers.isViewer(a.javaClass.name)) viewerSeen = true }
        // Never hook Activity.onPostCreate: it is reached only by invoke-super, which ART can inline away.
        // Enabled check lives in the callback so a toggle applies on the next Activity create.
        ActivityLifecycle.onCreated("wallpaper") { activity ->
            if (HostPackages.isHost(activity.packageName)) {
                runCatching { injectFor(activity) }
                    .onFailure {
                        XposedBridge.log(
                            "$TAG: injectFor(${activity.javaClass.simpleName}) failed: ${it.message}"
                        )
                    }
            }
        }
        ActivityLifecycle.onResumed("wallpaperChat") { activity ->
            val cls = activity.javaClass.name
            if (HostPackages.isHost(activity.packageName) && (cls == ChatWallpapers.CONVERSATION || ChatThemes.isInfoScreen(cls))) {
                runCatching { recheck(activity) }
                    .onFailure { XposedBridge.log("$TAG: recheck(${activity.javaClass.simpleName}) failed: ${it.message}") }
            }
        }
        // Register the catch-all literal-color predicate once; it survives every inject.
        WallpaperShellClearer.installLiteralColorCatchall()
        // Core transparency mechanism: intercept setBackground at the assignment chokepoint; see WallpaperShellClearer.
        val userBg = xprefs.getInt(Prefs.KEY_BACKGROUND, Prefs.DEFAULT_BACKGROUND)
        WallpaperShellClearer.installBackgroundInterceptor(userBg)
        XposedBridge.log("$TAG: armed (activity lifecycle) + catchall + bg-interceptor")
    }

    private fun injectFor(activity: Activity) {
        // A status composer's canvas colour is the post itself, so nothing here may clear or cover it.
        val cls = activity.javaClass.name
        if (NO_WALLPAPER_PREFIXES.any { cls.startsWith(it) }) return
        // Edit message is a translucent window whose background is WhatsApp's dim over its chat, so it takes no picture of ours.
        if (cls == EDIT_MESSAGE_ACTIVITY) return
        // A photo viewer's black is the photo's stage, and its see-through window shows the page below as the photo is dragged away.
        if (PhotoViewers.isViewer(cls)) {
            HookLog.hit(VIEWER_NOTE, activity.javaClass.simpleName)
            return
        }
        xprefs.reload()
        if (!xprefs.getBoolean(Prefs.KEY_WALLPAPER_ENABLED, false)) {
            return
        }
        // The chat's own entry first, for its info screens too, then for a chat the chat screen wallpaper; the global image is the fallback unless the chat is left to WhatsApp's.
        val info = ChatThemes.isInfoScreen(cls)
        val chat = cls == ChatWallpapers.CONVERSATION
        if (chat || info) {
            val own = ChatWallpapers.entryFor(activity, null)
            val decision = if (chat) ChatWallpapers.decisionAt(activity, own) else null
            if (decision?.backdrop == ChatBackdrop.STOCK) {
                // A rebuilt chat keeps its window, and with it a tag naming the old chat's picture.
                activity.window.decorView.setTag(wallpaperImageTag, null)
                HookLog.hit("chat/homeOnlyStock")
                return
            }
            val entry = ChatWallpapers.pictureOf(own, decision)
            // A chat whose own picture is late takes the chat screen wallpaper meanwhile, if that one is decoded already.
            val prepared = entry?.let { ChatWallpapers.take(activity, it) }
                ?: decision?.shared?.takeIf { it !== entry }?.let { ChatWallpapers.decoded(activity, it) }
            if (prepared != null) {
                val shown = if (entry != null && prepared.entry.stamp == entry.stamp) entry else prepared.entry
                injectWallpaper(activity, BitmapDrawable(activity.resources, prepared.bitmap), WallpaperLook(shown.stamp, shown.dim, shown.blur))
                val key = when {
                    info -> "chat/infoWallpaper"
                    ChatWallpaperLibrary.isChatScreen(shown) -> "chat/chatScreenWallpaper"
                    else -> "chat/wallpaperInject"
                }
                HookLog.hit(key, "stamp ${shown.stamp}")
                return
            }
            // Only enable for homescreen: a chat whose picture is missing or late takes WhatsApp's, while WhatsApp's view is there.
            if (decision?.homeOnly == true && injectMirror(activity)) return
        }
        val bitmap = globalBitmap(activity) ?: return
        injectWallpaper(activity, BitmapDrawable(activity.resources, bitmap), globalLook())
    }

    /** WhatsApp's own chat wallpaper drawn in this app's layer, so the glass has it to bend; false without WhatsApp's wallpaper view. */
    private fun injectMirror(activity: Activity): Boolean {
        val mirror = mirrorOf(activity) ?: return false
        injectWallpaper(activity, mirror, MIRROR_LOOK)
        HookLog.hit("chat/homeOnlyMirror")
        return true
    }

    /** A picture of WhatsApp's own wallpaper view, with the theme's window background standing in until WhatsApp's loader fills it. */
    private fun mirrorOf(activity: Activity): StockWallpaper? {
        val id = activity.resources.waId("conversation_background", activity.packageName)
        val stock = (if (id != 0) activity.window.decorView.findViewById<View>(id) else null) as? ImageView
        if (stock == null) {
            HookLog.skip("chat/homeOnlyMirror", "no conversation_background in the chat, so WhatsApp's wallpaper cannot be drawn there")
            return null
        }
        return StockWallpaper(stock, standInOf(activity))
    }

    /** The window background the chat's theme names, standing in until WhatsApp's wallpaper lands. */
    private fun standInOf(activity: Activity): Drawable? = runCatching {
        val a = activity.theme.obtainStyledAttributes(intArrayOf(android.R.attr.windowBackground))
        try {
            a.getDrawable(0)
        } finally {
            a.recycle()
        }
    }.getOrNull()

    /** Screens whose own background is content, not chrome. Prefix so every composer mode is covered. */
    private val NO_WALLPAPER_PREFIXES = listOf("com.whatsapp.status.composer.")

    private fun globalLook(): WallpaperLook = WallpaperLook(
        0,
        xprefs.getInt(Prefs.KEY_WALLPAPER_DIM, 0).coerceIn(0, 100),
        // Ceiling 150: a RenderEffect is free per frame, so a heavy blur costs nothing; the glass blurs on its own.
        xprefs.getInt(Prefs.KEY_WALLPAPER_BLUR, 0).coerceIn(0, 150),
    )

    /** The global bitmap, from the cache the warm-up filled; decoded here only when it has not landed yet. */
    private fun globalBitmap(activity: Activity): Bitmap? {
        val file = WallpaperResolver.resolve(activity, xprefs)
        if (file == null) {
            XposedBridge.log(
                "$TAG: resolve() returned null for ${activity.javaClass.simpleName}; " +
                    "path=${xprefs.getString(Prefs.KEY_WALLPAPER_PATH, "(null)")}"
            )
            return null
        }
        val injectKey = "${file.absolutePath}:${file.length()}"
        if (injectKey != lastInjectLogKey) {
            lastInjectLogKey = injectKey
            XposedBridge.log(
                "$TAG: injecting ${file.absolutePath} (${file.length()} bytes) -> ${activity.javaClass.simpleName}"
            )
        }
        val blur = xprefs.getInt(Prefs.KEY_WALLPAPER_BLUR, 0).coerceIn(0, 150)
        if (blur != lastLoggedBlur) {
            lastLoggedBlur = blur
            XposedBridge.log("$TAG: blur pref reads $blur")
        }
        val dm = activity.resources.displayMetrics
        return WallpaperCache.get(file.absolutePath, blur)
            ?: BitmapDecoder.decodeScaled(file, dm.widthPixels, dm.heightPixels)?.also {
                WallpaperCache.put(file.absolutePath, blur, it, pinned = true)
            }
            ?: run {
                // Readable but undecodable file: nothing is injected or swapped, so log it or the fallback is silent.
                XposedBridge.log(
                    "$TAG: could not decode ${file.absolutePath} (${file.length()} bytes); " +
                        "wallpaper NOT injected for this Activity"
                )
                null
            }
    }

    private fun injectWallpaper(activity: Activity, picture: Drawable, look: WallpaperLook) {
        val content = activity.window.decorView.findViewById<View>(android.R.id.content) as? ViewGroup
            ?: return
        // If content.parent is not a ViewGroup the wallpaper lands inside the content frame and gets cut off at the top.
        val parentRaw = content.parent
        val parent = (parentRaw as? ViewGroup) ?: run {
            XposedBridge.log(
                "$TAG: WARN decor.content has no ViewGroup parent; wallpaper attaching INSIDE content frame"
            )
            content
        }
        // Idempotent: a parent that already carries the wallpaper gets no second one.
        if (parent.findViewWithTag<View?>(WALLPAPER_TAG) != null) {
            wallpaperActive = true
            return
        }

        // Both bars clear for an edge-to-edge wallpaper; deprecated, the only writer below API 35, and the nav write keeps disarming the forced-light bit above.
        @Suppress("DEPRECATION")
        activity.window.run {
            statusBarColor = 0
            navigationBarColor = 0
        }

        // The reacting view only when a wallpaper reaction was asked for, so nothing changes for anyone else.
        val imageView = (if (ReactionFx.armed) ReactiveWallpaperView(activity) else ImageView(activity)).apply {
            tag = WALLPAPER_TAG
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        parent.addView(imageView, 0)
        val dimView = applyLook(activity, parent, imageView, picture, look)

        // Writes the tags recheck and the glass read, and for the global look resolves the tint before the first pane.
        runCatching { GlassHook.noteWallpaperInjected(activity.window.decorView, imageView, dimView, look) }
        if (picture is StockWallpaper) watchStock(activity, picture, imageView, look)

        // No full-bleed helper on purpose: the padding is already zero and the top strip is AppCompat's status guard (GlassToolbars clears it).

        // Transparency triple: window bg, parent bg, native wallpaper view; parent bg 0 lets null-bg children show through.
        activity.window.setBackgroundDrawable(ColorDrawable(0))
        parent.setBackgroundColor(0)

        // One-shot clear of known structural shells; later-attaching containers are covered per-id in HomeActivityHook.
        WallpaperShellClearer.clearKnownShells(activity, content)

        // Posted so it runs after WA's own onPostCreate attaches its background view.
        content.post { hideNativeWallpaper(activity) }

        installParentReenforcement(parent, imageView)

        wallpaperActive = true
    }

    /** Writes what a look changes and nothing else: the image, its blur, and the dim view at index 1. Safe to repeat on a swap. */
    private fun applyLook(activity: Activity, parent: ViewGroup, imageView: ImageView, picture: Drawable, look: WallpaperLook): View? {
        if (!samePicture(imageView.drawable, picture)) imageView.setImageDrawable(picture)
        val blur = look.blur.coerceIn(0, 150)
        imageView.setRenderEffect(
            if (blur > 0) RenderEffect.createBlurEffect(blur.toFloat(), blur.toFloat(), Shader.TileMode.CLAMP) else null
        )
        val dim = look.dim.coerceIn(0, 100)
        var dimView = dimChildOf(parent)
        if (dim > 0) {
            if (dimView == null) {
                dimView = View(activity).apply {
                    tag = DIM_TAG
                    layoutParams = FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT,
                    )
                    setBackgroundColor(DIM_COLOR)
                }
                parent.addView(dimView, 1)
            }
            // The dim rides in the colour's alpha, never the view's: a translucent view is a full-screen layer every frame.
            dimView.alpha = 1f
            dimView.setBackgroundColor((Math.round(dim * 255f / 100f) shl 24) or (DIM_COLOR and 0x00FFFFFF))
        } else if (dimView != null) {
            parent.removeView(dimView)
            dimView = null
        }
        return dimView
    }

    /** A bitmap already on show is not set again, so a swap that keeps the picture draws nothing new. */
    private fun samePicture(shown: Drawable?, next: Drawable): Boolean =
        shown === next || (shown is BitmapDrawable && next is BitmapDrawable && shown.bitmap === next.bitmap)

    /** WhatsApp's picture can land after the first frame and change while the chat is open; the glass records follow it. */
    private fun watchStock(activity: Activity, picture: StockWallpaper, imageView: ImageView, look: WallpaperLook) {
        val decor = activity.window.decorView
        picture.watch(decor, imageView) {
            val parent = imageView.parent as? ViewGroup
            GlassHook.noteWallpaperSwapped(decor, imageView, parent?.let { dimChildOf(it) }, look)
        }
    }

    /** The dim view among the parent's direct children; a handful of views, never a tree walk. */
    private fun dimChildOf(parent: ViewGroup): View? {
        for (i in 0 until parent.childCount) {
            val c = parent.getChildAt(i)
            if (c.tag == DIM_TAG) return c
        }
        return null
    }

    /** Every resume of a chat or its info screen: if its entry changed while it was open, swap the image in place before the frame, or rebuild a chat that must cross. */
    private fun recheck(activity: Activity) {
        val decor = activity.window.decorView
        val decision = ChatWallpapers.decisionOf(activity)
        // Only a picture in this window: one kept on the tag through a rebuild belongs to the chat before it.
        val imageView = (decor.getTag(wallpaperImageTag) as? ImageView)?.takeIf { it.rootView === decor }
        // A chat that keeps WhatsApp's look holds no picture of ours, yet one of its own can still arrive.
        if (imageView == null && decision?.backdrop != ChatBackdrop.STOCK) return
        xprefs.reload()
        if (!xprefs.getBoolean(Prefs.KEY_WALLPAPER_ENABLED, false)) return
        val own = ChatWallpapers.entryFor(activity, null)
        // WhatsApp's fills and the wallpaper's clears are settled as the chat inflates, so a chat that would cross between them starts over.
        if (decision != null && ChatWallpapers.crosses(decision, own)) {
            ChatWallpapers.restart(activity, decision)
            return
        }
        if (imageView == null) return
        val look = imageView.getTag(wallpaperLookTag) as? WallpaperLook ?: return
        val entry = ChatWallpapers.pictureAt(own, decision, look.stamp)
        val mirrored = entry == null && decision?.homeOnly == true
        val want = when {
            entry != null -> WallpaperLook(entry.stamp, entry.dim, entry.blur)
            mirrored -> MIRROR_LOOK
            else -> globalLook()
        }
        // A chat entry appearing, changing or going is the case; a changed global dim or blur still waits for a restart.
        if (want.stamp == look.stamp && (want.stamp <= 0 || want == look)) {
            // WhatsApp reloads its own picture as a chat comes back from its wallpaper settings, and that reload may bring no frame.
            (imageView.drawable as? StockWallpaper)?.lookAgain(imageView)
            return
        }
        val picture: Drawable? = when {
            entry != null -> ChatWallpapers.prepareNow(activity, entry)?.bitmap?.let { BitmapDrawable(activity.resources, it) }
            mirrored -> mirrorOf(activity)
            else -> globalBitmap(activity)?.let { BitmapDrawable(activity.resources, it) }
        }
        // Null while the prefetch is still running: this resume keeps the look it has and a later one swaps.
        if (picture == null) return
        val parent = imageView.parent as? ViewGroup ?: return
        val dimView = applyLook(activity, parent, imageView, picture, want)
        if (picture is StockWallpaper) watchStock(activity, picture, imageView, want)
        runCatching { GlassHook.noteWallpaperSwapped(decor, imageView, dimView, want) }
        HookLog.hit("chat/wallpaperSwap", "stamp ${look.stamp} to ${want.stamp}")
        XposedBridge.log("$TAG: ${activity.javaClass.simpleName} swapped from ($look) to ($want)")
    }

    /** Hides WA's native wallpaper view by id, then by class walk. INVISIBLE not GONE to keep the layout slot; wt_* tags are skipped. */
    private fun hideNativeWallpaper(activity: Activity) {
        try {
            val decor = activity.window.decorView as? ViewGroup ?: return
            val id = activity.resources.waId("conversation_background", activity.packageName)
            val direct = if (id != 0) decor.findViewById<View?>(id) else null
            if (direct != null && direct.visibility != View.GONE) {
                direct.visibility = View.INVISIBLE
                direct.alpha = 0f
                return
            }
            val foundClassMatch = findAndHideWallpaperView(decor)
            if (id == 0 && !foundClassMatch) {
                // Signal a possible WA rename without spamming logcat.
                logRenameWarnOnce(activity.javaClass.simpleName)
            }
        } catch (_: Throwable) {
            // Swallow: failing to hide just stacks both layers; never crash WA over it.
        }
    }

    private fun findAndHideWallpaperView(view: View): Boolean {
        val name = view.javaClass.name
        if (name.contains("WDSWallpaper") || name.contains("WallpaperView")) {
            val tag = view.tag
            if (tag is String && tag.startsWith(TAG_PREFIX)) return false
            if (view.visibility == View.GONE) return false
            view.visibility = View.INVISIBLE
            view.alpha = 0f
            return true
        }
        if (view is ViewGroup) {
            var any = false
            for (i in 0 until view.childCount) {
                if (findAndHideWallpaperView(view.getChildAt(i))) any = true
            }
            return any
        }
        return false
    }

    /** Hierarchy listener keeps wallpaper at 0 and dim at 1 as WA adds children; tag-guarded so listeners never stack. */
    private fun installParentReenforcement(parent: ViewGroup, imageView: ImageView) {
        if (parent.getTag(REENFORCEMENT_TAG_KEY) != null) return
        parent.setTag(REENFORCEMENT_TAG_KEY, true)
        parent.setOnHierarchyChangeListener(object : ViewGroup.OnHierarchyChangeListener {
            override fun onChildViewAdded(p: View?, child: View?) {
                // Cheap re-check per added child; most calls are no-ops.
                if (parent.indexOfChild(imageView) != 0) {
                    parent.removeView(imageView)
                    parent.addView(imageView, 0)
                }
                // Resolved per event, never captured: a swap can add the dim view or take it away.
                val dimView = dimChildOf(parent)
                if (dimView != null && parent.indexOfChild(dimView) != 1) {
                    parent.removeView(dimView)
                    parent.addView(dimView, 1)
                }
            }
            // Only additions matter; a removal has nothing to re-pin.
            override fun onChildViewRemoved(p: View?, child: View?) { }
        })
    }

    /** Sets InfoCard.A00 to 0 under wallpaper; the cards draw their fill in onDraw with bg=null, so the bg interceptor cannot reach them. */
    private fun installInfoCardTransparency(classLoader: ClassLoader) {
        // Through WaIds so a miss reaches the install summary; A00 is InfoCard's only int field, so shape recovery is unambiguous.
        val cls = WaIds.clazz(
            classLoader, "com.whatsapp.ui.coreui.InfoCard", "InfoCard transparency",
        ) ?: return
        val a00 = WaIds.field(
            cls, "A00", Int::class.javaPrimitiveType, "InfoCard fill colour",
        ) ?: return
        runCatching {
            XposedHelpers.findAndHookMethod(
                cls, "onDraw", Canvas::class.java,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(p: MethodHookParam) {
                        if (!wallpaperActive) return
                        val v = p.thisObject as? View ?: return
                        val tag = v.tag
                        if (tag is String && tag.startsWith(TAG_PREFIX)) return
                        if (ChatWallpapers.keepsStock(v)) return
                        runCatching { a00.setInt(v, 0) } // alpha 0 -> WA's own guard skips the fill
                    }
                },
            )
            XposedBridge.log("$TAG: InfoCard.onDraw transparency hook installed")
        }.onFailure { XposedBridge.log("$TAG: InfoCard hook failed: ${it.message}") }
    }

    private fun logRenameWarnOnce(activityName: String) {
        if (renameWarnLogged) return
        renameWarnLogged = true
        XposedBridge.log(
            "$TAG: WARN; hideNativeWallpaper found NEITHER id/conversation_background NOR " +
                "any class matching WDSWallpaper/WallpaperView under $activityName. " +
                "WA may have renamed its native wallpaper view; user may see stacked wallpapers."
        )
    }

    @Volatile
    private var renameWarnLogged = false

    companion object {
        private const val TAG = "WaThemer.Wallpaper"
        private const val REENFORCEMENT_TAG_KEY = -1167196166

        /** Tag prefix on every injected view; paint features and findAndHideWallpaperView skip anything carrying it. */
        const val TAG_PREFIX = "wt_"
        const val WALLPAPER_TAG = "wt_wallpaper"
        const val DIM_TAG = "wt_wallpaper_dim"

        /** 0xFF010101, one step off pure black on every channel; keep it exact, the offset may matter to the blend. */
        const val DIM_COLOR: Int = -16711423

        /** A chat showing WhatsApp's own wallpaper in this app's layer: WhatsApp's dim, none of this app's, and a stamp no chat entry takes. */
        private val MIRROR_LOOK = WallpaperLook(-1, 0, 0)

        private const val VIEWER_NOTE = "wallpaper/photoViewer"

        /** Set at the first photo viewer's create; until then no fill pays the lookup below. */
        @Volatile
        private var viewerSeen = false

        /** True when [v] lies in a photo viewer's window, whose fills are WhatsApp's own whatever colour they are. */
        fun inPhotoViewer(v: View): Boolean {
            if (!viewerSeen) return false
            return PhotoViewers.isViewer(ChatThemes.activityOf(v.context)?.javaClass?.name)
        }

        /** Set first thing in [install], so a later step that throws still leaves it set; null only if install never got that far. */
        @JvmStatic
        @Volatile
        var INSTANCE: WallpaperImage? = null
            private set

        /** Sets [INSTANCE]; siblings read wallpaper state through it, so this client stays in ORDER_MAIN. */
        fun install(classLoader: ClassLoader) {
            val xprefs = ModulePrefs.open()
            val instance = WallpaperImage(xprefs)
            INSTANCE = instance
            instance.installInternal()
            instance.installInfoCardTransparency(classLoader)
        }
    }
}
