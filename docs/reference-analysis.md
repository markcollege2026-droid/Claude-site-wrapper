# Phase 1 — Reference analysis: `Arena.ai-apk` @ `arena/c47799c2-arena-ai-apk`

| Field | Value |
| --- | --- |
| Reference repository | `markcollege2026-droid/Arena.ai-apk` (public, read via `git clone` into `/tmp/ref-arena`; never modified or pushed) |
| Reference branch | `arena/c47799c2-arena-ai-apk` (task text said `arena/c47799c2-arena-ai`; the actual branch carrying prefix `c47799c2` is `arena/c47799c2-arena-ai-apk`) |
| Reference HEAD studied | `3849fe4640fabe892053ca1da0011dc69c732879` (`CI: record live site audit [skip ci]`, version `1.4.4`, `versionCode 10`) |
| Target branch for this work | `arena/bfb5e690-claude-site-wrapper` in `markcollege2026-droid/Claude-site-wrapper` |
| Failed earlier attempt | Other `arena/*-claude-site-wrapper` branches and their runs were **not** read, checked out, diffed, or used |

How to read this document: the reference has genuinely good structural ideas (a pure-JVM fail-closed URL parser, exact-host entries, role separation, native blocking UI, a loopback `CONNECT` guard for WebSockets, and JVM-level manifest/resource invariants). It also has serious flaws — including tests that *require* arbitrary third-party hosts to be reachable at the subresource and TLS-tunnel layers. Nothing below assumes the reference is correct. Every flaw is tracked with an ID (`F-xx`) in [`reference-flaws.md`](reference-flaws.md) and mapped to the replacement design.

---

## 1. Gradle structure, SDK levels, dependencies, signing, variants

### 1.1 Build files

