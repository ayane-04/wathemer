// The Extras pages: Fonts, Icons, Effects and WaEnhancer, with the bundled font list and the label the font rows share.
package com.wathemer.app.settings.pages

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wathemer.app.R
import com.wathemer.app.settings.components.ConfirmDialog
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.prefs.ChatWallpaperLibrary
import com.wathemer.app.settings.prefs.IconPackLibrary
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.registry.Setting
import com.wathemer.app.settings.tonal.Glyph
import com.wathemer.app.settings.tonal.GlyphChip
import com.wathemer.app.settings.tonal.GroupScope
import com.wathemer.app.settings.tonal.LocalHighlight
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.NoteRow
import com.wathemer.app.settings.tonal.PickCell
import com.wathemer.app.settings.tonal.PrefValue
import com.wathemer.app.settings.tonal.SideSwitch
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalPage
import com.wathemer.app.settings.tonal.TonalType
import com.wathemer.app.settings.tonal.Tone
import com.wathemer.app.settings.tonal.actionRow
import com.wathemer.app.settings.tonal.pageRow
import com.wathemer.app.settings.tonal.pickerRow
import com.wathemer.app.settings.tonal.rememberFlash
import com.wathemer.app.settings.tonal.rememberPref
import com.wathemer.app.settings.tonal.sliderRow
import com.wathemer.app.settings.tonal.switchRow
import com.wathemer.app.util.IconBalance
import com.wathemer.app.util.IconPacks
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ── Extras ──

/** Everything here is read once at hook install, so changes need a WhatsApp restart. */
@Composable
fun ExtrasPage() {
    val prefs = LocalPageHost.current.prefs
    TonalPage(Screen.Extras) {
        group {
            pageRow(Screen.ExtrasFonts, state = { fontLabel(prefs) })
            pageRow(Screen.ExtrasIcons, state = { iconPackLabel(prefs) })
            pageRow(Screen.ExtrasEffects)
            pageRow(Screen.ExtrasWae)
        }
    }
}

// ── Fonts ──

@Composable
fun ExtrasFontsPage() {
    val host = LocalPageHost.current
    val prefs = host.prefs
    val mono = rememberPref({ prefs.fontMapMonospace }, { prefs.fontMapMonospace = it })
    TonalPage(Screen.ExtrasFonts) {
        group {
            pickerRow(Setting.FONTS_TYPEFACE, value = { fontLabel(prefs) }) { host.nav.push(Screen.FontPicker) }
            switchRow(Setting.FONTS_ALSO_RESTYLE_MONOSPACE, checked = { mono.value }, onCheckedChange = { mono.set(it) })
        }
    }
}

/** Bundled ofl fonts. `id` must match res/font/<id>_regular.ttf because the hook resolves by name. */
internal data class FontChoice(val id: String, val label: String, val res: Int)

internal val FONT_CHOICES = listOf(
    FontChoice("inter",   "Inter",         R.font.inter_regular),
    FontChoice("poppins", "Poppins",       R.font.poppins_regular),
    FontChoice("nunito",  "Nunito",        R.font.nunito_regular),
    FontChoice("rubik",   "Rubik",         R.font.rubik_regular),
    FontChoice("lato",    "Lato",          R.font.lato_regular),
    FontChoice("lora",    "Lora (serif)",  R.font.lora_regular),
    FontChoice("arvo",    "Arvo (serif)",  R.font.arvo_regular),
)

internal const val FONT_SAMPLE = "The quick brown fox 1234"

/** The face the Fonts rows name, read from prefs each time a page opens. */
internal fun fontLabel(prefs: Prefs): String {
    val fontChoice = prefs.customFont
    return when {
        fontChoice.isBlank() -> "System default"
        fontChoice == "user" -> prefs.fontUserName.ifBlank { "Your font" }
        else -> FONT_CHOICES.firstOrNull { it.id == fontChoice }?.label ?: fontChoice
    }
}

// ── Icons, Effects and WaEnhancer ──

