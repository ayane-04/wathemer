// The store catalogue, schema 1: the publish tool checks these rules before signing, and the app holds it to them again.
package com.wathemer.app.store

import com.wathemer.app.settings.prefs.ThemeFile
import com.wathemer.app.util.EmojiSetFile
import com.wathemer.app.util.IconPacks
import org.json.JSONArray
import org.json.JSONObject

/** A file on the store's site, fetched only from this path and kept only when it matches [sha256]. */
data class StoreAsset(val path: String, val sha256: String)

data class StoreCategory(val id: String, val name: String)

/** What the store lists; each kind has its own release tag prefix, file extension and folder on the site. */
enum class StoreKind(val key: String, val tagPrefix: String, val extension: String, val folder: String) {
    THEME("theme", "", "wathemer", "themes"),
    PACK("pack", "pk-", "wtpack", "packs"),
    WALLPAPER("wallpaper", "wp-", "webp", "wallpapers"),
    EMOJI("emoji", "em-", "wtemoji", "emoji");

    /** The one release asset of an entry, rebuilt here and compared whole against the catalogue. */
    fun releaseUrl(target: StoreTarget, id: String, version: Int): String {
        val tag = "$tagPrefix$id-v$version"
        return "${target.releases}$tag/$tag.$extension"
    }

    /** The site folder that holds an entry's pictures. */
    fun siteFolder(id: String, version: Int): String = "$folder/$id/$version/"
}

/** What every entry shares, whatever its kind: the shape the session downloads and the screens list. */
sealed interface StoreItem {
    val kind: StoreKind
    val id: String
    val version: Int
    val name: String
    val author: String
    val category: String
    val added: String
    val updated: String
    val minApp: Int
    val fileUrl: String
    val fileSize: Long
    val fileSha256: String
    val thumb: StoreAsset

    /** Listed either way; false when this build cannot use it, so the store offers no Get. */
    val usable: Boolean

    /** Every picture of the entry on the site: the one list the cleanup keeps by. */
    val pictures: List<StoreAsset>

    /** Downloads are keyed by kind as well as id: an Abyss theme and an Abyss wallpaper are two entries. */
    val key: String get() = "${kind.key}:$id"
}

data class StoreTheme(
    override val id: String,
    override val version: Int,
    override val name: String,
    override val author: String,
    val description: String,
    override val category: String,
    override val added: String,
    override val updated: String,
    val format: Int,
    override val minApp: Int,
    val carries: Set<String>,
    val tags: List<String>,
    override val fileUrl: String,
    override val fileSize: Long,
    override val fileSha256: String,
    override val thumb: StoreAsset,
    val shots: List<StoreAsset>,
    val previewHeader: StoreAsset?,
    val previewWallpaper: StoreAsset?,
    override val usable: Boolean,
) : StoreItem {
    override val kind: StoreKind get() = StoreKind.THEME
    override val pictures: List<StoreAsset> get() = listOf(thumb) + shots + listOfNotNull(previewHeader, previewWallpaper)
}

/** An icon pack: [colour] says it keeps its own colours, [icons] how many it draws. */
data class StorePack(
    override val id: String,
    override val version: Int,
    override val name: String,
    override val author: String,
    val description: String,
    override val category: String,
    override val added: String,
    override val updated: String,
    override val minApp: Int,
    val tags: List<String>,
    val colour: Boolean,
    val icons: Int,
    override val fileUrl: String,
    override val fileSize: Long,
    override val fileSha256: String,
    override val thumb: StoreAsset,
    val shots: List<StoreAsset>,
    override val usable: Boolean,
) : StoreItem {
    override val kind: StoreKind get() = StoreKind.PACK
    override val pictures: List<StoreAsset> get() = listOf(thumb) + shots
}

/** A wallpaper: [dim] is the Dim Apply sets with the picture, [width] and [height] are 0 when the catalogue did not say. */
data class StoreWallpaper(
    override val id: String,
    override val version: Int,
    override val name: String,
    override val author: String,
    override val category: String,
    override val added: String,
    override val updated: String,
    override val minApp: Int,
    val type: String,
    val dim: Int,
    val width: Int,
    val height: Int,
    override val fileUrl: String,
    override val fileSize: Long,
    override val fileSha256: String,
    override val thumb: StoreAsset,
    val preview: StoreAsset?,
    override val usable: Boolean,
) : StoreItem {
    override val kind: StoreKind get() = StoreKind.WALLPAPER
    override val pictures: List<StoreAsset> get() = listOfNotNull(thumb, preview)
}

