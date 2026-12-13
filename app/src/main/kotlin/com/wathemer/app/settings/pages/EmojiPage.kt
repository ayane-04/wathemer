// The Extras > Emoji page: WhatsApp's own emoji or a set from the store or a file, its credits, the way to make one, and the sets this phone keeps.
package com.wathemer.app.settings.pages

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wathemer.app.settings.components.ConfirmDialog
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.prefs.EmojiSetLibrary
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.registry.Setting
import com.wathemer.app.settings.tonal.DialogButtons
import com.wathemer.app.settings.tonal.DialogTextButton
import com.wathemer.app.settings.tonal.Glyph
import com.wathemer.app.settings.tonal.GlyphChip
import com.wathemer.app.settings.tonal.LocalHighlight
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.NoteRow
import com.wathemer.app.settings.tonal.PickCell
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDialog
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalPage
import com.wathemer.app.settings.tonal.TonalType
import com.wathemer.app.settings.tonal.Tone
import com.wathemer.app.settings.tonal.actionRow
import com.wathemer.app.settings.tonal.rememberFlash
import com.wathemer.app.settings.tonal.rememberPref
import com.wathemer.app.settings.tonal.sliderRow
import com.wathemer.app.util.EmojiSets
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where the page reads this phone's sets from; a debug preview supplies its own so no render opens a file. */
internal interface EmojiSetSource {
    fun list(context: Context, prefs: Prefs): List<EmojiSets.Imported>

    /** The set's strip of emoji, shrunk while it still fills a box of [width] by [height] pixels; blocks on a file, so call it off the main thread. */
    fun strip(context: Context, entry: EmojiSets.Imported, width: Int, height: Int): Bitmap?

    /** The set's licence and notice; blocks on a file, so call it off the main thread. */
    fun credits(context: Context, entry: EmojiSets.Imported): EmojiSetLibrary.Credits?
}

private object LiveEmojiSetSource : EmojiSetSource {
    override fun list(context: Context, prefs: Prefs): List<EmojiSets.Imported> = EmojiSetLibrary.list(context, prefs)

    override fun strip(context: Context, entry: EmojiSets.Imported, width: Int, height: Int): Bitmap? = EmojiSetLibrary.preview(context, entry, width, height)

    override fun credits(context: Context, entry: EmojiSets.Imported): EmojiSetLibrary.Credits? = EmojiSetLibrary.credits(context, entry)
}

internal val LocalEmojiSetSource = staticCompositionLocalOf<EmojiSetSource> { LiveEmojiSetSource }

private const val WAE_NOTE = "With WaEnhancer's Disable Default Emojis on, messages keep the phone's emoji."

/** The box, in pixels, a strip is decoded for; a larger preview is shrunk toward it. */
private const val STRIP_PIXELS = 1080
private const val STRIP_HEIGHT_PIXELS = 192

private val StripArtHeight = 64.dp
private val StripInset = 8.dp

/** The selected cell's check badge sits at its top end, so the strip keeps this far from both ends and stays centred. */
private val StripSide = TonalDims.BadgeSize + TonalDims.CellBadgeInset
private val CreditsGap = 14.dp
private val EmojiWord = TextStyle(fontSize = 13.sp, color = TonalColors.Muted)

