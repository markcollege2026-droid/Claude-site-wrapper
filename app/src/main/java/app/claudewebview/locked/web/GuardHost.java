package app.claudewebview.locked.web;

import android.net.Uri;
import android.view.View;
import android.webkit.JsPromptResult;
import android.webkit.JsResult;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebView;

import app.claudewebview.locked.policy.PolicyConfig;
import app.claudewebview.locked.policy.PolicyMetrics;
import app.claudewebview.locked.policy.PolicyResult;

/**
 * Everything the guard clients need from the activity, expressed as an interface so the clients can be
 * driven by an instrumented test without an activity, and so the activity stays the only place that
 * touches the UI.
 */
public interface GuardHost {

    /** Active policy. */
    PolicyConfig policy();

    /** Metrics sink. */
    PolicyMetrics metrics();

    /** True when {@code view} is the one and only visible primary WebView. */
    boolean isPrimaryWebView(WebView view);

    /**
     * Load a URL that has already been verified into the single primary WebView. Implementations must
     * re-verify, and this must be the only place in the app that calls {@code WebView.loadUrl}.
     */
    void loadVerifiedDestination(String url, String source);

    /** A navigation was refused before it started. The previous page is still on screen. */
    void onNavigationBlocked(String url, PolicyResult result);

    /** A main-frame <em>request</em> was refused at the network layer: the page itself could not load. */
    void onPageLoadBlocked(String url, PolicyResult result);

    /** The main frame failed for a non-policy reason (no network, TLS, DNS, ...). */
    void onLoadError(String url, String description);

    /** The primary WebView finished loading a page that passed verification. */
    void onPageFinished(String url);

    /** A TLS error was refused (the app never proceeds through a certificate error). */
    void onSslErrorBlocked(String url);

    /** The WebView ended up somewhere it must not be; the host must reset it. */
    void onRecoveryRequired(String reason, String offendingUrl);

    /**
     * The renderer behind {@code view} is gone (crashed, or reclaimed by the system). The WebView
     * object is dead from this moment: the platform requires it to be removed and destroyed, and a
     * {@code loadUrl} on it would only show a blank view. The host must <em>replace</em> the primary
     * WebView (and start it on the verified start page) or <em>close</em> the auth window it belonged
     * to. Never load anything into {@code view}.
     */
    void onRenderProcessGone(WebView view, boolean crashed);

    /** A popup/window.open target passed the policy and was re-routed into the single WebView. */
    void onPopupRouted(String url);

    /** A popup/window.open target was refused before any window could be shown. */
    void onPopupBlocked(String url, PolicyResult result);

    /** A popup window was torn down. */
    void onPopupClosed(WebView popup);

    /**
     * A pop-up turned out to be a sign-in/consent step and must be shown as a real window <em>inside
     * this app</em>, still driven by Chromium - the OAuth flow returns its result to the page that
     * opened the window through {@code window.opener}/postMessage, which only works if that window
     * survives. It is never handed to a system browser and is policed by the same policy.
     *
     * @param popup the WebView Chromium created for the window; the host attaches it and destroys it
     *              when the window closes
     * @param url   the verified auth URL the window is about to load
     */
    void onAuthWindowRequested(WebView popup, String url);

    /** An auth window closed (by the page or by the user). */
    void onAuthWindowClosed(String reason);

    /** The auth window navigated to another allowed URL of the hand-off. Informational. */
    void onAuthWindowNavigated(String url);

    /** A download passed the policy and was handed to the host to execute inside the app. */
    void onDownloadRequested(String url, String userAgent, String contentDisposition,
                             String mimeType, long contentLength);

    /** A download was refused because its URL failed policy verification. */
    void onDownloadBlocked(String url, String mimeType);

    /**
     * The page asked to open a file picker for an upload.
     *
     * @return true when the host accepted ownership of {@code filePathCallback} and started the
     *         picker; false when the caller must complete {@code filePathCallback} with {@code null}.
     */
    boolean onFileChooserRequested(ValueCallback<Uri[]> filePathCallback,
                                   WebChromeClient.FileChooserParams fileChooserParams);

    /** A file picker request could not be handled and was refused. */
    void onFileChooserBlocked();

    /** Camera/microphone request refused. */
    void onMediaPermissionDenied(String origin, String[] resources);

    /** Geolocation request refused. */
    void onGeolocationDenied(String origin);

    void onJsAlert(String url, String message, JsResult result);

    void onJsConfirm(String url, String message, JsResult result);

    void onJsPrompt(String url, String message, String defaultValue, JsPromptResult result);

    void onFullscreenRequested(View view, WebChromeClient.CustomViewCallback callback);

    void onFullscreenExitRequested();

    /**
     * The page asked for control of the screen orientation (fullscreen video). Always honoured: it
     * changes nothing about what may be loaded, and a video stuck in the wrong orientation is a bug.
     */
    void onFullscreenOrientation(int requestedOrientation);

    /** Transient, in-app message for the user. */
    void onMessage(String message);
}
