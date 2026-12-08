package app.claudewrapper.locked.policy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenRedirectAndParserTest {
    private val policy = ClaudeAllowlist.policy

    @Test
    fun deepNestedReturnChainsFailClosedWithoutStackOverflow() {
        var target = "https://evil.example/"
        repeat(8) { target = "https://claude.ai/login?returnTo=" + java.net.URLEncoder.encode(target, "UTF-8") }
        val d = policy.evaluatePrimaryDocument(target)
        assertTrue(d.denied)
        assertTrue(d.reason.startsWith("DENY:"))
    }

    @Test
    fun legitimateRelativeAndFirstPartyReturnTargetsPass() {
        assertTrue(policy.evaluatePrimaryDocument("https://claude.ai/login?returnTo=%2Fnew%3F").allowed)
        assertTrue(policy.evaluatePrimaryDocument("https://claude.ai/login?returnTo=%2Fchat%2F550e8400-e29b-41d4-a716-446655440000").allowed)
        assertTrue(policy.evaluatePrimaryDocument("https://claude.ai/api/challenge_redirect?to=%2Fthis-route-does-not-exist").allowed)
        assertTrue(policy.evaluatePrimaryDocument("https://claude.ai/login?returnTo=https%3A%2F%2Fclaude.ai%2Fnew").allowed)
    }

    @Test
    fun redirectTargetLookalikeUserinfoAndTraversalAreDenied() {
        val bad = listOf(
            "https://claude.ai/login?returnTo=https%3A%2F%2Fclaude.ai.evil.com%2F",
            "https://claude.ai/login?returnTo=https%3A%2F%2Fclaude.ai%40evil.com%2F",
            "https://claude.ai/login?returnTo=%2F..%2Fevil",
            "https://claude.ai/login?returnTo=%252e%252e%2Fevil",
            "https://claude.ai/login?next=javascript%3Aalert(1)",
            "https://claude.ai/login?url=data%3Atext%2Fhtml%2Cx",
            "https://claude.ai/login?redirect_uri=customscheme%3A%2F%2Fevil",
            "https://accounts.google.com/o/oauth2/v2/auth?redirect_uri=https%3A%2F%2Fclaude.ai%2Flogin%3FreturnTo%3Dhttps%253A%252F%252Fevil.example",
        )
        for (u in bad) {
            val s = if (u.contains("accounts.google.com")) Surface.AUTH_WINDOW_DOCUMENT else Surface.PRIMARY_DOCUMENT
            val d = policy.evaluate(u, s)
            assertTrue("Expected deny for $u, got ${d.reason}", d.denied)
            assertTrue(d.reason.contains("redirect") || d.reason.contains("REDIRECT"))
        }
    }

    @Test
    fun parserRejectsMalformedAuthoritiesPortsAndEscapes() {
        val cases = mapOf(
            "https://" to "empty-host",
            "https://claude.ai:/x" to "malformed-port",
            "https://claude.ai:abc/x" to "malformed-port",
            "https://claude.ai:0/x" to "non-default-port",
            "https://claude.ai/%zz" to "bad-percent-escape",
            "https://claude.ai/%2" to "bad-percent-escape",
            "https://claude.ai/%00" to null, // encoded NUL flagged as encoded separator/control -> denied in policy
            "https://claude.ai/é" to "non-ascii-path",
            "https://-bad.claude.ai/" to "non-canonical-host",
            "https://bad-.claude.ai/" to "non-canonical-host",
            "https://claude..ai/" to "non-canonical-host",
            "https://2130706433/" to "non-canonical-host",
            "claude.ai/login" to "missing-scheme",
            "" to "empty-url",
        )
        for ((raw, expected) in cases) {
            val p = ParsedUrl.parse(raw)
            if (expected != null) {
                assertTrue("Expected Invalid($expected) for $raw, got $p", p is ParsedUrl.Invalid && p.reason == expected)
            }
            assertTrue("Policy must deny $raw", policy.evaluate(raw, Surface.SUBRESOURCE).denied)
        }
    }

    @Test
    fun wssUsesSameHostRulesAsHttpsButNeverUpgradesWs() {
        assertTrue(policy.evaluate("wss://claude.ai/stream", Surface.SUBRESOURCE).allowed)
        assertTrue(policy.evaluate("wss://nexus-websocket-a.intercom.io/socket", Surface.SUBRESOURCE).allowed)
        assertTrue(policy.evaluate("wss://evil.example/socket", Surface.SUBRESOURCE).denied)
        assertFalse(policy.evaluate("ws://claude.ai/stream", Surface.SUBRESOURCE).allowed)
    }

    @Test
    fun connectAuthorityValidation() {
        assertTrue(policy.evaluateTunnelConnect("claude.ai:443").allowed)
        assertTrue(policy.evaluateTunnelConnect("CLAUDE.AI.:443").allowed)
        assertTrue(policy.evaluateTunnelConnect("claude.ai:80").denied)
        assertTrue(policy.evaluateTunnelConnect("claude.ai").denied)
        assertTrue(policy.evaluateTunnelConnect("claude.ai@evil.com:443").denied)
        assertTrue(policy.evaluateTunnelConnect("claude.ai:443@evil.com:443").denied)
        assertTrue(policy.evaluateTunnelConnect("evil.example:443").denied)
        assertEquals("DENY:connect-port-not-443", policy.evaluateTunnelConnect("claude.ai:8443").reason)
    }

    @Test
    fun uuidBlobSubresourceOnlyFromFirstParty() {
        val good = "blob:https://claude.ai/550e8400-e29b-41d4-a716-446655440000"
        assertTrue(policy.evaluate(good, Surface.SUBRESOURCE).allowed)
        assertTrue(policy.evaluate(good, Surface.SUBDOCUMENT).denied)
        assertTrue(policy.evaluate(good, Surface.PRIMARY_DOCUMENT).denied)
        assertTrue(policy.evaluate(good, Surface.AUTH_WINDOW_DOCUMENT).denied)
    }
}
