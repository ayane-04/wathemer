// The Customize Screens choices as WhatsApp's process sees them, read once at start with the glass prefs.
package com.wathemer.app.hooks.screens

import com.wathemer.app.util.ScreenOptions

internal object ScreenOpts {
    private val values = HashMap<String, String>()

    /** Called from the glass prefs load, so with Liquid Glass off every option stays at its default. */
    fun load(read: (String, String) -> String) {
        // A value that cannot be read leaves that option at its default, and the glass prefs after this call still load.
        for (o in ScreenOptions.ALL) values[o.key] = ScreenOptions.valid(o, runCatching { read(o.key, o.default) }.getOrNull())
    }

    fun of(option: ScreenOptions.Option): String = values[option.key] ?: option.default

    fun on(option: ScreenOptions.Option): Boolean = of(option) != option.default

    fun anyOn(page: ScreenOptions.Page): Boolean = ScreenOptions.onPage(page).any { on(it) }
}
