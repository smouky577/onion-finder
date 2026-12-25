package com.drbaysinger.onionfinder.scan

import com.drbaysinger.onionfinder.decode.Decoders
import com.drbaysinger.onionfinder.decode.Step
import com.drbaysinger.onionfinder.onion.OnionCheck
import com.drbaysinger.onionfinder.scan.TestImages.address
import com.drbaysinger.onionfinder.scan.TestImages.chunk
import com.drbaysinger.onionfinder.scan.TestImages.exif
import com.drbaysinger.onionfinder.scan.TestImages.image
import com.drbaysinger.onionfinder.scan.TestImages.jpegWith
import com.drbaysinger.onionfinder.scan.TestImages.pngWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class FileScannerTest {
    private val jpeg = image("jpg")
    private val png = image("png")

    private fun scan(data: ByteArray, name: String = "") = FileScanner.scan(data, name, JdkReader) {}
    private fun b64(text: String) = Base64.getEncoder().encodeToString(text.toByteArray())

    private fun ScanReport.sure(address: String): Finding {
        val found = findings.firstOrNull { it.onion == OnionCheck.Valid && address in it.value }
        assertNotNull("not found, only: ${findings.map { it.value.take(80) }}", found)
        assertEquals(Certainty.SURE, found!!.certainty)
        return found
    }

    private fun ScanReport.text(text: String, certainty: Certainty = Certainty.PROBABLE): Finding {
        val found = findings.firstOrNull { it.value == text }
        assertNotNull("not found, only: ${findings.map { it.value.take(80) }}", found)
        assertEquals(certainty, found!!.certainty)
        return found
    }

    @Test
    fun cleanImagesHaveNothing() {
        for (data in listOf(jpeg, png, image("gif")) + List(25) { image("bmp") }) {
            val report = scan(data)
            assertEquals(report.findings.map { it.value }.toString(), 0, report.findings.size)
            assertFalse(report.damaged)
        }
    }

    @Test
    fun realTypeAgainstExtension() {
        assertEquals(FileType.PNG, scan(png, "a.jpg").type)
        assertEquals("jpg", scan(png, "a.jpg").wrongExtension)
        assertNull(scan(jpeg, "a.JPEG").wrongExtension)
        assertNull(scan(jpeg, "noextension").wrongExtension)
    }

    @Test
    fun addressAfterEnd() {
        for (base in listOf(jpeg, png, image("bmp"))) {
            val a = address()
            val found = scan(base + "\n$a\n".toByteArray()).sure(a)
            assertEquals(PlaceKind.TRAILING, found.place.kind)
            assertEquals(base.size, found.place.offset)
        }
    }

    @Test
    fun thumbnailIsNotTheEnd() {
        val a = address()
        val withThumbnail = jpegWith(0xE1, exif(0x10F to "Maker\u0000".toByteArray(), thumbnail = image("jpg", 40)))
        assertEquals(emptyList<String>(), scan(withThumbnail).findings.filter { it.place.kind == PlaceKind.TRAILING }.map { it.value })
        assertEquals(withThumbnail.size, scan(withThumbnail + a.toByteArray()).sure(a).place.offset)
    }

    @Test
    fun fileAfterEnd() {
        val zip = ByteArrayOutputStream().also { out -> ZipOutputStream(out).use { it.putNextEntry(ZipEntry("x.txt")); it.write(ByteArray(500) { i -> i.toByte() }) } }.toByteArray()
        for (gap in listOf(0, 5)) {
            val found = scan(jpeg + ByteArray(gap) { 1 } + zip).findings.first { it.bytes != null }
            assertEquals(FileType.ZIP, found.bytes!!.type)
            assertEquals(zip.size, found.bytes!!.size)
            assertEquals(Certainty.PROBABLE, found.certainty)
        }
        assertEquals(0, scan(jpeg + ByteArray(100)).findings.size)
        assertEquals(Certainty.POSSIBLE, scan(jpeg + ByteArray(100) { 1 }).findings.single().certainty)
    }

    @Test
    fun exifFields() {
        val a = address()
        val report = scan(jpegWith(0xE1, exif(
            0x10E to "Meet me at the old bridge\u0000".toByteArray(), 0x10F to "ACME\u0000".toByteArray(),
            0x13B to (a + "\u0000").toByteArray(), 0x9C9C to "Среща на моста утре".toByteArray(Charsets.UTF_16LE),
        )))
        assertTrue(report.sure(a).place.detail.startsWith("EXIF"))
        assertEquals("EXIF ImageDescription", report.text("Meet me at the old bridge").place.detail)
        assertEquals(Certainty.POSSIBLE, report.text("ACME", Certainty.POSSIBLE).certainty)
        assertEquals(TextEncoding.UTF16LE, report.text("Среща на моста утре").place.encoding)
    }

    @Test
    fun xmp() {
        val (a, b, c) = List(3) { address() }
        val xml = """<?xpacket begin=""?><x:xmpmeta xmlns:x="adobe:ns:meta/"><rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
            <rdf:Description rdf:about="" xmp:CreatorTool="Some tool" dc:source="$a"><dc:description><rdf:Alt><rdf:li>see $b</rdf:li></rdf:Alt></dc:description>
            </rdf:Description></rdf:RDF><!-- $c --></x:xmpmeta>"""
        for (report in listOf(
            scan(jpegWith(0xE1, "http://ns.adobe.com/xap/1.0/\u0000$xml".toByteArray())),
            scan(pngWith(chunk("iTXt", "XML:com.adobe.xmp\u0000\u0000\u0000\u0000\u0000$xml".toByteArray()))),
        )) {
            assertEquals("XMP dc:source", report.sure(a).place.detail)
            assertEquals("XMP dc:description", report.sure(b).place.detail)
            report.sure(c)
            assertEquals(3, report.findings.count { it.certainty != Certainty.POSSIBLE })
        }
    }

    @Test
    fun commentsAndPngText() {
        val a = address()
        assertEquals("JPEG COM", scan(jpegWith(0xFE, a.toByteArray())).sure(a).place.detail)
        assertEquals("PNG tEXt Comment", scan(pngWith(chunk("tEXt", "Comment\u0000$a".toByteArray()))).sure(a).place.detail)
        assertEquals("PNG zTXt Note", scan(pngWith(chunk("zTXt", "Note\u0000\u0000".toByteArray() + TestImages.deflate(a.toByteArray())))).sure(a).place.detail)
        assertEquals("PNG iTXt Note", scan(pngWith(chunk("iTXt", "Note\u0000\u0001\u0000bg\u0000\u0000".toByteArray() + TestImages.deflate(a.toByteArray())))).sure(a).place.detail)
        assertEquals("PNG prVt", scan(pngWith(chunk("prVt", byteArrayOf(0, 1, 2) + a.toByteArray()))).sure(a).place.detail)
    }

    @Test
    fun plainTextInEveryEncoding() {
        for (charset in listOf(Charsets.UTF_8, Charsets.UTF_16LE, Charsets.UTF_16BE)) for (text in listOf("The key is under the stone", "Ключът е под камъка до реката")) {
            val report = scan(pngWith(chunk("prVt", byteArrayOf(0, 1, 2) + text.toByteArray(charset) + byteArrayOf(0, 1))))
            assertTrue("$charset $text: ${report.findings.map { it.value }}", report.findings.any { it.value == text && it.certainty == Certainty.PROBABLE })
        }
    }

    @Test
    fun linksInText() {
        val report = scan(jpegWith(0xFE, "go to https://example.com/a?b=1, or www.example.org. http://ns.adobe.com/x".toByteArray()))
        assertEquals(Certainty.PROBABLE, report.findings.first { it.value == "https://example.com/a?b=1" }.certainty)
        assertEquals(Certainty.PROBABLE, report.findings.first { it.value == "www.example.org" }.certainty)
        assertEquals(Certainty.POSSIBLE, report.findings.first { it.value == "http://ns.adobe.com/x" }.certainty)
    }

    @Test
    fun wrongAndOldAddresses() {
        val a = address()
        val changed = (if (a[0] == 'a') "b" else "a") + a.drop(1)
        val report = scan(jpeg + "$changed abcdefghij234567.onion".toByteArray())
        assertEquals(OnionCheck.WrongChecksum, report.findings.first { it.value == changed }.onion)
        assertEquals(OnionCheck.OldV2, report.findings.first { it.value == "abcdefghij234567.onion" }.onion)
        assertTrue(report.findings.none { it.certainty == Certainty.SURE })
    }

    private fun encodeCaesar(text: String, shift: Int) = Decoders.caesar(text, 26 - shift)
    private fun bits(text: String) = text.toByteArray().joinToString("") { (it.toInt() and 0xFF).toString(2).padStart(8, '0') }
    private fun base32(text: String) = (bits(text) + "0000").let { it.dropLast(it.length % 5) }.chunked(5).joinToString("") { "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"[it.toInt(2)].toString() }

    @Test
    fun everyDecodingFindsAddress() {
        val a = address()
        val ways = mapOf(
            Step.Base64 to b64(a), Step.Base32 to base32(a), Step.Hex to a.toByteArray().joinToString("") { "%02x".format(it) },
            Step.Binary to bits(a).chunked(8).joinToString(" "), Step.Reverse to a.reversed(),
            Step.Whitespace(true) to bits(a).map { if (it == '1') ' ' else '\t' }.joinToString(""),
            Step.Whitespace(false) to bits(a).map { if (it == '0') ' ' else '\t' }.joinToString(""),
        ) + (1..25).associate { Step.Caesar(it) to encodeCaesar(a, it) }
        for ((step, text) in ways) for (data in listOf(jpeg + text.toByteArray(), jpegWith(0xFE, "note: $text".toByteArray()))) {
            assertEquals(listOf(step), scan(data).sure(a).steps)
        }
    }

    @Test
    fun otherFormsOfWriting() {
        val a = address()
        val hex = a.toByteArray().map { "%02X".format(it) }
        val lines = bits(a).chunked(8).joinToString("\n") { byte -> "line" + byte.map { if (it == '1') ' ' else '\t' }.joinToString("") }
        for (text in listOf(hex.joinToString(" "), hex.joinToString(":"), hex.joinToString(", ") { "0x$it" }, hex.joinToString("") { "\\x$it" },
            b64(a).chunked(20).joinToString("\n"), bits(a), lines)) scan(jpeg + text.toByteArray()).sure(a)
    }

    @Test
    fun meaningfulTextIsRecognised() {
        assertEquals(listOf<Step>(Step.Caesar(3)), scan(jpeg + encodeCaesar("Meet me at the old bridge at midnight", 3).toByteArray()).text("Meet me at the old bridge at midnight").steps)
        assertEquals(listOf<Step>(Step.Reverse), scan(jpeg + "Срещата е на моста утре вечер".reversed().toByteArray()).text("Срещата е на моста утре вечер").steps)
        assertEquals(listOf<Step>(Step.Base64), scan(jpeg + b64("Паролата е под камъка").toByteArray()).text("Паролата е под камъка").steps)
        // Not a known word, but still shown.
        scan(jpeg + "7H3_K3Y_15_X9".toByteArray()).text("7H3_K3Y_15_X9", Certainty.POSSIBLE)
    }

    @Test
    fun threeLevelsButNotFour() {
        val a = address()
        assertEquals(listOf(Step.Base64, Step.Caesar(13), Step.Reverse).size, scan(jpeg + b64(b64(encodeCaesar(a, 13))).toByteArray()).sure(a).steps.size)
        assertEquals(listOf(Step.Caesar(5), Step.Base64, Step.Reverse), scan(jpeg + encodeCaesar(b64(a.reversed()), 5).toByteArray()).sure(a).steps)
        assertEquals(3, scan(jpeg + b64(encodeCaesar(a.reversed(), 7)).toByteArray()).sure(a).steps.size)
        assertTrue(scan(jpeg + b64(b64(b64(b64(a)))).toByteArray()).findings.none { it.certainty == Certainty.SURE })
    }

    @Test
    fun fileInsideBase64() {
        val found = scan(jpeg + Base64.getEncoder().encode(png)).findings.first { it.bytes != null && it.steps.isNotEmpty() }
        assertEquals(FileType.PNG, found.bytes!!.type)
        assertEquals(png.size, found.bytes!!.size)
    }

    @Test
    fun unpackingHasLimit() {
        val bomb = TestImages.deflate(ByteArray(60 * 1024 * 1024))
        assertTrue(scan(pngWith(chunk("zTXt", "x\u0000\u0000".toByteArray() + bomb))).limited)
    }

    @Test
    fun damagedFilesDoNotCrash() {
        val random = Random(3)
        val a = address()
        val full = listOf(
            jpegWith(0xE1, exif(0x10E to "Some text\u0000".toByteArray(), 0x13B to "$a\u0000".toByteArray(), thumbnail = image("jpg", 20)), image("jpg", 40)),
            pngWith(chunk("iTXt", "Note\u0000\u0001\u0000bg\u0000\u0000".toByteArray() + TestImages.deflate(a.toByteArray())), base = image("png", 20)),
        )
        for (data in full) {
            assertTrue(scan(data.copyOf(data.size / 2)).damaged)
            for (size in 0..minOf(data.size, 400)) scan(data.copyOf(size))
            repeat(400) { scan(data.copyOf().also { d -> repeat(5) { d[random.nextInt(minOf(d.size, 600))] = random.nextInt(256).toByte() } }) }
        }
        repeat(300) { scan(random.nextBytes(random.nextInt(300))) }
        assertTrue(scan(ByteArray(0)).damaged)
        // Text in a file cut before its end is still found.
        val b = address()
        scan(jpeg.copyOf(jpeg.size / 2) + b.toByteArray()).sure(b)
    }

    /** Files made only of text, or only of links, must not take minutes. */
    @Test(timeout = 30_000)
    fun hugeTexts() {
        val random = Random(5)
        val a = address()
        val letters = ByteArray(12_000_000) { if (random.nextInt(7) == 0) ' '.code.toByte() else ('a'.code + random.nextInt(26)).toByte() }
        assertTrue(scan(jpeg + letters + " $a".toByteArray()).also { it.sure(a) }.limited)
        assertTrue(scan(jpeg + "www.a.bc ".repeat(300_000).toByteArray() + "x".repeat(1_000_000).toByteArray()).limited)
        scan(jpeg + ByteArray(3_000_000) { if (random.nextBoolean()) 32 else 9 })
    }

    @Test
    fun canBeStopped() {
        class Stop : RuntimeException()
        var calls = 0
        try {
            FileScanner.scan(jpeg, "", JdkReader) { if (++calls == 3) throw Stop() }
            throw AssertionError("not stopped")
        } catch (_: Stop) {
        }
    }

    /** Ten ordinary photos from photos-local/. */
    @Test
    fun ordinaryPhotos() {
        val files = File(System.getProperty("photos")!!).listFiles { f -> f.isFile }.orEmpty().sorted()
        assumeTrue(files.isNotEmpty())
        val log = StringBuilder()
        for (file in files) {
            val time = System.nanoTime()
            val report = scan(file.readBytes(), file.name)
            val counts = Certainty.entries.map { c -> report.findings.count { it.certainty == c } }
            log.appendLine("${file.name} ${file.length() / 1024} KB ${(System.nanoTime() - time) / 1_000_000} ms $counts damaged=${report.damaged}")
            report.findings.filter { it.certainty != Certainty.POSSIBLE }.forEach { log.appendLine("   ${it.certainty} ${it.place} ${it.steps} ${it.bytes?.type} ${it.value.take(150)}") }
            report.findings.filter { it.certainty == Certainty.POSSIBLE }.take(12).forEach { log.appendLine("   . ${it.place.detail} ${it.steps} ${it.value.take(70).replace('\n', ' ')}") }
            assertEquals(log.toString(), 0, counts[0])
        }
        File(System.getProperty("samples")!!).apply { mkdirs() }.resolve("photos.txt").writeText(log.toString())
    }

    /** Samples for trying the app by hand. */
    @Test
    fun writeSamples() {
        val dir = File(System.getProperty("samples")!!).apply { mkdirs() }
        val a = address()
        val zip = ByteArrayOutputStream().also { out -> ZipOutputStream(out).use { it.putNextEntry(ZipEntry("note.txt")); it.write("hello".toByteArray()) } }.toByteArray()
        dir.resolve("onionfinder-test.jpg").writeBytes(
            pngWith(chunk("tEXt", "Comment\u0000Срещата е на моста утре вечер".toByteArray()), chunk("tEXt", "Software\u0000Some tool 1.0".toByteArray()), chunk("prVt", ("\u0001\u0002" + b64(a.reversed())).toByteArray())) + zip,
        )
        dir.resolve("onionfinder-clean.jpg").writeBytes(jpeg)
    }
}
