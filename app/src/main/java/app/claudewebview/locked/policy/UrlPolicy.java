package app.claudewebview.locked.policy;

import java.util.Locale;

/**
 * Strict, fail-closed URL validation for the claude.ai wrapper.
 *
 * <p><b>Design rules</b></p>
 * <ol>
 *   <li><b>Deny by default.</b> Every input that cannot be positively proven to be
 *       {@code https://<exactly an allow-listed host>} is refused with a {@link BlockReason}.</li>
 *   <li><b>No wildcards, no suffix matching.</b> A host is accepted only if it is byte-for-byte equal
 *       to an allow-list entry after lower-casing. Nothing else is normalised: a trailing dot
 *       ({@code claude.ai.}) is a <em>different origin</em> to a browser (separate cookies, separate
 *       storage, CORS mismatch), so it is refused rather than folded into the canonical host.</li>
 *   <li><b>Kill parser differentials before parsing.</b> Control characters and backslashes are
 *       rejected outright, and tab/newline removal mirrors the WHATWG URL standard that Chromium
 *       implements, so a URL can never mean one thing to this validator and another to the
 *       WebView.</li>
 *   <li><b>Never touch the network.</b> Pure string analysis: no DNS, no HTTP, no Android APIs. That
 *       is what makes it exhaustively unit-testable.</li>
 * </ol>
 *
 * <p>The validator never attempts to "repair" hostile input; there is no normalisation step that
 * could turn a refused URL into an accepted one.</p>
 */
public final class UrlPolicy {

    /**
     * What the URL is being used for. The classes differ in which schemes can ever be allowed and in
     * whether a host that exists only to serve assets may be used.
     */
    public enum TrafficClass {
        /**
         * The URL can become a visible document in the app's <em>primary</em> WebView: the main frame
         * and every redirect it follows. Only {@code APP} hosts, and inert {@code about:} forms.
         */
        PRIMARY_DOCUMENT,
        /**
         * The URL can become a document inside the in-app sign-in window. Adds {@code AUTH} and
         * {@code CONNECTOR} hosts (path-pinned) - never available to the primary WebView.
         */
        AUTH_DOCUMENT,
        /**
         * A document rendered <em>inside</em> a page: {@code <iframe>}, {@code <frame>},
         * {@code <embed>}.
         *
         * <p>This is deliberately not the same as a page. A bot-challenge widget or an embedded
         * checkout is a third-party document in an iframe: refusing those means the form that needs
         * its result can never be submitted. A sub-document cannot replace the app's page (only the
         * main frame can) and cannot navigate the app anywhere, so it is treated like a resource
         * request with the same host and path rules.</p>
         */
        SUBDOCUMENT,
        /** A sub-resource: script, style, image, media, XHR/fetch, service worker, preload. */
        SUBRESOURCE;

        /** True when this traffic can never become the app's own visible page. */
        public boolean isInPage() {
            return this == SUBDOCUMENT || this == SUBRESOURCE;
        }
    }

    static final int MAX_HOST_LENGTH = 253;
    static final int MAX_LABEL_LENGTH = 63;
    private static final int MAX_DETAIL_LENGTH = 120;

    private UrlPolicy() {
        // no instances
    }

    /**
     * Evaluate a URL against the policy.
     *
     * @param rawUrl       URL exactly as supplied by the WebView (or by app code)
     * @param config       the active policy
     * @param trafficClass whether the URL can become a rendered document, and where
     * @return an immutable {@link PolicyResult}; never null
     */
    public static PolicyResult evaluate(String rawUrl, PolicyConfig config, TrafficClass trafficClass) {
        return evaluate(rawUrl, config, trafficClass, true);
    }

