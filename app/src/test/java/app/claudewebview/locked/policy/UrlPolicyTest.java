package app.claudewebview.locked.policy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * The adversarial test table for the URL policy.
 *
 * <p>Every case is named after the attack or the requirement it represents, so a failure reads as a
 * statement about the wrapper's behaviour rather than about a string.</p>
 */
public class UrlPolicyTest {

    /** One backslash, spelled without an escape so the test table is readable. */
    private static final char BACKSLASH = (char) 0x5C;

    private static final PolicyConfig POLICY = testPolicy();

    /** A policy with one entry of each role, so each rule can be exercised in isolation. */
    static PolicyConfig testPolicy() {
        List<AllowEntry> entries = new ArrayList<AllowEntry>();
        entries.add(AllowEntry.app("claude.ai", "test app host"));
        entries.add(AllowEntry.app("www.claude.ai", "test app host"));
        entries.add(AllowEntry.auth("accounts.google.com",
                java.util.Arrays.asList("/o/oauth2/", "/signin/"), "test auth host"));
        entries.add(AllowEntry.auth("appleid.apple.com",
                java.util.Arrays.asList("/auth/authorize"), "test auth host"));
        entries.add(AllowEntry.connector("github.com",
                java.util.Arrays.asList("/login/oauth/authorize"), "test connector host"));
        entries.add(AllowEntry.asset("cdn.example-assets.net",
                java.util.Arrays.asList("/static/"), "test asset host"));
        entries.add(AllowEntry.handoff("support.claude.com",
                java.util.Collections.<String>emptyList(), "test handoff host"));
        return new PolicyConfig("https://claude.ai/", entries);
    }

    private static void assertBlocked(String url, UrlPolicy.TrafficClass trafficClass,
                                      BlockReason expected) {
        PolicyResult result = UrlPolicy.evaluate(url, POLICY, trafficClass);
        assertFalse("expected a refusal for " + url + " got " + result.describe(), result.isAllowed());
        assertEquals("wrong reason for " + url + " (" + result.describe() + ")",
                expected, result.reason());
    }

    private static void assertAllowed(String url, UrlPolicy.TrafficClass trafficClass) {
        PolicyResult result = UrlPolicy.evaluate(url, POLICY, trafficClass);
        assertTrue("expected an allow for " + url + " got " + result.describe(), result.isAllowed());
    }

    // ---------------------------------------------------------------------------------------------
    // Legitimate URLs
    // ---------------------------------------------------------------------------------------------

    @Test
    public void allowsFirstPartyPages() {
        assertAllowed("https://claude.ai/", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT);
        assertAllowed("https://claude.ai/new", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT);
        assertAllowed("https://claude.ai/chat/1234-abcd", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT);
        assertAllowed("https://www.claude.ai/login", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT);
        assertAllowed("https://claude.ai/?x=1#frag", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT);
        // An explicit port is refused even when it is the default one: no allow-listed URL carries one.
        assertBlocked("https://claude.ai:443/", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT,
                BlockReason.PORT_NOT_ALLOWED);
    }

    @Test
    public void allowsAuthPagesOnlyInTheAuthWindow() {
        // A Google sign-in page is a document for the auth window ...
        assertAllowed("https://accounts.google.com/o/oauth2/v2/auth?client_id=x",
                UrlPolicy.TrafficClass.AUTH_DOCUMENT);
        // ... and a refusal for the app's own page.
        assertBlocked("https://accounts.google.com/o/oauth2/v2/auth",
                UrlPolicy.TrafficClass.PRIMARY_DOCUMENT, BlockReason.AUTH_WINDOW_ONLY);
    }

    @Test
    public void connectorPageIsAnAuthWindowDocumentButNeverTheAppPage() {
        assertAllowed("https://github.com/login/oauth/authorize?client_id=x",
                UrlPolicy.TrafficClass.AUTH_DOCUMENT);
        assertBlocked("https://github.com/login/oauth/authorize",
                UrlPolicy.TrafficClass.PRIMARY_DOCUMENT, BlockReason.AUTH_WINDOW_ONLY);
        // Outside the authorize path, even the auth window refuses it.
        assertBlocked("https://github.com/torvalds/linux",
                UrlPolicy.TrafficClass.AUTH_DOCUMENT, BlockReason.PATH_NOT_ALLOWED);
    }

