package app.claudewebview.locked.policy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The configuration object is the one place where a mistake in the allow-list could pass unnoticed, so
 * its constructor has to refuse anything that would make the enforced policy differ from the readable
 * one.
 */
public class PolicyConfigTest {

    private static final AllowEntry CLAUDE = AllowEntry.anyPath("claude.ai", "test");
    private static final AllowEntry AUTH = AllowEntry.anyPath("auth.claude.ai", "test");

    @Test
    public void aHostListedTwiceIsAProgrammingErrorAndFailsAtConstruction() {
        // The second entry has a narrower path pin. Had the constructor accepted this, the first entry
        // would have won every lookup and the pin would have been dead text in the source.
        AllowEntry wide = AllowEntry.resourceOnly("www.gstatic.com", Collections.<String>emptyList(), "a");
        AllowEntry narrow = AllowEntry.resourceOnly("www.gstatic.com", Arrays.asList("/recaptcha/"), "b");
        try {
            new PolicyConfig("https://claude.ai/", Arrays.asList(CLAUDE, wide, narrow));
            fail("duplicate host must be refused");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage(), expected.getMessage().contains("www.gstatic.com"));
        }
        // The same host object listed twice is just as wrong.
        try {
            new PolicyConfig("https://claude.ai/", Arrays.asList(CLAUDE, AUTH, CLAUDE));
            fail("duplicate host must be refused");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage(), expected.getMessage().contains("claude.ai"));
        }
    }

    @Test
    public void nullEntriesAreRefused() {
        try {
            new PolicyConfig("https://claude.ai/", Arrays.asList(CLAUDE, null));
            fail("null entry must be refused");
        } catch (IllegalArgumentException expected) {
            // ok
        }
    }

    @Test
    public void emptyConfigurationsAreRefused() {
        try {
            new PolicyConfig("https://claude.ai/", Collections.<AllowEntry>emptyList());
            fail("an empty allow-list must be refused");
        } catch (IllegalArgumentException expected) {
            // ok
        }
        try {
            new PolicyConfig("", Arrays.asList(CLAUDE));
            fail("an empty primary URL must be refused");
        } catch (IllegalArgumentException expected) {
            // ok
        }
        try {
            new PolicyConfig(null, Arrays.asList(CLAUDE));
            fail("a null primary URL must be refused");
        } catch (IllegalArgumentException expected) {
            // ok
        }
    }

    @Test
    public void thePrimaryUrlMustPassItsOwnPolicy() {
        for (String bad : new String[]{"http://claude.ai/", "https://evil.example/", "https://claude.ai./",
                "https://auth.claude.ai@evil.example/", "about:blank"}) {
            try {
                new PolicyConfig(bad, Arrays.asList(CLAUDE, AUTH));
                fail("primary URL must be refused: " + bad);
            } catch (IllegalStateException expected) {
                assertTrue(expected.getMessage(), expected.getMessage().contains("primaryUrl"));
            }
        }
        // An asset-only host is not a page, so it cannot be the start page either.
        try {
            new PolicyConfig("https://www.gstatic.com/",
                    Arrays.asList(AllowEntry.resourceOnly("www.gstatic.com", null, "x")));
            fail("an asset host cannot be the start page");
        } catch (IllegalStateException expected) {
            // ok
        }
    }

    @Test
    public void lookupIsExactAndCaseSensitiveOnTheCanonicalForm() {
        PolicyConfig config = new PolicyConfig("https://claude.ai/", Arrays.asList(CLAUDE, AUTH));
        assertSame(CLAUDE, config.findByHost("claude.ai"));
        assertSame(AUTH, config.findByHost("auth.claude.ai"));
        // findByHost is only ever handed canonical hosts; anything else is simply absent.
        assertNull(config.findByHost("CLAUDE.AI"));
        assertNull(config.findByHost("claude.ai."));
        assertNull(config.findByHost("www.claude.ai"));
        assertNull(config.findByHost(""));
        assertNull(config.findByHost(null));
    }

    @Test
    public void entriesAreCopiedAndReadOnly() {
        List<AllowEntry> source = new java.util.ArrayList<AllowEntry>(Arrays.asList(CLAUDE, AUTH));
        PolicyConfig config = new PolicyConfig("https://claude.ai/", source);
        source.clear();
        assertEquals(2, config.entries().size());
        try {
            config.entries().add(CLAUDE);
            fail("entries must be read-only");
        } catch (UnsupportedOperationException expected) {
            // ok
        }
        assertEquals("claude.ai", config.entries().get(0).host());
        assertEquals("auth.claude.ai", config.entries().get(1).host());
    }

    @Test
    public void theProductionConfigurationHasNoDuplicateHostsAndNamesEveryGroup() {
        PolicyConfig production = ClaudeAllowlist.productionConfig();
        assertNotNull(production);
        java.util.Set<String> seen = new java.util.HashSet<String>();
        for (AllowEntry entry : production.entries()) {
            assertTrue("host appears twice: " + entry.host(), seen.add(entry.host()));
            assertFalse("purpose must be recorded for " + entry.host(), entry.purpose().isEmpty());
        }
        assertEquals(ClaudeAllowlist.PRIMARY_URL, production.primaryUrl());
        assertTrue(production.evaluateNavigation(production.primaryUrl()).isAllowed());
    }
}
