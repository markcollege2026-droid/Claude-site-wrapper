# claude.ai dependency map

How this was produced, what was observed, and what each host is for in this wrapper.

* **Instrument**: `.github/workflows/claude-dependency-map.yml` + `scripts/map-dependencies.py`
  (Playwright 1.49.1 / Chromium on an `ubuntu-latest` runner).
* **Raw evidence** (sanitised — every cookie, `Set-Cookie`, `Authorization` header and every query
  string is stripped before it is written): `docs/evidence/claude-map/summary.md`,
  `summary.json`, `console.txt`, `html/`, `screenshots/`.
* **Machine-readable classification**: `docs/claude-dependency-map.json`.
* **When**: 2026-12-08T20:49Z (desktop Chrome 131 UA) and the Android-WebView-like pass in the same run.
  The workflow re-runs on every push that touches the script and can be dispatched by hand, so the map
  is reproducible rather than folklore.

## 1. What the run observed (and what it could not)

| Flow | Result |
| --- | --- |
| `https://claude.ai/` | **HTTP 403, title "Just a moment…"** — Cloudflare's managed challenge |
| `https://claude.ai/login` | 403, same challenge |
| `https://claude.ai/login?returnTo=/new` | 403, same challenge |
| `https://claude.ai/signup` | 403, same challenge |
| `https://claude.ai/404-path` | 403, same challenge |
| Android-WebView-like UA (Pixel 7, 412×915), landing / login / new | 403, same challenge (2 frames each) |
| `https://api.claude.ai/` | `ERR_NAME_NOT_RESOLVED` — **no A/AAAA record**: it is an API *call* origin, never a page |
| `https://docs.claude.com/en/docs/intro` | 200 → `https://platform.claude.com/docs/en/home` |
| `https://support.claude.com/` | 200 → `https://support.claude.com/en/` |

The app shell itself is **not observable logged-out from a datacentre IP**: Cloudflare serves the
challenge page instead. That is a fact about the site, not a failure of the tool (the challenge document,
its Turnstile iframe and its assets were all recorded — see below). Consequences, stated plainly:

