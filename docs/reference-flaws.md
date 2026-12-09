# Reference flaws, and what this build does instead

Every item here is a defect found in `markcollege2026-droid/Arena.ai-apk` branch
`arena/c47799c2-arena-ai-apk` (read at `3849fe4`). "Fixed" means the behaviour is different in this
project **and** something in CI holds it that way: a JVM test (`app/src/test/...`), a build-time check
(`ManifestPolicyTest`, `SourceInvariantsTest`, the APK badging assertions in `android-build.yml`), or a
documented manual step. Items marked **accepted** are deliberate departures that still carry a risk; they
are not silently dropped.

Severity: **S1** would let a hostile page reach the user or exfiltrate data, **S2** breaks the app's core
promise (one site, always reachable, always safe to log into), **S3** is a real but bounded defect,
**S4** is polish.

---

## F1 — A public release signing key is committed · S1 · fixed

`app/build.gradle` in the reference defines a `release` signing config from
`keystore/arena-webview-demo.p12` with the password `arenawebview` in the build file, and the keystore is
in the repository. Anyone can build an APK that installs as an update over a real user's install, which
defeats app-signing as an anti-tampering control entirely.

**Here:** no keystore, no password, no signing config in the repository. `release` is only signed when
`CLAUDEWEBVIEW_KEYSTORE_BASE64` / `..._STORE_PASSWORD` / `..._KEY_ALIAS` / `..._KEY_PASSWORD` exist as CI
secrets; otherwise `assembleRelease` is skipped and only the debug APK is produced. CI checks the
produced APK's certificate, and `ManifestPolicyTest.noSigningMaterialIsCommitted` fails the build if a
keystore-like file or a hard-coded store password appears under the repository root.

## F2 — The egress proxy allowed every host on port 443 · S1 · fixed

`UrlPolicy.evaluateTunnel(host, port, config)` in the reference ends with a branch that returns "allowed"
for any syntactically valid DNS name on 443 (the comment justifies it with "uploads, downloads,
WebSockets"). Because `EgressGuard` installs that proxy for **all** WebView traffic, every `wss://` and
every `fetch()` to an arbitrary origin bypasses the allow-list. The layer that sounds strongest was
therefore the weakest.

**Here:** `evaluateTunnel` refuses every host that is not in `PolicyConfig` for the `SUBRESOURCE` class,
port 443 only, no host literally (IP literals refused before this point). Tests:
`UrlPolicyTest.tunnelOnlyOpensAllowListedHostsOnTheDefaultPort`, `EgressProxyTest.unknownHostIsRefusedWith403AndNoSocketIsOpened`,
`EgressProxyTest.wrongPortIsRefused`.

## F3 — A sign-in page could replace the main page · S2 · fixed

The reference lets `accounts.google.com` be a **primary document** in the main WebView. For the whole
duration of a login the "one site in one WebView, address-less" property is gone: the user is on a page
the app cannot verify, in a chrome-less window, with no address bar to check.

**Here:** `AUTH`-role hosts are `AUTH_DOCUMENT`-only. `UrlPolicy` refuses them as `PRIMARY_DOCUMENT`
(`UrlPolicyTest.allowsAuthPagesOnlyInTheAuthWindow`), and the `AuthWindow` is the only place they can
be displayed; it shows the host it is currently on, and `MainActivity` tears it down when the flow
returns to a first-party URL.

## F4 — Injected script clicked buttons on the user's behalf · S2 · fixed

`SIDEBAR_GUARD_SCRIPT` walks promotional cards, finds a "close" control by matching **SVG path data** or
any element whose text is `/^(close|dismiss|no thanks|not now)$/i`, and calls `.click()` on it. On a
re-designed page that is a script pressing arbitrary buttons in an authenticated session. Its
`isProtectedSidebarStructure` guard can also return `true` for `<body>`, silently disabling the entire
fix.

**Here:** the injected scripts (`web/PageFixes.java`) **never** call `.click()`, `.submit()`,
`.focus()` or dispatch events; they only set CSS custom-property-free, `!important` layout rules and
record a report in `data-claude-page-fixes`. `PageFixesTest.scriptDoesNotTouchAnythingItShouldNot` enforces that, and
`PageFixesTest` also asserts every selector is scoped under a Claude-specific container.

## F5 — `setDatabaseEnabled(true)` with no way to clear it · S3 · fixed

The reference enables the deprecated WebSQL/database store and never clears it, so the site gets a
persistent SQLite store the app has no visibility into and no "clear site data" path.

**Here:** database storage is **off** (`WebViewHardening`), DOM storage stays on (the site needs it).
`SourceInvariantsTest` fails if `setDatabaseEnabled(true)` returns. Clearing site data is offered in the
overflow menu (`Clear site data`) and wipes cookies, DOM storage, form data, cache and history.

## F6 — `lint { abortOnError = false; checkReleaseBuilds = false }` · S3 · mitigated

Lint findings are not gating in the reference, and the only thing standing in for them is a JVM test the
same commit can weaken.

**Here:** lint is still non-blocking (a lint error must not block a security fix on a phone), but
`abortOnError` is not the only control: `android-build.yml` fails the build if lint reports an **error**
severity finding, publishes the full lint HTML + text as an artifact, and commits the summary to
`docs/ci/android-build.md`. The APK's badging is asserted (exactly `INTERNET` +
`ACCESS_NETWORK_STATE`, one launcher activity, the expected package). `ManifestPolicyTest` and
`SourceInvariantsTest` back the XML/Java invariants.

