package app.claudewebview.locked.policy;

import static app.claudewebview.locked.policy.UrlPolicy.TrafficClass.DOCUMENT;
import static app.claudewebview.locked.policy.UrlPolicy.TrafficClass.SUBDOCUMENT;
import static app.claudewebview.locked.policy.UrlPolicy.TrafficClass.SUBRESOURCE;

import java.util.ArrayList;
import java.util.List;

/**
 * The table of URL cases the policy is verified against.
 *
 * <p>Kept in one place so the table can be read as documentation of the intended behaviour: every row
 * is an assertion that the wrapper either allows exactly this URL or refuses it for exactly this
 * reason. Rows are added for every bypass technique that was considered (scheme smuggling, userinfo,
 * look-alike domains, parser differentials, IP literals, ports, ...).</p>
 */
public final class PolicyCases {

    /** One expected outcome. */
    public static final class Case {
        public final String name;
        public final String url;
        public final UrlPolicy.TrafficClass trafficClass;
        public final boolean allowed;
        public final BlockReason reason;

        Case(String name, String url, UrlPolicy.TrafficClass trafficClass, boolean allowed, BlockReason reason) {
            this.name = name;
            this.url = url;
            this.trafficClass = trafficClass;
            this.allowed = allowed;
            this.reason = reason;
        }

        @Override
        public String toString() {
            return name;
        }
    }

    private PolicyCases() {
        // no instances
    }

