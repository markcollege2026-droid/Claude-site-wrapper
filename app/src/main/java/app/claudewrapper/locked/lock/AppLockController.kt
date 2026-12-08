package app.claudewrapper.locked.lock

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import app.claudewrapper.locked.R
import app.claudewrapper.locked.WrapperApplication

/**
 * Optional background lock backed by Android's device screen lock (KeyguardManager), never a
 * SharedPreferences PIN. When enabled, FLAG_SECURE also hides content from Recents/screenshots.
 */
class AppLockController(
    private val activity: ComponentActivity,
    private val app: WrapperApplication,
    private val overlayContainer: FrameLayout,
    private val onNotice: (String) -> Unit,
) {
    private val prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val decider = AppLockDecider()
    private val keyguard = activity.getSystemService(KeyguardManager::class.java)

    var isEnabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, false) && keyguard?.isDeviceSecure == true
        private set(value) = prefs.edit { putBoolean(KEY_ENABLED, value) }

    @Volatile
    var unlockedThisSession: Boolean = false
        private set

    private var coldStart = true
    private var authInFlight = false
    private var shield: View? = null

    private val unlockLauncher: ActivityResultLauncher<Intent> =
        activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            authInFlight = false
            if (result.resultCode == Activity.RESULT_OK) {
                unlock()
            } else {
                // Remain locked behind an opaque non-dismissible shield.
                showShield()
                onNotice(activity.getString(R.string.lock_cancelled))
            }
        }

    fun evaluateGate() {
        applySecureFlag()
        if (!isEnabled) {
            hideShield()
            return
        }
        val bg = app.lastBackgroundedAtMs.takeIf { app.startedActivityCount <= 1 && it > 0L }
        val screenOff = app.consumeScreenOffLockRequest()
        val gate = decider.gateOnStart(
            enabled = true,
            deviceSecure = keyguard?.isDeviceSecure == true,
            coldStart = coldStart,
            unlockedThisSession = unlockedThisSession,
            backgroundedAtMs = bg,
            nowMs = app.nowMs(),
            screenOffSinceUnlock = screenOff,
        )
        coldStart = false
        if (gate == AppLockDecider.Gate.REQUIRE_UNLOCK) {
            unlockedThisSession = false
            showShield()
            launchUnlock()
        } else {
            hideShield()
        }
    }

    fun toggle(): Boolean {
        if (isEnabled) {
            isEnabled = false
            applySecureFlag()
            hideShield()
            onNotice(activity.getString(R.string.lock_disabled))
            return false
        }
        if (keyguard?.isDeviceSecure != true) {
            onNotice(activity.getString(R.string.lock_needs_device_lock))
            return false
        }
        isEnabled = true
        unlockedThisSession = true // enabling user just interacted inside an unlocked session
        applySecureFlag()
        onNotice(activity.getString(R.string.lock_enabled))
        return true
    }

    fun onResume() {
        if (isEnabled && unlockedThisSession && app.consumeScreenOffLockRequest()) {
            unlockedThisSession = false
            showShield()
            launchUnlock()
        } else {
            applySecureFlag()
        }
    }

    fun onPause() {
        // Do not auto-dismiss system credential UI; shield stays opaque underneath.
        applySecureFlag()
    }

    fun onDestroy() {
        authInFlight = false
    }

    private fun unlock() {
        unlockedThisSession = true
        app.consumeScreenOffLockRequest()
        app.lastBackgroundedAtMs = 0L
        hideShield()
    }

    private fun applySecureFlag() {
        if (isEnabled) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    private fun launchUnlock() {
        if (authInFlight) return
        val km = keyguard ?: return
        val intent = km.createConfirmDeviceCredentialIntent(
            activity.getString(R.string.lock_title),
            activity.getString(R.string.lock_body),
        )
        if (intent == null) {
            isEnabled = false
            applySecureFlag()
            hideShield()
            onNotice(activity.getString(R.string.lock_needs_device_lock))
            return
        }
        authInFlight = true
        runCatching { unlockLauncher.launch(intent) }
            .onFailure {
                authInFlight = false
                showShield()
            }
    }

    private fun showShield() {
        if (shield != null) return
        val ctx = activity
        val bg = ContextCompat.getColor(
            ctx,
            if (isNightMode()) R.color.surface_dark else R.color.surface_light,
        )
        val fg = ContextCompat.getColor(
            ctx,
            if (isNightMode()) R.color.on_surface_dark else R.color.on_surface_light,
        )
        val dp = ctx.resources.displayMetrics.density
        val column = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER
            setPadding((24 * dp).toInt(), (24 * dp).toInt(), (24 * dp).toInt(), (24 * dp).toInt())
            setBackgroundColor(bg)
            isClickable = true
            isFocusable = true
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        }
        val title = TextView(ctx).apply {
            text = ctx.getString(R.string.lock_title)
            textSize = 22f
            setTextColor(fg)
        }
        val body = TextView(ctx).apply {
            text = ctx.getString(R.string.lock_body)
            textSize = 14f
            setTextColor(fg)
            setPadding(0, (8 * dp).toInt(), 0, (20 * dp).toInt())
        }
        val button = Button(ctx).apply {
            text = ctx.getString(R.string.lock_unlock_action)
            setOnClickListener { launchUnlock() }
        }
        column.addView(title)
        column.addView(body)
        column.addView(button)
        overlayContainer.addView(
            column,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        overlayContainer.bringChildToFront(column)
        shield = column
    }

    private fun hideShield() {
        shield?.let { overlayContainer.removeView(it) }
        shield = null
    }

    private fun isNightMode(): Boolean {
        val mask = activity.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
        return mask == android.content.res.Configuration.UI_MODE_NIGHT_YES
    }

    companion object {
        private const val PREFS = "wrapper_app_lock"
        private const val KEY_ENABLED = "enabled"
    }
}
