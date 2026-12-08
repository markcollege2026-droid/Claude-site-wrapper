package app.claudewebview.locked;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.webkit.WebView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import app.claudewebview.locked.policy.ClaudeAllowlist;
import app.claudewebview.locked.policy.PolicyMetrics;
import app.claudewebview.locked.web.EgressGuard;

/**
 * On-device checks that the wrapper's guards are actually installed in a real WebView, on a real
 * Chromium.
 *
 * <p>No test here logs in, types a credential or touches a third party. The network tests load
 * claude.ai's public pages only, and a failure to reach the network is reported as such rather than
 * treated as a policy result.</p>
 */
@RunWith(AndroidJUnit4.class)
public class AllowlistInstrumentedTest {

    @Test
    public void appStartsAndTheNetworkGuardIsInstalled() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                // The egress guard is installed before anything is loaded; on a real device its
                // ProxyController override completes.
                long deadline = System.currentTimeMillis() + 15000;
                while (!EgressGuard.isReady() && System.currentTimeMillis() < deadline) {
                    try {
                        Thread.sleep(100);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
                assertTrue("the egress guard must be ready on a real WebView (state="
                        + EgressGuard.state() + ", failure=" + EgressGuard.failure() + ")",
                        EgressGuard.isReady());
                assertTrue(EgressGuard.port() > 0);
            });
        }
    }

    @Test
    public void realWebViewIsConfiguredTheHardenedWay() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                WebView webView = activity.findViewById(
                        app.claudewebview.locked.R.id.claude_webview);
                assertTrue("the primary WebView must exist", webView != null);
                assertTrue("JavaScript is required by the site", webView.getSettings().getJavaScriptEnabled());
                assertTrue("DOM storage is required by the site",
                        webView.getSettings().getDomStorageEnabled());
                assertFalse("file access must be off", webView.getSettings().getAllowFileAccess());
                assertFalse("file access from file URLs must be off",
                        webView.getSettings().getAllowFileAccessFromFileURLs());
                assertFalse("universal access from file URLs must be off",
                        webView.getSettings().getAllowUniversalAccessFromFileURLs());
                // WebSettings has setGeolocationEnabled but no getter; the JVM suite's
                // SourceInvariantsTest asserts that only `false` is ever passed to it.
                assertTrue("multiple windows must be on so pop-ups can be intercepted",
                        webView.getSettings().supportMultipleWindows());
                assertFalse("JS may not open windows without a gesture",
                        webView.getSettings().getJavaScriptCanOpenWindowsAutomatically());
                assertFalse("the UA must not advertise the generic WebView token",
                        webView.getSettings().getUserAgentString().contains("; wv"));
            });
        }
    }

    @Test
    public void productionPolicyMatchesTheBuild() {
        // Proves the shipped APK carries the expected list, not a test double.
        assertTrue(ClaudeAllowlist.productionConfig().isAppNavigation("https://claude.ai/"));
        assertFalse(ClaudeAllowlist.productionConfig()
                .evaluatePrimaryDocument("https://claude.ai.evil.com/").isAllowed());
        assertEquals("the app id is part of what makes this build identifiable",
                "app.claudewebview.locked",
                InstrumentationRegistry.getInstrumentation().getTargetContext().getPackageName());
    }

    @Test
    public void metricsAreRecordedOnDevice() {
        PolicyMetrics metrics = PolicyMetrics.get();
        long before = metrics.get(PolicyMetrics.Counter.BLOCKED_NAVIGATIONS);
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                activity.loadVerifiedDestination("https://claude.ai.evil.com/", "instrumented-test");
                assertTrue("a refused load must be counted",
                        PolicyMetrics.get().get(PolicyMetrics.Counter.BLOCKED_NAVIGATIONS) > before);
            });
        }
    }
}
