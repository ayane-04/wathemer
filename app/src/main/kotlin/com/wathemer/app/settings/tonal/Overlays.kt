// The Tonal overlays: the overflow menu, the message bar and the dialog shell, each with a body a preview can draw.
package com.wathemer.app.settings.tonal

import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

// ── Menu ──

/** [checked] draws a tick at the end of the row: the choice in force, for a menu that picks one. */
data class MenuAction(val label: String, val onClick: () -> Unit, val checked: Boolean) {
    // Two parameters, so the trailing-lambda form every action menu uses still binds the lambda to onClick.
    constructor(label: String, onClick: () -> Unit) : this(label, onClick, false)
}

private val MenuShape = RoundedCornerShape(TonalDims.MenuRadius)

/** What the menu window draws, for previews; [onAction] is what a tap does. */
@Composable
fun TonalMenuContent(actions: List<MenuAction>, onAction: (MenuAction) -> Unit) {
    Surface(shape = MenuShape, color = TonalColors.Menu, tonalElevation = 0.dp, shadowElevation = TonalDims.MenuShadow) {
        Column(Modifier.widthIn(min = TonalDims.MenuMinWidth).padding(vertical = TonalDims.MenuPad).width(IntrinsicSize.Max)) {
            for (action in actions) MenuItem(action, onAction)
        }
    }
}

/** Closes before the action runs, so an action that navigates leaves no menu over the next page. */
@Composable
fun TonalMenu(expanded: Boolean, onDismiss: () -> Unit, actions: List<MenuAction>) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(min = TonalDims.MenuMinWidth),
        // The bar keeps its button inside a side padding, so the menu steps in to its own distance from the edge.
        offset = DpOffset(TonalDims.BarSide - TonalDims.MenuEdge, 0.dp),
        shape = MenuShape,
        containerColor = TonalColors.Menu,
        tonalElevation = 0.dp,
        shadowElevation = TonalDims.MenuShadow,
    ) {
        for (action in actions) MenuItem(action) { onDismiss(); it.onClick() }
    }
}

// Press and focus layers take the content colour, which a caller outside any surface leaves black.
@Composable
private fun MenuItem(action: MenuAction, onAction: (MenuAction) -> Unit) {
    CompositionLocalProvider(LocalContentColor provides TonalColors.Fg) {
        DropdownMenuItem(
            text = { Text(action.label, style = TonalType.Menu) },
            trailingIcon = if (action.checked) {
                { GlyphIcon(Glyph.Check, TonalColors.CoralBright, TonalDims.MenuTick) }
            } else {
                null
            },
            onClick = { onAction(action) },
            modifier = Modifier
                .padding(horizontal = TonalDims.MenuPad)
                .clip(RoundedCornerShape(TonalDims.MenuItemRadius))
                .height(TonalDims.MenuItemHeight),
            contentPadding = PaddingValues(horizontal = TonalDims.MenuItemPadH),
        )
    }
}

// ── Messages ──

// A Toast's short and long times, which a snackbar's own durations do not match.
private const val SHORT_MILLIS = 2000L
private const val LONG_MILLIS = 3500L

/** One message at a time: a new one replaces the one showing, as a Toast does. */
@Stable
class MessageHost internal constructor(private val scope: CoroutineScope) {
    val state = SnackbarHostState()
    private var showing: Job? = null

    /** The snackbar is indefinite and this host takes it down itself, so short and long mean what they mean for a Toast. */
    fun show(text: String, long: Boolean = false) {
        showing?.cancel()
        showing = scope.launch {
            withTimeoutOrNull(if (long) LONG_MILLIS else SHORT_MILLIS) {
                state.showSnackbar(text, duration = SnackbarDuration.Indefinite)
            }
        }
    }
}

@Composable
fun rememberMessageHost(): MessageHost {
    val scope = rememberCoroutineScope()
    return remember(scope) { MessageHost(scope) }
}

/** Place it at the bottom of the page area; it keeps clear of the navigation bar unless something above already did. */
@Composable
fun TonalSnackbarHost(host: MessageHost, modifier: Modifier = Modifier) {
    SnackbarHost(
        hostState = host.state,
        modifier = modifier
            .navigationBarsPadding()
            .padding(start = TonalDims.SnackSide, end = TonalDims.SnackSide, bottom = TonalDims.SnackBottom),
    ) { data -> TonalSnackbar(data.visuals.message) }
}

@Composable
internal fun TonalSnackbar(text: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(TonalDims.SnackRadius),
        color = TonalColors.SnackBg,
        tonalElevation = 0.dp,
        shadowElevation = TonalDims.SnackShadow,
    ) {
        Text(text, style = TonalType.Snack, modifier = Modifier.padding(horizontal = TonalDims.SnackPadH, vertical = TonalDims.SnackPadV))
    }
}

// ── Dialogs ──

/** The dialog's sheet, for previews and for the window below; [spacing] separates children that carry no margins of their own. */
@Composable
fun TonalDialogSurface(spacing: Dp = 0.dp, content: @Composable ColumnScope.() -> Unit) {
    CompositionLocalProvider(LocalContentColor provides TonalColors.Fg) {
        Column(
            Modifier
                .padding(TonalDims.DialogMargin)
                .widthIn(max = TonalDims.DialogMaxWidth)
                .fillMaxWidth()
                // Swallows taps, so only the margins around the sheet dismiss.
                .pointerInput(Unit) { detectTapGestures { } }
                .background(TonalColors.Raised, RoundedCornerShape(TonalDims.DialogRadius))
                .padding(TonalDims.DialogPad),
            verticalArrangement = Arrangement.spacedBy(spacing),
            content = content,
        )
    }
}

/** The window is as wide as the screen so the sheet's own margins and cap decide the width. */
@Composable
fun TonalDialog(onDismiss: () -> Unit, spacing: Dp = 0.dp, content: @Composable ColumnScope.() -> Unit) {
    val dismiss = rememberUpdatedState(onDismiss)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        ScrimBehind()
        // The window is full width, so the platform dismisses only beyond it; a tap on the margins dismisses here.
        Box(
            Modifier.fillMaxWidth().pointerInput(Unit) { detectTapGestures { dismiss.value() } },
            contentAlignment = Alignment.Center,
        ) { TonalDialogSurface(spacing, content) }
    }
}

// The platform dims behind a dialog by its own amount; the design has one scrim for every overlay.
@Composable
private fun ScrimBehind() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    SideEffect {
        window?.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window?.setDimAmount(TonalColors.Scrim.alpha)
    }
}

/** A text button at the end of a dialog; [strong] is the action the dialog is about, the other is the way out. */
@Composable
fun DialogTextButton(label: String, onClick: () -> Unit, enabled: Boolean = true, strong: Boolean = false) {
    val color = if (strong) TonalColors.CoralBright else TonalColors.Muted
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.defaultMinSize(minWidth = TonalDims.TextButtonMin, minHeight = TonalDims.ButtonHeight),
        colors = ButtonDefaults.textButtonColors(contentColor = color, disabledContentColor = color.copy(alpha = TonalDims.DimmedAlpha)),
        contentPadding = PaddingValues(horizontal = TonalDims.TextButtonPadH),
    ) {
        Text(label, style = TonalType.Button, color = LocalContentColor.current)
    }
}

/** The row of buttons under a dialog's body, at the end. */
@Composable
internal fun DialogButtons(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(TonalDims.TextButtonGap, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}
