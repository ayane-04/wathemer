// Which emoji a picture's file name stands for, by its code points, the emoji itself or its name, and the nearest emoji to a name that stands for none.
package com.wathemer.app.util

import java.text.Normalizer
import kotlin.math.abs

object EmojiNames {

    private const val FE0E = 0xFE0E
    private const val FE0F = 0xFE0F
    private const val ZWJ = 0x200D
    private const val KEYCAP = 0x20E3
    private val TONES = 0x1F3FB..0x1F3FF

    /** What a name may spell in code points before its first space, after one of these. */
    private val PREFIXES = listOf("emoji_u", "emoji_", "u+", "u")
    private const val MIN_HEX = 2
    private const val MAX_HEX = 6

    // A trailing "(1)" is a second download of the same file.
    private val COPY_MARK = Regex("\\s*\\(\\d{1,2}\\)$")
    private val ENDING = Regex("^[A-Za-z0-9]{1,5}$")

    /** Words some sets put after a name: a style, or Fluent's word for no skin tone. */
    private val STYLE_WORDS = listOf(listOf("3d"), listOf("flat"), listOf("color"), listOf("default"), listOf("high", "contrast"))

    /** A skin tone as a name's last words say it, the two-word ones first. */
    private val TONE_WORDS = listOf(
        listOf("medium", "light") to 0x1F3FC,
        listOf("medium", "dark") to 0x1F3FE,
        listOf("light") to 0x1F3FB,
        listOf("medium") to 0x1F3FD,
        listOf("dark") to 0x1F3FF,
    )
    private val SKIN_TONE = listOf("skin", "tone")

    private const val MAX_SUGGESTED_CHARS = 80
    private const val SHORT_NAME = 4
    private const val MIN_WORD = 3

    // Words too common in emoji names to tell one from another.
    private val NOISE = setOf("with", "and", "the", "face", "skin", "tone", "flag", "button")

    /** What a picture's name stands for. */
    sealed interface Named {
        /** [entry] is the emoji, read by the rule [how]. */
        class Emoji(val entry: EmojiGuideTable.Entry, val how: How) : Named

        /** A skin tone named on [entry], which comes in none. */
        class NoTones(val entry: EmojiGuideTable.Entry) : Named

        /** No emoji has that name. */
        data object Unknown : Named
    }

    enum class How { CODE_POINTS, EMOJI, NAME }

    // ── Keys ──

    private fun ignored(cp: Int): Boolean = cp == FE0F || cp == FE0E || cp == ZWJ

    /** The canonical key of an emoji: its code points without U+FE0F, U+FE0E and U+200D, as lowercase hex joined by dashes. */
    fun keyOf(points: IntArray): String = points.filterNot(::ignored).joinToString("-") { Integer.toHexString(it) }

    private val byKey: Map<String, EmojiGuideTable.Entry> by lazy { EmojiGuideTable.entries.associateBy { keyOf(it.points) } }

    /** The emoji [points] spell, however they place U+FE0F, U+FE0E and U+200D, or null. */
    fun entryOf(points: IntArray): EmojiGuideTable.Entry? = if (points.isEmpty()) null else byKey[keyOf(points)]

    private fun tonesOf(entry: EmojiGuideTable.Entry): List<Int> = entry.points.filter { it in TONES }

    // A skin tone on an emoji that comes in none; one that comes in others is left to the suggestion.
    private fun noTones(points: IntArray): Named? {
        val rest = points.filter { it !in TONES }.toIntArray()
        if (rest.size == points.size || rest.none { !ignored(it) }) return null
        val base = entryOf(rest) ?: return null
        return if (base.tones.isEmpty()) Named.NoTones(base) else null
    }

    // ── Names ──

    /** The name rule: accents and apostrophes dropped, lower case, every run of other characters one underscore, none at either end. */
    fun fold(name: String): String {
        val out = StringBuilder(name.length)
        var gap = false
        for (ch in Normalizer.normalize(name, Normalizer.Form.NFKD)) {
            val type = Character.getType(ch)
            if (type == Character.NON_SPACING_MARK.toInt() || type == Character.COMBINING_SPACING_MARK.toInt() || type == Character.ENCLOSING_MARK.toInt()) continue
            if (ch == '\'' || ch == '\u2019' || ch == '\u2018') continue
            val c = ch.lowercaseChar()
            if (c in 'a'..'z' || c in '0'..'9') {
                if (gap && out.isNotEmpty()) out.append('_')
                gap = false
                out.append(c)
            } else {
                gap = true
            }
        }
        return out.toString()
    }

