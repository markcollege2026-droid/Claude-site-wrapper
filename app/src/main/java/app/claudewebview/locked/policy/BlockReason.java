package app.claudewebview.locked.policy;

/**
 * Machine-readable reason why a URL was refused.
 *
 * <p>Every value is a <em>fail-closed</em> decision: when in doubt the wrapper refuses. The reason is
 * surfaced in the in-app blocked overlay and in the local diagnostics report so behaviour can be
 * audited from a device without a debugger.</p>
 *
 * <p>Free of Android imports so it can be exercised by plain JVM tests.</p>
 */
public enum BlockReason {

    /** The URL handed to the policy was null. */
    NULL_URL("the URL was null", Category.PARSE),

    /** The URL was empty or only whitespace/control characters. */
    EMPTY_URL("the URL was empty", Category.PARSE),

    /** The URL contained a C0/DEL control character that could change how a parser sees it. */
    CONTROL_CHARACTER("the URL contained control characters", Category.PARSE),

    /**
     * The URL contained a backslash. https URLs are "special" URLs in the WHATWG standard and treat
     * {@code \} exactly like {@code /}, which is a classic way to make two parsers disagree about
     * where the host ends ({@code https://evil.example\@claude.ai}).
     */
    BACKSLASH_AMBIGUITY("the URL contained a backslash that could change its meaning", Category.PARSE),

    /** No {@code scheme:} prefix at all. */
    MISSING_SCHEME("the URL had no scheme", Category.PARSE),

    /** A scheme that is not even syntactically valid. */
    INVALID_SCHEME("the URL scheme was not valid", Category.PARSE),

    /** Plain {@code http:} - cleartext is never allowed. */
    SCHEME_NOT_HTTPS("only HTTPS URLs are allowed", Category.SCHEME),

    /** <em>Any</em> other scheme: javascript:, intent:, file:, content:, data: (navigation), ... */
    UNSUPPORTED_SCHEME("that URL scheme is not allowed", Category.SCHEME),

    /** {@code https:} without the {@code //} authority introducer. */
    MALFORMED_AUTHORITY("the URL had no host", Category.PARSE),

    /** Authority present but empty host. */
    EMPTY_HOST("the URL had no host", Category.PARSE),

    /** {@code https://user:pass@host/} - userinfo is an ambiguity and is never needed. */
    USERINFO_PRESENT("the URL contained a username/password part", Category.PARSE),

    /** IPv6 literal or bracketed host. */
    IP_LITERAL_HOST("the URL used an IP literal host", Category.HOST),

    /** Host failed strict host syntax validation (bad labels, bad characters, too long, ...). */
    INVALID_HOST("the host was malformed", Category.HOST),

    /** Host contained non-ASCII characters (IDN homograph / look-alike attempt). */
    NON_ASCII_HOST("the host contained non-ASCII characters (look-alike domain)", Category.HOST),

    /** Explicit port that is not 443. */
    PORT_NOT_ALLOWED("only the default HTTPS port is allowed", Category.HOST),

    /** The host is well formed but is not on the allow-list. Fires for every third party. */
    HOST_NOT_ALLOWED("that domain is not on the allow-list", Category.HOST),

    /** Host is listed but the entry is path-restricted and this path is not one of them. */
    PATH_NOT_ALLOWED("that path is not allowed for this domain", Category.PATH),

    /** A sub-resource-only ("asset") host was asked to become the visible document. */
    DOCUMENT_NOT_ALLOWED("that domain may serve page resources but must never become the page", Category.PATH),

    /** An auth/connector page was offered to the main WebView instead of the in-app auth window. */
    AUTH_WINDOW_ONLY("sign-in pages are only allowed in the in-app sign-in window", Category.PATH),

    /** A host that is handed to the system browser was offered to the WebView. */
    HANDOFF_ONLY("that link opens outside the app", Category.PATH),

    /** A capability (file chooser / media capture / geolocation / download) was refused. */
    CAPABILITY_DISABLED("that browser capability is disabled in this wrapper", Category.CAPABILITY),

    /** An attempt to hand control to another Android app (startActivity) was refused. */
    EXTERNAL_INTENT_BLOCKED("opening another app is not allowed", Category.ESCAPE);

    /** Coarse grouping used for reporting. */
    public enum Category {
        PARSE,
        SCHEME,
        HOST,
        PATH,
        CAPABILITY,
        ESCAPE
    }

    private final String humanMessage;
    private final Category category;

    BlockReason(String humanMessage, Category category) {
        this.humanMessage = humanMessage;
        this.category = category;
    }

    /** Short, user-facing explanation. */
    public String humanMessage() {
        return humanMessage;
    }

    /** Coarse category of the refusal. */
    public Category category() {
        return category;
    }
}
