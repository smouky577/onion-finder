package com.drbaysinger.onionfinder.page

import com.drbaysinger.onionfinder.decode.Decoders
import com.drbaysinger.onionfinder.net.Fetcher
import com.drbaysinger.onionfinder.scan.Certainty
import com.drbaysinger.onionfinder.scan.FileScanner
import com.drbaysinger.onionfinder.scan.FileType
import com.drbaysinger.onionfinder.scan.Finding
import com.drbaysinger.onionfinder.scan.PictureReader
import com.drbaysinger.onionfinder.scan.Place
import com.drbaysinger.onionfinder.scan.PlaceKind
import com.drbaysinger.onionfinder.scan.TextBytes
import com.drbaysinger.onionfinder.scan.TextSearch
import com.drbaysinger.onionfinder.scan.Trust
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Comment
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.select.NodeVisitor
import org.jsoup.select.Selector

/** A .js or .css file of the page. [name] is its link. */
class PageFile(val name: String, val text: String, val isStyle: Boolean)

/** An image written inside the page itself. It is already searched. [name] is also the file in the places of its findings. */
class EmbeddedImage(val name: String, val data: ByteArray, /** False when it cannot be shown. */ val opens: Boolean)

class PageReport(
    val isHtml: Boolean,
    val findings: List<Finding>,
    /** Every page is full of these, so they are not findings. */
    val links: List<String>,
    val images: List<String>,
    val embedded: List<EmbeddedImage>,
    /** Something was too big and was not searched completely. */
    val limited: Boolean,
)

/** An HTML page or a text file. [url] is empty for a file from the phone. */
class Page private constructor(private val source: String, val isHtml: Boolean, private val url: String) {
    private val document: Document? = if (isHtml) Jsoup.parse(source, url) else null

    /** The .js and .css files from the same site. */
    val files: List<String> by lazy {
        val host = url.toHttpUrlOrNull()?.host
        document?.select("script[src], link[href]")?.mapNotNull { element ->
            val style = element.normalName() == "link"
            val link = element.absUrl(if (style) "href" else "src").toHttpUrlOrNull()
            if (link == null || link.host != host) null
            else if (style && !element.attr("rel").contains("stylesheet", true) && !link.encodedPath.endsWith(".css", true) && !link.encodedPath.endsWith(".js", true)) null
            else link.newBuilder().fragment(null).build().toString()
        }?.distinct().orEmpty()
    }

    private class Piece(val text: String, val trust: Trust)

    fun scan(files: List<PageFile>, reader: PictureReader, progress: (Int) -> Unit): PageReport {
        var percent = 0
        val search = TextSearch { progress(percent) }
        val dataUrls = LinkedHashMap<Int, DataUrl>()
        var limited = false
        fun withoutData(text: String) = DataUrls.extract(text) { found ->
            if (dataUrls.size < MAX_DATA_URLS) dataUrls.putIfAbsent(found.data.contentHashCode(), found) else limited = true
        }

        // First the spaces and tabs, exactly as they came.
        whitespace(source, "", search)
        for (file in files) whitespace(file.text, file.name, search)
        percent = 10

        val clean = withoutData(source)
        val hidden = mutableListOf<Piece>()
        if (document != null) {
            // The ordinary places come first: a link that is also visible is not a finding.
            for (piece in pieces(document, hiddenByStyle(document, files))) {
                if (piece.trust == Trust.NONE) search.search(piece.text, Place(PlaceKind.TEXT), Trust.NONE) else hidden += piece
            }
            percent = 20
            attributes(document, search, ::withoutData)
            percent = 30
            for (element in document.select("script, style")) {
                val style = element.normalName() == "style"
                code(withoutData(element.data()), Place(if (style) PlaceKind.STYLE else PlaceKind.SCRIPT), search)
            }
        } else {
            for (line in clean.lineSequence()) search.search(line, Place(PlaceKind.TEXT), Trust.NONE)
        }
        percent = 45
        for (file in files) code(withoutData(file.text), Place(if (file.isStyle) PlaceKind.STYLE else PlaceKind.SCRIPT, file = file.name), search)
        percent = 60
        for (piece in hidden) search.search(piece.text, Place(PlaceKind.HIDDEN_TEXT), piece.trust)
        document?.let { comments(it).forEach { text -> search.search(withoutData(text), Place(PlaceKind.COMMENT), Trust.HIDDEN) } }
        percent = 65
        // The whole source again, for what a broken page hides from the parser.
        whole(clean, Place(if (isHtml) PlaceKind.SOURCE else PlaceKind.TEXT), search)

        val inData = mutableListOf<Finding>()
        val embedded = mutableListOf<EmbeddedImage>()
        dataUrls.values.toList().forEachIndexed { index, found ->
            percent = 80 + index * 19 / dataUrls.size
            progress(percent)
            limited = dataUrl(found, index + 1, search, reader, inData, embedded) { progress(percent) } || limited
        }
        progress(100)

        val (ordinary, findings) = search.findings.partition { it.isLink && it.steps.isEmpty() && it.place.kind in ordinaryPlaces }
        val links = LinkedHashSet<String>()
        document?.select("[href], iframe[src], frame[src], form[action]")?.forEach { element ->
            if (element.normalName() != "link" && element.normalName() != "base") {
                val link = element.absUrl(if (element.hasAttr("href")) "href" else if (element.hasAttr("src")) "src" else "action").toHttpUrlOrNull()
                if (link != null && !Fetcher.isOnionHost(link.host)) links += link.newBuilder().fragment(null).build().toString()
            }
        }
        // In the raw source "&" may be written as "&amp;"; the right link is already there.
        for (link in ordinary) if (link.certainty != Certainty.POSSIBLE && !(link.place.kind == PlaceKind.SOURCE && "&amp;" in link.value)) {
            links += Fetcher.parse(link.value)?.newBuilder()?.fragment(null)?.build()?.toString() ?: continue
        }
        return PageReport(isHtml, (findings + inData).sortedWith(Finding.order), links.toList(), images(files), embedded, limited || search.limited)
    }

