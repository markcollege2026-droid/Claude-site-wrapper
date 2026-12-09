package app.claudewrapper.locked.net

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import java.util.concurrent.atomic.AtomicInteger

/**
 * Applies the loopback-only proxy override to Android System WebView (F-02, F-09).
 *
 * There is NO direct-network fallback: if `PROXY_OVERRIDE` is unsupported, binding throws, or the
 * callback does not arrive within [timeoutMs], state becomes [State.Failed] and callers must keep
 * WebView loads blocked rather than loading directly.
 */
class ProxyBinding(
    context: Context,
    private val mainHandler: Handler = Handler(Looper.getMainLooper()),
    private val timeoutMs: Long = 8_000L,
) {
    private val appContext = context.applicationContext
    private val generation = AtomicInteger(0)

    sealed interface State {
        data object Idle : State
        data class Applying(val port: Int) : State
        data class Bound(val port: Int) : State
        data class Failed(val reason: String) : State
    }

    @Volatile
    var state: State = State.Idle
        private set

    val isReady: Boolean get() = state is State.Bound

    /** Always invokes [onState] on the main thread when state settles (including if already settled). */
    @SuppressLint("RequiresFeature") // PROXY_OVERRIDE is checked below BEFORE ProxyController.getInstance().
    @Synchronized
    fun bindLoopback(port: Int, onState: (State) -> Unit) {
        require(port in 1..65535) { "Invalid loopback port" }
        when (val current = state) {
            is State.Bound -> {
                if (current.port == port) {
                    mainHandler.post { onState(current) }
                    return
                }
            }
            is State.Applying -> if (current.port == port) return
            else -> Unit
        }

        if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
            val failed = State.Failed("PROXY_OVERRIDE_UNSUPPORTED")
            state = failed
            mainHandler.post { onState(failed) }
            return
        }

        val applying = State.Applying(port)
        state = applying
        val gen = generation.incrementAndGet()
        val controller = ProxyController.getInstance()
        val executor = ContextCompat.getMainExecutor(appContext)

        // Single loopback rule; empty bypass list (Builder default); no ProxyConfig.addDirect() anywhere.
        val config = ProxyConfig.Builder().addProxyRule("127.0.0.1:$port").build()
        val timeoutTask = Runnable {
            if (gen == generation.get() && state is State.Applying) {
                val failed = State.Failed("PROXY_BIND_TIMEOUT")
                state = failed
                onState(failed)
            }
        }

        try {
            controller.setProxyOverride(
                config,
                executor,
                Runnable {
                    mainHandler.removeCallbacks(timeoutTask)
                    if (gen != generation.get()) return@Runnable
                    val bound = State.Bound(port)
                    state = bound
                    onState(bound)
                },
            )
            mainHandler.postDelayed(timeoutTask, timeoutMs)
        } catch (t: Throwable) {
            mainHandler.removeCallbacks(timeoutTask)
            val failed = State.Failed("PROXY_BIND_FAILED:${t.javaClass.simpleName.take(40)}")
            state = failed
            mainHandler.post { onState(failed) }
        }
    }

    /** Test / teardown hook. Does not clear WebView override to DIRECT; callers keep loads blocked. */
    @Synchronized
    fun invalidate(reason: String) {
        generation.incrementAndGet()
        state = State.Failed(reason.take(64))
    }
}
