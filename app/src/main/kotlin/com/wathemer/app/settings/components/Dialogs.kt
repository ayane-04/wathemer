// The settings app's dialogs, in the Tonal shell: one sheet, a body that scrolls when it grows, the dismiss outside it.
package com.wathemer.app.settings.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.wathemer.app.settings.tonal.DialogButtons
import com.wathemer.app.settings.tonal.DialogTextButton
import com.wathemer.app.settings.tonal.TonalDialog
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalType

private val BodyGap = 14.dp
private val NoticeLineGap = 8.dp

/** Spaces its children, so a caller that stacks a title, a field and buttons needs no margins of its own. */
@Composable
fun ThemeDialog(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    TonalDialog(onDismiss, spacing = BodyGap, content = content)
}

@Composable
fun DialogAction(label: String, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().heightIn(min = TonalDims.ButtonHeight).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(label, style = TonalType.DialogAction)
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    TonalDialog(onDismiss) { ConfirmDialogContent(title, body, confirmLabel, onConfirm, onDismiss) }
}

/** The confirm dialog without its window, for previews. */
@Composable
internal fun ColumnScope.ConfirmDialogContent(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    Text(title, style = TonalType.DialogTitle)
    if (body.isNotEmpty()) {
        // The note style's roomier line suits a body of several sentences.
        Column(Modifier.weight(1f, fill = false).padding(top = TonalDims.DialogTitleGap).verticalScroll(rememberScrollState())) {
            Text(body, style = TonalType.Note)
        }
    }
    DialogButtons(Modifier.padding(top = TonalDims.DialogSupportGap)) {
        DialogTextButton("Cancel", onDismiss)
        DialogTextButton(confirmLabel, onConfirm, strong = true)
    }
}

@Composable
fun NoticeDialog(lines: List<String>, onDismiss: () -> Unit) {
    TonalDialog(onDismiss) { NoticeDialogContent(lines, onDismiss) }
}

/** The notice dialog without its window, for previews. */
@Composable
internal fun ColumnScope.NoticeDialogContent(lines: List<String>, onDismiss: () -> Unit) {
    Text("Notes", style = TonalType.DialogTitle)
    Column(
        modifier = Modifier.weight(1f, fill = false).padding(top = TonalDims.DialogTitleGap).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(NoticeLineGap),
    ) {
        lines.forEach { Text(it, style = TonalType.Note) }
    }
    DialogButtons(Modifier.padding(top = TonalDims.DialogSupportGap)) { DialogTextButton("OK", onDismiss) }
}

@Composable
fun DialogDismiss(label: String, onClick: () -> Unit) {
    DialogButtons { DialogTextButton(label, onClick) }
}
