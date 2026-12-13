// The rows that take a gradient: a fill's own row, the Background row that writes a wallpaper, and what the sheets and pages say under glass.
package com.wathemer.app.settings.pages

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.wathemer.app.settings.picker.FillKind
import com.wathemer.app.settings.picker.FillPick
import com.wathemer.app.settings.picker.FillPickerSheet
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.registry.Setting
import com.wathemer.app.settings.tonal.ColourRow
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.reseed
import com.wathemer.app.util.FillGradient
import kotlinx.coroutines.launch

/** The Liquid Glass page's row that lets bubble colours tint the glass; its title is repeated in the lines that point at it. */
internal const val BubbleTintLabel = "Bubble colours tint the glass"

/** What the Background sheet says on its Gradient side. */
internal val BackgroundGradientNotes = listOf("Apply replaces your wallpaper picture with this gradient.")

/** A fill row: a swatch of the colour or its gradient, and a sheet with a Solid and a Gradient side. */
@Composable
internal fun FillOverrideRow(setting: Setting, prefKey: String, fallback: Int) {
    val host = LocalPageHost.current
    val prefs = host.prefs
    var override by remember { mutableIntStateOf(prefs.getOverride(prefKey)) }
    var gradient by remember { mutableStateOf(FillGradient.read(prefKey, false, prefs::getOverride)) }
    var showPicker by remember { mutableStateOf(false) }
    ColourRow(
        setting = setting,
        color = if (override != 0) override else fallback,
        global = override == 0,
        onClick = { showPicker = true },
        onReset = {
            override = 0
            gradient = null
            prefs.clearFill(prefKey)
            host.snapshot.reseed(prefs)
        },
        gradient = gradient,
    )
    if (showPicker) {
        val recents = remember { prefs.recents }
        val start = gradient
        FillPickerSheet(
            title = setting.title,
            initial = FillPick(
                from = Prefs.pickerStart(override, fallback),
                to = start?.let { Prefs.pickerStart(it.to, 0) },
                dir = start?.dir ?: FillGradient.DIR_DOWN,
                mode = start?.mode ?: FillGradient.MODE_INSIDE,
            ),
            recents = recents,
            onDismiss = { showPicker = false },
            onApply = { pick ->
                override = prefs.applyFill(prefKey, pick.from, pick.to, pick.dir, pick.mode)
                gradient = FillGradient.read(prefKey, false, prefs::getOverride)
                pick.to?.let { prefs.pushRecent(it) }
                prefs.pushRecent(pick.from)
                host.snapshot.reseed(prefs)
                showPicker = false
            },
            kind = when (prefKey) {
                Prefs.BUBBLE_LEFT_BG -> FillKind.Incoming
                Prefs.BUBBLE_RIGHT_BG -> FillKind.Outgoing
                else -> FillKind.Plain
            },
            notes = sheetNotes(prefs, prefKey),
            gradientNotes = gradientSheetNotes(prefs, prefKey),
        )
    }
}

/** The Background row: its Gradient side writes the picture as the wallpaper, and the colour itself keeps the From stop. */
@Composable
internal fun BackgroundRow(setting: Setting, color: Int, onPick: (Int) -> Unit) {
    val host = LocalPageHost.current
    val prefs = host.prefs
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var picking by remember { mutableStateOf(false) }
    // One write at a time: the picture takes a moment to draw and a second tap would start another.
    var saving by remember { mutableStateOf(false) }
    ColourRow(setting, color, global = null, onClick = { picking = true }, onReset = {})
    if (picking) {
        val recents = remember { prefs.recents }
        FillPickerSheet(
            title = setting.title,
            initial = FillPick(color),
            recents = recents,
            onDismiss = { picking = false },
            onApply = { pick ->
                val to = pick.to
                if (to == null) {
                    onPick(pick.from)
                    prefs.pushRecent(pick.from)
                    host.snapshot.reseed(prefs)
                    picking = false
                } else if (!saving) {
                    saving = true
                    scope.launch {
                        val report = applyGradientWallpaper(context, prefs, host.snapshot, pick.from, to, pick.dir)
                        saving = false
                        if (report.applied) {
                            onPick(pick.from)
                            prefs.pushRecent(to)
                            prefs.pushRecent(pick.from)
                            host.snapshot.reseed(prefs)
                            picking = false
                            host.onMessage(report.message)
                        } else {
                            // The sheet stays open and its scrim would cover a snackbar, so a Toast.
                            Toast.makeText(context, report.message, Toast.LENGTH_LONG).show()
                        }
                    }
                }
            },
            gradientNotes = BackgroundGradientNotes,
        )
    }
}

/** What a sheet always says: a bubble that Liquid Glass draws takes its colour only while the glass tint switch is on. */
internal fun sheetNotes(prefs: Prefs, key: String): List<String> = when {
    key !in FillGradient.BUBBLE_KEYS || !glassDrawsBubbles(prefs) -> emptyList()
    prefs.glassBubbleTint -> listOf("With Liquid Glass on, this tints the glass.")
    else -> listOf("With Liquid Glass on, this is used only while \"$BubbleTintLabel\" is on.")
}

/** What a sheet says about the Gradient side only: any fill but a bubble shows its first colour under Liquid Glass. */
internal fun gradientSheetNotes(prefs: Prefs, key: String): List<String> =
    if (key !in FillGradient.BUBBLE_KEYS && prefs.glassEnabled) listOf("With Liquid Glass on, this shows its first colour.") else emptyList()

/** True while Liquid Glass draws the chat bubbles, so their colours go through the glass. */
private fun glassDrawsBubbles(prefs: Prefs): Boolean = prefs.glassEnabled && prefs.glassBubbles

/** The line under the Incoming and Outgoing pages' colours while Liquid Glass draws the bubbles; null when it does not. */
internal fun glassBubbleNote(prefs: Prefs): String? = when {
    !glassDrawsBubbles(prefs) -> null
    prefs.glassBubbleTint -> "With Liquid Glass, the colour tints the glass and the text follows it unless ${Setting.INCOMING_MESSAGE_TEXT.title} is set."
    else -> "With Liquid Glass, the colour is used only while \"$BubbleTintLabel\" is on."
}
