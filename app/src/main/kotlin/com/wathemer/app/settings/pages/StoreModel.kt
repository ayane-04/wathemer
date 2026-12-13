// What the theme store's screens share: the tabs, what this phone already keeps of each entry, and the nouns they use.
package com.wathemer.app.settings.pages

import androidx.compose.runtime.Immutable
import com.wathemer.app.settings.prefs.ThemeLibrary
import com.wathemer.app.store.StoreCategory
import com.wathemer.app.store.StoreEmoji
import com.wathemer.app.store.StoreIndex
import com.wathemer.app.store.StoreItem
import com.wathemer.app.store.StoreKind
import com.wathemer.app.store.StorePack
import com.wathemer.app.store.StoreTheme
import com.wathemer.app.store.StoreWallpaper
import com.wathemer.app.util.EmojiSets
import com.wathemer.app.util.IconPacks
import java.util.Locale

internal const val TAB_WALLPAPERS = "wallpapers"
internal const val TAB_PACKS = "packs"
internal const val TAB_EMOJI = "emoji"

/** The tab of one theme category; a tab id is also the key its saved state lives under. */
internal fun themeTab(category: String): String = "theme:$category"

internal data class StoreTab(val id: String, val label: String, val count: Int)

/** The strip: a tab per theme category that has a theme, then Wallpapers, Icon packs and Emoji; an empty list has no tab. */
internal fun storeTabs(index: StoreIndex): List<StoreTab> = buildList {
    for (c in index.categories) {
        val n = index.themes.count { it.category == c.id }
        if (n > 0) add(StoreTab(themeTab(c.id), c.name, n))
    }
    if (index.wallpapers.isNotEmpty()) add(StoreTab(TAB_WALLPAPERS, "Wallpapers", index.wallpapers.size))
    if (index.packs.isNotEmpty()) add(StoreTab(TAB_PACKS, "Icon packs", index.packs.size))
    if (index.emojis.isNotEmpty()) add(StoreTab(TAB_EMOJI, "Emoji", index.emojis.size))
}

/** Icon packs and emoji sets have landscape pictures, so their cards go two to a row. */
internal fun landscape(kind: StoreKind): Boolean = kind == StoreKind.PACK || kind == StoreKind.EMOJI

/** The kind a tab lists when it has see-all pages, null for the rest. */
internal fun seeAllKind(tabId: String?): StoreKind? = when (tabId) {
    TAB_WALLPAPERS -> StoreKind.WALLPAPER
    TAB_PACKS -> StoreKind.PACK
    TAB_EMOJI -> StoreKind.EMOJI
    else -> null
}

/** The entries of [kind] in the store's list, and the categories that name them. */
internal fun shelfOf(index: StoreIndex, kind: StoreKind): Pair<List<StoreItem>, List<StoreCategory>> = when (kind) {
    StoreKind.THEME -> index.themes to index.categories
    StoreKind.WALLPAPER -> index.wallpapers to index.wallpaperCategories
    StoreKind.PACK -> index.packs to index.packCategories
    StoreKind.EMOJI -> index.emojis to index.emojiCategories
}

/** What this phone keeps of the store's entries, whatever their kind, and the pack and emoji set in use. */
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
    /** Emoji sets kept here, by id. */
    val emoji: Map<String, EmojiSets.Imported> = emptyMap(),
    /** The chosen emoji set's id, "" for WhatsApp's own. */
    val emojiInUse: String = EmojiSets.DEFAULT,
    /** What the In use row calls the chosen emoji set, "WhatsApp" for none. */
    val emojiInUseName: String = "WhatsApp",
) {
    /** The newest version of [item] this phone keeps, 0 for none. */
    fun versionOf(item: StoreItem): Int = when (item) {
        is StoreTheme -> themes[item.id]?.doc?.store?.version ?: 0
        is StorePack -> packs[item.id]?.version ?: 0
        is StoreWallpaper -> wallpapers[item.id] ?: 0
        is StoreEmoji -> emoji[item.id]?.version ?: 0
    }

    /** True when any copy of [item] is here: a pack the person picked from a file has no version and still counts. */
    fun holds(item: StoreItem): Boolean = when (item) {
        is StoreTheme -> item.id in themes
        is StorePack -> item.id in packs
        is StoreWallpaper -> item.id in wallpapers
        is StoreEmoji -> item.id in emoji
    }

    /** True for the icon pack or the emoji set in use, at the listed version or newer. */
    fun inUse(item: StoreItem): Boolean = when (item) {
        is StorePack -> packInUse == item.id && versionOf(item) >= item.version
        is StoreEmoji -> emojiInUse == item.id && versionOf(item) >= item.version
        else -> false
    }
}

/** An emoji set's chips: its category, Emoji release, emoji count and licence, each left out when the catalogue did not say. */
internal fun emojiChips(set: StoreEmoji, category: String?): List<String> = listOfNotNull(
    category,
    set.emojiVersion.takeIf { it.isNotEmpty() }?.let { "Emoji $it" },
    set.emojiCount.takeIf { it > 0 }?.let { "${String.format(Locale.US, "%,d", it)} emoji" },
    set.licence.takeIf { it.isNotEmpty() },
)

internal fun countOf(kind: StoreKind, n: Int): String = when (kind) {
    StoreKind.THEME -> if (n == 1) "1 theme" else "$n themes"
    StoreKind.WALLPAPER -> if (n == 1) "1 wallpaper" else "$n wallpapers"
    StoreKind.PACK -> if (n == 1) "1 icon pack" else "$n icon packs"
    StoreKind.EMOJI -> if (n == 1) "1 emoji set" else "$n emoji sets"
}
