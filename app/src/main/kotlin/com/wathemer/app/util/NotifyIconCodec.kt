// The saved notification icon as text: a PNG of the mask in base64, written by the settings app and read by the hook in WhatsApp.
package com.wathemer.app.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import java.io.ByteArrayOutputStream

object NotifyIconCodec {

    /** The mask as the text the setting keeps; null when the bitmap would not encode. */
    fun encode(mask: IntArray): String? {
        if (mask.size != NotifySilhouette.SIZE * NotifySilhouette.SIZE) return null
        val bitmap = Bitmap.createBitmap(mask, NotifySilhouette.SIZE, NotifySilhouette.SIZE, Bitmap.Config.ARGB_8888)
        val out = ByteArrayOutputStream()
        if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) return null
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    /** The saved text back as a bitmap; null when it is not a mask of this size. */
    fun decode(text: String): Bitmap? {
        if (text.isEmpty()) return null
        val bytes = try {
            Base64.decode(text, Base64.DEFAULT)
        } catch (_: IllegalArgumentException) {
            return null
        }
        val options = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        return bitmap.takeIf { it.width == NotifySilhouette.SIZE && it.height == NotifySilhouette.SIZE }
    }
}