    private fun whitespace(text: String, file: String, search: TextSearch) {
        for (onlyEnds in listOf(true, false)) {
            val place = Place(if (onlyEnds) PlaceKind.WHITESPACE_ENDS else PlaceKind.WHITESPACE_ALL, file = file)
            Decoders.whitespaceBits(text, onlyEnds) { step, bytes ->
                val whole = TextBytes.decode(bytes) ?: TextBytes.decodeBeginning(bytes)
                if (whole != null) { if (whole.trim().length >= TextBytes.MIN_LENGTH) search.search(whole, place, Trust.DECODED, listOf(step)) }
                // The text may stand between ordinary spaces: only what is clear counts.
                else TextBytes.find(bytes, 0, bytes.size, {}) { search.search(it.text, place, Trust.PICTURE, listOf(step)) }
            }
        }
    }

    private fun attributes(document: Document, search: TextSearch, withoutData: (String) -> String) {
        for (element in document.allElements) for (attribute in element.attributes()) {
            if (attribute.value.length < 2) continue
            val name = attribute.key
            val value = withoutData(attribute.value)
            val place = Place(PlaceKind.ATTRIBUTE, "$name <${element.normalName()}>")
            val texts = name in textAttributes || name.startsWith("data-")
            when {
                name.startsWith("on") || name == "style" -> code(value, place, search)
                name == "value" && element.attr("type").equals("hidden", true) && value.length >= TextBytes.MIN_LENGTH -> search.search(value, place, Trust.TECHNICAL_FIELD)
                texts && value.length >= TextBytes.MIN_LENGTH && value.any { it.isLetter() } && !element.text().contains(value, ignoreCase = true) -> search.search(value, place, Trust.TECHNICAL_FIELD)
                else -> search.search(value, place, Trust.NONE)
            }
        }
    }

    /** Each text in the code is searched alone, otherwise a short hidden one would be lost among the rest. */
    private fun code(code: String, place: Place, search: TextSearch) {
        ScriptText.find(code, { if (it.length >= TextBytes.MIN_LENGTH) search.search(it, place, Trust.NONE) }) {
            if (it.trim().length >= TextBytes.MIN_LENGTH) search.search(it, place, Trust.TECHNICAL_FIELD)
        }
        whole(code, place, search)
    }

    /** Turning a long text 50 times is slow, and its pieces were already turned one by one. */
    private fun whole(text: String, place: Place, search: TextSearch) =
        parts(text) { search.search(it, place, Trust.NONE, transforms = text.length <= PART) }

