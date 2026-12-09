# claude.ai dependency map - raw observation digest

Generated: 2026-12-08T20:49:19Z

Tool: `scripts/map-dependencies.py (Playwright/Chromium, desktop Chrome 131 UA)`

Logged-out only. No credentials were used. Cookies/tokens stripped.


## Flows

| flow | url | status | final url | title | notes |
| --- | --- | --- | --- | --- | --- |
| landing | https://claude.ai/ | 403 | https://claude.ai/ | Just a moment... |  |
| login | https://claude.ai/login | 403 | https://claude.ai/login | Just a moment... |  |
| login_email_start | https://claude.ai/login?returnTo=%2Fnew | 403 | https://claude.ai/login | Just a moment... |  |
| signup | https://claude.ai/signup | 403 | https://claude.ai/signup | Just a moment... |  |
| not_found | https://claude.ai/this-page-does-not-exist-404 | 403 | https://claude.ai/this-page-does-not-exist-404 | Just a moment... |  |
| api_root | https://api.claude.ai/ | None | None |  | Page.goto: net::ERR_NAME_NOT_RESOLVED at https://api.claude.ai/
Call log:
  - navigating to "https://api.claude.ai/", wa |
| docs | https://docs.claude.com/en/docs/intro | 200 | https://platform.claude.com/docs/en/home | Start building with Claude - Claude Platform Docs |  |
| support | https://support.claude.com/ | 200 | https://support.claude.com/en/ | Home | Claude Help Center |  |

## Interactive elements per flow (sign-in providers, links)


### landing

- `Cloudflare` -> `https://www.cloudflare.com?utm_source=challenge&utm_campaign=m`
- `Privacy` -> `https://www.cloudflare.com/privacypolicy/`

### login

- `Cloudflare` -> `https://www.cloudflare.com?utm_source=challenge&utm_campaign=m`
- `Privacy` -> `https://www.cloudflare.com/privacypolicy/`

### login_email_start

- `Cloudflare` -> `https://www.cloudflare.com?utm_source=challenge&utm_campaign=m`
- `Privacy` -> `https://www.cloudflare.com/privacypolicy/`

### signup

- `Cloudflare` -> `https://www.cloudflare.com?utm_source=challenge&utm_campaign=m`
- `Privacy` -> `https://www.cloudflare.com/privacypolicy/`

### not_found

- `Cloudflare` -> `https://www.cloudflare.com?utm_source=challenge&utm_campaign=m`
- `Privacy` -> `https://www.cloudflare.com/privacypolicy/`

### docs

- `Claude Platform Docs` -> `/docs/en/home`
- `Messages` -> `/docs/en/get-started`
- `Managed Agents` -> `/docs/en/managed-agents/overview`
- `Admin` -> `/docs/en/manage-claude/administering-claude`
- `Resources
` -> ``
- `Best practices` -> `/docs/en/about-claude/use-case-guides/overview`
- `Models & pricing` -> `/docs/en/models/overview`
- `SDKs, CLI, and libraries` -> `/docs/en/cli-sdks-libraries/overview`
- `Claude API skill` -> `/docs/en/agents-and-tools/agent-skills/claude-api-skill`
- `Release notes` -> `/docs/en/release-notes/overview`
- `
API reference` -> `/docs/en/api/overview`
- `` -> ``
- `English
` -> ``
- `
Console` -> `/`
- `Log in` -> `/login?returnTo=%2Fdocs%2Fen%2Fhome`
- `` -> ``
- `` -> ``
- `
Search
Ctrl
K` -> ``
- `
Quickstart` -> `/docs/en/get-started`
- `
Get API key` -> `/keys/api-keys`
- `
Start fresh
` -> ``
- `
Claude Code Desktop
` -> ``
- `` -> ``
- `Automate work` -> ``
- `
Build chat tools` -> ``
- `
Extract data` -> ``
- `
Generate content` -> ``
- `Claude Opus 5.5` -> `/docs/en/models/opus-5-5/overview`
- `Claude Fable 5.2` -> `/docs/en/models/fable-5-2/overview`
- `Fable 5.2` -> `/docs/en/models/fable-5-2/overview`
- `Opus 5.5` -> `/docs/en/models/opus-5-5/overview`
- `Sonnet 5.5` -> `/docs/en/models/sonnet-5-5/overview`
- `Haiku 5.5` -> `/docs/en/models/haiku-5-5/overview`
- `Compare models` -> `/docs/en/models/overview`
- `Messages API` -> `/docs/en/build-with-claude/working-with-messages`
- `Claude Managed Agents` -> `/docs/en/managed-agents/overview`
- `Messages API quickstart
` -> `/docs/en/get-started`
- `hosted by Anthropic` -> `/docs/en/managed-agents/environments`
- `self-hosted sandbox` -> `/docs/en/managed-agents/self-hosted-sandboxes`
- `Managed Agents quickstart
` -> `/docs/en/managed-agents/quickstart`

