package app.claudewebview.locked.policy;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * One entry of the allow-list: an <em>exact</em> host, a role, and optional path prefixes.
 *
 * <p>There is deliberately no wildcard support. An entry matches a host if and only if the
 * canonical host is byte-for-byte equal to {@link #host()}. That single design decision removes the
 * entire class of look-alike bypasses: {@code claude.ai.evil.com}, {@code claude-ai.com},
 * {@code claude.ai.} (trailing dot), {@code xn--...} punycode and Cyrillic homographs are simply not
 * equal to {@code claude.ai}.</p>
 *
 * <p>The role records <em>why</em> a host is reachable. It does not widen the set of hosts; it lets the
 * enforcement points ask the right question:</p>
 * <ul>
 *   <li>{@link Role#APP} - claude.ai itself (and its first-party subdomains). The only role that can
 *       ever be the app's own page.</li>
 *   <li>{@link Role#AUTH} - an identity-provider page that is one step of a sign-in hand-off. It may be
 *       displayed, but only inside the in-app auth window, and only for the exact paths listed.</li>
 *   <li>{@link Role#CONNECTOR} - a third-party service's OAuth/consent page for a Claude connector
 *       (MCP-style "connect this app"). Same restriction as {@link Role#AUTH}.</li>
 *   <li>{@link Role#ASSET} - a host that may serve sub-resources or embedded frames. It may never
 *       become a visible document.</li>
 *   <li>{@link Role#HANDOFF} - a host the app deliberately hands to the system browser / Custom Tab
 *       (external links, docs, billing). Never loaded in the WebView, so it is not part of the
 *       WebView policy at all; it is listed here so the *decision* has one auditable source.</li>
 * </ul>
 *
 * <p>Immutable and free of Android imports so it can be unit tested on a plain JVM.</p>
 */
public final class AllowEntry {

    /** What an entry is for. The role never widens the host set; it records the capability. */
    public enum Role {
        /** First-party claude.ai. The only role that may be the app's own visible page. */
        APP,
        /** Identity provider sign-in page (Google, Apple, ...). In-app auth window only. */
        AUTH,
        /** Third-party OAuth/consent page for a connector. In-app auth window only. */
        CONNECTOR,
        /** Sub-resources and embedded frames only; never a visible document. */
        ASSET,
        /** Handed to the system browser / Custom Tab; never loaded in the WebView. */
        HANDOFF
    }

    /** Exact canonical host, lower case, ASCII. */
    private final String host;

    /** Allowed path prefixes; an empty list means "any path on this host". */
    private final List<String> pathPrefixes;

    /** Human readable justification, printed in the diagnostics report. */
    private final String purpose;

    private final Role role;

    /**
     * @param host         exact canonical host (lower case ASCII, e.g. {@code claude.ai})
     * @param pathPrefixes optional raw path prefixes such as {@code /login/}; empty means any path
     * @param purpose      why this host is reachable, for auditability
     * @param role         what the entry is for
     */
    public AllowEntry(String host, List<String> pathPrefixes, String purpose, Role role) {
        String canonical = UrlPolicy.canonicalizeHost(host);
        if (canonical == null) {
            // A malformed allow-list entry is a programming error: fail loudly at start-up rather
            // than silently widening or breaking the policy.
            throw new IllegalArgumentException("Not a valid allow-list host: " + host);
        }
        if (!canonical.equals(host)) {
            throw new IllegalArgumentException(
                    "Allow-list hosts must already be canonical (lower case, no trailing dot): " + host);
        }
        List<String> cleaned = new ArrayList<String>();
        if (pathPrefixes != null) {
            for (String p : pathPrefixes) {
                if (p == null || !p.startsWith("/")) {
                    throw new IllegalArgumentException("Path prefix must start with '/': " + p);
                }
                cleaned.add(p);
            }
        }
        if (role == null) {
            throw new IllegalArgumentException("role is required for " + host);
        }
        this.host = canonical;
        this.pathPrefixes = Collections.unmodifiableList(cleaned);
        this.purpose = purpose == null ? "" : purpose;
        this.role = role;
    }

    /** An "any path on this first-party host" entry. */
    public static AllowEntry app(String host, String purpose) {
        return new AllowEntry(host, Collections.<String>emptyList(), purpose, Role.APP);
    }

    /** A first-party host that only ever serves endpoints/assets, never a page. */
    public static AllowEntry appAsset(String host, List<String> pathPrefixes, String purpose) {
        return new AllowEntry(host, pathPrefixes, purpose, Role.ASSET);
    }

    /** A sub-resource-only third-party host, optionally path-pinned. */
    public static AllowEntry asset(String host, List<String> pathPrefixes, String purpose) {
        return new AllowEntry(host, pathPrefixes, purpose, Role.ASSET);
    }

    /** An identity-provider page that is one step of a sign-in hand-off. */
    public static AllowEntry auth(String host, List<String> pathPrefixes, String purpose) {
        return new AllowEntry(host, pathPrefixes, purpose, Role.AUTH);
    }

    /** A connector provider's OAuth/consent page. */
    public static AllowEntry connector(String host, List<String> pathPrefixes, String purpose) {
        return new AllowEntry(host, pathPrefixes, purpose, Role.CONNECTOR);
    }

    /** A host the app hands to the system browser or a Custom Tab. */
    public static AllowEntry handoff(String host, List<String> pathPrefixes, String purpose) {
        return new AllowEntry(host, pathPrefixes, purpose, Role.HANDOFF);
    }

    public boolean isApp() {
        return role == Role.APP;
    }

    public boolean isAsset() {
        return role == Role.ASSET;
    }

    public boolean isAuth() {
        return role == Role.AUTH;
    }

    public boolean isConnector() {
        return role == Role.CONNECTOR;
    }

    public boolean isHandoff() {
        return role == Role.HANDOFF;
    }

    /** True for the two roles that may appear as a document inside the in-app auth window. */
    public boolean isAuthWindowDocument() {
        return role == Role.AUTH || role == Role.CONNECTOR;
    }

    public Role role() {
        return role;
    }

    public String host() {
        return host;
    }

    public List<String> pathPrefixes() {
        return pathPrefixes;
    }

    public String purpose() {
        return purpose;
    }

    public boolean isPathRestricted() {
        return !pathPrefixes.isEmpty();
    }

    /**
     * Match the raw (still percent-encoded) path of a request against this entry's prefixes.
     *
     * <p>Matching is done on the <em>raw</em> path on purpose: percent-decoding before the comparison
     * would let {@code /login%2f..%2fadmin} look like it starts with {@code /login/}. Any path on a
     * path-restricted entry that contains a percent sign or a {@code ..} segment is refused outright
     * (fail closed); no legitimate OAuth URL needs either.</p>
     */
    public boolean matchesPath(String rawPath) {
        if (pathPrefixes.isEmpty()) {
            return true;
        }
        if (rawPath == null || rawPath.indexOf('%') >= 0 || rawPath.contains("..")) {
            return false;
        }
        for (String prefix : pathPrefixes) {
            if (rawPath.startsWith(prefix)) {
                return true;
            }
            // A prefix written as "/login/" should also match the path "/login" itself.
            if (prefix.endsWith("/") && rawPath.equals(prefix.substring(0, prefix.length() - 1))) {
                return true;
            }
        }
        return false;
    }

    @Override
    public String toString() {
        return describe();
    }

    /** Equality is host+paths+role; used by the regression tests. */
    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof AllowEntry)) {
            return false;
        }
        AllowEntry that = (AllowEntry) other;
        return host.equals(that.host) && pathPrefixes.equals(that.pathPrefixes) && role == that.role;
    }

    @Override
    public int hashCode() {
        return (host.hashCode() * 31 + pathPrefixes.hashCode()) * 31 + role.hashCode();
    }

    /** Stable one-line rendering used by the diagnostics report. */
    public String describe() {
        StringBuilder sb = new StringBuilder(host.toLowerCase(Locale.ROOT));
        sb.append(" [").append(role.name().toLowerCase(Locale.ROOT)).append(']');
        if (isPathRestricted()) {
            sb.append(" paths=").append(pathPrefixes);
        }
        if (!purpose.isEmpty()) {
            sb.append("  // ").append(purpose);
        }
        return sb.toString();
    }
}
