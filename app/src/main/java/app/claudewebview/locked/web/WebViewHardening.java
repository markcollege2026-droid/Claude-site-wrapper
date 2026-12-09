package app.claudewebview.locked.web;

import android.content.Context;
import android.os.Build;
import android.util.Log;
import android.webkit.CookieManager;
import android.webkit.ServiceWorkerClient;
import android.webkit.ServiceWorkerController;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;

import app.claudewebview.locked.policy.BlockReason;
import app.claudewebview.locked.policy.PolicyConfig;
import app.claudewebview.locked.policy.PolicyMetrics;
import app.claudewebview.locked.policy.PolicyResult;

/**
 * WebView configuration: the settings claude.ai needs, and the switches that keep the wrapper a
 * wrapper.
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
     * Enable what the real site needs and nothing else.
     *
     * <p>Kept <b>on</b>: JavaScript, DOM storage, images, network loads, zoom, wide-viewport layout,
     * cookies (including third-party cookies, which the Cloudflare challenge and the identity
     * provider's frames both rely on), autoplay of muted-capable media so streamed previews work, and
     * multiple-window support (which is what lets us <em>intercept</em> pop-ups instead of losing
     * them).</p>
     *
     * <p>Kept <b>off</b>: file access, file access from file URLs, universal access from file URLs,
     * mixed content, geolocation, form/password saving, and any JavaScript bridge. Muted autoplay is
     * allowed because the site's media is muted by default; audible autoplay is not.</p>
     */
    public static void applyHardenedSettings(WebSettings settings) {
        if (settings == null) {
            return;
        }

        // --- required for the site to work at all -------------------------------------------------
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setLoadsImagesAutomatically(true);
        settings.setBlockNetworkImage(false);
        settings.setBlockNetworkLoads(false);
        settings.setSupportZoom(true);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setDefaultTextEncodingName("utf-8");
        // Muted media may start without a tap (the site's own previews rely on it); anything audible
        // still needs a user gesture, which the platform enforces for muted=false playback.
        settings.setMediaPlaybackRequiresUserGesture(false);
        // window.open()/target="_blank" must reach onCreateWindow so the wrapper can decide.
        settings.setSupportMultipleWindows(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        // The app has no business reading the device's file system. Uploads go through the system
        // document picker, which hands the page a content:// URI that is read on the page's behalf.
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(true);
        settings.setAllowFileAccessFromFileURLs(false);
        settings.setAllowUniversalAccessFromFileURLs(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setGeolocationEnabled(false);
        settings.setSaveFormData(false);
        settings.setDatabaseEnabled(false);
        // Never remember credentials in the WebView's own password store.
        try {
            settings.setSavePassword(false);
        } catch (Throwable ignored) {
            // Removed on newer API levels; nothing to disable there.
        }

        // Safe Browsing still works without the full-screen interstitial blocking the app's own
        // navigation handling: a hit is sent back to safety by the client (see CloudWebViewClient).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            settings.setSafeBrowsingEnabled(true);
        }

        settings.setSupportMultipleWindows(true);

        // Present as the platform Chrome build rather than as a generic "wv" WebView. Bot protection
        // and identity providers refuse the "wv" token outright; removing only that token keeps the
        // real, honest UA version information intact. Nothing else about the UA is changed, and no
        // "pretend to be a desktop browser" trick is applied: a site that decides not to serve an
        // embedded browser is entitled to that decision and the app fails closed (see docs/blockers.md).
        String userAgent = settings.getUserAgentString();
        if (userAgent != null && userAgent.contains("; wv")) {
            settings.setUserAgentString(userAgent.replace("; wv", ""));
        }
    }

    /** Cookies must work (login/session) - including third-party cookies for the challenge frames. */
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
     * Create a WebView with the guard clients attached. The clients are passed in (rather than
     * constructed here) so the activity holds the only reference to them.
     */
    public static WebView createGuardedWebView(Context context,
                                               android.webkit.WebViewClient client,
                                               android.webkit.WebChromeClient chromeClient,
                                               GuardHost host) {
        WebView webView = new WebView(context);
        applyHardenedSettings(webView.getSettings());
        applyCookiePolicy(context, webView);
        webView.setWebViewClient(client);
        webView.setWebChromeClient(chromeClient);
        webView.setBackgroundColor(android.graphics.Color.BLACK);
        webView.setDownloadListener(new GuardedDownloadListener(host));
        // There is deliberately no Java-to-JavaScript bridge anywhere in this project: a bridge is the
        // classic WebView remote-code-execution path and this wrapper needs none. SourceInvariantsTest
        // fails the build if one is ever added.
        return webView;
    }

    /**
     * Service workers make requests outside the page's document context. Installing the same policy on
     * that transport means a service worker cannot become a way to reach a blocked host.
     * Idempotent; safe to call from {@code onCreate}.
     */
    public static void installServiceWorkerGuard(final PolicyConfig policy, final PolicyMetrics metrics) {
        if (policy == null || metrics == null) {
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
                        metrics.recordBlock(BlockReason.NULL_URL, "", null);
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
     * Polices downloads: {@code https://}, {@code data:} and {@code blob:} URLs that pass the policy
     * are saved inside the app; anything else is refused and recorded. Package-private so an
     * instrumented test can drive it directly.
     */
    static final class GuardedDownloadListener implements android.webkit.DownloadListener {

        private final GuardHost host;

        GuardedDownloadListener(GuardHost host) {
            this.host = host;
        }

        @Override
        public void onDownloadStart(String url, String userAgent, String contentDisposition,
                                    String mimeType, long contentLength) {
            PolicyResult result = host.policy().evaluateRequest(url);
            if (!result.isAllowed() || !isDownloadableScheme(url)) {
                BlockReason reason = result.isAllowed() ? BlockReason.UNSUPPORTED_SCHEME : result.reason();
                host.metrics().increment(PolicyMetrics.Counter.BLOCKED_DOWNLOADS);
                host.metrics().recordBlock(reason, result.canonicalHost(), url);
                host.onDownloadBlocked(url, mimeType);
                return;
            }
            host.metrics().increment(PolicyMetrics.Counter.ALLOWED_DOWNLOADS);
            host.onDownloadRequested(url, userAgent, contentDisposition, mimeType, contentLength);
        }

        static boolean isDownloadableScheme(String url) {
            if (url == null) {
                return false;
            }
            String trimmed = url.trim().toLowerCase(java.util.Locale.ROOT);
            return trimmed.startsWith("https://")
                    || trimmed.startsWith("data:")
                    || trimmed.startsWith("blob:");
        }
    }
}