/** The choice is read when WhatsApp starts, so it needs a restart; the size, and getting, importing or removing a set that is not in use, do not. */
@Composable
fun ExtrasEmojiPage() {
    val host = LocalPageHost.current
    val prefs = host.prefs
    val context = LocalContext.current
    val source = LocalEmojiSetSource.current
    val scope = rememberCoroutineScope()
    var sets by remember { mutableStateOf(source.list(context, prefs)) }
    var chosen by remember { mutableStateOf(EmojiSets.resolve(prefs.emojiSet, sets.map { it.id })) }
    var pendingRemove by remember { mutableStateOf<EmojiSets.Imported?>(null) }
    var credits by remember { mutableStateOf<EmojiSetLibrary.Credits?>(null) }
    val size = rememberPref({ prefs.emojiSize }, { prefs.emojiSize = it })
    val inUse = sets.firstOrNull { it.id == chosen }
    val importer = rememberEmojiSetImport {
        sets = source.list(context, prefs)
        // A pending choice this file's set answers becomes the chosen one.
        chosen = EmojiSets.resolve(prefs.emojiSet, sets.map { it.id })
    }
    // Once the page has slid in, so the guide opens with its figures; reading the table takes long, and never on the main thread.
    LaunchedEffect(Unit) {
        delay(TonalDims.SlideMillis.toLong())
        withContext(Dispatchers.Default) { EmojiGuidePrep.prepare() }
    }

    TonalPage(Screen.ExtrasEmoji) {
        block("sets", settings = listOf(Setting.EMOJI_STYLE)) {
            EmojiChoices(sets, chosen) { id ->
                chosen = id
                // A stored choice for a set this phone lacks reads as WhatsApp, so a tap on it still has to write.
                EmojiSetLibrary.pick(prefs, id)
            }
        }
        group {
            // The size is the set's: WhatsApp's own emoji keep theirs, so the slider greys out while they are chosen.
            sliderRow(
                Setting.EMOJI_SIZE,
                value = { size.value.toFloat() },
                onValueChange = { v ->
                    val step = EmojiSets.SIZE_STEP
                    val percent = EmojiSets.clampSize((v / step).roundToInt() * step)
                    if (percent != size.value) size.set(percent)
                },
                range = EmojiSets.SIZE_MIN.toFloat()..EmojiSets.SIZE_MAX.toFloat(),
                steps = (EmojiSets.SIZE_MAX - EmojiSets.SIZE_MIN) / EmojiSets.SIZE_STEP - 1,
                enabled = { chosen != EmojiSets.DEFAULT },
                valueLabel = { "${it.toInt()}%" },
            )
        }
        note("wae") { if (chosen != EmojiSets.DEFAULT) NoteRow(WAE_NOTE) }
        group {
            actionRow("explore", { "Explore" }, lead = { GlyphChip(Glyph.Store, Tone.forKey("store")) }, setting = Setting.EMOJI_EXPLORE) {
                host.nav.push(Screen.ThemeStoreEmoji)
            }
            actionRow("import", { Setting.EMOJI_IMPORT_SET.title }, glyph = Glyph.Plus, setting = Setting.EMOJI_IMPORT_SET) { importer.start() }
            actionRow("guide", { Screen.ExtrasEmojiGuide.title }, glyph = Glyph.Info) { host.nav.push(Screen.ExtrasEmojiGuide) }
            if (inUse != null) {
                actionRow("credits", { "Credits" }, summary = { "${inUse.name}'s licence and notice" }, glyph = Glyph.Info, setting = Setting.EMOJI_CREDITS) {
                    scope.launch {
                        val found = withContext(Dispatchers.IO) { source.credits(context, inUse) }
                        if (found == null) host.onMessage("Couldn't read the credits of ${inUse.name}.") else credits = found
                    }
                }
            }
        }
        if (sets.isNotEmpty()) {
            heading("Your emoji sets")
            group {
                for (entry in sets) {
                    tile("set:${entry.stamp}") { UserSetRow(entry.name) { pendingRemove = entry } }
                }
            }
        }
    }

    pendingRemove?.let { entry ->
        ConfirmDialog(
            title = "Remove ${entry.name}?",
            body = if (entry.id == chosen) "WhatsApp goes back to its own emoji after a restart." else "",
            confirmLabel = "Remove",
            onConfirm = {
                val wasChosen = EmojiSetLibrary.remove(context, prefs, entry)
                sets = source.list(context, prefs)
                if (wasChosen) chosen = EmojiSets.DEFAULT
                host.onMessage(if (wasChosen) "${entry.name} removed. Emoji reset." else "${entry.name} removed.")
                pendingRemove = null
            },
            onDismiss = { pendingRemove = null },
        )
    }
    credits?.let { EmojiCreditsDialog(it) { credits = null } }
    importer.Dialogs()
}

@Composable
private fun EmojiChoices(sets: List<EmojiSets.Imported>, selected: String, onPick: (String) -> Unit) {
    val flash = rememberFlash(LocalHighlight.current == Setting.EMOJI_STYLE)
    Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(TonalDims.GridGap)) {
        Text(
            Setting.EMOJI_STYLE.title,
            style = TonalType.Heading,
            modifier = Modifier.padding(start = TonalDims.HeadingStart, top = TonalDims.HeadingTop).semantics { heading() },
        )
        PickCell(
            label = EmojiSetLibrary.WHATSAPP,
            selected = selected == EmojiSets.DEFAULT,
            onClick = { onPick(EmojiSets.DEFAULT) },
            artHeight = StripArtHeight,
            flash = { flash.value },
        ) { OwnArt() }
        for (entry in sets) {
            key(entry.stamp) {
                PickCell(
                    label = entry.name,
                    selected = entry.id == selected,
                    onClick = { onPick(entry.id) },
                    artHeight = StripArtHeight,
                    flash = { flash.value },
                ) { StripArt(entry) }
            }
        }
    }
}

/** WhatsApp's own emoji are not ours to draw, so the cell says what it is. */
@Composable
private fun OwnArt() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("WhatsApp's own emoji", style = EmojiWord)
    }
}

/** The set's strip of emoji; the cell keeps its height while the picture decodes, and if it never does. */
@Composable
private fun StripArt(entry: EmojiSets.Imported) {
    val context = LocalContext.current
    val source = LocalEmojiSetSource.current
    val strip by produceState<ImageBitmap?>(null, entry.stamp) {
        value = withContext(Dispatchers.IO) { source.strip(context, entry, STRIP_PIXELS, STRIP_HEIGHT_PIXELS)?.asImageBitmap() }
    }
    strip?.let {
        Image(
            it,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().padding(horizontal = StripSide, vertical = StripInset),
        )
    }
}

/** A set in the list under the picker, with the way to take it out. */
@Composable
private fun UserSetRow(name: String, onRemove: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = TonalDims.RowMin).padding(horizontal = TonalDims.RowPadH),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, style = TonalType.RowTitle, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        TapGlyph(Glyph.Close, "Remove $name", onRemove)
    }
}

/** The set's own notice and licence, as it ships them; Twemoji asks for its credit to be in the app's settings. */
@Composable
internal fun EmojiCreditsDialog(credits: EmojiSetLibrary.Credits, onDismiss: () -> Unit) {
    TonalDialog(onDismiss) {
        Text("Credits", style = TonalType.DialogTitle)
        Column(
            Modifier.weight(1f, fill = false).padding(top = TonalDims.DialogTitleGap).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(CreditsGap),
        ) {
            Text("${credits.name} by ${credits.author}", style = TonalType.RowTitle)
            Text("Licence ${credits.licence}", style = TonalType.RowSub)
            Text(credits.notice, style = TonalType.Note)
            Text(credits.licenceText, style = TonalType.ResultPath)
        }
        DialogButtons(Modifier.padding(top = TonalDims.DialogSupportGap)) { DialogTextButton("OK", onDismiss) }
    }
}
