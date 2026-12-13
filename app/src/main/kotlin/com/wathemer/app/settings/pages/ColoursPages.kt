// The colours pages: presets and the three core colours, Unread badges, Selection mode, Status bar, and the colour row the override pages share.
package com.wathemer.app.settings.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.wathemer.app.settings.components.luminance
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.picker.ColorPickerSheet
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.preview.ThemeSnapshot
import com.wathemer.app.settings.preview.WaPreview
import com.wathemer.app.settings.preview.WaPreviewKind
import com.wathemer.app.settings.preview.elevateInt
import com.wathemer.app.settings.registry.Setting
import com.wathemer.app.settings.tonal.ColourRow
import com.wathemer.app.settings.tonal.GroupScope
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.MenuAction
import com.wathemer.app.settings.tonal.PageHost
import com.wathemer.app.settings.tonal.PresetTile
import com.wathemer.app.settings.tonal.PresetTiles
import com.wathemer.app.settings.tonal.PreviewCard
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalPage
import com.wathemer.app.settings.tonal.designHeightOf
import com.wathemer.app.settings.tonal.pageRow
import com.wathemer.app.settings.tonal.rememberPref
import com.wathemer.app.settings.tonal.reseed
import com.wathemer.app.settings.tonal.switchRow
import com.wathemer.app.util.FillGradient

// ── Presets ──

internal data class Preset(
    val label: String,
    val primary: Int,
    val background: Int,
    val text: Int,
    /** Navbar active pill, defaults to [primary]; Bordeaux goes burgundy because brass reads poorly on cream icons. */
    val activePill: Int = primary,
    /** Mini-fab background, defaults to a derived lift of [background]; Bordeaux swaps in a palette burgundy. */
    val miniFabBg: Int? = null,
)

internal val PRESETS = listOf(
    // Matte Coral: a warm, dark coral, nothing neon.
    Preset(Setting.COLOURS_CORAL.title, 0xFFC95548.toInt(), 0xFF0A0A0A.toInt(), 0xFFFFFFFF.toInt()),
    // Bordeaux Study: deep oxblood ground, brass accent, cream text.
    Preset(
        label = Setting.COLOURS_BORDEAUX.title,
        primary = 0xFFC8A878.toInt(),     // brass
        background = 0xFF1A0E0F.toInt(),  // deep oxblood
        text = 0xFFF0E5D6.toInt(),        // warm cream
        activePill = 0xFF6B2228.toInt(),  // burgundy red
        miniFabBg = 0xFF3A1F22.toInt(),   // mid-tone burgundy from palette
    ),
    // Matte Lavender: a desaturated soft purple.
    Preset(Setting.COLOURS_LAVENDER.title, 0xFFA993CC.toInt(), 0xFF09080C.toInt(), 0xFFFFFFFF.toInt()),
)

private val PresetSettings = listOf(Setting.COLOURS_CORAL, Setting.COLOURS_BORDEAUX, Setting.COLOURS_LAVENDER)

private val PresetTileList = PRESETS.map { PresetTile(it.label, it.primary, it.background, it.text) }

/** Foreground that reads over [accent]. The dark branch does fire; do not "fix" this to always return [text]. */
private fun onAccentFor(accent: Int, text: Int): Int =
    if (luminance(accent) > 0.55f) 0xFF101010.toInt() else text

/** The page holds the three core colours, because each row is its own lazy item and a preset or a reset moves all three. */
@Stable
internal class CoreColours(private val prefs: Prefs) {
    var primary by mutableIntStateOf(prefs.primary)
    var background by mutableIntStateOf(prefs.background)
    var text by mutableIntStateOf(prefs.text)

    fun reread() {
        primary = prefs.primary; background = prefs.background; text = prefs.text
    }
}

