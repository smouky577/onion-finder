package com.drbaysinger.onionfinder.hide

import com.drbaysinger.onionfinder.page.PageText
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.util.Base64
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Comment
import org.jsoup.nodes.Document
import org.jsoup.nodes.DocumentType
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.parser.Parser
import org.jsoup.select.NodeVisitor

enum class HideMethod { DATA, ONCLICK, AREA, COMMENT, COMMENT_BASE64, WHITESPACE }

enum class HideError {
    /** Only spaces and tabs can be hidden in a text file. */
    NOT_HTML,
    NOT_ADDRESS,

    /** The element already has an "onclick", or the image already has zones. */
    TAKEN,

    /** "--" is not allowed in a comment. */
    DASHES,

    /** The encoding of the page does not have these letters. */
    ENCODING,
    NO_PLACE,
}

class HideException(val error: HideError) : Exception(error.name)

/** Pixels of the image as the page shows it. */
data class Zone(val left: Int, val top: Int, val right: Int, val bottom: Int)

/** [line] is 1-based. [index] is the place among all elements of the page. */
open class PageElement(val label: String, val line: Int, val hasClick: Boolean, internal val index: Int, internal val nameEnd: Int)

/** [width] and [height] are written in the page, or 0. [source] is a full link, a data: address or what is written in the page. */
class PageImage(label: String, line: Int, hasClick: Boolean, index: Int, nameEnd: Int, val source: String, val width: Int, val height: Int, val hasZones: Boolean) :
    PageElement(label, line, hasClick, index, nameEnd)

/** [line] is the line in the original. [byteOffset] is in the new file. */
class Addition(val line: Int, val text: String, val bytes: ByteArray, val byteOffset: Int)

/** [payload] is exactly what has to be found in [data]. */
class Hidden(val data: ByteArray, val additions: List<Addition>, val payload: String)

