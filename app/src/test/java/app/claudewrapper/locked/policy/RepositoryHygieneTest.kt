package app.claudewrapper.locked.policy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/**
 * Structural repository, signing, source and workflow invariants (F-04, F-08, F-11, F-13, F-16,
 * F-20, F-21). Comments are stripped before code-pattern checks so documentation references do not
 * cause false positives.
 */
class RepositoryHygieneTest {
    private val root = RepoLocator.root

    private fun stripComments(src: String): String =
        src.replace(Regex("/\\*[\\s\\S]*?\\*/"), "")
            .lineSequence()
            .joinToString("\n") { line ->
                // Only strip // when not inside a URL literal on that line segment before it.
                val idx = line.indexOf(" //")
                if (idx >= 0) line.substring(0, idx) else line
            }

    private fun mainKotlinFiles(): List<File> =
        File(root, "app/src/main/java").walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    @Test
    fun noKeystoresOrSigningPasswordsExistInRepoAndGitignoreBlocksThem() {
        val forbidden = mutableListOf<String>()
        root.walkTopDown()
            .onEnter { d -> d.name !in setOf(".git", ".gradle", "build", "node_modules", ".idea") }
            .filter { it.isFile }
            .forEach { f ->
                if (f.extension.lowercase() in setOf("jks", "keystore", "p12") || f.name.endsWith(".p12.enc")) {
                    forbidden.add(f.relativeTo(root).path)
                }
            }
        assertEquals("Signing material must never be committed: $forbidden", emptyList<String>(), forbidden)
        assertFalse(File(root, "keystore").exists())

        val ignore = File(root, ".gitignore").readText()
        for (pattern in listOf("*.jks", "*.keystore", "*.p12", "local.properties", "*.apk")) {
            assertTrue(".gitignore missing $pattern", pattern in ignore)
        }

        val appGradle = File(root, "app/build.gradle.kts").readText()
        assertFalse(appGradle.contains("arenawebview"))
        assertFalse(Regex("storePassword\\s*=\\s*\"").containsMatchIn(appGradle))
        assertFalse(Regex("keyPassword\\s*=\\s*\"").containsMatchIn(appGradle))
        assertTrue("applicationIdSuffix = debugSuffix" in appGradle)
    }

    @Test
    fun gradleWrapperJarMatchesRecordedOfficialSha256AndDistributionIsPinned() {
        val props = File(root, "gradle/wrapper/gradle-wrapper.properties").readText()
        val distSha = Regex("distributionSha256Sum=([0-9a-f]{64})").find(props)?.groupValues?.get(1)
        assertEquals("4f2135b741f272acc88c168a52202a0a63fceee0cd61ee753da79694cd2b1e4b", distSha)
        assertTrue("gradle-9.9.3-bin.zip" in props)

        val recorded = File(root, "gradle/wrapper/gradle-wrapper.jar.sha256")
            .readText().trim().split(Regex("\\s+")).first()
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(File(root, "gradle/wrapper/gradle-wrapper.jar").readBytes())
            .joinToString("") { "%02x".format(it) }
        assertEquals(recorded, digest)
    }

    @Test
    fun buildEnforcesStrictLintAndCurrentToolchain() {
        val appGradle = File(root, "app/build.gradle.kts").readText()
        assertTrue(Regex("abortOnError\\s*=\\s*true").containsMatchIn(appGradle))
        assertTrue(Regex("checkReleaseBuilds\\s*=\\s*true").containsMatchIn(appGradle))
        val catalog = File(root, "gradle/libs.versions.toml").readText()
        assertTrue(Regex("agp\\s*=\\s*\"9\\.5\\.3\"").containsMatchIn(catalog))
        assertTrue(Regex("compileSdk\\s*=\\s*\"36\"").containsMatchIn(catalog))
        assertTrue(Regex("targetSdk\\s*=\\s*\"36\"").containsMatchIn(catalog))
        assertTrue(Regex("minSdk\\s*=\\s*\"26\"").containsMatchIn(catalog))
    }

