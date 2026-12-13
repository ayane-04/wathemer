// Debug only: the mock settings state every preview starts from, and the host that draws a page inside it.
package com.wathemer.app.settings.previews

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.wathemer.app.BuildConfig
import com.wathemer.app.settings.UiFlags
import com.wathemer.app.settings.nav.NavController
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.prefs.MemoryPrefs
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.preview.LocalPreviewWallpaper
import com.wathemer.app.settings.preview.LocalThemeSnapshot
import com.wathemer.app.settings.preview.ThemeSnapshotHost
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.PageHost
import com.wathemer.app.settings.tonal.TonalTheme
import java.io.FileInputStream

internal object MockState {
    // Host path of the fixture picture; the renderer reads host files.
    const val WALLPAPER_PATH = "D:/Claude-Work/WaThemer/.wa-scan/settings-tonal/fixtures/wallpaper.jpg"

    // The same six colours the mockup's colour sheet lists under Recent, as the signed Ints Prefs.recents stores.
    private val recents = listOf(0xFFC8A878, 0xFF6B2228, 0xFFC95548, 0xFFA993CC, 0xFF53BDEB, 0xFFF0E5D6)
        .joinToString(",") { it.toInt().toString() }

    val map: Map<String, Any> = mapOf(
        // Bordeaux
        Prefs.KEY_PRIMARY to 0xFFC8A878.toInt(),
        Prefs.KEY_BACKGROUND to 0xFF1A0E0F.toInt(),
        Prefs.KEY_TEXT to 0xFFF0E5D6.toInt(),
        Prefs.KEY_RECENTS to recents,

        // The colour rows the mockup shows with their own value instead of Global
        Prefs.OVR_ROW_PREVIEW to 0xFFB9A99A.toInt(),
        Prefs.CHAT_HEADER_SUBTITLE to 0xFFB9A99A.toInt(),
        Prefs.OVR_TAB_ACTIVE_PILL to 0xFF6B2228.toInt(),
        Prefs.BUBBLE_RIGHT_BG to 0xFF6B2228.toInt(),
        Prefs.OVR_MINI_FAB_BG to 0xFF3A1F22.toInt(),
        Prefs.BUBBLE_RIGHT_DATE to 0xFFD9C7B5.toInt(),
        Prefs.TICK_SEEN_COLOR to 0xFF53BDEB.toInt(),
        Prefs.COMPOSE_SEND_ICON to 0xFF1A0E0F.toInt(),
        Prefs.TICK_STYLE to 12,
        Prefs.BUBBLE_STYLE_INCOMING to 0,
        Prefs.BUBBLE_STYLE_OUTGOING to 0,

        Prefs.KEY_WALLPAPER_ENABLED to true,
        Prefs.KEY_WALLPAPER_PATH to WALLPAPER_PATH,
        Prefs.KEY_WALLPAPER_DIM to 35,
        Prefs.KEY_WALLPAPER_BLUR to 0,

        Prefs.KEY_GLASS_ENABLED to true,
        Prefs.KEY_GLASS_IOS_STYLE to true,
        Prefs.KEY_GLASS_TAB_CARDS to true,
        Prefs.KEY_GLASS_IMMERSIVE_NAV to false,
        Prefs.KEY_GLASS_BUBBLE_TINT to false,
        Prefs.KEY_GLASS_BLUR to 9,
        Prefs.KEY_GLASS_TINT to 8,
        Prefs.KEY_GLASS_HUED_TINT to true,
        Prefs.KEY_GLASS_BRIGHT_CAP to 60,
        Prefs.KEY_GLASS_RADIUS to 20,
        Prefs.KEY_GLASS_SATURATION to 110,
        Prefs.KEY_GLASS_GAMMA to 75,
        Prefs.KEY_GLASS_GLOW to 50,
        Prefs.KEY_GLASS_DISPLACE to 25,
        Prefs.KEY_GLASS_EDGE_CLARITY to 25,
        Prefs.KEY_GLASS_LIVE_CLARITY to false,
        Prefs.KEY_GLASS_RIM to 13,
        Prefs.KEY_GLASS_RIM_WIDTH to 2,
        Prefs.KEY_GLASS_RIM_ANGLE to 90,
        Prefs.KEY_GLASS_BEVEL to 20,
        Prefs.KEY_GLASS_EDGE_SHADOW to 15,
        // Effects
        Prefs.KEY_GLASS_NAV_DROPLET to true,
        Prefs.KEY_GLASS_POPUP_MORPH to true,
        Prefs.KEY_GLASS_ASSEMBLE to true,
        Prefs.KEY_GLASS_BUBBLE_MERGE to true,
        Prefs.KEY_GLASS_SHAPED_BUBBLES to true,
        Prefs.KEY_GLASS_BUBBLES to true,
        Prefs.KEY_GLASS_ROW_OPTICS to true,
        Prefs.KEY_GLASS_SMALL_OPTICS to true,
        Prefs.KEY_GLASS_MEDIA_VIEWER to true,
        // Advanced
        Prefs.KEY_GLASS_LINEAR_COPY to true,
        Prefs.KEY_GLASS_ONE_BLUR to true,
        Prefs.KEY_GLASS_STILL_SKIPS_SCROLL to true,

        Prefs.KEY_CUSTOM_FONT to "inter",
        Prefs.KEY_FONT_MAP_MONOSPACE to false,
        Prefs.KEY_EFFECT_SNOW to false,
        Prefs.KEY_MESSAGE_EFFECTS to false,
        Prefs.KEY_MESSAGE_EFFECTS_EVERY_TIME to false,
        Prefs.KEY_WAE_COMPAT to true,
        Prefs.KEY_CHATLIST_DIVIDER to false,
        Prefs.KEY_SYSTEM_BARS_ENABLED to false,
        Prefs.KEY_SYSTEM_BAR_AUTO_ICONS to true,

        // The cached release is the build's own, so Updates reads Up to date
        Prefs.KEY_UPDATE_AUTO_CHECK to true,
        Prefs.KEY_UPDATE_VERSION to BuildConfig.VERSION_NAME,
        // A last check in the future keeps Updates from asking GitHub while a preview renders.
        Prefs.KEY_UPDATE_LAST_CHECK to Long.MAX_VALUE,
    )
}

/** Draws [content] in the Tonal theme over the mock state, with the page host, the shared snapshot and the fixture wallpaper provided as the app does. */
@Composable
internal fun PreviewHost(stack: List<Screen> = listOf(Screen.CategoryList), content: @Composable () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { Prefs(MemoryPrefs(MockState.map), context, moduleStoreActive = false) }
    val wallpaper = remember { decodeFixture(MockState.WALLPAPER_PATH) }
    // The card's flag is process-wide, so each preview starts from the mockup's state: the card showing.
    remember {
        UiFlags.movedDismissed.value = false
        UiFlags.screensMovedDismissed.value = false
    }
    TonalTheme {
        CompositionLocalProvider(LocalPreviewWallpaper provides wallpaper) {
            ThemeSnapshotHost(prefs) {
                val snapshot = LocalThemeSnapshot.current
                val nav = remember { NavController(stack) }
                val host = remember { PageHost(prefs, snapshot, nav, onMessage = {}) }
                CompositionLocalProvider(LocalPageHost provides host) { content() }
            }
        }
    }
}

// The renderer's decodeFile returns null and decodeStream reads the same file; a missing file gives null and the doodle.
internal fun decodeFixture(path: String): Bitmap? =
    runCatching { FileInputStream(path).use { BitmapFactory.decodeStream(it) } }.getOrNull()
