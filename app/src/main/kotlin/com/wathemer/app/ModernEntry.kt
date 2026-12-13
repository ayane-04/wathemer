package com.wathemer.app

import android.os.Handler
import android.os.Looper
import com.wathemer.app.hooks.ActionModeColors
import com.wathemer.app.hooks.ActivityLifecycle
import com.wathemer.app.hooks.BarPlates
import com.wathemer.app.hooks.BubbleAlbumClipping
import com.wathemer.app.hooks.BubbleColors
import com.wathemer.app.hooks.BubbleShapes
import com.wathemer.app.hooks.ChatBubbles
import com.wathemer.app.hooks.ChatHeaderColors
import com.wathemer.app.hooks.ChatThemes
import com.wathemer.app.hooks.ChatWallpaperMenu
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.ScreenDump
import com.wathemer.app.hooks.ServerSettings
import com.wathemer.app.hooks.ComposeBarColors
import com.wathemer.app.hooks.EffectsOverlays
import com.wathemer.app.hooks.FontSwap
import com.wathemer.app.hooks.HomeActivityHook
import com.wathemer.app.hooks.HostAppInit
import com.wathemer.app.hooks.MediaViewerBackdrop
import com.wathemer.app.hooks.MentionPillColors
import com.wathemer.app.hooks.ModulePrefs
import com.wathemer.app.hooks.NotificationLook
import com.wathemer.app.hooks.QuoteAndLabelColors
import com.wathemer.app.hooks.RedesignColours
import com.wathemer.app.hooks.SystemBars
import com.wathemer.app.hooks.ThemeHook
import com.wathemer.app.hooks.WaeCompat
import com.wathemer.app.hooks.TickAndLinkColors
import com.wathemer.app.hooks.TickShapes
import com.wathemer.app.hooks.TrayColors
import com.wathemer.app.hooks.TypingDotColors
import com.wathemer.app.hooks.WaIds
import com.wathemer.app.hooks.dexkit.Deobfuscator
import com.wathemer.app.hooks.effects.MessageEffects
import com.wathemer.app.hooks.effects.Reactions
import com.wathemer.app.hooks.emoji.EmojiStyle
import com.wathemer.app.hooks.dispatch.ViewThemeDispatcher
import com.wathemer.app.hooks.glass.GlassHook
import com.wathemer.app.hooks.icons.IconPackRuntime
import com.wathemer.app.hooks.wallpaper.ChatWallpapers
import com.wathemer.app.hooks.wallpaper.ComposeShellClearer
import com.wathemer.app.hooks.wallpaper.WallpaperImage
import com.wathemer.app.util.HostPackages
import de.robv.android.xposed.XposedBridge
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface

/** Modern entry point. Targets api 101 on purpose: the hooks below it still speak the legacy API, which 102 forbids. */
class ModernEntry : XposedModule() {

    companion object {
        const val TAG = "WaThemer"
    }

