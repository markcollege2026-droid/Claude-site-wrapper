package app.claudewebview.locked.policy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Pins the production allow-list.
 *
 * <p>Widening the reachable host set must be a deliberate, visible change: every addition shows up here
 * as a failing assertion that names the host, and the fix is to add the host to the expected list *and*
 * to the dependency map with the evidence that put it there. The test also checks the structural rules
 * that make the list safe (no duplicates, no wildcards, canonical hosts only, every path-pinned entry
 * actually pinned where a page is involved).</p>
 */
public class AllowlistRegressionTest {

    /**
     * The complete third-party surface of this build, by role. Adding a host is a change to this list.
     * Kept sorted so a diff is readable.
     */
    private static final List<String> EXPECTED_AUTH_HOSTS = Arrays.asList(
            "accounts.google.com",
            "apis.google.com",
            "appleid.apple.com",
            "appleid.cdn-apple.com",
            "fonts.gstatic.com",
            "idmsa.apple.com",
            "lh3.googleusercontent.com",
            "ssl.gstatic.com",
            "www.gstatic.com");

    private static final List<String> EXPECTED_CONNECTOR_HOSTS = Arrays.asList();

    private static final List<String> EXPECTED_ASSET_HOSTS = Arrays.asList();

    private static final List<String> EXPECTED_OPTIONAL_ASSET_HOSTS = Arrays.asList(
            "brunhild.challenges.cloudflare.com",
            "challenges.cloudflare.com");

    private static final List<String> EXPECTED_HANDOFF_HOSTS = Arrays.asList();

    private static List<String> hostsOf(List<AllowEntry> entries) {
        List<String> hosts = new ArrayList<String>();
        for (AllowEntry entry : entries) {
            hosts.add(entry.host());
        }
        return hosts;
    }

    private static List<String> sorted(List<String> values) {
        List<String> copy = new ArrayList<String>(values);
        java.util.Collections.sort(copy);
        return copy;
    }

    @Test
    public void firstPartyHosts() {
        assertEquals("first-party entries changed; update this list and docs/claude-dependency-map.md",
                Arrays.asList("api.claude.ai", "claude.ai", "www.claude.ai"),
                sorted(hostsOf(ClaudeAllowlist.appEntries())));
        for (AllowEntry entry : ClaudeAllowlist.appEntries()) {
            assertTrue("first-party entries must be Role.APP: " + entry.host(), entry.isApp());
        }
    }

    @Test
    public void authHostsArePinned() {
        assertEquals("the auth host set changed; a new host needs evidence in the dependency map",
                EXPECTED_AUTH_HOSTS, sorted(hostsOf(ClaudeAllowlist.authEntries())));
    }

    @Test
    public void connectorHostsArePinned() {
        assertEquals(EXPECTED_CONNECTOR_HOSTS, sorted(hostsOf(ClaudeAllowlist.connectorEntries())));
    }

    @Test
    public void assetHostsArePinned() {
        assertEquals(EXPECTED_ASSET_HOSTS, sorted(hostsOf(ClaudeAllowlist.assetEntries())));
    }

    @Test
    public void optionalAssetHostsArePinned() {
        assertEquals(EXPECTED_OPTIONAL_ASSET_HOSTS,
                sorted(hostsOf(ClaudeAllowlist.optionalAssetEntries())));
    }

    @Test
    public void handoffHostsArePinned() {
        assertEquals(EXPECTED_HANDOFF_HOSTS, sorted(hostsOf(ClaudeAllowlist.handoffEntries())));
    }

    @Test
    public void everyEntryIsActiveExactlyOnceAndHasNoDuplicateHost() {
        List<AllowEntry> active = ClaudeAllowlist.activeEntries();
        Set<String> seen = new HashSet<String>();
        for (AllowEntry entry : active) {
            assertNotNull("null entry", entry);
            assertTrue("duplicate host in active policy: " + entry.host(), seen.add(entry.host()));
            assertTrue("entry has no purpose text: " + entry.host(), !entry.purpose().isEmpty());
            // Exact hosts only: an entry may not contain a wildcard at all (there is no syntax for it,
            // but a literal '*' would be a host character only by accident, so assert it is absent).
            assertFalse("wildcard in allow-list host: " + entry.host(), entry.host().contains("*"));
            assertEquals("allow-list hosts must be canonical", entry.host(),
                    UrlPolicy.canonicalizeHost(entry.host()));
        }
    }

    @Test
    public void pageRolesArePathPinned() {
        // Every entry that may become a *document* in the auth window must be pinned to a path: a
        // whole-host auth document would turn the provider's site into a browser.
        for (AllowEntry entry : ClaudeAllowlist.activeEntries()) {
            if (entry.isAuth() || entry.isConnector()) {
                assertTrue("auth/connector document entries must be path-pinned: " + entry.host(),
                        entry.isPathRestricted());
            }
        }
        // First-party app pages are not pinned: the whole product is the app.
        for (AllowEntry entry : ClaudeAllowlist.appEntries()) {
            assertFalse("app pages must not be path-pinned: " + entry.host(), entry.isPathRestricted());
        }
    }

