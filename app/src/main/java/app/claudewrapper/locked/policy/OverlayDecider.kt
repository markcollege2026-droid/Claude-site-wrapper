package app.claudewrapper.locked.policy

/**
 * Pure state decider for main-frame blocking overlays and bounded recovery (F-07, F-13).
 *
 * Invariants:
 * - Main-frame policy, TLS, Safe Browsing, proxy, and unrecovered network failures can never be
 *   dismissed to reveal an unverified or failed document.
 * - Only [UrlSanitizer.forDisplay] output reaches the UI model (never raw query/fragment/userinfo).
 * - Automatic recovery never runs while a blocking overlay covers an unverified main frame, and is
 *   capped per main-frame navigation generation.
 */
object OverlayDecider {
    const val MAX_AUTO_RECOVERY_ATTEMPTS = 2

    enum class FailureKind {
        POLICY_DENIED,
        TLS_ERROR,
        SAFE_BROWSING,
        PROXY_UNAVAILABLE,
        HTTP_OR_NETWORK_FAILURE,
    }

    enum class PrimaryAction { RETURN_HOME, RETRY_VERIFIED, NONE }

    data class OverlayModel(
        val visible: Boolean,
        val kind: FailureKind?,
        val reasonCode: String,
        val safeDisplayUrl: String,
        val canonicalHost: String?,
        val canDismiss: Boolean,
        val primaryAction: PrimaryAction,
    ) {
        init {
            require(!visible || !canDismiss) { "Blocking main-frame overlay must never be dismissible" }
        }

        companion object {
            val Hidden = OverlayModel(
                visible = false,
                kind = null,
                reasonCode = "OK",
                safeDisplayUrl = "",
                canonicalHost = null,
                canDismiss = false,
                primaryAction = PrimaryAction.NONE,
            )
        }
    }

    fun forMainFrameFailure(
        kind: FailureKind,
        rawUrl: String?,
        reasonCode: String,
        recoveryAttempts: Int,
        hasVerifiedCurrentPage: Boolean,
    ): OverlayModel {
        val safe = UrlSanitizer.forDisplay(rawUrl)
        val host = (ParsedUrl.parse(rawUrl) as? ParsedUrl.Https)?.host
        val retryable = kind == FailureKind.HTTP_OR_NETWORK_FAILURE &&
            recoveryAttempts < MAX_AUTO_RECOVERY_ATTEMPTS &&
            hasVerifiedCurrentPage
        return OverlayModel(
            visible = true,
            kind = kind,
            reasonCode = safeReason(reasonCode),
            safeDisplayUrl = safe,
            canonicalHost = host,
            canDismiss = false,
            primaryAction = if (retryable) PrimaryAction.RETRY_VERIFIED else PrimaryAction.RETURN_HOME,
        )
    }

    /**
     * Returns true only when an automatic reload of a *verified* first-party page is permitted.
     * A visible blocking overlay over an unverified main frame always returns false (F-07).
     */
    fun shouldAutoRecover(
        overlay: OverlayModel,
        currentUrl: String?,
        recoveryAttempts: Int,
        backNavigator: BackNavigator,
        proxyReady: Boolean,
    ): Boolean {
        if (!proxyReady) return false
        if (overlay.visible && !backNavigator.isVerifiedPrimary(currentUrl)) return false
        if (recoveryAttempts >= MAX_AUTO_RECOVERY_ATTEMPTS) return false
        return backNavigator.isVerifiedPrimary(currentUrl)
    }

    private fun safeReason(code: String): String =
        code.take(80).map { ch -> if (ch.isLetterOrDigit() || ch in "_-:.") ch else '-' }.joinToString("")
}