    override fun onPackageLoaded(param: XposedModuleInterface.PackageLoadedParam) {
        if (!HostPackages.isHost(param.packageName)) return
        val classLoader = param.defaultClassLoader
        // No version here: nothing has a Context yet; the app-create block below logs the real one.
        XposedBridge.log("[$TAG] Attached to ${param.packageName} (api ${runCatching { frameworkName }.getOrDefault("?")})")
        // First, unconditionally: every installer below reads its prefs through this.
        ModulePrefs.attach(this)
        // Must precede every HostAppInit.onCreate call; it is what those registrations attach to.
        try { HostAppInit.resolve(param.applicationInfo.className, classLoader) }
        catch (t: Throwable) { HookLog.fail("anchor/appCreate", t) }

        // First app-create work, so an imported pack decodes while the installers run; Default does nothing here.
        try { HostAppInit.onCreate(HostAppInit.ORDER_FONT, "iconPack") { app -> IconPackRuntime.begin(app) } }
        catch (t: Throwable) { HookLog.fail("install/IconPackRuntime", t) }

        // Deliberately no master gate: every feature is opt-in on its own prefs and no-ops when unset.
        try { FontSwap.install(); HookLog.arm("install/FontSwap") }
        catch (t: Throwable) { HookLog.fail("install/FontSwap", t) }
        // System bars: gated internally, no-op until enabled; mutually exclusive with the wallpaper feature.
        try { SystemBars.install(); HookLog.arm("install/SystemBars") }
        catch (t: Throwable) { HookLog.fail("install/SystemBars", t) }
        try { ThemeHook.install(classLoader); HookLog.arm("install/ThemeHook") }
        catch (t: Throwable) { HookLog.fail("install/ThemeHook", t) }
        try { HomeActivityHook.install(classLoader); HookLog.arm("install/HomeActivityHook") }
        catch (t: Throwable) { HookLog.fail("install/HomeActivityHook", t) }

        // Most installers need the Application (the APK path for DexKit, Resources for ids); defer to app create.
        HostAppInit.onCreate(HostAppInit.ORDER_MAIN, "main") { app ->
            // Log the host build once; every diagnosis starts with it. A diagnostic must never crash the module.
            runCatching {
                val pi = app.packageManager.getPackageInfo(app.packageName, 0)
                XposedBridge.log("[$TAG] host ${app.packageName} ${pi.versionName} (${pi.longVersionCode})")
            }
            // Registers the one Activity callback set; every lifecycle client rides it, whenever it registered.
            try { ActivityLifecycle.attach(app) }
            catch (t: Throwable) { HookLog.fail("lifecycle/activity", t) }
            try { ScreenDump.install() }
            catch (t: Throwable) { HookLog.fail("diag/screenDump", t) }
            // Read before the installers below; the ones covering WaEnhancer's surfaces consult it as they register.
            try { WaeCompat.load() }
            catch (t: Throwable) { HookLog.fail("compat/waenhancer", t) }
            // Order here is not load-bearing; anything that must run after all installers must be posted, not placed last.
            try { WallpaperImage.install(classLoader); HookLog.arm("install/WallpaperImage") }
            catch (t: Throwable) { HookLog.fail("install/WallpaperImage", t) }
            // Before the glass, which reads whether this armed; installs nothing without a wallpaper.
            try { ComposeShellClearer.install(app) }
            catch (t: Throwable) { HookLog.fail("install/ComposeShellClearer", t) }
            try { ChatWallpapers.install(app); HookLog.arm("install/ChatWallpapers") }
            catch (t: Throwable) { HookLog.fail("install/ChatWallpapers", t) }
            try { ChatWallpaperMenu.install(classLoader); HookLog.arm("install/ChatWallpaperMenu") }
            catch (t: Throwable) { HookLog.fail("install/ChatWallpaperMenu", t) }
            // Before every installer that reads it: each arms its chat theme surfaces only while Chat themes is on.
            try { ChatThemes.install(); HookLog.arm("install/ChatThemes") }
            catch (t: Throwable) { HookLog.fail("install/ChatThemes", t) }
            try { EffectsOverlays.install(); HookLog.arm("install/EffectsOverlays") }
            catch (t: Throwable) { HookLog.fail("install/EffectsOverlays", t) }
            try { MessageEffects.install(app, classLoader); HookLog.arm("install/MessageEffects") }
            catch (t: Throwable) { HookLog.fail("install/MessageEffects", t) }
            try { BubbleColors.install(app, classLoader); HookLog.arm("install/BubbleColors") }
            catch (t: Throwable) { HookLog.fail("install/BubbleColors", t) }
            try { BubbleShapes.install(app, classLoader); HookLog.arm("install/BubbleShapes") }
            catch (t: Throwable) { HookLog.fail("install/BubbleShapes", t) }
            try { ChatBubbles.install(app, classLoader); HookLog.arm("install/ChatBubbles") }
            catch (t: Throwable) { HookLog.fail("install/ChatBubbles", t) }
            try { BubbleAlbumClipping.install(app, classLoader); HookLog.arm("install/BubbleAlbumClipping") }
            catch (t: Throwable) { HookLog.fail("install/BubbleAlbumClipping", t) }
            try { ComposeBarColors.install(app); HookLog.arm("install/ComposeBarColors") }
            catch (t: Throwable) { HookLog.fail("install/ComposeBarColors", t) }
            try { TrayColors.install(app); HookLog.arm("install/TrayColors") }
            catch (t: Throwable) { HookLog.fail("install/TrayColors", t) }
            try { ChatHeaderColors.install(app); HookLog.arm("install/ChatHeaderColors") }
            catch (t: Throwable) { HookLog.fail("install/ChatHeaderColors", t) }
            try { ActionModeColors.install(app); HookLog.arm("install/ActionModeColors") }
            catch (t: Throwable) { HookLog.fail("install/ActionModeColors", t) }
            try { QuoteAndLabelColors.install(app, classLoader); HookLog.arm("install/QuoteAndLabelColors") }
            catch (t: Throwable) { HookLog.fail("install/QuoteAndLabelColors", t) }
            try { TickShapes.install(app, classLoader); HookLog.arm("install/TickShapes") }
            catch (t: Throwable) { HookLog.fail("install/TickShapes", t) }
            try { TickAndLinkColors.install(app, classLoader); HookLog.arm("install/TickAndLinkColors") }
            catch (t: Throwable) { HookLog.fail("install/TickAndLinkColors", t) }
            try { MentionPillColors.install(app, classLoader); HookLog.arm("install/MentionPillColors") }
            catch (t: Throwable) { HookLog.fail("install/MentionPillColors", t) }
            try { TypingDotColors.install(app); HookLog.arm("install/TypingDotColors") }
            catch (t: Throwable) { HookLog.fail("install/TypingDotColors", t) }
            // Before the glass and in either mode: the redesign rows and their guard, Today and Recent and the You tab.
            try { ServerSettings.install(app); HookLog.arm("install/ServerSettings") }
            catch (t: Throwable) { HookLog.fail("install/ServerSettings", t) }
            // Liquid Glass. Gated on its own pref inside install(); off by default.
            try { GlassHook.install(app); HookLog.arm("install/GlassHook") }
            catch (t: Throwable) { HookLog.fail("install/GlassHook", t) }
            // Glass off only: the same bars as a plain capsule, and a no-op with no colour theme and no wallpaper.
            try { BarPlates.install(app) }
            catch (t: Throwable) { HookLog.fail("install/BarPlates", t) }
            // Glass off only: WhatsApp's redesigned Settings rows a step off the Background colour.
            try { RedesignColours.install(app) }
            catch (t: Throwable) { HookLog.fail("install/RedesignColours", t) }
            // Not inside the glass: it always installs, and reads its switch as each viewer opens.
            try { MediaViewerBackdrop.install(app); HookLog.arm("install/MediaViewerBackdrop") }
            catch (t: Throwable) { HookLog.fail("install/MediaViewerBackdrop", t) }
            // Reads its own switches; every one off installs nothing.
            try { Reactions.install(app); HookLog.arm("install/Reactions") }
            catch (t: Throwable) { HookLog.fail("install/Reactions", t) }
            // Always installs: the choice is read as each notification is built.
            try { NotificationLook.install(app); HookLog.arm("install/NotificationLook") }
            catch (t: Throwable) { HookLog.fail("install/NotificationLook", t) }
            // Installs nothing while WhatsApp's own emoji are chosen; a set is copied and mapped on a worker.
            try { EmojiStyle.install(app); HookLog.arm("install/EmojiStyle") }
            catch (t: Throwable) { HookLog.fail("install/EmojiStyle", t) }
            // Must stay posted: inline, the anchor summary runs before HomeActivityHook's client and misses its ids.
            Handler(Looper.getMainLooper()).post {
                runCatching { WaIds.logSummary() }
                // DexKit's native index would otherwise sit in memory for the process life; ensureBridge re-opens it.
                runCatching { Deobfuscator.closeBridge() }
                runCatching { HookLog.dump("install complete") }
            }
        }

        // Dumped again once the first screens have built; scheduled here so a dead anchor cannot also silence the ledger.
        runCatching {
            val main = Handler(Looper.getMainLooper())
            for (delay in longArrayOf(10_000L, 45_000L)) {
                main.postDelayed({
                    runCatching { HookLog.dump("+${delay / 1000}s") }
                    runCatching { ViewThemeDispatcher.report() }
                }, delay)
            }
        }

        // One more look once a session has had time to read the settings the server-setting hooks name.
        runCatching {
            Handler(Looper.getMainLooper()).postDelayed({
                runCatching { ServerSettings.reportUnseen() }
                runCatching { HookLog.dump("+120s") }
            }, 120_000L)
        }
    }
}
