package app.claudewebview.locked.policy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The diagnostics report must be useful and must never carry a secret. */
public class PolicyMetricsTest {

    @Test
    public void countersStartAtZeroAndIncrement() {
        PolicyMetrics metrics = PolicyMetrics.create();
        assertEquals(0L, metrics.get(PolicyMetrics.Counter.BLOCKED_NAVIGATIONS));
        metrics.increment(PolicyMetrics.Counter.BLOCKED_NAVIGATIONS);
        metrics.increment(PolicyMetrics.Counter.BLOCKED_NAVIGATIONS);
        assertEquals(2L, metrics.get(PolicyMetrics.Counter.BLOCKED_NAVIGATIONS));
        metrics.reset();
        assertEquals(0L, metrics.get(PolicyMetrics.Counter.BLOCKED_NAVIGATIONS));
    }

    @Test
    public void hostAndPathNeverIncludeTheQueryOrFragment() {
        String url = "https://claude.ai/oauth/callback?code=SECRET-CODE&state=SECRET-STATE#frag";
        assertEquals("claude.ai", PolicyMetrics.hostOf(url));
        assertEquals("/oauth/callback", PolicyMetrics.pathOf(url));
        assertFalse(PolicyMetrics.pathOf(url).contains("SECRET"));

        assertEquals("claude.ai", PolicyMetrics.hostOf("https://user:pass@claude.ai:443/x"));
        assertEquals("", PolicyMetrics.hostOf("javascript:alert(1)"));
        assertEquals("", PolicyMetrics.hostOf(null));
        assertEquals("/", PolicyMetrics.pathOf("https://claude.ai?x=1"));
        assertEquals("", PolicyMetrics.pathOf(null));
    }

    @Test
    public void recordedBlocksAreSanitisedAndBounded() {
        PolicyMetrics metrics = PolicyMetrics.create();
        for (int i = 0; i < 500; i++) {
            metrics.recordBlock(BlockReason.HOST_NOT_ALLOWED, "",
                    "https://evil" + i + ".example/path?token=SECRET" + i);
        }
        assertTrue("recent events must be bounded", metrics.recentBlocks().size() <= 60);
        String report = metrics.report();
        assertFalse("a report must never contain a token", report.contains("SECRET"));
        assertTrue(report.contains("HOST_NOT_ALLOWED"));
    }

    @Test
    public void reportIsEmptyButValidWithNoActivity() {
        String report = PolicyMetrics.create().report();
        assertTrue(report.contains("claude wrapper diagnostics"));
    }
}
