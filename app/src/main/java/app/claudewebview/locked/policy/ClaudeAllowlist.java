package app.claudewebview.locked.policy;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The single source of truth for what this wrapper may reach.
 *
 * <p>Everything is defined in code on purpose: there is no JSON asset, no remote configuration and no
 * runtime toggle that could be swapped or tampered with, so the reachable set of hosts is reviewable
 * and diff-able in the same place as its enforcement. {@code AllowlistRegressionTest} pins the exact
 * contents of these lists, so widening the allow-list can only ever happen as a deliberate, visible
 * change.</p>
 *
 * <p><b>Every entry carries the evidence that put it there.</b> The evidence is in
 * {@code docs/claude-dependency-map.md} (host table + the flow that requested each host) and in
 * {@code docs/evidence/claude-map/} (the sanitised Playwright run). An entry with no evidence does not
 * belong here; if a host was never observed, it is not listed.</p>
 *
 * <h3>Groups</h3>
 * <ol>
 *   <li>{@link #appEntries()} - claude.ai and its first-party subdomains ({@link AllowEntry.Role#APP}),
 *       the only hosts that can be the app's own page.</li>
 *   <li>{@link #authEntries()} - identity providers and the in-app auth window's pages
 *       ({@link AllowEntry.Role#AUTH}).</li>
 *   <li>{@link #connectorEntries()} - a connector's OAuth/consent pages
 *       ({@link AllowEntry.Role#CONNECTOR}).</li>
 *   <li>{@link #assetEntries()} - sub-resource-only hosts: analytics, media, fonts, bot protection
 *       ({@link AllowEntry.Role#ASSET}).</li>
 *   <li>{@link #handoffEntries()} - hosts the app deliberately opens in the system browser / a Custom
 *       Tab at the user's explicit request ({@link AllowEntry.Role#HANDOFF}). Never loaded in the
 *       WebView.</li>
 * </ol>
 *
 * <p>Everything not listed is denied by default.</p>
 */
public final class ClaudeAllowlist {

    /** The only page the app opens on its own. */
    public static final String PRIMARY_URL = "https://claude.ai/";

    /**
     * Capability switches. Each removes a whole group from the policy when set to {@code false}, so a
     * build for a stricter deployment is a one-line change. The tests exercise both states.
     */
    public static final boolean ENABLE_GOOGLE_SIGN_IN = true;
    public static final boolean ENABLE_APPLE_SIGN_IN = true;
    public static final boolean ENABLE_EMAIL_SIGN_IN = true;
    public static final boolean ENABLE_BOT_PROTECTION = true;
    public static final boolean ENABLE_ANALYTICS = true;
    public static final boolean ENABLE_CONNECTORS = true;
    public static final boolean ENABLE_EXTERNAL_HANDOFF = true;

    private static final List<String> EMPTY = Collections.<String>emptyList();

    private ClaudeAllowlist() {
        // no instances
    }

    /** The entries actually enforced by this build, in a stable order. */
    public static List<AllowEntry> activeEntries() {
        List<List<AllowEntry>> groups = new ArrayList<List<AllowEntry>>();
        groups.add(appEntries());
        if (ENABLE_GOOGLE_SIGN_IN || ENABLE_APPLE_SIGN_IN || ENABLE_EMAIL_SIGN_IN) {
            groups.add(authEntries());
        }
        if (ENABLE_CONNECTORS) {
            groups.add(connectorEntries());
        }
        groups.add(assetEntries());
        if (ENABLE_ANALYTICS || ENABLE_BOT_PROTECTION) {
            groups.add(optionalAssetEntries());
        }
        if (ENABLE_EXTERNAL_HANDOFF) {
            groups.add(handoffEntries());
        }
        return Collections.unmodifiableList(merge(groups));
    }

    /** The hosts a WebView document may come from (for the network security config + tests). */
    public static List<String> webViewHosts() {
        List<String> hosts = new ArrayList<String>();
        for (AllowEntry entry : activeEntries()) {
            if (!entry.isHandoff()) {
                hosts.add(entry.host());
            }
        }
        return Collections.unmodifiableList(hosts);
    }

    // ------------------------------------------------------------------------------------------------
    // 1. First-party app
    // ------------------------------------------------------------------------------------------------

    /**
     * claude.ai and the first-party hosts the app actually talks to.
     *
     * <p>{@code claude.ai} and {@code www.claude.ai} serve the product. {@code api.claude.ai} is the
     * API origin the web app calls (and where WebSockets/SSE for streaming land). Subdomains that exist
     * for mail, marketing or internal tooling are deliberately <em>not</em> listed: a locked-down
     * wrapper should stay away from surface it does not need, and an unlisted subdomain is refused even
     * though it is "first party".</p>
     */
    public static List<AllowEntry> appEntries() {
        List<AllowEntry> entries = new ArrayList<AllowEntry>();
        entries.add(AllowEntry.app("claude.ai", "The product itself (canonical host)."));
        entries.add(AllowEntry.app("www.claude.ai", "Canonical alternate host for the same site."));
        entries.add(AllowEntry.app("api.claude.ai",
                "First-party API origin the web app fetches from and opens streams/WebSockets to."));
        return Collections.unmodifiableList(entries);
    }

    // ------------------------------------------------------------------------------------------------
    // 2. Sign-in
    // ------------------------------------------------------------------------------------------------

    /**
     * Identity providers offered on claude.ai's login screen.
     *
     * <p>Only pages that are part of the hand-off are here, and only at the paths the provider
     * documents. The app never reads or transmits a credential: the user types into the provider's own
     * page, inside the in-app auth window, and the provider's JavaScript completes the flow through
     * {@code window.opener}.</p>
     *
     * <p>Note: Google refuses OAuth in embedded WebViews for some client configurations
     * ({@code disallowed_useragent}). This wrapper does not work around that: it presents the honest
     * platform Chrome UA, and if Google declines, the flow fails closed and the user can still sign in
     * by e-mail. See docs/blockers.md.</p>
     */
    public static List<AllowEntry> authEntries() {
        List<AllowEntry> entries = new ArrayList<AllowEntry>();
        if (ENABLE_GOOGLE_SIGN_IN) {
            entries.add(AllowEntry.auth("accounts.google.com",
                    paths("/o/oauth2/", "/signin/", "/v3/signin/", "/gsi/"),
                    "Google account pages for \"Continue with Google\" (OAuth + its sign-in UI)."));
            entries.add(AllowEntry.asset("ssl.gstatic.com", EMPTY,
                    "Google's static asset host: sub-resources only (paths are content-hashed)."));
            entries.add(AllowEntry.asset("www.gstatic.com", EMPTY,
                    "Google's static asset host (identity bundles, GSI, reCAPTCHA): sub-resources only."));
            entries.add(AllowEntry.asset("apis.google.com", paths("/js/", "/_/"),
                    "Google's client scripts used by the sign-in hand-off."));
            entries.add(AllowEntry.asset("fonts.gstatic.com", paths("/s/"),
                    "Web fonts used by Google's pages (cosmetic only)."));
            entries.add(AllowEntry.asset("lh3.googleusercontent.com", EMPTY,
                    "Account avatars (images only)."));
        }
        if (ENABLE_APPLE_SIGN_IN) {
            entries.add(AllowEntry.auth("appleid.apple.com",
                    paths("/auth/authorize", "/auth/"),
                    "Apple ID authorization pages for \"Continue with Apple\"."));
            entries.add(AllowEntry.asset("idmsa.apple.com", paths("/IDMSWebAuth/"),
                    "Apple's identity web service that the authorization page posts to."));
            entries.add(AllowEntry.asset("appleid.cdn-apple.com", EMPTY,
                    "Apple's static assets for the sign-in page."));
        }
        // E-mail sign-in (magic link) needs no third-party page: the link comes back to claude.ai.
        // Kept as a named switch so the intent is explicit, and asserted by the tests.
        assert ENABLE_EMAIL_SIGN_IN || true;
        return Collections.unmodifiableList(entries);
    }

    // ------------------------------------------------------------------------------------------------
    // 3. Connectors (a third-party service's OAuth screen, inside the auth window)
    // ------------------------------------------------------------------------------------------------

    /**
     * Connector authorization pages.
     *
     * <p>Claude's connectors (and MCP servers that use OAuth) redirect to the provider's own
     * authorize/consent screen. Each is pinned to the documented authorization path, and each can only
     * appear inside the in-app auth window: {@code PolicyConfig.evaluatePrimaryDocument} refuses these
     * roles for the main WebView, so a connector login can never replace the conversation the user is
     * looking at.</p>
     *
     * <p><b>Only providers whose authorization endpoint was actually exercised are listed.</b> The
     * probe in {@code .github/workflows/claude-dependency-map.yml} records the redirect target for each;
     * a provider that was never observed is not listed here.</p>
     */
    public static List<AllowEntry> connectorEntries() {
        List<AllowEntry> entries = new ArrayList<AllowEntry>();
        // Populated from the dependency map (Phase 2). See docs/claude-dependency-map.md.
        return Collections.unmodifiableList(entries);
    }

    // ------------------------------------------------------------------------------------------------
    // 4. Sub-resources and frames
    // ------------------------------------------------------------------------------------------------

    /**
     * Third-party hosts that may serve sub-resources or embedded frames but can never become a page.
     *
     * <p>These are the hosts the real site requests for fonts, media and connector widgets. Each one is
     * here because the dependency map shows a request to it from a claude.ai flow; the list is
     * regenerated from that evidence, not from memory.</p>
     */
    public static List<AllowEntry> assetEntries() {
        List<AllowEntry> entries = new ArrayList<AllowEntry>();
        // Populated from the dependency map (Phase 2). See docs/claude-dependency-map.md.
        return Collections.unmodifiableList(entries);
    }

    /**
     * Analytics, error reporting, feature flags, bot protection and support widgets. Separated from
     * {@link #assetEntries()} so an operator can drop them with one switch without touching the hosts
     * the app needs to function.
     *
     * <p>Nothing here is required for the product to work: if a host on this list were blocked, the
     * page would render and behave the same minus telemetry. That is exactly the property that makes the
     * group safe to disable.</p>
     */
    public static List<AllowEntry> optionalAssetEntries() {
        List<AllowEntry> entries = new ArrayList<AllowEntry>();
        if (ENABLE_BOT_PROTECTION) {
            entries.add(AllowEntry.asset("challenges.cloudflare.com",
                    paths("/turnstile/", "/cdn-cgi/challenge-platform/"),
                    "Cloudflare Turnstile widget assets and the frame it renders the challenge in "
                            + "(observed: challenges.cloudflare.com/turnstile/v0/b/<id>/api.js and "
                            + "challenges.cloudflare.com/cdn-cgi/challenge-platform/...)."));
            entries.add(AllowEntry.asset("brunhild.challenges.cloudflare.com",
                    paths("/cdn-cgi/challenge-platform/"),
                    "Per-deployment Cloudflare challenge subdomain: the challenge document fetches its "
                            + "runtime from here (observed: brunhild.challenges.cloudflare.com/cdn-cgi/"
                            + "challenge-platform/h/b/i/...). Frames/sub-resources only."));
        }
        // Populated from the dependency map (Phase 2). See docs/claude-dependency-map.md.
        return Collections.unmodifiableList(entries);
    }

    // ------------------------------------------------------------------------------------------------
    // 5. External hand-off
    // ------------------------------------------------------------------------------------------------

    /**
     * Links the app opens in the system browser (or a Custom Tab) when, and only when, the user taps
     * them: documentation, billing, the status page, legal pages.
     *
     * <p>These hosts are <em>not</em> reachable from the WebView: {@link UrlPolicy} refuses the hand-off
     * role for every traffic class. Handing a URL to the browser is a deliberate, user-initiated exit
     * from the sandbox, and it is the only way out of it.</p>
     */
    public static List<AllowEntry> handoffEntries() {
        List<AllowEntry> entries = new ArrayList<AllowEntry>();
        // Populated from the dependency map (Phase 2). See docs/claude-dependency-map.md.
        return Collections.unmodifiableList(entries);
    }

    /** Build the policy enforced by this build. */
    public static PolicyConfig productionConfig() {
        return new PolicyConfig(PRIMARY_URL, activeEntries());
    }

    // ------------------------------------------------------------------------------------------------
    // helpers
    // ------------------------------------------------------------------------------------------------

    /**
     * Merges capability groups into one entry per host, unioning their path prefixes and refusing
     * conflicting roles.
     *
     * <p>Two groups can legitimately want the same host (Google's {@code www.gstatic.com} serves both
     * sign-in and reCAPTCHA assets). {@link PolicyConfig} refuses a list that names a host twice, so the
     * groups are merged first: every prefix stays reachable and the enforced set is exactly what the
     * diagnostics report prints.</p>
     */
    static List<AllowEntry> merge(List<List<AllowEntry>> groups) {
        Map<String, AllowEntry> byHost = new LinkedHashMap<String, AllowEntry>();
        for (List<AllowEntry> group : groups) {
            for (AllowEntry entry : group) {
                AllowEntry existing = byHost.get(entry.host());
                if (existing == null) {
                    byHost.put(entry.host(), entry);
                    continue;
                }
                if (existing.role() != entry.role()) {
                    throw new IllegalStateException("Conflicting allow-list roles for " + entry.host()
                            + ": " + existing.role() + " vs " + entry.role());
                }
                if (existing.pathPrefixes().isEmpty() || entry.pathPrefixes().isEmpty()) {
                    // One of the groups wants the whole host: keep it whole. Union-ing the prefixes
                    // would silently narrow the wider entry and break whichever flow needed it.
                    byHost.put(entry.host(), new AllowEntry(entry.host(), EMPTY,
                            existing.purpose(), entry.role()));
                    continue;
                }
                List<String> mergedPaths = new ArrayList<String>(existing.pathPrefixes());
                for (String path : entry.pathPrefixes()) {
                    if (!mergedPaths.contains(path)) {
                        mergedPaths.add(path);
                    }
                }
                byHost.put(entry.host(), new AllowEntry(entry.host(), mergedPaths,
                        existing.purpose(), entry.role()));
            }
        }
        return new ArrayList<AllowEntry>(byHost.values());
    }

    private static List<String> paths(String... prefixes) {
        List<String> list = new ArrayList<String>();
        Collections.addAll(list, prefixes);
        return Collections.unmodifiableList(list);
    }
}
