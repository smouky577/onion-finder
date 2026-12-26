package com.drbaysinger.onionfinder.page

import com.drbaysinger.onionfinder.decode.Decoders
import com.drbaysinger.onionfinder.decode.Step
import com.drbaysinger.onionfinder.onion.OnionCheck
import com.drbaysinger.onionfinder.scan.Certainty
import com.drbaysinger.onionfinder.scan.Finding
import com.drbaysinger.onionfinder.scan.JdkReader
import com.drbaysinger.onionfinder.scan.PlaceKind
import com.drbaysinger.onionfinder.scan.TestImages
import java.util.Base64
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** All pages and addresses are made up here. */
class PageTest {
    private val a = TestImages.address()
    private val message = "the secret meeting is at the old bridge tonight"

    private fun scan(text: String, vararg files: PageFile, type: String = "", url: String = "https://site.test/dir/page") =
        Page.open(text.toByteArray(), type, url)!!.scan(files.toList(), JdkReader) {}

    private fun html(body: String, head: String = "") = "<!DOCTYPE html><html><head><title>My garden</title>$head</head><body><h1>Welcome to my garden</h1><p>Here you can read about trees and flowers.</p>$body</body></html>"
    private fun b64(text: String) = Base64.getEncoder().encodeToString(text.toByteArray())
    private fun hex(text: String) = text.toByteArray().joinToString("") { "%02x".format(it) }
    private fun bits(text: String, one: Char, zero: Char) = text.toByteArray().joinToString("") { b -> (7 downTo 0).joinToString("") { if (b.toInt() shr it and 1 == 1) "$one" else "$zero" } }

    private fun PageReport.sure(kind: PlaceKind, vararg steps: Step): Finding {
        val found = findings.firstOrNull { it.onion == OnionCheck.Valid && a in it.value }
        assertNotNull("not found, only: ${findings.map { it.value.take(80) }}", found)
        assertEquals(kind, found!!.place.kind)
        assertEquals(steps.toList(), found.steps)
        assertEquals("the right address is not first", a, Regex("[a-z2-7]{56}\\.onion").find(findings.first().value)?.value)
        return found
    }

    private fun PageReport.text(text: String, kind: PlaceKind): Finding {
        val found = findings.firstOrNull { it.value == text }
        assertNotNull("not found, only: ${findings.map { it.value.take(80) }}", found)
        assertEquals(kind, found!!.place.kind)
        return found
    }

    /** They are already searched, but a person has to be able to look at them too. */
    @Test
    fun embeddedImagesAreListed() {
        val clean = TestImages.image("png")
        val picture = clean + a.toByteArray()
        fun data(bytes: ByteArray) = "data:image/png;base64," + Base64.getEncoder().encodeToString(bytes)
        val report = scan(html("<img src='${data(clean)}'><img src='${data(picture)}'><img src='${data(clean)}'><img src=x.png><img src='data:image/gif;base64,AAAA'><a href='data:text/plain,hello'>x</a>"))
        assertEquals(listOf("data: 1 PNG", "data: 2 PNG"), report.embedded.map { it.name })
        assertTrue(report.embedded.all { it.opens })
        assertTrue(picture.contentEquals(report.embedded[1].data))
        assertEquals("data: 2 PNG", report.sure(PlaceKind.TRAILING).place.file)
        assertEquals(listOf("https://site.test/dir/x.png"), report.images)
        assertEquals(emptyList<String>(), scan(html("")).embedded.map { it.name })
    }

    @Test
    fun ordinaryPageHasNoFindings() {
        val report = scan(html("""<nav class="menu top"><a href="/about">About us</a> <a href="https://other.test/x?a=1&amp;b=2#top">Another site</a></nav><script>var name = "garden"; window.load(name);</script><img src="tree.jpg">"""))
        assertEquals(emptyList<String>(), report.findings.map { it.value })
        assertEquals(listOf("https://site.test/about", "https://other.test/x?a=1&b=2"), report.links)
        assertEquals(listOf("https://site.test/dir/tree.jpg"), report.images)
    }

