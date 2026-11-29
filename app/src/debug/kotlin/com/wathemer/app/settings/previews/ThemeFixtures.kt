// Debug only: the plain data the Themes, Store and Updates previews draw, so none of them reads a library, a session or the network.
package com.wathemer.app.settings.previews

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import com.wathemer.app.settings.pages.StoreSource
import com.wathemer.app.settings.prefs.BubbleStyles
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.prefs.ThemeBubbles
import com.wathemer.app.settings.prefs.ThemeDoc
import com.wathemer.app.settings.prefs.ThemeFont
import com.wathemer.app.settings.prefs.ThemeFontKind
import com.wathemer.app.settings.prefs.ThemeGlass
import com.wathemer.app.settings.prefs.ThemeLibrary
import com.wathemer.app.settings.prefs.ThemeStoreRef
import com.wathemer.app.settings.prefs.ThemeTicks
import com.wathemer.app.settings.prefs.ThemeWallpaper
import com.wathemer.app.store.StoreAsset
import com.wathemer.app.store.StoreCategory
import com.wathemer.app.store.StoreIndex
import com.wathemer.app.store.StorePreview
import com.wathemer.app.store.StoreRepository
import com.wathemer.app.store.StoreSession
import com.wathemer.app.store.StoreTheme
import com.wathemer.app.update.Release
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset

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

internal val SampleCategories = listOf(StoreCategory("colours", "Colours"), StoreCategory("glass", "Liquid Glass"))

private fun asset(id: String, kind: String) = StoreAsset("themes/$id/1/$kind.webp", "$id-$kind")

internal fun sampleTheme(
    id: String,
    name: String,
    author: String,
    category: String,
    carries: Set<String> = emptySet(),
    version: Int = 1,
    usable: Boolean = true,
    shots: Int = 3,
    description: String = "A dark look with a warm accent, made to sit under the glass.",
    size: Long = 1_850_000L,
    updated: String = "2026-11-02",
): StoreTheme = StoreTheme(
    id = id,
    version = version,
    name = name,
    author = author,
    description = description,
    category = category,
    added = "2026-10-01",
    updated = updated,
    format = 1,
    minApp = 1,
    carries = carries,
    tags = emptyList(),
    fileUrl = "https://example.invalid/$id.wathemer",
    fileSize = size,
    fileSha256 = id,
    thumb = asset(id, "thumb"),
    shots = (1..shots).map { asset(id, "shot$it") },
    previewHeader = null,
    previewWallpaper = null,
    usable = usable,
)

// The three themes of the mockup's store page.
internal val SampleStoreThemes = listOf(
    sampleTheme("blood-city", "Blood City", "WaThemer", "colours", setOf("wallpaper")),
    sampleTheme("midnight-teal", "Midnight Teal", "ayane-04", "colours"),
    sampleTheme("sakura", "Sakura", "WaThemer", "glass", setOf("wallpaper", "font", "glass")),
)

internal fun sampleIndex(themes: List<StoreTheme> = SampleStoreThemes, expires: String = "2999-01-01", generated: String = "2026-11-20T10:00:00Z"): StoreIndex =
    StoreIndex("wathemer/themes", 7, generated, expires, emptySet(), SampleCategories, themes)

internal fun sampleView(
    index: StoreIndex? = sampleIndex(),
    status: StoreSession.Status = StoreSession.Status.Idle,
    checkedAt: Long = SampleDay,
): StoreSession.View = StoreSession.View(index?.let { StoreRepository.Loaded(it, checkedAt) }, status)

// A saved copy of a store theme, at the version given: Saved when it is the current one, Update when it is older.
internal fun savedCopy(theme: StoreTheme, version: Int, stamp: Int = 10): ThemeLibrary.Slot =
    sampleSlot(stamp, sampleDoc(theme.name, 0xFFC95548.toInt(), 0xFF0A0A0A.toInt(), 0xFFFFFFFF.toInt(), colours = 3, store = ThemeStoreRef(theme.id, version)))

