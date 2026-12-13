// A set's pictures against WhatsApp's picture numbers: the rule that builds the map and the tables the hooks read, with nothing of Android in it.
// A change to what build or keyOf gives moves EmojiMapFile.FORMAT, or phones go on reading the maps they kept.
package com.wathemer.app.util

object EmojiMap {

    const val FE0F = 0xFE0F

    /** What a table answers for a key it holds no picture for. */
    const val NONE = IdTable.MISSING

    /** Not a composed emoji's key: fewer than two pictures, more than five, or a number outside WhatsApp's range. */
    const val NO_KEY = -1L

    /** WhatsApp's ids hold at most five pictures, each numbered from 1 to 4096. */
    private const val MOST_PICTURES = 5
    private const val PICTURE_BITS = 12
    const val LAST_PICTURE = 1 shl PICTURE_BITS

    /** The size an answer of the composer takes; [PASS] leaves the call to WhatsApp. */
    const val PASS = 0

    /** Two to five picture numbers as one number, so the composer's lookup allocates nothing. */
    fun keyOf(pictures: IntArray): Long {
        val n = pictures.size
        if (n < 2 || n > MOST_PICTURES) return NO_KEY
        var key = n.toLong() shl (MOST_PICTURES * PICTURE_BITS)
        for (i in 0 until n) {
            val p = pictures[i]
            if (p < 1 || p > LAST_PICTURE) return NO_KEY
            key = key or ((p - 1).toLong() shl (i * PICTURE_BITS))
        }
        return key
    }

    /** Whether [key] is one [keyOf] can give. */
    fun isKey(key: Long): Boolean {
        val n = (key ushr (MOST_PICTURES * PICTURE_BITS)).toInt()
        return n in 2..MOST_PICTURES && (key and ((1L shl (n * PICTURE_BITS)) - 1).inv() and ((1L shl (MOST_PICTURES * PICTURE_BITS)) - 1)) == 0L
    }

    fun fe0fs(points: IntArray): Int = points.count { it == FE0F }

    fun withoutFe0f(points: IntArray): IntArray = points.filter { it != FE0F }.toIntArray()

    /** WhatsApp's own answer for one name: the id its lookup gives and the pictures that id draws. */
    class Found(val id: Long, val pictures: IntArray)

    /** The names a set's keys take, by their place in the set's sorted names; the swaps and the spans come later. */
    class Built(
        val singlePictures: IntArray,
        val singleNames: IntArray,
        val singleIds: LongArray,
        val composedKeys: LongArray,
        val composedNames: IntArray,
        val unknown: Int,
        val byFallback: Int,
        val conflicts: Int,
        val pieces: Int,
    )

    /** The name as written, then without U+FE0F, since WhatsApp's table holds some emoji only one way. */
    fun lookUp(points: IntArray, find: (IntArray) -> Found?): Pair<Found, Boolean>? {
        find(points)?.takeIf { it.pictures.isNotEmpty() }?.let { return it to false }
        if (fe0fs(points) == 0) return null
        val bare = withoutFe0f(points)
        if (bare.isEmpty()) return null
        return find(bare)?.takeIf { it.pictures.isNotEmpty() }?.let { it to true }
    }

