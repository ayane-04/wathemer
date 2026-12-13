// Debug only: the plain data the Themes, Store and Updates previews draw, so none of them reads a library, a session or the network.
package com.wathemer.app.settings.previews

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import com.wathemer.app.settings.pages.StoreHave
import com.wathemer.app.settings.pages.StoreSource
import com.wathemer.app.settings.prefs.BubbleStyles
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.prefs.ThemeBubbles
import com.wathemer.app.settings.prefs.ThemeDoc
import com.wathemer.app.settings.prefs.ThemeFont
import com.wathemer.app.settings.prefs.ThemeFontKind
import com.wathemer.app.settings.prefs.ThemeGlass
import com.wathemer.app.settings.prefs.ThemeIcons
import com.wathemer.app.settings.prefs.ThemeLibrary
import com.wathemer.app.settings.prefs.ThemeStoreRef
import com.wathemer.app.settings.prefs.ThemeTicks
import com.wathemer.app.settings.prefs.ThemeWallpaper
import com.wathemer.app.store.StoreAsset
import com.wathemer.app.store.StoreCategory
import com.wathemer.app.store.StoreEmoji
import com.wathemer.app.store.StoreIndex
import com.wathemer.app.store.StoreItem
import com.wathemer.app.store.StoreKind
import com.wathemer.app.store.StorePack
import com.wathemer.app.store.StorePreview
import com.wathemer.app.store.StoreRepository
import com.wathemer.app.store.StoreSession
import com.wathemer.app.store.StoreTheme
import com.wathemer.app.store.StoreWallpaper
import com.wathemer.app.update.Release
import com.wathemer.app.util.EmojiSets
import com.wathemer.app.util.IconPacks
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Random

// ── Saved themes ──

// A fixed day, so the date line under each saved theme does not move between renders.
internal val SampleDay: Long = LocalDate.of(2026, 11, 12).atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

// Real colour keys, so a doc built from them also goes through the store page's preview planner.
private val ExtraColourKeys = listOf(
    Prefs.OVR_ROW_PREVIEW, Prefs.CHAT_HEADER_SUBTITLE, Prefs.OVR_TAB_ACTIVE_PILL, Prefs.BUBBLE_RIGHT_BG,
    Prefs.OVR_MINI_FAB_BG, Prefs.BUBBLE_RIGHT_DATE, Prefs.TICK_SEEN_COLOR, Prefs.COMPOSE_SEND_ICON,
)

internal fun sampleDoc(
    name: String,
    primary: Int,
    background: Int,
    text: Int,
    colours: Int = 3,
    createdAt: Long = SampleDay,
    wallpaper: Boolean = false,
    store: ThemeStoreRef? = null,
): ThemeDoc {
    val set = linkedMapOf<String, Int>()
    if (colours >= 1) set[Prefs.KEY_PRIMARY] = primary
    if (colours >= 2) set[Prefs.KEY_BACKGROUND] = background
    if (colours >= 3) set[Prefs.KEY_TEXT] = text
    for (key in ExtraColourKeys.take((colours - 3).coerceAtLeast(0))) set[key] = primary
    return ThemeDoc(
        name = name,
        createdAt = createdAt,
        appVersion = "",
        colors = if (colours < 0) null else set,
        wallpaper = if (wallpaper) ThemeWallpaper(hasImage = true, enabled = true, dim = 35, blur = 0) else null,
        bubbles = null,
        flags = emptyMap(),
        font = null,
        glass = null,
        store = store,
    )
}

internal fun sampleSlot(stamp: Int, doc: ThemeDoc): ThemeLibrary.Slot = ThemeLibrary.Slot(File("themes/$stamp.wathemer"), stamp, doc)

// The three themes the mockup's Saved themes page lists, newest first.
internal val SampleSlots: List<ThemeLibrary.Slot> = listOf(
    sampleSlot(3, sampleDoc("Blood City", 0xFFB0303A.toInt(), 0xFF0C0607.toInt(), 0xFFF4E6E6.toInt(), colours = 14, wallpaper = true)),
    sampleSlot(2, sampleDoc("Bordeaux evening", 0xFFC8A878.toInt(), 0xFF1A0E0F.toInt(), 0xFFF0E5D6.toInt(), colours = 9)),
    sampleSlot(1, sampleDoc("Lavender", 0xFFA993CC.toInt(), 0xFF09080C.toInt(), 0xFFFFFFFF.toInt())),
)

// What Undo the last change offers: the look from before the last theme, dated when that copy was made.
internal val SampleUndo: ThemeDoc = sampleDoc("Before Blood City", 0xFFC95548.toInt(), 0xFF0A0A0A.toInt(), 0xFFFFFFFF.toInt(), colours = 5)

