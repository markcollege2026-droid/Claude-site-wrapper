package app.claudewrapper.locked.web

import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.SystemClock
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebBackForwardList
import android.webkit.WebHistoryItem
import android.webkit.WebResourceRequest
import android.webkit.WebView
import androidx.appcompat.app.AppCompatActivity
import app.claudewrapper.locked.R
import app.claudewrapper.locked.WrapperApplication
import app.claudewrapper.locked.handoff.ExternalHandoffLauncher
import app.claudewrapper.locked.policy.AllowDecision
import app.claudewrapper.locked.policy.BackNavigator
import app.claudewrapper.locked.policy.ClaudeAllowlist
import app.claudewrapper.locked.policy.ExternalRouteDecider
import app.claudewrapper.locked.policy.OverlayDecider
import app.claudewrapper.locked.policy.ParsedUrl
import app.claudewrapper.locked.policy.Surface
import app.claudewrapper.locked.uploads.FileUploadLauncher

/**
 * Primary WebView owner (F-07, F-11, F-12, F-13):
 * - Every load/reload/restore/back/history/recovery path uses `BackNavigator` (PRIMARY_DOCUMENT only).
 * - Saves/restores only a verified URL string, never `WebView.saveState` bundles; never calls
 *   `clearHistory()`. Normal config recreation is allowed.
 * - Blocking overlays never clear over an unverified main frame and never expose raw URLs.
 */
