// Where WhatsApp keeps the profile picture it shows for a jid.
package com.wathemer.app.hooks.screens

import android.content.Context
import java.io.File

internal object StatusPhotoFiles {

    /** The picture file for [key]: the small one in the files folder, else the full one in the cache; the first candidate when neither exists. */
    fun of(app: Context, key: String): File {
        val files = app.filesDir
        val candidates = if (key == StatusPhotos.MINE) {
            listOf(File(files, "Avatars/me.j"), File(files, "me.jpg"))
        } else {
            listOf(File(files, "Avatars/$key.j"), File(app.cacheDir, "Profile Pictures/${key.substringBefore('@')}.jpg"))
        }
        return candidates.firstOrNull { it.isFile && it.length() > 0L } ?: candidates[0]
    }
}