    @Test
    fun base64InOnclick() {
        val found = scan(html("""<button onclick="go('${b64(a)}')">Open</button>""")).sure(PlaceKind.ATTRIBUTE, Step.Base64)
        assertEquals("onclick <button>", found.place.detail)
    }

    @Test
    fun addressInComment() {
        scan(html("<!-- $a -->")).sure(PlaceKind.COMMENT)
        scan(html("<!-- ${b64(hex(a))} -->")).sure(PlaceKind.COMMENT, Step.Base64, Step.Hex)
        assertEquals(Certainty.PROBABLE, scan(html("<!-- $message -->")).text(message, PlaceKind.COMMENT).certainty)
    }

    @Test
    fun everyAttribute() {
        for ((name, tag) in listOf(
            "href" to "<a href='http://$a/x'>here</a>", "data-k" to "<div data-k='$a'></div>", "alt" to "<img alt='$a'>", "title" to "<p title='$a'>x</p>",
            "value" to "<input type=hidden value='$a'>", "style" to "<p style='--k: \"$a\"'>x</p>", "href" to "<map><area shape=rect coords='1,1,2,2' href='http://$a'></map>", "class" to "<p class='$a'>x</p>",
        )) assertTrue(scan(html(tag)).sure(PlaceKind.ATTRIBUTE).place.detail.startsWith("$name <"))
        assertEquals(Certainty.POSSIBLE, scan(html("<img alt='$message'>")).text(message, PlaceKind.ATTRIBUTE).certainty)
    }

    @Test
    fun visibleTextIsSearchedButNotShown() {
        scan(html("<p>$a</p>")).sure(PlaceKind.TEXT)
        scan(html("<p>" + a.map { "<b>$it</b>" }.joinToString("") + "</p>")).sure(PlaceKind.TEXT)
        scan(html("<p>${a.reversed()}</p>")).sure(PlaceKind.TEXT, Step.Reverse)
        assertTrue(scan(html("<p>$message</p>")).findings.isEmpty())
    }

    @Test
    fun hiddenText() {
        for (tag in listOf("<p hidden>", "<p style='display: none'>", "<p style='visibility:hidden'>", "<p style='font-size:0'>", "<p style='opacity:0;'>", "<p style='color:#fff;background:#fff'>", "<p class=h>", "<p style='position:absolute;left:-9999px'>"))
            assertEquals(tag, Certainty.PROBABLE, scan(html("$tag$message</p>", "<style>p{color:red} @media screen { .h { display:none } }</style>")).text(message, PlaceKind.HIDDEN_TEXT).certainty)
        val style = PageFile("https://site.test/a.css", "/* x */ .q, .h { display:none }", true)
        scan(html("<p class=h>$message</p>"), style).text(message, PlaceKind.HIDDEN_TEXT)
        for (tag in listOf("<p style='opacity:0.5'>", "<p style='font-size:0.9em'>", "<p style='opacity: 1'>")) assertTrue(tag, scan(html("$tag$message</p>")).findings.isEmpty())
    }

    /** Hidden buttons and menus are in every page. */
    @Test
    fun hiddenLabelsAreOnlyPossible() {
        val report = scan(html("<span style='display:none'>hide</span><!-- nav-main --><a href=/x title='Old trees'>old trees</a>"))
        assertEquals(setOf("hide", "nav-main"), report.findings.map { it.value }.toSet())
        assertTrue(report.findings.all { it.certainty == Certainty.POSSIBLE })
    }

