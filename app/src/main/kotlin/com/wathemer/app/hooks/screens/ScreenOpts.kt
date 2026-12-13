// The Customize Screens choices as WhatsApp's process sees them, read once at start with the glass prefs.
package com.wathemer.app.hooks.screens

import com.wathemer.app.hooks.HookLog
import com.wathemer.app.util.Redesign
import com.wathemer.app.util.ScreenOptions

internal object ScreenOpts {
    private val values = HashMap<String, String>()

    /** Liquid Glass at load; without it a caller must draw nothing a glass helper would. */
    var glass = false
        private set

    /** Read once at start; [cards] must be the stored Cards behind lists switch, which counts only with [glass]. */
    fun load(glass: Boolean, cards: Boolean, read: (String, String) -> String) {
        this.glass = glass
        val settings = Redesign.Choice.of(runCatching { read(Redesign.SETTINGS.key, Redesign.Choice.DEFAULT.id) }.getOrNull())
        for (o in ScreenOptions.ALL) {
            // A value that cannot be read leaves that option at its default, and the glass prefs after this call still load.
            val stored = ScreenOptions.valid(o, runCatching { read(o.key, o.default) }.getOrNull())
            val need = ScreenOptions.unmet(o, stored, glass, cards, settings)
            // Logged, or a choice set aside reads as a hook that never ran.
            if (need != null && stored != o.default) HookLog.skip("screens/" + o.key.removePrefix("screens_"), "$stored needs ${need.what}")
            values[o.key] = ScreenOptions.applied(o, stored, glass, cards, settings)
        }
    }

    fun of(option: ScreenOptions.Option): String = values[option.key] ?: option.default

    fun on(option: ScreenOptions.Option): Boolean = of(option) != option.default

    fun anyOn(page: ScreenOptions.Page): Boolean = ScreenOptions.onPage(page).any { on(it) }
}
