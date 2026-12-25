package com.drbaysinger.onionfinder.scan

import java.util.zip.DataFormatException
import java.util.zip.Inflater

/** The lowest bit of every channel, one bit per pixel, row after row. 50 megapixels take about 6 MB per channel. */
class BitPlanes(val width: Int, val height: Int, val channels: List<Char>) {
    val planes = List(channels.size) { ByteArray(((width.toLong() * height + 7) / 8).toInt()) }

    fun set(channel: Int, x: Int, y: Int) {
        val at = y.toLong() * width + x
        val plane = planes[channel]
        val index = (at shr 3).toInt()
        plane[index] = (plane[index].toInt() or (0x80 shr (at and 7).toInt())).toByte()
    }

    /** The bits of the [selected] channels as bytes, first bit highest. */
    fun stream(selected: List<Int>, byColumns: Boolean, tick: () -> Unit): ByteArray {
        if (selected.size == 1 && !byColumns) return planes[selected[0]]
        val out = ByteArray((width.toLong() * height * selected.size / 8).toInt())
        val sources = Array(selected.size) { planes[selected[it]] }
        var value = 0
        var bits = 0
        var index = 0
        fun put(at: Long) {
            val byte = (at shr 3).toInt()
            val shift = 7 - (at and 7).toInt()
            for (source in sources) {
                value = (value shl 1) or ((source[byte].toInt() shr shift) and 1)
                if (++bits == 8) { out[index++] = value.toByte(); bits = 0; value = 0 }
            }
        }
        if (byColumns) for (x in 0 until width) { if (x and 63 == 0) tick(); for (y in 0 until height) put(y.toLong() * width + x) }
        else for (y in 0 until height) { if (y and 63 == 0) tick(); for (x in 0 until width) put(y.toLong() * width + x) }
        return out
    }

    companion object {
        /** More would not fit in memory. */
        const val MAX_PIXELS = 100_000_000L

        fun isAllowed(width: Int, height: Int) = width > 0 && height > 0 && width.toLong() * height <= MAX_PIXELS
    }
}

/**
 * Exact pixels of PNG and BMP. The Android decoder may change them (transparency, colour profiles), and then the hidden bits are lost.
 * Gray images have the channel Y, images with a palette have P: the number of the colour.
 */
object ExactPixels {
    private fun byteAt(data: ByteArray, at: Int) = data[at].toInt() and 0xFF
    private fun bigInt(data: ByteArray, at: Int) = (0 until 4).fold(0) { sum, i -> (sum shl 8) or byteAt(data, at + i) }

    /** Null when the image is damaged, too big or of an unknown kind. A cut image gives what is left of it. */
    fun readPng(data: ByteArray, tick: () -> Unit): BitPlanes? {
        if (data.size < 33 || bigInt(data, 12) != 0x49484452) return null
        val width = bigInt(data, 16)
        val height = bigInt(data, 20)
        val depth = byteAt(data, 24)
        val channels = when (byteAt(data, 25)) {
            0 -> listOf('Y')
            2 -> listOf('R', 'G', 'B')
            3 -> listOf('P')
            4 -> listOf('Y', 'A')
            6 -> listOf('R', 'G', 'B', 'A')
            else -> return null
        }
        if (depth !in intArrayOf(1, 2, 4, 8, 16) || depth < 8 && channels.size > 1 || !BitPlanes.isAllowed(width, height)) return null
        // Deflate packs at most about 1000 times, so a tiny file cannot really hold a huge image.
        if (width.toLong() * height * channels.size * depth / 8 > data.size * 1100L) return null
        val passes = if (byteAt(data, 28) == 0) listOf(intArrayOf(0, 0, 1, 1)) else adam7

        val planes = BitPlanes(width, height, channels)
        val inflater = Inflater()
        try {
            val input = PackedInput(data, inflater)
            val pixelBytes = maxOf(1, channels.size * depth / 8)
            for ((x0, y0, dx, dy) in passes) {
                val columns = (width - x0 + dx - 1) / dx
                val rows = (height - y0 + dy - 1) / dy
                if (columns <= 0 || rows <= 0) continue
                val rowBytes = ((columns.toLong() * channels.size * depth + 7) / 8).toInt()
                var row = ByteArray(rowBytes)
                var previous = ByteArray(rowBytes)
                val filter = ByteArray(1)
                for (r in 0 until rows) {
                    if (r and 63 == 0) tick()
                    if (!input.read(filter) || !input.read(row)) return planes
                    unfilter(filter[0].toInt(), row, previous, pixelBytes)
                    val y = y0 + r * dy
                    if (depth >= 8) {
                        val step = depth / 8
                        var at = step - 1
                        for (c in 0 until columns) for (channel in channels.indices) {
                            if (row[at].toInt() and 1 != 0) planes.set(channel, x0 + c * dx, y)
                            at += step
                        }
                    } else for (c in 0 until columns) {
                        val bit = (c + 1) * depth - 1
                        if ((row[bit shr 3].toInt() shr (7 - (bit and 7))) and 1 != 0) planes.set(0, x0 + c * dx, y)
                    }
                    val swap = previous; previous = row; row = swap
                }
            }
            return planes
        } catch (_: DataFormatException) {
            return planes
        } finally {
            inflater.end()
        }
    }

