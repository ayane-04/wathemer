// Get and Update for an icon pack: the app's own pack reader takes the verified file, and the store's version is kept for Update.
package com.wathemer.app.store

import android.content.Context
import com.wathemer.app.settings.prefs.IconPackLibrary
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.util.IconPackFile
import com.wathemer.app.util.IconPacks
import java.io.File

object StorePackInstall {

    fun get(context: Context, prefs: Prefs, pack: StorePack, http: StoreHttp, job: StoreJob, progress: (Long) -> Unit): StoreInstall.Result {
        val held = IconPackLibrary.list(context, prefs).firstOrNull { it.id == pack.id }?.version ?: 0
        return when (val f = StoreInstall.fetch(context, pack, held, http, job, progress)) {
            is StoreInstall.Fetched.Ready -> install(context, prefs, pack, f.file)
            is StoreInstall.Fetched.Stopped -> f.result
        }
    }

    private fun install(context: Context, prefs: Prefs, pack: StorePack, file: File): StoreInstall.Result {
        // The store tells what is saved by the entry's id, so the file must carry the same one.
        when (val opened = IconPackFile.open(file)) {
            is IconPackFile.Open.Refused -> return StoreInstall.Result.Refused(opened.reason)
            is IconPackFile.Open.Ok -> opened.archive.use {
                if (it.manifest.id != pack.id) return StoreInstall.Result.Refused("That file is not the pack the store listed.")
            }
        }
        return when (val r = IconPackLibrary.importFile(context, prefs, file, pack.version)) {
            is IconPackLibrary.ImportResult.Done -> {
                file.delete()
                StoreInstall.Result.PackAdded(r.replaced, r.problems)
            }
            is IconPackLibrary.ImportResult.Refused -> StoreInstall.Result.Refused(r.reason)
            IconPackLibrary.ImportResult.Full -> StoreInstall.Result.Refused("You can keep ${IconPacks.MAX_IMPORTED} icon packs. Remove one first.")
            IconPackLibrary.ImportResult.Unreadable -> StoreInstall.Result.Failed("the pack could not be kept")
            IconPackLibrary.ImportResult.TooLarge -> StoreInstall.Result.Refused("That file is too big for an icon pack.")
        }
    }
}
