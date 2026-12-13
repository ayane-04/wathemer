// The Liquid Glass pages: the page with its switches, and Surface, Edges, Effects and Advanced.
package com.wathemer.app.settings.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.prefs.GlassDefaults
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.registry.Setting
import com.wathemer.app.settings.tonal.GroupScope
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.MainSwitchBar
import com.wathemer.app.settings.tonal.MenuAction
import com.wathemer.app.settings.tonal.NoteRow
import com.wathemer.app.settings.tonal.PrefValue
import com.wathemer.app.settings.tonal.TonalPage
import com.wathemer.app.settings.tonal.pageRow
import com.wathemer.app.settings.tonal.rememberPref
import com.wathemer.app.settings.tonal.sliderRow
import com.wathemer.app.settings.tonal.switchRow
import kotlin.math.roundToInt

// ── Liquid Glass ──

/** Not wired to the live preview: glass samples WhatsApp's real backdrop, and the hook reads these values once at install. */
@Composable
fun LiquidGlassPage() {
    val host = LocalPageHost.current
    val prefs = host.prefs
    // Ready needs both flags: enabled with no image picked leaves the injector nothing to inject.
    val wallpaperReady = prefs.wallpaperEnabled && !prefs.wallpaperPath.isNullOrBlank()
    val enabled = rememberPref({ prefs.glassEnabled }, { prefs.glassEnabled = it })
    val iosStyle = rememberPref({ prefs.glassIosStyle }, { prefs.glassIosStyle = it })
    val immersiveNav = rememberPref({ prefs.glassImmersiveNav }, { prefs.glassImmersiveNav = it })
    val bubbleTint = rememberPref({ prefs.glassBubbleTint }, { prefs.glassBubbleTint = it })
    val tabCards = rememberPref({ prefs.glassTabCards }, { prefs.glassTabCards = it })
    val menu = remember { listOf(MenuAction("Restore recommended values") { restoreGlassDefaults(prefs, iosStyle, immersiveNav, bubbleTint, tabCards) }) }
    TonalPage(Screen.LiquidGlass, menu = menu, dimmed = !enabled.value) {
        mainSwitch(Setting.GLASS_ENABLE) {
            MainSwitchBar(Setting.GLASS_ENABLE, if (wallpaperReady) null else "Needs a wallpaper", enabled.value) { want ->
                // Glass without a wallpaper is broken, so refuse the enable here where the user learns why; turning off is always allowed.
                if (want && !wallpaperReady) {
                    host.onLongMessage("Set a wallpaper first.")
                    return@MainSwitchBar
                }
                enabled.set(want)
            }
        }
        group {
            switchRow(
                Setting.GLASS_IOS_STYLE,
                checked = { iosStyle.value },
                onCheckedChange = { want ->
                    // A look for Liquid Glass, so turning it on turns the glass on, behind the same wallpaper check.
                    if (want && !enabled.value) {
                        if (!wallpaperReady) {
                            host.onLongMessage("Set a wallpaper first.")
                            return@switchRow
                        }
                        enabled.set(true)
                    }
                    iosStyle.set(want)
                },
            )
            switchRow(Setting.GLASS_CARDS_BEHIND_LISTS, checked = { tabCards.value }, onCheckedChange = { tabCards.set(it) })
            // It runs the cards under the bar, so it greys out while they are off.
            switchRow(Setting.GLASS_IMMERSIVE_NAVBAR, checked = { immersiveNav.value }, onCheckedChange = { immersiveNav.set(it) }, enabled = { tabCards.value })
        }
        note("tabCards") { if (!tabCards.value) NoteRow("Immersive Navbar needs Cards behind lists.") }
        group {
            // Acts only while glass draws the bubbles, so it greys out otherwise and keeps its stored choice.
            switchRow(
                Setting.GLASS_BUBBLE_TINT,
                checked = { bubbleTint.value },
                onCheckedChange = { bubbleTint.set(it) },
                enabled = { prefs.glassBubbles },
            )
        }
        note("bubbleTint") { if (!prefs.glassBubbles) NoteRow("Needs Glass for bubbles to be on.") }
        group {
            pageRow(Screen.GlassSurface)
            pageRow(Screen.GlassEdges, dimmed = { iosStyle.value && EdgesKeys.all { it in Prefs.NEW_STYLE_IGNORED } })
        }
        group {
            pageRow(Screen.GlassEffects, compact = true, glyph = false)
            pageRow(Screen.GlassAdvanced, state = { AdvancedCount }, compact = true, glyph = false)
        }
        // Warning only: tokens still save, glass-owned surfaces ignore them.
        note("last") { NoteRow(GLASS_COLOURS_NOTE) }
    }
}

