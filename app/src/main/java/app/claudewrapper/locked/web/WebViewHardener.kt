package app.claudewrapper.locked.web

import android.annotation.SuppressLint
import android.net.http.SslError
import android.view.ViewGroup
import android.webkit.ClientCertRequest
import android.webkit.CookieManager
import android.webkit.HttpAuthHandler
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.webkit.SafeBrowsingResponseCompat
import androidx.webkit.WebResourceErrorCompat
import androidx.webkit.WebViewClientCompat
import androidx.webkit.WebViewFeature
import app.claudewrapper.locked.WrapperApplication
import app.claudewrapper.locked.policy.AllowDecision
import app.claudewrapper.locked.policy.ClaudeAllowlist
import app.claudewrapper.locked.policy.Surface
import app.claudewrapper.locked.policy.UrlPolicy
import app.claudewrapper.locked.policy.UrlSanitizer
import java.io.ByteArrayInputStream

/**
 * Shared WebSettings hardening and network/security guard rails for primary and auth WebViews.
 * No `addJavascriptInterface`, no file/content access, no mixed content, no UA spoofing.
 */
object WebViewHardener {
    @SuppressLint("SetJavaScriptEnabled")
    @Suppress("DEPRECATION")
    fun harden(webView: WebView, thirdPartyCookiesForAuth: Boolean = false) {
        val s = webView.settings
        // claude.ai is a JS SPA; JS stays enabled but every network surface is default-deny.
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.databaseEnabled = false
        s.allowFileAccess = false
        s.allowContentAccess = false
        s.allowFileAccessFromFileURLs = false
        s.allowUniversalAccessFromFileURLs = false
        s.setGeolocationEnabled(false)
        s.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        s.safeBrowsingEnabled = true
        s.mediaPlaybackRequiresUserGesture = true
        s.loadsImagesAutomatically = true
        s.blockNetworkImage = false
        s.blockNetworkLoads = false

        // Popups are admitted ONLY through PopupCoordinator / PopupRouteDecider.
        s.setSupportMultipleWindows(true)
        s.javaScriptCanOpenWindowsAutomatically = false

        // Honest WebView UA: never impersonate desktop Chrome to evade IdP embedded-agent policy.
        s.setSupportZoom(true)
        s.builtInZoomControls = true
        s.displayZoomControls = false

        webView.removeJavascriptInterface("searchBoxJavaBridge_")
        webView.removeJavascriptInterface("accessibility")
        webView.removeJavascriptInterface("accessibilityTraversal")
        webView.isVerticalScrollBarEnabled = true
        webView.isHorizontalScrollBarEnabled = false
        webView.overScrollMode = android.view.View.OVER_SCROLL_NEVER
        webView.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )

        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setAcceptThirdPartyCookies(webView, thirdPartyCookiesForAuth)
    }

    /** Idempotent single-owner teardown; never called on primary from popup paths (F-13, F-14). */
    fun destroyWebView(webView: WebView) {
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.stopLoading()
        (webView.webChromeClient as? GuardedWebChromeClient)?.cancelPendingDialog()
        webView.webChromeClient = null
        webView.webViewClient = DetachedWebViewClient
        webView.removeAllViews()
        webView.destroy()
    }

    /** Drops references to [PolicyWebViewClient] during teardown without an unhandled crash client. */
    private object DetachedWebViewClient : WebViewClientCompat() {
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean = true
    }
}

/**
 * Base client enforcing non-navigation invariants. Navigation decisions stay in subclasses because
 * primary and auth windows use different deciders (F-03, F-12, F-13, F-14).
 */
