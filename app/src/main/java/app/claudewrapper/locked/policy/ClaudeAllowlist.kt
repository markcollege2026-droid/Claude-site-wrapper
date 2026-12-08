package app.claudewrapper.locked.policy

/**
 * SINGLE SOURCE OF TRUTH for claude.ai wrapper host permissions.
 *
 * Evidence base (sanitized, logged-out; see docs/evidence/ and docs/claude-dependency-map.md):
 *  - CI runs 48181840510, 48183202357, 48184540016 (+ Apple public shell run on 25ba7e5).
 *  - Per-flow HARs, enforced & report-only CSP on https://claude.ai/login, Turnstile interstitial CSP,
 *    Google sign-in popup under both Chrome-Android and honest `; wv)` WebView UA strings,
 *    cookie names/flags, public OIDC metadata, and 88 hashed first-party JS bundles served from
 *    https://assets-proxy.anthropic.com/claude-ai/v2/assets/v1/.
 *
 * Rules:
 *  - Default DENY for every surface (fixes reference F-01 / F-02 allow-any-DNS behavior).
 *  - Exact ASCII hosts only, except two narrowly justified single-label wildcards:
 *      (a) `<10..16 lowercase hex>.w.hcaptcha.com` — observed rotating hCaptcha session hosts;
 *      (b) single-label `*.claudemcpcontent.com` — enforced `frame-src` + Permissions-Policy sandbox
 *          boundary for MCP Apps (frame/subresource ONLY; logged-in behavior unverified).
 *  - `frame` is granted separately from `subresource` (F-03): asset/telemetry hosts cannot be iframed.
 *  - `primaryDocument` is granted ONLY to `claude.ai` (F-12 / F-13).
 *  - `tunnel` is granted to every host allowed on any WebView HTTPS surface because AndroidX
 *    `ProxyController` delivers all TLS traffic to `EgressProxy` as surface-blind `CONNECT host:443`.
 *    Surface distinctions (primary vs auth window vs iframe vs subresource) are enforced in
 *    `UrlPolicy` via `WebViewClient` / `WebChromeClient`; `EgressProxy` never dials unlisted hosts.
 *  - External handoff entries grant NO WebView surface: `ExternalRouteDecider` opens them in a
 *    Custom Tab only on a user gesture.
 *  - Logged-in-only or unobserved hosts (custom MCP OAuth IdPs, WorkOS/Okta SSO tenants, checkout
 *    redirects, `*.tunnel.anthropic.com`, regional `a-api`/`a-cdn` variants) are NOT enabled here;
 *    see docs/claude-dependency-map.md and docs/manual-qa.md for the promotion procedure.
 */
object ClaudeAllowlist {
    const val HOME_URL = "https://claude.ai/"
    const val EVIDENCE_RUNS = "CI runs 48181840510 / 48183202357 / 48184540016 / 48185760204 (docs/evidence/)"

    private fun web(
        id: String,
        bucket: Bucket,
        host: HostPattern,
        category: String,
        reason: String,
        evidence: String,
        status: EvidenceStatus,
        primary: Boolean = false,
        authWindow: Boolean = false,
        frame: Boolean = false,
        subresource: Boolean = false,
        paths: List<String> = emptyList(),
        thirdPartyCookiesInAuth: Boolean = false,
    ): AllowRule {
        require(bucket != Bucket.EXTERNAL_HANDOFF) { "Use handoff() for EXTERNAL_HANDOFF ($id)" }
        return AllowRule(
            id = id,
            bucket = bucket,
            host = host,
            category = category,
            reason = reason,
            evidence = evidence,
            evidenceStatus = status,
            primaryDocument = primary,
            authWindowDocument = authWindow,
            subdocument = frame,
            subresource = subresource,
            tunnel = primary || authWindow || frame || subresource,
            externalHandoff = false,
            pathPrefixes = paths,
            allowThirdPartyCookiesInAuthWindow = thirdPartyCookiesInAuth,
        )
    }

    private fun webExact(
        id: String,
        bucket: Bucket,
        host: String,
        category: String,
        reason: String,
        evidence: String,
        status: EvidenceStatus,
        primary: Boolean = false,
        authWindow: Boolean = false,
        frame: Boolean = false,
        subresource: Boolean = false,
        paths: List<String> = emptyList(),
        thirdPartyCookiesInAuth: Boolean = false,
    ): AllowRule = web(
        id, bucket, AllowRule.exactHost(host), category, reason, evidence, status,
        primary, authWindow, frame, subresource, paths, thirdPartyCookiesInAuth,
    )

    private fun handoff(
        id: String,
        host: String,
        category: String,
        reason: String,
        evidence: String,
        status: EvidenceStatus,
        paths: List<String> = emptyList(),
    ): AllowRule = AllowRule(
        id = id,
        bucket = Bucket.EXTERNAL_HANDOFF,
        host = AllowRule.exactHost(host),
        category = category,
        reason = reason,
        evidence = evidence,
        evidenceStatus = status,
        externalHandoff = true,
        pathPrefixes = paths,
    )

    // ---------------------------------------------------------------------------------------------
    // 1. IN-APP NAVIGATION — first-party claude.ai application documents, APIs, streaming & assets.
    // ---------------------------------------------------------------------------------------------
    val inAppNavigation: List<AllowRule> = listOf(
        webExact(
            id = "claude-app-origin",
            bucket = Bucket.IN_APP_NAVIGATION,
            host = "claude.ai",
            category = "first-party app",
            reason = "Primary claude.ai SPA, login, chat, settings, same-origin /api/*, /edge-api/* " +
                "(Statsig/GrowthBook bootstrap & client-health), /api/v2/rum (Datadog first-party proxy), " +
                "/api/event_logging/*, OAuth/MCP callbacks and same-origin /cdn-cgi/challenge-platform/*.",
            evidence = "All flows: `/` -> 302 `/login`; `/new` -> `/login?returnTo=%2Fnew%3F`; " +
                "`GET /edge-api/bootstrap` 200; `GET /edge-api/client-health/check` 200; " +
                "`GET /api/auth/login_methods` 403 -> `/api/challenge_redirect`; " +
                "bundle `35e4be2d27f0f417` routes `/login/popup-google-auth`, `/login/apple-callback`, " +
                "`/api/auth/*`, `/api/mcp/auth_callback`, `/oauth/*`. $EVIDENCE_RUNS.",
            status = EvidenceStatus.OBSERVED_REQUEST,
            primary = true,
            authWindow = true, // PopupRouteDecider keeps only auth/callback paths here; others go primary.
            frame = true,      // Enforced CSP `frame-src 'self' ... claude.ai`.
            subresource = true,
        ),
    )

