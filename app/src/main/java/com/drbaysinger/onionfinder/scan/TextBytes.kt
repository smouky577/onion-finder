package com.drbaysinger.onionfinder.scan

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import kotlin.math.ceil
import kotlin.math.ln

enum class TextEncoding(val title: String) { UTF8("ASCII/UTF-8"), UTF16LE("UTF-16 LE"), UTF16BE("UTF-16 BE") }

/** [own] is true when the text did not have to be cut out of binary data. */
class TextRun(val text: String, val offset: Int, val encoding: TextEncoding, val own: Boolean)

object TextBytes {
    const val MIN_LENGTH = 6
    private const val MAX_WIDE = 2000

    /** Longer texts are searched in parts, so that a 50 MB text file does not fill the memory. */
    private const val MAX_RUN = 4_000_000

    /** Bytes that can be part of a readable text. */
    private val kinds = BooleanArray(256) { isPlain(it) || it in 0x80..0xBF || it in 0xC2..0xF4 }

    private fun isPlain(b: Int) = b in 0x20..0x7E || b == 9 || b == 10 || b == 13

    private fun isReadable(code: Int) = when {
        code < 0x80 -> isPlain(code)
        code < 0xA0 -> false
        else -> Character.isLetterOrDigit(code) || code in 0x2010..0x2044 || code in 0xA0..0xBF || code == 0x20AC || code == 0x2116 || Character.getType(code) == Character.OTHER_SYMBOL.toInt()
    }

    /** The whole array as text, or null when it is not text. */
    fun decode(bytes: ByteArray): String? {
        var size = bytes.size
        while (size > 0 && bytes[size - 1].toInt() == 0) size--
        if (size == 0) return null
        fun strict(charset: Charset, from: Int, end: Int): String? = try {
            charset.newDecoder().decode(ByteBuffer.wrap(bytes, from, end - from)).toString()
                .takeIf { text -> text.isNotEmpty() && text.codePoints().allMatch(::isReadable) }
        } catch (_: CharacterCodingException) {
            null
        }
        fun at(i: Int) = if (i < size) bytes[i].toInt() and 0xFF else -1
        val even = (size + 1) / 2 * 2
        return when {
            at(0) == 0xEF && at(1) == 0xBB && at(2) == 0xBF -> strict(Charsets.UTF_8, 3, size)
            at(0) == 0xFF && at(1) == 0xFE && even <= bytes.size -> strict(Charsets.UTF_16LE, 2, even)
            at(0) == 0xFE && at(1) == 0xFF && even <= bytes.size -> strict(Charsets.UTF_16BE, 2, even)
            else -> strict(Charsets.UTF_8, 0, size) ?: if (even > bytes.size || size < 4) null else sequenceOf(Charsets.UTF_16LE, Charsets.UTF_16BE)
                .mapNotNull { strict(it, 0, even) }.firstOrNull { text -> text.all { isWide(it.code) } }
        }
    }

    /** UTF-16 without a mark is accepted only for Latin and Cyrillic: any two bytes make some Chinese character. */
    private fun isWide(code: Int) = isPlain(code) || code in 0xC0..0xFF || code in 0x400..0x45F || code in 0x2010..0x2030 || code == 0x2116

    /**
     * How long a run of readable bytes must be, so that random data of this size gives less than one by chance.
     * Without this every photo would "contain" thousands of short texts.
     */
    private fun significantLength(size: Int) = maxOf(MIN_LENGTH, ceil(ln(1.3 * size) / ln(1 / 0.40)).toInt())

    /** The readable beginning of [bytes], when it is most of them: other bytes were taken by mistake after the end of the text. */
    fun decodeBeginning(bytes: ByteArray): String? {
        var size = 0
        while (size < bytes.size && kinds[bytes[size].toInt() and 0xFF]) size++
        if (size < 16 || size < bytes.size * 0.7) return null
        for (cut in 0..3) decode(bytes.copyOf(size - cut))?.let { return it }
        return null
    }

