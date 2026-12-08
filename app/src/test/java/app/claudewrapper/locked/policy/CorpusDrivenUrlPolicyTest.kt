package app.claudewrapper.locked.policy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

/**
 * Runs the shared TSV corpus also checked by `tools/url-rules/corpus.test.mjs` in Node.
 */
class CorpusDrivenUrlPolicyTest {
    private val policy = ClaudeAllowlist.policy
    private val external = ExternalRouteDecider(policy)

    data class Case(
        val id: String,
        val category: String,
        val surface: Surface,
        val gesture: Boolean,
        val expectAllowed: Boolean,
        val reasonContains: String?,
        val expectedHost: String?,
        val url: String,
    )

    private fun loadCases(): List<Case> {
        val text = javaClass.getResourceAsStream("/url-policy-cases.tsv")!!.use {
            String(it.readBytes(), StandardCharsets.UTF_8)
        }
        return text.lines()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map { line ->
                val c = line.split('\t')
                assertEquals("Malformed TSV row: $line", 8, c.size)
                Case(
                    id = c[0].trim(),
                    category = c[1].trim(),
                    surface = Surface.valueOf(c[2].trim()),
                    gesture = c[3].trim().toBooleanStrict(),
                    expectAllowed = c[4].trim().toBooleanStrict(),
                    reasonContains = c[5].takeIf { it != "-" },
                    expectedHost = c[6].takeIf { it != "-" },
                    url = c[7],
                )
            }
    }

    @Test
    fun everyCorpusCaseMatchesDefaultDenyPolicy() {
        val cases = loadCases()
        assertTrue("Corpus must stay comprehensive (>=85 cases)", cases.size >= 85)
        assertEquals(cases.size, cases.map { it.id }.toSet().size)

        for (case in cases) {
            val decision: AllowDecision = when {
                case.category == "intent" -> {
                    when (val r = external.decide(case.url, case.gesture)) {
                        is ExternalRouteDecider.Route.Deny ->
                            AllowDecision(false, case.surface, null, r.reason, null, r.safeUrl)
                        is ExternalRouteDecider.Route.LoadInPrimary -> r.decision
                        is ExternalRouteDecider.Route.OpenCustomTab ->
                            AllowDecision(true, case.surface, ParsedUrl.parse(case.url).let { (it as? ParsedUrl.Https)?.host }, r.reason, r.ruleId, r.safeUrl)
                        is ExternalRouteDecider.Route.OpenInAuthWindow -> r.decision
                    }
                }
                case.surface == Surface.TUNNEL -> {
                    val p = ParsedUrl.parse(case.url) as ParsedUrl.Https
                    policy.evaluateTunnelConnect("${p.host}:443")
                }
                else -> policy.evaluate(
                    rawUrl = case.url,
                    surface = case.surface,
                    allowAboutBlankBootstrap = case.gesture && case.surface == Surface.AUTH_WINDOW_DOCUMENT,
                )
            }

            assertEquals(
                "Case ${case.id} (${case.url}): ${decision.reason}",
                case.expectAllowed,
                decision.allowed,
            )
            if (case.reasonContains != null) {
                assertTrue(
                    "Case ${case.id}: expected reason containing '${case.reasonContains}', got '${decision.reason}'",
                    decision.reason.contains(case.reasonContains),
                )
            }
            if (case.expectedHost != null) {
                assertEquals("Case ${case.id}: host mismatch", case.expectedHost, decision.host)
            }
            // Diagnostic URL must never leak userinfo, query values, fragments, or data/blob payloads.
            assertFalse("Case ${case.id} leaked userinfo: ${decision.safeUrl}", decision.safeUrl.contains("@evil"))
            assertFalse("Case ${case.id} leaked raw fragment: ${decision.safeUrl}", decision.safeUrl.contains("code=[test]"))
        }
    }

    @Test
    fun handoffCasesOpenCustomTabOnlyOnUserGesture() {
        val docs = "https://platform.claude.com/docs"
        assertTrue(external.decide(docs, hasUserGesture = true) is ExternalRouteDecider.Route.OpenCustomTab)
        assertTrue(external.decide(docs, hasUserGesture = false) is ExternalRouteDecider.Route.Deny)
        assertTrue(policy.evaluatePrimaryDocument(docs).denied)
    }

    @Test
    fun requiredAttackCategoriesArePresent() {
        val categories = loadCases().map { it.category }.toSet()
        for (required in listOf(
            "allowed", "lookalike", "userinfo", "non-https", "javascript", "intent",
            "open-redirect", "path-boundary", "data-blob-popup", "tunnel",
        )) {
            assertTrue("Missing category $required", required in categories)
        }
    }
}
