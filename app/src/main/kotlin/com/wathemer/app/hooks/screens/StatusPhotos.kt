// The strip's profile photos: decoded off the main thread, kept in a small cache, handed to whoever asked once they land.
package com.wathemer.app.hooks.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import com.wathemer.app.hooks.HookLog
import java.io.File
import java.lang.ref.WeakReference
import java.util.concurrent.Executors

/** Whoever draws a photo: called on the main thread when the photo it asked for has been decoded. */
internal interface PhotoSink {
    fun onPhoto(key: String, bitmap: Bitmap)
}

internal object StatusPhotos {

    /** The key of this account's own photo. */
    const val MINE = "me"

    /** A photo shown this big at most; decoding to twice that keeps a circle sharp without holding a full-size picture. */
    private const val TARGET_PX = 160

    /** A miss is not asked again for this long, so a contact with no photo costs one file check a minute, not one per bind. */
    private const val MISS_MS = 60_000L

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "WaThemer-status-photos").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
    private val cache = object : LruCache<String, Bitmap>(2 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val waiting = HashMap<String, MutableList<WeakReference<PhotoSink>>>()
    private val misses = HashMap<String, Long>()
    private var failed = false

    /** The photo for [key] if it is already decoded, else null and [sink] is told when it arrives. Main thread only. */
    fun get(context: Context, key: String, sink: PhotoSink): Bitmap? {
        cache.get(key)?.let { return it }
        val missed = misses[key]
        if (missed != null && System.currentTimeMillis() - missed < MISS_MS) return null
        val list = waiting.getOrPut(key) { ArrayList() }
        val first = list.isEmpty()
        list.add(WeakReference(sink))
        if (first) {
            val app = context.applicationContext
            worker.execute { load(app, key) }
        }
        return null
    }

    private fun load(app: Context, key: String) {
        var where: String? = null
        val bmp = try {
            val f = StatusPhotoFiles.of(app, key)
            where = f.path
            decode(f)
        } catch (t: Throwable) {
            null
        }
        main.post { arrived(key, bmp, where) }
    }

    private fun arrived(key: String, bmp: Bitmap?, where: String?) {
        val sinks = waiting.remove(key) ?: return
        if (bmp == null) {
            misses[key] = System.currentTimeMillis()
            if (!HookLog.isHit("screens/statusPhotos")) HookLog.skip("screens/statusPhotos", "no photo at ${where ?: "an unknown path"}")
            return
        }
        cache.put(key, bmp)
        if (!HookLog.isHit("screens/statusPhotos")) HookLog.hit("screens/statusPhotos", "${bmp.width}x${bmp.height} from $where")
        for (ref in sinks) {
            try {
                ref.get()?.onPhoto(key, bmp)
            } catch (t: Throwable) {
                if (!failed) {
                    failed = true
                    HookLog.fail("screens/statusPhotos", t)
                }
            }
        }
    }

    private fun decode(f: File): Bitmap? {
        if (!f.isFile || f.length() == 0L) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= TARGET_PX && bounds.outHeight / (sample * 2) >= TARGET_PX) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
        return BitmapFactory.decodeFile(f.path, opts)
    }
}
