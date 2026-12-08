# Reference analysis: `arena/c47799c2-arena-ai-apk` in `markcollege2026-droid/Arena.ai-apk`

Read-only study of the template this project was ported from. The reference wraps **arena.ai**; this
project wraps **claude.ai**, so every site-specific part had to be re-derived from measured evidence
(`docs/claude-dependency-map.md`) rather than copied.

The reference was read at commit `3849fe4` (`CI: record live site audit [skip ci]`), branch
`arena/c47799c2-arena-ai-apk`, 14,026 lines of Java across 69 source files (24 main, 45 test).

> Note on the branch name: the brief names the reference branch `arena/c47799c2-arena-ai`. The branch
> that exists in `Arena.ai-apk` is `arena/c47799c2-arena-ai-apk`; that is what was read. No other
> branch of that repository was opened.

---

## 1. Gradle structure

| Item | Reference | This project |
| --- | --- | --- |
| Build language | Groovy DSL (`build.gradle`, `settings.gradle`) | Kotlin DSL for the root and settings, Groovy for the module, **version catalog** (`gradle/libs.versions.toml`) |
| Modules | one (`:app`) | one (`:app`) |
| AGP | 8.7.3 | 8.7.3 (still the version `gradle/actions` sets up cleanly with Gradle 8.11.1) |
| Gradle | 8.11 (wrapper committed, jar + `.sha256` committed) | 8.11.1 (wrapper generated in CI, jar + `.sha256` committed) |
| `compileSdk` / `targetSdk` | 35 / 35 | 35 / 35 |
| `minSdk` | 24 | **26** |
| Java | 17 | 17 |
| Dependencies | `androidx.webkit:webkit:1.12.1`, `androidx.swiperefreshlayout:1.1.0`, JUnit 4.13.2, `androidx.test.{ext:junit,runner,core}` | same set, plus `androidx.test:rules`, all via the catalog |
| Namespace / applicationId | `app.arenawebview.locked` | `app.claudewebview.locked`, driven from one variable in `app/build.gradle` |
| Signing | **committed PKCS12 demo keystore** (`keystore/arena-webview-demo.p12`, password `arenawebview` in the build file) used for release builds | **no keystore committed**; release is signed only when CI secrets supply a key, otherwise `assembleRelease` is skipped and the APK is unsigned |
| Variants | `debug`, `release`; both same `applicationId`; minify off; lint `abortOnError false`, `checkReleaseBuilds false` | `debug`, `release`; same `applicationId`; minify off; lint non-blocking (findings are published) |
| `buildFeatures{ buildConfig }` | yes | yes, plus a `PRIMARY_URL` build field |
| Unit tests | `returnDefaultValues = false` | same, plus `testLogging` so CI prints each case name |

Notes:

* The committed keystore is the single worst decision in the reference build: it means every release APK
  of that project is signed with a key that is public. Nothing here inherits it (`ManifestPolicyTest.noKeystoreIsCommitted` and
  `noSigningMaterialIsCommitted` enforce that).
* The reference has no version catalog; versions are literals in `app/build.gradle`. The catalog is not
  cosmetic — it is what makes "is this dependency current?" one file to read.

## 2. How the allowlist is defined and enforced

**Definition.** `policy/ArenaAllowlist.java` — a pure-Java class with static lists, grouped into
`firstPartyEntries()`, `signInEntries()`, `captchaEntries()`, `connectorEntries()`, merged by host by
`merge()` and turned into a `PolicyConfig`. Every entry is an exact host plus optional path prefixes,
with a `Role` (`PRODUCT`, `ASSET`, `SIGN_IN`, `CONNECTOR`). There is no wildcard support at all.

**Enforcement layers.**

| Layer | Where | What it decides |
| --- | --- | --- |
| `shouldOverrideUrlLoading(WebResourceRequest)` | `web/ArenaWebViewClient` | main frame → `evaluatePrimaryDocument`; iframe → `evaluateSubdocument`. Allowed URLs return `false` (Chromium loads them natively, preserving POST bodies/cookies); refused return `true`. |
| `shouldInterceptRequest` | same | every request and every redirect hop; main frame → primary-document rules, `Sec-Fetch-Dest: iframe/frame/embed/object/fencedframe` → subdocument rules, else subresource rules. Refusals are answered with an in-process empty 403 (`BlockedResponses`). |
| Service worker client | `web/WebViewHardening.installServiceWorkerGuard` | same subresource rules on the service-worker transport. |
| Egress proxy | `net/EgressProxy` + `web/EgressGuard` | `ProxyController` sends **all** WebView connections (including WebSockets) to a loopback `CONNECT` proxy; `UrlPolicy.evaluateTunnel` decides per host:port. |
| Final-URL verification | `onPageStarted`, `onPageFinished`, `doUpdateVisitedHistory`, 3 s watchdog | if the WebView is ever seen on a non-approved URL, `clearHistory()` + reset to the start page. |
| Back navigation | `policy/BackNavigator` | the previous history entry is only visited if it still passes the policy. |

