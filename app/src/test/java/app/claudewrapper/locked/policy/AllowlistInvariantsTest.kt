package app.claudewrapper.locked.policy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AllowlistInvariantsTest {
    private val rules = ClaudeAllowlist.rules

    @Test
    fun ruleIdsAreUniqueAndEveryRuleIsDocumented() {
        assertTrue(rules.size >= 45)
        assertEquals(rules.size, rules.map { it.id }.toSet().size)
        for (r in rules) {
            assertTrue("${r.id} category", r.category.isNotBlank())
            assertTrue("${r.id} reason", r.reason.length >= 20)
            assertTrue("${r.id} evidence", r.evidence.length >= 20)
            assertFalse("Unverified logged-in entries must not be active grants: ${r.id}", r.evidenceStatus == EvidenceStatus.UNVERIFIED_LOGGED_IN)
            val allText = "${r.id} ${r.category} ${r.reason} ${r.evidence}".lowercase()
            assertFalse("Arena reference leaked into ${r.id}", allText.contains("arena.ai") || allText.contains("arenawebview"))
        }
    }

    @Test
    fun onlyExactClaudeAiMayLoadInPrimaryWebView() {
        val primary = rules.filter { it.primaryDocument }
        assertEquals(listOf("claude.ai"), primary.map { (it.host as HostPattern.Exact).host })
        assertTrue(ClaudeAllowlist.policy.isFirstPartyAppHost("claude.ai"))
        assertFalse(ClaudeAllowlist.policy.isFirstPartyAppHost("assets.claude.ai"))
        assertFalse(ClaudeAllowlist.policy.isFirstPartyAppHost("accounts.google.com"))
    }

    @Test
    fun identityProvidersNeverLoadInPrimary() {
        for (url in listOf(
            "https://accounts.google.com/o/oauth2/v2/auth?client_id=x",
            "https://accounts.google.com/v3/signin/identifier",
            "https://accounts.youtube.com/accounts/CheckConnection",
            "https://appleid.apple.com/auth/authorize?client_id=x",
            "https://appleid.cdn-apple.com/appleauth/static/a.js",
        )) {
            assertTrue("Must never be primary: $url", ClaudeAllowlist.policy.evaluatePrimaryDocument(url).denied)
        }
    }

    @Test
    fun wildcardsAreLimitedToEvidenceJustifiedSingleLabels() {
        val wildcards = rules.filter { it.host is HostPattern.SingleLabelWildcard }
        assertEquals(
            setOf("w.hcaptcha.com", "claudemcpcontent.com"),
            wildcards.map { (it.host as HostPattern.SingleLabelWildcard).suffix }.toSet(),
        )
        for (w in wildcards) {
            assertFalse("${w.id} must never be primary", w.primaryDocument)
            assertFalse("${w.id} must never be auth window", w.authWindowDocument)
        }
        val hcaptcha = wildcards.single { (it.host as HostPattern.SingleLabelWildcard).suffix == "w.hcaptcha.com" }
        assertFalse("hCaptcha session wildcard is subresource-only", hcaptcha.subdocument)
    }

    @Test
    fun tunnelCapabilityMatchesWebViewSurfacesAndHandoffHasNoWebViewGrant() {
        for (r in rules) {
            if (r.bucket == Bucket.EXTERNAL_HANDOFF) {
                assertTrue("${r.id} handoff flag", r.externalHandoff)
                assertFalse("${r.id} primary", r.primaryDocument)
                assertFalse("${r.id} auth", r.authWindowDocument)
                assertFalse("${r.id} frame", r.subdocument)
                assertFalse("${r.id} subresource", r.subresource)
                assertFalse("${r.id} tunnel", r.tunnel)
            } else {
                val anySurface = r.primaryDocument || r.authWindowDocument || r.subdocument || r.subresource
                assertTrue("${r.id} needs tunnel for ProxyController CONNECT", r.tunnel == anySurface)
                assertFalse("${r.id} not handoff", r.externalHandoff)
            }
        }
    }

    @Test
    fun thirdPartyCookiesStayDisabledByDefault() {
        assertTrue(rules.none { it.allowThirdPartyCookiesInAuthWindow })
    }

    @Test
    fun segmentBoundaryPathMatching() {
        assertTrue(AllowRule.segmentPrefixMatches("/login", "/login"))
        assertTrue(AllowRule.segmentPrefixMatches("/login", "/login/popup-google-auth"))
        assertFalse(AllowRule.segmentPrefixMatches("/login", "/loginfoo"))
        assertFalse(AllowRule.segmentPrefixMatches("/auth", "/authentication"))
        assertTrue(AllowRule.segmentPrefixMatches("/", "/anything"))
    }

    @Test
    fun valueEqualityIncludesSurfaceCapabilitiesAndRole() {
        val base = ClaudeAllowlist.inAppNavigation.single()
        assertNotNull(base.copy(subresource = false))
        assertFalse(base == base.copy(subresource = false))
        assertFalse(base == base.copy(bucket = Bucket.AUTH_AND_POPUP, primaryDocument = false))
    }

    @Test
    fun excludedSpeculativeHostsRemainDeniedEverywhere() {
        val speculative = listOf(
            "https://api-staging.anthropic.com/",
            "https://a-api.anthropic.com/",
            "https://a-cdn.anthropic.com/",
            "https://foo.tunnel.anthropic.com/",
            "https://checkout.stripe.com/c/pay/test",
            "https://claude.okta.com/sso",
            "https://tenant.workos.com/sso",
            "https://evil.intercom-chat.com/m",
            "https://random.us5.datadoghq.com/api/v2/rum",
            "https://sandbox-api.goodstack.io/",
            "https://dnstest.dev/",
            "https://ca1.cloudflarecaptcha.com/",
            "https://www.claude.ai/",
            "https://staging.claude.ai/",
            "https://preview.claude.ai/",
            "https://mcp.slack.com/mcp",
            "https://mcp.notion.com/mcp",
            "https://gdrive.mcp.claude.com/mcp",
            "https://claudemcpclient.com/",
        )
        for (u in speculative) {
            for (s in Surface.entries) {
                assertTrue("Expected deny on $s for $u", ClaudeAllowlist.policy.evaluate(u, s).denied)
            }
            assertTrue("Expected no handoff for $u", ExternalRouteDecider(ClaudeAllowlist.policy).decide(u, true) is ExternalRouteDecider.Route.Deny)
        }
    }
}