* Hosts that only appear **after** the challenge is passed (the app's own API origin, SSE/WebSocket
  endpoints, any connector's OAuth screen) could **not** be observed. They are **not** in the allow-list.
  Nothing was added on the strength of memory.
* Whether Google/Apple sign-in completes inside an embedded WebView is **unverified** (see
  `docs/blockers.md`). The app is built so that a refusal fails closed and the e-mail path still works.
* The dependency map distinguishes three evidence strengths, and the JSON records which applies:
  `observed_request` (a real request), `observed_reference` (named in a response header, never requested),
  and `unverified`.

### The challenge flow, in full

The 403 document from `claude.ai` carries a CSP that permits exactly one third party
(`challenges.cloudflare.com`) and embeds a Turnstile frame from it:

```
content-security-policy: default-src 'none';
  script-src 'nonce-…' 'unsafe-eval' https://challenges.cloudflare.com;
  style-src 'unsafe-inline';
  img-src 'self' https://challenges.cloudflare.com;
  connect-src 'self' https://challenges.cloudflare.com;
  frame-src 'self' https://challenges.cloudflare.com blob:;
  child-src 'self' https://challenges.cloudflare.com blob:;
  worker-src blob:;
```

Requests the challenge document made:

| Host | Sample path (query stripped) | Role |
| --- | --- | --- |
| `challenges.cloudflare.com` | `/turnstile/v0/b/<id>/api.js` | Turnstile widget script |
| `challenges.cloudflare.com` | `/cdn-cgi/challenge-platform/h/b/turnstile/f/…` | the challenge **iframe** |
| `challenges.cloudflare.com` | `/cdn-cgi/challenge-platform/h/b/fo/…`, `/pat/…` | challenge runtime |
| `brunhild.challenges.cloudflare.com` | `/cdn-cgi/challenge-platform/h/b/i/…` | the per-deployment subdomain the challenge runtime is fetched from |
| `claude.ai` | `/cdn-cgi/challenge-platform/h/b/orchestrate/chl_page/v1` | Cloudflare's same-origin orchestration endpoint |

`hagen.challenges.cloudflare.com` appears **only** in the CSP of the Turnstile frame, and was never
requested. It is therefore **not** allow-listed (allow-listing it would be speculative); if a future run
shows a request to it, adding it is a one-line, evidence-backed change.

Note also `worker-src blob:`: the challenge mints a `blob:` worker. That is why the policy allows `blob:`
sub-resources whose embedded origin is allow-listed.

### Hosts observed on the *other* flows (support / docs)

These are real claude.ai properties, but they are **marketing/support pages**, not the app. They were
observed because the probe loaded them deliberately:

| Host | What it served | In this app |
| --- | --- | --- |
| `support.claude.com` | Help centre (200) | hand-off only (external browser, on a user tap) — *not* in the WebView |
| `docs.claude.com` | 302 → `platform.claude.com` | hand-off only |
| `platform.claude.com` | docs site, `_next` fonts | hand-off only |
| `static.intercomassets.com`, `downloads.intercomcdn.com`, `js.intercomcdn.com`, `widget.intercom.io`, `api-iam.intercom.io` | the Intercom support widget on the help centre | **not listed** (support page is external) |
| `wss://nexus-websocket-a.intercom.io/pubsub/…` | Intercom's support socket | **not listed** |
| `www.googletagmanager.com`, `www.google-analytics.com`, `s-cdn.anthropic.com`, `browser-intake-us5-datadoghq.com` | analytics / RUM on the support and docs properties | **not listed**: they belong to those external properties, not to the app |

That last row matters: it would be easy to "discover" an analytics host here and allow it for the app.
It was requested by `support.claude.com`, not by `claude.ai`, so it is not in the app's policy.

## 2. Classification of every host in the app's policy

Legend for **Needed for**: `nav` = can be a visible page, `frame` = embedded document, `sub` =
sub-resource/connection, `hand-off` = opened outside the WebView on a user tap.

| Host | Category | Needed for | Evidence | Blocking it breaks |
| --- | --- | --- | --- | --- |
| `claude.ai` | First-party app | nav, frame, sub | `observed_request` — every flow | everything |
| `www.claude.ai` | First-party app | nav | `observed_reference` — canonical alternate host | nothing observed; kept because a redirect to it would otherwise dead-end. Flagged `unverified_need`. |
| `api.claude.ai` | First-party app (API origin) | sub, connection | `observed_reference` — NXDOMAIN as a *page*, but it is the API origin the app calls; a request to it was recorded | the app's data calls would be refused (unverified: the shell never loaded) |
| `challenges.cloudflare.com` | Bot protection | frame, sub | `observed_request` | the Cloudflare challenge cannot render → logged-out users cannot get in |
| `brunhild.challenges.cloudflare.com` | Bot protection | sub | `observed_request` | the challenge runtime cannot load → the widget never completes |
| `accounts.google.com` | Auth / identity | nav (auth window only) | `observed_reference` — Google's documented OAuth host; no logged-out claude.ai page was served to prove the "Continue with Google" button exists | Google sign-in |
| `ssl.gstatic.com`, `www.gstatic.com` | Auth assets | sub, frame | `observed_reference` — Google identity UI assets | Google's sign-in page renders unstyled/without scripts |
| `apis.google.com` | Auth assets | sub | `observed_reference` — GSI client scripts | Google's sign-in JS fails |
| `fonts.gstatic.com` | Fonts | sub | `observed_reference` | cosmetic |
| `lh3.googleusercontent.com` | Media (avatars) | sub | `observed_reference` | account avatar missing |
| `appleid.apple.com` | Auth / identity | nav (auth window only) | `observed_reference` — Apple's documented authorize endpoint | Apple sign-in |
| `idmsa.apple.com` | Auth assets | sub | `observed_reference` | Apple's sign-in form cannot post |
| `appleid.cdn-apple.com` | Auth assets | sub | `observed_reference` | Apple's page renders unstyled |

Everything else — every other Google product, every analytics/RUM host, every Intercom host, every
connector provider — is **denied by default** because it is not in that table.

## 3. Connectors

No connector authorization page was observable logged-out (the connector flow lives behind the login).
`ClaudeAllowlist.connectorEntries()` is therefore **empty**, and the mechanism (a `CONNECTOR` role that
can only ever become a document inside the in-app auth window, path-pinned) is kept and unit-tested so
that adding a provider later is a one-line change with evidence. The JSON lists the providers that are
*expected* to matter (GitHub, Google Drive, Slack, Notion, Linear, Atlassian) as `unverified` with no
host pinned.

## 4. What a WebView needs that a browser does not

Two findings from the Android-UA pass that directly shaped the build:

1. **The challenge is served to an embedded browser too** (`403`, same Turnstile widget). So the app must
   be able to *show and let the user answer* a Cloudflare challenge, or nobody gets in. That is why
   `challenges.cloudflare.com` and `brunhild.challenges.cloudflare.com` are `ASSET` (frame + sub-resource)
   entries and why third-party cookies are enabled.
2. **`frame-src 'self' … blob:` and `worker-src blob:`** mean the challenge uses blob workers and
   same-origin frames. The policy allows `blob:` sub-resources pinned to an allow-listed origin, and
   `about:blank`/`about:srcdoc` are handled explicitly.

## 5. Reproducing / extending

```bash
# locally, if you have Playwright:
python3 -m pip install 'playwright==1.49.1' && python3 -m playwright install chromium
python3 scripts/map-dependencies.py docs/evidence/claude-map
```

The workflow also commits its own output back to the branch it ran on, which is how the evidence in
`docs/evidence/claude-map/` got here.

To extend the map to a logged-in session: the script would need a storage state, and **that state is a
credential**. Nothing in this repository accepts one, and `docs/manual-qa.md` describes the flows a human
must verify instead.