/** An emoji set: [emojiVersion] is the Unicode release it follows and [emojiCount] how many emoji it draws, each empty or 0 when the catalogue did not say. */
data class StoreEmoji(
    override val id: String,
    override val version: Int,
    override val name: String,
    override val author: String,
    val description: String,
    override val category: String,
    override val added: String,
    override val updated: String,
    override val minApp: Int,
    val tags: List<String>,
    val emojiVersion: String,
    val licence: String,
    val emojiCount: Int,
    override val fileUrl: String,
    override val fileSize: Long,
    override val fileSha256: String,
    override val thumb: StoreAsset,
    val shots: List<StoreAsset>,
    override val usable: Boolean,
) : StoreItem {
    override val kind: StoreKind get() = StoreKind.EMOJI
    override val pictures: List<StoreAsset> get() = listOf(thumb) + shots
}

data class StoreIndex(
    val store: String,
    val serial: Int,
    val generated: String,
    val expires: String,
    val revokeKeys: Set<String>,
    val categories: List<StoreCategory>,
    val themes: List<StoreTheme>,
    val packCategories: List<StoreCategory> = emptyList(),
    val packs: List<StorePack> = emptyList(),
    val wallpaperCategories: List<StoreCategory> = emptyList(),
    val wallpapers: List<StoreWallpaper> = emptyList(),
    val emojiCategories: List<StoreCategory> = emptyList(),
    val emojis: List<StoreEmoji> = emptyList(),
) {

    /** Every entry of every kind, in the catalogue's own order. */
    val items: List<StoreItem> get() = themes + packs + wallpapers + emojis

    /** The checksums of every release file the catalogue names. */
    fun downloadShas(): Set<String> = items.mapTo(HashSet()) { it.fileSha256 }

    /** The checksums of every picture the catalogue names, of every kind. */
    fun pictureShas(): Set<String> = items.flatMapTo(HashSet()) { item -> item.pictures.map { it.sha256 } }

    sealed interface Parsed {
        data class Ok(val index: StoreIndex) : Parsed
        /** Signed, but in a schema this build cannot read: the app needs updating, not the store. */
        data object NewerSchema : Parsed
        data class Refused(val reason: String) : Parsed
    }

    companion object {
        const val SCHEMA = 1
        const val MAX_BYTES = 4 * 1024 * 1024

        val CARRIES = setOf("wallpaper", "font", "glass")

        /** The only wallpaper type this build uses; any other is left out, so a later type never breaks the list. */
        const val TYPE_STATIC = "static"

        private const val MAX_THEMES = 2000
        private const val MAX_PACKS = 2000
        private const val MAX_WALLPAPERS = 2000
        private const val MAX_EMOJI_SETS = 2000
        private const val MAX_FILE_BYTES = 80 * 1024 * 1024
        private const val MAX_SHOTS = 8
        private const val MAX_TAGS = 8
        private const val MAX_CATEGORIES = 8
        private const val MAX_KIND_CATEGORIES = 24
        private const val MAX_REVOKED = 8
        private const val MAX_SIDE = 16384
        private const val MAX_ICONS = 100_000
        private const val NAME_MAX = 48
        private const val AUTHOR_MAX = 40
        private const val DESCRIPTION_MAX = 600
        private const val CATEGORY_NAME_MAX = 24

        private val SHORT_ID = Regex("^[a-z0-9][a-z0-9-]{0,23}$")
        private val KEY_ID = Regex("^[0-9a-f]{8}$")
        private val HEX64 = Regex("^[0-9a-f]{64}$")
        private val EMOJI_VERSION = Regex("^[0-9]{1,2}\\.[0-9]{1,2}$")
        private val SPDX = Regex("^[A-Za-z0-9][A-Za-z0-9.+-]{0,39}$")
        private val DATE = Regex("^[0-9]{4}-[0-9]{2}-[0-9]{2}$")
        private val STAMP = Regex("^[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}Z$")

        /** The whole catalogue is refused when its frame is wrong; one bad entry is only left out. */
        fun parse(payload: ByteArray, target: StoreTarget): Parsed {
            if (payload.size > MAX_BYTES) return Parsed.Refused("larger than a catalogue may be")
            val root = runCatching { JSONObject(String(payload, Charsets.UTF_8)) }.getOrNull()
                ?: return Parsed.Refused("not a catalogue")
            // Typed reads throughout: org.json would turn the text "3" into the number 3.
            val schema = root.opt("schema") as? Int ?: return Parsed.Refused("no schema")
            if (schema > SCHEMA) return Parsed.NewerSchema
            if (schema != SCHEMA) return Parsed.Refused("schema $schema")
            if (root.opt("store") != target.storeId) return Parsed.Refused("a catalogue for another store")
            val serial = (root.opt("serial") as? Int)?.takeIf { it >= 1 } ?: return Parsed.Refused("no serial")
            val revoked = keyIds(root.opt("revokeKeys")) ?: return Parsed.Refused("a bad list of revoked keys")
            val categories = categories(root.opt("categories") as? JSONArray, MAX_CATEGORIES)
            if (categories.isEmpty()) return Parsed.Refused("no categories")
            val list = root.opt("themes") as? JSONArray ?: return Parsed.Refused("no theme list")
            val categoryIds = categories.mapTo(HashSet()) { it.id }
            val themes = entries(list, MAX_THEMES) { o, id -> theme(o, id, categoryIds, target) }
            // The lists a later store added: absent or broken, they are empty, and the themes stay.
            val packCategories = categories(root.opt("packCategories") as? JSONArray, MAX_KIND_CATEGORIES)
            val packCategoryIds = packCategories.mapTo(HashSet()) { it.id }
            val packs = entries(root.opt("packs") as? JSONArray, MAX_PACKS) { o, id -> pack(o, id, packCategoryIds, target) }
            val wallpaperCategories = categories(root.opt("wallpaperCategories") as? JSONArray, MAX_KIND_CATEGORIES)
            val wallpaperCategoryIds = wallpaperCategories.mapTo(HashSet()) { it.id }
            val wallpapers = entries(root.opt("wallpapers") as? JSONArray, MAX_WALLPAPERS) { o, id -> wallpaper(o, id, wallpaperCategoryIds, target) }
            val emojiCategories = categories(root.opt("emojiCategories") as? JSONArray, MAX_KIND_CATEGORIES)
            val emojiCategoryIds = emojiCategories.mapTo(HashSet()) { it.id }
            val emojis = entries(root.opt("emojis") as? JSONArray, MAX_EMOJI_SETS) { o, id -> emoji(o, id, emojiCategoryIds, target) }
            val generated = (root.opt("generated") as? String)?.takeIf { STAMP.matches(it) }.orEmpty()
            return Parsed.Ok(
                StoreIndex(
                    target.storeId, serial, generated, date(root.opt("expires")), revoked, categories, themes,
                    packCategories, packs, wallpaperCategories, wallpapers, emojiCategories, emojis,
                ),
            )
        }

        /** The entries of one list, capped; the first entry under an id holds it, even when it is the one left out. */
        private fun <T> entries(list: JSONArray?, cap: Int, build: (JSONObject, String) -> T?): List<T> {
            if (list == null) return emptyList()
            val seen = HashSet<String>()
            val out = ArrayList<T>()
            for (i in 0 until minOf(list.length(), cap)) {
                val o = list.opt(i) as? JSONObject ?: continue
                val id = o.opt("id") as? String ?: continue
                if (!ThemeFile.STORE_ID.matches(id) || !seen.add(id)) continue
                build(o, id)?.let { out += it }
            }
            return out
        }

        private fun theme(o: JSONObject, id: String, categoryIds: Set<String>, target: StoreTarget): StoreTheme? {
            val version = (o.opt("version") as? Int)?.takeIf { it in 1..1_000_000 } ?: return null
            val name = text(o.opt("name"), NAME_MAX).takeIf { it.isNotEmpty() } ?: return null
            val author = text(o.opt("author"), AUTHOR_MAX).takeIf { it.isNotEmpty() } ?: return null
            val category = (o.opt("category") as? String)?.takeIf { it in categoryIds } ?: return null
            val format = (o.opt("format") as? Int)?.takeIf { it >= 1 } ?: return null
            val minApp = (o.opt("minApp") as? Int)?.takeIf { it >= 1 } ?: return null
            val file = o.opt("file") as? JSONObject ?: return null
            // Rebuilt here and compared whole: the catalogue cannot point a download anywhere else.
            val url = StoreKind.THEME.releaseUrl(target, id, version)
            if (file.opt("url") != url) return null
            val size = (file.opt("size") as? Int)?.takeIf { it in 1..MAX_FILE_BYTES } ?: return null
            val sha = hex64(file.opt("sha256")) ?: return null
            val base = StoreKind.THEME.siteFolder(id, version)
            val thumb = asset(o.opt("thumb"), base + "thumb.webp") ?: return null
            val shots = shots(o.opt("shots"), base)
            val preview = o.opt("preview") as? JSONObject
            return StoreTheme(
                id = id,
                version = version,
                name = name,
                author = author,
                description = text(o.opt("description"), DESCRIPTION_MAX),
                category = category,
                added = date(o.opt("added")),
                updated = date(o.opt("updated")),
                format = format,
                minApp = minApp,
                // A value a later store adds is skipped, not a reason to hide the theme.
                carries = strings(o.opt("carries")).filterTo(LinkedHashSet()) { it in CARRIES },
                tags = tags(o.opt("tags")),
                fileUrl = url,
                fileSize = size.toLong(),
                fileSha256 = sha,
                thumb = thumb,
                shots = shots,
                previewHeader = asset(preview?.opt("header"), base + "theme.json"),
                previewWallpaper = asset(preview?.opt("wallpaper"), base + "wallpaper.webp"),
                usable = format <= target.readerFormat && minApp <= target.versionCode,
            )
        }

        private fun pack(o: JSONObject, id: String, categoryIds: Set<String>, target: StoreTarget): StorePack? {
            // A pack under a retired id is not offered: the importer would refuse it.
            if (IconPacks.reserved(id)) return null
            val version = (o.opt("version") as? Int)?.takeIf { it in 1..1_000_000 } ?: return null
            val name = text(o.opt("name"), NAME_MAX).takeIf { it.isNotEmpty() } ?: return null
            val author = text(o.opt("author"), AUTHOR_MAX).takeIf { it.isNotEmpty() } ?: return null
            val category = (o.opt("category") as? String)?.takeIf { it in categoryIds } ?: return null
            val minApp = (o.opt("minApp") as? Int)?.takeIf { it >= 1 } ?: return null
            val file = o.opt("file") as? JSONObject ?: return null
            val url = StoreKind.PACK.releaseUrl(target, id, version)
            if (file.opt("url") != url) return null
            val size = (file.opt("size") as? Int)?.takeIf { it in 1..MAX_FILE_BYTES } ?: return null
            val sha = hex64(file.opt("sha256")) ?: return null
            val base = StoreKind.PACK.siteFolder(id, version)
            val thumb = asset(o.opt("thumb"), base + "thumb.webp") ?: return null
            return StorePack(
                id = id,
                version = version,
                name = name,
                author = author,
                description = text(o.opt("description"), DESCRIPTION_MAX),
                category = category,
                added = date(o.opt("added")),
                updated = date(o.opt("updated")),
                minApp = minApp,
                tags = tags(o.opt("tags")),
                colour = o.opt("colour") as? Boolean ?: false,
                icons = (o.opt("icons") as? Int)?.takeIf { it in 0..MAX_ICONS } ?: 0,
                fileUrl = url,
                fileSize = size.toLong(),
                fileSha256 = sha,
                thumb = thumb,
                shots = shots(o.opt("shots"), base),
                usable = minApp <= target.versionCode,
            )
        }

        private fun wallpaper(o: JSONObject, id: String, categoryIds: Set<String>, target: StoreTarget): StoreWallpaper? {
            // Read before anything else: an entry of a type this build does not know is left out whole.
            val type = (o.opt("type") as? String)?.takeIf { it == TYPE_STATIC } ?: return null
            val version = (o.opt("version") as? Int)?.takeIf { it in 1..1_000_000 } ?: return null
            val name = text(o.opt("name"), NAME_MAX).takeIf { it.isNotEmpty() } ?: return null
            val author = text(o.opt("author"), AUTHOR_MAX).takeIf { it.isNotEmpty() } ?: return null
            val category = (o.opt("category") as? String)?.takeIf { it in categoryIds } ?: return null
            val minApp = (o.opt("minApp") as? Int)?.takeIf { it >= 1 } ?: return null
            // Absent means no Dim; a value that is there must be a percent.
            val dim = when (val v = o.opt("dim")) {
                null -> 0
                is Int -> v.takeIf { it in 0..100 } ?: return null
                else -> return null
            }
            val file = o.opt("file") as? JSONObject ?: return null
            val url = StoreKind.WALLPAPER.releaseUrl(target, id, version)
            if (file.opt("url") != url) return null
            val size = (file.opt("size") as? Int)?.takeIf { it in 1..MAX_FILE_BYTES } ?: return null
            val sha = hex64(file.opt("sha256")) ?: return null
            val base = StoreKind.WALLPAPER.siteFolder(id, version)
            val thumb = asset(o.opt("thumb"), base + "thumb.webp") ?: return null
            return StoreWallpaper(
                id = id,
                version = version,
                name = name,
                author = author,
                category = category,
                added = date(o.opt("added")),
                updated = date(o.opt("updated")),
                minApp = minApp,
                type = type,
                dim = dim,
                width = side(o.opt("width")),
                height = side(o.opt("height")),
                fileUrl = url,
                fileSize = size.toLong(),
                fileSha256 = sha,
                thumb = thumb,
                preview = asset(o.opt("preview"), base + "preview.webp"),
                usable = minApp <= target.versionCode,
            )
        }

        private fun emoji(o: JSONObject, id: String, categoryIds: Set<String>, target: StoreTarget): StoreEmoji? {
            val version = (o.opt("version") as? Int)?.takeIf { it in 1..1_000_000 } ?: return null
            val name = text(o.opt("name"), NAME_MAX).takeIf { it.isNotEmpty() } ?: return null
            val author = text(o.opt("author"), AUTHOR_MAX).takeIf { it.isNotEmpty() } ?: return null
            val category = (o.opt("category") as? String)?.takeIf { it in categoryIds } ?: return null
            val minApp = (o.opt("minApp") as? Int)?.takeIf { it >= 1 } ?: return null
            val file = o.opt("file") as? JSONObject ?: return null
            val url = StoreKind.EMOJI.releaseUrl(target, id, version)
            if (file.opt("url") != url) return null
            val size = (file.opt("size") as? Int)?.takeIf { it in 1..MAX_FILE_BYTES } ?: return null
            val sha = hex64(file.opt("sha256")) ?: return null
            val base = StoreKind.EMOJI.siteFolder(id, version)
            val thumb = asset(o.opt("thumb"), base + "thumb.webp") ?: return null
            return StoreEmoji(
                id = id,
                version = version,
                name = name,
                author = author,
                description = text(o.opt("description"), DESCRIPTION_MAX),
                category = category,
                added = date(o.opt("added")),
                updated = date(o.opt("updated")),
                minApp = minApp,
                tags = tags(o.opt("tags")),
                emojiVersion = (o.opt("emojiVersion") as? String)?.takeIf { EMOJI_VERSION.matches(it) }.orEmpty(),
                licence = (o.opt("licence") as? String)?.takeIf { SPDX.matches(it) }.orEmpty(),
                emojiCount = (o.opt("pictures") as? Int)?.takeIf { it in 1..EmojiSetFile.MAX_COUNT } ?: 0,
                fileUrl = url,
                fileSize = size.toLong(),
                fileSha256 = sha,
                thumb = thumb,
                shots = shots(o.opt("shots"), base),
                usable = minApp <= target.versionCode,
            )
        }

        private fun shots(value: Any?, base: String): List<StoreAsset> {
            val list = value as? JSONArray
            return (0 until minOf(list?.length() ?: 0, MAX_SHOTS)).mapNotNull { n ->
                asset(list?.opt(n), base + "shot-${n + 1}.webp")
            }
        }

        private fun tags(value: Any?): List<String> = strings(value).filter { SHORT_ID.matches(it) }.distinct().take(MAX_TAGS)

        private fun categories(list: JSONArray?, max: Int): List<StoreCategory> {
            val out = ArrayList<StoreCategory>()
            for (i in 0 until (list?.length() ?: 0)) {
                if (out.size == max) break
                val o = list?.opt(i) as? JSONObject ?: continue
                val id = o.opt("id") as? String ?: continue
                if (!SHORT_ID.matches(id) || out.any { it.id == id }) continue
                val name = text(o.opt("name"), CATEGORY_NAME_MAX)
                if (name.isNotEmpty()) out += StoreCategory(id, name)
            }
            return out
        }

        private fun keyIds(value: Any?): Set<String>? {
            val list = value as? JSONArray ?: return null
            if (list.length() > MAX_REVOKED) return null
            val out = LinkedHashSet<String>()
            for (i in 0 until list.length()) {
                val id = list.opt(i) as? String ?: return null
                if (!KEY_ID.matches(id)) return null
                out += id
            }
            return out
        }

        private fun asset(value: Any?, path: String): StoreAsset? {
            val o = value as? JSONObject ?: return null
            if (o.opt("path") != path) return null
            return hex64(o.opt("sha256"))?.let { StoreAsset(path, it) }
        }

        private fun strings(value: Any?): List<String> {
            val list = value as? JSONArray ?: return emptyList()
            return (0 until list.length()).mapNotNull { list.opt(it) as? String }
        }

        /** A picture side for display only: 0 when the catalogue did not give a sane one. */
        private fun side(value: Any?): Int = (value as? Int)?.takeIf { it in 1..MAX_SIDE } ?: 0

        private fun text(value: Any?, limit: Int): String = (value as? String)?.let { cleanText(it, limit) }.orEmpty()

        private fun date(value: Any?): String = (value as? String)?.takeIf { DATE.matches(it) }.orEmpty()

        private fun hex64(value: Any?): String? = (value as? String)?.takeIf { HEX64.matches(it) }
    }
}
