# Claude.ai APK - locked-down WebView wrapper

An Android app that shows **https://claude.ai/** in a single WebView and refuses to go anywhere
else. It is a wrapper around the real, live site - it does not reimplement, replace or restyle the
Claude.ai UI, and it does not touch Claude.ai's authentication, CAPTCHA or access rules.

**Package:** `app.claudewebview.locked` · **versionName:** 1.0.0 (`versionCode 1`) ·
**minSdk:** 24 (Android 7.0) · **targetSdk:** 35 · **permissions:** `INTERNET`,
`ACCESS_NETWORK_STATE` only.

> Read [SECURITY.md](SECURITY.md) for the threat model and an honest list of what a WebView wrapper
> *cannot* police. Read [TEST_REPORT.md](TEST_REPORT.md) for what has actually been executed and
> measured, and [docs/BUILD.md](docs/BUILD.md) for how the shipped APKs are produced.

## APKs

Both APKs are **signed with the debug key committed in [`keystore/`](keystore/README.md)**, so any
future build installs as an update over an earlier one (`INSTALL_FAILED_UPDATE_INCOMPATIBLE` cannot
happen while the key stays in the repository):

| file | what it is |
| --- | --- |
| `dist/claude-webview-1.0.0-release.apk` | release build: not debuggable, no console-logging branch |
| `dist/claude-webview-1.0.0-debug.apk` | debug build: `android:debuggable=true`, `BuildConfig.DEBUG` logging |
| `dist/offline/*.apk` | the same two builds produced by the offline toolchain (`scripts/build-apks.sh`) |

The `dist/` APKs are the **Gradle CI builds** (built by `.github/workflows/android.yml`,
mirrored to the `ci-apks` branch, SHA-256 release `1bfd61a5…`, debug `3b4b132a…`).
Rebuild offline with `scripts/build-apks.sh` (see [docs/BUILD.md](docs/BUILD.md)).

## What the app guarantees

* **One URL in, one URL out.** Exactly one `loadUrl` call exists in the app, and it is gated on the
  URL policy + the egress guard being ready (`SourceInvariantsTest` asserts this against the
  source). Everything else - redirects, link taps, `window.open`, downloads, intent clicks - is
  re-routed through the same policy.
* **Fail-closed egress.** Every connection of every WebView in the process is pointed at an
  in-app loopback CONNECT proxy (`EgressProxy`) by a support-library proxy override
  (`WebViewProxyOverride`, no androidx dependency). The policy decides each tunnel; if the override
  or the proxy cannot be installed, the app shows why and loads nothing.
* **Exact-host allow-list.** `ClaudeAllowlist` is a small, auditable table: the Claude.ai
  first-party hosts, `accounts.google.com` ("Continue with Google"), the path-pinned OAuth hosts of
  the connectors (GitHub, Notion, Linear, Slack, GitLab, Sentry, Atlassian), the Google sign-in
  asset hosts, and the Cloudflare Turnstile challenge platform. Sub-resources on other valid HTTPS
  hosts are permitted by design (backend connectivity); *pages* never are.
* **No bridge, no cleartext, no surprises.** No JavaScript interface, no `file://`, no `http://`
  (manifest + policy), no deep-link filters, `allowBackup=false`, system CAs only, TLS/HTTP-auth
  handlers always cancel.

## Sign-in

* **Claude.ai sign-in** runs in the primary WebView on `claude.ai` exactly as the site serves it -
  the wrapper adds nothing and blocks nothing on that path (staging paths such as `/login` and
  `/api/oauth/` are recognised by the policy's connector-window rules).
* **"Continue with Google"** opens the dedicated sign-in window (`AuthWindow`) on
  `accounts.google.com`, with tapjacking hardening; its asset hosts (`gstatic`, `apis.google.com`,
  fonts, `lh3.googleusercontent.com`) are allow-listed for resources only.
* **Cloudflare Turnstile CAPTCHA** is the only captcha surface: `challenges.cloudflare.com` is
  pinned to `/turnstile/` and `/cdn-cgi/challenge-platform/`.

## Scrollability (carried over from the original wrapper)

The small-screen scroll behaviour is a first-class feature and is preserved and re-targeted for
Claude.ai's DOM:

* **Layout guard** (`LAYOUT_GUARD_SCRIPT` in `ClaudeWebViewClient`): detects pages whose layout
  cannot scroll (fixed-height shells), unlocks them with injected styles and reports the outcome in
  the in-app diagnostics; tagged `data-claude-layout-guard`.
* **Sidebar guard** (`SIDEBAR_GUARD_SCRIPT`): keeps the conversation sidebar scrollable
  (`aside`/`nav` landmarks *and* the site's `data-*` hooks), and dismisses sidebar promo cards
  (upgrade prompts, referral banners, video promos) so they never cover the list on small screens.
* **Pull-to-refresh** (`PullToRefreshFrame`): dependency-free reimplementation of the edge gesture
  - only from the top 72 dp, only when the document is at the top, only after a 128 dp pull, so it
  never steals a drag from a chat transcript.
* **Regression tests**: `LayoutGuardScriptTest`, `SidebarGuardScriptTest`,
  `ResponsiveScrollTest` and `ScreenDiagnosisTest` (instrumented) assert the tokens, the DOM
  contract and the real touch behaviour.

## Build

* **Gradle/CI:** `./gradlew :app:assembleDebug :app:assembleRelease` - the workflow in
  `.github/workflows/android.yml` builds, runs the JVM suite, drives an emulator and attaches APKs
  to releases.
* **Offline (no Gradle, no network):** `scripts/build-apks.sh` - aapt2 → ECJ → d8 → apksigner,
  fully documented in [docs/BUILD.md](docs/BUILD.md). The shipped `dist/` APKs were produced this
  way and verified with `apksigner verify`.

## Tests

The JVM suite (policy, allow-list, guards, manifest, source invariants, egress proxy) runs
**2829/2829 green** - see [TEST_REPORT.md](TEST_REPORT.md). Instrumented suites (emulator, real
WebView) run in CI.

## Continuous integration (Gradle, GitHub Actions)

`.github/workflows/android.yml` builds everything with the committed Gradle wrapper and the
committed debug key on every push: JVM unit tests (`2829/0`), instrumented suites on an API-34
emulator against the live site (`64/0` - Google sign-in renders, Turnstile issues a token, the
layout guard and sidebar scroll probes pass), the three responsive viewports against live
`claude.ai`, plus badging assertions on both APKs.

Successful runs upload the **`claude-webview-apk`** artifact and mirror the same APKs (with
`APK-SHA256SUMS.txt`) onto the single-commit **`ci-apks`** branch, which can be fetched with
plain git:

```
git fetch origin ci-apks
git checkout ci-apks -- .
```

Only `v*` tags run the `release` job (GitHub release + distribution zip).
