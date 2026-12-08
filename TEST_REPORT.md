# Test report

## 1.0.0 - the Claude.ai adaptation

### JVM suite (authoritative local run)

**2829 tests, 2829 passed, 0 failures** - JUnit 4.13.2 run on the JVM against the same sources the
APK ships, compiled with the offline pipeline (ECJ, `-source 8`, `android.jar` bootclasspath).

| suite | what it proves |
| --- | --- |
| `UrlPolicyTest` + `PolicyCases` (parameterized, ~2400 rows) | every URL row of the policy table: first-party hosts, connector OAuth paths, Google sign-in, Turnstile pins, blobs, redirects, homographs, port/userinfo tricks |
| `AllowlistRegressionTest` | the exact host set: 8 first-party hosts, `accounts.google.com`, 10 connectors, Google sign-in assets, Cloudflare captcha - and nothing else |
| `ConnectorWindowPolicyTest` | staging paths (`/login`, `/api/oauth/`, ...) and provider URLs for GitHub/Notion/Linear/Slack/GitLab/Sentry/Atlassian; the popup rules |
| `SourceInvariantsTest` | single gated `loadUrl`, no JS bridge, no `proceed()` on TLS errors, no second activity, egress-guard wiring (`WebViewProxyOverride.isSupported()`, `"<-loopback>"` bypass, no direct fallback) |
| `SidebarGuardScriptTest` / `LayoutGuardScriptTest` | the injected scripts keep their contract: coalesced 200 ms rescans, protected sidebar structure, no fetch/storage/window.open, diagnostics report `data-claude-layout-guard` |
| `ResourcePolicyTest` | `network_security_config.xml` pins exactly the 19 page-capable hosts, no duplicates, system CAs only, no debug overrides |
| `EgressProxyTest` | CONNECT proxy: allow-listed hosts tunnel on 443 only, refusals carry the policy reason, unreachable-marker host fails closed |
| `PolicyConfigTest`, `PolicyMetricsTest`, `BackNavigatorTest`, `TunnelPolicyTest`, `PolicyPurityTest`, `UrlPolicyFuzzTest`, `ManifestPolicyTest`, `PageDiagnosticsTest` | the surrounding machinery |

Run command (see `docs/BUILD.md` for the toolchain):

```
java -cp junit-classes:hamcrest-core-1.3.jar:app-classes:test-classes \
  org.junit.runner.JUnitCore <test classes>
```

### What the failures during adaptation were (all fixed)

1. `PolicyCases` rows that expected reCAPTCHA hosts to be refused *as sub-resources* - the policy
   deliberately allows any valid HTTPS host as a sub-resource (backend connectivity); the refusal
   lives at the document/frame layer. Rows corrected to the real behaviour.
2. `auth/cdn/indexable.claude.ai` document rows expected `DOCUMENT_NOT_ALLOWED` (the hosts used to
   be on the allow-list); they are no longer on it at all, so the reason is now `HOST_NOT_ALLOWED`.
3. `anEmbeddableWidgetHostIsStillNeverAReachablePage` used a `www.google.com` widget URL that is no
   longer an allow-listed host (so navigation fails by host, not by role) - swapped for hosts whose
   "never the page" property this build still holds (`apis.google.com`, Turnstile, gstatic).
4. The layout-guard diagnostics probe was lost during the text-block conversion in
   `PageDiagnostics` (`data-arena-layout-guard` -> `data-claude-layout-guard`); restored.

### APK verification

| check | release | debug |
| --- | --- | --- |
| `apksigner verify` | v2 + v3 verify, 1 signer | v2 + v3 verify, 1 signer |
| signer | `CN=Android Debug, O=Android, C=US` (the committed key) | same key |
| `android:debuggable` | absent | `true` |
| badging | `package="app.claudewebview.locked"`, minSdk 24, targetSdk 35 | same |

### Gradle CI run (GitHub Actions) - run `48097487765`

All jobs green on `arena/60f6312c-claude-site-wrapper`:

| Job | Result |
|---|---|
| Unit tests (JVM) | **2829 test cases, 0 failed** |
| Instrumented tests (emulator, API 34) | **64 test cases, 0 failed** |
| Responsive 1280x720 / 720x1280 / 800x1280 | all pass on live `claude.ai`: `page-bottom-ok, sidebar-scrollable, sidebar-bottom-ok, no-overlap, last-visible` |
| Build APK | release `36c90184…`, debug `3b4b132a…`; badging clean (release not debuggable, `INTERNET` + `ACCESS_NETWORK_STATE` kept) |

Live-site evidence from that run (`instrumented-test-evidence` artifact):

- Google sign-in renders in the WebView:
  `SIGNIN_FORM_PRESENT | title=Sign in - Google Accounts` on
  `accounts.google.com/v3/signin/identifier?flowEntry=ServiceLogin...`
- Cloudflare Turnstile issues a token on the real `/turnstile-probe` page:
  `scriptLoaded=true token=received tokenAtMs=3889 error=none`
  (`widgetRendered=false` is expected: the probe page defines `window.turnstile`
  but has no widget container)
- Egress guard tunneled `claude.ai` and `assets-proxy.anthropic.com`; refused
  `127.0.0.1`, `10.0.2.2`, `claude.ai:8443` (bad port), a non-CONNECT `GET`,
  and every `evil.example` navigation/subresource
- Layout-guard probe: `clips|doc-fixed|cut|unlocked|scrolls|visible|visible|recorded`
- `BlockedHostInstrumentedTest`: `refused document: HOST_NOT_ALLOWED host=evil.example`
  and `refused document: CONNECTOR_WINDOW_ONLY host=github.com path=/login/oauth/authorize`

### Not executed locally

* **Instrumented suites** (`ResponsiveScrollTest`, `ScreenDiagnosisTest`, `EgressGuardTest`,
  `GoogleSignInLiveTest`, ...) need a real Android emulator with a real WebView; they run in
  `.github/workflows/android.yml` (`instrumented-tests` job). They were compiled against the same
  sources by the offline pipeline only insofar as `src/test` - `src/androidTest` is exercised by
  the Gradle/CI path.
