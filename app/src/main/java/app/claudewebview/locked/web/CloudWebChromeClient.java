package app.claudewebview.locked.web;

import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Message;
import android.util.Log;
import android.view.View;
import android.webkit.ConsoleMessage;
import android.webkit.GeolocationPermissions;
import android.webkit.JsPromptResult;
import android.webkit.JsResult;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebView;

import java.util.ArrayList;
import java.util.List;

import app.claudewebview.locked.BuildConfig;
import app.claudewebview.locked.policy.PolicyMetrics;

/**
 * Chrome-level guard: pop-ups, JavaScript dialogs, permission prompts, file pickers and full-screen
 * video.
 *
 * <p>Three rules drive every decision here:</p>
 * <ol>
 *   <li>Nothing may create a second <em>visible</em> surface that the app does not control. Ordinary
 *       {@code window.open()}/{@code target="_blank"} targets are loaded into the single primary
 *       WebView by a hidden window that is immediately destroyed. The one exception is a sign-in or
 *       connector consent page: the OAuth flow returns its result through {@code window.opener}, so
 *       that window has to survive - it is shown as an in-app window under the same policy instead.</li>
 *   <li>Nothing may hand work to another Android app from a web page: camera, microphone and
 *       geolocation prompts are refused; the file picker is served by this app's own picker so the
 *       page never launches an arbitrary {@code ACTION_GET_CONTENT} handler.</li>
 *   <li>Every refusal is counted, so the diagnostics report can explain a dead button.</li>
 * </ol>
 */
public class CloudWebChromeClient extends WebChromeClient {

    private static final String TAG = "ClaudeWebViewLocked";

    /** A page that opens more windows than this is refused outright (memory/DoS guard). */
    private static final int MAX_LIVE_POPUPS = 3;

    private final Context context;
    private final GuardHost host;
    private final List<WebView> livePopups = new ArrayList<WebView>();

    public CloudWebChromeClient(Context context, GuardHost host) {
        if (context == null || host == null) {
            throw new IllegalArgumentException("context and host are required");
        }
        this.context = context;
        this.host = host;
    }

    // ---------------------------------------------------------------------------------------------
    // Pop-ups
    // ---------------------------------------------------------------------------------------------