/** The pack the Icons row names, read from prefs each time a page opens; a choice not imported reads as Default. */
internal fun iconPackLabel(prefs: Prefs): String {
    val chosen = prefs.iconPack
    return IconPacks.parseImported(prefs.iconPacks).firstOrNull { it.id == chosen }?.name ?: "Default"
}

/** One choice in the picker; [imported] is null for Default. */
private class IconChoice(val id: String, val label: String, val imported: IconPacks.Imported?)

private val IconWord = TextStyle(fontSize = 13.sp, color = TonalColors.Muted)

/** Everything here is read when WhatsApp starts, so changes need a restart. */
@Composable
fun ExtrasIconsPage() {
    val host = LocalPageHost.current
    val prefs = host.prefs
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var importing by remember { mutableStateOf(false) }
    var imported by remember { mutableStateOf(IconPackLibrary.list(context, prefs)) }
    var chosen by remember { mutableStateOf(IconPacks.resolve(prefs.iconPack, imported.map { it.id })) }
    var pendingRemove by remember { mutableStateOf<IconPacks.Imported?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null || importing) return@rememberLauncherForActivityResult
        importing = true
        scope.launch {
            // Off main: the picker accepts any file of any size, and the copy and the decode of every icon both block.
            val result = withContext(Dispatchers.IO) { IconPackLibrary.import(context, prefs, uri) }
            importing = false
            when (result) {
                is IconPackLibrary.ImportResult.Done -> {
                    imported = IconPackLibrary.list(context, prefs)
                    // A pending choice this file's pack answers becomes the chosen one.
                    chosen = IconPacks.resolve(prefs.iconPack, imported.map { it.id })
                    val name = result.entry.name
                    val more = result.problems.size - 1
                    when {
                        result.problems.isEmpty() -> host.onMessage(if (result.replaced) "$name updated." else "$name added.")
                        else -> host.onLongMessage("$name added. ${result.problems.first()}" + if (more > 0) " And $more more." else "")
                    }
                }
                is IconPackLibrary.ImportResult.Refused -> host.onLongMessage(result.reason)
                IconPackLibrary.ImportResult.Unreadable -> host.onMessage("Couldn't read that file.")
                IconPackLibrary.ImportResult.TooLarge -> host.onMessage("That file is too big for an icon pack.")
                IconPackLibrary.ImportResult.Full -> host.onMessage("You can keep ${IconPacks.MAX_IMPORTED} icon packs. Remove one first.")
            }
        }
    }

    val choices = listOf(IconChoice(IconPacks.DEFAULT, "Default", null)) + imported.map { IconChoice(it.id, it.name, it) }
    val tabSize = rememberPref({ prefs.iconSizeTab }, { prefs.iconSizeTab = it })
    val appSize = rememberPref({ prefs.iconSizeApp }, { prefs.iconSizeApp = it })

    TonalPage(Screen.ExtrasIcons) {
        block("packs", settings = listOf(Setting.ICONS_ICON_PACK)) {
            IconPackChoices(choices, chosen) { id ->
                chosen = id
                // Default shows for a stored choice that is not imported yet, so a tap on it still has to write.
                if (prefs.iconPack != id) prefs.iconPack = id
            }
        }
        group {
            // The sizes are a pack's: WhatsApp's own icons are left as they are, so both sliders grey out with Default.
            iconSizeSlider(Setting.ICONS_TAB_BAR_ICON_SIZE, tabSize) { chosen != IconPacks.DEFAULT }
            iconSizeSlider(Setting.ICONS_ICON_SIZE, appSize) { chosen != IconPacks.DEFAULT }
        }
        group {
            actionRow("explore", { "Explore" }, lead = { GlyphChip(Glyph.Store, Tone.forKey("store")) }, setting = Setting.ICONS_EXPLORE) {
                host.nav.push(Screen.ThemeStoreIcons)
            }
            actionRow("import", { "Import icon pack" }, glyph = Glyph.Plus, setting = Setting.ICONS_IMPORT_PACK) {
                if (!importing) picker.launch("*/*")
            }
        }
        if (imported.isNotEmpty()) {
            heading("Your icon packs")
            group {
                for (entry in imported) {
                    tile("pack:${entry.stamp}") { UserPackRow(entry.name) { pendingRemove = entry } }
                }
            }
        }
    }

    pendingRemove?.let { entry ->
        ConfirmDialog(
            title = "Remove ${entry.name}?",
            body = "",
            confirmLabel = "Remove",
            onConfirm = {
                val wasChosen = IconPackLibrary.remove(context, prefs, entry)
                imported = IconPackLibrary.list(context, prefs)
                if (wasChosen) chosen = IconPacks.DEFAULT
                host.onMessage(if (wasChosen) "${entry.name} removed. Icons reset." else "${entry.name} removed.")
                pendingRemove = null
            },
            onDismiss = { pendingRemove = null },
        )
    }
}