// One of each line the list can say under a name: from the store, an update waiting, wallpaper, stock colours, one colour, no date.
internal val SampleLineSlots: List<ThemeLibrary.Slot> = listOf(
    sampleSlot(6, sampleDoc("Midnight Teal", 0xFF2BA89A.toInt(), 0xFF061012.toInt(), 0xFFE6F4F2.toInt(), colours = 6, store = ThemeStoreRef("midnight-teal", 1))),
    sampleSlot(5, sampleDoc("Sakura", 0xFFE58FB0.toInt(), 0xFF140A0E.toInt(), 0xFFFBEFF3.toInt(), colours = 4, wallpaper = true, store = ThemeStoreRef("sakura", 1))),
    sampleSlot(4, sampleDoc("Stock look", 0xFF000000.toInt(), 0xFF000000.toInt(), 0xFF000000.toInt(), colours = 0, createdAt = 0L)),
    sampleSlot(3, sampleDoc("One colour only", 0xFFC95548.toInt(), 0xFF000000.toInt(), 0xFF000000.toInt(), colours = 1)),
    sampleSlot(2, sampleDoc("Wallpaper only", 0xFF000000.toInt(), 0xFF000000.toInt(), 0xFF000000.toInt(), colours = 0, wallpaper = true, createdAt = 0L)),
    sampleSlot(1, sampleDoc("No stored colours", 0xFF000000.toInt(), 0xFF000000.toInt(), 0xFF000000.toInt(), colours = -1)),
)

internal const val LongThemeName = "A theme name as long as the format keeps one, so the row wraps"

// ── The store ──

// The boards' three theme tabs, in the strip's order.
internal val SampleCategories = listOf(
    StoreCategory("colours", "Colours"),
    StoreCategory("glass", "Liquid Glass"),
    StoreCategory("newglass", "New Glass Style"),
)

internal val SampleWallpaperCategories = listOf(
    StoreCategory("neon", "Neon"),
    StoreCategory("paper", "Paper"),
    StoreCategory("anime", "Anime"),
    StoreCategory("landscape", "Landscapes"),
)

internal val SamplePackCategories = listOf(StoreCategory("line", "Line"), StoreCategory("solid", "Solid"), StoreCategory("pixel", "Pixel"))

internal val SampleEmojiCategories = listOf(StoreCategory("sets", "Emoji sets"))

// The path the catalogue rebuilds, and a checksum that names this one picture, so two kinds that share an id draw two pictures.
private fun siteAsset(kind: StoreKind, id: String, file: String): StoreAsset {
    val path = kind.siteFolder(id, 1) + file
    return StoreAsset(path, path.replace('/', '-'))
}

// Version 1, usable and by WaThemer; a state takes a copy with what differs.
internal fun sampleTheme(
    id: String,
    name: String,
    category: String,
    size: Long = 1_850_000L,
    carries: Set<String> = setOf("wallpaper", "glass"),
    description: String = "",
    shots: Int = 2,
    added: String = "2026-11-30",
): StoreTheme = StoreTheme(
    id = id,
    version = 1,
    name = name,
    author = "WaThemer",
    description = description,
    category = category,
    added = added,
    updated = added,
    format = 1,
    minApp = 1,
    carries = carries,
    tags = emptyList(),
    fileUrl = "https://example.invalid/$id-v1.wathemer",
    fileSize = size,
    fileSha256 = "theme-$id",
    thumb = siteAsset(StoreKind.THEME, id, "thumb.webp"),
    shots = (1..shots).map { siteAsset(StoreKind.THEME, id, "shot-$it.webp") },
    previewHeader = null,
    previewWallpaper = null,
    usable = true,
)

