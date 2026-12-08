# claude.ai dependency map

> Generated deterministically by `tools/url-rules/build-dependency-map.mjs` from
> `ClaudeAllowlist.kt` and the verified CI evidence in `docs/evidence/`. Do not hand-edit;
> update inputs and re-run with `--check` in CI.

## 1. Provenance & confidence

- **Primary CI run:** [48186640399](https://github.com/markcollege2026-droid/Claude-site-wrapper/actions/runs/48186640399) · evidence SHA `24742b8c9faf7b04c5faa6ee4084ef1acc87ac72` · generated `2026-12-08T23:29:14.694Z`
- **Corroborating runs:** 48181840510, 48183202357, 48184540016, 48185760204 (see [docs/evidence/README.md](evidence/README.md))
- **Scope:** Logged-out public flows only; isolated CI Chromium contexts; zero credentials; no CAPTCHA solving.
- **Evidence sources:**
  - `docs/evidence/evidence-core.md (Check Run 147905063492)`
  - `docs/evidence/evidence-hosts.md (Check Run 147905068026)`
  - `docs/evidence/evidence-bundles.md (Check Run 147905072961)`
  - `docs/evidence/toolchain-versions.md (Check Run 147903385099)`

| Tier | Meaning |
|---|---|
| `OBSERVED_REQUEST` | Actual HTTP(S) request/navigation/frame/outbound link captured in CI HAR/DOM (highest confidence; still logged-out). |
| `PUBLIC_PROBE` | Direct unauthenticated GET of a public document or OIDC discovery document (e.g. Apple authorize shell, /.well-known). |
| `CSP_DECLARED` | Host/path present in claude.ai (or IdP popup) response CSP / Permissions-Policy, not requested in logged-out flows. |
| `BUNDLE_LITERAL` | URL/route string extracted from first-party claude.ai JS bundles; string presence is NOT proof of a network call. |
| `UNVERIFIED_LOGGED_IN` | Requires an authenticated session, MFA, payment, or connector grant; NEVER granted solely on speculation. |

### Counts

- **Allowlist rules:** 98 (96 exact-host + 2 bounded single-label wildcards: `hcaptcha-rotating-session-hosts`, `mcp-apps-single-label-frames`)
  - `IN_APP_NAVIGATION`: 1
  - `AUTH_AND_POPUP`: 3
  - `SUBRESOURCES_AND_FRAMES`: 75
  - `EXTERNAL_HANDOFF`: 19
- **Host matrix:** 108 entries → 67 granted, 41 explicitly denied with rationale.
- **Bundle strings:** 109 explicit URL origins, 116 plausible bare domain literals (100 NOT granted), 114 route literals across 88 scanned app bundles (of 289 discovered; wave-2 cap 90).

## 2. Observed logged-out flows

| Flow | Profile / viewport | Start → Final | HTTP | Requests / failed / popups | Title |
|---|---|---|---|---|---|
| `landing` | android-chrome · 412x915 | `https://claude.ai/` → `https://claude.ai/login` | 200 | 246 / 2 / 0 | Sign in or create an account \| Claude.ai |
| `login` | android-chrome · 412x915 | `https://claude.ai/login` → `https://claude.ai/login` | 403 | 18 / 2 / 0 | Just a moment... |
| `google-signin-chrome-ua` | android-chrome · 412x915 | `https://claude.ai/` → `https://claude.ai/login` | 200 | 277 / 2 / 1 | Sign in or create an account \| Claude.ai |
| `google-signin-webview-ua` | android-webview-wv · 412x915 | `https://claude.ai/` → `https://claude.ai/login` | 200 | 272 / 2 / 1 | Sign in or create an account \| Claude.ai |
| `apple-signin-start` | android-chrome · 412x915 | `https://claude.ai/` → `https://claude.ai/login` | 200 | 251 / 2 / 0 | Sign in or create an account \| Claude.ai |
| `email-magic-link-start` | android-chrome · 412x915 | `https://claude.ai/` → `https://claude.ai/api/challenge_redirect?to=[REDACTED]` | 200 | 267 / 7 / 0 | Just a moment... |
| `logged-out-chat` | android-chrome · 412x915 | `https://claude.ai/new` → `https://claude.ai/login?from=[REDACTED]&reauth=[REDACTED]&returnTo=%2Fnew%3F` | 200 | 25 / 8 / 0 | Just a moment... |
| `small-screen-ime` | android-chrome · 360x640 | `https://claude.ai/new` → `https://claude.ai/login?from=[REDACTED]&reauth=[REDACTED]&returnTo=%2Fnew%3F` | 200 | 252 / 8 / 0 | Sign in or create an account \| Claude.ai |
| `not-found` | android-chrome · 412x915 | `https://claude.ai/this-route-does-not-exist-4f8a2c19` → `https://claude.ai/api/challenge_redirect?to=[REDACTED]` | 200 | 216 / 5 / 0 | Just a moment... |
| `invalid-chat-logged-out` | android-chrome · 412x915 | `https://claude.ai/chat/:uuid` → `https://claude.ai/login?from=[REDACTED]&reauth=[REDACTED]&returnTo=%2Fchat%2F00000000-0000-4000-8000-000000000000%3F` | 200 | 25 / 8 / 0 | Just a moment... |
| `apple-idp-public-shell` | android-chrome · 412x915 | `https://appleid.apple.com/auth/authorize` → `https://appleid.apple.com/auth/authorize` | 200 | 12 / 0 / 0 | Sign in to Apple Account |

### First-party `claude.ai` API / challenge calls observed

| Method | Path | Type | HTTP statuses | Flows |
|---|---|---|---|---|
| `GET` | `/edge-api/bootstrap` | fetch | 200 | apple-signin-start, email-magic-link-start, google-signin-chrome-ua, google-signin-webview-ua, landing, not-found, small-screen-ime |
| `GET` | `/edge-api/client-health/check` | fetch | 200 | apple-signin-start, google-signin-chrome-ua, google-signin-webview-ua, landing, small-screen-ime |
| `POST` | `/api/event_logging/v2/batch` | fetch | 403 | apple-signin-start, email-magic-link-start, google-signin-chrome-ua, google-signin-webview-ua, landing, small-screen-ime |
| `POST` | `/api/v2/rum` | fetch | 403 | apple-signin-start, email-magic-link-start, google-signin-chrome-ua, google-signin-webview-ua, landing, small-screen-ime |
| `POST` | `/cdn-cgi/challenge-platform/h/b/jsd/oneshot/bf2c3846b6c1/<opaque:73>/a66f89d74d225fe0` | xhr | 200 | landing |
| `POST` | `/cdn-cgi/challenge-platform/h/b/fo/<opaque:65>/a66f89f8dbb8deea/<opaque:130>` | xhr | 200 | login |
| `POST` | `/cdn-cgi/challenge-platform/h/b/jsd/oneshot/bf2c3846b6c1/<opaque:73>/a66f8a1988f468f2` | xhr | 200 | google-signin-chrome-ua |
| `POST` | `/cdn-cgi/challenge-platform/h/b/jsd/oneshot/bf2c3846b6c1/<opaque:73>/a66f8ab0fab38157` | xhr | 200 | google-signin-webview-ua |
| `POST` | `/cdn-cgi/challenge-platform/h/b/jsd/oneshot/bf2c3846b6c1/<opaque:73>/a66f8b483b766e05` | xhr | 200 | apple-signin-start |
| `GET` | `/api/auth/login_methods` | fetch | 403 | email-magic-link-start |
| `GET` | `/api/challenge_redirect` | document | 307 | email-magic-link-start, not-found |
| `POST` | `/cdn-cgi/challenge-platform/h/b/fo/<opaque:65>/a66f8bd17feb5907/<opaque:130>` | xhr | 200 | email-magic-link-start |
| `POST` | `/cdn-cgi/challenge-platform/h/b/jsd/oneshot/bf2c3846b6c1/<opaque:73>/a66f8bbf9c30a33b` | xhr | 200 | email-magic-link-start |
| `POST` | `/cdn-cgi/challenge-platform/h/b/fo/<opaque:65>/a66f8c1d0edadef6/<opaque:130>` | xhr | 200 | logged-out-chat |
| `POST` | `/cdn-cgi/challenge-platform/h/b/jsd/oneshot/bf2c3846b6c1/<opaque:73>/a66f8c50c84ca33b` | xhr | 200 | small-screen-ime |
| `GET` | `/api/billing/promotion/this-route-does-not-exist-4f8a2c19` | fetch | 403 | not-found |
| `POST` | `/cdn-cgi/challenge-platform/h/b/fo/<opaque:65>/a66f8c941a5d30b1/<opaque:130>` | xhr | 200 | not-found |
| `POST` | `/cdn-cgi/challenge-platform/h/b/jsd/oneshot/bf2c3846b6c1/<opaque:73>/a66f8c8c6f08def6` | xhr | 200 | not-found |
| `POST` | `/cdn-cgi/challenge-platform/h/b/fo/<opaque:65>/a66f8cafafd2d467/<opaque:130>` | xhr | 200 | invalid-chat-logged-out |

### Layout / IME evidence

- `small-screen-ime` (360×640, shrunk to 360×360): `docScrolled=false`, `docScrollHeight==clientHeight` on the shell; scrolling happens inside nested `div` containers (`programmaticScrollMoved=true`). Consequence: **no pull-to-refresh wrapper** over chat, single `WindowInsetsCompat` owner with `adjustResize` + IME inset padding on the WebView container, never per-frame O(N) JS height polling (F-18..F-20).

## 3. Authentication & callback graphs

### Google OAuth (popup)

**Evidence:** OBSERVED_REQUEST (identifier page only; no credentials entered)

1. User taps "Continue with Google" on https://claude.ai/login (requires user gesture).
2. claude.ai opens popup https://accounts.google.com/o/oauth2/v2/auth (client_id, PKCE code_challenge, redirect_uri=https://claude.ai/login/popup-google-auth).
3. accounts.google.com 302 -> /v3/signin/identifier (HTTP 200; Chrome UA & honest ; wv) UA both reach identifier).
4. Popup subresources: www.gstatic.com /_/mss/boq-identity/* + /images/branding/googleg_gradient/*, fonts.gstatic.com /s/googlesans/*, lh3.googleusercontent.com avatar, play.google.com /log; frames: accounts.youtube.com /accounts/CheckConnection, accounts.google.com /_/bscframe.
5. Main page GSI/FedCM: accounts.google.com /gsi/{client,style,status,fedcm/*}, google.com /.well-known/web-identity.
6. UNVERIFIED after identifier: credential/2SV completion, redirect back to claude.ai/login/popup-google-auth, and postMessage/opener handoff to claude.ai (manual QA; see docs/manual-qa.md).

### Sign in with Apple

**Evidence:** BUNDLE_LITERAL + PUBLIC_PROBE (claude.ai click hCaptcha-gated; Apple shell probed without client_id)

1. User taps "Continue with Apple" on https://claude.ai/login; claude.ai requires hCaptcha first (0 popups in CI datacenter run; imgs3.hcaptcha.com visual tip observed in run 48181840510).
2. App bundles (signin-DU2EyakY.js / 35e4be2d27f0f417): first-party /api/auth/apple/start -> appleid.apple.com/auth/authorize -> callback /login/apple-callback (also /login/continue).
3. Public probe: appleid.apple.com/.well-known/openid-configuration 200; appleid.apple.com/auth/authorize 200 (12 requests, 0 failed) loading appleid.cdn-apple.com/appleauth/* and www.apple.com/wss/*.
4. UNVERIFIED: real client_id authorize -> /appleauth/auth/signin -> Apple credentials/2FA -> /login/apple-callback (manual QA).

### Email magic link / verification code

**Evidence:** OBSERVED_REQUEST up to Cloudflare challenge; BUNDLE_LITERAL for send/verify endpoints

1. Submitting reserved wrapper-probe@example.invalid calls POST /api/auth/login_methods -> 403 cf-mitigated: challenge from CI IP.
2. Browser navigates /api/challenge_redirect?to=[REDACTED] (307) -> Cloudflare Turnstile interstitial (challenges.cloudflare.com + brunhild.challenges.cloudflare.com).
3. Bundle literals: /api/auth/send_magic_link, /api/auth/verify_magic_link, /login/verify-device.
4. UNVERIFIED: real inbox delivery, code/link redemption, session cookie issuance (manual QA).

### Enterprise SSO / MFA / WebAuthn / MCP OAuth

**Evidence:** BUNDLE_LITERAL only (UNVERIFIED_LOGGED_IN)

1. Route literals: /login/sso-providers, /api/auth/mfa*, /api/auth/step_up/webauthn/*, /api/auth/session_reattest/webauthn*, /oauth/authorize, /oauth/device, /oauth/code/callback, /api/mcp/auth_callback, /settings/mcp/*.
2. IdP suffix literals (okta.com, workos.com, login.microsoftonline.com, cloudflareaccess.com) are NOT wildcarded; arbitrary customer IdP/MCP domains are default-denied and require an exact-host review (docs/blockers.md).

## 4. Active allowlist by bucket (machine source: `ClaudeAllowlist.kt`)

### IN_APP_NAVIGATION

| Rule ID | Host pattern | Surfaces | Path pins | Evidence | Purpose |
|---|---|---|---|---|---|---|
| `claude-app-origin` | `claude.ai` | AUTH_WINDOW_DOCUMENT, SUBDOCUMENT, SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `OBSERVED_REQUEST` | first-party app |

### AUTH_AND_POPUP

| Rule ID | Host pattern | Surfaces | Path pins | Evidence | Purpose |
|---|---|---|---|---|---|---|
| `google-accounts-identity` | `accounts.google.com` | AUTH_WINDOW_DOCUMENT, SUBDOCUMENT, SUBRESOURCE, TUNNEL | `/gsi`, `/o/oauth2`, `/v3/signin`, `/signin`, `/_/bscframe`, `/generate_204`, `/.well-known/openid-configuration` | `OBSERVED_REQUEST` | auth / identity (Google) |
| `google-accounts-connection-check` | `accounts.youtube.com` | AUTH_WINDOW_DOCUMENT, SUBDOCUMENT, SUBRESOURCE, TUNNEL | `/accounts/CheckConnection` | `OBSERVED_REQUEST` | auth / identity (Google connection check) |
| `apple-id-identity` | `appleid.apple.com` | AUTH_WINDOW_DOCUMENT, SUBRESOURCE, TUNNEL | `/auth`, `/appleauth/auth`, `/.well-known/openid-configuration` | `PUBLIC_PROBE` | auth / identity (Apple) |

### SUBRESOURCES_AND_FRAMES

| Rule ID | Host pattern | Surfaces | Path pins | Evidence | Purpose |
|---|---|---|---|---|---|---|
| `anthropic-app-asset-proxy` | `assets-proxy.anthropic.com` | SUBRESOURCE, TUNNEL | `/claude-ai` | `OBSERVED_REQUEST` | first-party CDN / app bundles |
| `claude-static-assets` | `assets.claude.ai` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | first-party CDN / fonts & media |
| `claude-frame-hosts-a` | `a.claude.ai` | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | first-party isolated frame |
| `claude-frame-hosts-sealed-entry` | `sealed-entry.claude.ai` | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | first-party isolated frame |
| `anthropic-api-directory-and-logging` | `api.anthropic.com` | SUBRESOURCE, TUNNEL | `/api/directory`, `/api/event_logging` | `CSP_DECLARED` | first-party Anthropic API |
| `claude-com-changelog-feed` | `claude.com` | SUBRESOURCE, TUNNEL | `/shared/changelog-posts.json` | `CSP_DECLARED` | first-party content feed |
| `sprig-anthropic-survey-cdn` | `s-cdn.anthropic.com` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `OBSERVED_REQUEST` | analytics / in-product survey |
| `hcaptcha-loader` | `js.hcaptcha.com` | SUBRESOURCE, TUNNEL | `/1` | `OBSERVED_REQUEST` | bot challenge (hCaptcha) |
| `hcaptcha-api` | `api.hcaptcha.com` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `OBSERVED_REQUEST` | bot challenge (hCaptcha) |
| `hcaptcha-frame-and-scripts` | `newassets.hcaptcha.com` | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `/captcha`, `/c` | `OBSERVED_REQUEST` | bot challenge (hCaptcha) |
| `hcaptcha-challenge-images` | `imgs3.hcaptcha.com` | SUBRESOURCE, TUNNEL | `/tip` | `OBSERVED_REQUEST` | bot challenge (hCaptcha) |
| `hcaptcha-rotating-session-hosts` | `*.w.hcaptcha.com` (`^[0-9a-f]{10,16}$`) | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `OBSERVED_REQUEST` | bot challenge (hCaptcha session host) |
| `hcaptcha-apex` | `hcaptcha.com` | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | bot challenge (hCaptcha) |
| `cloudflare-turnstile` | `challenges.cloudflare.com` | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `/turnstile`, `/cdn-cgi/challenge-platform` | `OBSERVED_REQUEST` | bot challenge (Cloudflare Turnstile / managed challenge) |
| `cloudflare-challenge-brunhild-worker` | `brunhild.challenges.cloudflare.com` | SUBRESOURCE, TUNNEL | `/cdn-cgi/challenge-platform` | `OBSERVED_REQUEST` | bot challenge (Cloudflare managed challenge) |
| `google-fedcm-well-known` | `google.com` | SUBRESOURCE, TUNNEL | `/.well-known/web-identity` | `OBSERVED_REQUEST` | auth / identity (FedCM) |
| `google-www-csp-and-favicons` | `www.google.com` | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | auth / identity & favicon |
| `google-signin-boq-static` | `www.gstatic.com` | SUBRESOURCE, TUNNEL | `/_/mss/boq-identity`, `/images/branding/googleg_gradient` | `OBSERVED_REQUEST` | auth / identity static assets |
| `google-signin-ssl-gstatic` | `ssl.gstatic.com` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | auth / identity static assets |
| `google-account-avatar` | `lh3.googleusercontent.com` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `OBSERVED_REQUEST` | auth / identity media |
| `google-signin-play-log` | `play.google.com` | SUBRESOURCE, TUNNEL | `/log` | `OBSERVED_REQUEST` | auth / identity telemetry |
| `google-fonts-static` | `fonts.gstatic.com` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `OBSERVED_REQUEST` | fonts / CDN |
| `apple-id-static-cdn` | `appleid.cdn-apple.com` | SUBRESOURCE, TUNNEL | `/appleauth` | `OBSERVED_REQUEST` | auth / identity static assets (Apple) |
| `apple-web-static-wss` | `www.apple.com` | SUBRESOURCE, TUNNEL | `/wss` | `OBSERVED_REQUEST` | auth / identity static assets (Apple) |
| `stripe-js-frame` | `js.stripe.com` | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | payments (Stripe) |
| `stripe-m-network-frame` | `m.stripe.network` | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | payments (Stripe) |
| `stripe-r-frame` | `r.stripe.com` | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | payments (Stripe) |
| `stripe-b-cdn-frame` | `b.stripecdn.com` | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | payments (Stripe) |
| `stripe-api-subresource` | `api.stripe.com` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | payments (Stripe) |
| `google-pay-frame` | `pay.google.com` | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | payments (Google Pay) |
| `claudeusercontent-www-frame` | `www.claudeusercontent.com` | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | isolated artifact / user content frame |
| `claudeusercontent-gdrive-frame` | `gdrive.claudeusercontent.com` | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | connector content frame (Google Drive) |
| `claudeusercontent-repl-frame` | `repl.claudeusercontent.com` | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | isolated analysis / code frame |
| `claudeusercontent-pages-frame` | `pages.claudeusercontent.com` | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | isolated published / artifact page frame |
| `claudeusercontent-maps-frame` | `maps.claudeusercontent.com` | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | isolated maps artifact frame |
| `claudeusercontent-support-frame` | `support.claudeusercontent.com` | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | support content frame |
| `claudeusercontent-captcha-frame` | `captcha.claudeusercontent.com` | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | isolated challenge frame |
| `mcp-sandbox-frame` | `sandbox.claudemcpcontent.com` | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | connector / MCP Apps sandbox frame |
| `mcp-apps-single-label-frames` | `*.claudemcpcontent.com` (`^[a-z0-9](?:[a-z0-9-]{0,38}[a-z0-9])?$`) | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | connector / MCP Apps sandbox frame |
| `intercom-js-cdn` | `js.intercomcdn.com` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | support widget (Intercom) |
| `intercom-fonts-cdn` | `fonts.intercomcdn.com` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | support widget (Intercom) |
| `intercom-widget-frame` | `widget.intercom.io` | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `/widget` | `BUNDLE_LITERAL` | support widget (Intercom) |
| `intercom-sheets-frame` | `intercom-sheets.com` | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | support widget (Intercom) |
| `intercom-reporting-frame` | `www.intercom-reporting.com` | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | support widget (Intercom) |
| `datadog-rum-fallback-intake` | `browser-intake-us5-datadoghq.com` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `OBSERVED_REQUEST` | telemetry / RUM |
| `google-maps-places-api` | `maps.googleapis.com` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | integrations / location API |
| `google-places-api` | `places.googleapis.com` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | integrations / location API |
| `goodstack-nonprofit-verification` | `api.goodstack.io` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | integrations / nonprofit discount verification |
| `intercom-api-intercom-io` | `api.intercom.io` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | Support messenger REST API |
| `intercom-api-eu-intercom-io` | `api.eu.intercom.io` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | Support messenger EU REST API |
| `intercom-api-au-intercom-io` | `api.au.intercom.io` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | Support messenger AU REST API |
| `intercom-api-iam-intercom-io` | `api-iam.intercom.io` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | Support messenger identity/session API (also form-action) |
| `intercom-api-iam-eu-intercom-io` | `api-iam.eu.intercom.io` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | Support messenger EU identity/session API (also form-action) |
| `intercom-api-iam-au-intercom-io` | `api-iam.au.intercom.io` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | Support messenger AU identity/session API (also form-action) |
| `intercom-api-ping-intercom-io` | `api-ping.intercom.io` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | Support messenger presence ping |
| `intercom-messenger-apps-intercom-io` | `messenger-apps.intercom.io` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | Support messenger embedded app form target (enforced form-action) |
| `intercom-messenger-apps-eu-intercom-io` | `messenger-apps.eu.intercom.io` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | Support messenger EU embedded app form target (enforced form-action) |
| `intercom-messenger-apps-au-intercom-io` | `messenger-apps.au.intercom.io` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | Support messenger AU embedded app form target (enforced form-action) |
| `intercom-via-intercom-io` | `via.intercom.io` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | Support messenger bootstrap endpoint |
| `intercom-nexus-websocket-a-intercom-io` | `nexus-websocket-a.intercom.io` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | Support messenger realtime wss/https channel A |
| `intercom-nexus-websocket-b-intercom-io` | `nexus-websocket-b.intercom.io` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | Support messenger realtime wss/https channel B |
| `intercom-nexus-europe-websocket-intercom-io` | `nexus-europe-websocket.intercom.io` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | Support messenger EU realtime wss/https channel |
| `intercom-nexus-australia-websocket-intercom-io` | `nexus-australia-websocket.intercom.io` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | Support messenger AU realtime wss/https channel |
| `intercom-uploads-intercomcdn-com` | `uploads.intercomcdn.com` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | Support attachment upload/download CDN |
| `intercom-uploads-intercomcdn-eu` | `uploads.intercomcdn.eu` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | Support EU attachment upload CDN |
| `intercom-uploads-au-intercomcdn-com` | `uploads.au.intercomcdn.com` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | Support AU attachment upload CDN |
| `intercom-uploads-eu-intercomcdn-com` | `uploads.eu.intercomcdn.com` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | Support EU attachment upload CDN (alternate) |
| `intercom-uploads-intercomusercontent-com` | `uploads.intercomusercontent.com` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | Support user-content upload host |
| `intercom-downloads-intercomcdn-com` | `downloads.intercomcdn.com` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | Support media download CDN (media-src) |
| `intercom-downloads-intercomcdn-eu` | `downloads.intercomcdn.eu` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | Support EU media download CDN (media-src) |
| `intercom-downloads-au-intercomcdn-com` | `downloads.au.intercomcdn.com` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | Support AU media download CDN (media-src) |
| `google-api-fcmregistrations-googleapis-com` | `fcmregistrations.googleapis.com` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | Web-push FCM registration endpoint (web notifications unverified) |
| `google-api-firebaseinstallations-googleapis-com` | `firebaseinstallations.googleapis.com` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | Firebase installation endpoint backing web push |
| `google-api-translate-pa-googleapis-com` | `translate-pa.googleapis.com` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | Private/audited Google Translate element endpoint |
| `google-api-translate-googleapis-com` | `translate.googleapis.com` | SUBRESOURCE, TUNNEL | `/` (host-wide for this surface) | `CSP_DECLARED` | Google Translate API endpoint |

### EXTERNAL_HANDOFF

| Rule ID | Host pattern | Surfaces | Path pins | Evidence | Purpose |
|---|---|---|---|---|---|---|
| `handoff-claude-marketing` | `claude.com` | EXTERNAL_HANDOFF | — | `OBSERVED_REQUEST` | first-party marketing / product pages |
| `handoff-www-claude-marketing` | `www.claude.com` | EXTERNAL_HANDOFF | — | `BUNDLE_LITERAL` | first-party marketing / Chrome extension |
| `handoff-claude-platform-docs` | `platform.claude.com` | EXTERNAL_HANDOFF | — | `OBSERVED_REQUEST` | first-party developer docs |
| `handoff-claude-code-docs` | `code.claude.com` | EXTERNAL_HANDOFF | `/docs` | `BUNDLE_LITERAL` | first-party Claude Code docs |
| `handoff-claude-academy` | `academy.claude.com` | EXTERNAL_HANDOFF | — | `OBSERVED_REQUEST` | first-party learning |
| `handoff-claude-dev` | `claude.dev` | EXTERNAL_HANDOFF | — | `OBSERVED_REQUEST` | first-party Claude Code |
| `handoff-claude-support` | `support.claude.com` | EXTERNAL_HANDOFF | — | `CSP_DECLARED` | first-party support |
| `handoff-anthropic-support` | `support.anthropic.com` | EXTERNAL_HANDOFF | — | `OBSERVED_REQUEST` | first-party support (legacy) |
| `handoff-www-anthropic-legal` | `www.anthropic.com` | EXTERNAL_HANDOFF | — | `OBSERVED_REQUEST` | first-party legal / privacy / security |
| `handoff-anthropic-apex` | `anthropic.com` | EXTERNAL_HANDOFF | — | `BUNDLE_LITERAL` | first-party corporate |
| `handoff-claude-status` | `status.claude.com` | EXTERNAL_HANDOFF | — | `BUNDLE_LITERAL` | first-party service status |
| `handoff-anthropic-status` | `status.anthropic.com` | EXTERNAL_HANDOFF | — | `OBSERVED_REQUEST` | first-party service status |
| `handoff-anthropic-trust` | `trust.anthropic.com` | EXTERNAL_HANDOFF | — | `OBSERVED_REQUEST` | first-party trust center |
| `handoff-cloudflare-challenge-info` | `www.cloudflare.com` | EXTERNAL_HANDOFF | — | `OBSERVED_REQUEST` | bot challenge info |
| `handoff-google-account-help` | `support.google.com` | EXTERNAL_HANDOFF | `/accounts` | `OBSERVED_REQUEST` | identity provider help |
| `handoff-intercom-help` | `intercom.help` | EXTERNAL_HANDOFF | — | `CSP_DECLARED` | support help articles |
| `handoff-youtube-videos` | `www.youtube.com` | EXTERNAL_HANDOFF | `/watch`, `/shorts`, `/embed` | `CSP_DECLARED` | media / product videos |
| `handoff-play-store-official-app` | `play.google.com` | EXTERNAL_HANDOFF | `/store/apps/details` | `BUNDLE_LITERAL` | official app download |
| `handoff-helpline-wellbeing` | `claude.findahelpline.com` | EXTERNAL_HANDOFF | `/i/claude` | `BUNDLE_LITERAL` | wellbeing / crisis resources |

## 5. Host-matrix reconciliation (every CI host accounted for)

### 5a. Granted hosts

| Host | Live roles | Statuses | Surfaces | Rule IDs |
|---|---|---|---|---|
| `*.w.hcaptcha.com` (18 rotating) | subresource | 200 | SUBRESOURCE, TUNNEL | `hcaptcha-rotating-session-hosts` |
| `a.claude.ai` | CSP/literal only | — | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `claude-frame-hosts-a` |
| `academy.claude.com` | outbound-link | — | EXTERNAL_HANDOFF | `handoff-claude-academy` |
| `accounts.google.com` | document, iframe, initiator-document, navigation, outbound-link, popup, popup-frame, popup-navigation, redirect-hop, subresource | 200, 204, 302 | AUTH_WINDOW_DOCUMENT, SUBDOCUMENT, SUBRESOURCE, TUNNEL | `google-accounts-identity` |
| `accounts.youtube.com` | iframe, navigation, popup-frame | 200 | AUTH_WINDOW_DOCUMENT, SUBDOCUMENT, SUBRESOURCE, TUNNEL | `google-accounts-connection-check` |
| `api-iam.au.intercom.io` | CSP/literal only | — | SUBRESOURCE, TUNNEL | `intercom-api-iam-au-intercom-io` |
| `api-iam.eu.intercom.io` | CSP/literal only | — | SUBRESOURCE, TUNNEL | `intercom-api-iam-eu-intercom-io` |
| `api-iam.intercom.io` | CSP/literal only | — | SUBRESOURCE, TUNNEL | `intercom-api-iam-intercom-io` |
| `api.hcaptcha.com` | subresource | 200 | SUBRESOURCE, TUNNEL | `hcaptcha-api` |
| `appleid.apple.com` | document, initiator-document, navigation, outbound-link | 200 | AUTH_WINDOW_DOCUMENT, SUBRESOURCE, TUNNEL | `apple-id-identity` |
| `appleid.cdn-apple.com` | subresource | 200 | SUBRESOURCE, TUNNEL | `apple-id-static-cdn` |
| `assets-proxy.anthropic.com` | subresource | 200, 403 | SUBRESOURCE, TUNNEL | `anthropic-app-asset-proxy` |
| `assets.claude.ai` | CSP/literal only | 403 | SUBRESOURCE, TUNNEL | `claude-static-assets` |
| `b.stripecdn.com` | CSP/literal only | — | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `stripe-b-cdn-frame` |
| `browser-intake-us5-datadoghq.com` | subresource | — | SUBRESOURCE, TUNNEL | `datadog-rum-fallback-intake` |
| `brunhild.challenges.cloudflare.com` | subresource | — | SUBRESOURCE, TUNNEL | `cloudflare-challenge-brunhild-worker` |
| `captcha.claudeusercontent.com` | CSP/literal only | — | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `claudeusercontent-captcha-frame` |
| `challenges.cloudflare.com` | iframe, initiator-document, navigation, subresource | 200, 401 | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `cloudflare-turnstile` |
| `claude.ai` | document, initiator-document, navigation, outbound-link, redirect-hop, subresource | 200, 302, 307, 403, 404 | AUTH_WINDOW_DOCUMENT, SUBDOCUMENT, SUBRESOURCE, TUNNEL | `claude-app-origin` |
| `claude.com` | outbound-link | — | EXTERNAL_HANDOFF, SUBRESOURCE, TUNNEL | `claude-com-changelog-feed`, `handoff-claude-marketing` |
| `claude.dev` | outbound-link | — | EXTERNAL_HANDOFF | `handoff-claude-dev` |
| `downloads.au.intercomcdn.com` | CSP/literal only | — | SUBRESOURCE, TUNNEL | `intercom-downloads-au-intercomcdn-com` |
| `downloads.intercomcdn.com` | CSP/literal only | — | SUBRESOURCE, TUNNEL | `intercom-downloads-intercomcdn-com` |
| `downloads.intercomcdn.eu` | CSP/literal only | — | SUBRESOURCE, TUNNEL | `intercom-downloads-intercomcdn-eu` |
| `fonts.gstatic.com` | subresource | 200 | SUBRESOURCE, TUNNEL | `google-fonts-static` |
| `fonts.intercomcdn.com` | CSP/literal only | — | SUBRESOURCE, TUNNEL | `intercom-fonts-cdn` |
| `gdrive.claudeusercontent.com` | CSP/literal only | — | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `claudeusercontent-gdrive-frame` |
| `google.com` | subresource | 200 | SUBRESOURCE, TUNNEL | `google-fedcm-well-known` |
| `hcaptcha.com` | CSP/literal only | — | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `hcaptcha-apex` |
| `imgs3.hcaptcha.com` | subresource | 200 | SUBRESOURCE, TUNNEL | `hcaptcha-challenge-images` |
| `intercom-sheets.com` | CSP/literal only | — | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `intercom-sheets-frame` |
| `intercom.help` | CSP/literal only | — | EXTERNAL_HANDOFF | `handoff-intercom-help` |
| `js.hcaptcha.com` | subresource | 200 | SUBRESOURCE, TUNNEL | `hcaptcha-loader` |
| `js.intercomcdn.com` | CSP/literal only | — | SUBRESOURCE, TUNNEL | `intercom-js-cdn` |
| `js.stripe.com` | CSP/literal only | — | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `stripe-js-frame` |
| `lh3.googleusercontent.com` | subresource | 200 | SUBRESOURCE, TUNNEL | `google-account-avatar` |
| `m.stripe.network` | CSP/literal only | — | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `stripe-m-network-frame` |
| `maps.claudeusercontent.com` | CSP/literal only | — | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `claudeusercontent-maps-frame` |
| `messenger-apps.au.intercom.io` | CSP/literal only | — | SUBRESOURCE, TUNNEL | `intercom-messenger-apps-au-intercom-io` |
| `messenger-apps.eu.intercom.io` | CSP/literal only | — | SUBRESOURCE, TUNNEL | `intercom-messenger-apps-eu-intercom-io` |
| `messenger-apps.intercom.io` | CSP/literal only | — | SUBRESOURCE, TUNNEL | `intercom-messenger-apps-intercom-io` |
| `newassets.hcaptcha.com` | iframe, initiator-document, navigation, subresource | 200 | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `hcaptcha-frame-and-scripts` |
| `pages.claudeusercontent.com` | CSP/literal only | — | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `claudeusercontent-pages-frame` |
| `pay.google.com` | CSP/literal only | — | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `google-pay-frame` |
| `platform.claude.com` | outbound-link | — | EXTERNAL_HANDOFF | `handoff-claude-platform-docs` |
| `play.google.com` | subresource | 200 | EXTERNAL_HANDOFF, SUBRESOURCE, TUNNEL | `google-signin-play-log`, `handoff-play-store-official-app` |
| `r.stripe.com` | CSP/literal only | — | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `stripe-r-frame` |
| `repl.claudeusercontent.com` | CSP/literal only | — | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `claudeusercontent-repl-frame` |
| `s-cdn.anthropic.com` | subresource | 200 | SUBRESOURCE, TUNNEL | `sprig-anthropic-survey-cdn` |
| `sandbox.claudemcpcontent.com` | CSP/literal only | — | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `mcp-sandbox-frame`, `mcp-apps-single-label-frames` |
| `sealed-entry.claude.ai` | CSP/literal only | — | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `claude-frame-hosts-sealed-entry` |
| `ssl.gstatic.com` | CSP/literal only | — | SUBRESOURCE, TUNNEL | `google-signin-ssl-gstatic` |
| `status.anthropic.com` | outbound-link | — | EXTERNAL_HANDOFF | `handoff-anthropic-status` |
| `support.anthropic.com` | outbound-link | — | EXTERNAL_HANDOFF | `handoff-anthropic-support` |
| `support.claude.com` | CSP/literal only | — | EXTERNAL_HANDOFF | `handoff-claude-support` |
| `support.claudeusercontent.com` | CSP/literal only | — | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `claudeusercontent-support-frame` |
| `support.google.com` | outbound-link | — | EXTERNAL_HANDOFF | `handoff-google-account-help` |
| `translate.googleapis.com` | CSP/literal only | — | SUBRESOURCE, TUNNEL | `google-api-translate-googleapis-com` |
| `trust.anthropic.com` | outbound-link | — | EXTERNAL_HANDOFF | `handoff-anthropic-trust` |
| `www.anthropic.com` | outbound-link | — | EXTERNAL_HANDOFF | `handoff-www-anthropic-legal` |
| `www.apple.com` | outbound-link, subresource | 200 | SUBRESOURCE, TUNNEL | `apple-web-static-wss` |
| `www.claudeusercontent.com` | CSP/literal only | — | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `claudeusercontent-www-frame` |
| `www.cloudflare.com` | outbound-link | — | EXTERNAL_HANDOFF | `handoff-cloudflare-challenge-info` |
| `www.google.com` | CSP/literal only | — | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `google-www-csp-and-favicons` |
| `www.gstatic.com` | subresource | 200 | SUBRESOURCE, TUNNEL | `google-signin-boq-static` |
| `www.intercom-reporting.com` | CSP/literal only | — | SUBDOCUMENT, SUBRESOURCE, TUNNEL | `intercom-reporting-frame` |
| `www.youtube.com` | CSP/literal only | — | EXTERNAL_HANDOFF | `handoff-youtube-videos` |

### 5b. Explicitly denied hosts & impact

| Host | Disposition | Live roles | Impact / rationale |
|---|---|---|---|
| `account.apple.com` | `DENIED_IDP_CSP_ONLY` | CSP only | Apple shell frame-src declaration; zero requests in public-shell probe. |
| `ajax.googleapis.com` | `DENIED_IDP_CSP_ONLY` | CSP only | Google sign-in fallback JS host declared in Google popup script-src; zero requests in all runs. |
| `akamaized.net` | `DENIED_BROAD_WILDCARD_CSP` | CSP only | Shared Akamai `*.akamaized.net` default-src wildcard refused (multi-tenant CDN); zero requests observed. |
| `alg13.dnstest.challenges.cloudflare.com` | `DENIED_DNS_PROBE` | CSP only | Cloudflare ML-DSA/ALG13 DNS probe wildcard; zero requests observed. |
| `apis.google.com` | `DENIED_IDP_CSP_ONLY` | CSP only | Google popup script-src/worker-src declaration; zero requests observed. |
| `apple-mapkit.com` | `DENIED_BROAD_WILDCARD_CSP` | CSP only | Apple MapKit wildcard in Apple shell CSP; zero requests in sign-in shell. |
| `apple.com` | `DENIED_BROAD_WILDCARD_CSP` | CSP only | Apple default-src/img/script/style `*.apple.com` wildcard not enabled; only observed exact hosts are granted. |
| `ca1.cloudflarecaptcha.com` | `DENIED_NON_CORE_CHALLENGE_TELEMETRY` | CSP only | Cloudflare challenge connect-src collector; challenge flow completed/loaded without requests to it. |
| `ca2.cloudflarecaptcha.com` | `DENIED_NON_CORE_CHALLENGE_TELEMETRY` | CSP only | Cloudflare challenge connect-src collector; zero requests observed. |
| `cdn-apple.com` | `DENIED_BROAD_WILDCARD_CSP` | CSP only | Apple `*.cdn-apple.com` wildcard not enabled; only `appleid.cdn-apple.com` (/appleauth) is granted. |
| `claudemcpcontent.com` | `DENIED_APEX_NOT_OBSERVED` | CSP only | Only sandbox.claudemcpcontent.com (exact) and single-label *.claudemcpcontent.com frames are declared in claude.ai frame-src; apex is CSP base syntax only, zero requests. |
| `csp.withgoogle.com` | `DENIED_REPORT_URI` | CSP only | CSP report-uri collector only; Chromium WebView does not require it to enforce CSP. |
| `dnstest.dev` | `DENIED_DNS_PROBE` | CSP only | Cloudflare PQ/DNS capability probe in challenge connect-src; zero requests observed. |
| `embed.music.apple.com` | `DENIED_UNRELATED_EMBED` | CSP only | Shared Apple template child-src for Music embeds; irrelevant to sign-in. |
| `embed.podcasts.apple.com` | `DENIED_UNRELATED_EMBED` | CSP only | Shared Apple template child-src for Podcasts embeds; irrelevant to sign-in. |
| `gsa.apple.com` | `DENIED_IDP_CSP_ONLY` | CSP only | Apple shell frame/font/script/style-src; zero requests observed. |
| `hagen.challenges.cloudflare.com` | `DENIED_NON_CORE_CHALLENGE_TELEMETRY` | CSP only | Named in challenge connect-src alongside brunhild; zero requests across all runs (only brunhild /cdn-cgi/challenge-platform fetch observed). Promote only if CI observes a required fetch. |
| `icloud-content.com` | `DENIED_IDP_CSP_ONLY` | CSP only | Apple iCloud content img-src; zero requests observed. |
| `icloud-content.com.cn` | `DENIED_REGIONAL_CSP_ONLY` | CSP only | China-region iCloud content img-src; zero requests observed. |
| `icloud.com` | `DENIED_IDP_CSP_ONLY` | CSP only | Apple `*.icloud.com` avatar img-src; zero requests in logged-out shell (avatar after Apple login unverified). |
| `icloud.com.cn` | `DENIED_REGIONAL_CSP_ONLY` | CSP only | China-region iCloud img-src; zero requests observed. |
| `idmsa.apple.com` | `DENIED_IDP_CSP_ONLY` | CSP only | Apple shell font/script/style-src; zero requests observed. |
| `idmsa.apple.com.cn` | `DENIED_REGIONAL_CSP_ONLY` | CSP only | China-region Apple ID asset host; zero requests observed. |
| `mldsa44.dnstest.challenges.cloudflare.com` | `DENIED_DNS_PROBE` | CSP only | Cloudflare ML-DSA-44 DNS probe wildcard; zero requests observed. |
| `mzstatic.com` | `DENIED_BROAD_WILDCARD_CSP` | CSP only | Apple `*.mzstatic.com` img-src wildcard; zero requests in sign-in shell. |
| `nova.apple.com` | `DENIED_UNRELATED_EMBED` | CSP only | Shared Apple template child-src; zero requests in sign-in shell. |
| `organicfruitapps.com` | `DENIED_BROAD_WILDCARD_CSP` | CSP only | Apple `*.organicfruitapps.com` default-src wildcard; zero requests in sign-in shell. |
| `platform.twitter.com` | `DENIED_UNRELATED_EMBED` | CSP only | Shared Apple template social embed; zero requests in sign-in shell. |
| `recyclingprogram.apple.com` | `DENIED_UNRELATED_EMBED` | CSP only | Shared Apple template child-src; zero requests in sign-in shell. |
| `sentry.hcaptcha.com` | `DENIED_REPORT_URI` | CSP only | hCaptcha CSP report-uri collector only; widget verification unaffected. |
| `signin.apple.com` | `DENIED_IDP_CSP_ONLY` | CSP only | Apple shell font/script/style-src; zero requests (assets served by appleid.cdn-apple.com + www.apple.com/wss). |
| `smb.apple.com` | `DENIED_UNRELATED_EMBED` | CSP only | Shared Apple template child-src; zero requests in sign-in shell. |
| `swdlp.apple.com` | `DENIED_UNRELATED_EMBED` | CSP only | Shared Apple template child-src; zero requests in sign-in shell. |
| `translate.google.com` | `DENIED_IDP_CSP_ONLY` | CSP only | Google popup in-page translation script-src; zero requests observed. |
| `webcourier.sandbox.push.apple.com` | `DENIED_SANDBOX_OR_QA` | CSP only | Apple sandbox push endpoint; never enabled in production wrapper. |
| `websocket.push.apple.com` | `DENIED_IDP_CSP_ONLY` | CSP only | Apple web push notification connect-src; zero requests in sign-in shell. |
| `www.google-analytics.com` | `DENIED_TELEMETRY_NON_CORE` | CSP only | Google popup GA script-src/worker-src declaration; zero requests observed; sign-in unaffected. |
| `www.googletagmanager.com` | `DENIED_TELEMETRY_NON_CORE` | CSP only | Google popup GTM script-src/worker-src declaration; zero requests observed; sign-in unaffected. |
| `www.instagram.com` | `DENIED_UNRELATED_EMBED` | CSP only | Shared Apple template social embed; zero requests in sign-in shell. |
| `www.youtube-nocookie.com` | `DENIED_UNRELATED_EMBED` | CSP only | Shared Apple template video embed; zero requests in sign-in shell. |
| `xp-qa.apple.com` | `DENIED_SANDBOX_OR_QA` | CSP only | Apple QA endpoint in CSP; never enabled. |

## 6. Bundle string catalog vs network reality

Provider signals in scanned chunks: `apple-oauth`, `claude-files`, `datadog`, `facebook-pixel`, `google-drive`, `google-oauth`, `hcaptcha`, `microsoft`, `support-widget`.

String literals include SDK defaults, error-doc URLs, package registries inside sandbox/tooling code, staging/preview builds, OAuth client IDs, and unverified connector/SSO endpoints. **No rule is created from a bare string alone.**

| Disposition | Count | Domains (bundle prefixes in JSON) |
|---|---|---|
| `DENIED_APEX_OR_SIBLING_NOT_OBSERVED` | 4 | `claudemcpclient.com`, `claudemcpcontent.com`, `claudeusercontent.com`, `t0.gstatic.com` |
| `DENIED_BROAD_WILDCARD_LITERAL` | 3 | `*.anthropic.com`, `*.claude.com`, `*.example.com` |
| `DENIED_MULTI_TENANT_SUFFIX_OR_DOC` | 15 | `appspot.com`, `azurewebsites.net`, `cloudfront.net`, `firebaseapp.com`, `fly.dev`, `gmail.com`, `googlemail.com`, `herokuapp.com`, `myshopify.com`, `netlify.app`, `onrender.com`, `pages.dev`, `teams.microsoft.com`, `vercel.app`, `workers.dev` |
| `DENIED_STAGING_LEGACY_OR_INTERNAL_HOST` | 22 | `ant.dev`, `antspace.dev`, `api.claude.ai`, `claude.app`, `claude.fedstart.com`, `claude.site`, `claudestudio.com`, `console-staging.anthropic.com`, `console.claude.ai`, `console.claude.com`, `fedstart.com`, `palantirfedstart.com`, `platform.claude.ai`, `preview.claude.ai`, `preview.claude.com`, `staging.claude.ai`, `staging.claude.com`, `website.claude.com`, `websitemain.claude.com`, `www.claude.ai`, `www.claude.app`, `www.claudestudio.com` |
| `DENIED_TELEMETRY_SDK_DEFAULT_OR_DOC` | 5 | `datad0g.com`, `datadoghq.com`, `ddog-gov.com`, `us2.ddog-gov.com`, `us5.datadoghq.com` |
| `DENIED_TEST_OR_PLACEHOLDER` | 1 | `example.com` |
| `DENIED_THIRD_PARTY_SDK_DEFAULT` | 1 | `proj-scandium-production-5zhm.firebaseapp.com` |
| `DENIED_TOOLING_DOC_OR_IN_APP_SANDBOX_LITERAL` | 22 | `archive.ubuntu.com`, `cdn.playwright.dev`, `crates.io`, `files.pythonhosted.org`, `github.com`, `github.io`, `index.crates.io`, `npmjs.com`, `npmjs.org`, `objects.githubusercontent.com`, `playwright.download.prss.microsoft.com`, `pypi.org`, `pythonhosted.org`, `registry.npmjs.org`, `registry.yarnpkg.com`, `security.ubuntu.com`, `ssh.github.com`, `static.crates.io`, `www.github.com`, `www.npmjs.com`, `www.npmjs.org`, `yarnpkg.com` |
| `DENIED_UNVERIFIED_CONNECTOR_MCP` | 11 | `api.salesforce.com`, `calendarmcp.googleapis.com`, `docsmcp.googleapis.com`, `drivemcp.googleapis.com`, `gcal.mcp.claude.com`, `gdrive.mcp.claude.com`, `gmail.mcp.claude.com`, `gmailmcp.googleapis.com`, `microsoft365.mcp.claude.com`, `sheetsmcp.googleapis.com`, `slidesmcp.googleapis.com` |
| `DENIED_UNVERIFIED_ENTERPRISE_SSO` | 4 | `cloudflareaccess.com`, `login.microsoftonline.com`, `okta.com`, `workos.com` |
| `DENIED_UNVERIFIED_FIRST_PARTY_SURFACE` | 10 | `a-api.anthropic.com`, `a-cdn.anthropic.com`, `a.anthropic.com`, `a.claude.com`, `admin.claude.com`, `auth.claude.com`, `console.anthropic.com`, `platform.anthropic.com`, `portal.anthropic.com`, `www.portal.anthropic.com` |
| `GRANTED_BY_RULE (AUTH_WINDOW_DOCUMENT+SUBDOCUMENT+SUBRESOURCE+TUNNEL)` | 2 | `accounts.google.com`, `claude.ai` |
| `GRANTED_BY_RULE (AUTH_WINDOW_DOCUMENT+SUBRESOURCE+TUNNEL)` | 1 | `appleid.apple.com` |
| `GRANTED_BY_RULE (EXTERNAL_HANDOFF)` | 5 | `anthropic.com`, `claude.dev`, `platform.claude.com`, `status.anthropic.com`, `www.claude.com` |
| `GRANTED_BY_RULE (EXTERNAL_HANDOFF+SUBRESOURCE+TUNNEL)` | 1 | `claude.com` |
| `GRANTED_BY_RULE (SUBDOCUMENT+SUBRESOURCE+TUNNEL)` | 2 | `a.claude.ai`, `www.google.com` |
| `GRANTED_BY_RULE (SUBRESOURCE+TUNNEL)` | 5 | `api.anthropic.com`, `assets-proxy.anthropic.com`, `assets.claude.ai`, `s-cdn.anthropic.com`, `www.gstatic.com` |
| `NOT_A_NETWORK_HOST_OAUTH_CLIENT_ID` | 2 | `1062961139910-ch6t4bjic58c92losvd23797v5jpqo41.apps.googleusercontent.com`, `1062961139910-l2m55cb9h51u5cuc9c56eb3fevouidh9.apps.googleusercontent.com` |

### First-party route literals (string evidence)

Full list of 114 route literals is preserved in `docs/claude-dependency-map.json` (`bundleEvidence.routeLiterals`) and [`evidence-bundles.md`](evidence/evidence-bundles.md). Key auth/callback/MCP families:

- Sign-in & MFA: `/api/auth/login_methods`, `/api/auth/send_magic_link`, `/api/auth/verify_magic_link`, `/api/auth/verify_google`, `/api/auth/verify_google_mobile`, `/api/auth/apple/start`, `/api/auth/mfa*`, `/api/auth/step_up/webauthn/*`, `/api/auth/session_reattest/webauthn*`, `/api/auth/trusted_devices`.
- Callbacks & OAuth: `/login/popup-google-auth`, `/login/app-google-auth`, `/login/apple-callback`, `/login/continue`, `/login/return`, `/login/verify-device`, `/login/sso-providers`, `/oauth/{authorize,code,code/callback,device,vault/callback}`, `/api/mcp/auth_callback`, `/settings/mcp/{auth_,auth_error,auth_mismatch}`, `/settings/claude-approvals/github/finish`.
- Challenges & frames: `/api/challenge_redirect`, `/api/frame/frames`, `/mcp/v2/bootstrap`, `/api/artifacts/mcp`.
- All of these are **same-origin `https://claude.ai` paths**, so `claude-ai-primary` covers them subject to open-redirect target checks (`returnTo` / `next` / `url` / `redirect` / `redirect_uri` / `continue` / `to`).

## 7. Excluded / degraded features & blockers

| Feature | Hosts / patterns | User impact |
|---|---|---|
| CSP violation report upload | `csp.withgoogle.com`, `sentry.hcaptcha.com` | None on enforcement; Chromium WebView CSP still blocks locally. |
| Cloudflare PQ/DNS & captcha telemetry probes | `dnstest.dev`, `*.alg13.dnstest.challenges.cloudflare.com`, `*.mldsa44.dnstest.challenges.cloudflare.com`, `ca1.cloudflarecaptcha.com`, `ca2.cloudflarecaptcha.com` | Optional challenge fingerprint/telemetry only; Turnstile core hosts remain allowed. |
| Google popup GA/GTM & Translate | `www.google-analytics.com`, `www.googletagmanager.com`, `translate.google.com` | Zero observed requests; Google identifier UI loads without them. |
| Apple shared-template social/media embeds & CN/QA hosts | `platform.twitter.com`, `www.instagram.com`, `embed.music.apple.com`, `embed.podcasts.apple.com`, `*.apple-mapkit.com`, `xp-qa.apple.com`, `webcourier.sandbox.push.apple.com`, `*.cn Apple hosts` | None on Sign in with Apple shell (12/12 requests succeeded using exact granted hosts). |
| Embedded YouTube iframes | `www.youtube.com` | CSP-declared frame host kept out of SUBDOCUMENT; /watch, /shorts, /embed open in Custom Tab on user tap. Logged-out pages showed no YouTube iframe. |
| Wildcard Intercom messenger/chat & Datadog sites | `*.intercom-messenger.com`, `*.intercom-chat.com`, `*.us5.datadoghq.com`, `*.datadoghq.com` | Exact CSP regional/nexus hosts granted; unenumerated wildcard subdomains stay denied (support widget may lose unenumerated regional edge hosts; support.claude.com handoff works). |
| Custom enterprise SSO IdPs & third-party remote MCP servers | `*.okta.com`, `*.workos.com`, `mcp.{asana,atlassian,box,intercom,linear,notion,sentry,slack}.com`, `{gdrive,gcal,gmail,microsoft365}.mcp.claude.com`, `*.tunnel.anthropic.com` | Blocked by default until exact host + evidence review; core email/Google/Apple sign-in and chat unaffected. |
| Sandbox nonprofit verification | `sandbox-api.goodstack.io` | Production api.goodstack.io granted; sandbox host intentionally denied. |

See [`docs/blockers.md`](blockers.md) for Cloudflare datacenter 403/Turnstile behavior, unverified logged-in flows, custom IdP/MCP policy, and Android WebView platform limits.

## 8. How to update safely

1. Run .github/workflows/claude-site-map.yml on CI (Playwright Chromium), never against personal accounts.
2. Inspect claude-map-flows, claude-map-hosts, claude-evidence-core, claude-evidence-hosts, claude-evidence-bundles via tools/ci/read-checks.sh <sha>.
3. Copy untruncated Check Run summaries to docs/evidence/ and pass tools/site-map/verify-artifact.mjs.
4. Promote a host only with evidence: observed request (+ segment path pin), public probe, or explicit claude.ai CSP need. Prefer exact hosts; require a bounded single-label regex + justification for any wildcard.
5. Run `node tools/url-rules/build-dependency-map.mjs` and `node --test tools/url-rules/corpus.test.mjs`; add TSV cases for every new allow/deny edge.
6. Run `./gradlew lintDebug testDebugUnitTest assembleDebug` in CI and record manual logged-in QA separately.
