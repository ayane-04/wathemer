// Debug only: the Liquid Glass, Extras, Themes, Store and Updates pages and the font picker held against shots 25 to 37 and 42, and the states those shots do not show.
package com.wathemer.app.settings.previews

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import com.wathemer.app.R
import com.wathemer.app.settings.components.ConfirmDialog
import com.wathemer.app.settings.components.NoticeDialog
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.pages.ActionsDialogContent
import com.wathemer.app.settings.pages.ExtrasEffectsPage
import com.wathemer.app.settings.pages.ExtrasFontsPage
import com.wathemer.app.settings.pages.ExtrasIconsPage
import com.wathemer.app.settings.pages.ExtrasPage
import com.wathemer.app.settings.pages.ExtrasWaePage
import com.wathemer.app.settings.pages.FontPickerContent
import com.wathemer.app.settings.pages.FontPickerRoute
import com.wathemer.app.settings.pages.GlassAdvancedPage
import com.wathemer.app.settings.pages.GlassEdgesPage
import com.wathemer.app.settings.pages.GlassEffectsPage
import com.wathemer.app.settings.pages.GlassSurfacePage
import com.wathemer.app.settings.pages.LiquidGlassPage
import com.wathemer.app.settings.pages.LocalStoreSource
import com.wathemer.app.settings.pages.NameDialogContent
import com.wathemer.app.settings.pages.StoreContent
import com.wathemer.app.settings.pages.ThemesContent
import com.wathemer.app.settings.pages.UpdatesContent
import com.wathemer.app.settings.pages.UpdatesPage
import com.wathemer.app.settings.pages.applyBody
import com.wathemer.app.settings.prefs.FontLibrary
import com.wathemer.app.settings.prefs.ThemeDoc
import com.wathemer.app.settings.prefs.ThemeLibrary
import com.wathemer.app.settings.prefs.ThemeStoreRef
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDialog
import com.wathemer.app.settings.tonal.TonalDialogSurface
import com.wathemer.app.store.StoreIndex
import com.wathemer.app.store.StoreSession
import com.wathemer.app.store.StoreTheme
import com.wathemer.app.update.Release

private val GlassStack = listOf(Screen.CategoryList, Screen.LiquidGlass)

// ── Liquid Glass and its four pages, with no card above the rows as decided ──

