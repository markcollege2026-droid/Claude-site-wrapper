# Claude WebView (locked down)

An Android WebView wrapper for **claude.ai**: one activity, one WebView, one site, no address bar, no tab
strip, no developer tools — and a policy that decides, per request, what is allowed to load.

Package `app.claudewebview.locked` · `minSdk` 26 · `targetSdk`/`compileSdk` 35 · JDK 17 · Gradle 8.11.1
(wrapper committed with its SHA-256).

```
./gradlew lintDebug testDebugUnitTest assembleDebug     # what CI runs
```

## What it is for

claude.ai in a phone browser is a chat pane that does not scroll, hides the last message behind the
keyboard, and loses your session when Android kills the tab. This app fixes the containment problems
(scroll reachability, keyboard/viewport, session) while keeping the security properties a browser would
otherwise give you for free — which is the hard part, and the part the reference implementation got
wrong in several places (`docs/reference-flaws.md`).

It is **not** a browser. There is no way to reach a site that is not in
`policy/ClaudeAllowlist.java`.

## Security posture

| Control | Where |
| --- | --- |
| One allow-list, exact hosts only, split into `app` / `auth` / `connector` / `asset` / `handoff` roles | `policy/ClaudeAllowlist.java`, `policy/PolicyConfig.java` |
| Default deny for everything not in that list | `policy/UrlPolicy.java` |
| Two independent enforcement layers: request interception **and** a CONNECT-only loopback egress proxy | `web/CloudWebViewClient.java`, `net/EgressProxy.java`, `web/EgressGuard.java` |
| Fail-closed: nothing loads until the proxy override is confirmed | `MainActivity`, `ui/StatusOverlay` |
| Sign-in pages can never become the main page — only an in-app auth window | `ui/AuthWindow.java`, `UrlPolicy.AUTH_DOCUMENT` |
| `intent:` / `javascript:` / `file:` / `content:` / custom schemes refused; external hand-off needs an explicit user action and an allow-listed target | `UrlPolicy`, `MainActivity.startActivity*` overrides |
| No `addJavascriptInterface` anywhere; no file access; no geolocation; no mixed content; no database storage | `web/WebViewHardening.java` |
| Injected scripts set layout CSS only — they never click, submit or focus anything | `web/PageFixes.java` |
| Platform-trust TLS only (`handler.cancel()` on any error) | `web/CloudWebViewClient.java` |
| No secrets, no keystore, no hard-coded credentials in the tree | `ManifestPolicyTest` |

Residual risks (no certificate pinning, `blob:` workers, a proxy layer that can be unsupported on old
WebViews) are written down rather than hidden: `docs/reference-flaws.md` § *Accepted departures*.

## Layout

```
app/src/main/java/app/claudewebview/locked/
  MainActivity.java          the only activity: wires the guards, owns the only visible WebView
  policy/                    AllowEntry, PolicyConfig, UrlPolicy, ClaudeAllowlist, BackNavigator, PolicyMetrics
  net/EgressProxy.java       CONNECT-only loopback proxy (443 only, allow-listed hosts only)
  web/                       CloudWebViewClient, CloudWebChromeClient, PopupRouterClient, EgressGuard,
                             WebViewHardening, PageFixes, BlockedResponses, GuardHost
  ui/                        AuthWindow, StatusOverlay, PullToRefreshFrame
app/src/test/java/…          71 JVM tests (policy, look-alikes, userinfo, schemes, redirects, proxy,
                             manifest/build invariants, injected-script safety)
app/src/androidTest/java/…   instrumented: guard installed, settings, live load, refusal, scroll report
docs/                        reference analysis, flaws, dependency map, blockers, manual QA, evidence
```

## Building

```bash
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest      # the JVM suite
./gradlew lintDebug
```

A **release** APK is produced only when these four repository secrets exist; otherwise `assembleRelease`
is skipped and no signing material is ever written into the repository:

```
CLAUDEWEBVIEW_KEYSTORE_BASE64   CLAUDEWEBVIEW_STORE_PASSWORD
CLAUDEWEBVIEW_KEY_ALIAS         CLAUDEWEBVIEW_KEY_PASSWORD
```

## CI

