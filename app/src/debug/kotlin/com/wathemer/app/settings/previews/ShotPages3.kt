// Debug only: the Liquid Glass, Extras, Themes, Store and Updates pages and the font picker held against shots 25 to 37 and 42, and the states those shots do not show.
package com.wathemer.app.settings.previews

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.wathemer.app.settings.pages.StoreHave
import com.wathemer.app.settings.pages.TAB_PACKS
import com.wathemer.app.settings.pages.TAB_WALLPAPERS
import com.wathemer.app.settings.pages.ThemesContent
import com.wathemer.app.settings.pages.UpdatesContent
import com.wathemer.app.settings.pages.UpdatesPage
import com.wathemer.app.settings.pages.applyBody
import com.wathemer.app.settings.pages.themeTab
import com.wathemer.app.settings.prefs.FontLibrary
import com.wathemer.app.settings.prefs.IconPackLibrary
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.prefs.ThemeDoc
import com.wathemer.app.settings.prefs.ThemeLibrary
import com.wathemer.app.settings.prefs.ThemeStoreRef
import com.wathemer.app.settings.preview.LocalPreviewWallpaper
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDialog
import com.wathemer.app.settings.tonal.TonalDialogSurface
import com.wathemer.app.store.StoreEmoji
import com.wathemer.app.store.StoreIndex
import com.wathemer.app.store.StoreItem
import com.wathemer.app.store.StorePack
import com.wathemer.app.store.StoreSession
import com.wathemer.app.store.StoreTheme
import com.wathemer.app.store.StoreWallpaper
import com.wathemer.app.update.Release
import com.wathemer.app.util.IconPacks
import java.io.File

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

