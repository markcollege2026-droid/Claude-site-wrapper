package app.claudewrapper.locked.policy

import java.util.ArrayDeque

/**
 * Rate-limited, host-verified JS alert/confirm/prompt admission (F-15).
 *
 * Every refused or dismissed dialog must have its `JsResult.cancel()` called by the caller exactly
 * once; [onTeardown] invalidates pending state so no renderer waits on a dead Activity.
 */
class JsDialogPolicy(
    private val maxDialogsPerWindow: Int = 3,
    private val windowMs: Long = 30_000L,
    private val maxMessageChars: Int = 300,
    private val maxDialogsPerPage: Int = 5,
) {
    sealed interface Decision {
        val reason: String

        data class Show(val canonicalHost: String, val boundedMessage: String) : Decision {
            override val reason: String get() = "ALLOW:js-dialog"
        }

        data class Cancel(override val reason: String) : Decision
    }

    private val recentTimestamps = ArrayDeque<Long>()
    private var shownThisPage = 0
    private var openDialog = false

    @Synchronized
    fun onPageChanged() {
        shownThisPage = 0
        recentTimestamps.clear()
        openDialog = false
    }

    @Synchronized
    fun evaluate(
        rawPageUrl: String?,
        rawMessage: String?,
        nowMs: Long,
        verifiedHost: (String) -> Boolean,
    ): Decision {
        val parsed = ParsedUrl.parse(rawPageUrl) as? ParsedUrl.Https
            ?: return Decision.Cancel("CANCEL:unverified-page-url")
        if (!verifiedHost(parsed.host)) return Decision.Cancel("CANCEL:host-not-verified-for-dialogs")
        if (openDialog) return Decision.Cancel("CANCEL:dialog-already-open")
        if (shownThisPage >= maxDialogsPerPage) return Decision.Cancel("CANCEL:page-dialog-cap")

        while (recentTimestamps.isNotEmpty() && nowMs - recentTimestamps.first() >= windowMs) {
            recentTimestamps.removeFirst()
        }
        if (recentTimestamps.size >= maxDialogsPerWindow) {
            return Decision.Cancel("CANCEL:dialog-rate-limited")
        }

        recentTimestamps.addLast(nowMs)
        shownThisPage++
        openDialog = true
        val msg = (rawMessage ?: "")
            .replace(Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F\\u007F]"), " ")
            .take(maxMessageChars)
        return Decision.Show(parsed.host, msg)
    }

    /** Called when the dialog completes (either button, back, cancel, or Activity stop). */
    @Synchronized
    fun onDialogFinished() {
        openDialog = false
    }

    /** Activity pause/destroy: caller cancels any open `JsResult`, then resets open state. */
    @Synchronized
    fun onTeardown() {
        openDialog = false
    }

    @Synchronized
    fun isDialogOpen(): Boolean = openDialog
}