    @Test
    public void assetHostMayServeSubresourcesAndFramesButNeverBeAPage() {
        assertAllowed("https://cdn.example-assets.net/static/app.js",
                UrlPolicy.TrafficClass.SUBRESOURCE);
        assertAllowed("https://cdn.example-assets.net/static/widget.html",
                UrlPolicy.TrafficClass.SUBDOCUMENT);
        assertBlocked("https://cdn.example-assets.net/static/widget.html",
                UrlPolicy.TrafficClass.PRIMARY_DOCUMENT, BlockReason.DOCUMENT_NOT_ALLOWED);
        assertBlocked("https://cdn.example-assets.net/static/widget.html",
                UrlPolicy.TrafficClass.AUTH_DOCUMENT, BlockReason.DOCUMENT_NOT_ALLOWED);
    }

    @Test
    public void handoffHostIsNeverLoadedByTheWebView() {
        for (UrlPolicy.TrafficClass trafficClass : UrlPolicy.TrafficClass.values()) {
            assertBlocked("https://support.claude.com/en/", trafficClass, BlockReason.HANDOFF_ONLY);
        }
    }

    @Test
    public void allowsInertBrowserSchemesOnlyWhereTheBrowserUsesThem() {
        assertAllowed("about:blank", UrlPolicy.TrafficClass.SUBDOCUMENT);
        assertAllowed("about:blank", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT);
        assertAllowed("data:image/png;base64,iVBORw0KGgo=", UrlPolicy.TrafficClass.SUBRESOURCE);
        assertBlocked("data:text/html,<script>alert(1)</script>",
                UrlPolicy.TrafficClass.PRIMARY_DOCUMENT, BlockReason.UNSUPPORTED_SCHEME);
    }

    @Test
    public void blobUrlsRequireAnAllowListedOrigin() {
        assertAllowed("blob:https://claude.ai/9a1c-uuid", UrlPolicy.TrafficClass.SUBRESOURCE);
        assertBlocked("blob:https://evil.example/9a1c-uuid", UrlPolicy.TrafficClass.SUBRESOURCE,
                BlockReason.HOST_NOT_ALLOWED);
        assertBlocked("blob:null/9a1c-uuid", UrlPolicy.TrafficClass.SUBRESOURCE,
                BlockReason.UNSUPPORTED_SCHEME);
    }

    // ---------------------------------------------------------------------------------------------
    // Look-alike hosts
    // ---------------------------------------------------------------------------------------------

    @Test
    public void refusesLookAlikeDomains() {
        String[] urls = {
                "https://claude.ai.evil.com/",
                "https://evil.com/claude.ai",
                "https://claude-ai.com/",
                "https://claudeai.com/",
                "https://claude.ai.cc/",
                "https://claude.ai.co/",
                "https://xclaude.ai/",
                "https://claude.ai./",              // trailing dot = a different browser origin
                "https://claude.ai../",
                "https://www.claude.ai.evil.com/",
                "https://claude.ai%2eevil.com/",
                "https://xn--claude-9ra.ai/",        // punycode look-alike
                "https://\u0430claude.ai/",          // Cyrillic 'а'
                "https://claude.ai\u0000.evil.com/", // NUL (also a control character)
                "https://sub.claude.ai/",            // subdomains are not implicitly trusted
                "https://api.staging.claude.ai/",
                "https://claude.ai.",                // trailing dot, no path
        };
        for (String url : urls) {
            PolicyResult result = UrlPolicy.evaluate(url, POLICY, UrlPolicy.TrafficClass.PRIMARY_DOCUMENT);
            assertFalse("must refuse " + url, result.isAllowed());
        }
        assertBlocked("https://claude.ai.evil.com/", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT,
                BlockReason.HOST_NOT_ALLOWED);
    }

    // ---------------------------------------------------------------------------------------------
    // Userinfo and parser differentials
    // ---------------------------------------------------------------------------------------------

