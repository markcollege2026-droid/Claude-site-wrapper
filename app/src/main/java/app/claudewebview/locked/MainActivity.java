package app.claudewebview.locked;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Base64;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.JsPromptResult;
import android.webkit.JsResult;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebBackForwardList;
import android.webkit.WebChromeClient;
import android.webkit.WebHistoryItem;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import app.claudewebview.locked.policy.BackNavigator;
import app.claudewebview.locked.policy.ClaudeAllowlist;
import app.claudewebview.locked.policy.PolicyConfig;
import app.claudewebview.locked.policy.PolicyMetrics;
import app.claudewebview.locked.policy.PolicyResult;
import app.claudewebview.locked.ui.AuthWindow;
import app.claudewebview.locked.ui.PullToRefreshFrame;
import app.claudewebview.locked.ui.StatusOverlay;
import app.claudewebview.locked.web.CloudWebChromeClient;
import app.claudewebview.locked.web.CloudWebViewClient;
import app.claudewebview.locked.web.EgressGuard;
import app.claudewebview.locked.web.GuardHost;
import app.claudewebview.locked.web.WebViewHardening;

/**
 * The whole app: one WebView showing claude.ai, and the guards that keep it there.
 *
 * <p>Invariants this class maintains (also asserted by {@code SourceInvariantsTest}):</p>
 * <ul>
 *   <li>{@link #loadVerifiedDestination(String, String)} is the <b>only</b> place that calls
 *       {@code WebView.loadUrl} for the visible WebView, and it re-checks the policy first.</li>
 *   <li>{@code startActivity}/{@code startActivityForResult} are overridden to refuse everything
 *       <em>except</em> an explicit, user-initiated external link and the app's own file picker. A page
 *       cannot cause another app to open; the user can, for a link the allow-list marks as an external
 *       hand-off.</li>
 *   <li>Incoming intents are ignored completely - the activity has no deep-link handling, so another
 *       app cannot steer it.</li>
 *   <li>Every connection the WebView opens - including WebSockets - goes through an in-app loopback
 *       proxy that only tunnels to allow-listed hosts on port 443; nothing is loaded until that guard is
 *       confirmed installed.</li>
 *   <li>A watchdog re-checks the visible URL on every resume and every 3 s after; anything that is not
 *       approved is replaced by the start page.</li>
 *   <li>Pull down from the top edge of the page to reload it; the URL is verified again first.</li>
 *   <li>Back never leaves the app: it goes back through verified history, falls back to the start page,
 *       and otherwise asks for a second press before closing.</li>
 * </ul>
 */
public class MainActivity extends Activity implements GuardHost {

    private static final String TAG = "ClaudeWebViewLocked";

    /**
     * The watchdog is the backstop behind the per-navigation checks ({@code onPageStarted},
     * {@code onPageFinished}, {@code doUpdateVisitedHistory} - which also covers {@code pushState}).
     * Those fire on every commit, so the timer only has to catch what no callback reports; it also runs
     * once immediately on every resume. 3 s keeps it a safety net rather than a busy loop.
     */
    private static final long WATCHDOG_INTERVAL_MS = 3000L;
    /** A user-requested reload that has not finished by then is simply no longer shown as "refreshing". */
    private static final long REFRESH_SPINNER_TIMEOUT_MS = 20_000L;
    private static final long EXIT_BACK_WINDOW_MS = 2500L;
    private static final long MESSAGE_THROTTLE_MS = 900L;
    private static final int REQUEST_CODE_FILE_CHOOSER = 1001;
    /** Long-press on the header area copies the diagnostics report; nothing is consumed from the page. */
    private static final long DIAGNOSTIC_HOLD_MS = 900L;

    private final PolicyConfig policy = ClaudeAllowlist.productionConfig();
    private final PolicyMetrics metrics = PolicyMetrics.get();

    private FrameLayout root;
    private PullToRefreshFrame pullToRefresh;
    /** A verified load asked for while the egress guard was still starting; replayed by beginSession. */
    private String deferredUrl;
    private String deferredSource;
    private WebView webView;
    private CloudWebChromeClient chromeClient;
    private StatusOverlay overlay;

    private Runnable refreshSpinnerTimeout;
    private ValueCallback<Uri[]> pendingFilePathCallback;

    /**
     * The in-app window a sign-in hand-off is shown in. Null-hosted most of the time; created once with
     * the view hierarchy. {@link #authWindowWebView} is the pop-up WebView currently living inside it.
     */
    private AuthWindow authWindow;
    private WebView authWindowWebView;
    /** Chrome-level guard for the auth window; needed so {@code window.close()} reaches somebody. */
    private CloudWebChromeClient authWindowChromeClient;

    private FrameLayout fullscreenContainer;
    private View fullscreenView;
    private WebChromeClient.CustomViewCallback fullscreenCallback;

    private Handler handler;
    private Runnable watchdogTask;
    private boolean resumed;

    private long lastExitBackPressMs;
    private long lastMessageMs;
    private String lastMessage;

    /** True while the app itself is opening a system picker; see {@link #startActivity(Intent)}. */
    private boolean internalActivityStartAllowed;

