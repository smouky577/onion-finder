package com.drbaysinger.onionfinder.scan

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.multi.GenericMultipleBarcodeReader
import com.google.zxing.multi.qrcode.QRCodeMultiReader

/** Pixels in ARGB, with the colours of transparent pixels kept. */
class Picture(val width: Int, val height: Int, val pixels: IntArray)

class FoundCode(val text: String, val format: String, val certainty: Certainty)

object CodeReader {
    /** They have error correction, so a wrong reading is practically impossible. */
    private val square = listOf(BarcodeFormat.QR_CODE, BarcodeFormat.DATA_MATRIX, BarcodeFormat.AZTEC, BarcodeFormat.PDF_417)

    /** In an ordinary photo some lines can look like a barcode, so it must be read twice, from different sizes. */
    private val striped = listOf(
        BarcodeFormat.EAN_13, BarcodeFormat.EAN_8, BarcodeFormat.UPC_A, BarcodeFormat.UPC_E,
        BarcodeFormat.CODE_128, BarcodeFormat.CODE_93, BarcodeFormat.CODE_39, BarcodeFormat.ITF, BarcodeFormat.CODABAR,
    )

    /** Short or without a good check: one reading of these is often only lines in the photo. */
    private val weak = setOf(BarcodeFormat.EAN_8, BarcodeFormat.UPC_E, BarcodeFormat.CODE_39, BarcodeFormat.ITF, BarcodeFormat.CODABAR)

    fun read(picture: Picture, progress: (Double) -> Unit): List<FoundCode> {
        val squares = LinkedHashMap<String, FoundCode>()
        val stripes = LinkedHashMap<Pair<String, BarcodeFormat>, MutableSet<Int>>()
        val transparent = picture.pixels.any { it ushr 24 != 255 }
        val full = listOfNotNull(gray(picture, false), if (transparent) gray(picture, true) else null)
        val sizes = full.flatMap { listOf(it, it.half()) }.filter { it.width >= 16 && it.height >= 16 }
        var done = 0
        val steps = sizes.size * 2
        for (image in sizes) for (inverted in listOf(false, true)) {
            progress(done++.toDouble() / steps)
            val source = image.source().let { if (inverted) it.invert() else it }
            for (bitmap in listOf(BinaryBitmap(HybridBinarizer(source)), BinaryBitmap(GlobalHistogramBinarizer(source)))) {
                attempt { QRCodeMultiReader().decodeMultiple(bitmap, hints(listOf(BarcodeFormat.QR_CODE))) }.forEach { squares.getOrPut(it.text) { FoundCode(it.text, name(it.barcodeFormat), Certainty.SURE) } }
                progress((done - 0.7) / steps)
                attempt { arrayOf(MultiFormatReader().decode(bitmap, hints(square))) }.forEach { squares.getOrPut(it.text) { FoundCode(it.text, name(it.barcodeFormat), Certainty.SURE) } }
                progress((done - 0.4) / steps)
            }
            // The smaller copy confirms the reading: thin lines are lost in the half size.
            for (turned in listOf(image, image.turned(), image.smaller(), image.smaller().turned())) {
                val lines = turned.source().let { if (inverted) it.invert() else it }
                attempt { GenericMultipleBarcodeReader(MultiFormatReader().apply { setHints(hints(striped)) }).decodeMultiple(BinaryBitmap(HybridBinarizer(lines)), hints(striped)) }
                    .forEach { stripes.getOrPut(it.text to it.barcodeFormat) { mutableSetOf() } += turned.width * turned.height }
                progress((done - 0.2) / steps)
            }
        }
        return squares.values.filter { it.text.isNotEmpty() } + stripes.mapNotNull { (code, seen) ->
            val certainty = when {
                code.second in weak -> if (seen.size > 1) Certainty.PROBABLE else return@mapNotNull null
                else -> if (seen.size > 1) Certainty.SURE else Certainty.POSSIBLE
            }
            FoundCode(code.first, name(code.second), certainty)
        }
    }

    private fun hints(formats: List<BarcodeFormat>) = mapOf(DecodeHintType.POSSIBLE_FORMATS to formats, DecodeHintType.TRY_HARDER to true)

    private inline fun attempt(read: () -> Array<com.google.zxing.Result>): List<com.google.zxing.Result> = try {
        read().filter { it.text != null }
    } catch (_: ReaderException) {
        emptyList()
    } catch (_: RuntimeException) {
        // The library sometimes goes out of its arrays on images that are not codes.
        emptyList()
    }

    private fun name(format: BarcodeFormat) = when (format) {
        BarcodeFormat.QR_CODE -> "QR"
        BarcodeFormat.DATA_MATRIX -> "Data Matrix"
        BarcodeFormat.AZTEC -> "Aztec"
        else -> format.name.replace('_', '-')
    }

    private class Gray(val width: Int, val height: Int, val data: ByteArray) {
        fun source(): LuminanceSource = PlanarYUVLuminanceSource(data, width, height, 0, 0, width, height, false)

        fun half(): Gray {
            val w = width / 2
            val h = height / 2
            return Gray(w, h, ByteArray(w * h) {
                val at = it / w * 2 * width + it % w * 2
                ((byte(at) + byte(at + 1) + byte(at + width) + byte(at + width + 1)) / 4).toByte()
            })
        }

        /** Three quarters of the size. */
        fun smaller(): Gray {
            val w = width * 3 / 4
            val h = height * 3 / 4
            return Gray(w, h, ByteArray(w * h) {
                val x3 = it % w * 4 + 1 // in thirds of a pixel
                val y3 = it / w * 4 + 1
                val x = minOf(x3 / 3, width - 2)
                val y = minOf(y3 / 3, height - 2)
                val right = x3 - x * 3
                val down = y3 - y * 3
                val at = y * width + x
                val top = byte(at) * (3 - right) + byte(at + 1) * right
                val bottom = byte(at + width) * (3 - right) + byte(at + width + 1) * right
                ((top * (3 - down) + bottom * down) / 9).coerceIn(0, 255).toByte()
            })
        }

        fun turned() = Gray(height, width, ByteArray(data.size) { data[(height - 1 - it % height) * width + it / height] })

        private fun byte(at: Int) = data[at].toInt() and 0xFF
    }

    private fun gray(picture: Picture, onWhite: Boolean) = Gray(picture.width, picture.height, ByteArray(picture.pixels.size) {
        val p = picture.pixels[it]
        val value = ((p shr 16 and 0xFF) + 2 * (p shr 8 and 0xFF) + (p and 0xFF)) / 4
        val alpha = p ushr 24
        (if (onWhite) (value * alpha + 255 * (255 - alpha)) / 255 else value).toByte()
    })
}