    @Test
    public void refusesUserinfoTricks() {
        assertBlocked("https://claude.ai@evil.com/", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT,
                BlockReason.USERINFO_PRESENT);
        assertBlocked("https://evil.com@claude.ai/", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT,
                BlockReason.USERINFO_PRESENT);
        assertBlocked("https://user:pass@claude.ai/", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT,
                BlockReason.USERINFO_PRESENT);
        // The host simply is not a valid DNS name: refused before it is ever compared.
        assertBlocked("https://claude.ai%40evil.com/", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT,
                BlockReason.INVALID_HOST);
    }

    @Test
    public void refusesBackslashAmbiguity() {
        // Built with a named constant so the four backslashes in this file cannot be misread: in a
        // Java literal a single backslash is written "\" - here it is spelled out once, above.
        assertBlocked("https://evil.com" + BACKSLASH + "@claude.ai/", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT,
                BlockReason.BACKSLASH_AMBIGUITY);
        assertBlocked("https:" + BACKSLASH + BACKSLASH + "evil.com/", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT,
                BlockReason.BACKSLASH_AMBIGUITY);
        assertBlocked("https://claude.ai" + BACKSLASH + "evil.com", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT,
                BlockReason.BACKSLASH_AMBIGUITY);
    }

    @Test
    public void removesTabsAndNewlinesLikeTheWhatwgParserThenJudgesTheResult() {
        // Chromium turns "java\nscript:" into "javascript:", so must we: the scheme is judged after
        // the same removal, and refused as unsupported.
        assertBlocked("java\nscript:alert(1)", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT,
                BlockReason.UNSUPPORTED_SCHEME);
        // A tab inside an authority is removed in exactly the place a browser removes it, so the host
        // that is judged is the host Chromium will visit: "clau<tab>de.ai" is "claude.ai" for both.
        // (The rule that matters is agreement with the browser, not rejecting the string.)
        assertAllowed("https://clau\tde.ai/", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT);
        // Leading/trailing whitespace is stripped (the WHATWG parser does the same), then judged.
        assertAllowed("https://claude.ai/ ", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT);
    }

    @Test
    public void refusesControlCharactersEverywhere() {
        // Inside the URL a control character is refused, never silently stripped.
        assertBlocked("https://claude.ai/a\u0000b", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT,
                BlockReason.CONTROL_CHARACTER);
        assertBlocked("https://claude.ai/a\u0007b", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT,
                BlockReason.CONTROL_CHARACTER);
        assertBlocked("https://claude.ai/a\u007fb", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT,
                BlockReason.CONTROL_CHARACTER);
        // A trailing control character is stripped by the WHATWG parser, exactly as here, so this is
        // the same URL a browser would visit: allowed, and it is the canonical host.
        assertAllowed("https://claude.ai/\u0000", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT);
    }

    // ---------------------------------------------------------------------------------------------
    // Schemes
    // ---------------------------------------------------------------------------------------------

    @Test
    public void refusesEveryNonHttpsSchemeForDocuments() {
        String[] urls = {
                "javascript:alert(document.cookie)",
                "JavaScript:alert(1)",
                "intent://scan/#Intent;scheme=zxing;end",
                "file:///etc/passwd",
                "content://com.android.providers.media.documents/document/1",
                "market://details?id=com.example",
                "mailto:someone@example.com",
                "tel:+15551234",
                "whatsapp://send?text=hi",
                "ftp://claude.ai/",
                "ws://claude.ai/socket",
                "wss://claude.ai/socket",
                "https:/claude.ai/",       // no authority introducer
                "https:claude.ai/",
                "//claude.ai/",            // scheme-relative
                "claude.ai",               // bare host
                "http://claude.ai/",
                "HTTP://claude.ai/",
        };
        for (String url : urls) {
            PolicyResult result = UrlPolicy.evaluate(url, POLICY, UrlPolicy.TrafficClass.PRIMARY_DOCUMENT);
            assertFalse("must refuse " + url, result.isAllowed());
        }
        assertBlocked("javascript:alert(1)", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT,
                BlockReason.UNSUPPORTED_SCHEME);
        assertBlocked("intent://scan/#Intent;scheme=zxing;end",
                UrlPolicy.TrafficClass.SUBRESOURCE, BlockReason.UNSUPPORTED_SCHEME);
        assertBlocked("http://claude.ai/", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT,
                BlockReason.SCHEME_NOT_HTTPS);
    }

    // ---------------------------------------------------------------------------------------------
    // Ports, IP literals, empty and null input
    // ---------------------------------------------------------------------------------------------

