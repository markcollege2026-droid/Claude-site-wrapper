package app.claudewebview.locked.policy;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Local, in-process record of everything the wrapper allowed and refused.
 *
 * <p>This exists so the security behaviour is observable on a device: the app can copy a report to
 * the clipboard, logcat shows the same counters, and the instrumented tests assert on them. It is
 * memory-only (nothing is persisted or transmitted), and it deliberately contains no user data:
 * recorded URLs are reduced to scheme + host + path with the query string and fragment removed, so a
 * report can never leak a session token or an e-mail address.</p>
 *
 * <p>Pure Java; unit tested by {@code PolicyMetricsTest}.</p>
 */
public final class PolicyMetrics {

    /** Counters a test or the in-app report can assert on. */
    public enum Counter {
        /** Main-frame navigations that passed the policy. */
        ALLOWED_NAVIGATIONS,
        /** Documents (main frame / iframes / redirects / popups) that were refused. */
        BLOCKED_NAVIGATIONS,
        /** Non-document requests (scripts, images, XHR/fetch, service workers, ...) that were refused. */
        BLOCKED_REQUESTS,
        /** Refusals that arrived with {@code WebResourceRequest.isRedirect()} set. */
        BLOCKED_REDIRECTS,
        /** {@code window.open}/{@code target=_blank} attempts that were refused before a window existed. */
        BLOCKED_POPUPS,
        /** Pop-up targets that were verified and re-routed into the single WebView. */
        ROUTED_POPUPS,
        /** Auth windows opened inside the app for a verified sign-in page (never a system browser). */
        AUTH_WINDOWS,
        /** Downloads permitted and handled inside the app. */
        ALLOWED_DOWNLOADS,
        /** Download attempts refused (unverifiable URL or unsafe scheme). */
        BLOCKED_DOWNLOADS,
        /** Attempts to start another Android app, refused in {@code Activity.startActivity(...)}. */
        BLOCKED_EXTERNAL_INTENTS,
        /** File-picker requests permitted for in-app upload. */
        ALLOWED_FILE_CHOOSERS,
        /** File-picker launches refused when unavailable. */
        BLOCKED_FILE_CHOOSERS,
        /** Camera/microphone requests refused. */
        BLOCKED_MEDIA_PERMISSIONS,
        /** Geolocation requests refused. */
        BLOCKED_GEOLOCATION,
        /** TLS errors refused - {@code SslErrorHandler.proceed()} is never called. */
        BLOCKED_SSL_ERRORS,
        /** Safe Browsing hits sent back to safety. */
        BLOCKED_SAFE_BROWSING,
        /** HTTP basic/digest authentication prompts refused. */
        BLOCKED_HTTP_AUTH,
        /** Client-certificate requests refused. */
        BLOCKED_CLIENT_CERT,
        /** Times the app reset the WebView because it was not on an approved URL. */
        RECOVERY_RELOADS,
        /** Times the periodic watchdog verified the current URL. */
        WATCHDOG_CHECKS,
        /** Renderer process losses handled by tearing the dead WebView down. */
        RENDERER_GONE,
        /** Incoming intents from other apps that were ignored (the app has no deep-link handling). */
        IGNORED_INCOMING_INTENTS,
        /** TLS tunnels the egress proxy opened to an allow-listed host on port 443. */
        TUNNELS_OPENED,
        /** {@code CONNECT} requests the egress proxy refused (host not listed, wrong port, malformed). */
        BLOCKED_TUNNELS,
        /** Reloads the user asked for (pull-to-refresh, F5 / Ctrl+R); every one re-verifies the URL. */
        USER_RELOADS,
        /** External links handed to the system browser / Custom Tab by explicit user action. */
        EXTERNAL_HANDOFFS
    }

    /** One refused destination, kept for the in-app report. Never contains a query or fragment. */
    public static final class BlockEvent {
        private final BlockReason reason;
        private final String host;
        private final String path;
        private final long whenMs;

        BlockEvent(BlockReason reason, String host, String path, long whenMs) {
            this.reason = reason;
            this.host = host == null ? "" : host;
            this.path = path == null ? "" : path;
            this.whenMs = whenMs;
        }

        public BlockReason reason() {
            return reason;
        }

        public String host() {
            return host;
        }

        public String path() {
            return path;
        }

        public long whenMs() {
            return whenMs;
        }

        @Override
        public String toString() {
            return (reason == null ? "?" : reason.name()) + " " + host + path;
        }
    }

