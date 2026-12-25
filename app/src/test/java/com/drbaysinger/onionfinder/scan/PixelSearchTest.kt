package com.drbaysinger.onionfinder.scan

import com.drbaysinger.onionfinder.decode.Step
import com.drbaysinger.onionfinder.onion.OnionCheck
import com.drbaysinger.onionfinder.scan.TestImages.address
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import java.util.Base64
import javax.imageio.ImageIO
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class PixelSearchTest {
    private val random = Random(11)
    private fun scan(data: ByteArray) = FileScanner.scan(data, "", JdkReader) {}

    /** Smooth colours with noise, like a photo. */
    private fun photo(type: Int = BufferedImage.TYPE_INT_ARGB, width: Int = 157, height: Int = 131) = BufferedImage(width, height, type).also {
        for (y in 0 until height) for (x in 0 until width) {
            fun c(v: Int) = (v + random.nextInt(9)).coerceIn(0, 255)
            it.setRGB(x, y, (c(240) shl 24) or (c(x) shl 16) or (c(y) shl 8) or c((x + y) / 2))
        }
    }

    private fun hide(image: BufferedImage, order: PixelOrder, data: ByteArray) {
        val shifts = order.channels.map { mapOf('R' to 16, 'G' to 8, 'B' to 0, 'A' to 24)[it]!! }
        for (i in 0 until data.size * 8) {
            val byte = data[i / 8].toInt()
            val bit = (if (order.lowFirst) byte shr (i % 8) else byte shr (7 - i % 8)) and 1
            val pixel = i / shifts.size
            val x = if (order.byColumns) pixel / image.height else pixel % image.width
            val y = if (order.byColumns) pixel % image.height else pixel / image.width
            val shift = shifts[i % shifts.size]
            image.setRGB(x, y, image.getRGB(x, y) and (1 shl shift).inv() or (bit shl shift))
        }
    }

    private fun ScanReport.sure(address: String): Finding {
        val found = findings.firstOrNull { it.onion == OnionCheck.Valid && address in it.value }
        assertNotNull("not found, only: ${findings.map { it.value.take(80) }}", found)
        return found!!
    }

    @Test
    fun allOrders() {
        val orders = PixelSearch.orders(listOf('R', 'G', 'B', 'A'))
        assertEquals(24, orders.toSet().size)
        for (order in orders) {
            val a = address()
            val image = photo()
            hide(image, order, a.toByteArray())
            val report = scan(JdkReader.write(image, "png"))
            assertEquals(order, report.sure(a).place.pixels)
            assertEquals(PixelCheck.DONE, report.pixels)
        }
    }

    @Test
    fun textAndCodesInTheLowestBit() {
        val order = PixelOrder("RGB", false, false)
        fun hidden(text: String) = scan(JdkReader.write(photo().also { hide(it, order, text.toByteArray()) }, "png")).findings
        for (text in listOf("Срещата е на моста утре вечер", "7H3_K3Y_15_X9q")) hidden(text).let { f -> assertTrue("$text: ${f.map { "${it.certainty} ${it.value}" }}", f.any { text in it.value }) }
        repeat(10) {
            val found = hidden("Срещата е на моста утре вечер")
            assertTrue(found.map { "${it.certainty} ${it.steps} ${it.value}" }.toString(), found.any { it.certainty == Certainty.PROBABLE && it.value.startsWith("Срещата е на моста утре") })
        }
        // Unknown words, but at the very beginning.
        assertTrue(hidden("7H3_K3Y_15_X9q").any { it.value.startsWith("7H3_K3Y_15_X9q") })
        repeat(10) { // what comes after the text is different every time
            val a = address()
            val base64 = Base64.getEncoder().encodeToString(a.toByteArray())
            assertTrue(hidden(base64).any { a in it.value && it.steps == listOf<Step>(Step.Base64) && it.certainty == Certainty.SURE })
        }
    }

    @Test
    fun fileInTheLowestBit() {
        val small = TestImages.image("png", 12)
        for (header in listOf(ByteArray(0), TestImages.int(small.size))) {
            val image = photo(width = 300)
            hide(image, PixelOrder("RGB", false, false), header + small)
            val found = scan(JdkReader.write(image, "png")).findings.single { it.bytes != null }
            assertEquals(FileType.PNG, found.bytes!!.type)
            assertEquals(header.size, found.bytes!!.start)
        }
    }

    @Test
    fun bmp() {
        val a = address()
        val image = photo(BufferedImage.TYPE_INT_RGB)
        hide(image, PixelOrder("RGB", false, false), a.toByteArray())
        assertEquals("RGB", scan(JdkReader.write(image, "bmp")).sure(a).place.pixels!!.channels)
    }

    @Test
    fun jpegIsNotSearchedForHiddenBits() = assertEquals(PixelCheck.LOSSY, scan(TestImages.image("jpg")).pixels)

    /** Every kind of PNG that the JDK can write, against the pixels that the JDK reads. */
    @Test
    fun pngReaderMatchesJdk() {
        val images = listOf(
            photo(), photo(BufferedImage.TYPE_INT_RGB), photo(BufferedImage.TYPE_BYTE_GRAY), photo(BufferedImage.TYPE_USHORT_GRAY),
            photo(BufferedImage.TYPE_BYTE_INDEXED), photo(BufferedImage.TYPE_BYTE_BINARY),
        )
        for (image in images) for (interlaced in listOf(false, true)) {
            val writer = ImageIO.getImageWritersByFormatName("png").next()
            val param = writer.defaultWriteParam
            if (interlaced) param.progressiveMode = javax.imageio.ImageWriteParam.MODE_DEFAULT
            val out = java.io.ByteArrayOutputStream()
            ImageIO.createImageOutputStream(out).use { writer.output = it; writer.write(null, javax.imageio.IIOImage(image, null, null), param) }
            val planes = ExactPixels.readPng(out.toByteArray()) {}!!
            assertEquals(if (interlaced) 1 else 0, out.toByteArray()[28].toInt())
            for (channel in planes.channels.indices) for (y in 0 until image.height) for (x in 0 until image.width) {
                val at = y * image.width + x
                assertEquals("${image.type} $interlaced $channel $x $y", image.raster.getSample(x, y, channel) and 1, planes.planes[channel][at / 8].toInt() shr (7 - at % 8) and 1)
            }
        }
    }

    @Test
    fun damagedPixelsDoNotCrash() {
        val png = JdkReader.write(photo(), "png")
        val bmp = JdkReader.write(photo(BufferedImage.TYPE_INT_RGB), "bmp")
        assertNotNull(ExactPixels.readPng(png.copyOf(png.size / 2)) {})
        for (data in listOf(png, bmp)) repeat(3000) {
            val bad = data.copyOf(if (it % 3 == 0) random.nextInt(data.size) else data.size)
            repeat(4) { if (bad.isNotEmpty()) bad[random.nextInt(minOf(bad.size, 70))] = random.nextInt(256).toByte() }
            ExactPixels.readPng(bad) {}
            ExactPixels.readBmp(bad) {}
            ExactPixels.isLosslessWebp(bad)
        }
        // A tiny file that says it is huge.
        val huge = png.copyOf().also { TestImages.int(9000).copyInto(it, 16); TestImages.int(9000).copyInto(it, 20) }
        assertNull(ExactPixels.readPng(huge) {})
    }

    private fun code(text: String, format: BarcodeFormat, dark: Int, light: Int, width: Int = 260, height: Int = 260): BufferedImage {
        val matrix = MultiFormatWriter().encode(text, format, width, height, mapOf(com.google.zxing.EncodeHintType.CHARACTER_SET to "UTF-8", com.google.zxing.EncodeHintType.MARGIN to 4))
        val image = BufferedImage(700, 620, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until image.height) for (x in 0 until image.width) image.setRGB(x, y, light)
        for (y in 0 until matrix.height) for (x in 0 until matrix.width) image.setRGB(150 + x, 170 + y, if (matrix[x, y]) dark else light)
        return image
    }

    private val black = Color.BLACK.rgb
    private val white = Color.WHITE.rgb

    @Test
    fun squareCodes() {
        for (format in listOf(BarcodeFormat.QR_CODE, BarcodeFormat.DATA_MATRIX, BarcodeFormat.AZTEC, BarcodeFormat.PDF_417)) {
            for ((dark, light) in listOf(black to white, white to black)) for (type in listOf("png", "jpg")) {
                val a = address()
                val image = code(a, format, dark, light)
                val saved = if (type == "jpg") BufferedImage(700, 620, BufferedImage.TYPE_INT_RGB).also { it.graphics.drawImage(image, 0, 0, null) } else image
                assertEquals("$format $type", PlaceKind.CODE, scan(JdkReader.write(saved, type)).sure(a).place.kind)
            }
        }
    }

    @Test
    fun codeContents() {
        val link = scan(JdkReader.write(code("https://example.com/x", BarcodeFormat.QR_CODE, black, white), "png")).findings.single()
        assertTrue(link.isLink && link.certainty == Certainty.SURE)
        assertEquals("Ключ 5", scan(JdkReader.write(code("Ключ 5", BarcodeFormat.QR_CODE, black, white), "png")).findings.single { it.certainty == Certainty.SURE }.value)
        val a = address()
        assertEquals(listOf<Step>(Step.Reverse), scan(JdkReader.write(code(a.reversed(), BarcodeFormat.QR_CODE, black, white), "png")).sure(a).steps)
        // Black code on transparent black.
        assertTrue(scan(JdkReader.write(code("hello", BarcodeFormat.QR_CODE, black, 0), "png")).findings.any { it.value == "hello" })
    }

    @Test
    fun stripedCodes() {
        for ((format, text) in listOf(BarcodeFormat.EAN_13 to "4006381333931", BarcodeFormat.CODE_128 to "HELLO-128", BarcodeFormat.CODE_39 to "HELLO39")) {
            for ((dark, light) in listOf(black to white, white to black)) {
                val image = code(text, format, dark, light, 500, 200)
                val turned = BufferedImage(620, 700, BufferedImage.TYPE_INT_ARGB)
                for (y in 0 until 620) for (x in 0 until 700) turned.setRGB(y, x, image.getRGB(x, y))
                for (i in listOf(image, turned)) {
                    val found = scan(JdkReader.write(i, "png")).findings.first { it.value == text }
                    assertEquals("$format", if (format == BarcodeFormat.CODE_39) Certainty.PROBABLE else Certainty.SURE, found.certainty)
                }
            }
        }
    }

    /** The same ordinary photos, made smaller and saved as PNG, so that the hidden bits and the codes are searched too. */
    @Test
    fun ordinaryPhotosAsPng() {
        val files = File(System.getProperty("photos")!!).listFiles { f -> f.isFile }.orEmpty().sorted()
        assumeTrue(files.isNotEmpty())
        val log = files.parallelStream().map { file ->
            val image = ImageIO.read(ByteArrayInputStream(file.readBytes()))
            val w = minOf(image.width, 1600)
            val h = image.height * w / image.width
            val png = JdkReader.write(BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).also { it.createGraphics().drawImage(image, 0, 0, w, h, null) }, "png")
            val time = System.nanoTime()
            val report = scan(png)
            "${file.name} ${w}x$h ${(System.nanoTime() - time) / 1_000_000} ms ${report.pixels} ${report.findings.map { "${it.certainty} ${it.place} ${it.steps} ${it.value.take(60)}" }}"
        }.toList().joinToString("\n")
        File(System.getProperty("samples")!!).apply { mkdirs() }.resolve("photos-png.txt").writeText(log)
        assertTrue(log, "SURE" !in log && "PROBABLE" !in log)
    }

    @Test
    fun writeSamples() {
        val dir = File(System.getProperty("samples")!!).apply { mkdirs() }
        val image = photo(width = 900, height = 700)
        hide(image, PixelOrder("BGR", true, false), "Паролата е под камъка до реката ${address()}".toByteArray())
        val qr = code("https://example.com/secret", BarcodeFormat.QR_CODE, black, white)
        // Nearly black text that is seen only in the dark view, and a big letter in the lowest bit of red.
        for (y in 0 until 260) for (x in 0 until 260) image.setRGB(600 + x, 400 + y, qr.getRGB(150 + x, 170 + y))
        image.createGraphics().apply { color = Color(0, 0, 0); fillRect(30, 380, 400, 280); color = Color(6, 6, 6); font = font.deriveFont(90f); drawString("TAEN", 80, 550) }
        dir.resolve("onionfinder-pixels.png").writeBytes(JdkReader.write(image, "png"))
    }
}