class PrimaryWebViewController(
    private val activity: AppCompatActivity,
    private val app: WrapperApplication,
    val webView: WebView,
    private val handoff: ExternalHandoffLauncher,
    private val uploads: FileUploadLauncher,
    private val popups: PopupCoordinator,
    private val onOverlay: (OverlayDecider.OverlayModel) -> Unit,
    private val onVerifiedHost: (String?) -> Unit,
    private val onNotice: (String) -> Unit,
    private val onRendererLost: (String) -> Unit,
) {
    private val policy = ClaudeAllowlist.policy
    private val backNavigator = BackNavigator(policy, ClaudeAllowlist.HOME_URL)
    private val external = ExternalRouteDecider(policy)
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    var lastVerifiedUrl: String = ClaudeAllowlist.HOME_URL
        private set

    /** Monotonic main-frame navigation token used to cancel chunked blob downloads (F-10). */
    @Volatile
    var navigationGeneration: Int = 0
        private set

    private var hasVerifiedContent = false
    private var recoveryAttempts = 0
    private var recoveryScheduled = false
    private var overlayModel = OverlayDecider.OverlayModel.Hidden
    private var lastBlockedNoticeMs = -2_000L

    val chromeClient: GuardedWebChromeClient = object : GuardedWebChromeClient(
        activity = activity,
        allowFileUploads = true,
        verifiedDialogHost = { host -> policy.isFirstPartyAppHost(host) },
        onShowFileChooser = { cb, params -> uploads.launch(cb, params) },
        onNotice = onNotice,
    ) {
        override fun onCreateWindow(
            view: WebView?,
            isDialog: Boolean,
            isUserGesture: Boolean,
            resultMsg: Message?,
        ): Boolean = popups.onCreateWindow(view ?: webView, fromAuthWindow = false, isUserGesture, resultMsg)
    }

    private val clientListener = object : PolicyWebViewClient.Listener {
        override fun onMainFrameSecurityFailure(kind: PolicyWebViewClient.SecurityFailureKind, rawUrl: String?, code: String) {
            webView.stopLoading()
            val failureKind = when (kind) {
                PolicyWebViewClient.SecurityFailureKind.TLS -> OverlayDecider.FailureKind.TLS_ERROR
                PolicyWebViewClient.SecurityFailureKind.SAFE_BROWSING -> OverlayDecider.FailureKind.SAFE_BROWSING
            }
            showBlocking(failureKind, rawUrl, code)
        }

        override fun onMainFrameServerOrNetworkFailure(rawUrl: String?, code: String) {
            val candidate = rawUrl ?: webView.url
            if (OverlayDecider.shouldAutoRecover(
                    overlayModel, candidate, recoveryAttempts, backNavigator, app.proxyBinding.isReady,
                ) && !recoveryScheduled
            ) {
                recoveryAttempts++
                recoveryScheduled = true
                val delayMs = 400L * recoveryAttempts
                mainHandler.postDelayed({
                    recoveryScheduled = false
                    if (!overlayModel.visible && app.proxyBinding.isReady) {
                        val verified = backNavigator.verifiedForLoadOrRestore(candidate)
                        webView.loadUrl(verified)
                    }
                }, delayMs)
                return
            }
            if (candidate != null && backNavigator.isVerifiedPrimary(candidate) && hasVerifiedContent && code.startsWith("HTTP_5")) {
                // Keep already-rendered verified content visible on a transient 5xx navigation failure,
                // but surface a non-dismissible blocking overlay only if no verified content exists.
                onNotice(activity.getString(R.string.notice_download_failed, code))
                return
            }
            showBlocking(OverlayDecider.FailureKind.HTTP_OR_NETWORK_FAILURE, candidate, code)
        }

        override fun onSubresourceDenied(decision: AllowDecision) = Unit

        override fun onRendererGone() {
            // Dead WebView instances must never be reused; MainActivity swaps in a fresh controller.
            onRendererLost(lastVerifiedUrl)
        }
    }

    private val client = object : PolicyWebViewClient(app) {
        override val topLevelSurface: Surface = Surface.PRIMARY_DOCUMENT
        override val listener: PolicyWebViewClient.Listener = clientListener

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean =
            super.onRenderProcessGone(view, detail) // consumes crash -> clientListener.onRendererGone()

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val raw = request.url?.toString()
            if (!request.isForMainFrame) {
                return policy.evaluate(raw, Surface.SUBDOCUMENT).denied
            }
            return when (val route = external.decide(raw, request.hasGesture())) {
                is ExternalRouteDecider.Route.LoadInPrimary -> {
                    if (!app.proxyBinding.isReady) {
                        view.stopLoading()
                        showBlocking(OverlayDecider.FailureKind.PROXY_UNAVAILABLE, raw, "PROXY_NOT_READY")
                        true
                    } else false
                }
                is ExternalRouteDecider.Route.OpenCustomTab -> {
                    handoff.launch(route, hasUserGesture = true)
                    true
                }
                is ExternalRouteDecider.Route.OpenInAuthWindow -> {
                    popups.openDirectAuthWindow(route)
                    true
                }
                is ExternalRouteDecider.Route.Deny -> {
                    view.stopLoading()
                    if (!hasVerifiedContent) {
                        showBlocking(OverlayDecider.FailureKind.POLICY_DENIED, raw, route.reason)
                    } else {
                        throttledBlockedNotice(route.safeUrl, route.reason)
                    }
                    true
                }
            }
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            chromeClient.onPageChanged()
            navigationGeneration++
            recoveryAttempts = 0
            recoveryScheduled = false
            if (backNavigator.isVerifiedPrimary(url)) {
                onVerifiedHost((ParsedUrl.parse(url) as? ParsedUrl.Https)?.host)
            } else if (!url.equals("about:blank", ignoreCase = true) && !overlayModel.visible) {
                showBlocking(OverlayDecider.FailureKind.POLICY_DENIED, url, "UNVERIFIED_MAIN_FRAME_START")
            }
        }

        override fun onPageFinished(view: WebView, url: String?) {
            // F-07: never clear a blocking overlay unless THIS main frame is verified first-party.
            if (backNavigator.isVerifiedPrimary(url) && backNavigator.isVerifiedPrimary(view.url)) {
                lastVerifiedUrl = backNavigator.verifiedForLoadOrRestore(url)
                hasVerifiedContent = true
                if (overlayModel.visible) {
                    overlayModel = OverlayDecider.OverlayModel.Hidden
                    onOverlay(overlayModel)
                }
                onVerifiedHost((ParsedUrl.parse(url) as? ParsedUrl.Https)?.host)
            }
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
            // Never clearHistory(); simply refuse to treat unverified URLs as restorable state (F-13).
            if (backNavigator.isVerifiedPrimary(url)) {
                lastVerifiedUrl = backNavigator.verifiedForLoadOrRestore(url)
            }
        }
    }

    init {
        WebViewHardener.harden(webView, thirdPartyCookiesForAuth = false)
        webView.webChromeClient = chromeClient
        webView.webViewClient = client
    }

    fun loadInitial(savedState: Bundle?, incomingUrl: String?) {
        if (!app.proxyBinding.isReady) {
            showBlocking(OverlayDecider.FailureKind.PROXY_UNAVAILABLE, ClaudeAllowlist.HOME_URL, "PROXY_NOT_READY")
            return
        }
        val restored = savedState?.getString(STATE_VERIFIED_URL)
        val candidate = backNavigator.verifiedForLoadOrRestore(restored)
        val fromIntent = incomingUrl?.takeIf { restored == null }?.let(backNavigator::verifiedForLoadOrRestore)
        val target = fromIntent ?: candidate
        recoveryAttempts = 0
        webView.loadUrl(target)
    }

    fun loadVerified(rawUrl: String?) {
        if (!app.proxyBinding.isReady) {
            showBlocking(OverlayDecider.FailureKind.PROXY_UNAVAILABLE, rawUrl, "PROXY_NOT_READY")
            return
        }
        val target = backNavigator.verifiedForLoadOrRestore(rawUrl)
        recoveryAttempts = 0
        overlayModel = OverlayDecider.OverlayModel.Hidden
        onOverlay(overlayModel)
        webView.loadUrl(target)
    }

    fun reloadVerified() {
        val current = if (backNavigator.isVerifiedPrimary(webView.url)) webView.url else lastVerifiedUrl
        loadVerified(current)
    }

    fun showProxyFailure(reason: String) {
        if (!hasVerifiedContent) {
            showBlocking(OverlayDecider.FailureKind.PROXY_UNAVAILABLE, lastVerifiedUrl, reason)
        }
    }

    fun handleBack(): BackNavigator.Decision {
        val current = webView.url ?: lastVerifiedUrl
        val list: WebBackForwardList? = webView.copyBackForwardList()
        val prev: WebHistoryItem? = if (list != null && list.currentIndex > 0) {
            list.getItemAtIndex(list.currentIndex - 1)
        } else null
        return when (val d = backNavigator.onBack(current, prev?.url, prev != null && webView.canGoBack())) {
            BackNavigator.Decision.GoBack -> {
                webView.goBack()
                d
            }
            is BackNavigator.Decision.LoadVerified -> {
                loadVerified(d.url)
                d
            }
            BackNavigator.Decision.Finish -> d
        }
    }

    fun saveVerifiedState(outState: Bundle) {
        val current = if (backNavigator.isVerifiedPrimary(webView.url)) webView.url else lastVerifiedUrl
        outState.putString(STATE_VERIFIED_URL, backNavigator.verifiedForLoadOrRestore(current))
    }

    fun currentVerifiedUrlOrNull(): String? =
        (webView.url ?: lastVerifiedUrl).takeIf(backNavigator::isVerifiedPrimary)

    fun onStop() {
        chromeClient.cancelPendingDialog()
        mainHandler.removeCallbacksAndMessages(null)
        recoveryScheduled = false
    }

    fun destroy() {
        onStop()
        WebViewHardener.destroyWebView(webView)
    }

    private fun showBlocking(kind: OverlayDecider.FailureKind, rawUrl: String?, code: String) {
        overlayModel = OverlayDecider.forMainFrameFailure(
            kind = kind,
            rawUrl = rawUrl,
            reasonCode = code,
            recoveryAttempts = recoveryAttempts,
            hasVerifiedCurrentPage = backNavigator.isVerifiedPrimary(rawUrl) || hasVerifiedContent,
        )
        onOverlay(overlayModel)
        onVerifiedHost(null)
    }

    private fun throttledBlockedNotice(display: String, reason: String) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastBlockedNoticeMs < 2_000L) return
        lastBlockedNoticeMs = now
        onNotice(activity.getString(R.string.notice_blocked_host, display, reason))
    }

    companion object {
        private const val STATE_VERIFIED_URL = "verified_primary_url"
    }
}
