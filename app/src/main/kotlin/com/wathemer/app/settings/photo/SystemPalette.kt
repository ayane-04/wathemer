// The phone's own Material You palette as a look: Android 14's named dark roles when they resolve, else the stops of the five ramps from Android 12.
package com.wathemer.app.settings.photo

import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import com.wathemer.app.settings.prefs.Prefs

internal object SystemPalette {

    /** Null when this phone resolves neither the roles nor the ramps. The tones are the dark ones whatever mode the phone is in. */
    fun read(context: Context): PhotoLook? {
        val chips = runCatching { listOf(color(context, android.R.color.system_accent1_500), color(context, android.R.color.system_accent2_500), color(context, android.R.color.system_accent3_500)) }
            .getOrNull() ?: return null
        val named = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching { MaterialYouTable.fromRoles(roles(context)) }.getOrNull()
        } else {
            null
        }
        val raw = named ?: runCatching { MaterialYouTable.fromRamps(ramps(context)) }.getOrNull() ?: return null
        // The theme is dark only, so a palette whose dark page is not dark is refused rather than shown.
        if (Hcts.of(raw.getValue(Prefs.KEY_BACKGROUND)).tone > DARK_PAGE_MAX_TONE) return null
        return PhotoLook.of("Material You", chips, raw)
    }

    private const val DARK_PAGE_MAX_TONE = 30.0

    private fun color(context: Context, id: Int): Int = ColorMath.opaque(context.getColor(id))

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun roles(context: Context): MaterialYouTable.Roles = MaterialYouTable.Roles(
        primary = color(context, android.R.color.system_primary_dark),
        onPrimary = color(context, android.R.color.system_on_primary_dark),
        surface = color(context, android.R.color.system_surface_dark),
        onSurface = color(context, android.R.color.system_on_surface_dark),
        primaryContainer = color(context, android.R.color.system_primary_container_dark),
        onPrimaryContainer = color(context, android.R.color.system_on_primary_container_dark),
        surfaceContainerHigh = color(context, android.R.color.system_surface_container_high_dark),
        surfaceContainerHighest = color(context, android.R.color.system_surface_container_highest_dark),
        onSurfaceVariant = color(context, android.R.color.system_on_surface_variant_dark),
        tertiary = color(context, android.R.color.system_tertiary_dark),
        outlineVariant = color(context, android.R.color.system_outline_variant_dark),
        secondaryContainer = color(context, android.R.color.system_secondary_container_dark),
    )

    // Only the stops the ramp table reads.
    private fun ramps(context: Context): MaterialYouTable.Ramps = MaterialYouTable.Ramps(
        accent1 = { stop ->
            color(
                context,
                when (stop) {
                    100 -> android.R.color.system_accent1_100
                    200 -> android.R.color.system_accent1_200
                    700 -> android.R.color.system_accent1_700
                    800 -> android.R.color.system_accent1_800
                    else -> error("accent1 stop $stop")
                },
            )
        },
        accent2 = { stop -> color(context, if (stop == 700) android.R.color.system_accent2_700 else error("accent2 stop $stop")) },
        accent3 = { stop -> color(context, if (stop == 200) android.R.color.system_accent3_200 else error("accent3 stop $stop")) },
        neutral1 = { stop ->
            color(
                context,
                when (stop) {
                    100 -> android.R.color.system_neutral1_100
                    700 -> android.R.color.system_neutral1_700
                    800 -> android.R.color.system_neutral1_800
                    900 -> android.R.color.system_neutral1_900
                    else -> error("neutral1 stop $stop")
                },
            )
        },
        neutral2 = { stop ->
            color(
                context,
                when (stop) {
                    200 -> android.R.color.system_neutral2_200
                    700 -> android.R.color.system_neutral2_700
                    else -> error("neutral2 stop $stop")
                },
            )
        },
    )
}
