package app.claudewrapper.locked

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import app.claudewrapper.locked.debug.DebugGeometryProbe
import app.claudewrapper.locked.downloads.DownloadCoordinator
import app.claudewrapper.locked.handoff.ExternalHandoffLauncher
import app.claudewrapper.locked.lock.AppLockController
import app.claudewrapper.locked.net.ProxyBinding
import app.claudewrapper.locked.policy.BackNavigator
import app.claudewrapper.locked.policy.ClaudeAllowlist
import app.claudewrapper.locked.policy.OverlayDecider
import app.claudewrapper.locked.ui.InsetsDecider
import app.claudewrapper.locked.uploads.FileUploadLauncher
import app.claudewrapper.locked.web.PopupCoordinator
import app.claudewrapper.locked.web.PrimaryWebViewController

/**
 * Thin UI coordinator. Policy lives in `policy/`, tunnels in `net/`, popup ownership in
 * `PopupCoordinator`, downloads in `DownloadCoordinator`, insets in `InsetsDecider` (F-13..F-20).
 * There are NO `startActivity*` / `startActivities*` overrides anywhere (F-11).
 */
class MainActivity : AppCompatActivity(), WrapperApplication.ProxyListener {

    private lateinit var app: WrapperApplication
    private lateinit var root: FrameLayout
    private lateinit var webContainer: FrameLayout
    private lateinit var overlayLayer: FrameLayout
    private lateinit var toolbar: Toolbar
    private lateinit var handoff: ExternalHandoffLauncher
    private lateinit var uploads: FileUploadLauncher
    private lateinit var popups: PopupCoordinator
    private lateinit var downloads: DownloadCoordinator
    private lateinit var appLock: AppLockController
    private lateinit var insetsController: WindowInsetsControllerCompat

    private var primary: PrimaryWebViewController? = null
    private var startingView: View? = null
    private var blockingView: View? = null
    private var noticeView: TextView? = null
    private var openDownloadAction: (() -> Unit)? = null
    private var immersive = false
    private var rendererRestarts = 0
    private var pendingInitialUrl: String? = null
    private var pendingSavedState: Bundle? = null
    private var primaryStarted = false