### support

- `Skip to main content` -> `#docs-main`
- `Claude Help Center home` -> `/en/`
- `API docs` -> `https://docs.claude.com/en/docs/intro`
- `Release notes` -> `https://support.claude.com/en/articles/12138966-release-notes`
- `How to get support` -> `https://support.claude.com/en/articles/9015913-how-to-get-support`
- `Search` -> ``
- `Open docs navigation` -> ``
- `Search
Ctrl K` -> ``
- `Claude` -> `https://support.claude.com/en/collections/4078531-claude`
- `Expand Claude` -> ``
- `Pro, Max, and Ultra plans` -> `https://support.claude.com/en/collections/5953830-pro-max-and-ultra-plans`
- `Expand Pro, Max, and Ultra plans` -> ``
- `Team and Enterprise plans` -> `https://support.claude.com/en/collections/9387370-team-and-enterprise-plans`
- `Expand Team and Enterprise plans` -> ``
- `Identity management (SSO, JIT, SCIM)` -> `https://support.claude.com/en/collections/17270717-identity-management-sso-jit-scim`
- `Expand Identity management (SSO, JIT, SCIM)` -> ``
- `Claude Cowork` -> `https://support.claude.com/en/collections/19667525-claude-cowork`
- `Expand Claude Cowork` -> ``
- `Claude Code` -> `https://support.claude.com/en/collections/14445694-claude-code`
- `Expand Claude Code` -> ``
- `Claude Desktop` -> `https://support.claude.com/en/collections/16163169-claude-desktop`
- `Expand Claude Desktop` -> ``
- `Claude Mobile apps` -> `https://support.claude.com/en/collections/9387080-claude-mobile-apps`
- `Expand Claude Mobile apps` -> ``
- `Claude API and Console` -> `https://support.claude.com/en/collections/5370014-claude-api-and-console`
- `Expand Claude API and Console` -> ``
- `Connectors` -> `https://support.claude.com/en/collections/15399129-connectors`
- `Expand Connectors` -> ``
- `Claude in Chrome` -> `https://support.claude.com/en/collections/18031491-claude-in-chrome`
- `Expand Claude in Chrome` -> ``
- `Claude for Education` -> `https://support.claude.com/en/collections/12630177-claude-for-education`
- `Expand Claude for Education` -> ``
- `Privacy and legal` -> `https://support.claude.com/en/collections/4078534-privacy-and-legal`
- `Expand Privacy and legal` -> ``
- `Safeguards` -> `https://support.claude.com/en/collections/4078535-safeguards`
- `Expand Safeguards` -> ``
- `Amazon Bedrock` -> `https://support.claude.com/en/collections/4078537-amazon-bedrock`
- `Expand Amazon Bedrock` -> ``
- `Search for articles...
Ctrl K` -> ``
- `Get started with Claude` -> `https://support.claude.com/en/articles/8114491-get-started-with-claude`

## Observed hosts

