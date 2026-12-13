// What the icon and emoji guides' pages share: steps and rules, saving a template, the search field, a folding header, copying a file name and its style.
package com.wathemer.app.settings.pages

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wathemer.app.settings.tonal.Glyph
import com.wathemer.app.settings.tonal.GlyphIcon
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalType
import com.wathemer.app.settings.tonal.foldToggle
import java.io.IOException
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ── Steps and rules ──

private val GuideText = TonalType.Note.copy(color = TonalColors.Fg, fontSize = 15.sp, lineHeight = 21.sp)
private val GuideNumber = TonalType.Pill.copy(fontSize = 12.5.sp)
private val GuideTilePadV = 16.dp
private val GuideLineGap = 12.dp
private val GuideMarkGap = 12.dp
private val GuideNumberSize = 22.dp
private val GuideDotSize = 5.dp

/** How far a mark of [size] drops to sit level with the middle of the first line, which follows the font scale. */
@Composable
private fun markDrop(size: Dp): Dp = with(LocalDensity.current) { ((GuideText.lineHeight.toDp() - size) / 2).coerceAtLeast(0.dp) }

@Composable
internal fun GuideSteps(steps: List<String>) {
    val drop = markDrop(GuideNumberSize)
    Column(
        Modifier.fillMaxWidth().padding(horizontal = TonalDims.RowPadH, vertical = GuideTilePadV),
        verticalArrangement = Arrangement.spacedBy(GuideLineGap),
    ) {
        steps.forEachIndexed { i, text ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GuideMarkGap)) {
                Box(
                    Modifier.padding(top = drop).size(GuideNumberSize).background(TonalColors.CoralTonal, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("${i + 1}", style = GuideNumber)
                }
                Text(text, style = GuideText, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
internal fun GuideRules(rules: List<String>) {
    val drop = markDrop(GuideDotSize)
    Column(
        Modifier.fillMaxWidth().padding(horizontal = TonalDims.RowPadH, vertical = GuideTilePadV),
        verticalArrangement = Arrangement.spacedBy(GuideLineGap),
    ) {
        for (text in rules) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GuideMarkGap)) {
                Box(Modifier.padding(top = drop).size(GuideDotSize).background(TonalColors.Muted, CircleShape).clearAndSetSemantics {})
                Text(text, style = GuideText, modifier = Modifier.weight(1f))
            }
        }
    }
}

// ── The template ──

/** Saves [fileName] to Downloads, written by [write], one save at a time, and says how it went. */
@Composable
internal fun rememberTemplateSaver(fileName: String, write: (OutputStream) -> Unit): () -> Unit {
    val host = LocalPageHost.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val saving = remember { mutableStateOf(false) }
    val writer = rememberUpdatedState(write)
    return remember(host, context, scope, fileName) {
        {
            if (!saving.value) {
                saving.value = true
                scope.launch {
                    // Not cancellable from the write to the message, so a page left meanwhile still saves and says so.
                    withContext(NonCancellable) {
                        val saved = withContext(Dispatchers.IO) { saveToDownloads(context, fileName, writer.value) }
                        saving.value = false
                        host.onLongMessage(if (saved != null) "Saved $saved to Downloads." else "Couldn't save the template.")
                    }
                }
            }
        }
    }
}

/** Writes [fileName] to Downloads with [write] and returns the name it was saved under, or null when it could not be. */
private fun saveToDownloads(context: Context, fileName: String, write: (OutputStream) -> Unit): String? {
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
        put(MediaStore.MediaColumns.MIME_TYPE, "application/zip")
        put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        put(MediaStore.MediaColumns.IS_PENDING, 1)
    }
    val uri = runCatching { resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) }.getOrNull() ?: return null
    return try {
        val out = resolver.openOutputStream(uri) ?: throw IOException("no stream")
        write(out)
        resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        // A file of that name may be there already, and the store then names this one itself; failing to ask must not lose the file.
        runCatching {
            resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: fileName
    } catch (e: Exception) {
        runCatching { resolver.delete(uri, null, null) }
        null
    }
}

// ── The search field and a folding header ──

private val GuideFieldGap = 4.dp

/** The search pill the font picker has, with a clear button once there is something to clear; [label] is its hint and its name, and [onFocus] runs when it takes focus. */
@Composable
internal fun GuideSearchField(query: String, onQueryChange: (String) -> Unit, label: String, onFocus: () -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = GuideFieldGap)
            .height(TonalDims.SearchFieldHeight)
            .clip(RoundedCornerShape(TonalDims.SearchFieldHeight / 2))
            .background(TonalColors.Raised)
            .padding(start = TonalDims.SearchFieldPadStart, end = TonalDims.SearchFieldPadEnd),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(TonalDims.SearchMagnifierBox), contentAlignment = Alignment.Center) {
            GlyphIcon(Glyph.Search, TonalColors.Muted, TonalDims.SearchPillGlyph)
        }
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = TonalDims.SearchInputPadH)
                .onFocusChanged { if (it.isFocused) onFocus() }
                .semantics { contentDescription = label },
            textStyle = TonalType.SearchInput,
            cursorBrush = SolidColor(TonalColors.Fg),
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
            decorationBox = { field ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) Text(label, style = TonalType.SearchHint)
                    field()
                }
            },
        )
        if (query.isNotEmpty()) TapGlyph(Glyph.Close, "Clear") { onQueryChange("") }
    }
}

/** A group's name, its count, which a screen reader says as [said], and a chevron; with no [onToggle] it is a plain header. */
@Composable
internal fun GuideGroupHeader(title: String, count: Int, said: String, open: Boolean, onToggle: (() -> Unit)?) {
    Row(
        Modifier
            .then(if (onToggle != null) Modifier.foldToggle(open, onToggle) else Modifier)
            .fillMaxWidth()
            .heightIn(min = TonalDims.RowMinCompact)
            .padding(horizontal = TonalDims.RowPadH, vertical = TonalDims.RowPadVCompact),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TonalDims.RowGap),
    ) {
        Text(title, style = TonalType.RowTitle, modifier = Modifier.weight(1f))
        Text("$count", style = TonalType.RowState, modifier = Modifier.semantics { contentDescription = said })
        GlyphIcon(Glyph.ChevronRight, TonalColors.Muted, TonalDims.NoteGlyph, Modifier.rotate(if (open) 90f else 0f))
    }
}

// ── Copying a file name ──

/** Copies a name to the clipboard under [label] and says so; the keyboard goes first, since the messages sit under it. */
@Composable
internal fun rememberNameCopier(label: String = "Icon file name"): (String) -> Unit {
    val host = LocalPageHost.current
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    return remember(host, context, focus, keyboard, label) {
        { name: String ->
            focus.clearFocus()
            keyboard?.hide()
            host.onMessage(if (copyToClipboard(context, name, label)) "Copied $name" else "Couldn't copy $name.")
        }
    }
}

internal fun copyToClipboard(context: Context, text: String, label: String): Boolean = runCatching {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return false
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    true
}.getOrDefault(false)

/** A file name, so it reads as the thing to type. */
internal val GuideFileName = TonalType.RowState.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = TonalColors.CoralBright)
