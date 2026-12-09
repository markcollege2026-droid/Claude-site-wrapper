# Manual on-device & logged-in QA checklist

Automated CI covers pure-Kotlin policy, parser, corpus, proxy socket behavior, lint, manifest/config
invariants, APK badging/signatures, and (opt-in) logged-out emulator WebView smoke. It **cannot**
prove credentialed IdP completion, bot-challenge UX on a real phone IP, or authenticated Claude
features ([`docs/blockers.md`](blockers.md)). Use this checklist before calling a release production-ready.

**Never paste real passwords, magic links, OAuth codes, cookies, or chat text into issues, Check Runs,
or screenshots.** Use a dedicated test account; redact screenshots before attaching.

## 0. Test matrix

Record device, Android version, System WebView version (`adb shell dumpsys webviewupdate` / Settings →
Apps → Android System WebView), build SHA, APK SHA-256, and build variant (`app.claudewrapper.locked.debug`
vs release `app.claudewrapper.locked`).

| Profile | Example | Why |
| --- | --- | --- |
| Small phone + gesture nav | 360×640–412×915 dp, API 26 / 29 / 34 / 36 | Insets, cutout, IME resize, nested transcript scrolling |
| Small keypad / hardware-keyboard device | ~480×640 px | Focus, composer visibility above IME, Back routing |
| Large font / display size | Font 1.3×, display size Large | No clipped toolbar/overlay; normal config recreation |
| Light / dark / high-contrast | System DayNight toggle | Neutral surface matches; no stale colors after recreate |
| Network transitions | Wi‑Fi ↔ LTE, airplane mode, captive/VPN | Bounded retry; never dismissible unverified page; proxy stays bound |
| No-browser / work-profile case | Custom Tabs provider disabled | Explicit "No browser available" notice; no crash |

## 1. Install, identity & signing (F-04)

- [ ] Install release APK; install debug APK alongside it. Both appear separately (`app.claudewrapper.locked`
      vs `app.claudewrapper.locked.debug`); debug never overwrites release.
- [ ] `apksigner verify --verbose --print-certs app-release.apk` shows your release certificate, not
      `CN=Android Debug`. Debug APK is signed only with the local/CI debug key (each CI runner generates
      its own ephemeral debug key—compare against that run's `apk-inspection.txt`, not an older run;
      e.g. run `48203949445` debug APK SHA-256 `6e33aa20d95d2d52c0ab0f297f19f6f59b440cd606a23f394097d11df90ba123`).
- [ ] `aapt2 dump permissions` lists `android.permission.INTERNET` plus at most the AndroidX-merged,
      app-scoped `${applicationId}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` whose `<permission>` entry
      has `protectionLevel=0x2` (`signature`; checked in CI by `tools/ci/verify-apk-metadata.py`)—never
      `normal`/`dangerous`. Settings → Permissions shows no camera, mic, location, storage,
      notifications, or install-unknown-apps grants.
- [ ] App icon/label is the wrapper's own ("Claude (Locked)"); backup/restore to a second device does
      not carry WebView cookies, app-lock state, or completed downloads (`allowBackup=false`).

## 2. Cold start, offline & proxy fail-closed (F-02, F-07, F-09)

- [ ] Cold launch with connectivity: brief "Starting secure tunnel…" / "Preparing locked-down network
      policy" state, then `https://claude.ai/` → login/home; toolbar reads `claude.ai · HTTPS`.
- [ ] Cold launch in airplane mode: no crash; bounded retry (≤2) then non-dismissible "Page could not be
      loaded" overlay with sanitized URL only; "Return to Claude" works once online.
- [ ] Proxy unsupported / bind failure (test on old WebView where `PROXY_OVERRIDE` is missing): app shows
      non-dismissible "Secure proxy unavailable"; no direct page load occurs (airplane-mode + packet/VPN
      observation shows no direct `claude.ai` TLS outside `127.0.0.1:<port>`).
- [ ] Leave app idle 10+ minutes, open/close several chats & sign-in attempts, background/foreground 20×:
      no thread/fd growth hang; active tunnels drain; no WebView renderer crash loop (≤2 auto recreations).

## 3. Sign-in matrix (F-05, F-06, F-12, F-14, F-15)

### 3.1 Google (`Continue with Google`)
- [ ] Tap once: single visible auth window titled `Sign-in · accounts.google.com`; primary stays on `claude.ai`.
- [ ] Rapid double-tap: still at most one active auth window; no duplicate popup slots.
- [ ] Complete identifier → password / passkey / 2SV on a test account:
      - record any blocked host/path notice verbatim (**host + reason only**, e.g. `DENY:path-not-pinned`);
      - if Google shows `disallowed_useragent` for your WebView build, stop and record WebView version —
        do **not** spoof desktop UA; follow provider-supported sign-in or document as blocked.