| host | roles (request/response/iframe/navigation) | statuses | sample paths |
| --- | --- | --- | --- |
| `api-iam.intercom.io` | request, response | 200 | `api-iam.intercom.io/messenger/web/launcher_settings`, `api-iam.intercom.io/messenger/web/ping`, `api-iam.intercom.io/messenger/web/metrics` |
| `api.claude.ai` | request |  | `api.claude.ai/` |
| `browser-intake-us5-datadoghq.com` | request, response | 202 | `browser-intake-us5-datadoghq.com/api/v2/rum` |
| `brunhild.challenges.cloudflare.com` | request |  | `brunhild.challenges.cloudflare.com/cdn-cgi/challenge-platform/h/b/i/a66ea2d3bdf94598/CqIR4SIMaxyh9mhFj3aXtuSOYFoOru_nYulCvIetVJ928lb8oSoJEZQTodRIGmzsFjSECyPWxa_jbdHw9zZD2N5LdKCOdKD6JO_rDcmSkRNIoFURmh3sT-DfKKIe3ZGq6g`, `brunhild.challenges.cloudflare.com/cdn-cgi/challenge-platform/h/b/i/a66ea2f9fbda8e5d/CoVdikoLngFEPGeifvXpjN10uDx8hPjkzXa8pCKGG49ZpR30l13l300n7SrZNN0s1k32DvE_38SR790-c_cJ1Ppuqm0PjHNnW-xRwrRR9cs4z72npNySV5-V5j1Hfoh7xQ`, `brunhild.challenges.cloudflare.com/cdn-cgi/challenge-platform/h/b/i/a66ea320fb8b9790/Cuq0hayikALCN6mtFEXuPH8o4ZCQg2SwDR3iEPxGiwrfJ3_15ymWK4xFnaQ0HzuBXBPvwXFZx5SEL4Evrl3TsSP7g5qy534WbVK-g-PzHFSQHzctmcEKRjUbxFZN8iIULw`, `brunhild.challenges.cloudflare.com/cdn-cgi/challenge-platform/h/b/i/a66ea33accfda32d/CjcJZz1rOuuQrin1zgo88BSk42crxRuqzuZ5ZNXCCnl-u6_BSI9Vsl-cmvZH1LI9Jq48Z4Rn4pJbOjkGWM4qfYH5rZqYAfm6_yXUGqOTMTD_tGG3sbVUn_iMZFv-Aiavfw` |
| `challenges.cloudflare.com` | request, response | 200, 401 | `challenges.cloudflare.com/turnstile/v0/b/bf2c3846b6c1/api.js`, `challenges.cloudflare.com/cdn-cgi/challenge-platform/h/b/turnstile/f/av0/rch/zsx1c/0x4AAAAAAADnPIDROrmt1Wwj/light/fbE/new/normal`, `challenges.cloudflare.com/cdn-cgi/challenge-platform/h/b/fo/2783396311:1796758225:iD7j07xUqh2UHqmQdH0Rvi-WA5Tpu0o_9gw_0WAvMq8/a66ea2d3bdf94598/CqIR4SIMaxyh9mhFj3aXtuSOYFoOru_nYulCvIetVJ928lb8oSoJEZQTodRIGmzsFjSECyPWxa_jbdHw9zZD2N5LdKCOdKD6JO_rDc...`, `challenges.cloudflare.com/cdn-cgi/challenge-platform/h/b/pat/a66ea2d3bdf94598/1796762960172/58db3485398930248489fb6e480abf487deac1b7cfca6db1b3d078f8a837d6fd/Co7qqr1Y5QFyPRkgMIc4Sct_ysCFsGF8IQDV3ED2c5rRS5l1j0D6Z4TJd3FMEdIKSx_tU2r4KtT4ns2NerxIbmXo...` |
| `claude.ai` | request, response, navigation | 307, 403, 200 | `claude.ai/`, `claude.ai/cdn-cgi/challenge-platform/h/b/orchestrate/chl_page/v1`, `claude.ai/cdn-cgi/challenge-platform/h/b/fo/3548929590:1796758222:_ttwOhecH5lKh3G-kgu3MQhNgDWThkM2yCU3ck7QJxU/a66ea2d0fac9ec98/Cte8SrmU2AeBQ2M4vpyH_IZNRSeocYhAGlJF4cnzGPHFFQ7YmZ0BeQv6hfGAyD0ihvMQr2M7herQJvMZ4BnERV3PNG4-sCuc4NLRJk...`, `claude.ai/login` |
| `docs.claude.com` | request, response | 302 | `docs.claude.com/en/docs/intro` |
| `downloads.intercomcdn.com` | request, response | 200 | `downloads.intercomcdn.com/i/o/lupk8zyo/943325/c8d14176c0425c5008e74ab6f0ec/e857ae2291773374591d56c72f73f35e.png`, `downloads.intercomcdn.com/i/o/487548/17213f6a445c8e6e874b1f4b/fad85208982e639d11b9108df895a293.png`, `downloads.intercomcdn.com/i/hc/icons/v3/lupk8zyo/938300/973c6ca7d4e976daf15ed134dd98/141413.svg`, `downloads.intercomcdn.com/i/hc/icons/v3/lupk8zyo/938301/38ac2cf80abb9aeb3af2b9bef14b/141413.svg` |
| `js.intercomcdn.com` | request, response | 200 | `js.intercomcdn.com/frame-modern.7dcbea4c.js`, `js.intercomcdn.com/vendor-modern.c39461b2.js` |
| `platform.claude.com` | request, response, navigation | 307, 200 | `platform.claude.com/docs/en/intro`, `platform.claude.com/docs/en/home`, `platform.claude.com/_next/static/immutable/media/AnthropicInterface_Variable.p.3omynx4b9eq2u.woff2`, `platform.claude.com/_next/static/immutable/media/AnthropicSerif_Roman_Variable-s.p.3yp_blj19ottg.woff2` |
| `s-cdn.anthropic.com` | request, response | 200 | `s-cdn.anthropic.com/s.js`, `s-cdn.anthropic.com/images/664636.gif` |
| `static.intercomassets.com` | request, response | 200 | `static.intercomassets.com/_next/static/css/2ecee1fadec6ae84.css`, `static.intercomassets.com/_next/static/css/aca6b59773c71079.css`, `static.intercomassets.com/_next/static/css/702b4f6c01b73e6b.css`, `static.intercomassets.com/_next/static/css/c3ba261aae91eb22.css` |
| `support.claude.com` | request, response, navigation | 302, 200 | `support.claude.com/`, `support.claude.com/en/`, `support.claude.com/assets/font/943401`, `support.claude.com/assets/font/943402` |
| `widget.intercom.io` | request, response | 200 | `widget.intercom.io/widget/lupk8zyo` |
| `www.google-analytics.com` | request, response | 204 | `www.google-analytics.com/g/collect` |
| `www.googletagmanager.com` | request, response | 200 | `www.googletagmanager.com/gtag/js` |

