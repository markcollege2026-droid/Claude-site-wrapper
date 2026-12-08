package app.claudewrapper.locked.policy

/** Enforcement surfaces. Each capability is granted independently per rule (F-01, F-03, F-12). */
enum class Surface {
    /** Main WebView top-level document: first-party product only (F-13). */
    PRIMARY_DOCUMENT,

    /** Top-level document inside the bounded auth / connection window. */
    AUTH_WINDOW_DOCUMENT,

    /** Embedded `<iframe>` / fenced subdocument inside an allowed page. */
    SUBDOCUMENT,

    /** Script, stylesheet, image, font, XHR/fetch, media, EventSource, worker. */
    SUBRESOURCE,

    /** Loopback proxy `CONNECT host:443` (covers WebSockets, which bypass shouldInterceptRequest). */
    TUNNEL,
}

/** The four buckets required for the single allowlist configuration file. */
enum class Bucket {
    IN_APP_NAVIGATION,
    AUTH_AND_POPUP,
    SUBRESOURCES_AND_FRAMES,
    EXTERNAL_HANDOFF,
}

enum class EvidenceStatus {
    /** Directly requested / navigated / framed in sanitized CI HAR or flow records. */
    OBSERVED_REQUEST,

    /** Listed in an observed enforced CSP header (capability declared by claude.ai). */
    CSP_DECLARED,

    /** Literal origin/domain found in a hashed first-party JS bundle. */
    BUNDLE_LITERAL,

    /** Public, unauthenticated endpoint probed (e.g. OIDC discovery / logged-out redirect). */
    PUBLIC_PROBE,

    /** Requires a live logged-in account; not enabled unless separately justified. */
    UNVERIFIED_LOGGED_IN,
}

/** Exact host or a tightly constrained single-label wildcard backed by observed rotating hosts. */
sealed interface HostPattern {
    data class Exact(val host: String) : HostPattern

    /**
     * Matches `<label>.<suffix>` only — never the bare suffix and never multi-label lookalikes.
     * Used only where evidence shows per-session rotating labels (e.g. `<hex>.w.hcaptcha.com`).
     */
    data class SingleLabelWildcard(
        val suffix: String,
        val labelRegex: Regex,
        val wildcardJustification: String,
    ) : HostPattern

    fun matches(host: String): Boolean = when (this) {
        is Exact -> host == this.host
        is SingleLabelWildcard -> {
            val dotSuffix = ".$suffix"
            host.endsWith(dotSuffix) &&
                labelRegex.matches(host.removeSuffix(dotSuffix)) &&
                host.removeSuffix(dotSuffix).none { it == '.' }
        }
    }
}

data class AllowRule(
    val id: String,
    val bucket: Bucket,
    val host: HostPattern,
    val category: String,
    val reason: String,
    val evidence: String,
    val evidenceStatus: EvidenceStatus,
    val primaryDocument: Boolean = false,
    val authWindowDocument: Boolean = false,
    val subdocument: Boolean = false,
    val subresource: Boolean = false,
    val tunnel: Boolean = false,
    val externalHandoff: Boolean = false,
    /**
     * Segment-boundary path pins (e.g. "/gsi" matches "/gsi" and "/gsi/client", never "/gsinfoo").
     * Empty means any path on that exact host. Applies to every enabled surface on this rule.
     */
    val pathPrefixes: List<String> = emptyList(),
    /** Third-party cookies enabled only on a dedicated auth window if evidence demands it (F-06). */
    val allowThirdPartyCookiesInAuthWindow: Boolean = false,
) {
    init {
        require(id.isNotBlank())
        require(primaryDocument || authWindowDocument || subdocument || subresource || tunnel || externalHandoff) {
            "Rule $id grants no capability"
        }
        if (host is HostPattern.SingleLabelWildcard) {
            require(host.wildcardJustification.isNotBlank()) { "Wildcard rule $id needs justification" }
        }
        if (primaryDocument) {
            require(bucket == Bucket.IN_APP_NAVIGATION) { "Primary document allowed only for IN_APP_NAVIGATION ($id)" }
            require(host is HostPattern.Exact) { "Primary document host must be exact ($id)" }
        }
        pathPrefixes.forEach { p ->
            require(p.startsWith('/') && !p.endsWith('/') && p.length > 1 || p == "/") {
                "Path pin '$p' in $id must start with '/' and omit trailing slash (except root)"
            }
            require(!p.contains("..") && !p.contains('%') && !p.contains('\\') && !p.contains('?')) {
                "Path pin '$p' in $id must be a clean literal segment prefix"
            }
        }
    }

    fun permits(surface: Surface): Boolean = when (surface) {
        Surface.PRIMARY_DOCUMENT -> primaryDocument
        Surface.AUTH_WINDOW_DOCUMENT -> authWindowDocument
        Surface.SUBDOCUMENT -> subdocument
        Surface.SUBRESOURCE -> subresource
        Surface.TUNNEL -> tunnel
    }

    fun matchesPath(path: String): Boolean {
        if (pathPrefixes.isEmpty()) return true
        return pathPrefixes.any { prefix -> segmentPrefixMatches(prefix, path) }
    }

    companion object {
        fun exactHost(host: String): HostPattern.Exact {
            val canonical = ParsedUrl.canonicalAsciiHost(host)
                ?: throw IllegalArgumentException("Non-canonical allowlist host: $host")
            require(canonical == host) { "Allowlist host must already be canonical lowercase without root dot: $host" }
            return HostPattern.Exact(canonical)
        }

        /** `/login` matches `/login` and `/login/...`, never `/loginfoo` (F-12). */
        fun segmentPrefixMatches(prefix: String, path: String): Boolean {
            if (prefix == "/") return true
            if (path == prefix) return true
            return path.startsWith(prefix) && path.length > prefix.length && path[prefix.length] == '/'
        }
    }
}

data class AllowDecision(
    val allowed: Boolean,
    val surface: Surface,
    val host: String?,
    val reason: String,
    val ruleId: String?,
    val safeUrl: String,
) {
    val denied: Boolean get() = !allowed

    companion object {
        internal fun allow(surface: Surface, url: ParsedUrl.Https, rule: AllowRule, raw: String) =
            AllowDecision(true, surface, url.host, "ALLOW:${rule.id}", rule.id, UrlSanitizer.forDisplay(raw))

        internal fun allowAboutBlank(surface: Surface, raw: String) =
            AllowDecision(true, surface, null, "ALLOW:about-blank-bootstrap", null, UrlSanitizer.forDisplay(raw))

        internal fun deny(surface: Surface, host: String?, reason: String, raw: String) =
            AllowDecision(false, surface, host, reason, null, UrlSanitizer.forDisplay(raw))
    }
}