    @Test
    fun productionSourcesAvoidForbiddenWebViewAndLoggingPatterns() {
        val forbidden = listOf(
            Regex("\\baddJavascriptInterface\\s*\\(") to "addJavascriptInterface",
            Regex("\\.clearHistory\\s*\\(") to "WebView.clearHistory()",
            Regex("\\bDownloadManager\\b") to "DownloadManager",
            Regex("\\bhandler\\s*\\.\\s*proceed\\s*\\(") to "SslErrorHandler.proceed()",
            Regex("setAcceptThirdPartyCookies\\s*\\([^,]+,\\s*true\\s*\\)") to "unconditional 3P cookies",
            Regex("android\\.util\\.Log|\\bLog\\.[vdiew]\\s*\\(") to "Logcat in main sources (F-08)",
            Regex("override\\s+fun\\s+startActivit") to "Activity.startActivity* override (F-11)",
            Regex("\\binnerText\\b|\\btextContent\\b") to "page text capture (F-08)",
            Regex("data-arena-|arena\\.ai|ArenaAllowlist|arenawebview", RegexOption.IGNORE_CASE) to "reference-app leftovers (F-16)",
            Regex("querySelectorAll\\s*\\(\\s*['\"]\\*['\"]") to "whole-DOM polling/scan (F-17)",
        )
        val hits = mutableListOf<String>()
        for (f in mainKotlinFiles()) {
            val code = stripComments(f.readText())
            for ((re, label) in forbidden) {
                if (re.containsMatchIn(code)) hits.add("${f.relativeTo(root).path}: $label")
            }
        }
        assertEquals("Forbidden production patterns:\n${hits.joinToString("\n")}", emptyList<String>(), hits)
    }

    @Test
    fun singleAllowlistFileOwnsRulesAndPureDecidersAreUnitTestedOnJvm() {
        val policyDir = File(root, "app/src/main/java/app/claudewrapper/locked/policy")
        val allowlists = policyDir.listFiles { f -> f.name.endsWith("Allowlist.kt") }?.map { it.name }.orEmpty()
        assertEquals(listOf("ClaudeAllowlist.kt"), allowlists)

        val tests = File(root, "app/src/test/java").walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        for (required in listOf(
            "CorpusDrivenUrlPolicyTest.kt", "AllowlistInvariantsTest.kt", "EgressProxyTest.kt",
            "PopupRouteDeciderTest.kt", "BackNavigatorTest.kt", "FilenameSanitizerTest.kt",
            "DownloadPolicyTest.kt", "UrlSanitizerTest.kt", "OverlayDeciderTest.kt",
            "JsDialogPolicyTest.kt", "InsetsDeciderTest.kt", "ManifestAndResourcePolicyTest.kt",
        )) {
            assertTrue("Missing JVM test $required", tests.any { it.name == required })
        }
    }

    @Test
    fun workflowsPinEveryActionToFullCommitShaAndNeverGrantTopLevelWriteAll() {
        val wfDir = File(root, ".github/workflows")
        val files = wfDir.listFiles { f -> f.extension in setOf("yml", "yaml") }?.toList().orEmpty()
        assertTrue("At least site-map + android-build workflows expected", files.size >= 2)
        val usesRe = Regex("^\\s*(?:-\\s*)?uses:\\s*([^\\s#]+)")
        val problems = mutableListOf<String>()
        for (f in files) {
            var inTopPermissions = false
            for ((idx, raw) in f.readLines().withIndex()) {
                val line = raw.trimEnd()
                val m = usesRe.find(line)
                if (m != null) {
                    val ref = m.groupValues[1]
                    if (!ref.startsWith("./") && !ref.startsWith("docker://")) {
                        val sha = ref.substringAfter('@', "")
                        if (!Regex("^[0-9a-f]{40}$").matches(sha)) {
                            problems.add("${f.name}:${idx + 1}: unpinned action $ref")
                        }
                    }
                }
                if (Regex("^permissions:\\s*").containsMatchIn(line)) {
                    inTopPermissions = true
                    val after = line.substringAfter("permissions:").trim()
                    if (after == "write-all" || after.contains("write")) {
                        problems.add("${f.name}:${idx + 1}: broad top-level permissions '$after'")
                    }
                    continue
                }
                if (inTopPermissions) {
                    if (line.isNotEmpty() && !line.startsWith(" ") && !line.startsWith("#")) {
                        inTopPermissions = false
                    } else if (Regex("^\\s+[a-z-]+:\\s*write\\b").containsMatchIn(line)) {
                        problems.add("${f.name}:${idx + 1}: top-level write permission: ${line.trim()}")
                    }
                }
            }
        }
        assertEquals(problems.joinToString("\n"), emptyList<String>(), problems)
    }

