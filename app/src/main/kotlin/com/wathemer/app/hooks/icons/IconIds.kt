// The resource ids of the coverage table's names, kept in a file per build of WhatsApp so only the first launch of a build has to look them up.
package com.wathemer.app.hooks.icons

import android.app.Application
import android.content.res.Resources
import android.os.Process
import com.wathemer.app.util.IconCoverageTable
import com.wathemer.app.util.IconIdsFile
import java.io.File

internal object IconIds {

    private const val PREFIX = "wt_iconids_"
    private const val PART = ".part"

    /** A part file this old is a crashed write's, not one in progress. */
    private const val STALE_PART_MS = 60_000L

    /** The ids for this build from the file kept for it; null when there is none or it does not hold up. */
    fun read(app: Application): IntArray? {
        val file = fileOf(app) ?: return null
        if (!file.canRead()) return null
        val ids = IconIdsFile.decode(file.readBytes(), IconCoverageTable.SIGNATURE, IconCoverageTable.names.size) ?: return null
        return if (holdsUp(app.resources, ids)) ids else null
    }

    /** Keeps [ids] for this build and drops other builds' files; true when written, and ids of which fewer than half resolved are not kept. */
    fun write(app: Application, ids: IntArray): Boolean {
        if (!IconIdsFile.enough(ids)) return false
        val file = fileOf(app) ?: return false
        val part = File(file.parentFile, file.name + PART + Process.myPid())
        try {
            part.writeBytes(IconIdsFile.encode(IconCoverageTable.SIGNATURE, ids))
            if (!part.renameTo(file)) {
                file.delete()
                check(part.renameTo(file))
            }
        } finally {
            part.delete()
        }
        val now = System.currentTimeMillis()
        app.filesDir.listFiles()?.forEach { f ->
            if (!f.name.startsWith(PREFIX) || f.name == file.name) return@forEach
            if (!f.name.contains(PART) || now - f.lastModified() > STALE_PART_MS) f.delete()
        }
        return true
    }

    /** One file per APK and its splits, named by their sizes and times, so an update of any kind reads nothing of the last one. */
    private fun fileOf(app: Application): File? {
        val apk = File(app.applicationInfo.sourceDir)
        val size = apk.length()
        if (size <= 0L) return null
        val sig = Integer.toHexString(IconCoverageTable.SIGNATURE)
        val splits = Integer.toHexString(splitsOf(app))
        return File(app.filesDir, PREFIX + java.lang.Long.toHexString(size) + "_" + java.lang.Long.toHexString(apk.lastModified()) + "_" + splits + "_" + sig)
    }

    /** A number for the split APKs, so one that arrives later gets a lookup of its own. */
    private fun splitsOf(app: Application): Int {
        val dirs = app.applicationInfo.splitSourceDirs ?: return 0
        return dirs.map { File(it) }.sortedBy { it.name }.joinToString(";") { "${it.name}:${it.length()}:${it.lastModified()}" }.hashCode()
    }

    /** The first, middle and last id the file holds must still be the drawables it says, so a rebuilt APK of the same size and time is never read as this one. */
    private fun holdsUp(res: Resources, ids: IntArray): Boolean {
        val names = IconCoverageTable.names
        val found = ids.indices.filter { ids[it] != 0 }
        if (found.isEmpty()) return true
        return listOf(found.first(), found[found.size / 2], found.last()).all { i ->
            try {
                res.getResourceEntryName(ids[i]) == names[i]
            } catch (_: Resources.NotFoundException) {
                false
            }
        }
    }
}
