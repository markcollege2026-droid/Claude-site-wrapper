package app.claudewrapper.locked.net

import app.claudewrapper.locked.policy.AllowDecision
import app.claudewrapper.locked.policy.Surface
import app.claudewrapper.locked.policy.UrlPolicy
import java.io.Closeable
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.Semaphore
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Loopback-only HTTP `CONNECT host:443` proxy used via AndroidX `ProxyController` so WebSockets and
 * any traffic that bypasses `WebViewClient.shouldInterceptRequest` still pass [UrlPolicy] (F-02).
 *
 * Hardening over the reference (F-09):
 * - Bounded worker pool AND semaphore permits acquired before any handshake or DNS work.
 * - IPv4 loopback bind only; non-loopback peers refused.
 * - Header size / line / read timeouts; post-handshake idle timeout; half-close on EOF.
 * - Every accepted client socket and dialed upstream socket is tracked and closed on [close],
 *   which unblocks pumping threads immediately.
 * - No direct fallback is ever configured in `ProxyBinding`; if this proxy is down, traffic fails closed.
 */
class EgressProxy(
    private val policy: UrlPolicy,
    private val dialer: Dialer = Dialer.System,
    private val maxConcurrentTunnels: Int = 24,
    private val maxWorkerThreads: Int = maxConcurrentTunnels * 2,
    private val handshakeTimeoutMs: Int = 6_000,
    private val connectTimeoutMs: Int = 10_000,
    private val idleTimeoutMs: Int = 120_000,
    private val maxHeaderBytes: Int = 16_384,
    private val maxHeaderLines: Int = 64,
    private val refusalLogCapacity: Int = 32,
) : Closeable {

    fun interface Dialer {
        @Throws(IOException::class)
        fun dial(host: String, port: Int, timeoutMs: Int): Socket

        object System : Dialer {
            override fun dial(host: String, port: Int, timeoutMs: Int): Socket =
                Socket().apply { connect(InetSocketAddress(host, port), timeoutMs) }
        }
    }

    data class MetricsSnapshot(
        val accepted: Long,
        val allowed: Long,
        val refused: Long,
        val overCapacity: Long,
        val malformed: Long,
        val dialFailed: Long,
        val activeTunnels: Int,
        val recentRefusals: List<String>,
    )

    private val closed = AtomicBoolean(false)
    private val permits = Semaphore(maxConcurrentTunnels)
    private val activeTunnels = AtomicInteger(0)
    private val openSockets: MutableSet<Socket> = ConcurrentHashMap.newKeySet()
    // Guarded by synchronized(recentRefusals); wrapping a Deque in synchronizedList broke addLast/removeFirst.
    private val recentRefusals = ArrayDeque<String>()

    private val acceptedCount = AtomicLong()
    private val allowedCount = AtomicLong()
    private val refusedCount = AtomicLong()
    private val overCapacityCount = AtomicLong()
    private val malformedCount = AtomicLong()
    private val dialFailedCount = AtomicLong()

    private val threadCounter = AtomicInteger()
    private val pool = ThreadPoolExecutor(
        2,
        maxWorkerThreads.coerceAtLeast(2),
        20L,
        TimeUnit.SECONDS,
        SynchronousQueue(),
        ThreadFactory { r ->
            Thread(r, "claude-egress-${threadCounter.incrementAndGet()}").apply { isDaemon = true }
        },
    ).apply { allowCoreThreadTimeOut(true) }

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    var boundPort: Int = -1
        private set

    @Throws(IOException::class)
    @Synchronized
    fun start(): Int {
        check(!closed.get()) { "EgressProxy already closed" }
        if (boundPort > 0) return boundPort
        val server = ServerSocket()
        server.reuseAddress = true
        server.bind(InetSocketAddress(InetAddress.getByName(LOOPBACK_V4), 0), 16)
        server.soTimeout = 1_000
        serverSocket = server
        boundPort = server.localPort
        val acceptor = Thread({ acceptLoop(server) }, "claude-egress-accept").apply { isDaemon = true }
        acceptor.start()
        return boundPort
    }

    fun metrics(): MetricsSnapshot = MetricsSnapshot(
        accepted = acceptedCount.get(),
        allowed = allowedCount.get(),
        refused = refusedCount.get(),
        overCapacity = overCapacityCount.get(),
        malformed = malformedCount.get(),
        dialFailed = dialFailedCount.get(),
        activeTunnels = activeTunnels.get(),
        recentRefusals = synchronized(recentRefusals) { recentRefusals.toList() },
    )

    private fun acceptLoop(server: ServerSocket) {
        while (!closed.get()) {
            val client = try {
                server.accept()
            } catch (_: SocketTimeoutException) {
                continue
            } catch (_: IOException) {
                if (closed.get()) break else continue
            }
            if (!client.inetAddress?.isLoopbackAddress.let { it == true }) {
                runCatching { client.close() }
                continue
            }
            acceptedCount.incrementAndGet()
            track(client)
            if (!permits.tryAcquire()) {
                overCapacityCount.incrementAndGet()
                rejectAndClose(client, "503 Service Unavailable", null, "over-capacity")
                continue
            }
            try {
                pool.execute { handleClient(client) }
            } catch (_: RejectedExecutionException) {
                permits.release()
                overCapacityCount.incrementAndGet()
                rejectAndClose(client, "503 Service Unavailable", null, "queue-full")
            }
        }
    }

    private fun handleClient(client: Socket) {
        var upstream: Socket? = null
        var tunnelCounted = false
        try {
            client.soTimeout = handshakeTimeoutMs
            client.tcpNoDelay = true
            val request = readConnectRequest(client.getInputStream())
            if (request == null) {
                malformedCount.incrementAndGet()
                rejectAndClose(client, "400 Bad Request", null, "malformed-or-oversized-connect")
                return
            }
            if (request.method != "CONNECT") {
                refusedCount.incrementAndGet()
                rejectAndClose(client, "405 Method Not Allowed", null, "non-connect-method")
                return
            }
            val decision = policy.evaluateTunnelConnect(request.authority)
            if (decision.denied) {
                refusedCount.incrementAndGet()
                rejectAndClose(client, "403 Forbidden", decision, decision.reason)
                return
            }
            val host = decision.host ?: run {
                refusedCount.incrementAndGet()
                rejectAndClose(client, "403 Forbidden", decision, "missing-host")
                return
            }

            val dialed = try {
                dialer.dial(host, 443, connectTimeoutMs)
            } catch (_: IOException) {
                dialFailedCount.incrementAndGet()
                rejectAndClose(client, "502 Bad Gateway", decision, "dial-failed")
                return
            }
            upstream = dialed
            track(dialed)
            dialed.tcpNoDelay = true

            client.getOutputStream().apply {
                write(CONNECTION_ESTABLISHED)
                flush()
            }
            allowedCount.incrementAndGet()
            activeTunnels.incrementAndGet()
            tunnelCounted = true
            client.soTimeout = idleTimeoutMs
            dialed.soTimeout = idleTimeoutMs

            val upStreamRef = dialed
            val siblingDone = CountDownLatch(1)
            try {
                pool.execute {
                    try {
                        pump(upStreamRef, client)
                    } finally {
                        siblingDone.countDown()
                    }
                }
            } catch (_: RejectedExecutionException) {
                throw IOException("pump-queue-full")
            }
            // Current worker pumps client->upstream. On clean client EOF it half-closes upstream and
            // gives the upstream->client pump a bounded drain window so TLS close/data are not cut off.
            pump(client, upStreamRef)
            if (!closed.get()) siblingDone.await(HALF_CLOSE_DRAIN_MS, TimeUnit.MILLISECONDS)
        } catch (_: IOException) {
            // Timeouts / resets / proxy shutdown close both ends below.
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        } finally {
            closeQuietly(client)
            closeQuietly(upstream)
            if (tunnelCounted) activeTunnels.decrementAndGet()
            permits.release()
        }
    }

    private fun pump(src: Socket, dst: Socket) {
        val buf = ByteArray(16 * 1024)
        try {
            val input = src.getInputStream()
            val output = dst.getOutputStream()
            while (!closed.get()) {
                val n = try {
                    input.read(buf)
                } catch (_: SocketTimeoutException) {
                    break // idle tunnel timeout closes both ends; no infinite thread pinning
                }
                if (n < 0) {
                    // Half-close: let the peer flush remaining bytes / TLS close_notify.
                    runCatching { dst.shutdownOutput() }
                    return
                }
                if (n == 0) continue
                output.write(buf, 0, n)
                output.flush()
            }
        } catch (_: IOException) {
            // Reset or shutdown: closing both sockets unblocks the sibling pump.
        }
        closeQuietly(src)
        closeQuietly(dst)
    }

    private data class ConnectRequest(val method: String, val authority: String)

    private fun readConnectRequest(input: InputStream): ConnectRequest? {
        val headerBytes = readHeaderBlock(input) ?: return null
        val text = String(headerBytes, StandardCharsets.ISO_8859_1)
        val lines = text.split("\r\n")
        if (lines.isEmpty() || lines.size > maxHeaderLines + 1) return null
        val parts = lines[0].split(' ')
        if (parts.size != 3) return null
        val (method, target, version) = parts
        if (version != "HTTP/1.1" && version != "HTTP/1.0") return null
        if (method != "CONNECT") return ConnectRequest(method.uppercase(), target.take(256))
        // Reject ambiguous Host vs CONNECT authority mismatches when Host is present.
        val hostHeader = lines.drop(1).firstOrNull { it.startsWith("Host:", ignoreCase = true) }
            ?.substringAfter(':')?.trim()?.lowercase()
        if (hostHeader != null && hostHeader.isNotEmpty() && hostHeader != target.lowercase()) return null
        return ConnectRequest("CONNECT", target)
    }

    private fun readHeaderBlock(input: InputStream): ByteArray? {
        var buf = ByteArray(512)
        var len = 0
        var state = 0 // 0 start, 1 saw CR, 2 saw CRLF, 3 saw CRLF CR
        while (len < maxHeaderBytes) {
            val b = input.read()
            if (b < 0) {
                if (len == 0) return null
                throw EOFException("eof-in-headers")
            }
            if (len == buf.size) {
                val next = (buf.size * 2).coerceAtMost(maxHeaderBytes)
                if (next <= buf.size) return null
                buf = buf.copyOf(next)
            }
            buf[len++] = b.toByte()
            state = when (state) {
                0 -> if (b == '\r'.code) 1 else if (b == '\n'.code) return null else 0
                1 -> if (b == '\n'.code) 2 else if (b == '\r'.code) 1 else 0
                2 -> if (b == '\r'.code) 3 else if (b == '\n'.code) return null else 0
                3 -> if (b == '\n'.code) return buf.copyOf(len - 4) else if (b == '\r'.code) 1 else 0
                else -> 0
            }
        }
        return null
    }

    private fun rejectAndClose(client: Socket, status: String, decision: AllowDecision?, code: String) {
        val host = decision?.host
        if (decision != null && decision.surface == Surface.TUNNEL) {
            recordRefusal("${host ?: decision.safeUrl} $code")
        } else if (host != null) {
            recordRefusal("$host $code")
        }
        writeSimpleResponse(client, status)
        // Graceful FIN after flush ensures the refusal status line is delivered before teardown.
        runCatching { client.shutdownOutput() }
        closeQuietly(client)
    }

    private fun recordRefusal(entry: String) {
        synchronized(recentRefusals) {
            if (recentRefusals.size >= refusalLogCapacity) recentRefusals.removeFirst()
            recentRefusals.addLast(entry.take(160))
        }
    }

    private fun writeSimpleResponse(socket: Socket, status: String) {
        runCatching {
            val bytes = "HTTP/1.1 $status\r\nConnection: close\r\nContent-Length: 0\r\n\r\n"
                .toByteArray(StandardCharsets.US_ASCII)
            val out: OutputStream = socket.getOutputStream()
            out.write(bytes)
            out.flush()
        }
    }

    private fun track(socket: Socket) {
        openSockets.add(socket)
    }

    private fun closeQuietly(socket: Socket?) {
        if (socket == null) return
        openSockets.remove(socket)
        runCatching { socket.close() }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        runCatching { serverSocket?.close() }
        for (s in openSockets.toList()) closeQuietly(s)
        pool.shutdownNow()
        pool.awaitTermination(2, TimeUnit.SECONDS)
    }

    companion object {
        const val LOOPBACK_V4 = "127.0.0.1"
        private const val HALF_CLOSE_DRAIN_MS = 5_000L
        private val CONNECTION_ESTABLISHED =
            "HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray(StandardCharsets.US_ASCII)
    }
}
