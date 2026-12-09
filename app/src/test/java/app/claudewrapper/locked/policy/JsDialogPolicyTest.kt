package app.claudewrapper.locked.policy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JsDialogPolicyTest {
    private val verified: (String) -> Boolean = { it == "claude.ai" }

    @Test
    fun unverifiedOrLookalikePagesNeverGetDialogs() {
        val p = JsDialogPolicy()
        for (u in listOf(null, "about:blank", "data:text/html,x", "https://claude.ai.evil.com/", "https://claude.ai@evil.com/")) {
            assertTrue("$u", p.evaluate(u, "hi", 0L, verified) is JsDialogPolicy.Decision.Cancel)
        }
    }

    @Test
    fun titleComesFromCanonicalHostAndMessageIsBoundedAndControlStripped() {
        val p = JsDialogPolicy(maxMessageChars = 20)
        val d = p.evaluate("https://CLAUDE.AI.:443/login", "hello\u0000world" + "x".repeat(50), 1_000L, verified)
        assertTrue(d is JsDialogPolicy.Decision.Show)
        val show = d as JsDialogPolicy.Decision.Show
        assertEquals("claude.ai", show.canonicalHost)
        assertEquals(20, show.boundedMessage.length)
        assertFalse(show.boundedMessage.contains('\u0000'))
    }

    @Test
    fun reentrantAndBurstDialogsAreCancelledUntilWindowSlides() {
        val p = JsDialogPolicy(maxDialogsPerWindow = 2, windowMs = 10_000L)
        assertTrue(p.evaluate("https://claude.ai/", "1", 0L, verified) is JsDialogPolicy.Decision.Show)
        // Re-entrant while open is cancelled even below rate cap.
        assertTrue(p.evaluate("https://claude.ai/", "2", 1L, verified) is JsDialogPolicy.Decision.Cancel)
        p.onDialogFinished()
        assertTrue(p.evaluate("https://claude.ai/", "3", 100L, verified) is JsDialogPolicy.Decision.Show)
        p.onDialogFinished()
        assertTrue(p.evaluate("https://claude.ai/", "4", 200L, verified) is JsDialogPolicy.Decision.Cancel)
        p.onTeardown()
        assertTrue(p.evaluate("https://claude.ai/", "5", 10_000L, verified) is JsDialogPolicy.Decision.Show)
    }

    @Test
    fun pageNavigationResetsPerPageBudget() {
        val p = JsDialogPolicy(maxDialogsPerWindow = 10, maxDialogsPerPage = 2)
        repeat(2) {
            assertTrue(p.evaluate("https://claude.ai/", "m$it", it * 10L, verified) is JsDialogPolicy.Decision.Show)
            p.onDialogFinished()
        }
        assertEquals("CANCEL:page-dialog-cap", (p.evaluate("https://claude.ai/", "third", 50L, verified) as JsDialogPolicy.Decision.Cancel).reason)
        p.onPageChanged()
        assertTrue(p.evaluate("https://claude.ai/new", "after-nav", 60L, verified) is JsDialogPolicy.Decision.Show)
    }
}