internal fun applyPreset(p: Preset, host: PageHost, core: CoreColours) {
    val prefs = host.prefs
    // Set globals and clear every override in one commit, keyed to Prefs.ALL_COLOR_OVERRIDE_KEYS so it cannot drift.
    prefs.applyPresetFull(p.primary, p.background, p.text)
    core.primary = p.primary; core.background = p.background; core.text = p.text

    // Unread circle cascades from the accent; the digit takes whichever colour reads best over it.
    prefs.unreadAccent = 0
    prefs.unreadCountText = onAccentFor(p.primary, p.text)

    // Overrides for the surfaces where a plain cascade looks bad.
    prefs.setOverride(Prefs.OVR_SEARCH_INNER_BG, elevateInt(p.background, 0.06f))
    prefs.setOverride(Prefs.OVR_NAVBAR_DIVIDER,  elevateInt(p.background, 0.05f))
    prefs.setOverride(Prefs.OVR_MINI_FAB_BG,     p.miniFabBg ?: elevateInt(p.background, 0.14f))
    prefs.setOverride(Prefs.OVR_FAB_ICON,        onAccentFor(p.primary, p.text))
    // The pill cascades to primary, so only a preset whose pill differs writes the override.
    if (p.activePill != p.primary) {
        prefs.setOverride(Prefs.OVR_TAB_ACTIVE_PILL, p.activePill)
    }

    // Preset bubble defaults.
    val accentRgb = p.primary and 0x00FFFFFF
    prefs.setOverride(Prefs.BUBBLE_RIGHT_BG, 0x28FFFFFF)
    prefs.setOverride(Prefs.BUBBLE_LEFT_BG,  0x33000000 or accentRgb)

    // Reseed the shared snapshot so every preview repaints instantly.
    host.snapshot.reseed(prefs)

    host.onMessage("${p.label} applied.")
}

internal fun resetColours(host: PageHost, core: CoreColours) {
    // Clears rather than writes: an unset global means "substitute nothing", so WhatsApp goes back to stock.
    host.prefs.resetToStock()
    core.reread()
    host.snapshot.reseed(host.prefs)
    host.onMessage("Reset to stock.")
}

// ── Colours ──

@Composable
fun ColoursPage() {
    val host = LocalPageHost.current
    val prefs = host.prefs
    val snapshot = host.snapshot
    val core = remember { CoreColours(prefs) }
    val menu = remember { listOf(MenuAction("Reset to stock WhatsApp") { resetColours(host, core) }) }
    TonalPage(
        screen = Screen.GlobalColors,
        menu = menu,
        preview = { PagePreview(WaPreviewKind.HomeFull, snapshot) },
    ) {
        block("presets", PresetSettings) {
            PresetTiles(PresetTileList, detectPresetName(core.primary, core.background, core.text)) { applyPreset(PRESETS[it], host, core) }
        }
        group { pageRow(Screen.ColoursPhoto) }
        heading("Colours")
        group {
            coreRow(Setting.COLOURS_ACCENT, { core.primary }) { core.primary = it; prefs.primary = it }
            backgroundRow(Setting.COLOURS_BACKGROUND, { core.background }) { core.background = it; prefs.background = it }
            coreRow(Setting.COLOURS_TEXT, { core.text }) { core.text = it; prefs.text = it }
        }
        heading("More")
        group {
            pageRow(Screen.GlobalColorsUnread)
            pageRow(Screen.GlobalColorsToolbar)
            // The summary warns about the wallpaper, so it shows only while one is on.
            pageRow(Screen.StatusBar, summary = { if (snapshot.value.wallpaperEnabled) Screen.StatusBar.summary else "" })
        }
    }
}

private fun GroupScope.coreRow(setting: Setting, color: () -> Int, onPick: (Int) -> Unit) {
    tile(setting, setting) { CoreColourRow(setting, color(), onPick) }
}

private fun GroupScope.backgroundRow(setting: Setting, color: () -> Int, onPick: (Int) -> Unit) {
    tile(setting, setting) { BackgroundRow(setting, color(), onPick) }
}

/** The three core colours have no Global chip and no reset: they are the globals. */
@Composable
private fun CoreColourRow(setting: Setting, color: Int, onPick: (Int) -> Unit) {
    val host = LocalPageHost.current
    val prefs = host.prefs
    var picking by remember { mutableStateOf(false) }
    ColourRow(setting, color, global = null, onClick = { picking = true }, onReset = {})
    if (picking) {
        val recents = remember { prefs.recents }
        ColorPickerSheet(
            title = setting.title,
            initialColor = color,
            recents = recents,
            onDismiss = { picking = false },
            onApply = { picked ->
                onPick(picked)
                prefs.pushRecent(picked)
                host.snapshot.reseed(prefs)
                picking = false
            },
        )
    }
}

// ── Unread badges, Selection mode, Status bar ──

@Composable
fun UnreadBadgesPage() {
    val host = LocalPageHost.current
    val prefs = host.prefs
    TonalPage(Screen.GlobalColorsUnread, preview = { PagePreview(WaPreviewKind.HomeFull, host.snapshot) }) {
        group {
            colourRow(Setting.UNREAD_ACCENT, Prefs.KEY_UNREAD_ACCENT, prefs.primary)
            colourRow(Setting.UNREAD_COUNT_TEXT, Prefs.KEY_UNREAD_COUNT_TEXT, prefs.text)
        }
    }
}

