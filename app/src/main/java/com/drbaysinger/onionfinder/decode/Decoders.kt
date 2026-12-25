package com.drbaysinger.onionfinder.decode

import java.util.Base64

sealed interface Step {
    data object Base64 : Step
    data object Base32 : Step
    data object Hex : Step
    data object Binary : Step
    data class Whitespace(val spaceIsOne: Boolean) : Step
    /** [shift] is how many letters forward the hidden text was moved. */
    data class Caesar(val shift: Int) : Step
    data object Reverse : Step
}

object Decoders {
    private const val BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    fun caesar(text: String, shift: Int): String {
        val chars = text.toCharArray()
        for (i in chars.indices) {
            val c = chars[i]
            if (c in 'a'..'z') chars[i] = 'a' + (c - 'a' + 26 - shift) % 26
            else if (c in 'A'..'Z') chars[i] = 'A' + (c - 'A' + 26 - shift) % 26
        }
        return String(chars)
    }

    fun reverse(text: String): String = StringBuilder(text).reverse().toString()

    /** Everything in [text] that can be bytes written as text. */
    fun toBytes(text: String, found: (Step, ByteArray) -> Unit) {
        candidates(text, 8) { isBase64(it) || it == '=' }.forEach { token -> base64(token)?.let { found(Step.Base64, it) } }
        candidates(text, 10) { isBase32(it) || it == '=' }.forEach { token -> base32(token)?.let { found(Step.Base32, it) } }
        hexGroups(text).forEach { found(Step.Hex, it) }
        bitGroups(text).forEach { found(Step.Binary, it) }
        whitespace(text).forEach { bits ->
            for (spaceIsOne in listOf(true, false)) {
                found(Step.Whitespace(spaceIsOne), packBits(bits) { (bits[it] == ' ') == spaceIsOne })
            }
        }
    }

    private fun isBase64(c: Char) = c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '+' || c == '/' || c == '-' || c == '_'
    private fun isBase32(c: Char) = c in 'a'..'z' || c in 'A'..'Z' || c in '2'..'7'

    /** Single tokens, and neighbouring lines that contain nothing else (long codes are often split into lines). */
    private fun candidates(text: String, minimum: Int, allowed: (Char) -> Boolean): Set<String> {
        val result = LinkedHashSet<String>()
        var start = -1
        for (i in 0..text.length) {
            val inside = i < text.length && allowed(text[i])
            if (inside && start < 0) start = i
            if (!inside && start >= 0) {
                if (i - start >= minimum) result += text.substring(start, i)
                start = -1
            }
        }
        if ('\n' in text || '\r' in text) {
            val joined = StringBuilder()
            var lines = 0
            for (line in text.lineSequence() + "") {
                val clean = line.trim()
                if (clean.length >= 4 && clean.all(allowed)) { joined.append(clean); lines++ }
                else {
                    if (lines > 1) result += joined.toString()
                    joined.setLength(0)
                    lines = 0
                }
            }
        }
        return result
    }

    /** "=" stands only at the end; what follows it does not belong to the code. */
    private fun untilPadding(token: String) = token.trimStart('=').substringBefore('=')

    private fun base64(token: String): ByteArray? {
        val clean = untilPadding(token).replace('-', '+').replace('_', '/')
        if (clean.length < 8 || clean.length % 4 == 1) return null
        return try { Base64.getDecoder().decode(clean) } catch (_: IllegalArgumentException) { null }
    }

    private fun base32(token: String): ByteArray? {
        val clean = untilPadding(token)
        if (clean.length % 8 !in intArrayOf(0, 2, 4, 5, 7)) return null
        // Mixed case is not base32.
        if (clean.any { it in 'a'..'z' } && clean.any { it in 'A'..'Z' }) return null
        val out = ByteArray(clean.length * 5 / 8)
        var buffer = 0
        var bits = 0
        var index = 0
        for (c in clean) {
            buffer = ((buffer shl 5) or BASE32.indexOf(c.uppercaseChar())) and 0xFFF
            bits += 5
            if (bits >= 8) { bits -= 8; out[index++] = (buffer shr bits).toByte() }
        }
        return out
    }

