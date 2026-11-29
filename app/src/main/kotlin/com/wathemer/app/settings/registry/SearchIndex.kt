package com.wathemer.app.settings.registry

import com.wathemer.app.settings.nav.Screen
import java.text.Normalizer

/** One thing search can open: a page, or a control on a page. */
data class SearchEntry(
    val title: String,
    val summary: String,
    val aliases: String,
    val path: List<String>,
    val screen: Screen,
    val setting: Setting?,
)

data class SearchHit(val entry: SearchEntry, val tier: Int)

object SearchIndex {
    val entries: List<SearchEntry> by lazy { build() }

    private fun build(): List<SearchEntry> {
        val out = ArrayList<SearchEntry>()
        for (screen in Screen.entries) {
            if (!screen.searchable) continue
            out += SearchEntry(screen.title, screen.summary, "", screen.path, screen, null)
            for (s in Setting.entries) {
                if (s.screen == screen) out += SearchEntry(s.title, s.subtitle, s.aliases, screen.chain.drop(1).map { it.title }, screen, s)
            }
        }
        return out
    }

    private val combining = Regex("\\p{M}+")
    private val separators = Regex("[^a-z0-9]+")

    private fun norm(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFD).replace(combining, "").lowercase()

    private fun isWord(c: Char) = c in 'a'..'z' || c in '0'..'9'

    private fun wordStart(text: String, token: String): Boolean {
        var i = text.indexOf(token)
        while (i >= 0) {
            if (i == 0 || !isWord(text[i - 1])) return true
            i = text.indexOf(token, i + 1)
        }
        return false
    }

    /** Best first: tier, then declaration order. A blank query finds nothing. */
    fun query(text: String): List<SearchHit> {
        val tokens = norm(text).split(separators).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return emptyList()
        val hits = ArrayList<SearchHit>()
        for (e in entries) {
            val title = norm(e.title + " " + e.aliases)
            val summary = norm(e.summary)
            val path = norm(e.path.joinToString(" "))
            val page = norm(e.screen.title)
            val tier = when {
                tokens.all { wordStart(title, it) } -> 0
                tokens.all { wordStart("$title $summary", it) } -> 1
                e.setting != null && tokens.all { wordStart("$title $summary $path $page", it) } -> 2
                tokens.all { it.length >= 3 && "$title $summary".contains(it) } -> 3
                else -> -1
            }
            if (tier >= 0) hits += SearchHit(e, tier)
        }
        return hits.sortedBy { it.tier }
    }
}
