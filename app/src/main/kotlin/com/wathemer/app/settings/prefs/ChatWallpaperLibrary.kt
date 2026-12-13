// Chat wallpapers: one JSON list in the store, image files in the settings app's private dir, served to
// WhatsApp by ChatWallpaperProvider. The hook parses the same list through this class, so the shape cannot drift.
package com.wathemer.app.settings.prefs

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Log
import java.io.File
import java.io.InputStream
import java.security.SecureRandom
import org.json.JSONArray
import org.json.JSONObject

object ChatWallpaperLibrary {

    private const val TAG = "WaThemer.ChatWP"

    /** The hand-off from WhatsApp's chat menu: the chat's jid, its title, and when the tap happened. */
    const val EXTRA_JID = "com.wathemer.app.extra.CHAT_JID"
    const val EXTRA_NAME = "com.wathemer.app.extra.CHAT_NAME"
    const val EXTRA_SENT_AT = "com.wathemer.app.extra.CHAT_SENT_AT"

    /** A hand-off older than this is a task root intent re-delivered from recents, not a tap. */
    const val HANDOFF_MAX_AGE_MS = 2 * 60 * 1000L

    /** Each entry is a full-screen image here and a copy inside WhatsApp; the cap keeps that honest. */
    const val MAX_ENTRIES = 30

    /** The copy stops here: a cropped screen-size image is a couple of megabytes, so anything far past it is not one. */
    const val MAX_IMAGE_BYTES = 24L * 1024 * 1024

    private const val MAX_NAME_CHARS = 48

    /** The chat screen wallpaper's jid: no chat has it, so it never matches one, and the list's parse keeps it. */
    const val CHAT_SCREEN_JID = "chat_screen"

    /** The chat screen wallpaper's name wherever it is shown, whatever its stored entry says. */
    const val CHAT_SCREEN_NAME = "Chat Screen Wallpaper"

    /** One chat's wallpaper. [file] lives in [dir]; [stamp] is unique for the life of the store, and WhatsApp keys its cached copy on it. */
    data class Entry(
        val jid: String,
        val name: String,
        val file: String,
        val stamp: Int,
        val dim: Int,
        val blur: Int,
    )

    sealed class PutResult {
        class Done(val entry: Entry, val replaced: Boolean) : PutResult()
        object Unreadable : PutResult()
        object TooLarge : PutResult()
        object Full : PutResult()
    }

    /** What a chat shows behind its messages; the hook and the settings previews both ask [chatBackdrop]. */
    enum class ChatBackdrop {
        /** A picture of this app's: the chat's own, else the chat screen wallpaper with the switch on, or the wallpaper with it off. */
        OURS,

        /** WhatsApp's own wallpaper, drawn into this app's layer so the glass has a picture to bend. */
        MIRRORED,

        /** WhatsApp's own wallpaper and every fill of WhatsApp's chat, untouched. */
        STOCK,
    }

    /** Only enable for homescreen leaves a chat with neither its own picture nor the chat screen wallpaper to WhatsApp's; under glass this app still draws it. */
    fun chatBackdrop(picture: Boolean, homeOnly: Boolean, glass: Boolean): ChatBackdrop = when {
        picture || !homeOnly -> ChatBackdrop.OURS
        glass -> ChatBackdrop.MIRRORED
        else -> ChatBackdrop.STOCK
    }

    /** Whether a chat with no picture of its own shows the wallpaper, as a preview of a chat must draw it. */
    fun wallpaperInChats(homeOnly: Boolean): Boolean = chatBackdrop(picture = false, homeOnly = homeOnly, glass = false) == ChatBackdrop.OURS

    /** A choice made after the chat inflated, when its fills may be cleared already: the glass counts as on, so it is never STOCK. */
    fun lateBackdrop(picture: Boolean, homeOnly: Boolean): ChatBackdrop = chatBackdrop(picture, homeOnly, glass = true)

