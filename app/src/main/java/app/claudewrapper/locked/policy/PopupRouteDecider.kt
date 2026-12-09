package app.claudewrapper.locked.policy

/**
 * Pure state machine for popup / auth-window lifecycle (F-05, F-14, F-15).
 *
 * - At most ONE active auth window and at most [maxBootstrapWindows] unpromoted `about:blank` windows.
 * - EVERY unpromoted popup expires after [bootstrapTtlMs]; promoted auth windows expire after
 *   [authTtlMs] or [maxAuthSteps] top-level commits.
 * - Nested popups from an active auth window never replace it.
 * - Destruction is single-owner and idempotent ([close] returns true only once per window).
 */
class PopupRouteDecider(
    private val policy: UrlPolicy,
    private val maxBootstrapWindows: Int = 2,
    val bootstrapTtlMs: Long = 20_000L,
    val authTtlMs: Long = 8 * 60_000L,
    val maxAuthSteps: Int = 24,
) {
    enum class Kind { BOOTSTRAP, AUTH }

    data class WindowState internal constructor(
        val id: Long,
        val createdAtMs: Long,
        val fromAuthWindow: Boolean,
        internal var kind: Kind,
        internal var lastActivityMs: Long,
        internal var steps: Int = 0,
        internal var closed: Boolean = false,
    ) {
        val isClosed: Boolean get() = closed
        val isPromoted: Boolean get() = kind == Kind.AUTH
    }

    private fun expiresAtMs(w: WindowState): Long =
        w.createdAtMs + if (w.kind == Kind.AUTH) authTtlMs else bootstrapTtlMs

    sealed interface Action {
        val reason: String

        data class StayInPopup(val decision: AllowDecision, val promoted: Boolean) : Action {
            override val reason: String get() = decision.reason
        }

        data class HoldBootstrap(val decision: AllowDecision) : Action {
            override val reason: String get() = "HOLD:about-blank"
        }

        data class RouteToPrimary(val decision: AllowDecision) : Action {
            override val reason: String get() = "ROUTE_PRIMARY:${decision.ruleId}"
        }

        data class HandoffExternal(val route: ExternalRouteDecider.Route.OpenCustomTab) : Action {
            override val reason: String get() = route.reason
        }

        data class BlockAndClose(val decision: AllowDecision) : Action {
            override val reason: String get() = decision.reason
        }

        data class Close(val code: String) : Action {
            override val reason: String get() = code
        }
    }

    private val windows = LinkedHashMap<Long, WindowState>()
    private val external = ExternalRouteDecider(policy)
    private var nextId = 1L

    /** Called from WebChromeClient.onCreateWindow. Refuses non-gesture or over-capacity creation. */
    @Synchronized
    fun onCreateWindow(nowMs: Long, hasUserGesture: Boolean, fromAuthWindow: Boolean): WindowState? {
        reapExpired(nowMs)
        if (!hasUserGesture) return null
        // A nested popup from an active auth window cannot replace or stack on top of it (F-14).
        if (fromAuthWindow || windows.values.any { it.kind == Kind.AUTH && !it.closed }) return null
        if (windows.values.count { !it.closed } >= maxBootstrapWindows + 1) return null
        val w = WindowState(nextId++, nowMs, fromAuthWindow, Kind.BOOTSTRAP, nowMs)
        windows[w.id] = w
        return w
    }

    @Synchronized
    fun classifyTopLevel(windowId: Long, rawUrl: String?, nowMs: Long, hasUserGesture: Boolean): Action {
        val w = windows[windowId] ?: return Action.BlockAndClose(
            AllowDecision.deny(Surface.AUTH_WINDOW_DOCUMENT, null, "DENY:unknown-popup-window", rawUrl ?: ""),
        )
        if (w.closed) return Action.Close("CLOSE:already-closed")
        if (nowMs >= expiresAtMs(w)) {
            close(windowId)
            return Action.Close(if (w.kind == Kind.AUTH) "CLOSE:auth-ttl-expired" else "CLOSE:bootstrap-ttl-expired")
        }
        if (w.steps >= maxAuthSteps) {
            close(windowId)
            return Action.Close("CLOSE:max-steps-exceeded")
        }

        val parsed = ParsedUrl.parse(rawUrl)
        if (parsed is ParsedUrl.AboutBlank && w.kind == Kind.BOOTSTRAP && w.steps == 0) {
            return Action.HoldBootstrap(AllowDecision.allowAboutBlank(Surface.AUTH_WINDOW_DOCUMENT, rawUrl ?: ""))
        }

        val auth = policy.evaluate(rawUrl, Surface.AUTH_WINDOW_DOCUMENT, allowAboutBlankBootstrap = false)
        if (auth.allowed) {
            // First-party non-auth product destinations belong in the primary WebView, not the popup.
            if (parsed is ParsedUrl.Https && policy.isFirstPartyAppHost(parsed.host)) {
                val primary = policy.evaluatePrimaryDocument(rawUrl)
                if (primary.allowed && !isFirstPartyAuthOrCallbackPath(parsed.path)) {
                    close(windowId)
                    return Action.RouteToPrimary(primary)
                }
            }
            w.kind = Kind.AUTH
            w.steps += 1
            w.lastActivityMs = nowMs
            return Action.StayInPopup(auth, promoted = true)
        }

        if (parsed is ParsedUrl.Https) {
            val primary = policy.evaluatePrimaryDocument(rawUrl)
            if (primary.allowed) {
                close(windowId)
                return Action.RouteToPrimary(primary)
            }
            if (hasUserGesture || w.kind == Kind.AUTH) {
                when (val ext = external.decide(rawUrl, hasUserGesture = true)) {
                    is ExternalRouteDecider.Route.OpenCustomTab -> {
                        close(windowId)
                        return Action.HandoffExternal(ext)
                    }
                    else -> Unit
                }
            }
        }

        close(windowId)
        return Action.BlockAndClose(auth)
    }

    /** Subresources/iframes inside a popup are checked with the same default-deny policy. */
    fun evaluatePopupSubresource(rawUrl: String?): AllowDecision = policy.evaluate(rawUrl, Surface.SUBRESOURCE)
    fun evaluatePopupFrame(rawUrl: String?): AllowDecision = policy.evaluate(rawUrl, Surface.SUBDOCUMENT)

    /** Idempotent single-owner close: only the first caller wins the right to call WebView.destroy(). */
    @Synchronized
    fun close(windowId: Long): Boolean {
        val w = windows[windowId] ?: return false
        if (w.closed) return false
        w.closed = true
        windows.remove(windowId)
        return true
    }

    @Synchronized
    fun closeAll(): List<Long> {
        val ids = windows.keys.toList()
        ids.forEach { close(it) }
        return ids
    }

    @Synchronized
    fun reapExpired(nowMs: Long): List<Long> {
        val expired = windows.values.filter { !it.closed && (nowMs >= expiresAtMs(it) || it.steps >= maxAuthSteps) }.map { it.id }
        expired.forEach { close(it) }
        return expired
    }

    @Synchronized
    fun activeWindows(nowMs: Long): List<WindowState> {
        reapExpired(nowMs)
        return windows.values.filter { !it.closed }.map { it.copy() }
    }

    @Synchronized
    fun snapshot(windowId: Long): WindowState? = windows[windowId]?.takeIf { !it.closed }?.copy()

    companion object {
        /** claude.ai auth / OAuth / connector staging routes that remain in an auth window. */
        fun isFirstPartyAuthOrCallbackPath(path: String): Boolean =
            AUTH_PATH_PREFIXES.any { AllowRule.segmentPrefixMatches(it, path) }

        private val AUTH_PATH_PREFIXES = listOf(
            "/login",
            "/oauth",
            "/api/auth",
            "/api/oauth",
            "/api/mcp/auth",
            "/api/mcp/auth_callback", // bundle route literal; segment-pinned (not /api/mcp/auth_callback_evil)
            "/api/challenge_redirect",
            "/connect/login",
            "/log-in",
        )
    }
}
