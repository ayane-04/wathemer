// What the theme store's screens share: the tabs, what this phone already keeps of each entry, and the nouns they use.
package com.wathemer.app.settings.pages

import androidx.compose.runtime.Immutable
import com.wathemer.app.settings.prefs.ThemeLibrary
import com.wathemer.app.store.StoreIndex
import com.wathemer.app.store.StoreItem
import com.wathemer.app.store.StoreKind
import com.wathemer.app.store.StorePack
import com.wathemer.app.store.StoreTheme
import com.wathemer.app.store.StoreWallpaper
import com.wathemer.app.util.IconPacks

internal const val TAB_WALLPAPERS = "wallpapers"
internal const val TAB_PACKS = "packs"

/** The tab of one theme category; a tab id is also the key its saved state lives under. */
internal fun themeTab(category: String): String = "theme:$category"

internal data class StoreTab(val id: String, val label: String, val count: Int)

/** The strip: a tab per theme category that has a theme, then Wallpapers, then Icon packs; an empty list has no tab. */
internal fun storeTabs(index: StoreIndex): List<StoreTab> = buildList {
    for (c in index.categories) {
        val n = index.themes.count { it.category == c.id }
        if (n > 0) add(StoreTab(themeTab(c.id), c.name, n))
    }
    if (index.wallpapers.isNotEmpty()) add(StoreTab(TAB_WALLPAPERS, "Wallpapers", index.wallpapers.size))
    if (index.packs.isNotEmpty()) add(StoreTab(TAB_PACKS, "Icon packs", index.packs.size))
}

/** What this phone keeps of the store's entries, whatever their kind, and the pack in use. */
@Immutable
internal class StoreHave(
    /** Saved themes, by store id; the newest copy of each. */
    val themes: Map<String, ThemeLibrary.Slot> = emptyMap(),
    /** Imported icon packs, by id; [IconPacks.Imported.version] is 0 for one the person picked from a file. */
    val packs: Map<String, IconPacks.Imported> = emptyMap(),
    /** Fetched wallpapers: the newest version held, by id. */
    val wallpapers: Map<String, Int> = emptyMap(),
    /** The chosen pack's id, "" for WhatsApp's own icons. */
    val packInUse: String = IconPacks.DEFAULT,
    /** What the In use row calls the chosen pack, "Default" for none. */
    val packInUseName: String = "Default",
) {
    /** The newest version of [item] this phone keeps, 0 for none. */
    fun versionOf(item: StoreItem): Int = when (item) {
        is StoreTheme -> themes[item.id]?.doc?.store?.version ?: 0
        is StorePack -> packs[item.id]?.version ?: 0
        is StoreWallpaper -> wallpapers[item.id] ?: 0
    }

    /** True when any copy of [item] is here: a pack the person picked from a file has no version and still counts. */
    fun holds(item: StoreItem): Boolean = when (item) {
        is StoreTheme -> item.id in themes
        is StorePack -> item.id in packs
        is StoreWallpaper -> item.id in wallpapers
    }

    /** True for the icon pack in use, at the listed version or newer. */
    fun inUse(item: StoreItem): Boolean = item is StorePack && packInUse == item.id && versionOf(item) >= item.version
}

internal fun countOf(kind: StoreKind, n: Int): String = when (kind) {
    StoreKind.THEME -> if (n == 1) "1 theme" else "$n themes"
    StoreKind.WALLPAPER -> if (n == 1) "1 wallpaper" else "$n wallpapers"
    StoreKind.PACK -> if (n == 1) "1 icon pack" else "$n icon packs"
}