    fun find(data: ByteArray, start: Int, end: Int, tick: (Int) -> Unit, onRun: (TextRun) -> Unit) {
        var plain = 0
        for (i in start until end) if (isPlain(data[i].toInt())) plain++ else if (isUtf8Letter(data, i, end)) plain += 2
        val own = plain >= (end - start) * 0.6
        val minimum = if (own) MIN_LENGTH else significantLength(end - start)

        val text = StringBuilder()
        var runStart = start
        var pos = start
        fun flush() {
            if (text.length >= minimum) onRun(TextRun(text.toString(), runStart, TextEncoding.UTF8, own))
            text.setLength(0)
        }
        var nextTick = start
        while (pos < end) {
            if (pos >= nextTick) { tick(pos); nextTick = pos + 0x10000 }
            if (text.isEmpty()) {
                // A run needs [minimum] good bytes, so look at the last of them first and jump over what cannot be a run.
                var last = pos + minimum - 1
                if (last >= end) break
                while (last >= pos && kinds[data[last].toInt() and 0xFF]) last--
                if (last >= pos) { pos = last + 1; continue }
            }
            val b = data[pos].toInt()
            var code = b
            var length = 1
            if (b < 0) {
                length = when (b and 0xFF) { in 0xC2..0xDF -> 2; in 0xE0..0xEF -> 3; in 0xF0..0xF4 -> 4; else -> 0 }
                if (length == 0 || pos + length > end || (1 until length).any { data[pos + it].toInt() and 0xC0 != 0x80 }) length = 0
                else code = (1 until length).fold(b and (0x7F shr length)) { sum, i -> (sum shl 6) or (data[pos + i].toInt() and 0x3F) }
            }
            if (length > 0 && isReadable(code)) {
                if (text.isEmpty()) runStart = pos
                text.appendCodePoint(code)
                pos += length
                if (text.length >= MAX_RUN) flush()
            } else {
                flush()
                pos++
            }
        }
        flush()
        val wide = mutableListOf<TextRun>()
        findWide(data, start, end, TextEncoding.UTF16LE, tick, wide::add)
        findWide(data, start, end, TextEncoding.UTF16BE, tick, wide::add)
        // The same bytes can be read in both orders, one byte apart. The longest reading is the right one.
        val kept = mutableListOf<TextRun>()
        for (run in wide.sortedByDescending { it.text.length - 2 * alphabetChanges(it.text) }.take(MAX_WIDE)) {
            if (kept.none { run.offset < it.offset + 2 * it.text.length && it.offset < run.offset + 2 * run.text.length }) kept += run
        }
        kept.sortedBy { it.offset }.forEach(onRun)
    }

    /** Latin next to Cyrillic inside a word: a sign that the bytes are read in the wrong order. */
    private fun alphabetChanges(text: String) = text.zipWithNext().count { (a, b) -> a.isLetter() && b.isLetter() && (a.code >= 0x400) != (b.code >= 0x400) }

    private fun isUtf8Letter(data: ByteArray, at: Int, end: Int) =
        data[at].toInt() and 0xFF in 0xC3..0xD4 && at + 1 < end && data[at + 1].toInt() and 0xC0 == 0x80

    private fun findWide(data: ByteArray, start: Int, end: Int, encoding: TextEncoding, tick: (Int) -> Unit, onRun: (TextRun) -> Unit) {
        val text = StringBuilder()
        for (shift in 0..1) {
            var pos = start + shift
            var nextTick = pos
            val high = if (encoding == TextEncoding.UTF16LE) 1 else 0
            while (true) {
                if (pos >= nextTick) { tick(minOf(pos, end)); nextTick = pos + 0x10000 }
                if (text.isEmpty()) {
                    var last = pos + 2 * (MIN_LENGTH - 1)
                    if (last + 1 >= end) break
                    while (last >= pos && data[last + high].toInt().let { it == 0 || it == 4 || it == 0x20 || it == 0x21 }) last -= 2
                    if (last >= pos) { pos = last + 2; continue }
                }
                val code = if (pos + 1 >= end) -1 else {
                    val a = data[pos].toInt() and 0xFF
                    val b = data[pos + 1].toInt() and 0xFF
                    if (encoding == TextEncoding.UTF16LE) (b shl 8) or a else (a shl 8) or b
                }
                if (code >= 0 && isWide(code)) text.append(code.toChar())
                else {
                    var from = pos - 2 * text.length
                    // The last letter of an ordinary text before it, together with the zero after that text.
                    if (encoding == TextEncoding.UTF16LE && from - 2 >= start && isPlain(data[from - 1].toInt()) && isPlain(data[from - 2].toInt()) && text.isNotEmpty()) {
                        text.deleteCharAt(0)
                        from += 2
                    }
                    if (text.length >= MIN_LENGTH) onRun(TextRun(text.toString(), from, encoding, false))
                    text.setLength(0)
                }
                if (code < 0) break
                pos += 2
            }
        }
    }
}
