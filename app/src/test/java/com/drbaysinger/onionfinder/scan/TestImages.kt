package com.drbaysinger.onionfinder.scan

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.Deflater
import javax.imageio.ImageIO
import kotlin.random.Random

/** Real images from the encoders in the JDK, with things hidden in them. */
object TestImages {
    private val random = Random(7)

    fun address(): String {
        val key = random.nextBytes(32)
        val hash = MessageDigest.getInstance("SHA3-256").digest(".onion checksum".toByteArray() + key + 3)
        val bits = (key + hash[0] + hash[1] + 3).joinToString("") { (it.toInt() and 0xFF).toString(2).padStart(8, '0') }
        return bits.chunked(5).joinToString("") { "abcdefghijklmnopqrstuvwxyz234567"[it.toInt(2)].toString() } + ".onion"
    }

    /** Noise, so that the compressed part is long and random like in a photo. */
    fun image(format: String, size: Int = 300): ByteArray {
        val image = BufferedImage(size, size, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until size) for (x in 0 until size) image.setRGB(x, y, (x * 255 / size shl 16) or (y * 255 / size shl 8) or random.nextInt(256))
        return ByteArrayOutputStream().also { ImageIO.write(image, format, it) }.toByteArray()
    }

    fun jpegWith(marker: Int, payload: ByteArray, base: ByteArray = image("jpg")): ByteArray {
        val length = payload.size + 2
        return base.copyOf(2) + byteArrayOf(-1, marker.toByte(), (length shr 8).toByte(), length.toByte()) + payload + base.copyOfRange(2, base.size)
    }

    fun chunk(type: String, payload: ByteArray): ByteArray {
        val body = type.toByteArray() + payload
        val crc = CRC32().apply { update(body) }.value.toInt()
        return int(payload.size) + body + int(crc)
    }

    fun pngWith(vararg chunks: ByteArray, base: ByteArray = image("png")): ByteArray =
        base.copyOf(33) + chunks.fold(ByteArray(0)) { a, b -> a + b } + base.copyOfRange(33, base.size)

    fun deflate(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        val deflater = Deflater().apply { setInput(data); finish() }
        val buffer = ByteArray(8192)
        while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer))
        return out.toByteArray()
    }

    /** Big-endian EXIF with text tags, and a thumbnail that has its own FFD9. */
    fun exif(vararg tags: Pair<Int, ByteArray>, thumbnail: ByteArray? = null): ByteArray {
        val all = tags.sortedBy { it.first }
        val header = "MM".toByteArray() + byteArrayOf(0, 42) + int(8)
        var dataAt = 8 + 2 + all.size * 12 + 4
        var entries = ByteArray(0)
        var data = ByteArray(0)
        for ((tag, value) in all) {
            val type = if (tag >= 0x9C9B) 1 else 2
            entries += short(tag) + short(type) + int(value.size) + if (value.size <= 4) value.copyOf(4) else int(dataAt + data.size)
            if (value.size > 4) data += value
        }
        val ifd = short(all.size) + entries
        if (thumbnail == null) return "Exif\u0000\u0000".toByteArray() + header + ifd + int(0) + data
        val second = dataAt + data.size
        val ifd2 = short(3) + short(0x103) + short(3) + int(1) + short(6) + short(0) +
            short(0x201) + short(4) + int(1) + int(second + 2 + 36 + 4) + short(0x202) + short(4) + int(1) + int(thumbnail.size) + int(0)
        return "Exif\u0000\u0000".toByteArray() + header + ifd + int(second) + data + ifd2 + thumbnail
    }

    private fun short(v: Int) = byteArrayOf((v shr 8).toByte(), v.toByte())
    fun int(v: Int) = byteArrayOf((v shr 24).toByte(), (v shr 16).toByte(), (v shr 8).toByte(), v.toByte())
}
