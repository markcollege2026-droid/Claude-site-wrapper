package app.claudewebview.locked.policy;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The complete, immutable navigation policy of the wrapper.
 *
 * <p>One start URL plus an exact-host allow-list. Every decision goes through {@link UrlPolicy},
 * which has one public entry point per traffic class; there is no code path that returns "unknown",
 * so the default for anything unverifiable is a refusal.</p>
 *
 * <p>The class also owns the two flow-level questions the WebView clients ask:</p>
 * <ul>
 *   <li>is this URL a sign-in / consent step that must be shown in the in-app auth window
 *       ({@link #isAuthWindowDocument(String)})?</li>
 *   <li>is this URL the app's own page ({@link #isAppNavigation(String)})?</li>
 * </ul>
 */
public final class PolicyConfig {

    private final String primaryUrl;
    private final List<AllowEntry> entries;

    /** Exact host to entry. Built once; a host can appear at most once, enforced below. */
    private final Map<String, AllowEntry> entriesByHost;

    /**
     * @param primaryUrl the app's start page; must itself pass {@link #evaluatePrimaryDocument(String)}
     * @throws IllegalArgumentException if a host is listed twice. Two entries for one host would mean
     *                                  the second is silently ignored - a path pin or a role that a
     *                                  reviewer can read but that is never enforced. That is a
     *                                  programming error, so it fails at start-up.
     */
    public PolicyConfig(String primaryUrl, List<AllowEntry> entries) {
        if (primaryUrl == null || primaryUrl.isEmpty()) {
            throw new IllegalArgumentException("primaryUrl must not be empty");
        }
        if (entries == null || entries.isEmpty()) {
            throw new IllegalArgumentException("at least one allow-list entry is required");
        }
        List<AllowEntry> copy = new ArrayList<AllowEntry>(entries);
        Map<String, AllowEntry> byHost = new HashMap<String, AllowEntry>(copy.size() * 2);
        for (AllowEntry entry : copy) {
            if (entry == null) {
                throw new IllegalArgumentException("allow-list entries must not be null");
            }
            if (byHost.put(entry.host(), entry) != null) {
                throw new IllegalArgumentException("host listed twice in the allow-list: " + entry.host());
            }
        }
        this.primaryUrl = primaryUrl;
        this.entries = Collections.unmodifiableList(copy);
        this.entriesByHost = byHost;

        // Fail loudly at start-up if the start page would not pass the policy. "Pass" must mean a real
        // app page: an inert about:blank is also "allowed" as a document, but a start page that shows
        // nothing is a misconfiguration, not a policy.
        PolicyResult start = evaluatePrimaryDocument(primaryUrl);
        if (!start.isAllowed()) {
            throw new IllegalStateException("primaryUrl is not allowed by this policy: " + start.describe());
        }
        if (start.matchedEntry() == null || !start.matchedEntry().isApp()) {
            throw new IllegalStateException("primaryUrl must be a page of the app itself: " + primaryUrl);
        }
    }

    public String primaryUrl() {
        return primaryUrl;
    }

    public List<AllowEntry> entries() {
        return entries;
    }

    /** A URL that can become the app's own visible page (main frame + every redirect hop). */
    public PolicyResult evaluatePrimaryDocument(String rawUrl) {
        return UrlPolicy.evaluate(rawUrl, this, UrlPolicy.TrafficClass.PRIMARY_DOCUMENT);
    }

    /** A URL that can become a document inside the in-app auth window. */
    public PolicyResult evaluateAuthWindowDocument(String rawUrl) {
        return UrlPolicy.evaluate(rawUrl, this, UrlPolicy.TrafficClass.AUTH_DOCUMENT);
    }

    /** A document embedded in a page (iframe/frame/embed). */
    public PolicyResult evaluateSubdocument(String rawUrl) {
        return UrlPolicy.evaluate(rawUrl, this, UrlPolicy.TrafficClass.SUBDOCUMENT);
    }

    /** A sub-resource request (script, image, XHR, fetch, preload, ...). */
    public PolicyResult evaluateRequest(String rawUrl) {
        return UrlPolicy.evaluate(rawUrl, this, UrlPolicy.TrafficClass.SUBRESOURCE);
    }

    /** A TCP tunnel request ({@code CONNECT host:port}) from the egress proxy. Host-level only. */
    public PolicyResult evaluateTunnel(String host, int port) {
        return UrlPolicy.evaluateTunnel(host, port, this);
    }

    /** True when the URL is a page of the app itself (claude.ai). */
    public boolean isAppNavigation(String rawUrl) {
        PolicyResult result = evaluatePrimaryDocument(rawUrl);
        return result.isAllowed() && result.matchedEntry() != null && result.matchedEntry().isApp();
    }

    /** True when the URL is a sign-in or consent page that belongs in the in-app auth window. */
    public boolean isAuthWindowDocument(String rawUrl) {
        PolicyResult result = evaluateAuthWindowDocument(rawUrl);
        if (!result.isAllowed() || result.matchedEntry() == null) {
            return false;
        }
        return result.matchedEntry().isAuthWindowDocument();
    }

    /**
     * True for an app URL that is plausibly the first half of an auth hand-off: claude.ai writes a
     * hand-off URL into a pop-up it has just opened, and that URL is sometimes a first-party page
     * before it redirects to the identity provider. Used only to keep a freshly opened pop-up alive
     * for a bounded grace period; the window shows nothing until an auth/connector page arrives.
     *
     * <p>The path list is deliberately short and specific. A wrong match costs a hidden WebView for a
     * few seconds; a missing match costs a failed sign-in. Neither costs a security property, because
     * the window is fenced by the same policy on every navigation.</p>
     */
    public boolean isHandoffStagingNavigation(String rawUrl) {
        if (!isAppNavigation(rawUrl)) {
            return false;
        }
        String lower = rawUrl.toLowerCase(Locale.ROOT);
        int scheme = lower.indexOf("://");
        int start = scheme < 0 ? 0 : scheme + 3;
        int slash = lower.indexOf('/', start);
        String rest = slash < 0 ? "/" : lower.substring(slash);
        String path = UrlPolicy.extractRawPath(rest);
        for (String prefix : HANDOFF_STAGING_PATHS) {
            if (path.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    /**
     * App paths that are part of an OAuth hand-off. Evidence: see docs/claude-dependency-map.md and
     * docs/evidence/claude-map. Kept as data so a site change is a one-line diff.
     */
    static final String[] HANDOFF_STAGING_PATHS = {
            "/login", "/signup", "/oauth/", "/api/auth/", "/magic-link", "/auth/",
    };

    /** Find the entry for a canonical host, or null. Exact match only; there is nothing to iterate. */
    AllowEntry findByHost(String canonicalHost) {
        return canonicalHost == null ? null : entriesByHost.get(canonicalHost);
    }

    /** Human readable dump of the whole policy, used by the diagnostics report and by tests. */
    public String describe() {
        StringBuilder sb = new StringBuilder();
        sb.append("start=").append(primaryUrl).append('\n');
        for (AllowEntry entry : entries) {
            sb.append("allow ").append(entry.describe()).append('\n');
        }
        return sb.toString();
    }

    @Override
    public String toString() {
        return String.format(Locale.US, "PolicyConfig(start=%s, entries=%d)", primaryUrl, entries.size());
    }
}
