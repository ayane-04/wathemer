// The names of WhatsApp's own copy of a set and of its map, and which of them a start of WhatsApp deletes.
package com.wathemer.app.util

object EmojiHostFiles {

    /** A part file this old is a crashed write's, not one in progress. */
    const val STALE_PART_MS = 60_000L

    private const val PART = ".part"

    private val OURS = Regex("^(" + Regex.escape(EmojiSets.HOST_COPY_PREFIX) + "|" + Regex.escape(EmojiSets.HOST_MAP_PREFIX) + ")([1-9][0-9]{0,9})(\\.part[0-9]{1,10})?$")

    fun copyName(stamp: Int): String = EmojiSets.HOST_COPY_PREFIX + stamp

    fun mapName(stamp: Int): String = EmojiSets.HOST_MAP_PREFIX + stamp

    /** The process id in the name, so two processes never write one part file. */
    fun partName(name: String, pid: Int): String = "$name$PART$pid"

    /** Every copy and map but the chosen set's ([keep] 0 for WhatsApp's own), and the chosen set's part files once a minute old; any other name is left alone. */
    fun stale(names: Collection<String>, keep: Int, ageMs: (String) -> Long): List<String> = names.filter { name ->
        val m = OURS.matchEntire(name) ?: return@filter false
        val stamp = m.groupValues[2].toLong()
        when {
            stamp != keep.toLong() -> true
            m.groupValues[3].isEmpty() -> false
            else -> ageMs(name) > STALE_PART_MS
        }
    }
}
