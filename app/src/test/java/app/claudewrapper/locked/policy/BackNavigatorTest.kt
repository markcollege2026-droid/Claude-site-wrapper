package app.claudewrapper.locked.policy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackNavigatorTest {
    private val nav = BackNavigator(ClaudeAllowlist.policy, ClaudeAllowlist.HOME_URL)

    @Test
    fun backToVerifiedFirstPartyPageGoesBack() {
        val d = nav.onBack("https://claude.ai/new", "https://claude.ai/login", hasWebBackForwardItem = true)
        assertEquals(BackNavigator.Decision.GoBack, d)
    }

    @Test
    fun backToUnverifiedOrIdentityPageLoadsHomeWithoutClearingHistory() {
        for (bad in listOf(
            "https://accounts.google.com/v3/signin/identifier",
            "https://claude.ai.evil.com/",
            "https://claude.ai/login?returnTo=https%3A%2F%2Fevil.example",
            "about:blank",
            "data:text/html,x",
        )) {
            val d = nav.onBack("https://claude.ai/new", bad, hasWebBackForwardItem = true)
            assertTrue("$bad -> $d", d is BackNavigator.Decision.LoadVerified)
            assertEquals(ClaudeAllowlist.HOME_URL, (d as BackNavigator.Decision.LoadVerified).url)
        }
    }

    @Test
    fun unverifiedCurrentUrlResetsHomeEvenWhenNoBackItem() {
        val d = nav.onBack("https://evil.example/", null, hasWebBackForwardItem = false)
        assertEquals(BackNavigator.Decision.LoadVerified(ClaudeAllowlist.HOME_URL, "current-unverified-reset-home"), d)
    }

    @Test
    fun rootWithNoHistoryFinishes() {
        assertEquals(BackNavigator.Decision.Finish, nav.onBack("https://claude.ai/", null, hasWebBackForwardItem = false))
    }

    @Test
    fun reloadAndRestoreUseSamePrimaryCheck() {
        assertEquals("https://claude.ai/chat/550e8400-e29b-41d4-a716-446655440000", nav.verifiedForLoadOrRestore("https://claude.ai/chat/550e8400-e29b-41d4-a716-446655440000"))
        assertEquals(ClaudeAllowlist.HOME_URL, nav.verifiedForLoadOrRestore("https://accounts.google.com/gsi/client"))
        assertEquals(ClaudeAllowlist.HOME_URL, nav.verifiedForLoadOrRestore(null))
        assertTrue(nav.isVerifiedPrimary("https://claude.ai/login"))
        assertFalse(nav.isVerifiedPrimary("https://appleid.apple.com/auth/authorize"))
    }
}