    /** Whether a chat must start over when its picture comes or goes: only a choice made in its create, and only a move into or out of STOCK. */
    fun crosses(decided: ChatBackdrop, early: Boolean, picture: Boolean, homeOnly: Boolean, glass: Boolean): Boolean =
        early && (chatBackdrop(picture, homeOnly, glass) == ChatBackdrop.STOCK) != (decided == ChatBackdrop.STOCK)

    /** The chat's picture for [chatBackdrop]: its own, else the chat screen wallpaper while Only enable for homescreen is on. */
    fun pictureFor(own: Entry?, chatScreen: Entry?, homeOnly: Boolean): Entry? = own ?: chatScreen?.takeIf { homeOnly }

    /** What a chat's create decides from its own picture and the chat screen wallpaper; the hook asks this, never the parts. */
    fun backdropFor(own: Entry?, chatScreen: Entry?, homeOnly: Boolean, glass: Boolean): ChatBackdrop =
        chatBackdrop(pictureFor(own, chatScreen, homeOnly) != null, homeOnly, glass)

    /** The same decided after the chat inflated, so never STOCK. */
    fun lateBackdropFor(own: Entry?, chatScreen: Entry?, homeOnly: Boolean): ChatBackdrop =
        lateBackdrop(pictureFor(own, chatScreen, homeOnly) != null, homeOnly)

    /** [crosses] for a chat's own picture and the chat screen wallpaper its decision took; a chat that took one never crosses. */
    fun crossesFor(decided: ChatBackdrop, early: Boolean, own: Entry?, chatScreen: Entry?, homeOnly: Boolean, glass: Boolean): Boolean =
        crosses(decided, early, pictureFor(own, chatScreen, homeOnly) != null, homeOnly, glass)

    /** The chat screen wallpaper an open chat shows: the one it opened with, at the stored Dim and Blur while that is still set; once replaced or removed, only a chat showing it keeps it. */
    fun chatScreenOnShow(taken: Entry?, stored: Entry?, shownStamp: Int): Entry? = when {
        taken == null -> null
        stored?.stamp == taken.stamp -> stored
        shownStamp == taken.stamp -> taken
        else -> null
    }

    fun isChatScreen(entry: Entry): Boolean = entry.jid == CHAT_SCREEN_JID

    /** What a chat shows once a picture is taken away, in the words of the editor's remove action. */
    enum class Fallback(val label: String) {
        WALLPAPER("Use the wallpaper instead"),
        CHAT_SCREEN("Use the $CHAT_SCREEN_NAME instead"),
        WHATSAPP("Use WhatsApp's wallpaper instead"),
    }

    /** A chat's picture gives way to the chat screen wallpaper under the switch when one is set; the chat screen wallpaper itself to WhatsApp's. */
    fun fallbackFor(entry: Entry, homeOnly: Boolean, chatScreenSet: Boolean): Fallback = when {
        !homeOnly -> Fallback.WALLPAPER
        !isChatScreen(entry) && chatScreenSet -> Fallback.CHAT_SCREEN
        else -> Fallback.WHATSAPP
    }

    fun dir(context: Context): File = File(context.filesDir, "chatwallpapers")

    fun fileOf(context: Context, entry: Entry): File = File(dir(context), entry.file)

    /** Every stored entry, file present or not; the hook reads this shape too. */
    fun all(prefs: Prefs): List<Entry> = parse(prefs.chatWallpapers)

    /** Entries whose file still exists; one without its file gets no row, though WhatsApp may still show its cached copy. */
    fun list(context: Context, prefs: Prefs): List<Entry> =
        all(prefs).filter { fileOf(context, it).canRead() }

    fun find(context: Context, prefs: Prefs, jid: String): Entry? =
        list(context, prefs).firstOrNull { it.jid == jid }