## F7 — `startActivity` overridden to refuse everything, with `super.` as the escape hatch · S2 · fixed

The reference overrides `startActivity`/`startActivityForResult` to refuse and then calls
`super.startActivityForResult` from the file picker. Any refactor that forgets the `super.` prefix
silently breaks uploads; any refactor that keeps it on the wrong path silently allows an intent the page
chose.

**Here:** the overrides stay default-deny, but the *only* sanctioned escape is
`consumeInternalStartIfAllowed()`, a one-shot token set immediately before the app's own
`startActivityForResult` call site. `SourceInvariantsTest.externalActivityStartsAreGatedByTheOneFlag`
fails if `super.startActivity` appears anywhere else, and `MainActivity` has exactly one such call.

## F8 — No viewport, keyboard, IME or safe-area handling · S3 · fixed

The reference has no `viewport` meta normalisation, no `interactive-widget` handling, no
`visible-window` behaviour and no inset handling below API 30, which is the exact class of bug this app
exists to fix (a chat pane that cannot be scrolled once the keyboard is up).

**Here:** `activity_web.xml` uses `adjustResize`; `WebViewHardening` sets
`setAlgorithmicDarkeningAllowed` off and lets the site decide the theme, `setSupportZoom(false)` with
`textZoom` at 100 so the site's own layout rules apply; `PageFixes` injects a viewport normaliser
(`interactive-widget=resizes-content`, `viewport-fit=cover`) and a scroll-reachability pass that walks
the ancestor chain of the clipping element, plus `env(safe-area-inset-*)` padding on the fixed chat
composer. `PageFixesTest` covers the generated script; `docs/manual-qa.md` has the device matrix,
because the emulator cannot prove IME behaviour.

## F9 — The auth window was a chrome-less modal that could not say where it was · S2 · fixed

The reference's `AuthWindow` sets a title from the last URL but shows no host, no lock indicator and no
cancel affordance beyond the system back gesture.

**Here:** `AuthWindow` shows the current **host** (not the full URL, which is long and can be spoofed by
a look-alike path) next to a lock glyph, a "Cancel" button, and refuses to open for a URL the policy does
not classify as `AUTH_DOCUMENT` or first-party. The host is taken from the same canonicaliser the policy
uses, so what is displayed is what was matched.