    /** Every case, with the default (shipping) policy: first-party hosts only. */
    public static List<Case> all() {
        List<Case> cases = new ArrayList<Case>();

        // ---------------------------------------------------------------------------------------
        // 1. What must keep working
        // ---------------------------------------------------------------------------------------
        both(cases, "start page", "https://claude.ai/", true, null);
        both(cases, "start page without trailing slash", "https://claude.ai", true, null);
        both(cases, "deep link inside the site", "https://claude.ai/leaderboard/chat/text", true, null);
        both(cases, "query string", "https://claude.ai/history/search?q=hello%20world", true, null);
        both(cases, "query with a raw space (Chromium encodes it)", "https://claude.ai/?q=a b", true, null);
        both(cases, "fragment is client side", "https://claude.ai/#/chat/42", true, null);
        both(cases, "fragment containing another URL is harmless", "https://claude.ai/#https://evil.example/",
                true, null);
        both(cases, "explicit default HTTPS port", "https://claude.ai:443/chat", true, null);
        both(cases, "upper case scheme and host", "HTTPS://CLAUDE.AI/Chat", true, null);
        both(cases, "www host", "https://www.claude.ai/leaderboard", true, null);
        both(cases, "docs host", "https://docs.anthropic.com/en/claude-code/overview", true, null);
        both(cases, "help host", "https://support.anthropic.com/hc/en-us", true, null);
        both(cases, "status host", "https://status.anthropic.com/", true, null);
        both(cases, "trust host", "https://trust.anthropic.com/", true, null);
        both(cases, "corporate host", "https://anthropic.com/news", true, null);
        both(cases, "corporate www host", "https://www.anthropic.com/", true, null);
        sub(cases, "docs host asset", "https://docs.anthropic.com/favicon.ico", true, null);
        both(cases, "non-ASCII characters in the path only", "https://claude.ai/caf\u00e9", true, null);
        both(cases, "percent-encoded path", "https://claude.ai/chat/%E6%97%A5%E6%9C%AC", true, null);
        both(cases, "dot-segments in the path cannot change the host", "https://claude.ai/../evil.example",
                true, null);
        both(cases, "leading and trailing whitespace around the URL",
                "  https://claude.ai/chat  ", true, null);
        both(cases, "tab inside the scheme (Chromium removes it too)", "ht\ttps://claude.ai/", true, null);
        both(cases, "newline inside the URL (Chromium removes it too)", "https://claude.ai\n/chat", true, null);

        // `about:blank` / `about:srcdoc` are inert browser-generated documents.
        doc(cases, "about:blank as a document", "about:blank", true, null);
        sub(cases, "about:srcdoc as a frame", "about:srcdoc", true, null);
        doc(cases, "about:srcdoc may not become the page", "about:srcdoc", false,
                BlockReason.UNSUPPORTED_SCHEME);
        doc(cases, "about:config style internal page", "about:config", false,
                BlockReason.UNSUPPORTED_SCHEME);
        sub(cases, "inline data: image", "data:image/png;base64,iVBORw0KGgo=", true, null);
        sub(cases, "inline data: iframe document", "data:text/html,<b>hi</b>", true, null);
        sub(cases, "blob belonging to the site itself", "blob:https://claude.ai/1a2b3c4d", true, null);
        sub(cases, "blob belonging to the site itself, upper-case origin", "blob:HTTPS://CLAUDE.AI/1a2b3c4d",
                true, null);
        sub(cases, "blob belonging to the site itself, explicit default port",
                "blob:https://claude.ai:443/1a2b3c4d", true, null);
        sub(cases, "blob belonging to the docs host", "blob:https://docs.anthropic.com/1a2b3c4d", true, null);

        // ---------------------------------------------------------------------------------------
        // 2. Inert schemes are not documents: they may never become the visible page
        // ---------------------------------------------------------------------------------------
        doc(cases, "data: as a document", "data:text/html,<script>alert(1)</script>", false,
                BlockReason.UNSUPPORTED_SCHEME);
        doc(cases, "blob: as a document", "blob:https://claude.ai/1a2b3c4d", false,
                BlockReason.UNSUPPORTED_SCHEME);
        sub(cases, "blob of a foreign origin", "blob:https://evil.example/1a2b3c4d", false,
                BlockReason.HOST_NOT_ALLOWED);
        sub(cases, "blob of the wrong sub-domain", "blob:https://mail.claude.ai/1a2b3c4d", false,
                BlockReason.HOST_NOT_ALLOWED);
        sub(cases, "blob with an opaque origin", "blob:null/1a2b3c4d", false,
                BlockReason.UNSUPPORTED_SCHEME);
        sub(cases, "blob with an http origin", "blob:http://claude.ai/1a2b3c4d", false,
                BlockReason.SCHEME_NOT_HTTPS);
        sub(cases, "blob whose 'origin' smuggles userinfo", "blob:https://claude.ai@evil.example/1a2b3c4d",
                false, BlockReason.USERINFO_PRESENT);
        sub(cases, "blob whose 'origin' has a non-default port", "blob:https://claude.ai:8443/1a2b3c4d",
                false, BlockReason.PORT_NOT_ALLOWED);
        sub(cases, "blob of a trailing-dot origin", "blob:https://claude.ai./1a2b3c4d", false,
                BlockReason.INVALID_HOST);
        frame(cases, "blob: as a frame", "blob:https://claude.ai/1a2b3c4d", false,
                BlockReason.UNSUPPORTED_SCHEME);

        // ---------------------------------------------------------------------------------------
        // 3. Schemes that could leave the app or reach another app
        // ---------------------------------------------------------------------------------------
        both(cases, "javascript: URL", "javascript:alert(document.cookie)", false,
                BlockReason.UNSUPPORTED_SCHEME);
        both(cases, "javascript: URL split by a newline", "java\nscript:alert(1)", false,
                BlockReason.UNSUPPORTED_SCHEME);
        both(cases, "javascript: with mixed case", "JaVaScRiPt:alert(1)", false,
                BlockReason.UNSUPPORTED_SCHEME);
        both(cases, "javascript: with a leading space", "  javascript:alert(1)", false,
                BlockReason.UNSUPPORTED_SCHEME);
        both(cases, "intent: URL (would launch another app)", "intent://scan/#Intent;scheme=zxing;end", false,
                BlockReason.UNSUPPORTED_SCHEME);
        both(cases, "play store scheme", "market://details?id=com.example", false,
                BlockReason.UNSUPPORTED_SCHEME);
        both(cases, "mailto:", "mailto:someone@claude.ai", false, BlockReason.UNSUPPORTED_SCHEME);
        both(cases, "tel:", "tel:+15551234567", false, BlockReason.UNSUPPORTED_SCHEME);
        both(cases, "sms:", "sms:+15551234567", false, BlockReason.UNSUPPORTED_SCHEME);
        both(cases, "third-party app deep link", "whatsapp://send?text=hi", false,
                BlockReason.UNSUPPORTED_SCHEME);
        both(cases, "custom scheme", "myapp://open?url=https://claude.ai", false,
                BlockReason.UNSUPPORTED_SCHEME);
        both(cases, "file: URL", "file:///etc/hosts", false, BlockReason.UNSUPPORTED_SCHEME);
        both(cases, "file: URL to app assets", "file:///android_asset/index.html", false,
                BlockReason.UNSUPPORTED_SCHEME);
        both(cases, "content: URL", "content://com.android.providers.media.documents/document/1", false,
                BlockReason.UNSUPPORTED_SCHEME);
        both(cases, "chrome: URL", "chrome://settings", false, BlockReason.UNSUPPORTED_SCHEME);
        both(cases, "view-source: URL", "view-source:https://claude.ai/", false,
                BlockReason.UNSUPPORTED_SCHEME);
        both(cases, "filesystem: URL", "filesystem:https://claude.ai/temporary/x", false,
                BlockReason.UNSUPPORTED_SCHEME);
        both(cases, "cleartext http on the allowed host", "http://claude.ai/", false,
                BlockReason.SCHEME_NOT_HTTPS);
        both(cases, "cleartext http on a third party", "http://evil.example/", false,
                BlockReason.SCHEME_NOT_HTTPS);
        both(cases, "protocol-relative URL", "//claude.ai/", false, BlockReason.MISSING_SCHEME);
        both(cases, "bare host without a scheme", "claude.ai", false, BlockReason.MISSING_SCHEME);
        both(cases, "scheme starting with a digit", "1http://claude.ai/", false,
                BlockReason.INVALID_SCHEME);
        both(cases, "no authority after https:", "https:claude.ai", false,
                BlockReason.MALFORMED_AUTHORITY);
        both(cases, "https: with nothing else", "https:", false, BlockReason.MALFORMED_AUTHORITY);
        both(cases, "empty authority", "https:///", false, BlockReason.EMPTY_HOST);
        both(cases, "collapsed slashes (Chromium would collapse them)", "https:////claude.ai/", false,
                BlockReason.EMPTY_HOST);
        both(cases, "userinfo hiding the real host", "https://claude.ai@evil.example/", false,
                BlockReason.USERINFO_PRESENT);
        both(cases, "userinfo with credentials", "https://user:pass@claude.ai/", false,
                BlockReason.USERINFO_PRESENT);
        both(cases, "empty userinfo", "https://@claude.ai/", false, BlockReason.USERINFO_PRESENT);
        both(cases, "IPv6 literal", "https://[::1]/", false, BlockReason.IP_LITERAL_HOST);
        both(cases, "IPv6 literal with port", "https://[2001:db8::1]:443/", false,
                BlockReason.IP_LITERAL_HOST);
        both(cases, "non-default port", "https://claude.ai:8443/", false,
                BlockReason.PORT_NOT_ALLOWED);
        both(cases, "port 80", "https://claude.ai:80/", false, BlockReason.PORT_NOT_ALLOWED);
        both(cases, "empty port", "https://claude.ai:/", false, BlockReason.PORT_NOT_ALLOWED);
        both(cases, "double port", "https://claude.ai:443:443/", false, BlockReason.INVALID_HOST);

        // ---------------------------------------------------------------------------------------
        // 4. Hosts that are not on the navigation allow-list (refused as DOCUMENT & SUBDOCUMENT,
        //    allowed as SUBRESOURCE for backend/API connectivity)
        // ---------------------------------------------------------------------------------------
        navBlockedSubAllowed(cases, "plain third party", "https://evil.example/",
                BlockReason.HOST_NOT_ALLOWED);
        navBlockedSubAllowed(cases, "third party with default port", "https://evil.example:443/",
                BlockReason.HOST_NOT_ALLOWED);
        both(cases, "third party in the path of an allowed host", "https://claude.ai/evil.example", true, null);
        navBlockedSubAllowed(cases, "hyphen look-alike", "https://claude-ai.com/",
                BlockReason.HOST_NOT_ALLOWED);
        navBlockedSubAllowed(cases, "no-dot look-alike", "https://claudeai.com/",
                BlockReason.HOST_NOT_ALLOWED);
        navBlockedSubAllowed(cases, "plural look-alike", "https://claudes.ai/",
                BlockReason.HOST_NOT_ALLOWED);
        navBlockedSubAllowed(cases, "sub-domain look-alike", "https://claude.ai.evil.example/",
                BlockReason.HOST_NOT_ALLOWED);
        navBlockedSubAllowed(cases, "allowed host as a sub-domain of a third party",
                "https://claude.ai.evil.example/x", BlockReason.HOST_NOT_ALLOWED);
        navBlockedSubAllowed(cases, "unlisted sub-domain", "https://sub.claude.ai/",
                BlockReason.HOST_NOT_ALLOWED);
        navBlockedSubAllowed(cases, "mail infrastructure sub-domain", "https://mail.claude.ai/",
                BlockReason.HOST_NOT_ALLOWED);
        navBlockedSubAllowed(cases, "cPanel sub-domain", "https://cpanel.claude.ai/",
                BlockReason.HOST_NOT_ALLOWED);
        navBlockedSubAllowed(cases, "SSO sub-domain (needs an explicit decision)", "https://okta.claude.ai/",
                BlockReason.HOST_NOT_ALLOWED);
        navBlockedSubAllowed(cases, "non-production preview host", "https://api.preview.claude.ai/",
                BlockReason.HOST_NOT_ALLOWED);
        navBlockedSubAllowed(cases, "non-production portal host", "https://portal.api.preview.claude.ai/",
                BlockReason.HOST_NOT_ALLOWED);
        navBlockedSubAllowed(cases, "e-mail security host", "https://mta-sts.claude.ai/",
                BlockReason.HOST_NOT_ALLOWED);
        // A trailing dot names the same DNS zone but a *different browser origin* (no shared cookies or
        // storage, CORS mismatch against the real site). It is never produced by the site and is refused
        // instead of being folded into the canonical host, so this validator and Chromium agree on what
        // the host is.
        both(cases, "single trailing dot (fully qualified name)", "https://claude.ai./chat", false,
                BlockReason.INVALID_HOST);
        both(cases, "trailing dot with default port", "https://claude.ai.:443/", false,
                BlockReason.INVALID_HOST);
        both(cases, "trailing dot on a sign-in host", "https://accounts.google.com./signin", false,
                BlockReason.INVALID_HOST);
        both(cases, "two trailing dots", "https://claude.ai../", false, BlockReason.INVALID_HOST);
        navBlockedSubAllowed(cases, "punycode look-alike", "https://xn--rena-4qa.ai/",
                BlockReason.HOST_NOT_ALLOWED);
        navBlockedSubAllowed(cases, "punycode of the real host", "https://xn--claude-2d0b.ai/",
                BlockReason.HOST_NOT_ALLOWED);
        both(cases, "Cyrillic look-alike 'a'", "https://\u0430rena.ai/", false, BlockReason.NON_ASCII_HOST);
        both(cases, "ideographic full stop", "https://claude\u3002ai/", false, BlockReason.NON_ASCII_HOST);
        both(cases, "zero-width joiner in the host", "https://aren\u200da.ai/", false,
                BlockReason.NON_ASCII_HOST);
        both(cases, "percent-encoded dot in the host", "https://claude.ai%2e/", false,
                BlockReason.INVALID_HOST);
        both(cases, "percent-encoded NUL in the host", "https://claude.ai%00/", false,
                BlockReason.INVALID_HOST);
        both(cases, "underscore in the host", "https://claude_ai.example/", false,
                BlockReason.INVALID_HOST);
        both(cases, "IPv4 literal", "https://127.0.0.1/", false, BlockReason.INVALID_HOST);
        both(cases, "decimal IP literal", "https://2130706433/", false, BlockReason.INVALID_HOST);
        both(cases, "hex IP literal", "https://0x7f.0.0.1/", false, BlockReason.INVALID_HOST);
        both(cases, "single label host", "https://claude/", false, BlockReason.INVALID_HOST);
        both(cases, "empty label", "https://claude..ai/", false, BlockReason.INVALID_HOST);
        both(cases, "leading dot", "https://.claude.ai/", false, BlockReason.INVALID_HOST);
        both(cases, "leading hyphen", "https://-claude.ai/", false, BlockReason.INVALID_HOST);
        both(cases, "trailing hyphen", "https://claude.ai-/", false, BlockReason.INVALID_HOST);
        both(cases, "numeric top level domain", "https://claude.123/", false, BlockReason.INVALID_HOST);
        both(cases, "backslash before an at-sign", "https://evil.example\\@claude.ai/", false,
                BlockReason.BACKSLASH_AMBIGUITY);
        both(cases, "backslash in the host", "https://claude.ai\\evil.example/", false,
                BlockReason.BACKSLASH_AMBIGUITY);
        both(cases, "backslash after the scheme", "https:\\\\evil.example/", false,
                BlockReason.BACKSLASH_AMBIGUITY);
        navBlockedSubAllowed(cases, "tab-separated look-alike host", "https://claude.ai\tevil.example/",
                BlockReason.HOST_NOT_ALLOWED);
        both(cases, "NUL in the path", "https://claude.ai/\u0000evil", false, BlockReason.CONTROL_CHARACTER);
        both(cases, "carriage return is removed, exactly like Chromium does", "https://claude.ai\r/chat",
                true, null);
        both(cases, "control character in the path", "https://claude.ai/\u0001evil", false,
                BlockReason.CONTROL_CHARACTER);
        both(cases, "control character in the host", "https://claude\u0001.ai/", false,
                BlockReason.CONTROL_CHARACTER);
        both(cases, "DEL in the URL", "https://claude.ai/\u007f", false,
                BlockReason.CONTROL_CHARACTER);
        both(cases, "colon in the middle of the authority", "https://claude.ai:443@evil.example/", false,
                BlockReason.USERINFO_PRESENT);

        // ---------------------------------------------------------------------------------------
        // 5. Degenerate input must never be "allowed"
        // ---------------------------------------------------------------------------------------
        both(cases, "null URL", null, false, BlockReason.NULL_URL);
        both(cases, "empty URL", "", false, BlockReason.EMPTY_URL);
        both(cases, "whitespace only URL", "   ", false, BlockReason.EMPTY_URL);
        both(cases, "padded empty URL", "\t\n", false, BlockReason.EMPTY_URL);
        both(cases, "colon only", ":", false, BlockReason.MISSING_SCHEME);
        both(cases, "scheme with no host", "https://?x", false, BlockReason.EMPTY_HOST);

        return cases;
    }

