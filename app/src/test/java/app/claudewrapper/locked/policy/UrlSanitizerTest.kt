package app.claudewrapper.locked.policy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlSanitizerTest {
    @Test
    fun stripsQueryValuesFragmentsAndUserinfo() {
        val out = UrlSanitizer.forDisplay("https://claude.ai@evil.example/path?code=supersecret&state=xyz#access_token=fragsecret")
        assertFalse(out.contains("supersecret"))
        assertFalse(out.contains("fragsecret"))
        assertFalse(out.contains("@evil"))
        assertTrue(out.startsWith("[invalid-url:") || out.startsWith("https://"))
    }

    @Test
    fun keepsOnlyQueryKeyNamesAndRedactsUuidAndOpaqueSegments() {
        val out = UrlSanitizer.forDisplay(
            "https://claude.ai/chat/550e8400-e29b-41d4-a716-446655440000/files/0123456789abcdef0123456789abcdef?returnTo=%2Fnew&foo=bar#section",
        )
        assertEquals("https://claude.ai/chat/:id/files/<opaque:32>?keys=foo,returnto#[omitted]", out)
        assertFalse(out.contains("550e8400"))
        assertFalse(out.contains("bar"))
        assertFalse(out.contains("%2Fnew"))
    }

    @Test
    fun neverLeaksDataOrBlobPayloads() {
        val d = UrlSanitizer.forDisplay("data:text/html;base64,PHNjcmlwdD5zZWNyZXQ8L3NjcmlwdD4=")
        assertEquals("data:text/html,[omitted]", d)
        val b = UrlSanitizer.forDisplay("blob:https://claude.ai/550e8400-e29b-41d4-a716-446655440000")
        assertEquals("https://claude.ai/blob:[omitted]", b)
    }

    @Test
    fun redactsEmailsTokensAndQueriesInExceptionMessages() {
        val msg = "GET https://claude.ai/api/auth/login_methods?email=alice@example.com failed code=abc123 state=st Bearer tok.en-123 password=hunter2"
        val out = UrlSanitizer.redactText(msg)
        assertFalse(out.contains("alice@example.com"))
        assertFalse(out.contains("abc123"))
        assertFalse(out.contains("hunter2"))
        assertFalse(out.contains("tok.en-123"))
        assertFalse(out.contains("email="))
        assertTrue(out.contains("[REDACTED]"))
    }

    @Test
    fun cleartextUrlsAreShownWithoutUpgradingSilently() {
        val out = UrlSanitizer.forDisplay("http://claude.ai/login?token=secret")
        assertEquals("http://claude.ai/login?keys=token", out)
        assertFalse(out.contains("secret"))
    }

    @Test
    fun pathDepthAndLengthAreBounded() {
        val longPath = (1..20).joinToString("/") { "seg$it" }
        val out = UrlSanitizer.forDisplay("https://claude.ai/$longPath")
        assertTrue(out.endsWith("/…"))
        assertTrue(out.length < 220)
    }
}