- [ ] Return to `https://claude.ai/login/popup-google-auth`: popup either routes to primary or closes and
      refreshes primary so the cookie-backed session appears without manual reload.
- [ ] If completion stalls at callback: check whether Google set the first-party session (menu → Return
      to Claude home). If session exists only after reload vs not at all, record which; do not add a JS
      `window.opener` bridge without a separate security review (`docs/blockers.md` §5).
- [ ] Inside Google popup: help link opens Custom Tab on tap; non-allowlisted link is refused and does
      not replace primary; closing popup mid-flow leaves primary usable; nested `window.open` from popup
      cannot kill/replace the active popup.
- [ ] Wait past 8 minutes without finishing (or use test TTL build): auth window closes itself (`CLOSE:auth-ttl-expired`).

### 3.2 Apple (`Continue with Apple`)
- [ ] Complete hCaptcha if presented (human only; visual tiles from `imgs3.hcaptcha.com` render).
- [ ] Apple authorize shell loads with header/fonts/scripts (`appleid.cdn-apple.com/appleauth/*`,
      `www.apple.com/wss/*`), continues through `/appleauth/auth/signin` & Apple 2FA, and returns to
      `https://claude.ai/login/apple-callback` → authenticated primary view.
- [ ] Record any additional exact Apple host/path refused (e.g. avatar host after login); promote only
      via the §8 procedure if required for sign-in (decorative avatar loss is acceptable & documented).

### 3.3 Email magic link / code
- [ ] Enter test inbox address; complete Cloudflare Turnstile if challenged; code / magic link arrives.
- [ ] Enter code in-app (`/api/auth/verify_magic_link`, `/login/verify-device`) → session established.
- [ ] Tap magic link in mail app: it opens in browser (no `VIEW` app-link intent filter hijacks mail links);
      code entry path works in the wrapper.

### 3.4 MFA, passkeys, step-up & enterprise SSO
- [ ] TOTP / recovery code MFA completes; trusted-device prompt works.
- [ ] Platform passkey / security key step-up: record exact WebView behavior; if WebView cannot service
      `navigator.credentials` for `claude.ai` on your version, verify TOTP fallback and document.
- [ ] Enterprise SSO: known custom IdP host is default-denied with sanitized host notice (no crash);
      core Google/Apple/email sign-in remains unaffected. Only enable a tenant IdP after exact-host review (§8).

## 4. Authenticated product use (unverified by CI until run)

- [ ] `/new` opens composer; send text prompt; streaming response renders; stop-generation works.
- [ ] Long conversation (≥50 turns + code block + table): inner transcript scrolls smoothly; top-edge
      drag inside a scrolled transcript never triggers page refresh (no pull-to-refresh attached, F-19).
- [ ] Sidebar open/close, switch chats, rename/delete chat, Projects / Artifacts / Styles / search:
      navigation stays on `https://claude.ai`; Back walks verified first-party history only and never
      wipes valid history (F-13).
- [ ] Deep link `/chat/<uuid>` after process death / rotation / dark-mode toggle / font-scale change:
      Activity recreates to a verified `claude.ai` URL without losing session or showing raw overlay URLs.
- [ ] Attach PDF / image / `.md` / `.csv` via system document picker (single & multi up to 10); cancel
      picker; try HTML/SVG accept-type: filtered out (`FileUploadLauncher`); no capture intent launched.
- [ ] Artifact / code preview (`www.claudeusercontent.com`, `repl.claudeusercontent.com`), published page,
      connector content frame, and MCP App (`sandbox.claudemcpcontent.com` / `<label>.claudemcpcontent.com`)
      render; denied frames fail closed without affecting chat.
- [ ] Voice / camera / geolocation: denied by wrapper design (no dangerous permissions; `PermissionRequest.deny()`);
      UI degrades without crash; document as out-of-scope unless separately implemented with explicit consent.

## 5. External handoff, blocked navigation & dialogs (F-07, F-08, F-11, F-12, F-15)

- [ ] Tap docs/marketing/support/legal/status links (`platform.claude.com/docs`, `claude.com`,
      `support.claude.com`, `www.anthropic.com/privacy`, `status.claude.com`, `www.cloudflare.com` on
      Turnstile): opens Custom Tab only on user tap; returning keeps authenticated WebView intact.
- [ ] Play Store link opens only `com.anthropic.claude`; a modified `id=` is refused (JVM verified).
- [ ] Non-allowlisted external link / lookalike / `javascript:` / `intent:` / `market:` / `mailto:` /
      `file:` / `content:` / cleartext `http:` never leaves the app; notice shows sanitized target only.
