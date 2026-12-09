# F-01..F-22 verification map

Each reference flaw from [`docs/reference-flaws.md`](reference-flaws.md) (reference @ `3849fe4`)
maps to concrete replacement code, automated verification, and—where device/account state is required—
a manual QA gate in [`docs/manual-qa.md`](manual-qa.md).

| ID | Replacement implementation | Automated verification | Device / account gate |
| --- | --- | --- | --- |
| **F-01** Default-allow subresources | `UrlPolicy.evaluate` requires host match → `rule.permits(SUBRESOURCE)` → segment path pin; `data:` denied, first-party UUID `blob:` only | `CorpusDrivenUrlPolicyTest` (91-case TSV), `AllowlistInvariantsTest`, `OpenRedirectAndParserTest`, `excludedSpeculativeHostsRemainDeniedEverywhere`; `WrapperSmokeTest.defaultDenyAppliesAcrossEverySurfaceOnDevice` | Manual QA §5 blocked subresource/host notice |
| **F-02** Default-allow `CONNECT` / WebSockets | `UrlPolicy.evaluateTunnelConnect` (`:443`, canonical host, `TUNNEL` grant); `EgressProxy` returns `403` without dialing; `ProxyBinding` applies `127.0.0.1:<port>` with empty bypass & no `DIRECT` | `EgressProxyTest` (allow echo, lookalike/userinfo/port `403`, non-CONNECT `405`, Host mismatch `400`, zero dials on refusal), `AllowlistInvariantsTest.tunnelCapabilityMatchesWebViewSurfaces...`, `WrapperSmokeTest.loopbackProxyRefusesUnlistedHostsBeforeDialing` | Manual QA §2 offline / unsupported-proxy fail-closed |
| **F-03** Iframe vs subresource confusion | Separate `SUBDOCUMENT` vs `SUBRESOURCE` grants (`AllowRule.subdocument` vs `subresource`); `Sec-Fetch-Dest` frame types checked as `SUBDOCUMENT`; subframe `shouldOverrideUrlLoading` checks `SUBDOCUMENT`; asset hosts never get `frame` | `AllowlistInvariantsTest` (wildcards frame rules, `identityProvidersNeverLoadInPrimary`), `CorpusDrivenUrlPolicyTest` SUBDOCUMENT cases, `claude-dependency-map` surface audit | Manual QA §4 artifacts / frames & §3 Google `_/bscframe`, `accounts.youtube.com/accounts/CheckConnection` |
| **F-04** Committed keystore / shared passwords / variant collision | No keystore or password in repo; `.gitignore` blocks `*.jks`/`*.keystore`/`*.p12`; `.debug` `applicationIdSuffix` configurable via `gradle.properties`; CI decodes secrets only into `$RUNNER_TEMP` when all 4 exist and deletes them | `RepositoryHygieneTest.noKeystoresOrSigningPasswordsExistInRepo...`, CI `wrapper-validation` + recorded JAR SHA-256, `tools/ci/verify-apk-metadata.py` (badging + binary `<uses-sdk>`/permission xmltree) + `apksigner verify --print-certs` | Manual QA §1 side-by-side install & release cert check |
| **F-05** `data:` / `blob:` treated as inert popup | Only exact `about:blank` is bootstrap (`ParsedUrl.AboutBlank`); popup `data:`, `blob:null/…`, `blob:https://claude.ai/<uuid>` and `javascript:` main-frame loads are `BlockAndClose` | `PopupRouteDeciderTest.dataAndBlobPopupDocumentsAreBlockedAndClosed`, TSV `data-blob-popup` category | Manual QA §3 popup abuse cases |
| **F-06** Unconditional third-party cookies | `CookieManager.setAcceptThirdPartyCookies(webView, false)` on primary and popups; per-rule `allowThirdPartyCookiesInAuthWindow` exists but no rule enables it | `AllowlistInvariantsTest.thirdPartyCookiesStayDisabledByDefault`, `RepositoryHygieneTest` forbids `setAcceptThirdPartyCookies(..., true)`, `WrapperSmokeTest` asserts `acceptThirdPartyCookies == false` | Manual QA §3 login matrix with 3P cookies off |
| **F-07** Dismissible raw-URL blocking overlay & recovery bypass | `OverlayDecider` models non-dismissible main-frame failures (`canDismiss=false` enforced in `init`), `UrlSanitizer.forDisplay` only; `PrimaryWebViewController` stops load on deny/TLS, clears overlay only when both finished & current URLs are verified primary, and caps auto-retry at 2 | `OverlayDeciderTest`, `UrlSanitizerTest` | Manual QA §2 & §5 overlay / offline / TLS behavior |
| **F-08** Page-text / raw-URL diagnostics & logs | Zero `android.util.Log` calls in `app/src/main`; no console mirroring; incoming intents logged nowhere raw and admitted only if verified primary; `DebugGeometryProbe` is `BuildConfig.DEBUG`-gated, O(1), no `innerText`/`href`/cookies; Check Run publisher redacts query values/tokens | `UrlSanitizerTest`, `RepositoryHygieneTest.productionSourcesAvoidForbiddenWebViewAndLoggingPatterns`, `verify-artifact.mjs` | Manual QA §5 logcat & release-menu inspection |
| **F-09** Unbounded cached pool / untracked proxy sockets / infinite idle | `EgressProxy`: `Semaphore(24)` acquired before handshake, `SynchronousQueue` with 48 max workers → `503`, growable ≤16 KiB / ≤64-line header reader, 6s handshake / 10s connect / 120s idle timeouts, `shutdownOutput()` + 5s `CountDownLatch` half-close drain, tracked sockets closed on `close()`, synchronized idempotent `start()`, bounded 32-entry refusal ring | `EgressProxyTest` (oversized header `400`, bare LF `400`, capacity `503` + `overCapacity`, `close()` unblocks active pump within 2s) | Manual QA §2 long-idle & repeated backgrounding |
| **F-10** Unsafe `DownloadManager` / main-thread `data:` / whole-blob base64 | `DownloadCoordinator` off-main single executor + 2 permits; HTTPS manual ≤5-hop `DownloadPolicy.evaluateRedirectHop`, same-host first-party cookies only, `identity` encoding, 64 MiB cap, active-MIME block; `data:` base64 safe-MIME ≤2.8M chars off-main; `blob:` same-origin UUID in ≤64 KiB slices (≤32 MiB) with O(1) slot poll, 10s chunk timeout & navigation/epoch cancel; `.part` + `fsync` + collision-safe ≤120 B rename + `FileProvider` | `DownloadPolicyTest`, `FilenameSanitizerTest`, `DownloadAndHandoffHelpersTest.collisionSuffixingPreservesExtensionAndUtf8Cap`, `ManifestAndResourcePolicyTest.fileProvider...`, `RepositoryHygieneTest` forbids `DownloadManager` | Manual QA §6 exports, caps, redirect & sign-out cancel |
| **F-11** `startActivity*` overrides / no safe handoff / `intent:` | No `startActivity*` overrides; `ExternalRouteDecider` gesture-gated Custom Tab / auth window / primary; `intent:` accepts only single allowlisted HTTPS `browser_fallback_url` and denies explicit `component=`; `ExternalHandoffLauncher` rate-limits & restricts Play Store to `id=com.anthropic.claude`; `FileUploadLauncher` uses `ActivityResultLauncher` + `ACTION_OPEN_DOCUMENT` | `ExternalRouteDeciderTest`, `DownloadAndHandoffHelpersTest` (Play ID & upload MIME), `RepositoryHygieneTest` | Manual QA §4 uploads & §5 handoffs |
| **F-12** Naive `startsWith` path pins & open redirects / IdP in primary | `AllowRule.segmentPrefixMatches` (`/login` ≠ `/loginfoo`); `UrlPolicy.checkRedirectQueryTargets` (≤2× decode, depth ≤3) checks redirect-like params on first-party & auth/handoff; IdPs have `primaryDocument=false` | `AllowlistInvariantsTest.segmentBoundaryPathMatching`, `identityProvidersNeverLoadInPrimary`, `OpenRedirectAndParserTest`, TSV `path-boundary` / `open-redirect` | Manual QA §3 & §5 redirect probes |
| **F-13** Primary vs auth inconsistency & `clearHistory()` | `BackNavigator` uses `PRIMARY_DOCUMENT` everywhere; `PrimaryWebViewController` routes load/reload/restore/back/history/recovery through it; saves verified URL string (`STATE_VERIFIED_URL`), never `WebView.saveState`; no `clearHistory()` anywhere in main sources | `BackNavigatorTest`, `RepositoryHygieneTest` (no `.clearHistory(`), `ManifestAndResourcePolicyTest` (no deep-link filter, no `configChanges`) | Manual QA §4 process death / rotation / back stack |
| **F-14** Leaky / multi-owner popups, immortal `about:blank`, error bleed | `PopupCoordinator` single UI-thread owner (`owned.remove(id)` idempotent) + `PopupRouteDecider` (≤1 auth + ≤2 bootstrap slots, 20s bootstrap TTL, 8m auth TTL, 24-step cap, nested popup refusal); `MutableContextWrapper`; immediate guarded `WebChromeClient`; isolated popup error listener; non-auth product URL routes to primary; callback close refreshes primary | `PopupRouteDeciderTest` (TTL, cap, single-owner idempotent close, nested refusal, callback vs product routing) | Manual QA §3 double-tap, mid-flow close, TTL, popup error |
| **F-15** Non-cancellable JS dialogs & root-URL auth heuristics | `JsDialogPolicy` (≤3/30s, ≤5/page, no re-entrant, ≤300 chars, canonical verified host only) + `GuardedWebChromeClient` exactly-once `JsResult` completion on buttons/cancel/dismiss/`onStop`/destroy; completion uses `isFirstPartyAuthOrCallbackPath` + cookie-backed primary reload, never bare-root string guesses | `JsDialogPolicyTest`, `PopupRouteDeciderTest.firstPartyAuthPathClassifierMatchesObservedCallbacks` | Manual QA §3 sign-in & §5 dialog spam / backgrounding |
| **F-16** Sidebar promo auto-click & Arena CSS | Entirely dropped: no DOM text matching, no synthetic `.click()`, no promo hiding, no Arena selectors | `RepositoryHygieneTest` (`data-arena-`, `arena.ai`, `innerText`, `textContent` forbidden in main code); `AllowlistInvariantsTest` forbids reference strings in rules | Code review + Manual QA §4 footer/sidebar controls intact |
| **F-17** Whole-DOM `LAYOUT_GUARD_SCRIPT` thrash | Dropped; native `adjustResize` + single-owner `WindowInsetsCompat` first; no `querySelectorAll('*')`, no mutation/2.5s/9s layout rewrites; Phase 2 logged-out probe recorded inner-`div` scrolling; logged-in long-chat flagged unverified | `RepositoryHygieneTest` forbids `querySelectorAll('*')`; `InsetsDeciderTest`; `docs/evidence/evidence-core.md` `small-screen-ime` | Manual QA §4 long chat & §7 small-screen / split-view IME |
| **F-18** Double/legacy insets, `configChanges` staleness | Single `ViewCompat.setOnApplyWindowInsetsListener` on `root` + `InsetsDecider` (`max(systemBars, cutout)`, never adding `ime.bottom` under `adjustResize`); no `fitsSystemWindows` stacking; no `configChanges`; `WindowInsetsControllerCompat` immersive; DayNight Claude-neutral surfaces | `InsetsDeciderTest`, `ManifestAndResourcePolicyTest` (`adjustResize`, no `configChanges`) | Manual QA §7 cutout / nav modes / rotation / font scale / dark mode |
| **F-19** Pull-to-refresh hijacking inner chat scroll | No swipe-to-refresh container at all; reload via menu, overlay retry, or verified reload | Code review (`MainActivity` has no `SwipeRefreshLayout` / custom pull touch interception) | Manual QA §4 top-edge drag in scrolled transcript |
| **F-20** Lint off, old toolchain, value-equality & test placement | Kotlin DSL + `libs.versions.toml`: AGP `9.5.3`, KGP `2.4.21`, Gradle `9.9.3` (JAR + dist SHA-256), JDK 17, compile/target SDK 36, minSdk 26; `lint.abortOnError=true`, `checkReleaseBuilds=true`; `AllowRule` data-class equality includes bucket & surfaces; pure deciders in `src/test`, real-WebView smoke in `androidTest`; modular classes | `AllowlistInvariantsTest.valueEqualityIncludesSurfaceCapabilitiesAndRole`, `ManifestAndResourcePolicyTest.everyXmlStringResourceIsReferenced...`, `RepositoryHygieneTest` (build, wrapper hash, JVM test presence), CI `lintDebug testDebugUnitTest assembleDebug assembleRelease` + `publish-android-summary.mjs` counts (zero-tests fails closed) | CI green run + artifact inspection |
| **F-21** Floating actions, broad token, masked failures, curl-only audit | Top-level `permissions: contents: read`; job-scoped `checks: write`; every action pinned to verified 40-char SHA; no CI self-commits; Playwright HAR/CSP/popup/bundle mapper + fail-closed sanitizer + independent `verify-artifact.mjs`; emulator gate checks exit code & `^OK (` without `|| true` masking | `RepositoryHygieneTest.workflowsPinEveryActionToFullCommitSha...`; green `claude-site-map` & `android-build` runs; Check Runs `claude-evidence-*`, `android-build-diagnostics`, `android-emulator-smoke` | Final report links exact run & Check Run IDs |
| **F-22** Redundant `network_security_config` domain mirrors | Single `<base-config cleartextTrafficPermitted="false">` with system CAs only; no `<domain-config>`, no user CAs, no `<debug-overrides>`; pure-TCP `CONNECT` proxy keeps origin TLS intact; backup/device-transfer excluded | `ManifestAndResourcePolicyTest.networkSecurityConfigIsSystemCaOnly...` + `applicationDisablesCleartextAndBackup...`, CI `verify-apk-metadata.py` (11 stdlib tests) over `aapt2` badging + xmltree | Manual QA §1 backup exclusion & §2 TLS failure behavior |