**Pop-ups / `onCreateWindow`.** `web/ArenaWebChromeClient.onCreateWindow` creates a hidden WebView with
`PopupRouterClient` and hands it to Chromium through the `WebViewTransport`. `PopupRouterClient` then
has exactly three outcomes: route the URL into the single visible WebView and destroy the window; keep
the window and let the activity show it as an in-app "sign-in window" (only for `SIGN_IN`/`CONNECTOR`
documents); or refuse. There is a bounded 8 s "staging" grace period for a first-party URL written into
a fresh pop-up before the provider redirect.

**Iframes.** Treated as `TrafficClass.SUBDOCUMENT`: same host/path rules as sub-resources, usable, but
never able to become the page. This is what makes the CAPTCHA widget renderable without making the
CAPTCHA host navigable.

**Deep links / intent filters.** None. The manifest has exactly one activity and one intent filter
(MAIN/LAUNCHER). Incoming intents are logged and ignored (`recordIncomingIntent`).

**External-link hand-off.** None: the reference refuses every `startActivity` (see §5). There is no
Custom Tab, no system-browser hand-off and no share sheet — by design, but it also means a link to
"docs" or "billing" simply does nothing.

**Network security config.** `res/xml/network_security_config.xml`: base config
`cleartextTrafficPermitted="false"` with system-only trust anchors and no `<debug-overrides>`; a
`<domain-config>` listing the first-party hosts, `accounts.google.com` and the connector OAuth hosts.
The domain list is documentation, not enforcement — Android cannot express an allow-list this way.

## 3. Authentication and authorization handling

* **Google sign-in** (`ENABLE_GOOGLE_SIGN_IN`): `accounts.google.com` is the only third-party host that
  may be a visible document outside a pop-up, plus asset entries for `ssl.gstatic.com`,
  `www.gstatic.com`, `apis.google.com`, `fonts.gstatic.com`, `lh3.googleusercontent.com`.
* **Pop-up OAuth flow.** The site opens a pop-up; the pop-up is promoted to an in-app `AuthWindow`
  (`ui/AuthWindow`, a `FrameLayout` child of the activity, not a second activity and not a system
  browser) so that `window.opener`/`postMessage` keep working. The window gets its own
  `ArenaWebChromeClient` so `window.close()` is delivered.
* **Redirect-based sign-in.** If the provider navigates the *main* frame instead, `AUTH_WINDOW_ONLY`
  is not applied to `accounts.google.com` for the primary document in the reference — so a sign-in page
  *can* take over the main WebView, and the user has no way back except the address-less back gesture.
* **Connector OAuth** (`ENABLE_AGENT_CONNECTORS`): GitHub, Notion (api + app + www), Linear, Supabase
  (api + dashboard), Vercel, Dropbox, each path-pinned to its documented authorize/login path, each
  allowed **only** as an auth-window document.
* **Cookies / session.** `CookieManager.setAcceptCookie(true)`,
  `setAcceptThirdPartyCookies(webView, true)`, flushed on pause. WebView state is saved to the
  instance-state Bundle; the restored history is re-verified on restore.
* **User agent.** The reference strips the `; wv` token from the platform UA so bot protection and
  identity providers see a plain Chrome build. Nothing else is changed.
* **Special-cased providers.** Google only; no Apple ID support (arena.ai does not offer it).
* **Custom Tabs.** Not used anywhere.

## 4. Injected CSS and JS

Two scripts, both injected only into first-party product pages of the primary WebView, on
`onPageFinished` and `doUpdateVisitedHistory`:

1. **`SIDEBAR_GUARD_SCRIPT`** (~150 lines). Forces `overflow-y: auto` on sidebar containers matched by
   `[data-sidebar="content"]`, `[data-slot="sidebar-content"]`, etc.; sets `min-height: 160px`;
   caps the sidebar footer at `25dvh`; hides `a[href*="youtube.com"]` promos; finds a "close" button
   inside promotional cards *by text, aria-label or SVG path data* and **clicks it**; rescans on a
   200 ms debounce via `MutationObserver`.
2. **`LAYOUT_GUARD_SCRIPT`** (~75 lines). If the document does not scroll, walks up from the element
   whose bottom exceeds the reachable height and sets `overflow-y: auto !important` on each ancestor
   that clips vertically; records the outcome in `data-arena-layout-guard`; re-runs at +2.5 s and +9 s.

There is no viewport meta rewriting, no safe-area handling and no keyboard/IME handling in the
reference at all. The reference's `PullToRefreshFrame` is the only keyboard-adjacent code (it adjusts
the top edge for the status-bar inset).

## 5. Other behaviour

