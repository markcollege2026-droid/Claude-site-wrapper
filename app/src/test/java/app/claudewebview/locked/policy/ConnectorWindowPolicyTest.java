package app.claudewebview.locked.policy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The connector window is the narrow exception to "a page is either Claude.ai or Google".
 *
 * <p>These tests pin the two halves of that exception: the provider login pages are real documents
 * inside the in-app OAuth window, and they can never become the app's own page. They also cover the
 * first-party staging hop that Claude writes into a blank pop-up before redirecting to the provider.</p>
 */
public class ConnectorWindowPolicyTest {

    private static final PolicyConfig CONFIG = ClaudeAllowlist.productionConfig();

    @Test
    public void providerAuthorizeUrlsAreDocumentsInTheOAuthWindow() {
        String[] urls = {
                "https://github.com/login/oauth/authorize?client_id=claude",
                "https://github.com/login?client_id=claude",
                "https://api.notion.com/v1/oauth/authorize?client_id=claude",
                "https://app.notion.com/install-integration?client_id=claude",
                "https://linear.app/oauth/authorize?client_id=claude",
                "https://slack.com/oauth/v2/authorize?client_id=claude",
                "https://gitlab.com/oauth/authorize?client_id=claude",
                "https://sentry.io/oauth/authorize?client_id=claude",
                "https://auth.atlassian.com/authorize?client_id=claude",
                "https://id.atlassian.com/login",
        };
        for (String url : urls) {
            assertTrue("window must accept " + url, CONFIG.evaluateNavigation(url).isAllowed());
            assertTrue("router must recognise " + url, CONFIG.isConnectorNavigation(url));
        }
    }

    @Test
    public void noConnectorPageCanReplaceTheMainView() {
        String[] urls = {
                "https://github.com/login/oauth/authorize?client_id=claude",
                "https://github.com/login?client_id=claude",
                "https://api.notion.com/v1/oauth/authorize?client_id=claude",
                "https://app.notion.com/install-integration?client_id=claude",
                "https://www.notion.so/login",
                "https://linear.app/oauth/authorize?client_id=claude",
                "https://slack.com/oauth/v2/authorize?client_id=claude",
                "https://slack.com/login",
                "https://gitlab.com/oauth/authorize?client_id=claude",
                "https://sentry.io/oauth/authorize?client_id=claude",
                "https://auth.atlassian.com/authorize?client_id=claude",
                "https://id.atlassian.com/login",
        };
        for (String url : urls) {
            PolicyResult main = CONFIG.evaluatePrimaryDocument(url);
            assertFalse("main WebView must refuse " + url, main.isAllowed());
            assertEquals(BlockReason.CONNECTOR_WINDOW_ONLY, main.reason());
            assertEquals("the host is still named in the refusal log",
                    CONFIG.evaluateNavigation(url).canonicalHost(), main.canonicalHost());
        }
        assertTrue("the product itself is unaffected",
                CONFIG.evaluatePrimaryDocument("https://claude.ai/agent").isAllowed());
        assertTrue("Google sign-in is still allowed for a redirect-based flow",
                CONFIG.evaluatePrimaryDocument("https://accounts.google.com/signin/v2/identifier").isAllowed());
    }

    @Test
    public void firstPartyStagingPredicateIsNarrow() {
        assertTrue(CONFIG.isHandoffStagingNavigation(
                "https://claude.ai/login/google/popup-complete?state=x"));
        assertTrue(CONFIG.isHandoffStagingNavigation(
                "https://claude.ai/api/connectors/github/start"));
        assertTrue(CONFIG.isHandoffStagingNavigation(
                "https://claude.ai/api/oauth/github/callback"));
        assertTrue(CONFIG.isHandoffStagingNavigation(
                "https://claude.ai/?connector=github&state=abc"));

        assertFalse("ordinary product pages are not staging pages",
                CONFIG.isHandoffStagingNavigation("https://claude.ai/agent"));
        assertFalse("leaderboard links are not staging pages",
                CONFIG.isHandoffStagingNavigation("https://claude.ai/leaderboard/agent"));
        assertFalse("a chat link is not a staging page",
                CONFIG.isHandoffStagingNavigation("https://claude.ai/c/123"));
        assertFalse("a provider page is not a first-party staging page",
                CONFIG.isHandoffStagingNavigation("https://github.com/login/oauth/authorize"));
        assertFalse("a look-alike is never a staging page",
                CONFIG.isHandoffStagingNavigation("https://claude.ai.evil.example/oauth/start"));
        assertFalse("null is not a staging page", CONFIG.isHandoffStagingNavigation(null));
    }

    @Test
    public void connectorAssetsCannotBecomePages() {
        assertFalse("GitHub assets are resource-only",
                CONFIG.evaluateNavigation("https://github.githubassets.com/abc.js").isAllowed());
        assertTrue("but they can be fetched",
                CONFIG.evaluateRequest("https://github.githubassets.com/abc.js").isAllowed());
        assertFalse("a host that is not a reviewed connector is not a connector page",
                CONFIG.isConnectorNavigation("https://www.dropbox.com/oauth2/authorize"));
        assertTrue("fundamental HTTPS restrictions still apply",
                CONFIG.evaluateNavigation("http://github.com/login/oauth/authorize").reason()
                        == BlockReason.SCHEME_NOT_HTTPS);
    }
}
