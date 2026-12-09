package app.claudewrapper.locked.net

import app.claudewrapper.locked.policy.AllowRule
import app.claudewrapper.locked.policy.Bucket
import app.claudewrapper.locked.policy.EvidenceStatus
import app.claudewrapper.locked.policy.HostPattern
import app.claudewrapper.locked.policy.UrlPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class EgressProxyTest {
    private val policy = UrlPolicy(
        listOf(
            AllowRule(
                id = "test-claude",
                bucket = Bucket.IN_APP_NAVIGATION,
                host = HostPattern.Exact("claude.ai"),
                category = "test",
                reason = "unit test first-party entry",
                evidence = "synthetic JVM test fixture",
                evidenceStatus = EvidenceStatus.OBSERVED_REQUEST,
                primaryDocument = true,
                subresource = true,
                tunnel = true,
            ),
        ),
    )

    private data class Response(val statusLine: String, val body: ByteArray)

    private fun sendConnect(port: Int, request: String, payload: ByteArray = ByteArray(0)): Response {
        Socket().use { s ->
            s.connect(InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 3_000)
            s.soTimeout = 3_000
            val out = s.getOutputStream()
            out.write(request.toByteArray(StandardCharsets.US_ASCII))
            if (payload.isNotEmpty()) out.write(payload)
            out.flush()
            val input = s.getInputStream()
            // Read header lines without BufferedReader read-ahead stealing tunneled payload bytes.
            fun readHeaderLine(): String {
                val line = java.io.ByteArrayOutputStream()
                while (true) {
                    val b = input.read()
                    if (b < 0 || b == '\n'.code) break
                    if (b != '\r'.code) line.write(b)
                    if (line.size() > 1024) break
                }
                return line.toString(StandardCharsets.US_ASCII.name())
            }
            val status = readHeaderLine()
            if (!status.contains(" 200 ")) {
                while (input.read() >= 0) { /* drain refusal headers until EOF */ }
                return Response(status, ByteArray(0))
            }
            readHeaderLine() // blank line after 200 Connection Established
            val buf = ByteArray(payload.size.coerceAtLeast(1))
            var off = 0
            while (off < buf.size) {
                val n = input.read(buf, off, buf.size - off)
                if (n <= 0) break
                off += n
            }
            return Response(status, buf.copyOf(off))
        }
    }

    @Test
    fun allowsListedHostAndPumpsBidirectionalBytesWithHalfClose() {
        val echo = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val serverThread = Thread {
            echo.use { srv ->
                val c = srv.accept()
                c.soTimeout = 2_000
                val inS = c.getInputStream()
                val outS = c.getOutputStream()
                val buf = ByteArray(5)
                var off = 0
                while (off < buf.size) {
                    val n = inS.read(buf, off, buf.size - off)
                    if (n < 0) break
                    off += n
                }
                outS.write(buf.copyOf(off))
                outS.flush()
                runCatching { c.shutdownOutput() }
                c.close()
            }
        }.apply { isDaemon = true; start() }

        val dialCount = AtomicInteger()
        val dialer = EgressProxy.Dialer { _, _, _ ->
            dialCount.incrementAndGet()
            Socket().apply { connect(InetSocketAddress("127.0.0.1", echo.localPort), 2_000) }
        }
        EgressProxy(policy, dialer = dialer).use { proxy ->
            val port = proxy.start()
            val resp = sendConnect(
                port,
                "CONNECT claude.ai:443 HTTP/1.1\r\nHost: claude.ai:443\r\n\r\n",
                "hello".toByteArray(StandardCharsets.US_ASCII),
            )
            assertTrue(resp.statusLine, resp.statusLine.contains(" 200 "))
            assertEquals("hello", String(resp.body, StandardCharsets.US_ASCII))
            assertEquals(1, dialCount.get())
        }
        serverThread.join(2_000)
    }

    @Test
    fun refusesUnlistedHostNon443UserinfoAndHostMismatchWithoutDialing() {
        val dials = AtomicInteger()
        val dialer = EgressProxy.Dialer { _, _, _ -> dials.incrementAndGet(); Socket() }
        // refusalLogCapacity = 2 exercises both addLast and removeFirst ring eviction on real 403s.
        EgressProxy(policy, dialer = dialer, refusalLogCapacity = 2).use { proxy ->
            val port = proxy.start()
            val cases = listOf(
                "CONNECT evil.example:443 HTTP/1.1\r\n\r\n" to " 403 ",
                "CONNECT claude.ai.evil.com:443 HTTP/1.1\r\n\r\n" to " 403 ",
                "CONNECT claude.ai@evil.example:443 HTTP/1.1\r\n\r\n" to " 403 ",
                "CONNECT claude.ai:80 HTTP/1.1\r\n\r\n" to " 403 ",
                "GET http://claude.ai/ HTTP/1.1\r\nHost: claude.ai\r\n\r\n" to " 405 ",
                "CONNECT claude.ai:443 HTTP/1.1\r\nHost: evil.example:443\r\n\r\n" to " 400 ",
                "CONNECT claude.ai:443\n\n" to " 400 ",
            )
            for ((req, expected) in cases) {
                val r = sendConnect(port, req)
                assertTrue("$req -> ${r.statusLine}", r.statusLine.contains(expected))
            }
            assertEquals(0, dials.get())
            val m = proxy.metrics()
            assertTrue(m.refused >= 5)
            assertTrue(m.malformed >= 2)
            assertEquals(2, m.recentRefusals.size)
            assertTrue(m.recentRefusals.none { it.contains('@') })
        }
    }

    @Test
    fun oversizedHeadersAreRejectedWithoutDialing() {
        val dials = AtomicInteger()
        val dialer = EgressProxy.Dialer { _, _, _ -> dials.incrementAndGet(); Socket() }
        EgressProxy(policy, dialer = dialer, maxHeaderBytes = 256).use { proxy ->
            val port = proxy.start()
            val big = "CONNECT claude.ai:443 HTTP/1.1\r\nX-Pad: " + "a".repeat(600) + "\r\n\r\n"
            val r = sendConnect(port, big)
            assertTrue(r.statusLine.contains(" 400 "))
            assertEquals(0, dials.get())
        }
    }

    @Test
    fun capacityCapReturns503BeforeHandshakeWorkAndCloseUnblocksActivePumps() {
        val releaseUpstream = CountDownLatch(1)
        val upstreamClosed = CountDownLatch(1)
        val srv = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val t = Thread {
            srv.use { s ->
                val c = s.accept()
                releaseUpstream.await(2, TimeUnit.SECONDS)
                // Block reading until proxy.close() closes our tracked upstream socket.
                try {
                    while (c.getInputStream().read() >= 0) Unit
                } catch (_: Exception) {
                } finally {
                    upstreamClosed.countDown()
                    runCatching { c.close() }
                }
            }
        }.apply { isDaemon = true; start() }

        val dialer = EgressProxy.Dialer { _, _, _ ->
            Socket().apply { connect(InetSocketAddress("127.0.0.1", srv.localPort), 2_000) }
        }
        val proxy = EgressProxy(
            policy,
            dialer = dialer,
            maxConcurrentTunnels = 1,
            maxWorkerThreads = 4,
            idleTimeoutMs = 30_000,
        )
        val port = proxy.start()
        val heldClient = Socket()
        heldClient.connect(InetSocketAddress("127.0.0.1", port), 2_000)
        heldClient.soTimeout = 3_000
        heldClient.getOutputStream().write("CONNECT claude.ai:443 HTTP/1.1\r\n\r\n".toByteArray(StandardCharsets.US_ASCII))
        heldClient.getOutputStream().flush()
        val reader = BufferedReader(InputStreamReader(heldClient.getInputStream(), StandardCharsets.US_ASCII))
        assertTrue(reader.readLine().contains(" 200 "))
        reader.readLine()

        // Wait until the active tunnel registers before testing the cap.
        val deadline = System.currentTimeMillis() + 2_000
        while (proxy.metrics().activeTunnels < 1 && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertEquals(1, proxy.metrics().activeTunnels)

        val second = sendConnect(port, "CONNECT claude.ai:443 HTTP/1.1\r\n\r\n")
        assertTrue(second.statusLine, second.statusLine.contains(" 503 "))
        assertTrue(proxy.metrics().overCapacity >= 1)

        releaseUpstream.countDown()
        proxy.close()
        assertTrue("close() must unblock active pumps", upstreamClosed.await(2, TimeUnit.SECONDS))
        assertEquals(0, proxy.metrics().activeTunnels)
        runCatching { heldClient.close() }
        t.join(2_000)
    }
}
