package app.claudewebview.locked.web;

import static org.junit.Assert.assertTrue;

import app.claudewebview.locked.TestPaths;

import org.junit.Test;

/**
 * Source-level pins for the small-screen layout guard.
 *
 * <p>The guard exists because of a reported on-device failure: on a 480x640 phone (369x465 CSS
 * viewport) the agent page's fixed-height app shell <em>clipped</em> its composer instead of
 * scrolling - the document reported {@code scrollHeight == clientHeight}, nothing was scrollable,
 * and the chat input was unreachable. The real behaviour is verified on an emulator by
 * {@code LayoutGuardTest}; these pins keep the source from silently losing the properties that make
 * that test meaningful: where the guard is injected, that it never runs on non-product pages, that
 * it stands down while a modal is open, that it only ever widens clipping along the victim's own
 * ancestor chain, and that it never gains network or storage powers.</p>
 */
public class LayoutGuardScriptTest {

    private static String clientSource() throws Exception {
        return TestPaths.readSource("app/claudewebview/locked/web/ClaudeWebViewClient.java");
    }

    private static String diagnosticsSource() throws Exception {
        return TestPaths.readSource("app/claudewebview/locked/web/PageDiagnostics.java");
    }

    @Test
    public void guardIsInjectedExactlyWhereTheSidebarGuardIs() throws Exception {
        String client = clientSource();
        // Both first-party injection points carry both guards.
        int sites = client.split("injectSidebarGuard\\(view\\);\\s*\\n\\s*injectLayoutGuard\\(view\\);", -1).length - 1;
        assertTrue("layout guard must ride along with the sidebar guard at every injection site, found "
                + sites, sites >= 2);
        assertTrue("guard must be gated on isProductNavigation",
                client.contains("host.policy().isProductNavigation(url)"));
    }

    @Test
    public void guardStandsDownWhileAModalDialogIsOpen() throws Exception {
        String client = clientSource();
        assertTrue(client.contains("deferred:dialog-open"));
        assertTrue("dialog detection must include Radix open state",
                client.contains("[role=\\\"dialog\\\"][data-state=\\\"open\\\"]"));
        assertTrue("dialog detection must include aria-modal open state",
                client.contains("[aria-modal=\\\"true\\\"][data-state=\\\"open\\\"]"));
    }

    @Test
    public void guardOnlyUnlocksClippingAncestorsOfClippedContent() throws Exception {
        String client = clientSource();
        // Pages whose document scrolls are left alone entirely.
        assertTrue(client.contains("ok:document-scrolls"));
        // Only the victim's own ancestor chain is examined.
        assertTrue(client.contains("node.parentElement"));
        // The only mutation allowed is widening the clip into a scroll, marked for idempotency.
        assertTrue(client.contains("overflow-y"));
        assertTrue(client.contains("'auto', 'important'"));
        assertTrue(client.contains("data-claude-layout-unlocked"));
        // Floating content is never treated as clipped flow content.
        assertTrue(client.contains("st.position === 'fixed' || st.position === 'absolute'"));
    }

    @Test
    public void guardReportsItsOutcomeAndRechecksAfterHydration() throws Exception {
        String client = clientSource();
        assertTrue(client.contains("data-claude-layout-guard"));
        assertTrue(client.contains("[claude] layout guard:"));
        assertTrue("late hydration gets a second and third pass",
                client.contains("}, 2500)") && client.contains("}, 9000)"));
    }

    @Test
    public void guardGainsNoPowers() throws Exception {
        String client = clientSource();
        // Take the script body only, so the assertions cannot be satisfied by other code in the file.
        int start = client.indexOf("LAYOUT_GUARD_SCRIPT =");
        int end = client.indexOf("\n\n", start);
        assertTrue(start > 0 && end > start);
        String script = client.substring(start, end);
        assertTrue("no network", !script.contains("fetch(") && !script.contains("XMLHttpRequest"));
        assertTrue("no storage", !script.contains("localStorage") && !script.contains("sessionStorage"));
        assertTrue("no window opening", !script.contains("window.open"));
        assertTrue("no DOM rewriting beyond style/attributes",
                !script.contains("innerHTML") && !script.contains("removeChild")
                        && !script.contains("createElement"));
    }

    @Test
    public void pageDiagnosticsSurfacesTheGuardOutcome() throws Exception {
        assertTrue("the in-app diagnostics must report whether the guard ran",
                diagnosticsSource().contains("data-claude-layout-guard"));
    }
}