// New Glass Style off: the Edges row stops fading and Tab order lists WhatsApp's own order.
@Preview(name = "00 glass ios off", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_GlassIosOff() = PreviewHost(GlassStack) {
    val host = LocalPageHost.current
    remember { host.prefs.glassIosStyle = false }
    LiquidGlassPage()
}

@Preview(name = "00 glass immersive on", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_GlassImmersiveOn() = PreviewHost(GlassStack) {
    val host = LocalPageHost.current
    remember { host.prefs.glassImmersiveNav = true }
    LiquidGlassPage()
}

// Cards behind lists off: Immersive Navbar, stored on, greys out, keeps its check and gets its note.
@Preview(name = "00 glass cards off", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_GlassCardsOff() = PreviewHost(GlassStack) {
    val host = LocalPageHost.current
    remember {
        host.prefs.glassTabCards = false
        host.prefs.glassImmersiveNav = true
    }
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

// Stock typeface: System default on the Fonts row here and on the Typeface row of the Fonts page.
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
    remember { host.prefs.iconPack = "" }
    ExtrasIconsPage()
}

@Preview(name = "00 icons chosen", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_IconsChosen() = PreviewHost(ExtrasStack + Screen.ExtrasIcons) {
    val host = LocalPageHost.current
    val base = LocalContext.current
    val context = remember { withImportedPack(base, host.prefs) }
    CompositionLocalProvider(LocalContext provides context) { ExtrasIconsPage() }
}

// A stand-in pack file has no picture, so Candy's cell shows its name.
private fun withImportedPack(base: Context, prefs: Prefs): Context {
    val root = File(System.getProperty("java.io.tmpdir"), "wt15/icons-${System.nanoTime()}")
    val context = RootContext(base, File(root, "files").also { it.mkdirs() }, File(root, "cache").also { it.mkdirs() })
    val entry = importedCopy(packOf("sample-candy"), 1)
    IconPackLibrary.fileOf(context, entry).apply {
        parentFile?.mkdirs()
        writeBytes(ByteArray(1))
    }
    prefs.iconPacks = IconPacks.serializeImported(listOf(entry))
    prefs.iconPack = entry.id
    return context
}

@Preview(name = "00 fx on", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_FxOn() = PreviewHost(ExtrasStack + Screen.ExtrasEffects) {
    val host = LocalPageHost.current
    remember { host.prefs.effectSnow = true; host.prefs.messageEffects = true; host.prefs.messageEffectsEveryTime = true }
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

// The tab, the see-all page and the open entry are held here as the route holds them, so a tap in a preview moves as it would on a phone.
@Composable
private fun StoreSample(
    view: StoreSession.View = sampleView(),
    index: StoreIndex? = view.loaded?.index,
    tab: String? = null,
    seeAll: String? = null,
    open: StoreItem? = null,
    have: StoreHave = SampleHave,
    downloads: Map<String, StoreSession.Download> = SampleDownloads,
    sortMenuOpen: Boolean = false,
    source: SampleStoreSource = remember { SampleStoreSource() },
) {
    var shownTab by remember { mutableStateOf(tab) }
    var shownSeeAll by remember { mutableStateOf(seeAll) }
    var shownOpen by remember { mutableStateOf(open) }
    // A wallpaper's page draws its Home and Chat over the seam, so the seam holds that wallpaper's own picture.
    val seam = (shownOpen as? StoreWallpaper)?.let { source.picture(it.preview ?: it.thumb) } ?: LocalPreviewWallpaper.current
    CompositionLocalProvider(LocalStoreSource provides source, LocalPreviewWallpaper provides seam) {
        StoreContent(
            view = view,
            index = index,
            tab = shownTab,
            onTab = { shownTab = it; shownSeeAll = null },
            seeAll = shownSeeAll,
            onSeeAll = { shownSeeAll = it },
            open = shownOpen,
            onOpen = { shownOpen = it },
            have = have,
            downloads = downloads,
            onBack = {
                when {
                    shownOpen != null -> shownOpen = null
                    else -> shownSeeAll = null
                }
            },
            onRefresh = {},
            onGet = {},
            onApply = {},
            onCancel = {},
            sortMenuOpen = sortMenuOpen,
        )
    }
}

@Preview(name = "35 themes", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot35_Themes() = PreviewHost(ThemesStack) { ThemesSample() }

// The Colours tab over the boards' catalogue, Star Atlas saved, with every picture drawn on the spot.
@Preview(name = "36 store", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot36_Store() = PreviewHost(StoreStack) { StoreSample() }

// The route over the fixture's prefs: the cached release is this build's own, so the row reads Up to date and no check is asked for.
@Preview(name = "37 updates", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot37_Updates() = PreviewHost(UpdatesStack) { UpdatesPage() }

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

// A very long name with the longest line: the row wraps its summary to two lines and keeps the lead whole.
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
    ConfirmDialog("Undo the last change?", "Goes back to before the last theme or wallpaper. Works once.", "Undo", {}, {})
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

// ── States no shot shows: the Theme store's tabs ──

// The longest name and author the catalogue keeps.
private const val LongStoreName = "Herbarium, pressed between two pages of an atlas"
private const val LongAuthor = "An author whose handle runs to the limit"

// A window tall enough for a whole page; PhoneHeight keeps what a page sizes from the screen at a phone's.
private const val PAGE_TALL = "spec:width=412dp,height=1500dp,dpi=320"

// A card in each state: behind the store, at 42%, saved, too new, and the longest name, then a plain one.
private val ColourStates = sampleIndex(
    SampleStoreThemes.map {
        when (it.id) {
            "phosphor" -> it.copy(version = 2)
            "riso" -> it.copy(usable = false)
            "herbarium" -> it.copy(name = LongStoreName)
            else -> it
        }
    },
)

private val ColourHave = StoreHave(themes = mapOf("phosphor" to savedCopy(themeOf("phosphor"), 1, 11), "star-atlas" to savedCopy(themeOf("star-atlas"), 1, 12)))

private val ColourDownloads = mapOf(themeOf("orchard").key to runningAt(themeOf("orchard"), 42))

@Composable
private fun ColourStatesSample() = StoreSample(sampleView(ColourStates), have = ColourHave, downloads = ColourDownloads)

@Preview(name = "00 store colours states", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreColoursStates() = PreviewHost(StoreStack) { ColourStatesSample() }

// The Sort menu open at first composition, the sort in force ticked.
@Preview(name = "00 store colours sort", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreColoursSort() = PreviewHost(StoreStack) { StoreSample(sortMenuOpen = true) }

@Preview(name = "00 store colours large font", widthDp = 412, heightDp = 1400, fontScale = 2f, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreColoursLargeFont() = PreviewHost(StoreStack) { PhoneHeight { ColourStatesSample() } }

@Preview(name = "00 store colours short", widthDp = 360, heightDp = 640, device = SHORT, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreColoursShort() = PreviewHost(StoreStack) { ColourStatesSample() }

// Ten themes: two rows of three, Obsidian saved, Molten at 42%, and Show 4 more under them.
@Preview(name = "00 store glass", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreGlass() = PreviewHost(StoreStack) { StoreSample(tab = themeTab("glass")) }

// Show 4 more tapped as a finger taps it: all ten, and nothing left to show.
@Preview(name = "00 store glass more", widthDp = 412, heightDp = 1500, device = PAGE_TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreGlassMore() = PreviewHost(StoreStack) {
    TapText("Show 4 more")
    PhoneHeight { StoreSample(tab = themeTab("glass")) }
}

@Preview(name = "00 store new glass", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreNewGlass() = PreviewHost(StoreStack) { StoreSample(tab = themeTab("newglass")) }

// A tab kept from before whose category has left the catalogue: the strip opens on its first tab.
@Preview(name = "00 store tab gone", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreTabGone() = PreviewHost(StoreStack) { StoreSample(tab = themeTab("gone")) }

// Four shelves, Neon first, each with See all.
@Preview(name = "00 store wallpapers", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreWallpapers() = PreviewHost(StoreStack) { StoreSample(tab = TAB_WALLPAPERS) }

// Every shelf in one window, sized as on a phone.
@Preview(name = "00 store wallpapers tall", widthDp = 412, heightDp = 1500, device = PAGE_TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreWallpapersTall() = PreviewHost(StoreStack) { PhoneHeight { StoreSample(tab = TAB_WALLPAPERS) } }

// Scrolled through the list's own scroll action to Anime, the third shelf, so Anime and Landscapes are in view.
@Preview(name = "00 store wallpapers scrolled", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreWallpapersScrolled() = PreviewHost(StoreStack) {
    ScrollList(2)
    StoreSample(tab = TAB_WALLPAPERS)
}

// A card in each state: on Neon saved, behind the store, at 42% and too new; on Paper a download with no size known.
private val WallpaperStates = sampleIndex(
    wallpapers = SampleWallpapers.map {
        when (it.id) {
            "gamma-burst" -> it.copy(version = 2)
            "obsidian" -> it.copy(usable = false)
            else -> it
        }
    },
)

private val WallpaperHave = StoreHave(wallpapers = mapOf("abyss" to 1, "gamma-burst" to 1))

private val WallpaperDownloads = mapOf(
    wallpaperOf("liquid-chrome").key to runningAt(wallpaperOf("liquid-chrome"), 42),
    wallpaperOf("herbarium").key to StoreSession.Download.Running(0L, 0L),
)

@Composable
private fun WallpaperStatesSample() = StoreSample(sampleView(WallpaperStates), tab = TAB_WALLPAPERS, have = WallpaperHave, downloads = WallpaperDownloads)

@Preview(name = "00 store wallpapers states", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreWallpapersStates() = PreviewHost(StoreStack) { WallpaperStatesSample() }

@Preview(name = "00 store wallpapers large font", widthDp = 412, heightDp = 1400, fontScale = 2f, device = TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreWallpapersLargeFont() = PreviewHost(StoreStack) { PhoneHeight { WallpaperStatesSample() } }

@Preview(name = "00 store wallpapers short", widthDp = 360, heightDp = 640, device = SHORT, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreWallpapersShort() = PreviewHost(StoreStack) { WallpaperStatesSample() }

// See all on Paper: its five on the sorted page, the bar named for the shelf.
@Preview(name = "00 store see all paper", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreSeeAllPaper() = PreviewHost(StoreStack) { StoreSample(tab = TAB_WALLPAPERS, seeAll = "paper") }

@Preview(name = "00 store see all paper sort", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreSeeAllPaperSort() = PreviewHost(StoreStack) { StoreSample(tab = TAB_WALLPAPERS, seeAll = "paper", sortMenuOpen = true) }

// As Explore opens it: In use names Default, then Line, Solid and Pixel.
@Preview(name = "00 store packs", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StorePacks() = PreviewHost(StoreStack) { StoreSample(tab = TAB_PACKS) }

// Candy chosen, so In use names it and so does its card; the others kept, behind the store, at 42% and too new.
private val PackStates = sampleIndex(
    packs = SamplePacks.map {
        when (it.id) {
            "sample-linecolour" -> it.copy(version = 2)
            "sample-pixel" -> it.copy(usable = false)
            else -> it
        }
    },
)

private val PackHave = StoreHave(
    packs = listOf(
        importedCopy(packOf("sample-candy"), 1, 21),
        importedCopy(packOf("sample-cleanlight"), 1, 22),
        importedCopy(packOf("sample-linecolour"), 1, 23),
    ).associateBy { it.id },
    packInUse = "sample-candy",
    packInUseName = "Candy",
)

private val PackDownloads = mapOf(packOf("sample-solid").key to runningAt(packOf("sample-solid"), 42))

@Preview(name = "00 store packs states", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StorePacksStates() = PreviewHost(StoreStack) {
    StoreSample(sampleView(PackStates), tab = TAB_PACKS, have = PackHave, downloads = PackDownloads)
}

// No pack chosen: In use reads Default.
@Preview(name = "00 store packs default", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StorePacksDefault() = PreviewHost(StoreStack) { StoreSample(tab = TAB_PACKS, have = StoreHave()) }

@Preview(name = "00 store see all line", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreSeeAllLine() = PreviewHost(StoreStack) { StoreSample(tab = TAB_PACKS, seeAll = "line") }

// ── States no shot shows: what the store says about itself, one line each ──

private fun statusView(status: StoreSession.Status, index: StoreIndex? = sampleIndex()) = sampleView(index, status)

// The catalogue is signed for a newer app: no list, only the line.
@Preview(name = "00 store newer schema", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreNewerSchema() = PreviewHost(StoreStack) { StoreSample(statusView(StoreSession.Status.NewerSchema), index = null) }

@Preview(name = "00 store not available", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreNotAvailable() = PreviewHost(StoreStack) { StoreSample(statusView(StoreSession.Status.NotAvailable)) }

@Preview(name = "00 store busy", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreBusy() = PreviewHost(StoreStack) { StoreSample(statusView(StoreSession.Status.Busy)) }

// Nothing cached: the line and no list.
@Preview(name = "00 store unreachable", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreUnreachable() = PreviewHost(StoreStack) { StoreSample(statusView(StoreSession.Status.Unreachable, null)) }

// A cached list: the line names its day and the list stays.
@Preview(name = "00 store unreachable cached", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreUnreachableCached() = PreviewHost(StoreStack) { StoreSample(statusView(StoreSession.Status.Unreachable)) }

@Preview(name = "00 store unverified", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreUnverified() = PreviewHost(StoreStack) { StoreSample(statusView(StoreSession.Status.Unverified, null)) }

@Preview(name = "00 store unverified cached", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreUnverifiedCached() = PreviewHost(StoreStack) { StoreSample(statusView(StoreSession.Status.Unverified)) }

// Opened with nothing cached yet: Loading, and no list.
@Preview(name = "00 store loading", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreLoading() = PreviewHost(StoreStack) { StoreSample(statusView(StoreSession.Status.Idle, null)) }

@Preview(name = "00 store checking", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreChecking() = PreviewHost(StoreStack) { StoreSample(statusView(StoreSession.Status.Checking, null)) }

// A list past its expiry: the line says when it was made.
@Preview(name = "00 store expired", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreExpired() = PreviewHost(StoreStack) { StoreSample(statusView(StoreSession.Status.Idle, sampleIndex(expires = "2020-01-01"))) }

// Past its expiry with a date that does not parse: the line falls back to a plain one.
@Preview(name = "00 store expired no date", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreExpiredNoDate() = PreviewHost(StoreStack) {
    StoreSample(statusView(StoreSession.Status.Idle, sampleIndex(expires = "2020-01-01", generated = "")))
}

// Nothing of any kind in the catalogue: no strip, only the line.
@Preview(name = "00 store empty", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreEmpty() = PreviewHost(StoreStack) {
    StoreSample(statusView(StoreSession.Status.Idle, sampleIndex(emptyList(), emptyList(), emptyList())))
}

// Themes and nothing else: the strip holds the three theme tabs alone.
@Preview(name = "00 store themes only", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreThemesOnly() = PreviewHost(StoreStack) {
    StoreSample(statusView(StoreSession.Status.Idle, sampleIndex(wallpapers = emptyList(), packs = emptyList())))
}

// Wallpapers and nothing else: one tab, and its shelves.
@Preview(name = "00 store wallpapers only", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreWallpapersOnly() = PreviewHost(StoreStack) {
    StoreSample(statusView(StoreSession.Status.Idle, sampleIndex(themes = emptyList(), packs = emptyList())))
}

// ── States no shot shows: an entry's page ──

// The catalogue with [item] in the place of its kind and id, so the page and the shelf under it agree.
private fun indexWith(item: StoreItem): StoreIndex {
    val base = sampleIndex()
    fun <T : StoreItem> List<T>.swapIn(entry: T): List<T> = if (any { it.id == entry.id }) map { if (it.id == entry.id) entry else it } else this + entry
    return when (item) {
        is StoreTheme -> base.copy(themes = base.themes.swapIn(item))
        is StorePack -> base.copy(packs = base.packs.swapIn(item))
        is StoreWallpaper -> base.copy(wallpapers = base.wallpapers.swapIn(item))
        is StoreEmoji -> base.copy(emojis = base.emojis.swapIn(item))
    }
}

// One entry's page over the boards' catalogue, the screen as tall as a phone's whatever the window.
@Composable
private fun ItemSample(
    item: StoreItem,
    have: StoreHave = SampleHave,
    downloads: Map<String, StoreSession.Download> = SampleDownloads,
    source: SampleStoreSource = remember { SampleStoreSource() },
    screenHeightDp: Int = 915,
) {
    PhoneHeight(screenHeightDp) {
        StoreSample(sampleView(indexWith(item)), open = item, have = have, downloads = downloads, source = source)
    }
}

// Board 7's theme, the store a version ahead of it, and the older copy saved.
private val PageTheme = themeOf("lantern-street")
private val PageThemeNewer = PageTheme.copy(version = 2)
private val PageThemeSaved = StoreHave(themes = mapOf(PageTheme.id to savedCopy(PageTheme, 1)))

// Not saved: the screenshots, the facts, the contents behind "+N more", and Get pinned at the foot.
@Preview(name = "00 store page get", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StorePageGet() = PreviewHost(StoreStack) { ItemSample(PageTheme) }

// The whole page: Home and Chat over this phone's settings, and More in Liquid Glass with Obsidian saved and Molten at 42%.
@Preview(name = "00 store page get tall", widthDp = 412, heightDp = 1500, device = PAGE_TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StorePageGetTall() = PreviewHost(StoreStack) { ItemSample(PageTheme) }

// The Chat side of the preview, tapped as a finger taps it.
@Preview(name = "00 store page chat", widthDp = 412, heightDp = 1500, device = PAGE_TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StorePageChat() = PreviewHost(StoreStack) {
    TapText("Chat")
    ItemSample(PageTheme)
}

// The "+N more" chip tapped: every item shows and the chip is gone.
@Preview(name = "00 store page chips", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StorePageChips() = PreviewHost(StoreStack) {
    TapFirst { texts -> texts.any { it.startsWith("+") && it.endsWith(" more") } }
    ItemSample(PageTheme)
}

// An older copy is saved: Update, and the version held under it.
@Preview(name = "00 store page update", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StorePageUpdate() = PreviewHost(StoreStack) { ItemSample(PageThemeNewer, have = PageThemeSaved) }

// The current copy is saved: Apply.
@Preview(name = "00 store page apply", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StorePageApply() = PreviewHost(StoreStack) { ItemSample(PageTheme, have = PageThemeSaved) }

// A download running: the bar, the percentage and Cancel in place of the action.
@Preview(name = "00 store page running", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StorePageRunning() = PreviewHost(StoreStack) { ItemSample(PageTheme, downloads = mapOf(PageTheme.key to runningAt(PageTheme, 42))) }

// A theme this build cannot read: the line and no button.
@Preview(name = "00 store page not usable", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StorePageNotUsable() = PreviewHost(StoreStack) { ItemSample(PageTheme.copy(usable = false)) }

// No screenshots, no description and no header: the thumbnail is the one picture, and the chips are the catalogue's marks.
@Preview(name = "00 store page bare", widthDp = 412, heightDp = 1500, device = PAGE_TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StorePageBare() = PreviewHost(StoreStack) {
    val bare = sampleTheme("bare", "Bare", "colours", carries = setOf("font", "glass"), shots = 0)
    ItemSample(bare, source = remember { SampleStoreSource { null } })
}

// A header with colours alone: one chip, and no "+N more".
@Preview(name = "00 store page one chip", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StorePageOneChip() = PreviewHost(StoreStack) { ItemSample(PageTheme, source = remember { SampleStoreSource { plainDoc(it.name) } }) }

// The longest name a theme may have in the bar and the page, and the longest author.
@Preview(name = "00 store page long name", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StorePageLongName() = PreviewHost(StoreStack) { ItemSample(themeOf("herbarium").copy(name = LongStoreName, author = LongAuthor)) }

@Preview(name = "00 store page large font", widthDp = 412, heightDp = 2600, fontScale = 2f, device = "spec:width=412dp,height=2600dp,dpi=320", showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StorePageLargeFont() = PreviewHost(StoreStack) { ItemSample(PageTheme) }

// A short phone: the page scrolls under its bar and the action stays pinned.
@Preview(name = "00 store page short", widthDp = 360, heightDp = 640, device = SHORT, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StorePageShort() = PreviewHost(StoreStack) { ItemSample(PageTheme, screenHeightDp = 640) }

// Board 9's pack.
private val PagePack = packOf("sample-candy")

// This phone's copy of it at a store version, 0 for one picked from a file, chosen or not.
private fun packHave(version: Int, inUse: Boolean = false) = StoreHave(
    packs = mapOf(PagePack.id to importedCopy(PagePack, version)),
    packInUse = if (inUse) PagePack.id else IconPacks.DEFAULT,
    packInUseName = if (inUse) PagePack.name else "Default",
)

// Not fetched: its pictures, the facts, More icon packs, and Get.
@Preview(name = "00 store pack get", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StorePackGet() = PreviewHost(StoreStack) { ItemSample(PagePack) }

@Preview(name = "00 store pack get tall", widthDp = 412, heightDp = 1500, device = PAGE_TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StorePackGetTall() = PreviewHost(StoreStack) { ItemSample(PagePack) }

// Fetched and not chosen: Apply.
@Preview(name = "00 store pack apply", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StorePackApply() = PreviewHost(StoreStack) { ItemSample(PagePack, have = packHave(1)) }

// Fetched and chosen: In use.
@Preview(name = "00 store pack in use", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StorePackInUse() = PreviewHost(StoreStack) { ItemSample(PagePack, have = packHave(1, inUse = true)) }

// An older copy in use: Update, and the version held under it.
@Preview(name = "00 store pack update", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StorePackUpdate() = PreviewHost(StoreStack) { ItemSample(PagePack.copy(version = 2), have = packHave(1, inUse = true)) }

// The same pack picked from a file before the store had it: a copy with no version to name.
@Preview(name = "00 store pack from file", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StorePackFromFile() = PreviewHost(StoreStack) { ItemSample(PagePack, have = packHave(0)) }

@Preview(name = "00 store pack running", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StorePackRunning() = PreviewHost(StoreStack) { ItemSample(PagePack, downloads = mapOf(PagePack.key to runningAt(PagePack, 42))) }

// Board 8's wallpaper.
private val PageWallpaper = wallpaperOf("abyss")

// Not fetched: the picture, Home and Chat over this phone's own colours, the facts, More in Neon, and Get.
@Preview(name = "00 store wallpaper get", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreWallpaperGet() = PreviewHost(StoreStack) { ItemSample(PageWallpaper) }

@Preview(name = "00 store wallpaper get tall", widthDp = 412, heightDp = 1500, device = PAGE_TALL, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreWallpaperGetTall() = PreviewHost(StoreStack) { ItemSample(PageWallpaper) }

// Fetched: Apply.
@Preview(name = "00 store wallpaper apply", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreWallpaperApply() = PreviewHost(StoreStack) { ItemSample(PageWallpaper, have = StoreHave(wallpapers = mapOf(PageWallpaper.id to 1))) }

// An older copy kept: Update, and the version held under it.
@Preview(name = "00 store wallpaper update", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreWallpaperUpdate() = PreviewHost(StoreStack) {
    ItemSample(PageWallpaper.copy(version = 2), have = StoreHave(wallpapers = mapOf(PageWallpaper.id to 1)))
}

@Preview(name = "00 store wallpaper running", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreWallpaperRunning() = PreviewHost(StoreStack) {
    ItemSample(PageWallpaper, downloads = mapOf(PageWallpaper.key to runningAt(PageWallpaper, 42)))
}

// Riso carries a Dim of 25: Home and Chat draw it under that Dim.
@Preview(name = "00 store wallpaper dim", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreWallpaperDim() = PreviewHost(StoreStack) { ItemSample(wallpaperOf("riso")) }

// The catalogue gave no pixel size: the facts line leaves it out.
@Preview(name = "00 store wallpaper no size", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreWallpaperNoSize() = PreviewHost(StoreStack) { ItemSample(wallpaperOf("blood-city").copy(width = 0, height = 0)) }

@Preview(name = "00 store wallpaper large font", widthDp = 412, heightDp = 2000, fontScale = 2f, device = "spec:width=412dp,height=2000dp,dpi=320", showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreWallpaperLargeFont() = PreviewHost(StoreStack) { ItemSample(PageWallpaper) }

@Preview(name = "00 store wallpaper short", widthDp = 360, heightDp = 640, device = SHORT, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreWallpaperShort() = PreviewHost(StoreStack) { ItemSample(PageWallpaper, screenHeightDp = 640) }

// ── States no shot shows: the store's dialogs, in their windows over the page that asks ──

// Apply on a saved theme's page: the confirm the route opens, with the body its header gives.
@Preview(name = "00 store apply", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreApply() = PreviewHost(StoreStack) {
    ItemSample(PageTheme, have = PageThemeSaved)
    val doc = storeDoc(PageTheme)
    ConfirmDialog("Apply ${doc.name}?", applyBody(doc), "Apply", {}, {})
}

// Update over an older saved copy: the body names the version it replaces.
@Preview(name = "00 store update", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreUpdate() = PreviewHost(StoreStack) {
    ItemSample(PageThemeNewer, have = PageThemeSaved)
    ConfirmDialog("Update ${PageTheme.name}?", "Replaces version 1.", "Update", {}, {})
}

// Update over a copy picked from a file, which has no version to name.
@Preview(name = "00 store update no copy", widthDp = 412, heightDp = 915, device = SHEET_DEVICE, showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun Shot00_StoreUpdateNoCopy() = PreviewHost(StoreStack) {
    ItemSample(PagePack, have = packHave(0))
    ConfirmDialog("Update ${PagePack.name}?", "Replaces your saved copy.", "Update", {}, {})
}

/** Gives [content] a phone's screen height, so a window made taller to show more does not grow what a page sizes from the screen. */
@Composable
private fun PhoneHeight(heightDp: Int = 915, content: @Composable () -> Unit) {
    val configuration = Configuration(LocalConfiguration.current).apply { screenHeightDp = heightDp }
    CompositionLocalProvider(LocalConfiguration provides configuration, content = content)
}

/** Taps the control that shows [label] once the page has composed, through the semantics tree. */
@Composable
private fun TapText(label: String) = TapFirst { label in it }

/** Taps the first control whose texts pass [test] once the page has composed, through the semantics tree. */
@OptIn(InternalComposeUiApi::class)
@Composable
private fun TapFirst(test: (List<String>) -> Boolean) {
    val view = LocalView.current
    LaunchedEffect(Unit) {
        fun SemanticsNode.find(): SemanticsNode? {
            val texts = config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
            if (test(texts) && config.getOrNull(SemanticsActions.OnClick) != null) return this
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

/** Scrolls the page's vertical list to item [index] once it has composed, through the semantics tree. */
@OptIn(InternalComposeUiApi::class)
@Composable
private fun ScrollList(index: Int) {
    val view = LocalView.current
    LaunchedEffect(Unit) {
        fun SemanticsNode.find(): SemanticsNode? {
            if (config.getOrNull(SemanticsActions.ScrollToIndex) != null && config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null) {
                return this
            }
            return children.firstNotNullOfOrNull { it.find() }
        }
        repeat(4) {
            withFrameNanos { }
            val root = (view as? RootForTest)?.semanticsOwner?.rootSemanticsNode ?: return@LaunchedEffect
            val node = root.find()
            if (node != null) {
                node.config.getOrNull(SemanticsActions.ScrollToIndex)?.action?.invoke(index)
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
