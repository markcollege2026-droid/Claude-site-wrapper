# Sanitized evidence summaries (Phase 2 & toolchain)

All files in this directory are **sanitized, credential-free** summaries copied verbatim from the
GitHub Check Runs published by `.github/workflows/claude-site-map.yml`, then re-checked locally with
`tools/site-map/verify-artifact.mjs` before commit. None of these files was hand-edited.

## Primary evidence run

- **Workflow run:** [`48186640399`](https://github.com/markcollege2026-droid/Claude-site-wrapper/actions/runs/48186640399)
- **Commit:** `24742b8` (mapper + sanitizer + distiller + fail-closed artifact verifier; 11/11 sanitizer tests passed in CI)
- **Scope:** logged-out only; isolated Playwright 1.65.2 Chromium contexts; no credentials requested,
  stored, or used; no CAPTCHA/Turnstile solving; raw HARs written to `os.tmpdir()` and deleted at exit.
- **Email probe:** `wrapper-probe@example.invalid` (RFC 2606 reserved `.invalid` TLD; cannot deliver mail).

| Committed file | Check Run ID (`24742b8`) | Size | Contents |
| --- | --- | --- | --- |
| [`evidence-core.md`](evidence-core.md) | `claude-evidence-core` (`147905063492`) | 33,439 B (untruncated) | All 11 flows (landing, login, Google sign-in under Chrome & honest `; wv)` WebView UA, Apple click, Apple public OAuth shell, email magic-link start, logged-out `/new`, small-screen/IME probe, 404 route, invalid chat UUID), first-party API calls & statuses, Google popup third-party requests, full enforced + report-only app CSP and Cloudflare challenge CSP, document security headers & full Permissions-Policy, cookie names/flags (never values), static & public OIDC probes. |
| [`evidence-hosts.md`](evidence-hosts.md) | `claude-evidence-hosts` (`147905068026`) | 23,841 B (untruncated) | Full network / navigation / iframe / popup / redirect / CSP / outbound-link host matrix; rotating `<10..16 hex>.w.hcaptcha.com` hosts grouped with count. |
| [`evidence-bundles.md`](evidence-bundles.md) | `claude-evidence-bundles` (`147905072961`) | 25,821 B (untruncated) | 88 scanned first-party app bundles on `assets-proxy.anthropic.com/claude-ai/v2/assets/v1/` (SHA-256/16, size, lazy refs), explicit URL origins, filtered plausible domain literals (clearly marked string-only, not observed requests), 114 API/auth/OAuth/MCP route literals, provider signals. |
| [`toolchain-versions.md`](toolchain-versions.md) | `toolchain-diagnostics` (`147903385099`) | 6,881 B | Google Maven / Maven Central / `services.gradle.org` metadata probed from CI on 2026-12-08 (newest stable AGP `9.5.3`, AndroidX stable versions, JUnit `4.13.2`, Gradle `9.9.3` distribution & wrapper JAR SHA-256) and runner SDK/JDK inventory. `androidx.browser:1.10.0` was verified from Jetpack Browser release notes (2026-03-25) and resolved in `android-build.yml`. |

## Earlier corroborating runs

- [`48181840510`](https://github.com/markcollege2026-droid/Claude-site-wrapper/actions/runs/48181840510) (`cfdac47`): first complete green HAR+CSP run (10 flows, 77 hosts, 17 `*.claude.ai` bundles); observed `imgs3.hcaptcha.com/tip/...` image challenges (HTTP 200).
- [`48183202357`](https://github.com/markcollege2026-droid/Claude-site-wrapper/actions/runs/48183202357) (`ff439bf`): added `assets-proxy.anthropic.com` + lazy-chunk wave 2 (90/290 bundles), per-flow API calls, `/`-first auth clicks (Google popup captured under both UA profiles), and public Google/Apple OIDC probes.
- [`48184540016`](https://github.com/markcollege2026-droid/Claude-site-wrapper/actions/runs/48184540016) (`9605c56`): first distilled core/bundle Check Runs.
- [`48185760204`](https://github.com/markcollege2026-droid/Claude-site-wrapper/actions/runs/48185760204) (`25ba7e5`): added `apple-idp-public-shell` (`appleid.apple.com/auth/authorize`, HTTP 200, 12 requests, 0 failed), proving `appleid.cdn-apple.com/appleauth/*`, `www.gstatic.com/images/branding/googleg_gradient/*`, `accounts.google.com/generate_204`, `fonts.gstatic.com/s/googlesans/*`, and Datadog US5 `/api/v2/rum` ping.

**Cloudflare variance across runs:** datacenter IPs intermittently receive `403 cf-mitigated: challenge`
("Just a moment…") on direct `/login`, `/new`, unknown routes, and first-party logging/RUM endpoints,
whereas `/` usually renders the real login/marketing page (HTTP 200) and loads hCaptcha + Google GSI.
For example, `/new` → `/login?returnTo=%2Fnew%3F` rendered fully in `48181840510`–`48184540016`
(252 requests) and hit a Cloudflare interstitial in `48186640399` (25 requests). Both outcomes are first-party
`claude.ai` + `challenges.cloudflare.com` traffic; neither CI nor the app attempts to bypass challenges.

## What is in CI artifacts vs committed here

The `claude-site-map` artifact of each run additionally contains `out/summary.json`,
`out/evidence-core.json`, `out/evidence-bundles.json`, `out/har/<flow>.har` (sanitized: cookie values,
authorization headers, POST bodies, response bodies, and sensitive query values stripped; query key
names retained), and logged-out screenshots under `out/screenshots/`. Raw unsanitized HARs never leave
`/tmp` on the runner. Because this sandbox's egress blocks Azure blob hosts that serve Actions artifact
ZIPs, the compact untruncated Check Run Markdown above is the canonical committed copy; full JSON/HARs
remain downloadable from the Actions run page in a browser.

## Re-verifying locally

```bash
node --test tools/site-map/sanitize.test.mjs
node tools/site-map/verify-artifact.mjs docs/evidence
node --test tools/url-rules/corpus.test.mjs
```