    // ---------------------------------------------------------------------------------------------
    // 2. AUTH & POPUP WINDOWS — identity providers and authorization/connection surfaces.
    //    Never permitted as PRIMARY_DOCUMENT. Subresources needed by those popups live in bucket 3
    //    with `subresource`-only grants (no primary / no frame unless observed).
    // ---------------------------------------------------------------------------------------------
    val authAndPopup: List<AllowRule> = listOf(
        webExact(
            id = "google-accounts-identity",
            bucket = Bucket.AUTH_AND_POPUP,
            host = "accounts.google.com",
            category = "auth / identity (Google)",
            reason = "Google sign-in popup (`Continue with Google`) and embedded GSI/FedCM client. " +
                "Confined to user-initiated auth window for top-level OAuth; never main WebView.",
            evidence = "google-signin-chrome-ua & google-signin-webview-ua opened popup: " +
                "`GET /o/oauth2/v2/auth?...redirect_uri=https%3A%2F%2Fclaude.ai%2Flogin%2Fpopup-google-auth` -> 302 -> " +
                "`GET /v3/signin/identifier?...continue=https%3A%2F%2Faccounts.google.com%2Fsignin%2Foauth...` 200; " +
                "iframe `GET /_/bscframe` 200; main page `GET /gsi/client`, `/gsi/style`, `/gsi/status`, " +
                "`/gsi/fedcm/config/passive.json`, `/gsi/fedcm/listaccounts` 200; " +
                "public probe `/.well-known/openid-configuration` 200. Enforced CSP `frame-src accounts.google.com`.",
            status = EvidenceStatus.OBSERVED_REQUEST,
            authWindow = true,
            frame = true,
            subresource = true,
            paths = listOf(
                "/gsi",
                "/o/oauth2",
                "/v3/signin",
                "/signin",
                "/_/bscframe",
                "/generate_204",
                "/.well-known/openid-configuration",
            ),
        ),
        webExact(
            id = "google-accounts-connection-check",
            bucket = Bucket.AUTH_AND_POPUP,
            host = "accounts.youtube.com",
            category = "auth / identity (Google connection check)",
            reason = "Google sign-in performs its account connection-check surface on this exact path " +
                "during popup authentication; blocking it can stall Google popup completion.",
            evidence = "google-signin-chrome-ua / webview-ua: document `GET https://accounts.youtube.com/accounts/CheckConnection` " +
                "HTTP 200 (`X-Frame-Options: ALLOW-FROM https://accounts.google.com`).",
            status = EvidenceStatus.OBSERVED_REQUEST,
            authWindow = true,
            frame = true,
            subresource = true,
            paths = listOf("/accounts/CheckConnection"),
        ),
        webExact(
            id = "apple-id-identity",
            bucket = Bucket.AUTH_AND_POPUP,
            host = "appleid.apple.com",
            category = "auth / identity (Apple)",
            reason = "`Continue with Apple` uses Sign in with Apple (`/auth/authorize`) with first-party " +
                "callbacks `/api/auth/apple/start` and `/login/apple-callback` on claude.ai.",
            evidence = "Bundle `signin-DU2EyakY.js` (`35e4be2d27f0f417`) contains `https://appleid.apple.com`, " +
                "`/api/auth/apple/start`, `/login/apple-callback` and `apple-oauth` signal; public probe " +
                "`GET https://appleid.apple.com/.well-known/openid-configuration` 200; run 48185760204 " +
                "`apple-idp-public-shell` loaded `/auth/authorize` 200 (12 requests, 0 failed) using " +
                "`appleid.cdn-apple.com/appleauth/*`. End-to-end Apple auth behind hCaptcha: manual QA.",
            status = EvidenceStatus.PUBLIC_PROBE,
            authWindow = true,
            subresource = true,
            paths = listOf("/auth", "/appleauth/auth", "/.well-known/openid-configuration"),
        ),
    )

