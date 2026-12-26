package com.drbaysinger.onionfinder.hide

import com.drbaysinger.onionfinder.onion.OnionCheck
import com.drbaysinger.onionfinder.page.Page
import com.drbaysinger.onionfinder.scan.JdkReader
import com.drbaysinger.onionfinder.scan.PlaceKind
import com.drbaysinger.onionfinder.scan.TestImages
import java.nio.charset.Charset
import org.jsoup.Jsoup
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Everything is hidden and then found with the search of the app. All pages and addresses are made up here. */
class HidePageTest {
    private val onion = TestImages.address()
    private val text = "the secret meeting is at the old bridge tonight"
    private val cp1251 = Charset.forName("windows-1251")
    private val html = """<!DOCTYPE html>
<html>
<head><meta charset="utf-8"><title>My garden</title>
<style>
p { color: red }
</style>
</head>
<body>
<h1 class=big
  title="two
lines">Моята градина</h1>
<p id="first">Trees and flowers.</p>
<pre>
a  b
c
</pre>
<img src="/tree.png" width="200" height="100" alt="Tree">
<a href="/more" onclick="more()">More</a>
<textarea>
x
</textarea>
<p>One</p>
<p>Two</p>
<script>
var s = `a
b`;
</script>
</body>
</html>
"""

    private fun open(source: String, charset: Charset = Charsets.UTF_8) = HidePage.open(source.toByteArray(charset))!!
    private fun secret(input: String) = Secret.of(input).also { assertNull(it.wrong) }
    private fun HidePage.element(label: String) = elements.first { label in it.label }

    /** Takes the additions out again: nothing else may be different. */
    private fun assertOnlyAdded(before: ByteArray, result: Hidden) {
        var left = result.data
        for (added in result.additions.asReversed()) {
            assertArrayEquals(added.bytes, left.copyOfRange(added.byteOffset, added.byteOffset + added.bytes.size))
            left = left.copyOfRange(0, added.byteOffset) + left.copyOfRange(added.byteOffset + added.bytes.size, left.size)
        }
        assertArrayEquals(before, left)
    }

    private fun check(result: Hidden, before: ByteArray): Hidden {
        assertOnlyAdded(before, result)
        assertEquals(Verdict.SAME, HideCheck.check(result.data, result.payload, JdkReader) {})
        return result
    }

    private fun find(result: Hidden) = Page.open(result.data)!!.scan(emptyList(), JdkReader) {}.findings

    private fun assertError(error: HideError, action: () -> Unit) = try { action(); fail("no $error") } catch (e: HideException) { assertEquals(error, e.error) }

    @Test
    fun dataAttribute() {
        for (value in listOf(onion, "http://$onion/path?a=1&b=2", text, "Среща в осем вечерта до стария мост", "https://example.com/a?b=1&c=2")) {
            val page = open(html)
            val result = check(page.hide(secret(value), HideMethod.DATA, page.element("Trees")), html.toByteArray())
            assertEquals(value, result.payload)
            assertEquals(12, result.additions.single().line)
            assertEquals(PlaceKind.ATTRIBUTE, find(result).first { it.value == value }.place.kind)
            assertFalse(value in String(result.data))
        }
    }

    @Test
    fun dataAttributeDoesNotReplace() {
        val source = "<html><body><p data-ref=a data-key=b>Hello there</p></body></html>"
        val page = open(source)
        val result = check(page.hide(secret(onion), HideMethod.DATA, page.element("Hello")), source.toByteArray())
        assertEquals("a", Jsoup.parse(String(result.data)).selectFirst("p")!!.attr("data-ref"))
    }

    @Test
    fun onclick() {
        val page = open(html)
        val result = check(page.hide(secret(onion), HideMethod.ONCLICK, page.element("Trees")), html.toByteArray())
        assertEquals("http://$onion/", result.payload)
        assertTrue(Jsoup.parse(String(result.data)).getElementById("first")!!.attr("onclick").startsWith("location.href=atob('"))
        check(page.hide(secret("https://example.com/a?b=1&c=2"), HideMethod.ONCLICK, page.element("Trees")), html.toByteArray())
        assertError(HideError.TAKEN) { page.hide(secret(onion), HideMethod.ONCLICK, page.element("More")) }
        assertError(HideError.NOT_ADDRESS) { page.hide(secret(text), HideMethod.ONCLICK, page.element("Trees")) }
    }

