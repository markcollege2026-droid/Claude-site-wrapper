package app.claudewrapper.locked.policy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FilenameSanitizerTest {
    @Test
    fun stripsTraversalAndBothSeparatorKinds() {
        for (raw in listOf("../../etc/passwd", "..\\..\\windows\\system32\\evil.txt", "/tmp/x.csv", "..", ".", ".hidden")) {
            val plan = FilenameSanitizer.sanitize(raw, null, null, "text/plain")
            assertFalse(raw, plan.fileName.contains('/'))
            assertFalse(raw, plan.fileName.contains('\\'))
            assertFalse(raw, plan.fileName.contains(".."))
            assertFalse(raw, plan.fileName.startsWith("."))
        }
    }

    @Test
    fun removesControlCharsAndCollapsesUnsafeSymbols() {
        val p = FilenameSanitizer.sanitize("notes\u0000\u001f:*?\"<>|.md", null, null, "text/markdown")
        assertEquals("notes_.md", p.fileName)
    }

    @Test
    fun rfc5987FilenameStarWinsOverPlainFilename() {
        val cd = "attachment; filename=\"fallback.txt\"; filename*=UTF-8''quarterly%20report%20%E2%82%AC.csv"
        val p = FilenameSanitizer.sanitize(null, null, cd, "text/csv")
        assertTrue(p.fileName.startsWith("quarterly report"))
        assertTrue(p.fileName.endsWith(".csv"))
    }

    @Test
    fun windowsDeviceNamesArePrefixed() {
        val p = FilenameSanitizer.sanitize("CON.txt", null, null, "text/plain")
        assertEquals("_CON.txt", p.fileName)
    }

    @Test
    fun longUtf8NamesAreCappedPreservingExtension() {
        val raw = "אב".repeat(100) + ".json"
        val p = FilenameSanitizer.sanitize(raw, null, null, "application/json")
        assertTrue(p.fileName.toByteArray(Charsets.UTF_8).size <= FilenameSanitizer.MAX_NAME_BYTES)
        assertTrue(p.fileName.endsWith(".json"))
    }

    @Test
    fun fallsBackToSafeDefaultAndMimeExtension() {
        assertEquals("claude-export.md", FilenameSanitizer.sanitize("..", null, null, "text/markdown").fileName)
        assertEquals("claude-download.pdf", FilenameSanitizer.sanitize("", null, null, "application/pdf").fileName)
        assertEquals("application/octet-stream", FilenameSanitizer.sanitize("x", null, null, "bad mime").mimeType)
    }

    @Test
    fun urlBasenameUsedWhenNoHeaderOrSuggestion() {
        val u = ParsedUrl.parse("https://claude.ai/files/report%20final.csv?sig=secret")
        val p = FilenameSanitizer.sanitize(null, u, null, "text/csv")
        assertEquals("report final.csv", p.fileName)
    }
}
