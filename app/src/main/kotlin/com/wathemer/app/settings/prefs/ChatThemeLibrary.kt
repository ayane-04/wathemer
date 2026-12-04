// Chat themes: one JSON list in the store, an entry per chat; the hook parses it through this class too, so the shape cannot drift.
package com.wathemer.app.settings.prefs

import android.content.Context
import android.util.Log
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

object ChatThemeLibrary {

    private const val TAG = "WaThemer.ChatTheme"

    /** The hand-off from WhatsApp's chat menu names which look it is for; no extra means the wallpaper. */
    const val EXTRA_KIND = "com.wathemer.app.extra.CHAT_KIND"
    const val KIND_THEME = "theme"

    /** Each entry may bring a full-screen wallpaper, which counts against the wallpaper list's own cap. */
    const val MAX_ENTRIES = 30

    /** The bubble fills, which only solid bubbles show. */
    val BUBBLE_FILL_KEYS: List<String> = listOf(Prefs.BUBBLE_LEFT_BG, Prefs.BUBBLE_RIGHT_BG)

    /** The bubble text and time colours, which show on solid and glass bubbles alike. */
    val BUBBLE_TEXT_KEYS: List<String> = listOf(
        Prefs.BUBBLE_LEFT_TEXT, Prefs.BUBBLE_RIGHT_TEXT,
        Prefs.BUBBLE_LEFT_DATE, Prefs.BUBBLE_RIGHT_DATE,
    )

    val BUBBLE_KEYS: List<String> = BUBBLE_FILL_KEYS + BUBBLE_TEXT_KEYS

    /** The accent and the surfaces it reaches in a chat: header, input bar, send button and links. */
    val ACCENT_KEYS: List<String> = listOf(
        Prefs.KEY_PRIMARY,
        Prefs.CHAT_TOOLBAR_BG, Prefs.CHAT_TOOLBAR_ICONS, Prefs.CHAT_HEADER_TITLE, Prefs.CHAT_HEADER_SUBTITLE,
        Prefs.COMPOSE_BAR_BG, Prefs.COMPOSE_ENTRY_TEXT, Prefs.COMPOSE_SEND_BG, Prefs.COMPOSE_SEND_ICON, Prefs.COMPOSE_ICON_TINT,
        Prefs.LINK_COLOR,
    )

    /** Every colour a chat takes from a theme; anything else a theme sets stays with the main look. */
    val COLOR_KEYS: List<String> = BUBBLE_KEYS + ACCENT_KEYS

    /** One chat's theme; a null section was never mentioned, and [wallpaper] is the stamp of the picture it made. */
    data class Entry(
        val jid: String,
        val name: String,
        val theme: String,
        val stamp: Int,
        val colors: Map<String, Int>?,
        val bubbles: ThemeBubbles?,
        val ticks: ThemeTicks?,
        val wallpaper: Int,
    )

    sealed class PutResult {
        class Done(val entry: Entry, val replaced: Boolean, val problems: List<String>) : PutResult()
        object Unreadable : PutResult()
        object Full : PutResult()
    }

    fun all(prefs: Prefs): List<Entry> = parse(prefs.chatThemes)

    fun find(prefs: Prefs, jid: String): Entry? = all(prefs).firstOrNull { it.jid == jid }

    /** What applying [doc] would give the chat, before it has a stamp or a wallpaper; previews and [put] share it. */
    fun draft(doc: ThemeDoc, jid: String, name: String): Entry = Entry(
        jid = jid,
        name = name,
        theme = doc.name,
        stamp = 0,
        colors = doc.colors?.filterKeys { it in COLOR_KEYS },
        bubbles = doc.bubbles,
        ticks = doc.ticks,
        wallpaper = 0,
    )

    /** Gives [jid] the look in [themeFile]; its wallpaper becomes the chat's through the chat wallpaper list. */
    fun put(context: Context, prefs: Prefs, jid: String, name: String?, themeFile: File): PutResult {
        val before = all(prefs)
        val existing = before.firstOrNull { it.jid == jid }
        if (existing == null && before.size >= MAX_ENTRIES) return PutResult.Full
        val stage = File(context.cacheDir, "chat_theme_stage.png")
        val ok = runCatching { ThemeFile.load(themeFile.inputStream(), stage) }.getOrNull() as? ThemeFile.Load.Ok
        if (ok == null) {
            stage.delete()
            return PutResult.Unreadable
        }
        try {
            val doc = ok.doc
            val problems = ArrayList(ok.problems)
            // The old theme's picture goes first, so a theme without one does not leave the last one behind.
            existing?.let { removeOwnWallpaper(context, prefs, it) }
            var wallpaper = 0
            val look = doc.wallpaper
            val image = ok.wallpaper
            if (look != null && look.hasImage && look.enabled && image != null) {
                val made = ChatWallpaperLibrary.put(context, prefs, jid, name) { image.inputStream() }
                if (made is ChatWallpaperLibrary.PutResult.Done) {
                    ChatWallpaperLibrary.setDimBlur(prefs, made.entry, look.dim, look.blur)
                    wallpaper = made.entry.stamp
                } else {
                    problems += "The theme's wallpaper couldn't be used for this chat."
                }
            }
            // Counter before the list: a crash between the two loses an entry, the other order loses stamp uniqueness.
            val stamp = prefs.chatThemeSeq + 1
            prefs.chatThemeSeq = stamp
            val entry = draft(doc, jid, ChatWallpaperLibrary.sanitizeName(name, existing?.name, jid))
                .copy(stamp = stamp, wallpaper = wallpaper)
            prefs.chatThemes = serialize(before.filter { it.jid != jid } + entry)
            Log.i(TAG, "stored stamp $stamp for a chat (replaced=${existing != null}, wallpaper=${wallpaper != 0})")
            return PutResult.Done(entry, existing != null, problems.distinct())
        } finally {
            stage.delete()
            ok.font?.delete()
        }
    }

