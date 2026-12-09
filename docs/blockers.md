# Blockers, unverified surfaces & platform limits

This file separates **hard environment blockers**, **features unverified without an authenticated
account**, **deliberate default-deny exclusions**, and **Android WebView platform constraints**.
Nothing here is silently assumed to work; see [`docs/manual-qa.md`](manual-qa.md) for the on-device
acceptance checklist and [`docs/claude-dependency-map.md`](claude-dependency-map.md) for per-host evidence.

## 1. Research / CI environment limits

| Item | Status | Consequence & how handled |
| --- | --- | --- |
| Direct `https://claude.ai` from the Arena coding sandbox | Blocked at TLS (`SSL_ERROR_SYSCALL`) | Live mapping runs on GitHub Actions (`claude-site-map.yml`) with Playwright 1.65.2 Chromium; results are sanitized before Check Runs / artifacts. |
| Local JDK / Android SDK / emulator in coding sandbox | Absent | Kotlin compiles, Android Lint, JVM JUnit, APK assembly, and optional emulator smoke run in `android-build.yml` on `ubuntu-latest` (Temurin 17, SDK 36). Pure-Kotlin policy decisions are also cross-checked locally by `tools/url-rules/corpus.test.mjs` (Node). |
| Downloading Actions artifact ZIPs / raw logs from the sandbox | Blocked (`results-receiver.actions.githubusercontent.com`, `*.blob.core.windows.net`) | Every workflow publishes compact, sanitized **Check Runs** (`tools/ci/publish-check-run.mjs`) readable through `api.github.com` / `tools/ci/read-checks.sh`. `android-build.yml` additionally retains a bounded Gradle failure excerpt (`out/gradle-log-excerpt.txt`), JUnit failure lines, Lint XML counts, and `aapt2`/`apksigner` output in `android-build-diagnostics` so configuration/compile errors before test reports exist are still diagnosable via REST. Untruncated core/host/bundle reports are committed under `docs/evidence/` after `verify-artifact.mjs`. Full sanitized HAR/JSON/screenshot bundles remain available on the Actions run page. |
| Repository Actions secrets / permissions introspection (`gh secret list`, `.../actions/permissions`) | HTTP 403 for the sandbox token | Release signing in `android-build.yml` is **secret-gated** (`SIGNING_KEYSTORE_BASE64` / passwords / alias): without secrets CI builds and verifies an unsigned release APK (or skips release signing cleanly) and always produces a `.debug`-suffixed debug APK. No keystore or password is ever committed. |
| Maven Central rate limiting from shared GitHub runner egress | HTTP `429 Too Many Requests` on 27 JAR `GET`s to `repo.maven.apache.org` in run `48192557695` (Check Run `147924727156`) | Repository order uses `google()`, then Google's official byte-identical GCS mirror `https://maven-central.storage-download.googleapis.com/maven2`, then `mavenCentral()` as fallback (in `pluginManagement`, `dependencyResolutionManagement`, and root `buildscript`), plus bounded transport backoff (`max.tentatives=6`, `initial.backoff=2000`) in `gradle.properties`. No third-party repository or credentials are introduced; `FAIL_ON_PROJECT_REPOS` remains enforced. |
| AndroidX `core` / compileSdk coupling | `androidx.core:core{,-ktx}:1.19.1` fails `:app:checkDebugAarMetadata` under `compileSdk 36` (requires ≥37; run `48193093571`, Check Run `147926514039`) | Keep `compileSdk`/`targetSdk` 36 (asserted by `apk_inspect`) and pin the API-36-compatible `core-ktx` line in `gradle/libs.versions.toml` rather than using `android.suppressUnsupportedCompileSdk`. Raising to SDK 37+ later is a deliberate change spanning `libs.versions.toml`, workflow `COMPILE_SDK`/`BUILD_TOOLS`, APK badging assertions, and docs. AGP 9 deprecated `lint.htmlReport/xmlReport/textReport` flags were also removed (reports are always generated), and only `OldTargetApi` / `GradleDependency` are disabled in `lint` with this rationale; all other Lint checks remain enabled (run `48203949445`: 0 errors / 0 warnings). Non-fatal Kotlin 2.4.21 advisories remain for future cleanup: `@ConsistentCopyVisibility` on `ParsedUrl` / `PopupRouteDecider.WindowState` before Kotlin 2.5, deprecated `KeyguardManager`/`DevicePolicyManager` `createConfirmDeviceCredentialIntent` in `AppLockController`, and one unused test expression in `EgressProxyTest`. |
| Merged-APK permission & `aapt2` format drift | Source `AndroidManifest.xml` declares only `INTERNET`, but AndroidX Core merges `${applicationId}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` (`protectionLevel=0x00000002`, `signature`) into the binary manifest; build-tools 36 `dump badging` also prints `minSdkVersion:'26'` where older `aapt` printed `sdkVersion:'26'` (runs `48198588995`, `48199758417`) | `tools/ci/verify-apk-metadata.py` checks badging **and** binary `<uses-sdk>`/`<permission>` xmltree together: exact package, minSdk 26 / targetSdk 36 in both, one `INTERNET`, and only that exact app-scoped compat permission at signature base level (11 stdlib unit tests). Each CI runner also generates a fresh ephemeral `CN=Android Debug` key, so debug cert digests are recorded per run in `apk-inspection.txt`, and `app-debug-androidTest.apk` is built in the same job so target/test signers match. |
| Emulator action script & artifact layout semantics | `reactivecircus/android-emulator-runner@a421e438…` (`parseScript`) runs each non-empty `script:` line in a separate `sh -c` (dash on Ubuntu: no `pipefail`, no multiline state); `upload-artifact` may keep `app/` + `out/` LCA prefixes (runs `48200578844`, `48201883114`, `48202441364`) | `with.script` is a single line: `bash tools/ci/run-emulator-smoke.sh`; APKs + `SHA256SUMS.debug` are staged flat in `${{ runner.temp }}/claude-debug-bundle/` and also resolved layout-independently via `find`. Preflight + per-stage logs are persisted under `out/` and embedded in `android-emulator-smoke`; preflight uses explicit `if` guards (never bare `a && b` as an `errexit` guard). Preinstalled build-tools 37 `apksigner --print-certs` also labels digests `V2 Signer: certificate SHA-256 digest:` vs 36's `Signer #1 certificate SHA-256 digest:` (run `48203376685`); both parsers accept either form. |
| Live `claude.ai` dependency drift | Ongoing | `ClaudeAllowlist` is intentionally static in the APK; there is **no remote rule update channel**. Re-run `claude-site-map.yml`, review diffs, regenerate `claude-dependency-map.*`, extend `url-policy-cases.tsv`, and ship an app update when Anthropic changes hosts. |

