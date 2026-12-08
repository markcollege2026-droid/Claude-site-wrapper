# Final report

Branch: `arena/cd6885e1-claude-site-wrapper` · repository `markcollege2026-droid/Claude-site-wrapper`
· pull request [#1](https://github.com/markcollege2026-droid/Claude-site-wrapper/pull/1)

---

## 1. What was built

An Android WebView wrapper for **claude.ai** (`app.claudewebview.locked`) with one activity, one visible
WebView, no address bar, no tabs, and a default-deny policy that decides every request twice — once at
request interception and once at a CONNECT-only loopback egress proxy that `ProxyController` installs for
*all* WebView traffic. Nothing loads until that proxy override is confirmed; if the device's WebView does
not support it, the app says so and refuses to load anything.

The work started from the arena.ai reference (`Arena.ai-apk`, branch `arena/c47799c2-arena-ai-apk`), which
was **read, not copied**: 14 defects are catalogued with severity, evidence and the test that now holds
each fix (`docs/reference-flaws.md`), and every site-specific decision was re-derived from a measured map
of claude.ai (`docs/claude-dependency-map.md` / `.json`, evidence in `docs/evidence/claude-map/`).

## 2. Verified — with the workflow run that proves it

| Claim | Evidence |
| --- | --- |
| The JVM suite passes: **70 cases, 0 failed** | run [48181995997](https://github.com/markcollege2026-droid/Claude-site-wrapper/actions/runs/48181995997) · report `docs/ci/unit-tests.md` |
| The APK builds from a clean checkout, with `lintDebug` | same run · `docs/ci/android-build.md` |
| The APK declares **only** `INTERNET` + `ACCESS_NETWORK_STATE`, one launcher activity, package `app.claudewebview.locked`, targetSdk 35 | same run — `aapt2 badging` assertions in the workflow, output committed verbatim |
| The committed Gradle wrapper jar is the genuine 8.11.1 distribution (`2db75c40…8046`) | wrapper-verification step, every run |
| claude.ai serves a Cloudflare managed challenge (403, "Just a moment…") to both a desktop and an Android-WebView UA, and requests exactly `challenges.cloudflare.com`, `brunhild.challenges.cloudflare.com` and its own `/cdn-cgi/challenge-platform/` path | run [48157956051](https://github.com/markcollege2026-droid/Claude-site-wrapper/actions/runs/48157956051) · `docs/evidence/claude-map/summary.md` |
| Look-alike (`claude.ai.evil.com`), userinfo (`claude.ai@evil.com`), non-HTTPS, `javascript:`, `intent:`, `data:`/`file:`/`content:`, explicit ports, IP literals, dot-segments, backslashes, control characters, trailing dot, `%`-encoding, non-ASCII — all refused; open-redirect chains re-checked per hop | `UrlPolicyTest`, `AllowlistRegressionTest` in the green run above |
| The egress proxy refuses a CONNECT to a non-listed host *without opening a socket*, allows a listed host, refuses every port except 443, caps concurrent tunnels | `EgressProxyTest`, same run |
| No `addJavascriptInterface`, no `setDatabaseEnabled(true)`, exactly one visible `new WebView(`, `super.startActivity` reachable only through the one-shot token | `SourceInvariantsTest` (`noJavaToJavaScriptBridgeAnywhere`, `everyWebViewIsCreatedThroughTheHardenedFactory`, `externalActivityStartsAreGatedByTheOneFlag`) |
| No committed keystore **and** no hard-coded store/key password or aliased keystore path | `ManifestPolicyTest.noKeystoreIsCommitted`, `noSigningMaterialIsCommitted` |
| `network_security_config.xml` and the Java allow-list name the same hosts, in both directions | `ManifestPolicyTest.networkSecurityConfigDocumentsTheSameHostsAsThePolicy` (this test caught two real drifts) |
| The injected scripts never click, submit or focus anything | `PageFixesTest` |
| **The app runs on a real emulator, and the protocol guard installs on a real Chromium**: `EgressGuard` reaches `READY` with a live loopback proxy port, and the WebView's settings are the hardened ones (JS on, file access off, no `; wv` in the UA, multiple windows on, no unattended pop-ups) | run [48181995997](https://github.com/markcollege2026-droid/Claude-site-wrapper/actions/runs/48181995997) job 3 — **7/7 cases pass**, `docs/ci/instrumented-tests.md` |
| **claude.ai's page is actually rendered by this app on the emulator**: the main frame reaches `https://claude.ai/`, stays allow-listed, and the injected layout script runs there without throwing | same run — `LivePageTest.claudeAiLoadsInAppAndStaysOnAnAllowListedOrigin`, `longChatScrollingWorks` |
| **A refused URL never renders its content on device**: `https://example.com/` is refused both through the app's vetted entry point and through a raw `loadUrl`; the page's text never appears and the refusal is counted | same run — `LivePageTest.nonAllowListedUrlDoesNotLoad` |
| The instrumented compile and device run are separately reported, so a red emulator names its own cause | `docs/ci/instrumented-compile.md` |
| **The app renders claude.ai's Cloudflare challenge in-app on a stock API 34 emulator** — no address bar, no tabs, the Turnstile widget rendered rather than refused | run [48179228148](https://github.com/markcollege2026-droid/Claude-site-wrapper/actions/runs/48179228148) · `docs/evidence/device/cloudflare-challenge-in-app.png` (annotated in that folder's README) |

## 3. Not verified — and what would settle it

| Unverified | Why | What settles it |
| --- | --- | --- |
| That claude.ai's **logged-in shell** loads and works | every logged-out request returns Cloudflare's 403, from CI and from the class of client that can reach it | a human on a device, past the challenge — `docs/manual-qa.md` §1–4 |
| The app's **post-login API / SSE / WebSocket hosts** | not observable logged-out; nothing was guessed | Diagnostics → refused hosts after a real chat session, then add with evidence |
| **Google / Apple sign-in inside the WebView** | needs an account; Google may refuse embedded UAs | `docs/manual-qa.md` §3 — blocker B2 names the fallback |
| Any **connector** authorization screen | behind the login; the allow-list is deliberately empty and the mechanism is unit-tested | same as above |
| IME / keyboard / landscape / pull-to-refresh behaviour | an emulator cannot prove these | `docs/manual-qa.md` §2, on a physical device |
| The **release** variant | no signing key exists, by design (F1) | add the four `CLAUDEWEBVIEW_*` secrets and re-run |
| Anything about a **physical phone** | none was attached to this environment | the manual checklist |

## 4. Flaws found in the reference and how this build differs

Full table with code references: `docs/reference-flaws.md`. The ones that matter:

| # | Flaw | Sev | Fix here |
| --- | --- | --- | --- |
| F1 | **A public release signing key** (`keystore/arena-webview-demo.p12`, password in `build.gradle`) is committed and used for every release | S1 | no key material in the repo; release signing only from CI secrets; a test fails the build if one appears |
| F2 | The **egress proxy allowed any host on 443**, so every `wss://` and `fetch()` bypassed the allow-list — the strongest-sounding layer was the weakest | S1 | `evaluateTunnel` applies the same rules; 443 only; tested to refuse before a socket exists |
| F3 | A **sign-in page could replace the main page** (`accounts.google.com` as a primary document) | S2 | `AUTH` hosts are `AUTH_DOCUMENT`-only; the auth window is the only place they render, and it shows the host |
| F4 | An injected script **matched buttons by SVG path data and clicked them** | S2 | injected CSS only; a test forbids the interaction APIs |
| F7 | `startActivity` refused everything, with `super.` as the only escape hatch — a refactor away from a silent outage | S2 | one-shot token; a source test pins the single legitimate `super.startActivity` |
| F14 | The network security config **documented hosts the policy did not enforce** | S3 | a test parses both and compares in both directions |
| F5–F6, F8–F13 | database storage left enabled, `abortOnError=false` as the only lint gate, no viewport/IME handling, an auth window that could not say where it was, undiscoverable diagnostics, two visible WebViews on the pop-up path, speculative allow-list entries, overlay/page disagreement | S2–S4 | all fixed, each with the test or CI check named in `docs/reference-flaws.md` |

Three departures are **accepted with residual risk** and written down: no certificate pinning, `blob:`
workers allowed on allow-listed origins, and a proxy layer that fails closed on unsupported WebViews.

## 5. Risks

1. **The allow-list is evidence-limited.** It is correct for what was measured and *will* refuse something
   a logged-in session needs. That is the intended failure mode (visible, named host, one-line fix) but it
   is a support cost. Blocker B1.
2. **Two enforcement layers, one implementation of the rules.** The rules cannot drift (both call
   `UrlPolicy`); the CONNECT parser is separate code with its own tests, and a bug there is a security
   bug.
3. **The Cloudflare challenge is rendered in-app.** The app does not try to defeat it, and does not hide
   it. If Cloudflare refuses embedded UAs outright, the app tells the user rather than working around it.
4. **Old WebViews fail closed.** A device without `PROXY_OVERRIDE` gets a non-functional app with an
   explanation rather than a silently one-layer app. Judgement call, documented.
5. **Tests can be weakened.** `abortOnError=false` and source-grep tests are only as strong as review;
   the APK badging assertions in CI are independent of the Java tests, which is why they exist.
6. **A CI flake looks exactly like a regression** — the `pull_request` run of commit `4313421` failed the
   JVM job with "0 test cases" while the `push` run of the same commit, and both runs of the commits on
   either side, passed. The workflow now retries once on a dependency-store error *and* commits the
   suite's own log (`docs/ci/unit-test-run.md`) whenever results are missing, so the next occurrence
   says which it was instead of leaving a bare red X.

## 6. Open questions for the owner

1. **Should Google/Apple sign-in fall back to the system browser** if the provider refuses embedded UAs?
   The mechanism (`HANDOFF` role, token-gated external start) is implemented; enabling it changes where a
   credential is typed, so it was left off. B2.
2. **What should the connector policy be** once the real consent hosts are observed — pin each provider's
   authorize path, or keep connectors entirely out of the app?
3. **Is rendering a bot-protection challenge in an unbranded wrapper acceptable** to the owner of the
   claude.ai integration, or should first launch explain it? Currently the overlay says only "Establishing
   a secure connection".
4. **Release signing**: does the owner want the four secrets wired up, or is this branch's debug APK the
   deliverable for now?
5. **`www.claude.ai` and `api.claude.ai`** are in the policy on documented-but-unobserved evidence and are
   flagged `unverified_need` in the map's JSON. Keep them, or drop to strict-observed?

## 7. Where things are

```
docs/reference-analysis.md          the reference, layer by layer, and what had to change
docs/reference-flaws.md             14 defects + accepted departures
docs/claude-dependency-map.md/.json measured dependencies, evidence classes, what is deliberately excluded
docs/evidence/claude-map/           sanitised raw evidence (summary, JSON, HTML, screenshots, console)
docs/blockers.md                    B1–B7: unverified things and what settles them
docs/manual-qa.md                   the device checklist
docs/ci/                            committed CI reports (test results, APK badging, lint, screenshots)
.github/workflows/android-build.yml unit tests → APK → emulator, each committing its report
.github/workflows/claude-dependency-map.yml  regenerates the map
```

CI reports are committed back to the branch because workflow artifacts and run logs are not retrievable
in this environment; the commit is the only readable channel, and it doubles as evidence.