// The live store's nineteen themes with their sizes and words, in its order; BloodCityV1 is the older one, so Newest puts it last.
internal val SampleStoreThemes: List<StoreTheme> = listOf(
    sampleTheme("phosphor", "Phosphor", "colours", 44_533, setOf("font"), "Amber terminal glow on black with outlined bubbles and the VT323 terminal font."),
    sampleTheme("orchard", "Orchard", "colours", 830, emptySet(), "Dark plum with warm orange accents, blossom ticks and the Poppins font."),
    sampleTheme("star-atlas", "Star Atlas", "colours", 11_144_675, setOf("wallpaper"), "Antique star chart in navy and gold with gold accents, round bubbles and the Arvo font."),
    sampleTheme("riso", "Riso", "colours", 10_870_429, setOf("wallpaper"), "Pink and blue risograph waves with hot pink accents, folded paper bubbles and the Rubik font."),
    sampleTheme("herbarium", "Herbarium", "colours", 11_881_681, setOf("wallpaper"), "Pressed ferns and leaves on dark olive paper with sage green accents and the Lato font."),
    sampleTheme("blueprint", "Blueprint", "colours", 9_890_721, setOf("wallpaper", "font"), "Technical blueprint drawings with orange accents, square ticks and the IBM Plex Mono font."),
    sampleTheme("obsidian", "Obsidian", "glass", 4_797_882, description = "Black obsidian glass waves with Liquid Glass, violet accents and chevron ticks."),
    sampleTheme("molten", "Molten", "glass", 9_922_744, description = "Molten gold waves on dark rock with Liquid Glass, amber accents and slash ticks."),
    sampleTheme("matte-ridges", "Matte Ridges", "glass", 2_210_901, description = "Matte blue mountain ridges under a crescent moon with Liquid Glass, soft teal accents and the Lato font."),
    sampleTheme("marbling", "Marbling", "glass", 10_846_678, description = "Teal and gold marbled stone with Liquid Glass, gold accents and the Lora serif font."),
    sampleTheme("lantern-street", "Lantern Street", "glass", 10_194_736, description = "Rain-wet lantern street at night with Liquid Glass, warm red accents and traffic light ticks."),
    sampleTheme("koi-pond", "Koi Pond", "glass", 8_969_721, description = "Koi pond seen from above with Liquid Glass, coral accents, round bubbles and the Nunito font."),
    sampleTheme("aurora-fjord", "Aurora Fjord", "glass", 8_677_154, description = "Arctic fjord under the northern lights with Liquid Glass, mint green accents and the Inter font."),
    sampleTheme("afterglow", "Afterglow", "glass", 7_555_325, description = "Anime sunset clouds with Liquid Glass, soft pink accents, star ticks and the Nunito font."),
    sampleTheme("abyss", "Abyss", "glass", 6_264_829, description = "Deep sea jellyfish wallpaper with Liquid Glass, glowing cyan accents and round bubbles."),
    sampleTheme("rooftop-nights", "Rooftop Nights", "newglass", 7_726_445, description = "Anime rooftop night with New Glass Style, warm amber accents and the Rubik font.", shots = 3),
    sampleTheme("liquid-chrome", "Liquid Chrome", "newglass", 6_750_592, description = "Liquid chrome wallpaper with New Glass Style, lavender accents and rounded bubbles.", shots = 3),
    sampleTheme("gamma-burst", "Gamma Burst", "newglass", 9_146_511, description = "Cosmic gamma burst wallpaper with New Glass Style, icy blue accents and iOS bubbles.", shots = 3),
    sampleTheme("blood-city-v1", "BloodCityV1", "glass", 183_201, description = "Red accented theme with custom ticks and bubbles.", shots = 3, added = "2026-11-05"),
)

internal fun sampleWallpaper(
    id: String,
    name: String,
    category: String,
    size: Long,
    dim: Int = 0,
    width: Int = 1728,
    height: Int = 3840,
): StoreWallpaper = StoreWallpaper(
    id = id,
    version = 1,
    name = name,
    author = "WaThemer",
    category = category,
    added = "2026-12-03",
    updated = "2026-12-03",
    minApp = 1,
    type = StoreIndex.TYPE_STATIC,
    dim = dim,
    width = width,
    height = height,
    fileUrl = "https://example.invalid/wp-$id-v1.webp",
    fileSize = size,
    fileSha256 = "wallpaper-$id",
    thumb = siteAsset(StoreKind.WALLPAPER, id, "thumb.webp"),
    preview = siteAsset(StoreKind.WALLPAPER, id, "preview.webp"),
    usable = true,
)

// The seventeen of board 5, a shelf per style, with the board's sizes; four carry a Dim of their own.
internal val SampleWallpapers: List<StoreWallpaper> = listOf(
    sampleWallpaper("abyss", "Abyss", "neon", 646_834),
    sampleWallpaper("gamma-burst", "Gamma Burst", "neon", 1_301_815),
    sampleWallpaper("liquid-chrome", "Liquid Chrome", "neon", 773_048),
    sampleWallpaper("obsidian", "Obsidian", "neon", 492_303),
    sampleWallpaper("herbarium", "Herbarium", "paper", 1_725_197, dim = 10),
    sampleWallpaper("star-atlas", "Star Atlas", "paper", 1_540_870),
    sampleWallpaper("blueprint", "Blueprint", "paper", 1_047_512, dim = 20),
    sampleWallpaper("riso", "Riso", "paper", 1_410_310, dim = 25),
    sampleWallpaper("matte-ridges", "Matte Ridges", "paper", 222_236),
    sampleWallpaper("afterglow", "Afterglow", "anime", 862_739, dim = 10),
    sampleWallpaper("rooftop-nights", "Rooftop Nights", "anime", 895_616),
    sampleWallpaper("lantern-street", "Lantern Street", "anime", 1_637_626),
    sampleWallpaper("blood-city", "Blood City", "anime", 133_074, width = 834, height = 1856),
    sampleWallpaper("aurora-fjord", "Aurora Fjord", "landscape", 1_222_047),
    sampleWallpaper("koi-pond", "Koi Pond", "landscape", 1_140_640),
    sampleWallpaper("molten", "Molten", "landscape", 1_366_687),
    sampleWallpaper("marbling", "Marbling", "landscape", 1_631_804),
)

internal fun samplePack(
    id: String,
    name: String,
    category: String,
    size: Long,
    colour: Boolean,
    description: String,
): StorePack = StorePack(
    id = id,
    version = 1,
    name = name,
    author = "WaThemer",
    description = description,
    category = category,
    added = "2026-12-03",
    updated = "2026-12-03",
    minApp = 1,
    tags = emptyList(),
    colour = colour,
    icons = 29,
    fileUrl = "https://example.invalid/pk-$id-v1.wtpack",
    fileSize = size,
    fileSha256 = "pack-$id",
    thumb = siteAsset(StoreKind.PACK, id, "thumb.webp"),
    shots = (1..3).map { siteAsset(StoreKind.PACK, id, "shot-$it.webp") },
    usable = true,
)

