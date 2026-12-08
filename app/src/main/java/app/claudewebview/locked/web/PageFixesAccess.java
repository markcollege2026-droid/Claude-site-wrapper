package app.claudewebview.locked.web;

/**
 * Public view of the one value the injected page script publishes, so code outside this package (the
 * activity's diagnostics report, and the instrumented tests) can read it without making the whole
 * {@link PageFixes} class public.
 */
public final class PageFixesAccess {

    private PageFixesAccess() {
        // no instances
    }

    /** Attribute the page script writes its scrollability report to. */
    public static final String RESULT_ATTRIBUTE = PageFixes.RESULT_ATTRIBUTE;

    /** The injected script itself, for the unit test that checks it is syntactically valid. */
    public static String script() {
        return PageFixes.SCRIPT;
    }
}
