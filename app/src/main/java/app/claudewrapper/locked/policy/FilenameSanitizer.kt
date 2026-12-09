package app.claudewrapper.locked.policy

/**
 * Strict download filename sanitizer (F-10): basename only, no separators, control chars,
 * reserved device names, leading dots, or `..`; bounded length with extension preserved.
 */
object FilenameSanitizer {
    const val MAX_NAME_BYTES = 120
    private val RESERVED_WINDOWS = setOf(
        "CON", "PRN", "AUX", "NUL",
        "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
        "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9",
    )
    private val SAFE_CHARS = Regex("[^A-Za-z0-9._()\\[\\] +@=-]")

    data class Plan(val fileName: String, val mimeType: String)

    fun sanitize(
        suggested: String?,
        url: ParsedUrl?,
        contentDisposition: String?,
        mimeType: String?,
    ): Plan {
        val safeMime = sanitizeMime(mimeType)
        val fromHeader = contentDisposition?.let(::parseContentDispositionFilename)
        val fromUrl = (url as? ParsedUrl.Https)?.path?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?.let { ParsedUrl.percentDecodeLenient(it, 1) }
        val candidates = listOfNotNull(fromHeader, suggested, fromUrl)

        var cleaned: String? = null
        for (candidate in candidates) {
            val c = cleanOne(candidate)
            if (c != null) {
                cleaned = c
                break
            }
        }
        var name = cleaned ?: defaultNameForMime(safeMime)
        if (!name.contains('.') || name.endsWith('.')) {
            val ext = extensionForMime(safeMime)
            if (ext != null) name = name.trimEnd('.') + ext
        }
        name = capUtf8Length(name)
        return Plan(name, safeMime)
    }

    internal fun cleanOne(raw: String?): String? {
        if (raw.isNullOrBlank() || raw.length > 512) return null
        var s = raw.trim().trim('"', '\'')
        // Strip any path components from both Unix and Windows separators before replacing chars.
        s = s.replace('\\', '/').substringAfterLast('/')
        s = s.filter { it.code >= 0x20 && it.code != 0x7F }
        if (s.isBlank() || s == "." || s == "..") return null
        s = s.replace("..", "_")
        s = SAFE_CHARS.replace(s, "_")
        // Collapse runs of replacement underscores so `notes:*?"<>|.md` becomes `notes_.md`.
        s = s.replace(Regex("_+"), "_")
        s = s.trim().trimStart('.').trimEnd('.', ' ')
        if (s.isBlank() || s == "..") return null
        val stem = s.substringBefore('.').uppercase()
        if (stem in RESERVED_WINDOWS) s = "_$s"
        return s.takeIf { it.isNotBlank() }
    }

    private fun capUtf8Length(name: String): String {
        if (name.toByteArray(Charsets.UTF_8).size <= MAX_NAME_BYTES) return name
        val dot = name.lastIndexOf('.')
        val ext = if (dot > 0 && name.length - dot <= 12) name.substring(dot) else ""
        val budget = MAX_NAME_BYTES - ext.toByteArray(Charsets.UTF_8).size
        val sb = StringBuilder()
        var used = 0
        for (ch in name.substring(0, if (dot > 0) dot else name.length)) {
            val bytes = ch.toString().toByteArray(Charsets.UTF_8).size
            if (used + bytes > budget - 1) break
            sb.append(ch)
            used += bytes
        }
        return sb.toString().trimEnd('.', ' ').ifEmpty { "download" } + ext
    }

    internal fun parseContentDispositionFilename(header: String): String? {
        // RFC 5987 filename*=UTF-8''... takes precedence over filename="...".
        val star = Regex("(?i)filename\\*\\s*=\\s*(?:UTF-8|utf-8)''([^;]+)").find(header)?.groupValues?.get(1)
        if (!star.isNullOrBlank()) {
            val decoded = ParsedUrl.percentDecodeLenient(star.trim().trim('"'), 1)
            if (decoded.isNotBlank()) return decoded
        }
        val quoted = Regex("(?i)filename\\s*=\\s*\"([^\"]+)\"").find(header)?.groupValues?.get(1)
        if (!quoted.isNullOrBlank()) return quoted
        return Regex("(?i)filename\\s*=\\s*([^;\\s]+)").find(header)?.groupValues?.get(1)
    }

    private fun sanitizeMime(raw: String?): String {
        val m = raw?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        return if (Regex("^[a-z0-9!#$&^_.+-]+/[a-z0-9!#$&^_.+-]+$").matches(m)) m else "application/octet-stream"
    }

    private fun extensionForMime(mime: String): String? = when (mime) {
        "text/plain" -> ".txt"
        "text/markdown" -> ".md"
        "text/csv" -> ".csv"
        "application/json" -> ".json"
        "application/pdf" -> ".pdf"
        "image/png" -> ".png"
        "image/jpeg" -> ".jpg"
        "image/webp" -> ".webp"
        "image/gif" -> ".gif"
        "application/zip" -> ".zip"
        else -> null
    }

    private fun defaultNameForMime(mime: String): String = when (mime) {
        "text/markdown" -> "claude-export.md"
        "text/csv" -> "claude-export.csv"
        "application/json" -> "claude-export.json"
        else -> "claude-download"
    }
}
