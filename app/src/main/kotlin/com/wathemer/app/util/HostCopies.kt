// Which files this module staged in WhatsApp's own folder are leftovers, and clearing them.
package com.wathemer.app.util

import java.io.File

object HostCopies {

    /** A part file this old is a crashed write's, not one in progress. */
    const val STALE_PART_MS = 60_000L

    private const val PART = ".part"

    /** The names under [prefix] to delete: a copy not in [keep], and a part file not written to for [STALE_PART_MS]; one still being written is never listed. */
    fun stale(names: Collection<String>, prefix: String, keep: Set<String>, ageMs: (String) -> Long): List<String> = names.filter { name ->
        when {
            !name.startsWith(prefix) -> false
            name.contains(PART) -> ageMs(name) > STALE_PART_MS
            else -> name !in keep
        }
    }

    /** Deletes what [stale] lists in [dir], as of [now]; how many went. */
    fun prune(dir: File, prefix: String, keep: Set<String>, now: Long = System.currentTimeMillis()): Int {
        val names = dir.list() ?: return 0
        var removed = 0
        for (name in stale(names.asList(), prefix, keep) { now - File(dir, it).lastModified() }) {
            if (File(dir, name).delete()) removed++
        }
        return removed
    }
}