    @Test
    fun zoneOnImage() {
        val page = open(html)
        val image = page.images.single()
        assertEquals(200, image.width)
        assertEquals(100, image.height)
        for (value in listOf(onion, "https://example.com/a?b=1&c=2", "https://example.com/a#part")) {
            val result = check(page.hide(secret(value), HideMethod.AREA, image, Zone(10, 20, 60, 70)), html.toByteArray())
            val document = Jsoup.parse(String(result.data))
            val name = document.selectFirst("img")!!.attr("usemap").removePrefix("#")
            val area = document.selectFirst("map[name=$name] area")!!
            assertEquals("10,20,60,70", area.attr("coords"))
            assertEquals(result.payload, area.attr("href"))
        }
        assertError(HideError.NOT_ADDRESS) { page.hide(secret(text), HideMethod.AREA, image, Zone(1, 1, 9, 9)) }
        val taken = open("<html><body><img src=a.png usemap='#a'></body></html>")
        assertError(HideError.TAKEN) { taken.hide(secret(onion), HideMethod.AREA, taken.images.single(), Zone(1, 1, 9, 9)) }
    }

    @Test
    fun comments() {
        val page = open(html)
        for (value in listOf(onion, text, "Среща в осем вечерта до стария мост")) {
            val plain = check(page.hide(secret(value), HideMethod.COMMENT), html.toByteArray())
            assertTrue("<!-- $value -->\n</body>" in String(plain.data))
            val coded = check(page.hide(secret(value), HideMethod.COMMENT_BASE64), html.toByteArray())
            assertEquals(PlaceKind.COMMENT, find(coded).first { it.value == value }.place.kind)
        }
        assertError(HideError.DASHES) { page.hide(secret("come here --> now"), HideMethod.COMMENT) }
        check(page.hide(secret("come to the old bridge --> now"), HideMethod.COMMENT_BASE64), html.toByteArray())
    }

    /** A page that ends inside a script has no place for a comment. */
    @Test
    fun noPlaceForComment() {
        val page = open("<html><body><p>Hello</p><script>var a = 1;")
        assertError(HideError.NO_PLACE) { page.hide(secret(onion), HideMethod.COMMENT) }
    }

    @Test
    fun whitespaceInPage() {
        val page = open(html)
        val before = Jsoup.parse(html)
        for (value in listOf(onion, text, "Среща в осем вечерта до стария мост")) {
            val result = check(page.hide(secret(value), HideMethod.WHITESPACE), html.toByteArray())
            // Every line except the ones inside a tag, <pre>, <textarea>, <script> and <style>.
            assertEquals(listOf(1, 2, 3, 6, 7, 8, 11, 12, 16, 17, 18, 21, 22, 23, 27, 28, 29, 30), result.additions.map { it.line })
            assertTrue(result.additions.all { a -> a.text.isNotEmpty() && a.text.length % 8 == 0 && a.text.all { it == ' ' || it == '\t' } })
            assertEquals(PlaceKind.WHITESPACE_ENDS, find(result).first { it.value == value }.place.kind)
            val after = Jsoup.parse(String(result.data))
            assertEquals(before.text(), after.text())
            for (tag in listOf("pre", "textarea", "script", "style")) assertEquals(before.selectFirst(tag)!!.let { it.wholeText() + it.data() }, after.selectFirst(tag)!!.let { it.wholeText() + it.data() })
            assertEquals("two\nlines", after.selectFirst("h1")!!.attr("title"))
        }
    }

    @Test
    fun whitespaceInText() {
        val many = (1..100).joinToString("\r\n") { "Line number $it of the story" }
        val dirty = (1..100).joinToString("\n") { if (it % 7 == 0) "Line $it  \t " else "Line $it" }
        val allDirty = (1..5).joinToString("\n") { "Line $it \t" }
        for (source in listOf(many, dirty, allDirty, "One line", "One line\n", "\n\n\n")) for (value in listOf(onion, "http://$onion/a")) {
            val page = open(source)
            assertFalse(page.isHtml)
            check(page.hide(secret(value), HideMethod.WHITESPACE), source.toByteArray())
        }
        // One letter on a line, when there are enough lines.
        assertEquals(onion.length, open(many).hide(secret(onion), HideMethod.WHITESPACE).additions.size)
        // Space is 1, tab is 0.
        val first = open(many).hide(secret("Abcdefgh"), HideMethod.WHITESPACE).additions.first()
        assertEquals("\t \t\t\t\t\t ", first.text)
        assertEquals(1, first.line)
    }

