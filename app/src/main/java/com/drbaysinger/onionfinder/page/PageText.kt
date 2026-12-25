package com.drbaysinger.onionfinder.page

import com.drbaysinger.onionfinder.scan.FileType
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset

object PageText {
    private val charsetName = Regex("charset\\s*=\\s*[\"']?\\s*([A-Za-z0-9_:.-]+)", RegexOption.IGNORE_CASE)
    private val htmlMark = Regex("<!doctype html|<html[\\s>]|<head[\\s>]|<body[\\s>]", RegexOption.IGNORE_CASE)

    /** The whole file as text with nothing changed or cut, or null when it is not a text. */
    fun decode(data: ByteArray, contentType: String = ""): String? {
        if (data.isEmpty() || FileType.detect(data) != null) return null
        fun at(i: Int) = if (i < data.size) data[i].toInt() and 0xFF else -1
        val text = when {
            at(0) == 0xEF && at(1) == 0xBB && at(2) == 0xBF -> String(data, 3, data.size - 3, Charsets.UTF_8)
            at(0) == 0xFF && at(1) == 0xFE -> String(data, 2, data.size - 2, Charsets.UTF_16LE)
            at(0) == 0xFE && at(1) == 0xFF -> String(data, 2, data.size - 2, Charsets.UTF_16BE)
            else -> {
                val head = String(data, 0, minOf(data.size, 2048), Charsets.ISO_8859_1)
                val named = charset(contentType) ?: if (htmlMark.containsMatchIn(head) || "<meta" in head.lowercase()) charset(head) else null
                // Old Bulgarian pages without a name of the encoding are in windows-1251.
                named?.let { String(data, it) } ?: strictUtf8(data) ?: String(data, Charset.forName("windows-1251"))
            }
        }
        val strange = text.count { it < ' ' && it != '\t' && it != '\n' && it != '\r' && it != '\u000C' }
        return text.takeIf { strange * 50L <= text.length }
    }

    fun isHtml(text: String, contentType: String = ""): Boolean {
        val type = contentType.lowercase()
        return "html" in type || "xml" in type || text.trimStart().startsWith("<") || htmlMark.containsMatchIn(text)
    }

    private fun charset(text: String): Charset? = charsetName.find(text)?.let {
        try { Charset.forName(it.groupValues[1]) } catch (_: IllegalArgumentException) { null }
    }

    private fun strictUtf8(data: ByteArray): String? =
        try { Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data)).toString() } catch (_: CharacterCodingException) { null }
}
