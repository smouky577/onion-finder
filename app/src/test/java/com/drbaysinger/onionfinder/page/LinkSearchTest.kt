package com.drbaysinger.onionfinder.page

import com.drbaysinger.onionfinder.net.FakeTor
import com.drbaysinger.onionfinder.net.Fetcher
import com.drbaysinger.onionfinder.net.NetError
import com.drbaysinger.onionfinder.net.TestServer
import com.drbaysinger.onionfinder.net.TestServer.Companion.ok
import com.drbaysinger.onionfinder.onion.OnionCheck
import com.drbaysinger.onionfinder.scan.FileType
import com.drbaysinger.onionfinder.scan.JdkReader
import com.drbaysinger.onionfinder.scan.PlaceKind
import com.drbaysinger.onionfinder.scan.TestImages
import java.net.InetAddress
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The whole way from the link to the findings, with a made-up site on this computer. */
class LinkSearchTest {
    private val inScript = TestImages.address()
    private val inPicture = TestImages.address()
    private val picture = TestImages.image("png") + inPicture.toByteArray()

    private fun site() = TestServer { path, out ->
        when (path) {
            "/" -> out.ok("""<html><head><link rel=stylesheet href=/s.css><script src=/a.js></script><script src=/none.js></script></head>
                <body><p>Hello</p><img src=/p.png><img src=/lost.png><img src="http://other.test/q.png"></body></html>""".toByteArray())
            "/a.js" -> out.ok("var a = '$inScript'".toByteArray(), "text/javascript")
            "/s.css" -> out.ok("p { color: red }".toByteArray(), "text/css")
            "/p.png", "/q.png", "/wrong.txt" -> out.ok(picture, "text/plain")
            else -> out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 4\r\nConnection: close\r\n\r\nlost".toByteArray())
        }
    }

    private fun search(tor: Int = 1) = LinkSearch(Fetcher(tor, 3000, 3000, isAllowed = { true }) { listOf(InetAddress.getByName("127.0.0.1")) }, JdkReader)

    @Test
    fun pageFilesAndImages() = site().use { server ->
        val base = "http://site.test:${server.port}"
        val result = search().open("$base/", viaTor = false, allowHttp = true) { _, _ -> }
        val found = result.page!!.findings.single()
        assertEquals(OnionCheck.Valid, found.onion)
        assertEquals("$base/a.js", found.place.file)
        assertEquals(2, result.files)
        assertEquals(1, result.missingFiles)
        assertEquals(listOf("$base/p.png", "$base/lost.png", "http://other.test/q.png"), result.page.images)
        // The images wait to be chosen.
        assertEquals(setOf("/", "/s.css", "/a.js", "/none.js"), server.paths.toSet())

        val image = search().image("$base/p.png", viaTor = false, allowHttp = true) {}
        assertNull(image.error)
        val address = image.findings.first()
        assertTrue(inPicture in address.value)
        assertEquals("p.png", address.place.file)
        // Kept for the views.
        assertArrayEquals(picture, image.data)
        assertEquals(PlaceKind.TRAILING, address.place.kind)
        assertEquals(NetError.NOT_FOUND, search().image("$base/lost.png", viaTor = false, allowHttp = true) {}.error)
    }

    /** The type is known by the content: neither the name nor the server is trusted. */
    @Test
    fun imageWithWrongName() = site().use { server ->
        val result = search().open("http://site.test:${server.port}/wrong.txt", viaTor = false, allowHttp = true) { _, _ -> }
        assertEquals(FileType.PNG, result.file!!.type)
        assertTrue(inPicture in result.file.findings.first().value)
        assertArrayEquals(picture, result.image)
    }

    /** From a .onion page also the files and the images of other sites come through Tor. */
    @Test
    fun onionPage() = site().use { server ->
        FakeTor(server.port).use { tor ->
            val onion = TestImages.address()
            val result = search(tor.port).open(onion, viaTor = false, allowHttp = false) { _, _ -> }
            assertTrue(result.viaTor)
            assertEquals(2, result.files)
            assertEquals(NetError.ASK_HTTP, search(tor.port).image("http://other.test/q.png", result.viaTor, allowHttp = false) {}.error)
            assertNull(search(tor.port).image("http://other.test/q.png", result.viaTor, allowHttp = true) {}.error)
            assertEquals(setOf(onion, "other.test"), tor.names.toSet())
        }
    }
}
