// WhatsApp's redesign page: each row Default, Classic or New in one pill, stored on this phone for WhatsApp to read at start.
package com.wathemer.app.settings.pages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.registry.Setting
import com.wathemer.app.settings.tonal.FlashStart
import com.wathemer.app.settings.tonal.LocalHighlight
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.NoteRow
import com.wathemer.app.settings.tonal.PrefValue
import com.wathemer.app.settings.tonal.SideSwitch
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalPage
import com.wathemer.app.settings.tonal.TonalType
import com.wathemer.app.settings.tonal.rememberFlash
import com.wathemer.app.settings.tonal.rememberPref
import com.wathemer.app.util.Redesign

/** The setting search finds a row by, and the line under its title saying what New does. */
private class RowSpec(val setting: Setting, val newLine: String)

private val Specs: Map<String, RowSpec> = mapOf(
    Redesign.TAB_BAR.key to RowSpec(Setting.REDESIGN_TAB_BAR, "Floats above the list, icons only, shrinks as you scroll"),
    Redesign.SETTINGS.key to RowSpec(Setting.REDESIGN_SETTINGS, "Rounded groups on Settings pages, in search and in contact pickers"),
    Redesign.CHAT_BAR.key to RowSpec(Setting.REDESIGN_CHAT_BAR, "The message on its own row, the buttons below it"),
    Redesign.TRAY.key to RowSpec(Setting.REDESIGN_TRAY, "A floating strip of emoji, GIF and sticker packs"),
    Redesign.CONTACTS_TAB.key to RowSpec(Setting.REDESIGN_CONTACTS_TAB, "A Contacts tab where Communities is"),
    Redesign.BUTTONS.key to RowSpec(Setting.REDESIGN_BUTTONS, "Buttons change shape when pressed"),
)

private const val MeaningNote = "Default follows what WhatsApp turns on for your account. Classic keeps today's look. New turns WhatsApp's redesign on early."

/** Shown while Liquid Glass is on, which holds five of the rows at Classic. */
private const val GlassNote = "With Liquid Glass on, Default keeps the layout the glass is made for. New waits until the glass is made for it."

/** Shown under the Tab bar row while Liquid Glass is off; under glass the guard decides and WaEnhancer's option does nothing. */
private const val WaeNote = "WaEnhancer's Native floating navigation also turns the floating tab bar on. Default leaves that to WaEnhancer; Classic and New decide it."

/** The row's stored choice; Default for a row never written or holding something else. */
internal fun redesignChoice(prefs: Prefs, row: Redesign.Row): Redesign.Choice =
    Redesign.Choice.of(prefs.screenOption(row.key, Redesign.Choice.DEFAULT.id))

/** The Customize Screens row's text: how many rows act differently from Default, else what the page holds. */
internal fun redesignSummary(prefs: Prefs): String {
    val glass = prefs.glassEnabled
    return when (val n = Redesign.ROWS.count { Redesign.changed(it, redesignChoice(prefs, it), glass) }) {
        0 -> Screen.ScreensRedesign.summary
        1 -> "1 row changed"
        else -> "$n rows changed"
    }
}

@Composable
fun RedesignPage() {
    val prefs = LocalPageHost.current.prefs
    val glass = prefs.glassEnabled
    val choices = Redesign.ROWS.map { row ->
        // Default removes the key, so an untouched row and a reset one are the same state.
        rememberPref({ redesignChoice(prefs, row) }) { prefs.setScreenOption(row.key, it.id, Redesign.Choice.DEFAULT.id) }
    }
    TonalPage(Screen.ScreensRedesign) {
        Redesign.ROWS.forEachIndexed { i, row ->
            val spec = Specs.getValue(row.key)
            block(row.key, settings = listOf(spec.setting)) { RowChoice(row, spec, choices[i], glass) }
        }
        note("meaning") { NoteRow(MeaningNote) }
        note("glass") { if (glass) NoteRow(GlassNote) }
    }
}

/** In the order of [Redesign.Choice], which the pill's index follows. */
private val ChoiceLabels = Redesign.Choice.entries.map { it.label }

private val NewIndex = Redesign.Choice.NEW.ordinal

@Composable
private fun RowChoice(row: Redesign.Row, spec: RowSpec, choice: PrefValue<Redesign.Choice>, glass: Boolean) {
    // A block draws no search flash of its own, so the row tints itself.
    val flash = rememberFlash(LocalHighlight.current == spec.setting)
    Column(
        Modifier.fillMaxWidth().drawBehind {
            if (flash.value < 1f) drawRoundRect(lerp(FlashStart, TonalColors.Bg, flash.value), cornerRadius = CornerRadius(TonalDims.CellRadius.toPx()))
        },
        verticalArrangement = Arrangement.spacedBy(TonalDims.GridGap),
    ) {
        Text(
            row.title,
            style = TonalType.Heading,
            modifier = Modifier.padding(start = TonalDims.HeadingStart, top = TonalDims.HeadingTop).semantics { heading() },
        )
        Text(spec.newLine, style = TonalType.RowSub, modifier = Modifier.padding(horizontal = TonalDims.HeadingStart))
        // New greys where the guard holds the row, and the stored choice stays selected.
        SideSwitch(ChoiceLabels, choice.value.ordinal, { i -> i != NewIndex || Redesign.newActs(row, glass) }) { i ->
            // Every write asks for a WhatsApp restart, so an unchanged choice is not written.
            Redesign.Choice.entries[i].let { if (choice.value != it) choice.set(it) }
        }
        if (row == Redesign.TAB_BAR && !glass) NoteRow(WaeNote)
    }
}
