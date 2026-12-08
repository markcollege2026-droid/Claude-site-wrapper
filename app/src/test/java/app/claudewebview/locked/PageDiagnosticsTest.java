package app.claudewebview.locked;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import app.claudewebview.locked.web.PageDiagnostics;

import org.junit.Test;

/**
 * The in-app page-diagnostics probe is the tool a user runs on their own device when a layout
 * problem cannot be reproduced in CI, so its shape is pinned here: the script must stay a
 * self-contained IIFE that reports the geometry that matters (viewport, document, below-fold
 * elements, positioned/dialog candidates, scroll containers, what is under the screen positions
 * being pointed at), and the JSON decoder must survive evaluateJavascript's quoting.
 */
public class PageDiagnosticsTest {

    @Test
    public void scriptIsASelfContainedProbeOfPageGeometry() {
        String js = PageDiagnostics.script();
        assertNotNull(js);
        assertTrue("must be an immediately-invoked function", js.startsWith("(function()"));
        assertTrue("must close the invocation", js.trim().endsWith("})()"));

        // Viewport and document metrics.
        assertTrue(js.contains("window.innerWidth"));
        assertTrue(js.contains("window.innerHeight"));
        assertTrue(js.contains("documentElement.scrollHeight"));
        assertTrue(js.contains("clientHeight"));
        assertTrue(js.contains("visualViewport"));
        assertTrue(js.contains("devicePixelRatio"));

        // What the user is pointing at.
        assertTrue(js.contains("elementFromPoint"));

        // The sections the report is read by.
        assertTrue(js.contains("BELOW-FOLD"));
        assertTrue(js.contains("FIXED-OR-STICKY"));
        assertTrue(js.contains("DIALOG-CANDIDATES"));
        assertTrue(js.contains("SCROLLABLES"));

        // The report must say whether the layout guard already ran on this page.
        assertTrue(js.contains("layoutGuard"));

        // Dialog detection must include the Radix-style markers the live site uses.
        assertTrue(js.contains("[role=dialog]"));
        assertTrue(js.contains("[data-state]"));

        // Reads only: no mutation, no network, no storage.
        assertTrue("script must not write the DOM", !js.contains("innerHTML ="));
        assertTrue("script must not fetch", !js.contains("fetch("));
        assertTrue("script must not touch storage", !js.contains("localStorage"));
        assertTrue("script must not open windows", !js.contains("window.open"));
    }

    @Test
    public void scriptSurvivesBeingLoggedAndJoinedWithNewlines() {
        // The report is joined with newlines inside the JS string; the Java text block must have
        // produced a real backslash-n for the JS parser, not a literal newline in a JS literal.
        String js = PageDiagnostics.script();
        assertTrue("join must use a JS newline escape", js.contains("join('\\n')"));
    }

    @Test
    public void unquoteDecodesEvaluateJavascriptStrings() {
        assertNull(PageDiagnostics.unquote(null));
        assertEquals("plain", PageDiagnostics.unquote("plain"));
        assertEquals("null-literal is not quoted", "null", PageDiagnostics.unquote("null"));
        assertEquals("a\nb", PageDiagnostics.unquote("\"a\\nb\""));
        assertEquals("tab\there", PageDiagnostics.unquote("\"tab\\there\""));
        assertEquals("quote\"and\\slash", PageDiagnostics.unquote("\"quote\\\"and\\\\slash\""));
        assertEquals("snowman", "\u2603", PageDiagnostics.unquote("\"\\u2603\""));
        assertEquals("an unbalanced quote is not JSON: returned as-is",
                "\"trailing", PageDiagnostics.unquote("\"trailing"));
        assertEquals("", PageDiagnostics.unquote("\"\""));
    }
}