    /**
     * The Google sign-in hand-off and the CAPTCHA widgets, which this build enables (see
     * {@link ClaudeAllowlist#ENABLE_GOOGLE_SIGN_IN} and {@link ClaudeAllowlist#ENABLE_CAPTCHA_WIDGETS}).
     *
     * <p>These rows assert both halves of the trade-off: the URLs the real flow needs are allowed, and
     * everything next to them stays refused - Google's other products, look-alike hosts, the asset hosts
     * as pages, and any path outside a pinned widget path.</p>
     */
    public static List<Case> withGoogleSignInAndCaptchaEnabled() {
        List<Case> cases = new ArrayList<Case>();

        // --- the sign-in flow itself --------------------------------------------------------------
        doc(cases, "Google OAuth authorize URL", "https://accounts.google.com/o/oauth2/v2/auth"
                + "?client_id=123.apps.googleusercontent.com&redirect_uri=https%3A%2F%2Fclaude.ai%2F"
                + "&response_type=code&scope=openid+email", true, null);
        doc(cases, "Google sign-in identifier page",
                "https://accounts.google.com/signin/v2/identifier?flowName=GlifWebSignIn", true, null);
        doc(cases, "Google account chooser", "https://accounts.google.com/AccountChooser?continue=x", true, null);
        doc(cases, "Google consent page", "https://accounts.google.com/signin/oauth/consent?authuser=0",
                true, null);
        doc(cases, "Google client-side identity library",
                "https://accounts.google.com/gsi/client?hl=en", true, null);
        doc(cases, "sign-in page may read its own assets",
                "https://accounts.google.com/static/accounts/xxx.css", true, null);
        sub(cases, "sign-in asset host (gstatic)",
                "https://ssl.gstatic.com/accounts/o/xxx.gif", true, null);
        sub(cases, "sign-in asset host (www.gstatic)",
                "https://www.gstatic.com/accounts/gsi/x.js", true, null);
        sub(cases, "Google identity script", "https://apis.google.com/js/client.js", true, null);
        sub(cases, "account avatar", "https://lh3.googleusercontent.com/a/ACg8ocABC=s96-c", true, null);
        sub(cases, "Google font file", "https://fonts.gstatic.com/s/roboto/v30/x.woff2", true, null);

        // --- what stays out of user-facing navigation and embedded frames -------------------------
        doc(cases, "look-alike of Google's account host",
                "https://accounts.google.com.evil.example/signin", false, BlockReason.HOST_NOT_ALLOWED);
        doc(cases, "Google account host on a look-alike TLD", "https://accounts.google.co/signin",
                false, BlockReason.HOST_NOT_ALLOWED);
        doc(cases, "userinfo trick against Google's host",
                "https://accounts.google.com@evil.example/signin", false, BlockReason.USERINFO_PRESENT);
        frame(cases, "Google search stays unreachable as a frame", "https://www.google.com/search?q=hello",
                false, BlockReason.HOST_NOT_ALLOWED);
        navBlockedSubAllowed(cases, "Gmail stays unreachable", "https://mail.google.com/mail/u/0/",
                BlockReason.HOST_NOT_ALLOWED);
        navBlockedSubAllowed(cases, "Google Drive stays unreachable", "https://drive.google.com/drive/my-drive",
                BlockReason.HOST_NOT_ALLOWED);
        navBlockedSubAllowed(cases, "Google Play stays unreachable", "https://play.google.com/store/apps",
                BlockReason.HOST_NOT_ALLOWED);
        both(cases, "the account host is reachable at every path the flow uses",
                "https://accounts.google.com/v3/accounts/whatever", true, null);
        both(cases, "a Google account page is still HTTPS only", "http://accounts.google.com/signin",
                false, BlockReason.SCHEME_NOT_HTTPS);
        frame(cases, "asset host outside its pinned paths as a frame",
                "https://apis.google.com/console/whatever", false, BlockReason.PATH_NOT_ALLOWED);
        frame(cases, "avatar host outside its pinned path as a frame",
                "https://lh3.googleusercontent.com/not-an-avatar", false, BlockReason.PATH_NOT_ALLOWED);

        // --- asset hosts can never become the page ------------------------------------------------
        doc(cases, "gstatic sign-in asset may never become the page",
                "https://ssl.gstatic.com/accounts/o/x.gif", false, BlockReason.DOCUMENT_NOT_ALLOWED);
        doc(cases, "apis.google.com may never become the page",
                "https://apis.google.com/js/client.js", false, BlockReason.DOCUMENT_NOT_ALLOWED);
        doc(cases, "avatar host may never become the page",
                "https://lh3.googleusercontent.com/a/x", false, BlockReason.DOCUMENT_NOT_ALLOWED);

        // --- CAPTCHA widgets ----------------------------------------------------------------------
        // reCAPTCHA is not part of this build's reviewed surface: Anthropic serves Claude.ai behind
        // Cloudflare, so only the Cloudflare challenge platform below is *embedded*. The sub-resource
        // class stays permissive by design (any valid HTTPS host may be fetched from a page), so the
        // widget script is reachable as a sub-resource - what matters is that no reCAPTCHA host can
        // ever become the page or a frame of the app, asserted below.
        sub(cases, "reCAPTCHA widget script",
                "https://www.google.com/recaptcha/api.js", true, null);
        sub(cases, "reCAPTCHA widget frame",
                "https://www.google.com/recaptcha/enterprise/anchor", true, null);
        sub(cases, "reCAPTCHA static asset", "https://www.gstatic.com/recaptcha/releases/x/r.js",
                true, null);
        sub(cases, "Google asset host outside the old pinned paths is reachable as an asset",
                "https://www.gstatic.com/images/branding/x.svg", true, null);
        doc(cases, "but the app is never navigated to it",
                "https://www.gstatic.com/images/branding/x.svg", false, BlockReason.DOCUMENT_NOT_ALLOWED);
        sub(cases, "reCAPTCHA on the alternate domain",
                "https://www.recaptcha.net/recaptcha/api.js", true, null);
        sub(cases, "Turnstile widget", "https://challenges.cloudflare.com/turnstile/v0/api.js",
                true, null);
        // Path escapes are checked on a host that is still path-pinned for embedded frames.
        frame(cases, "path traversal out of a pinned path",
                "https://lh3.googleusercontent.com/a/../../translate/x", false,
                BlockReason.PATH_NOT_ALLOWED);
        frame(cases, "percent-encoded path escape", "https://lh3.googleusercontent.com/a%2f..%2fx", false,
                BlockReason.PATH_NOT_ALLOWED);
        frame(cases, "the Cloudflare challenge frame its own docs describe",
                "https://challenges.cloudflare.com/cdn-cgi/challenge-platform/h/b/turnstile/if/x", true, null);
        frame(cases, "Cloudflare host outside the widget paths",
                "https://challenges.cloudflare.com/other/x", false, BlockReason.PATH_NOT_ALLOWED);
        doc(cases, "Turnstile host may never become the page",
                "https://challenges.cloudflare.com/turnstile/v0/api.js", false,
                BlockReason.DOCUMENT_NOT_ALLOWED);
        doc(cases, "reCAPTCHA script may never become the page",
                "https://www.google.com/recaptcha/api.js", false, BlockReason.HOST_NOT_ALLOWED);

        // --- blobs minted by the widget and identity frames ---------------------------------------
        // A frame that the policy lets exist (asset host, pinned path) may create blob: URLs - workers,
        // images, audio challenges - and fetch them. The blob carries only the frame's *origin*, never
        // its path, so the origin is judged as an embedded document and the path pins do not apply.
        sub(cases, "blob minted by a host that is not on the list",
                "blob:https://www.google.com/1a2b3c4d", false, BlockReason.HOST_NOT_ALLOWED);
        sub(cases, "blob minted by a Google asset host", "blob:https://www.gstatic.com/1a2b3c4d", true, null);
        sub(cases, "blob minted by the Turnstile frame", "blob:https://challenges.cloudflare.com/1a2b3c4d",
                true, null);
        sub(cases, "blob minted by the sign-in window", "blob:https://accounts.google.com/1a2b3c4d",
                true, null);
        sub(cases, "blob of a Google host that is not on the list", "blob:https://www.googleapis.com/1a2b3c4d",
                false, BlockReason.HOST_NOT_ALLOWED);
        sub(cases, "blob of a look-alike of a widget host", "blob:https://www.google.com.evil.example/1a2b3c4d",
                false, BlockReason.HOST_NOT_ALLOWED);
        doc(cases, "a blob is never a page, whatever its origin", "blob:https://www.google.com/1a2b3c4d",
                false, BlockReason.UNSUPPORTED_SCHEME);

        // --- connector OAuth windows ----------------------------------------------------------------
        doc(cases, "GitHub OAuth authorize URL",
                "https://github.com/login/oauth/authorize?response_type=code&client_id=claude", true, null);
        doc(cases, "GitHub login hop the live authorize URL redirects to",
                "https://github.com/login?client_id=claude&return_to=%2Flogin%2Foauth%2Fauthorize", true, null);
        doc(cases, "Notion OAuth authorize URL",
                "https://api.notion.com/v1/oauth/authorize?owner=user&client_id=claude", true, null);
        doc(cases, "Notion consent screen the live authorize URL redirects to",
                "https://app.notion.com/install-integration?client_id=claude", true, null);
        doc(cases, "Notion workspace login screen", "https://www.notion.so/login?src=oauth", true, null);
        doc(cases, "Linear OAuth authorize URL",
                "https://linear.app/oauth/authorize?response_type=code&client_id=claude", true, null);
        doc(cases, "Slack OAuth authorize URL",
                "https://slack.com/oauth/v2/authorize?response_type=code&client_id=claude", true, null);
        doc(cases, "GitLab OAuth authorize URL",
                "https://gitlab.com/oauth/authorize?response_type=code&client_id=claude", true, null);
        doc(cases, "Sentry OAuth authorize URL",
                "https://sentry.io/oauth/authorize?response_type=code&client_id=claude", true, null);
        doc(cases, "Atlassian OAuth authorize URL",
                "https://auth.atlassian.com/authorize?response_type=code&client_id=claude", true, null);
        doc(cases, "Atlassian account login screen",
                "https://id.atlassian.com/login", true, null);
        doc(cases, "Google connector consent uses the existing account host",
                "https://accounts.google.com/o/oauth2/v2/auth?client_id=claude.apps.googleusercontent.com", true, null);

        doc(cases, "GitHub login assets may never be a page",
                "https://github.githubassets.com/assets/abc123.css", false, BlockReason.DOCUMENT_NOT_ALLOWED);
        frame(cases, "GitHub login assets can be framed in the OAuth window",
                "https://github.githubassets.com/assets/abc123.js", true, null);
        sub(cases, "connector provider API remains an ordinary backend sub-resource",
                "https://api.linear.app/graphql", true, null);
        sub(cases, "blob minted by a GitHub sign-in window", "blob:https://github.com/uuid", true, null);
        doc(cases, "a connector blob is never a page", "blob:https://github.com/uuid",
                false, BlockReason.UNSUPPORTED_SCHEME);

        doc(cases, "connector host look-alike stays refused",
                "https://github.com.evil.example/login/oauth/authorize", false, BlockReason.HOST_NOT_ALLOWED);
        doc(cases, "Notion look-alike stays refused",
                "https://api.notion.com.evil.example/v1/oauth/authorize", false, BlockReason.HOST_NOT_ALLOWED);
        doc(cases, "GitHub path outside the reviewed OAuth/login paths",
                "https://github.com/settings/tokens", false, BlockReason.PATH_NOT_ALLOWED);
        doc(cases, "Notion path outside the authorize endpoint",
                "https://api.notion.com/v1/users", false, BlockReason.PATH_NOT_ALLOWED);
        doc(cases, "path traversal out of a connector path pin",
                "https://api.notion.com/v1/oauth/authorize/../../admin", false, BlockReason.PATH_NOT_ALLOWED);
        doc(cases, "percent-encoded escape out of a connector path pin",
                "https://github.com/login%2F..%2Fadmin", false, BlockReason.PATH_NOT_ALLOWED);
        doc(cases, "http to a connector provider stays refused",
                "http://github.com/login/oauth/authorize", false, BlockReason.SCHEME_NOT_HTTPS);

        // --- first-party endpoints demoted by the live audit ---------------------------------------
        doc(cases, "auth.claude.ai serves no page", "https://auth.claude.ai/",
                false, BlockReason.HOST_NOT_ALLOWED);
        sub(cases, "auth.claude.ai remains a first-party endpoint",
                "https://auth.claude.ai/v1/session", true, null);
        doc(cases, "cdn.claude.ai serves no page", "https://cdn.claude.ai/a.js",
                false, BlockReason.HOST_NOT_ALLOWED);
        doc(cases, "indexable.claude.ai serves no page", "https://indexable.claude.ai/routes/x.jpg",
                false, BlockReason.HOST_NOT_ALLOWED);
        sub(cases, "indexable.claude.ai still serves social images",
                "https://indexable.claude.ai/routes/x.jpg", true, null);
        doc(cases, "dead blog host removed from the allow-list", "https://blog.claude.ai/",
                false, BlockReason.HOST_NOT_ALLOWED);
        doc(cases, "dead news host removed from the allow-list", "https://news.claude.ai/",
                false, BlockReason.HOST_NOT_ALLOWED);
        doc(cases, "the live blog path is still reachable", "https://claude.ai/blog/connectors-in-agent-mode",
                true, null);

        return cases;
    }

    private static void doc(List<Case> out, String name, String url, boolean allowed, BlockReason reason) {
        out.add(new Case(name, url, DOCUMENT, allowed, reason));
    }

    private static void sub(List<Case> out, String name, String url, boolean allowed, BlockReason reason) {
        out.add(new Case(name, url, SUBRESOURCE, allowed, reason));
    }

    private static void both(List<Case> out, String name, String url, boolean allowed, BlockReason reason) {
        out.add(new Case(name + " (document)", url, DOCUMENT, allowed, reason));
        out.add(new Case(name + " (subresource)", url, SUBRESOURCE, allowed, reason));
    }

    private static void frame(List<Case> out, String name, String url, boolean allowed, BlockReason reason) {
        out.add(new Case(name, url, SUBDOCUMENT, allowed, reason));
    }

    private static void navBlockedSubAllowed(List<Case> out, String name, String url, BlockReason reason) {
        out.add(new Case(name + " (document)", url, DOCUMENT, false, reason));
        out.add(new Case(name + " (subdocument)", url, SUBDOCUMENT, false, reason));
        out.add(new Case(name + " (subresource)", url, SUBRESOURCE, true, null));
    }
}