## Recorded CI verification

### Canonical green build + emulator run — commit `9aa251645be6029e5e752faaa30500f8483000f5`

- **Runs:** opt-in full run [`48203949445`](https://github.com/markcollege2026-droid/Claude-site-wrapper/actions/runs/48203949445)
  (`workflow_dispatch`, `run_emulator=true`) — **`SUCCESS`** (both jobs); push run
  [`48203786424`](https://github.com/markcollege2026-droid/Claude-site-wrapper/actions/runs/48203786424) — **`SUCCESS`**.
- **Check Runs on `9aa2516`:**
  - [`147963449015`](https://github.com/markcollege2026-droid/Claude-site-wrapper/runs/147963449015) `android-build-diagnostics` — `success`
  - [`147964352383`](https://github.com/markcollege2026-droid/Claude-site-wrapper/runs/147964352383) `android-emulator-smoke` — `success`
- **Gates:** Node (`sanitize` 11/11, `corpus` 3/3, `android-summary` 4/4, map `--check` 98 rules / 108 hosts / 116 literals,
  `verify-artifact.mjs`) `success`; Python APK gate 11/11 stdlib tests + `APK_GATE_OK`; Gradle
  `lintDebug testDebugUnitTest assembleDebug assembleDebugAndroidTest assembleRelease` `success`;
  JVM **97/97 tests across 17 suites** (0 failures / errors / skipped); Android Lint **0 errors, 0 warnings**
  (only intentional SDK-36 `OldTargetApi` / `GradleDependency` disabled).
- **Debug APK (`claude-wrapper-debug-apk`, 4,187,856-byte artifact ZIP):**
  - `app-debug.apk`: **4,121,151 bytes**; SHA-256 **`6e33aa20d95d2d52c0ab0f297f19f6f59b440cd606a23f394097d11df90ba123`**.
  - `apksigner`: `Verifies`, APK Signature Scheme **v2=true** (v1/v3/v3.1/v4=false), `C=US, O=Android, CN=Android Debug` (RSA 2048).
  - Identity: `app.claudewrapper.locked.debug` `versionCode=1` / `versionName=1.0.0`, label `Claude (Locked)`, launcher `app.claudewrapper.locked.MainActivity`.
  - SDK: `minSdkVersion:'26'` / `targetSdkVersion:'36'` in badging **and** `<uses-sdk>` `26` / `36` in binary xmltree.
  - Permissions: `android.permission.INTERNET` once + AndroidX-merged `app.claudewrapper.locked.debug.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`
    with `<permission android:protectionLevel="0x00000002">` (`signature`); zero other permissions.
- **Same-key instrumentation APK (in `claude-wrapper-debug-apk` + `SHA256SUMS.debug`):**
  - `app-debug-androidTest.apk`: **393,629 bytes**; SHA-256 **`1ba3ed31d9ab9546336667dddddfebb75fd6ce32e1180639630163880fe93562`**;
    package `app.claudewrapper.locked.debug.test`, `androidx.test.runner.AndroidJUnitRunner`, `targetPackage="app.claudewrapper.locked.debug"`.
  - `Signer match OK` in `apk_inspect` **and** emulator preflight (apksigner 36.0.0 & 37.0.0 formats): runner-ephemeral cert SHA-256
    `7783f4f5689e0926ff9a92bbb17c20c8daf9f4939008f2d6ed50bda601f5f599`.
- **Real-device-class emulator smoke (`claude-wrapper-emulator-smoke`, 128,401-byte ZIP):**
  - KVM AVD: **API 34** `sdk_phone64_x86_64` (`emulator-5554`), System WebView **`com.android.webview` `113.0.5672.136`** (multiprocess enabled).
  - Both downloaded APKs re-hashed against `SHA256SUMS.debug` and installed (`Success`).
  - `WrapperSmokeTest`: **`OK (3 tests)`** in 0.214 s, `am instrument exit=0`, `INSTRUMENTATION_CODE: -1`:
    `hardenedWebViewDisablesFilesContentMixedContentAndThirdPartyCookies`,
    `loopbackProxyRefusesUnlistedHostsBeforeDialing` (real loopback `CONNECT` `403` refusals before dialing),
    `defaultDenyAppliesAcrossEverySurfaceOnDevice`.
  - `MainActivity` cold launch: `Status: ok`, `LaunchState: COLD` (`TotalTime: 1199 ms`); logged-out screenshot **140,565 bytes**.
- **Other artifacts:** `claude-wrapper-verification` (111,275-byte ZIP: Lint HTML/XML/TXT, JUnit XML/HTML, allowlist JSON/MD/Kotlin + TSV,
  badging / permissions / xmltree / apksigner outputs, Node logs).
- **Release:** `app-release-unsigned.apk` (3,090,729 bytes) compiled; signing secrets were absent, so it was **not** published as a signed release.

### Earlier green build milestones

| Commit | Push run | `android-build-diagnostics` Check Run | Result |
| --- | --- | --- | --- |
| `af89ac4` | [`48200194664`](https://github.com/markcollege2026-droid/Claude-site-wrapper/actions/runs/48200194664) | `147951320753` | First Lint **0/0** + green badging/xmltree APK gate (debug APK SHA-256 `6cc193dd…a85e`) |
| `02e8dbd` | [`48201666121`](https://github.com/markcollege2026-droid/Claude-site-wrapper/actions/runs/48201666121) | [`147955760817`](https://github.com/markcollege2026-droid/Claude-site-wrapper/runs/147955760817) | Same-job `assembleDebugAndroidTest` + signer/targetPackage gate green |
| `d678804` | [`48202307539`](https://github.com/markcollege2026-droid/Claude-site-wrapper/actions/runs/48202307539) | [`147957786757`](https://github.com/markcollege2026-droid/Claude-site-wrapper/runs/147957786757) | Flat `${{ runner.temp }}` debug bundle staging green |
| `f8feb11` | [`48203186414`](https://github.com/markcollege2026-droid/Claude-site-wrapper/actions/runs/48203186414) | — | Single-line `bash tools/ci/run-emulator-smoke.sh` build green |

### Emulator bring-up failures diagnosed & fixed (all via Check Runs, no raw-log access)

1. **`48200578844`** (`af89ac4`, Check Run `147952998248`) — failed before `out/` markers existed; `androidTest` was also being compiled in
   `emulator-smoke` under a *different* runner's ephemeral debug key than `app-debug.apk`. Fixed by building `assembleDebugAndroidTest` in
   `policy-and-build`, asserting target/test cert equality, and persisting preflight + stage logs.
2. **`48201883114`** (`02e8dbd`, Check Run `147956582391`) — new preflight log showed `upload-artifact` preserved LCA prefixes
   (`artifacts/debug/app/...`, `artifacts/debug/out/SHA256SUMS.debug`), explaining the early exit above. Fixed with flat
   `${{ runner.temp }}/claude-debug-bundle/` staging **and** layout-independent `find` + per-basename SHA-256 verification.
3. **`48202441364`** (`d678804`, Check Run `147959208298`) — flat bundle + both APK hashes passed; pinned `android-emulator-runner@a421e438…`
   (`src/script-parser.ts` / `src/main.ts`) runs each `script:` line in a separate `sh -c` (dash: `set -o pipefail` illegal; no multiline state).
   Also caught bare `test -n … && test …` left of `&&` bypassing `errexit`. Fixed with single-line `bash tools/ci/run-emulator-smoke.sh` and
   explicit fail-closed `if` guards + full `apksigner` output capture.
4. **`48203376685`** (`f8feb11`, Check Run `147961893588`) — preinstalled build-tools **37.0.0** `apksigner` prints
   `V2 Signer: certificate SHA-256 digest: <hex>` (two `": "` separators; both APKs matched `e365a421…acde1`) vs 36.0.0's
   `Signer #1 certificate SHA-256 digest: <hex>`. Both parsers now extract and validate the trailing 64-hex digest (case-normalized)
   under either label; dry-run tested match, case-normalization, and mismatch in both formats.

### Still unverified (device / credentials required)

Every item in [`docs/blockers.md`](blockers.md) §3 and [`docs/manual-qa.md`](manual-qa.md): credentialed Google/Apple/email/MFA completion,
human challenge completion on a residential/mobile IP, authenticated chat/uploads/artifacts/connectors/billing, release-keystore signing,
and physical-device OEM/WebView variations (emulator used AOSP WebView 113 on API 34).
