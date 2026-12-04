// The one place that decides whether a message earns an effect and whether it may play now.
package com.wathemer.app.hooks.effects

import java.text.Normalizer
import java.util.regex.Pattern

internal object EffectRules {

    /** Emoji in an emoji-only message, spaces aside; four or more is chatter and plays nothing. */
    const val EMOJI_ONLY_MAX = 3

    /** Chars in an emoji-only message at the most; three emoji with their selectors and tones and the spaces around them come to far less. */
    const val EMOJI_ONLY_CHARS = 64

    /** Words a short message may hold besides the phrase itself, for an effect that wants a short message. */
    const val EXTRA_WORDS = 3

    /** Longest stretch of a message that is read for phrases. */
    private const val READ_CHARS = 1500

    /** An everyday effect, or the emoji-only form of any effect, plays at most once per chat in this long. */
    const val HOUR_MS = 60L * 60L * 1000L

    /** An occasion phrase plays its effect at most once per chat in this long. */
    const val DAY_MS = 24L * HOUR_MS

    /** Quiet time after any effect ends, across every chat, before the next may start. */
    const val GAP_MS = 4_000L

    /** Chats and effects remembered; the oldest entry goes first. */
    private const val MEMORY = 256

    private const val ZWJ = 0x200D

    /** What matched, and how: [byEmoji] is true when the whole message was emoji. */
    class Match(val effect: Effect, val emoji: Int, val byEmoji: Boolean)

    private const val EDGE = "[\\p{L}\\p{M}\\p{N}_]"

    /** What may stand around a phrase that must be the whole message: space, punctuation, symbols and emoji. */
    private const val FILL = "[\\s\\p{P}\\p{S}\\p{M}\\p{Cf}]"

    /** Endings that make a bare word.word a web address; a word that merely follows a full stop is not one. */
    private val addressEndings = hashSetOf("com", "net", "org", "io", "co", "ly", "gl", "tv", "uk", "de", "fr", "es", "br", "ru", "app", "dev", "xyz", "info", "biz", "vip", "link")

    private val phraseRegex = HashMap<String, Pattern>()
    private val byEmojiIndex: HashMap<Int, Effect> by lazy {
        val m = HashMap<Int, Effect>()
        for (e in EffectRegistry.all) for (cp in e.emoji) m.putIfAbsent(cp, e)
        m
    }

    /** A phrase the effect's fit allows wins, in registry order; else a message of nothing but registered emoji picks the first one's effect. */
    fun match(text: CharSequence): Match? {
        val s = if (text.length > READ_CHARS) text.subSequence(0, READ_CHARS) else text
        val said = readable(s)
        for (e in EffectRegistry.all) {
            if (e.phrases.isEmpty()) continue
            if (says(e, said)) return Match(e, 0, false)
        }
        return matchEmojiOnly(s)
    }