## Android-WebView-like user agent pass

| flow | status | title | challenge markers | password field | frames |
| --- | --- | --- | --- | --- | --- |
| mobile_landing | 403 | Just a moment... | [] | False | 2 |
| mobile_login | 403 | Just a moment... | [] | False | 2 |
| mobile_new_chat | 403 | Just a moment... | [] | False | 2 |

## Security headers observed on documents

### `https://claude.ai/`

- **content-security-policy**: `default-src 'none'; script-src 'nonce-ajrW8vTs8rq7Nac6xVDdp0' 'unsafe-eval' https://challenges.cloudflare.com; script-src-attr 'none'; style-src 'unsafe-inline'; img-src 'self' https://challenges.cloudflare.com; connect-src 'self' https://challenges.cloudflare.com; frame-src 'self' https://challenges.cloudflare.com blob:; child-src 'self' https://challenges.cloudflare.com blob:; worker-src blob:; `
- **strict-transport-security**: `max-age=31536000; includeSubDomains`
- **x-frame-options**: `SAMEORIGIN`
- **cross-origin-opener-policy**: `same-origin`
- **cross-origin-embedder-policy**: `require-corp`
- **permissions-policy**: `accelerometer=(),camera=(),clipboard-read=(),clipboard-write=(),geolocation=(),gyroscope=(),hid=(),magnetometer=(),microphone=(),payment=(),publickey-credentials-get=(),screen-wake-lock=(),serial=(),sync-xhr=(),usb=(),xr-spatial-tracking=*`
### `https://challenges.cloudflare.com/cdn-cgi/challenge-platform/h/b/turnstile/f/av0/rch/zsx1c/0x4AAAAAAADnPIDROrmt1Wwj/light/fbE/new/normal`

