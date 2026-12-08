# Instrumented (emulator) test report

Run [48172304315](https://github.com/markcollege2026-droid/Claude-site-wrapper/actions/runs/48172304315).

**7 test cases, 2 failed.**

| class | test | result |
| --- | --- | --- |
| `AllowlistInstrumentedTest` | `productionPolicyMatchesTheBuild` | pass |
| `AllowlistInstrumentedTest` | `realWebViewIsConfiguredTheHardenedWay` | pass |
| `AllowlistInstrumentedTest` | `appStartsAndTheNetworkGuardIsInstalled` | pass |
| `AllowlistInstrumentedTest` | `metricsAreRecordedOnDevice` | pass |
| `LivePageTest` | `nonAllowListedUrlDoesNotLoad` | pass |
| `LivePageTest` | `longChatScrollingWorks` | FAIL |
| `LivePageTest` | `claudeAiLoadsInAppAndStaysOnAnAllowListedOrigin` | FAIL |

## Failures

### `longChatScrollingWorks`

```

java.lang.AssertionError: the layout report must not be an error: "error"
at org.junit.Assert.fail(Assert.java:89)
at org.junit.Assert.assertTrue(Assert.java:42)
at org.junit.Assert.assertFalse(Assert.java:65)
at app.claudewebview.locked.LivePageTest.longChatScrollingWorks(LivePageTest.java:260)

```

### `claudeAiLoadsInAppAndStaysOnAnAllowListedOrigin`

```

java.lang.AssertionError: the injected script must have run on the app page, got "not-run"
at org.junit.Assert.fail(Assert.java:89)
at org.junit.Assert.assertTrue(Assert.java:42)
at app.claudewebview.locked.LivePageTest.claudeAiLoadsInAppAndStaysOnAnAllowListedOrigin(LivePageTest.java:188)

```

## Screenshots