// The eight of board 6, under sample ids.
internal val SamplePacks: List<StorePack> = listOf(
    samplePack("sample-cleanlight", "Clean Line Light", "line", 123_993, false, "Clean Line at a thinner weight."),
    samplePack("sample-linecolour", "Clean Line Colour", "line", 137_367, true, "Clean Line drawings with coloured lines and soft pastel fills."),
    samplePack("sample-ink", "Ink", "line", 127_724, false, "Pen and ink doodles with a hand-drawn line and a little hatching."),
    samplePack("sample-inkriso", "Ink Riso", "line", 158_085, true, "The Ink drawings as a riso print in flat coral and teal."),
    samplePack("sample-solid", "Solid", "solid", 116_419, false, "Bold solid glyphs with rounded corners."),
    samplePack("sample-candy", "Candy", "solid", 116_187, true, "Flat icons in bright candy colours."),
    samplePack("sample-pixel", "Pixel", "pixel", 120_284, false, "Chunky 8-bit pixel art icons."),
    samplePack("sample-pixelcolour", "Pixel Colour", "pixel", 128_702, true, "Bright 8-bit pixel art icons in colour."),
)

internal fun sampleEmoji(
    id: String,
    name: String,
    size: Long,
    licence: String,
    description: String,
    emojiVersion: String = "17.0",
    emojiCount: Int = 3953,
): StoreEmoji = StoreEmoji(
    id = id,
    version = 1,
    name = name,
    author = "WaThemer",
    description = description,
    category = "sets",
    added = "2026-12-07",
    updated = "2026-12-07",
    minApp = 1,
    tags = emptyList(),
    emojiVersion = emojiVersion,
    licence = licence,
    emojiCount = emojiCount,
    fileUrl = "https://example.invalid/em-$id-v1.wtemoji",
    fileSize = size,
    fileSha256 = "emoji-$id",
    thumb = siteAsset(StoreKind.EMOJI, id, "thumb.webp"),
    shots = (1..3).map { siteAsset(StoreKind.EMOJI, id, "shot-$it.webp") },
    usable = true,
)

// The four first sets, under sample ids.
internal val SampleEmojiSets: List<StoreEmoji> = listOf(
    sampleEmoji("sample-twemoji", "Twemoji", 14_521_858, "CC-BY-4.0", "Flat, bold emoji from the Twemoji project, first drawn by Twitter and kept up to date by jdecked."),
    sampleEmoji("sample-openmoji", "OpenMoji", 13_834_919, "CC-BY-SA-4.0", "Open-source emoji with a black outline, from the OpenMoji project."),
    sampleEmoji("sample-blobmoji", "Blobmoji", 14_921_835, "Apache-2.0", "The round blobs of older Android, carried on by the Blobmoji project.", "15.0", 3684),
    sampleEmoji("sample-noto", "Noto Emoji", 24_575_905, "OFL-1.1", "Google's Noto Color Emoji, as on Pixel phones.", "18.0", 3972),
)

internal fun sampleIndex(
    themes: List<StoreTheme> = SampleStoreThemes,
    wallpapers: List<StoreWallpaper> = SampleWallpapers,
    packs: List<StorePack> = SamplePacks,
    emojis: List<StoreEmoji> = emptyList(),
    expires: String = "2999-01-01",
    generated: String = "2026-11-20T10:00:00Z",
): StoreIndex = StoreIndex(
    store = "wathemer/themes",
    serial = 7,
    generated = generated,
    expires = expires,
    revokeKeys = emptySet(),
    categories = SampleCategories,
    themes = themes,
    packCategories = SamplePackCategories,
    packs = packs,
    wallpaperCategories = SampleWallpaperCategories,
    wallpapers = wallpapers,
    emojiCategories = SampleEmojiCategories,
    emojis = emojis,
)

internal fun sampleView(
    index: StoreIndex? = sampleIndex(),
    status: StoreSession.Status = StoreSession.Status.Idle,
    checkedAt: Long = SampleDay,
): StoreSession.View = StoreSession.View(index?.let { StoreRepository.Loaded(it, checkedAt) }, status)

internal fun themeOf(id: String): StoreTheme = SampleStoreThemes.first { it.id == id }

internal fun wallpaperOf(id: String): StoreWallpaper = SampleWallpapers.first { it.id == id }

internal fun packOf(id: String): StorePack = SamplePacks.first { it.id == id }

internal fun emojiOf(id: String): StoreEmoji = SampleEmojiSets.first { it.id == id }

// A saved copy of a store theme, at the version given: Saved when it is the current one, Update when it is older.
internal fun savedCopy(theme: StoreTheme, version: Int, stamp: Int = 10): ThemeLibrary.Slot =
    sampleSlot(stamp, sampleDoc(theme.name, 0xFFC95548.toInt(), 0xFF0A0A0A.toInt(), 0xFFFFFFFF.toInt(), colours = 3, store = ThemeStoreRef(theme.id, version)))

