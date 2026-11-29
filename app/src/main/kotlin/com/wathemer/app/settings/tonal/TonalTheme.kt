// Material theme for the Tonal settings pages, in the app's own coral and never the user's WhatsApp colours.
package com.wathemer.app.settings.tonal

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

// Only the slots Material components reach by default; the rest of the look is passed in from TonalColors.
private val TonalColorScheme = darkColorScheme(
    primary = TonalColors.Coral,
    onPrimary = TonalColors.SwitchThumbOn,
    background = TonalColors.Bg,
    onBackground = TonalColors.Fg,
    surface = TonalColors.Tile,
    onSurface = TonalColors.Fg,
    onSurfaceVariant = TonalColors.Muted,
    inverseSurface = TonalColors.SnackBg,
    inverseOnSurface = TonalColors.SnackText,
)

@Composable
fun TonalTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = TonalColorScheme, content = content)
}