    /** The chat screen wallpaper in its own key, kept in the list's shape; the hook parses the same text through this. */
    fun chatScreenOf(json: String): Entry? =
        parse(json).firstOrNull { isChatScreen(it) }?.copy(name = CHAT_SCREEN_NAME)

    fun chatScreenEntry(prefs: Prefs): Entry? = chatScreenOf(prefs.chatScreenWallpaper)

    /** The chat screen wallpaper while its file is there, as [list] keeps a chat's. */
    fun chatScreen(context: Context, prefs: Prefs): Entry? =
        chatScreenEntry(prefs)?.takeIf { fileOf(context, it).canRead() }

    /** Store a cropped image for [jid]; a replacement keeps its dim and blur but takes a new stamp, or WhatsApp's cache would serve old bytes. */
    fun put(context: Context, prefs: Prefs, jid: String, name: String?, openStream: () -> InputStream?): PutResult {
        val entries = all(prefs)
        val existing = entries.firstOrNull { it.jid == jid }
        if (existing == null && entries.size >= MAX_ENTRIES) return PutResult.Full
        return store(context, prefs, jid, sanitizeName(name, existing?.name, jid), existing, openStream) { entry ->
            prefs.chatWallpapers = serialize(entries.filter { it.jid != jid } + entry)
        }
    }

    /** Store the chat screen wallpaper as a chat's picture is stored, beside the chats' and from the same stamps; it counts against no cap. */
    fun putChatScreen(context: Context, prefs: Prefs, openStream: () -> InputStream?): PutResult =
        store(context, prefs, CHAT_SCREEN_JID, CHAT_SCREEN_NAME, chatScreenEntry(prefs), openStream) { entry ->
            prefs.chatScreenWallpaper = serialize(listOf(entry))
        }

