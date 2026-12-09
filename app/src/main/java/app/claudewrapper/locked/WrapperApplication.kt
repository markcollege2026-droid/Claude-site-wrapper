package app.claudewrapper.locked

import android.app.Activity
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebView
import androidx.core.content.ContextCompat
import app.claudewrapper.locked.net.EgressProxy
import app.claudewrapper.locked.net.ProxyBinding
import app.claudewrapper.locked.policy.ClaudeAllowlist
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Process-scoped owner of [EgressProxy] and [ProxyBinding] (F-02, F-09) plus foreground/screen-off
 * signals for the optional background app lock. Keeps no page content and logs no raw URLs (F-08).
 */
class WrapperApplication : Application(), Application.ActivityLifecycleCallbacks {

    interface ProxyListener {
        fun onProxyState(state: ProxyBinding.State)
    }

    lateinit var egressProxy: EgressProxy
        private set
    lateinit var proxyBinding: ProxyBinding
        private set

    private val mainHandler = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArrayList<ProxyListener>()
    private val started = AtomicBoolean(false)

    @Volatile
    var startedActivityCount: Int = 0
        private set

    @Volatile
    var lastBackgroundedAtMs: Long = 0L
        private set

    @Volatile
    var screenOffLockRequested: Boolean = false
        private set

    private var screenReceiverRegistered = false
    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                screenOffLockRequested = true
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        // First-party session cookies persist across launches; per-WebView third-party cookies are
        // explicitly disabled in WebViewHardener unless a rule proves otherwise (F-06).
        CookieManager.getInstance().setAcceptCookie(true)

        egressProxy = EgressProxy(ClaudeAllowlist.policy)
        proxyBinding = ProxyBinding(this)
        registerActivityLifecycleCallbacks(this)
        runCatching {
            ContextCompat.registerReceiver(
                this,
                screenOffReceiver,
                IntentFilter(Intent.ACTION_SCREEN_OFF),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            screenReceiverRegistered = true
        }
        ensureProxyStarted()
    }

    fun addProxyListener(listener: ProxyListener) {
        listeners.add(listener)
        val s = proxyBinding.state
        if (s is ProxyBinding.State.Bound || s is ProxyBinding.State.Failed) {
            mainHandler.post { listener.onProxyState(s) }
        }
    }

    fun removeProxyListener(listener: ProxyListener) {
        listeners.remove(listener)
    }

    /** Idempotent: binds loopback socket once and applies ProxyController override with no DIRECT rule. */
    fun ensureProxyStarted() {
        val initial = proxyBinding.state
        if (started.get() && (initial is ProxyBinding.State.Bound || initial is ProxyBinding.State.Applying)) return
        Thread({
            val port = try {
                egressProxy.start()
            } catch (_: IOException) {
                -1
            } catch (_: IllegalStateException) {
                -1
            }
            mainHandler.post {
                if (port <= 0) {
                    proxyBinding.invalidate("LOOPBACK_BIND_FAILED")
                    val failed = proxyBinding.state
                    listeners.forEach { it.onProxyState(failed) }
                    return@post
                }
                started.set(true)
                proxyBinding.bindLoopback(port) { state ->
                    listeners.forEach { it.onProxyState(state) }
                }
            }
        }, "claude-proxy-bootstrap").apply { isDaemon = true; start() }
    }

    fun consumeScreenOffLockRequest(): Boolean {
        val v = screenOffLockRequested
        screenOffLockRequested = false
        return v
    }

    /** Called after a successful device-credential unlock so the prior background stay no longer counts. */
    fun markSessionUnlocked() {
        lastBackgroundedAtMs = 0L
    }

    fun nowMs(): Long = android.os.SystemClock.elapsedRealtime()

    override fun onActivityStarted(activity: Activity) {
        startedActivityCount++
    }

    override fun onActivityStopped(activity: Activity) {
        startedActivityCount = (startedActivityCount - 1).coerceAtLeast(0)
        if (startedActivityCount == 0) {
            lastBackgroundedAtMs = nowMs()
            CookieManager.getInstance().flush()
        }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

    override fun onActivityDestroyed(activity: Activity) {
        if (activity.isFinishing && startedActivityCount == 0) CookieManager.getInstance().flush()
    }

    override fun onTerminate() {
        // Not called on production devices; real socket teardown is exercised in EgressProxyTest.
        if (screenReceiverRegistered) runCatching { unregisterReceiver(screenOffReceiver) }
        runCatching { egressProxy.close() }
        super.onTerminate()
    }
}