- **content-security-policy**: `default-src 'none'; script-src 'nonce-6Uq0Ig8ftCdv6uMWIHdcWT' 'unsafe-eval'; script-src-attr 'none'; worker-src blob:; style-src 'unsafe-inline'; img-src 'self'; connect-src 'self' data: https://hagen.challenges.cloudflare.com https://brunhild.challenges.cloudflare.com https://*.alg13.dnstest.challenges.cloudflare.com https://*.mldsa44.dnstest.challenges.cloudflare.com https://dnstest.dev https://`
- **cross-origin-opener-policy**: `same-origin`
- **cross-origin-embedder-policy**: `require-corp`
- **permissions-policy**: `accelerometer=(),camera=(),clipboard-read=(),clipboard-write=(),geolocation=(),gyroscope=(),hid=(),magnetometer=(),microphone=(),payment=(),publickey-credentials-get=(),screen-wake-lock=(),serial=(),sync-xhr=(),usb=(),xr-spatial-tracking=*`
### `https://claude.ai/login`

- **content-security-policy**: `default-src 'none'; script-src 'nonce-QDWNl3Pyy72Qsc27Vjc7h6' 'unsafe-eval' https://challenges.cloudflare.com; script-src-attr 'none'; style-src 'unsafe-inline'; img-src 'self' https://challenges.cloudflare.com; connect-src 'self' https://challenges.cloudflare.com; frame-src 'self' https://challenges.cloudflare.com blob:; child-src 'self' https://challenges.cloudflare.com blob:; worker-src blob:; `
- **strict-transport-security**: `max-age=31536000; includeSubDomains`
- **x-frame-options**: `SAMEORIGIN`
- **cross-origin-opener-policy**: `same-origin`
- **cross-origin-embedder-policy**: `require-corp`
- **permissions-policy**: `accelerometer=(),camera=(),clipboard-read=(),clipboard-write=(),geolocation=(),gyroscope=(),hid=(),magnetometer=(),microphone=(),payment=(),publickey-credentials-get=(),screen-wake-lock=(),serial=(),sync-xhr=(),usb=(),xr-spatial-tracking=*`
### `https://challenges.cloudflare.com/cdn-cgi/challenge-platform/h/b/turnstile/f/av0/rch/rlg72/0x4AAAAAAADnPIDROrmt1Wwj/light/fbE/new/normal`

- **content-security-policy**: `default-src 'none'; script-src 'nonce-wfgcLJn4ugbBTYg3rv3EV6' 'unsafe-eval'; script-src-attr 'none'; worker-src blob:; style-src 'unsafe-inline'; img-src 'self'; connect-src 'self' data: https://hagen.challenges.cloudflare.com https://brunhild.challenges.cloudflare.com https://*.alg13.dnstest.challenges.cloudflare.com https://*.mldsa44.dnstest.challenges.cloudflare.com https://dnstest.dev https://`
- **cross-origin-opener-policy**: `same-origin`
- **cross-origin-embedder-policy**: `require-corp`
- **permissions-policy**: `accelerometer=(),camera=(),clipboard-read=(),clipboard-write=(),geolocation=(),gyroscope=(),hid=(),magnetometer=(),microphone=(),payment=(),publickey-credentials-get=(),screen-wake-lock=(),serial=(),sync-xhr=(),usb=(),xr-spatial-tracking=*`
### `https://challenges.cloudflare.com/cdn-cgi/challenge-platform/h/b/turnstile/f/av0/rch/e2uwf/0x4AAAAAAADnPIDROrmt1Wwj/light/fbE/new/normal`

