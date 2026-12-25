package com.drbaysinger.onionfinder.scan

import java.io.ByteArrayOutputStream
import java.util.zip.DataFormatException
import java.util.zip.Inflater

enum class RegionKind {
    /** May hold text: segments, chunks, a whole file that is not JPEG or PNG. */
    DATA,

    /** The picture itself, almost random bytes: only clear text, addresses and links count. */
    PICTURE,

    /** Data after the end of the image. */
    TRAILING,

    /** Tables and colour profiles: they contain ordinary text in every image, so only addresses and links count. */
    TECHNICAL,
}

data class Region(val start: Int, val end: Int, val kind: RegionKind, val name: String)

/** A text that has its own field in the file. [technical] fields hold ordinary camera and program data. */
data class MetaValue(val name: String, val text: String, val technical: Boolean = false)

class ImageStructure {
    val regions = mutableListOf<Region>()
    val values = mutableListOf<MetaValue>()
    var damaged = false
    var limited = false

    companion object {
        /** A few KB can unpack to gigabytes. */
        const val MAX_UNPACKED = 10 * 1024 * 1024

        private val ordinaryKeys = setOf("Title", "Author", "Description", "Copyright", "Creation Time", "Software", "Disclaimer", "Warning", "Source", "Comment")

        fun read(data: ByteArray, type: FileType?): ImageStructure = ImageStructure().apply {
            when (type) {
                FileType.JPEG -> readJpeg(data)
                FileType.PNG -> readPng(data)
                FileType.BMP -> readBmp(data)
                else -> regions += Region(0, data.size, RegionKind.DATA, "")
            }
        }
    }

    private fun byteAt(data: ByteArray, at: Int) = data[at].toInt() and 0xFF

    private fun startsWith(data: ByteArray, at: Int, end: Int, text: String) =
        at + text.length <= end && text.indices.all { data[at + it].toInt() == text[it].code }

    /** What could not be understood is still searched for text. */
    private fun giveUp(at: Int, size: Int) {
        damaged = true
        if (at < size) regions += Region(at, size, RegionKind.DATA, "")
    }

    private fun trailing(at: Int, size: Int) {
        if (at < size) regions += Region(at, size, RegionKind.TRAILING, "")
    }

    /** Walks the segments. The thumbnail inside EXIF also ends with FFD9, so searching for the first FFD9 would be wrong. */
    private fun readJpeg(data: ByteArray) {
        var pos = 2
        while (true) {
            if (pos + 1 >= data.size || byteAt(data, pos) != 0xFF) return giveUp(pos, data.size)
            val marker = byteAt(data, pos + 1)
            when (marker) {
                0xFF -> { pos++; continue }
                0xD9 -> return trailing(pos + 2, data.size)
                0x01, in 0xD0..0xD8 -> { pos += 2; continue }
            }
            if (pos + 4 > data.size) return giveUp(pos, data.size)
            val length = (byteAt(data, pos + 2) shl 8) or byteAt(data, pos + 3)
            val start = pos + 4
            val end = pos + 2 + length
            if (length < 2 || end > data.size) return giveUp(pos, data.size)
            readSegment(data, marker, start, end)
            pos = end
            if (marker == 0xDA) {
                while (pos + 1 < data.size && !(byteAt(data, pos) == 0xFF && byteAt(data, pos + 1).let { it != 0 && it != 0xFF && it !in 0xD0..0xD7 })) pos++
                if (pos + 1 >= data.size) pos = data.size // no end: the last byte belongs here too
                regions += Region(end, pos, RegionKind.PICTURE, "")
            }
        }
    }

    private fun readBmp(data: ByteArray) {
        fun int(at: Int) = if (at + 4 > data.size) 0L else (3 downTo 0).fold(0L) { sum, i -> (sum shl 8) or byteAt(data, at + i).toLong() }
        val pixels = int(10)
        val size = int(2).let { if (it == 0L) data.size.toLong() else it } // some programs write 0
        if (pixels < 14 || pixels > data.size || size < pixels) return giveUp(0, data.size)
        if (size > data.size) damaged = true
        val end = minOf(size, data.size.toLong()).toInt()
        regions += Region(0, pixels.toInt(), RegionKind.DATA, "BMP")
        regions += Region(pixels.toInt(), end, RegionKind.PICTURE, "")
        trailing(end, data.size)
    }