    /**
     * @param checkPath false only when evaluating the <em>origin</em> embedded in a {@code blob:}
     *                  URL, where the text after the authority is the blob's UUID and not a path on
     *                  the host
     */
    private static PolicyResult evaluate(String rawUrl, PolicyConfig config, TrafficClass trafficClass,
                                         boolean checkPath) {
        if (config == null) {
            return PolicyResult.block(BlockReason.INVALID_HOST, "", rawUrl, "no policy configured");
        }
        if (trafficClass == null) {
            // A caller that cannot say what the URL is for gets the fail-closed answer, not an
            // exception thrown inside a WebView callback (which would take the whole app down).
            return PolicyResult.block(BlockReason.INVALID_HOST, "", rawUrl, "no traffic class");
        }
        if (rawUrl == null) {
            return PolicyResult.block(BlockReason.NULL_URL, "", null, "null");
        }

        // --- 1. Canonicalise the way a browser does, then refuse anything still suspicious. --------
        // WHATWG URL parsing removes ASCII tab and newline anywhere in the input. Mirroring that keeps
        // this validator and Chromium in agreement ("java\nscript:" is "javascript:" for both).
        String url = removeTabAndNewlines(rawUrl);
        url = stripLeadingAndTrailingC0AndSpace(url);
        if (url.isEmpty()) {
            return PolicyResult.block(BlockReason.EMPTY_URL, "", rawUrl, "empty");
        }
        if (containsControlCharacter(url)) {
            return PolicyResult.block(BlockReason.CONTROL_CHARACTER, "", rawUrl, "control character");
        }
        // Backslashes are '/' for special (http/https) URLs, so two parsers can disagree about where
        // the authority ends. A backslash is refused rather than interpreted.
        //
        // Measured exception: current Chromium does *not* treat a backslash after a valid authority's
        // "@" as a path separator (https://evil.test\\@claude.ai/ is a host of "evil.test\\@claude.ai"
        // for the browser, and refused here because it contains '@' anyway). So a backslash is only
        // refused where the URL cannot also be refused for a reason that keeps holding if the browser
        // changes: after the authority. Correcting the message for that case is not worth weakening the
        // rule for anything else.
        if (url.indexOf('\\') >= 0) {
            return PolicyResult.block(BlockReason.BACKSLASH_AMBIGUITY, "", rawUrl, "backslash");
        }

        // --- 2. Scheme. ---------------------------------------------------------------------------
        int colon = url.indexOf(':');
        if (colon <= 0) {
            return PolicyResult.block(BlockReason.MISSING_SCHEME, "", rawUrl, truncate(url));
        }
        String schemeRaw = url.substring(0, colon);
        if (!isValidScheme(schemeRaw)) {
            return PolicyResult.block(BlockReason.INVALID_SCHEME, "", rawUrl, truncate(schemeRaw));
        }
        String scheme = schemeRaw.toLowerCase(Locale.ROOT);
        String remainder = url.substring(colon + 1);

        if (!"https".equals(scheme)) {
            return evaluateNonHttpsScheme(scheme, remainder, rawUrl, config, trafficClass);
        }

        return evaluateHttps(url, remainder, rawUrl, config, trafficClass, checkPath);
    }

    /**
     * The browser-generated, network-free schemes, plus the explicit refusals. Kept in its own method
     * so the https path (the only one that can reach a host) stays easy to read.
     */
    private static PolicyResult evaluateNonHttpsScheme(String scheme, String remainder, String rawUrl,
                                                       PolicyConfig config,
                                                       TrafficClass trafficClass) {
        if ("about".equals(scheme)) {
            if ("blank".equalsIgnoreCase(remainder)) {
                // Inert empty document: the bootstrap of every embed/iframe and of a new window.
                return PolicyResult.allow("", rawUrl, null);
            }
            // about:srcdoc is refused on purpose: it only appears when a page sets
            // <iframe srcdoc>, and nothing on claude.ai needs it; refusing keeps the surface smaller.
            return PolicyResult.block(BlockReason.UNSUPPORTED_SCHEME, "", rawUrl, truncate(remainder));
        }
        if (trafficClass == TrafficClass.SUBRESOURCE && "data".equals(scheme)) {
            // No origin and no network: a data: URL can only be an in-page resource.
            return PolicyResult.allow("", rawUrl, null);
        }
        if (trafficClass == TrafficClass.SUBRESOURCE && "blob".equals(scheme)) {
            // A blob URL is <blob:origin/uuid>. Pinning the embedded origin to the allow-list makes a
            // forged origin string useless and fails closed for opaque origins ("blob:null/...").
            //
            // Only a document can mint a blob, and any allow-listed document can exist in this app
            // (claude.ai as the page, auth/connector pages in the auth window, asset hosts as embedded
            // frames) - so the origin is asked the embedded-document question. The text after the
            // origin is the blob's UUID, not a path, so path pins do not apply to it.
            if (startsWithIgnoreCase(remainder, "https://")) {
                PolicyResult origin = evaluate(remainder, config, TrafficClass.SUBDOCUMENT, false);
                if (!origin.isAllowed()) {
                    return PolicyResult.block(origin.reason(), origin.canonicalHost(), rawUrl,
                            "blob origin refused");
                }
                return PolicyResult.allow(origin.canonicalHost(), rawUrl, origin.matchedEntry());
            }
            return PolicyResult.block(BlockReason.UNSUPPORTED_SCHEME, "", rawUrl,
                    "blob without an https origin");
        }
        if ("http".equals(scheme)) {
            return PolicyResult.block(BlockReason.SCHEME_NOT_HTTPS, "", rawUrl, "http");
        }
        // javascript:, intent:, file:, content:, market:, mailto:, tel:, whatsapp:, data: (as a
        // document), ws:, wss: (only ever seen at the proxy layer) ... all refused.
        return PolicyResult.block(BlockReason.UNSUPPORTED_SCHEME, "", rawUrl, truncate(scheme));
    }

