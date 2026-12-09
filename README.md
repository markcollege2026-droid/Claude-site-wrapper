# Claude (Locked) — hardened Android WebView wrapper

A production-hardened, default-deny native Android wrapper for **`https://claude.ai/`**, written in
Kotlin on `minSdk 26` / `compileSdk 36` / `targetSdk 36`. It is informed by an audit of
`markcollege2026-droid/Arena.ai-apk` @ `3849fe4` ([F-01..F-22](docs/reference-flaws.md)) without
copying that wrapper's policy bypasses, committed signing key, popup/dialog lifecycle bugs,
whole-DOM layout scripts, or promo auto-clicking.

> **Unofficial wrapper:** not affiliated with or endorsed by Anthropic. The icon is an original
> shield/lock mark, not an Anthropic trademark. Bot challenges (hCaptcha / Cloudflare Turnstile) are
> rendered for a human to solve and are never bypassed by CI or the app.

## Security model at a glance

| Layer | Enforcement |
| --- | --- |
| **Single policy source** | [`ClaudeAllowlist.kt`](app/src/main/java/app/claudewrapper/locked/policy/ClaudeAllowlist.kt): 4 buckets (`IN_APP_NAVIGATION`, `AUTH_AND_POPUP`, `SUBRESOURCES_AND_FRAMES`, `EXTERNAL_HANDOFF`), 96 exact-host rules + 2 bounded single-label wildcards (`<10..16 hex>.w.hcaptcha.com` subresource-only; single-label `*.claudemcpcontent.com` frame/subresource). Every rule carries category, rationale, evidence citation, and `EvidenceStatus`. |
| **Strict URL parsing** | `ParsedUrl` (pure Kotlin, no lenient `android.net.Uri` host parsing): HTTPS/WSS `:443` only; canonical lowercase ASCII DNS ≥2 labels; rejects userinfo, `\`, `%`/IP/IDN hosts, bad `%XX`, encoded `.`/`/`\`\`, dot segments, controls/spaces, and >16 KiB URLs. |
| **Default-deny surfaces** | `UrlPolicy`: `PRIMARY_DOCUMENT` (`claude.ai` only), `AUTH_WINDOW_DOCUMENT`, `SUBDOCUMENT` ≠ `SUBRESOURCE`, and `TUNNEL` are granted independently per rule + segment-boundary path pins (`/login` ≠ `/loginfoo`). Redirect-like query params (`returnTo`, `next`, `url`, `redirect`, `redirect_uri`, `continue`, `to`, …) are decoded ≤2× (depth ≤3) and revalidated against allowed targets. `data:` network/page loads are denied; `blob:` subresources require first-party `https://claude.ai` + UUID shape. |
| **Loopback `CONNECT` proxy** | `EgressProxy` (`127.0.0.1:0`) + `ProxyBinding` (`ProxyController`, empty bypass list, **no `DIRECT` rule or fallback**): WebView loads wait until bound. Pure TCP tunnel filter (no TLS MITM); WebSockets/HTTP2 CONNECT targets must pass `TUNNEL`. 24 tunnel permits acquired before handshake, `SynchronousQueue` / 48 max workers → `503`, ≤16 KiB / ≤64-line headers, handshake/connect/idle timeouts, half-close drain, tracked sockets closed on teardown. |
| **TLS & platform** | `network_security_config.xml`: cleartext disabled, **system CAs only**, no user CAs, no `<debug-overrides>`, no speculative pinning, no redundant `<domain-config>` mirrors. SSL errors always `cancel()`; Safe Browsing `backToSafety(false)`; client-cert & HTTP-auth prompts cancelled; file/content access & mixed content disabled; no `addJavascriptInterface`; honest System WebView UA (no desktop spoofing). |
| **Cookies & privacy** | First-party cookies persist for session continuity (`flush()` on stop); **third-party cookies disabled** on primary and auth WebViews by default. Zero Logcat calls or console mirroring in main sources; `UrlSanitizer` strips userinfo/query values/fragments/`data:` payloads and redacts UUIDs/opaque segments; no page text is captured; debug geometry probe is `BuildConfig.DEBUG`-only and text-free; backup/device-transfer excluded. |
| **Popups & IdPs** | `PopupCoordinator` + `PopupRouteDecider`: gesture required, ≤1 visible auth window + ≤2 hidden `about:blank` bootstrap slots (absolute 20s TTL), 8m auth TTL, 24-step cap, nested popups cannot replace an active flow, single-owner idempotent destroy, popup errors isolated from primary. `data:`/`blob:`/`javascript:` popup documents are blocked. Non-auth product URLs route to primary; first-party callbacks trigger cookie-backed primary refresh (cross-WebView `window.opener` caveat in [`docs/blockers.md`](docs/blockers.md)). |
| **External handoff** | `ExternalRouteDecider` + `ExternalHandoffLauncher`: allowlisted docs/marketing/support/legal/status links open in a Custom Tab (or browsable HTTPS handler) only on a user gesture, ≥500 ms apart. Play Store handoff requires `id=com.anthropic.claude`. `intent:` is handled only via a single allowlisted HTTPS `browser_fallback_url` (explicit `component=` denied); `javascript:`/`file:`/`content:`/`market:`/`mailto:`/`http:` denied. No `Activity.startActivity*` overrides. |
| **Downloads & uploads** | No `DownloadManager`. `DownloadCoordinator` runs off-main (≤2 active): HTTPS ≤64 MiB with manual ≤5-hop redirect revalidation and same-host-only first-party cookies; small base64 `data:` ≤2.8M chars; same-origin UUID `blob:` ≤32 MiB in 64 KiB slices cancelled on navigation/sign-out. Active MIME types (HTML/SVG/JS/XML) refused; `FilenameSanitizer` ≤120 UTF-8 bytes, traversal/control/reserved-name safe; `.part` + `fsync` + collision-safe rename in app-private `completed/`, opened only via non-exported `${applicationId}.files` `FileProvider`. Uploads use `ACTION_OPEN_DOCUMENT` with read-granted `content://` URIs (≤10 items, no capture intents). |
| **Insets, Back & app lock** | Single `WindowInsetsCompat` owner + `InsetsDecider`: `max(systemBars, displayCutout)` padding without double-counting `ime.bottom` under `adjustResize`; normal config recreation restores only a verified URL string. No pull-to-refresh over chat; no whole-DOM layout/promo scripts. Primary-only `BackNavigator` (never `clearHistory()`); Back closes visible auth window first. Optional background lock (`AppLockController`) uses Android's device screen lock (`KeyguardManager`), locks on cold start / ≥60s background / screen-off behind an opaque shield, and sets `FLAG_SECURE` while enabled. |

