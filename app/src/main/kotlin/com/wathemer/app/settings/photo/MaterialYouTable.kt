// Material You onto the 26 keys: a dark scheme's named roles, or only the 13 stops of its five ramps.
@file:Suppress("RestrictedApi")

package com.wathemer.app.settings.photo

import com.google.android.material.color.utilities.Hct
import com.google.android.material.color.utilities.SchemeTonalSpot

internal object MaterialYouTable {

    /** The dark roles the table reads, as opaque colours. */
    class Roles(
        val primary: Int,
        val onPrimary: Int,
        val surface: Int,
        val onSurface: Int,
        val primaryContainer: Int,
        val onPrimaryContainer: Int,
        val surfaceContainerHigh: Int,
        val surfaceContainerHighest: Int,
        val onSurfaceVariant: Int,
        val tertiary: Int,
        val outlineVariant: Int,
        val secondaryContainer: Int,
    )

    /** What Android builds from a seed by default: the dark TonalSpot scheme at standard contrast. */
    fun tonalSpot(seed: Int): Roles {
        val s = SchemeTonalSpot(Hct.fromInt(seed), true, 0.0)
        return Roles(
            primary = s.primary, onPrimary = s.onPrimary, surface = s.surface, onSurface = s.onSurface,
            primaryContainer = s.primaryContainer, onPrimaryContainer = s.onPrimaryContainer,
            surfaceContainerHigh = s.surfaceContainerHigh, surfaceContainerHighest = s.surfaceContainerHighest,
            onSurfaceVariant = s.onSurfaceVariant, tertiary = s.tertiary, outlineVariant = s.outlineVariant,
            secondaryContainer = s.secondaryContainer,
        )
    }

    fun fromRoles(r: Roles): LinkedHashMap<String, Int> {
        // The outgoing time and the unseen tick: the text on the container, mixed part way toward the container.
        val faded = ColorMath.mix(r.onPrimaryContainer, r.primaryContainer, 0.30)
        return ThemeKeys.assemble(
            accent = r.primary, onAccent = r.onPrimary, background = r.surface, text = r.onSurface, link = r.tertiary,
            bubbleIn = r.surfaceContainerHigh, bubbleOut = r.primaryContainer, onBubbleOut = r.onPrimaryContainer, bubbleOutDate = faded,
            tickUnseen = faded, quoteBg = r.surfaceContainerHighest, muted = r.onSurfaceVariant,
            divider = r.outlineVariant, miniFab = r.secondaryContainer,
        )
    }

    /** The five ramps of Android 12 and 13, each asked by stop: 0 is white and 1000 is black. */
    class Ramps(
        val accent1: (Int) -> Int,
        val accent2: (Int) -> Int,
        val accent3: (Int) -> Int,
        val neutral1: (Int) -> Int,
        val neutral2: (Int) -> Int,
    )

    /** The ramps have no tone 6, 17 or 22, so the page, bubbles and raised surfaces take the nearest stops. */
    fun fromRamps(r: Ramps): LinkedHashMap<String, Int> = ThemeKeys.assemble(
        accent = r.accent1(200), onAccent = r.accent1(800), background = r.neutral1(900), text = r.neutral1(100), link = r.accent3(200),
        bubbleIn = r.neutral1(800), bubbleOut = r.accent1(700), onBubbleOut = r.accent1(100), bubbleOutDate = r.accent1(200),
        tickUnseen = r.neutral2(200), quoteBg = r.neutral1(700), muted = r.neutral2(200), divider = r.neutral2(700), miniFab = r.accent2(700),
    )
}
