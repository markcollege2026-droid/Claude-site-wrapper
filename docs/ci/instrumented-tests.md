# Instrumented (emulator) test report

Run [48194630857](https://github.com/markcollege2026-droid/Claude-site-wrapper/actions/runs/48194630857).

**7 test cases, 1 failed.**

| class | test | result |
| --- | --- | --- |
| `AllowlistInstrumentedTest` | `productionPolicyMatchesTheBuild` | pass |
| `AllowlistInstrumentedTest` | `realWebViewIsConfiguredTheHardenedWay` | pass |
| `AllowlistInstrumentedTest` | `appStartsAndTheNetworkGuardIsInstalled` | pass |
| `AllowlistInstrumentedTest` | `metricsAreRecordedOnDevice` | pass |
| `LivePageTest` | `nonAllowListedUrlDoesNotLoad` | pass |
| `LivePageTest` | `longChatScrollingWorks` | FAIL |
| `LivePageTest` | `claudeAiLoadsInAppAndStaysOnAnAllowListedOrigin` | pass |

## Failures

### `longChatScrollingWorks`

```

java.lang.AssertionError: the script must report a scroll verdict, got: null
at org.junit.Assert.fail(Assert.java:89)
at org.junit.Assert.assertTrue(Assert.java:42)
at app.claudewebview.locked.LivePageTest.longChatScrollingWorks(LivePageTest.java:306)

```

## Screenshots

![shot-1.png](shot-1.png)

![shot-2.png](shot-2.png)

![shot-3.png](shot-3.png)

![shot-4.png](shot-4.png)

