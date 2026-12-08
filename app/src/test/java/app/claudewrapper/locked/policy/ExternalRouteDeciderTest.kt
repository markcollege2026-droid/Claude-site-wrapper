package app.claudewrapper.locked.policy

import app.claudewrapper.locked.policy.ExternalRouteDecider.Route
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalRouteDeciderTest {
    private val decider = ExternalRouteDecider(ClaudeAllowlist.policy)

    @Test
    fun firstPartyStaysInPrimary() {
        val r = decider.decide("https://claude.ai/new", hasUserGesture = true)
        assertTrue(r is Route.LoadInPrimary)
    }

    @Test
    fun allowlistedExternalLinksRequireUserGesture() {
        val url = "https://www.anthropic.com/privacy"
        val yes = decider.decide(url, hasUserGesture = true)
        assertTrue(yes is Route.OpenCustomTab)
        assertEquals(url, (yes as Route.OpenCustomTab).canonicalHttpsUrl)
        assertTrue(decider.decide(url, hasUserGesture = false) is Route.Deny)
    }

    @Test
    fun unlistedExternalHttpsIsDeniedEvenWithGesture() {
        for (u in listOf("https://example.com/", "https://claude.ai.evil.com/", "https://anthropic.com.evil.example/")) {
            assertTrue(u, decider.decide(u, hasUserGesture = true) is Route.Deny)
        }
    }

    @Test
    fun handoffOpenRedirectQueryIsRejected() {
        val r = decider.decide("https://claude.com/product?url=https%3A%2F%2Fevil.example", hasUserGesture = true)
        assertTrue(r is Route.Deny)
        assertEquals("DENY:open-redirect-target-not-allowlisted", (r as Route.Deny).reason)
    }

    @Test
    fun userInitiatedIdentityLinkOpensAuthWindowNotPrimary() {
        val r = decider.decide(
            "https://appleid.apple.com/auth/authorize?client_id=com.anthropic.claude&redirect_uri=https%3A%2F%2Fclaude.ai%2Flogin%2Fapple-callback",
            hasUserGesture = true,
        )
        assertTrue(r is Route.OpenInAuthWindow)
        assertTrue(decider.decide("https://appleid.apple.com/auth/authorize", hasUserGesture = false) is Route.Deny)
    }

    @Test
    fun intentWithSingleAllowlistedHttpsFallbackRoutesToThatHttpsUrl() {
        val fallback = "https%3A%2F%2Fclaude.com%2Fproduct%2Foverview"
        val r = decider.decide("intent://product/overview#Intent;scheme=https;package=com.android.chrome;S.browser_fallback_url=$fallback;end", true)
        assertTrue(r is Route.OpenCustomTab)
        assertEquals("https://claude.com/product/overview", (r as Route.OpenCustomTab).canonicalHttpsUrl)

        val inApp = decider.decide("intent://new#Intent;scheme=https;S.browser_fallback_url=https%3A%2F%2Fclaude.ai%2Fnew;end", true)
        assertTrue(inApp is Route.LoadInPrimary)
    }

    @Test
    fun dangerousIntentVariantsAreDenied() {
        val denied = listOf(
            "intent://scan/#Intent;scheme=zxing;package=com.google.zxing.client.android;end",
            "intent://x/#Intent;scheme=https;component=com.evil/.Main;S.browser_fallback_url=https%3A%2F%2Fclaude.com%2F;end",
            "intent://x/#Intent;scheme=https;S.browser_fallback_url=http%3A%2F%2Fclaude.com%2F;end",
            "intent://x/#Intent;scheme=https;S.browser_fallback_url=javascript%3Aalert(1);end",
            "intent://x/#Intent;scheme=https;S.browser_fallback_url=https%3A%2F%2Fclaude.com%2F;S.browser_fallback_url=https%3A%2F%2Fevil.example%2F;end",
            "intent://x/#Intent;scheme=https;S.browser_fallback_url=https%3A%2F%2Fclaude.ai.evil.com%2F;end",
            "intent://x/#Intent;scheme=https;S.browser_fallback_url=https%3A%2F%2Fclaude.com%2F",
        )
        for (u in denied) {
            assertTrue(u, decider.decide(u, hasUserGesture = true) is Route.Deny)
        }
    }

    @Test
    fun nonWebSchemesAndCleartextAreDenied() {
        for (u in listOf(
            "javascript:alert(1)", "data:text/html,hi", "file:///etc/hosts", "content://contacts/people",
            "market://details?id=com.anthropic.claude", "mailto:a@example.invalid", "tel:+15550100",
            "slack://open", "http://claude.ai/", "http://claude.com/",
        )) {
            assertTrue(u, decider.decide(u, hasUserGesture = true) is Route.Deny)
        }
    }
}
