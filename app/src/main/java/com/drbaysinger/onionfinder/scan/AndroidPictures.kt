package com.drbaysinger.onionfinder.scan

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import com.drbaysinger.onionfinder.views.EyeView
import com.drbaysinger.onionfinder.views.apply
import java.io.ByteArrayInputStream
import java.io.IOException

object AndroidPictures : PictureReader {
    /** The colours of transparent pixels are kept, because something may be hidden under the transparency. */
    fun bitmap(data: ByteArray, maxPixels: Long, maxSide: Int = Int.MAX_VALUE): Bitmap? = try {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, size)
        if (size.outWidth <= 0 || size.outHeight <= 0) null
        else {
            var sample = 1
            while (size.outWidth.toLong() / sample * (size.outHeight / sample) > maxPixels || maxOf(size.outWidth, size.outHeight) / sample > maxSide) sample *= 2
            val options = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPremultiplied = false
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeByteArray(data, 0, data.size, options)
        }
    } catch (_: OutOfMemoryError) {
        null
    } catch (_: RuntimeException) {
        null
    }

    private const val EYE_PIXELS = 16_000_000L
    private const val EYE_SIDE = 8192 // more does not fit in the graphics memory of some phones

    /**
     * The picture for [view], and how many times it was made smaller.
     * The decoder makes PNG smaller by leaving pixels out, not by mixing them, so the single bits stay real.
     */
    fun eyeView(data: ByteArray, view: EyeView, tick: () -> Unit): Pair<Bitmap, Int>? = try {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, size)
        bitmap(data, EYE_PIXELS, EYE_SIDE)?.let { source ->
            val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            val strip = IntArray(source.width * STRIP)
            for (y in 0 until source.height step STRIP) {
                tick()
                val rows = minOf(STRIP, source.height - y)
                source.getPixels(strip, 0, source.width, 0, y, source.width, rows)
                view.apply(strip)
                out.setPixels(strip, 0, source.width, 0, y, source.width, rows)
            }
            val reduced = Math.round(size.outWidth.toFloat() / source.width)
            source.recycle()
            out to reduced
        }
    } catch (_: OutOfMemoryError) {
        null
    }

    private const val STRIP = 64

    /** As a browser shows it, turned by the EXIF data, and its real width and height. */
    fun asInBrowser(data: ByteArray): Triple<Bitmap, Int, Int>? = try {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, size)
        val exif = try { ExifInterface(ByteArrayInputStream(data)) } catch (_: IOException) { null }
        val degrees = exif?.rotationDegrees ?: 0
        bitmap(data, BROWSER_PIXELS, EYE_SIDE)?.let { source ->
            val turn = Matrix().apply {
                if (exif?.isFlipped == true) postScale(-1f, 1f)
                postRotate(degrees.toFloat())
            }
            // The decoder leaves the colours not multiplied by the transparency, and such a bitmap cannot be drawn.
            source.isPremultiplied = true
            val turned = if (turn.isIdentity) source else Bitmap.createBitmap(source, 0, 0, source.width, source.height, turn, true)
            if (degrees % 180 == 0) Triple(turned, size.outWidth, size.outHeight) else Triple(turned, size.outHeight, size.outWidth)
        }
    } catch (_: OutOfMemoryError) {
        null
    }

    private const val BROWSER_PIXELS = 4_000_000L

    override fun picture(data: ByteArray, maxPixels: Int): Picture? {
        val bitmap = bitmap(data, maxPixels.toLong()) ?: return null
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return Picture(bitmap.width, bitmap.height, pixels).also { bitmap.recycle() }
    }

    override fun webpPlanes(data: ByteArray, tick: () -> Unit): BitPlanes? {
        val bitmap = bitmap(data, Long.MAX_VALUE) ?: return null
        if (!BitPlanes.isAllowed(bitmap.width, bitmap.height)) return null
        val planes = BitPlanes(bitmap.width, bitmap.height, if (bitmap.hasAlpha()) listOf('R', 'G', 'B', 'A') else listOf('R', 'G', 'B'))
        val row = IntArray(bitmap.width)
        for (y in 0 until bitmap.height) {
            if (y and 63 == 0) tick()
            bitmap.getPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
            for (x in row.indices) {
                val p = row[x]
                if (p shr 16 and 1 != 0) planes.set(0, x, y)
                if (p shr 8 and 1 != 0) planes.set(1, x, y)
                if (p and 1 != 0) planes.set(2, x, y)
                if (planes.channels.size == 4 && p shr 24 and 1 != 0) planes.set(3, x, y)
            }
        }
        bitmap.recycle()
        return planes
    }
}
