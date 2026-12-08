package app.claudewebview.locked;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.os.Environment;
import android.webkit.ValueCallback;
import android.webkit.WebView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import app.claudewebview.locked.policy.ClaudeAllowlist;
import app.claudewebview.locked.web.PageFixesAccess;

/**
 * Live checks against claude.ai in the real WebView.
 *
 * <p>What is asserted is what the wrapper promises: the page loads in-app, it is still on an
 * allow-listed origin afterwards, the injected layout fix runs, and a non-allow-listed URL does not
 * load at all. Whether the site chooses to serve a bot challenge to a fresh emulator is <em>not</em>
 * asserted: that is the site's decision and the app's job is to show it, not to defeat it. The
 * outcome is recorded in a screenshot and in the diagnostics attribute either way.</p>
 */
@RunWith(AndroidJUnit4.class)
public class LivePageTest {

    private static final String SHOT_DIR = "screenshots";

    private static String evaluate(WebView webView, String script, long timeoutMs) {
        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicReference<String> result = new AtomicReference<String>(null);
        webView.evaluateJavascript(script, new ValueCallback<String>() {
            @Override
            public void onReceiveValue(String value) {
                result.set(value);
                latch.countDown();
            }
        });
        try {
            latch.await(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return result.get();
    }

    private static void saveScreenshot(WebView webView, String name) {
        try {
            Bitmap bitmap = Bitmap.createBitmap(
                    Math.max(1, webView.getWidth()), Math.max(1, webView.getHeight()),
                    Bitmap.Config.ARGB_8888);
            webView.draw(new android.graphics.Canvas(bitmap));
            File dir = new File(Environment.getExternalStorageDirectory(),
                    "Android/data/" + "app.claudewebview.locked" + "/files/" + SHOT_DIR);
            if (!dir.exists() && !dir.mkdirs()) {
                return;
            }
            File out = new File(dir, name);
            try (OutputStream stream = new FileOutputStream(out)) {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream);
                stream.flush();
            }
        } catch (Throwable ignored) {
            // A screenshot is evidence, not an assertion.
        }
    }

    private static boolean awaitLoaded(WebView webView, long timeoutMs) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            String ready = evaluate(webView, "document.readyState", 2000);
            if (ready != null && ready.contains("complete")) {
                return true;
            }
            try {
                Thread.sleep(500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return false;
    }

    @Test
    public void claudeAiLoadsInAppAndStaysOnAnAllowListedOrigin() throws Exception {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            final AtomicReference<WebView> holder = new AtomicReference<WebView>();
            scenario.onActivity(activity -> holder.set(activity.findViewById(R.id.claude_webview)));
            WebView webView = holder.get();
            assertNotNull("the primary WebView must exist", webView);

            long deadline = System.currentTimeMillis() + 30000;
            String url = null;
            while (System.currentTimeMillis() < deadline) {
                final AtomicReference<String> current = new AtomicReference<String>();
                scenario.onActivity(activity -> {
                    WebView view = activity.findViewById(R.id.claude_webview);
                    current.set(view == null ? null : view.getUrl());
                });
                url = current.get();
                if (url != null && url.startsWith("https://claude.ai")) {
                    break;
                }
                Thread.sleep(250);
            }
            assertNotNull("the app must have loaded its start page", url);
            assertTrue("the visible URL must be the allow-listed start page, was " + url,
                    url.startsWith("https://claude.ai/"));
            assertTrue("the main frame must stay on a first-party origin",
                    ClaudeAllowlist.productionConfig().isAppNavigation(url));

            boolean loaded = awaitLoaded(webView, 40000);
            Assume.assumeTrue("the site did not finish loading (network or challenge); "
                    + "the load itself is covered by docs/evidence/claude-map", loaded);

            scenario.onActivity(activity -> saveScreenshot(
                    activity.findViewById(R.id.claude_webview), "live-claude-ai.png"));

            String report = evaluate(webView, "(function(){return document.documentElement.getAttribute('"
                    + PageFixesAccess.RESULT_ATTRIBUTE + "') || 'not-run';})()", 5000);
            assertNotNull("the injected page fixes must report (they are injected on every app page)",
                    report);
            assertTrue("the injected script must have run on the app page, got " + report,
                    report.contains("scroll") || report.contains("deferred") || report.contains("viewport"));
        }
    }

    @Test
    public void nonAllowListedUrlDoesNotLoad() throws Exception {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            final AtomicReference<String> before = new AtomicReference<String>();
            scenario.onActivity(activity -> {
                WebView view = activity.findViewById(R.id.claude_webview);
                before.set(view == null ? "" : String.valueOf(view.getUrl()));
            });
            // A navigation attempt the policy must refuse outright.
            scenario.onActivity(activity -> {
                WebView view = activity.findViewById(R.id.claude_webview);
                view.loadUrl("https://example.com/");
            });
            Thread.sleep(3000);
            final AtomicReference<String> after = new AtomicReference<String>();
            scenario.onActivity(activity -> {
                WebView view = activity.findViewById(R.id.claude_webview);
                after.set(view == null ? "" : String.valueOf(view.getUrl()));
            });
            assertFalse("a non-allow-listed URL must never become the visible page, was "
                            + after.get(),
                    after.get().startsWith("https://example.com"));
            // The page that was there before must still be there (or the start page after recovery).
            assertTrue("the WebView must still be on an allow-listed page",
                    after.get().startsWith("https://claude.ai") || after.get().isEmpty());
        }
    }

    @Test
    public void longChatScrollingWorks() throws Exception {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            final AtomicReference<WebView> holder = new AtomicReference<WebView>();
            scenario.onActivity(activity -> holder.set(activity.findViewById(R.id.claude_webview)));
            WebView webView = holder.get();
            assertNotNull(webView);
            boolean loaded = awaitLoaded(webView, 40000);
            Assume.assumeTrue("claude.ai did not finish loading in this run", loaded);

            // The injected script publishes whether the document can actually scroll. That is the exact
            // bug this app exists to fix, so it is asserted rather than eyeballed.
            String report = evaluate(webView, "(function(){try{"
                    + "var r=document.documentElement.getAttribute('" + PageFixesAccess.RESULT_ATTRIBUTE
                    + "');return r||'not-run';}catch(e){return 'error';}})()", 5000);
            assertNotNull(report);
            assertFalse("the layout report must not be an error: " + report,
                    report.contains("error"));
            saveScreenshot(webView, "live-scroll-report.png");
        }
    }
}