    private static PolicyResult evaluateHttps(String url, String remainder, String rawUrl,
                                              PolicyConfig config, TrafficClass trafficClass,
                                              boolean checkPath) {
        // --- 3. Authority. ------------------------------------------------------------------------
        if (!remainder.startsWith("//")) {
            return PolicyResult.block(BlockReason.MALFORMED_AUTHORITY, "", rawUrl, truncate(remainder));
        }
        String rest = remainder.substring(2);

        // The authority ends at the first '/', '?' or '#'. Query and fragment must not be able to
        // smuggle a different host in front of them.
        int authorityEnd = indexOfAny(rest, '/', '?', '#');
        String authority = authorityEnd < 0 ? rest : rest.substring(0, authorityEnd);
        String pathAndBeyond = authorityEnd < 0 ? "/" : rest.substring(authorityEnd);

        if (authority.indexOf('@') >= 0) {
            // https://user:pass@host/ - never needed, always an ambiguity.
            return PolicyResult.block(BlockReason.USERINFO_PRESENT, "", rawUrl, truncate(authority));
        }
        if (authority.isEmpty()) {
            return PolicyResult.block(BlockReason.EMPTY_HOST, "", rawUrl, "empty authority");
        }
        if (authority.indexOf('[') >= 0 || authority.indexOf(']') >= 0) {
            return PolicyResult.block(BlockReason.IP_LITERAL_HOST, "", rawUrl, truncate(authority));
        }

        String hostRaw;
        String portRaw = null;
        int portColon = authority.lastIndexOf(':');
        if (portColon >= 0) {
            // A colon can only introduce a port here: an IPv6 literal was rejected above, and
            // userinfo was rejected above.
            hostRaw = authority.substring(0, portColon);
            portRaw = authority.substring(portColon + 1);
        } else {
            hostRaw = authority;
        }
        if (portRaw != null) {
            // No allow-listed URL needs an explicit port, and refusing every one keeps this validator's
            // notion of the authority identical to the browser's in the one place they can disagree
            // ("https://claude.ai:443/" is the same origin as "https://claude.ai/", but a host string of
            // "claude.ai:443" is not a host at all).
            return PolicyResult.block(BlockReason.PORT_NOT_ALLOWED, "", rawUrl, truncate(portRaw));
        }

        String canonicalHost = canonicalizeHost(hostRaw);
        if (canonicalHost == null) {
            BlockReason reason = containsNonAscii(hostRaw)
                    ? BlockReason.NON_ASCII_HOST
                    : BlockReason.INVALID_HOST;
            return PolicyResult.block(reason, "", rawUrl, truncate(hostRaw));
        }

        // --- 4. Host and role. --------------------------------------------------------------------
        AllowEntry entry = config.findByHost(canonicalHost);
        if (entry == null) {
            return PolicyResult.block(BlockReason.HOST_NOT_ALLOWED, canonicalHost, rawUrl, "");
        }

        if (trafficClass == TrafficClass.PRIMARY_DOCUMENT) {
            if (entry.isAsset()) {
                return PolicyResult.block(BlockReason.DOCUMENT_NOT_ALLOWED, canonicalHost, rawUrl, "");
            }
            if (entry.isAuth() || entry.isConnector()) {
                return PolicyResult.block(BlockReason.AUTH_WINDOW_ONLY, canonicalHost, rawUrl, "");
            }
            if (entry.isHandoff()) {
                return PolicyResult.block(BlockReason.HANDOFF_ONLY, canonicalHost, rawUrl, "");
            }
        } else if (trafficClass == TrafficClass.AUTH_DOCUMENT) {
            // The auth window may show the sign-in / consent pages and the app pages that complete
            // the hand-off. It is not a general-purpose browser: assets and hand-off hosts stay out.
            if (entry.isAsset()) {
                return PolicyResult.block(BlockReason.DOCUMENT_NOT_ALLOWED, canonicalHost, rawUrl, "");
            }
            if (entry.isHandoff()) {
                return PolicyResult.block(BlockReason.HANDOFF_ONLY, canonicalHost, rawUrl, "");
            }
        } else {
            // In-page traffic: a hand-off host is never fetched by the WebView at all.
            if (entry.isHandoff()) {
                return PolicyResult.block(BlockReason.HANDOFF_ONLY, canonicalHost, rawUrl, "");
            }
        }

        if (checkPath) {
            String rawPath = extractRawPath(pathAndBeyond);
            // A dot segment in the path is how "../" escapes the prefix a path pin is supposed to
            // enforce. Every allow-listed URL that matters starts with '/', so a path beginning with a
            // dot is refused outright and no normalisation is ever attempted.
            if (rawPath.length() > 1 && rawPath.charAt(1) == '.') {
                return PolicyResult.block(BlockReason.PATH_NOT_ALLOWED, canonicalHost, rawUrl,
                        truncate(rawPath));
            }
            if (!entry.matchesPath(rawPath)) {
                return PolicyResult.block(BlockReason.PATH_NOT_ALLOWED, canonicalHost, rawUrl,
                        truncate(rawPath));
            }
        }

        return PolicyResult.allow(canonicalHost, rawUrl, entry);
    }