    @Override
    public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture,
                                  Message resultMsg) {
        PolicyMetrics metrics = host.metrics();
        if (isDialog) {
            // Dialog-style windows (share sheets etc.) are refused outright.
            metrics.increment(PolicyMetrics.Counter.BLOCKED_POPUPS);
            host.onPopupBlocked("dialog", null);
            host.onMessage("Pop-up blocked");
            return false;
        }
        if (resultMsg == null || !(resultMsg.obj instanceof WebView.WebViewTransport)) {
            metrics.increment(PolicyMetrics.Counter.BLOCKED_POPUPS);
            host.onPopupBlocked("no-transport", null);
            return false;
        }
        pruneDeadPopups();
        if (livePopups.size() >= MAX_LIVE_POPUPS) {
            metrics.increment(PolicyMetrics.Counter.BLOCKED_POPUPS);
            host.onPopupBlocked("too-many-windows", null);
            host.onMessage("Pop-up blocked (too many open windows)");
            return false;
        }

        final WebView.WebViewTransport transport = (WebView.WebViewTransport) resultMsg.obj;
        final WebView popup = new WebView(context);
        WebViewHardening.applyHardenedSettings(popup.getSettings());
        WebViewHardening.applyCookiePolicy(context, popup);
        synchronized (livePopups) {
            livePopups.add(popup);
        }
        popup.setWebViewClient(new PopupRouterClient(host, popup, new Runnable() {
            @Override
            public void run() {
                synchronized (livePopups) {
                    livePopups.remove(popup);
                }
                host.onPopupClosed(popup);
            }
        }));
        transport.setWebView(popup);
        // Handing the hidden WebView over lets Chromium tell us which URL the new window wanted; it is
        // never attached to a view hierarchy, so it can never be seen. A Message without a target
        // handler cannot be answered, which is Chromium's problem to survive, not a reason to crash.
        try {
            resultMsg.sendToTarget();
        } catch (RuntimeException e) {
            metrics.increment(PolicyMetrics.Counter.BLOCKED_POPUPS);
            metrics.recordBlock(app.claudewebview.locked.policy.BlockReason.CAPABILITY_DISABLED,
                    "", "window.open without a usable transport message");
            host.onPopupBlocked("unusable-transport", null);
            onCloseWindow(popup);
            return false;
        }
        return true;
    }

    @Override
    public void onCloseWindow(WebView window) {
        if (window == null) {
            return;
        }
        synchronized (livePopups) {
            livePopups.remove(window);
        }
        // The host tears down any in-app auth window that was showing this WebView (the provider's
        // page calls window.close() when the hand-off is done), then the WebView is destroyed.
        host.onPopupClosed(window);
        CloudWebViewClient.destroyQuietly(window);
    }

    /** Called from the activity's {@code onDestroy}. */
    public void destroyPopups() {
        List<WebView> copy;
        synchronized (livePopups) {
            copy = new ArrayList<WebView>(livePopups);
            livePopups.clear();
        }
        for (WebView popup : copy) {
            CloudWebViewClient.destroyQuietly(popup);
        }
    }

    private void pruneDeadPopups() {
        synchronized (livePopups) {
            for (int i = livePopups.size() - 1; i >= 0; i--) {
                if (livePopups.get(i) == null) {
                    livePopups.remove(i);
                }
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // JavaScript dialogs (kept working: they are in-app dialogs, not escapes)
    // ---------------------------------------------------------------------------------------------

    @Override
    public boolean onJsAlert(WebView view, String url, String message, JsResult result) {
        host.onJsAlert(url, message, result);
        return true;
    }

    @Override
    public boolean onJsConfirm(WebView view, String url, String message, JsResult result) {
        host.onJsConfirm(url, message, result);
        return true;
    }

    @Override
    public boolean onJsPrompt(WebView view, String url, String message, String defaultValue,
                              JsPromptResult result) {
        host.onJsPrompt(url, message, defaultValue, result);
        return true;
    }

    // ---------------------------------------------------------------------------------------------
    // Capabilities that would leave the app or add sensors
    // ---------------------------------------------------------------------------------------------

    @Override
    public void onGeolocationPermissionsShowPrompt(String origin,
                                                    GeolocationPermissions.Callback callback) {
        host.metrics().increment(PolicyMetrics.Counter.BLOCKED_GEOLOCATION);
        if (callback != null) {
            callback.invoke(origin, false, false);
        }
        host.onGeolocationDenied(origin);
    }

    @Override
    public void onPermissionRequest(PermissionRequest request) {
        host.metrics().increment(PolicyMetrics.Counter.BLOCKED_MEDIA_PERMISSIONS);
        if (request != null) {
            String origin = request.getOrigin() == null ? "" : request.getOrigin().toString();
            String[] resources = request.getResources();
            try {
                request.deny();
            } catch (Throwable t) {
                Log.w(TAG, "deny() failed", t);
            }
            host.onMediaPermissionDenied(origin, resources);
        }
    }

    /**
     * Handles {@code <input type="file">} for uploading files/attachments to the site.
     *
     * <p>The host opens its own scoped picker (a {@code content://} document picker) and returns the
     * user to the page once a selection is made. If the host cannot open a picker (finishing activity,
     * headless test) the callback is completed with {@code null} so the page's file input never hangs.</p>
     */
    @Override
    public boolean onShowFileChooser(WebView webView, ValueCallback<Uri[]> filePathCallback,
                                     FileChooserParams fileChooserParams) {
        boolean handled = false;
        if (filePathCallback != null) {
            try {
                handled = host.onFileChooserRequested(filePathCallback, fileChooserParams);
            } catch (Throwable t) {
                Log.w(TAG, "file chooser request failed", t);
            }
        }
        if (handled) {
            host.metrics().increment(PolicyMetrics.Counter.ALLOWED_FILE_CHOOSERS);
            return true;
        }
        host.metrics().increment(PolicyMetrics.Counter.BLOCKED_FILE_CHOOSERS);
        host.onFileChooserBlocked();
        if (filePathCallback != null) {
            try {
                filePathCallback.onReceiveValue(null);
            } catch (Throwable t) {
                Log.w(TAG, "file chooser callback failed", t);
            }
        }
        return true;
    }

    // ---------------------------------------------------------------------------------------------
    // Full-screen video (needed for streaming playback) - stays inside the app
    // ---------------------------------------------------------------------------------------------

    @Override
    public void onShowCustomView(View view, CustomViewCallback callback) {
        if (view == null) {
            if (callback != null) {
                callback.onCustomViewHidden();
            }
            return;
        }
        host.onFullscreenRequested(view, callback);
    }

    @Override
    public void onHideCustomView() {
        host.onFullscreenExitRequested();
    }

    /**
     * A page asked to lock the orientation (full-screen video). Honoured: it changes nothing about what
     * may be loaded, and a video stuck in the wrong orientation is a bug. The default implementation is
     * a no-op, which is why the reference's full-screen video rotated wrongly.
     */
    @Override
    public void onFullscreenOrientation(int requestedOrientation) {
        host.onFullscreenOrientation(requestedOrientation);
    }

    // ---------------------------------------------------------------------------------------------
    // Diagnostics
    // ---------------------------------------------------------------------------------------------

    @Override
    public boolean onConsoleMessage(ConsoleMessage consoleMessage) {
        if (BuildConfig.DEBUG && consoleMessage != null) {
            Log.d(TAG, "console: " + consoleMessage.message()
                    + " @" + consoleMessage.sourceId() + ":" + consoleMessage.lineNumber());
        }
        return true;
    }
}
