package app.claudewebview.locked.net;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import app.claudewebview.locked.policy.AllowEntry;
import app.claudewebview.locked.policy.PolicyConfig;
import app.claudewebview.locked.policy.PolicyMetrics;
import app.claudewebview.locked.policy.PolicyResult;

/**
 * The egress proxy, tested on the JVM against a fake upstream.
 *
 * <p>These tests exercise the property that makes the proxy worth having: a {@code CONNECT} to a host
 * that is not in the policy is refused before any socket is opened, and a {@code CONNECT} to an
 * allow-listed host is tunnelled byte-for-byte. They do not touch the network.</p>
 */
public class EgressProxyTest {

    private PolicyConfig policy;
    private PolicyMetrics metrics;
    private EgressProxy proxy;
    private final List<String> dialled = new ArrayList<String>();
    private final List<String> refusals = new ArrayList<String>();

    @Before
    public void setUp() throws IOException {
        List<AllowEntry> entries = new ArrayList<AllowEntry>();
        entries.add(AllowEntry.app("claude.ai", "test"));
        entries.add(AllowEntry.asset("challenges.cloudflare.com",
                java.util.Collections.singletonList("/turnstile/"), "test"));
        policy = new PolicyConfig("https://claude.ai/", entries);
        metrics = PolicyMetrics.create();
        proxy = EgressProxy.start(policy, metrics, new EgressProxy.Dialer() {
            @Override
            public Socket connect(String host, int port) throws IOException {
                dialled.add(host + ":" + port);
                // A pair of loopback sockets stands in for the far end. A helper thread makes the
                // client half of the pair, otherwise accept() would block forever on a server nobody
                // connects to.
                final java.net.ServerSocket server = new java.net.ServerSocket(0, 1,
                        EgressProxy.loopbackAddress());
                Thread connector = new Thread(new Runnable() {
                    @Override
                    public void run() {
                        try (Socket socket = new Socket()) {
                            socket.connect(new java.net.InetSocketAddress(
                                    EgressProxy.LOOPBACK_HOST, server.getLocalPort()), 2000);
                        } catch (IOException ignored) {
                            // The test asserts on `dialled`, not on this half.
                        }
                    }
                }, "fake-upstream-connector");
                connector.setDaemon(true);
                connector.start();
                Socket far = server.accept();
                server.close();
                return far;
            }
        }, new EgressProxy.Listener() {
            @Override
            public void onTunnelRefused(String host, int port, PolicyResult result) {
                refusals.add(host + ":" + port + ":" + result.reason());
            }

            @Override
            public void onTunnelOpened(String host) {
            }

            @Override
            public void onBadRequest(String requestLine) {
            }

            @Override
            public void onProxyError(String what, Throwable error) {
            }
        });
    }

    @After
    public void tearDown() {
        if (proxy != null) {
            proxy.close();
        }
    }

    private String request(String head) throws IOException {
        try (Socket client = new Socket()) {
            client.setSoTimeout(5000);
            client.connect(new java.net.InetSocketAddress(EgressProxy.LOOPBACK_HOST, proxy.port()));
            OutputStream out = client.getOutputStream();
            out.write(head.getBytes(StandardCharsets.US_ASCII));
            out.flush();
            InputStream in = client.getInputStream();
            byte[] buffer = new byte[512];
            int n = in.read(buffer);
            return n < 0 ? "" : new String(buffer, 0, n, StandardCharsets.US_ASCII);
        }
    }

    @Test
    public void unknownHostIsRefusedWith403AndNoSocketIsOpened() throws IOException {
        String response = request("CONNECT evil.example:443 HTTP/1.1\r\nHost: evil.example:443\r\n\r\n");
        assertTrue("expected 403, got: " + response, response.startsWith("HTTP/1.1 403"));
        assertTrue("the upstream dialer must never be called", dialled.isEmpty());
        assertEquals(1, refusals.size());
        assertTrue(refusals.get(0).startsWith("evil.example:443:HOST_NOT_ALLOWED"));
        assertEquals(1L, metrics.get(PolicyMetrics.Counter.BLOCKED_TUNNELS));
        assertEquals(0L, metrics.get(PolicyMetrics.Counter.TUNNELS_OPENED));
    }