## F10 — Diagnostics were undiscoverable and stole a tap from the page · S4 · fixed

The reference fires diagnostics on a three-finger 500 ms hold (`onTouchEvent` observes it but the page
also receives the gesture) and on Volume-Up ×3 within 2 s (conflicts with nothing, but is undocumented
and easy to hit in a game or a media page).

**Here:** diagnostics live in the overflow menu (an explicit, discoverable user action) and are also
reachable from the blocked-page overlay; nothing observes touch or volume keys, so the page receives
every gesture intact. The report is copied to the clipboard and written to logcat.

## F11 — Overlay logic and page state could disagree · S3 · fixed

The reference shows the blocked overlay, then hides it on `onPageFinished` regardless of whether the
load was refused, and the watchdog can reset the WebView while a sign-in window is open.

**Here:** the overlay is a function of the *policy decision* (a refused load shows it and the WebView is
never asked to load the refused URL at all). The watchdog and the "renderer gone" replacement path are
suppressed while the `AuthWindow` is up, and the guard state machine
(`EgressGuard.State`) is published so the overlay's message matches the actual failure
(`POLICY`, `PROXY_UNSUPPORTED`, `PROXY_FAILED`, `NETWORK`).

## F12 — One WebView, but several code paths could create one · S2 · fixed

The reference creates a hidden WebView per pop-up and, in the "staging" path, a *second* visible one. Two
visible WebViews with two histories is how a user ends up on an unverified page.

**Here:** exactly one visible WebView exists; the pop-up WebView is created per `onCreateWindow`, hidden,
and destroyed the moment it is routed (`PopupRouterClient`). A JVM test asserts that `new WebView(` occurs
only inside the pop-up factory and the single activity field.

## F13 — The allow-list had entries nothing ever requested · S3 · fixed

The reference's reCAPTCHA hosts (`www.google.com/recaptcha/`, `recaptcha.net`) and several
`*.arena.ai` subdomains were in the policy but not in any observed request; the security value of an
allow-list is inversely proportional to how much of it is speculative.

**Here:** every host in `ClaudeAllowlist` maps to a row in `docs/claude-dependency-map.json` with an
evidence class. `AllowlistRegressionTest.assetHostsArePinned` (plus the dependency map itself) reads the JSON and fails if a
host is in the policy but not in the map.

## F14 — `network_security_config.xml` documented a different set of hosts than the policy · S3 · fixed

The reference's domain list and its Java allow-list drifted apart, so the "config" half of the security
story described a policy that was not being enforced.

**Here:** `ManifestPolicyTest.networkSecurityConfigDocumentsTheSameHostsAsThePolicy` parses the XML and
compares it to `ClaudeAllowlist` in both directions. (This test is what caught the drift in this project
too: `brunhild.challenges.cloudflare.com` was missing from the XML, and `hagen.…` was in the XML without
ever being requested.)

---

## Accepted departures (residual risk, not hidden)

* **TLS is pinned to platform trust only**, no certificate pinning. Pinning claude.ai in a WebView that
  must also render Cloudflare's challenge and two identity providers is fragile, and a wrong pin is a
  hard outage. Risk: a device-level CA compromise. Documented in `README.md`.
* **The egress proxy is a second, independent implementation of the same policy** (it re-parses a CONNECT
  target). It re-uses `UrlPolicy.evaluateTunnel`, so the *rules* cannot drift, but the proxy can be
  bypassed if `ProxyController` is unsupported on a device; in that case the app **refuses to load
  anything** (fail-closed overlay) rather than silently running with one fewer layer.
* **Inline `blob:` workers** are allowed if their origin is allow-listed. A `blob:` URL cannot be
  inspected for content; the origin check is all that is available.
* **The Cloudflare challenge is a bot-protection widget that will be shown to the user in-app.** The app
  does not try to defeat or bypass it, and does not hide it. If the widget refuses an embedded browser,
  the user is told so and offered the external browser; see `docs/blockers.md`.
