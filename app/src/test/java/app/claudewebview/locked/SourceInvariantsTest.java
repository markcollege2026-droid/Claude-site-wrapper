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
import java.util.stream.Stream;

/**
 * Structural invariants of the shipped source.
 *
 * <p>These hold no matter what a future edit intends: there is one load path, no JavaScript bridge, no
 * code that can bypass a certificate error, and no settings that reach the file system. A violation is a
 * build failure with the file and line, not a code review comment.</p>
 */
public class SourceInvariantsTest {

    private static Path sourceRoot() {
        Path module = Paths.get("src/main/java");
        return Files.exists(module) ? module : Paths.get("app/src/main/java");
    }

    private static List<Path> javaSources() {
        List<Path> files = new ArrayList<Path>();
        try (Stream<Path> walk = Files.walk(sourceRoot())) {
            walk.filter(p -> p.toString().endsWith(".java")).forEach(files::add);
        } catch (IOException e) {
            fail("cannot walk the source tree: " + e);
        }
        assertFalse("no Java sources found under " + sourceRoot().toAbsolutePath(), files.isEmpty());
        return files;
    }

    private static String read(Path path) {
        try {
            return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
        } catch (IOException e) {
            fail("cannot read " + path + ": " + e);
            return "";
        }
    }

    /** Count occurrences of a call, ignoring whole-line comments. */
    private static int countCalls(String source, String needle) {
        int count = 0;
        for (String line : source.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*")) {
                continue;
            }
            int index = 0;
            while ((index = line.indexOf(needle, index)) >= 0) {
                count++;
                index += needle.length();
            }
        }
        return count;
    }

    /**
     * Remove block comments so that prose *about* a forbidden call ("there is deliberately no branch
     * that can call handler.proceed()") cannot trip a check on the code.
     */
    private static String stripBlockComments(String source) {
        return source.replaceAll("(?s)/\\*.*?\\*/", "");
    }

    @Test
    public void exactlyOneLoadUrlInTheActivity() {
        Path activity = sourceRoot().resolve("app/claudewebview/locked/MainActivity.java");
        String source = read(activity);
        int loads = countCalls(source, ".loadUrl(");
        assertTrue("MainActivity must have exactly one loadUrl call site (found " + loads + ")",
                loads == 1);
        // ... and it must be inside loadVerifiedDestination, which re-verifies first.
        assertTrue(source.contains("view.loadUrl(url);"));
        assertTrue(source.contains("PolicyResult result = policy.evaluatePrimaryDocument(url);"));
    }

    @Test
    public void noJavaToJavaScriptBridgeAnywhere() {
        for (Path file : javaSources()) {
            String source = stripBlockComments(read(file));
            for (String forbidden : new String[] {"addJavascriptInterface",
                    "setWebContentsDebuggingEnabled(true)"}) {
                assertFalse(file.getFileName() + " must not contain " + forbidden,
                        source.contains(forbidden));
            }
        }
    }

    @Test
    public void certificateErrorsCanNeverBeBypassed() {
        boolean sawCancel = false;
        for (Path file : javaSources()) {
            String source = stripBlockComments(read(file));
            assertFalse(file.getFileName() + " must never call proceed() on a TLS error",
                    source.contains("handler.proceed(") || source.contains("handler.proceed()"));
            if (source.contains("onReceivedSslError")) {
                sawCancel = true;
                assertTrue("onReceivedSslError must cancel", source.contains("handler.cancel()"));
            }
        }
        assertTrue("there must be an onReceivedSslError handler", sawCancel);
    }

    @Test
    public void noFileSystemAccessIsEnabledOnTheWebView() {
        Path hardening = sourceRoot().resolve("app/claudewebview/locked/web/WebViewHardening.java");
        String source = read(hardening);
        assertTrue(source.contains("setAllowFileAccess(false)"));
        assertTrue(source.contains("setAllowFileAccessFromFileURLs(false)"));
        assertTrue(source.contains("setAllowUniversalAccessFromFileURLs(false)"));
        assertTrue(source.contains("MIXED_CONTENT_NEVER_ALLOW"));
        assertTrue(source.contains("setSaveFormData(false)"));
        assertTrue(source.contains("setGeolocationEnabled(false)"));
        assertFalse("cleartext must not be enabled", source.contains("setBlockNetworkLoads(false)")
                && source.contains("MIXED_CONTENT_ALWAYS_ALLOW"));
        // The only string replacement allowed on the UA is removing the "wv" token.
        assertTrue(source.contains("replace(\"; wv\", \"\")"));
    }

    @Test
    public void everyWebViewIsCreatedThroughTheHardenedFactory() {
        int constructions = 0;
        for (Path file : javaSources()) {
            String source = read(file);
            if (file.getFileName().toString().equals("WebViewHardening.java")) {
                continue;
            }
            constructions += countCalls(source, "new WebView(");
        }
        // The chrome client creates one pop-up WebView; nothing else may construct a WebView directly
        // except the hardening factory.
        assertTrue("only the pop-up path may construct a WebView outside WebViewHardening (found "
                + constructions + ")", constructions <= 1);
    }

    @Test
    public void incomingIntentsAreNeverUsedAsNavigation() {
        Path activity = sourceRoot().resolve("app/claudewebview/locked/MainActivity.java");
        String source = read(activity);
        // The activity records an intent and ignores it. Nothing may read a URL out of one.
        assertFalse("an incoming intent must never become a URL to load",
                source.contains("intent.getDataString()") || source.contains("getIntent().getData()"));
    }

    @Test
    public void externalActivityStartsAreGatedByTheOneFlag() {
        Path activity = sourceRoot().resolve("app/claudewebview/locked/MainActivity.java");
        String source = read(activity);
        // Every super.startActivity call must be preceded by the internal-start check.
        int supers = countCalls(source, "super.startActivity");
        assertTrue("expected the overridden startActivity family", supers >= 4);
        assertTrue("starts must be gated by consumeInternalStartIfAllowed",
                countCalls(source, "consumeInternalStartIfAllowed()") >= supers);
    }

    @Test
    public void policyPackageHasNoAndroidImports() {
        Path policyDir = sourceRoot().resolve("app/claudewebview/locked/policy");
        try (Stream<Path> walk = Files.walk(policyDir)) {
            walk.filter(p -> p.toString().endsWith(".java")).forEach(path -> {
                String source = read(path);
                assertFalse(path.getFileName() + " must stay pure Java (it is JVM-tested)",
                        source.contains("import android."));
            });
        } catch (IOException e) {
            fail("cannot walk the policy package: " + e);
        }
    }
}
