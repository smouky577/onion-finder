package com.drbaysinger.onionfinder.net

import java.io.Closeable
import java.io.DataInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** A web server on this computer. [answer] gets the path and writes the whole answer. */
class TestServer(private val answer: (String, OutputStream) -> Unit) : Closeable {
    private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    val port get() = socket.localPort
    val paths = CopyOnWriteArrayList<String>()
    val headers = CopyOnWriteArrayList<String>()

    init {
        thread(isDaemon = true) {
            while (true) {
                val client = try { socket.accept() } catch (_: Exception) { break }
                thread(isDaemon = true) { try { client.use(::serve) } catch (_: Exception) { } }
            }
        }
    }

    private fun serve(client: Socket) {
        val lines = generateSequence { readLine(client.getInputStream()) }.takeWhile { it.isNotEmpty() }.toList()
        val path = lines.first().split(' ')[1]
        paths += path
        headers += lines.drop(1)
        answer(path, client.getOutputStream())
        client.getOutputStream().flush()
    }

    private fun readLine(input: InputStream): String? {
        val line = StringBuilder()
        while (true) when (val c = input.read()) {
            -1 -> return null
            '\n'.code -> return line.toString().trimEnd('\r')
            else -> line.append(c.toChar())
        }
    }

    override fun close() = socket.close()

    companion object {
        fun OutputStream.ok(data: ByteArray, type: String = "text/html", extra: String = "") =
            write("HTTP/1.1 200 OK\r\nContent-Type: $type\r\n${extra}Content-Length: ${data.size}\r\nConnection: close\r\n\r\n".toByteArray() + data)

        fun OutputStream.redirect(to: String) = write("HTTP/1.1 302 Found\r\nLocation: $to\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
    }
}

/** Behaves like the proxy of Orbot, but every name leads to [target] on this computer. [names] is what it was asked for. */
class FakeTor(private val target: Int) : Closeable {
    private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    val port get() = socket.localPort
    val names = CopyOnWriteArrayList<String>()

    init {
        thread(isDaemon = true) {
            while (true) {
                val client = try { socket.accept() } catch (_: Exception) { break }
                thread(isDaemon = true) { try { client.use(::serve) } catch (_: Exception) { } }
            }
        }
    }

    private fun serve(client: Socket) {
        val input = DataInputStream(client.getInputStream())
        val out = client.getOutputStream()
        check(input.read() == 5)
        input.readFully(ByteArray(input.read()))
        out.write(byteArrayOf(5, 0))
        val head = ByteArray(4)
        input.readFully(head)
        names += when (head[3].toInt()) {
            3 -> String(ByteArray(input.read()).also(input::readFully))
            1 -> "number " + ByteArray(4).also(input::readFully).joinToString(".")
            else -> "other"
        }
        input.readUnsignedShort()
        out.write(byteArrayOf(5, 0, 0, 1, 0, 0, 0, 0, 0, 0))
        Socket("127.0.0.1", target).use { site ->
            thread(isDaemon = true) { try { input.copyTo(site.getOutputStream()) } catch (_: Exception) { } }
            site.getInputStream().copyTo(out)
        }
    }

    override fun close() = socket.close()
}