// An imported copy of a store pack at the store's version given; 0 is a copy the person picked from a file.
internal fun importedCopy(pack: StorePack, version: Int, stamp: Int = 20): IconPacks.Imported =
    IconPacks.Imported(pack.id, pack.name, "${pack.id}.wtpack", stamp, version)

// A kept copy of a store emoji set at the version given; 0 is a set the person picked from a file.
internal fun importedEmoji(set: StoreEmoji, version: Int, stamp: Int = 30): EmojiSets.Imported =
    EmojiSets.Imported(set.id, set.name, stamp, version)

// A download a little past [percent], so the number reads the same whether the screen rounds or cuts it.
internal fun runningAt(item: StoreItem, percent: Int): StoreSession.Download.Running =
    StoreSession.Download.Running(item.fileSize * (percent * 10 + 2) / 1000, item.fileSize)

// What the boards show this phone keeping: Star Atlas and Obsidian saved, and WhatsApp's own icons in use.
internal val SampleHave = StoreHave(
    themes = mapOf("star-atlas" to savedCopy(themeOf("star-atlas"), 1, 11), "obsidian" to savedCopy(themeOf("obsidian"), 1, 12)),
)

// The boards' one download: Molten at 42%.
internal val SampleDownloads: Map<String, StoreSession.Download> = mapOf(themeOf("molten").key to runningAt(themeOf("molten"), 42))

// The header a store theme's page shows its contents from: colours, a wallpaper, glass, a font, a bubble shape, ticks and a switch.
internal fun richDoc(
    name: String,
    primary: Int = 0xFFB0303A.toInt(),
    background: Int = 0xFF0C0607.toInt(),
    text: Int = 0xFFF4E6E6.toInt(),
): ThemeDoc = ThemeDoc(
    name = name,
    createdAt = SampleDay,
    appVersion = "",
    colors = mapOf(Prefs.KEY_PRIMARY to primary, Prefs.KEY_BACKGROUND to background, Prefs.KEY_TEXT to text),
    wallpaper = ThemeWallpaper(hasImage = true, enabled = true, dim = 35, blur = 0),
    bubbles = ThemeBubbles(BubbleStyles.ALL[0].asset, BubbleStyles.ALL[0].asset),
    icons = ThemeIcons("ios"),
    flags = mapOf(Prefs.KEY_EFFECT_SNOW to true),
    font = ThemeFont(ThemeFontKind.BUILTIN, "inter", "", false),
    glass = ThemeGlass(
        blur = 9, tint = 8, displace = 25, bevel = 20, radius = 20, gamma = 75, rim = 13, rimWidth = 2, rimAngle = 90,
        bubbleMerge = true, enabled = true,
    ),
    ticks = ThemeTicks("tick_12"),
)

// A header with colours alone, so the page lists one item and no "+N more".
internal fun plainDoc(name: String): ThemeDoc = sampleDoc(name, 0xFF2BA89A.toInt(), 0xFF061012.toInt(), 0xFFE6F4F2.toInt())

// The rich header in the theme's own colours, so a page's preview reads as the card that opened it.
internal fun storeDoc(theme: StoreTheme): ThemeDoc = lookOf(theme.id).let { richDoc(theme.name, it.accent, it.background, it.text) }

/** Pictures drawn on the spot and headers handed over as data, so a render of the store never asks the network for either. */
internal class SampleStoreSource(private val docOf: (StoreTheme) -> ThemeDoc? = ::storeDoc) : StoreSource {
    private val pictures = HashMap<String, Bitmap>()

    override fun cachedImage(asset: StoreAsset, width: Int): Bitmap? = picture(asset)

    override suspend fun image(context: Context, asset: StoreAsset, width: Int, height: Int): Bitmap? = picture(asset)

    override fun preview(context: Context, theme: StoreTheme): StorePreview.Ready? = docOf(theme)?.let { StorePreview.Ready(it, null) }

    // The renderer cannot decode a file, so a page draws the picture the wallpaper seam holds; this only has to be readable.
    override fun file(context: Context, asset: StoreAsset): File? = File(MockState.WALLPAPER_PATH).takeIf { it.canRead() }

    /** The picture behind [asset], drawn once by kind: a phone screen for a theme, soft lights for a wallpaper, glass pills for a pack. */
    @Synchronized
    fun picture(asset: StoreAsset): Bitmap = pictures.getOrPut(asset.sha256) {
        val parts = asset.path.split('/')
        val id = parts.getOrElse(1) { "" }
        when (parts.first()) {
            StoreKind.PACK.folder -> packPicture(id, parts.last())
            StoreKind.EMOJI.folder -> emojiPicture(id, parts.last())
            StoreKind.WALLPAPER.folder -> wallpaperPicture(id)
            else -> themePicture(id, parts.last())
        }
    }
}

// ── The store's pictures ──

/** A theme's colours as its header has them in the live store, so its card and its wallpaper read as that theme. */
private class StoreLook(val accent: Int, val background: Int, val text: Int)

