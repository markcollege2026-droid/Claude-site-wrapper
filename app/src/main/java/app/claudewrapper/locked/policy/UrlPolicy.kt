package app.claudewrapper.locked.policy

/**
 * Default-deny policy engine (F-01, F-02, F-03, F-05, F-12, F-13).
 *
 * Every surface — main-frame navigation, auth-window navigation, iframe, subresource, and
 * loopback `CONNECT` tunnel — resolves against the SAME rule set with per-surface capabilities.
 * Nothing falls back to "any valid DNS host".
 */
class UrlPolicy(
    private val rules: List<AllowRule>,
    private val firstPartyAppHosts: Set<String>,
) {
    constructor(rules: List<AllowRule>) : this(
        rules = rules,
        firstPartyAppHosts = rules
            .filter { it.primaryDocument && it.host is HostPattern.Exact }
            .map { (it.host as HostPattern.Exact).host }
            .toSet(),
    )

    fun evaluate(rawUrl: String?, surface: Surface, allowAboutBlankBootstrap: Boolean = false): AllowDecision {
        val raw = rawUrl ?: ""
        return when (val parsed = ParsedUrl.parse(raw)) {
            is ParsedUrl.AboutBlank -> if (allowAboutBlankBootstrap && surface == Surface.AUTH_WINDOW_DOCUMENT) {
                AllowDecision.allowAboutBlank(surface, raw)
            } else {
                AllowDecision.deny(surface, null, "DENY:about-blank-not-bootstrap", raw)
            }
            is ParsedUrl.Https -> evaluateHttps(raw, parsed, surface, redirectDepth = 0)
            is ParsedUrl.Blob -> evaluateBlob(raw, parsed, surface)
            is ParsedUrl.Data -> AllowDecision.deny(surface, null, "DENY:data-url", raw)
            is ParsedUrl.Opaque -> AllowDecision.deny(surface, null, "DENY:${parsed.reason}", raw)
            is ParsedUrl.Invalid -> AllowDecision.deny(surface, null, "DENY:${parsed.reason}", raw)
        }
    }

    /** Every primary-WebView entry point calls this — never generic AUTH_WINDOW evaluation (F-13). */
    fun evaluatePrimaryDocument(rawUrl: String?): AllowDecision =
        evaluate(rawUrl, Surface.PRIMARY_DOCUMENT, allowAboutBlankBootstrap = false)

    fun evaluateTunnelConnect(authority: String?): AllowDecision {
        val raw = authority?.trim().orEmpty()
        if (raw.isEmpty() || raw.length > 300 || raw.contains('@') || raw.contains('/') || raw.contains('\\')) {
            return AllowDecision.deny(Surface.TUNNEL, null, "DENY:malformed-connect-authority", "https://${raw.take(80)}")
        }
        val colon = raw.lastIndexOf(':')
        if (colon <= 0 || raw.substring(colon + 1) != "443") {
            return AllowDecision.deny(Surface.TUNNEL, null, "DENY:connect-port-not-443", "https://${raw.take(80)}")
        }
        val hostPart = raw.substring(0, colon)
        val host = ParsedUrl.canonicalAsciiHost(hostPart)
            ?: return AllowDecision.deny(Surface.TUNNEL, null, "DENY:non-canonical-connect-host", "https://[invalid-connect-host]")
        return evaluateHttps("https://$host/", ParsedUrl.parse("https://$host/") as ParsedUrl.Https, Surface.TUNNEL, redirectDepth = 0)
    }

    private fun evaluateHttps(raw: String, url: ParsedUrl.Https, surface: Surface, redirectDepth: Int): AllowDecision {
        // Encoded dot / slash / backslash or literal dot segments are never needed by observed
        // claude.ai, Google GSI, Apple, hCaptcha, Turnstile, Stripe, or CDN asset paths (F-12).
        if (url.hasEncodedPathDotOrSeparator || url.hasLiteralDotSegment) {
            return AllowDecision.deny(surface, url.host, "DENY:path-dot-or-encoded-separator", raw)
        }

        val hostRules = rules.filter { it.host.matches(url.host) }
        if (hostRules.isEmpty()) {
            return AllowDecision.deny(surface, url.host, "DENY:host-not-allowlisted", raw)
        }

        val capable = hostRules.filter { it.permits(surface) }
        if (capable.isEmpty()) {
            return AllowDecision.deny(surface, url.host, "DENY:surface-not-granted", raw)
        }

        // CONNECT host:443 is surface-blind to HTTP paths: path pins apply to URL surfaces, not TUNNEL.
        val pathMatched = if (surface == Surface.TUNNEL) capable else capable.filter { it.matchesPath(url.path) }
        if (pathMatched.isEmpty()) {
            return AllowDecision.deny(surface, url.host, "DENY:path-outside-pin", raw)
        }

        val redirectProblem = checkRedirectQueryTargets(url, surface, redirectDepth)
        if (redirectProblem != null) {
            return AllowDecision.deny(surface, url.host, redirectProblem, raw)
        }

        // Prefer the most specific (path-pinned) matching rule for diagnostics.
        val winner = pathMatched.maxWithOrNull(
            compareBy<AllowRule> { it.pathPrefixes.isNotEmpty() }.thenBy { it.pathPrefixes.maxOfOrNull(String::length) ?: 0 },
        )!!
        return AllowDecision.allow(surface, url, winner, raw)
    }

    private fun evaluateBlob(raw: String, blob: ParsedUrl.Blob, surface: Surface): AllowDecision {
        // Document surfaces never accept blob: main frames or popups (F-05).
        if (surface != Surface.SUBRESOURCE) {
            return AllowDecision.deny(surface, blob.innerHost, "DENY:blob-document-forbidden", raw)
        }
        val innerHost = blob.innerHost
        if (!blob.validUuidShape || innerHost == null || innerHost !in firstPartyAppHosts) {
            return AllowDecision.deny(surface, innerHost, "DENY:blob-unverified-origin-or-id", raw)
        }
        return AllowDecision(
            allowed = true,
            surface = surface,
            host = innerHost,
            reason = "ALLOW:first-party-blob-subresource",
            ruleId = null,
            safeUrl = UrlSanitizer.forDisplay(raw),
        )
    }

    /**
     * Open-redirect defense (F-12): any query parameter commonly used as a return/continue/redirect
     * target is decoded (up to two layers) and validated. Relative targets must be clean root-relative
     * paths; absolute targets must themselves be allowed for an eligible in-app or handoff bucket.
     */
    internal fun checkRedirectQueryTargets(url: ParsedUrl.Https, surface: Surface, redirectDepth: Int = 0): String? {
        val query = url.rawQuery ?: return null
        if (query.isEmpty()) return null
        if (redirectDepth >= MAX_REDIRECT_DEPTH) return "DENY:redirect-target-depth-exceeded"
        val isFirstParty = url.host in firstPartyAppHosts

        for (pair in query.split('&')) {
            if (pair.isEmpty()) continue
            val eq = pair.indexOf('=')
            if (eq <= 0) continue
            val key = ParsedUrl.percentDecodeLenient(pair.substring(0, eq)).lowercase().trim()
            if (key !in REDIRECT_QUERY_KEYS) continue
            val rawValue = pair.substring(eq + 1)
            if (rawValue.isEmpty()) continue
            val decoded = ParsedUrl.percentDecodeLenient(rawValue).trim()

            // OAuth `redirect_uri` / `continue` / `return_to` carrying absolute or scheme-relative URLs:
            val looksSchemeRelative = decoded.startsWith("//") || decoded.startsWith("\\\\")
            val hasScheme = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:").containsMatchIn(decoded)
            val backslash = '\\' in decoded

            if (backslash) return "DENY:redirect-target-backslash"

            if (looksSchemeRelative || hasScheme) {
                val normalized = if (looksSchemeRelative) "https:$decoded" else decoded
                val target = ParsedUrl.parse(normalized)
                if (target !is ParsedUrl.Https) return "DENY:redirect-target-non-https"
                if (target.hasEncodedPathDotOrSeparator || target.hasLiteralDotSegment) {
                    return "DENY:redirect-target-dot-segment"
                }
                val nextDepth = redirectDepth + 1
                val targetAllowed = if (isFirstParty) {
                    // claude.ai returnTo/from/to may only point back into first-party in-app pages.
                    target.host in firstPartyAppHosts &&
                        evaluateHttps(normalized, target, Surface.PRIMARY_DOCUMENT, nextDepth).allowed
                } else {
                    // Identity / connector / third-party pages may only redirect back to first-party
                    // callbacks (or another explicitly allowlisted auth/handoff host on that exact pin).
                    val inApp = target.host in firstPartyAppHosts &&
                        evaluateHttps(normalized, target, Surface.PRIMARY_DOCUMENT, nextDepth).allowed
                    val sameAuth = surface == Surface.AUTH_WINDOW_DOCUMENT &&
                        evaluateHttps(normalized, target, Surface.AUTH_WINDOW_DOCUMENT, nextDepth).allowed
                    inApp || sameAuth
                }
                if (!targetAllowed) return "DENY:open-redirect-target-not-allowlisted"
            } else if (decoded.startsWith("/")) {
                if (decoded.split('/').any { it == "." || it == ".." } ||
                    Regex("%(?:2e|2f|5c)", RegexOption.IGNORE_CASE).containsMatchIn(decoded)
                ) {
                    return "DENY:redirect-target-relative-dot-segment"
                }
            } else if (isFirstParty && key in FIRST_PARTY_PATH_KEYS) {
                // `returnTo=new` or empty/relative bare path on claude.ai: still forbid traversal.
                if (decoded.contains("..") || decoded.contains('%')) {
                    return "DENY:redirect-target-relative-traversal"
                }
            }
            // Non-URL opaque values (e.g. `state=...` is not in REDIRECT_QUERY_KEYS; `from=login`
            // on claude.ai is an enum label) are ignored.
        }
        return null
    }

    fun isFirstPartyAppHost(host: String): Boolean = host in firstPartyAppHosts

    fun allRules(): List<AllowRule> = rules

    companion object {
        private const val MAX_REDIRECT_DEPTH = 3
        private val FIRST_PARTY_PATH_KEYS = setOf("returnto", "return_to", "return_url", "next", "continue", "to")
        private val REDIRECT_QUERY_KEYS = setOf(
            "redirect", "redirect_uri", "redirect_url", "redirect_to", "redir",
            "return", "return_to", "returnto", "return_url", "returnurl",
            "continue", "continue_url", "continueuri", "continue_uri",
            "next", "next_url", "url", "target", "target_url", "dest", "destination",
            "to", "callback", "callback_url", "post_logout_redirect_uri", "logout_redirect_uri",
            "app_redirect", "relaystate", "rurl", "forward", "forward_url", "origin_url",
        )
    }
}