## 2. Anti-bot challenges observed from CI (never bypassed)

- **Cloudflare managed challenge / Turnstile:** from GitHub-hosted datacenter IPs, direct `/login`,
  unknown routes, and sometimes `/new` → `/login?...` return **HTTP 403** with `cf-mitigated: challenge`,
  `XFO: SAMEORIGIN`, `COOP: same-origin`, `COEP: require-corp`, and lockdown `Permissions-Policy`.
  Logged-out `POST /api/event_logging/v2/batch` and `POST /api/v2/rum` also return 403 while
  `/edge-api/bootstrap` and `/edge-api/client-health/check` return 200.
  - Required hosts allowed: `claude.ai` (`/cdn-cgi/challenge-platform`), `challenges.cloudflare.com`
    (`/turnstile`, `/cdn-cgi/challenge-platform`, frame + subresource) and exact
    `brunhild.challenges.cloudflare.com` (`/cdn-cgi/challenge-platform`, subresource).
  - Deliberately not enabled: `*.challenges.cloudflare.com`, `hagen.challenges.cloudflare.com`,
    `ca1/ca2.cloudflarecaptcha.com`, `dnstest.dev`, `*.alg13/mldsa44.dnstest.challenges.cloudflare.com`.
  - The app **renders** challenges for a human; it never spoofs automation signals, rotates IPs,
    injects solver scripts, or uses test Turnstile keys in the app.
- **hCaptcha on claude.ai sign-in:** `js.hcaptcha.com/1/api.js` + `newassets.hcaptcha.com` iframe +
  `api.hcaptcha.com/checksiteconfig` & `/getcaptcha/:uuid` + `<10..16 hex>.w.hcaptcha.com/logo.png`
  load on rendered login flows; `imgs3.hcaptcha.com/tip/...` image tiles returned 200 in run
  `48181840510`. **Continue with Apple** on `claude.ai` was gated behind hCaptcha in CI (0 popups).
