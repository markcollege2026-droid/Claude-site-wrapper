# Instrumented (emulator) test report

Run [48168772885](https://github.com/markcollege2026-droid/Claude-site-wrapper/actions/runs/48168772885).

**7 test cases, 3 failed.**

| class | test | result |
| --- | --- | --- |
| `AllowlistInstrumentedTest` | `productionPolicyMatchesTheBuild` | pass |
| `AllowlistInstrumentedTest` | `realWebViewIsConfiguredTheHardenedWay` | pass |
| `AllowlistInstrumentedTest` | `appStartsAndTheNetworkGuardIsInstalled` | pass |
| `AllowlistInstrumentedTest` | `metricsAreRecordedOnDevice` | pass |
| `LivePageTest` | `nonAllowListedUrlDoesNotLoad` | FAIL |
| `LivePageTest` | `longChatScrollingWorks` | FAIL |
| `LivePageTest` | `claudeAiLoadsInAppAndStaysOnAnAllowListedOrigin` | FAIL |

## Failures

### `nonAllowListedUrlDoesNotLoad`

```

java.lang.AssertionError: a non-allow-listed URL must never become the visible page, was https://example.com/
at org.junit.Assert.fail(Assert.java:89)
at org.junit.Assert.assertTrue(Assert.java:42)
at org.junit.Assert.assertFalse(Assert.java:65)
at app.claudewebview.locked.LivePageTest.nonAllowListedUrlDoesNotLoad(LivePageTest.java:162)

```

### `longChatScrollingWorks`

```

java.lang.RuntimeException: java.lang.Throwable: A WebView method was called on thread 'Instr: androidx.test.runner.AndroidJUnitRunner'. All WebView methods must be called on the same thread. (Expected Looper Looper (main, tid 2) {803c70} called on null, FYI main Looper is Looper (main, tid 2) {803c70})
at android.webkit.WebView.checkThread(WebView.java:2626)
at android.webkit.WebView.evaluateJavascript(WebView.java:892)
at app.claudewebview.locked.LivePageTest.evaluate(LivePageTest.java:46)
at app.claudewebview.locked.LivePageTest.awaitLoaded(LivePageTest.java:85)
at app.claudewebview.locked.LivePageTest.longChatScrollingWorks(LivePageTest.java:178)
... 32 trimmed
Caused by: java.lang.Throwable: A WebView method was called on thread 'Instr: androidx.test.runner.AndroidJUnitRunner'. All WebView methods must be called on the same thread. (Expected Looper Looper (main, tid 2) {803c70} called on null, FYI main Looper is Looper (main, tid 2) {803c70})
at android.webkit.WebView.checkThread(WebView.java:2621)
... 37 more

```

### `claudeAiLoadsInAppAndStaysOnAnAllowListedOrigin`

```

java.lang.RuntimeException: java.lang.Throwable: A WebView method was called on thread 'Instr: androidx.test.runner.AndroidJUnitRunner'. All WebView methods must be called on the same thread. (Expected Looper Looper (main, tid 2) {803c70} called on null, FYI main Looper is Looper (main, tid 2) {803c70})
at android.webkit.WebView.checkThread(WebView.java:2626)
at android.webkit.WebView.evaluateJavascript(WebView.java:892)
at app.claudewebview.locked.LivePageTest.evaluate(LivePageTest.java:46)
at app.claudewebview.locked.LivePageTest.awaitLoaded(LivePageTest.java:85)
at app.claudewebview.locked.LivePageTest.claudeAiLoadsInAppAndStaysOnAnAllowListedOrigin(LivePageTest.java:127)
... 32 trimmed
Caused by: java.lang.Throwable: A WebView method was called on thread 'Instr: androidx.test.runner.AndroidJUnitRunner'. All WebView methods must be called on the same thread. (Expected Looper Looper (main, tid 2) {803c70} called on null, FYI main Looper is Looper (main, tid 2) {803c70})
at android.webkit.WebView.checkThread(WebView.java:2621)
... 37 more

```

## Screenshots

