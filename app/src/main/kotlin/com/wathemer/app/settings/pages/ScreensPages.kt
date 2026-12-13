// The Customize Screens pages: one row per screen, and on each screen's page every option as pictures of its choices.
package com.wathemer.app.settings.pages

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.registry.Setting
import com.wathemer.app.settings.tonal.LocalHighlight
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.NoteRow
import com.wathemer.app.settings.tonal.PickCell
import com.wathemer.app.settings.tonal.PrefValue
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalPage
import com.wathemer.app.settings.tonal.TonalType
import com.wathemer.app.settings.tonal.pageRow
import com.wathemer.app.settings.tonal.rememberFlash
import com.wathemer.app.settings.tonal.rememberPref
import com.wathemer.app.util.Redesign
import com.wathemer.app.util.ScreenOptions

/** Each screen page and the options it holds, in the order the list shows them. */
internal val ScreenAreas: List<Pair<Screen, ScreenOptions.Page>> = listOf(
    Screen.ScreensChats to ScreenOptions.Page.Chats,
    Screen.ScreensUpdates to ScreenOptions.Page.Updates,
    Screen.ScreensNewChat to ScreenOptions.Page.NewChat,
    Screen.ScreensCalls to ScreenOptions.Page.Calls,
    Screen.ScreensCommunities to ScreenOptions.Page.Communities,
    Screen.ScreensSettingsInfo to ScreenOptions.Page.SettingsInfo,
    Screen.ScreensChatScreen to ScreenOptions.Page.ChatScreen,
)

/** Shown under a page while one of its options is greyed out by another's choice. */
private const val GreyedNote = "Greyed out options don't apply to the choice above them."

/** Shown under a page while Cards behind lists is off and greys one of its choices. */
private const val CardsNote = "Greyed out choices need Cards behind lists."

/** Shown under a page while Liquid Glass is off and greys one of its choices. */
private const val GlassNote = "Greyed out options need Liquid Glass."

/** Shown under a page while WhatsApp's redesign has Settings on New and greys the choices built on the older contact picker. */
private const val PickerNote = "Greyed out choices need WhatsApp's older contact picker, which WhatsApp's redesign > Settings > New replaces."

/** Stands in for a screen's summary while Liquid Glass alone keeps all its options from acting. */
private const val NeedsGlass = "Needs Liquid Glass"

/** The search registry holds one entry per option, named from its key. */
internal fun settingOf(option: ScreenOptions.Option): Setting =
    Setting.valueOf("SCREENS_" + option.key.removePrefix("screens_").uppercase())

/** What the rule reads besides the stored choices, taken from prefs once per page. */
private class Switches(val glass: Boolean, val cards: Boolean, val settings: Redesign.Choice, val iosStyle: Boolean)

private fun switchesOf(prefs: Prefs) = Switches(prefs.glassEnabled, prefs.glassTabCards, redesignChoice(prefs, Redesign.SETTINGS), prefs.glassIosStyle)

private fun changed(prefs: Prefs, on: Switches, option: ScreenOptions.Option): Boolean =
    ScreenOptions.changed(option, prefs.screenOption(option.key, option.default), on.glass, on.cards, on.settings, on.iosStyle)

private fun changesLabel(count: Int): String? = when (count) {
    0 -> null
    1 -> "1 option changed"
    else -> "$count options changed"
}

/** How many of a page's options change its screen; its row shows this in place of its summary. */
internal fun changesOnPage(prefs: Prefs, page: ScreenOptions.Page): String? =
    switchesOf(prefs).let { on -> changesLabel(ScreenOptions.onPage(page).count { changed(prefs, on, it) }) }

/** The same count over every page, for the Customize Screens row on the main page. */
internal fun changesInScreens(prefs: Prefs): String? =
    switchesOf(prefs).let { on -> changesLabel(ScreenOptions.ALL.count { changed(prefs, on, it) }) }

@Composable
fun GlassScreensPage() {
    val prefs = LocalPageHost.current.prefs
    val on = switchesOf(prefs)
    TonalPage(Screen.GlassScreens) {
        group {
            pageRow(Screen.GlassTabOrder, summary = { tabOrderSummary(prefs) })
            pageRow(Screen.ScreensRedesign, summary = { redesignSummary(prefs) })
        }
        group {
            for ((screen, page) in ScreenAreas) {
                val needsGlass = ScreenOptions.pageNeedsGlass(page, on.glass, on.cards, on.settings)
                pageRow(screen, summary = { if (needsGlass) NeedsGlass else changesOnPage(prefs, page) ?: screen.summary }, dimmed = { needsGlass })
            }
        }
    }
}

