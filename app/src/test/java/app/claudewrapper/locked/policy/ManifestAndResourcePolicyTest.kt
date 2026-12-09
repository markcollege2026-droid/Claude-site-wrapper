package app.claudewrapper.locked.policy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Structural XML checks for manifest, network security config, backup & FileProvider rules (F-04, F-22). */
class ManifestAndResourcePolicyTest {
    private val nsAndroid = "http://schemas.android.com/apk/res/android"

    private fun parse(file: File): Element {
        assertTrue("Missing ${file.path}", file.isFile)
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            setFeature("http://xml.org/sax/features/external-general-entities", false)
            setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }
        return factory.newDocumentBuilder().parse(file).documentElement
    }

    private fun Element.children(tag: String): List<Element> =
        (0 until childNodes.length)
            .mapNotNull { childNodes.item(it) as? Element }
            .filter { it.tagName == tag }

    /** AndroidManifest.xml attributes live in the android: namespace. */
    private fun Element.attr(name: String): String? =
        getAttributeNS(nsAndroid, name).takeIf { it.isNotEmpty() }

    /** res/xml configs (network_security_config, file_paths, backup rules) use unnamespaced attrs. */
    private fun Element.plainAttr(name: String): String? =
        getAttribute(name).takeIf { it.isNotEmpty() }

    @Test
    fun manifestRequestsInternetOnlyAndNoDangerousCapabilities() {
        val manifest = parse(RepoLocator.file("app/src/main/AndroidManifest.xml"))
        val perms = manifest.children("uses-permission").map { it.attr("name") }
        assertEquals(listOf("android.permission.INTERNET"), perms)
        assertTrue(manifest.children("queries").isEmpty())
    }

    @Test
    fun applicationDisablesCleartextAndBackupAndWiresHonestConfigs() {
        val app = parse(RepoLocator.file("app/src/main/AndroidManifest.xml")).children("application").single()
        assertEquals(".WrapperApplication", app.attr("name"))
        assertEquals("false", app.attr("usesCleartextTraffic"))
        assertEquals("false", app.attr("allowBackup"))
        assertEquals("@xml/network_security_config", app.attr("networkSecurityConfig"))
        assertEquals("@xml/data_extraction_rules", app.attr("dataExtractionRules"))
        assertEquals("@xml/backup_rules", app.attr("fullBackupContent"))
        assertNotNull(app.attr("theme"))
    }

    @Test
    fun onlyMainActivityIsExportedWithLauncherOnlyAndNoConfigChangesSwallowing() {
        val app = parse(RepoLocator.file("app/src/main/AndroidManifest.xml")).children("application").single()
        val activities = app.children("activity")
        assertEquals(1, activities.size)
        val main = activities.single()
        assertEquals(".MainActivity", main.attr("name"))
        assertEquals("true", main.attr("exported"))
        assertEquals("adjustResize", main.attr("windowSoftInputMode"))
        assertTrue("configChanges must not swallow uiMode/fontScale/orientation (F-18)", main.attr("configChanges") == null)

        val filters = main.children("intent-filter")
        assertEquals(1, filters.size)
        val actions = filters.single().children("action").map { it.attr("name") }
        val categories = filters.single().children("category").map { it.attr("name") }
        assertEquals(listOf("android.intent.action.MAIN"), actions)
        assertEquals(listOf("android.intent.category.LAUNCHER"), categories)
        assertTrue("No deep-link data specs (F-13)", filters.single().children("data").isEmpty())
    }

    @Test
    fun fileProviderIsNonExportedAndAppIdScopedSoDebugCannotCollideWithRelease() {
        val app = parse(RepoLocator.file("app/src/main/AndroidManifest.xml")).children("application").single()
        val provider = app.children("provider").single()
        assertEquals("false", provider.attr("exported"))
        assertEquals("true", provider.attr("grantUriPermissions"))
        assertEquals("\${applicationId}.files", provider.attr("authorities"))
        val paths = parse(RepoLocator.file("app/src/main/res/xml/file_paths.xml"))
        assertEquals("paths", paths.tagName)
        assertEquals(1, paths.children("files-path").size)
        assertEquals("completed/", paths.children("files-path").single().plainAttr("path"))
        assertTrue(paths.children("root-path").isEmpty())
        assertTrue(paths.children("external-path").isEmpty())
    }

    @Test
    fun networkSecurityConfigIsSystemCaOnlyWithoutUserCasDebugOverridesOrDomainMirrors() {
        val nsc = parse(RepoLocator.file("app/src/main/res/xml/network_security_config.xml"))
        assertEquals("network-security-config", nsc.tagName)
        val base = nsc.children("base-config").single()
        assertEquals("false", base.plainAttr("cleartextTrafficPermitted"))
        val certs = base.children("trust-anchors").single().children("certificates").map { it.plainAttr("src") }
        assertEquals(listOf("system"), certs)
        assertTrue("No user CAs / debug trust overrides", nsc.children("debug-overrides").isEmpty())
        assertTrue("No redundant domain mirrors (F-22)", nsc.children("domain-config").isEmpty())
    }

    @Test
    fun everyXmlStringResourceIsReferencedSomewhereInMainSourcesOrResources() {
        val strings = parse(RepoLocator.file("app/src/main/res/values/strings.xml")).children("string")
            .map { it.getAttribute("name") } // resource `name` is unnamespaced (not android:name)
            .filter { it.isNotBlank() }
        assertTrue("Expected string resources to be parsed", strings.size >= 30)
        val mainDir = RepoLocator.file("app/src/main")
        val corpus = mainDir.walkTopDown()
            .filter { it.isFile && it.extension in setOf("kt", "xml") && it.name != "strings.xml" }
            .joinToString("\n") { it.readText() }
        val unused = strings.filter { name -> !corpus.contains("R.string.$name") && !corpus.contains("@string/$name") }
        assertEquals("Unused string resources (F-20): $unused", emptyList<String>(), unused)
    }
}
