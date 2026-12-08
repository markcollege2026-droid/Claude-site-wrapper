# Instrumented (emulator) test report

Run [48170553966](https://github.com/markcollege2026-droid/Claude-site-wrapper/actions/runs/48170553966).

**7 test cases, 2 failed.**

| class | test | result |
| --- | --- | --- |
| `AllowlistInstrumentedTest` | `productionPolicyMatchesTheBuild` | pass |
| `AllowlistInstrumentedTest` | `realWebViewIsConfiguredTheHardenedWay` | pass |
| `AllowlistInstrumentedTest` | `appStartsAndTheNetworkGuardIsInstalled` | pass |
| `AllowlistInstrumentedTest` | `metricsAreRecordedOnDevice` | pass |
| `LivePageTest` | `nonAllowListedUrlDoesNotLoad` | FAIL |
| `LivePageTest` | `longChatScrollingWorks` | pass |
| `LivePageTest` | `claudeAiLoadsInAppAndStaysOnAnAllowListedOrigin` | FAIL |

## Failures

### `nonAllowListedUrlDoesNotLoad`

```

java.lang.RuntimeException: This method can not be called from the main application thread
at android.app.Instrumentation.validateNotAppThread(Instrumentation.java:2276)
at android.app.Instrumentation.runOnMainSync(Instrumentation.java:471)
at androidx.test.runner.MonitoringInstrumentation.runOnMainSync(MonitoringInstrumentation.java:485)
at app.claudewebview.locked.LivePageTest.saveScreenshot(LivePageTest.java:97)
at app.claudewebview.locked.LivePageTest.lambda$nonAllowListedUrlDoesNotLoad$6(LivePageTest.java:233)
at app.claudewebview.locked.LivePageTest$$ExternalSyntheticLambda7.perform(D8$$SyntheticClass:0)
at androidx.test.core.app.ActivityScenario.lambda$onActivity$2$androidx-test-core-app-ActivityScenario(ActivityScenario.java:794)
at androidx.test.core.app.ActivityScenario$$ExternalSyntheticLambda2.run(D8$$SyntheticClass:0)
at java.util.concurrent.Executors$RunnableAdapter.call(Executors.java:487)
at java.util.concurrent.FutureTask.run(FutureTask.java:264)
at android.app.Instrumentation$SyncRunnable.run(Instrumentation.java:2420)
at android.os.Handler.handleCallback(Handler.java:958)
at android.os.Handler.dispatchMessage(Handler.java:99)
at android.os.Looper.loopOnce(Looper.java:205)
at android.os.Looper.loop(Looper.java:294)
at android.app.ActivityThread.main(ActivityThread.java:8177)
at java.lang.reflect.Method.invoke(Native Method)
at com.android.internal.os.RuntimeInit$MethodAndArgsCaller.run(RuntimeInit.java:552)
at com.android.internal.os.ZygoteInit.main(ZygoteI
```

### `claudeAiLoadsInAppAndStaysOnAnAllowListedOrigin`

```

java.lang.RuntimeException: This method can not be called from the main application thread
at android.app.Instrumentation.validateNotAppThread(Instrumentation.java:2276)
at android.app.Instrumentation.runOnMainSync(Instrumentation.java:471)
at androidx.test.runner.MonitoringInstrumentation.runOnMainSync(MonitoringInstrumentation.java:485)
at app.claudewebview.locked.LivePageTest.saveScreenshot(LivePageTest.java:97)
at app.claudewebview.locked.LivePageTest.lambda$claudeAiLoadsInAppAndStaysOnAnAllowListedOrigin$2(LivePageTest.java:175)
at app.claudewebview.locked.LivePageTest$$ExternalSyntheticLambda3.perform(D8$$SyntheticClass:0)
at androidx.test.core.app.ActivityScenario.lambda$onActivity$2$androidx-test-core-app-ActivityScenario(ActivityScenario.java:794)
at androidx.test.core.app.ActivityScenario$$ExternalSyntheticLambda2.run(D8$$SyntheticClass:0)
at java.util.concurrent.Executors$RunnableAdapter.call(Executors.java:487)
at java.util.concurrent.FutureTask.run(FutureTask.java:264)
at android.app.Instrumentation$SyncRunnable.run(Instrumentation.java:2420)
at android.os.Handler.handleCallback(Handler.java:958)
at android.os.Handler.dispatchMessage(Handler.java:99)
at android.os.Looper.loopOnce(Looper.java:205)
at android.os.Looper.loop(Looper.java:294)
at android.app.ActivityThread.main(ActivityThread.java:8177)
at java.lang.reflect.Method.invoke(Native Method)
at com.android.internal.os.RuntimeInit$MethodAndArgsCaller.run(RuntimeInit.java:552)
at com.android.internal.os.Zygo
```

## Screenshots