- **content-security-policy**: `default-src 'none'; script-src 'nonce-B4WudPUxlZgpGDsM2SCO6Z' 'unsafe-eval'; script-src-attr 'none'; worker-src blob:; style-src 'unsafe-inline'; img-src 'self'; connect-src 'self' data: https://hagen.challenges.cloudflare.com https://brunhild.challenges.cloudflare.com https://*.alg13.dnstest.challenges.cloudflare.com https://*.mldsa44.dnstest.challenges.cloudflare.com https://dnstest.dev https://`
- **cross-origin-opener-policy**: `same-origin`
- **cross-origin-embedder-policy**: `require-corp`
- **permissions-policy**: `accelerometer=(),camera=(),clipboard-read=(),clipboard-write=(),geolocation=(),gyroscope=(),hid=(),magnetometer=(),microphone=(),payment=(),publickey-credentials-get=(),screen-wake-lock=(),serial=(),sync-xhr=(),usb=(),xr-spatial-tracking=*`
### `https://claude.ai/signup`

- **content-security-policy**: `default-src 'none'; script-src 'nonce-f9krLBrpNF3klwLqmMSYo8' 'unsafe-eval' https://challenges.cloudflare.com; script-src-attr 'none'; style-src 'unsafe-inline'; img-src 'self' https://challenges.cloudflare.com; connect-src 'self' https://challenges.cloudflare.com; frame-src 'self' https://challenges.cloudflare.com blob:; child-src 'self' https://challenges.cloudflare.com blob:; worker-src blob:; `
- **strict-transport-security**: `max-age=31536000; includeSubDomains`
- **x-frame-options**: `SAMEORIGIN`
- **cross-origin-opener-policy**: `same-origin`
- **cross-origin-embedder-policy**: `require-corp`
- **permissions-policy**: `accelerometer=(),camera=(),clipboard-read=(),clipboard-write=(),geolocation=(),gyroscope=(),hid=(),magnetometer=(),microphone=(),payment=(),publickey-credentials-get=(),screen-wake-lock=(),serial=(),sync-xhr=(),usb=(),xr-spatial-tracking=*`
### `https://challenges.cloudflare.com/cdn-cgi/challenge-platform/h/b/turnstile/f/av0/rch/1g5g9/0x4AAAAAAADnPIDROrmt1Wwj/light/fbE/new/normal`

- **content-security-policy**: `default-src 'none'; script-src 'nonce-q7tbWVJJIg2AcyHHKibOg7' 'unsafe-eval'; script-src-attr 'none'; worker-src blob:; style-src 'unsafe-inline'; img-src 'self'; connect-src 'self' data: https://hagen.challenges.cloudflare.com https://brunhild.challenges.cloudflare.com https://*.alg13.dnstest.challenges.cloudflare.com https://*.mldsa44.dnstest.challenges.cloudflare.com https://dnstest.dev https://`
- **cross-origin-opener-policy**: `same-origin`
- **cross-origin-embedder-policy**: `require-corp`
- **permissions-policy**: `accelerometer=(),camera=(),clipboard-read=(),clipboard-write=(),geolocation=(),gyroscope=(),hid=(),magnetometer=(),microphone=(),payment=(),publickey-credentials-get=(),screen-wake-lock=(),serial=(),sync-xhr=(),usb=(),xr-spatial-tracking=*`
### `https://claude.ai/this-page-does-not-exist-404`

- **content-security-policy**: `default-src 'none'; script-src 'nonce-s1UfK8zJIVfqz5HLP3qnWW' 'unsafe-eval' https://challenges.cloudflare.com; script-src-attr 'none'; style-src 'unsafe-inline'; img-src 'self' https://challenges.cloudflare.com; connect-src 'self' https://challenges.cloudflare.com; frame-src 'self' https://challenges.cloudflare.com blob:; child-src 'self' https://challenges.cloudflare.com blob:; worker-src blob:; `
- **strict-transport-security**: `max-age=31536000; includeSubDomains`
- **x-frame-options**: `SAMEORIGIN`
- **cross-origin-opener-policy**: `same-origin`
- **cross-origin-embedder-policy**: `require-corp`
- **permissions-policy**: `accelerometer=(),camera=(),clipboard-read=(),clipboard-write=(),geolocation=(),gyroscope=(),hid=(),magnetometer=(),microphone=(),payment=(),publickey-credentials-get=(),screen-wake-lock=(),serial=(),sync-xhr=(),usb=(),xr-spatial-tracking=*`
### `https://challenges.cloudflare.com/cdn-cgi/challenge-platform/h/b/turnstile/f/av0/rch/5k8ko/0x4AAAAAAADnPIDROrmt1Wwj/light/fbE/new/normal`

