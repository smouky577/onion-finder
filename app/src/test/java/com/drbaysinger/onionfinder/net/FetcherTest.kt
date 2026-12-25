package com.drbaysinger.onionfinder.net

import com.drbaysinger.onionfinder.net.TestServer.Companion.ok
import com.drbaysinger.onionfinder.net.TestServer.Companion.redirect
import com.drbaysinger.onionfinder.scan.TestImages
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CancellationException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.GZIPOutputStream
import kotlin.concurrent.thread
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class FetcherTest {
    private val onion = TestImages.address()
    private val looked = CopyOnWriteArrayList<String>()

    /** Only the test server on this computer is allowed; "site.test" leads to it. */
    private fun fetcher(tor: Int = closedPort(), timeout: Long = 5000) = Fetcher(tor, timeout, timeout, isAllowed = { it.hostAddress == "127.0.0.1" }) { name ->
        looked += name
        listOf(InetAddress.getByName(if (name == "inside.test") "192.168.1.1" else "127.0.0.1"))
    }

    private fun closedPort() = ServerSocket(0).use { it.localPort }

    private fun error(expected: NetError, block: () -> Unit): NetException {
        try { block() } catch (e: NetException) { assertEquals(expected, e.error); return e }
        fail("no $expected")
        throw AssertionError()
    }

    @Test
    fun downloadsExactBytes() {
        val data = ByteArray(300_000) { (it * 31).toByte() }
        TestServer { _, out -> out.ok(data, "image/png") }.use { server ->
            val got = fetcher().fetch("http://site.test:${server.port}/a?b=1", viaTor = false, allowHttp = true)
            assertArrayEquals(data, got.data)
            assertEquals("image/png", got.contentType)
            assertFalse(got.viaTor)
            assertEquals(listOf("/a?b=1"), server.paths)
            assertTrue(server.headers.none { it.startsWith("Cookie", true) || it.startsWith("Referer", true) })
        }
    }

    @Test
    fun errorPageIsAlsoGiven() = TestServer { _, out -> out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 4\r\nConnection: close\r\n\r\nlost".toByteArray()) }.use {
        val got = fetcher().fetch("http://site.test:${it.port}/", viaTor = false, allowHttp = true)
        assertEquals(404, got.status)
        assertEquals("lost", String(got.data))
    }

    @Test
    fun sizeLimit() {
        TestServer { path, out ->
            when (path) {
                "/announced" -> out.write("HTTP/1.1 200 OK\r\nContent-Length: 99999999\r\n\r\n".toByteArray())
                "/exact" -> out.ok(ByteArray(1000))
                "/packed" -> {
                    val packed = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(ByteArray(5_000_000)) } }.toByteArray()
                    out.ok(packed, extra = "Content-Encoding: gzip\r\n")
                }
                else -> { out.write("HTTP/1.1 200 OK\r\nConnection: close\r\n\r\n".toByteArray()); repeat(100) { out.write(ByteArray(1000)) } }
            }
        }.use { server ->
            fun get(path: String) = fetcher().fetch("http://site.test:${server.port}$path", viaTor = false, allowHttp = true, maxBytes = 1000)
            assertEquals(1000, get("/exact").data.size)
            for (path in listOf("/announced", "/endless", "/packed")) error(NetError.TOO_BIG) { get(path) }
        }
    }

    @Test
    fun silentSite() = TestServer { _, _ -> Thread.sleep(5000) }.use {
        val start = System.nanoTime()
        error(NetError.TIMEOUT) { fetcher(timeout = 300).fetch("http://site.test:${it.port}/", viaTor = false, allowHttp = true) }
        assertTrue((System.nanoTime() - start) / 1_000_000 < 3000)
    }

    /** One byte from time to time must also end. */
    @Test
    fun siteThatNeverEnds() = TestServer { _, out ->
        out.write("HTTP/1.1 200 OK\r\nConnection: close\r\n\r\n".toByteArray())
        repeat(100) { out.write(1); out.flush(); Thread.sleep(100) }
    }.use {
        error(NetError.TIMEOUT) { fetcher(timeout = 200).fetch("http://site.test:${it.port}/", viaTor = false, allowHttp = true) }
        Unit
    }

    @Test
    fun redirects() = TestServer { path, out -> path.drop(1).toInt().let { if (it == 0) out.ok("end".toByteArray()) else out.redirect("/${it - 1}") } }.use { server ->
        val got = fetcher().fetch("http://site.test:${server.port}/5", viaTor = false, allowHttp = true)
        assertEquals("end", String(got.data))
        assertTrue(got.url.endsWith("/0"))
        error(NetError.REDIRECTS) { fetcher().fetch("http://site.test:${server.port}/6", viaTor = false, allowHttp = true) }
        Unit
    }

    @Test
    fun localAddressesAreRefused() {
        val real = Fetcher(closedPort())
        for (host in listOf("127.0.0.1", "127.1", "2130706433", "localhost", "a.localhost", "printer.local", "10.0.0.1", "192.168.1.1", "172.16.5.5", "169.254.169.254", "100.64.0.1", "0.0.0.0", "[::1]", "[fe80::1]", "[fd00::1]", "[::ffff:192.168.0.1]", "[64:ff9b::a00:1]"))
            for (tor in listOf(false, true)) error(NetError.LOCAL) { real.fetch("https://$host/", viaTor = tor, allowHttp = true) }
        // The port of Orbot is only a proxy, not a link.
        error(NetError.LOCAL) { real.fetch("http://127.0.0.1:9050/", viaTor = false, allowHttp = true) }
    }

    /** The name looks ordinary, but the DNS says that it is in the home network. */
    @Test
    fun localAddressBehindName() {
        error(NetError.LOCAL) { fetcher().fetch("https://inside.test/", viaTor = false, allowHttp = true) }
        TestServer { path, out -> out.redirect(if (path == "/n") "http://inside.test/" else "http://192.168.1.1/") }.use { server ->
            for (path in listOf("/n", "/a")) error(NetError.LOCAL) { fetcher().fetch("http://site.test:${server.port}$path", viaTor = false, allowHttp = true) }
        }
    }

    @Test
    fun publicAddresses() {
        for (a in listOf("8.8.8.8", "172.32.0.1", "100.128.0.1", "2606:4700::1111", "64:ff9b::808:808")) assertTrue(a, PublicAddress.isPublic(InetAddress.getByName(a)))
    }

    @Test
    fun httpAsksFirst() {
        error(NetError.ASK_HTTP) { fetcher().fetch("http://site.test/", viaTor = false, allowHttp = false) }
        assertEquals(emptyList<String>(), looked)
        error(NetError.ASK_HTTP) { fetcher().fetch("http://site.test/", viaTor = true, allowHttp = false) }
    }

    @Test
    fun onionGoesByNameThroughTor() = TestServer { _, out -> out.ok("inside".toByteArray()) }.use { site ->
        FakeTor(site.port).use { tor ->
            val got = fetcher(tor.port).fetch("$onion/x", viaTor = false, allowHttp = false)
            assertEquals("inside", String(got.data))
            assertTrue(got.viaTor)
            assertEquals(listOf(onion), tor.names)
            assertEquals(emptyList<String>(), looked)
        }
    }

    /** After a .onion link everything stays in Tor, so that an ordinary site does not see the address of the phone. */
    @Test
    fun torStaysOnAfterRedirect() = TestServer { path, out -> if (path == "/x") out.redirect("http://site.test/y") else out.ok("y".toByteArray()) }.use { site ->
        FakeTor(site.port).use { tor ->
            val ask = error(NetError.ASK_HTTP) { fetcher(tor.port).fetch("http://$onion/x", viaTor = false, allowHttp = false) }
            assertEquals("http://site.test/y", ask.url)
            assertTrue(fetcher(tor.port).fetch("http://$onion/x", viaTor = false, allowHttp = true).viaTor)
            assertTrue("site.test" in tor.names)
            assertEquals(emptyList<String>(), looked)
        }
    }

    @Test
    fun ordinarySiteThatLeadsToOnion() = TestServer { path, out -> if (path == "/a") out.redirect("http://$onion/b") else out.ok("b".toByteArray()) }.use { site ->
        error(NetError.NO_TOR) { fetcher().fetch("http://site.test:${site.port}/a", viaTor = false, allowHttp = true) }
        FakeTor(site.port).use { tor ->
            assertTrue(fetcher(tor.port).fetch("http://site.test:${site.port}/a", viaTor = false, allowHttp = true).viaTor)
            assertEquals(listOf(onion), tor.names)
        }
        assertFalse(looked.any { "onion" in it })
    }

    @Test
    fun noTorNoOnion() {
        for (link in listOf(onion, "http://$onion/", "https://www.$onion:81/", "http://$onion./", "http://${onion.uppercase()}/")) error(NetError.NO_TOR) { fetcher().fetch(link, viaTor = false, allowHttp = true) }
        // Something else listens on the port.
        TestServer { _, out -> out.ok(ByteArray(3)) }.use { other -> error(NetError.NO_TOR) { fetcher(other.port).fetch(onion, viaTor = false, allowHttp = true) } }
        assertEquals(emptyList<String>(), looked)
    }

    @Test
    fun wrongOnionIsNotAsked() {
        error(NetError.BAD_ONION) { fetcher().fetch("http://abc.onion/", viaTor = false, allowHttp = true) }
        assertEquals(emptyList<String>(), looked)
    }

    @Test
    fun links() {
        assertEquals("https://site.test/a", Fetcher.parse(" site.test/a ").toString())
        assertEquals("https://site.test/?u=http://x.test/", Fetcher.parse("site.test?u=http://x.test/").toString())
        assertEquals("http://$onion/", Fetcher.parse(onion).toString())
        for (bad in listOf("", "file:///etc/hosts", "ftp://site.test/", "content://a/b", "two words")) assertNull(bad, Fetcher.parse(bad))
    }

    @Test
    fun stop() = TestServer { _, _ -> Thread.sleep(5000) }.use { server ->
        val fetcher = fetcher(timeout = 5000)
        thread { Thread.sleep(300); fetcher.stop() }
        val start = System.nanoTime()
        try { fetcher.fetch("http://site.test:${server.port}/", viaTor = false, allowHttp = true); fail() } catch (_: CancellationException) { }
        assertTrue((System.nanoTime() - start) / 1_000_000 < 3000)
    }
}
