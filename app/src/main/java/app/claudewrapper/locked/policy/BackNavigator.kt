package app.claudewrapper.locked.policy

/**
 * Primary-WebView back / restore / reload decider (F-13).
 * Always uses PRIMARY_DOCUMENT checks; never calls WebView.clearHistory().
 */
class BackNavigator(
    private val policy: UrlPolicy,
    val homeUrl: String,
) {
    sealed interface Decision {
        data object GoBack : Decision
        data class LoadVerified(val url: String, val reason: String) : Decision
        data object Finish : Decision
    }

    fun onBack(currentUrl: String?, candidateBackUrl: String?, hasWebBackForwardItem: Boolean): Decision {
        val current = policy.evaluatePrimaryDocument(currentUrl)
        if (current.denied) return Decision.LoadVerified(homeUrl, "current-unverified-reset-home")
        if (!hasWebBackForwardItem || candidateBackUrl == null) return Decision.Finish
        val target = policy.evaluatePrimaryDocument(candidateBackUrl)
        return if (target.allowed) Decision.GoBack else Decision.LoadVerified(homeUrl, "back-target-denied:${target.reason}")
    }

    fun verifiedForLoadOrRestore(candidate: String?): String =
        if (policy.evaluatePrimaryDocument(candidate).allowed) candidate!! else homeUrl

    fun isVerifiedPrimary(url: String?): Boolean = policy.evaluatePrimaryDocument(url).allowed
}