    @Test
    public void handoffEntriesAreNeverReachableFromTheWebView() {
        PolicyConfig config = ClaudeAllowlist.productionConfig();
        for (AllowEntry entry : ClaudeAllowlist.handoffEntries()) {
            String url = "https://" + entry.host() + "/";
            for (UrlPolicy.TrafficClass trafficClass : UrlPolicy.TrafficClass.values()) {
                PolicyResult result = UrlPolicy.evaluate(url, config, trafficClass);
                assertFalse("hand-off host must be refused in the WebView: " + entry.host()
                        + " (" + trafficClass + ")", result.isAllowed());
            }
        }
    }

    @Test
    public void assetEntriesCanServeResourcesButNeverBecomePages() {
        PolicyConfig config = ClaudeAllowlist.productionConfig();
        for (AllowEntry entry : ClaudeAllowlist.activeEntries()) {
            if (!entry.isAsset()) {
                continue;
            }
            String url = "https://" + entry.host() + "/";
            assertFalse("asset host must not become the app page: " + entry.host(),
                    config.evaluatePrimaryDocument(url).isAllowed());
            assertFalse("asset host must not become an auth window document: " + entry.host(),
                    config.evaluateAuthWindowDocument(url).isAllowed());
        }
    }

    @Test
    public void productionConfigStartsOnClaudeAi() {
        PolicyConfig config = ClaudeAllowlist.productionConfig();
        assertEquals("https://claude.ai/", config.primaryUrl());
        assertTrue(config.evaluatePrimaryDocument(config.primaryUrl()).isAllowed());
        assertTrue(config.isAppNavigation("https://claude.ai/new"));
        assertFalse("a login page is not the app's start page",
                config.isAppNavigation("https://accounts.google.com/signin/v2/identifier"));
    }

    @Test
    public void cloudflareChallengeIsUsableAsAFrameAndAnAssetOnly() {
        PolicyConfig config = ClaudeAllowlist.productionConfig();
        String widget = "https://challenges.cloudflare.com/turnstile/v0/api.js";
        String frame = "https://challenges.cloudflare.com/cdn-cgi/challenge-platform/h/b/turnstile/f/x";
        assertTrue(config.evaluateRequest(widget).isAllowed());
        assertTrue(config.evaluateSubdocument(frame).isAllowed());
        assertFalse("the challenge host must never become the page",
                config.evaluatePrimaryDocument(frame).isAllowed());
        // A different path on Cloudflare's challenge host is refused: the pin is the widget, not the CDN.
        assertFalse(config.evaluateRequest("https://challenges.cloudflare.com/other/thing").isAllowed());
    }

    @Test
    public void capabilitySwitchesActuallyRemoveHosts() {
        // The switches are constants, so this asserts the *relationship* rather than toggling them:
        // when a group is off, its hosts must be absent from the active policy.
        Set<String> active = new HashSet<String>(hostsOf(ClaudeAllowlist.activeEntries()));
        if (!ClaudeAllowlist.ENABLE_GOOGLE_SIGN_IN) {
            assertFalse(active.contains("accounts.google.com"));
        }
        if (!ClaudeAllowlist.ENABLE_BOT_PROTECTION) {
            assertFalse(active.contains("challenges.cloudflare.com"));
        }
        if (!ClaudeAllowlist.ENABLE_CONNECTORS) {
            for (AllowEntry entry : ClaudeAllowlist.connectorEntries()) {
                fail("connectors disabled but " + entry.host() + " is still an entry");
            }
        }
        // Sanity: at least the app itself is always present.
        assertTrue(active.contains("claude.ai"));
    }

    @Test
    public void mergeRefusesConflictingRoles() {
        List<List<AllowEntry>> groups = new ArrayList<List<AllowEntry>>();
        groups.add(Arrays.asList(AllowEntry.app("claude.ai", "app")));
        groups.add(Arrays.asList(AllowEntry.asset("claude.ai",
                java.util.Collections.<String>emptyList(), "asset")));
        try {
            ClaudeAllowlist.merge(groups);
            fail("a host with two different roles must be rejected, not silently resolved");
        } catch (IllegalStateException expected) {
            // ok
        }
    }

    @Test
    public void mergeUnionsPathsButKeepsAWholeHostWhole() {
        List<List<AllowEntry>> groups = new ArrayList<List<AllowEntry>>();
        groups.add(Arrays.asList(AllowEntry.asset("example.test", Arrays.asList("/a/"), "one")));
        groups.add(Arrays.asList(AllowEntry.asset("example.test", Arrays.asList("/b/"), "one")));
        List<AllowEntry> merged = ClaudeAllowlist.merge(groups);
        assertEquals(1, merged.size());
        assertTrue(merged.get(0).matchesPath("/a/x"));
        assertTrue(merged.get(0).matchesPath("/b/x"));
        assertFalse(merged.get(0).matchesPath("/c/x"));

        List<List<AllowEntry>> overlapping = new ArrayList<List<AllowEntry>>();
        overlapping.add(Arrays.asList(AllowEntry.asset("example.test", Arrays.asList("/a/"), "one")));
        overlapping.add(Arrays.asList(AllowEntry.asset("example.test",
                java.util.Collections.<String>emptyList(), "whole")));
        List<AllowEntry> wide = ClaudeAllowlist.merge(overlapping);
        assertEquals(1, wide.size());
        assertFalse("a whole-host entry must stay whole after a merge", wide.get(0).isPathRestricted());
        assertTrue(wide.get(0).matchesPath("/anything"));
    }
}