## Repository guide

| Path | Contents |
| --- | --- |
| [`docs/reference-analysis.md`](docs/reference-analysis.md) | Phase 1 audit of `Arena.ai-apk` @ `3849fe4` (architecture, scripts, manifest, CI, keep/replace decisions) |
| [`docs/reference-flaws.md`](docs/reference-flaws.md) | F-01..F-22 flaw ledger with severity, root cause, fix design, and verification |
| [`docs/flaw-verification.md`](docs/flaw-verification.md) | F-01..F-22 → concrete class, JVM/Node/emulator test, CI gate, and manual QA section |
| [`docs/claude-dependency-map.md`](docs/claude-dependency-map.md) / [`.json`](docs/claude-dependency-map.json) | Generated Phase 2 map: flows, first-party APIs, auth graphs, all 98 rules, all 108 CI host rows (67 granted / 41 denied with impact), 116 bundle domain literals, 114 route literals, update procedure |
| [`docs/evidence/README.md`](docs/evidence/README.md) | Provenance for untruncated, verified Check Run evidence from run `48186640399` (`24742b8`) + corroborating runs |
| [`docs/blockers.md`](docs/blockers.md) | Environment limits, Cloudflare/hCaptcha behavior, unverified credentialed surfaces, custom IdP/MCP no-wildcard policy, WebView platform constraints |
| [`docs/manual-qa.md`](docs/manual-qa.md) | On-device / logged-in QA matrix and safe host-promotion workflow |
| `tools/site-map/` | Playwright CI mapper, sanitizer + 11 tests, distiller, independent leak verifier |
| `tools/url-rules/` | `corpus.test.mjs` (Node cross-check of the 91-case TSV) and `build-dependency-map.mjs` (`--check` drift gate) |
| `tools/ci/` | `publish-check-run.mjs`, `publish-android-summary.mjs` (+ tests), `verify-apk-metadata.py` (+ stdlib unittest), `read-checks.sh` (API-readable diagnostics) |

