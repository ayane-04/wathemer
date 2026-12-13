// The pick behind Import emoji set, the dialog while the import works, and what it says once it is over.
package com.wathemer.app.settings.pages

import android.net.Uri
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.wathemer.app.settings.prefs.EmojiSetLibrary
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.tonal.DialogButtons
import com.wathemer.app.settings.tonal.DialogTextButton
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDialog
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalType
import com.wathemer.app.util.EmojiGuide

/** [start] opens the picker; the page also calls [Dialogs] once, so the import's progress and report have somewhere to show. */
@Stable
internal class EmojiSetImport internal constructor(
    private val launcher: ManagedActivityResultLauncher<String, Uri?>,
    private val shown: MutableState<EmojiImportSession.Outcome?>,
    private val prefs: Prefs,
    private val changed: State<() -> Unit>,
    private val say: State<(String) -> Unit>,
) {
    fun start() {
        // While an import runs its dialog is up already; a phone with no file picker throws here.
        if (!EmojiImportSession.running) runCatching { launcher.launch("*/*") }.onFailure { say.value("No file picker on this phone.") }
    }

    @Composable
    fun Dialogs() {
        val host = LocalPageHost.current
        DisposableEffect(Unit) {
            EmojiImportSession.watch(true)
            onDispose { EmojiImportSession.watch(false) }
        }
        val state = EmojiImportSession.state.value
        if (state is EmojiImportSession.State.Running) EmojiImportProgressDialog(state) { EmojiImportSession.stop() }
        LaunchedEffect(state) {
            if (state !is EmojiImportSession.State.Finished) return@LaunchedEffect
            val outcome = EmojiImportSession.take() ?: return@LaunchedEffect
            if (outcome.entry != null) changed.value()
            if (outcome.lines.isEmpty()) host.onLongMessage(outcome.message) else shown.value = outcome
        }
        val report = shown.value ?: return
        val strip = remember(report) { report.strip?.asImageBitmap() }
        IconImportReportDialog(
            lines = report.lines,
            offerUse = !report.inUse,
            onUse = {
                // What a tap on the set under Emoji style does: the restart bar then asks for the restart.
                report.entry?.let { EmojiSetLibrary.pick(prefs, it.id) }
                shown.value = null
                changed.value()
            },
            onDismiss = { shown.value = null },
            hint = EmojiGuide.REPORT_HINT,
            picture = strip,
        )
    }
}

/** [onChanged] runs after a set was kept and after one was chosen, so the page can read the library and the choice again. */
@Composable
internal fun rememberEmojiSetImport(onChanged: () -> Unit = {}): EmojiSetImport {
    val host = LocalPageHost.current
    val prefs = host.prefs
    val context = LocalContext.current
    val shown = remember { mutableStateOf<EmojiImportSession.Outcome?>(null) }
    val changed = rememberUpdatedState(onChanged)
    val say = rememberUpdatedState(host.onMessage)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) EmojiImportSession.start(context, prefs, EmojiSetLibrary.UriPick(context.applicationContext, uri))
    }
    return remember(launcher, prefs) { EmojiSetImport(launcher, shown, prefs, changed, say) }
}

// ── The dialog while it works ──

private val ProgressBarTop = 18.dp
private val ProgressNoteTop = 14.dp

// The count's figures keep one width, so the line does not shiver as it counts.
private val ProgressLine = TonalType.DialogTitle.copy(fontFeatureSettings = "tnum")

/** Only Stop ends it, and the screen stays on while it shows. */
@Composable
internal fun EmojiImportProgressDialog(running: EmojiImportSession.State.Running, onStop: () -> Unit) {
    TonalDialog(onDismiss = {}) {
        val view = LocalView.current
        DisposableEffect(view) {
            view.keepScreenOn = true
            onDispose { view.keepScreenOn = false }
        }
        EmojiImportProgressContent(running, onStop)
    }
}

/** The dialog without its window, for previews: the step, the bar, the line that asks to keep the app open, and Stop. */
@Composable
internal fun ColumnScope.EmojiImportProgressContent(running: EmojiImportSession.State.Running, onStop: () -> Unit) {
    Text(running.line, style = ProgressLine)
    val bar = Modifier.padding(top = ProgressBarTop).fillMaxWidth()
    if (running.total > 0) {
        val fraction = (running.done.toFloat() / running.total).coerceIn(0f, 1f)
        LinearProgressIndicator(
            progress = { fraction },
            modifier = bar,
            color = TonalColors.Coral,
            trackColor = TonalColors.Track,
            strokeCap = StrokeCap.Round,
            gapSize = 0.dp,
            drawStopIndicator = {},
        )
    } else {
        LinearProgressIndicator(modifier = bar, color = TonalColors.Coral, trackColor = TonalColors.Track, strokeCap = StrokeCap.Round, gapSize = 0.dp)
    }
    Text(EmojiGuide.KEEP_OPEN, style = TonalType.Note, modifier = Modifier.padding(top = ProgressNoteTop))
    DialogButtons(Modifier.padding(top = TonalDims.DialogSupportGap)) {
        DialogTextButton("Stop", onStop, enabled = !running.stopping && !running.keeping, strong = true)
    }
}