    private val adam7 = listOf(
        intArrayOf(0, 0, 8, 8), intArrayOf(4, 0, 8, 8), intArrayOf(0, 4, 4, 8), intArrayOf(2, 0, 4, 4),
        intArrayOf(0, 2, 2, 4), intArrayOf(1, 0, 2, 2), intArrayOf(0, 1, 1, 2),
    )

    private class PackedInput(private val data: ByteArray, private val inflater: Inflater) {
        private var pos = 8

        /** Fills [into] completely, or returns false at the end of the data. */
        fun read(into: ByteArray): Boolean {
            var done = 0
            while (done < into.size) {
                val count = inflater.inflate(into, done, into.size - done)
                done += count
                if (count == 0) {
                    if (inflater.finished() || inflater.needsDictionary() || !nextChunk()) return false
                }
            }
            return true
        }

        private fun nextChunk(): Boolean {
            while (pos + 12 <= data.size) {
                val length = bigInt(data, pos)
                if (length < 0) return false
                val start = pos + 8
                val end = minOf(start.toLong() + length, data.size.toLong()).toInt()
                val isData = bigInt(data, pos + 4) == 0x49444154
                pos = if (end.toLong() + 4 > data.size) data.size else end + 4
                if (isData && end > start) { inflater.setInput(data, start, end - start); return true }
            }
            return false
        }
    }

    private fun unfilter(filter: Int, row: ByteArray, previous: ByteArray, pixel: Int) {
        when (filter) {
            1 -> for (i in pixel until row.size) row[i] = (row[i] + row[i - pixel]).toByte()
            2 -> for (i in row.indices) row[i] = (row[i] + previous[i]).toByte()
            3 -> for (i in row.indices) {
                val left = if (i >= pixel) byteAt(row, i - pixel) else 0
                row[i] = (row[i] + (left + byteAt(previous, i)) / 2).toByte()
            }
            4 -> for (i in row.indices) {
                val a = if (i >= pixel) byteAt(row, i - pixel) else 0
                val b = byteAt(previous, i)
                val c = if (i >= pixel) byteAt(previous, i - pixel) else 0
                val pa = Math.abs(b - c)
                val pb = Math.abs(a - c)
                val pc = Math.abs(a + b - 2 * c)
                row[i] = (row[i] + if (pa <= pb && pa <= pc) a else if (pb <= pc) b else c).toByte()
            }
        }
    }

    /** Uncompressed BMP with 24 or 32 bits. The rows are read from the top of the image, as it is seen. */
    fun readBmp(data: ByteArray, tick: () -> Unit): BitPlanes? {
        fun int(at: Int) = (3 downTo 0).fold(0) { sum, i -> (sum shl 8) or byteAt(data, at + i) }
        if (data.size < 54 || int(14) < 40) return null
        val width = int(18)
        val signedHeight = int(22)
        val height = if (signedHeight < 0) -signedHeight else signedHeight
        val depth = int(28) and 0xFFFF
        val compression = int(30)
        if (!BitPlanes.isAllowed(width, height) || !(depth == 24 && compression == 0 || depth == 32 && (compression == 0 || compression == 3))) return null
        val start = int(10)
        val rowBytes = (width.toLong() * depth / 8 + 3) / 4 * 4
        if (start < 54 || start + rowBytes * height > data.size) return null
        val planes = BitPlanes(width, height, if (depth == 32) listOf('R', 'G', 'B', 'A') else listOf('R', 'G', 'B'))
        for (y in 0 until height) {
            if (y and 63 == 0) tick()
            var at = (start + rowBytes * if (signedHeight < 0) y else height - 1 - y).toInt()
            for (x in 0 until width) {
                if (data[at].toInt() and 1 != 0) planes.set(2, x, y)
                if (data[at + 1].toInt() and 1 != 0) planes.set(1, x, y)
                if (data[at + 2].toInt() and 1 != 0) planes.set(0, x, y)
                if (depth == 32 && data[at + 3].toInt() and 1 != 0) planes.set(3, x, y)
                at += depth / 8
            }
        }
        return planes
    }

    fun isLosslessWebp(data: ByteArray): Boolean {
        var pos = 12
        while (pos + 8 <= data.size) {
            when (String(data, pos, 4, Charsets.ISO_8859_1)) { "VP8L" -> return true; "VP8 ", "ANIM" -> return false }
            val length = (3 downTo 0).fold(0L) { sum, i -> (sum shl 8) or byteAt(data, pos + 4 + i).toLong() }
            if (pos + 8 + length + 1 >= data.size) return false
            pos = (pos + 8 + length + (length and 1)).toInt()
        }
        return false
    }
}