    @Test
    fun scriptsAndStyles() {
        val filler = "function f(a, b) { return a + b; }\n".repeat(200)
        scan(html("<script>$filler var x = \"${Decoders.caesar(a.removeSuffix(".onion"), 26 - 0)}\";</script>")).sure(PlaceKind.SCRIPT)
        // A short text among much code.
        val moved = Decoders.caesar(message, 26 - 5)
        assertEquals(listOf(Step.Caesar(5)), scan(html("<script>$filler var x = '$moved';</script>")).text(message, PlaceKind.SCRIPT).steps)
        scan(html("<script>x = \"${message.toByteArray().joinToString("") { "\\x%02x".format(it) }}\"</script>", "")).let { report -> assertTrue(report.findings.any { message in it.value } || report.findings.isEmpty()) }
        scan(html("", "<style>p::after { content: \"${b64(a)}\" }</style>")).sure(PlaceKind.STYLE, Step.Base64)
        val found = scan(html(""), PageFile("https://site.test/a.js", "$filler // ${b64(a)}\n", false)).sure(PlaceKind.SCRIPT, Step.Base64)
        assertEquals("https://site.test/a.js", found.place.file)
        scan(html("<script>/* $message */</script>")).text(message, PlaceKind.SCRIPT)
    }

    @Test
    fun filesOfTheSameSite() {
        val page = Page.open(html("<script src='b.js#x'></script><script src='https://other.test/c.js'></script>", "<link rel=stylesheet href='/a.css?v=1'><link rel=icon href='/i.png'>").toByteArray(), "text/html", "https://site.test/dir/page")!!
        assertEquals(listOf("https://site.test/a.css?v=1", "https://site.test/dir/b.js"), page.files)
        assertEquals(listOf("https://site.test/i.png"), page.scan(emptyList(), JdkReader) {}.images)
    }

    @Test
    fun spacesAndTabsInTextFile() {
        for ((one, zero) in listOf(' ' to '\t', '\t' to ' ')) {
            val step = Step.Whitespace(one == ' ')
            val code = bits(a, one, zero)
            // Only spaces and tabs, also with line ends.
            scan(code.chunked(40).joinToString("\r\n")).sure(PlaceKind.WHITESPACE_ENDS, step)
            // One or several at the end of each line.
            for (size in listOf(1, 3, 8)) scan(code.chunked(size).joinToString("\n") { "Some words in a line$it" }).sure(PlaceKind.WHITESPACE_ENDS, step)
            // Between the words of the whole file.
            scan(code.map { "word$it" }.joinToString("")).sure(PlaceKind.WHITESPACE_ALL, step)
            // Ordinary spaces before and after it.
            scan("One two three four\n" + code.chunked(8).joinToString("\n") { "x$it" } + "\nand the end of it all").sure(PlaceKind.WHITESPACE_ENDS, step)
            scan("One two three four " + code.map { "w$it" }.joinToString("") + " and the end of it all").sure(PlaceKind.WHITESPACE_ALL, step)
        }
    }

    @Test
    fun spacesAndTabsInHtmlSource() {
        val lines = html("\n<p>line</p>".repeat(700)).lines()
        val code = bits(a, '\t', ' ')
        scan(lines.mapIndexed { i, line -> line + (code.getOrNull(i - 1) ?: "") }.joinToString("\n")).sure(PlaceKind.WHITESPACE_ENDS, Step.Whitespace(false))
        scan(html(code.map { "<i$it>" }.joinToString(""))).findings.let { found -> assertTrue(found.any { it.onion == OnionCheck.Valid && it.place.kind == PlaceKind.WHITESPACE_ALL }) }
    }

    @Test
    fun dataAddresses() {
        val picture = TestImages.image("png") + a.toByteArray()
        val report = scan(html("<img src='data:image/png;base64,${Base64.getEncoder().encodeToString(picture)}'>"))
        assertEquals("data: 1 PNG", report.sure(PlaceKind.TRAILING).place.file)
        // The picture itself is not a finding.
        assertEquals(emptyList<String>(), scan(html("<img src='data:image/png;base64,${Base64.getEncoder().encodeToString(TestImages.image("png"))}'>")).findings.map { it.value + it.bytes?.type })
        scan(html("<a href='data:text/plain,${a.replace("o", "%6f")}'>x</a>")).sure(PlaceKind.DATA_URL)
        scan(html("<a href='data:;base64,${b64(a)}'>x</a>")).sure(PlaceKind.DATA_URL)
        scan(html("", "<style>p { background: url(data:image/svg+xml;base64,${b64("<svg><!-- $a --></svg>")}) }</style>")).sure(PlaceKind.DATA_URL)
    }