    private static final int MAX_EVENTS = 60;
    private static final int MAX_PATH_CHARS = 160;

    private static final PolicyMetrics INSTANCE = new PolicyMetrics();

    private final Map<Counter, AtomicLong> counters = new EnumMap<Counter, AtomicLong>(Counter.class);
    private final Deque<BlockEvent> recent = new ArrayDeque<BlockEvent>();

    private PolicyMetrics() {
        for (Counter counter : Counter.values()) {
            counters.put(counter, new AtomicLong());
        }
    }

    /** The process-wide instance. */
    public static PolicyMetrics get() {
        return INSTANCE;
    }

    /** A private instance, for tests that must not see the process-wide counters. */
    public static PolicyMetrics create() {
        return new PolicyMetrics();
    }

    public void increment(Counter counter) {
        if (counter == null) {
            return;
        }
        AtomicLong value = counters.get(counter);
        if (value != null) {
            value.incrementAndGet();
        }
    }

    public long get(Counter counter) {
        AtomicLong value = counter == null ? null : counters.get(counter);
        return value == null ? 0L : value.get();
    }

    /**
     * Record one refusal. The URL is reduced to host + path before it is stored: a query string is
     * where OAuth codes and magic-link tokens live, and a diagnostics report must never carry them.
     */
    public void recordBlock(BlockReason reason, String host, String url) {
        String safeHost = host == null ? "" : host;
        if (safeHost.isEmpty() && url != null) {
            safeHost = hostOf(url);
        }
        String path = pathOf(url);
        synchronized (recent) {
            recent.addLast(new BlockEvent(reason, safeHost, path, System.currentTimeMillis()));
            while (recent.size() > MAX_EVENTS) {
                recent.removeFirst();
            }
        }
    }

    /** Most recent refusals, newest last. */
    public List<BlockEvent> recentBlocks() {
        synchronized (recent) {
            return Collections.unmodifiableList(new ArrayList<BlockEvent>(recent));
        }
    }

    public void reset() {
        for (AtomicLong value : counters.values()) {
            value.set(0L);
        }
        synchronized (recent) {
            recent.clear();
        }
    }

    /** Multi-line report for the clipboard / logcat. Contains counters and sanitised hosts only. */
    public String report() {
        StringBuilder sb = new StringBuilder("claude wrapper diagnostics\n");
        sb.append("time=").append(System.currentTimeMillis()).append('\n');
        sb.append("-- counters --\n");
        for (Counter counter : Counter.values()) {
            long value = get(counter);
            if (value != 0L) {
                sb.append(String.format(Locale.US, "%-26s %d%n", counter.name(), value));
            }
        }
        List<BlockEvent> events = recentBlocks();
        if (!events.isEmpty()) {
            sb.append("-- recent refusals (host+path only, no query) --\n");
            for (BlockEvent event : events) {
                sb.append(event.toString()).append('\n');
            }
        }
        return sb.toString();
    }

    /** Host of a URL without using android.net.Uri (pure Java, JVM-testable). */
    public static String hostOf(String url) {
        if (url == null) {
            return "";
        }
        int scheme = url.indexOf("://");
        if (scheme < 0) {
            return "";
        }
        int start = scheme + 3;
        int end = start;
        while (end < url.length()) {
            char c = url.charAt(end);
            if (c == '/' || c == '?' || c == '#') {
                break;
            }
            end++;
        }
        String authority = url.substring(start, end);
        int at = authority.lastIndexOf('@');
        if (at >= 0) {
            authority = authority.substring(at + 1);
        }
        int colon = authority.lastIndexOf(':');
        if (colon >= 0) {
            authority = authority.substring(0, colon);
        }
        return authority.toLowerCase(Locale.ROOT);
    }

    /** Path of a URL (no query, no fragment), truncated. */
    public static String pathOf(String url) {
        if (url == null || url.isEmpty()) {
            return "";
        }
        int scheme = url.indexOf("://");
        int start = scheme < 0 ? 0 : scheme + 3;
        int slash = url.indexOf('/', start);
        if (slash < 0) {
            return "/";
        }
        int end = url.length();
        int query = url.indexOf('?', slash);
        int fragment = url.indexOf('#', slash);
        if (query >= 0 && query < end) {
            end = query;
        }
        if (fragment >= 0 && fragment < end) {
            end = fragment;
        }
        String path = url.substring(slash, end);
        return path.length() > MAX_PATH_CHARS ? path.substring(0, MAX_PATH_CHARS) + "..." : path;
    }
}
