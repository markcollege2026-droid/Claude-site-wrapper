package app.claudewrapper.locked.policy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayDeciderTest {
    private val nav = BackNavigator(ClaudeAllowlist.policy, ClaudeAllowlist.HOME_URL)

    @Test
    fun mainFrameFailuresAreNeverDismissibleAndNeverLeakQueryValues() {
        for (kind in OverlayDecider.FailureKind.entries) {
            val m = OverlayDecider.forMainFrameFailure(
                kind = kind,
                rawUrl = "https://claude.ai/login/popup-google-auth?code=topsecret&state=xyz#token=abc",
                reasonCode = "DENY: host not allowed\n",
                recoveryAttempts = 0,
                hasVerifiedCurrentPage = true,
            )
            assertTrue(m.visible)
            assertFalse("${kind} must not be dismissible", m.canDismiss)
            assertFalse(m.safeDisplayUrl.contains("topsecret"))
            assertFalse(m.safeDisplayUrl.contains("xyz"))
            assertFalse(m.safeDisplayUrl.contains("abc"))
            assertFalse(m.reasonCode.contains(' '))
            assertFalse(m.reasonCode.contains('\n'))
        }
    }

    @Test
    fun recoveryNeverRunsUnderOverlayCoveringUnverifiedPage() {
        val overlay = OverlayDecider.forMainFrameFailure(
            OverlayDecider.FailureKind.TLS_ERROR, "https://claude.ai.evil.com/", "SSL_ERROR", 0, false,
        )
        assertFalse(OverlayDecider.shouldAutoRecover(overlay, "https://claude.ai.evil.com/", 0, nav, proxyReady = true))
        assertFalse(OverlayDecider.shouldAutoRecover(overlay, null, 0, nav, proxyReady = true))
        assertEquals(OverlayDecider.PrimaryAction.RETURN_HOME, overlay.primaryAction)
    }

    @Test
    fun recoveryIsBoundedAndRequiresVerifiedPageAndReadyProxy() {
        val hidden = OverlayDecider.OverlayModel.Hidden
        assertTrue(OverlayDecider.shouldAutoRecover(hidden, "https://claude.ai/new", 0, nav, proxyReady = true))
        assertFalse(OverlayDecider.shouldAutoRecover(hidden, "https://claude.ai/new", 2, nav, proxyReady = true))
        assertFalse(OverlayDecider.shouldAutoRecover(hidden, "https://claude.ai/new", 0, nav, proxyReady = false))
        assertFalse(OverlayDecider.shouldAutoRecover(hidden, "https://accounts.google.com/gsi/client", 0, nav, proxyReady = true))
    }

    @Test
    fun retryOfferedOnlyForBoundedNetworkFailureWithVerifiedPage() {
        val net0 = OverlayDecider.forMainFrameFailure(
            OverlayDecider.FailureKind.HTTP_OR_NETWORK_FAILURE, "https://claude.ai/new", "ERR_INTERNET_DISCONNECTED", 0, true,
        )
        assertEquals(OverlayDecider.PrimaryAction.RETRY_VERIFIED, net0.primaryAction)
        val net2 = OverlayDecider.forMainFrameFailure(
            OverlayDecider.FailureKind.HTTP_OR_NETWORK_FAILURE, "https://claude.ai/new", "ERR_INTERNET_DISCONNECTED", 2, true,
        )
        assertEquals(OverlayDecider.PrimaryAction.RETURN_HOME, net2.primaryAction)
    }
}