    @Test
    fun proxyBindingUsesProxyConfigWithoutDirectFallback() {
        val raw = RepoLocator.file("app/src/main/java/app/claudewrapper/locked/net/ProxyBinding.kt").readText()
        val code = raw.replace(Regex("(?m)//.*$"), "")
        assertTrue("ProxyBinding must construct ProxyConfig.Builder", code.contains("ProxyConfig.Builder()"))
        assertTrue("ProxyBinding must call setProxyOverride", code.contains("setProxyOverride("))
        assertFalse("No DIRECT fallback rule may ever be added", code.contains("addDirect("))
        assertFalse("Loopback binding must not add bypass rules", code.contains("addBypassRule("))
    }

    @Test
    fun kotlinBlockCommentsNeverContainAccidentalNestedOpeners() {
        // Kotlin block comments NEST: writing `dir/*.part` inside KDoc embeds `/*`, so the next `*/`
        // closes only the inner comment and silently comments out real code (run 48193597771).
        val problems = mutableListOf<String>()
        val roots = listOf("app/src/main", "app/src/test", "app/src/androidTest").map { RepoLocator.file(it) }
        for (root in roots.filter { it.exists() }) {
            root.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { f ->
                val s = f.readText()
                var i = 0
                var line = 1
                while (i < s.length) {
                    val c = s[i]
                    val n = s.getOrNull(i + 1)
                    when {
                        c == '\n' -> { line++; i++ }
                        c == '/' && n == '/' -> {
                            while (i < s.length && s[i] != '\n') i++
                        }
                        c == '"' && s.startsWith("\"\"\"", i) -> {
                            val end = s.indexOf("\"\"\"", i + 3)
                            val stop = if (end == -1) s.length else end + 3
                            line += s.substring(i, stop).count { it == '\n' }
                            i = stop
                        }
                        c == '"' || c == '\'' -> {
                            val quote = c
                            i++
                            while (i < s.length && s[i] != quote && s[i] != '\n') {
                                if (s[i] == '\\') i++
                                i++
                            }
                            i++
                        }
                        c == '/' && n == '*' -> {
                            val startLine = line
                            var depth = 1
                            i += 2
                            while (i < s.length && depth > 0) {
                                when {
                                    s[i] == '\n' -> { line++; i++ }
                                    s[i] == '/' && s.getOrNull(i + 1) == '*' -> {
                                        depth++
                                        if (depth == 2) problems.add("${f.name}:$startLine nested /* inside block comment")
                                        i += 2
                                    }
                                    s[i] == '*' && s.getOrNull(i + 1) == '/' -> { depth--; i += 2 }
                                    else -> i++
                                }
                            }
                            if (depth != 0) problems.add("${f.name}:$startLine unclosed block comment")
                        }
                        else -> i++
                    }
                }
            }
        }
        assertEquals(problems.joinToString("\n"), emptyList<String>(), problems)
    }

    @Test
    fun rootBuildscriptDoesNotDependOnStageTwoAccessorsOrTopLevelVals() {
        val text = RepoLocator.file("build.gradle.kts").readText()
        val stageOne = text.substringBefore("\nplugins {")
        assertTrue("Expected a buildscript block", stageOne.contains("buildscript {"))
        // Mask the TOML path literal ("gradle/libs.versions.toml" is not the type-safe catalog accessor)
        // and strip comments; accessor usage has start/whitespace/'('/'=' before `libs.`.
        val codeOnly = stageOne
            .replace("gradle/libs.versions.toml", "kgp-version-file")
            .replace(Regex("(?m)//.*$"), "")
        assertFalse(
            "Stage-1 buildscript must not use type-safe `libs`",
            Regex("(^|[\\s(=])libs\\.[a-zA-Z]").containsMatchIn(codeOnly),
        )
        val after = text.substringAfter("\nplugins {")
        for (m in Regex("(?m)^val\\s+(\\w+)").findAll(after)) {
            val v = m.groupValues[1]
            assertFalse("Top-level val $v is unavailable inside Stage-1 buildscript", codeOnly.contains("$" + v))
        }
    }
}