/** A page or a text file in which something will be hidden. The original bytes never change: new ones are only put between them. */
class HidePage private constructor(
    private val data: ByteArray,
    private val text: String,
    /** The bytes and [text] match exactly in this encoding. */
    private val view: Charset,
    /** New text is written in this one. */
    private val charset: Charset,
    private val start: Int,
    val isHtml: Boolean,
    private val url: String,
) {
    private class Insert(val at: Int, val text: String)

    private val document: Document? = if (isHtml) parse(text, url) else null
    private val lineStarts: IntArray by lazy {
        val starts = ArrayList<Int>().apply { add(0) }
        for (i in text.indices) if (text[i] == '\n' || text[i] == '\r' && text.getOrNull(i + 1) != '\n') starts += i + 1
        starts.toIntArray()
    }

    val size get() = data.size

    /** Everything visible in the page that is really written in the file. */
    val elements: List<PageElement> by lazy { collect() }
    val images: List<PageImage> get() = elements.filterIsInstance<PageImage>()

    /** Only for a downloaded copy: without it the images and the styles of the copy are missing. */
    val canAddBase = document != null && url.isNotEmpty() && document.select("base[href]").isEmpty()

    fun hide(secret: Secret, method: HideMethod, target: PageElement? = null, zone: Zone? = null, addBase: Boolean = false): Hidden {
        require(secret.text.isNotEmpty() && secret.wrong == null)
        if (!isHtml && method != HideMethod.WHITESPACE) throw HideException(HideError.NOT_HTML)
        val opens = method == HideMethod.ONCLICK || method == HideMethod.AREA
        val payload = if (opens) secret.link ?: throw HideException(HideError.NOT_ADDRESS) else secret.text
        val inserts = when (method) {
            HideMethod.DATA -> {
                val element = target!!
                val name = generateSequence(0) { it + 1 }.map { dataNames.getOrNull(it) ?: "data-ref${it}" }.first { !node(element).hasAttr(it) }
                listOf(Insert(element.nameEnd, " $name=\"${base64(payload)}\""))
            }
            HideMethod.ONCLICK -> {
                if (target!!.hasClick) throw HideException(HideError.TAKEN)
                listOf(Insert(target.nameEnd, " onclick=\"location.href=atob('${base64(payload)}');return false\""))
            }
            HideMethod.AREA -> {
                val image = target as PageImage
                if (image.hasZones) throw HideException(HideError.TAKEN)
                val name = generateSequence(1) { it + 1 }.map { "map$it" }.first { "\"$it\"" !in text && "'$it'" !in text && "=$it" !in text && "#$it" !in text }
                val coords = zone!!.let { "${it.left},${it.top},${it.right},${it.bottom}" }
                val area = "<map name=\"$name\"><area shape=\"rect\" coords=\"$coords\" href=\"${attribute(payload)}\" alt=\"\"></map>"
                listOf(Insert(image.nameEnd, " usemap=\"#$name\""), atEnd(area))
            }
            HideMethod.COMMENT -> {
                if ("--" in payload) throw HideException(HideError.DASHES)
                listOf(atEnd("<!-- $payload -->"))
            }
            HideMethod.COMMENT_BASE64 -> listOf(atEnd("<!-- ${base64(payload)} -->"))
            HideMethod.WHITESPACE -> whitespace(payload)
        }
        val base = if (addBase && canAddBase) listOf(Insert(headStart(), "<base href=\"${attribute(url)}\">")) else emptyList()
        val result = put(base + inserts, payload)
        if (document != null) verify(document, result, method, target)
        return result
    }

    private fun put(inserts: List<Insert>, payload: String): Hidden {
        val out = ByteArrayOutputStream(data.size + 4096)
        out.write(data, 0, start)
        val additions = mutableListOf<Addition>()
        var copied = 0
        var from = start
        for (insert in inserts.sortedBy { it.at }) {
            if (!charset.newEncoder().canEncode(insert.text)) throw HideException(HideError.ENCODING)
            val length = text.substring(copied, insert.at).toByteArray(view).size
            out.write(data, from, length)
            from += length
            copied = insert.at
            val bytes = insert.text.toByteArray(charset)
            additions += Addition(lineOf(insert.at), insert.text, bytes, out.size())
            out.write(bytes)
        }
        out.write(data, from, data.size - from)
        return Hidden(out.toByteArray(), additions, payload)
    }

    /** Broken pages are read in strange ways, so the new page is read again: the new part must be there, and spaces must change nothing. */
    private fun verify(before: Document, result: Hidden, method: HideMethod, target: PageElement?) {
        val after = parse(String(result.data, start, result.data.size - start, view))
        val names = after.allElements.filter { it.normalName() != "base" }
        val old = before.allElements.filter { it.normalName() != "base" }
        val right = when (method) {
            HideMethod.COMMENT, HideMethod.COMMENT_BASE64 -> names.size == old.size && comments(after) == comments(before) + 1
            HideMethod.DATA, HideMethod.ONCLICK -> names.size == old.size && after.allElements.count { it.normalName() == "base" }.let { extra ->
                val shift = extra - before.allElements.count { it.normalName() == "base" }
                after.allElements[target!!.index + shift].attributes().size() == node(target).attributes().size() + 1
            }
            HideMethod.AREA -> after.select("map > area").size == before.select("map > area").size + 1 && after.select("img[usemap]").size == before.select("img[usemap]").size + 1
            HideMethod.WHITESPACE -> names.size == old.size && after.text() == before.text() && names.indices.all { i ->
                names[i].normalName() == old[i].normalName() && names[i].attributes() == old[i].attributes() && names[i].data() == old[i].data() &&
                    (names[i].normalName() !in setOf("pre", "textarea") || names[i].wholeText() == old[i].wholeText())
            }
        }
        if (!right) throw HideException(HideError.NO_PLACE)
    }

    private fun comments(document: Document): Int {
        var count = 0
        document.traverse(object : NodeVisitor { override fun head(node: Node, depth: Int) { if (node is Comment) count++ } })
        return count
    }

    private fun node(element: PageElement) = document!!.allElements[element.index]

    /** Before the end of the body, where nothing moves. */
    private fun atEnd(code: String): Insert {
        val end = document!!.body().endSourceRange()
        val at = if (end.isTracked) end.start().pos() else -1
        if (at < 0 || !text.regionMatches(at, "</body", 0, 6, ignoreCase = true)) return Insert(text.length, code)
        return Insert(at, code + if ("\r\n" in text) "\r\n" else if ('\n' in text) "\n" else "")
    }

    private fun headStart(): Int {
        val document = document!!
        for (element in listOfNotNull(document.head(), document.selectFirst("html"))) if (nameEnd(element) >= 0) return element.sourceRange().end().pos()
        return document.documentType()?.sourceRange()?.takeIf { it.isTracked }?.end()?.pos() ?: 0
    }

    /** Where the name of the tag ends in the file, or -1 for an element that the parser added by itself. */
    private fun nameEnd(element: Element): Int {
        val range = element.sourceRange()
        if (!range.isTracked) return -1
        val at = range.start().pos()
        val name = element.tagName()
        return if (at >= 0 && text.getOrNull(at) == '<' && text.regionMatches(at + 1, name, 0, name.length, ignoreCase = true)) at + 1 + name.length else -1
    }

    private fun lineOf(at: Int): Int = lineStarts.binarySearch(at).let { if (it >= 0) it + 1 else -it - 1 }

    private fun collect(): List<PageElement> {
        val document = document ?: return emptyList()
        val order = java.util.IdentityHashMap<Element, Int>()
        document.allElements.forEachIndexed { index, element -> order[element] = index }
        val result = mutableListOf<PageElement>()
        val seen = HashSet<Int>()
        document.body().traverse(object : NodeVisitor {
            var skipped = 0
            override fun head(node: Node, depth: Int) {
                if (node !is Element) return
                if (node.normalName() in notShown) { skipped++; return }
                if (skipped > 0 || result.size >= MAX_ELEMENTS) return
                val end = nameEnd(node)
                if (end < 0 || !seen.add(end)) return
                val line = lineOf(end)
                val index = order[node]!!
                val click = node.hasAttr("onclick")
                result += if (node.normalName() != "img") PageElement(label(node), line, click, index, end)
                else PageImage(label(node), line, click, index, end, node.attr("src").trim().let { src -> if (src.startsWith("data:", true)) src else node.absUrl("src").ifEmpty { src } },
                    node.attr("width").trim().removeSuffix("px").toIntOrNull()?.coerceIn(0, MAX_SIDE) ?: 0, node.attr("height").trim().removeSuffix("px").toIntOrNull()?.coerceIn(0, MAX_SIDE) ?: 0, node.hasAttr("usemap"))
            }

            override fun tail(node: Node, depth: Int) { if (node is Element && node.normalName() in notShown) skipped-- }
        })
        return result
    }

    private fun label(element: Element) = buildString {
        append('<').append(element.tagName())
        for (key in listOf("id", "class", "href", "src")) if (element.hasAttr(key)) append(" $key=\"${short(element.attr(key))}\"")
        append('>')
        val words = element.ownText().ifBlank { element.attr("alt") }
        if (words.isNotBlank()) append(' ').append(short(words))
    }

    private fun short(text: String) = if (text.length > 60) text.take(60) + "…" else text

    /**
     * At the ends of neighbouring lines, a letter on each, or more when the lines are few.
     * The search joins the ends of all lines, so there must be no other spaces between the hidden ones.
     */
    private fun whitespace(payload: String): List<Insert> {
        val letters = payload.toByteArray().map { b -> (7 downTo 0).joinToString("") { if (b.toInt() shr it and 1 == 1) " " else "\t" } }
        val forbidden = forbidden()
        var best = emptyList<Int>()
        var current = mutableListOf<Int>()
        var busy = -1
        var range = 0
        var reach = -1 // the furthest end of the ranges that begin before this place
        for (line in lineStarts.indices) {
            var end = if (line + 1 < lineStarts.size) lineStarts[line + 1] else text.length
            while (end > lineStarts[line] && (text[end - 1] == '\n' || text[end - 1] == '\r')) end--
            while (range < forbidden.size && forbidden[range].first < end) reach = maxOf(reach, forbidden[range++].last)
            val allowed = end >= reach
            if (end > lineStarts[line] && (text[end - 1] == ' ' || text[end - 1] == '\t')) {
                if (allowed) busy = end
                current = mutableListOf()
            } else if (allowed) {
                current += end
                if (current.size > best.size) best = current
                if (best.size >= letters.size) break
            }
        }
        if (best.isEmpty()) return if (busy >= 0) listOf(Insert(busy, letters.joinToString(""))) else throw HideException(HideError.NO_PLACE)
        val lines = minOf(best.size, letters.size)
        return (0 until lines).map { i -> Insert(best[i], letters.subList(i * letters.size / lines, (i + 1) * letters.size / lines).joinToString("")) }
    }

    /** From..to: inside a tag, and texts in which spaces matter. Sorted by the beginning. */
    private fun forbidden(): List<IntRange> {
        val document = document ?: return emptyList()
        val result = mutableListOf<IntRange>()
        document.traverse(object : NodeVisitor {
            override fun head(node: Node, depth: Int) {
                if (node !is Element && node !is DocumentType) return
                val range = node.sourceRange()
                if (!range.isTracked || range.end().pos() <= range.start().pos()) return
                val exact = node is Element && (node.normalName() in exactSpaces || preformatted.containsMatchIn(node.attr("style")))
                val end = if (!exact) range.end().pos() else closed(node as Element)
                result += range.start().pos()..end
            }
        })
        return result.sortedBy { it.first }
    }

    /** After the closing tag, or the end of the file without one. For <script> and similar the parser gives a range that begins at the opening tag. */
    private fun closed(element: Element): Int {
        val range = element.endSourceRange()
        val end = if (range.isTracked) range.end().pos() else -1
        return if (end > element.sourceRange().end().pos() && text.getOrNull(end - 1) == '>') end else text.length
    }

    companion object {
        private const val MAX_ELEMENTS = 5000
        private const val MAX_SIDE = 100_000
        private val dataNames = listOf("data-ref", "data-key", "data-info")
        private val notShown = setOf("script", "style", "template", "noscript", "head", "title", "meta", "link", "base")
        private val exactSpaces = setOf("pre", "textarea", "script", "style", "title", "xmp", "listing", "plaintext", "iframe", "noembed", "noframes")
        private val preformatted = Regex("white-space\\s*:\\s*(pre|break-spaces)", RegexOption.IGNORE_CASE)

        /** Null when the file is not a text or its encoding cannot be kept. [url] is only for a downloaded copy. */
        fun open(data: ByteArray, contentType: String = "", url: String = ""): HidePage? {
            val read = PageText.read(data, contentType) ?: return null
            val isHtml = PageText.isHtml(read.text, contentType)
            val address = url.toHttpUrlOrNull()?.toString().orEmpty()
            if (read.text.toByteArray(read.charset).contentEquals(data.copyOfRange(read.start, data.size))) {
                return HidePage(data, read.text, read.charset, read.charset, read.start, isHtml, address)
            }
            // Broken letters: with one letter for each byte nothing is lost.
            if (!"<a>".toByteArray(read.charset).contentEquals("<a>".toByteArray())) return null
            return HidePage(data, String(data, read.start, data.size - read.start, Charsets.ISO_8859_1), Charsets.ISO_8859_1, read.charset, read.start, isHtml, address)
        }

        private fun parse(text: String, url: String = ""): Document = Jsoup.parse(text, url, Parser.htmlParser().setTrackPosition(true))
        private fun base64(text: String): String = Base64.getEncoder().encodeToString(text.toByteArray())
        private fun attribute(text: String) = text.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;")
    }
}