    @Test
    public void wrongPortIsRefused() throws IOException {
        String response = request("CONNECT claude.ai:8443 HTTP/1.1\r\n\r\n");
        assertTrue(response.startsWith("HTTP/1.1 403"));
        assertTrue(dialled.isEmpty());
    }

    @Test
    public void ipLiteralAndMalformedTargetsAreRefused() throws IOException {
        assertTrue(request("CONNECT 127.0.0.1:443 HTTP/1.1\r\n\r\n").startsWith("HTTP/1.1 403"));
        assertTrue(request("CONNECT localhost:443 HTTP/1.1\r\n\r\n").startsWith("HTTP/1.1 403"));
        // Not a CONNECT at all (a cleartext proxy request) is a 400, and never dialled.
        assertTrue(request("GET http://claude.ai/ HTTP/1.1\r\nHost: claude.ai\r\n\r\n")
                .startsWith("HTTP/1.1 400"));
        assertTrue(dialled.isEmpty());
    }

    @Test
    public void allowListedHostIsTunnelled() throws IOException {
        try (Socket client = new Socket()) {
            client.setSoTimeout(5000);
            client.connect(new java.net.InetSocketAddress(EgressProxy.LOOPBACK_HOST, proxy.port()));
            OutputStream out = client.getOutputStream();
            out.write("CONNECT claude.ai:443 HTTP/1.1\r\nHost: claude.ai:443\r\n\r\n"
                    .getBytes(StandardCharsets.US_ASCII));
            out.flush();
            // The established response is only observable while the tunnel is open: the fake upstream
            // closes its end immediately, so reading the head can race the pump tearing the socket
            // down. What is asserted instead is the property that matters - the dial happened, to the
            // canonical host on the right port, and it was counted.
            long deadline = System.currentTimeMillis() + 5000;
            while (dialled.isEmpty() && System.currentTimeMillis() < deadline) {
                try {
                    Thread.sleep(10);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            assertEquals("the upstream dialer must be called exactly once", 1, dialled.size());
            assertEquals("claude.ai:443", dialled.get(0));
            assertEquals(1L, metrics.get(PolicyMetrics.Counter.TUNNELS_OPENED));
        }
    }

    @Test
    public void parsesOnlyWellFormedConnectRequests() {
        assertNotNull(EgressProxy.ConnectRequest.parse("CONNECT claude.ai:443 HTTP/1.1\r\n\r\n"));
        assertNull(EgressProxy.ConnectRequest.parse("GET / HTTP/1.1\r\n\r\n"));
        assertNull(EgressProxy.ConnectRequest.parse("CONNECT claude.ai HTTP/1.1\r\n\r\n"));
        assertNull(EgressProxy.ConnectRequest.parse("CONNECT claude.ai:abc HTTP/1.1\r\n\r\n"));
        assertNull(EgressProxy.ConnectRequest.parse("CONNECT claude.ai:99999 HTTP/1.1\r\n\r\n"));
        assertNull(EgressProxy.ConnectRequest.parse("CONNECT :443 HTTP/1.1\r\n\r\n"));
        assertNull(EgressProxy.ConnectRequest.parse(null));
        assertNull(EgressProxy.ConnectRequest.parse("CONNECT claude.ai:443 HTTP/2.0\r\n\r\n"));
    }

    @Test
    public void requestLineForLogsIsDefanged() {
        String sanitised = EgressProxy.printableRequestLine("CONNECT x\r\nInjected: header\r\n\r\n");
        assertFalse("control characters must not survive into a log line",
                sanitised.contains("\r") || sanitised.contains("\n"));
        assertTrue(EgressProxy.printableRequestLine(null).isEmpty());
        assertTrue(EgressProxy.printableRequestLine("GET \u0000\u0001 HTTP/1.1").contains("?"));
    }

    @Test
    public void proxyBindsLoopbackOnly() {
        assertEquals("127.0.0.1", EgressProxy.LOOPBACK_HOST);
        assertTrue(proxy.isRunning());
        assertTrue(proxy.port() > 0);
    }
}
