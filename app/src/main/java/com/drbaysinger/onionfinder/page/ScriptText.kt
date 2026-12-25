package com.drbaysinger.onionfinder.page

/** The texts and the comments in JavaScript and CSS. Nothing is run. */
object ScriptText {
    private const val MAX_LENGTH = 100_000
    private val escape = Regex("\\\\(?:u\\{([0-9a-fA-F]{1,6})\\}|u([0-9a-fA-F]{4})|x([0-9a-fA-F]{2}))")

    fun find(code: String, text: (String) -> Unit, comment: (String) -> Unit) {
        var i = 0
        while (i < code.length) {
            val c = code[i]
            if (c == '"' || c == '\'' || c == '`') {
                val end = closing(code, i)
                if (end > 0) { text(unescape(code.substring(i + 1, end))); i = end + 1; continue }
            } else if (c == '/' && i + 1 < code.length) {
                // "://" is a link, not a comment.
                val line = code[i + 1] == '/' && (i == 0 || code[i - 1] != ':')
                if (line || code[i + 1] == '*') {
                    val end = code.indexOf(if (line) "\n" else "*/", i + 2).let { if (it < 0) code.length else it }
                    comment(code.substring(i + 2, end))
                    // A quote may be inside a regular expression that only looks like a comment, so a line is not jumped over.
                    i = if (line) i + 2 else end + 2
                    continue
                }
            }
            i++
        }
    }

    private fun closing(code: String, start: Int): Int {
        var i = start + 1
        while (i < code.length && i - start < MAX_LENGTH) {
            when (code[i]) {
                code[start] -> return i
                '\\' -> i++
                '\n' -> if (code[start] != '`') return -1
            }
            i++
        }
        return -1
    }

    private fun unescape(text: String) = if ('\\' !in text) text else escape.replace(text) { match ->
        val code = match.groupValues.drop(1).first { it.isNotEmpty() }.toInt(16)
        if (Character.isValidCodePoint(code)) String(Character.toChars(code)) else ""
    }
}