/** The line at the foot of the page; bubbles are the one glass surface a colour tints. */
internal const val GLASS_COLOURS_NOTE = "Your colours don't apply to glass surfaces, except bubbles while \"$BubbleTintLabel\" is on."

/** The Edges page's controls, so its row fades only while New Glass Style ignores every one of them. */
private val EdgesKeys = listOf(
    Prefs.KEY_GLASS_DISPLACE, Prefs.KEY_GLASS_EDGE_CLARITY, Prefs.KEY_GLASS_LIVE_CLARITY, Prefs.KEY_GLASS_RIM,
    Prefs.KEY_GLASS_RIM_WIDTH, Prefs.KEY_GLASS_RIM_ANGLE, Prefs.KEY_GLASS_BEVEL, Prefs.KEY_GLASS_EDGE_SHADOW,
)

/** Shown under a page that greys out controls for New Glass Style. */
private const val GreyedNote = "Greyed out settings don't apply to New Glass Style."

/** True for a control New Glass Style ignores while that style is on. */
private fun greyed(prefs: Prefs, key: String): Boolean = prefs.glassIosStyle && key in Prefs.NEW_STYLE_IGNORED

// Counted from the registry, so a control added there cannot leave this number behind.
private val AdvancedCount = Setting.entries.count { it.screen == Screen.GlassAdvanced }.toString()

internal fun restoreGlassDefaults(prefs: Prefs, iosStyle: PrefValue<Boolean>, immersiveNav: PrefValue<Boolean>, bubbleTint: PrefValue<Boolean>, tabCards: PrefValue<Boolean>) {
    // Through GlassDefaults, or this action and the shipped values drift apart.
    prefs.glassBlur = GlassDefaults.BLUR
    prefs.glassTint = GlassDefaults.TINT
    prefs.glassDisplace = GlassDefaults.DISPLACE
    prefs.glassBevel = GlassDefaults.BEVEL
    prefs.glassRadius = GlassDefaults.RADIUS
    prefs.glassGamma = GlassDefaults.GAMMA
    prefs.glassSaturation = GlassDefaults.SATURATION
    prefs.glassRim = GlassDefaults.RIM
    prefs.glassRimWidth = GlassDefaults.RIM_WIDTH
    prefs.glassRimAngle = GlassDefaults.RIM_ANGLE
    prefs.glassBubbleMerge = GlassDefaults.BUBBLE_MERGE
    prefs.glassHuedTint = GlassDefaults.HUED_TINT
    prefs.glassLinearCopy = GlassDefaults.LINEAR_COPY
    prefs.glassEdgeShadow = GlassDefaults.EDGE_SHADOW
    prefs.glassGlow = GlassDefaults.GLOW
    prefs.glassBrightCap = GlassDefaults.BRIGHT_CAP
    prefs.glassEdgeClarity = GlassDefaults.EDGE_CLARITY
    prefs.glassLiveClarity = GlassDefaults.LIVE_CLARITY
    prefs.glassNavDroplet = GlassDefaults.NAV_DROPLET
    tabCards.set(GlassDefaults.LIST_CARDS)
    immersiveNav.set(GlassDefaults.IMMERSIVE_NAV)
    iosStyle.set(GlassDefaults.IOS_STYLE)
    bubbleTint.set(GlassDefaults.BUBBLE_TINT)
    prefs.glassAssemble = GlassDefaults.ASSEMBLE
    prefs.glassOneBlur = GlassDefaults.ONE_BLUR
    prefs.glassSmallOptics = GlassDefaults.SMALL_OPTICS
    prefs.glassPopupMorph = GlassDefaults.POPUP_MORPH
    prefs.glassRowOptics = GlassDefaults.ROW_OPTICS
    prefs.glassShapedBubbles = GlassDefaults.SHAPED_BUBBLES
    prefs.glassStillSkipsScroll = GlassDefaults.STILL_SKIPS_SCROLL
    prefs.glassMediaViewer = GlassDefaults.MEDIA_VIEWER
}

// ── Surface and Edges ──

