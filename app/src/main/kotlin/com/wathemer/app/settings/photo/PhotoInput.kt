// Reading a picture file into the work copy the photo theme analyses.
package com.wathemer.app.settings.photo

import android.graphics.Bitmap
import com.wathemer.app.hooks.wallpaper.BitmapDecoder
import java.io.File

internal object PhotoInput {

    /** Decoded at the largest power-of-2 sample that keeps both sides at least this, the size the colour rules were tuned at. */
    private const val WORK_WIDTH = 432
    private const val WORK_HEIGHT = 960

    /** The picture at about [PhotoAnalysis.WORK_AREA] pixels; null when the file is not a picture this phone can decode. */
    fun read(file: File): Pixels? {
        val bitmap = BitmapDecoder.decodeScaled(file, WORK_WIDTH, WORK_HEIGHT) ?: return null
        return try {
            of(bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    /** The same from a bitmap already in hand; the caller keeps it. */
    fun of(bitmap: Bitmap): Pixels {
        val argb = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(argb, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return PixelOps.areaAverage(Pixels(bitmap.width, bitmap.height, argb), PhotoAnalysis.WORK_AREA)
    }
}
