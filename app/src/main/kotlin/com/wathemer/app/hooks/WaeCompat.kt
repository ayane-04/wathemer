// WaEnhancer compatibility: one switch over every treatment of a surface that module adds or reveals.
package com.wathemer.app.hooks

import com.wathemer.app.settings.prefs.Prefs
import de.robv.android.xposed.XposedBridge

object WaeCompat {

    private const val TAG = "WaThemer.WaeCompat"

    /** Read once at app create; off leaves every WaEnhancer surface as stock WaThemer paints it. */
    @Volatile var enabled = true

    /** Set for the rest of the process once WaEnhancer's Floating Bottom Bar is seen to have moved the tab bar. */
    @Volatile var floatingBar = false
        private set

    fun load() {
        enabled = ModulePrefs.open().getBoolean(Prefs.KEY_WAE_COMPAT, true)
        XposedBridge.log("[$TAG] ${if (enabled) "on" else "off"}")
    }

    /** Only with the switch on; the first call logs. */
    fun noteFloatingBar() {
        if (!enabled || floatingBar) return
        floatingBar = true
        XposedBridge.log("[$TAG] floating bottom bar seen")
    }
}