    /** The text as composed characters and plain spaces, with every link, address, mention and tag blanked so a phrase inside one cannot match. */
    private fun readable(s: CharSequence): CharSequence {
        val text = if (Normalizer.isNormalized(s, Normalizer.Form.NFC)) s else Normalizer.normalize(s, Normalizer.Form.NFC)
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            if (spaceChar(text[i])) {
                out.append(' ')
                i++
                continue
            }
            var j = i
            while (j < text.length && !spaceChar(text[j])) j++
            if (linkLike(text.subSequence(i, j).toString())) out.append(' ') else out.append(text, i, j)
            i = j
        }
        return out
    }

    /** Any space, ASCII or Unicode (no-break, thin, ideographic), so a phrase typed with one still matches. */
    private fun spaceChar(c: Char): Boolean = Character.isWhitespace(c) || Character.isSpaceChar(c)

    private fun linkLike(token: String): Boolean {
        if (token.indexOf('@') >= 0 || token.indexOf('#') >= 0 || token.indexOf("://") >= 0 || token.startsWith("www.", ignoreCase = true)) return true
        val host = token.trimEnd('.', ',', '!', '?', ';', ':', ')', ']', '}', '\'', '"').substringBefore('/').substringBefore('?')
        val dot = host.lastIndexOf('.')
        if (dot <= 0 || dot == host.length - 1) return false
        return host.substring(dot + 1).lowercase() in addressEndings && host.substring(0, dot).all { it.isLetterOrDigit() || it == '.' || it == '-' || it == '_' }
    }

    private fun says(e: Effect, s: CharSequence): Boolean {
        val m = regexOf(e).matcher(s)
        if (!m.find()) return false
        return e.fit != Fit.SHORT || words(s) <= words(m.group()) + EXTRA_WORDS
    }

    /** Runs of letters and digits, an apostrophe or a combining mark inside a run not ending it. */
    private fun words(s: CharSequence): Int {
        var n = 0
        var inWord = false
        var i = 0
        while (i < s.length) {
            val cp = Character.codePointAt(s, i)
            i += Character.charCount(cp)
            val type = Character.getType(cp)
            val mark = type == Character.NON_SPACING_MARK.toInt() || type == Character.COMBINING_SPACING_MARK.toInt()
            val part = Character.isLetterOrDigit(cp) || (inWord && (mark || cp == '\''.code || cp == 0x2019))
            if (part && !inWord) n++
            inWord = part
        }
        return n
    }

    /** The emoji-only rule alone, which is all a tap on a message may replay. */
    fun matchEmojiOnly(text: CharSequence): Match? {
        if (text.length > EMOJI_ONLY_CHARS) return null
        var count = 0
        var first = 0
        var afterEmoji = false
        var i = 0
        while (i < text.length) {
            val cp = Character.codePointAt(text, i)
            i += Character.charCount(cp)
            // A variation selector, for either presentation, is no character of the message wherever it stands.
            if (cp in 0xFE00..0xFE0F) continue
            if (cp in 0x1F3FB..0x1F3FF) {
                // A skin tone belongs to the emoji just before it, and to nothing else.
                if (!afterEmoji) return null
                continue
            }
            if (Character.isWhitespace(cp) || Character.isSpaceChar(cp)) {
                afterEmoji = false
                continue
            }
            if (cp == ZWJ) {
                // A joiner between two emoji makes another emoji (a heart on fire is not a heart); one with nothing to join is a stray.
                if (afterEmoji && joinsNext(text, i)) return null
                afterEmoji = false
                continue
            }
            // A direction mark or a zero-width space that a keyboard or a paste adds is not a character of the message.
            if (Character.getType(cp) == Character.FORMAT.toInt()) continue
            if (!byEmojiIndex.containsKey(cp)) return null
            if (++count > EMOJI_ONLY_MAX) return null
            if (count == 1) first = cp
            afterEmoji = true
        }
        if (count == 0) return null
        return Match(byEmojiIndex.getValue(first), first, true)
    }

    /** True when a visible character follows [from] before the next space, so a joiner standing there really joins. */
    private fun joinsNext(text: CharSequence, from: Int): Boolean {
        var i = from
        while (i < text.length) {
            val cp = Character.codePointAt(text, i)
            i += Character.charCount(cp)
            if (Character.isWhitespace(cp) || Character.isSpaceChar(cp)) return false
            if (cp in 0xFE00..0xFE0F || cp == ZWJ || Character.getType(cp) == Character.FORMAT.toInt()) continue
            return true
        }
        return false
    }

    private fun regexOf(e: Effect): Pattern = phraseRegex.getOrPut(e.id) {
        val whole = e.fit == Fit.WHOLE
        val alts = e.phrases.joinToString("|") { phrase ->
            phrase.trim().split(Regex("\\s+")).joinToString("\\s+") { word ->
                // An apostrophe may be straight or curly, whatever the keyboard typed.
                if (whole) stretched(word) else Pattern.quote(word).replace("'", "\\E['\u2019]\\Q")
            }
        }
        val flags = Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE
        if (whole) {
            Pattern.compile("^$FILL*(?:(?:$alts)$FILL*)+\$", flags)
        } else {
            Pattern.compile("(?<!$EDGE)(?:$alts)(?!$EDGE)", flags)
        }
    }

    /** Each letter of [word] may be typed more than once: goal, gooal, goaaal. */
    private fun stretched(word: String): String = buildString {
        for (c in word) {
            when {
                c.isLetterOrDigit() -> append(c).append('+')
                c == '\'' || c == '\u2019' -> append("['\u2019]")
                else -> append(Pattern.quote(c.toString()))
            }
        }
    }

    // ── Limits ──

    private val lastPlay = object : LinkedHashMap<String, Long>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean = size > MEMORY
    }

    /** When the next effect may start; main thread only, like everything below. */
    private var nextStart = 0L

    private fun keyOf(chat: String, m: Match, emojiSlot: Boolean) = chat + '\u0000' + m.effect.id + (if (emojiSlot) 'e' else 'p')

    private fun windowOf(m: Match): Long = if (!m.byEmoji && m.effect.occasion) DAY_MS else HOUR_MS

    /** Why [m] may not play in [chat] at [now], or null when it may; everyTime drops the per chat limits but never the gap. The text starts with its kind and a colon, and names no chat. */
    fun heldBack(chat: String, m: Match, now: Long, everyTime: Boolean): String? {
        if (now < nextStart) return "gap: ${nextStart - now} ms left of the quiet time after the last effect"
        if (everyTime) return null
        val last = lastPlay[keyOf(chat, m, m.byEmoji)] ?: return null
        val left = windowOf(m) - (now - last)
        if (left <= 0L) return null
        val form = if (m.byEmoji) "emoji" else "phrase"
        return "per-chat limit: the $form form played in this chat ${span(now - last)} ago, allowed again in ${span(left)} (Every time is off)"
    }

    private fun span(ms: Long): String = if (ms < 120_000L) "${ms / 1000L} s" else "${ms / 60_000L} min"

    /** Records a play that starts at [now] and runs [durationMs]; a phrase play also holds back its emoji form for the hour. */
    fun played(chat: String, m: Match, now: Long, durationMs: Long) {
        lastPlay[keyOf(chat, m, m.byEmoji)] = now
        if (!m.byEmoji) lastPlay[keyOf(chat, m, true)] = now
        nextStart = now + durationMs + GAP_MS
    }

    /** The playing effect is over at [now]; the quiet time counts from here and not from when it was due to end. */
    fun ended(now: Long) {
        nextStart = now + GAP_MS
    }
}