    // ---------------------------------------------------------------------------------------------
    // 3. SUBRESOURCES & FRAMES — static assets, bot challenges, payments, support, telemetry, media,
    //    isolated artifact/MCP frames, and Google-popup subresources. `frame` != `subresource` (F-03).
    // ---------------------------------------------------------------------------------------------
    val subresourcesAndFrames: List<AllowRule> = listOf(
        // --- First-party Claude / Anthropic asset & API surfaces ---
        webExact(
            id = "anthropic-app-asset-proxy",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "assets-proxy.anthropic.com",
            category = "first-party CDN / app bundles",
            reason = "Serves claude.ai's JS chunks, CSS, woff2 fonts, wasm and rumEncoder worker under " +
                "`/claude-ai/`. Blocking breaks the SPA. Never a frame or top-level document.",
            evidence = "200 script/stylesheet/font/fetch/other under `/claude-ai/v2/assets/v1/*` in all " +
                "rendered flows; CSP `font-src` / `media-src` / `worker-src` / `connect-src`. Bucket root `/` is 403 XML.",
            status = EvidenceStatus.OBSERVED_REQUEST,
            subresource = true,
            paths = listOf("/claude-ai"),
        ),
        webExact(
            id = "claude-static-assets",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "assets.claude.ai",
            category = "first-party CDN / fonts & media",
            reason = "Claude static fonts, login/marketing video media and workers. Subresource only.",
            evidence = "App CSP `font-src` / `media-src` / `worker-src` / `connect-src`; bundle " +
                "`ae82569625209a9c` `/videos/login-hero-kt3-932d39be.mp4`. Bucket root `/` returns 403 XML.",
            status = EvidenceStatus.CSP_DECLARED,
            subresource = true,
        ),
        webExact(
            id = "claude-frame-hosts-a",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "a.claude.ai",
            category = "first-party isolated frame",
            reason = "First-party frame origin declared by claude.ai's enforced frame-src (not a primary page).",
            evidence = "Enforced `frame-src: 'self' a.claude.ai ...` on https://claude.ai/login (all rendered flows).",
            status = EvidenceStatus.CSP_DECLARED,
            frame = true,
            subresource = true,
        ),
        webExact(
            id = "claude-frame-hosts-sealed-entry",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "sealed-entry.claude.ai",
            category = "first-party isolated frame",
            reason = "Sealed-entry frame origin declared by claude.ai's enforced frame-src.",
            evidence = "Enforced `frame-src ... sealed-entry.claude.ai ...` on https://claude.ai/login.",
            status = EvidenceStatus.CSP_DECLARED,
            frame = true,
            subresource = true,
        ),
        webExact(
            id = "anthropic-api-directory-and-logging",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "api.anthropic.com",
            category = "first-party Anthropic API",
            reason = "Public directory API declared in connect-src and first-party event-logging literal; " +
                "path-pinned so the general Anthropic API is not broadly exposed to page script.",
            evidence = "Report-only `connect-src https://api.anthropic.com/api/directory/` on `/login`; " +
                "bundles `525f77134f1e00d1` / `58414142e2ed1e86` `https://api.anthropic.com/api/event_logging/v2/batch`.",
            status = EvidenceStatus.CSP_DECLARED,
            subresource = true,
            paths = listOf("/api/directory", "/api/event_logging"),
        ),
        webExact(
            id = "claude-com-changelog-feed",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "claude.com",
            category = "first-party content feed",
            reason = "In-app release changelog JSON fetch; all other claude.com navigations use EXTERNAL_HANDOFF.",
            evidence = "Report-only `connect-src https://claude.com/shared/changelog-posts.json` on `/login`.",
            status = EvidenceStatus.CSP_DECLARED,
            subresource = true,
            paths = listOf("/shared/changelog-posts.json"),
        ),
        webExact(
            id = "sprig-anthropic-survey-cdn",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "s-cdn.anthropic.com",
            category = "analytics / in-product survey",
            reason = "Sprig survey script `/s.js` and `/images/*.gif` beacon loaded on login. Subresource only; " +
                "blocking degrades surveys/telemetry, not core chat.",
            evidence = "`GET /s.js` [script] 200 and `GET /images/<id>.gif` [image] 200 across rendered flows.",
            status = EvidenceStatus.OBSERVED_REQUEST,
            subresource = true,
        ),

        // --- Bot / abuse challenges: hCaptcha + Cloudflare Turnstile (no bypass; human solves) ---
        webExact(
            id = "hcaptcha-loader",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "js.hcaptcha.com",
            category = "bot challenge (hCaptcha)",
            reason = "Loads hCaptcha JS API used by claude.ai sign-in / magic-link. Subresource only.",
            evidence = "`GET https://js.hcaptcha.com/1/api.js?onload=...&recaptchacompat=...&render=...` [script] 200.",
            status = EvidenceStatus.OBSERVED_REQUEST,
            subresource = true,
            paths = listOf("/1"),
        ),
        webExact(
            id = "hcaptcha-api",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "api.hcaptcha.com",
            category = "bot challenge (hCaptcha)",
            reason = "hCaptcha site-config and challenge XHR; blocking prevents human verification.",
            evidence = "`POST /checksiteconfig` [xhr] 200 and `POST /getcaptcha/:uuid` [xhr] 200; cookies `hmt_id`, `__cflb`.",
            status = EvidenceStatus.OBSERVED_REQUEST,
            subresource = true,
        ),
        webExact(
            id = "hcaptcha-frame-and-scripts",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "newassets.hcaptcha.com",
            category = "bot challenge (hCaptcha)",
            reason = "Hosts hCaptcha iframe (`/captcha/v1/<build>/static/hcaptcha.html`) and `/c/<hash>/hsw.js`.",
            evidence = "Observed iframe document 200 + script `/c/.../hsw.js` 200 across all rendered flows.",
            status = EvidenceStatus.OBSERVED_REQUEST,
            frame = true,
            subresource = true,
            paths = listOf("/captcha", "/c"),
        ),
        webExact(
            id = "hcaptcha-challenge-images",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "imgs3.hcaptcha.com",
            category = "bot challenge (hCaptcha)",
            reason = "Serves hCaptcha visual challenge tiles when a human challenge is presented.",
            evidence = "Run 48181840510 apple-signin-start: `GET https://imgs3.hcaptcha.com/tip/<hash>/<id>` [image] 200.",
            status = EvidenceStatus.OBSERVED_REQUEST,
            subresource = true,
            paths = listOf("/tip"),
        ),
        web(
            id = "hcaptcha-rotating-session-hosts",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = HostPattern.SingleLabelWildcard(
                suffix = "w.hcaptcha.com",
                labelRegex = Regex("^[0-9a-f]{10,16}$"),
                wildcardJustification = "hCaptcha creates per-session 11..12-hex hosts such as " +
                    "`b4d57b12283a.w.hcaptcha.com` and `3f023ee9bd5.w.hcaptcha.com` fetching `/logo.png` " +
                    "(dozens of distinct hex labels across runs 48181840510 & 48183202357). Restricted to " +
                    "ONE lowercase hex label (10..16 chars), subresource-only, never frame or document.",
            ),
            category = "bot challenge (hCaptcha session host)",
            reason = "Per-session hCaptcha asset/health fetches required while the widget is active.",
            evidence = "Observed `GET https://<10..16 hex>.w.hcaptcha.com/logo.png` [fetch] 200; CSP `*.hcaptcha.com`.",
            status = EvidenceStatus.OBSERVED_REQUEST,
            subresource = true,
        ),
        webExact(
            id = "hcaptcha-apex",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "hcaptcha.com",
            category = "bot challenge (hCaptcha)",
            reason = "Apex declared in claude.ai frame-src/connect-src; sets `__cf_bm`. Exact apex only.",
            evidence = "App CSP `frame-src hcaptcha.com *.hcaptcha.com`, `connect-src https://hcaptcha.com`.",
            status = EvidenceStatus.CSP_DECLARED,
            frame = true,
            subresource = true,
        ),
        webExact(
            id = "cloudflare-turnstile",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "challenges.cloudflare.com",
            category = "bot challenge (Cloudflare Turnstile / managed challenge)",
            reason = "Renders Cloudflare interstitial / Turnstile widget when claude.ai answers " +
                "`403 cf-mitigated: challenge`. Required so a human can pass verification.",
            evidence = "login / not-found / email-magic-link: `/turnstile/v0/.../api.js` 200, " +
                "iframe `/cdn-cgi/challenge-platform/h/b/turnstile/...` 200, `/cdn-cgi/challenge-platform/h/b/fo/...` xhr 200.",
            status = EvidenceStatus.OBSERVED_REQUEST,
            frame = true,
            subresource = true,
            paths = listOf("/turnstile", "/cdn-cgi/challenge-platform"),
        ),
        webExact(
            id = "cloudflare-challenge-brunhild-worker",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "brunhild.challenges.cloudflare.com",
            category = "bot challenge (Cloudflare managed challenge)",
            reason = "Cloudflare managed-challenge interstitial issues same-platform fetches to exact host " +
                "`brunhild.challenges.cloudflare.com` under `/cdn-cgi/challenge-platform`. Subresource only.",
            evidence = "Runs 48184540016 / 48185760204 / 48186640399: `brunhild.challenges.cloudflare.com` " +
                "`/cdn-cgi/challenge-platform/h/b/i/...` [fetch] on login / not-found / email-magic-link; " +
                "challenge CSP `connect-src https://brunhild.challenges.cloudflare.com`.",
            status = EvidenceStatus.OBSERVED_REQUEST,
            subresource = true,
            paths = listOf("/cdn-cgi/challenge-platform"),
        ),

        // --- Identity subresources (GSI FedCM on main page + Google sign-in popup assets) ---
        webExact(
            id = "google-fedcm-well-known",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "google.com",
            category = "auth / identity (FedCM)",
            reason = "Browser FedCM well-known lookup on exact google.com apex.",
            evidence = "`GET https://google.com/.well-known/web-identity` [other] 200 in rendered flows.",
            status = EvidenceStatus.OBSERVED_REQUEST,
            subresource = true,
            paths = listOf("/.well-known/web-identity"),
        ),
        webExact(
            id = "google-www-csp-and-favicons",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "www.google.com",
            category = "auth / identity & favicon",
            reason = "Declared in claude.ai frame/connect CSP and used for Google favicon/identity resources; " +
                "never a top-level document in primary or auth window.",
            evidence = "App CSP `frame-src www.google.com`, report-only `connect-src www.google.com`; " +
                "bundle `58414142e2ed1e86` `https://www.google.com/s2/favicons`.",
            status = EvidenceStatus.CSP_DECLARED,
            frame = true,
            subresource = true,
        ),
        webExact(
            id = "google-signin-boq-static",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "www.gstatic.com",
            category = "auth / identity static assets",
            reason = "Google Accounts sign-in UI JS/images inside the Google popup. Path-pinned to boq-identity; " +
                "subresource only (never iframed into claude.ai).",
            evidence = "Run 48185760204 google-signin-*: `/_/mss/boq-identity/_/js/k=boq-identity.AccountsSignInUi...` " +
                "[script] 200 and `/images/branding/googleg_gradient/svg/googleg_gradient_standard_24px.svg` [image] 200.",
            status = EvidenceStatus.OBSERVED_REQUEST,
            subresource = true,
            paths = listOf("/_/mss/boq-identity", "/images/branding/googleg_gradient"),
        ),
        webExact(
            id = "google-signin-ssl-gstatic",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "ssl.gstatic.com",
            category = "auth / identity static assets",
            reason = "Google sign-in page CSP allows static UI/worker assets from ssl.gstatic.com; subresource only.",
            evidence = "Google popup CSP `worker-src ... ssl.gstatic.com` (google-signin-chrome-ua / webview-ua).",
            status = EvidenceStatus.CSP_DECLARED,
            subresource = true,
        ),
        webExact(
            id = "google-account-avatar",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "lh3.googleusercontent.com",
            category = "auth / identity media",
            reason = "Google account avatar image inside sign-in UI. Exact host only (lh4..lh6 not observed).",
            evidence = "google-signin-*: `GET https://lh3.googleusercontent.com/<opaque>` [image] 200.",
            status = EvidenceStatus.OBSERVED_REQUEST,
            subresource = true,
        ),
        webExact(
            id = "google-signin-play-log",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "play.google.com",
            category = "auth / identity telemetry",
            reason = "Google sign-in popup emits `/log` pings; path-pinned, subresource only (non-fatal if blocked).",
            evidence = "google-signin-*: `https://play.google.com/log?authuser=...&format=...&hasfast=...` [fetch,ping] 200.",
            status = EvidenceStatus.OBSERVED_REQUEST,
            subresource = true,
            paths = listOf("/log"),
        ),
        webExact(
            id = "google-fonts-static",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "fonts.gstatic.com",
            category = "fonts / CDN",
            reason = "Google Sans woff2 inside Google sign-in popup; also permitted by claude.ai font-src. Never a frame.",
            evidence = "Run 48185760204 google-signin-*: `/s/googlesans/v62/...woff2` [font] 200 initiated by " +
                "`accounts.google.com/v3/signin/identifier`; app CSP `font-src https://fonts.gstatic.com`.",
            status = EvidenceStatus.OBSERVED_REQUEST,
            subresource = true,
        ),
        webExact(
            id = "apple-id-static-cdn",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "appleid.cdn-apple.com",
            category = "auth / identity static assets (Apple)",
            reason = "Sign in with Apple loads its JS, CSS, fonts and images from this exact CDN host under " +
                "`/appleauth/`; blocking it breaks the Apple sign-in shell. Subresource only.",
            evidence = "Run 48185760204 `apple-idp-public-shell` (`appleid.apple.com/auth/authorize` 200, " +
                "12 requests, 0 failed): `appleid.cdn-apple.com` [image, script, stylesheet] 200 " +
                "(`/appleauth/static/jsj/N715120053/common-header.js`); Apple CSP connect/font/img/script-src.",
            status = EvidenceStatus.OBSERVED_REQUEST,
            subresource = true,
            paths = listOf("/appleauth"),
        ),
        webExact(
            id = "apple-web-static-wss",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "www.apple.com",
            category = "auth / identity static assets (Apple)",
            reason = "Apple Account sign-in shell loads Apple web shared-services fonts, header/footer CSS/JS " +
                "from `www.apple.com/wss/*`. Subresource-only, pinned to `/wss`; broad `*.apple.com` denied.",
            evidence = "Run 48186640399 `apple-idp-public-shell`: `www.apple.com` [font, script, stylesheet] 200 " +
                "(`/wss/fonts?families=...`); Apple shell CSP `font-src` / `connect-src` / `img-src https://www.apple.com`.",
            status = EvidenceStatus.OBSERVED_REQUEST,
            subresource = true,
            paths = listOf("/wss"),
        ),

        // --- Payments (declared by claude.ai CSP; checkout flow itself is logged-in / unverified) ---
        webExact(
            id = "stripe-js-frame",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "js.stripe.com",
            category = "payments (Stripe)",
            reason = "Stripe.js script & Elements frame declared by claude.ai; needed if user opens billing.",
            evidence = "App enforced `frame-src ... js.stripe.com ...` on `/login` (logged-out billing unverified).",
            status = EvidenceStatus.CSP_DECLARED,
            frame = true,
            subresource = true,
        ),
        webExact(
            id = "stripe-m-network-frame",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "m.stripe.network",
            category = "payments (Stripe)",
            reason = "Stripe Elements fraud/risk frame declared by claude.ai frame-src.",
            evidence = "App enforced `frame-src ... m.stripe.network ...` on `/login`.",
            status = EvidenceStatus.CSP_DECLARED,
            frame = true,
            subresource = true,
        ),
        webExact(
            id = "stripe-r-frame",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "r.stripe.com",
            category = "payments (Stripe)",
            reason = "Stripe risk/beacon endpoint declared by claude.ai frame-src.",
            evidence = "App enforced `frame-src ... r.stripe.com ...` on `/login`.",
            status = EvidenceStatus.CSP_DECLARED,
            frame = true,
            subresource = true,
        ),
        webExact(
            id = "stripe-b-cdn-frame",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "b.stripecdn.com",
            category = "payments (Stripe)",
            reason = "Stripe CDN frame declared by claude.ai frame-src.",
            evidence = "App enforced `frame-src ... b.stripecdn.com ...` on `/login`.",
            status = EvidenceStatus.CSP_DECLARED,
            frame = true,
            subresource = true,
        ),
        webExact(
            id = "stripe-api-subresource",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "api.stripe.com",
            category = "payments (Stripe)",
            reason = "Stripe.js tokenization/payment-method XHR endpoint; exact host, subresource only.",
            evidence = "App report-only `connect-src https://*.stripe.com`; Stripe.js requires api.stripe.com for Elements.",
            status = EvidenceStatus.CSP_DECLARED,
            subresource = true,
        ),
        webExact(
            id = "google-pay-frame",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "pay.google.com",
            category = "payments (Google Pay)",
            reason = "Google Pay frame declared by claude.ai frame-src for wallet payment methods.",
            evidence = "App enforced `frame-src ... pay.google.com ...` on `/login`.",
            status = EvidenceStatus.CSP_DECLARED,
            frame = true,
            subresource = true,
        ),

        // --- Isolated artifact / connector content frames (separate origins by Anthropic design) ---
        webExact(
            id = "claudeusercontent-www-frame",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "www.claudeusercontent.com",
            category = "isolated artifact / user content frame",
            reason = "Isolated non-app origin for rendered artifacts/content; frame & its subresources only.",
            evidence = "App enforced `frame-src https://www.claudeusercontent.com` + report-only `connect-src`.",
            status = EvidenceStatus.CSP_DECLARED,
            frame = true,
            subresource = true,
        ),
        webExact(
            id = "claudeusercontent-gdrive-frame",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "gdrive.claudeusercontent.com",
            category = "connector content frame (Google Drive)",
            reason = "Isolated Google Drive preview/content frame declared by claude.ai.",
            evidence = "App enforced `frame-src https://gdrive.claudeusercontent.com`; bundle `58414142e2ed1e86`.",
            status = EvidenceStatus.CSP_DECLARED,
            frame = true,
            subresource = true,
        ),
        webExact(
            id = "claudeusercontent-repl-frame",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "repl.claudeusercontent.com",
            category = "isolated analysis / code frame",
            reason = "Isolated REPL/analysis artifact frame declared by claude.ai.",
            evidence = "App enforced `frame-src https://repl.claudeusercontent.com`; bundle `58414142e2ed1e86`.",
            status = EvidenceStatus.CSP_DECLARED,
            frame = true,
            subresource = true,
        ),
        webExact(
            id = "claudeusercontent-pages-frame",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "pages.claudeusercontent.com",
            category = "isolated published / artifact page frame",
            reason = "Isolated pages/artifact frame declared by claude.ai.",
            evidence = "App enforced `frame-src https://pages.claudeusercontent.com`.",
            status = EvidenceStatus.CSP_DECLARED,
            frame = true,
            subresource = true,
        ),
        webExact(
            id = "claudeusercontent-maps-frame",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "maps.claudeusercontent.com",
            category = "isolated maps artifact frame",
            reason = "Isolated maps artifact frame declared by claude.ai.",
            evidence = "App enforced `frame-src https://maps.claudeusercontent.com`; bundle `937be39f8c8af640`.",
            status = EvidenceStatus.CSP_DECLARED,
            frame = true,
            subresource = true,
        ),
        webExact(
            id = "claudeusercontent-support-frame",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "support.claudeusercontent.com",
            category = "support content frame",
            reason = "Isolated support content frame declared by claude.ai.",
            evidence = "App enforced `frame-src https://support.claudeusercontent.com`.",
            status = EvidenceStatus.CSP_DECLARED,
            frame = true,
            subresource = true,
        ),
        webExact(
            id = "claudeusercontent-captcha-frame",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "captcha.claudeusercontent.com",
            category = "isolated challenge frame",
            reason = "Isolated captcha frame declared by claude.ai.",
            evidence = "App enforced `frame-src https://captcha.claudeusercontent.com`.",
            status = EvidenceStatus.CSP_DECLARED,
            frame = true,
            subresource = true,
        ),
        webExact(
            id = "mcp-sandbox-frame",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "sandbox.claudemcpcontent.com",
            category = "connector / MCP Apps sandbox frame",
            reason = "Explicit sandbox origin for MCP Apps (`/mcp_apps`) isolated from claude.ai cookies.",
            evidence = "App enforced `frame-src https://sandbox.claudemcpcontent.com`; bundle `58414142e2ed1e86` `/mcp_apps`.",
            status = EvidenceStatus.CSP_DECLARED,
            frame = true,
            subresource = true,
        ),
        web(
            id = "mcp-apps-single-label-frames",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = HostPattern.SingleLabelWildcard(
                suffix = "claudemcpcontent.com",
                labelRegex = Regex("^[a-z0-9](?:[a-z0-9-]{0,38}[a-z0-9])?$"),
                wildcardJustification = "Enforced `frame-src: *.claudemcpcontent.com` and Permissions-Policy " +
                    "`camera/microphone/geolocation/clipboard-write=(self \"https://*.claudemcpcontent.com\")` " +
                    "isolate per-MCP-App sandboxes on single-label subdomains. Frame + subresource ONLY: " +
                    "never primary document, never auth window, never multi-label.",
            ),
            category = "connector / MCP Apps sandbox frame",
            reason = "Per-app isolated MCP UI frames declared by claude.ai CSP; logged-in rendering unverified.",
            evidence = "Enforced `frame-src ... *.claudemcpcontent.com ...` + `Permissions-Policy` on `/login`.",
            status = EvidenceStatus.CSP_DECLARED,
            frame = true,
            subresource = true,
        ),

        // --- Optional product services declared in CSP: support widget, places, RUM fallback, nonprofit ---
        // Each is exact-host and subresource-only (or explicit support frame). Blocking any of these
        // degrades only its named feature, never core sign-in/chat; logged-in behavior is unverified.
        webExact(
            id = "intercom-js-cdn",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "js.intercomcdn.com",
            category = "support widget (Intercom)",
            reason = "Support messenger static assets declared in claude.ai CSP.",
            evidence = "App CSP `font-src` / `media-src https://js.intercomcdn.com`.",
            status = EvidenceStatus.CSP_DECLARED,
            subresource = true,
        ),
        webExact(
            id = "intercom-fonts-cdn",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "fonts.intercomcdn.com",
            category = "support widget (Intercom)",
            reason = "Support messenger webfonts declared in claude.ai font-src.",
            evidence = "App CSP `font-src https://fonts.intercomcdn.com`.",
            status = EvidenceStatus.CSP_DECLARED,
            subresource = true,
        ),
        webExact(
            id = "intercom-widget-frame",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "widget.intercom.io",
            category = "support widget (Intercom)",
            reason = "Intercom messenger widget frame/script literal shipped in claude.ai support chunks.",
            evidence = "Bundles `5dd04444...` / `ae82569625209a9c`: `https://widget.intercom.io/widget/`.",
            status = EvidenceStatus.BUNDLE_LITERAL,
            frame = true,
            subresource = true,
            paths = listOf("/widget"),
        ),
        webExact(
            id = "intercom-sheets-frame",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "intercom-sheets.com",
            category = "support widget (Intercom)",
            reason = "Support articles/sheets frame declared in claude.ai frame-src.",
            evidence = "App enforced `frame-src https://intercom-sheets.com`.",
            status = EvidenceStatus.CSP_DECLARED,
            frame = true,
            subresource = true,
        ),
        webExact(
            id = "intercom-reporting-frame",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "www.intercom-reporting.com",
            category = "support widget (Intercom)",
            reason = "Support reporting frame declared in claude.ai frame-src.",
            evidence = "App enforced `frame-src https://www.intercom-reporting.com`.",
            status = EvidenceStatus.CSP_DECLARED,
            frame = true,
            subresource = true,
        ),
        webExact(
            id = "datadog-rum-fallback-intake",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "browser-intake-us5-datadoghq.com",
            category = "telemetry / RUM",
            reason = "Direct Datadog US5 intake fallback; primary transport is same-origin `/api/v2/rum`. " +
                "Exact host only — multi-level `*.datadoghq.com` wildcards are intentionally NOT granted.",
            evidence = "Run 48185760204: `https://browser-intake-us5-datadoghq.com/api/v2/rum?...` [ping] observed; " +
                "report-only `connect-src https://browser-intake-us5-datadoghq.com`; bundle `148a9467...`.",
            status = EvidenceStatus.OBSERVED_REQUEST,
            subresource = true,
        ),
        webExact(
            id = "google-maps-places-api",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "maps.googleapis.com",
            category = "integrations / location API",
            reason = "Google Maps JS/data endpoint declared in claude.ai connect-src (maps artifacts).",
            evidence = "Report-only `connect-src https://maps.googleapis.com`; bundle `148a9467...`.",
            status = EvidenceStatus.CSP_DECLARED,
            subresource = true,
        ),
        webExact(
            id = "google-places-api",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "places.googleapis.com",
            category = "integrations / location API",
            reason = "Places lookup endpoint declared in claude.ai connect-src; subresource only.",
            evidence = "Report-only `connect-src https://places.googleapis.com`; bundle `148a9467...`.",
            status = EvidenceStatus.CSP_DECLARED,
            subresource = true,
        ),
        webExact(
            id = "goodstack-nonprofit-verification",
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = "api.goodstack.io",
            category = "integrations / nonprofit discount verification",
            reason = "Production nonprofit verification API declared in connect-src (sandbox host excluded).",
            evidence = "Report-only `connect-src https://api.goodstack.io` on `/login` (sandbox-api excluded).",
            status = EvidenceStatus.CSP_DECLARED,
            subresource = true,
        ),
        // Exact CSP-declared Intercom regional API / upload / download / realtime endpoints (run
        // 48185760204 report-only connect-src & media-src). Subresource-only; blocking any of these
        // disables embedded support chat only (support.claude.com handoff remains available).
        // Wildcards `*.intercom-messenger.com` and `*.intercom-chat.com` are deliberately NOT granted.
    ) + listOf(
        "api.intercom.io" to "Support messenger REST API",
        "api.eu.intercom.io" to "Support messenger EU REST API",
        "api.au.intercom.io" to "Support messenger AU REST API",
        "api-iam.intercom.io" to "Support messenger identity/session API (also form-action)",
        "api-iam.eu.intercom.io" to "Support messenger EU identity/session API (also form-action)",
        "api-iam.au.intercom.io" to "Support messenger AU identity/session API (also form-action)",
        "api-ping.intercom.io" to "Support messenger presence ping",
        "messenger-apps.intercom.io" to "Support messenger embedded app form target (enforced form-action)",
        "messenger-apps.eu.intercom.io" to "Support messenger EU embedded app form target (enforced form-action)",
        "messenger-apps.au.intercom.io" to "Support messenger AU embedded app form target (enforced form-action)",
        "via.intercom.io" to "Support messenger bootstrap endpoint",
        "nexus-websocket-a.intercom.io" to "Support messenger realtime wss/https channel A",
        "nexus-websocket-b.intercom.io" to "Support messenger realtime wss/https channel B",
        "nexus-europe-websocket.intercom.io" to "Support messenger EU realtime wss/https channel",
        "nexus-australia-websocket.intercom.io" to "Support messenger AU realtime wss/https channel",
        "uploads.intercomcdn.com" to "Support attachment upload/download CDN",
        "uploads.intercomcdn.eu" to "Support EU attachment upload CDN",
        "uploads.au.intercomcdn.com" to "Support AU attachment upload CDN",
        "uploads.eu.intercomcdn.com" to "Support EU attachment upload CDN (alternate)",
        "uploads.intercomusercontent.com" to "Support user-content upload host",
        "downloads.intercomcdn.com" to "Support media download CDN (media-src)",
        "downloads.intercomcdn.eu" to "Support EU media download CDN (media-src)",
        "downloads.au.intercomcdn.com" to "Support AU media download CDN (media-src)",
    ).map { (host, purpose) ->
        webExact(
            id = "intercom-" + host.replace('.', '-'),
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = host,
            category = "support widget (Intercom, CSP-declared)",
            reason = "$purpose. Exact host from claude.ai CSP; non-core support feature, never a primary/auth page.",
            evidence = "Run 48185760204 report-only `connect-src` / enforced `form-action` or `media-src` on `/login`.",
            status = EvidenceStatus.CSP_DECLARED,
            subresource = true,
        )
    } + listOf(
        "fcmregistrations.googleapis.com" to "Web-push FCM registration endpoint (web notifications unverified)",
        "firebaseinstallations.googleapis.com" to "Firebase installation endpoint backing web push",
        "translate-pa.googleapis.com" to "Private/audited Google Translate element endpoint",
        "translate.googleapis.com" to "Google Translate API endpoint",
    ).map { (host, purpose) ->
        webExact(
            id = "google-api-" + host.replace('.', '-'),
            bucket = Bucket.SUBRESOURCES_AND_FRAMES,
            host = host,
            category = "integrations / browser services (CSP-declared)",
            reason = "$purpose. Subresource-only; non-fatal to sign-in/chat if blocked.",
            evidence = "Run 48185760204 report-only `connect-src https://$host` on `/login`.",
            status = EvidenceStatus.CSP_DECLARED,
            subresource = true,
        )
    }