| File | Reference contents | Assessment / decision for the Claude wrapper |
| --- | --- | --- |
| `settings.gradle` (Groovy) | `pluginManagement { google(); mavenCentral(); gradlePluginPortal() }`; `dependencyResolutionManagement` with `FAIL_ON_PROJECT_REPOS`, `google()`, `mavenCentral()`; `rootProject.name = 'ArenaWebViewLocked'`; single module `:app`. No version catalog. | Good: single module, `FAIL_ON_PROJECT_REPOS`. Replace with Kotlin DSL `settings.gradle.kts` + `gradle/libs.versions.toml`. |
| Root `build.gradle` | AGP `8.7.3` `apply false`; `clean` `Delete` task. | Outdated as of Dec 2026. Replace with `.kts` + catalog aliases; AGP `9.5.3` (latest stable per Google's `maven-metadata.xml`, CI run `48180477350`), which brings built-in Kotlin support. |
| `gradle/wrapper/` | Gradle `8.11` (`gradle-8.11-bin.zip`), committed `gradle-wrapper.jar` (43,583 B; SHA-256 `2db75c40…`, matching Gradle 8.10.2–8.13-milestone in `gradle/actions` known-good list) plus `gradle-wrapper.jar.sha256`. **No `distributionSha256Sum`** in `gradle-wrapper.properties`. | Keep committed wrapper + SHA-256 check, but take `gradle-wrapper.jar`, `gradlew`, `gradlew.bat` directly from upstream `gradle/gradle` tag `v9.9.3`, verify JAR SHA-256 (`621008af…`) against both `gradle/actions` `wrapper-checksums.json` and `services.gradle.org` `wrapperChecksum`, and pin `distributionSha256Sum` (`4f2135b7…`). |
| `gradle.properties` | `jvmargs=-Xmx2048m`, `parallel=true`, `caching=true`, `android.useAndroidX=true` (comment claims AndroidX is used only by `androidTest`, which is false: `androidx.webkit` and `swiperefreshlayout` are main-source dependencies), `nonTransitiveRClass=true`. | Fix stale comment; centralize changeable identity (`APP_ID`, `APP_NAMESPACE`) in `gradle.properties` with env overrides. |
| `app/build.gradle` | `namespace` / `applicationId` `app.arenawebview.locked`; `compileSdk 35`, `targetSdk 35`, `minSdk 24`; Java 17 source/target; `buildConfig true`; `versionCode 10`, `versionName '1.4.4'`; `unitTests.returnDefaultValues = false`. | Fresh identity `app.claudewrapper.locked` (configurable); `compileSdk 36`, `targetSdk 36`, `minSdk 26`, JVM 17. Kotlin sources under `src/main/java` or `src/main/kotlin` with AGP 9 built-in Kotlin. |

### 1.2 Dependencies (reference vs. verified current stable)

| Coordinate | Reference | Current stable (CI `toolchain-probe`, Dec 2026) | Why used / decision |
| --- | --- | --- | --- |
| `com.android.tools.build:gradle` | `8.7.3` | `9.5.3` (`9.6.0-alpha08` pre-release) | Upgrade; requires Gradle ≥ 9.6.0, JDK ≥ 17, max API 37 ([AGP 9.5 notes](https://developer.android.com/build/releases/agp-9-5-0-release-notes)). |
| Gradle | `8.11` | `9.9.3` (`9.6.0` min for AGP 9.5) | Upgrade to `9.9.3`; run CI on JDK 17 (AGP default; runner default JDK 25 has known AGP warnings). |
| Kotlin | none (Java app) | built-in Kotlin in AGP 9.5 (KGP ≥ 2.2.10; `2.5.0` released) | Use Kotlin + AGP 9 built-in Kotlin (`kotlin.compilerOptions` DSL; no legacy `kotlin-android` / `android.kotlinOptions`). |
| `androidx.webkit:webkit` | `1.12.1` | `1.18.0` | Upgrade. Used for `ProxyController`/`ProxyConfig` (`PROXY_OVERRIDE`), `WebViewFeature`, `WebViewCompat` (`DOCUMENT_START_SCRIPT`, etc.). |
| `androidx.swiperefreshlayout:swiperefreshlayout` | `1.1.0` | `1.2.0` | Reference uses custom edge-gated subclass; see §5/F-19 — only keep if it cannot fight Claude's chat scroll containers. |
| `androidx.core:core-ktx` / `appcompat` / `activity` | not declared (platform `Activity` + `Theme.DeviceDefault`) | `core-ktx 1.19.1`, `appcompat 1.8.0`, `activity 1.13.0` | Add minimal AndroidX for `WindowInsetsCompat`/`WindowCompat`, `ViewCompat`, `OnBackPressedDispatcher`, `ActivityResultLauncher` instead of deprecated platform APIs and `startActivity*` overrides. |
| `junit:junit` | `4.13.2` | `4.13.2` | Keep for JVM tests (still current 4.x line). |
| `androidx.test.ext:junit`, `:runner`, `:core` | `1.2.1`, `1.6.2`, `1.6.1` | `1.3.0`, `1.7.0`, `1.7.0` | Upgrade; used only for on-device smoke tests. Pure policy/guard tests belong in `src/test`, not `androidTest` (F-20). |

### 1.3 Signing

- `app/build.gradle` resolves `SIGNING_KEYSTORE_PATH`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, `SIGNING_KEY_PASSWORD`, `SIGNING_STORE_TYPE` from environment variables, **falling back to a committed PKCS#12 keystore `keystore/arena-webview-demo.p12` with hardcoded store/key password `arenawebview` and alias `arenawebview`** (`keystore/README.md` documents this openly).
- CI (`android.yml`) optionally base64-decodes `secrets.SIGNING_KEYSTORE_BASE64` into `/tmp/release-signing.p12`; otherwise every CI "release" APK is signed with the public demo key.
- `debug` has no `applicationIdSuffix`, so debug and release share `app.arenawebview.locked` and replace each other on install.
- `release` sets `minifyEnabled false`, `shrinkResources false` deliberately for auditability.

**Decision (F-04):** never commit a keystore or password; ignore `*.p12`, `*.jks`, `*.keystore`; wire release signing *only* when secrets are present at CI runtime (check presence without echoing values); otherwise build/verify debug and leave release unsigned (or skip signing explicitly). Give debug a distinct `.debug` suffix by default so a debug build can never silently overwrite an installed release build. Resource shrinking/R8 is not security-critical for a small wrapper; document the choice rather than asserting unverified claims.

### 1.4 Build variants and lint

- Two build types (`debug`, `release`), no product flavors.
- `lint { abortOnError false; checkReleaseBuilds false }` — lint findings can never fail any build (F-20). **Decision:** `abortOnError = true`, `checkReleaseBuilds = true`; any real suppression must be narrow and justified.
- Reference CI splits `unit-tests`, `build-apk` (debug + release + `aapt2 dump badging` checks + SHA-256), `instrumented-tests` (API 34 emulator), a `responsive-tests` matrix (3 sizes), and tag-only `release`. Good ideas: APK badging verification, checksums, zero-test-result detection (`scripts/instrumented-run.sh` retries a 0-case instrumentation run once and fails closed on repeat), Maven 429 single retry. Problems: top-level `contents: write`, tag-pinned actions (`@v4`, `@v2`), auto-committing `site-audit.yml`, curl-only audit, brittle live tests (F-20, F-21).

---

## 2. How the allowlist is defined and enforced

### 2.1 Data model (`policy/ArenaAllowlist.java`, `AllowEntry.java`, `PolicyConfig.java`)

- Single in-code source of truth `ArenaAllowlist` with three boolean switches: `ENABLE_GOOGLE_SIGN_IN`, `ENABLE_CAPTCHA_WIDGETS`, `ENABLE_AGENT_CONNECTORS` (all `true`).
- `AllowEntry`: exact lowercase ASCII `host` + `pathPrefixes` (empty = any path) + `purpose` + `Role` ∈ `{PRODUCT, ASSET, SIGN_IN, CONNECTOR}`.
  - No wildcards or suffix matching; `AllowEntry` constructor requires already-canonical host.
  - `merge(groups)` unions path prefixes per host across capability groups; throws if two groups give one host different roles; whole-host wins over path-pinned (`www.gstatic.com` becomes whole-host `ASSET`).
  - `PolicyConfig` rejects duplicate hosts and verifies at construction that `primaryUrl` (`https://arena.ai/`) passes as `PRODUCT`.
  - **Flaw:** `AllowEntry.equals`/`hashCode` use only `host` + `pathPrefixes`, ignoring `role` (F-20), so role changes compare equal.
  - **Flaw:** `matchesPath` uses `rawPath.startsWith(prefix)` without a segment boundary when the prefix lacks a trailing slash: `"/login"` matches `"/loginfoo"` on GitHub/Linear/Supabase/Vercel/Dropbox (F-12). It rejects `%` and `..` only on path-restricted entries, and ignores open-redirect query parameters (`return_to`, `continue`, `redirect_uri`, …).

### 2.2 URL parser (`policy/UrlPolicy.java`)

Strong ideas worth keeping (re-implemented cleanly):
- Pure string analysis, no Android `Uri`/`java.net.URL` parser differential.
- Mirrors WHATWG removal of `\t`, `\n`, `\r` and leading/trailing C0/space; then rejects remaining control chars and any backslash.
- Requires `https://`, rejects userinfo (`@`), bracketed IP literals, non-443 explicit ports, non-ASCII / percent-escaped / underscore hosts, trailing dots, single-label hosts, numeric/mixed TLDs, bare IPv4/integer hosts.
- Special schemes:
  - `about:blank` allowed in all classes; `about:srcdoc` only for in-page classes.
  - `data:` allowed for **any** `SUBRESOURCE` (no MIME restriction).
  - `blob:` allowed for `SUBRESOURCE` only when the embedded `https://`/`http://` origin passes `SUBDOCUMENT` with path check disabled (note: `http://` prefix enters recursion and is then blocked as `SCHEME_NOT_HTTPS`; `blob:` in `SUBDOCUMENT` or `DOCUMENT` is denied here — but see `PopupRouterClient`, §2.4).

Three traffic classes + primary-view wrapper + tunnel check:
- `DOCUMENT` (`evaluateNavigation`): requires `entry != null`, `role != ASSET`, and path match.
- `evaluatePrimaryDocument`: additionally rejects `CONNECTOR` entries — **but permits `SIGN_IN` (`accounts.google.com`) in the main WebView** (F-13).
- `SUBDOCUMENT` (`evaluateSubdocument`): requires `entry != null` and path match; **any `ASSET` host is allowed as an iframe** (whole-host `www.gstatic.com`, `ssl.gstatic.com`, `github.githubassets.com`, etc.) (F-03).
- `SUBRESOURCE` (`evaluateRequest`): **allows ANY valid canonical ASCII DNS host on port 443** — `entry` may be `null` and path pins are not checked at all (F-01).
- `evaluateTunnel(host, 443)`: **allows ANY valid canonical ASCII DNS host on port 443**, `entry` may be `null`; `TunnelPolicyTest.externalBackendHostsAreAllowedAsTunnelsWhileRefusedAsPages` explicitly asserts `evil.example`, `arena.ai.evil.example`, `google.com`, etc. are allowed (F-02).
- `isHandoffStagingNavigation`: substring checks on lowercased raw URL (`query.contains("code=")`, `"state="`, `"oauth"`, `"connector"`) plus Arena path prefixes (`/nextjs-api/sign-in/`, `/api/connectors/`, …).

### 2.3 `shouldOverrideUrlLoading` and `shouldInterceptRequest` (`web/ArenaWebViewClient.java`)

- `shouldOverrideUrlLoading(WebResourceRequest)`:
  - Main frame → `evaluatePrimaryDocument`; subframe → `evaluateSubdocument`.
  - Returns `false` for allowed URLs so Chromium preserves POST bodies, headers, cookies, and redirect chains; `true` for denied.
  - Legacy `String` overload always evaluates as primary main-frame document (does not close popups itself; `PopupRouterClient` overrides it).
- `shouldInterceptRequest(WebResourceRequest)`:
  - Main frame → `evaluatePrimaryDocument`.
  - Non-main-frame → `isSubdocumentRequest(request)` checks `request.getRequestHeaders()` for `Sec-Fetch-Dest: iframe|frame|embed|object|fencedframe`; if present → `evaluateSubdocument`, otherwise → `evaluateRequest`.
  - Denied → `BlockedResponses.create(result)` (`403 text/plain`, empty body, `X-Blocked-By` / `X-Blocked-Reason` headers); main-frame denial posts `host.onPageLoadBlocked` to UI.
  - **Flaw (F-03):** Android WebView's `getRequestHeaders()` does not reliably expose Chromium-generated `Sec-Fetch-*` headers, and initial `<iframe src>` loads do not reliably trigger `shouldOverrideUrlLoading`. Missing `Sec-Fetch-Dest` falls through to `evaluateRequest`, which (F-01) allows *every* HTTPS host — so arbitrary iframes can load. Even after fixing F-01, subresource and frame permissions must be separate flags rather than inferred from an optional header.
  - **Flaw (F-14):** these hooks run for popup WebViews too (`PopupRouterClient` inherits them), yet main-frame network/SSL/Safe-Browsing errors call `host.onPageLoadBlocked` / `onLoadError` / `onSslErrorBlocked` without checking `host.isPrimaryWebView(view)`, so a hidden or auth popup failure overlays the primary UI.
- Final-URL checks in `onPageStarted`, `onPageFinished`, `doUpdateVisitedHistory` (primary view only): `evaluatePrimaryDocument`; `doUpdateVisitedHistory` calls `view.clearHistory()` + `onRecoveryRequired` on violation (wipes legitimate back history on one bad `pushState` event).
- Refusal logging: `logRefusal` logs reason + host + path (no query), capped at 200 distinct entries per client instance. Good privacy intent; undermined elsewhere (F-08).

### 2.4 Popups and `onCreateWindow` (`web/ArenaWebChromeClient.java`, `web/PopupRouterClient.java`, `ui/AuthWindow.java`)

- `setSupportMultipleWindows(true)`, `setJavaScriptCanOpenWindowsAutomatically(false)`.
- `onCreateWindow`:
  - Refuses `isDialog` windows, missing transport, or `livePopups.size() >= 3` (`pruneDeadPopups` only removes `null` entries, never dead/idle windows).
  - Creates a detached `WebView(context)` (Activity context), applies hardening + cookie policy, attaches `PopupRouterClient` (no `WebChromeClient` until promotion), hands it to `WebViewTransport`, sends `resultMsg`.
- `PopupRouterClient.handle(url, mainFrame)`:
  1. **Inert check (F-05):** `about:blank`, **any `data:`**, and **any `blob:`** return `false` (load in popup!) without policy or origin validation.
  2. Main frame → `evaluateNavigation`; subframe → `evaluateSubdocument`. Denied main frame (or any denial in an unpromoted popup) → `finish()`.
  3. Promoted window: any `PRODUCT`, `SIGN_IN`, or `CONNECTOR` page stays in the window (so the "sign-in window can never become a browser" comment is overstated — any first-party URL stays); anything else routes to primary.
  4. Unpromoted window: `SIGN_IN` or `CONNECTOR` promotes it → `host.onSignInWindowRequested(popup, url)` → `MainActivity` attaches `AuthWindow` overlay and only then attaches a new `ArenaWebChromeClient` (replacing the first one if a second hand-off arrives).
  5. `PRODUCT` + `isHandoffStagingNavigation` → held hidden up to `STAGING_GRACE_MS = 8000 ms`, then routed to primary and destroyed.
  6. Other allowed `PRODUCT` → `loadVerifiedDestination` in primary + `finish()`.
  - **Flaw (F-14):** an `about:blank` / `data:` popup that never hits a staging URL has **no timeout**, permanently consuming one of 3 slots.
  - `finish()` deregisters synchronously via `onClosed` and posts `popup.destroy()` to main `Handler` (good: avoids destroying inside navigation callback and avoids `View.post` on detached views). However `MainActivity.closeSignInWindow` destroys `signInWindowWebView` directly while `livePopups` in the *originating* `ArenaWebChromeClient` may still hold it, and `onCloseWindow` also destroys it (F-14).

### 2.5 Iframes and Service Workers

- Covered in §2.3 for page frames. `WebViewHardening.installServiceWorkerGuard` installs one process-wide `ServiceWorkerClient` (API 24+) calling `policy.evaluateRequest` (so with F-01 it allows every HTTPS host; after our fix it enforces the exact subresource allowlist).
- `data:` in `SUBRESOURCE` permits `data:` script/worker payloads if a page attempts them (subject to page CSP); tighten by scheme/MIME need (F-12).

### 2.6 Deep links, intent filters, incoming intents

- Manifest has exactly one activity (`.MainActivity`) with only `MAIN` + `LAUNCHER`, `exported=true`, `singleTop`, `taskAffinity=""`. No deep links, no services/receivers/providers.
- `onNewIntent` deliberately avoids `setIntent()`; `recordIncomingIntent` ignores non-launcher intents (but logs `intent.getData()` raw, F-08).
- Keeping no deep-link filters by default is a good fit for a locked-down wrapper. **Keep** single launcher surface; ignore external steering intents.

### 2.7 External-link handoff and custom schemes

- There is **no external handoff or Custom Tab at all** in the reference: everything outside policy is blocked in-app, and `MainActivity` **overrides all six `startActivity` / `startActivityForResult` / `startActivities` overloads** to increment a counter, toast `"This app does not open other apps"`, and swallow the call — then bypasses its own block with `super.startActivityForResult` for `ACTION_GET_CONTENT` (F-11).
- `intent:`, `market:`, `mailto:`, `tel:`, `http:`, `javascript:`, `file:`, `content:` navigations are refused by `UrlPolicy` (`UNSUPPORTED_SCHEME` / `SCHEME_NOT_HTTPS`).
- **Decision:** enforce policy in `UrlPolicy` + one pure external-route decider, not by breaking `Activity.startActivity*`. Task requires a defined *handoff* bucket: only explicitly categorized first-party Anthropic surfaces that are not app surfaces (e.g. observed legal/status/help links where appropriate) or user-confirmed external links go to a Custom Tab/system browser; `intent:` and custom schemes are denied unless they carry an allowlisted HTTPS browser-fallback URL (never `Intent.parseUri` → `startActivity`).

### 2.8 Network security config (`res/xml/network_security_config.xml`)

- `base-config cleartextTrafficPermitted="false"` + system CAs only; no `<debug-overrides>`, no user CAs. Manifest sets `usesCleartextTraffic="false"`, `allowBackup="false"`, `fullBackupContent="false"`. **Keep** this strict baseline (add `dataExtractionRules` on API 31+ to disable cloud/device-transfer backup explicitly).
- `<domain-config>` repeats the exact same `cleartextTrafficPermitted="false"` + system trust anchors for 21 page/connector domains. In Android, `network_security_config` controls cleartext, trust anchors, and pinning — **it does not allowlist destinations**. Identical per-domain blocks have zero security effect and go stale, while `ResourcePolicyTest` / `ManifestPolicyTest` force maintaining this mirror list (F-20). **Replace** with the minimal base config (and optionally real certificate pinning only if operationally justified — not speculative pinning that breaks on CA rotation).

---

## 3. Authentication and authorization handling

### 3.1 Sign-in URLs and providers

- Reference special-cases **only Google** as an account sign-in provider: `accounts.google.com` (`SIGN_IN`, any path) plus `ASSET` entries `ssl.gstatic.com` (any path), `www.gstatic.com` (any path), `apis.google.com` (`/js/`, `/gsi/`, `/_/` ), `fonts.gstatic.com` (`/s/`), `lh3.googleusercontent.com` (`/a/`).
- CAPTCHA group: `www.google.com/recaptcha/`, `www.recaptcha.net/recaptcha/`, `challenges.cloudflare.com` (`/turnstile/`, `/cdn-cgi/challenge-platform/`).
- Arena-specific auth staging paths: `/nextjs-api/sign-in/`, `/nextjs-api/sign-up/`, `auth.arena.ai` (`ASSET`), and `isCompletedMainPageReturn` checks query substrings `"clerk"`, `"code="`, `"state="`, `"token="`, `"oauth"`, `"callback"` — Clerk/Arena assumptions, not Claude's (§6).
- No Apple sign-in, no magic-link-specific handling, no SSO handling.

### 3.2 OAuth popups, redirect chains, and connector authorization pages

- Popup flow kept alive so `window.opener` / `postMessage` works; `AuthWindow` is an in-app `FrameLayout` card with title (`Sign in - <host>`), Close button, and footer text; Back closes it first.
- Connector group (`CONNECTOR` role, auth window only): path-pinned OAuth/login entries for GitHub (`github.com/login/oauth/authorize`, `/login` + `github.githubassets.com` any path as `ASSET`), Notion (`api.notion.com/v1/oauth/authorize`, `app.notion.com/install-integration`, `www.notion.so/login|/logout`), Linear, Supabase, Vercel, Dropbox — derived from **Arena Agent Mode** docs and `curl` probes with dummy `client_id=example`, **not** from Claude connector observations (§6).
- Redirect chains: each hop seen by `shouldOverrideUrlLoading` (when delivered) and `shouldInterceptRequest` / `EgressProxy`; no maximum auth duration or maximum redirect hop count in the auth window; `onSignInWindowNavigated` closes the window early if URL looks like `https://arena.ai/` root without OAuth-ish query keys (`isCompletedMainPageReturn`, F-15/F-20 heuristic), without reloading primary or checking whether session cookies actually changed.
- Nested popups from the auth window get a new `ArenaWebChromeClient` wired to the same `MainActivity`, so a nested sign-in promotion calls `closeSignInWindow("replaced")` and kills the original window (F-14).

### 3.3 Cookies and session persistence

- `CookieManager.setAcceptCookie(true)`, `setAcceptThirdPartyCookies(webView, true)` on **every** WebView (F-06); `CookieManager.flush()` in `onPause()` (good: persists session cookies promptly).
- `WebView.saveState` / `restoreState` in `onSaveInstanceState` / `beginSession`, verifying only `history.getCurrentItem()` with `evaluateNavigation` (not `evaluatePrimaryDocument`, F-13); modern WebView no longer reliably serializes full back/forward display state via `saveState`.
- `allowBackup=false` / `fullBackupContent=false` prevents ADB/cloud extraction of the cookie DB. Keep; add `dataExtractionRules`.

### 3.4 User-Agent handling

- `WebViewHardening` removes `"; wv"` from the default WebView UA so bot-protection and login pages don't reject the `wv` token, leaving `Version/4.0` and real Chromium build intact.
- **Evaluate against claude.ai + Google:** Phase 2 explicitly compares Google sign-in start under Android Chrome UA vs. `; wv` WebView UA (`google-signin-chrome-ua` vs. `google-signin-webview-ua`). Google's OAuth blocks embedded WebViews (`disallowed_useragent`) based on UA heuristics (`; wv`, `Version/4.0` + Chrome). Keep UA honest (real device/WebView version, no spoofing another platform); remove `; wv` / `Version/4.0` only if observed evidence requires it, and document Google sign-in inside WebView as subject to Google's anti-embedded policy (with Custom Tab handoff as fallback if Google refuses WebView — without weakening navigation policy).

### 3.5 Custom Tabs

- Not used anywhere in the reference. We add narrowly scoped Custom Tab / browser handoff only for the explicit "hand off to system browser / Custom Tab" bucket (and as an escape hatch if an identity provider refuses embedded agents), never for arbitrary URLs from page script without user gesture.

---

## 4. Injected CSS and JS (purpose and critique)

| Script | Where / when injected | What it does | Critique & decision |
| --- | --- | --- | --- |
| `SIDEBAR_GUARD_SCRIPT` (`ArenaWebViewClient`) | `evaluateJavascript` in `onPageFinished` and `doUpdateVisitedHistory` when `isProductNavigation(url)` on primary WebView | (a) Injects `<style id="arena-apk-sidebar-guard">`: `[data-sidebar=content]` / `[data-slot=sidebar-content]` get `overflow-y:auto !important`, `overscroll-behavior-y:contain`, `flex:1 1 0% !important`, `min-height:160px !important`; groups `flex-shrink:0`; footer `max-height:25dvh !important; overflow-y:auto`; hides `[data-arena-hidden-promo]`, YouTube links/iframes. (b) `MutationObserver` rescans every 200 ms: finds YouTube links/iframes/images and cards containing `"try agent mode"`, `"agent mode"` + `"try"/"new"/"introduc…"`, `"watch on youtube"`, `"youtube"`, or **any footer block with a close-looking button**; auto-clicks close/dismiss buttons (matching text, `lucide-x`, or hardcoded SVG path `M18 6 6 18`) and sets `display:none !important`. | **Drop entirely (F-16).** Arena-specific shadcn selectors; clicks UI buttons on the user's behalf; can hide legitimate footer/account controls; text matching breaks on copy changes/localization; O(sidebar DOM) scan on every mutation batch; runs after paint causing layout flash. Claude must never inherit promo-hiding or auto-click logic. |
| `LAYOUT_GUARD_SCRIPT` (`ArenaWebViewClient`) | Same hooks; schedules one-off re-scans at 2.5 s and 9 s | Defers if Radix-style open dialog found. If document does not scroll (`max(doc,body).scrollHeight <= innerHeight + 2`), scans `body.querySelectorAll('*')` for visible, non-`fixed`/non-`absolute` elements ≥ 20×30 CSS px whose `bottom > reachable + 4`; walks victim's ancestors and flips `overflow-y: hidden/clip` → `auto !important` where `scrollHeight > clientHeight + 2`, stamping `data-arena-layout-unlocked` / `data-arena-layout-guard` and logging to console. | **Replace (F-17).** Built for Arena's shell on a Qin F21 Pro (480×640). Whole-DOM `getComputedStyle` + rect reads thrash layout on long chats; ignores `fixed`/`absolute` composers; 2.5 s/9 s timers miss later SPA/IME changes; ancestor `overflow:auto !important` can create nested scroll traps and fight virtualized transcript auto-scroll. Fix native insets/IME first; add only minimal, observed claude.ai fixes driven by Phase 2 small-screen/IME evidence, injected at document start via `WebViewCompat.addDocumentStartJavaScript` when supported. |
| `PageDiagnostics.script()` (`web/PageDiagnostics.java`) | Secret gestures: 3-finger 500 ms hold or 3× volume-up within 2 s (`MainActivity`) | Dumps device/WebView info, `location.href`, title, viewport/visualViewport, `data-arena-layout-guard`, `elementFromPoint` text snippets, up to 30 below-fold elements (with `innerText`), 25 fixed/sticky elements, 50 dialog candidates, 20 scrollables → `Log.i(TAG, report)` + clipboard. | **Restrict to debug builds + sanitize (F-08).** Useful on-device geometry probe, but leaks full query URLs and chat text snippets to logcat/clipboard and is triggerable accidentally in release. Re-implement without page text or query strings, debug-only. |
| `fetchBlobDownload` script (`MainActivity`) | `onDownloadRequested` for `blob:` | `fetch(blobUrl) → blob → FileReader.readAsDataURL` → creates `<a href=data:... download=fileName>` and clicks it. | **Replace (F-10).** Doubles memory (base64), re-enters main-thread `data:` decoder, fails on larger exports, swallows errors (`.catch(function(){})`). Use chunked streaming off the UI thread with size cap and verified origin. |

No `<meta name="viewport">` rewrite, no `safe-area-inset-*` CSS, and no keyboard/`visualViewport` JS exists in the reference; keyboard handling relies entirely on manifest `adjustResize` + root `fitsSystemWindows`/padding (see F-18).

---

## 5. Other behavior

### 5.1 File upload (`ArenaWebChromeClient.onShowFileChooser` + `MainActivity`)

- Uses `ACTION_GET_CONTENT` + `CATEGORY_OPENABLE` + `FLAG_GRANT_READ_URI_PERMISSION`, type `*/*`, honors `MODE_OPEN_MULTIPLE` and MIME-ish `accept` entries containing `/` (drops extension-only accepts like `.pdf` or `.png` → overly broad `*/*`).
- Cancels any previous `ValueCallback<Uri[]>` before opening a new picker; launches via `super.startActivityForResult(..., 1001)`; `onActivityResult` accepts only `content://` URIs (`isSafeUploadUri`), cancels callback in `onDestroy`.
- **Keep capability, modernize:** `ActivityResultLauncher`, `ACTION_OPEN_DOCUMENT` (better grant semantics) with sanitized MIME list + extension-to-MIME mapping, strict `content://` check, clear cancellation on destroy/detach. Contradiction in reference docs (`ArenaWebChromeClient` class comment still says "The file picker is refused") noted in F-20.

### 5.2 Downloads (`BlockingDownloadListener` + `MainActivity`)

- `https:`, `data:`, `blob:` accepted if `evaluateRequest` allows (which is every HTTPS host, F-01).
- `https:` → Android `DownloadManager` with UA + `CookieManager.getCookie(url)`, public `Downloads` dir (fallback app external files). Unvetted redirects outside the app guard; unsanitized filename (F-10).
- `data:` → whole-string Base64/percent decode + file write on **main thread**, no size limit, `new File(dir, fileName)` without basename sanitization (F-10).
- `blob:` → JS base64 round-trip into `data:` path (F-10).
- **Replace:** strict filename sanitizer; IO-executor streaming with explicit size caps; `MediaStore.Downloads` / SAF instead of `DownloadManager` redirect blind spots; re-validate every redirect against policy if HTTPS download is implemented; origin-check `blob:` against the downloading document's verified origin.

### 5.3 Permissions: camera, mic, geolocation, clipboard, notifications

- Manifest declares **only** `INTERNET` and `ACCESS_NETWORK_STATE`. No camera/mic/location/storage/notification permissions.
- `onPermissionRequest` → `request.deny()` + toast (all WebRTC camera/mic/midi etc. denied). `onGeolocationPermissionsShowPrompt` → `invoke(origin, false, false)`. `setGeolocationEnabled(false)`.
- Clipboard: WebView's normal page clipboard works per WebView/Chromium rules; app itself writes diagnostics to clipboard (F-08). No notification permission requested (`DownloadManager` posts its own system notifications).
- **Decision for Claude:** keep zero sensor permissions by default; deny geolocation & camera; microphone/voice mode requires `RECORD_AUDIO` + selective `PermissionRequest.RESOURCE_AUDIO_CAPTURE` grant only for first-party claude.ai origins if voice is in scope — default deny and document voice mode as disabled unless explicitly enabled, never blanket-grant `request.getResources()`.

### 5.4 Error, blocked, and offline handling

- Native `StatusOverlay` (`FrameLayout` scrim + card) covers WebView for main-frame block (`showBlocked`), load error (`showError`), SSL refusal, Safe Browsing hit, and egress-guard unavailability; buttons: **Back to arena.ai**, **Copy diagnostics**, **Dismiss**.
- `onReceivedError` handles only `request.isForMainFrame()` (good: subresource failures don't mask page); `onReceivedHttpError` is **not** overridden (so HTTP 404/500 from the site renders the site's own error page — correct for observing site 404s, but native offline/DNS errors show native overlay).
- `onReceivedSslError` always `handler.cancel()` (never `proceed()`); `onReceivedClientCertRequest` and `onReceivedHttpAuthRequest` always cancel; `onSafeBrowsingHit` → `backToSafety(true)`.
- `onRenderProcessGone` returns `true`; primary WebView is detached/destroyed/recreated on start URL; popup/sign-in window closed.
- **Flaws:** Dismiss exposes unverified/failed WebView while `onRecoveryRequired`/watchdog early-return whenever overlay is visible (F-07); raw URL with query shown in detail view (F-07); popup errors routed to primary overlay (F-14); `RECOVERY_RELOADS` double counted (F-20); `clearHistory()` wipes valid back stack on one bad history update (F-13).

### 5.5 WebView settings (`WebViewHardening`)

| Setting | Reference | Decision |
| --- | --- | --- |
| `javaScriptEnabled` | `true` | Required for Claude SPA; keep, paired with strict request/frame/tunnel allowlist. |
| `domStorageEnabled` / `databaseEnabled` | `true` / `true` | Required (local storage / IndexedDB); keep. |
| `allowFileAccess` / `allowFileAccessFromFileURLs` / `allowUniversalAccessFromFileURLs` | `false` / `false` / `false` | Keep `false`. |
| `allowContentAccess` | `true` | Needed for user-chosen `content://` uploads in WebView; keep `true` while `file:` navigation stays denied. |
| `mixedContentMode` | `MIXED_CONTENT_NEVER_ALLOW` | Keep. |
| `mediaPlaybackRequiresUserGesture` | `false` | Overly permissive; set `true` unless an observed Claude media flow requires otherwise (audio playback from user tap works with `true`). |
| `supportMultipleWindows` / `javaScriptCanOpenWindowsAutomatically` | `true` / `false` | Keep: `true` so popups are intercepted; `false` so non-gesture `window.open` is suppressed; also enforce `isUserGesture` for external handoffs. |
| `supportZoom` / `builtInZoomControls` / `displayZoomControls` / `useWideViewPort` / `loadWithOverviewMode` | `true` / `false` / `false` / `true` / `true` | Accessibility pinch-zoom `true` is good; `loadWithOverviewMode=true` can shrink responsive layouts on wide viewports — verify against claude.ai (`useWideViewPort=true`, `loadWithOverviewMode=false` unless evidence says otherwise). |
| `safeBrowsingEnabled` | `true` (API 26+) | Keep `true`. |
| `saveFormData` / `savePassword` | `false` / `false` (deprecated) | Keep `false` (drop deprecated `setSavePassword` call or guard narrowly). |
| JS interfaces | none (`SourceInvariantsTest` forbids `addJavascriptInterface`) | Keep zero JS bridges. |
| Web contents debugging | `BuildConfig.DEBUG` | Keep debug-only; off in release. |

### 5.6 Back-button behavior

- API 33+ registers `OnBackInvokedCallback` + overrides `onBackPressed()` (with `enableOnBackInvokedCallback="true"`).
- Order: visible auth window → close it; fullscreen → exit; overlay visible → hide overlay (reload start only if current URL fails `evaluateNavigation`); else `BackNavigator.decide(canGoBack, previousHistoryUrl, policy)` → `GO_BACK` / `SHOW_START` / `EXIT` (double-press within 2.5 s to finish).
- Uses `evaluateNavigation` instead of `evaluatePrimaryDocument` (F-13); after `doUpdateVisitedHistory` calls `clearHistory()`, Back falls to `SHOW_START`.
- **Decision:** use `OnBackPressedDispatcher` (`androidx.activity`), close auth sheet / fullscreen / error state first, verify previous history entry with `evaluatePrimaryDocument`, keep double-back-to-exit (optional, standard single back at root is also fine — document).

### 5.7 Watchdog, refresh, keyboard shortcuts

- Every 3 s while resumed (and immediately on resume): verify primary `getUrl()` with `evaluatePrimaryDocument` and auth window `getUrl()`; reset/close on violation (skips reset while overlay visible — F-07).
- Pull-to-refresh custom `PullToRefreshFrame`: top 72 dp below status bar/cutout, 128 dp trigger, `scrollY <= 2` treated as top ignoring `canScrollVertically(-1)`; 20 s spinner timeout. F5 / Ctrl+R / `KEYCODE_REFRESH` intercepted in `dispatchKeyEvent`.
- **Decision:** verify URL before reload; avoid swipe-refresh fighting Claude's inner transcript scroll (F-19) — gate or omit swipe-refresh on viewport-locked chat shells; keep explicit retry on error overlay.

### 5.8 Manifest and window/insets

- `configChanges="orientation|screenSize|smallestScreenSize|screenLayout|keyboard|keyboardHidden|uiMode|density|fontScale|navigation"` prevents recreation for nearly everything; `windowSoftInputMode="adjustResize"`; `hardwareAccelerated="true"`; `Theme.DeviceDefault.NoActionBar` with black window/status/nav backgrounds; `root` and `pullToRefresh` both `fitsSystemWindows=true`, plus deprecated `getSystemWindowInset*()` + cutout padding on `root` (F-18). Target SDK 35+ edge-to-edge enforcement makes this fragile.

---

## 6. Everything specific to the old site that must be replaced

| Reference item | Why it is Arena-specific | Replacement for claude.ai |
| --- | --- | --- |
| `PRIMARY_URL = "https://arena.ai/"`, `firstPartyEntries()` (`arena.ai`, `www.`, `agent.`, `code.`, `help.`, `status.`, `trust.`, `auth.`, `cdn.`, `indexable.`) | Arena product & Cloudflare zone | `https://claude.ai/` + only empirically observed `*.claude.ai` / Anthropic hosts from Phase 2. |
| `/nextjs-api/sign-in/`, `/nextjs-api/sign-up/`, `"/c/"` chat links, `"clerk"` query check in `isCompletedMainPageReturn`, Arena root-return heuristic | Arena Next.js route namespace & Clerk auth | Claude's observed `/login`, `/api/auth/...`, `/oauth/...`, `/chat/...` routes from HAR/bundles; close auth window on `window.close()` / verified callback + opener completion, not Clerk heuristics. |
| `connectorEntries()` (GitHub, Notion `*.notion.so`/`app.notion.com`/`api.notion.com`, Linear, Supabase, Vercel, Dropbox) + staging paths `/api/connectors/`, `/api/coding/` | Derived from Arena Agent Mode docs | Re-derive from claude.ai connector directory / bundles / observed OAuth authorize URLs (Google Drive/Gmail/Calendar, GitHub, Slack, etc.) only as far as observed; mark logged-in-only connectors unverified in QA docs. |
| reCAPTCHA (`www.google.com/recaptcha/`, `www.recaptcha.net`) & `lh3.googleusercontent.com/a/` | Arena's login/avatar choices | Include only if observed in claude.ai HAR/CSP/bundles (Cloudflare Turnstile vs. reCAPTCHA, avatar hosts). |
| `SIDEBAR_GUARD_SCRIPT` (Agent Mode / YouTube promo hiding & auto-click, shadcn `[data-sidebar]` sizing) | Arena UI | Drop promo hiding/auto-clicking; only evidence-backed scroll fixes for Claude. |
| `LAYOUT_GUARD_SCRIPT` + `data-arena-layout-guard` / `data-arena-layout-unlocked` / `data-arena-hidden-promo` / `data-arena-dismissed` | Arena 480×640 shell clipping bug | Native inset/IME correctness + minimal Claude-specific guard only if Phase 2 / emulator probe demonstrates clipping. |
| Package/namespace `app.arenawebview.locked`, `R.id.arena_webview`, log tag `ArenaWebViewLocked`, header `X-Blocked-By: arena-webview-locked`, `ArenaAllowlist`, `ArenaWebViewClient`, `ArenaWebChromeClient`, `Theme.ArenaWebViewLocked`, strings (`Back to arena.ai`, `Could not load arena.ai`, Arena footer copy) | Branding, IDs, test selectors | `app.claudewrapper.locked` (configurable), `claude_webview`, `ClaudeWrapper`, `X-Blocked-By: claude-webview-wrapper`, `ClaudeAllowlist`, neutral/Claude-matched loading background (avoid black flash on Claude's light/dark surfaces), accurate copy including external-handoff behavior. |
| `keystore/arena-webview-demo.p12` + `arenawebview` credentials | Arena demo signing identity | None committed; secret-only signing. |
| Live tests `LiveArenaSmokeTest`, `GoogleSignInLiveTest`, `TurnstileProbeTest`, `AppSurfaceTest`, `ScreenDiagnosisTest`, `ResponsiveScrollTest`, `docs/evidence/screen-diagnosis/*`, `site-audit.yml` Arena URL list | Arena routes & selectors | Fresh deterministic emulator smoke tests (local served fixtures for allowlist/popup/scroll + live claude.ai `/login` load check that tolerates/reports bot interstitials honestly). |

---

## 7. Critical review — what is wrong, risky, outdated, or fragile

The complete running ledger with IDs, severity, reference evidence, fix, and verification method is in **[`docs/reference-flaws.md`](reference-flaws.md)**. Highest-impact findings:

1. **The reference's headline guarantee is false below the document layer (F-01, F-02, F-03).** `SUBRESOURCE` and `evaluateTunnel` allow *any* syntactically valid ASCII domain on `:443`, and `TunnelPolicyTest` enshrines `evil.example` being allowed. Combined with `Sec-Fetch-Dest` header dependence for subdocument detection, arbitrary subresources, WebSockets, and potentially iframes can reach arbitrary hosts — enabling data exfiltration if any script on the page is compromised, and making `allowedHosts()` / `thirdPartyHosts()` diagnostics misleading.
2. **Popup and window isolation has real bypasses and leaks (F-05, F-13, F-14).** `data:`/`blob:` popups bypass policy as "inert"; main-view load/reload/restore/back paths use the looser `evaluateNavigation` (permitting `SIGN_IN`); hidden blank popups never time out; popup errors can cover the primary view; nested auth popups can kill the active auth window; third-party cookies are enabled everywhere (F-06).
3. **Public signing key & lint disabled (F-04, F-20).** Anyone can sign updates with the committed key; debug and release collide; `abortOnError false` + `checkReleaseBuilds false` silence Android's security lint (e.g. `SetJavaScriptEnabled`, `AllowAllHostnameVerifier`, exported-component and backup checks).
4. **Path-prefix and redirect edge cases (F-12).** Non-slash-terminated prefixes like `/login` match `/loginfoo`; open-redirect query params (`return_to`, `continue`, `redirect_uri`) are ignored; `accounts.google.com` is whole-host with no entry-point constraint; `data:` is allowed for all subresource types.
5. **Privacy leaks in overlays, logs, and diagnostics (F-07, F-08).** Full blocked URLs (with OAuth query codes) rendered in the overlay; Dismiss reveals unverified WebView while watchdog/recovery skip behind the overlay; page diagnostics dump `location.href` and visible chat text to logcat and clipboard via hidden gestures in production builds; `PolicyMetrics.sanitizeUrl` leaves userinfo and `data:` payloads; incoming intent data logged raw.
6. **DoS / ANR / OOM surfaces in proxy and downloads (F-09, F-10).** Unbounded cached thread pool before tunnel cap, non-interruptible socket reads on `close()`, no idle timeout; main-thread unbounded `data:` decode/write; `blob:` → base64 → `data:` memory amplification; unsanitized filenames; `DownloadManager` follows redirects outside policy.
7. **Brittle UI hacks instead of platform-correct layout (F-16, F-17, F-18, F-19).** Auto-clicking DOM heuristics; O(N) layout scans with fixed timers that skip `fixed`/`absolute` composers; double `fitsSystemWindows` + deprecated inset APIs + `adjustResize` + monolithic `configChanges`; swipe-refresh competing with inner scrollers.
8. **Outdated toolchain and over-privileged / noisy CI (F-20, F-21).** AGP 8.7.3 / Gradle 8.11 / compileSdk 35 / webkit 1.12.1; no version catalog or distribution checksum; top-level `contents: write`; floating major action tags; write-token scheduled curl audit committing `[skip ci]` reports; deprecated APIs (`getSystemWindowInset*`, `systemUiVisibility`, `onBackPressed`, `startActivityForResult`, `setSavePassword`, `getColor`); string-grep source tests and emulator-only policy tests instead of fast JVM tests; stale comments (`equals` ignoring role, "trailing-dot-stripped", "file picker is refused", redundant `network_security_config` domain list, double-counted recovery metric, mislabelled CORS grep in CI).

### What we deliberately keep (re-implemented, not copied blindly)

- Pure-JVM, fail-closed WHATWG-aligned URL parser with exact canonical hosts and structured `BlockReason` / `PolicyResult`.
- Single Kotlin config file for the allowlist, with every entry carrying category, reason/evidence, exact host (tightly scoped wildcard only if Phase 2 proves necessity), path-prefix rules with segment boundaries, and **explicit per-surface permissions**: in-app navigation, auth/connector window, subresource, frame, tunnel, external handoff.
- Returning `false` for allowed same-policy navigations so Chromium preserves POST/cookies/redirects; synthetic empty `403` for intercepted denials; `ServiceWorkerClient` guard.
- Loopback `CONNECT`-only egress guard for WebSockets and anything WebView hooks miss — **strictly allowlisted**, bounded, and lifecycle-safe; fail closed before first load if `PROXY_OVERRIDE` cannot be installed.
- Separate in-app OAuth window only for user-initiated sign-in/connector flows that genuinely need `window.opener`/`postMessage`, with strict role fence, TTL, single active window, and origin-honest title.
- Native opaque blocked/offline/TLS overlay, never proceeding through TLS errors, Safe Browsing back-to-safety, renderer-gone replacement, zero JS interfaces, minimal permissions, `allowBackup=false` + `dataExtractionRules`, system CAs only, no cleartext anywhere.
- JVM regression-pinned allowlist tests, adversarial URL/fuzz tests, manifest/resource invariant tests, APK `badging` verification in CI, zero-test-result fail-closed detection, and honest reporting of unverified logged-in flows.