    private fun bare(folded: String): String = folded.replace("_", "")

    /** Every folded name that reads as one emoji alone; [exact] is tried before [bare]. */
    internal class Names(val exact: Map<String, EmojiGuideTable.Entry>, val bare: Map<String, EmojiGuideTable.Entry>)

    private val names: Names by lazy { namesOf(EmojiGuideTable.entries) }

    /** The keys of [entries]' names: a key two emoji claim names neither, and no other name takes a key an emoji's own name gives. */
    internal fun namesOf(entries: List<EmojiGuideTable.Entry>): Names {
        val exact = HashMap<String, EmojiGuideTable.Entry?>()
        val loose = HashMap<String, EmojiGuideTable.Entry?>()
        fun claim(map: HashMap<String, EmojiGuideTable.Entry?>, key: String, e: EmojiGuideTable.Entry) {
            if (!map.containsKey(key)) map[key] = e else if (map[key] !== e) map[key] = null
        }
        for (e in entries) {
            val f = fold(e.name)
            if (f.isEmpty()) continue
            claim(exact, f, e)
            claim(loose, bare(f), e)
        }
        // A name that folds as another's also runs together as it, so the run-together form decides both.
        val aliasBare = HashMap<String, EmojiGuideTable.Entry?>()
        val wanted = ArrayList<Pair<String, EmojiGuideTable.Entry>>()
        for (e in entries) {
            for (alias in e.aliases) {
                val f = fold(alias)
                if (f.isEmpty() || (loose.containsKey(bare(f)) && loose[bare(f)] !== e)) continue
                claim(aliasBare, bare(f), e)
                wanted += f to e
            }
        }
        for ((f, e) in wanted) {
            if (aliasBare[bare(f)] !== e) continue
            exact[f] = e
            loose[bare(f)] = e
        }
        return Names(exact.filterValues { it != null }.mapValues { it.value!! }, loose.filterValues { it != null }.mapValues { it.value!! })
    }

    private fun byFolded(folded: String): EmojiGuideTable.Entry? {
        if (folded.isEmpty()) return null
        return names.exact[folded] ?: names.bare[bare(folded)]
    }

    /** Whether [folded] is [entry]'s own name or one of its other names, with or without separators. */
    private fun isNameOf(folded: String, entry: EmojiGuideTable.Entry): Boolean = folded.isNotEmpty() && byFolded(folded) === entry

    // ── Matching ──

    /** The name a file gives its picture: its last part, without its ending or a copy's "(1)". */
    fun stemOf(fileName: String): String {
        val last = fileName.substringAfterLast('/').substringAfterLast('\\')
        val dot = last.lastIndexOf('.')
        val stem = if (dot >= 0 && ENDING.matches(last.substring(dot + 1))) last.substring(0, dot) else last
        return stem.replace(COPY_MARK, "").trim()
    }

    /** The emoji a picture named [fileName] stands for: its code points, then the emoji itself, then its name. */
    fun match(fileName: String): Named {
        val stem = stemOf(fileName)
        if (stem.isEmpty()) return Named.Unknown
        return byCodePoints(stem) ?: byEmoji(stem) ?: byName(stem) ?: Named.Unknown
    }

    private class Hex(val points: IntArray, val ends: IntArray, val count: Int, val text: String, val whole: Boolean)

    // The code points before the first space: the run of hex numbers at the start, where each ends, and whether they are all of it.
    private fun hexOf(stem: String): Hex? {
        val lower = stem.lowercase()
        val prefix = PREFIXES.firstOrNull { lower.startsWith(it) && lower.length > it.length } ?: ""
        val text = lower.substring(prefix.length)
        val head = text.substringBefore(' ')
        val tokens = head.split('-', '_')
        val points = IntArray(tokens.size)
        val ends = IntArray(tokens.size)
        var at = 0
        var count = 0
        for (token in tokens) {
            val cp = pointOf(token) ?: break
            points[count] = cp
            at += token.length
            ends[count] = at
            at++
            count++
        }
        if (count == 0) return null
        return Hex(points, ends, count, text, count == tokens.size)
    }