    @Test
    public void refusesNonStandardPortsAndIpLiterals() {
        assertBlocked("https://claude.ai:8443/", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT,
                BlockReason.PORT_NOT_ALLOWED);
        assertBlocked("https://claude.ai:0/", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT,
                BlockReason.PORT_NOT_ALLOWED);
        assertBlocked("https://claude.ai:/", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT,
                BlockReason.PORT_NOT_ALLOWED);
        assertBlocked("https://[::1]/", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT,
                BlockReason.IP_LITERAL_HOST);
        assertBlocked("https://127.0.0.1/", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT,
                BlockReason.INVALID_HOST);
        assertBlocked("https://2130706433/", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT,
                BlockReason.INVALID_HOST);
        // Localhost-style single-label hosts are not DNS names at all.
        assertBlocked("https://localhost/", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT,
                BlockReason.INVALID_HOST);
    }

    @Test
    public void refusesEmptyAndNullInput() {
        assertBlocked(null, UrlPolicy.TrafficClass.PRIMARY_DOCUMENT, BlockReason.NULL_URL);
        assertBlocked("", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT, BlockReason.EMPTY_URL);
        assertBlocked("   ", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT, BlockReason.EMPTY_URL);
        assertBlocked("https:///path", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT,
                BlockReason.EMPTY_HOST);
        assertBlocked("https://", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT,
                BlockReason.EMPTY_HOST);
        assertBlocked("https://?q=1", UrlPolicy.TrafficClass.PRIMARY_DOCUMENT,
                BlockReason.EMPTY_HOST);
    }

    // ---------------------------------------------------------------------------------------------
    // Path pins
    // ---------------------------------------------------------------------------------------------

    @Test
    public void enforcesPathPrefixesOnPinnedEntries() {
        assertBlocked("https://accounts.google.com/some/other/page",
                UrlPolicy.TrafficClass.AUTH_DOCUMENT, BlockReason.PATH_NOT_ALLOWED);
        // A percent-encoded separator must not turn a non-matching path into a matching one.
        assertBlocked("https://accounts.google.com/o/oauth2%2f..%2fadmin",
                UrlPolicy.TrafficClass.AUTH_DOCUMENT, BlockReason.PATH_NOT_ALLOWED);
        // Dot-segments are refused outright on a pinned entry, even if the prefix matches.
        assertBlocked("https://accounts.google.com/o/oauth2/../../admin",
                UrlPolicy.TrafficClass.AUTH_DOCUMENT, BlockReason.PATH_NOT_ALLOWED);
        // A pin written with a trailing slash also matches the exact path without it.
        assertAllowed("https://appleid.apple.com/auth/authorize",
                UrlPolicy.TrafficClass.AUTH_DOCUMENT);
        // ... and a deeper path under it matches by prefix.
        assertAllowed("https://appleid.apple.com/auth/authorize?x=1",
                UrlPolicy.TrafficClass.AUTH_DOCUMENT);
    }

    @Test
    public void pathIsTakenFromTheRawUrlNotTheQuery() {
        // "/?next=/o/oauth2/" must not satisfy the /o/oauth2/ pin.
        assertBlocked("https://accounts.google.com/?next=/o/oauth2/",
                UrlPolicy.TrafficClass.AUTH_DOCUMENT, BlockReason.PATH_NOT_ALLOWED);
        // A '#' can never smuggle a path either.
        assertBlocked("https://accounts.google.com/#/o/oauth2/",
                UrlPolicy.TrafficClass.AUTH_DOCUMENT, BlockReason.PATH_NOT_ALLOWED);
    }

    // ---------------------------------------------------------------------------------------------
    // Tunnels (the proxy layer)
    // ---------------------------------------------------------------------------------------------