    // ---------------------------------------------------------------------------------------------
    // Lifecycle
    // ---------------------------------------------------------------------------------------------

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Log.i(TAG, "start with policy:\n" + policy.describe());
        // WebView debugging only in debug builds: a debuggable WebView is a fully scriptable browser
        // for anyone with adb access to the device.
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG);
        WebViewHardening.installServiceWorkerGuard(policy, metrics);
        recordIncomingIntent(getIntent());

        handler = new Handler(Looper.getMainLooper());

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        root.setFitsSystemWindows(true);
        pullToRefresh = new PullToRefreshFrame(this, new PullToRefreshFrame.Listener() {
            @Override
            public void onRefreshRequested() {
                reloadCurrentPage("pull-to-refresh");
            }
        });
        pullToRefresh.setId(R.id.pull_to_refresh);
        root.addView(pullToRefresh, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        attachPrimaryWebView();

        overlay = new StatusOverlay(this, new StatusOverlay.Listener() {
            @Override
            public void onReloadRequested() {
                if (!EgressGuard.isReady()) {
                    // The network guard could not be installed earlier; try again before loading.
                    startSession(null);
                    return;
                }
                loadVerifiedDestination(policy.primaryUrl(), "overlay-reload");
            }

            @Override
            public void onCopyDiagnosticsRequested() {
                copyDiagnosticsToClipboard();
            }

            @Override
            public void onDismissRequested() {
                overlay.hide();
            }
        });
        root.addView(overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        authWindow = new AuthWindow(this, new AuthWindow.Listener() {
            @Override
            public void onCloseRequested() {
                closeAuthWindow("user");
            }
        });
        root.addView(authWindow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(root);

        // Nothing is loaded until every connection of this process is known to go through the in-app
        // egress guard. The WebView stays blank (about:blank needs no network) until then.
        startSession(savedInstanceState);
    }

    /**
     * Install the egress guard, then start the session: a verified restored history if there is one, the
     * start page otherwise. If the guard cannot be installed, nothing is loaded and the overlay says why
     * - the fail-closed outcome.
     */
    private void startSession(final Bundle savedInstanceState) {
        EgressGuard.install(policy, metrics, new EgressGuard.Callback() {
            @Override
            public void onReady(int port) {
                if (isFinishing() || isDestroyed() || webView == null) {
                    return;
                }
                beginSession(savedInstanceState);
            }

            @Override
            public void onUnavailable(String reason) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                deferredUrl = null;
                deferredSource = null;
                overlay.showError(getString(R.string.egress_unavailable, reason));
            }
        });
    }

    /** Runs once the egress guard is ready: restore a saved session if there is one, then load. */
    private void beginSession(Bundle savedInstanceState) {
        WebBackForwardList restoredHistory = null;
        if (savedInstanceState != null) {
            try {
                restoredHistory = webView.restoreState(savedInstanceState);
            } catch (Throwable t) {
                Log.w(TAG, "could not restore WebView state", t);
            }
        }
        // The restored history came from a Bundle, and a Bundle is not a trusted source: verify the
        // entry the WebView is about to show *now*, synchronously, rather than letting it render for up
        // to one watchdog interval first.
        boolean restored = restoredHistory != null && verifyRestoredSession(restoredHistory);

        String url = deferredUrl;
        String source = deferredSource;
        deferredUrl = null;
        deferredSource = null;
        if (url != null) {
            // A load asked for while the guard was still starting; it is verified again here.
            loadVerifiedDestination(url, source);
        } else if (!restored) {
            loadVerifiedDestination(policy.primaryUrl(), "startup");
        } else {
            Log.i(TAG, "restored WebView state (verified), watchdog re-checks on its first tick");
        }
    }

    /**
     * Create the single primary WebView and put it at the bottom of the view stack - inside the
     * pull-to-refresh container, below the status overlay and the auth window. Called once from
     * {@link #onCreate} and again whenever the renderer behind the primary view dies (see
     * {@link #onRenderProcessGone}). This is the only place that assigns {@link #webView} a non-null
     * value.
     */
    private void attachPrimaryWebView() {
        chromeClient = new CloudWebChromeClient(this, this);
        webView = WebViewHardening.createGuardedWebView(
                this, new CloudWebViewClient(this), chromeClient, this);
        webView.setId(R.id.claude_webview);
        pullToRefresh.addView(webView, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /**
     * Reload what is on screen, at the user's request. The current URL is verified again first - a
     * reload is a navigation like any other - and a page that no longer passes, or no page at all,
     * becomes the start page instead.
     */
    private void reloadCurrentPage(String source) {
        WebView view = webView;
        if (view == null) {
            return;
        }
        metrics.increment(PolicyMetrics.Counter.USER_RELOADS);
        if (!EgressGuard.isReady()) {
            pullToRefresh.finishRefreshing();
            startSession(null);
            return;
        }
        String current = null;
        try {
            current = view.getUrl();
        } catch (Throwable ignored) {
            // Treated as "no page".
        }
        if (current == null || current.isEmpty() || overlay.isOverlayVisible()) {
            pullToRefresh.finishRefreshing();
            loadVerifiedDestination(policy.primaryUrl(), source + ":start");
            return;
        }
        PolicyResult result = policy.evaluatePrimaryDocument(current);
        if (!result.isAllowed()) {
            metrics.increment(PolicyMetrics.Counter.BLOCKED_NAVIGATIONS);
            metrics.recordBlock(result.reason(), result.canonicalHost(), current);
            Log.w(TAG, "reload (" + source + ") refused, current page failed verification: "
                    + result.describe());
            pullToRefresh.finishRefreshing();
            loadVerifiedDestination(policy.primaryUrl(), source + ":unverified");
            return;
        }
        Log.i(TAG, "reload (" + source + "): " + result.canonicalHost());
        showRefreshSpinner();
        view.reload();
    }

    private void showRefreshSpinner() {
        if (!pullToRefresh.isRefreshing()) {
            pullToRefresh.setRefreshing(true);
        }
        if (refreshSpinnerTimeout == null) {
            refreshSpinnerTimeout = new Runnable() {
                @Override
                public void run() {
                    pullToRefresh.finishRefreshing();
                }
            };
        }
        handler.removeCallbacks(refreshSpinnerTimeout);
        handler.postDelayed(refreshSpinnerTimeout, REFRESH_SPINNER_TIMEOUT_MS);
    }

    private void hideRefreshSpinner() {
        if (pullToRefresh != null) {
            pullToRefresh.finishRefreshing();
        }
        if (handler != null && refreshSpinnerTimeout != null) {
            handler.removeCallbacks(refreshSpinnerTimeout);
        }
    }

    /**
     * A long press with three fingers anywhere on the page copies the diagnostics report. Observed,
     * never consumed: the page still gets every touch, which is also why this cannot be a single- or
     * two-finger gesture - those belong to the site. It replaces the reference app's three-finger
     * gesture only in name: the reference also fired on a *tap* after the hold, which made the page see
     * a spurious tap, so the movement/consumption rules here are stricter.
     */
    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getPointerCount() >= 3) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_POINTER_DOWN:
                case MotionEvent.ACTION_DOWN:
                    handler.removeCallbacks(diagnosticsHold);
                    handler.postDelayed(diagnosticsHold, DIAGNOSTIC_HOLD_MS);
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (event.getPointerCount() < 3) {
                        handler.removeCallbacks(diagnosticsHold);
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_POINTER_UP:
                case MotionEvent.ACTION_CANCEL:
                    handler.removeCallbacks(diagnosticsHold);
                    break;
                default:
                    break;
            }
        } else if (event.getActionMasked() == MotionEvent.ACTION_UP
                || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            handler.removeCallbacks(diagnosticsHold);
        }
        return super.dispatchTouchEvent(event);
    }

    private final Runnable diagnosticsHold = new Runnable() {
        @Override
        public void run() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    copyDiagnosticsToClipboard();
                }
            });
        }
    };

    private void copyDiagnosticsToClipboard() {
        String pageReport = "";
        try {
            pageReport = capturePageScrollReport();
        } catch (Throwable ignored) {
            // Diagnostics only.
        }
        String report = metrics.report()
                + "-- policy --\n" + policy.describe()
                + "-- egress --\nstate=" + EgressGuard.state() + " port=" + EgressGuard.port()
                + " failure=" + EgressGuard.failure() + "\n"
                + "-- page --\n" + pageReport + "\n";
        try {
            ClipboardManager clipboard =
                    (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText("claude wrapper diagnostics", report));
            }
        } catch (Throwable t) {
            Log.w(TAG, "could not copy diagnostics", t);
        }
        Log.i(TAG, report);
        onMessage(getString(R.string.diagnostics_copied));
    }

    /**
     * Reads the layout-report attribute {@code PageFixes} writes. This is the same value the
     * instrumented test asserts on, so a copy of the diagnostics on a device shows exactly what CI
     * would have seen. It is a read of one attribute the app itself set, never of page content.
     */
    private String capturePageScrollReport() {
        final String[] holder = new String[1];
        final Object lock = new Object();
        WebView view = webView;
        if (view == null) {
            return "no webview";
        }
        try {
            view.evaluateJavascript(
                    "(function(){try{return document.documentElement.getAttribute('"
                            + app.claudewebview.locked.web.PageFixesAccess.RESULT_ATTRIBUTE
                            + "') || 'not-run';}catch(e){return 'error';}})()",
                    new ValueCallback<String>() {
                        @Override
                        public void onReceiveValue(String value) {
                            synchronized (lock) {
                                holder[0] = value;
                                lock.notifyAll();
                            }
                        }
                    });
            synchronized (lock) {
                lock.wait(500);
            }
        } catch (Throwable ignored) {
            // Fall through to null.
        }
        String value = holder[0];
        return value == null ? "unknown" : value.replace("\"", "");
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        recordIncomingIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        startWatchdog();
        // The first check runs immediately: a session restored from a Bundle has not been seen by the
        // watchdog yet.
        verifyCurrentUrl("resume");
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        stopWatchdog();
        CookieManager.getInstance().flush();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (webView != null) {
            try {
                webView.saveState(outState);
            } catch (Throwable t) {
                Log.w(TAG, "could not save WebView state", t);
            }
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopWatchdog();
        closeAuthWindow("destroy");
        if (chromeClient != null) {
            chromeClient.destroyPopups();
        }
        cancelPendingFileChooser();
        if (webView != null) {
            try {
                webView.stopLoading();
                webView.setWebChromeClient(null);
                webView.setWebViewClient(new WebViewClient());
                webView.destroy();
            } catch (Throwable ignored) {
                // Nothing left to do with a WebView that cannot be destroyed.
            }
            webView = null;
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Watchdog
    // ---------------------------------------------------------------------------------------------

    private void startWatchdog() {
        stopWatchdog();
        watchdogTask = new Runnable() {
            @Override
            public void run() {
                verifyCurrentUrl("watchdog");
                handler.postDelayed(this, WATCHDOG_INTERVAL_MS);
            }
        };
        handler.postDelayed(watchdogTask, WATCHDOG_INTERVAL_MS);
    }

    private void stopWatchdog() {
        if (handler != null && watchdogTask != null) {
            handler.removeCallbacks(watchdogTask);
            watchdogTask = null;
        }
    }

    private void verifyCurrentUrl(String where) {
        WebView view = webView;
        if (view == null || !resumed) {
            return;
        }
        metrics.increment(PolicyMetrics.Counter.WATCHDOG_CHECKS);
        String current;
        try {
            current = view.getUrl();
        } catch (Throwable t) {
            return;
        }
        if (current == null || current.isEmpty()) {
            return;
        }
        PolicyResult result = policy.evaluatePrimaryDocument(current);
        if (!result.isAllowed()) {
            metrics.increment(PolicyMetrics.Counter.RECOVERY_RELOADS);
            metrics.recordBlock(result.reason(), result.canonicalHost(), current);
            onRecoveryRequired("watchdog:" + (result.reason() == null ? "?" : result.reason().name()),
                    current);
        }
    }

    /**
     * Verifies the entry a restored history is showing. {@code restoreState} returns the list after
     * restoring it; the current entry is what the WebView is about to render, so it is the one that has
     * to pass.
     */
    private boolean verifyRestoredSession(WebBackForwardList history) {
        try {
            int index = history.getCurrentIndex();
            WebHistoryItem item = index >= 0 && index < history.getSize()
                    ? history.getItemAtIndex(index) : null;
            String url = item == null ? null : item.getUrl();
            if (url == null || url.isEmpty()) {
                return false;
            }
            PolicyResult result = policy.evaluatePrimaryDocument(url);
            if (!result.isAllowed()) {
                metrics.increment(PolicyMetrics.Counter.RECOVERY_RELOADS);
                metrics.recordBlock(result.reason(), result.canonicalHost(), url);
                return false;
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Back navigation
    // ---------------------------------------------------------------------------------------------

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        handleBackPressed();
    }

    /**
     * Back never leaves the app while there is anywhere verified to go. The auth window closes first,
     * then verified history, then the start page, and only then a double press closes the app.
     */
    private void handleBackPressed() {
        if (authWindow != null && authWindow.isWindowVisible()) {
            closeAuthWindow("back");
            return;
        }
        if (fullscreenView != null) {
            exitFullscreen(true);
            return;
        }
        WebView view = webView;
        if (view == null) {
            confirmExit();
            return;
        }
        String previous = previousHistoryUrl(view);
        BackNavigator.Action action = BackNavigator.decide(view.canGoBack(), previous, policy);
        switch (action) {
            case GO_BACK:
                view.goBack();
                return;
            case SHOW_START:
                loadVerifiedDestination(policy.primaryUrl(), "back:start");
                return;
            case EXIT:
            default:
                confirmExit();
        }
    }

    private String previousHistoryUrl(WebView view) {
        try {
            WebBackForwardList list = view.copyBackForwardList();
            if (list == null) {
                return null;
            }
            int index = list.getCurrentIndex();
            if (index <= 0) {
                return null;
            }
            WebHistoryItem item = list.getItemAtIndex(index - 1);
            return item == null ? null : item.getUrl();
        } catch (Throwable t) {
            return null;
        }
    }

    private void confirmExit() {
        long now = SystemClock.uptimeMillis();
        if (now - lastExitBackPressMs <= EXIT_BACK_WINDOW_MS) {
            finish();
            return;
        }
        lastExitBackPressMs = now;
        onMessage(getString(R.string.exit_hint));
    }

    // ---------------------------------------------------------------------------------------------
    // Escape prevention
    //
    // The reference app overrode every startActivity to refuse unconditionally, which made downloads
    // and the system file picker impossible even for an explicit user action. This version keeps the
    // default-deny rule but names the two internal exceptions, and both are only reachable from app
    // code the user just triggered - not from a page.
    // ---------------------------------------------------------------------------------------------

    @Override
    public void startActivity(Intent intent) {
        if (consumeInternalStartIfAllowed()) {
            super.startActivity(intent);
            return;
        }
        blockExternalIntent(intent);
    }

    @Override
    public void startActivity(Intent intent, Bundle options) {
        if (consumeInternalStartIfAllowed()) {
            super.startActivity(intent, options);
            return;
        }
        blockExternalIntent(intent);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void startActivityForResult(Intent intent, int requestCode) {
        if (consumeInternalStartIfAllowed()) {
            super.startActivityForResult(intent, requestCode);
            return;
        }
        blockExternalIntent(intent);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void startActivityForResult(Intent intent, int requestCode, Bundle options) {
        if (consumeInternalStartIfAllowed()) {
            super.startActivityForResult(intent, requestCode, options);
            return;
        }
        blockExternalIntent(intent);
    }

    @Override
    public void startActivities(Intent[] intents) {
        blockExternalIntents(intents);
    }

    @Override
    public void startActivities(Intent[] intents, Bundle options) {
        blockExternalIntents(intents);
    }

    private boolean consumeInternalStartIfAllowed() {
        if (!internalActivityStartAllowed) {
            return false;
        }
        internalActivityStartAllowed = false;
        return true;
    }

    private void blockExternalIntents(Intent[] intents) {
        if (intents == null) {
            return;
        }
        for (Intent intent : intents) {
            blockExternalIntent(intent);
        }
    }

    /**
     * Refuses to open anything. Called for every {@code startActivity} the WebView (or a page) tries -
     * including the system browser, share sheets, the Play Store and download managers. A refused
     * attempt is counted and reported, never executed.
     */
    private void blockExternalIntent(Intent intent) {
        metrics.increment(PolicyMetrics.Counter.BLOCKED_EXTERNAL_INTENTS);
        String target = "";
        if (intent != null) {
            Uri data = intent.getData();
            target = (intent.getAction() == null ? "" : intent.getAction())
                    + (data == null ? "" : " " + data.getScheme() + "://" + data.getHost());
            if (intent.getComponent() != null) {
                target = target + " component=" + intent.getComponent().flattenToShortString();
            }
        }
        metrics.recordBlock(app.claudewebview.locked.policy.BlockReason.EXTERNAL_INTENT_BLOCKED, "",
                target);
        Log.i(TAG, "blocked attempt to start another activity: " + target);
        onMessage(getString(R.string.other_apps_blocked));
    }

    /**
     * Opens an allow-listed external link in whatever browser the user has, as the direct result of
     * the user tapping a link. Only {@code https://} URLs on a {@link app.claudewebview.locked.policy.AllowEntry.Role#HANDOFF}
     * host are accepted; everything else is refused like any other external intent.
     *
     * <p>A Custom Tab would be nicer than a bare browser intent, but it needs the AndroidX browser
     * library; the intent keeps the app dependency-free, and the important property - that the URL is
     * one the allow-list names - is the same either way.</p>
     */
    private boolean openExternalHandoff(String url) {
        if (!ClaudeAllowlist.ENABLE_EXTERNAL_HANDOFF) {
            return false;
        }
        PolicyResult result = policy.evaluateRequest(url);
        if (!result.isAllowed() || result.matchedEntry() == null
                || !result.matchedEntry().isHandoff()) {
            metrics.recordBlock(app.claudewebview.locked.policy.BlockReason.HANDOFF_ONLY,
                    result.canonicalHost(), url);
            return false;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            intent.addCategory(Intent.CATEGORY_BROWSABLE);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            internalActivityStartAllowed = true;
            try {
                startActivity(intent);
            } finally {
                internalActivityStartAllowed = false;
            }
            metrics.increment(PolicyMetrics.Counter.EXTERNAL_HANDOFFS);
            onMessage(getString(R.string.external_link_hint));
            return true;
        } catch (ActivityNotFoundException e) {
            onMessage(getString(R.string.external_link_hint));
            return false;
        } catch (Throwable t) {
            Log.w(TAG, "external hand-off failed", t);
            return false;
        }
    }

    private void recordIncomingIntent(Intent intent) {
        if (intent == null) {
            return;
        }
        String action = intent.getAction();
        boolean launcherIntent = Intent.ACTION_MAIN.equals(action)
                && intent.hasCategory(Intent.CATEGORY_LAUNCHER)
                && intent.getData() == null;
        if (launcherIntent) {
            return;
        }
        metrics.increment(PolicyMetrics.Counter.IGNORED_INCOMING_INTENTS);
        Log.i(TAG, "ignored incoming intent: action=" + action + " (this app has no deep links)");
    }

    // ---------------------------------------------------------------------------------------------
    // GuardHost - the only place that loads anything
    // ---------------------------------------------------------------------------------------------

    @Override
    public PolicyConfig policy() {
        return policy;
    }

    @Override
    public PolicyMetrics metrics() {
        return metrics;
    }

    @Override
    public boolean isPrimaryWebView(WebView view) {
        return view != null && view == webView;
    }

    @Override
    public void loadVerifiedDestination(String url, String source) {
        WebView view = webView;
        if (view == null) {
            return;
        }
        PolicyResult result = policy.evaluatePrimaryDocument(url);
        if (!result.isAllowed()) {
            // A hand-off host is a deliberate exit, not a page: it can only be opened by a tap, and
            // only through openExternalHandoff.
            if (result.reason() == app.claudewebview.locked.policy.BlockReason.HANDOFF_ONLY) {
                if (openExternalHandoff(url)) {
                    return;
                }
            }
            metrics.increment(PolicyMetrics.Counter.BLOCKED_NAVIGATIONS);
            metrics.recordBlock(result.reason(), result.canonicalHost(), url);
            Log.w(TAG, "refused internal load (" + source + "): " + result.describe());
            return;
        }
        if (!EgressGuard.isReady()) {
            // Fail closed: without the egress guard a load would go out directly, WebSockets unseen.
            if (EgressGuard.state() == EgressGuard.State.FAILED) {
                Log.w(TAG, "refused internal load (" + source + "): egress guard unavailable");
                overlay.showError(getString(R.string.egress_unavailable, EgressGuard.failure()));
                return;
            }
            // Still starting: keep the destination for beginSession, which runs when the guard is ready.
            Log.i(TAG, "deferred load (" + source + ") until the egress guard is ready: "
                    + result.canonicalHost());
            deferredUrl = url;
            deferredSource = source;
            return;
        }
        metrics.increment(PolicyMetrics.Counter.ALLOWED_NAVIGATIONS);
        overlay.hide();
        Log.i(TAG, "load (" + source + "): " + result.canonicalHost());
        view.loadUrl(url);
    }

    @Override
    public void onPageFinished(String url) {
        hideRefreshSpinner();
    }

    @Override
    public void onNavigationBlocked(String url, PolicyResult result) {
        onMessage(getString(R.string.blocked_navigation, describeDestination(url, result)));
    }

    @Override
    public void onPageLoadBlocked(String url, PolicyResult result) {
        hideRefreshSpinner();
        // The page itself failed to load because it was not allowed. Cover the (now broken) WebView
        // with the native overlay and leave it to the user to return to the start page.
        overlay.showBlocked(getString(R.string.overlay_title_blocked),
                result == null || result.reason() == null ? "not allowed" : result.reason().humanMessage(),
                url == null ? "" : url);
        onMessage(getString(R.string.blocked_navigation, describeDestination(url, result)));
    }

    @Override
    public void onLoadError(String url, String description) {
        hideRefreshSpinner();
        Log.i(TAG, "main frame load error: " + description);
        overlay.showError(getString(R.string.network_error));
    }

    @Override
    public void onSslErrorBlocked(String url) {
        overlay.showBlocked(getString(R.string.overlay_title_blocked),
                getString(R.string.tls_blocked), url == null ? "" : url);
    }

    @Override
    public void onRecoveryRequired(String reason, String offendingUrl) {
        hideRefreshSpinner();
        metrics.increment(PolicyMetrics.Counter.RECOVERY_RELOADS);
        Log.w(TAG, "recovery (" + reason + ") from " + offendingUrl);
        // A page that ended up somewhere unverified takes its auth window down with it.
        closeAuthWindow("recovery:" + reason);
        if (overlay.isOverlayVisible()) {
            // The native overlay is already covering the WebView: nothing unverified is visible.
            return;
        }
        loadVerifiedDestination(policy.primaryUrl(), "recovery:" + reason);
    }

    /**
     * The renderer behind a WebView died. The dead object is never loaded into again: the primary view
     * is replaced by a fresh one that starts on the verified start page, and a dead auth window is
     * simply closed.
     */
    @Override
    public void onRenderProcessGone(WebView view, boolean crashed) {
        String how = crashed ? "crashed" : "was killed by the system";
        if (view != null && view == authWindowWebView) {
            Log.w(TAG, "auth window renderer " + how + "; closing the window");
            closeAuthWindow("render-process-gone");
            return;
        }
        if (view == null || view != webView) {
            // A hidden pop-up's renderer: PopupRouterClient has already finished that window.
            Log.w(TAG, "pop-up renderer " + how + "; nothing to replace");
            return;
        }
        Log.w(TAG, "primary renderer " + how + "; replacing the WebView");
        metrics.increment(PolicyMetrics.Counter.RECOVERY_RELOADS);
        replacePrimaryWebView(view);
        loadVerifiedDestination(policy.primaryUrl(), "render-process-gone");
        onMessage(getString(R.string.renderer_restarted));
    }

    /** Tear the dead primary WebView down - with everything that hung off it - and attach a fresh one. */
    private void replacePrimaryWebView(WebView dead) {
        closeAuthWindow("render-process-gone");
        if (chromeClient != null) {
            chromeClient.destroyPopups();
        }
        if (fullscreenView != null) {
            exitFullscreen(false);
        }
        webView = null;
        chromeClient = null;
        hideRefreshSpinner();
        try {
            dead.stopLoading();
            dead.setWebChromeClient(null);
            dead.setWebViewClient(new WebViewClient());
            if (dead.getParent() instanceof ViewGroup) {
                ((ViewGroup) dead.getParent()).removeView(dead);
            }
        } catch (Throwable t) {
            Log.w(TAG, "dead WebView detach failed", t);
        }
        try {
            dead.destroy();
        } catch (Throwable t) {
            Log.w(TAG, "dead WebView destroy failed", t);
        }
        attachPrimaryWebView();
    }

    @Override
    public void onPopupRouted(String url) {
        Log.i(TAG, "popup target verified and loaded in the single WebView");
    }

    @Override
    public void onPopupBlocked(String url, PolicyResult result) {
        onMessage(getString(R.string.popup_blocked));
    }

    @Override
    public void onPopupClosed(WebView popup) {
        if (popup != null && popup == authWindowWebView) {
            closeAuthWindow("page-closed");
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Sign-in window (the one case where a second WebView may be on screen)
    // ---------------------------------------------------------------------------------------------

    /**
     * A pop-up turned out to be a sign-in/consent hand-off: show it as an in-app window.
     *
     * <p>Idempotent for the same WebView - the hand-off navigates several times (identifier, password,
     * consent) and each one re-enters here.</p>
     */
    @Override
    public void onAuthWindowRequested(WebView popup, String url) {
        if (popup == null || authWindow == null) {
            return;
        }
        if (authWindowWebView != null && authWindowWebView != popup) {
            // Only one auth window at a time; a second hand-off replaces the first.
            closeAuthWindow("replaced");
        }
        authWindowWebView = popup;
        try {
            // A visible window needs a chrome client so that window.close() (the OAuth return page ends
            // the hand-off with it) reaches somebody, and so dialogs and permission prompts stay inside
            // the same guards as the main view.
            authWindowChromeClient = new CloudWebChromeClient(this, this);
            popup.setWebChromeClient(authWindowChromeClient);
        } catch (Throwable t) {
            Log.w(TAG, "could not attach the auth window's chrome client", t);
        }
        Log.i(TAG, "auth window opened inside the app: " + describeDestination(url, null));
        // The window title says where the sign-in is happening, so the user can see that this is the
        // provider's page inside the app and not something the app renders itself.
        authWindow.show(popup, getString(R.string.auth_window_title) + " - "
                + describeDestination(url, null));
    }

    @Override
    public void onAuthWindowClosed(String reason) {
        Log.i(TAG, "auth window closed: " + reason);
    }

    @Override
    public void onAuthWindowNavigated(String url) {
        Log.i(TAG, "auth window navigated: " + describeDestination(url, null));
        if (isCompletedAppPageReturn(url)) {
            // The flow redirected back to the app page inside the auth window instead of calling
            // window.close(). Close the auth window so the user is returned to the main page.
            closeAuthWindow("auth-complete");
            return;
        }
        if (authWindowWebView != null && authWindow != null && authWindow.isWindowVisible()) {
            // Keep the window caption honest about which page is inside it.
            authWindow.show(authWindowWebView, getString(R.string.auth_window_title)
                    + " - " + describeDestination(url, null));
        }
    }

    /**
     * True when the auth window has finished its callback and landed back on the app root
     * ({@code https://claude.ai/} or {@code https://www.claude.ai/}) with no callback query parameters.
     */
    static boolean isCompletedAppPageReturn(String url) {
        if (url == null || url.isEmpty()) {
            return false;
        }
        try {
            Uri uri = Uri.parse(url);
            String host = uri.getHost();
            if (host == null) {
                return false;
            }
            String lowerHost = host.toLowerCase(Locale.ROOT);
            if (!"claude.ai".equals(lowerHost) && !"www.claude.ai".equals(lowerHost)) {
                return false;
            }
            String path = uri.getPath();
            if (path != null && !path.isEmpty() && !"/".equals(path)) {
                return false;
            }
            String query = uri.getEncodedQuery();
            if (query != null && !query.isEmpty()) {
                String lowerQuery = query.toLowerCase(Locale.ROOT);
                return !(lowerQuery.contains("code=") || lowerQuery.contains("state=")
                        || lowerQuery.contains("token=") || lowerQuery.contains("oauth")
                        || lowerQuery.contains("callback"));
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Close and destroy the auth window. Closing an OAuth window early is not an error: the flow simply
     * does not complete and the site stays logged out - the fail-closed outcome.
     */
    private void closeAuthWindow(String reason) {
        WebView popup = authWindowWebView;
        boolean wasOpen = popup != null || (authWindow != null && authWindow.isWindowVisible());
        authWindowWebView = null;
        CloudWebChromeClient chrome = authWindowChromeClient;
        authWindowChromeClient = null;
        if (chrome != null) {
            // Any window the sign-in page itself opened dies with it; no orphan WebView survives.
            chrome.destroyPopups();
        }
        if (authWindow != null) {
            authWindow.hide();
        }
        if (popup != null) {
            try {
                popup.stopLoading();
            } catch (Throwable ignored) {
                // Already gone.
            }
            CloudWebViewClient.destroyQuietly(popup);
        }
        if (wasOpen) {
            onAuthWindowClosed(reason);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Downloads
    // ---------------------------------------------------------------------------------------------

    @Override
    public void onDownloadRequested(String url, String userAgent, String contentDisposition,
                                    String mimeType, long contentLength) {
        if (url == null || url.isEmpty()) {
            return;
        }
        String fileName = URLUtil.guessFileName(url, contentDisposition, mimeType);
        if (fileName == null || fileName.trim().isEmpty()) {
            fileName = "download";
        }
        String lower = url.trim().toLowerCase(Locale.ROOT);
        if (lower.startsWith("https://")) {
            enqueueHttpsDownload(url, userAgent, mimeType, fileName);
        } else if (lower.startsWith("data:")) {
            saveDataUrlDownload(url, fileName);
        } else if (lower.startsWith("blob:")) {
            fetchBlobDownload(url, fileName);
        }
    }

    /**
     * Downloads an https URL with the platform DownloadManager, carrying the page's cookies so an
     * authenticated file (an export, an attachment) is actually downloadable. The destination is the
     * app's own external files directory when writable, and the public Downloads folder otherwise - never
     * an arbitrary path the page chooses.
     */
    private void enqueueHttpsDownload(String url, String userAgent, String mimeType, String fileName) {
        try {
            DownloadManager dm = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
            if (dm == null) {
                onMessage(getString(R.string.download_failed));
                return;
            }
            DownloadManager.Request request = new DownloadManager.Request(Uri.parse(url));
            if (mimeType != null && !mimeType.isEmpty()) {
                request.setMimeType(mimeType);
            }
            if (userAgent != null && !userAgent.isEmpty()) {
                request.addRequestHeader("User-Agent", userAgent);
            }
            try {
                String cookie = CookieManager.getInstance().getCookie(url);
                if (cookie != null && !cookie.isEmpty()) {
                    request.addRequestHeader("Cookie", cookie);
                }
            } catch (Throwable ignored) {
                // The cookie header is best-effort; the download still works for public files.
            }
            request.setTitle(fileName);
            request.setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
            if (dir != null) {
                request.setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS,
                        fileName);
            } else {
                request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName);
            }
            dm.enqueue(request);
            Log.i(TAG, "started download: " + fileName);
            onMessage(getString(R.string.download_started, fileName));
        } catch (Throwable t) {
            Log.w(TAG, "download failed", t);
            onMessage(getString(R.string.download_failed));
        }
    }

    private void saveDataUrlDownload(String dataUrl, String fileName) {
        try {
            int comma = dataUrl.indexOf(',');
            if (comma < 0) {
                onMessage(getString(R.string.download_failed));
                return;
            }
            String meta = dataUrl.substring(5, comma).toLowerCase(Locale.ROOT);
            String payload = dataUrl.substring(comma + 1);
            byte[] bytes = meta.contains(";base64")
                    ? Base64.decode(payload, Base64.DEFAULT)
                    : Uri.decode(payload).getBytes(StandardCharsets.UTF_8);
            File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
            if (dir == null) {
                dir = getFilesDir();
            }
            if (!dir.exists() && !dir.mkdirs()) {
                onMessage(getString(R.string.download_failed));
                return;
            }
            File out = new File(dir, sanitiseFileName(fileName));
            try (OutputStream fos = new FileOutputStream(out)) {
                fos.write(bytes);
                fos.flush();
            }
            Log.i(TAG, "saved data download: " + out.getName());
            onMessage(getString(R.string.download_started, out.getName()));
        } catch (Throwable t) {
            Log.w(TAG, "data download failed", t);
            onMessage(getString(R.string.download_failed));
        }
    }

    /**
     * A blob: URL only exists inside the page that minted it, so the page is asked to turn it into a
     * data: URL, which then takes the ordinary data: path above. The URL is validated by the policy
     * before it is interpolated into the script, and it is JSON-escaped, so a hostile name cannot break
     * out of the string literal.
     */
    private void fetchBlobDownload(String blobUrl, String fileName) {
        WebView view = webView;
        if (view == null) {
            return;
        }
        String safeUrl = jsonString(blobUrl);
        String safeName = jsonString(fileName);
        String script = "(function(){"
                + "fetch(" + safeUrl + ").then(function(r){return r.blob();})"
                + ".then(function(b){var fr=new FileReader();fr.onloadend=function(){"
                + "if(typeof fr.result==='string'){var a=document.createElement('a');"
                + "a.href=fr.result;a.download=" + safeName + ";"
                + "document.body.appendChild(a);a.click();document.body.removeChild(a);}};"
                + "fr.readAsDataURL(b);}).catch(function(){});return 'ok';})()";
        try {
            view.evaluateJavascript(script, null);
            onMessage(getString(R.string.download_started, fileName));
        } catch (Throwable t) {
            Log.w(TAG, "blob download failed", t);
            onMessage(getString(R.string.download_failed));
        }
    }

    /** JSON string literal (quoted and escaped) for interpolation into injected JavaScript. */
    static String jsonString(String value) {
        if (value == null) {
            return "\"\"";
        }
        StringBuilder sb = new StringBuilder(value.length() + 16);
        sb.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"':
                    sb.append("\\\"");
                    break;
                case '\\':
                    sb.append("\\\\");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    sb.append("\\r");
                    break;
                case '\t':
                    sb.append("\\t");
                    break;
                default:
                    if (c < 0x20 || c == 0x2028 || c == 0x2029) {
                        sb.append(String.format(Locale.US, "\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        sb.append('"');
        return sb.toString();
    }

    /** Keep the page-provided name from escaping the download directory. */
    static String sanitiseFileName(String name) {
        if (name == null || name.trim().isEmpty()) {
            return "download";
        }
        String cleaned = name.replace('/', '_').replace('\\', '_');
        while (cleaned.startsWith(".")) {
            cleaned = cleaned.substring(1);
        }
        if (cleaned.length() > 120) {
            cleaned = cleaned.substring(cleaned.length() - 120);
        }
        return cleaned.isEmpty() ? "download" : cleaned;
    }

    @Override
    public void onDownloadBlocked(String url, String mimeType) {
        onMessage(getString(R.string.download_blocked));
    }

    // ---------------------------------------------------------------------------------------------
    // Uploads
    // ---------------------------------------------------------------------------------------------

    /**
     * Serves {@code <input type="file">} with a picker this app opens itself.
     *
     * <p>Only {@code content://} results are accepted (a document picker always returns one), and the
     * page only ever receives the per-URI read grant the picker issued - so no storage permission is
     * needed and no path on the device is revealed.</p>
     */
    @Override
    public boolean onFileChooserRequested(ValueCallback<Uri[]> filePathCallback,
                                          WebChromeClient.FileChooserParams fileChooserParams) {
        if (filePathCallback == null || isFinishing() || isDestroyed()) {
            return false;
        }
        cancelPendingFileChooser();
        Intent intent = buildFileChooserIntent(fileChooserParams);
        pendingFilePathCallback = filePathCallback;
        try {
            internalActivityStartAllowed = true;
            try {
                startActivityForResult(intent, REQUEST_CODE_FILE_CHOOSER);
            } finally {
                internalActivityStartAllowed = false;
            }
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "could not launch the file picker", t);
            pendingFilePathCallback = null;
            return false;
        }
    }

    static Intent buildFileChooserIntent(WebChromeClient.FileChooserParams fileChooserParams) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (fileChooserParams != null) {
            try {
                if (fileChooserParams.getMode() == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE) {
                    intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                }
                String[] acceptTypes = fileChooserParams.getAcceptTypes();
                if (acceptTypes != null && acceptTypes.length > 0) {
                    List<String> validTypes = new ArrayList<String>();
                    for (String type : acceptTypes) {
                        // A FileChooserParams accept value can be a bare extension (".png") or a MIME
                        // type; only MIME types are passed to the picker, with a wildcard for the rest.
                        if (type != null && type.trim().contains("/")) {
                            validTypes.add(type.trim());
                        }
                    }
                    if (validTypes.size() == 1) {
                        intent.setType(validTypes.get(0));
                    } else if (validTypes.size() > 1) {
                        intent.putExtra(Intent.EXTRA_MIME_TYPES, validTypes.toArray(new String[0]));
                    }
                }
            } catch (Throwable ignored) {
                // Keep the default */* openable picker configuration.
            }
        }
        return intent;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_CODE_FILE_CHOOSER) {
            return;
        }
        ValueCallback<Uri[]> callback = pendingFilePathCallback;
        pendingFilePathCallback = null;
        if (callback == null) {
            return;
        }
        Uri[] results = extractSelectedContentUris(resultCode, data);
        try {
            callback.onReceiveValue(results);
        } catch (Throwable t) {
            Log.w(TAG, "delivering the file chooser result failed", t);
        }
    }

    static Uri[] extractSelectedContentUris(int resultCode, Intent data) {
        if (resultCode != Activity.RESULT_OK || data == null) {
            return null;
        }
        List<Uri> uris = new ArrayList<Uri>();
        ClipData clipData = data.getClipData();
        if (clipData != null) {
            for (int i = 0; i < clipData.getItemCount(); i++) {
                ClipData.Item item = clipData.getItemAt(i);
                if (item != null && isSafeUploadUri(item.getUri())) {
                    uris.add(item.getUri());
                }
            }
        }
        Uri single = data.getData();
        if (uris.isEmpty() && isSafeUploadUri(single)) {
            uris.add(single);
        }
        if (uris.isEmpty()) {
            try {
                Uri[] parsed = WebChromeClient.FileChooserParams.parseResult(resultCode, data);
                if (parsed != null) {
                    for (Uri uri : parsed) {
                        if (isSafeUploadUri(uri)) {
                            uris.add(uri);
                        }
                    }
                }
            } catch (Throwable ignored) {
                // Fallback only.
            }
        }
        return uris.isEmpty() ? null : uris.toArray(new Uri[0]);
    }

    /** The page may only ever receive a content URI, never a file:// path. */
    private static boolean isSafeUploadUri(Uri uri) {
        return uri != null && "content".equalsIgnoreCase(uri.getScheme());
    }

    private void cancelPendingFileChooser() {
        ValueCallback<Uri[]> callback = pendingFilePathCallback;
        pendingFilePathCallback = null;
        if (callback != null) {
            try {
                callback.onReceiveValue(null);
            } catch (Throwable ignored) {
                // Nothing to clean up.
            }
        }
    }

    @Override
    public void onFileChooserBlocked() {
        onMessage(getString(R.string.file_picker_blocked));
    }

    @Override
    public void onMediaPermissionDenied(String origin, String[] resources) {
        onMessage(getString(R.string.media_blocked));
    }

    @Override
    public void onGeolocationDenied(String origin) {
        onMessage(getString(R.string.geolocation_blocked));
    }

    // ---------------------------------------------------------------------------------------------
    // Dialogs
    // ---------------------------------------------------------------------------------------------

    private boolean canShowDialogs() {
        return !isFinishing() && !isDestroyed() && resumed;
    }

    private String dialogTitle(String url) {
        return describeDestination(url, null);
    }

    @Override
    public void onJsAlert(String url, String message, JsResult result) {
        if (!canShowDialogs() || result == null) {
            if (result != null) {
                result.cancel();
            }
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(dialogTitle(url))
                .setMessage(message)
                .setCancelable(false)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> result.confirm())
                .show();
    }

    @Override
    public void onJsConfirm(String url, String message, JsResult result) {
        if (!canShowDialogs() || result == null) {
            if (result != null) {
                result.cancel();
            }
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(dialogTitle(url))
                .setMessage(message)
                .setCancelable(false)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> result.confirm())
                .setNegativeButton(android.R.string.cancel, (dialog, which) -> result.cancel())
                .show();
    }

    @Override
    public void onJsPrompt(String url, String message, String defaultValue, JsPromptResult result) {
        if (!canShowDialogs() || result == null) {
            if (result != null) {
                result.cancel();
            }
            return;
        }
        final EditText input = new EditText(this);
        input.setText(defaultValue == null ? "" : defaultValue);
        new AlertDialog.Builder(this)
                .setTitle(dialogTitle(url))
                .setMessage(message)
                .setView(input)
                .setCancelable(false)
                .setPositiveButton(android.R.string.ok,
                        (dialog, which) -> result.confirm(input.getText().toString()))
                .setNegativeButton(android.R.string.cancel, (dialog, which) -> result.cancel())
                .show();
    }

    // ---------------------------------------------------------------------------------------------
    // Full-screen video
    // ---------------------------------------------------------------------------------------------

    @Override
    public void onFullscreenRequested(View view, WebChromeClient.CustomViewCallback callback) {
        if (view == null) {
            if (callback != null) {
                callback.onCustomViewHidden();
            }
            return;
        }
        if (fullscreenView != null) {
            // A second request while one is showing: refuse the new one, keep the old.
            if (callback != null) {
                callback.onCustomViewHidden();
            }
            return;
        }
        fullscreenView = view;
        fullscreenCallback = callback;
        if (fullscreenContainer == null) {
            fullscreenContainer = new FrameLayout(this);
            fullscreenContainer.setId(R.id.fullscreen_container);
            fullscreenContainer.setBackgroundColor(Color.BLACK);
        }
        fullscreenContainer.addView(view, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(fullscreenContainer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    @Override
    public void onFullscreenExitRequested() {
        exitFullscreen(true);
    }

    @Override
    public void onFullscreenOrientation(int requestedOrientation) {
        try {
            setRequestedOrientation(requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    ? ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    : requestedOrientation);
        } catch (Throwable ignored) {
            // Orientation is cosmetic; never let it fail a video.
        }
    }

    private void exitFullscreen(boolean notifyPage) {
        if (fullscreenContainer != null) {
            fullscreenContainer.removeAllViews();
            if (fullscreenContainer.getParent() instanceof ViewGroup) {
                ((ViewGroup) fullscreenContainer.getParent()).removeView(fullscreenContainer);
            }
        }
        fullscreenView = null;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WebChromeClient.CustomViewCallback callback = fullscreenCallback;
        fullscreenCallback = null;
        try {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        } catch (Throwable ignored) {
            // ignore
        }
        if (notifyPage && callback != null) {
            callback.onCustomViewHidden();
        }
    }

    // ---------------------------------------------------------------------------------------------
    // User messages
    // ---------------------------------------------------------------------------------------------

    @Override
    public void onMessage(String message) {
        if (message == null || message.isEmpty()) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        // Throttle repeats: a page can trigger the same refusal hundreds of times per second, and a
        // toast queue that long is worse than no message at all.
        if (message.equals(lastMessage) && now - lastMessageMs < MESSAGE_THROTTLE_MS) {
            return;
        }
        lastMessage = message;
        lastMessageMs = now;
        try {
            Toast.makeText(getApplicationContext(), message, Toast.LENGTH_SHORT).show();
        } catch (Throwable ignored) {
            // A toast can fail when the activity is finishing; the log line above already recorded it.
        }
    }

    /**
     * A host-based description of a destination for messages and the overlay: it never contains a query
     * string or fragment, because those carry OAuth codes and magic-link tokens.
     */
    static String describeDestination(String url, PolicyResult result) {
        String host = result == null ? "" : result.canonicalHost();
        if (host.isEmpty()) {
            host = PolicyMetrics.hostOf(url);
        }
        if (host.isEmpty()) {
            return "this link";
        }
        return host;
    }
}
