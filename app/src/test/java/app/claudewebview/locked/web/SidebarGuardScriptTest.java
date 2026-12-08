package app.claudewebview.locked.web;

import static org.junit.Assert.assertTrue;

import app.claudewebview.locked.TestPaths;

import org.junit.Test;

/**
 * Source-level pins for the sidebar guard's scanning behaviour.
 *
 * <p>The guard scans once synchronously (so an injection immediately after page load has its
 * effect, which is what {@code NavigationGuardTest} and {@code ResponsiveScrollTest} assert), and
 * then coalesces DOM mutations into one rescan per 200&nbsp;ms. The coalescing matters for busy
 * pages: without it every mutation - streaming output, a challenge widget inserting nodes - runs a
 * full sidebar rescan, which is pure waste during exactly the moments a challenge or a streamed
 * answer is rendering.</p>
 */
public class SidebarGuardScriptTest {

    private static String script() throws Exception {
        String client = TestPaths.readSource("app/claudewebview/locked/web/ClaudeWebViewClient.java");
        int start = client.indexOf("SIDEBAR_GUARD_SCRIPT =");
        int end = client.indexOf("\n\n", start);
        assertTrue(start > 0 && end > start);
        return client.substring(start, end);
    }

    @Test
    public void firstScanRunsSynchronouslyBeforeTheObserverIsInstalled() throws Exception {
        String script = script();
        int scan = script.indexOf("scanSidebar();");
        int observer = script.indexOf("new MutationObserver");
        assertTrue("a synchronous first scan must exist", scan > 0);
        assertTrue("the observer must exist", observer > scan);
        assertTrue("the synchronous scan must come before the observer is installed", scan < observer);
    }

    @Test
    public void observerCallbacksAreCoalescedIntoOneRescanPer200Ms() throws Exception {
        String script = script();
        assertTrue("a pending-rescan flag must gate the callback", script.contains("rescanPending"));
        assertTrue("the rescan must be deferred with a timeout", script.contains("setTimeout"));
        assertTrue("the deferral must be 200 ms", script.contains("}, 200)"));
        assertTrue("the deferred rescan must be the guarded scan itself", script.contains("try { scanSidebar(); } catch (e) {}"));
    }

    @Test
    public void sidebarGuardGainsNoPowers() throws Exception {
        String script = script();
        assertTrue("no network", !script.contains("fetch(") && !script.contains("XMLHttpRequest"));
        assertTrue("no storage", !script.contains("localStorage") && !script.contains("sessionStorage"));
        assertTrue("no window opening", !script.contains("window.open"));
    }
}