- **Email magic-link start:** submitting `wrapper-probe@example.invalid` called
  `POST /api/auth/login_methods` → **403** → `/api/challenge_redirect?to=[REDACTED]` (**307**) →
  Turnstile interstitial (`0x4AAAAAAADnPIDROrmt1Wwj` public sitekey). Real inbox delivery cannot be
  tested with a reserved `.invalid` address and was not attempted with real mailboxes.

## 3. Unverified logged-in / credentialed flows (manual QA required)

CI never requested or used credentials. The following are therefore **not claimed verified**:

1. **Google sign-in past identifier:** both `android-chrome` UA and honest `; wv)` WebView UA reached
   `accounts.google.com/o/oauth2/v2/auth` (302) → `/v3/signin/identifier` (200) with PKCE and
   `redirect_uri=https://claude.ai/login/popup-google-auth`. Account selection, password/passkey/2SV,
   any additional Google anti-abuse step (e.g. a new exact path under `accounts.google.com`), return to
   `/login/popup-google-auth`, and session establishment on `claude.ai` need on-device QA.
2. **Sign in with Apple end-to-end:** public shell `appleid.apple.com/auth/authorize` (200, 12 requests,
   0 failed; `appleid.cdn-apple.com/appleauth/*` + `www.apple.com/wss/*`) and OIDC discovery (200) are
   verified, and app bundles reference `/api/auth/apple/start` → `appleid.apple.com` →
   `/login/apple-callback`. Real `client_id` continuation (`/appleauth/auth/signin`), Apple 2FA, and the
   `claude.ai` callback need on-device QA after hCaptcha.
3. **Email magic link / code:** `/api/auth/send_magic_link`, `/api/auth/verify_magic_link`,
   `/login/verify-device`, `/login/continue` are bundle literals only past `login_methods`.
4. **MFA / passkeys / step-up:** `/api/auth/mfa*`, `/api/auth/step_up/webauthn/*`,
   `/api/auth/session_reattest/webauthn*`, `/api/auth/trusted_devices`. Android System WebView does not
   automatically provide full platform-passkey `navigator.credentials` parity with Chrome for arbitrary
   RP IDs; TOTP / recovery code / hardware key behavior must be verified on device. No WebAuthn JS shim
   is injected.
5. **Authenticated chat, uploads, artifacts, connectors & billing:** `/new`, `/chat/:uuid`,
   streaming endpoints under `/api/organizations/...`, file upload/download (same-origin `blob:` /
   `data:` export), `www.claudeusercontent.com` / `*.claudemcpcontent.com` artifact & MCP App frames,
   Stripe (`js.stripe.com`, `api.stripe.com`, `m.stripe.network`, `r.stripe.com`, `b.stripecdn.com`) /
   `pay.google.com`, `api.goodstack.io` nonprofit verification, and Intercom messenger endpoints are
   granted **only** at `CSP_DECLARED` / `BUNDLE_LITERAL` specificity where applicable; runtime behavior
   behind login is unverified.
6. **Cookies & storage:** cookie **names**, domains, and flags (`Secure`, `HttpOnly`, `SameSite`,
   `__Host-` prefixes) were recorded; cookie values were never persisted. Third-party cookies remain
   **disabled** on both primary and auth WebViews by default (`AllowlistInvariantsTest`). First-party
   `claude.ai` cookies/storage persist across launches for session continuity; isolated IdP origins live
   in the auth window within the shared system WebView profile (see §5).

## 4. Custom enterprise SSO & remote MCP servers (cannot be wildcarded)

- Bundles contain SSO IdP literals (`okta.com`, `workos.com`, `login.microsoftonline.com`,
  `cloudflareaccess.com`) and remote MCP connector literals (`mcp.{asana,atlassian,box,intercom,
  linear,notion,sentry,slack}.com`, `{gdrive,gcal,gmail,microsoft365}.mcp.claude.com`,
  `{gcal,gdrive,gmail,calendar,docs,drive,sheets,slides}mcp.googleapis.com`, `*.tunnel.anthropic.com`,
  customer healthcare/retail endpoints, and PaaS suffixes `*.onrender.com`, `*.workers.dev`, etc.).
- **Policy:** never grant `*.okta.com`, `*.workos.com`, `*.anthropic.com`, `*.claude.com`, or PaaS
  suffixes broadly. Unknown IdP/MCP hosts are **default-denied** with an in-app blocked-host notice
  (sanitized host + reason only; no URL query values). To support a specific tenant/connector:
  1. capture sanitized CI or manual evidence of the exact HTTPS host and callback path;
  2. add an exact-host, surface-scoped, segment-path-pinned `AllowRule` (or gesture-gated handoff);
  3. add allow + lookalike/userinfo/open-redirect TSV cases;
  4. regenerate `claude-dependency-map.*` (`--check` enforces sync).
