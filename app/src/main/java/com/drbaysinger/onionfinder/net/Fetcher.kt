package com.drbaysinger.onionfinder.net

import com.drbaysinger.onionfinder.onion.OnionAddress
import com.drbaysinger.onionfinder.onion.OnionCheck
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InterruptedIOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.UnknownHostException
import java.util.concurrent.CancellationException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

enum class NetError { BAD_LINK, BAD_ONION, LOCAL, NO_TOR, TOO_BIG, TIMEOUT, REDIRECTS, NOT_FOUND, NOT_SECURE, ASK_HTTP, FAILED }

/** [url] is the link that caused it: after a redirect it is not the one that was given. */
class NetException(val error: NetError, val url: String, cause: Throwable? = null) : IOException(error.name, cause)

/** [url] is the final link, after the redirects. [status] may be an error: such a page is searched too. */
class Fetched(val url: String, val status: Int, val contentType: String, val data: ByteArray, val viaTor: Boolean)

/**
 * Downloads one link at a time. Nothing is written to disk, no cookies are kept.
 * A .onion name never leaves without Tor: it goes to the SOCKS proxy as a name and is not looked up in DNS.
 */
class Fetcher(
    private val torPort: Int = TOR_PORT,
    private val timeoutMs: Long = 20_000,
    private val torTimeoutMs: Long = 60_000,
    private val isAllowed: (InetAddress) -> Boolean = PublicAddress::isPublic,
    private val lookup: (String) -> List<InetAddress> = { InetAddress.getAllByName(it).toList() },
) {
    @Volatile private var stopped = false

    private val direct: OkHttpClient = client(Proxy.NO_PROXY, timeoutMs)
        // OkHttp connects exactly to the addresses returned here, so they cannot change after the check.
        .dns(object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                if (isOnionHost(hostname)) throw NetException(NetError.NO_TOR, hostname)
                val found = this@Fetcher.lookup(hostname)
                if (!found.all(isAllowed)) throw NetException(NetError.LOCAL, hostname)
                return found
            }
        }).build()

    private val tor: OkHttpClient = client(Proxy(Proxy.Type.SOCKS, InetSocketAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), torPort)), torTimeoutMs)
        .dns(object : Dns {
            override fun lookup(hostname: String): List<InetAddress> = throw NetException(NetError.NO_TOR, hostname)
        }).build()

    private fun client(proxy: Proxy, timeout: Long) = OkHttpClient.Builder()
        .proxy(proxy)
        .cookieJar(CookieJar.NO_COOKIES)
        .followRedirects(false) // every redirect is checked here
        .followSslRedirects(false)
        .connectTimeout(timeout, TimeUnit.MILLISECONDS)
        .readTimeout(timeout, TimeUnit.MILLISECONDS)
        .writeTimeout(timeout, TimeUnit.MILLISECONDS)
        // The timeout is for a silent site. This is for one that sends a byte from time to time without an end.
        .callTimeout(timeout * 10, TimeUnit.MILLISECONDS)

    fun stop() {
        stopped = true
        direct.dispatcher.cancelAll()
        tor.dispatcher.cancelAll()
    }

    /**
     * [viaTor] sends everything through Tor; it stays on after a .onion link, also when it redirects to an ordinary site.
     * Without [allowHttp] an http link gives [NetError.ASK_HTTP]. [progress] gets the number of downloaded bytes.
     */
    fun fetch(link: String, viaTor: Boolean, allowHttp: Boolean, maxBytes: Int = MAX_BYTES, progress: (Int) -> Unit = {}): Fetched {
        var url = parse(link) ?: throw NetException(NetError.BAD_LINK, link)
        var useTor = viaTor
        var redirects = 0
        while (true) {
            if (stopped) throw CancellationException()
            val onion = isOnionHost(url.host)
            useTor = useTor || onion
            check(url, onion, allowHttp)
            if (useTor && !isTorRunning()) throw NetException(NetError.NO_TOR, url.toString())
            val request = Request.Builder().url(url).header("User-Agent", "Mozilla/5.0").header("Accept", "*/*").build()
            try {
                (if (useTor) tor else direct).newCall(request).execute().use { response ->
                    val next = if (response.code in redirectCodes) response.header("Location") else null
                    if (next == null) {
                        return Fetched(url.toString(), response.code, response.header("Content-Type").orEmpty(), read(response.body.byteStream(), response.body.contentLength(), maxBytes, url, progress), useTor)
                    }
                    if (++redirects > MAX_REDIRECTS) throw NetException(NetError.REDIRECTS, url.toString())
                    url = url.resolve(next) ?: throw NetException(NetError.BAD_LINK, next)
                }
            } catch (e: IOException) {
                if (stopped) throw CancellationException()
                throw explain(e, url.toString())
            }
        }
    }

    private fun check(url: HttpUrl, onion: Boolean, allowHttp: Boolean) {
        val host = url.host.trimEnd('.')
        if (onion) {
            if (OnionAddress.check(host)?.check != OnionCheck.Valid) throw NetException(NetError.BAD_ONION, url.toString())
            return
        }
        if (host == "localhost" || host.endsWith(".localhost") || host.endsWith(".local")) if (!isAllowed(InetAddress.getLoopbackAddress())) throw NetException(NetError.LOCAL, url.toString())
        // OkHttp does not ask the DNS about numbers. getByName does not ask it either.
        if (':' in host || host.all { it in '0'..'9' || it == '.' }) {
            val literal = try { InetAddress.getByName(host) } catch (_: UnknownHostException) { throw NetException(NetError.BAD_LINK, url.toString()) }
            if (!isAllowed(literal)) throw NetException(NetError.LOCAL, url.toString())
        }
        if (!url.isHttps && !allowHttp) throw NetException(NetError.ASK_HTTP, url.toString())
    }

    /** The limit is for the unpacked data, because a small compressed answer may become gigabytes. */
    private fun read(input: java.io.InputStream, announced: Long, maxBytes: Int, url: HttpUrl, progress: (Int) -> Unit): ByteArray {
        if (announced > maxBytes) throw NetException(NetError.TOO_BIG, url.toString())
        val out = ByteArrayOutputStream(1 shl 16)
        val buffer = ByteArray(1 shl 14)
        while (true) {
            if (stopped) throw CancellationException()
            val count = input.read(buffer)
            if (count < 0) return out.toByteArray()
            if (out.size() + count > maxBytes) throw NetException(NetError.TOO_BIG, url.toString())
            out.write(buffer, 0, count)
            progress(out.size())
        }
    }

    /** Only asks whether a SOCKS5 proxy answers there; it is not possible to know that it is really Orbot. */
    fun isTorRunning(): Boolean = try {
        Socket(Proxy.NO_PROXY).use { socket ->
            socket.connect(InetSocketAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), torPort), 3000)
            socket.soTimeout = 3000
            socket.getOutputStream().write(byteArrayOf(5, 1, 0))
            socket.getInputStream().let { it.read() == 5 && it.read() == 0 }
        }
    } catch (_: IOException) {
        false
    }

    private fun explain(e: IOException, url: String): NetException {
        val all = generateSequence<Throwable>(e) { it.cause }.take(10).flatMap { sequenceOf(it) + it.suppressed.asSequence() }.toList()
        all.filterIsInstance<NetException>().firstOrNull()?.let { return if (it.url.contains("://")) it else NetException(it.error, url, e) }
        return NetException(
            when {
                all.any { it is InterruptedIOException } -> NetError.TIMEOUT
                all.any { it is UnknownHostException } -> NetError.NOT_FOUND
                all.any { it is SSLException } -> NetError.NOT_SECURE
                else -> NetError.FAILED
            },
            url, e,
        )
    }

    companion object {
        const val TOR_PORT = 9050
        const val MAX_BYTES = 20 * 1024 * 1024
        private const val MAX_REDIRECTS = 5
        private val scheme = Regex("^[A-Za-z][A-Za-z0-9+.-]*://")
        private val redirectCodes = setOf(301, 302, 303, 307, 308)

        fun isOnionHost(host: String) = host.trimEnd('.').lowercase().let { it == "onion" || it.endsWith(".onion") }

        /** Without "http://" in front: https, and http for .onion. */
        fun parse(link: String): HttpUrl? {
            val text = link.trim()
            if (scheme.containsMatchIn(text)) return text.toHttpUrlOrNull()
            val url = "https://$text".toHttpUrlOrNull() ?: return null
            return if (isOnionHost(url.host)) "http://$text".toHttpUrlOrNull() else url
        }
    }
}