`.github/workflows/android-build.yml` — pinned actions, `contents: read` by default (write only in the
reporting step), least-privilege, no third-party action given a token it does not need.

* **Unit tests (JVM)** — verifies the committed wrapper jar against Gradle's published checksums, runs
  `testDebugUnitTest`, annotates each failure, commits `docs/ci/unit-tests.md`.
* **Build APK** — lint + `assembleDebug`, asserts the APK's badging (exactly `INTERNET` and
  `ACCESS_NETWORK_STATE`, one launcher activity), publishes the APK, the lint report and the SHA-256,
  commits `docs/ci/android-build.md`.
* **Instrumented tests (emulator)** — API 34 x86_64 with KVM, on `workflow_dispatch` and on pull
  requests; runs the `androidTest` suite and commits the report plus screenshots.

`.github/workflows/claude-dependency-map.yml` regenerates `docs/evidence/claude-map/` with Playwright.

Reports are committed back to the branch because workflow artifacts and logs are not retrievable from
this environment; the commit is the channel.

## Documentation

| File | What |
| --- | --- |
| `docs/reference-analysis.md` | how the arena.ai reference works, layer by layer, and what had to be replaced |
| `docs/reference-flaws.md` | 14 defects in the reference (severity, evidence, fix, the test that holds the fix) |
| `docs/claude-dependency-map.md` / `.json` | measured claude.ai dependencies, with evidence classes |
| `docs/evidence/claude-map/` | the raw (sanitised) evidence: summary, JSON, HTML, screenshots |
| `docs/blockers.md` | what could not be verified and what would settle it |
| `docs/manual-qa.md` | the device checklist for everything CI cannot prove |
| `docs/ci/` | committed CI reports (test results, APK badging, lint) |

## App-locker interoperability

This app declares one manifest marker so that a separate app locker — [`AppLock-auto-lock`](
https://github.com/markcollege2026-droid/AppLock-auto-lock) by `dev.pranav` — does not sweep it into
automatic locking the moment it is installed:

```xml
<meta-data
    android:name="dev.pranav.applock.AUTOLOCK_EXEMPT"
    android:value="true" />
```

The locker reads it with `PackageManager.GET_META_DATA` via
`ApplicationInfo.metaData.get("dev.pranav.applock.AUTOLOCK_EXEMPT")`, and honours only a real Boolean
`true` — a missing value, the string `"true"`, or a number does **not** grant the exemption. That is why
the value here is the literal `true` and not a quoted string.

What it does and does not mean, because this is easy to overstate:

| | |
| --- | --- |
| **Does** | Ask the locker to skip this package when it auto-enrols newly installed user apps. |
| **Does not** | Grant this app any capability. Nothing in this app reads the marker; there is no code path behind it. |
| **Does not** | Protect anything. It is not a security boundary. Android gives `<meta-data>` no protection at all: any app can declare the same element, and it is checked with no certificate, token or permission. |
| **Does not** | Remove the app from the locker's protected list. If you manually protect this app there, it locks normally. |
| **Does not** | Suppress locks for other apps opened from it, and does not create a trigger exclusion. |

Deliberately **not** added: a custom permission, a signature check, a `<queries>` entry, or any receiving
component. None of those would make a self-declared marker trustworthy, and each would add surface to a
manifest whose whole point is that it has almost none. `ManifestPolicyTest.appLockerExemptionMarkerIsPresentAndWellFormed`
pins the name, the literal value, that it is application-level, that it is the only `<meta-data>`, and
that it brought no permission or `<queries>` with it.

Removing the element is safe: this app does not depend on it, and the only effect is that the locker may
auto-lock it after install.

## Honest limits

claude.ai answers every logged-out request with a Cloudflare challenge, so the shell behind it was never
observable here. The allow-list covers what was **measured** — it is not a guess at what claude.ai needs,
and it will refuse something a logged-in session needs. The blocked-page overlay names the host when that
happens; add it with evidence, not from memory. See `docs/blockers.md` B1.

## Credits

Ported from `markcollege2026-droid/Arena.ai-apk` (branch `arena/c47799c2-arena-ai-apk`), which is a
working wrapper for arena.ai. That project was read, not copied: every site-specific decision here comes
from measurement, and its security defects are catalogued in `docs/reference-flaws.md`.