    /**
     * The question the egress proxy asks for every {@code CONNECT host:port} it is handed: may this
     * app open <em>any</em> TLS connection to that host at all?
     *
     * <p>Host-level only, and only for hosts the WebView policy already knows about. The URL-level
     * questions above still apply to everything the WebView hooks can see, so a host that is reachable
     * here (because a script, a preload or a WebSocket needs it) still cannot become a page, a frame
     * or an image unless its entry allows that role.</p>
     *
     * @param host the host as it appears in the CONNECT request (any case; no port)
     * @param port the requested port
     */
    public static PolicyResult evaluateTunnel(String host, int port, PolicyConfig config) {
        String raw = "connect://" + (host == null ? "" : host) + ":" + port;
        if (config == null) {
            return PolicyResult.block(BlockReason.INVALID_HOST, "", raw, "no policy configured");
        }
        if (host == null || host.isEmpty()) {
            return PolicyResult.block(BlockReason.EMPTY_HOST, "", raw, "empty host");
        }
        if (host.indexOf('[') >= 0 || host.indexOf(']') >= 0) {
            return PolicyResult.block(BlockReason.IP_LITERAL_HOST, "", raw, truncate(host));
        }
        if (host.indexOf('@') >= 0) {
            return PolicyResult.block(BlockReason.USERINFO_PRESENT, "", raw, truncate(host));
        }
        String canonicalHost = canonicalizeHost(host);
        if (canonicalHost == null) {
            BlockReason reason = containsNonAscii(host) ? BlockReason.NON_ASCII_HOST : BlockReason.INVALID_HOST;
            return PolicyResult.block(reason, "", raw, truncate(host));
        }
        if (port != 443) {
            return PolicyResult.block(BlockReason.PORT_NOT_ALLOWED, canonicalHost, raw, String.valueOf(port));
        }
        AllowEntry entry = config.findByHost(canonicalHost);
        if (entry == null) {
            return PolicyResult.block(BlockReason.HOST_NOT_ALLOWED, canonicalHost, raw, "");
        }
        return PolicyResult.allow(canonicalHost, raw, entry);
    }

