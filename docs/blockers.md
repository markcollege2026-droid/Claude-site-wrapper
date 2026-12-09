# Blockers and limits

Things that could not be verified in this environment, why, and what would settle them. Nothing here is
worked around by guessing.

## B1 — claude.ai serves a Cloudflare managed challenge to every logged-out request

**Observed.** `https://claude.ai/`, `/login`, `/signup` and a 404 path all return **HTTP 403** with title
"Just a moment…" from a GitHub Actions runner with a desktop Chrome UA *and* with an Android-WebView-like
UA (`docs/evidence/claude-map/summary.md`).

**Consequence.** The application shell, the post-login API/SSE/WebSocket origins and every connector
consent screen are **not observable**. The allow-list therefore covers what was measured plus the two
identity providers, and nothing else. Anything a logged-in session needs that is not in
`ClaudeAllowlist` will be **refused**, and the blocked-page overlay names the host so it can be added.

**What settles it.** A human, on a device, past the challenge: open Diagnostics → "Show refused hosts"
after exercising a chat, an upload, a file download and a connector, and add only what appears there,
with the path pinned in `ClaudeAllowlist`.

**Deliberately not done.** No attempt was made to solve the challenge from CI (that is a bot-detection
bypass), and no stale host list was imported from the reference or from memory.

## B2 — Google/Apple sign-in inside an embedded WebView is unverified

Google has been refusing `disallowed_useragent` OAuth in embedded WebViews for years; Apple's flow and
claude.ai's own may or may not complete. The app cannot test it without an account, and the brief
forbids credentials in this repository.

**Design response.** Both providers are `AUTH_DOCUMENT`-only and are shown in the in-app `AuthWindow`.
If the provider refuses, the user sees the provider's own error page. The email/password path is
unaffected.

**What settles it.** `docs/manual-qa.md` step 4, on a real device, with the tester's own account.

**If it fails.** The intended fallback is a "sign in with the system browser" hand-off, which is why
`UrlPolicy` already models a `HANDOFF` role and `MainActivity` already implements the token-gated
external start. It is *not* enabled by default because enabling it changes where credentials are typed,
and that is a product decision, not a build decision.

## B3 — The WebView in the emulator is not the WebView on a phone

The instrumented job runs API 34, `pixel_5`, x86_64. That is a real Chromium and a real
`ProxyController`, so it proves the guards install, that the app renders claude.ai *including its
Cloudflare challenge* (`docs/evidence/device/cloudflare-challenge-in-app.png`), and that a policy refusal
keeps a refused document's content out of the WebView. It does **not** prove IME behaviour,
pull-to-refresh feel, scrolling ergonomics in a real conversation, or that Cloudflare accepts the
challenge answer from an embedded browser.

**What settles it.** The device matrix in `docs/manual-qa.md`. The emulator run is the floor, not the
proof.

## B4 — `ProxyController` availability

The egress proxy is the second enforcement layer. On a WebView build without the `PROXY_OVERRIDE`
feature, `EgressGuard` reports `PROXY_UNSUPPORTED` and **the app refuses to load anything** (fail-closed
overlay naming the reason) rather than running with one fewer layer. That is a deliberate choice: a
wrapper that silently degrades to "the allow-list might be bypassed" is worse than one that says so.

**Risk.** A user on an old WebView sees a non-functional app. `EgressGuard` names the exact feature and
offers "Open claude.ai in Chrome" so the user is not stranded.

## B5 — The egress proxy is a second implementation of the same rules

`EgressProxy` re-parses a `CONNECT host:port` line and calls `UrlPolicy.evaluateTunnel`. The *rules* are
shared, so they cannot drift; the *parsing* is independent, and has its own tests
(`EgressProxyTest`: malformed CONNECT, non-443, unknown host, tunnel cap, half-close). A parsing bug
there is a security bug, so it is tested as one.

## B6 — No signed release APK was produced

No signing key exists in this repository (see `reference-flaws.md` F1) and none was created, because a
key generated in CI and stored in a repository is the flaw, not the fix. The release variant is exercised
by the build (`assembleRelease` runs when the four signing secrets exist) but the artifact in `docs/ci/`
is the **debug** APK.

**What settles it.** The owner adds the four repository secrets and re-runs the workflow; the step is
already written and gated on their presence.

## B7 — Nothing was verified on a physical device

No Android device was attached to this environment. Every "verified" claim in the final report points at
a CI run; every claim about a real phone is listed as unverified and mapped to a manual step.
