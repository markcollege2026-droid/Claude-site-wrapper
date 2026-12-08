package app.claudewebview.locked.web;

import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.util.Log;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.ServiceWorkerClient;
import android.webkit.ServiceWorkerController;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;

import java.util.Locale;

import app.claudewebview.locked.policy.PolicyConfig;
import app.claudewebview.locked.policy.PolicyMetrics;
import app.claudewebview.locked.policy.PolicyResult;

/**
 * WebView configuration: the settings that keep claude.ai working, and the switches that keep the
 * wrapper a wrapper.
 *
 * <p>Everything that is <em>disabled</em> here is disabled because it either reaches the local file
 * system, bridges JavaScript into the app, or hands control to another application.</p>
 */
public final class WebViewHardening {

    private static final String TAG = "ClaudeWebViewLocked";
    private static final Object SERVICE_WORKER_LOCK = new Object();

    private static boolean serviceWorkerGuardInstalled;

    private WebViewHardening() {
        // no instances
    }

    /**
     * Enable everything the real site needs and nothing else.
     *
     * <p>Kept <b>on</b>: JavaScript, DOM storage, database storage, images, network loads, zoom,
     * wide-viewport/overview layout, cookies (including third-party cookies for the authentication
     * service), autoplay of muted-capable media so streamed video previews work, and multiple-window
     * support (which is what lets us <em>intercept</em> pop-ups instead of losing them).</p>
     */
    public static void applyHardenedSettings(WebSettings settings) {
        if (settings == null) {
            return;
        }

        // --- required for the site to work at all -------------------------------------------------
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setLoadsImagesAutomatically(true);
        settings.setBlockNetworkImage(false);
        settings.setBlockNetworkLoads(false);
        settings.setSupportZoom(true);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setDefaultTextEncodingName("utf-8");
        // Streamed/generated media should be able to start without an extra tap.
        settings.setMediaPlaybackRequiresUserGesture(false);
        // window.open()/target="_blank" must reach onCreateWindow so the wrapper can decide. Automatic
        // (non user-gesture) pop-ups are still suppressed by Chromium itself.
        settings.setSupportMultipleWindows(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setAllowFileAccess(false);
        // Content URI access is enabled so the WebView can read files explicitly chosen by the user
        // through the system document picker for uploads; direct file:// access remains off.
        settings.setAllowContentAccess(true);

        // --- local-file and mixed-content lockdown ------------------------------------------------
        settings.setAllowFileAccessFromFileURLs(false);
        settings.setAllowUniversalAccessFromFileURLs(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setGeolocationEnabled(false);
        settings.setSaveFormData(false);
        
        // Never remember credentials in the WebView's own password store.
        try {
            settings.setSavePassword(false);
        } catch (Throwable ignored) {
            // deprecated / removed on some API levels
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            settings.setSafeBrowsingEnabled(true);
        }

        // Present as the platform Chrome build rather than as a generic "wv" WebView. Some sites
        // (including bot-protection and login pages) refuse the "wv" token outright; removing only that
        // token keeps the real, honest UA version information intact.
        String userAgent = settings.getUserAgentString();
        if (userAgent != null && userAgent.contains("; wv")) {
            settings.setUserAgentString(userAgent.replace("; wv", ""));
        }
    }

    /** Cookies must work (login/session) - including third-party cookies for the auth service. */
    public static void applyCookiePolicy(Context context, WebView webView) {
        try {
            CookieManager cookieManager = CookieManager.getInstance();
            cookieManager.setAcceptCookie(true);
            if (webView != null) {
                cookieManager.setAcceptThirdPartyCookies(webView, true);
            }
        } catch (Throwable t) {
            Log.w(TAG, "cookie policy failed", t);
        }
    }

    /**
     * Create the single visible WebView with the guard clients attached.
     *
     * <p>The clients are passed in (rather than constructing them here) so that the activity holds the
     * only reference to them and no hidden WebView getter is needed.</p>
     */
    public static WebView createPrimaryWebView(Context context, android.webkit.WebViewClient client,
                                               android.webkit.WebChromeClient chromeClient, GuardHost host) {
        WebView webView = new WebView(context);
        applyHardenedSettings(webView.getSettings());
        applyCookiePolicy(context, webView);
        webView.setWebViewClient(client);
        webView.setWebChromeClient(chromeClient);
        webView.setBackgroundColor(android.graphics.Color.BLACK);
        webView.setDownloadListener(new BlockingDownloadListener(host));
        // There is deliberately no Java-to-JavaScript bridge anywhere in this project: a bridge is the
        // classic WebView remote-code-execution path, and this wrapper needs none (SourceInvariantsTest
        // fails the build if one is ever added).
        return webView;
    }

    /**
     * Service workers make network requests outside the page's own document context. This installs the
     * same policy on that transport so a service worker cannot become a way to reach a blocked host.
     * Idempotent; safe to call from {@code onCreate}.
     */
    public static void installServiceWorkerGuard(final PolicyConfig policy, final PolicyMetrics metrics) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            return;
        }
        synchronized (SERVICE_WORKER_LOCK) {
            if (serviceWorkerGuardInstalled) {
                return;
            }
            serviceWorkerGuardInstalled = true;
        }
        try {
            ServiceWorkerController.getInstance().setServiceWorkerClient(new ServiceWorkerClient() {
                @Override
                public WebResourceResponse shouldInterceptRequest(WebResourceRequest request) {
                    if (request == null || request.getUrl() == null) {
                        metrics.increment(PolicyMetrics.Counter.BLOCKED_REQUESTS);
                        metrics.recordBlock(app.claudewebview.locked.policy.BlockReason.NULL_URL, "", null);
                        return BlockedResponses.create(null);
                    }
                    String url = request.getUrl().toString();
                    PolicyResult result = policy.evaluateRequest(url);
                    if (result.isAllowed()) {
                        return null;
                    }
                    metrics.increment(PolicyMetrics.Counter.BLOCKED_REQUESTS);
                    metrics.recordBlock(result.reason(), result.canonicalHost(), url);
                    return BlockedResponses.create(result);
                }
            });
        } catch (Throwable t) {
            Log.w(TAG, "service worker guard could not be installed", t);
        }
    }