@Composable
fun ScreensAreaPage(screen: Screen) {
    val page = ScreenAreas.first { it.first == screen }.second
    val prefs = LocalPageHost.current.prefs
    val options = remember(page) { ScreenOptions.onPage(page) }
    val values = options.map { o ->
        rememberPref({ ScreenOptions.valid(o, prefs.screenOption(o.key, o.default)) }, { prefs.setScreenOption(o.key, it, o.default) })
    }
    val unmet: (List<Pair<ScreenOptions.Option, Set<String>>>?) -> Boolean = { needs ->
        needs.orEmpty().any { (needed, choices) ->
            options.indexOf(needed).takeIf { it >= 0 }?.let { values[it].value !in choices } ?: false
        }
    }
    val greyed: (ScreenOptions.Option) -> Boolean = { o -> unmet(ScreenOptions.NEEDS[o]) }
    val cellGreyed: (ScreenOptions.Option, ScreenOptions.Choice) -> Boolean = { o, c -> unmet(ScreenOptions.CHOICE_NEEDS[o to c.id]) }
    val iosStyle = prefs.glassIosStyle
    val on = switchesOf(prefs)
    // The same rule the hooks give way by, so a greyed cell is one they set aside.
    val lacks: (ScreenOptions.Option, ScreenOptions.Choice) -> ScreenOptions.Need? =
        { o, c -> ScreenOptions.unmet(o, c.id, on.glass, on.cards, on.settings) }
    val missing = options.flatMap { o ->
        o.choices.filter { it.id != ScreenOptions.offTwin(o, iosStyle) }.mapNotNull { lacks(o, it) }
    }.toSet()
    TonalPage(screen) {
        options.forEachIndexed { i, option ->
            val stopped = ScreenOptions.blocker(option, on.glass, on.cards, on.settings) != null
            block(option.key, settings = listOf(settingOf(option))) {
                OptionBlock(option, values[i], greyed(option) || stopped, ScreenOptions.offTwin(option, iosStyle)) { c ->
                    cellGreyed(option, c) || lacks(option, c) != null
                }
            }
        }
        note("greyed") { if (options.any { o -> greyed(o) || o.choices.any { c -> cellGreyed(o, c) } }) NoteRow(GreyedNote) }
        note("glass") { if (ScreenOptions.Need.GLASS in missing) NoteRow(GlassNote) }
        note("cards") { if (ScreenOptions.Need.CARDS in missing) NoteRow(CardsNote) }
        note("picker") { if (ScreenOptions.Need.OLD_PICKER in missing) NoteRow(PickerNote) }
    }
}

private fun columnsOf(count: Int): Int = if (count <= 2 || count == 4) 2 else 3

/** A search hit tints the cells; [greyed] or [cellGreyed] dims them and takes no touch. */
@Composable
private fun OptionBlock(
    option: ScreenOptions.Option,
    value: PrefValue<String>,
    greyed: Boolean,
    twin: String?,
    cellGreyed: (ScreenOptions.Choice) -> Boolean,
) {
    val choices = remember(option, twin) { option.choices.filter { it.id != twin } }
    val columns = columnsOf(choices.size)
    val setting = remember(option) { settingOf(option) }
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
            option.title,
            style = TonalType.Heading,
            modifier = Modifier.padding(start = TonalDims.HeadingStart, top = TonalDims.HeadingTop).semantics { heading() },
        )
        for (row in choices.chunked(columns)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(TonalDims.GridGap)) {
                for (c in 0 until columns) {
                    val choice = row.getOrNull(c)
                    if (choice == null) {
                        Spacer(Modifier.weight(1f))
                    } else {
                        val off = cellGreyed(choice)
                        val cellDim = animateFloatAsState(
                            targetValue = if (off) TonalDims.DimmedAlpha else 1f,
                            animationSpec = tween(TonalDims.DimMillis, easing = TonalDims.Emphasized),
                            label = "cellDim",
                        )
                        PickCell(
                            label = choice.label,
                            selected = value.value == choice.id || (choice.id == "off" && value.value == twin),
                            onClick = { if (value.value != choice.id) value.set(choice.id) },
                            modifier = Modifier.weight(1f).graphicsLayer { alpha = cellDim.value },
                            artHeight = Dp.Unspecified,
                            flash = { flash.value },
                            labelLines = if (columns == 2) 1 else 2,
                            enabled = !greyed && !off,
                        ) { ChoicePicture(option, choice) }
                    }
                }
            }
        }
    }
}

private val MissingArt = 96.dp

/** The choice's picture from the app's drawables, as tall as its own shape; until one exists its label stands in. */
@Composable
private fun ChoicePicture(option: ScreenOptions.Option, choice: ScreenOptions.Choice) {
    val context = LocalContext.current
    val iosStyle = LocalPageHost.current.prefs.glassIosStyle
    // Off is the glass style's own look, so it shows the picture of the choice that look equals.
    val look = if (choice.id == "off") ScreenOptions.offTwin(option, iosStyle) else null
    val name = ScreenOptions.previewName(option, look ?: choice.id)
    val id = remember(name) { context.resources.getIdentifier(name, "drawable", context.packageName) }
    if (id != 0) {
        val inset = TonalDims.CellArtInset
        Image(
            painterResource(id),
            contentDescription = null,
            contentScale = ContentScale.FillWidth,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = inset, top = inset, end = inset)
                .clip(RoundedCornerShape(TonalDims.CellArtRadius))
                .drawWithContent {
                    drawContent()
                    // A hairline over the picture, as the list rows' thumbnails wear, so a dark picture keeps its edge on the dark tile.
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
    } else {
        Box(Modifier.fillMaxWidth().height(MissingArt), contentAlignment = Alignment.Center) {
            Text(choice.label, style = TonalType.PickLabel)
        }
    }
}
