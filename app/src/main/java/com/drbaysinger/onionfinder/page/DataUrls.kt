package com.drbaysinger.onionfinder.page

import java.io.ByteArrayOutputStream
import java.util.Base64

class DataUrl(val mime: String, val data: ByteArray)

/** Files written inside the page itself: "data:image/png;base64,...". */
object DataUrls {
    private val header = Regex("data:([a-z0-9.+-]+/[a-z0-9.+*-]+)?((?:;[a-z0-9_.-]+(?:=[^;,\\s\"'<>]*)?)*),", RegexOption.IGNORE_CASE).toPattern()

    /** Gives every address to [found] and returns the text without their contents. */
    fun extract(text: String, found: (DataUrl) -> Unit): String {
        var at = text.indexOf("data:", ignoreCase = true)
        if (at < 0) return text
        val rest = StringBuilder()
        var copied = 0
        val matcher = header.matcher(text)
        while (at >= 0) {
            var next = at + 5
            matcher.region(at, minOf(text.length, at + 300))
            if (matcher.lookingAt() && (matcher.group(1) != null || matcher.group(2)!!.isNotEmpty())) {
                val start = matcher.end()
                val quote = text.getOrNull(at - 1)?.takeIf { it == '"' || it == '\'' || it == '`' }
                val end = if (quote != null) text.indexOf(quote, start).let { if (it < 0) text.length else it }
                else (start until text.length).firstOrNull { text[it].isWhitespace() || text[it] in "\"'`)<>" } ?: text.length
                val payload = percent(text.substring(start, end))
                val bytes = if (matcher.group(2)!!.endsWith(";base64", true)) base64(payload) else payload
                if (bytes != null && bytes.isNotEmpty()) {
                    found(DataUrl(matcher.group(1).orEmpty().lowercase(), bytes))
                    rest.append(text, copied, start)
                    copied = end
                }
                next = end
            }
            at = text.indexOf("data:", next, ignoreCase = true)
        }
        return rest.append(text, copied, text.length).toString()
    }

    private fun base64(payload: ByteArray): ByteArray? {
        val clean = String(payload, Charsets.ISO_8859_1).filterNot { it.isWhitespace() }.trimEnd('=').replace('-', '+').replace('_', '/')
        return try { Base64.getDecoder().decode(clean) } catch (_: IllegalArgumentException) { null }
    }

    private fun percent(text: String): ByteArray {
        val bytes = text.toByteArray()
        val out = ByteArrayOutputStream(bytes.size)
        var i = 0
        while (i < bytes.size) {
            val high = if (bytes[i].toInt() == '%'.code && i + 2 < bytes.size) Character.digit(bytes[i + 1].toInt().toChar(), 16) else -1
            val low = if (high >= 0) Character.digit(bytes[i + 2].toInt().toChar(), 16) else -1
            if (low >= 0) { out.write(high * 16 + low); i += 3 } else out.write(bytes[i++].toInt())
        }
        return out.toByteArray()
    }
}
