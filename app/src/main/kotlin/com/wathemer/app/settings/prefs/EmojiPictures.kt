// The platform's decoder and WebP encoder for the emoji converter, on pixels that are never premultiplied, so a faint edge keeps its colour.
package com.wathemer.app.settings.prefs

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.wathemer.app.util.EmojiSetConvert
import java.io.ByteArrayOutputStream

object EmojiPictures : EmojiSetConvert.Pictures {

    override fun pixels(bytes: ByteArray, sample: Int): EmojiSetConvert.Decoded? = runCatching {
        val options = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inPremultiplied = false
            inSampleSize = sample
        }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return@runCatching null
        try {
            val w = bitmap.width
            val h = bitmap.height
            if (w <= 0 || h <= 0 || w > EmojiSetConvert.MAX_DECODE_SIDE || h > EmojiSetConvert.MAX_DECODE_SIDE) {
                null
            } else {
                EmojiSetConvert.Decoded(w, h, IntArray(w * h).also { bitmap.getPixels(it, 0, w, 0, 0, w, h) })
            }
        } finally {
            bitmap.recycle()
        }
    }.getOrNull()

    override fun webp(argb: IntArray, width: Int, height: Int, lossless: Boolean, quality: Int): ByteArray? = runCatching {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            // Before the pixels, or they are stored premultiplied and a faint edge loses its colour; such a bitmap is never drawn.
            bitmap.isPremultiplied = false
            bitmap.setPixels(argb, 0, width, 0, 0, width, height)
            val format = if (lossless) Bitmap.CompressFormat.WEBP_LOSSLESS else Bitmap.CompressFormat.WEBP_LOSSY
            ByteArrayOutputStream().let { out -> if (bitmap.compress(format, quality, out)) out.toByteArray() else null }
        } finally {
            bitmap.recycle()
        }
    }.getOrNull()
}
