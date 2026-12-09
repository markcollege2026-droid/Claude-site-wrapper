package app.claudewrapper.locked.web

import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import app.claudewrapper.locked.R
import app.claudewrapper.locked.WrapperApplication
import app.claudewrapper.locked.handoff.ExternalHandoffLauncher
import app.claudewrapper.locked.policy.AllowDecision
import app.claudewrapper.locked.policy.BackNavigator
import app.claudewrapper.locked.policy.ClaudeAllowlist
import app.claudewrapper.locked.policy.ExternalRouteDecider
import app.claudewrapper.locked.policy.ParsedUrl
import app.claudewrapper.locked.policy.PopupRouteDecider
import app.claudewrapper.locked.policy.Surface
import app.claudewrapper.locked.policy.UrlSanitizer

/**
 * Single owner for bootstrap popups and the at-most-one visible auth window (F-05, F-14, F-15).
 *
 * - Guarded WebChromeClient + isolated PolicyWebViewClient attached immediately at creation.
 * - Unpromoted `about:blank` popups stay hidden, have an absolute 20s TTL, and never get HTML with
 *   a forged base URL. `data:` / `blob:` / `javascript:` popup documents are blocked & closed.
 * - Nested popups from an active auth window are refused; they can never replace an active flow.
 * - `destroyOwned` runs only on the main thread and removes from [owned] atomically, making close /
 *   TTL / error / callback / onCloseWindow teardown idempotent even though `PopupRouteDecider` also
 *   closes its own state inside `classifyTopLevel`.
 * - Popup TLS / network / renderer failures update ONLY this popup, never primary UI state.
 */
