// The pick and import of an icon pack that both Icons pages use, and the dialog that follows it with the way to use the pack at once, which the emoji import shows too.
package com.wathemer.app.settings.pages

import android.net.Uri
import android.util.Log
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.wathemer.app.settings.prefs.IconPackLibrary
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.tonal.DialogButtons
import com.wathemer.app.settings.tonal.DialogTextButton
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDialog
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalType
import com.wathemer.app.util.IconGuide
import com.wathemer.app.util.IconPacks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "WaThemer.IconPackImport"

/** What the dialog after an import says: [lines] first, then the way to use [entry]; [inUse] when it already is the pack in use. */
@Immutable
internal class ImportDone(val entry: IconPacks.Imported, val lines: List<String>, val inUse: Boolean)

/** [start] opens the picker; the page also calls [ReportDialog] once, so what an import says has somewhere to show. */
@Stable
internal class IconPackImport internal constructor(
    private val launcher: ManagedActivityResultLauncher<String, Uri?>,
    private val busy: State<Boolean>,
    private val done: MutableState<ImportDone?>,
    private val prefs: Prefs,
    private val changed: State<() -> Unit>,
    private val say: State<(String) -> Unit>,
) {
    fun start() {
        // A phone with no file picker throws here.
        if (!busy.value) runCatching { launcher.launch("*/*") }.onFailure { say.value("No file picker on this phone.") }
    }

    @Composable
    fun ReportDialog() {
        val shown = done.value ?: return
        IconImportReportDialog(
            lines = shown.lines,
            offerUse = !shown.inUse,
            onUse = {
                // What a tap on the pack under Icon pack does: the restart bar then asks for the restart.
                if (prefs.iconPack != shown.entry.id) prefs.iconPack = shown.entry.id
                done.value = null
                changed.value()
            },
            onDismiss = { done.value = null },
        )
    }
}

/** [onChanged] runs after a pack was stored and after one was chosen, so the page can read the library and the choice again. */
@Composable
internal fun rememberIconPackImport(onChanged: () -> Unit = {}): IconPackImport {
    val host = LocalPageHost.current
    val prefs = host.prefs
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val busy = remember { mutableStateOf(false) }
    val done = remember { mutableStateOf<ImportDone?>(null) }
    val changed = rememberUpdatedState(onChanged)

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null || busy.value) return@rememberLauncherForActivityResult
        busy.value = true
        scope.launch {
            val page = coroutineContext.job
            // Not cancellable from the pick to the answer, so a page left meanwhile still hears it; its dialog goes with it, so the first line is sent as a message.
            withContext(NonCancellable) {
                // Off main, since any size can be picked and the decode blocks; a pack that throws is a file that cannot be read.
                val result = try {
                    withContext(Dispatchers.IO) { IconPackLibrary.import(context, prefs, uri) }
                } catch (e: Exception) {
                    Log.w(TAG, "import threw: $e")
                    null
                }
                busy.value = false
                when (result) {
                    null -> host.onMessage("Couldn't read that file.")
                    is IconPackLibrary.ImportResult.Done -> {
                        changed.value()
                        val lines = IconGuide.importLines(result.entry.name, result.replaced, result.report, result.problems)
                        if (page.isActive) {
                            done.value = ImportDone(result.entry, lines, inUse = prefs.iconPack == result.entry.id)
                        } else {
                            host.onLongMessage(lines.first())
                        }
                    }
                    is IconPackLibrary.ImportResult.Refused -> host.onLongMessage(result.reason)
                    IconPackLibrary.ImportResult.Unreadable -> host.onMessage("Couldn't read that file.")
                    IconPackLibrary.ImportResult.TooLarge -> host.onMessage("That file is too big for an icon pack.")
                    IconPackLibrary.ImportResult.Full -> host.onMessage("You can keep ${IconPacks.MAX_IMPORTED} icon packs. Remove one first.")
                }
            }
        }
    }
    val say = rememberUpdatedState(host.onMessage)
    return remember(launcher, prefs) { IconPackImport(launcher, busy, done, prefs, changed, say) }
}

// ── The dialog ──

private val ReportLineGap = 8.dp
private val ReportHintTop = 12.dp
private val ReportPictureHeight = 48.dp

// The first line is the answer, so it takes the text colour; the lines under it are the small print.
private val ReportSummary = TonalType.Note.copy(color = TonalColors.Fg)

private const val ICON_REPORT_HINT = "Choose it under Icon pack whenever you like."

@Composable
internal fun IconImportReportDialog(
    lines: List<String>,
    offerUse: Boolean,
    onUse: () -> Unit,
    onDismiss: () -> Unit,
    hint: String = ICON_REPORT_HINT,
    picture: ImageBitmap? = null,
) {
    TonalDialog(onDismiss) { IconImportReportContent(lines, offerUse, onUse, onDismiss, hint, picture) }
}

/** The dialog without its window, for previews; [offerUse] adds Use it beside OK with [hint] under them, and [picture] shows what was made. */
@Composable
internal fun ColumnScope.IconImportReportContent(
    lines: List<String>,
    offerUse: Boolean,
    onUse: () -> Unit,
    onDismiss: () -> Unit,
    hint: String = ICON_REPORT_HINT,
    picture: ImageBitmap? = null,
) {
    Text("Import report", style = TonalType.DialogTitle)
    picture?.let {
        Image(it, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.padding(top = TonalDims.DialogTitleGap).fillMaxWidth().height(ReportPictureHeight))
    }
    Column(
        modifier = Modifier.weight(1f, fill = false).padding(top = TonalDims.DialogTitleGap).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(ReportLineGap),
    ) {
        lines.forEachIndexed { i, line -> Text(line, style = if (i == 0) ReportSummary else TonalType.Note) }
    }
    DialogButtons(Modifier.padding(top = TonalDims.DialogSupportGap)) {
        if (offerUse) {
            DialogTextButton("OK", onDismiss)
            DialogTextButton("Use it", onUse, strong = true)
        } else {
            DialogTextButton("OK", onDismiss, strong = true)
        }
    }
    if (offerUse) Text(hint, style = TonalType.NoteInline, modifier = Modifier.padding(top = ReportHintTop))
}
