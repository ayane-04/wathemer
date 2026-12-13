// Emoji sets: how the stored choice reads and the list of sets this phone keeps.
package com.wathemer.app.util

import org.json.JSONArray
import org.json.JSONObject

object EmojiSets {

    /** The stored choice for WhatsApp's own emoji. */
    const val DEFAULT = ""

    /** Ids are lowercase words joined by dashes, the same rule the theme store holds its ids to. */
    val ID = Regex("^[a-z0-9][a-z0-9-]{0,39}$")

    /** The most sets a phone keeps; each is a large file, and the chosen one is stored twice. */
    const val MAX_IMPORTED = 8

    /** The settings app's folder for the sets; the library writes it and the provider serves it. */
    const val DIR = "emoji"

    /** The start of WhatsApp's own copy of the chosen set, which a stamp completes. */
    const val HOST_COPY_PREFIX = "wt_emoji_"

    /** The start of the file that maps a set's pictures to WhatsApp's own numbers. */
    const val HOST_MAP_PREFIX = "wt_emojimap_"

    private const val NAME_MAX = 40

    /** The size choice is a percent of the set's pictures as WhatsApp draws them; 100 leaves every one as it is. */
    const val SIZE_DEFAULT = 100
    const val SIZE_MIN = 80
    const val SIZE_MAX = 130
    const val SIZE_STEP = 5

    fun clampSize(percent: Int): Int = percent.coerceIn(SIZE_MIN, SIZE_MAX)

    /** The file name a stamp gives a set in [DIR]; the list holds no file names, so none can point elsewhere. */
    fun libraryFile(stamp: Int): String = "$stamp${EmojiSetFile.EXTENSION}"

    /** The canonical form of a stored id. */
    fun choice(stored: String?): String = stored?.trim().orEmpty()

    /** The set a choice names among the [imported] ids; a missing or removed one reads as WhatsApp's own. */
    fun resolve(stored: String, imported: Collection<String>): String {
        val id = choice(stored)
        return if (id.isNotEmpty() && id in imported) id else DEFAULT
    }

    /** One set kept on this phone: [stamp] is never reused and names its file, [version] is the store's, 0 for a pick from a file. */
    data class Imported(val id: String, val name: String, val stamp: Int, val version: Int = 0) {
        val file: String get() = libraryFile(stamp)
    }

    /** The list the settings app stores and the hook reads; anything unreadable is dropped, never repaired. */
    fun parseImported(json: String?): List<Imported> = runCatching {
        val arr = JSONArray(if (json.isNullOrBlank()) "[]" else json)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id")
            val stamp = o.optInt("stamp", 0)
            if (!ID.matches(id) || stamp <= 0) return@mapNotNull null
            Imported(id, o.optString("name").take(NAME_MAX).ifBlank { id }, stamp, o.optInt("version", 0).coerceAtLeast(0))
        }.distinctBy { it.id }
    }.getOrDefault(emptyList())

    fun serializeImported(list: List<Imported>): String {
        val arr = JSONArray()
        list.forEach { s ->
            val o = JSONObject().put("id", s.id).put("name", s.name).put("stamp", s.stamp)
            if (s.version > 0) o.put("version", s.version)
            arr.put(o)
        }
        return arr.toString()
    }
}