    @Test
    public void tunnelOnlyOpensAllowListedHostsOnTheDefaultPort() {
        assertTrue(UrlPolicy.evaluateTunnel("claude.ai", 443, POLICY).isAllowed());
        assertTrue(UrlPolicy.evaluateTunnel("CLAUDE.AI", 443, POLICY).isAllowed());
        assertTrue(UrlPolicy.evaluateTunnel("cdn.example-assets.net", 443, POLICY).isAllowed());
        assertFalse("unknown host", UrlPolicy.evaluateTunnel("evil.example", 443, POLICY).isAllowed());
        assertFalse("wrong port", UrlPolicy.evaluateTunnel("claude.ai", 8443, POLICY).isAllowed());
        assertFalse("ip literal", UrlPolicy.evaluateTunnel("127.0.0.1", 443, POLICY).isAllowed());
        assertFalse("userinfo", UrlPolicy.evaluateTunnel("evil.example@claude.ai", 443, POLICY).isAllowed());
        assertFalse("empty", UrlPolicy.evaluateTunnel("", 443, POLICY).isAllowed());
        assertFalse("null", UrlPolicy.evaluateTunnel(null, 443, POLICY).isAllowed());
    }

    // ---------------------------------------------------------------------------------------------
    // Fail-closed behaviour of the API itself
    // ---------------------------------------------------------------------------------------------

    @Test
    public void neverThrowsAndNeverReturnsNull() {
        String[] garbage = {null, "", ":", "::", "://", "https://:", "https://@", "%%%",
                "\u0000\u0001\u0002", "https://\u00e9\u00e9/", "https://a.b.c.d.e/", "a:b:c:d"};
        for (String input : garbage) {
            for (UrlPolicy.TrafficClass trafficClass : UrlPolicy.TrafficClass.values()) {
                PolicyResult result = UrlPolicy.evaluate(input, POLICY, trafficClass);
                assertNotNull(result);
                if (result.isAllowed()) {
                    fail("garbage input was allowed: " + input + " (" + result.describe() + ")");
                }
            }
        }
        // A null traffic class is a caller bug: it must fail closed, not throw.
        PolicyResult result = UrlPolicy.evaluate("https://claude.ai/", POLICY, null);
        assertFalse(result.isAllowed());
        // A null policy is a caller bug too.
        assertFalse(UrlPolicy.evaluate("https://claude.ai/", null,
                UrlPolicy.TrafficClass.PRIMARY_DOCUMENT).isAllowed());
    }

    @Test
    public void hostCanonicalisationIsStrict() {
        assertEquals("claude.ai", UrlPolicy.canonicalizeHost("CLAUDE.AI"));
        assertEquals("claude.ai", UrlPolicy.canonicalizeHost("Claude.Ai"));
        assertNull("trailing dot", UrlPolicy.canonicalizeHost("claude.ai."));
        assertNull("leading dot", UrlPolicy.canonicalizeHost(".claude.ai"));
        assertNull("double dot", UrlPolicy.canonicalizeHost("claude..ai"));
        assertNull("no dot", UrlPolicy.canonicalizeHost("claude"));
        assertNull("underscore", UrlPolicy.canonicalizeHost("claude_ai.com"));
        assertNull("percent", UrlPolicy.canonicalizeHost("claude%2eai"));
        assertNull("non-ascii", UrlPolicy.canonicalizeHost("cl\u0430ude.ai"));
        assertNull("numeric tld", UrlPolicy.canonicalizeHost("1.2.3.4"));
        assertNull("empty label", UrlPolicy.canonicalizeHost("claude..ai"));
        assertNull("leading hyphen", UrlPolicy.canonicalizeHost("-claude.ai"));
        assertNull("trailing hyphen", UrlPolicy.canonicalizeHost("claude-.ai"));
    }

    @Test
    public void policyConfigRefusesDuplicatesAndAnUnusableStartPage() {
        List<AllowEntry> duplicate = new ArrayList<AllowEntry>();
        duplicate.add(AllowEntry.app("claude.ai", "one"));
        duplicate.add(AllowEntry.app("claude.ai", "two"));
        try {
            new PolicyConfig("https://claude.ai/", duplicate);
            fail("a duplicate host must be rejected at construction");
        } catch (IllegalArgumentException expected) {
            // ok
        }
        List<AllowEntry> onlyAsset = new ArrayList<AllowEntry>();
        onlyAsset.add(AllowEntry.asset("cdn.example-assets.net",
                java.util.Collections.<String>emptyList(), "asset"));
        try {
            new PolicyConfig("https://claude.ai/", onlyAsset);
            fail("a start page that is not an app page must be rejected");
        } catch (IllegalStateException expected) {
            // ok
        }
    }
}