    fun remove(context: Context, prefs: Prefs, entry: Entry) {
        prefs.chatThemes = serialize(all(prefs).filter { it.jid != entry.jid })
        removeOwnWallpaper(context, prefs, entry)
        Log.i(TAG, "removed stamp ${entry.stamp}")
    }

    /** The theme's wallpaper, while it is still the chat's; one the user replaced since is theirs and stays. */
    fun ownWallpaper(context: Context, prefs: Prefs, entry: Entry): ChatWallpaperLibrary.Entry? {
        if (entry.wallpaper == 0) return null
        return ChatWallpaperLibrary.find(context, prefs, entry.jid)?.takeIf { it.stamp == entry.wallpaper }
    }

    private fun removeOwnWallpaper(context: Context, prefs: Prefs, entry: Entry) {
        ownWallpaper(context, prefs, entry)?.let { ChatWallpaperLibrary.remove(context, prefs, it) }
    }

    /** What the chat takes from the theme, for the line under its name; a part this phone would not show is left out. */
    fun parts(entry: Entry, solidBubbles: Boolean, wallpaperOn: Boolean, shapedGlass: Boolean = false): List<String> {
        val out = ArrayList<String>()
        if (wallpaperOn && entry.wallpaper != 0) out += "Wallpaper"
        val colors = entry.colors
        val styled = entry.bubbles?.let { shapeShows(it.incoming, solidBubbles, shapedGlass) || shapeShows(it.outgoing, solidBubbles, shapedGlass) } == true
        val coloured = colors != null && (if (solidBubbles) BUBBLE_KEYS else BUBBLE_TEXT_KEYS).any { it in colors }
        if (styled || coloured) out += "Bubbles"
        if (entry.ticks?.style != null) out += "Ticks"
        if (colors != null && ACCENT_KEYS.any { it in colors }) out += "Accent"
        if (out.none { it != "Wallpaper" } && colors != null) out += "Default"
        return out
    }

    /** True when this phone draws the shape [asset] names: any known one on solid bubbles, colour art on glass, a mask only where glass shapes masks. */
    private fun shapeShows(asset: String?, solidBubbles: Boolean, shapedGlass: Boolean): Boolean {
        val style = BubbleStyles.styleOf(asset)
        return style != 0 && (solidBubbles || shapedGlass || BubbleStyles.isColourArt(style))
    }

    fun parse(json: String): List<Entry> = runCatching {
        val arr = JSONArray(json.ifBlank { "[]" })
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val jid = o.optString("jid")
            val stamp = o.optInt("stamp", 0)
            if (jid.isBlank() || stamp <= 0) return@mapNotNull null
            Entry(
                jid = jid,
                name = ThemeFile.oneLine(o.optString("name")).ifBlank { ChatWallpaperLibrary.displayJid(jid) },
                theme = ThemeFile.oneLine(o.optString("theme")).ifBlank { "Theme" },
                stamp = stamp,
                colors = o.optJSONObject("colors")?.let { readColors(it) },
                bubbles = o.optJSONObject("bubbles")?.let { ThemeBubbles(ThemeFile.assetName(it, "in"), ThemeFile.assetName(it, "out")) },
                ticks = o.optJSONObject("ticks")?.let { ThemeTicks(ThemeFile.assetName(it, "style")) },
                wallpaper = o.optInt("wallpaper", 0).coerceAtLeast(0),
            )
        }
    }.onFailure { Log.w(TAG, "parse: unreadable list, reading it as empty: $it") }.getOrDefault(emptyList())

    fun serialize(entries: List<Entry>): String {
        val arr = JSONArray()
        entries.forEach { e ->
            val o = JSONObject().put("jid", e.jid).put("name", e.name).put("theme", e.theme)
                .put("stamp", e.stamp).put("wallpaper", e.wallpaper)
            e.colors?.let { colors ->
                val c = JSONObject()
                for ((key, value) in colors) c.put(key, value)
                o.put("colors", c)
            }
            e.bubbles?.let { o.put("bubbles", JSONObject().put("in", it.incoming ?: JSONObject.NULL).put("out", it.outgoing ?: JSONObject.NULL)) }
            e.ticks?.let { o.put("ticks", JSONObject().put("style", it.style ?: JSONObject.NULL)) }
            arr.put(o)
        }
        return arr.toString()
    }

    /** Only the colours a chat takes; a key this version does not know is dropped, never kept for later. */
    private fun readColors(o: JSONObject): Map<String, Int> {
        val out = LinkedHashMap<String, Int>()
        for (key in COLOR_KEYS) {
            if (o.has(key) && !o.isNull(key)) out[key] = o.optInt(key, 0)
        }
        return out
    }
}
