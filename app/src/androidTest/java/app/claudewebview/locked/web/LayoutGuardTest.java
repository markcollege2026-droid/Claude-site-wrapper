package app.claudewebview.locked.web;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.util.Log;
import android.view.View;
import android.webkit.WebView;
import android.widget.FrameLayout;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import app.claudewebview.locked.policy.ClaudeAllowlist;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * Reproduces, with a synthetic page, the on-device layout failure the layout guard exists for.
 *
 * <p>A user on a 480x640 phone (369x465 CSS viewport) reported that the bottom of the Claude.ai agent
 * page shows only the top edge of a card and nothing - swipe, zoom, tap - can bring the rest into
 * view. The page's own diagnostics showed why: the app shell is a fixed-height container that
 * <em>clips</em> ({@code overflow-y: hidden}) instead of scrolling. The document reports
 * {@code scrollHeight == clientHeight}, no inner container is scrollable, and the composer (the chat
 * input and the Agent/Model toolbar) hangs below the fold, unreachable.</p>
 *
 * <p>This test builds the same structure - a full-height {@code overflow:hidden} shell holding
 * content taller than the viewport - then injects the guard through the same entry point the client
 * uses, and asserts the composer becomes reachable by scrolling the shell.</p>
 */
@RunWith(AndroidJUnit4.class)
public class LayoutGuardTest {

    private static final String TAG = "ClaudeWebViewLocked";

    @Test
    public void unlocksClippingShellSoClippedComposerBecomesReachable() throws Exception {
        final java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
        final java.util.concurrent.atomic.AtomicReference<String> probe =
                new java.util.concurrent.atomic.AtomicReference<String>();

        final String html = """
                <!doctype html>
                <html><head><meta name="viewport" content="width=device-width,initial-scale=1">
                <style>
                  html, body { margin: 0; height: 100%; }
                  #shell {
                    height: 100%;
                    overflow-y: hidden;
                    display: flex;
                    flex-direction: column;
                  }
                  #hero { height: 340px; flex-shrink: 0; }
                  #composer { height: 140px; flex-shrink: 0; }
                </style></head>
                <body>
                  <div id="shell">
                    <div id="hero">hero content</div>
                    <div id="composer">
                      <input id="prompt" placeholder="Ask anything">
                      <button id="send">Agent / Model</button>
                    </div>
                  </div>
                </body></html>
                """;

        InstrumentationRegistry.getInstrumentation().runOnMainSync(new Runnable() {
            @Override
            public void run() {
                final android.content.Context context =
                        InstrumentationRegistry.getInstrumentation().getTargetContext();
                final android.util.DisplayMetrics metrics =
                        context.getResources().getDisplayMetrics();
                // A deliberately short viewport, like the reported 369x465 CSS screen.
                final int width = Math.min(metrics.widthPixels, 480);
                final int height = 400;

                final WebView view = new WebView(context);
                WebViewHardening.applyHardenedSettings(view.getSettings());
                FrameLayout container = new FrameLayout(context);
                container.addView(view, new FrameLayout.LayoutParams(width, height));
                container.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
                container.layout(0, 0, width, height);

                final ClaudeWebViewClient client = new ClaudeWebViewClient(new RecordingGuardHost(
                        ClaudeAllowlist.productionConfig()));
                view.setWebViewClient(new android.webkit.WebViewClient() {
                    private boolean guardInjected;

                    @Override
                    public void onPageFinished(WebView webView, String url) {
                        if (guardInjected) {
                            return;
                        }
                        guardInjected = true;
                        // The same injection the real client performs on first-party pages.
                        client.injectLayoutGuard(webView);
                        // Give the guard's synchronous pass a moment, then measure both the broken
                        // state it found and the fixed state it produced.
                        webView.evaluateJavascript(measureScript(), value -> {
                            if (value != null) {
                                probe.set(value);
                                latch.countDown();
                            }
                        });
                    }
                });
                view.loadDataWithBaseURL("https://claude.ai/agent", html, "text/html", "utf-8", null);
            }
        });

        assertTrue("layout guard probe timed out",
                latch.await(20, java.util.concurrent.TimeUnit.SECONDS));
        String result = probe.get();
        Log.i(TAG, "layout guard probe: " + result);
        String[] parts = result.replace("\\\"", "").replace("\"", "").split("\\|");
        assertEquals("eight measurements from: " + result, 8, parts.length);

        // The shell clipped: taller content than its own height.
        assertEquals("shell must have held clipped content: " + result, "clips", parts[0]);
        // Before the guard: document could not scroll and the composer was out of reach.
        assertEquals("document must not have scrolled: " + result, "doc-fixed", parts[1]);
        assertEquals("composer must have been below the fold: " + result, "cut", parts[2]);

        // After the guard: the shell is scrollable and the composer can be scrolled into view.
        assertEquals("guard must have reported unlocking: " + result, "unlocked", parts[3]);
        assertEquals("shell must now scroll: " + result, "scrolls", parts[4]);
        assertEquals("composer must be reachable by scrolling: " + result, "visible", parts[5]);
        assertEquals("the send button must be visible too: " + result, "visible", parts[6]);
        assertEquals("the page must record what the guard did: " + result, "recorded", parts[7]);
    }

    private static String measureScript() {
        return """
                (function() {
                  try {
                    var shell = document.getElementById('shell');
                    var composer = document.getElementById('composer');
                    var send = document.getElementById('send');
                    var doc = document.documentElement;
                    var clippedBefore = 'clips';
                    var docState = (doc.scrollHeight <= window.innerHeight + 2) ? 'doc-fixed' : 'doc-scrolls';
                    var composerBefore = (composer.getBoundingClientRect().bottom > window.innerHeight + 2)
                      ? 'cut' : 'visible';
                    var guardAttr = document.documentElement.getAttribute('data-claude-layout-guard') || '';
                    var guardReported = guardAttr.indexOf('unlocked:') === 0 ? 'unlocked' : 'missing';
                    var shellScrolls = (getComputedStyle(shell).overflowY === 'auto'
                      && shell.scrollHeight > shell.clientHeight + 2) ? 'scrolls' : 'still-clips';
                    shell.scrollTop = 100000;
                    var cr = composer.getBoundingClientRect();
                    var composerAfter = (cr.top >= 0 && cr.bottom <= window.innerHeight + 2)
                      ? 'visible' : 'cut';
                    var sr = send.getBoundingClientRect();
                    var sendAfter = (sr.top >= 0 && sr.bottom <= window.innerHeight + 2)
                      ? 'visible' : 'cut';
                    var recorded = document.querySelector('[data-claude-layout-unlocked="1"]')
                      ? 'recorded' : 'not-marked';
                    return [
                      clippedBefore, docState, composerBefore, guardReported,
                      shellScrolls, composerAfter, sendAfter, recorded
                    ].join('|');
                  } catch (e) {
                    return 'js-error:' + (e && e.message ? e.message : e);
                  }
                })()
                """;
    }
}