    private fun hexDigit(c: Char) = Character.digit(c, 16).let { if (c.code > 127) -1 else it }
    private fun isSeparator(c: Char) = c == ' ' || c == ':' || c == ',' || c == '-' || c == ';' || c == '\n' || c == '\r' || c == '\t'

    /** "48656c6c6f", "48 65 6c", "48:65:6c", "0x48, 0x65", "\x48\x65". */
    private fun hexGroups(text: String): List<ByteArray> {
        val result = mutableListOf<ByteArray>()
        val bytes = java.io.ByteArrayOutputStream()
        fun flush() { if (bytes.size() >= 6) result += bytes.toByteArray(); bytes.reset() }
        var i = 0
        while (i < text.length) {
            var at = i
            if (at + 1 < text.length && (text[at] == '0' || text[at] == '\\') && (text[at + 1] == 'x' || text[at + 1] == 'X')) at += 2
            var digits = at
            while (digits < text.length && hexDigit(text[digits]) >= 0) digits++
            val count = digits - at
            val glued = at == i && i > 0 && text[i - 1].isLetterOrDigit() || digits < text.length && text[digits].isLetterOrDigit()
            if (count < 2 || count % 2 != 0 || glued) {
                flush()
                i = maxOf(digits, i + 1)
                continue
            }
            for (j in at until digits step 2) bytes.write(hexDigit(text[j]) * 16 + hexDigit(text[j + 1]))
            i = digits
            var gap = 0
            while (i < text.length && isSeparator(text[i]) && gap < 3) { i++; gap++ }
            if (i < text.length && isSeparator(text[i])) flush()
        }
        flush()
        return result
    }

    private fun bitGroups(text: String): List<ByteArray> {
        val result = mutableListOf<ByteArray>()
        val bits = StringBuilder()
        fun flush() {
            if (bits.length >= 48 && bits.length % 8 == 0) result += packBits(bits) { bits[it] == '1' }
            bits.setLength(0)
        }
        for (c in text) if (c == '0' || c == '1') bits.append(c) else if (!isSeparator(c)) flush()
        flush()
        return result
    }

    /** Long mixed runs of spaces and tabs, and the ends of all lines together. */
    private fun whitespace(text: String): Set<String> {
        if ('\t' !in text) return emptySet()
        val result = LinkedHashSet<String>()
        fun add(bits: CharSequence) {
            if (bits.length >= 48 && bits.contains(' ') && bits.contains('\t')) {
                val extra = bits.length % 8
                result += bits.substring(0, bits.length - extra)
                // An ordinary space may stand before the hidden ones.
                if (extra != 0) result += bits.substring(extra)
            }
        }
        val run = StringBuilder()
        for (c in text) when (c) {
            ' ', '\t' -> run.append(c)
            '\n', '\r' -> Unit
            else -> { add(run); run.setLength(0) }
        }
        add(run)
        val ends = StringBuilder()
        for (line in text.lineSequence()) ends.append(line, line.trimEnd(' ', '\t').length, line.length)
        add(ends)
        return result
    }

    /**
     * All spaces and tabs of a file as bits: together, or only the ones at the ends of the lines.
     * Ordinary spaces may stand before the hidden ones, so every start inside the first byte is tried.
     */
    fun whitespaceBits(text: String, onlyEnds: Boolean, found: (Step, ByteArray) -> Unit) {
        val bits = StringBuilder()
        if (onlyEnds) for (line in text.lineSequence()) bits.append(line, line.trimEnd(' ', '\t').length, line.length)
        else for (c in text) if (c == ' ' || c == '\t') bits.append(c)
        if (bits.length < 48 || '\t' !in bits || ' ' !in bits) return
        for (skip in 0..7) for (spaceIsOne in listOf(true, false)) {
            found(Step.Whitespace(spaceIsOne), packBits(bits.subSequence(skip, bits.length)) { (bits[skip + it] == ' ') == spaceIsOne })
        }
    }

    private inline fun packBits(bits: CharSequence, isOne: (Int) -> Boolean): ByteArray {
        val out = ByteArray(bits.length / 8)
        for (i in 0 until out.size * 8) if (isOne(i)) out[i / 8] = (out[i / 8].toInt() or (0x80 shr (i % 8))).toByte()
        return out
    }
}