private fun storeLook(accent: Long, background: Long, text: Long) = StoreLook(accent.toInt(), background.toInt(), text.toInt())

private val StoreLooks: Map<String, StoreLook> = mapOf(
    "phosphor" to storeLook(0xFFFFB000, 0xFF0B0904, 0xFFFFC46B),
    "orchard" to storeLook(0xFFF4A259, 0xFF1B1118, 0xFFF5E6EA),
    "star-atlas" to storeLook(0xFFE0B95B, 0xFF0A1030, 0xFFF3EEDC),
    "riso" to storeLook(0xFFFF4FA3, 0xFF101012, 0xFFF7F3F0),
    "herbarium" to storeLook(0xFFA8C686, 0xFF141A10, 0xFFF1E9D6),
    "blueprint" to storeLook(0xFFFF7A1A, 0xFF0F2A4A, 0xFFEAF2FF),
    "obsidian" to storeLook(0xFFA07CFF, 0xFF050507, 0xFFECEAF2),
    "molten" to storeLook(0xFFF2A65A, 0xFF120B08, 0xFFF6ECE3),
    "matte-ridges" to storeLook(0xFF7FC8C0, 0xFF0B1424, 0xFFE6EEF5),
    "marbling" to storeLook(0xFFD4AF37, 0xFF061412, 0xFFEAF2EE),
    "lantern-street" to storeLook(0xFFE5534B, 0xFF0D0F1F, 0xFFF3ECE2),
    "koi-pond" to storeLook(0xFFF26B3A, 0xFF08120F, 0xFFEAF2EC),
    "aurora-fjord" to storeLook(0xFF5EF2B3, 0xFF060B12, 0xFFE8F1F4),
    "afterglow" to storeLook(0xFFF2A7C3, 0xFF0E0B1E, 0xFFF3EEF8),
    "abyss" to storeLook(0xFF3EE6E0, 0xFF030A14, 0xFFE2F3F7),
    "rooftop-nights" to storeLook(0xFFFFB35C, 0xFF070B1C, 0xFFEEF0FA),
    "liquid-chrome" to storeLook(0xFFB49CFF, 0xFF08080B, 0xFFF1F0F5),
    "gamma-burst" to storeLook(0xFF6EC8FF, 0xFF04050C, 0xFFEEF2FF),
    "blood-city-v1" to storeLook(0xFFC95548, 0xFF0A0A0A, 0xFFFFFFFF),
    "blood-city" to storeLook(0xFFC95548, 0xFF0A0A0A, 0xFFFFFFFF),
)

// An id the table does not hold gets a hue of its own, so state fixtures still differ from each other.
private fun lookOf(id: String): StoreLook = StoreLooks[id] ?: run {
    val hue = (((id.hashCode() % 360) + 360) % 360).toFloat()
    StoreLook(Color.HSVToColor(floatArrayOf(hue, 0.55f, 0.85f)), Color.HSVToColor(floatArrayOf(hue, 0.60f, 0.12f)), 0xFFF2F2F2.toInt())
}

private fun mix(from: Int, to: Int, t: Float): Int = Color.rgb(
    (Color.red(from) + (Color.red(to) - Color.red(from)) * t).toInt(),
    (Color.green(from) + (Color.green(to) - Color.green(from)) * t).toInt(),
    (Color.blue(from) + (Color.blue(to) - Color.blue(from)) * t).toInt(),
)