- [ ] Open-redirect probe on a test URL (`https://claude.ai/login?returnTo=https%3A%2F%2Fevil.example`):
      refused before navigation; double-encoded and backslash variants also refused.
- [ ] Trigger `alert()` spam / `beforeunload` in a local test harness: ≤3 dialogs per 30s and ≤5/page,
      title always canonical `claude.ai`, message ≤300 chars; backgrounding Activity cancels `JsResult`
      (no frozen renderer on return).
- [ ] Force main-frame block / offline state: overlay has **no Dismiss**; `adb logcat` contains no page
      text, cookie values, query values, OAuth `code`/`state`, or raw `intent` URLs; no secret 3-finger /
      volume gesture exists in release; menu has no debug geometry item in release.

## 6. Downloads & exports (F-10)

- [ ] Export chat as Markdown / text / JSON: saves off-main to app-private `files/completed/` with
      sanitized name; notice offers Open via non-exported `FileProvider`; no `.part` files remain.
- [ ] Same filename twice → `name (1).ext`, ≤120 UTF-8 bytes, no path traversal, no leading dot / `..`.
- [ ] Large download (>64 MiB or >32 MiB blob / >2.8M-char `data:`): refused cleanly before OOM/ANR;
      interrupted download deletes `.part`; navigating primary mid-`blob:` read cancels cleanly.
- [ ] Redirecting download to an unlisted host or `http:` is refused at that hop; active `text/html` /
      `image/svg+xml` download MIME is refused.
- [ ] Sign out while a download is active → in-flight transfer aborts & `.part` removed; later downloads
      in the same Activity still work.

## 7. Insets, IME, rotation & optional background lock (F-18; app lock)

- [ ] Status bar / cutout / gesture-nav bar / 3-button nav: no double top/bottom padding, no content
      under system bars; landscape + split-screen resize keeps composer visible.
- [ ] Open keyboard on small phone & 360×360-ish split view: `adjustResize` raises WebView above IME
      without extra blank gap (`InsetsDecider` never adds `ime.bottom` on top of `adjustResize`);
      transcript auto-scrolls to latest message; closing keyboard restores height cleanly.
- [ ] Toggle "Hide system bars": transient swipe reveals bars; toggle back restores single-owner padding.
- [ ] Enable **Lock on background**: requires device PIN/pattern/password; sets `FLAG_SECURE` (Recents
      thumbnail & screenshots blocked). Within 60s away → returns unlocked; ≥60s away, cold start, or
      screen off/on → opaque shield + system device-credential prompt; Back while locked finishes rather
      than revealing chat; cancel keeps shield up; disable clears `FLAG_SECURE` immediately.
- [ ] **If an external app locker (e.g. `AppLock-auto-lock`) is installed:** this wrapper deliberately does
      **not** declare `<meta-data android:name="dev.pranav.applock.AUTOLOCK_EXEMPT" android:value="true" />`
      (`AutoLockPolicy.kt` @ `91bff6f2e2b8`): built-in lock is opt-in, so silently opting out of external
      automatic enrollment could leave the app unlocked. Use either the built-in lock or an external
      manual lock; if both are on, confirm Back/cancel at either prompt never reveals content.

## 8. Safe promotion workflow when a required host/path is blocked

1. Record **only**: flow step, HTTP method, exact canonical ASCII host, path prefix (no IDs/tokens),
   resource type (document / iframe / fetch / script / font / image / ws), status, and rule/reason code.
   Never record cookie values, `code`, `state`, `client_secret`, or chat content.
2. Check whether the feature is core or optional (telemetry, CSP `report-uri`, unrelated embed,
   staging/QA host stay denied; see `claude-dependency-map.md` §7).
3. Add or tighten one `AllowRule` in `ClaudeAllowlist.kt`: least surface (`SUBRESOURCE` vs `SUBDOCUMENT`
   vs `AUTH_WINDOW_DOCUMENT`; `PRIMARY_DOCUMENT` stays `claude.ai` only), exact host, segment path pin,
   `EvidenceStatus`, category, reason, and sanitized evidence citation. Wildcards require a single-label
   regex + written justification (and are still forbidden for primary/auth).
4. Add allowed + lookalike + userinfo + path-boundary + open-redirect rows to `url-policy-cases.tsv`.
5. Run:
   ```bash
   node tools/url-rules/build-dependency-map.mjs
   node --test tools/url-rules/corpus.test.mjs
   ./gradlew lintDebug testDebugUnitTest assembleDebug
   ```
6. Re-run the affected manual QA step and link the CI run + Check Run (`android-build-diagnostics`).