- Core email / Google / Apple sign-in and first-party `claude.ai` chat do not depend on those hosts.

## 5. Android System WebView platform constraints

- **Built-in lock vs external auto-lockers:** `AppLockDecider` / `AppLockController` provide opt-in,
  in-process device-credential locking (cold start, ≥60 s background, screen-off; `FLAG_SECURE`; no
  Accessibility / Shizuku / DeviceAdmin / usage-stats permissions). The external `AppLock-auto-lock`
  marker `dev.pranav.applock.AUTOLOCK_EXEMPT` (`master` @ `91bff6f2e2b8`) is **intentionally not
  declared**: its own policy notes it is not a security boundary and only skips *automatic* enrollment
  (manual protection still wins), so declaring it while our lock defaults to off could reduce protection.
  Add it only as an explicit user choice if dual-prompt UX with an external locker is unwanted (§7 of
  [`docs/manual-qa.md`](manual-qa.md)).

- **Process-wide proxy (`ProxyController`):** Android's `ProxyController.setProxyOverride` applies to
  WebViews in the app process. `EgressProxy` binds `127.0.0.1:0` only, enforces `CONNECT host:443`
  through the same `UrlPolicy` (`Surface.TUNNEL`), caps concurrent tunnels, tracks and closes all client
  and upstream sockets on stop, and **never falls back to direct egress**. If the proxy is not yet
  bound, WebView loads are held behind a blocking bootstrap state rather than allowed direct.
  - `EgressProxy` is a **TCP byte filter, not TLS MITM**: TLS terminates at the origin using Android's
    system CAs only (`network_security_config.xml` has `<trust-anchors><certificates src="system"/>`,
    `cleartextTrafficPermitted="false"`, no user CAs, no debug CA override).
  - `shouldInterceptRequest` / `WebViewClient` navigation checks remain defense-in-depth; they do not
    replace `CONNECT` enforcement (HTTP/2, HTTP/3→TCP fallback, `wss:`, `fetch`, workers).
- **`window.opener` / `postMessage` between primary and auth WebViews:** two separate `WebView`
  instances do **not** share a DOM `window.opener` relationship. First-party `claude.ai` cookies and
  Web Storage are shared in the default WebView profile, so server-set sessions and same-origin storage
  propagate. `PopupRouteDecider` routes a completed first-party product URL back to primary and, when an
  auth window closes after reaching a first-party callback (`/login/popup-google-auth`,
  `/login/apple-callback`, `/login/continue`, `/login/verify-device`), refreshes primary to a verified
  `claude.ai` URL so cookie-backed sessions take effect without injecting scripts into OAuth pages.
  If Anthropic ever requires strictly synchronous `opener.postMessage` with no cookie fallback,
  Google/Apple popup completion could stall and must be caught by manual QA (§3) rather than papered
  over with a permissive JS bridge.
- **FedCM / One Tap:** `identity-credentials-get=self` and GSI FedCM endpoints are observed, but Android
  WebView FedCM support varies by WebView version; the popup OAuth flow (`; wv)` UA verified to
  identifier) is the supported path. `WebSettings.userAgentString` keeps WebView's honest default UA
  (no desktop-Chrome UA spoofing).
- **No `Activity.startActivity*` overrides:** external handoff is explicit in
  `ExternalHandoffLauncher` (`CustomTabsIntent` → HTTPS browser fallback only for allowlisted URLs;
  Play Store links restricted to `id=com.anthropic.claude`; `intent:` handled only via a single
  allowlisted `browser_fallback_url`, never arbitrary schemes/components).
- **Downloads:** Android's `DownloadManager` would bypass `UrlPolicy` and WebView cookies; it is not
  used. `DownloadCoordinator` streams off-main to app-private storage (`DownloadPolicy` size caps,
  redirect-hop revalidation, active-MIME block, `FilenameSanitizer`) and exposes completed files only
  through an explicit `FileProvider` view/share action with sanitized names.
- **Insets / IME / back:** single `WindowInsetsCompat` listener on the root container + `adjustResize`;
  no pull-to-refresh over inner chat scroll containers; primary-only `BackNavigator` (`OnBackPressedDispatcher`)
  with no `clearHistory()`; auth window back closes the auth window first without touching primary history.
