// Flags the settings UI keeps for itself, in the app-private file PendingRestart uses and never in the module store the hooks read.
package com.wathemer.app.settings

import android.content.Context
import androidx.compose.runtime.mutableStateOf

object UiFlags {
    private const val FILE = "wathemer_ui"
    private const val KEY_MOVED = "moved_dismissed"
    private const val KEY_SCREENS_MOVED = "moved_screens_dismissed"

    // Dismissed until load says otherwise, so the card never flashes in.
    val movedDismissed = mutableStateOf(true)

    // The Customize Screens line has its own flag, so a card dismissed long ago comes back with this line alone.
    val screensMovedDismissed = mutableStateOf(true)

    /** A launch with no install marker is a fresh install: it is marked dismissed now, so no later launch can show the card. */
    fun load(context: Context, returning: Boolean) {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        if (returning) {
            movedDismissed.value = prefs.getBoolean(KEY_MOVED, false)
            screensMovedDismissed.value = prefs.getBoolean(KEY_SCREENS_MOVED, false)
        } else {
            movedDismissed.value = true
            screensMovedDismissed.value = true
            prefs.edit().putBoolean(KEY_MOVED, true).putBoolean(KEY_SCREENS_MOVED, true).apply()
        }
    }

    fun dismissMoved(context: Context) {
        movedDismissed.value = true
        screensMovedDismissed.value = true
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean(KEY_MOVED, true).putBoolean(KEY_SCREENS_MOVED, true).apply()
    }
}