class PopupCoordinator(
    private val activity: AppCompatActivity,
    private val app: WrapperApplication,
    private val overlayContainer: FrameLayout,
    private val handoff: ExternalHandoffLauncher,
    private val onRouteToPrimary: (String) -> Unit,
    private val onAuthFinishedAfterCallback: () -> Unit,
    private val onNotice: (String) -> Unit,
    private val decider: PopupRouteDecider = PopupRouteDecider(ClaudeAllowlist.policy),
) {
    private class OwnedWindow(
        val id: Long,
        val panel: FrameLayout,
        val statusView: TextView,
        val webView: WebView,
        val chromeClient: GuardedWebChromeClient,
        var contextWrapper: android.content.MutableContextWrapper,
        var promoted: Boolean = false,
        var sawFirstPartyCallback: Boolean = false,
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private val owned = LinkedHashMap<Long, OwnedWindow>()
    private var destroyed = false

    private val reaper = object : Runnable {
        override fun run() {
            if (destroyed) return
            val now = SystemClock.elapsedRealtime()
            decider.reapExpired(now).forEach(::destroyOwned)
            mainHandler.postDelayed(this, REAP_INTERVAL_MS)
        }
    }

    init {
        mainHandler.postDelayed(reaper, REAP_INTERVAL_MS)
    }

    /** Entry point for `WebChromeClient.onCreateWindow` on primary or an auth window. */
    fun onCreateWindow(
        sourceView: WebView,
        fromAuthWindow: Boolean,
        isUserGesture: Boolean,
        resultMsg: Message?,
    ): Boolean {
        if (destroyed || !app.proxyBinding.isReady) return false
        val state = decider.onCreateWindow(
            nowMs = SystemClock.elapsedRealtime(),
            hasUserGesture = isUserGesture,
            fromAuthWindow = fromAuthWindow,
        ) ?: return false

        val window = createOwnedWindow(state.id, initiallyVisible = false)
        // WebViewTransport is a non-static inner class of WebView; construct with a WebView receiver.
        val transport = window.webView.run { WebViewTransport() }
        transport.webView = window.webView
        resultMsg?.obj = transport
        runCatching { resultMsg?.sendToTarget() }.onFailure {
            destroyOwned(state.id)
            return false
        }
        return true
    }

    /** Entry point for user-gesture direct IdP links routed by `ExternalRouteDecider.OpenInAuthWindow`. */
    fun openDirectAuthWindow(route: ExternalRouteDecider.Route.OpenInAuthWindow): Boolean {
        if (destroyed || !app.proxyBinding.isReady) return false
        val state = decider.onCreateWindow(
            nowMs = SystemClock.elapsedRealtime(),
            hasUserGesture = true,
            fromAuthWindow = false,
        ) ?: return false
        val window = createOwnedWindow(state.id, initiallyVisible = true)
        window.webView.loadUrl(route.canonicalHttpsUrl)
        return true
    }

    fun onCloseWindow(windowId: Long) = destroyOwned(windowId)

    fun hasVisibleAuthWindow(): Boolean = owned.values.any { it.promoted }

    fun closeVisibleAuthWindowForBack(): Boolean {
        val target = owned.values.lastOrNull { it.promoted } ?: return false
        destroyOwned(target.id)
        return true
    }

    fun onStop() {
        owned.values.forEach { it.chromeClient.cancelPendingDialog() }
    }

    /** Non-terminal close (e.g. user sign-out): future popups remain possible in this Activity. */
    fun closeAllWindows() {
        owned.keys.toList().forEach(::destroyOwned)
        decider.closeAll()
    }

    fun destroyAll() {
        destroyed = true
        mainHandler.removeCallbacks(reaper)
        closeAllWindows()
    }

    private fun createOwnedWindow(id: Long, initiallyVisible: Boolean): OwnedWindow {
        val wrapper = android.content.MutableContextWrapper(activity)
        val dp = activity.resources.displayMetrics.density
        val night = isNight()
        val bg = ContextCompat.getColor(activity, if (night) R.color.surface_dark else R.color.surface_light)
        val fg = ContextCompat.getColor(activity, if (night) R.color.on_surface_dark else R.color.on_surface_light)

        val panel = FrameLayout(activity).apply {
            setBackgroundColor(bg)
            visibility = if (initiallyVisible) View.VISIBLE else View.GONE
            isClickable = true
            isFocusable = true
        }
        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(bg)
            setPadding((12 * dp).toInt(), (6 * dp).toInt(), (8 * dp).toInt(), (6 * dp).toInt())
        }
        val title = TextView(activity).apply {
            text = activity.getString(R.string.auth_window_label)
            textSize = 13f
            setTextColor(fg)
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val closeButton = Button(activity).apply {
            text = activity.getString(R.string.close_auth_window)
            contentDescription = activity.getString(R.string.close_auth_window)
            setOnClickListener { destroyOwned(id) }
        }
        header.addView(title)
        header.addView(closeButton)

        val status = TextView(activity).apply {
            textSize = 12f
            setTextColor(fg)
            setPadding((12 * dp).toInt(), (4 * dp).toInt(), (12 * dp).toInt(), (4 * dp).toInt())
            maxLines = 2
        }

        val webView = WebView(wrapper)
        WebViewHardener.harden(webView, thirdPartyCookiesForAuth = false)

        lateinit var ownedWindow: OwnedWindow
        val chrome = object : GuardedWebChromeClient(
            activity = activity,
            allowFileUploads = false,
            verifiedDialogHost = { host ->
                ClaudeAllowlist.policy.allRules().any {
                    it.authWindowDocument && it.host.matches(host)
                } || ClaudeAllowlist.policy.isFirstPartyAppHost(host)
            },
            onShowFileChooser = null,
            onNotice = onNotice,
        ) {
            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?,
            ): Boolean = onCreateWindow(view ?: ownedWindow.webView, fromAuthWindow = true, isUserGesture, resultMsg)

            override fun onCloseWindow(window: WebView?) {
                destroyOwned(id)
            }
        }

        val clientListener = object : PolicyWebViewClient.Listener {
            override fun onMainFrameSecurityFailure(kind: PolicyWebViewClient.SecurityFailureKind, rawUrl: String?, code: String) {
                ownedWindow.webView.stopLoading()
                status.text = formatPopupStatus(rawUrl, code)
                if (kind == PolicyWebViewClient.SecurityFailureKind.TLS) destroyOwned(id)
            }

            override fun onMainFrameServerOrNetworkFailure(rawUrl: String?, code: String) {
                // Isolated to this popup; primary overlay & recovery are untouched (F-14).
                status.text = formatPopupStatus(rawUrl, code)
            }

            override fun onSubresourceDenied(decision: AllowDecision) = Unit

            override fun onRendererGone() {
                destroyOwned(id)
            }
        }

        val client = object : PolicyWebViewClient(app) {
            override val topLevelSurface: Surface = Surface.AUTH_WINDOW_DOCUMENT
            override val listener: PolicyWebViewClient.Listener = clientListener

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean =
                super.onRenderProcessGone(view, detail) // consumes crash -> destroys ONLY this popup

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val raw = request.url?.toString()
                if (!request.isForMainFrame) {
                    return ClaudeAllowlist.policy.evaluate(raw, Surface.SUBDOCUMENT).denied
                }
                val action = decider.classifyTopLevel(
                    windowId = id,
                    rawUrl = raw,
                    nowMs = SystemClock.elapsedRealtime(),
                    hasUserGesture = request.hasGesture(),
                )
                return handleAction(ownedWindow, raw, action)
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                val host = (ParsedUrl.parse(url) as? ParsedUrl.Https)?.host
                if (host != null) title.text = activity.getString(R.string.host_auth_window, host)
            }
        }

        webView.webChromeClient = chrome
        webView.webViewClient = client

        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            addView(header, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(status, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(webView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        panel.addView(content, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        overlayContainer.addView(panel)
        overlayContainer.bringChildToFront(panel)

        ownedWindow = OwnedWindow(id, panel, status, webView, chrome, wrapper)
        owned[id] = ownedWindow
        return ownedWindow
    }

    private fun handleAction(w: OwnedWindow, rawUrl: String?, action: PopupRouteDecider.Action): Boolean =
        when (action) {
            is PopupRouteDecider.Action.HoldBootstrap -> false
            is PopupRouteDecider.Action.StayInPopup -> {
                if (action.promoted && !w.promoted) {
                    w.promoted = true
                    w.panel.visibility = View.VISIBLE
                    overlayContainer.bringChildToFront(w.panel)
                }
                val p = ParsedUrl.parse(rawUrl) as? ParsedUrl.Https
                if (p != null && ClaudeAllowlist.policy.isFirstPartyAppHost(p.host) &&
                    PopupRouteDecider.isFirstPartyAuthOrCallbackPath(p.path)
                ) {
                    w.sawFirstPartyCallback = true
                }
                false
            }
            is PopupRouteDecider.Action.RouteToPrimary -> {
                val verified = BackNavigator(ClaudeAllowlist.policy, ClaudeAllowlist.HOME_URL)
                    .verifiedForLoadOrRestore(rawUrl)
                val hadCallback = w.sawFirstPartyCallback
                destroyOwned(w.id)
                if (hadCallback) onAuthFinishedAfterCallback() else onRouteToPrimary(verified)
                true
            }
            is PopupRouteDecider.Action.HandoffExternal -> {
                handoff.launch(action.route, hasUserGesture = true)
                destroyOwned(w.id)
                true
            }
            is PopupRouteDecider.Action.BlockAndClose -> {
                if (w.promoted) onNotice(
                    activity.getString(
                        R.string.notice_blocked_host,
                        action.decision.host ?: action.decision.safeUrl,
                        action.decision.reason,
                    ),
                )
                destroyOwned(w.id)
                true
            }
            is PopupRouteDecider.Action.Close -> {
                destroyOwned(w.id)
                true
            }
        }

    private fun destroyOwned(id: Long) {
        val w = owned.remove(id) ?: return // single-owner idempotence on UI thread
        decider.close(id)
        val refreshPrimary = w.promoted && w.sawFirstPartyCallback
        w.chromeClient.cancelPendingDialog()
        WebViewHardener.destroyWebView(w.webView)
        overlayContainer.removeView(w.panel)
        w.contextWrapper.baseContext = activity.applicationContext
        if (refreshPrimary && !destroyed) onAuthFinishedAfterCallback()
    }

    private fun formatPopupStatus(rawUrl: String?, code: String): String =
        "${UrlSanitizer.forDisplay(rawUrl)}\n$code".take(200)

    private fun isNight(): Boolean {
        val mask = activity.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
        return mask == android.content.res.Configuration.UI_MODE_NIGHT_YES
    }

    companion object {
        private const val REAP_INTERVAL_MS = 1_000L
    }
}
