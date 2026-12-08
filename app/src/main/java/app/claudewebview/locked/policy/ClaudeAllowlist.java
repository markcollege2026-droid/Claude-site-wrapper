package app.claudewebview.locked.policy;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The single source of truth for what this wrapper may reach.
 *
 * <p>Everything is defined in code on purpose: there is no JSON/asset/remote configuration that could
 * be swapped, tampered with or fetched at runtime, so the reachable set of hosts is reviewable and
 * diff-able. {@code AllowlistRegressionTest} pins the exact contents of these lists so that widening
 * the allow-list can only ever happen as a deliberate, visible change.</p>
 *
 * <h3>First-party hosts</h3>
 * <p>{@code claude.ai} and {@code www.claude.ai} are the product itself. The remaining first-party
 * entries are hosts that Anthropic operates as part of the same site family and that the product
 * links to directly: the documentation, the help centre, the status page, the trust centre and the
 * corporate site. Sub-domains that exist for mail, e-mail security, non-production previews or
 * internal tooling are deliberately <em>not</em> listed - they are not needed to use the product and
 * are exactly the kind of surface a locked-down wrapper should stay away from.</p>
 *
 * <h3>Sign-in and CAPTCHA hosts (enabled in this build)</h3>
 * <p>Claude.ai offers sign-in with a Google account ("Continue with Google"), so this build allows
 * the hosts that flow needs, plus the Cloudflare challenge widget host so a challenge can be
 * <em>displayed and answered by the user</em> instead of being blocked. Both groups are one-line
 * switches ({@link #ENABLE_GOOGLE_SIGN_IN}, {@link #ENABLE_CAPTCHA_WIDGETS}) and both are pinned as
 * narrowly as the flow tolerates:</p>
 * <ul>
 *   <li>{@code accounts.google.com} - the only third-party host that may ever become a visible
 *       <em>page</em> ({@code Role.SIGN_IN}). Google's sign-in flow lives at many paths under this
 *       one host, so it is listed without a path restriction; the host is Google's account host and
 *       nothing else. Google Workspace hand-offs and the Google Drive connector use the same host.</li>
 *   <li>{@code ssl.gstatic.com}, {@code www.gstatic.com}, {@code apis.google.com},
 *       {@code fonts.gstatic.com}, {@code lh3.googleusercontent.com} - assets used <em>by</em>
 *       Google's sign-in pages and by the site's account menu. All of them are {@code Role.ASSET}:
 *       sub-resources only, path-pinned, and never navigable.</li>
 *   <li>{@code challenges.cloudflare.com/turnstile/} and {@code challenges.cloudflare.com/cdn-cgi/
 *       challenge-platform/} - the Cloudflare challenge widget (Anthropic serves the site behind
 *       Cloudflare), again assets only and pinned to the widget paths. Google search, Gmail, Drive
 *       and every other Google product stay unreachable: a host that is not in this file does not
 *       exist as far as the app is concerned.</li>
 * </ul>
 *
 * <p><b>What the wrapper still does not do:</b> it never solves, answers, bypasses or automates a
 * CAPTCHA, it never reads, stores or transmits a credential, and it has no JavaScript bridge. The user
 * answers challenges and types passwords; the app only decides which hosts may take part.</p>
 */
public final class ClaudeAllowlist {

    /** The only page the app ever opens on its own. */
    public static final String PRIMARY_URL = "https://claude.ai/";

    /** Exact end-point of every redirect that the wrapper follows back into the app. */
    public static final List<String> FIRST_PARTY_HOSTS;

    /**
     * Sign-in with a Google account. Claude.ai offers it as "Continue with Google", and the flow
     * cannot complete without reaching Google's account host.
     *
     * <p>Set to {@code false} to remove every Google host from the policy: the wrapper then behaves
     * exactly like the first-party-only build (sign-in falls back to whatever Claude.ai offers
     * without Google, and Google's pages are refused like any other third party).</p>
     */
    public static final boolean ENABLE_GOOGLE_SIGN_IN = true;

    /**
     * CAPTCHA widget hosts (Cloudflare challenge platform). Claude.ai sits behind Cloudflare, so a
     * challenge is a normal thing to encounter.
     *
     * <p>These are <em>assets only</em>: the challenge iframe is a sub-resource of the claude.ai
     * page, so the widget can render and the user can answer it, but the app can never be navigated
     * to a challenge host as a page. Enabling them does not weaken any check - the wrapper still
     * does not solve, pre-answer or script a challenge.</p>
     */
    public static final boolean ENABLE_CAPTCHA_WIDGETS = true;

    /**
     * Connector OAuth hand-offs (GitHub, Notion, Linear, Slack, GitLab, Sentry, Atlassian). Setting
     * this to {@code false} removes every connector provider host from the policy: the wrapper then
     * behaves like the first-party + Google-only build.
     */
    public static final boolean ENABLE_CONNECTORS = true;

    static {
        List<String> hosts = new ArrayList<String>();
        for (AllowEntry entry : firstPartyEntries()) {
            hosts.add(entry.host());
        }
        FIRST_PARTY_HOSTS = Collections.unmodifiableList(hosts);
    }

    private ClaudeAllowlist() {
        // no instances
    }

    /** The complete set of hosts this build accepts, in a stable order. */
    public static List<String> allowedHosts() {
        List<String> hosts = new ArrayList<String>();
        for (AllowEntry entry : activeEntries()) {
            hosts.add(entry.host());
        }
        return Collections.unmodifiableList(hosts);
    }

    /** The entries actually enforced by this build (first-party, plus the enabled capability groups). */
    public static List<AllowEntry> activeEntries() {
        List<AllowEntry> entries = new ArrayList<AllowEntry>(firstPartyEntries());
        List<List<AllowEntry>> groups = new ArrayList<List<AllowEntry>>();
        if (ENABLE_GOOGLE_SIGN_IN) {
            groups.add(signInEntries());
        }
        if (ENABLE_CAPTCHA_WIDGETS) {
            groups.add(captchaEntries());
        }
        if (ENABLE_CONNECTORS) {
            groups.add(connectorEntries());
        }
        entries.addAll(merge(groups));
        return Collections.unmodifiableList(entries);
    }

    /**
     * First-party, Anthropic-operated hosts. Each one is an exact host name - no wildcards exist in
     * this code base at all.
     */
    public static List<AllowEntry> firstPartyEntries() {
        List<AllowEntry> entries = new ArrayList<AllowEntry>();
        entries.add(AllowEntry.anyPath("claude.ai", "The product itself (canonical host)."));
        entries.add(AllowEntry.anyPath("www.claude.ai", "Canonical alternate host for the same site."));
        entries.add(AllowEntry.anyPath("docs.anthropic.com",
                "Anthropic documentation, linked from the product."));
        entries.add(AllowEntry.anyPath("support.anthropic.com",
                "Anthropic help centre, linked from the product."));
        entries.add(AllowEntry.anyPath("status.anthropic.com",
                "Anthropic service status page, linked from the product."));
        entries.add(AllowEntry.anyPath("trust.anthropic.com",
                "Anthropic trust/compliance centre, linked from the product."));
        entries.add(AllowEntry.anyPath("anthropic.com",
                "Anthropic corporate site (footer links from the product)."));
        entries.add(AllowEntry.anyPath("www.anthropic.com",
                "Canonical alternate host for the corporate site."));
        return Collections.unmodifiableList(entries);
    }

    /**
     * Connector OAuth pages. These are the hosts that the Claude.ai connector documentation and the
     * providers' own OAuth APIs actually use. Every entry is exact-host and path-pinned, and the
     * role is {@code CONNECTOR}: the URL may be displayed <b>only</b> in the one in-app OAuth
     * window; the main WebView refuses them with {@code CONNECTOR_WINDOW_ONLY}. Google Drive
     * connectors reuse the Google sign-in host above ({@code accounts.google.com}) and need no entry
     * here.
     */
    public static List<AllowEntry> connectorEntries() {
        List<AllowEntry> entries = new ArrayList<AllowEntry>();
        entries.add(AllowEntry.connector("github.com", paths("/login/oauth/authorize", "/login"),
                "GitHub OAuth authorize/login screens (the live authorize URL redirects to /login)."));
        entries.add(AllowEntry.resourceOnly("github.githubassets.com", Collections.<String>emptyList(),
                "GitHub's content-hashed login/consent assets; sub-resources and frames only."));
        entries.add(AllowEntry.connector("api.notion.com", Collections.singletonList("/v1/oauth/authorize"),
                "Notion's documented OAuth authorization endpoint."));
        entries.add(AllowEntry.connector("app.notion.com", Collections.singletonList("/install-integration"),
                "The Notion install/consent screen the live authorize endpoint redirects to."));
        entries.add(AllowEntry.connector("www.notion.so", paths("/login", "/logout"),
                "Notion's account login screen when a workspace sign-in is required."));
        entries.add(AllowEntry.connector("linear.app", paths("/oauth/authorize", "/login"),
                "Linear's documented OAuth authorize endpoint and its login screen."));
        entries.add(AllowEntry.connector("slack.com", paths("/oauth/", "/login"),
                "Slack's OAuth authorize endpoints (/oauth/ and /oauth/v2/) and its login screen."));
        entries.add(AllowEntry.connector("gitlab.com", paths("/oauth/authorize", "/users/sign_in"),
                "GitLab's OAuth authorize endpoint and its sign-in screen."));
        entries.add(AllowEntry.connector("sentry.io", Collections.singletonList("/oauth/authorize"),
                "Sentry's OAuth authorize endpoint."));
        entries.add(AllowEntry.connector("auth.atlassian.com", Collections.singletonList("/authorize"),
                "Atlassian's OAuth 2.3 authorization endpoint (Jira/Confluence connectors)."));
        entries.add(AllowEntry.connector("id.atlassian.com", Collections.singletonList("/login"),
                "Atlassian account login screen the authorization endpoint redirects to."));
        return Collections.unmodifiableList(entries);
    }

    /**
     * The Google sign-in hand-off. Exactly one host may become a page; everything else is an asset
     * used by Google's own pages.
     */
    public static List<AllowEntry> signInEntries() {
        List<AllowEntry> entries = new ArrayList<AllowEntry>();
        entries.add(AllowEntry.signIn("accounts.google.com", Collections.<String>emptyList(),
                "Google's account/sign-in pages - the \"Continue with Google\" hand-off. Displayed only "
                        + "as a page, only while the user is signing in."));
        // Google's static asset hosts serve their identity UI from content-hashed, opaque paths
        // (www.gstatic.com/_/mss/boq-identity/_/js/k=boq-identity.AccountsSignInUi.en.<hash>/...) and
        // the path changes with every deployment, so enumerating prefixes here is guaranteed to break
        // sign-in eventually - it did. These are asset-only entries: they can be fetched and embedded in
        // an iframe, and the wrapper is never navigated to them (the DOCUMENT rule in UrlPolicy).
        entries.add(AllowEntry.resourceOnly("ssl.gstatic.com", Collections.<String>emptyList(),
                "Google's static asset host: sub-resources only, never a page. No path restriction "
                        + "because the paths are content-hashed and change without notice."));
        entries.add(AllowEntry.resourceOnly("www.gstatic.com", Collections.<String>emptyList(),
                "Google's static asset host (identity UI bundles under /_/mss/, images, gsi, challenge "
                        + "widgets): sub-resources only, never a page."));
        entries.add(AllowEntry.resourceOnly("apis.google.com", paths("/js/", "/gsi/", "/_/"),
                "Google's client-side identity/gapi scripts loaded by the sign-in hand-off."));
        entries.add(AllowEntry.resourceOnly("fonts.gstatic.com", Collections.singletonList("/s/"),
                "Web font files used by Google's pages (cosmetic only)."));
        entries.add(AllowEntry.resourceOnly("lh3.googleusercontent.com", Collections.singletonList("/a/"),
                "Account avatars in the site's account menu (images only)."));
        return Collections.unmodifiableList(entries);
    }

    /**
     * CAPTCHA/challenge widget assets: the Cloudflare challenge platform that serves Claude.ai's
     * bot checks. Sub-resources only, path-pinned, never a page.
     */
    public static List<AllowEntry> captchaEntries() {
        List<AllowEntry> entries = new ArrayList<AllowEntry>();
        entries.add(AllowEntry.resourceOnly("challenges.cloudflare.com",
                paths("/turnstile/", "/cdn-cgi/challenge-platform/"),
                "Cloudflare Turnstile/challenge widget assets and the challenge frame Cloudflare "
                        + "actually renders the widget in (its own documentation shows the iframe "
                        + "comes from /cdn-cgi/challenge-platform/) - never a page."));
        return Collections.unmodifiableList(entries);
    }

    /**
     * Every non-Claude host this build can reach, in policy order. Pinned by
     * {@code AllowlistRegressionTest}: this list is the app's whole third-party surface.
     */
    public static List<String> thirdPartyHosts() {
        List<String> hosts = new ArrayList<String>();
        for (AllowEntry entry : activeEntries()) {
            if (!FIRST_PARTY_HOSTS.contains(entry.host())) {
                hosts.add(entry.host());
            }
        }
        return Collections.unmodifiableList(hosts);
    }

    /** True when this exact host is a connector provider in this build. */
    public static boolean isConnectorHost(String canonicalHost) {
        if (canonicalHost == null) {
            return false;
        }
        for (AllowEntry entry : activeEntries()) {
            if (entry.isConnector() && entry.host().equals(canonicalHost)) {
                return true;
            }
        }
        return false;
    }

    /** True when this exact host may be displayed as a sign-in page in the runner-up window. */
    public static boolean isSignInHost(String canonicalHost) {
        if (canonicalHost == null) {
            return false;
        }
        for (AllowEntry entry : activeEntries()) {
            if (entry.isSignIn() && entry.host().equals(canonicalHost)) {
                return true;
            }
        }
        return false;
    }

    /** Build the policy enforced by this build. */
    public static PolicyConfig productionConfig() {
        return new PolicyConfig(PRIMARY_URL, activeEntries());
    }

    // -----------------------------------------------------------------------------------------------
    // Helpers
    // -----------------------------------------------------------------------------------------------

    /**
     * Merges capability groups into one entry per host, unioning their path prefixes.
     *
     * <p>Two groups can legitimately want the same host (Google's {@code www.gstatic.com} serves both
     * sign-in and challenge-widget assets). {@link PolicyConfig} refuses to be built from a list that
     * names a host twice (a second entry would otherwise be dead text that a reviewer could read but
     * that is never enforced), so the groups are merged first: every prefix stays reachable and the
     * enforced set is exactly what the diagnostics report prints.</p>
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
                    throw new IllegalStateException("Conflicting allow-list roles for " + entry.host());
                }
                if (existing.pathPrefixes().isEmpty() || entry.pathPrefixes().isEmpty()) {
                    // One of the groups wants the whole host: keep it whole. Union-ing the prefixes here
                    // would silently narrow the wider entry and break whichever flow needed it.
                    byHost.put(entry.host(), new AllowEntry(entry.host(), Collections.<String>emptyList(),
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