    /** Returns true when something was not searched completely. */
    private fun dataUrl(found: DataUrl, number: Int, search: TextSearch, reader: PictureReader, result: MutableList<Finding>, images: MutableList<EmbeddedImage>, tick: () -> Unit): Boolean {
        val place = Place(PlaceKind.DATA_URL, "$number ${found.mime}".trim())
        val text = PageText.decode(found.data)
        if (text != null) {
            search.search(text, place, if (found.mime.startsWith("text/plain") || found.mime.isEmpty()) Trust.FIELD else Trust.TECHNICAL_FIELD)
            return false
        }
        if ("font" in found.mime) return false
        val report = FileScanner.scan(found.data, "", reader) { tick() }
        val name = "data: $number ${report.type?.title.orEmpty()}".trim()
        result += report.findings.map { it.inFile(name) }
        if (report.type?.isImage == true) images += EmbeddedImage(name, found.data, report.codesChecked)
        return report.limited
    }

    /** The text between two blocks is one piece, also when single letters are in their own tags. */
    private fun pieces(document: Document, hiddenElements: Set<Element>): List<Piece> {
        val result = mutableListOf<Piece>()
        val text = StringBuilder()
        var hiddenDepth = 0
        var noScript = 0
        fun flush() {
            if (text.isNotBlank()) result += Piece(text.toString(), if (hiddenDepth > 0) Trust.HIDDEN else if (noScript > 0) Trust.TECHNICAL_FIELD else Trust.NONE)
            text.setLength(0)
        }
        document.traverse(object : NodeVisitor {
            override fun head(node: Node, depth: Int) {
                if (node is TextNode) text.append(node.wholeText)
                else if (node is Element) {
                    if (node.isBlock || node.normalName() == "br") flush()
                    if (node in hiddenElements) { flush(); hiddenDepth++ }
                    // Many pages have an ordinary "turn on JavaScript" there.
                    if (node.normalName() == "noscript") { flush(); noScript++ }
                }
            }

            override fun tail(node: Node, depth: Int) {
                if (node !is Element) return
                if (node.isBlock) flush()
                if (node in hiddenElements) { flush(); hiddenDepth-- }
                if (node.normalName() == "noscript") { flush(); noScript-- }
            }
        })
        flush()
        return result
    }

    private fun comments(document: Document): List<String> {
        val result = mutableListOf<String>()
        document.traverse(object : NodeVisitor {
            override fun head(node: Node, depth: Int) { if (node is Comment) result += node.data }
        })
        return result
    }

