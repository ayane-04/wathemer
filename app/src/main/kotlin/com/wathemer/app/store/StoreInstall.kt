// Get and Update: fetch an entry, hold it to the catalogue's checksum, and keep it as its kind keeps things.
package com.wathemer.app.store

import android.content.Context
import android.util.Log
import com.wathemer.app.settings.prefs.ThemeLibrary
import com.wathemer.app.settings.prefs.ThemeStoreRef
import java.io.File

object StoreInstall {

    private const val TAG = "WaThemer.Store"

    sealed interface Result {
        /** [replaced] counts the older copies of the same theme taken out after it was added. */
        data class Added(val slot: ThemeLibrary.Slot, val problems: List<String>, val replaced: Int) : Result
        /** An icon pack added to the Icons picker; [problems] are icons the reader left out. */
        data class PackAdded(val replaced: Boolean, val problems: List<String>) : Result
        /** A wallpaper, kept on this phone until Apply; [replaced] is true when it took the place of an older copy. */
        data class WallpaperSaved(val replaced: Boolean) : Result
        /** An emoji set kept in the library until Apply; [replaced] is true when it took the place of an older copy. */
        data class EmojiAdded(val replaced: Boolean) : Result
        data object AlreadySaved : Result
        data object NeedsNewerApp : Result
        data object NoSpace : Result
        data object Missing : Result
        data class Busy(val retryAfterSeconds: Long?) : Result
        data object Interrupted : Result
        data object Cancelled : Result
        /** The file matched the catalogue, but this app's reader would not take it; [reason] is the reader's own words. */
        data class Refused(val reason: String) : Result
        data class Failed(val reason: String) : Result
    }

    /** The one road every kind takes: either the verified download, or the reason there is none. */
    sealed interface Fetched {
        class Ready(val file: File) : Fetched
        class Stopped(val result: Result) : Fetched
    }

    /** [held] is the newest version of this entry the phone already keeps, 0 for none. */
    fun fetch(context: Context, item: StoreItem, held: Int, http: StoreHttp, job: StoreJob, progress: (Long) -> Unit): Fetched {
        if (!item.usable) return Fetched.Stopped(Result.NeedsNewerApp)
        if (held >= item.version) return Fetched.Stopped(Result.AlreadySaved)
        val part = StoreFiles.downloadPart(context, item.fileSha256)
        val have = if (part.isFile) part.length() else 0L
        // Room for the download, the rebuilt slot and a staged font, less what has already arrived.
        if (context.cacheDir.usableSpace < 3 * item.fileSize - have) return Fetched.Stopped(Result.NoSpace)
        return when (val d = http.download(item.fileUrl, item.fileSize, item.fileSha256, part, job, progress)) {
            is StoreHttp.Downloaded.Done -> Fetched.Ready(d.file)
            StoreHttp.Downloaded.Missing -> Fetched.Stopped(Result.Missing)
            is StoreHttp.Downloaded.Busy -> Fetched.Stopped(Result.Busy(d.retryAfterSeconds))
            StoreHttp.Downloaded.Interrupted -> Fetched.Stopped(Result.Interrupted)
            StoreHttp.Downloaded.Cancelled -> Fetched.Stopped(Result.Cancelled)
            is StoreHttp.Downloaded.Failed -> Fetched.Stopped(Result.Failed(d.reason))
        }
    }

    fun get(context: Context, theme: StoreTheme, http: StoreHttp, job: StoreJob, progress: (Long) -> Unit): Result {
        val held = ThemeLibrary.storeVersions(context)[theme.id] ?: 0
        return when (val f = fetch(context, theme, held, http, job, progress)) {
            is Fetched.Ready -> install(context, theme, f.file)
            is Fetched.Stopped -> f.result
        }
    }

    /** A wallpaper is only kept: Apply fits it to the screen later, when the person asks. */
    fun getWallpaper(context: Context, wallpaper: StoreWallpaper, http: StoreHttp, job: StoreJob, progress: (Long) -> Unit): Result {
        val held = StoreFiles.savedWallpaperVersions(context)[wallpaper.id] ?: 0
        return when (val f = fetch(context, wallpaper, held, http, job, progress)) {
            is Fetched.Ready -> {
                if (!StoreFiles.keepWallpaper(context, wallpaper.id, wallpaper.version, f.file)) return Result.Failed("could not keep it")
                f.file.delete()
                Log.i(TAG, "got wallpaper ${wallpaper.id} v${wallpaper.version}")
                Result.WallpaperSaved(replaced = held > 0)
            }
            is Fetched.Stopped -> f.result
        }
    }

    private fun install(context: Context, theme: StoreTheme, file: File): Result {
        // The reference comes from the signed catalogue, never from the downloaded file.
        val imported = ThemeLibrary.importFrom(context, ThemeStoreRef(theme.id, theme.version)) { file.inputStream() }
        if (imported is ThemeLibrary.Import.Failed) return Result.Refused(imported.reason)
        file.delete()
        val added = imported as ThemeLibrary.Import.Added
        // Only after the new slot is written, so a failure in between leaves two copies rather than none.
        val replaced = ThemeLibrary.removeOlder(context, theme.id, theme.version)
        Log.i(TAG, "got ${theme.id} v${theme.version} as ${added.slot.file.name}; $replaced older copy(ies) removed")
        return Result.Added(added.slot, added.problems, replaced)
    }
}