    private fun readSegment(data: ByteArray, marker: Int, start: Int, end: Int) {
        val xmp = "http://ns.adobe.com/xap/1.0/\u0000"
        when {
            marker == 0xFE -> values += MetaValue("JPEG COM", decodeText(data, start, end))
            marker == 0xE1 && startsWith(data, start, end, xmp) -> readXmp(String(data, start + xmp.length, end - start - xmp.length))
            marker == 0xE1 && startsWith(data, start, end, "http://ns.adobe.com/xmp/extension/") ->
                regions += Region(start, end, RegionKind.TECHNICAL, "XMP")
            marker == 0xE1 && startsWith(data, start, end, "Exif\u0000") -> regions += Region(start, end, RegionKind.DATA, "EXIF")
            marker == 0xE2 && startsWith(data, start, end, "ICC_PROFILE") -> regions += Region(start, end, RegionKind.TECHNICAL, "ICC")
            marker in 0xE0..0xEF -> regions += Region(start, end, RegionKind.DATA, "JPEG APP${marker - 0xE0}")
            else -> regions += Region(start, end, RegionKind.TECHNICAL, "JPEG")
        }
    }

    private fun readPng(data: ByteArray) {
        var pos = 8
        while (true) {
            if (pos + 12 > data.size) return giveUp(pos, data.size)
            val length = (0 until 4).fold(0L) { sum, i -> (sum shl 8) or byteAt(data, pos + i).toLong() }
            if (length > data.size - pos - 12) return giveUp(pos, data.size)
            val name = String(data, pos + 4, 4, Charsets.ISO_8859_1)
            val start = pos + 8
            val end = start + length.toInt()
            when (name) {
                "IEND" -> {
                    if (end > start) regions += Region(start, end, RegionKind.DATA, "PNG IEND")
                    return trailing(end + 4, data.size)
                }
                "tEXt", "zTXt", "iTXt" -> readPngText(data, name, start, end)
                "PLTE", "iCCP", "gAMA", "cHRM", "sRGB", "IHDR" -> regions += Region(start, end, RegionKind.TECHNICAL, "PNG $name")
                "IDAT", "fdAT" -> regions += Region(start, end, RegionKind.PICTURE, "PNG $name")
                "eXIf" -> regions += Region(start, end, RegionKind.DATA, "EXIF")
                else -> regions += Region(start, end, RegionKind.DATA, "PNG ${if (name.all { it in 'a'..'z' || it in 'A'..'Z' }) name else "?"}")
            }
            pos = end + 4
        }
    }

    private fun readPngText(data: ByteArray, type: String, start: Int, end: Int) {
        fun zero(from: Int): Int = (from until end).firstOrNull { data[it].toInt() == 0 } ?: -1
        val keyEnd = zero(start)
        if (keyEnd < 0) { damaged = true; regions += Region(start, end, RegionKind.DATA, "PNG $type"); return }
        val key = String(data, start, keyEnd - start, Charsets.ISO_8859_1).take(79)
        var from = keyEnd + 1
        var packed = false
        when (type) {
            "zTXt" -> { packed = true; from++ }
            "iTXt" -> {
                packed = from < end && data[from].toInt() == 1
                val language = if (from + 2 <= end) zero(from + 2) else -1
                val translated = if (language >= 0) zero(language + 1) else -1
                if (translated < 0) { damaged = true; regions += Region(start, end, RegionKind.DATA, "PNG $type"); return }
                // The language and the translated key are free text too.
                values += MetaValue("PNG iTXt $key", decodeText(data, from + 2, language))
                values += MetaValue("PNG iTXt $key", decodeText(data, language + 1, translated))
                from = translated + 1
            }
        }
        if (from > end) { damaged = true; return }
        val text = if (packed) unpack(data, from, end)?.let { decodeText(it, 0, it.size) } else decodeText(data, from, end)
        when {
            text == null -> damaged = true
            key == "XML:com.adobe.xmp" -> readXmp(text)
            else -> {
                values += MetaValue("PNG $type $key", text, technical = key in setOf("Software", "Creation Time", "date:create", "date:modify", "date:timestamp"))
                if (key !in ordinaryKeys && !key.startsWith("date:")) values += MetaValue("PNG $type", key, technical = true)
            }
        }
    }