abstract class PolicyWebViewClient(
    protected val app: WrapperApplication,
    protected val policy: UrlPolicy = ClaudeAllowlist.policy,
) : WebViewClientCompat() {

    interface Listener {
        fun onMainFrameSecurityFailure(kind: SecurityFailureKind, rawUrl: String?, code: String)
        fun onMainFrameServerOrNetworkFailure(rawUrl: String?, code: String)
        fun onSubresourceDenied(decision: AllowDecision)
        fun onRendererGone()
    }

    enum class SecurityFailureKind { TLS, SAFE_BROWSING }

    protected abstract val topLevelSurface: Surface
    protected abstract val listener: Listener

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
        val raw = request.url?.toString() ?: return blockedResponse("null-url")
        if (raw.equals("about:blank", ignoreCase = true)) return null
        // Without a bound loopback proxy, fail closed rather than letting WebView dial directly.
        if (!app.proxyBinding.isReady) {
            return blockedResponse("proxy-not-ready")
        }

        val surface = when {
            request.isForMainFrame -> topLevelSurface
            isFrameDest(request) -> Surface.SUBDOCUMENT
            else -> Surface.SUBRESOURCE
        }
        val decision = policy.evaluate(
            rawUrl = raw,
            surface = surface,
            allowAboutBlankBootstrap = surface == Surface.AUTH_WINDOW_DOCUMENT,
        )
        if (decision.denied) {
            listener.onSubresourceDenied(decision)
            return blockedResponse(decision.reason)
        }
        // null => Chromium network stack fetches through ProxyController -> EgressProxy (CONNECT :443).
        return null
    }

    override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
        // Never proceed past certificate errors.
        handler.cancel()
        listener.onMainFrameSecurityFailure(
            SecurityFailureKind.TLS,
            error.url,
            "SSL_ERROR_${error.primaryError}",
        )
    }

    override fun onSafeBrowsingHit(
        view: WebView,
        request: WebResourceRequest,
        threatType: Int,
        callback: SafeBrowsingResponseCompat,
    ) {
        // WebViewClientCompat declares @NonNull callback; never enable report-to-Safe-Browsing.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_RESPONSE_BACK_TO_SAFETY)) {
            callback.backToSafety(false)
        } else if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_RESPONSE_SHOW_INTERSTITIAL)) {
            callback.showInterstitial(false)
        }
        if (request.isForMainFrame) {
            listener.onMainFrameSecurityFailure(
                SecurityFailureKind.SAFE_BROWSING,
                request.url?.toString(),
                "SAFE_BROWSING_THREAT_$threatType",
            )
        }
    }

    override fun onReceivedClientCertRequest(view: WebView, request: ClientCertRequest) {
        request.cancel()
    }

    override fun onReceivedHttpAuthRequest(view: WebView, handler: HttpAuthHandler, host: String?, realm: String?) {
        handler.cancel()
    }

    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceErrorCompat) {
        if (request.isForMainFrame) {
            val raw = request.url?.toString()
            if (!raw.equals("about:blank", ignoreCase = true)) {
                val code = if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_RESOURCE_ERROR_GET_CODE)) {
                    error.errorCode
                } else {
                    -1
                }
                listener.onMainFrameServerOrNetworkFailure(raw, "NET_ERROR_$code")
            }
        }
    }

    override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
        // 403 (Cloudflare challenge) and 404 (SPA not-found) must still render; only 5xx blocks.
        if (request.isForMainFrame && errorResponse.statusCode >= 500) {
            listener.onMainFrameServerOrNetworkFailure(request.url?.toString(), "HTTP_${errorResponse.statusCode}")
        }
    }

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        listener.onRendererGone()
        return true
    }

    protected fun isFrameDest(request: WebResourceRequest): Boolean {
        val headers = request.requestHeaders ?: return false
        val dest = headers.entries.firstOrNull { it.key.equals("Sec-Fetch-Dest", ignoreCase = true) }
            ?.value?.lowercase() ?: return false
        return dest in FRAME_DESTS
    }

    companion object {
        private val FRAME_DESTS = setOf("iframe", "frame", "fencedframe", "embed", "object")

        fun blockedResponse(reason: String): WebResourceResponse {
            // Empty body + bounded reason code only: no URL, query value, or page text reflected.
            val safeCode = reason.take(64).map { ch ->
                if (ch.isLetterOrDigit() || ch in "_-:.") ch else '-'
            }.joinToString("")
            return WebResourceResponse(
                "text/plain",
                "UTF-8",
                403,
                "Blocked by wrapper URL policy",
                mapOf(
                    "Cache-Control" to "no-store",
                    "X-Wrapper-Policy" to safeCode,
                ),
                ByteArrayInputStream(ByteArray(0)),
            )
        }
    }
}