    private val backCallback = object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
            when {
                appLock.isEnabled && !appLock.unlockedThisSession -> {
                    // Locked shield: Back must not reveal content; finish to launcher instead.
                    finish()
                }
                popups.closeVisibleAuthWindowForBack() -> Unit
                primary?.handleBack() == BackNavigator.Decision.Finish -> finish()
                else -> Unit
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = application as WrapperApplication
        WindowCompat.setDecorFitsSystemWindows(window, false)
        insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE

        val night = isNight()
        val bg = ContextCompat.getColor(this, if (night) R.color.surface_dark else R.color.surface_light)
        val fg = ContextCompat.getColor(this, if (night) R.color.on_surface_dark else R.color.on_surface_light)
        val dp = resources.displayMetrics.density

        root = FrameLayout(this).apply { setBackgroundColor(bg) }
        webContainer = FrameLayout(this)
        toolbar = Toolbar(this).apply {
            title = getString(R.string.host_waiting)
            setTitleTextColor(fg)
            setBackgroundColor(bg)
            setTitleTextAppearance(this@MainActivity, android.R.style.TextAppearance_Material_Subhead)
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(toolbar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(webContainer, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        overlayLayer = FrameLayout(this)
        root.addView(
            column,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
        root.addView(
            overlayLayer,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
        setContentView(root)

        // Single WindowInsetsCompat owner (F-18): no fitsSystemWindows on children, no legacy insets.
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insetsCompat ->
            val sys = insetsCompat.getInsets(WindowInsetsCompat.Type.systemBars())
            val cut = insetsCompat.getInsets(WindowInsetsCompat.Type.displayCutout())
            val ime = insetsCompat.getInsets(WindowInsetsCompat.Type.ime())
            val padding = InsetsDecider.computePadding(
                InsetsDecider.Input(
                    systemBars = InsetsDecider.Insets(sys.left, sys.top, sys.right, sys.bottom),
                    displayCutout = InsetsDecider.Insets(cut.left, cut.top, cut.right, cut.bottom),
                    imeBottom = ime.bottom,
                    adjustResize = true, // Manifest SOFT_INPUT_ADJUST_RESIZE resizes decor above IME.
                    immersive = immersive,
                ),
            )
            root.setPadding(padding.left, padding.top, padding.right, padding.bottom)
            insetsCompat
        }

        handoff = ExternalHandoffLauncher(this, ::showNotice)
        uploads = FileUploadLauncher(this, ::showNotice)
        popups = PopupCoordinator(
            activity = this,
            app = app,
            overlayContainer = overlayLayer,
            handoff = handoff,
            onRouteToPrimary = { url -> primary?.loadVerified(url) },
            onAuthFinishedAfterCallback = { primary?.loadVerified(ClaudeAllowlist.HOME_URL) },
            onNotice = ::showNotice,
        )
        downloads = DownloadCoordinator(
            activity = this,
            app = app,
            primaryWebViewProvider = { requireNotNull(primary).webView },
            verifiedSourceUrlProvider = { primary?.currentVerifiedUrlOrNull() },
            navigationGenerationProvider = { primary?.navigationGeneration ?: -1 },
            onNotice = ::showNotice,
            onSaved = { name, openAction ->
                openDownloadAction = openAction
                showNotice(getString(R.string.notice_download_saved, name), actionLabel = getString(R.string.notice_open_download, name)) {
                    openDownloadAction?.invoke()
                }
            },
        )
        appLock = AppLockController(this, app, overlayLayer, ::showNotice)
        onBackPressedDispatcher.addCallback(this, backCallback)

        createPrimary(savedInstanceState, extractVerifiedIncomingUrl(intent))
        showStartingOverlay(bg, fg, dp)
        app.addProxyListener(this)
        app.ensureProxyStarted()
        if (app.proxyBinding.isReady) startPrimaryIfReady()
    }

    private fun createPrimary(savedState: Bundle?, incomingUrl: String?) {
        pendingInitialUrl = incomingUrl
        pendingSavedState = savedState
        val webView = WebView(this)
        val controller = PrimaryWebViewController(
            activity = this,
            app = app,
            webView = webView,
            handoff = handoff,
            uploads = uploads,
            popups = popups,
            onOverlay = ::renderOverlay,
            onVerifiedHost = { host ->
                toolbar.title = if (host == "claude.ai") getString(R.string.host_verified) else getString(R.string.host_waiting)
            },
            onNotice = ::showNotice,
            onRendererLost = ::recreatePrimaryAfterRendererLoss,
        )
        webView.setDownloadListener { url, ua, cd, mime, len ->
            downloads.onDownloadRequested(url, ua, cd, mime, len)
        }
        primary = controller
        webContainer.removeAllViews()
        webContainer.addView(
            webView,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
        primaryStarted = false
        if (app.proxyBinding.isReady) {
            startPrimaryIfReady()
        }
    }

    private fun startPrimaryIfReady() {
        val p = primary ?: return
        if (primaryStarted) return
        primaryStarted = true
        hideStartingOverlay()
        val restore = pendingSavedState
        pendingSavedState = null
        p.loadInitial(restore, pendingInitialUrl)
        pendingInitialUrl = null
    }

    private fun recreatePrimaryAfterRendererLoss(verifiedUrl: String) {
        runOnUiThread {
            val old = primary ?: return@runOnUiThread
            if (rendererRestarts >= MAX_RENDERER_RESTARTS) {
                renderOverlay(
                    OverlayDecider.forMainFrameFailure(
                        OverlayDecider.FailureKind.HTTP_OR_NETWORK_FAILURE,
                        verifiedUrl,
                        "RENDERER_RESTART_CAP",
                        OverlayDecider.MAX_AUTO_RECOVERY_ATTEMPTS,
                        false,
                    ),
                )
                return@runOnUiThread
            }
            rendererRestarts++
            old.destroy()
            val state = Bundle().apply { putString("verified_primary_url", verifiedUrl) }
            createPrimary(state, null)
            showNotice(getString(R.string.notice_renderer_recovered))
        }
    }

    override fun onProxyState(state: ProxyBinding.State) {
        runOnUiThread {
            when (state) {
                is ProxyBinding.State.Bound -> {
                    hideStartingOverlay()
                    startPrimaryIfReady()
                }
                is ProxyBinding.State.Failed -> {
                    if (!primaryStarted) hideStartingOverlay()
                    primary?.showProxyFailure(state.reason)
                        ?: renderOverlay(
                            OverlayDecider.forMainFrameFailure(
                                OverlayDecider.FailureKind.PROXY_UNAVAILABLE,
                                ClaudeAllowlist.HOME_URL,
                                state.reason,
                                OverlayDecider.MAX_AUTO_RECOVERY_ATTEMPTS,
                                false,
                            ),
                        )
                }
                else -> Unit
            }
        }
    }

    // -----------------------------------------------------------------------------------------
    // Overlays (non-dismissible for main-frame failures, F-07) & transient notices
    // -----------------------------------------------------------------------------------------
    private fun showStartingOverlay(bg: Int, fg: Int, dp: Float) {
        if (startingView != null || app.proxyBinding.isReady) return
        val view = buildMessagePanel(
            titleText = getString(R.string.overlay_starting_title),
            bodyText = getString(R.string.overlay_starting_body),
            bg = bg, fg = fg, dp = dp, actionText = null, onAction = null,
        )
        overlayLayer.addView(view)
        startingView = view
    }

    private fun hideStartingOverlay() {
        startingView?.let { overlayLayer.removeView(it) }
        startingView = null
    }

    private fun renderOverlay(model: OverlayDecider.OverlayModel) {
        blockingView?.let { overlayLayer.removeView(it) }
        blockingView = null
        if (!model.visible) return
        val night = isNight()
        val bg = ContextCompat.getColor(this, if (night) R.color.surface_dark else R.color.surface_light)
        val fg = ContextCompat.getColor(this, if (night) R.color.on_surface_dark else R.color.on_surface_light)
        val titleText = when (model.kind) {
            OverlayDecider.FailureKind.POLICY_DENIED -> getString(R.string.overlay_blocked_title)
            OverlayDecider.FailureKind.TLS_ERROR -> getString(R.string.overlay_tls_title)
            OverlayDecider.FailureKind.SAFE_BROWSING -> getString(R.string.overlay_safe_browsing_title)
            OverlayDecider.FailureKind.PROXY_UNAVAILABLE -> getString(R.string.overlay_proxy_title)
            else -> getString(R.string.overlay_network_title)
        }
        val bodyText = getString(R.string.overlay_detail, titleText, model.safeDisplayUrl, model.reasonCode)
        val actionText = when (model.primaryAction) {
            OverlayDecider.PrimaryAction.RETRY_VERIFIED -> getString(R.string.action_retry)
            else -> getString(R.string.action_return_home)
        }
        val view = buildMessagePanel(
            titleText = titleText,
            bodyText = bodyText,
            bg = bg, fg = fg,
            dp = resources.displayMetrics.density,
            actionText = actionText,
            onAction = {
                if (model.kind == OverlayDecider.FailureKind.PROXY_UNAVAILABLE) {
                    app.ensureProxyStarted()
                    if (app.proxyBinding.isReady) primary?.reloadVerified()
                } else if (model.primaryAction == OverlayDecider.PrimaryAction.RETRY_VERIFIED) {
                    primary?.reloadVerified()
                } else {
                    primary?.loadVerified(ClaudeAllowlist.HOME_URL)
                }
            },
        )
        // NO Dismiss affordance: blocked/unverified main frames can never be uncovered (F-07).
        overlayLayer.addView(view)
        blockingView = view
    }

    private fun buildMessagePanel(
        titleText: String,
        bodyText: String,
        bg: Int,
        fg: Int,
        dp: Float,
        actionText: String?,
        onAction: (() -> Unit)?,
    ): View {
        val pad = (24 * dp).toInt()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(pad, pad, pad, pad)
            setBackgroundColor(bg)
            isClickable = true
            isFocusable = true
        }
        val title = TextView(this).apply {
            text = titleText
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(fg)
        }
        val body = TextView(this).apply {
            text = bodyText
            textSize = 14f
            setTextColor(fg)
            setPadding(0, (12 * dp).toInt(), 0, (20 * dp).toInt())
        }
        box.addView(title)
        box.addView(body)
        if (actionText != null && onAction != null) {
            val button = Button(this).apply {
                text = actionText
                setOnClickListener { onAction.invoke() }
            }
            box.addView(button)
        }
        return FrameLayout(this).apply {
            setBackgroundColor(bg)
            addView(
                box,
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
            )
        }
    }

    private fun showNotice(message: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
        runOnUiThread {
            noticeView?.let { overlayLayer.removeView(it) }
            val night = isNight()
            val dp = resources.displayMetrics.density
            val notice = TextView(this).apply {
                text = message.take(220)
                textSize = 13f
                maxLines = 3
                setTextColor(ContextCompat.getColor(this@MainActivity, if (night) R.color.on_surface_dark else R.color.on_surface_light))
                setBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.accent_claude))
                setTextColor(ContextCompat.getColor(this@MainActivity, android.R.color.white))
                setPadding((14 * dp).toInt(), (10 * dp).toInt(), (14 * dp).toInt(), (10 * dp).toInt())
                if (actionLabel != null && onAction != null) {
                    contentDescription = actionLabel
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { onAction.invoke() }
                }
            }
            val lp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM)
            overlayLayer.addView(notice, lp)
            noticeView = notice
            notice.postDelayed({
                if (noticeView === notice) {
                    overlayLayer.removeView(notice)
                    noticeView = null
                }
            }, if (onAction != null) 8_000L else 3_500L)
        }
    }

    // -----------------------------------------------------------------------------------------
    // Toolbar / menu / lifecycle
    // -----------------------------------------------------------------------------------------
    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main_menu, menu)
        menu.findItem(R.id.action_debug_geometry)?.isVisible = BuildConfig.DEBUG
        updateMenuTitles(menu)
        return true
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        updateMenuTitles(menu)
        return super.onPrepareOptionsMenu(menu)
    }

    private fun updateMenuTitles(menu: Menu) {
        menu.findItem(R.id.action_immersive)?.setTitle(
            if (immersive) R.string.menu_immersive_exit else R.string.menu_immersive_enter,
        )
        menu.findItem(R.id.action_app_lock)?.setTitle(
            if (appLock.isEnabled) R.string.menu_app_lock_disable else R.string.menu_app_lock_enable,
        )
        menu.findItem(R.id.action_debug_geometry)?.isVisible = BuildConfig.DEBUG
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        R.id.action_reload -> { primary?.reloadVerified(); true }
        R.id.action_home -> { primary?.loadVerified(ClaudeAllowlist.HOME_URL); true }
        R.id.action_immersive -> { toggleImmersive(); invalidateOptionsMenu(); true }
        R.id.action_app_lock -> { appLock.toggle(); invalidateOptionsMenu(); true }
        R.id.action_sign_out -> { confirmSignOut(); true }
        R.id.action_debug_geometry -> {
            if (BuildConfig.DEBUG) {
                primary?.webView?.let { wv ->
                    DebugGeometryProbe.summarize(wv) { summary ->
                        runOnUiThread {
                            AlertDialog.Builder(this)
                                .setTitle(R.string.debug_geometry_title)
                                .setMessage(summary)
                                .setPositiveButton(R.string.js_dialog_ok, null)
                                .show()
                        }
                    }
                }
            }
            true
        }
        else -> super.onOptionsItemSelected(item)
    }

    private fun toggleImmersive() {
        immersive = !immersive
        if (immersive) insetsController.hide(WindowInsetsCompat.Type.systemBars())
        else insetsController.show(WindowInsetsCompat.Type.systemBars())
        ViewCompat.requestApplyInsets(root)
    }

    private fun confirmSignOut() {
        AlertDialog.Builder(this)
            .setTitle(R.string.sign_out_title)
            .setMessage(R.string.sign_out_body)
            .setNegativeButton(R.string.js_dialog_cancel, null)
            .setPositiveButton(R.string.sign_out_confirm) { _, _ ->
                // Non-terminal close/cancel so future sign-ins & downloads still work in this Activity.
                popups.closeAllWindows()
                downloads.cancelActiveDownloads()
                CookieManager.getInstance().removeAllCookies { }
                CookieManager.getInstance().flush()
                WebStorage.getInstance().deleteAllData()
                primary?.webView?.clearCache(true)
                primary?.loadVerified(ClaudeAllowlist.HOME_URL)
            }
            .show()
    }

    /** Accepts an incoming URL only if it is already a verified first-party primary claude.ai URL. */
    private fun extractVerifiedIncomingUrl(intent: Intent?): String? {
        val candidate = intent?.dataString ?: return null
        return BackNavigator(ClaudeAllowlist.policy, ClaudeAllowlist.HOME_URL)
            .isVerifiedPrimary(candidate)
            .takeIf { it }
            ?.let { candidate }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        extractVerifiedIncomingUrl(intent)?.let { verified -> primary?.loadVerified(verified) }
    }

    override fun onStart() {
        super.onStart()
        appLock.evaluateGate()
        invalidateOptionsMenu()
    }

    override fun onResume() {
        super.onResume()
        // Covers screen off/on where the Activity was never stopped.
        appLock.onResume()
    }

    override fun onStop() {
        primary?.onStop()
        popups.onStop()
        appLock.onPause()
        CookieManager.getInstance().flush()
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        primary?.saveVerifiedState(outState)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        app.removeProxyListener(this)
        appLock.onDestroy()
        downloads.cancelAll()
        popups.destroyAll()
        uploads.onDestroy()
        primary?.destroy()
        primary = null
        super.onDestroy()
    }

    private fun isNight(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    companion object {
        private const val MAX_RENDERER_RESTARTS = 2
    }
}
