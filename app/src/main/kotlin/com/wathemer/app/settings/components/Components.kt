// The palette, the coral accent, the tinted bitmap icon, a luminance helper and the restart bar.
package com.wathemer.app.settings.components

import android.content.Context
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wathemer.app.settings.PendingRestart
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalType
import com.wathemer.app.util.RestartRules
import com.wathemer.app.util.RestartWhatsApp

// ── Shared design tokens ──────────────────────────────────────────────────

object Palette {
    val Bg = Color(0xFF0A0A0A)
    val Rule = Color.White.copy(alpha = 0.09f)
    val RuleStrong = Color.White.copy(alpha = 0.14f)
    val Fg = Color.White
    val FgMuted = Color.White.copy(alpha = 0.55f)
    val FgSubtle = Color.White.copy(alpha = 0.32f)
}

/** The app's own brand colour, locked to matte coral and independent of the user's WhatsApp accent. */
val AppAccent = Color(0xFFC95548)

private val RowPadding = 16.dp

// ── Chrome icons ────────────────────────────────────────────────────────
// Generated bitmaps, tinted at draw time.
@Composable
fun BitmapIcon(@DrawableRes id: Int, tint: Color, size: Dp, modifier: Modifier = Modifier) {
    Image(
        bitmap = ImageBitmap.imageResource(id),
        contentDescription = null,
        modifier = modifier.size(size),
        colorFilter = ColorFilter.tint(tint),
        filterQuality = FilterQuality.High,
    )
}

// ── Util ─────────────────────────────────────────────────────────────────

/** Perceived luminance, for picking dark or light text on a coloured background. */
fun luminance(argb: Int): Float {
    val r = android.graphics.Color.red(argb) / 255f
    val g = android.graphics.Color.green(argb) / 255f
    val b = android.graphics.Color.blue(argb) / 255f
    return 0.2126f * r + 0.7152f * g + 0.0722f * b
}

// ── RestartBar: shown only while a change waits for WhatsApp to restart ──

/** Restarts WhatsApp and reports the outcome; a success also clears the pending flag, and a restart that did not happen keeps it. */
fun restartWhatsApp(context: Context, onMessage: (String) -> Unit) {
    RestartWhatsApp.restart(context) { result ->
        val msg = when (result) {
            RestartWhatsApp.Result.SUCCESS -> {
                PendingRestart.clear(context)
                // WhatsApp comes up over this window at once, so only a Toast is still on screen to say so.
                Toast.makeText(context, "Restarting WhatsApp", Toast.LENGTH_SHORT).show()
                return@restart
            }
            RestartWhatsApp.Result.NOT_INSTALLED -> "WhatsApp is not installed."
            RestartWhatsApp.Result.LAUNCH_FAILED -> "Couldn't start WhatsApp."
            RestartWhatsApp.Result.NOT_RESTARTED -> {
                // Nothing could stop it from here, so the user does: App info has the Force stop button.
                if (RestartWhatsApp.openAppInfo(context)) {
                    Toast.makeText(context, RestartRules.APP_INFO_TOAST, Toast.LENGTH_SHORT).show()
                    return@restart
                }
                RestartRules.NOT_RESTARTED_MESSAGE
            }
        }
        onMessage(msg)
    }
}

/** One line and one action, at the bottom of every screen, only while a change is pending. */
@Composable
fun RestartBar(onMessage: (String) -> Unit) {
    val pending by PendingRestart.pending
    if (!pending) return
    val context = LocalContext.current
    // The fill runs under the navigation bar, so the padding that clears it comes after the background.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(TonalColors.Raised)
            .navigationBarsPadding()
            .padding(start = RowPadding, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Set like a row's state: muted text, and the action in the On style.
        Text("Restart WhatsApp to apply.", style = TonalType.RowState, modifier = Modifier.weight(1f))
        Text(
            "Restart",
            style = TonalType.RowStateOn,
            modifier = Modifier
                .clickable { restartWhatsApp(context, onMessage) }
                .padding(horizontal = 12.dp, vertical = 10.dp),
        )
    }
}
