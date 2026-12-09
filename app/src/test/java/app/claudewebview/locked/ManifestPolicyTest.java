package app.claudewebview.locked;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import app.claudewebview.locked.policy.AllowEntry;
import app.claudewebview.locked.policy.ClaudeAllowlist;

/**
 * Checks the files that are not Java: the manifest, the network security config and the Gradle
 * configuration. These are where an app can weaken itself without touching a single line of the policy,
 * so they are asserted rather than reviewed.
 *
 * <p>Paths are resolved relative to the module directory because the unit-test working directory is
 * {@code app/}.</p>
 */
public class ManifestPolicyTest {

    private static Path moduleFile(String relative) {
        Path fromModule = Paths.get(relative);
        if (Files.exists(fromModule)) {
            return fromModule;
        }
        return Paths.get("app", relative);
    }

    /** XML with comments removed: prose about a construct is not the construct. */
    private static String readWithoutComments(String relative) {
        return read(relative).replaceAll("(?s)<!--.*?-->", "");
    }

    private static String read(String relative) {
        try {
            return new String(Files.readAllBytes(moduleFile(relative)), StandardCharsets.UTF_8);
        } catch (IOException e) {
            fail("cannot read " + relative + " (working directory: " + Paths.get("").toAbsolutePath()
                    + "): " + e);
            return "";
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Manifest
    // ---------------------------------------------------------------------------------------------

    @Test
    public void manifestIsLockedDown() {
        String manifest = read("src/main/AndroidManifest.xml");
        assertTrue("cleartext traffic must be off", manifest.contains("android:usesCleartextTraffic=\"false\""));
        assertTrue("backup must be off", manifest.contains("android:allowBackup=\"false\""));
        assertTrue("full backup content must be off", manifest.contains("android:fullBackupContent=\"false\""));
        assertTrue("data extraction rules must exclude the session",
                manifest.contains("android:dataExtractionRules=\"@xml/data_extraction_rules\""));
        assertTrue("the network security config must be attached",
                manifest.contains("android:networkSecurityConfig=\"@xml/network_security_config\""));
        assertTrue("the launcher activity must not share a task affinity",
                manifest.contains("android:taskAffinity=\"\""));
        assertFalse("no debuggable attribute in the manifest", manifest.contains("android:debuggable"));
        assertFalse("no exported components other than the launcher activity",
                Pattern.compile("android:exported=\"true\"[^>]*>[^<]*<(service|receiver|provider)")
                        .matcher(manifest).find());
    }

    @Test
    public void manifestHasNoDeepLinksAndNoQueries() {
        String manifest = readWithoutComments("src/main/AndroidManifest.xml");
        assertFalse("a deep link would let another app steer this one",
                manifest.contains("android.intent.action.VIEW"));
        assertFalse("no browsable category", manifest.contains("CATEGORY_BROWSABLE")
                || manifest.contains("android.intent.category.BROWSABLE"));
        assertFalse("no <queries>: the app does not need to enumerate other apps",
                manifest.contains("<queries"));
        // Exactly one intent filter, the launcher's.
        assertTrue("exactly one intent filter expected", countOccurrences(manifest, "<intent-filter") == 1);
    }

    @Test
    public void manifestRequestsOnlyNetworkPermissions() {
        String manifest = read("src/main/AndroidManifest.xml");
        List<String> permissions = new ArrayList<String>();
        Matcher matcher = Pattern.compile(
                "<uses-permission[^>]*android:name=\"([^\"]+)\"").matcher(manifest);
        while (matcher.find()) {
            permissions.add(matcher.group(1));
        }
        assertEquals("permission set changed", 2, permissions.size());
        assertTrue(permissions.contains("android.permission.INTERNET"));
        assertTrue(permissions.contains("android.permission.ACCESS_NETWORK_STATE"));
        for (String permission : permissions) {
            assertFalse("sensor/storage permission must not be declared: " + permission,
                    permission.contains("CAMERA") || permission.contains("RECORD_AUDIO")
                            || permission.contains("LOCATION") || permission.contains("STORAGE")
                            || permission.contains("CONTACTS") || permission.contains("SMS")
                            || permission.contains("CALL_LOG") || permission.contains("BODY_SENSORS"));
        }
    }

    // ---------------------------------------------------------------------------------------------
    // App-locker interoperability
    // ---------------------------------------------------------------------------------------------

    /**
     * The opt-out marker is read by an external app locker, not by this app. It is pinned here for two
     * reasons: a typo in the name silently stops the exemption from working, and the value must stay a
     * literal {@code true} because the locker only honours a real Boolean - the string "true" does not
     * count. Everything else about the marker is deliberately absent: no permission, no component, no
     * {@code <queries>} entry, because none of those would make it any more trustworthy.
     */
    @Test
    public void appLockerExemptionMarkerIsPresentAndWellFormed() {
        String manifest = readWithoutComments("src/main/AndroidManifest.xml");
        assertTrue("the app-locker opt-out marker must be declared",
                manifest.contains("android:name=\"dev.pranav.applock.AUTOLOCK_EXEMPT\""));
        Matcher marker = Pattern.compile(
                "<meta-data\\s+android:name=\"dev\\.pranav\\.applock\\.AUTOLOCK_EXEMPT\"\\s+"
                        + "android:value=\"([^\"]*)\"")
                .matcher(manifest);
        assertTrue("the marker must carry an explicit value", marker.find());
        assertTrue("only a literal true grants the exemption in the locker, found: "
                        + marker.group(1),
                "true".equals(marker.group(1).trim()));
        // Exactly one meta-data in the whole manifest: this app has no other reason to declare one, and
        // an extra one would be an unreviewed surface.
        assertTrue("exactly one <meta-data> expected",
                countOccurrences(manifest, "<meta-data") == 1);
        // The marker is application-level: it must appear outside every component.
        int meta = manifest.indexOf("<meta-data");
        int activity = manifest.indexOf("<activity");
        assertTrue("the marker must be declared on <application>, before any component",
                meta > 0 && activity > 0 && meta < activity);
        // And it must not bring any of the things that would actually be a boundary: the locker
        // documents that it checks no permission, certificate or token, so this app must not pretend
        // otherwise by declaring one.
        assertFalse("a custom permission would be theatre, not protection",
                manifest.contains("AUTOLOCK") && manifest.contains("<permission"));
        assertFalse("no <queries> may be added for the locker",
                manifest.contains("<queries"));
    }

    // ---------------------------------------------------------------------------------------------
    // Network security config
    // ---------------------------------------------------------------------------------------------

    @Test
    public void networkSecurityConfigIsStrict() {
        String config = readWithoutComments("src/main/res/xml/network_security_config.xml");
        assertFalse("cleartext must never be permitted", config.contains("cleartextTrafficPermitted=\"true\""));
        assertFalse("user-installed CAs must not be trusted", config.contains("src=\"user\""));
        assertFalse("debug overrides would make debug builds weaker", config.contains("<debug-overrides"));
        assertTrue("system trust anchors must be the only ones", config.contains("src=\"system\""));
        assertTrue("the base config must exist", config.contains("<base-config"));
    }

    @Test
    public void networkSecurityConfigDocumentsTheSameHostsAsThePolicy() {
        // The config cannot enforce a host allow-list (Android has no such mechanism), but it is the
        // place an operator looks first, so it must not disagree with the code.
        String config = readWithoutComments("src/main/res/xml/network_security_config.xml");
        List<String> documented = new ArrayList<String>();
        Matcher matcher = Pattern.compile("<domain[^>]*>([^<]+)</domain>").matcher(config);
        while (matcher.find()) {
            documented.add(matcher.group(1).trim());
        }
        List<String> enforced = ClaudeAllowlist.webViewHosts();
        for (AllowEntry entry : ClaudeAllowlist.activeEntries()) {
            if (entry.isHandoff()) {
                continue;
            }
            if (!documented.contains(entry.host())) {
                fail("host " + entry.host() + " is enforced but not documented in "
                        + "network_security_config.xml");
            }
        }
        for (String host : documented) {
            if (!enforced.contains(host)) {
                fail("network_security_config.xml documents " + host
                        + " but the policy does not allow it");
            }
        }
        assertTrue("includeSubdomains must stay off: subdomains are not implicitly trusted",
                countOccurrences(config, "includeSubdomains=\"false\"") == documented.size());
    }

    // ---------------------------------------------------------------------------------------------
    // Gradle configuration
    // ---------------------------------------------------------------------------------------------

    @Test
    public void gradleConfigurationKeepsTheSecurityPosture() {
        String build = read("build.gradle");
        assertTrue("the package id is pinned", build.contains("app.claudewebview.locked"));
        assertTrue("minSdk must be at least 26 (Safe Browsing callbacks + proxy override)",
                Pattern.compile("minSdk\\s+2[6-9]|minSdk\\s+[3-9][0-9]").matcher(build).find());
        assertTrue("targetSdk must be a current API level",
                Pattern.compile("targetSdk\\s+3[5-9]").matcher(build).find());
        assertFalse("no committed keystore may be referenced",
                build.contains("keystore/") || build.contains(".jks") || build.contains(".p12"));
        assertTrue("release signing must come from the environment",
                build.contains("System.getenv(\"SIGNING_KEYSTORE_PATH\")"));
        assertFalse("minification must not be silently disabled *and* claimed as a feature",
                build.contains("minifyEnabled true"));
    }

    @Test
    public void noKeystoreIsCommitted() {
        // A private key in a public repository is a key every attacker has. Release signing is a CI
        // secret; this test fails if someone ever commits one.
        List<Path> offenders = new ArrayList<Path>();
        try {
            Files.walk(moduleFile("../")).forEach(path -> {
                String name = path.getFileName() == null ? "" : path.getFileName().toString();
                String text = path.toString();
                if (text.contains("/.git/") || text.contains("/build/")) {
                    return;
                }
                if (name.endsWith(".jks") || name.endsWith(".keystore")
                        || name.endsWith(".p12") || name.endsWith(".bks")) {
                    offenders.add(path);
                }
            });
        } catch (IOException e) {
            fail("cannot walk the repository: " + e);
        }
        assertTrue("keystore files must never be committed: " + offenders, offenders.isEmpty());
    }

    @Test
    public void noSigningMaterialIsCommitted() {
        // A keystore is only half the flaw: a store password or key alias hard-coded in the build (as the
        // reference project does) is just as fatal, and does not look like a key file. These are the
        // shapes that matter; the release-signing path reads all four from the environment.
        String[] forbidden = {
            "storePassword '",
            "storePassword \"",
            "keyPassword '",
            "keyPassword \"",
            // A quoted or literal path is the smell; a variable resolved from the environment is not.
            "storeFile file('",
            "storeFile file(\"",
            "signingConfigs.put(",
        };
        List<String> files = new ArrayList<String>();
        files.add("build.gradle");
        files.add("app/build.gradle");
        files.add("app/build.gradle.kts");
        StringBuilder offenders = new StringBuilder();
        for (String file : files) {
            Path path = moduleFile(file);
            if (!Files.exists(path)) {
                continue;
            }
            String text = read(file);
            for (String needle : forbidden) {
                if (text.contains(needle)) {
                    offenders.append(file).append(" contains '").append(needle).append("'; ");
                }
            }
        }
        assertTrue("the build must never hard-code signing material: " + offenders,
                offenders.length() == 0);
    }

    private static int countOccurrences(String haystack, String needle) {
        int count = 0;
        int index = 0;
        while ((index = haystack.indexOf(needle, index)) >= 0) {
            count++;
            index += needle.length();
        }
        return count;
    }

    private static void assertEquals(String message, int expected, int actual) {
        if (expected != actual) {
            fail(message + ": expected " + expected + " but was " + actual);
        }
    }
}