@Composable
fun GlassSurfacePage() {
    val prefs = LocalPageHost.current.prefs
    val blur = rememberPref({ prefs.glassBlur }, { prefs.glassBlur = it })
    val tint = rememberPref({ prefs.glassTint }, { prefs.glassTint = it })
    val hued = rememberPref({ prefs.glassHuedTint }, { prefs.glassHuedTint = it })
    val brightCap = rememberPref({ prefs.glassBrightCap }, { prefs.glassBrightCap = it })
    val radius = rememberPref({ prefs.glassRadius }, { prefs.glassRadius = it })
    val saturation = rememberPref({ prefs.glassSaturation }, { prefs.glassSaturation = it })
    val gamma = rememberPref({ prefs.glassGamma }, { prefs.glassGamma = it })
    val glow = rememberPref({ prefs.glassGlow }, { prefs.glassGlow = it })
    TonalPage(Screen.GlassSurface) {
        group {
            glassSlider(Setting.SURFACE_BACKDROP_BLUR, blur, 4f..40f, 35, greyed(prefs, Prefs.KEY_GLASS_BLUR)) { "${it.toInt()}" }
            // Shown as a share of the slider, not of an alpha byte.
            glassSlider(Setting.SURFACE_TINT_STRENGTH, tint, 0f..80f, 79, greyed(prefs, Prefs.KEY_GLASS_TINT)) { "${(it / 80f * 100f).roundToInt()}%" }
            glassSwitch(Setting.SURFACE_TINT_FOLLOWS, hued, greyed(prefs, Prefs.KEY_GLASS_HUED_TINT))
            glassSlider(Setting.SURFACE_DIM_BRIGHT_AREAS, brightCap, 0f..100f, 99, greyed(prefs, Prefs.KEY_GLASS_BRIGHT_CAP)) { offOr(it, "%") }
            glassSlider(Setting.SURFACE_CORNER_RADIUS, radius, 0f..40f, 39, greyed(prefs, Prefs.KEY_GLASS_RADIUS)) { "${it.toInt()}" }
            glassSlider(Setting.SURFACE_COLOUR, saturation, 100f..200f, 99, greyed(prefs, Prefs.KEY_GLASS_SATURATION)) {
                if (it.toInt() == 100) "Off" else "${it.toInt()}%"
            }
            glassSlider(Setting.SURFACE_BACKDROP_CONTRAST, gamma, 30f..100f, 69, greyed(prefs, Prefs.KEY_GLASS_GAMMA)) {
                if (it.toInt() == 100) "Off" else "${it.toInt()}%"
            }
            glassSlider(Setting.SURFACE_GLOW, glow, 0f..100f, 99, greyed(prefs, Prefs.KEY_GLASS_GLOW)) { offOr(it, "%") }
        }
        note("greyed") { if (prefs.glassIosStyle) NoteRow(GreyedNote) }
    }
}

@Composable
fun GlassEdgesPage() {
    val prefs = LocalPageHost.current.prefs
    val displace = rememberPref({ prefs.glassDisplace }, { prefs.glassDisplace = it })
    val clarity = rememberPref({ prefs.glassEdgeClarity }, { prefs.glassEdgeClarity = it })
    val liveClarity = rememberPref({ prefs.glassLiveClarity }, { prefs.glassLiveClarity = it })
    val rim = rememberPref({ prefs.glassRim }, { prefs.glassRim = it })
    val rimWidth = rememberPref({ prefs.glassRimWidth }, { prefs.glassRimWidth = it })
    val rimAngle = rememberPref({ prefs.glassRimAngle }, { prefs.glassRimAngle = it })
    val bevel = rememberPref({ prefs.glassBevel }, { prefs.glassBevel = it })
    val edgeShadow = rememberPref({ prefs.glassEdgeShadow }, { prefs.glassEdgeShadow = it })
    TonalPage(Screen.GlassEdges) {
        group {
            glassSlider(Setting.EDGES_EDGE_REFRACTION, displace, 0f..60f, 59, greyed(prefs, Prefs.KEY_GLASS_DISPLACE)) { offOr(it, "") }
            glassSlider(Setting.EDGES_EDGE_CLARITY, clarity, 0f..100f, 99, greyed(prefs, Prefs.KEY_GLASS_EDGE_CLARITY)) { offOr(it, "%") }
            glassSwitch(Setting.EDGES_EDGE_CLARITY_LIVE, liveClarity, greyed(prefs, Prefs.KEY_GLASS_LIVE_CLARITY))
            glassSlider(Setting.EDGES_HIGHLIGHT_STRENGTH, rim, 0f..100f, 99, greyed(prefs, Prefs.KEY_GLASS_RIM)) { offOr(it, "%") }
            glassSlider(Setting.EDGES_HIGHLIGHT_WIDTH, rimWidth, 1f..4f, 2, greyed(prefs, Prefs.KEY_GLASS_RIM_WIDTH)) { "${it.toInt()}" }
            glassSlider(Setting.EDGES_HIGHLIGHT_ANGLE, rimAngle, 0f..360f, 71, greyed(prefs, Prefs.KEY_GLASS_RIM_ANGLE)) { "${it.toInt()}°" }
            glassSlider(Setting.EDGES_BEVEL_WIDTH, bevel, 5f..40f, 34, greyed(prefs, Prefs.KEY_GLASS_BEVEL)) { "${it.toInt()}%" }
            glassSlider(Setting.EDGES_EDGE_SHADOW, edgeShadow, 0f..30f, 29, greyed(prefs, Prefs.KEY_GLASS_EDGE_SHADOW)) { offOr(it, "%") }
        }
        note("greyed") { if (prefs.glassIosStyle) NoteRow(GreyedNote) }
    }
}

