// Get and Update for an emoji set: the library's reader takes the verified file, and the store's version is kept for Update.
package com.wathemer.app.store

import android.content.Context
import com.wathemer.app.settings.prefs.EmojiSetLibrary
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.util.EmojiSets
import java.io.File

object StoreEmojiInstall {

    fun get(context: Context, prefs: Prefs, set: StoreEmoji, http: StoreHttp, job: StoreJob, progress: (Long) -> Unit): StoreInstall.Result {
        val held = EmojiSetLibrary.list(context, prefs).firstOrNull { it.id == set.id }?.version ?: 0
        return when (val f = StoreInstall.fetch(context, set, held, http, job, progress)) {
            is StoreInstall.Fetched.Ready -> install(context, prefs, set, f.file)
            is StoreInstall.Fetched.Stopped -> f.result
        }
    }

    /** The reader checks the file once and holds it to the entry's id, since the store tells what is saved by that id. */
    internal fun install(context: Context, prefs: Prefs, set: StoreEmoji, file: File): StoreInstall.Result =
        when (val r = EmojiSetLibrary.importFile(context, prefs, file, set.version, set.id)) {
            is EmojiSetLibrary.ImportResult.Done -> {
                file.delete()
                StoreInstall.Result.EmojiAdded(r.replaced)
            }
            is EmojiSetLibrary.ImportResult.Refused -> StoreInstall.Result.Refused(r.reason)
            EmojiSetLibrary.ImportResult.Full -> StoreInstall.Result.Refused("You can keep ${EmojiSets.MAX_IMPORTED} emoji sets. Remove one first.")
            EmojiSetLibrary.ImportResult.Unreadable -> StoreInstall.Result.Failed("the set could not be kept")
        }
}