    /**
     * Polices downloads: valid {@code https://}, {@code data:} and {@code blob:} downloads are handed
     * to the host to be saved in-app without opening a browser; unsafe schemes or invalid URLs are
     * refused and recorded. Package-private so an instrumented test can drive it directly.
     */
    static final class BlockingDownloadListener implements DownloadListener {

        private final GuardHost host;

        BlockingDownloadListener(GuardHost host) {
            this.host = host;
        }

        @Override
        public void onDownloadStart(String url, String userAgent, String contentDisposition,
                                    String mimeType, long contentLength) {
            PolicyResult result = host.policy().evaluateRequest(url);
            if (!result.isAllowed() || !isDownloadableScheme(url)) {
                String hostName = result.canonicalHost();
                if (hostName.isEmpty() && url != null) {
                    try {
                        Uri uri = Uri.parse(url);
                        hostName = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
                    } catch (Throwable ignored) {
                        // reporting only
                    }
                }
                app.claudewebview.locked.policy.BlockReason reason = result.isAllowed()
                        ? app.claudewebview.locked.policy.BlockReason.UNSUPPORTED_SCHEME
                        : result.reason();
                host.metrics().increment(PolicyMetrics.Counter.BLOCKED_DOWNLOADS);
                host.metrics().recordBlock(reason, hostName, url);
                host.onDownloadBlocked(url, mimeType);
                return;
            }
            host.metrics().increment(PolicyMetrics.Counter.ALLOWED_DOWNLOADS);
            host.onDownloadRequested(url, userAgent, contentDisposition, mimeType, contentLength);
        }

        private static boolean isDownloadableScheme(String url) {
            if (url == null) {
                return false;
            }
            String trimmed = url.trim().toLowerCase(Locale.ROOT);
            return trimmed.startsWith("https://")
                    || trimmed.startsWith("data:")
                    || trimmed.startsWith("blob:");
        }
    }
}
