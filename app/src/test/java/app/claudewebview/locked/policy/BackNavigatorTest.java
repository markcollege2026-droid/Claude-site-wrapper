package app.claudewebview.locked.policy;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** Back must never leave the app, and must never render an unverified history entry. */
public class BackNavigatorTest {

    private static final PolicyConfig POLICY = policy();

    private static PolicyConfig policy() {
        List<AllowEntry> entries = new ArrayList<AllowEntry>();
        entries.add(AllowEntry.app("claude.ai", "test"));
        entries.add(AllowEntry.auth("accounts.google.com",
                java.util.Collections.singletonList("/signin/"), "test"));
        return new PolicyConfig("https://claude.ai/", entries);
    }

    @Test
    public void exitsWhenThereIsNoHistory() {
        assertEquals(BackNavigator.Action.EXIT, BackNavigator.decide(false, null, POLICY));
        assertEquals(BackNavigator.Action.EXIT,
                BackNavigator.decide(false, "https://claude.ai/", POLICY));
    }

    @Test
    public void goesBackToAVerifiedFirstPartyEntry() {
        assertEquals(BackNavigator.Action.GO_BACK,
                BackNavigator.decide(true, "https://claude.ai/chat/1", POLICY));
    }

    @Test
    public void fallsBackToTheStartPageWhenThePreviousEntryIsUnknown() {
        assertEquals(BackNavigator.Action.SHOW_START, BackNavigator.decide(true, null, POLICY));
        assertEquals(BackNavigator.Action.SHOW_START, BackNavigator.decide(true, "", POLICY));
    }

    @Test
    public void fallsBackToTheStartPageWhenThePreviousEntryIsRefused() {
        assertEquals(BackNavigator.Action.SHOW_START,
                BackNavigator.decide(true, "https://evil.example/", POLICY));
        assertEquals(BackNavigator.Action.SHOW_START,
                BackNavigator.decide(true, "javascript:alert(1)", POLICY));
        assertEquals(BackNavigator.Action.SHOW_START,
                BackNavigator.decide(true, "http://claude.ai/", POLICY));
        // An auth page is a valid document in the auth window, but never in the main WebView's history.
        assertEquals(BackNavigator.Action.SHOW_START,
                BackNavigator.decide(true, "https://accounts.google.com/signin/v2/identifier", POLICY));
    }
}
