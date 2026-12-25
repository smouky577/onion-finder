package com.drbaysinger.onionfinder.scan

import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO

/** Does on the computer what the Android decoder does on the phone. */
object JdkReader : PictureReader {
    override fun picture(data: ByteArray, maxPixels: Int): Picture? {
        val image = try { ImageIO.read(ByteArrayInputStream(data)) } catch (_: Exception) { null } ?: return null
        var step = 1
        while (image.width / step * (image.height / step) > maxPixels) step++
        val w = image.width / step
        val h = image.height / step
        return Picture(w, h, IntArray(w * h) { image.getRGB(it % w * step, it / w * step) })
    }

    override fun webpPlanes(data: ByteArray, tick: () -> Unit): BitPlanes? = null

    fun write(image: BufferedImage, format: String): ByteArray =
        java.io.ByteArrayOutputStream().also { check(ImageIO.write(image, format, it)) }.toByteArray()
}
