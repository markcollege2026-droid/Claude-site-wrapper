package app.claudewrapper.locked.policy

/**
 * Pure routing decider for user-initiated links leaving the primary document (F-11, F-12).
 *
 * - First-party IN_APP_NAVIGATION URLs stay in the primary WebView.
 * - HTTPS URLs matching an EXTERNAL_HANDOFF rule open in a Custom Tab ONLY on a user gesture.
 * - Identity / connection URLs open in the bounded auth window only on a user gesture.
 * - `intent:` URIs are never passed to `Intent.parseUri` (which could target packages/components or
 *   carry extras). The ONLY tolerated outcome is a single allowlisted HTTPS `browser_fallback_url`
 *   on a user gesture; package/component/custom-scheme launches are refused.
 * - `javascript:`, `data:`, `file:`, `content:`, cleartext `http:`, and custom schemes are refused.
 */
class ExternalRouteDecider(private val policy: UrlPolicy) {

    sealed interface Route {
        val reason: String
        val safeUrl: String

        data class LoadInPrimary(val decision: AllowDecision) : Route {
            override val reason: String get() = decision.reason
            override val safeUrl: String get() = decision.safeUrl
        }

        data class OpenCustomTab(val canonicalHttpsUrl: String, val ruleId: String, val display: String) : Route {
            override val reason: String get() = "HANDOFF:$ruleId"
            override val safeUrl: String get() = display
        }

        data class OpenInAuthWindow(val decision: AllowDecision, val canonicalHttpsUrl: String) : Route {
            override val reason: String get() = "AUTH_WINDOW:${decision.ruleId}"
            override val safeUrl: String get() = decision.safeUrl
        }

        data class Deny(override val reason: String, override val safeUrl: String) : Route
    }

    fun decide(rawUrl: String?, hasUserGesture: Boolean): Route {
        val raw = rawUrl ?: return Route.Deny("DENY:null-url", "[null]")
        if (raw.startsWith("intent:", ignoreCase = true)) return decideIntentUri(raw, hasUserGesture)

        val primary = policy.evaluatePrimaryDocument(raw)
        if (primary.allowed) return Route.LoadInPrimary(primary)

        val parsed = ParsedUrl.parse(raw)
        if (parsed !is ParsedUrl.Https) return Route.Deny(primary.reason, primary.safeUrl)
        if (!hasUserGesture) return Route.Deny("DENY:external-without-user-gesture", primary.safeUrl)
        if (parsed.hasEncodedPathDotOrSeparator || parsed.hasLiteralDotSegment) {
            return Route.Deny("DENY:handoff-path-dot-or-encoded-separator", primary.safeUrl)
        }
        val redirectProblem = policy.checkRedirectQueryTargets(parsed, Surface.PRIMARY_DOCUMENT)
        if (redirectProblem != null) return Route.Deny(redirectProblem, primary.safeUrl)

        val handoff = policy.allRules().firstOrNull {
            it.externalHandoff && it.host.matches(parsed.host) && it.matchesPath(parsed.path)
        }
        if (handoff != null) {
            return Route.OpenCustomTab(canonicalHttps(parsed), handoff.id, primary.safeUrl)
        }

        val auth = policy.evaluate(raw, Surface.AUTH_WINDOW_DOCUMENT)
        if (auth.allowed) return Route.OpenInAuthWindow(auth, canonicalHttps(parsed))

        return Route.Deny(primary.reason, primary.safeUrl)
    }

    internal fun decideIntentUri(raw: String, hasUserGesture: Boolean): Route {
        val display = "intent:[fallback-inspected]"
        if (!hasUserGesture) return Route.Deny("DENY:intent-without-user-gesture", display)
        if (raw.length > 4096) return Route.Deny("DENY:intent-too-long", display)
        val hash = raw.indexOf("#Intent;")
        if (hash < 0 || !raw.endsWith(";end")) return Route.Deny("DENY:intent-malformed-fragment", display)
        val intentPart = raw.substring(hash + "#Intent;".length, raw.length - ";end".length)
        val fallbackValues = mutableListOf<String>()
        var packageTargeted = false
        for (token in intentPart.split(';')) {
            val eq = token.indexOf('=')
            if (eq <= 0) continue
            when (token.substring(0, eq)) {
                "S.browser_fallback_url", "browser_fallback_url" ->
                    fallbackValues.add(ParsedUrl.percentDecodeLenient(token.substring(eq + 1), 1))
                "component" -> return Route.Deny("DENY:intent-component-targeted", display)
                "package", "scheme" -> packageTargeted = true
            }
        }
        if (fallbackValues.size != 1) {
            return Route.Deny(
                if (packageTargeted) "DENY:intent-package-targeted-no-single-https-fallback"
                else "DENY:intent-no-single-https-fallback",
                display,
            )
        }
        return when (val routed = decide(fallbackValues.single(), hasUserGesture = true)) {
            is Route.LoadInPrimary, is Route.OpenCustomTab, is Route.OpenInAuthWindow -> routed
            is Route.Deny -> Route.Deny("DENY:intent-fallback-not-allowlisted", display)
        }
    }

    companion object {
        internal fun canonicalHttps(u: ParsedUrl.Https): String = buildString {
            append("https://").append(u.host).append(u.path)
            if (!u.rawQuery.isNullOrEmpty()) append('?').append(u.rawQuery)
        }
    }
}
