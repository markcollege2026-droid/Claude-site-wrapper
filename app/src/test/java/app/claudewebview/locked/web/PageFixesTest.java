package app.claudewebview.locked.web;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Structural checks on the injected script. It cannot be executed on the JVM (no DOM), but the
 * properties that matter are static: it is self-contained, it balances its own delimiters, and it does
 * not do anything a layout fix has no business doing.
 */
public class PageFixesTest {

    private static final String SCRIPT = PageFixesAccess.script();

    @Test
    public void scriptIsPresentAndPublishedAttributeIsStable() {
        assertFalse(SCRIPT.isEmpty());
        // The instrumented test and the diagnostics report both read this exact attribute name.
        assertTrue(SCRIPT.contains(PageFixesAccess.RESULT_ATTRIBUTE));
    }

    @Test
    public void scriptIsBalanced() {
        assertTrue("braces must balance", balance('{', '}'));
        assertTrue("parentheses must balance", balance('(', ')'));
        assertTrue("brackets must balance", balance('[', ']'));
    }

    private boolean balance(char open, char close) {
        int depth = 0;
        boolean inString = false;
        char quote = 0;
        for (int i = 0; i < SCRIPT.length(); i++) {
            char c = SCRIPT.charAt(i);
            if (inString) {
                if (c == '\\') {
                    i++;
                } else if (c == quote) {
                    inString = false;
                }
                continue;
            }
            if (c == '"' || c == '\'') {
                inString = true;
                quote = c;
                continue;
            }
            if (c == open) {
                depth++;
            } else if (c == close) {
                depth--;
                if (depth < 0) {
                    return false;
                }
            }
        }
        return depth == 0;
    }

    @Test
    public void scriptDoesNotTouchAnythingItShouldNot() {
        // No network, no storage, no cookies, no bridge, no clicks. A layout fix that did any of these
        // would be a behavioural change the app has no business making on the user's behalf.
        String[] forbidden = {
                "fetch(", "XMLHttpRequest", "localStorage", "sessionStorage", "indexedDB",
                "document.cookie", "eval(", "new Function", "postMessage", ".click()",
                "innerHTML =", "document.write", "window.open", "location.href ="
        };
        for (String needle : forbidden) {
            assertFalse("injected script must not use " + needle, SCRIPT.contains(needle));
        }
    }

    @Test
    public void scriptStaysBounded() {
        // A page fix that walks an unbounded number of nodes on a huge transcript is a hang, not a fix.
        assertTrue("the injected script must stay small (it is " + SCRIPT.length() + " chars)",
                SCRIPT.length() < 12000);
        assertTrue("node walks must be capped", SCRIPT.contains("Math.min(all.length"));
    }
}