- **content-security-policy**: `default-src 'none'; script-src 'nonce-Nzj8f5TcAi1RumOj1WCa6x' 'unsafe-eval'; script-src-attr 'none'; worker-src blob:; style-src 'unsafe-inline'; img-src 'self'; connect-src 'self' data: https://hagen.challenges.cloudflare.com https://brunhild.challenges.cloudflare.com https://*.alg13.dnstest.challenges.cloudflare.com https://*.mldsa44.dnstest.challenges.cloudflare.com https://dnstest.dev https://`
- **cross-origin-opener-policy**: `same-origin`
- **cross-origin-embedder-policy**: `require-corp`
- **permissions-policy**: `accelerometer=(),camera=(),clipboard-read=(),clipboard-write=(),geolocation=(),gyroscope=(),hid=(),magnetometer=(),microphone=(),payment=(),publickey-credentials-get=(),screen-wake-lock=(),serial=(),sync-xhr=(),usb=(),xr-spatial-tracking=*`
### `https://docs.claude.com/en/docs/intro`

- **strict-transport-security**: `max-age=31536000; includeSubDomains; preload`
### `https://platform.claude.com/docs/en/intro`

- **strict-transport-security**: `max-age=31536000; includeSubDomains; preload`
### `https://platform.claude.com/docs/en/home`

- **content-security-policy**: `script-src 'report-sample' 'strict-dynamic' https: 'nonce-nviFWcAc0SR11mqf0fadkw==' 'wasm-unsafe-eval'; worker-src 'self' blob:; object-src 'none'; base-uri 'none'; frame-ancestors 'self'; block-all-mixed-content; img-src data: blob: *; frame-src 'self' b.stripecdn.com challenges.cloudflare.com js.stripe.com m.stripe.network hcaptcha.com *.hcaptcha.com pay.google.com r.stripe.com www.google.com ac`
- **strict-transport-security**: `max-age=31536000; includeSubDomains; preload`
- **x-frame-options**: `SAMEORIGIN`
- **cross-origin-opener-policy**: `same-origin-allow-popups`
### `https://support.claude.com/`

- **content-security-policy**: `default-src 'self'; base-uri 'self'; connect-src 'self' wss://*.intercom.io https://*.intercom.io https://*.intercom.com https://*.fin.ai https://*.intercom-messenger.com wss://*.intercom-messenger.com https://*.intercom-chat.com wss://*.intercom-chat.com https://uploads.intercomcdn.com https://uploads.intercomcdn.eu https://uploads.au.intercomcdn.com https://uploads.intercomusercontent.com https:`
- **strict-transport-security**: `max-age=31536000; includeSubDomains; preload`
- **x-frame-options**: `DENY`
### `https://support.claude.com/en/`

- **content-security-policy**: `default-src 'self'; base-uri 'self'; connect-src 'self' wss://*.intercom.io https://*.intercom.io https://*.intercom.com https://*.fin.ai https://*.intercom-messenger.com wss://*.intercom-messenger.com https://*.intercom-chat.com wss://*.intercom-chat.com https://uploads.intercomcdn.com https://uploads.intercomcdn.eu https://uploads.au.intercomcdn.com https://uploads.intercomusercontent.com https:`
- **strict-transport-security**: `max-age=31536000; includeSubDomains; preload`
- **x-frame-options**: `DENY`

## WebSockets

- support: `wss://nexus-websocket-a.intercom.io/pubsub/5-fKpMoodqPDucc6o0tm9aZ534uTYwyzlb5rzyuTw92u2cZukqKNa1C3L6u59XpVy3PlRkJ5nHR9Xs1vNPfo3sXzbCV8XAx_K0FsbW`

## Origins *mentioned* in the landing page's JS bundles (static reference only)


## Notes

- flow api_root failed: Page.goto: net::ERR_NAME_NOT_RESOLVED at https://api.claude.ai/
Call log:
  - navigating to "https://api.claude.ai/", waiting until "domcontentloaded"