## Build & test locally

Requirements: JDK 17 (Temurin recommended), Android SDK Platform 36 + Build-Tools 36.0.0
(`ANDROID_HOME`), Node ≥ 20, and Python 3 (stdlib only) for zero-dependency policy/evidence checks.

```bash
# Zero-install deterministic policy / evidence / APK-gate checks
node --test tools/site-map/sanitize.test.mjs
node --test tools/url-rules/corpus.test.mjs
node --test tools/ci/android-summary.test.mjs
PYTHONDONTWRITEBYTECODE=1 python3 -m unittest discover -s tools/ci -p 'test_*.py'
node tools/url-rules/build-dependency-map.mjs --check
(cd tools/site-map && node verify-artifact.mjs ../../docs/evidence)

# Android Lint, JVM unit tests, debug + same-key androidTest APKs (and unsigned release unless signing env is provided)
./gradlew :app:lintDebug :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease

# Optional on-device / emulator instrumentation smoke (real WebView + loopback proxy refusals)
./gradlew :app:connectedDebugAndroidTest
```

Debug output: `app/build/outputs/apk/debug/app-debug.apk`
(package `app.claudewrapper.locked.debug`, signed with your local debug key).

### Configuring application identity

Edit `gradle.properties` (or pass `-P` / environment variables):

- `APP_ID` (default `app.claudewrapper.locked`) — release `applicationId`; `FileProvider` authority is
  `${applicationId}.files`, so custom IDs and `.debug` variants never collide.
- `APP_NAMESPACE` (default `app.claudewrapper.locked`) — must match the Kotlin package / `BuildConfig`
  package if changed.
- `DEBUG_APP_ID_SUFFIX` (default `.debug`) — keeps debug side-by-side with release.
- `APP_VERSION_CODE` / `APP_VERSION_NAME` (defaults `1` / `1.0.0`).

### Release signing (secret-only; never committed)

`app/build.gradle.kts` configures release signing **only** when all four values are supplied via
Gradle properties or environment variables (CI sets them from GitHub Actions secrets into
`$RUNNER_TEMP` and deletes them afterwards):

| Local env / `-P` property | GitHub Actions secret | Purpose |
| --- | --- | --- |
| `SIGNING_KEYSTORE_PATH` (CI materializes from base64) | `SIGNING_KEYSTORE_BASE64` | Base64-encoded PKCS#12 keystore (CI decodes to `$RUNNER_TEMP`, `umask 077`) |
| `SIGNING_STORE_PASSWORD` | `SIGNING_STORE_PASSWORD` | Keystore password |
| `SIGNING_KEY_ALIAS` | `SIGNING_KEY_ALIAS` | Key alias |
| `SIGNING_KEY_PASSWORD` | `SIGNING_KEY_PASSWORD` | Key password |
| `SIGNING_STORE_TYPE` (optional, default `PKCS12`) | `SIGNING_STORE_TYPE` (optional) | Keystore type |

When secrets are absent, `assembleRelease` still compiles an **unsigned** APK for verification; CI
explicitly records "secrets absent" and **never uploads it as a signed release**.

## GitHub Actions workflows

