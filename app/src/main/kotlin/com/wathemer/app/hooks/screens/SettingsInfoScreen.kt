// Settings and info pages: grouped settings cards, icon tiles, the info backdrop and tiles, page titles and media tiles.
package com.wathemer.app.hooks.screens

import android.app.Application
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.util.ScreenOptions

internal object SettingsInfoScreen {

    /** Each option's work lives in its own object; none installs unless its option differs from the default. */
    fun install(app: Application) {
        if (!ScreenOpts.anyOn(ScreenOptions.Page.SettingsInfo)) return
        if (ScreenOpts.on(ScreenOptions.SETTINGS_LIST) || ScreenOpts.on(ScreenOptions.SETTINGS_ICONS)) step("settingsRows") { SettingsGroups.install(app) }
        if (ScreenOpts.on(ScreenOptions.INFO_HEADER) || ScreenOpts.on(ScreenOptions.INFO_BUTTONS)) step("infoPages") { InfoPages.install(app) }
        if (ScreenOpts.on(ScreenOptions.PAGE_TITLES)) step("pageTitles") { PageTitles.install(app) }
        if (ScreenOpts.on(ScreenOptions.MEDIA_TILES)) step("mediaTiles") { MediaTiles.install(app) }
    }

    private inline fun step(name: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            HookLog.fail("screens/$name", t)
        }
    }
}
