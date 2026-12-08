package app.claudewrapper.locked.policy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadPolicyTest {
    private val dl = DownloadPolicy(ClaudeAllowlist.policy, maxHttpsBytes = 1024L, maxDataUrlChars = 128)
    private val page = "https://claude.ai/chat/550e8400-e29b-41d4-a716-446655440000"

    @Test
    fun httpsDownloadRequiresVerifiedPrimarySourceAndAllowlistedTarget() {
        assertTrue(dl.evaluateStart("https://claude.ai/files/export.md", page, 500L, "text/markdown") is DownloadPolicy.Decision.HttpsAllowed)
        assertTrue(dl.evaluateStart("https://claude.ai/files/export.md", "https://claude.ai.evil.com/", 500L, "text/markdown") is DownloadPolicy.Decision.Denied)
        assertTrue(dl.evaluateStart("https://claude.ai/files/export.md", null, 500L, "text/markdown") is DownloadPolicy.Decision.Denied)
        assertTrue(dl.evaluateStart("https://evil.example/x.bin", page, 500L, "application/octet-stream") is DownloadPolicy.Decision.Denied)
        assertTrue(dl.evaluateStart("https://claude.com/product", page, 500L, "text/html") is DownloadPolicy.Decision.Denied)
    }

    @Test
    fun oversizedDeclaredLengthIsRefusedBeforeDownloading() {
        val d = dl.evaluateStart("https://claude.ai/files/big.zip", page, 1025L, "application/zip")
        assertTrue(d is DownloadPolicy.Decision.Denied)
        assertEquals("DENY:download-over-size-cap", (d as DownloadPolicy.Decision.Denied).reason)
        assertTrue(dl.evaluateStart("https://claude.ai/files/unknown.bin", page, null, "application/octet-stream") is DownloadPolicy.Decision.HttpsAllowed)
    }

    @Test
    fun everyRedirectHopIsRevalidated() {
        assertTrue(dl.evaluateRedirectHop("/files/step2.bin", "https://claude.ai/files/step1.bin") is DownloadPolicy.Decision.HttpsAllowed)
        assertTrue(dl.evaluateRedirectHop("step2.bin", "https://claude.ai/files/step1.bin") is DownloadPolicy.Decision.HttpsAllowed)
        assertTrue(dl.evaluateRedirectHop("https://evil.example/step2.bin", "https://claude.ai/files/step1.bin") is DownloadPolicy.Decision.Denied)
        assertTrue(dl.evaluateRedirectHop("http://claude.ai/files/step2.bin", "https://claude.ai/files/step1.bin") is DownloadPolicy.Decision.Denied)
        assertTrue(dl.evaluateRedirectHop("https://claude.com/product", "https://claude.ai/files/step1.bin") is DownloadPolicy.Decision.Denied)
    }

    @Test
    fun dataDownloadsAreCappedAndRejectActiveContent() {
        assertTrue(dl.evaluateStart("data:text/markdown;base64,IyBIaQ==", page, null, "text/markdown") is DownloadPolicy.Decision.DataAllowed)
        assertTrue(dl.evaluateStart("data:image/svg+xml;base64,PHN2Zz4=", page, null, "image/svg+xml") is DownloadPolicy.Decision.Denied)
        assertTrue(dl.evaluateStart("data:text/html;base64,PGI+", page, null, "text/html") is DownloadPolicy.Decision.Denied)
        assertTrue(dl.evaluateStart("data:text/plain,IyBIaQ==", page, null, "text/plain") is DownloadPolicy.Decision.Denied) // non-base64 refused
        val big = "data:text/plain;base64," + "A".repeat(200)
        assertTrue(dl.evaluateStart(big, page, null, "text/plain") is DownloadPolicy.Decision.Denied)
    }

    @Test
    fun blobDownloadMustMatchVerifiedFirstPartySourceOrigin() {
        val ok = "blob:https://claude.ai/550e8400-e29b-41d4-a716-446655440000"
        assertTrue(dl.evaluateStart(ok, page, null, "application/pdf") is DownloadPolicy.Decision.BlobAllowed)
        assertTrue(dl.evaluateStart("blob:https://evil.example/550e8400-e29b-41d4-a716-446655440000", page, null, "application/pdf") is DownloadPolicy.Decision.Denied)
        assertTrue(dl.evaluateStart("blob:https://claude.ai/not-a-uuid", page, null, "application/pdf") is DownloadPolicy.Decision.Denied)
    }

    @Test
    fun activeDownloadMimesAreRejected() {
        assertFalse(dl.acceptsActiveDownloadMime("text/html; charset=utf-8"))
        assertFalse(dl.acceptsActiveDownloadMime("image/svg+xml"))
        assertTrue(dl.acceptsActiveDownloadMime("application/pdf"))
        assertTrue(dl.acceptsActiveDownloadMime("text/markdown"))
    }
}
