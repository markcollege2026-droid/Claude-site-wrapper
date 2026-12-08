package app.claudewrapper.locked.policy

import app.claudewrapper.locked.downloads.DownloadCoordinator
import app.claudewrapper.locked.handoff.ExternalHandoffLauncher
import app.claudewrapper.locked.uploads.FileUploadLauncher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadAndHandoffHelpersTest {
    @Test
    fun collisionSuffixingPreservesExtensionAndUtf8Cap() {
        val taken = setOf("report final.csv", "report final (1).csv")
        assertEquals("report final (2).csv", DownloadCoordinator.uniqueFileName(taken, "report final.csv"))

        val longName = "אב".repeat(80) + ".pdf"
        val existing = (0..99).map { i ->
            if (i == 0) longName else DownloadCoordinator.uniqueFileName(setOf(longName), longName).replace("(1)", "($i)")
        }.toMutableSet()
        val next = DownloadCoordinator.uniqueFileName(existing + longName, longName)
        assertTrue(next.endsWith(".pdf"))
        assertTrue(next.toByteArray(Charsets.UTF_8).size <= FilenameSanitizer.MAX_NAME_BYTES)
        assertFalse(next in existing)
    }

    @Test
    fun playStoreHandoffRequiresExactOfficialPackageId() {
        fun p(u: String) = ParsedUrl.parse(u) as ParsedUrl.Https
        assertTrue(ExternalHandoffLauncher.isOfficialClaudePlayListing(p("https://play.google.com/store/apps/details?id=com.anthropic.claude&hl=en")))
        assertFalse(ExternalHandoffLauncher.isOfficialClaudePlayListing(p("https://play.google.com/store/apps/details?id=com.evil.claude")))
        assertFalse(ExternalHandoffLauncher.isOfficialClaudePlayListing(p("https://play.google.com/store/apps/details?id=com.anthropic.claude&id=com.evil.app")))
        assertFalse(ExternalHandoffLauncher.isOfficialClaudePlayListing(p("https://play.google.com/store/apps/details")))
        assertFalse(ExternalHandoffLauncher.isOfficialClaudePlayListing(p("https://play.google.com/log?id=com.anthropic.claude")))
    }

    @Test
    fun uploadAcceptTypesAreBoundedAndDropActiveDocuments() {
        val out = FileUploadLauncher.sanitizeAcceptTypes(
            arrayOf("image/png, text/html", " application/pdf ", "image/svg+xml", "bad", "text/markdown"),
        )
        assertTrue(out.toList() == listOf("image/png", "application/pdf", "text/markdown"))
    }
}