    // ---------------------------------------------------------------------------------------------
    // 4. EXTERNAL HANDOFF — opened in a Custom Tab / system browser ONLY on a user gesture (F-11).
    //    Grants ZERO WebView surfaces; never proxied through EgressProxy.
    // ---------------------------------------------------------------------------------------------
    val externalHandoff: List<AllowRule> = listOf(
        handoff(
            id = "handoff-claude-marketing",
            host = "claude.com",
            category = "first-party marketing / product pages",
            reason = "Marketing/product/pricing/download links (`/product/overview`, `/product/claude-code`) " +
                "observed on logged-out page; kept out of authenticated WebView.",
            evidence = "Observed outbound links on landing / login DOM across rendered flows.",
            status = EvidenceStatus.OBSERVED_REQUEST,
        ),
        handoff(
            id = "handoff-www-claude-marketing",
            host = "www.claude.com",
            category = "first-party marketing / Chrome extension",
            reason = "`www.claude.com` product/Chrome links shipped in claude.ai bundles.",
            evidence = "Bundle `8af49628ae33f514` `https://www.claude.com/chrome`; domain literal across bundles.",
            status = EvidenceStatus.BUNDLE_LITERAL,
        ),
        handoff(
            id = "handoff-claude-platform-docs",
            host = "platform.claude.com",
            category = "first-party developer docs",
            reason = "Observed `/docs` link on logged-out page.",
            evidence = "Observed outbound link `https://platform.claude.com/docs` and `/` across flows.",
            status = EvidenceStatus.OBSERVED_REQUEST,
        ),
        handoff(
            id = "handoff-claude-code-docs",
            host = "code.claude.com",
            category = "first-party Claude Code docs",
            reason = "Claude Code documentation links shipped in product/marketing chunks.",
            evidence = "Bundle `c46b01ad...` `https://code.claude.com/docs`.",
            status = EvidenceStatus.BUNDLE_LITERAL,
            paths = listOf("/docs"),
        ),
        handoff(
            id = "handoff-claude-academy",
            host = "academy.claude.com",
            category = "first-party learning",
            reason = "Observed Academy link on logged-out page.",
            evidence = "Observed outbound link `https://academy.claude.com/` across flows.",
            status = EvidenceStatus.OBSERVED_REQUEST,
        ),
        handoff(
            id = "handoff-claude-dev",
            host = "claude.dev",
            category = "first-party Claude Code",
            reason = "Observed `https://claude.dev/` link on logged-out page.",
            evidence = "Observed outbound link `https://claude.dev/` across flows.",
            status = EvidenceStatus.OBSERVED_REQUEST,
        ),
        handoff(
            id = "handoff-claude-support",
            host = "support.claude.com",
            category = "first-party support",
            reason = "Help Center articles and support form-action target; opens externally on user action.",
            evidence = "App CSP `form-action https://support.claude.com`; bundles `2bdbded1...` `/en/articles/...`.",
            status = EvidenceStatus.CSP_DECLARED,
        ),
        handoff(
            id = "handoff-anthropic-support",
            host = "support.anthropic.com",
            category = "first-party support (legacy)",
            reason = "Observed usage-limit help article link on logged-out page.",
            evidence = "Observed outbound link `/en/articles/9797557-usage-limit-best-practices` across flows.",
            status = EvidenceStatus.OBSERVED_REQUEST,
        ),
        handoff(
            id = "handoff-www-anthropic-legal",
            host = "www.anthropic.com",
            category = "first-party legal / privacy / security",
            reason = "Privacy, terms, legal archive and security.txt redirect target.",
            evidence = "Observed outbound links `/legal/archive/:id`, `/claude/mythos`; probe `/security.txt` -> 302 " +
                "`https://www.anthropic.com/.well-known/security.txt`; bundles `/legal/cookies`, `/privacy`.",
            status = EvidenceStatus.OBSERVED_REQUEST,
        ),
        handoff(
            id = "handoff-anthropic-apex",
            host = "anthropic.com",
            category = "first-party corporate",
            reason = "Corporate/careers links shipped in claude.ai bundles.",
            evidence = "Bundles `2bdbded1...` / `7188ef17...` `https://anthropic.com/`, `/careers`.",
            status = EvidenceStatus.BUNDLE_LITERAL,
        ),
        handoff(
            id = "handoff-claude-status",
            host = "status.claude.com",
            category = "first-party service status",
            reason = "Service-status link shipped in sign-in and shared bundles.",
            evidence = "Bundles `35e4be2d27f0f417` / `7773803d2bd3b8eb` `https://status.claude.com/`.",
            status = EvidenceStatus.BUNDLE_LITERAL,
        ),
        handoff(
            id = "handoff-anthropic-status",
            host = "status.anthropic.com",
            category = "first-party service status",
            reason = "Observed outbound status link in webview-UA flow.",
            evidence = "Observed outbound link `https://status.anthropic.com/` (google-signin-webview-ua).",
            status = EvidenceStatus.OBSERVED_REQUEST,
        ),
        handoff(
            id = "handoff-anthropic-trust",
            host = "trust.anthropic.com",
            category = "first-party trust center",
            reason = "Observed outbound Trust Center link on logged-out page.",
            evidence = "Observed outbound link `https://trust.anthropic.com/` (google-signin-webview-ua).",
            status = EvidenceStatus.OBSERVED_REQUEST,
        ),
        handoff(
            id = "handoff-cloudflare-challenge-info",
            host = "www.cloudflare.com",
            category = "bot challenge info",
            reason = "`Cloudflare` and `Privacy` links on Cloudflare managed-challenge interstitial.",
            evidence = "Observed outbound links `https://www.cloudflare.com/?utm_...` and `/privacypolicy/` on challenge pages.",
            status = EvidenceStatus.OBSERVED_REQUEST,
        ),
        handoff(
            id = "handoff-google-account-help",
            host = "support.google.com",
            category = "identity provider help",
            reason = "Google sign-in help links inside Google popup (`/accounts?...`).",
            evidence = "Observed outbound link `https://support.google.com/accounts?hl=...` in google-signin-* flows.",
            status = EvidenceStatus.OBSERVED_REQUEST,
            paths = listOf("/accounts"),
        ),
        handoff(
            id = "handoff-intercom-help",
            host = "intercom.help",
            category = "support help articles",
            reason = "Support article form-action target declared by claude.ai CSP.",
            evidence = "App enforced `form-action https://intercom.help`.",
            status = EvidenceStatus.CSP_DECLARED,
        ),
        handoff(
            id = "handoff-youtube-videos",
            host = "www.youtube.com",
            category = "media / product videos",
            reason = "Product/help video links (declared in claude.ai frame-src) open externally on user tap; " +
                "not embedded as an unrestricted frame host.",
            evidence = "App enforced `frame-src https://www.youtube.com` (no logged-out embed observed).",
            status = EvidenceStatus.CSP_DECLARED,
            paths = listOf("/watch", "/shorts", "/embed"),
        ),
        handoff(
            id = "handoff-play-store-official-app",
            host = "play.google.com",
            category = "official app download",
            reason = "`Get the app` / `Download` links to the official Claude listing; user-gesture Custom Tab " +
                "with package=com.anthropic.claude checked at launch time by ExternalHandoffLauncher.",
            evidence = "Bundle `915c69e4...` `https://play.google.com/store/apps/details?id=com.anthropic.claude`; " +
                "logged-out page has `Download` / `Get the app` CTA.",
            status = EvidenceStatus.BUNDLE_LITERAL,
            paths = listOf("/store/apps/details"),
        ),
        handoff(
            id = "handoff-helpline-wellbeing",
            host = "claude.findahelpline.com",
            category = "wellbeing / crisis resources",
            reason = "Wellbeing helpline link shipped in claude.ai safety/support bundle.",
            evidence = "Bundle `5678bfd2...` `https://claude.findahelpline.com/i/claude`.",
            status = EvidenceStatus.BUNDLE_LITERAL,
            paths = listOf("/i/claude"),
        ),
    )

    val rules: List<AllowRule> = inAppNavigation + authAndPopup + subresourcesAndFrames + externalHandoff

    val policy: UrlPolicy by lazy { UrlPolicy(rules) }
}