private fun GroupScope.iconSizeSlider(setting: Setting, value: PrefValue<Int>, enabled: () -> Boolean) {
    val step = IconBalance.SIZE_STEP
    sliderRow(
        setting,
        value = { value.value.toFloat() },
        onValueChange = { value.set(IconBalance.clampSize((it / step).roundToInt() * step)) },
        range = IconBalance.SIZE_MIN.toFloat()..IconBalance.SIZE_MAX.toFloat(),
        steps = (IconBalance.SIZE_MAX - IconBalance.SIZE_MIN) / step - 1,
        enabled = enabled,
        valueLabel = { "${it.toInt()}%" },
    )
}

@Composable
private fun IconPackChoices(choices: List<IconChoice>, selected: String, onPick: (String) -> Unit) {
    val flash = rememberFlash(LocalHighlight.current == Setting.ICONS_ICON_PACK)
    Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(TonalDims.GridGap)) {
        Text(
            Setting.ICONS_ICON_PACK.title,
            style = TonalType.Heading,
            modifier = Modifier.padding(start = TonalDims.HeadingStart, top = TonalDims.HeadingTop).semantics { heading() },
        )
        for (row in choices.chunked(TonalDims.GridColumns)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(TonalDims.GridGap)) {
                for (c in 0 until TonalDims.GridColumns) {
                    val item = row.getOrNull(c)
                    if (item == null) {
                        Spacer(Modifier.weight(1f))
                    } else {
                        PickCell(
                            label = item.label,
                            selected = item.id == selected,
                            onClick = { onPick(item.id) },
                            modifier = Modifier.weight(1f),
                            artHeight = Dp.Unspecified,
                            flash = { flash.value },
                        ) { IconPackArt(item) }
                    }
                }
            }
        }
    }
}

/** The size the packs' pictures are drawn at, so every cell in a row is as tall as its neighbours. */
private const val PACK_PICTURE_ASPECT = 330f / 233f

private val MissingPictureHeight = 96.dp

/** A choice's picture: Default's from the app or the imported pack's own; the label stands in until there is one. */
@Composable
private fun IconPackArt(item: IconChoice) {
    val context = LocalContext.current
    val entry = item.imported
    val painter: Painter? = if (entry != null) {
        val picture by produceState<ImageBitmap?>(null, entry.stamp) {
            value = withContext(Dispatchers.IO) { IconPackLibrary.preview(context, entry, 480)?.asImageBitmap() }
        }
        picture?.let { BitmapPainter(it) }
    } else {
        // Only Default reaches here: every other choice is an imported pack.
        val name = IconPacks.previewName(item.id.ifEmpty { "default" })
        val res = remember(name) { context.resources.getIdentifier(name, "drawable", context.packageName) }
        if (res != 0) painterResource(res) else null
    }
    if (painter == null) {
        Box(Modifier.fillMaxWidth().height(MissingPictureHeight), contentAlignment = Alignment.Center) {
            Text(item.label, style = IconWord)
        }
        return
    }
    val inset = TonalDims.CellArtInset
    Image(
        painter,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = inset, top = inset, end = inset)
            .aspectRatio(PACK_PICTURE_ASPECT)
            .clip(RoundedCornerShape(TonalDims.CellArtRadius))
            .drawWithContent {
                drawContent()
                // A hairline over the picture, as the other pickers' pictures wear, so a dark one keeps its edge on the dark tile.
                val w = TonalDims.RingWidth.toPx()
                drawRoundRect(
                    color = TonalColors.Line9,
                    topLeft = Offset(w / 2f, w / 2f),
                    size = Size(size.width - w, size.height - w),
                    cornerRadius = CornerRadius(TonalDims.CellArtRadius.toPx() - w / 2f),
                    style = Stroke(w),
                )
            },
    )
}