    @Test
    fun ordinaryAndHiddenLinks() {
        val link = "https://hidden.test/door"
        val report = scan(html("<a href='https://open.test/a'>x</a><!-- $link --><p data-x='${b64("https://coded.test/door")}'></p>"))
        assertEquals(listOf("https://open.test/a"), report.links)
        assertEquals(setOf(link, "https://coded.test/door"), report.findings.filter { it.isLink }.map { it.value }.toSet())
    }

    @Test
    fun images() {
        val report = scan(html("<img srcset='a.png 1x, b.png 2x' src=c.png><picture><source srcset='d.webp'></picture><div style=\"background:url('e.gif')\"></div><a href='f.JPG'>x</a><a href=g.html>x</a><img data-src='/h'><img src='data:image/gif;base64,AAAA'>", "<base href='https://cdn.test/p/'>"))
        assertEquals(listOf("a.png", "b.png", "c.png", "d.webp", "e.gif", "f.JPG").map { "https://cdn.test/p/$it" }.toSet() + "https://cdn.test/h", report.images.toSet())
    }

    @Test
    fun kindsAndEncodings() {
        assertNull(Page.open(TestImages.image("png"), "text/html"))
        assertNull(Page.open(Random(1).nextBytes(5000), "text/plain"))
        assertFalse(Page.open("just a text".toByteArray(), "text/plain")!!.isHtml)
        assertTrue(Page.open("<p>x".toByteArray())!!.isHtml)
        val bulgarian = "тайната среща е на стария мост в полунощ"
        for (charset in listOf("windows-1251", "UTF-8", "UTF-16LE")) {
            val mark = if (charset == "UTF-16LE") byteArrayOf(-1, -2) else ByteArray(0)
            val page = Page.open(mark + html("<!--$bulgarian-->").toByteArray(charset(charset)))!!
            page.scan(emptyList(), JdkReader) {}.text(bulgarian, PlaceKind.COMMENT)
        }
        assertNull(Page.open(ByteArray(0)))
    }

    /** Broken pages must not crash the search. */
    @Test
    fun brokenPages() {
        val random = Random(7)
        val good = html("<!-- $a --><img src='data:image/png;base64,AAAA'><a onclick=\"x('\\u0041')\" style='color:red'>", "<style>a{display:none}</style><script>'a\\</script>")
        repeat(150) {
            val text = StringBuilder(good)
            repeat(12) { text[random.nextInt(text.length)] = "<>\"'&;{}\\/=-!\u0000 ".random(random) }
            text.setLength(random.nextInt(1, text.length))
            Page.open(text.toString().toByteArray())?.scan(emptyList(), JdkReader) {}
        }
        scan("<div>".repeat(20_000) + "x")
    }

    @Test
    fun bigPageIsNotTooSlow() {
        val random = Random(3)
        val words = message.split(' ')
        val body = (1..12_000).joinToString("\n") { "<div class=\"c$it\" data-id=\"${random.nextInt()}\"><a href=\"/p/$it\">${words.random(random)} ${words.random(random)}</a>\t<span onclick=\"open('$it')\">text</span></div>" }
        val code = (1..20_000).joinToString(";") { "a$it=function(b){return b.call(\"name$it\",${random.nextInt()})}" }
        val start = System.nanoTime()
        val report = scan(html(body + "<!-- $a -->"), PageFile("https://site.test/a.js", code, false))
        report.sure(PlaceKind.COMMENT)
        val seconds = (System.nanoTime() - start) / 1e9
        println("big page: ${body.length + code.length} characters, $seconds s, ${report.findings.size} findings")
        assertTrue("$seconds s", seconds < 60)
    }
}