// ── Effects and Advanced ──

@Composable
fun GlassEffectsPage() {
    val prefs = LocalPageHost.current.prefs
    val navDroplet = rememberPref({ prefs.glassNavDroplet }, { prefs.glassNavDroplet = it })
    val popupMorph = rememberPref({ prefs.glassPopupMorph }, { prefs.glassPopupMorph = it })
    val assemble = rememberPref({ prefs.glassAssemble }, { prefs.glassAssemble = it })
    val merge = rememberPref({ prefs.glassBubbleMerge }, { prefs.glassBubbleMerge = it })
    val shapedBubbles = rememberPref({ prefs.glassShapedBubbles }, { prefs.glassShapedBubbles = it })
    val rowOptics = rememberPref({ prefs.glassRowOptics }, { prefs.glassRowOptics = it })
    val smallOptics = rememberPref({ prefs.glassSmallOptics }, { prefs.glassSmallOptics = it })
    val mediaViewer = rememberPref({ prefs.glassMediaViewer }, { prefs.glassMediaViewer = it })
    TonalPage(Screen.GlassEffects) {
        group {
            glassSwitch(Setting.EFFECTS_TAB_PILL_FLOWS, navDroplet)
            glassSwitch(Setting.EFFECTS_MENUS_GROW, popupMorph)
            glassSwitch(Setting.EFFECTS_SURFACES_ASSEMBLE, assemble)
            glassSwitch(Setting.EFFECTS_MERGE_GROUPED_MESSAGES, merge)
            glassSwitch(Setting.EFFECTS_GLASS_FILLS_SHAPED_BUBBLES, shapedBubbles)
            glassSwitch(Setting.EFFECTS_OPTICS_SELECTED_CHAT, rowOptics, greyed(prefs, Prefs.KEY_GLASS_ROW_OPTICS))
            glassSwitch(Setting.EFFECTS_OPTICS_SMALL_CONTROLS, smallOptics, greyed(prefs, Prefs.KEY_GLASS_SMALL_OPTICS))
            glassSwitch(Setting.EFFECTS_GLASS_ON_PHOTO_VIEWER, mediaViewer)
        }
        note("greyed") { if (prefs.glassIosStyle) NoteRow(GreyedNote) }
    }
}

@Composable
fun GlassAdvancedPage() {
    val prefs = LocalPageHost.current.prefs
    val linearCopy = rememberPref({ prefs.glassLinearCopy }, { prefs.glassLinearCopy = it })
    val oneBlur = rememberPref({ prefs.glassOneBlur }, { prefs.glassOneBlur = it })
    val stillSkipsScroll = rememberPref({ prefs.glassStillSkipsScroll }, { prefs.glassStillSkipsScroll = it })
    TonalPage(Screen.GlassAdvanced) {
        group {
            glassSwitch(Setting.ADVANCED_BLUR_IN_LINEAR_LIGHT, linearCopy)
            glassSwitch(Setting.ADVANCED_ONE_BLUR, oneBlur)
            glassSwitch(Setting.ADVANCED_STILL_GLASS_SKIPS, stillSkipsScroll)
        }
    }
}

// ── The tiles these pages share ──

/** One slider tile over a pref mirror; the value is read inside the tile, so a step recomposes that tile and not the page. */
private fun GroupScope.glassSlider(
    setting: Setting,
    value: PrefValue<Int>,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    greyed: Boolean = false,
    valueLabel: (Float) -> String,
) {
    // roundToInt, never toInt (snap lands under the tick, truncation stalls the handle); valueLabel's toInt is exact.
    sliderRow(
        setting, value = { value.value.toFloat() }, onValueChange = { value.set(it.roundToInt()) }, range = range, steps = steps,
        valueLabel = valueLabel, enabled = { !greyed },
    )
}

private fun GroupScope.glassSwitch(setting: Setting, value: PrefValue<Boolean>, greyed: Boolean = false) {
    switchRow(setting, checked = { value.value }, onCheckedChange = { value.set(it) }, enabled = { !greyed })
}

private fun offOr(v: Float, unit: String) = if (v.toInt() == 0) "Off" else "${v.toInt()}$unit"