private fun faded(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or (alpha shl 24)

/** A phone screen in the theme's colours: the chat list for the thumb and odd shots, a chat for even ones. */
private fun themePicture(id: String, file: String): Bitmap {
    val look = lookOf(id)
    val bitmap = Bitmap.createBitmap(360, 640, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.shader = LinearGradient(0f, 0f, 0f, 640f, mix(look.background, look.accent, 0.3f), look.background, Shader.TileMode.CLAMP)
    canvas.drawRect(0f, 0f, 360f, 640f, paint)
    paint.shader = null
    paint.color = faded(look.text, 30)
    canvas.drawRect(0f, 0f, 360f, 84f, paint)
    paint.color = faded(look.text, 24)
    canvas.drawRoundRect(RectF(18f, 100f, 342f, 136f), 18f, 18f, paint)
    val shot = file.removePrefix("shot-").substringBefore('.').toIntOrNull()
    if (shot != null && shot % 2 == 0) {
        for (i in 0 until 5) {
            val mine = i % 2 == 1
            val y = 170f + i * 70f
            val left = if (mine) 150f else 22f
            paint.color = if (mine) faded(look.accent, 220) else faded(look.text, 34)
            canvas.drawRoundRect(RectF(left, y, left + 188f, y + 52f), 22f, 22f, paint)
        }
        paint.color = faded(look.text, 34)
        canvas.drawRoundRect(RectF(14f, 584f, 300f, 626f), 21f, 21f, paint)
        paint.color = look.accent
        canvas.drawCircle(328f, 605f, 21f, paint)
    } else {
        for (i in 0 until 6) {
            val y = 162f + i * 68f
            paint.color = faded(look.accent, 200)
            canvas.drawCircle(44f, y + 22f, 20f, paint)
            paint.color = faded(look.text, 190)
            canvas.drawRoundRect(RectF(78f, y + 8f, 218f, y + 19f), 5f, 5f, paint)
            paint.color = faded(look.text, 96)
            canvas.drawRoundRect(RectF(78f, y + 28f, 286f, y + 37f), 4f, 4f, paint)
        }
        paint.color = faded(look.text, 20)
        canvas.drawRect(0f, 580f, 360f, 640f, paint)
        for (i in 0 until 4) {
            paint.color = if (i == 0) look.accent else faded(look.text, 120)
            canvas.drawCircle(60f + i * 80f, 610f, 9f, paint)
        }
    }
    return bitmap
}

/** A wallpaper in the colours of the theme it comes from: a wash of its accent and a scatter of lights, the same on every render. */
private fun wallpaperPicture(id: String): Bitmap {
    val look = lookOf(id)
    val bitmap = Bitmap.createBitmap(360, 640, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val wash = intArrayOf(mix(look.background, look.accent, 0.55f), mix(look.background, look.accent, 0.18f), look.background)
    paint.shader = LinearGradient(0f, 0f, 0f, 640f, wash, null, Shader.TileMode.CLAMP)
    canvas.drawRect(0f, 0f, 360f, 640f, paint)
    paint.shader = null
    val random = Random(id.hashCode().toLong())
    repeat(7) {
        paint.color = faded(look.accent, 40 + random.nextInt(50))
        canvas.drawCircle(random.nextFloat() * 360f, 40f + random.nextFloat() * 560f, 24f + random.nextFloat() * 64f, paint)
    }
    repeat(40) {
        paint.color = faded(look.text, 90 + random.nextInt(120))
        canvas.drawCircle(random.nextFloat() * 360f, random.nextFloat() * 640f, 1f + random.nextFloat() * 1.8f, paint)
    }
    return bitmap
}

private val PackInks = intArrayOf(
    0xFF27C26C.toInt(), 0xFFF6C02B.toInt(), 0xFF8B5CF6.toInt(), 0xFF4EA1F5.toInt(), 0xFFEF5DA8.toInt(), 0xFF2BC4B5.toInt(),
)

/** A pack over the Icons page's glass: the top bar's pill and the tab bar's, a chat bar for shot 2, every icon for shot 3. */
private fun packPicture(id: String, file: String): Bitmap {
    val pack = SamplePacks.firstOrNull { it.id == id }
    val style = pack?.category ?: "line"
    val colour = pack?.colour ?: false
    val bitmap = Bitmap.createBitmap(660, 466, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.shader = LinearGradient(0f, 0f, 0f, 466f, 0xFF2A1F47.toInt(), 0xFF0F1733.toInt(), Shader.TileMode.CLAMP)
    canvas.drawRect(0f, 0f, 660f, 466f, paint)
    paint.shader = null
    paint.color = faded(0xFF3B7DDD.toInt(), 110)
    canvas.drawCircle(70f, 470f, 190f, paint)
    paint.color = faded(0xFF7A4FD0.toInt(), 70)
    canvas.drawCircle(600f, 40f, 160f, paint)
    val selected = faded(0xFF6366B8.toInt(), 235)
    fun ink(i: Int): Int = if (colour) PackInks[i % PackInks.size] else 0xFFF2F2F2.toInt()
    when (file) {
        "shot-2.webp" -> {
            for (i in 0 until 3) {
                val mine = i % 2 == 1
                val left = if (mine) 300f else 40f
                paint.color = if (mine) selected else faded(0xFFFFFFFF.toInt(), 30)
                canvas.drawRoundRect(RectF(left, 40f + i * 80f, left + 320f, 96f + i * 80f), 28f, 28f, paint)
            }
            glassPill(canvas, paint, RectF(18f, 300f, 524f, 410f))
            packIcon(canvas, paint, 76f, 355f, 50f, style, ink(0))
            paint.color = faded(0xFFFFFFFF.toInt(), 70)
            canvas.drawRoundRect(RectF(120f, 346f, 330f, 364f), 9f, 9f, paint)
            packIcon(canvas, paint, 390f, 355f, 50f, style, ink(1))
            packIcon(canvas, paint, 462f, 355f, 50f, style, ink(2))
            paint.color = selected
            canvas.drawCircle(588f, 355f, 54f, paint)
            packIcon(canvas, paint, 588f, 355f, 50f, style, if (colour) PackInks[3] else 0xFFFFFFFF.toInt())
        }
        "shot-3.webp" -> {
            for (row in 0 until 4) {
                for (col in 0 until 6) packIcon(canvas, paint, 85f + col * 98f, 80f + row * 102f, 56f, style, ink(row * 6 + col))
            }
        }
        else -> {
            glassPill(canvas, paint, RectF(22f, 22f, 346f, 128f))
            for (i in 0 until 3) packIcon(canvas, paint, 92f + i * 94f, 75f, 52f, style, ink(i))
            glassPill(canvas, paint, RectF(18f, 238f, 642f, 420f))
            for (i in 0 until 3) packIcon(canvas, paint, 104f + i * 122f, 329f, 58f, style, ink(i + 3))
            paint.color = selected
            canvas.drawCircle(532f, 329f, 74f, paint)
            packIcon(canvas, paint, 532f, 329f, 64f, style, if (colour) PackInks[0] else 0xFFFFFFFF.toInt())
        }
    }
    return bitmap
}

private val EmojiFaces = intArrayOf(
    0xFFFFCC4D.toInt(), 0xFFF4900C.toInt(), 0xFFDD2E44.toInt(), 0xFF5DADEC.toInt(), 0xFF77B255.toInt(), 0xFFAA8ED6.toInt(),
)

/** One round face, flat; a set drawn with an outline gets its edge as well. */
private fun emojiFace(canvas: Canvas, paint: Paint, x: Float, y: Float, radius: Float, color: Int, outlined: Boolean) {
    paint.style = Paint.Style.FILL
    paint.color = color
    canvas.drawCircle(x, y, radius, paint)
    paint.color = 0xFF3B2A1A.toInt()
    canvas.drawCircle(x - radius * 0.34f, y - radius * 0.2f, radius * 0.11f, paint)
    canvas.drawCircle(x + radius * 0.34f, y - radius * 0.2f, radius * 0.11f, paint)
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = radius * 0.1f
    canvas.drawArc(RectF(x - radius * 0.45f, y - radius * 0.3f, x + radius * 0.45f, y + radius * 0.5f), 20f, 140f, false, paint)
    if (outlined) {
        paint.strokeWidth = radius * 0.08f
        canvas.drawCircle(x, y, radius, paint)
    }
    paint.style = Paint.Style.FILL
}

/** An emoji set as a card or a shot: a grid of round faces on a light ground, outlined for OpenMoji's id. */
private fun emojiPicture(id: String, file: String): Bitmap {
    val card = !file.startsWith("shot-")
    val width = if (card) 660 else 360
    val height = if (card) 466 else 640
    val columns = if (card) 5 else 8
    val rows = if (card) 3 else 14
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = 0xFFEEF0F5.toInt()
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    val cell = minOf(width.toFloat() / columns, height.toFloat() / rows)
    for (row in 0 until rows) {
        for (col in 0 until columns) {
            val x = (width - cell * columns) / 2f + cell * (col + 0.5f)
            val y = (height - cell * rows) / 2f + cell * (row + 0.5f)
            emojiFace(canvas, paint, x, y, cell * 0.38f, EmojiFaces[(row * columns + col) % EmojiFaces.size], id.contains("openmoji"))
        }
    }
    return bitmap
}

/** The strip a set's picker cell shows: six faces on a clear ground, as the tool draws one. */
internal fun emojiStrip(id: String): Bitmap {
    val bitmap = Bitmap.createBitmap(656, 96, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    for (i in 0 until 6) emojiFace(canvas, paint, 48f + i * 112f, 48f, 44f, EmojiFaces[(i + id.length) % EmojiFaces.size], id.contains("openmoji"))
    return bitmap
}

private fun glassPill(canvas: Canvas, paint: Paint, rect: RectF) {
    val radius = rect.height() / 2f
    paint.style = Paint.Style.FILL
    paint.color = faded(0xFFFFFFFF.toInt(), 26)
    canvas.drawRoundRect(rect, radius, radius, paint)
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 3f
    paint.color = faded(0xFFFFFFFF.toInt(), 64)
    canvas.drawRoundRect(rect, radius, radius, paint)
    paint.style = Paint.Style.FILL
}

/** One icon in the pack's manner: an outline for Line, a filled disc for Solid, a ring of squares for Pixel. */
private fun packIcon(canvas: Canvas, paint: Paint, x: Float, y: Float, size: Float, style: String, color: Int) {
    paint.color = color
    when (style) {
        "solid" -> canvas.drawCircle(x, y, size * 0.42f, paint)
        "pixel" -> {
            val cell = size / 4f
            for (cx in 0 until 3) {
                for (cy in 0 until 3) {
                    if (cx == 1 && cy == 1) continue
                    val left = x - 1.5f * cell + cx * cell
                    val top = y - 1.5f * cell + cy * cell
                    canvas.drawRect(left, top, left + cell * 0.9f, top + cell * 0.9f, paint)
                }
            }
        }
        else -> {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = size * 0.09f
            canvas.drawCircle(x, y, size * 0.38f, paint)
            canvas.drawLine(x - size * 0.16f, y, x + size * 0.16f, y, paint)
            paint.style = Paint.Style.FILL
        }
    }
}

// ── Updates ──

internal const val SampleNotes = "Liquid Glass keeps text readable on bright wallpapers.\nThe chat list no longer jumps when a message arrives.\nThe settings are rebuilt: every page is one tap down and search finds any setting."

internal fun sampleRelease(notes: String = SampleNotes, version: String = "2.0.2"): Release =
    Release(version, notes, "https://example.invalid/WaThemer-$version.apk", "WaThemer-$version.apk", 31_457_280L)
