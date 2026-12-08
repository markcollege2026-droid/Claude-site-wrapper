package app.claudewebview.locked.web;

import android.os.Build;
import android.webkit.WebView;

import org.chromium.support_lib_boundary.ProxyControllerBoundaryInterface;
import org.chromium.support_lib_boundary.WebViewProviderFactoryBoundaryInterface;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.concurrent.Executor;

/**
 * Installs a process-wide proxy override in the WebView renderer through the support-library
 * boundary - the same contract {@code androidx.webkit.ProxyController} drives, implemented here
 * directly so the app has no androidx dependency.
 *
 * <p>The path mirrors androidx's {@code ProxyControllerImpl}: fetch the glue class
 * {@code org.chromium.support_lib_glue.SupportLibReflectionUtil} <em>from the WebView APK's own
 * class loader</em> (a framework class loader on API 28+, the hidden {@code WebView.getFactory()}
 * before that), ask it for the provider factory {@code InvocationHandler}, expose that handler as a
 * {@link WebViewProviderFactoryBoundaryInterface} proxy, check that the build reports
 * {@code PROXY_OVERRIDE}, then reach the proxy controller through {@code getProxyController()} and
 * call {@code setProxyOverride(rules, bypassRules, listener, executor)}. Every step that can fail
 * - old WebView, missing glue class, unsupported feature - resolves to "not supported", and
 * {@link app.claudewebview.locked.web.EgressGuard} fails closed rather than loading a page it
 * cannot see.</p>
 */
final class WebViewProxyOverride {

    private static final String TAG = "ClaudeWebViewLocked";

    private static final String GLUE_CLASS =
            "org.chromium.support_lib_glue.SupportLibReflectionUtil";
    /** Feature name prefix reported by WebView for the proxy override (e.g. {@code "PROXY_OVERRIDE:3"}). */
    private static final String PROXY_OVERRIDE_PREFIX = "PROXY_OVERRIDE";

    private static final Object LOCK = new Object();
    private static boolean resolved;
    private static WebViewProviderFactoryBoundaryInterface factory;
    private static String unsupportedReason = "not resolved yet";

    private WebViewProxyOverride() {
    }

    /** True when this WebView build can take a proxy override. */
    static boolean isSupported() {
        ensureResolved();
        synchronized (LOCK) {
            return factory != null;
        }
    }

    /** Why the override is unavailable (empty when {@link #isSupported()}). */
    static String unsupportedReason() {
        ensureResolved();
        synchronized (LOCK) {
            return factory == null ? unsupportedReason : "";
        }
    }

    /**
     * Point every connection of every WebView in this process at {@code proxyRules}, removing the
     * implicit bypass rules so loopback/link-local destinations are governed too. The listener is
     * run on {@code executor} once Chromium has switched over.
     */
    static void setProxyOverride(String[][] proxyRules, String[] bypassRules, Executor executor,
            Runnable listener) {
        WebViewProviderBridge bridge = resolve();
        InvocationHandler controllerHandler = bridge.factory.getProxyController();
        if (controllerHandler == null) {
            throw new IllegalStateException("WebView returned no proxy controller");
        }
        ProxyControllerBoundaryInterface controller =
                (ProxyControllerBoundaryInterface) Proxy.newProxyInstance(
                        WebViewProxyOverride.class.getClassLoader(),
                        new Class<?>[] {ProxyControllerBoundaryInterface.class},
                        controllerHandler);
        controller.setProxyOverride(proxyRules, bypassRules, listener, executor);
    }

    private static final class WebViewProviderBridge {
        final WebViewProviderFactoryBoundaryInterface factory;

        WebViewProviderBridge(WebViewProviderFactoryBoundaryInterface factory) {
            this.factory = factory;
        }
    }

    private static WebViewProviderBridge resolve() {
        ensureResolved();
        synchronized (LOCK) {
            if (factory == null) {
                throw new IllegalStateException(unsupportedReason);
            }
            return new WebViewProviderBridge(factory);
        }
    }

    private static void ensureResolved() {
        synchronized (LOCK) {
            if (resolved) {
                return;
            }
            resolved = true;
            try {
                InvocationHandler glueHandler = fetchFactoryHandler();
                WebViewProviderFactoryBoundaryInterface candidate =
                        (WebViewProviderFactoryBoundaryInterface) Proxy.newProxyInstance(
                                WebViewProxyOverride.class.getClassLoader(),
                                new Class<?>[] {WebViewProviderFactoryBoundaryInterface.class},
                                glueHandler);
                String[] features = candidate.getSupportedFeatures();
                boolean proxyOverride = false;
                if (features != null) {
                    for (String feature : features) {
                        if (feature != null && feature.startsWith(PROXY_OVERRIDE_PREFIX)) {
                            proxyOverride = true;
                            break;
                        }
                    }
                }
                if (proxyOverride) {
                    factory = candidate;
                    unsupportedReason = "";
                } else {
                    unsupportedReason = "WebView does not support PROXY_OVERRIDE";
                }
            } catch (Throwable t) {
                unsupportedReason = "no support-library proxy hook ("
                        + t.getClass().getSimpleName() + ")";
            }
        }
    }

    /** The provider factory {@code InvocationHandler}, reached through the glue class. */
    private static InvocationHandler fetchFactoryHandler() throws Exception {
        ClassLoader webViewClassLoader = webViewClassLoader();
        Class<?> glueClass = Class.forName(GLUE_CLASS, false, webViewClassLoader);
        Method create = glueClass.getDeclaredMethod("createWebViewProviderFactory");
        create.setAccessible(true);
        Object result = create.invoke(null);
        if (!(result instanceof InvocationHandler)) {
            throw new IllegalStateException("unexpected glue result: "
                    + (result == null ? "null" : result.getClass().getName()));
        }
        return (InvocationHandler) result;
    }

    /**
     * Class loader that owns the WebView implementation classes. API 28+: the public
     * {@link WebView#getWebViewClassLoader()}. Before that: the hidden {@code WebView.getFactory()}
     * (same approach androidx's ApiHelperForP/ApiHelperForM use; pre-P devices enforce no hidden-API
     * policy, so the reflective path is unrestricted there).
     */
    private static ClassLoader webViewClassLoader() throws Exception {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Method method = WebView.class.getMethod("getWebViewClassLoader");
            Object loader = method.invoke(null);
            if (loader instanceof ClassLoader) {
                return (ClassLoader) loader;
            }
            throw new IllegalStateException("WebView class loader unavailable");
        }
        Method method = WebView.class.getDeclaredMethod("getFactory");
        method.setAccessible(true);
        Object webViewFactory = method.invoke(null);
        return webViewFactory.getClass().getClassLoader();
    }
}
