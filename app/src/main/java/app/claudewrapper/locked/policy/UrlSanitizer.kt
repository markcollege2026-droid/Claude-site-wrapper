package app.claudewrapper.locked.policy

/**
 * Single diagnostic redactor (F-07, F-08): never emits userinfo, query values, fragments,
 * `data:` payloads, `blob:` identifiers, or path segments that look like tokens/UUIDs/emails.
 * Safe to pass to UI overlays, logcat, and Check Run reports in release builds.
 */
object UrlSanitizer {
    private val UUID_SEGMENT = Regex("(?i)^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")
    private val LONG_OPAQUE = Regex("^[A-Za-z0-9_-]{28,}$")
    private val HEX_OPAQUE = Regex("(?i)^[0-9a-f]{24,}$")
    private val EMAIL_LIKE = Regex("^[^/@\\s]+@[^/@\\s]+$")
    private const val MAX_SEGMENTS = 6
    private const val MAX_SEGMENT_LEN = 48

    fun forDisplay(raw: String?): String = when (val p = ParsedUrl.parse(raw)) {
        is ParsedUrl.Https -> formatSanitized(p.scheme, p)
        is ParsedUrl.AboutBlank -> "about:blank"
        is ParsedUrl.Blob -> if (p.innerOrigin != null) "${p.innerOrigin}/blob:[omitted]" else "blob:[invalid]"
        is ParsedUrl.Data -> "data:${p.mediaType.take(40)},[omitted]"
        is ParsedUrl.Opaque -> when (p.scheme) {
            "http", "ws" -> sanitizeCleartext(raw!!)
            else -> "${p.scheme}:[blocked]"
        }
        is ParsedUrl.Invalid -> "[invalid-url:${p.reason}]"
    }

    private fun sanitizeCleartext(raw: String): String {
        val upgraded = raw.replaceFirst(Regex("(?i)^ws:"), "https:")
            .replaceFirst(Regex("(?i)^http:"), "https:")
        return when (val p = ParsedUrl.parse(upgraded)) {
            // Reuse strict HTTPS host/path/query parsing, but keep the original cleartext scheme label.
            is ParsedUrl.Https -> formatSanitized(if (raw.startsWith("ws", true)) "ws" else "http", p)
            else -> "[invalid-cleartext-url]"
        }
    }

    private fun formatSanitized(scheme: String, p: ParsedUrl.Https): String = buildString {
        append(scheme).append("://").append(p.host).append(sanitizePath(p.path))
        val keys = p.queryKeyNames(4)
        if (keys.isNotEmpty()) append("?keys=").append(keys.joinToString(","))
        if (p.hasFragment) append("#[omitted]")
    }

    fun sanitizePath(path: String): String {
        if (path == "/" || path.isEmpty()) return "/"
        val segs = path.trim('/').split('/').filter { it.isNotEmpty() }
        val out = segs.take(MAX_SEGMENTS).map { seg ->
            val decoded = ParsedUrl.percentDecodeLenient(seg, 1)
            when {
                UUID_SEGMENT.matches(seg) || UUID_SEGMENT.matches(decoded) -> ":id"
                HEX_OPAQUE.matches(seg) || LONG_OPAQUE.matches(seg) -> "<opaque:${seg.length}>"
                EMAIL_LIKE.matches(decoded) -> "<redacted>"
                else -> seg.take(MAX_SEGMENT_LEN).replace(Regex("[^A-Za-z0-9._~:@!$&'()*+,;=%-]"), "_")
            }
        }
        return "/" + out.joinToString("/") + if (segs.size > MAX_SEGMENTS) "/…" else ""
    }

    /** Redacts free-form exception/log messages that might embed query strings or bearer material. */
    fun redactText(message: String?, maxLen: Int = 240): String {
        if (message.isNullOrBlank()) return ""
        var s = message.replace(Regex("(?i)(https?://)[^\\s/?#@]+@"), "$1[userinfo]@")
        s = s.replace(Regex("(?i)(code|state|token|access_token|id_token|session|key|secret|password)=([^&\\s\"']+)"), "$1=[REDACTED]")
        s = s.replace(Regex("(?i)bearer\\s+[A-Za-z0-9._~+/-]+=*"), "Bearer [REDACTED]")
        s = s.replace(Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}"), "[redacted-email]")
        s = s.replace(Regex("\\?[^\\s\"']+"), "?[query-omitted]")
        s = s.replace(Regex("[\\u0000-\\u001F\\u007F]+"), " ").trim()
        return s.take(maxLen)
    }
}