// The header a store theme's page shows its contents from: colours, a wallpaper, glass, a font, a bubble shape, ticks and two switches.
internal fun richDoc(name: String): ThemeDoc = ThemeDoc(
    name = name,
    createdAt = SampleDay,
    appVersion = "",
    colors = mapOf(Prefs.KEY_PRIMARY to 0xFFB0303A.toInt(), Prefs.KEY_BACKGROUND to 0xFF0C0607.toInt(), Prefs.KEY_TEXT to 0xFFF4E6E6.toInt()),
    wallpaper = ThemeWallpaper(hasImage = true, enabled = true, dim = 35, blur = 0),
    bubbles = ThemeBubbles(BubbleStyles.ALL[0].asset, BubbleStyles.ALL[0].asset),
    flags = mapOf(Prefs.KEY_IOS_ICON_PACK to true, Prefs.KEY_EFFECT_SNOW to true),
    font = ThemeFont(ThemeFontKind.BUILTIN, "inter", "", false),
    glass = ThemeGlass(
        blur = 9, tint = 8, displace = 25, bevel = 20, radius = 20, gamma = 75, rim = 13, rimWidth = 2, rimAngle = 90,
        bubbleMerge = true, enabled = true,
    ),
    ticks = ThemeTicks("tick_12"),
)

// A header with colours alone, so the page lists one item and no "+N more".
internal fun plainDoc(name: String): ThemeDoc = sampleDoc(name, 0xFF2BA89A.toInt(), 0xFF061012.toInt(), 0xFFE6F4F2.toInt())

/** Pictures drawn on the spot and headers handed over as data, so a render of the store never asks the network for either. */
internal class SampleStoreSource(private val docOf: (StoreTheme) -> ThemeDoc? = { richDoc(it.name) }) : StoreSource {
    private val pictures = HashMap<String, Bitmap>()

    override fun cachedImage(asset: StoreAsset, width: Int): Bitmap? = picture(asset)

    override suspend fun image(context: Context, asset: StoreAsset, width: Int, height: Int): Bitmap? = picture(asset)

    override fun preview(context: Context, theme: StoreTheme): StorePreview.Ready? = docOf(theme)?.let { StorePreview.Ready(it, null) }

    // A phone screen in the theme's colours: a gradient, a header bar and three bubbles.
    private fun picture(asset: StoreAsset): Bitmap = pictures.getOrPut(asset.sha256) {
        val seed = asset.sha256.hashCode()
        val hue = ((seed % 360) + 360) % 360
        val top = android.graphics.Color.HSVToColor(floatArrayOf(hue.toFloat(), 0.55f, 0.70f))
        val bottom = android.graphics.Color.HSVToColor(floatArrayOf(hue.toFloat(), 0.60f, 0.10f))
        val w = 360
        val h = 640
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), top, bottom, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        paint.shader = null
        paint.color = 0x33FFFFFF
        canvas.drawRect(0f, 0f, w.toFloat(), 90f, paint)
        for ((i, y) in listOf(170f, 300f, 430f).withIndex()) {
            val right = i % 2 == 1
            paint.color = if (right) 0x66FFFFFF else 0x33000000
            val left = if (right) 120f else 28f
            canvas.drawRoundRect(RectF(left, y, left + 210f, y + 80f), 28f, 28f, paint)
        }
        bitmap
    }
}

// ── Updates ──

internal const val SampleNotes = "Liquid Glass keeps text readable on bright wallpapers.\nThe chat list no longer jumps when a message arrives.\nThe settings are rebuilt: every page is one tap down and search finds any setting."

internal fun sampleRelease(notes: String = SampleNotes, version: String = "2.0.2"): Release =
    Release(version, notes, "https://example.invalid/WaThemer-$version.apk", "WaThemer-$version.apk", 31_457_280L)