/** An imported pack in the list under the picker, with the way to take it out. */
@Composable
private fun UserPackRow(name: String, onRemove: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = TonalDims.RowMin).padding(horizontal = TonalDims.RowPadH),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, style = TonalType.RowTitle, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        TapGlyph(Glyph.Close, "Remove $name", onRemove)
    }
}

@Composable
fun ExtrasEffectsPage() {
    val prefs = LocalPageHost.current.prefs
    val snow = rememberPref({ prefs.effectSnow }, { prefs.effectSnow = it })
    val messageFx = rememberPref({ prefs.messageEffects }, { prefs.messageEffects = it })
    val everyTime = rememberPref({ prefs.messageEffectsEveryTime }, { prefs.messageEffectsEveryTime = it })
    val wallpaper = rememberPref({ prefs.reactWallpaper }, { prefs.reactWallpaper = it })
    val bubbleGlint = rememberPref({ prefs.reactBubbleGlint }, { prefs.reactBubbleGlint = it })
    val composerGlint = rememberPref({ prefs.reactComposerGlint }, { prefs.reactComposerGlint = it })
    val chatsList = rememberPref({ prefs.reactChatsList }, { prefs.reactChatsList = it })
    val groups = rememberPref({ prefs.reactGroups }, { prefs.reactGroups = it })
    val rate = rememberPref({ prefs.reactRate }, { prefs.reactRate = it })
    // The wallpaper reaction and both glints are AGSL; the rest of the page works on any Android.
    val agsl = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    // A wallpaper is there to react when the global one is set or any chat has its own; the file list is read once on entry, as the Wallpaper page does.
    val context = LocalContext.current
    val chatWallpapers = remember { ChatWallpaperLibrary.list(context, prefs).isNotEmpty() }
    val wallpaperReady = prefs.wallpaperEnabled && (!prefs.wallpaperPath.isNullOrBlank() || chatWallpapers)
    TonalPage(Screen.ExtrasEffects) {
        group {
            switchRow(Setting.FX_SNOWFALL, checked = { snow.value }, onCheckedChange = { snow.set(it) })
            switchRow(Setting.FX_MESSAGE_EFFECTS, checked = { messageFx.value }, onCheckedChange = { messageFx.set(it) })
            switchRow(
                Setting.FX_EVERY_TIME, checked = { everyTime.value }, onCheckedChange = { everyTime.set(it) },
                enabled = { messageFx.value },
            )
        }
        heading("When a message arrives")
        block("reactWallpaper", settings = listOf(Setting.FX_REACT_WALLPAPER)) {
            ReactionChoices(Setting.FX_REACT_WALLPAPER, ReactionLabels, Prefs.REACT_WALLPAPER_IDS, wallpaper, greyed = !agsl || !wallpaperReady)
        }
        group {
            // The glints draw on Liquid Glass, so they grey out without it and keep their stored choice.
            switchRow(
                Setting.FX_BUBBLE_GLINT, checked = { bubbleGlint.value }, onCheckedChange = { bubbleGlint.set(it) },
                enabled = { agsl && prefs.glassEnabled && prefs.glassBubbles },
            )
            switchRow(
                Setting.FX_COMPOSER_GLINT, checked = { composerGlint.value }, onCheckedChange = { composerGlint.set(it) },
                enabled = { agsl && prefs.glassEnabled },
            )
            switchRow(Setting.FX_CHATS_LIST, checked = { chatsList.value }, onCheckedChange = { chatsList.set(it) })
            switchRow(Setting.FX_IN_GROUPS, checked = { groups.value }, onCheckedChange = { groups.set(it) })
        }
        block("reactRate", settings = listOf(Setting.FX_HOW_OFTEN)) {
            RateChoice(rate)
        }
        note("reactAndroid") { if (!agsl) NoteRow("The wallpaper reaction and the glints need Android 13 or newer.") }
        note("reactNeedsWallpaper") { if (agsl && !wallpaperReady) NoteRow("The wallpaper reaction needs a WaThemer wallpaper.") }
        note("reactGlass") {
            if (agsl && !prefs.glassEnabled) NoteRow("The glints need Liquid Glass to be on.")
            else if (agsl && !prefs.glassBubbles) NoteRow("Bubble glint also needs Glass for bubbles.")
        }
    }
}

