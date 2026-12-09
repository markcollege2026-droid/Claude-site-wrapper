package app.claudewrapper.locked.handoff

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.net.toUri
import app.claudewrapper.locked.R
import app.claudewrapper.locked.policy.ExternalRouteDecider
import app.claudewrapper.locked.policy.ParsedUrl

/**
 * Explicit, gesture-gated Custom Tab / browser handoff (F-11). No `Activity.startActivity*`
 * overrides exist anywhere; only allowlisted `Route.OpenCustomTab` URLs reach this class.
 */
class ExternalHandoffLauncher(
    private val context: Context,
    private val onNotice: (String) -> Unit,
    private val minIntervalMs: Long = 500L,
) {
    private var lastLaunchAtMs = -minIntervalMs

    fun launch(route: ExternalRouteDecider.Route.OpenCustomTab, hasUserGesture: Boolean): Boolean {
        if (!hasUserGesture) return false
        val now = SystemClock.elapsedRealtime()
        if (now - lastLaunchAtMs < minIntervalMs) return false

        // Re-parse defensively: only canonical ASCII https :443 without userinfo/query-leak tricks.
        val parsed = ParsedUrl.parse(route.canonicalHttpsUrl) as? ParsedUrl.Https ?: return false
        if (!parsed.isSecureWeb) return false
        if (parsed.host == PLAY_HOST && !isOfficialClaudePlayListing(parsed)) return false

        lastLaunchAtMs = now
        // Intent data Uri built ONLY after strict ParsedUrl validation above (never used for policy).
        val uri = route.canonicalHttpsUrl.toUri()
        return try {
            val customTabs = CustomTabsIntent.Builder()
                .setShowTitle(true)
                .setUrlBarHidingEnabled(true)
                .setShareState(CustomTabsIntent.SHARE_STATE_OFF)
                .build()
            customTabs.intent.addCategory(Intent.CATEGORY_BROWSABLE)
            customTabs.launchUrl(context, uri)
            true
        } catch (_: ActivityNotFoundException) {
            launchBrowsableBrowser(uri)
        } catch (_: SecurityException) {
            launchBrowsableBrowser(uri)
        }
    }

    private fun launchBrowsableBrowser(uri: Uri): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        val resolved = context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        if (resolved == null) {
            onNotice(context.getString(R.string.notice_no_browser))
            return false
        }
        return try {
            context.startActivity(intent)
            true
        } catch (_: RuntimeException) {
            onNotice(context.getString(R.string.notice_no_browser))
            false
        }
    }

    companion object {
        private const val PLAY_HOST = "play.google.com"
        private const val OFFICIAL_CLAUDE_PACKAGE = "com.anthropic.claude"

        /** Play Store handoff is restricted to the official Anthropic Claude package id. */
        fun isOfficialClaudePlayListing(url: ParsedUrl.Https): Boolean {
            if (url.host != PLAY_HOST || !url.path.startsWith("/store/apps/details")) return false
            val ids = url.rawQuery.orEmpty().split('&')
                .filter { it.substringBefore('=') == "id" }
                .map { ParsedUrl.percentDecodeLenient(it.substringAfter('=', ""), 1) }
            return ids.size == 1 && ids[0] == OFFICIAL_CLAUDE_PACKAGE
        }
    }
}