    /** Builds the map: a key two names reach goes to the one with more U+FE0F, then to the first, and a piece of a composed emoji never stands alone. */
    fun build(names: List<IntArray?>, find: (IntArray) -> Found?): Built {
        val single = HashMap<Int, Int>()
        val ids = HashMap<Int, Long>()
        val composed = HashMap<Long, Int>()
        val pieces = HashSet<Int>()
        var unknown = 0
        var byFallback = 0
        var conflicts = 0
        for ((i, points) in names.withIndex()) {
            if (points == null || points.isEmpty()) {
                unknown++
                continue
            }
            val hit = lookUp(points, find)
            if (hit == null) {
                unknown++
                continue
            }
            val (found, bare) = hit
            if (bare) byFallback++
            val pictures = found.pictures
            if (pictures.size == 1) {
                val p = pictures[0]
                if (p < 1 || p > LAST_PICTURE) {
                    unknown++
                    continue
                }
                val held = single[p]
                if (held == null) {
                    single[p] = i
                    ids[p] = found.id
                } else {
                    conflicts++
                    if (fe0fs(points) > fe0fs(names[held]!!)) {
                        single[p] = i
                        ids[p] = found.id
                    }
                }
            } else {
                val key = keyOf(pictures)
                if (key == NO_KEY) {
                    unknown++
                    continue
                }
                pictures.forEach { pieces += it }
                val held = composed[key]
                if (held == null) composed[key] = i
                else {
                    conflicts++
                    if (fe0fs(points) > fe0fs(names[held]!!)) composed[key] = i
                }
            }
        }
        val dropped = single.keys.filter { it in pieces }
        dropped.forEach {
            single.remove(it)
            ids.remove(it)
        }
        val singles = single.keys.sorted().toIntArray()
        val keys = composed.keys.sorted().toLongArray()
        return Built(
            singlePictures = singles,
            singleNames = IntArray(singles.size) { single.getValue(singles[it]) },
            singleIds = LongArray(singles.size) { ids.getValue(singles[it]) },
            composedKeys = keys,
            composedNames = IntArray(keys.size) { composed.getValue(keys[it]) },
            unknown = unknown,
            byFallback = byFallback,
            conflicts = conflicts,
            pieces = dropped.size,
        )
    }

    /** Pictures WhatsApp draws in place of one of the map's own, each paired with the entry of the picture it stands for. */
    fun swaps(pictures: IntArray, entries: IntArray, ids: LongArray, drawn: (Long) -> IntArray?): Pair<IntArray, IntArray> {
        val held = HashSet<Int>(pictures.size * 2)
        pictures.forEach { held += it }
        val out = LinkedHashMap<Int, Int>()
        for (i in pictures.indices) {
            val now = drawn(ids[i]) ?: continue
            if (now.size != 1) continue
            val p = now[0]
            if (p < 1 || p > LAST_PICTURE || p in held || p in out) continue
            out[p] = entries[i]
        }
        val sorted = out.keys.sorted().toIntArray()
        return sorted to IntArray(sorted.size) { out.getValue(sorted[it]) }
    }

    /** The composer's picture size: WhatsApp's own size for its archive, the large one for the high-res source and for a call with none. */
    fun sizeFor(source: Class<*>?, archive: Class<*>?, highres: Class<*>?, small: Int, large: Int): Int = when {
        source == null -> large
        source == archive -> small
        source == highres -> large
        else -> PASS
    }

    /** Whether the set draws the emoji WhatsApp reads in [text]; no when WhatsApp knows no emoji by that text. */
    fun draws(text: String?, table: Table, find: (IntArray) -> Found?): Boolean {
        if (text.isNullOrEmpty()) return false
        val found = lookUp(text.codePoints().toArray(), find)?.first ?: return false
        return table.draws(found.pictures)
    }

    /** Whether WhatsApp's animation of [text] gives way to its still picture: yes when the set draws that emoji, and when WhatsApp knows no emoji by that text. */
    fun keepsStill(text: String?, table: Table, find: (IntArray) -> Found?): Boolean {
        if (text.isNullOrEmpty()) return true
        val found = lookUp(text.codePoints().toArray(), find)?.first ?: return true
        return table.draws(found.pictures)
    }

    /** The two lookups the hooks make, built once and read from any thread without a lock. */
    class Table(singles: IntArray, singleEntries: IntArray, private val composedKeys: LongArray, private val composedEntries: IntArray) {

        private val single = IdTable.build(singles, singleEntries)

        init {
            require(composedKeys.size == composedEntries.size) { "keys and entries differ in length" }
            for (i in 1 until composedKeys.size) require(composedKeys[i - 1] < composedKeys[i]) { "composed keys must ascend" }
        }

        /** The entry of a one-picture emoji, or [NONE]. */
        fun single(picture: Int): Int = single.get(picture)

        /** The entry of a composed emoji, or [NONE]. */
        fun composed(pictures: IntArray): Int {
            val at = composedKeys.binarySearch(keyOf(pictures))
            return if (at >= 0) composedEntries[at] else NONE
        }

        /** Whether the set has a picture for the emoji WhatsApp draws as [pictures], so the hooks answer it with the set's own. */
        fun draws(pictures: IntArray): Boolean = if (pictures.size == 1) single(pictures[0]) != NONE else composed(pictures) != NONE
    }
}