* **File upload.** `onShowFileChooser` → `activity.onFileChooserRequested` → `ACTION_GET_CONTENT` with
  `EXTRA_ALLOW_MULTIPLE`/`EXTRA_MIME_TYPES`, launched through `super.startActivityForResult` (the
  activity's own overrides refuse everything else). Results are filtered to `content://` URIs.
* **Download.** A `DownloadListener` allows `https:`, `data:` and `blob:`; `https:` goes to
  `DownloadManager` with the page's cookies, `data:` is decoded to the app's external files dir,
  `blob:` is turned into a `data:` URL by injected script. Everything else is refused and counted.
* **Permissions.** `INTERNET` + `ACCESS_NETWORK_STATE` only. Camera/mic (`onPermissionRequest`) denied,
  geolocation denied, clipboard untouched, notifications never requested.
* **Error / offline pages.** A native `StatusOverlay` (blocked page, network error, egress-guard
  failure) plus toasts. No offline cache.
* **WebView settings.** JS, DOM storage, database storage, images, network loads, zoom, wide viewport,
  multiple windows on, JS-opens-windows off, file access off, content access on, mixed content never,
  geolocation off, form data off, save-password off, Safe Browsing on, UA `; wv` stripped. No JS bridge.
* **Back button.** `onBackPressed` → `BackNavigator.decide` (GO_BACK / SHOW_START / EXIT); exit needs a
  second press within 2.5 s; an Android 13+ `OnBackInvokedCallback` is registered as well.
* **Manifest.** One activity, `exported=true`, `launchMode=singleTop`, `taskAffinity=""`,
  `configChanges` covering everything (so a rotation never reloads the page), `windowSoftInputMode=adjustResize`,
  `allowBackup=false`, `fullBackupContent=false`, no `<queries>`.
* **Diagnostics.** Volume-up ×3 within 2 s, or a three-finger 500 ms hold, copies a counters report to
  the clipboard and logcat.

## 6. What is specific to arena.ai and had to be replaced

| Reference thing | Replacement |
| --- | --- |
| `arena.ai`, `www.arena.ai`, `auth/cdn/indexable/agent/code/help/status/trust.arena.ai` | measured claude.ai hosts only (`claude.ai`, `www.claude.ai`, `api.claude.ai`) — see the dependency map |
| `PRIMARY_URL = https://arena.ai/` | `https://claude.ai/` |
| `ENABLE_AGENT_CONNECTORS` host list (GitHub, Notion, Linear, Supabase, Vercel, Dropbox) | **empty**: no connector authorization host was observed for claude.ai in the logged-out map, so none is listed. The mechanism (role + path pin + auth-window-only) is kept, so adding one is a one-line change with evidence. |
| CAPTCHA = reCAPTCHA + Turnstile | claude.ai uses **Cloudflare Turnstile only**; reCAPTCHA hosts (`www.google.com/recaptcha/`, `recaptcha.net`) removed because they were never requested |
| Sidebar guard clicking promo close buttons | removed entirely (see `reference-flaws.md`) |
| `isHandoffStagingNavigation` staging paths (`/nextjs-api/sign-in/`, `/api/coding/`, ...) | claude.ai paths (`/login`, `/signup`, `/oauth/`, `/api/auth/`, `/magic-link`, `/auth/`) |
| `isCompletedMainPageReturn` checking `arena.ai` | `claude.ai` / `www.claude.ai` |
| "Arena WebView (Locked)" strings, `A` launcher icon | "Claude (Web)", neutral chat-bubble icon |
| UI strings that name Arena's first-party services | rewritten for claude.ai |

## 7. Critical review

The full list with severity and fix is in `docs/reference-flaws.md`. The headline items:

1. **A public signing key is committed** and used for every release (§1).
2. **The egress proxy's `evaluateTunnel` allows any well-formed DNS name on port 443.** The reference
   comment claims this is needed for "uploads, downloads and WebSockets"; it makes the proxy useless as
   an allow-list boundary — a page script can open a WebSocket to any host it likes, which is exactly
   what the proxy exists to prevent (`UrlPolicy.evaluateTunnel` last lines).
3. **A sign-in page can replace the main page.** Redirect-based Google sign-in is allowed as a primary
   document, so the "one WebView, one site" property is lost for the whole duration of a login.
4. **The injected script clicks buttons on the user's behalf** and identifies "close" by matching SVG
   path data — a site change turns it into a random-click bot; `isProtectedSidebarStructure` can return
   `true` for `body`, silently disabling the whole fix.
5. **`setDatabaseEnabled(true)`** plus no clearing of web storage means the site can persist data in a
   SQLite-backed store the app never inspects.
6. **`abortOnError = false`** for lint, with the only substitute being tests that the same commit can
   weaken.
7. **`startActivity` fully overridden to refuse** makes the file picker and downloads impossible from
   any code path that does not use `super.` — the reference has to call `super.startActivityForResult`
   explicitly, and any future refactor that drops that is a silent regression.
8. **No keyboard/IME handling, no viewport normalisation, no safe-area handling** — the exact class of
   bug the brief calls out ("scrollability and viewport fixes") is only half-addressed.
9. **The `AuthWindow` is a full-screen modal** with no address display and no way to tell which host a
   password is going to; the title is set from the last URL, which is better than nothing but not a
   security affordance.
10. **Diagnostics gesture**: three fingers held for 500 ms *and* released fires on a *tap* the page also
    sees, and Volume-Up ×3 conflicts with nothing on a phone but is undiscoverable.