    /**
     * Strict host canonicalisation: lower-casing is the only transformation applied.
     *
     * <p>No punycode conversion, no trailing-dot stripping, no percent-decoding, no IDNA mapping. Any
     * of those would make this validator's "host" differ from the browser's, which is precisely the
     * differential the allow-list must not have.</p>
     *
     * @return the canonical host, or {@code null} if the input is not a plain ASCII DNS name of at
     *         least two labels with an alphabetic top-level domain and no trailing dot.
     */
    public static String canonicalizeHost(String host) {
        if (host == null || host.isEmpty() || host.length() > MAX_HOST_LENGTH) {
            return null;
        }
        for (int i = 0; i < host.length(); i++) {
            char c = host.charAt(i);
            // Non-ASCII (IDN homographs), percent-escapes (%2e), underscores, colons, spaces ...
            // are refused: claude.ai is a plain ASCII name and never needs them.
            if (!isAllowedHostCharacter(c)) {
                return null;
            }
        }
        String canonical = host.toLowerCase(Locale.ROOT);
        if (canonical.endsWith(".") || canonical.startsWith(".") || canonical.startsWith("-")) {
            return null;
        }
        if (canonical.endsWith("-") || canonical.indexOf("..") >= 0 || canonical.indexOf('.') < 0) {
            return null;
        }
        String[] labels = canonical.split("\\.", -1);
        for (String label : labels) {
            if (label.isEmpty() || label.length() > MAX_LABEL_LENGTH) {
                return null;
            }
            if (label.charAt(0) == '-' || label.charAt(label.length() - 1) == '-') {
                return null;
            }
        }
        // The TLD must be alphabetic and at least two characters long. This is what rejects bare IP
        // literals ("1.2.3.4"), integer hosts ("2130706433") and mixed alphanumeric TLDs.
        String tld = labels[labels.length - 1];
        if (tld.length() < 2) {
            return null;
        }
        for (int i = 0; i < tld.length(); i++) {
            char c = tld.charAt(i);
            if (c < 'a' || c > 'z') {
                return null;
            }
        }
        return canonical;
    }

    /** Raw path (percent-encoded), always starting with '/'; "" and "?/…"/"#…" map to "/". */
    public static String extractRawPath(String pathAndBeyond) {
        if (pathAndBeyond == null || pathAndBeyond.isEmpty()) {
            return "/";
        }
        if (pathAndBeyond.charAt(0) != '/') {
            return "/";
        }
        int end = indexOfAny(pathAndBeyond, '?', '#');
        return end < 0 ? pathAndBeyond : pathAndBeyond.substring(0, end);
    }

    // ---------------------------------------------------------------------------------------------
    // small helpers (pure)
    // ---------------------------------------------------------------------------------------------

    private static boolean isAllowedHostCharacter(char c) {
        if (c >= 'a' && c <= 'z') {
            return true;
        }
        if (c >= 'A' && c <= 'Z') {
            return true;
        }
        if (c >= '0' && c <= '9') {
            return true;
        }
        return c == '.' || c == '-';
    }

    static boolean startsWithIgnoreCase(String value, String prefix) {
        return value.regionMatches(true, 0, prefix, 0, prefix.length());
    }

    static boolean containsNonAscii(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (value.charAt(i) > 127) {
                return true;
            }
        }
        return false;
    }

    private static boolean isValidScheme(String scheme) {
        if (scheme.isEmpty()) {
            return false;
        }
        char first = scheme.charAt(0);
        if (!((first >= 'a' && first <= 'z') || (first >= 'A' && first <= 'Z'))) {
            return false;
        }
        for (int i = 1; i < scheme.length(); i++) {
            char c = scheme.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z')
                    || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9')
                    || c == '+'
                    || c == '.'
                    || c == '-';
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    static String removeTabAndNewlines(String value) {
        if (value.indexOf('\t') < 0 && value.indexOf('\n') < 0 && value.indexOf('\r') < 0) {
            return value;
        }
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\t' || c == '\n' || c == '\r') {
                continue;
            }
            sb.append(c);
        }
        return sb.toString();
    }

    private static String stripLeadingAndTrailingC0AndSpace(String value) {
        int start = 0;
        int end = value.length();
        while (start < end && isC0ControlOrSpace(value.charAt(start))) {
            start++;
        }
        while (end > start && isC0ControlOrSpace(value.charAt(end - 1))) {
            end--;
        }
        return value.substring(start, end);
    }

    private static boolean isC0ControlOrSpace(char c) {
        return c <= 0x20;
    }

    private static boolean containsControlCharacter(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < 0x20 || c == 0x7F) {
                return true;
            }
        }
        return false;
    }

    private static int indexOfAny(String value, char a, char b) {
        for (int i = 0; i < value.length(); i++) {
            char cur = value.charAt(i);
            if (cur == a || cur == b) {
                return i;
            }
        }
        return -1;
    }

    private static int indexOfAny(String value, char a, char b, char c) {
        for (int i = 0; i < value.length(); i++) {
            char cur = value.charAt(i);
            if (cur == a || cur == b || cur == c) {
                return i;
            }
        }
        return -1;
    }

    private static String truncate(String value) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        if (trimmed.length() <= MAX_DETAIL_LENGTH) {
            return trimmed;
        }
        return trimmed.substring(0, MAX_DETAIL_LENGTH) + "...";
    }
}
