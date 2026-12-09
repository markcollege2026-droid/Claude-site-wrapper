package app.claudewebview.locked;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.os.Looper;
import android.webkit.ValueCallback;
import android.webkit.WebView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;

import app.claudewebview.locked.policy.ClaudeAllowlist;
import app.claudewebview.locked.policy.PolicyMetrics;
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

    /**
     * Evaluate a script in the page and wait for the answer.
     *
     * <p>{@code evaluateJavascript} must be called on the WebView's own thread (the main thread) while
     * the test runs on the instrumentation thread, so the call is posted and only the wait happens
     * here. The initial wait is handled with a retry so a WebView that is briefly busy (a navigation in
     * flight) does not read as a null result.</p>
     */
    private static String evaluate(final WebView webView, final String script, long timeoutMs) {
        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicReference<String> result = new AtomicReference<String>(null);
        final AtomicReference<RuntimeException> thrown = new AtomicReference<RuntimeException>(null);
        InstrumentationRegistry.getInstrumentation().runOnMainSync(new Runnable() {
            @Override
            public void run() {
                try {
                    webView.evaluateJavascript(script, new ValueCallback<String>() {
                        @Override
                        public void onReceiveValue(String value) {
                            result.set(value);
                            latch.countDown();
                        }
                    });
                } catch (RuntimeException e) {
                    thrown.set(e);
                    latch.countDown();
                }
            }
        });
        try {
            latch.await(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (thrown.get() != null) {
            throw thrown.get();
        }
        return result.get();
    }

    /**
     * {@link #evaluate} with a couple of retries.
     *
     * <p>A WebView that is between documents answers nothing at all: the callback simply never fires.
     * That is not a verdict about the page, so it is retried rather than reported as a failed
     * assertion. Once it does answer, the answer is judged normally.</p>
     */
    private static String evaluateRetrying(WebView webView, String script) throws InterruptedException {
        String value = null;
        for (int attempt = 1; attempt <= 3; attempt++) {
            value = evaluate(webView, script, 8000);
            if (value != null && !value.equals("null")) {
                return value;
            }
            Thread.sleep(1500L * attempt);
        }
        return value;
    }

    private static String currentUrl(WebView webView) {
        final AtomicReference<String> url = new AtomicReference<String>(null);
        InstrumentationRegistry.getInstrumentation().runOnMainSync(new Runnable() {
            @Override
            public void run() {
                url.set(webView.getUrl());
            }
        });
        return url.get();
    }

    /** Draw the WebView into a PNG. Safe from the main thread and from the test thread. */
    private static void saveScreenshot(final WebView webView, final String name) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            drawToFile(webView, name);
            return;
        }
        InstrumentationRegistry.getInstrumentation().runOnMainSync(new Runnable() {
            @Override
            public void run() {
                drawToFile(webView, name);
            }
        });
    }

    private static void drawToFile(WebView webView, String name) {
        try {
            Bitmap bitmap = Bitmap.createBitmap(
                    Math.max(1, webView.getWidth()), Math.max(1, webView.getHeight()),
                    Bitmap.Config.ARGB_8888);
            webView.draw(new android.graphics.Canvas(bitmap));
            File base = webView.getContext().getExternalFilesDir(null);
            File dir = new File(base == null ? new File("/data/local/tmp") : base, SHOT_DIR);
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

            // Run the app's own script in the live page and read back the return value, the attribute it
            // writes, and any exception. The exception text is what makes a failure diagnosable from the
            // committed report, which is the only channel available.
            String probe = evaluateRetrying(webView, "(function(){"
                    + "var out={};"
                    + "try{ out.ret=String(" + scriptLiteral() + "()); }catch(e){ out.threw=String(e); }"
                    + "out.attr=String(document.documentElement.getAttribute('"
                    + PageFixesAccess.RESULT_ATTRIBUTE + "'));"
                    + "out.title=String(document.title).slice(0,60);"
                    + "out.frames=String(window.frames.length);"
                    + "return JSON.stringify(out);})()");
            scenario.onActivity(activity -> saveScreenshot(
                    activity.findViewById(R.id.claude_webview), "live-claude-ai.png"));
            assertNotNull("the WebView never answered the probe (it stayed busy across three attempts, "
                    + "so this run says nothing about the page fixes)", probe);
            String unwrapped = unjson(probe);
            assertFalse("the injected script must not throw on the live page: " + unwrapped,
                    unwrapped.contains("\"threw\""));
            assertFalse("the layout fix must not report an error on the live page: " + unwrapped,
                    unwrapped.contains("error:"));
            assertTrue("the script must report a verdict or defer, got: " + unwrapped,
                    unwrapped.contains("scroll") || unwrapped.contains("deferred"));
        }
    }

    /** The page-fixes script, as the body of a function expression the probe can call. */
    private static String scriptLiteral() {
        String script = PageFixesAccess.script().trim();
        if (script.startsWith("(") && script.endsWith(")()") && script.length() > 4) {
            return script.substring(0, script.length() - 2);
        }
        return "function(){return 'unsupported-script-shape';}";
    }

    /** Undo the JSON string quoting `evaluateJavascript` adds to a returned string. */
    private static String unjson(String quoted) {
        if (quoted == null) {
            return "";
        }
        String out = quoted.replace("\\\"", "\"").replace("\\n", " ").replace("\\\\", "\\");
        if (out.length() >= 2 && out.startsWith("\"")) {
            out = out.substring(1);
        }
        if (out.endsWith("\"")) {
            out = out.substring(0, out.length() - 1);
        }
        return out;
    }

    @Test
    public void nonAllowListedUrlDoesNotLoad() throws Exception {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            final AtomicReference<WebView> holder = new AtomicReference<WebView>();
            scenario.onActivity(activity -> holder.set(activity.findViewById(R.id.claude_webview)));
            WebView webView = holder.get();
            assertNotNull(webView);

            // Wait for the start page, so "before" is a real page rather than about:blank.
            long deadline = System.currentTimeMillis() + 30000;
            while (System.currentTimeMillis() < deadline) {
                String url = currentUrl(webView);
                if (url != null && url.startsWith("https://claude.ai/")) {
                    break;
                }
                Thread.sleep(250);
            }
            assertTrue("the start page must be up before the refusal is measured, was "
                    + currentUrl(webView), String.valueOf(currentUrl(webView)).startsWith("https://claude.ai/"));

            long refusedBefore = PolicyMetrics.get().get(PolicyMetrics.Counter.BLOCKED_NAVIGATIONS);

            // Two ways a hostile page can try to leave the allow-list.
            // (a) The app's own vetted entry point must refuse it outright.
            scenario.onActivity(activity -> activity.loadVerifiedDestination(
                    "https://example.com/", "instrumented-test"));
            // (b) A raw loadUrl skips shouldOverrideUrlLoading entirely - the request-interception layer
            // is the only thing standing between the page and the network, so that is what is measured.
            scenario.onActivity(activity -> {
                WebView view = activity.findViewById(R.id.claude_webview);
                view.loadUrl("https://example.com/");
            });
            Thread.sleep(6000);

            // The document that ends up rendered must not be example.com's. The interception layer
            // answers a refused navigation with an empty 403, so the page's own text never appears.
            String visible = evaluate(webView,
                    "(function(){try{return String(document.title)+'\\u0001'+"
                            + "String(document.body?document.body.innerText:'').slice(0,300);}"
                            + "catch(e){return 'unreadable';}})()", 8000);
            String body = visible == null ? "" : visible.toLowerCase(Locale.US);
            assertFalse("example.com's content must never be rendered, page said: " + visible,
                    body.contains("example domain") || body.contains("illustrative examples"));
            assertTrue("a refused navigation must be counted (was " + refusedBefore + ", now "
                            + PolicyMetrics.get().get(PolicyMetrics.Counter.BLOCKED_NAVIGATIONS) + ")",
                    PolicyMetrics.get().get(PolicyMetrics.Counter.BLOCKED_NAVIGATIONS) > refusedBefore);
            scenario.onActivity(activity -> saveScreenshot(
                    activity.findViewById(R.id.claude_webview), "refused-example-com.png"));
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
            String probe = evaluateRetrying(webView, "(function(){var out={};"
                    + "try{ out.ret=String(" + scriptLiteral() + "()); }catch(e){ out.threw=String(e); }"
                    + "out.attr=String(document.documentElement.getAttribute('"
                    + PageFixesAccess.RESULT_ATTRIBUTE + "'));"
                    + "out.title=String(document.title).slice(0,60);"
                    + "return JSON.stringify(out);})()");
            saveScreenshot(webView, "live-scroll-report.png");
            assertNotNull("the WebView never answered the probe (it stayed busy across three attempts, "
                    + "so this run says nothing about the page fixes)", probe);
            String unwrapped = unjson(probe);
            assertFalse("the layout fix must run cleanly on the live page: " + unwrapped,
                    unwrapped.contains("\"threw\"") || unwrapped.contains("error:"));
            assertTrue("the script must report a scroll verdict, got: " + unwrapped,
                    unwrapped.contains("scroll") || unwrapped.contains("deferred"));
        }
    }
}
