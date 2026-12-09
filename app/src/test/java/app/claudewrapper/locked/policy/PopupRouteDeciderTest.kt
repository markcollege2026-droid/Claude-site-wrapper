package app.claudewrapper.locked.policy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PopupRouteDeciderTest {
    private val googleStart =
        "https://accounts.google.com/o/oauth2/v2/auth?client_id=test&redirect_uri=https%3A%2F%2Fclaude.ai%2Flogin%2Fpopup-google-auth&response_type=code"

    @Test
    fun nonGesturePopupsAreRefusedAtCreation() {
        val d = PopupRouteDecider(ClaudeAllowlist.policy)
        assertNull(d.onCreateWindow(nowMs = 0L, hasUserGesture = false, fromAuthWindow = false))
        assertNotNull(d.onCreateWindow(nowMs = 0L, hasUserGesture = true, fromAuthWindow = false))
    }

    @Test
    fun aboutBlankBootstrapExpiresOnTtlEvenWithoutNavigation() {
        val d = PopupRouteDecider(ClaudeAllowlist.policy, bootstrapTtlMs = 20_000L)
        val w = d.onCreateWindow(1_000L, hasUserGesture = true, fromAuthWindow = false)!!
        assertTrue(d.classifyTopLevel(w.id, "about:blank", 1_050L, hasUserGesture = true) is PopupRouteDecider.Action.HoldBootstrap)
        val late = d.classifyTopLevel(w.id, googleStart, 21_100L, hasUserGesture = false)
        assertTrue(late is PopupRouteDecider.Action.Close)
        assertEquals("CLOSE:bootstrap-ttl-expired", (late as PopupRouteDecider.Action.Close).reason)
        assertTrue(d.activeWindows(21_200L).isEmpty())
    }

    @Test
    fun googlePopupPromotesAndCallbackStaysUntilProductRoute() {
        val d = PopupRouteDecider(ClaudeAllowlist.policy)
        val w = d.onCreateWindow(0L, hasUserGesture = true, fromAuthWindow = false)!!
        val start = d.classifyTopLevel(w.id, googleStart, 100L, hasUserGesture = true)
        assertTrue(start is PopupRouteDecider.Action.StayInPopup)
        assertTrue((start as PopupRouteDecider.Action.StayInPopup).promoted)

        val identifier = d.classifyTopLevel(
            w.id,
            "https://accounts.google.com/v3/signin/identifier?continue=https%3A%2F%2Faccounts.google.com%2Fsignin%2Foauth%2Fv3%2Fauth&redirect_uri=https%3A%2F%2Fclaude.ai%2Flogin%2Fpopup-google-auth",
            500L,
            hasUserGesture = false,
        )
        assertTrue(identifier is PopupRouteDecider.Action.StayInPopup)

        // Nested popup from an active auth window cannot replace it (F-14).
        assertNull(d.onCreateWindow(600L, hasUserGesture = true, fromAuthWindow = true))
        assertNull(d.onCreateWindow(600L, hasUserGesture = true, fromAuthWindow = false))

        val callback = d.classifyTopLevel(w.id, "https://claude.ai/login/popup-google-auth?code=secret-code&state=secret-state", 900L, false)
        assertTrue(callback is PopupRouteDecider.Action.StayInPopup)

        val product = d.classifyTopLevel(w.id, "https://claude.ai/new", 1_000L, false)
        assertTrue(product is PopupRouteDecider.Action.RouteToPrimary)
        assertNull(d.snapshot(w.id))
    }

    @Test
    fun dataAndBlobPopupDocumentsAreBlockedAndClosed() {
        for (bad in listOf(
            "data:text/html,<script>alert(1)</script>",
            "blob:https://claude.ai/550e8400-e29b-41d4-a716-446655440000",
            "blob:null/550e8400-e29b-41d4-a716-446655440000",
            "javascript:alert(1)",
            "https://claude.ai.evil.com/",
        )) {
            val d = PopupRouteDecider(ClaudeAllowlist.policy)
            val w = d.onCreateWindow(0L, hasUserGesture = true, fromAuthWindow = false)!!
            val a = d.classifyTopLevel(w.id, bad, 10L, hasUserGesture = true)
            assertTrue("$bad -> $a", a is PopupRouteDecider.Action.BlockAndClose)
            assertNull(d.snapshot(w.id))
        }
    }

    @Test
    fun unpromotedBootstrapCapacityIsBounded() {
        val d = PopupRouteDecider(ClaudeAllowlist.policy, maxBootstrapWindows = 2)
        assertNotNull(d.onCreateWindow(0L, true, false))
        assertNotNull(d.onCreateWindow(0L, true, false))
        assertNotNull(d.onCreateWindow(0L, true, false)) // maxBootstrapWindows + 1 total slots
        assertNull(d.onCreateWindow(0L, true, false))
        assertEquals(0, d.reapExpired(19_999L).size)
        assertEquals(3, d.reapExpired(20_000L).size)
        assertNotNull(d.onCreateWindow(20_001L, true, false))
    }

    @Test
    fun closeIsSingleOwnerAndIdempotent() {
        val d = PopupRouteDecider(ClaudeAllowlist.policy)
        val w = d.onCreateWindow(0L, true, false)!!
        assertTrue(d.close(w.id))
        assertFalse(d.close(w.id))
        assertFalse(d.close(999L))
    }

    @Test
    fun authWindowEnforcesTtlAndMaxSteps() {
        val ttl = PopupRouteDecider(ClaudeAllowlist.policy, authTtlMs = 5_000L)
        val w1 = ttl.onCreateWindow(0L, true, false)!!
        ttl.classifyTopLevel(w1.id, googleStart, 10L, true)
        assertTrue(ttl.classifyTopLevel(w1.id, "https://accounts.google.com/v3/signin/identifier", 5_100L, false) is PopupRouteDecider.Action.Close)

        val steps = PopupRouteDecider(ClaudeAllowlist.policy, maxAuthSteps = 2)
        val w2 = steps.onCreateWindow(0L, true, false)!!
        assertTrue(steps.classifyTopLevel(w2.id, googleStart, 10L, true) is PopupRouteDecider.Action.StayInPopup)
        assertTrue(steps.classifyTopLevel(w2.id, "https://accounts.google.com/v3/signin/identifier", 20L, false) is PopupRouteDecider.Action.StayInPopup)
        val third = steps.classifyTopLevel(w2.id, "https://accounts.google.com/_/bscframe", 30L, false)
        assertTrue(third is PopupRouteDecider.Action.Close)
        assertEquals("CLOSE:max-steps-exceeded", (third as PopupRouteDecider.Action.Close).reason)
    }

    @Test
    fun externalHandoffFromPromotedAuthWindowClosesPopup() {
        val d = PopupRouteDecider(ClaudeAllowlist.policy)
        val w = d.onCreateWindow(0L, true, false)!!
        d.classifyTopLevel(w.id, googleStart, 10L, true)
        val help = d.classifyTopLevel(w.id, "https://support.google.com/accounts?hl=en", 20L, true)
        assertTrue(help is PopupRouteDecider.Action.HandoffExternal)
        assertNull(d.snapshot(w.id))
    }

    @Test
    fun firstPartyAuthPathClassifierMatchesObservedCallbacks() {
        for (p in listOf(
            "/login", "/login/popup-google-auth", "/login/apple-callback", "/login/app-google-auth",
            "/api/auth/verify_google", "/api/auth/apple/start", "/api/mcp/auth_callback",
            "/oauth/authorize", "/oauth/code/callback", "/api/challenge_redirect",
        )) {
            assertTrue(p, PopupRouteDecider.isFirstPartyAuthOrCallbackPath(p))
        }
        for (p in listOf(
            "/", "/new", "/chat/550e8400-e29b-41d4-a716-446655440000", "/settings", "/loginfoo",
            "/api/organizations", "/api/mcp/authx", "/api/mcp/auth_callback_evil",
        )) {
            assertFalse(p, PopupRouteDecider.isFirstPartyAuthOrCallbackPath(p))
        }
    }
}
