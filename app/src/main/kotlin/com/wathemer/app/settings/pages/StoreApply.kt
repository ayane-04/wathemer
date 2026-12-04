// Applying a store wallpaper: fitted to this screen, kept restorable, and set with its Dim in one write.
package com.wathemer.app.settings.pages

import android.content.Context
import android.util.Log
import androidx.compose.runtime.MutableState
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.prefs.ThemeLibrary
import com.wathemer.app.settings.prefs.WallpaperAsset
import com.wathemer.app.settings.prefs.WallpaperFit
import com.wathemer.app.settings.preview.ThemeSnapshot
import com.wathemer.app.store.StoreFiles
import com.wathemer.app.store.StoreWallpaper
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

private const val TAG = "WaThemer.Store"

private sealed interface Applied {
    class Done(val path: String) : Applied
    data object NotHere : Applied
    data object Unreadable : Applied
    data object NoRoom : Applied
    data object NotBackedUp : Applied
    data object NotSaved : Applied
    data object NotWritten : Applied
    data object Failed : Applied
}

// One fit at a time: a decode is heavy, so a second apply waits instead of decoding beside it.
private val applyLock = Any()

/** Makes [wallpaper] the wallpaper, off the main thread, keeping the old look for Undo; the caller shows the report. */
suspend fun applyStoreWallpaper(context: Context, prefs: Prefs, snapshot: MutableState<ThemeSnapshot>, wallpaper: StoreWallpaper): ApplyReport {
    // Asked before anything is touched: the public copy WhatsApp reads cannot be written without it.
    if (!WallpaperAsset.hasAllFilesAccess()) {
        WallpaperAsset.requestAllFilesAccess(context)
        return ApplyReport("Allow all-files access for the wallpaper, then try again.", emptyList())
    }
    // NonCancellable around the snapshot too: leaving the screen mid-write must not leave the files changed and the shared snapshot not.
    return withContext(NonCancellable) {
        val outcome = withContext(Dispatchers.IO) { applyOnDisk(context.applicationContext, prefs, wallpaper) }
        when (outcome) {
            is Applied.Done -> {
                // The wallpaper path can be unchanged while the bytes behind it are not, so the stamp moves too.
                snapshot.value = snapshot.value.copy(
                    wallpaperPath = outcome.path,
                    wallpaperEnabled = true,
                    wallpaperDim = wallpaper.dim,
                    wallpaperStamp = snapshot.value.wallpaperStamp + 1,
                )
                ApplyReport("${wallpaper.name} is your wallpaper.", emptyList(), applied = true)
            }
            Applied.NotHere -> ApplyReport("${wallpaper.name} is no longer saved. Tap Get to fetch it again.", emptyList())
            Applied.Unreadable -> ApplyReport("Couldn't read that picture.", emptyList())
            Applied.NoRoom -> ApplyReport("Couldn't prepare the picture. Storage may be full.", emptyList())
            Applied.NotBackedUp -> ApplyReport("Couldn't back up your current look, so nothing was changed.", emptyList())
            Applied.NotSaved -> ApplyReport("Couldn't save the wallpaper. Storage may be full.", emptyList())
            Applied.NotWritten -> ApplyReport(
                "Couldn't save your settings (LSPosed didn't take the change). The picture was replaced; Undo brings the old one back.",
                emptyList(),
            )
            Applied.Failed -> ApplyReport("Couldn't apply that wallpaper.", emptyList())
        }
    }
}

private fun applyOnDisk(context: Context, prefs: Prefs, wallpaper: StoreWallpaper): Applied = synchronized(applyLock) {
    val saved = StoreFiles.savedWallpaper(context, wallpaper.id) ?: return@synchronized Applied.NotHere
    // A full phone can refuse even an empty file, so this is not left to throw.
    val fitted = runCatching { File.createTempFile("store_wallpaper_fit", ".jpg", context.cacheDir) }.getOrNull()
        ?: return@synchronized Applied.NoRoom
    try {
        val screen = context.resources.displayMetrics
        // Fitted before anything else changes, so a picture that will not read leaves the phone as it was.
        when (WallpaperFit.fit(saved.file, screen.widthPixels, screen.heightPixels, fitted)) {
            WallpaperFit.Fit.Done -> Unit
            WallpaperFit.Fit.Unreadable -> return@synchronized Applied.Unreadable
            WallpaperFit.Fit.NotWritten -> return@synchronized Applied.NoRoom
        }
        when (val r = ThemeLibrary.applyWallpaper(context, prefs, wallpaper.name, fitted, wallpaper.dim)) {
            is ThemeLibrary.WallpaperApply.Done -> {
                Log.i(TAG, "applied wallpaper ${wallpaper.id} v${saved.version} at dim ${wallpaper.dim}")
                Applied.Done(r.path)
            }
            ThemeLibrary.WallpaperApply.NotBackedUp -> Applied.NotBackedUp
            ThemeLibrary.WallpaperApply.NotSaved -> Applied.NotSaved
            ThemeLibrary.WallpaperApply.NotWritten -> {
                Log.w(TAG, "apply ${wallpaper.id}: the settings write was refused")
                Applied.NotWritten
            }
        }
    } catch (t: Throwable) {
        Log.w(TAG, "apply ${wallpaper.id}: $t")
        Applied.Failed
    } finally {
        fitted.delete()
    }
}