@Preview(name = "25 glass", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot25_Glass() = PreviewHost(GlassStack) { LiquidGlassPage() }

@Preview(name = "26 surface", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot26_Surface() = PreviewHost(GlassStack + Screen.GlassSurface) { GlassSurfacePage() }

@Preview(name = "27 edges", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot27_Edges() = PreviewHost(GlassStack + Screen.GlassEdges) { GlassEdgesPage() }

@Preview(name = "28 effects", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot28_Effects() = PreviewHost(GlassStack + Screen.GlassEffects) { GlassEffectsPage() }

@Preview(name = "29 advanced", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot29_Advanced() = PreviewHost(GlassStack + Screen.GlassAdvanced) { GlassAdvancedPage() }

// ── States no shot shows ──

private const val TALL = "spec:width=412dp,height=1400dp,dpi=320"
private const val SHORT = "spec:width=360dp,height=640dp,dpi=320"

// The main switch off with a wallpaper ready: everything under the bar dims to the page's dimmed alpha and stays live.
@Preview(name = "00 glass off", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_GlassOff() = PreviewHost(GlassStack) {
    val host = LocalPageHost.current
    remember { host.prefs.glassEnabled = false }
    LiquidGlassPage()
}

// The same state reached as a finger reaches it: the bar tapped off through the semantics tree, and the page dims where it stands.
@Preview(name = "00 glass toggled off", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_GlassToggledOff() = PreviewHost(GlassStack) {
    TapSwitch("Enable")
    LiquidGlassPage()
}

// No wallpaper: glass is off and the bar says why.
@Preview(name = "00 glass needs wallpaper", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_GlassNeedsWallpaper() = PreviewHost(GlassStack) {
    val host = LocalPageHost.current
    remember {
        host.prefs.wallpaperEnabled = false
        host.prefs.glassEnabled = false
    }
    LiquidGlassPage()
}

// A wallpaper that went missing while glass was on: the bar reads on and still says what it needs.
@Preview(name = "00 glass needs wallpaper on", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_GlassNeedsWallpaperOn() = PreviewHost(GlassStack) {
    val host = LocalPageHost.current
    remember { host.prefs.wallpaperEnabled = false }
    LiquidGlassPage()
}

// iOS style off: the note leaves the tile and the rows close up.
@Preview(name = "00 glass ios off", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_GlassIosOff() = PreviewHost(GlassStack) {
    val host = LocalPageHost.current
    remember { host.prefs.glassIosStyle = false }
    LiquidGlassPage()
}

// Immersive Navbar on beside the iOS note: the tallest the page gets.
@Preview(name = "00 glass immersive on", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_GlassImmersiveOn() = PreviewHost(GlassStack) {
    val host = LocalPageHost.current
    remember { host.prefs.glassImmersiveNav = true }
    LiquidGlassPage()
}

@Preview(name = "00 glass large font", widthDp = 412, heightDp = 1400, fontScale = 2f, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_GlassLargeFont() = PreviewHost(GlassStack) { LiquidGlassPage() }

// A short phone: the page scrolls and the bar keeps its place.
@Preview(name = "00 glass short", widthDp = 360, heightDp = 640, device = SHORT, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_GlassShort() = PreviewHost(GlassStack) { LiquidGlassPage() }

// Every Off label at once: the sliders at the value that means off, and the switch off.
@Preview(name = "00 surface off", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_SurfaceOff() = PreviewHost(GlassStack + Screen.GlassSurface) {
    val host = LocalPageHost.current
    remember {
        host.prefs.glassHuedTint = false
        host.prefs.glassBrightCap = 0
        host.prefs.glassSaturation = 100
        host.prefs.glassGamma = 100
        host.prefs.glassGlow = 0
    }
    GlassSurfacePage()
}

// Every slider at the top of its range, but Backdrop contrast, whose top reads Off.
@Preview(name = "00 surface max", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_SurfaceMax() = PreviewHost(GlassStack + Screen.GlassSurface) {
    val host = LocalPageHost.current
    remember {
        host.prefs.glassBlur = 40
        host.prefs.glassTint = 80
        host.prefs.glassBrightCap = 100
        host.prefs.glassRadius = 40
        host.prefs.glassSaturation = 200
        host.prefs.glassGamma = 99
        host.prefs.glassGlow = 100
    }
    GlassSurfacePage()
}

// Every slider at the bottom of its range, so the first label of each shows.
@Preview(name = "00 surface min", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_SurfaceMin() = PreviewHost(GlassStack + Screen.GlassSurface) {
    val host = LocalPageHost.current
    remember {
        host.prefs.glassBlur = 4
        host.prefs.glassTint = 0
        host.prefs.glassBrightCap = 0
        host.prefs.glassRadius = 0
        host.prefs.glassSaturation = 100
        host.prefs.glassGamma = 30
        host.prefs.glassGlow = 0
    }
    GlassSurfacePage()
}

@Preview(name = "00 surface large font", widthDp = 412, heightDp = 1400, fontScale = 2f, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_SurfaceLargeFont() = PreviewHost(GlassStack + Screen.GlassSurface) { GlassSurfacePage() }

// A short phone: the page scrolls, the bar keeps its place and the last tile can be reached.
@Preview(name = "00 surface short", widthDp = 360, heightDp = 640, device = SHORT, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_SurfaceShort() = PreviewHost(GlassStack + Screen.GlassSurface) { GlassSurfacePage() }

@Preview(name = "00 edges off", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EdgesOff() = PreviewHost(GlassStack + Screen.GlassEdges) {
    val host = LocalPageHost.current
    remember {
        host.prefs.glassDisplace = 0
        host.prefs.glassEdgeClarity = 0
        host.prefs.glassLiveClarity = true
        host.prefs.glassRim = 0
        host.prefs.glassEdgeShadow = 0
    }
    GlassEdgesPage()
}

@Preview(name = "00 edges max", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EdgesMax() = PreviewHost(GlassStack + Screen.GlassEdges) {
    val host = LocalPageHost.current
    remember {
        host.prefs.glassDisplace = 60
        host.prefs.glassEdgeClarity = 100
        host.prefs.glassRim = 100
        host.prefs.glassRimWidth = 4
        host.prefs.glassRimAngle = 360
        host.prefs.glassBevel = 40
        host.prefs.glassEdgeShadow = 30
    }
    GlassEdgesPage()
}

@Preview(name = "00 edges min", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EdgesMin() = PreviewHost(GlassStack + Screen.GlassEdges) {
    val host = LocalPageHost.current
    remember {
        host.prefs.glassRimWidth = 1
        host.prefs.glassRimAngle = 0
        host.prefs.glassBevel = 5
    }
    GlassEdgesPage()
}

@Preview(name = "00 edges large font", widthDp = 412, heightDp = 1400, fontScale = 2f, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EdgesLargeFont() = PreviewHost(GlassStack + Screen.GlassEdges) { GlassEdgesPage() }

@Preview(name = "00 effects off", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EffectsOff() = PreviewHost(GlassStack + Screen.GlassEffects) {
    val host = LocalPageHost.current
    remember {
        host.prefs.glassNavDroplet = false
        host.prefs.glassPopupMorph = false
        host.prefs.glassAssemble = false
        host.prefs.glassBubbleMerge = false
        host.prefs.glassShapedBubbles = false
        host.prefs.glassRowOptics = false
        host.prefs.glassSmallOptics = false
        host.prefs.glassMediaViewer = false
    }
    GlassEffectsPage()
}

// Alternate switches on and off, so a tile that follows the wrong pref shows.
@Preview(name = "00 effects mixed", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EffectsMixed() = PreviewHost(GlassStack + Screen.GlassEffects) {
    val host = LocalPageHost.current
    remember {
        host.prefs.glassPopupMorph = false
        host.prefs.glassBubbleMerge = false
        host.prefs.glassRowOptics = false
        host.prefs.glassMediaViewer = false
    }
    GlassEffectsPage()
}

@Preview(name = "00 effects large font", widthDp = 412, heightDp = 1400, fontScale = 2f, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_EffectsLargeFont() = PreviewHost(GlassStack + Screen.GlassEffects) { GlassEffectsPage() }

@Preview(name = "00 advanced off", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_AdvancedOff() = PreviewHost(GlassStack + Screen.GlassAdvanced) {
    val host = LocalPageHost.current
    remember {
        host.prefs.glassLinearCopy = false
        host.prefs.glassOneBlur = false
        host.prefs.glassStillSkipsScroll = false
    }
    GlassAdvancedPage()
}

@Preview(name = "00 advanced large font", widthDp = 412, heightDp = 1400, fontScale = 2f, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_AdvancedLargeFont() = PreviewHost(GlassStack + Screen.GlassAdvanced) { GlassAdvancedPage() }

// ── Extras and its pages, as the fixture leaves them ──

private val ExtrasStack = listOf(Screen.CategoryList, Screen.Extras)
private val FontStack = ExtrasStack + Screen.ExtrasFonts + Screen.FontPicker

@Preview(name = "30 extras", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot30_Extras() = PreviewHost(ExtrasStack) { ExtrasPage() }

@Preview(name = "31 fonts", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot31_Fonts() = PreviewHost(ExtrasStack + Screen.ExtrasFonts) { ExtrasFontsPage() }

@Preview(name = "32 icons", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot32_Icons() = PreviewHost(ExtrasStack + Screen.ExtrasIcons) { ExtrasIconsPage() }

@Preview(name = "33 fx", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot33_Fx() = PreviewHost(ExtrasStack + Screen.ExtrasEffects) { ExtrasEffectsPage() }

@Preview(name = "34 wae", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot34_Wae() = PreviewHost(ExtrasStack + Screen.ExtrasWae) { ExtrasWaePage() }

// The route over an empty library: the renderer has no private folder, so the library reads as empty, which is the shot's state.
@Preview(name = "42 font picker", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot42_FontPicker() = PreviewHost(FontStack) { FontPickerRoute() }

// ── States no shot shows: Extras and Fonts ──

// Stock typeface: the Fonts row and the Typeface row say System default.
@Preview(name = "00 extras stock", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ExtrasStock() = PreviewHost(ExtrasStack) {
    val host = LocalPageHost.current
    remember { host.prefs.customFont = "" }
    ExtrasPage()
}

// An imported font selected: the rows name it by the family name stored with it.
@Preview(name = "00 extras user font", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ExtrasUserFont() = PreviewHost(ExtrasStack) {
    val host = LocalPageHost.current
    remember {
        host.prefs.customFont = "user"
        host.prefs.fontUserName = "Bordeaux Sans"
    }
    ExtrasPage()
}

// An imported font with no stored name: the fallback label.
@Preview(name = "00 extras user nameless", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ExtrasUserNameless() = PreviewHost(ExtrasStack) {
    val host = LocalPageHost.current
    remember { host.prefs.customFont = "user" }
    ExtrasPage()
}

// A family name as long as the font file allows: the state keeps to its share of the row and the title stays whole.
@Preview(name = "00 extras long font", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ExtrasLongFont() = PreviewHost(ExtrasStack) {
    val host = LocalPageHost.current
    remember {
        host.prefs.customFont = "user"
        host.prefs.fontUserName = LongName
    }
    ExtrasPage()
}

@Preview(name = "00 extras large font", widthDp = 412, heightDp = 1400, fontScale = 2f, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ExtrasLargeFont() = PreviewHost(ExtrasStack) { ExtrasPage() }

@Preview(name = "00 fonts stock", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_FontsStock() = PreviewHost(ExtrasStack + Screen.ExtrasFonts) {
    val host = LocalPageHost.current
    remember { host.prefs.customFont = "" }
    ExtrasFontsPage()
}

// Monospace on, beside the bundled face whose label carries brackets.
@Preview(name = "00 fonts mono on", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_FontsMonoOn() = PreviewHost(ExtrasStack + Screen.ExtrasFonts) {
    val host = LocalPageHost.current
    remember {
        host.prefs.customFont = "lora"
        host.prefs.fontMapMonospace = true
    }
    ExtrasFontsPage()
}

@Preview(name = "00 fonts long font", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_FontsLongFont() = PreviewHost(ExtrasStack + Screen.ExtrasFonts) {
    val host = LocalPageHost.current
    remember {
        host.prefs.customFont = "user"
        host.prefs.fontUserName = LongName
    }
    ExtrasFontsPage()
}

@Preview(name = "00 fonts large font", widthDp = 412, heightDp = 1400, fontScale = 2f, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_FontsLargeFont() = PreviewHost(ExtrasStack + Screen.ExtrasFonts) { ExtrasFontsPage() }

@Preview(name = "00 icons off", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_IconsOff() = PreviewHost(ExtrasStack + Screen.ExtrasIcons) {
    val host = LocalPageHost.current
    remember { host.prefs.iosIconPack = false }
    ExtrasIconsPage()
}

@Preview(name = "00 fx on", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_FxOn() = PreviewHost(ExtrasStack + Screen.ExtrasEffects) {
    val host = LocalPageHost.current
    remember { host.prefs.effectSnow = true }
    ExtrasEffectsPage()
}

@Preview(name = "00 wae off", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_WaeOff() = PreviewHost(ExtrasStack + Screen.ExtrasWae) {
    val host = LocalPageHost.current
    remember { host.prefs.waeCompat = false }
    ExtrasWaePage()
}

// ── States no shot shows: the font picker ──

private const val LongName = "A Typeface Family Name As Long As The Name Table Allows It To Be"

// Faces stand in for imported files, which the renderer cannot read.
private val SampleFonts = listOf(
    FontLibrary.Entry("1.font", "Bordeaux Sans", 1),
    FontLibrary.Entry("2.font", "Quiet Serif", 2),
)

private fun sampleFamily(entry: FontLibrary.Entry): FontFamily? = when (entry.stamp) {
    1 -> FontFamily(Font(R.font.poppins_regular))
    2 -> FontFamily(Font(R.font.lora_regular))
    else -> null
}

@Composable
private fun FontPickerSample(
    fontChoice: String = "inter",
    fontUserFile: String = "",
    library: List<FontLibrary.Entry> = SampleFonts,
    initialQuery: String = "",
) {
    FontPickerContent(
        fontChoice = fontChoice,
        fontUserFile = fontUserFile,
        library = library,
        familyOf = { sampleFamily(it) },
        onPick = { _, _ -> },
        onAdd = {},
        onRemove = {},
        initialQuery = initialQuery,
    )
}

// Stock selected: the first radio is the one filled.
@Preview(name = "00 font picker stock", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_FontPickerStock() = PreviewHost(FontStack) {
    val host = LocalPageHost.current
    remember { host.prefs.customFont = "" }
    FontPickerRoute()
}

// Two imported fonts, the second selected, each in a face of its own and with its remove button.
@Preview(name = "00 font picker user", widthDp = 412, heightDp = 1400, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_FontPickerUser() = PreviewHost(FontStack) { FontPickerSample("user", "2.font") }

// A stored choice of "user" whose file is gone from the library: nothing is selected and nothing breaks.
@Preview(name = "00 font picker user gone", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_FontPickerUserGone() = PreviewHost(FontStack) { FontPickerSample("user", "9.font", emptyList()) }

@Preview(name = "00 font picker filter none", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_FontPickerFilterNone() = PreviewHost(FontStack) { FontPickerSample(initialQuery = "zzz") }

// Case is ignored and the ends are trimmed: both bundled serif faces match, the sample's own text does not.
@Preview(name = "00 font picker filter serif", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_FontPickerFilterSerif() = PreviewHost(FontStack) { FontPickerSample(initialQuery = "  SERIF ") }

@Preview(name = "00 font picker filter user", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_FontPickerFilterUser() = PreviewHost(FontStack) { FontPickerSample("user", "1.font", initialQuery = "bordeaux") }

@Preview(name = "00 font picker filter stock", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_FontPickerFilterStock() = PreviewHost(FontStack) { FontPickerSample("", initialQuery = "sys") }

// The sample line is not searched: "quick" matches no font.
@Preview(name = "00 font picker filter sample", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_FontPickerFilterSample() = PreviewHost(FontStack) { FontPickerSample(initialQuery = "quick") }

// Seven imported fonts, one with the longest name a font file can give: the group keeps its shapes and the name wraps inside its row.
@Preview(name = "00 font picker many", widthDp = 412, heightDp = 2000, device = "spec:width=412dp,height=2000dp,dpi=320", showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_FontPickerMany() = PreviewHost(FontStack) {
    val many = (1..7).map { FontLibrary.Entry("$it.font", if (it == 4) LongName else "Imported $it", it) }
    FontPickerSample("user", "3.font", many)
}

@Preview(name = "00 font picker large font", widthDp = 412, heightDp = 1800, fontScale = 2f, device = "spec:width=412dp,height=1800dp,dpi=320", showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_FontPickerLargeFont() = PreviewHost(FontStack) { FontPickerSample("user", "1.font") }

// A short phone: the page scrolls and the bar keeps its place.
@Preview(name = "00 font picker short", widthDp = 360, heightDp = 640, device = SHORT, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_FontPickerShort() = PreviewHost(FontStack) { FontPickerSample("user", "2.font") }

// The remove button tapped through the semantics tree: the confirm opens in its own window over the page.
@Preview(name = "00 font picker remove", widthDp = 412, heightDp = 1400, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_FontPickerRemove() = PreviewHost(FontStack) {
    TapDescribed("Remove Quiet Serif")
    FontPickerSample("user", "2.font")
}

/** Taps the control whose content description is [description] once the page has composed, through the semantics tree. */
@OptIn(InternalComposeUiApi::class)
@Composable
private fun TapDescribed(description: String) {
    val view = LocalView.current
    LaunchedEffect(Unit) {
        withFrameNanos { }
        val root = (view as? RootForTest)?.semanticsOwner?.rootSemanticsNode ?: return@LaunchedEffect
        fun SemanticsNode.find(): SemanticsNode? {
            if (config.getOrNull(SemanticsProperties.ContentDescription)?.contains(description) == true &&
                config.getOrNull(SemanticsActions.OnClick) != null
            ) {
                return this
            }
            return children.firstNotNullOfOrNull { it.find() }
        }
        root.find()?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
    }
}

/** Taps the switch with [label] once the page has composed, through the semantics tree, so a preview can show the state a tap leads to. */
@OptIn(InternalComposeUiApi::class)
@Composable
private fun TapSwitch(label: String) {
    val view = LocalView.current
    LaunchedEffect(Unit) {
        withFrameNanos { }
        val root = (view as? RootForTest)?.semanticsOwner?.rootSemanticsNode ?: return@LaunchedEffect
        fun SemanticsNode.find(): SemanticsNode? {
            val texts = config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
            if (config.getOrNull(SemanticsProperties.Role) == Role.Switch && label in texts) return this
            return children.firstNotNullOfOrNull { it.find() }
        }
        root.find()?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
    }
}

// ── Saved themes, the Theme store and Updates ──

private val ThemesStack = listOf(Screen.CategoryList, Screen.Themes)
private val StoreStack = listOf(Screen.CategoryList, Screen.ThemeStore)
private val UpdatesStack = listOf(Screen.CategoryList, Screen.Updates)

@Composable
private fun ThemesSample(
    slots: List<ThemeLibrary.Slot> = SampleSlots,
    undo: ThemeDoc? = SampleUndo,
    busy: Boolean = false,
    newer: (ThemeLibrary.Slot) -> Boolean = { false },
) {
    ThemesContent(slots, undo, busy, newer, onSave = {}, onOpenFile = {}, onUndo = {}, onOpenSlot = {})
}

@Composable
private fun StoreSample(
    view: StoreSession.View = sampleView(),
    index: StoreIndex? = view.loaded?.index,
    theme: StoreTheme? = null,
    category: String? = null,
    saved: Map<String, ThemeLibrary.Slot> = emptyMap(),
    downloads: Map<String, StoreSession.Download> = emptyMap(),
    source: SampleStoreSource = remember { SampleStoreSource() },
) {
    CompositionLocalProvider(LocalStoreSource provides source) {
        StoreContent(
            view = view,
            index = index,
            theme = theme,
            category = category,
            onCategory = {},
            saved = saved,
            downloads = downloads,
            onOpen = {},
            onBack = {},
            onRefresh = {},
            onGet = {},
            onApply = {},
            onCancel = {},
        )
    }
}

@Preview(name = "35 themes", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot35_Themes() = PreviewHost(ThemesStack) { ThemesSample() }

// The list over three themes, as the fixture's catalogue gives them, with every picture drawn on the spot.
@Preview(name = "36 store", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot36_Store() = PreviewHost(StoreStack) { StoreSample(sampleView(sampleIndex(MockupThemes))) }

// The route over the fixture's prefs: the cached release is this build's own, so the row reads Up to date and no check is asked for.
@Preview(name = "37 updates", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot37_Updates() = PreviewHost(UpdatesStack) { UpdatesPage() }

private val MockupThemes = SampleStoreThemes.map { it.copy(category = "colours") }

// ── States no shot shows: Saved themes ──

@Preview(name = "00 themes empty", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ThemesEmpty() = PreviewHost(ThemesStack) { ThemesSample(slots = emptyList(), undo = null) }

// Nothing saved but a copy to go back to: the undo row stands in the first group above the note.
@Preview(name = "00 themes empty undo", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ThemesEmptyUndo() = PreviewHost(ThemesStack) { ThemesSample(slots = emptyList()) }

// A file action is running and nothing is saved: the note says so.
@Preview(name = "00 themes busy", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ThemesBusy() = PreviewHost(ThemesStack) { ThemesSample(slots = emptyList(), undo = null, busy = true) }

// The same action with themes saved: the note is only for the empty list, so the page does not change.
@Preview(name = "00 themes busy full", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ThemesBusyFull() = PreviewHost(ThemesStack) { ThemesSample(busy = true) }

// Every line a saved theme can carry under its name: from the store, an update waiting, wallpaper, stock colours, one colour, no date.
@Preview(name = "00 themes lines", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ThemesLines() = PreviewHost(ThemesStack) { ThemesSample(slots = SampleLineSlots, undo = null, newer = { it.doc.store?.id == "sakura" }) }

// The longest name the format keeps, with the longest line: the row wraps its summary to two lines and keeps the lead whole.
@Preview(name = "00 themes long name", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ThemesLongName() = PreviewHost(ThemesStack) {
    val doc = sampleDoc(LongThemeName, 0xFFB0303A.toInt(), 0xFF0C0607.toInt(), 0xFFF4E6E6.toInt(), colours = 11, wallpaper = true, store = ThemeStoreRef("x", 1))
    ThemesSample(slots = listOf(sampleSlot(1, doc)), undo = null, newer = { true })
}

@Preview(name = "00 themes many", widthDp = 412, heightDp = 1800, device = "spec:width=412dp,height=1800dp,dpi=320", showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ThemesMany() = PreviewHost(ThemesStack) {
    val many = (1..14).map { i -> sampleSlot(i, sampleDoc("Theme $i", 0xFFC95548.toInt() - i * 0x080000, 0xFF0A0A0A.toInt(), 0xFFFFFFFF.toInt(), colours = 3 + i % 8)) }
    ThemesSample(slots = many)
}

@Preview(name = "00 themes large font", widthDp = 412, heightDp = 1400, fontScale = 2f, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ThemesLargeFont() = PreviewHost(ThemesStack) { ThemesSample() }

@Preview(name = "00 themes short", widthDp = 360, heightDp = 640, device = SHORT, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ThemesShort() = PreviewHost(ThemesStack) { ThemesSample() }

// ── States no shot shows: the dialogs of Saved themes, in their windows over the page ──

@Preview(name = "00 theme actions", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ThemeActions() = PreviewHost(ThemesStack) {
    ThemesSample()
    ActionsSample(SampleSlots[1])
}

// A stored theme the store has moved past: the line under the name says so.
@Preview(name = "00 theme actions update", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ThemeActionsUpdate() = PreviewHost(ThemesStack) {
    ThemesSample(slots = SampleLineSlots, undo = null)
    ActionsSample(SampleLineSlots[1], newer = true)
}

// A tall font on a short screen: the body scrolls and Close stays.
@Preview(name = "00 theme actions large font", widthDp = 360, heightDp = 640, fontScale = 2f, device = SHORT, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ThemeActionsLargeFont() = PreviewHost(ThemesStack) {
    ThemesSample()
    ActionsSample(SampleSlots[0])
}

@Preview(name = "00 theme name", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ThemeName() = PreviewHost(ThemesStack) {
    Box(Modifier.fillMaxSize()) {
        ThemesSample()
        NameSample("Name this theme", "", "Save")
    }
}

// Rename starts from the current name, and the ring marks the field the keyboard would be on.
@Preview(name = "00 theme rename", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ThemeRename() = PreviewHost(ThemesStack) {
    Box(Modifier.fillMaxSize()) {
        ThemesSample()
        NameSample("Rename", SampleSlots[1].doc.name, "Rename", looksFocused = true)
    }
}

// A long name in the field: it stays on one line and the text scrolls.
@Preview(name = "00 theme name long", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ThemeNameLong() = PreviewHost(ThemesStack) {
    Box(Modifier.fillMaxSize()) {
        ThemesSample()
        NameSample("Rename", "A theme name that is far too long for one line of the field", "Rename", looksFocused = true)
    }
}

@Preview(name = "00 theme name large font", widthDp = 360, heightDp = 640, fontScale = 2f, device = SHORT, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ThemeNameLargeFont() = PreviewHost(ThemesStack) {
    Box(Modifier.fillMaxSize()) {
        ThemesSample()
        NameSample("Name this theme", "Bordeaux", "Save", looksFocused = true)
    }
}

// The apply confirm for a file that carries the glass switch: the short body.
@Preview(name = "00 theme apply", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ThemeApply() = PreviewHost(ThemesStack) {
    ThemesSample()
    val doc = richDoc("Blood City")
    ConfirmDialog("Apply ${doc.name}?", applyBody(doc), "Apply", {}, {})
}

// The same confirm for a file from before themes carried the glass switch, with glass and a wallpaper: the long body.
@Preview(name = "00 theme apply older", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ThemeApplyOlder() = PreviewHost(ThemesStack) {
    ThemesSample()
    val rich = richDoc("Blood City")
    val doc = rich.copy(glass = rich.glass?.copy(enabled = null))
    ConfirmDialog("Apply ${doc.name}?", applyBody(doc), "Apply", {}, {})
}

@Preview(name = "00 theme send", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ThemeSend() = PreviewHost(ThemesStack) {
    ThemesSample()
    ConfirmDialog(
        "Send to the theme store?",
        "Choose Telegram, then the @wathemer_chat group. Only send themes you made or are allowed to share.",
        "Send", {}, {},
    )
}

@Preview(name = "00 theme delete", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ThemeDelete() = PreviewHost(ThemesStack) {
    ThemesSample()
    ConfirmDialog("Delete ${SampleSlots[2].doc.name}?", "", "Delete", {}, {})
}

@Preview(name = "00 theme undo", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ThemeUndo() = PreviewHost(ThemesStack) {
    ThemesSample()
    ConfirmDialog("Undo the last change?", "Goes back to before the last theme. Works once.", "Undo", {}, {})
}

@Preview(name = "00 theme notes", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_ThemeNotes() = PreviewHost(ThemesStack) {
    ThemesSample()
    NoticeDialog(listOf("Skipped 2 colour setting(s) this version doesn't have.", "Liquid Glass turned off: no wallpaper.")) {}
}

@Composable
private fun ActionsSample(slot: ThemeLibrary.Slot, newer: Boolean = false) {
    val context = LocalContext.current
    TonalDialog({}) { ActionsDialogContent(context, slot, newer, {}, {}, {}, {}, {}, {}, {}) }
}

// The content over a scrim, not in its window: a text field in a window takes the focus and raises the renderer's keyboard over the picture.
@Composable
private fun NameSample(title: String, initial: String, confirmLabel: String, looksFocused: Boolean = false) {
    Box(Modifier.fillMaxSize().background(TonalColors.Scrim), contentAlignment = Alignment.Center) {
        TonalDialogSurface { NameDialogContent(title, initial, confirmLabel, {}, {}, looksFocused) }
    }
}

// ── States no shot shows: the Theme store list ──

// The second category of the catalogue, with the one theme that is in it.
@Preview(name = "00 store glass", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreGlass() = PreviewHost(StoreStack) { StoreSample(category = "glass") }

private val StateThemes = listOf(
    sampleTheme("t-plain", "Plain", "WaThemer", "colours"),
    sampleTheme("t-marks", "Everything", "ayane-04", "colours", setOf("wallpaper", "font", "glass")),
    sampleTheme("t-saved", "Saved copy", "WaThemer", "colours", setOf("wallpaper")),
    sampleTheme("t-update", "Has an update", "WaThemer", "colours", version = 2),
    sampleTheme("t-run", "Downloading", "WaThemer", "colours"),
    sampleTheme("t-run0", "Size unknown", "WaThemer", "colours"),
    sampleTheme("t-newer", "Needs a newer WaThemer", "WaThemer", "colours", setOf("glass"), usable = false),
    sampleTheme("t-long", "A theme name as long as the store allows one to be", "An author with a long handle indeed", "colours", setOf("wallpaper", "font", "glass")),
)

private val StateSaved = mapOf(
    "t-saved" to savedCopy(StateThemes[2], 1, 11),
    "t-update" to savedCopy(StateThemes[3], 1, 12),
)

private val StateDownloads = mapOf(
    "t-run" to StoreSession.Download.Running(42L, 100L),
    "t-run0" to StoreSession.Download.Running(0L, 0L),
)

// Every tile line: nothing, the marks, Saved, Update, a percentage, Downloading with no size, and Needs a newer WaThemer; one long name.
@Preview(name = "00 store states", widthDp = 412, heightDp = 1900, device = "spec:width=412dp,height=1900dp,dpi=320", showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreStates() = PreviewHost(StoreStack) {
    StoreSample(sampleView(sampleIndex(StateThemes)), saved = StateSaved, downloads = StateDownloads)
}

@Preview(name = "00 store large font", widthDp = 412, heightDp = 1400, fontScale = 2f, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreLargeFont() = PreviewHost(StoreStack) { StoreSample(sampleView(sampleIndex(StateThemes)), saved = StateSaved, downloads = StateDownloads) }

@Preview(name = "00 store short", widthDp = 360, heightDp = 640, device = SHORT, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreShort() = PreviewHost(StoreStack) { StoreSample(sampleView(sampleIndex(MockupThemes))) }

// ── States no shot shows: what the store says about itself, one line each ──

private fun mockupView(status: StoreSession.Status, index: StoreIndex? = sampleIndex(MockupThemes)) = sampleView(index, status)

// The catalogue is signed for a newer app: no list, only the line.
@Preview(name = "00 store newer schema", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreNewerSchema() = PreviewHost(StoreStack) { StoreSample(mockupView(StoreSession.Status.NewerSchema), index = null) }

@Preview(name = "00 store not available", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreNotAvailable() = PreviewHost(StoreStack) { StoreSample(mockupView(StoreSession.Status.NotAvailable)) }

@Preview(name = "00 store busy", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreBusy() = PreviewHost(StoreStack) { StoreSample(mockupView(StoreSession.Status.Busy)) }

// Nothing cached: the line and no list.
@Preview(name = "00 store unreachable", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreUnreachable() = PreviewHost(StoreStack) { StoreSample(mockupView(StoreSession.Status.Unreachable, null)) }

// A cached list: the line names its day and the list stays.
@Preview(name = "00 store unreachable cached", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreUnreachableCached() = PreviewHost(StoreStack) { StoreSample(mockupView(StoreSession.Status.Unreachable)) }

@Preview(name = "00 store unverified", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreUnverified() = PreviewHost(StoreStack) { StoreSample(mockupView(StoreSession.Status.Unverified, null)) }

@Preview(name = "00 store unverified cached", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreUnverifiedCached() = PreviewHost(StoreStack) { StoreSample(mockupView(StoreSession.Status.Unverified)) }

// Opened with nothing cached yet: Loading, and no list.
@Preview(name = "00 store loading", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreLoading() = PreviewHost(StoreStack) { StoreSample(mockupView(StoreSession.Status.Idle, null)) }

@Preview(name = "00 store checking", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreChecking() = PreviewHost(StoreStack) { StoreSample(mockupView(StoreSession.Status.Checking, null)) }

// A list past its expiry: the line says when it was made.
@Preview(name = "00 store expired", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreExpired() = PreviewHost(StoreStack) {
    StoreSample(mockupView(StoreSession.Status.Idle, sampleIndex(MockupThemes, expires = "2020-01-01")))
}

// Past its expiry with a date that does not parse: the line falls back to a plain one.
@Preview(name = "00 store expired no date", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreExpiredNoDate() = PreviewHost(StoreStack) {
    StoreSample(mockupView(StoreSession.Status.Idle, sampleIndex(MockupThemes, expires = "2020-01-01", generated = "")))
}

@Preview(name = "00 store empty", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreEmpty() = PreviewHost(StoreStack) { StoreSample(mockupView(StoreSession.Status.Idle, sampleIndex(emptyList()))) }

// A category with no theme in it: the tabs stay and the line names the category.
@Preview(name = "00 store empty category", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreEmptyCategory() = PreviewHost(StoreStack) { StoreSample(mockupView(StoreSession.Status.Idle), category = "glass") }

// ── States no shot shows: one theme's page ──

private val PageTheme = sampleTheme("blood-city", "Blood City", "WaThemer", "colours", setOf("wallpaper", "font", "glass"), version = 2)

// The window's height is the screen height the page sizes its pictures from, so PageSample pins it to a phone's.
private const val PAGE_TALL = "spec:width=412dp,height=1500dp,dpi=320"

@Composable
private fun PageSample(
    theme: StoreTheme = PageTheme,
    saved: ThemeLibrary.Slot? = null,
    download: StoreSession.Download? = null,
    source: SampleStoreSource = remember { SampleStoreSource() },
    screenHeightDp: Int = 915,
) {
    val configuration = Configuration(LocalConfiguration.current).apply { this.screenHeightDp = screenHeightDp }
    CompositionLocalProvider(LocalConfiguration provides configuration) {
        StoreSample(
            view = sampleView(sampleIndex(listOf(theme))),
            theme = theme,
            saved = saved?.let { mapOf(theme.id to it) }.orEmpty(),
            downloads = download?.let { mapOf(theme.id to it) }.orEmpty(),
            source = source,
        )
    }
}

// Not saved: the screenshots with their dots, the contents (three chips and the rest behind one), the facts, Get and the preview card.
@Preview(name = "00 store page get", widthDp = 412, heightDp = 1500, device = PAGE_TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StorePageGet() = PreviewHost(StoreStack) { PageSample() }

// The Chat tab of the preview card, tapped as a finger taps it.
@Preview(name = "00 store page chat", widthDp = 412, heightDp = 1500, device = PAGE_TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StorePageChat() = PreviewHost(StoreStack) {
    TapText("Chat")
    PageSample()
}

// The "+5 more" chip tapped: every item shows and the chip is gone.
@Preview(name = "00 store page chips", widthDp = 412, heightDp = 1500, device = PAGE_TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StorePageChips() = PreviewHost(StoreStack) {
    TapText("+5 more")
    PageSample()
}

// An older copy is saved: Update, and the version held.
@Preview(name = "00 store page update", widthDp = 412, heightDp = 1500, device = PAGE_TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StorePageUpdate() = PreviewHost(StoreStack) { PageSample(saved = savedCopy(PageTheme, 1)) }

// The current copy is saved: Apply.
@Preview(name = "00 store page apply", widthDp = 412, heightDp = 1500, device = PAGE_TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StorePageApply() = PreviewHost(StoreStack) { PageSample(saved = savedCopy(PageTheme, 2)) }

// A download running: the bar, the percentage and Cancel in place of the action.
@Preview(name = "00 store page running", widthDp = 412, heightDp = 1500, device = PAGE_TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StorePageRunning() = PreviewHost(StoreStack) { PageSample(download = StoreSession.Download.Running(42L, 100L)) }

// A theme this build cannot read: the line and no button.
@Preview(name = "00 store page not usable", widthDp = 412, heightDp = 1500, device = PAGE_TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StorePageNotUsable() = PreviewHost(StoreStack) { PageSample(theme = PageTheme.copy(usable = false)) }

// No screenshots, no description and no header: the thumbnail is the one page, there are no dots, and the chips are the catalogue's marks.
@Preview(name = "00 store page bare", widthDp = 412, heightDp = 1500, device = PAGE_TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StorePageBare() = PreviewHost(StoreStack) {
    PageSample(theme = sampleTheme("bare", "Bare", "WaThemer", "colours", setOf("font", "glass"), shots = 0, description = ""), source = SampleStoreSource { null })
}

// A header with colours alone: one chip, and no "+N more".
@Preview(name = "00 store page one chip", widthDp = 412, heightDp = 1500, device = PAGE_TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StorePageOneChip() = PreviewHost(StoreStack) { PageSample(source = SampleStoreSource { plainDoc(it.name) }) }

// The longest name a theme may have in the bar, and the longest author in the page.
@Preview(name = "00 store page long name", widthDp = 412, heightDp = 1500, device = PAGE_TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StorePageLongName() = PreviewHost(StoreStack) {
    PageSample(theme = sampleTheme("long", "A theme name as long as the store allows one to be", "An author with a long handle indeed", "colours", setOf("font")))
}

@Preview(name = "00 store page large font", widthDp = 412, heightDp = 2600, fontScale = 2f, device = "spec:width=412dp,height=2600dp,dpi=320", showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StorePageLargeFont() = PreviewHost(StoreStack) { PageSample() }

// A short phone: the page scrolls under its bar.
@Preview(name = "00 store page short", widthDp = 360, heightDp = 640, device = SHORT, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StorePageShort() = PreviewHost(StoreStack) { PageSample(screenHeightDp = 640) }

// ── States no shot shows: the store's dialogs, in their windows over its page ──

@Preview(name = "00 store apply", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreApply() = PreviewHost(StoreStack) {
    StoreSample(mockupView(StoreSession.Status.Idle))
    val doc = richDoc(PageTheme.name)
    ConfirmDialog("Apply ${doc.name}?", applyBody(doc), "Apply", {}, {})
}

@Preview(name = "00 store update", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreUpdate() = PreviewHost(StoreStack) {
    StoreSample(mockupView(StoreSession.Status.Idle))
    ConfirmDialog("Update ${PageTheme.name}?", "Replaces version 1.", "Update", {}, {})
}

@Preview(name = "00 store update no copy", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreUpdateNoCopy() = PreviewHost(StoreStack) {
    StoreSample(mockupView(StoreSession.Status.Idle))
    ConfirmDialog("Update ${PageTheme.name}?", "Replaces your saved copy.", "Update", {}, {})
}

/** Taps the control that shows [label] once the page has composed, through the semantics tree. */
@OptIn(InternalComposeUiApi::class)
@Composable
private fun TapText(label: String) {
    val view = LocalView.current
    LaunchedEffect(Unit) {
        fun SemanticsNode.find(): SemanticsNode? {
            val texts = config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
            if (label in texts && config.getOrNull(SemanticsActions.OnClick) != null) return this
            return children.firstNotNullOfOrNull { it.find() }
        }
        // One frame does not always have the control in the tree, so it looks again on each of the first few.
        repeat(4) {
            withFrameNanos { }
            val root = (view as? RootForTest)?.semanticsOwner?.rootSemanticsNode ?: return@LaunchedEffect
            val node = root.find()
            if (node != null) {
                node.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
                return@LaunchedEffect
            }
        }
    }
}

// ── States no shot shows: Updates ──

@Composable
private fun UpdatesSample(
    latest: Release? = null,
    checking: Boolean = false,
    downloading: Boolean = false,
    ready: Boolean = false,
    auto: Boolean = true,
) {
    UpdatesContent(
        latest = latest,
        checking = checking,
        downloading = { downloading },
        ready = { ready },
        auto = { auto },
        onAuto = {},
        onCheck = {},
        onInstall = {},
        onChannel = {},
        onChat = {},
    )
}

// A check running: the label says so and the line under it stays.
@Preview(name = "00 updates checking", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_UpdatesChecking() = PreviewHost(UpdatesStack) { UpdatesSample(latest = sampleRelease(version = "2.0.1-stable"), checking = true) }

// A newer release with notes: the label, the download row, the switch, What changed and the notes.
@Preview(name = "00 updates newer", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_UpdatesNewer() = PreviewHost(UpdatesStack) { UpdatesSample(latest = sampleRelease()) }

// The file is on the phone: Install.
@Preview(name = "00 updates ready", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_UpdatesReady() = PreviewHost(UpdatesStack) { UpdatesSample(latest = sampleRelease(), ready = true) }

// The copy is running: Downloading.
@Preview(name = "00 updates downloading", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_UpdatesDownloading() = PreviewHost(UpdatesStack) { UpdatesSample(latest = sampleRelease(), downloading = true) }

// A check running while a newer release is known: Checking wins over Version is out.
@Preview(name = "00 updates checking newer", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_UpdatesCheckingNewer() = PreviewHost(UpdatesStack) { UpdatesSample(latest = sampleRelease(), checking = true) }

// The file on the phone and a copy running at once: Install wins.
@Preview(name = "00 updates ready downloading", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_UpdatesReadyDownloading() = PreviewHost(UpdatesStack) { UpdatesSample(latest = sampleRelease(), ready = true, downloading = true) }

// A newer release with no notes: no What changed heading.
@Preview(name = "00 updates no notes", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_UpdatesNoNotes() = PreviewHost(UpdatesStack) { UpdatesSample(latest = sampleRelease(notes = "  \n ")) }

// Notes longer than the cap: the first 1500 characters and nothing after.
@Preview(name = "00 updates long notes", widthDp = 412, heightDp = 1400, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_UpdatesLongNotes() = PreviewHost(UpdatesStack) {
    val long = (1..60).joinToString(" ") { "Line $it of a long set of release notes." } + " END"
    UpdatesSample(latest = sampleRelease(notes = long))
}

// Notes of an older release than this build: the notes stay out of sight with the rest.
@Preview(name = "00 updates older", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_UpdatesOlder() = PreviewHost(UpdatesStack) { UpdatesSample(latest = sampleRelease(version = "1.9.0")) }

// Nothing cached yet: the label reads Up to date before any check.
@Preview(name = "00 updates none", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_UpdatesNone() = PreviewHost(UpdatesStack) { UpdatesSample(latest = null) }

@Preview(name = "00 updates auto off", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_UpdatesAutoOff() = PreviewHost(UpdatesStack) { UpdatesSample(latest = sampleRelease(version = "2.0.1-stable"), auto = false) }

// The route over prefs that hold a newer release: the cached release is read and the page opens on it.
@Preview(name = "00 updates route newer", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_UpdatesRouteNewer() = PreviewHost(UpdatesStack) {
    val prefs = LocalPageHost.current.prefs
    remember {
        prefs.updateVersion = "2.0.2"
        prefs.updateNotes = SampleNotes
        prefs.updateAsset = "WaThemer-2.0.2.apk"
        prefs.updateSize = 31_457_280
    }
    UpdatesPage()
}

@Preview(name = "00 updates large font", widthDp = 412, heightDp = 1400, fontScale = 2f, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_UpdatesLargeFont() = PreviewHost(UpdatesStack) { UpdatesSample(latest = sampleRelease()) }

@Preview(name = "00 updates short", widthDp = 360, heightDp = 640, device = SHORT, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_UpdatesShort() = PreviewHost(UpdatesStack) { UpdatesSample(latest = sampleRelease()) }