    private fun pointOf(token: String): Int? {
        if (token.length !in MIN_HEX..MAX_HEX || !token.all { it in '0'..'9' || it in 'a'..'f' }) return null
        val cp = token.toInt(16)
        return if (cp > 0x10FFFF || cp in 0xD800..0xDFFF) null else cp
    }

    private fun byCodePoints(stem: String): Named? {
        val hex = hexOf(stem) ?: return null
        if (hex.whole) {
            val all = hex.points.copyOf(hex.count)
            entryOf(all)?.let { return Named.Emoji(it, How.CODE_POINTS) }
            noTones(all)?.let { return it }
        }
        // A run of code points counts only when the rest of the name is that very emoji's.
        for (k in hex.count downTo 1) {
            val e = entryOf(hex.points.copyOf(k)) ?: continue
            if (isNameOf(fold(hex.text.substring(minOf(hex.ends[k - 1], hex.text.length))), e)) return Named.Emoji(e, How.CODE_POINTS)
        }
        return null
    }

    // The emoji at the start of [stem]: every character past ASCII, and a keycap's digit, hash or star.
    private fun leadingEmoji(stem: String): IntArray {
        val points = stem.codePoints().toArray()
        var n = 0
        while (n < points.size) {
            val cp = points[n]
            val keycapBase = (cp in '0'.code..'9'.code || cp == '#'.code || cp == '*'.code) &&
                n + 1 < points.size && (points[n + 1] == FE0F || points[n + 1] == KEYCAP)
            if (cp < 0x80 && !keycapBase) break
            n++
        }
        return points.copyOf(n)
    }

    private fun byEmoji(stem: String): Named? {
        val run = leadingEmoji(stem)
        if (run.isEmpty()) return null
        entryOf(run)?.let { return Named.Emoji(it, How.EMOJI) }
        return noTones(run)
    }

    private fun endsWith(words: List<String>, tail: List<String>): Boolean =
        words.size > tail.size && words.subList(words.size - tail.size, words.size) == tail

    // One group of words off the end at a time, the rest tried each time, so a name ending in a tone word reads before that word is a tone.
    private fun byName(stem: String): Named? {
        val folded = fold(stem)
        if (folded.isEmpty()) return null
        byFolded(folded)?.let { return Named.Emoji(it, How.NAME) }
        var words = folded.split('_')
        var tone: Int? = null
        while (true) {
            val style = STYLE_WORDS.firstOrNull { endsWith(words, it) }
            if (style != null) {
                words = words.dropLast(style.size)
            } else {
                if (tone != null) return null
                val spoken = if (endsWith(words, SKIN_TONE)) words.dropLast(SKIN_TONE.size) else words
                val said = TONE_WORDS.firstOrNull { endsWith(spoken, it.first) } ?: return null
                words = spoken.dropLast(said.first.size)
                tone = said.second
            }
            val base = byFolded(words.joinToString("_")) ?: continue
            return if (tone == null) Named.Emoji(base, How.NAME) else tonedOf(base, tone)
        }
    }

    // [base] in the skin tone [tone]: one person in it, or both of two people.
    private fun tonedOf(base: EmojiGuideTable.Entry, tone: Int): Named? {
        if (base.base != null) return null
        val toned = base.tones.firstOrNull { tonesOf(it) == listOf(tone) } ?: base.tones.firstOrNull { tonesOf(it) == listOf(tone, tone) }
        return when {
            toned != null -> Named.Emoji(toned, How.NAME)
            base.tones.isEmpty() -> Named.NoTones(base)
            else -> null
        }
    }

    // ── Suggestions ──

    private class Candidate(val text: String, val entry: EmojiGuideTable.Entry, val words: Set<String>)

    private fun words(folded: String): Set<String> =
        folded.split('_').filterTo(LinkedHashSet()) { it.length >= MIN_WORD && !it[0].isDigit() && it !in NOISE }

    // The most used first, then the table's order, which has each emoji before its tones and what WhatsApp draws before the rest: a tie keeps the first.
    private val candidates: List<Candidate> by lazy {
        val order = EmojiGuideTable.entries.sortedWith(compareBy({ if (it.rank > 0) it.rank else Int.MAX_VALUE }, { it.index }))
        val out = ArrayList<Candidate>()
        for (e in order) {
            val seen = HashSet<String>()
            for (name in listOf(e.name) + e.aliases) {
                val f = fold(name)
                if (f.isNotEmpty() && seen.add(f) && isNameOf(f, e)) out += Candidate(f, e, words(f))
            }
        }
        out
    }

