package app.claudewrapper.locked

import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.claudewrapper.locked.policy.ClaudeAllowlist
import app.claudewrapper.locked.policy.Surface
import app.claudewrapper.locked.web.PolicyWebViewClient
import app.claudewrapper.locked.web.WebViewHardener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets

/**
 * Real-WebView emulator smoke checks (pure deciders live in JVM `src/test`, F-20).
 * Requires no external network access: policy refusals are verified before any upstream dial.
 */
@RunWith(AndroidJUnit4::class)
class WrapperSmokeTest {
    @Test
    fun hardenedWebViewDisablesFilesContentMixedContentAndThirdPartyCookies() {
        val app = ApplicationProvider.getApplicationContext<WrapperApplication>()
        val inst = InstrumentationRegistry.getInstrumentation()
        var checked = false
        inst.runOnMainSync {
            val wv = WebView(app)
            try {
                WebViewHardener.harden(wv, thirdPartyCookiesForAuth = false)
                val s = wv.settings
                assertFalse(s.allowFileAccess)
                assertFalse(s.allowContentAccess)
                @Suppress("DEPRECATION")
                assertFalse(s.allowFileAccessFromFileURLs)
                @Suppress("DEPRECATION")
                assertFalse(s.allowUniversalAccessFromFileURLs)
                assertEquals(WebSettings.MIXED_CONTENT_NEVER_ALLOW, s.mixedContentMode)
                assertFalse(s.javaScriptCanOpenWindowsAutomatically)
                assertTrue(s.supportMultipleWindows())
                assertFalse(CookieManager.getInstance().acceptThirdPartyCookies(wv))
                val blocked = PolicyWebViewClient.blockedResponse("DENY:test")
                assertEquals(403, blocked.statusCode)
                checked = true
            } finally {
                WebViewHardener.destroyWebView(wv)
            }
        }
        assertTrue(checked)
    }

    @Test
    fun loopbackProxyRefusesUnlistedHostsBeforeDialing() {
        val app = ApplicationProvider.getApplicationContext<WrapperApplication>()
        val deadline = System.currentTimeMillis() + 8_000
        while (app.egressProxy.boundPort <= 0 && System.currentTimeMillis() < deadline) Thread.sleep(50)
        val port = app.egressProxy.boundPort
        assertTrue("EgressProxy must bind loopback", port > 0)

        for (target in listOf("evil.example:443", "claude.ai.evil.com:443", "claude.ai:80", "claude.ai@evil.example:443")) {
            Socket().use { s ->
                s.connect(InetSocketAddress("127.0.0.1", port), 2_000)
                s.soTimeout = 2_000
                s.getOutputStream().write("CONNECT $target HTTP/1.1\r\n\r\n".toByteArray(StandardCharsets.US_ASCII))
                s.getOutputStream().flush()
                val line = BufferedReader(InputStreamReader(s.getInputStream(), StandardCharsets.US_ASCII)).readLine()
                assertTrue("$target -> $line", line?.contains(" 403 ") == true)
            }
        }
    }

    @Test
    fun defaultDenyAppliesAcrossEverySurfaceOnDevice() {
        val policy = ClaudeAllowlist.policy
        for (surface in Surface.entries) {
            assertTrue(policy.evaluate("https://evil.example/x", surface).denied)
            assertTrue(policy.evaluate("https://claude.ai.evil.example/x", surface).denied)
        }
        assertTrue(policy.evaluatePrimaryDocument("https://claude.ai/login").allowed)
        assertTrue(policy.evaluatePrimaryDocument("https://accounts.google.com/o/oauth2/v2/auth").denied)
    }
}