    /** By the attributes and by simple rules in the styles. What JavaScript hides cannot be known. */
    private fun hiddenByStyle(document: Document, files: List<PageFile>): Set<Element> {
        val result: MutableSet<Element> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Element, Boolean>())
        result.addAll(document.select("[hidden], template"))
        for (element in document.select("[style]")) if (hides(element.attr("style"))) result.add(element)
        val styles = document.select("style").map { it.data() } + files.filter { it.isStyle }.map { it.text }
        var rules = 0
        for (style in styles) {
            var from = 0
            while (true) {
                val open = style.indexOf('{', from)
                val close = if (open < 0) -1 else style.indexOf('}', open)
                if (close < 0) break
                // Rules inside "@media { ... }".
                val inner = style.indexOf('{', open + 1)
                if (inner in 0 until close) { from = open + 1; continue }
                if (hides(style.substring(open + 1, close)) && rules++ < MAX_RULES) {
                    val selector = style.substring(from, open).substringAfterLast(';').substringAfterLast('}').substringAfterLast("*/").trim()
                    // ":hover" and "::before" are not about the text itself.
                    if (selector.isNotEmpty() && ':' !in selector && '@' !in selector) try { result.addAll(document.select(selector)) } catch (_: Selector.SelectorParseException) { } catch (_: IllegalArgumentException) { }
                }
                from = close + 1
            }
        }
        result.removeAll { it.normalName() == "html" || it.normalName() == "body" } // often hidden only until the page loads
        return result
    }

    private fun hides(style: String): Boolean {
        if (hiding.containsMatchIn(style)) return true
        val color = textColor.find(style)?.groupValues?.get(1)?.trim()?.lowercase() ?: return false
        return color == "transparent" || color == backColor.find(style)?.groupValues?.get(1)?.trim()?.lowercase()
    }

    private fun images(files: List<PageFile>): List<String> {
        if (document == null) return emptyList()
        val result = LinkedHashSet<String>()
        fun add(link: String) {
            val parsed = link.toHttpUrlOrNull() ?: return
            if (result.size < MAX_IMAGES) result += parsed.newBuilder().fragment(null).build().toString()
        }
        fun resolved(element: Element, value: String) = resolve(element.baseUri(), value.trim())
        for (element in document.allElements) {
            val name = element.normalName()
            if (name == "img" || name == "image" || name == "source" || name == "input" && element.attr("type").equals("image", true)) {
                for (key in listOf("src", "data-src", "data-original", "href", "xlink:href")) if (element.hasAttr(key) && !(name == "source" && key == "src")) add(resolved(element, element.attr(key)))
                for (key in listOf("srcset", "data-srcset")) if (element.hasAttr(key)) element.attr(key).split(Regex(",\\s+|,(?=https?:)")).forEach { add(resolved(element, it.trim().substringBefore(' '))) }
            }
            if (element.hasAttr("poster")) add(element.absUrl("poster"))
            if (element.hasAttr("background")) add(element.absUrl("background"))
            if (name == "link" && element.attr("rel").contains("icon", true)) add(element.absUrl("href"))
            if (name == "meta" && (element.attr("property").ifEmpty { element.attr("name") }).lowercase().let { it == "og:image" || it == "twitter:image" }) add(resolved(element, element.attr("content")))
            if (name == "a" || name == "area") element.absUrl("href").let { link -> if (link.toHttpUrlOrNull()?.encodedPath?.substringAfterLast('.')?.lowercase() in imageExtensions) add(link) }
            if (element.hasAttr("style")) cssUrl.findAll(element.attr("style")).forEach { add(resolved(element, it.groupValues[1])) }
            if (name == "style") cssUrl.findAll(element.data()).forEach { found -> resolved(element, found.groupValues[1]).let { if (isImage(it)) add(it) } }
        }
        for (file in files) if (file.isStyle) cssUrl.findAll(file.text).forEach { found -> resolve(file.name, found.groupValues[1]).let { if (isImage(it)) add(it) } }
        return result.toList()
    }

    private fun resolve(base: String, link: String) = (base.toHttpUrlOrNull()?.resolve(link) ?: link.toHttpUrlOrNull())?.toString().orEmpty()

    private fun isImage(link: String) = link.toHttpUrlOrNull()?.encodedPath?.substringAfterLast('.')?.lowercase() in imageExtensions

    companion object {
        private const val PART = 250_000
        private const val OVERLAP = 2000
        private const val MAX_DATA_URLS = 50
        private const val MAX_RULES = 2000
        private const val MAX_IMAGES = 500
        private val ordinaryPlaces = setOf(PlaceKind.TEXT, PlaceKind.ATTRIBUTE, PlaceKind.SCRIPT, PlaceKind.STYLE, PlaceKind.SOURCE)
        private val textAttributes = setOf("alt", "title", "value", "content", "placeholder", "aria-label", "summary", "label")
        private val imageExtensions = FileType.entries.filter { it.isImage }.flatMap { it.extensions }.toSet()
        private val hiding = Regex("display\\s*:\\s*none|visibility\\s*:\\s*(hidden|collapse)|(opacity|font-size)\\s*:\\s*0*\\.?0+(px|em|rem|pt|%)?\\s*(!|;|\$)|(text-indent|left|top)\\s*:\\s*-\\d{3,}", RegexOption.IGNORE_CASE)
        private val textColor = Regex("(?:^|[;\\s])color\\s*:\\s*([^;!]+)", RegexOption.IGNORE_CASE)
        private val backColor = Regex("background(?:-color)?\\s*:\\s*([^;!]+)", RegexOption.IGNORE_CASE)
        private val cssUrl = Regex("url\\(\\s*[\"']?([^\"')]+)", RegexOption.IGNORE_CASE)

        /** Null when the file is not a text. */
        fun open(data: ByteArray, contentType: String = "", url: String = ""): Page? {
            val text = PageText.decode(data, contentType) ?: return null
            return Page(text, PageText.isHtml(text, contentType), url)
        }

        /** Long texts are searched in parts, which overlap so that an address on the border is not lost. */
        private fun parts(text: String, use: (String) -> Unit) {
            var start = 0
            while (true) {
                val end = minOf(text.length, start + PART)
                use(text.substring(start, end))
                if (end == text.length) return
                start = end - OVERLAP
            }
        }
    }
}