    /** The copy both stores share: bounded, checked and renamed into place, then [write] takes the entry, and only then the old file goes. */
    private fun store(
        context: Context,
        prefs: Prefs,
        jid: String,
        name: String,
        existing: Entry?,
        openStream: () -> InputStream?,
        write: (Entry) -> Unit,
    ): PutResult {
        val stamp = prefs.chatWallpaperSeq + 1
        // Unguessable on purpose: a second lock beside the provider's caller check, since these are per-contact pictures.
        val fileName = "$stamp-${randomHex(16)}.jpg"
        val target = File(dir(context), fileName)
        val part = File(dir(context), "$fileName.part")
        var total = 0L
        var overflow = false
        val copied = runCatching {
            target.parentFile!!.mkdirs()
            openStream()!!.use { input ->
                part.outputStream().use { out ->
                    // Bounded by hand: a stream declares no size, so the copy counts its own bytes.
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > MAX_IMAGE_BYTES) { overflow = true; break }
                        out.write(buf, 0, n)
                    }
                }
            }
        }.isSuccess
        if (overflow) { part.delete(); return PutResult.TooLarge }
        if (!copied || total == 0L || !decodes(part)) { part.delete(); return PutResult.Unreadable }
        if (!part.renameTo(target)) {
            target.delete()
            if (!part.renameTo(target)) { part.delete(); return PutResult.Unreadable }
        }
        // Counter before the list: a crash between the two loses an entry, the other order loses stamp uniqueness.
        prefs.chatWallpaperSeq = stamp
        val entry = Entry(
            jid = jid,
            name = name,
            file = fileName,
            stamp = stamp,
            dim = existing?.dim ?: prefs.wallpaperDim,
            blur = existing?.blur ?: prefs.wallpaperBlur,
        )
        write(entry)
        // Only now: the list no longer points at the old bytes.
        existing?.let { fileOf(context, it).delete() }
        Log.i(TAG, "stored stamp $stamp for ${if (jid == CHAT_SCREEN_JID) "the chat screen" else "a chat"} (${target.length()} bytes, replaced=${existing != null})")
        return PutResult.Done(entry, existing != null)
    }

    /** Per-chat dim and blur, clamped like the global sliders. */
    fun setDimBlur(prefs: Prefs, entry: Entry, dim: Int, blur: Int): Entry {
        val updated = entry.copy(dim = dim.coerceIn(0, 100), blur = blur.coerceIn(0, 150))
        prefs.chatWallpapers = serialize(all(prefs).map { if (it.jid == entry.jid) updated else it })
        return updated
    }

    /** The same for the chat screen wallpaper; written only while it is still the one stored, as a chat's is only while listed. */
    fun setChatScreenDimBlur(prefs: Prefs, entry: Entry, dim: Int, blur: Int): Entry {
        val updated = entry.copy(dim = dim.coerceIn(0, 100), blur = blur.coerceIn(0, 150))
        if (chatScreenEntry(prefs)?.stamp == entry.stamp) prefs.chatScreenWallpaper = serialize(listOf(updated))
        return updated
    }

    fun remove(context: Context, prefs: Prefs, entry: Entry) {
        prefs.chatWallpapers = serialize(all(prefs).filter { it.jid != entry.jid })
        fileOf(context, entry).delete()
        Log.i(TAG, "removed stamp ${entry.stamp}")
    }

    /** Takes [entry] away, so chats without their own go back to WhatsApp's wallpaper; a newer one stored since stays. */
    fun removeChatScreen(context: Context, prefs: Prefs, entry: Entry) {
        if (chatScreenEntry(prefs)?.stamp == entry.stamp) prefs.chatScreenWallpaper = ""
        fileOf(context, entry).delete()
        Log.i(TAG, "removed the chat screen's stamp ${entry.stamp}")
    }

    /** One line, bounded, no control characters; a blank title falls back to the previous name, then the jid's readable half. */
    fun sanitizeName(raw: String?, fallback: String?, jid: String): String {
        val clean = ThemeFile.oneLine(raw)
        if (clean.isNotBlank()) return clean
        if (!fallback.isNullOrBlank()) return fallback
        return displayJid(jid)
    }

    /** The readable half of a jid: the user part, and the kind of chat the server suffix says it is. */
    fun displayJid(jid: String): String {
        val at = jid.indexOf('@')
        if (at <= 0) return jid.take(MAX_NAME_CHARS)
        val user = jid.substring(0, at)
        val kind = when (jid.substring(at + 1)) {
            "g.us" -> "group"
            "newsletter" -> "channel"
            "broadcast" -> "broadcast list"
            "lid" -> "contact"
            "s.whatsapp.net" -> "contact"
            else -> "chat"
        }
        return "$user ($kind)"
    }

    fun parse(json: String): List<Entry> = runCatching {
        val arr = JSONArray(json.ifBlank { "[]" })
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val jid = o.optString("jid")
            val file = o.optString("file")
            val stamp = o.optInt("stamp", 0)
            if (jid.isBlank() || file.isBlank() || stamp <= 0) return@mapNotNull null
            Entry(
                jid = jid,
                name = o.optString("name").ifBlank { displayJid(jid) },
                file = file,
                stamp = stamp,
                dim = o.optInt("dim", 0).coerceIn(0, 100),
                blur = o.optInt("blur", 0).coerceIn(0, 150),
            )
        }
    }.onFailure { Log.w(TAG, "parse: unreadable list, reading it as empty: $it") }.getOrDefault(emptyList())

    fun serialize(entries: List<Entry>): String {
        val arr = JSONArray()
        entries.forEach { e ->
            arr.put(
                JSONObject().put("jid", e.jid).put("name", e.name).put("file", e.file)
                    .put("stamp", e.stamp).put("dim", e.dim).put("blur", e.blur),
            )
        }
        return arr.toString()
    }

    private fun decodes(f: File): Boolean {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.absolutePath, o)
        return o.outWidth > 0 && o.outHeight > 0
    }

    private fun randomHex(chars: Int): String {
        val bytes = ByteArray((chars + 1) / 2)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }.take(chars)
    }
}
