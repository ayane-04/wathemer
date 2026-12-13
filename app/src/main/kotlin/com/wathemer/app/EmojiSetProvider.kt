// Read-only bridge that lets WhatsApp read the emoji sets; exported, jailed to its own dir, and it answers only WhatsApp and this app.
package com.wathemer.app

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.ParcelFileDescriptor
import android.os.Process
import com.wathemer.app.util.EmojiSets
import com.wathemer.app.util.HostPackages
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

class EmojiSetProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("read-only")
        if (!callerAllowed()) throw SecurityException("not for this caller")
        val dir = File(requireNotNull(context).filesDir, EmojiSets.DIR)
        val file = inside(dir, uri.pathSegments) ?: throw FileNotFoundException("$uri")
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    /** A themed host or this app, compared by app id so a cloned host in another user passes too. */
    private fun callerAllowed(): Boolean {
        val caller = Binder.getCallingUid()
        if (caller == Process.myUid()) return true
        val pm = requireNotNull(context).packageManager
        // An uninstalled host throws rather than returning 0, so each lookup stands on its own.
        return HostPackages.ALL.any { pkg ->
            val uid = runCatching { pm.getPackageUid(pkg, 0) }.getOrNull() ?: return@any false
            caller % PER_USER_RANGE == uid % PER_USER_RANGE
        }
    }

    override fun getType(uri: Uri): String = "application/octet-stream"

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    companion object {
        /** UserHandle.PER_USER_RANGE, hidden; the app id is the uid modulo this. */
        private const val PER_USER_RANGE = 100000

        /** The file in [dir] that a path of one segment names, or null for any other path, a name that escapes the dir or one that cannot be resolved. */
        internal fun inside(dir: File, segments: List<String>): File? {
            val name = segments.singleOrNull() ?: return null
            val file = File(dir, name)
            // A canonical check so a crafted segment cannot escape the dir; a name with an encoded NUL makes it throw.
            val canon = try { file.canonicalPath } catch (e: IOException) { return null }
            val root = try { dir.canonicalPath } catch (e: IOException) { return null }
            return if (canon.startsWith(root + File.separator)) file else null
        }
    }
}
