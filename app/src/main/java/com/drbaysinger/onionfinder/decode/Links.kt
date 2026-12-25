package com.drbaysinger.onionfinder.decode

import com.drbaysinger.onionfinder.onion.OnionAddress
import com.drbaysinger.onionfinder.onion.OnionCheck

class FoundAddress(val text: String, val address: String, val check: OnionCheck, val start: Int, val end: Int)
class FoundLink(val text: String, val technical: Boolean, val start: Int, val end: Int)

object Links {
    private const val SUFFIX = ".onion"

    /** Hosts that programs write into images by themselves. */
    private val technicalHosts = listOf(
        "ns.adobe.com", "www.adobe.com", "w3.org", "purl.org", "iptc.org", "ns.google.com", "ns.apple.com", "ns.microsoft.com", "cipa.jp",
        "iec.ch", "color.org", "gimp.org", "ns.useplus.org", "useplus.org", "xmp.gettyimages.com", "ns.camerabits.com", "ns.xinet.com",
        "imagemagick.org", "www.inkscape.org", "sodipodi.sourceforge.net", "creativecommons.org/ns", "exiftool.org", "libpng.org",
        "darktable.sf.net", "digikam.org", "acdsee.com", "ns.nikon.com", "matplotlib.org", "c2pa.org", "cv.iptc.org", "schemas.microsoft.com",
    )

    fun addresses(text: String): List<FoundAddress> {
        val result = mutableListOf<FoundAddress>()
        var from = 0
        while (true) {
            val dot = text.indexOf(SUFFIX, from, ignoreCase = true)
            if (dot < 0) break
            val end = dot + SUFFIX.length
            from = end
            // ".onions" is not an address, but after a right checksum it is only noise.
            val goesOn = end < text.length && (isAlnum(text[end]) || text[end] == '-')
            var start = dot
            while (start > 0 && dot - start < 300 && isAlnum(text[start - 1])) start--
            if (dot - start < 10) continue
            val label = text.substring(start, dot)
            val result1 = OnionAddress.check(label + SUFFIX)!!
            if (goesOn && OnionAddress.check(label.takeLast(OnionAddress.V3_LENGTH))!!.check != OnionCheck.Valid) continue
            // Other readable bytes may be glued to the front of the address.
            if (result1.check != OnionCheck.Valid && label.length > OnionAddress.V3_LENGTH) {
                val last = label.takeLast(OnionAddress.V3_LENGTH)
                if (OnionAddress.check(last)!!.check == OnionCheck.Valid) {
                    result += FoundAddress(withPath(text, dot - last.length, end), last.lowercase(), OnionCheck.Valid, dot - last.length, end)
                    continue
                }
            }
            val glued = start
            while (start > 0 && dot - start < 300 && (isAlnum(text[start - 1]) || text[start - 1] == '-' || text[start - 1] == '.')) start--
            while (start < glued && !isAlnum(text[start])) start++
            for (scheme in listOf("http://", "https://")) if (start >= scheme.length && text.regionMatches(start - scheme.length, scheme, 0, scheme.length, true)) { start -= scheme.length; break }
            result += FoundAddress(withPath(text, start, end), label.lowercase(), result1.check, start, end)
        }
        // An address without ".onion": only when the checksum is right.
        var start = -1
        for (i in 0..text.length) {
            val inside = i < text.length && isAlnum(text[i])
            if (inside && start < 0) start = i
            if (!inside && start >= 0) {
                if (i - start == OnionAddress.V3_LENGTH && result.none { start < it.end && i > it.start }) {
                    val token = text.substring(start, i)
                    if (OnionAddress.check(token)!!.check == OnionCheck.Valid) result += FoundAddress(token.lowercase() + SUFFIX, token.lowercase(), OnionCheck.Valid, start, i)
                }
                start = -1
            }
        }
        return result
    }

    fun links(text: String): List<FoundLink> {
        val result = mutableListOf<FoundLink>()
        var from = 0
        while (true) {
            val mark = text.indexOf("://", from)
            if (mark < 0) break
            from = mark + 3
            val scheme = listOf("https", "http", "ftp").firstOrNull { mark >= it.length && text.regionMatches(mark - it.length, it, 0, it.length, true) } ?: continue
            add(result, text, mark - scheme.length, mark + 3)
        }
        from = 0
        while (true) {
            val www = text.indexOf("www.", from, ignoreCase = true)
            if (www < 0) break
            from = www + 4
            if (www > 0 && (isAlnum(text[www - 1]) || text[www - 1] == '/' || text[www - 1] == '.')) continue
            add(result, text, www, www)
        }
        return result
    }

    private fun add(result: MutableList<FoundLink>, text: String, start: Int, host: Int) {
        val end = linkEnd(text, host)
        val rest = text.substring(host, end)
        val name = rest.takeWhile { it != '/' && it != '?' && it != '#' }.substringBefore(':').lowercase()
        val parts = name.split('.')
        if (parts.size < 2 || parts.any { it.isEmpty() || it.any { c -> !c.isLetterOrDigit() && c != '-' && c != '_' } }) return
        val numeric = parts.size == 4 && parts.all { p -> p.all { it in '0'..'9' } }
        if (!numeric && (parts.last().length < 2 || parts.last().any { !it.isLetter() && !name.contains("xn--") })) return
        if (parts.last() == "onion") return
        val technical = technicalHosts.any { known ->
            if ('/' in known) rest.lowercase().startsWith(known) else name == known || name.endsWith(".$known")
        }
        result += FoundLink(text.substring(start, end), technical, start, end)
    }

    private fun withPath(text: String, start: Int, end: Int) =
        text.substring(start, if (end < text.length && (text[end] == '/' || text[end] == ':')) linkEnd(text, end) else end)

    private fun linkEnd(text: String, from: Int): Int {
        var end = from
        while (end < text.length && end - from < 2000 && !text[end].isWhitespace() && text[end] !in "\"'<>\\^`{|}“”„«»") end++
        while (end > from && text[end - 1] in ".,;:!)]") end--
        return end
    }

    private fun isAlnum(c: Char) = c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9'
}
