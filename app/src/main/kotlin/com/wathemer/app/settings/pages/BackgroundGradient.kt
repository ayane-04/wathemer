// The Background colour's Gradient side: a gradient picture becomes the wallpaper, through the road a picked image takes.
package com.wathemer.app.settings.pages

import android.content.Context
import android.util.Log
import androidx.compose.runtime.MutableState
import com.wathemer.app.settings.preview.ThemeSnapshot
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.settings.prefs.WallpaperAsset
import com.wathemer.app.settings.prefs.WallpaperGradient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

private const val TAG = "WaThemer.Wallpaper"

/** Draws the gradient as the wallpaper picture and turns the wallpaper on; the caller keeps the Background colour and shows the report. */
suspend fun applyGradientWallpaper(
    context: Context,
    prefs: Prefs,
    snapshot: MutableState<ThemeSnapshot>,
    from: Int,
    to: Int,
    dir: Int,
): ApplyReport {
    // Asked before anything is touched: the public copy WhatsApp reads cannot be written without it.
    if (!WallpaperAsset.hasAllFilesAccess()) {
        WallpaperAsset.requestAllFilesAccess(context)
        return ApplyReport("Allow all-files access for the wallpaper, then try again.", emptyList())
    }
    // NonCancellable: leaving the page mid-write must not leave the picture replaced and the shared snapshot not.
    return withContext(NonCancellable) {
        val app = context.applicationContext
        val screen = app.resources.displayMetrics
        val dest = withContext(Dispatchers.IO) { WallpaperGradient.write(app, screen.widthPixels, screen.heightPixels, from, to, dir) }
            ?: return@withContext ApplyReport("Couldn't save the wallpaper. Storage may be full.", emptyList())
        // Dim and Blur stay as the person set them for the wallpaper.
        if (!prefs.applyWallpaperWrite(dest.absolutePath, prefs.wallpaperDim)) {
            Log.w(TAG, "gradient: the settings write was refused")
            return@withContext ApplyReport(
                "Couldn't save your settings (LSPosed didn't take the change). The picture was replaced.",
                emptyList(),
            )
        }
        // The path can be unchanged while the bytes behind it are not, so the stamp moves too.
        snapshot.value = snapshot.value.copy(
            wallpaperPath = dest.absolutePath,
            wallpaperEnabled = true,
            wallpaperStamp = snapshot.value.wallpaperStamp + 1,
        )
        ApplyReport("Gradient set as your wallpaper.", emptyList(), applied = true)
    }
}