/** The wallpaper reactions' names on the page, in the order of [Prefs.REACT_WALLPAPER_IDS]. */
private val ReactionLabels = listOf("Off", "Ripple", "Heat shimmer", "Wobble", "Breath", "Nudge")

/** [greyed] dims the cells and takes no touch. */
@Composable
private fun ReactionChoices(setting: Setting, labels: List<String>, ids: List<String>, value: PrefValue<String>, greyed: Boolean) {
    val flash = rememberFlash(LocalHighlight.current == setting)
    val dim = animateFloatAsState(
        targetValue = if (greyed) TonalDims.DimmedAlpha else 1f,
        animationSpec = tween(TonalDims.DimMillis, easing = TonalDims.Emphasized),
        label = "dim",
    )
    Column(
        Modifier.fillMaxWidth().graphicsLayer { alpha = dim.value }.selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(TonalDims.GridGap),
    ) {
        Text(
            setting.title,
            style = TonalType.Heading,
            modifier = Modifier.padding(start = TonalDims.HeadingStart, top = TonalDims.HeadingTop).semantics { heading() },
        )
        for (row in ids.indices.chunked(3)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(TonalDims.GridGap)) {
                for (c in 0 until 3) {
                    val i = row.getOrNull(c)
                    if (i == null) {
                        Spacer(Modifier.weight(1f))
                    } else {
                        PickCell(
                            label = labels[i],
                            selected = value.value == ids[i],
                            onClick = { if (value.value != ids[i]) value.set(ids[i]) },
                            modifier = Modifier.weight(1f),
                            artHeight = Dp.Unspecified,
                            flash = { flash.value },
                            labelLines = 2,
                            enabled = !greyed,
                        ) {}
                    }
                }
            }
        }
    }
}

/** How often a reaction may start, in one pill. */
@Composable
private fun RateChoice(rate: PrefValue<String>) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(TonalDims.GridGap)) {
        Text(
            Setting.FX_HOW_OFTEN.title,
            style = TonalType.Heading,
            modifier = Modifier.padding(start = TonalDims.HeadingStart, top = TonalDims.HeadingTop).semantics { heading() },
        )
        SideSwitch(RateLabels, if (rate.value == Prefs.REACT_EVERY_15S) 1 else 0) { rate.set(if (it == 1) Prefs.REACT_EVERY_15S else Prefs.REACT_EVERY_MESSAGE) }
    }
}

private val RateLabels = listOf("Every message", "Every 15 seconds")

@Composable
fun ExtrasWaePage() {
    val prefs = LocalPageHost.current.prefs
    val waeCompat = rememberPref({ prefs.waeCompat }, { prefs.waeCompat = it })
    TonalPage(Screen.ExtrasWae) {
        group {
            switchRow(Setting.WAE_COMPATIBILITY, checked = { waeCompat.value }, onCheckedChange = { waeCompat.set(it) })
        }
    }
}