    private fun unpack(data: ByteArray, from: Int, end: Int): ByteArray? {
        val inflater = Inflater()
        try {
            inflater.setInput(data, from, end - from)
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (!inflater.finished()) {
                val count = inflater.inflate(buffer)
                if (count == 0 && !inflater.finished()) { damaged = true; break }
                out.write(buffer, 0, count)
                if (out.size() >= MAX_UNPACKED) { limited = true; break }
            }
            return out.toByteArray()
        } catch (_: DataFormatException) {
            return null
        } finally {
            inflater.end()
        }
    }

    private fun decodeText(data: ByteArray, from: Int, end: Int): String {
        val bytes = data.copyOfRange(from, end)
        val text = TextBytes.decode(bytes) ?: String(bytes, Charsets.ISO_8859_1)
        return text.trim('\u0000')
    }

    /** Not a full XML reader: it takes the comments, the attributes and the text between the tags. */
    fun readXmp(xml: String) {
        val elements = ArrayDeque<String>()
        var pos = 0
        while (pos < xml.length) {
            val open = xml.indexOf('<', pos).let { if (it < 0) xml.length else it }
            val text = xml.substring(pos, open)
            // The empty space at the end is normal padding, but tabs in it are not.
            if (text.isNotBlank() || '\t' in text && ' ' in text) xmpValue(elements.lastOrNull { !it.startsWith("rdf:") }.orEmpty(), text)
            if (open == xml.length) break
            if (xml.startsWith("<!--", open)) {
                val close = xml.indexOf("-->", open + 4).let { if (it < 0) xml.length else it }
                values += MetaValue("XMP <!-- -->", unescape(xml.substring(open + 4, close)))
                pos = close + 3
                continue
            }
            val close = xml.indexOf('>', open).let { if (it < 0) xml.length else it }
            val tag = xml.substring(open + 1, close)
            if (tag.startsWith("/")) elements.removeLastOrNull()
            else if (!tag.startsWith("?") && !tag.startsWith("!")) {
                readAttributes(tag)
                if (!tag.endsWith("/") && elements.size < 100) elements += tag.takeWhile { !it.isWhitespace() }
            }
            pos = close + 1
        }
    }

    private fun readAttributes(tag: String) {
        var pos = 0
        while (true) {
            val equals = tag.indexOf('=', pos)
            if (equals < 0 || equals + 1 >= tag.length) return
            val quote = tag[equals + 1]
            if (quote != '"' && quote != '\'') { pos = equals + 1; continue }
            val close = tag.indexOf(quote, equals + 2)
            if (close < 0) return
            val name = tag.substring(pos, equals).trim().substringAfterLast(' ')
            if (!name.startsWith("xmlns") && !name.startsWith("rdf:")) xmpValue(name, tag.substring(equals + 2, close))
            pos = close + 1
        }
    }

    private fun xmpValue(name: String, text: String) {
        val technical = listOf("xmp:", "xmpMM:", "stEvt:", "stRef:", "crs:", "tiff:", "aux:", "x:", "xmpTPg:", "GCamera:", "Container:", "Item:", "hdrgm:", "xmpG:", "stDim:", "stFnt:")
        values += MetaValue("XMP $name".trim(), unescape(text), technical.any { name.startsWith(it) })
    }

    private fun unescape(text: String) =
        text.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")
}