- **[`.github/workflows/android-build.yml`](.github/workflows/android-build.yml)** — top-level
  `permissions: contents: read`, job-scoped `checks: write`, every action pinned to a verified
  full commit SHA. Runs official `gradle/actions/wrapper-validation` + recorded wrapper JAR SHA-256
  check + pinned `distributionSha256Sum`, Node policy/sanitizer/map-drift/leak gates, then
  `lintDebug testDebugUnitTest assembleDebug assembleRelease`, `apksigner verify`, and
  `tools/ci/verify-apk-metadata.py` over `aapt2 dump badging` + `dump xmltree` (expects `APP_ID` +
  `.debug`, minSdk 26 and targetSdk 36 in both badging and binary `<uses-sdk>`, exactly one
  `android.permission.INTERNET`, and—merged by AndroidX Core—only the app-scoped
  `${applicationId}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` at `signature` base level). Only the
  intentional SDK-36 pins `OldTargetApi` / `GradleDependency` are disabled in Lint (see
  `app/build.gradle.kts` and `docs/blockers.md`). Reference green run:
  [`48203949445`](https://github.com/markcollege2026-droid/Claude-site-wrapper/actions/runs/48203949445)
  (`9aa2516`, Check Runs `147963449015` + `147964352383`: 97/97 JVM tests across 17 suites, Lint 0 errors / 0 warnings,
  APK gate + same-key signer match, and API-34 emulator `WrapperSmokeTest` `OK (3 tests)`);
  full numbers are in [`docs/flaw-verification.md`](docs/flaw-verification.md#recorded-ci-verification).
  CI debug APKs use each runner's ephemeral debug keystore—compare cert digests against that run's
  `apk-inspection.txt`, not across runs.
  Publishes Check Run **`android-build-diagnostics`** and uploads:
  - `claude-wrapper-debug-apk` — `app-debug.apk`, same-key `app-debug-androidTest.apk`,
    `apk-inspection.txt`, `SHA256SUMS.debug` (both hashes; signer equality asserted in `apk_inspect`);
  - `claude-wrapper-verification` — Lint HTML/XML/TXT, JUnit XML/HTML, allowlist JSON/Markdown/Kotlin +
    TSV + `SHA256SUMS`, Node logs, APK inspection;
  - `claude-wrapper-signed-release-apk` — **only** when all signing secrets are present.
  Opt-in KVM emulator smoke (`workflow_dispatch` input `run_emulator: true`, or repository variable
  `ENABLE_EMULATOR_SMOKE=true`) verifies both downloaded APK hashes and signer match, installs both
  APKs on API 34, runs `WrapperSmokeTest` without masking failures, captures a logged-out screenshot,
  and publishes `android-emulator-smoke` with preflight, per-stage script, instrumentation, and
  `AndroidRuntime`-only crash excerpts so failures are readable via `api.github.com`.
- **[`.github/workflows/claude-site-map.yml`](.github/workflows/claude-site-map.yml)** — logged-out,
  credential-free Playwright mapping + toolchain probe (no CI self-commits). Publishes `claude-map-flows`,
  `claude-map-hosts`, `claude-evidence-core`, `claude-evidence-hosts`, `claude-evidence-bundles`, and
  `toolchain-diagnostics`, each kept below GitHub's 60 KB Check Run limit, after `verify-artifact.mjs`.

Read diagnostics from any environment that can reach `api.github.com`:

```bash
tools/ci/read-checks.sh <commit-sha> android-build-diagnostics
tools/ci/read-checks.sh <commit-sha> claude-evidence
```

## Known limitations (read before relying on logged-in use)

CI research is logged-out only. Credentialed Google/Apple/email/MFA completion, authenticated chat,
artifacts/MCP Apps, billing, support widget, custom enterprise SSO IdPs, and remote MCP connectors
are explicitly tracked in [`docs/blockers.md`](docs/blockers.md) and [`docs/manual-qa.md`](docs/manual-qa.md).
Unenumerated custom IdP/MCP domains, broad wildcard CDNs, CSP `report-uri` collectors, non-core
telemetry, embedded YouTube frames (handed off instead), voice/mic/camera/geolocation, and public
`Downloads` auto-placement are intentionally not enabled by default.