    /** The emoji a picture named [fileName] most likely meant when [match] found none, or null. */
    fun suggest(fileName: String): EmojiGuideTable.Entry? {
        val stem = stemOf(fileName)
        if (stem.isEmpty()) return null
        byPoints(stem)?.let { return it }
        val run = leadingEmoji(stem)
        if (run.isNotEmpty()) {
            toned(run)?.let { return it }
            for (k in run.size - 1 downTo 1) entryOf(run.copyOf(k))?.let { return it }
        }
        val folded = fold(stem)
        if (folded.isEmpty() || folded.length > MAX_SUGGESTED_CHARS) return null
        if (folded.length <= SHORT_NAME) startOf(folded)?.let { return it }
        return near(folded) ?: sharing(folded) ?: inside(folded) ?: if (folded.length > SHORT_NAME) startOf(folded) else null
    }

    // Code points with their skin tone out of place, or followed by more than the emoji's name.
    private fun byPoints(stem: String): EmojiGuideTable.Entry? {
        val hex = hexOf(stem) ?: return null
        toned(hex.points.copyOf(hex.count))?.let { return it }
        if (hex.whole) return null
        for (k in hex.count downTo 1) entryOf(hex.points.copyOf(k))?.let { return it }
        return null
    }

    // The emoji whose skin tones are those of [points], wherever [points] put them.
    private fun toned(points: IntArray): EmojiGuideTable.Entry? {
        val tones = points.filter { it in TONES }
        if (tones.isEmpty()) return null
        val base = entryOf(points.filter { it !in TONES }.toIntArray()) ?: return null
        return base.tones.firstOrNull { tonesOf(it) == tones } ?: base.tones.firstOrNull { tonesOf(it).sorted() == tones.sorted() }
    }

    /** The emoji whose name begins with [name], the shortest first: a name cut short. */
    private fun startOf(name: String): EmojiGuideTable.Entry? {
        if (name.length < MIN_WORD) return null
        var best: Candidate? = null
        for (c in candidates) {
            if (c.text.length > name.length && c.text.startsWith(name) && (best == null || c.text.length < best.text.length)) best = c
        }
        return best?.entry
    }

    /** The emoji spelt nearest to [name], when it is a few letters off; a short name keeps its first letter. */
    private fun near(name: String): EmojiGuideTable.Entry? {
        val limit = minOf(3, name.length / 3)
        if (limit == 0) return null
        var best: Candidate? = null
        var nearest = limit + 1
        for (c in candidates) {
            if (name.length <= SHORT_NAME && c.text.first() != name.first()) continue
            val d = editDistance(name, c.text, limit)
            if (d < nearest) {
                best = c
                nearest = d
            }
        }
        return best?.entry
    }

    /** The emoji sharing the most words with [name]. */
    private fun sharing(name: String): EmojiGuideTable.Entry? {
        val mine = words(name)
        if (mine.isEmpty()) return null
        var best: Candidate? = null
        var bestScore = 0f
        for (c in candidates) {
            val shared = mine.count { it in c.words }
            if (shared == 0) continue
            val score = shared.toFloat() / (mine.size + c.words.size - shared)
            if (score > bestScore) {
                best = c
                bestScore = score
            }
        }
        return best?.entry
    }

    /** The longest emoji name that [name] begins or ends with. */
    private fun inside(name: String): EmojiGuideTable.Entry? {
        var best: Candidate? = null
        for (c in candidates) {
            if (c.text.length >= SHORT_NAME && c.text.length < name.length && (name.startsWith(c.text) || name.endsWith(c.text)) &&
                (best == null || c.text.length > best.text.length)
            ) best = c
        }
        return best?.entry
    }

    /** The edit distance between [a] and [b] when it is no more than [max], else one past it. */
    private fun editDistance(a: String, b: String, max: Int): Int {
        if (abs(a.length - b.length) > max) return max + 1
        var previous = IntArray(b.length + 1) { it }
        var current = IntArray(b.length + 1)
        for (i in 1..a.length) {
            current[0] = i
            var floor = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
                if (current[j] < floor) floor = current[j]
            }
            if (floor > max) return max + 1
            val swap = previous
            previous = current
            current = swap
        }
        return minOf(previous[b.length], max + 1)
    }
}