    @Test
    fun onlyWhitespaceInText() {
        val page = open("Just a text")
        for (method in HideMethod.entries) if (method != HideMethod.WHITESPACE) assertError(HideError.NOT_HTML) { page.hide(secret(onion), method) }
    }

    @Test
    fun encodingStays() {
        val old = html.replace("utf-8", "windows-1251")
        val page = open(old, cp1251)
        val value = "Среща в осем вечерта до стария мост"
        for (method in listOf(HideMethod.COMMENT, HideMethod.COMMENT_BASE64, HideMethod.WHITESPACE)) check(page.hide(secret(value), method), old.toByteArray(cp1251))
        assertError(HideError.ENCODING) { page.hide(secret("日本語 text in the page"), HideMethod.COMMENT) }

        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + html.toByteArray()
        val utf16 = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + html.toByteArray(Charsets.UTF_16LE)
        // A broken letter in a UTF-8 page.
        val broken = html.replace("Trees", "Tr\u0001s").toByteArray().also { it[it.indexOf(1)] = 0xC3.toByte() }
        for (data in listOf(bom, utf16, broken)) {
            val file = HidePage.open(data)!!
            for (method in listOf(HideMethod.COMMENT, HideMethod.WHITESPACE)) check(file.hide(secret(value), method), data)
            check(file.hide(secret(onion), HideMethod.DATA, file.element("One")), data)
        }
    }

    @Test
    fun baseForDownloadedCopy() {
        val page = HidePage.open(html.toByteArray(), "text/html", "https://site.test/dir/page?a=1&b=2")!!
        assertTrue(page.canAddBase)
        val result = check(page.hide(secret(onion), HideMethod.COMMENT, addBase = true), html.toByteArray())
        assertEquals("https://site.test/dir/page?a=1&b=2", Jsoup.parse(String(result.data)).selectFirst("head > base")!!.attr("href"))
        assertEquals(2, result.additions.size)
        assertFalse(HidePage.open("<html><head><base href='/x/'></head></html>".toByteArray(), "", "https://site.test/")!!.canAddBase)
        assertFalse(open(html).canAddBase)
        // Also in a page without <head>.
        val bare = "<!DOCTYPE html><p>Hello</p>"
        val copy = HidePage.open(bare.toByteArray(), "", "https://site.test/")!!
        check(copy.hide(secret(onion), HideMethod.WHITESPACE, addBase = true), bare.toByteArray())
    }

    @Test
    fun notFoundIsSaid() {
        assertEquals(Verdict.NOT_FOUND, HideCheck.check(html.toByteArray(), onion, JdkReader) {})
        val page = open(html)
        val other = page.hide(secret(TestImages.address()), HideMethod.COMMENT)
        assertEquals(Verdict.NOT_FOUND, HideCheck.check(other.data, onion, JdkReader) {})
    }

    @Test
    fun secrets() {
        assertEquals(onion, Secret.of("  $onion\n").text)
        assertEquals("http://$onion/", Secret.of(onion).link)
        assertEquals(onion, Secret.of(onion.removeSuffix(".onion")).text)
        val wrong = (if (onion[0] == 'a') "b" else "a") + onion.drop(1)
        assertEquals(OnionCheck.WrongChecksum, Secret.of(wrong).wrong)
        assertEquals(OnionCheck.WrongChecksum, Secret.of("go to $wrong now").wrong)
        assertNotNull(Secret.of("http://abc.onion/").wrong)
        assertNull(Secret.of("go to $onion now").wrong)
        assertNull(Secret.of("go to $onion now").link)
        assertNull(Secret.of(text).link)
        assertNull(Secret.of("example.com").link)
        assertEquals("https://example.com/", Secret.of("https://example.com").link)
    }

    /** Some keyboards put a space after the dot by themselves. */
    @Test
    fun spaceInsideAddress() {
        for (broken in listOf(onion.replace(".onion", ". Onion"), onion.replace(".onion", " .onion"), "go to http://" + onion.replace(".", ". ") + " now")) {
            assertEquals(broken, " ", (Secret.of(broken).wrong as OnionCheck.BadCharacters).characters.single().text)
        }
        assertNull(Secret.of("Tor uses names that end in .onion today").wrong)
        assertNull(Secret.of("I like soup. Onion is good").wrong)
    }

    @Test
    fun elementsToChoose() {
        val labels = open(html).elements.map { it.label }
        assertTrue(labels.any { it.startsWith("<p id=\"first\">") && "Trees and flowers." in it })
        assertFalse(labels.any { it.startsWith("<script") || it.startsWith("<head") || it.startsWith("<style") })
    }
}