@Composable
fun SelectionModePage() {
    val host = LocalPageHost.current
    val prefs = host.prefs
    TonalPage(Screen.GlobalColorsToolbar, preview = { PagePreview(WaPreviewKind.Selection, host.snapshot) }) {
        group {
            colourRow(Setting.SELECTION_BAR_BACKGROUND, Prefs.OVR_ACTION_MODE_BG, prefs.background)
            colourRow(Setting.SELECTION_BAR_ICONS, Prefs.OVR_ACTION_MODE_ICONS, prefs.text)
            colourRow(Setting.SELECTION_COUNT_TEXT, Prefs.OVR_ACTION_MODE_TITLE, prefs.text)
            colourRow(Setting.SELECTION_CLOSE_RIPPLE, Prefs.OVR_ACTION_MODE_CLOSE_RIPPLE, prefs.primary)
        }
    }
}

@Composable
fun StatusBarPage() {
    val host = LocalPageHost.current
    val prefs = host.prefs
    val snapshot = host.snapshot
    val enabled = rememberPref({ prefs.systemBarsEnabled }, { prefs.systemBarsEnabled = it })
    val autoIcons = rememberPref({ prefs.systemBarAutoIcons }, { prefs.systemBarAutoIcons = it })
    // Shown when the override is 0; must match the SystemBars cascade: status, then home toolbar bg, then accent.
    val barFallback = prefs.getOverride(Prefs.OVR_TOOLBAR_BG).takeIf { it != 0 } ?: prefs.primary
    TonalPage(Screen.StatusBar, preview = { PagePreview(WaPreviewKind.HomeFull, snapshot) }) {
        group {
            switchRow(
                Setting.STATUSBAR_THEME_STATUS_BAR,
                checked = { enabled.value },
                // Rebuild the snapshot here or the preview stays stale: this path writes only to prefs.
                onCheckedChange = { enabled.set(it); snapshot.reseed(prefs) },
                subtitle = { if (snapshot.value.wallpaperEnabled) Setting.STATUSBAR_THEME_STATUS_BAR.subtitle else "" },
            )
            colourRow(Setting.STATUSBAR_BAR_COLOUR, Prefs.OVR_STATUS_BAR_BG, barFallback)
            switchRow(Setting.STATUSBAR_AUTO_ICON_CONTRAST, checked = { autoIcons.value }, onCheckedChange = { autoIcons.set(it) })
        }
    }
}

// ── The colour row every override page uses ──

/** A colour that follows the global one while [prefKey] holds 0; [fallback] is the global it shows then. A fill takes a gradient too. */
internal fun GroupScope.colourRow(setting: Setting, prefKey: String, fallback: Int) {
    tile(setting, setting) {
        if (prefKey in FillGradient.FILL_KEYS) FillOverrideRow(setting, prefKey, fallback) else ColourOverrideRow(setting, prefKey, fallback)
    }
}

@Composable
internal fun ColourOverrideRow(setting: Setting, prefKey: String, fallback: Int) {
    val host = LocalPageHost.current
    val prefs = host.prefs
    var override by remember { mutableIntStateOf(prefs.getOverride(prefKey)) }
    var showPicker by remember { mutableStateOf(false) }
    ColourRow(
        setting = setting,
        color = if (override != 0) override else fallback,
        global = override == 0,
        onClick = { showPicker = true },
        onReset = {
            override = 0
            prefs.setOverride(prefKey, 0)
            host.snapshot.reseed(prefs)
        },
    )
    if (showPicker) {
        val recents = remember { prefs.recents }
        ColorPickerSheet(
            title = setting.title,
            initialColor = Prefs.pickerStart(override, fallback),
            recents = recents,
            onDismiss = { showPicker = false },
            onApply = { picked ->
                override = prefs.applyOverride(prefKey, picked)
                prefs.pushRecent(picked)
                host.snapshot.reseed(prefs)
                showPicker = false
            },
        )
    }
}

/** The live mock a colour page shows; the snapshot is read in here, so a pick repaints the card and not the page. */
@Composable
private fun PagePreview(kind: WaPreviewKind, snapshot: MutableState<ThemeSnapshot>) {
    PreviewCard(TonalDims.PreviewPage, Color(snapshot.value.background), designHeightOf(kind)) {
        WaPreview(kind, snapshot.value)
    }
}
