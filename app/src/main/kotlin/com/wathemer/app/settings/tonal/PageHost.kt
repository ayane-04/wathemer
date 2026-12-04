// What every Tonal page shares: prefs, the live snapshot, navigation, messages, and the search highlight.
package com.wathemer.app.settings.tonal

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp
import com.wathemer.app.settings.nav.NavController
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.preview.ThemeSnapshot
import com.wathemer.app.settings.preview.snapshotFromPrefs
import com.wathemer.app.settings.registry.Setting

@Stable
class PageHost(
    val prefs: Prefs,
    val snapshot: MutableState<ThemeSnapshot>,
    val nav: NavController,
    val onMessage: (String) -> Unit,
    /** The same message held for longer, for text the user has to read. */
    val onLongMessage: (String) -> Unit = onMessage,
) {
    /** The search overlay is open; the landing page's pill sets it and the root draws the overlay. */
    var searching by mutableStateOf(false)

    /** How far a bar pinned to the foot of the page raises the messages, so one never covers the bar's button. */
    var messageLift by mutableStateOf(0.dp)
}

val LocalPageHost = staticCompositionLocalOf<PageHost> { error("PageHost not provided") }

/** Rebuilds the snapshot from prefs after a write that moves more than one field; the wallpaper stamp survives. */
fun MutableState<ThemeSnapshot>.reseed(prefs: Prefs) {
    value = snapshotFromPrefs(prefs).copy(wallpaperStamp = value.wallpaperStamp)
}

/** A local mirror of one pref: assign [value] to mirror without writing, [set] to write through. */
@Stable
class PrefValue<T>(initial: T, private val write: (T) -> Unit) {
    var value by mutableStateOf(initial)

    fun set(v: T) {
        value = v
        write(v)
    }
}

@Composable
fun <T> rememberPref(read: () -> T, write: (T) -> Unit): PrefValue<T> = remember { PrefValue(read(), write) }

/** The control a search result asked to show, while its page flashes it. */
val LocalHighlight = compositionLocalOf<Setting?> { null }

/** The setting a tapped search result wants shown; the page it lives on takes it on first composition. */
object SearchHighlight {
    val target = mutableStateOf<Setting?>(null)
}
